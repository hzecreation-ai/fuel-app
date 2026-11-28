package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.IntakeScheduler
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** Message ponctuel (snackbar), puis consommé. */
enum class ScheduleMessage { SAVED, WRITE_FAILED, DEFAULT_INTERVAL_SAVED }

/** Totaux glucides (g), eau (mL), sodium (mg). */
data class NutrientTotals(val carbsGrams: Double, val waterMl: Double, val sodiumMg: Double)

/**
 * @property lines plan enregistré de la séance (source de l'échéancier).
 * @property schedule échéancier en cours d'édition ; `null` si le moteur le refuse ([errors]) ou sans plan.
 * @property errors erreurs du moteur pour le dernier calcul de l'échéancier.
 * @property editErrors erreurs de la dernière édition (déplacer, ajouter), affichées dans le dialogue.
 * @property editable séance `PLANNED` : l'échéancier peut être modifié et enregistré.
 * @property dirty modifications non enregistrées (échéancier recalculé ou édité).
 * @property hasSaved la séance a des prises enregistrées.
 * @property restoredFromSave échéancier relu depuis la séance (détail des portions non conservé).
 */
data class ScheduleUiState(
    val loading: Boolean = true,
    val notFound: Boolean = false,
    val session: SessionEntity? = null,
    val lines: List<PlanItem> = emptyList(),
    val schedule: IntakeSchedule? = null,
    val errors: List<InputError> = emptyList(),
    val editErrors: List<InputError> = emptyList(),
    val intervalText: String = UserProfile.DEFAULT_REMINDER_INTERVAL_MIN.toString(),
    val intervalFormatError: Boolean = false,
    val defaultInterval: Int = UserProfile.DEFAULT_REMINDER_INTERVAL_MIN,
    val editable: Boolean = false,
    val dirty: Boolean = false,
    val hasSaved: Boolean = false,
    val restoredFromSave: Boolean = false,
    val saving: Boolean = false,
    val message: ScheduleMessage? = null,
    val parameters: EngineParameters = EngineParameters.DEFAULT
) {
    /** Totaux du plan, pour signaler un écart avec l'échéancier (produits non placés ou supprimés). */
    val planTotals: NutrientTotals
        get() = NutrientTotals(
            lines.sumOf { it.fuelItem.carbsGrams * it.quantity },
            lines.sumOf { it.fuelItem.waterMl * it.quantity },
            lines.sumOf { it.fuelItem.sodiumMg * it.quantity }
        )

    val canSave: Boolean
        get() = editable && !saving && schedule != null && schedule.intakes.isNotEmpty() && (dirty || !hasSaved)

    /** Modifications non enregistrées (confirmation de sortie, BUG-029). */
    val hasUnsavedChanges: Boolean get() = editable && dirty && schedule != null

    /** Prêt à démarrer : échéancier enregistré, sans modification en attente. */
    val readyToStart: Boolean get() = editable && hasSaved && !dirty && !saving

    val intervalValue: Int? get() = intervalText.trim().toIntOrNull()

    /** Intervalle saisi dans les bornes du moteur (5–120 min par défaut). */
    val intervalInRange: Boolean
        get() = intervalValue?.let { inIntervalRange(it, parameters) } == true

    /** « Utiliser N min pour mes prochaines séances » : seulement pour une valeur valide et différente (BUG-026). */
    val canSaveDefaultInterval: Boolean get() = intervalInRange && intervalValue != defaultInterval

    /** Écart entre les prises et le plan : en moins (produits non placés, prises supprimées) et / ou en plus. */
    val totalsBelowPlan: Boolean get() = compareToPlan { scheduled, plan -> scheduled < plan - TOTALS_TOLERANCE }
    val totalsAbovePlan: Boolean get() = compareToPlan { scheduled, plan -> scheduled > plan + TOTALS_TOLERANCE }

    private fun compareToPlan(test: (Double, Double) -> Boolean): Boolean {
        val s = schedule ?: return false
        val plan = planTotals
        return test(s.carbsGrams, plan.carbsGrams) || test(s.waterMl, plan.waterMl) || test(s.sodiumMg, plan.sodiumMg)
    }

    private companion object {
        /** Écart affiché à l'unité près (arrondi au demi supérieur). */
        const val TOTALS_TOLERANCE = 0.5
    }
}

/** Intervalle accepté par le moteur (`ScheduleParameters`). */
fun inIntervalRange(minutes: Int, parameters: EngineParameters): Boolean =
    minutes >= parameters.schedule.minIntervalMinutes && minutes <= parameters.schedule.maxIntervalMinutes

/**
 * Horaires des prises d'une séance enregistrée (RAV-4, ticket 014) : échéancier du moteur (`IntakeScheduler`) à
 * partir du plan enregistré, intervalle réglable (défaut : réglage global du profil, 20 min), éditions déplacer /
 * supprimer / ajouter, enregistrement des prises `PENDING` dans la séance (`replacePlan`), prêtes pour le ticket 015.
 *
 * Au chargement : état sauvegardé (mort du processus) ; sinon prises déjà enregistrées ; sinon échéancier calculé.
 */
class ScheduleViewModel(
    private val sessionId: Long,
    private val sessionRepository: SessionRepository,
    private val profileRepository: ProfileRepository,
    private val savedState: SavedStateHandle
) : ViewModel() {
    private val _state = MutableStateFlow(ScheduleUiState())
    val state: StateFlow<ScheduleUiState> = _state.asStateFlow()

    private var scheduler = IntakeScheduler()
    private var restored: Map<String, RestoredIntake> = emptyMap()

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val details = sessionRepository.getDetails(sessionId)
        if (details == null) {
            _state.update { it.copy(loading = false, notFound = true) }
            return
        }
        val session = details.session
        val parameters = runCatching {
            PersistenceJson.decodeFromString(EngineParameters.serializer(), session.paramsJson)
        }.getOrNull() ?: EngineParameters.DEFAULT
        scheduler = IntakeScheduler(parameters.schedule)
        val profileInterval = runCatching { profileRepository.current().reminderIntervalMin }
            .getOrDefault(UserProfile.DEFAULT_REMINDER_INTERVAL_MIN)
        val lines = FuelingPlanOps.fromSession(details.items)
        val savedRows = details.intakes
        _state.update {
            it.copy(
                // `loading` reste vrai jusqu’à ce que l’échéancier soit prêt (pas d’état intermédiaire visible).
                session = session,
                lines = lines,
                parameters = parameters,
                defaultInterval = profileInterval,
                editable = session.status == SessionStatus.PLANNED,
                hasSaved = savedRows.isNotEmpty()
            )
        }
        val stored = savedState.get<String>(KEY_SCHEDULE)?.let {
            runCatching { PersistenceJson.decodeFromString(StoredSchedule.serializer(), it) }.getOrNull()
        }
        val storedRestored = savedState.get<String>(KEY_RESTORED)?.let {
            runCatching { PersistenceJson.decodeFromString(RESTORED_SERIALIZER, it) }.getOrNull()
        }
        val intervalText = savedState.get<String>(KEY_INTERVAL)
        when {
            stored != null -> {
                restored = storedRestored.orEmpty()
                _state.update {
                    it.copy(
                        schedule = ScheduleMapping.fromStored(stored),
                        intervalText = intervalText ?: stored.intervalMinutes.toInt().toString(),
                        dirty = savedState.get<Boolean>(KEY_DIRTY) ?: false,
                        restoredFromSave = restored.isNotEmpty()
                    )
                }
            }

            savedRows.isNotEmpty() -> {
                // Intervalle enregistré avec la séance (BUG-027) ; déduit des prises seulement pour une séance d'avant la v3.
                val interval = session.intakeIntervalMin?.takeIf { inIntervalRange(it, parameters) }
                    ?: ScheduleMapping.inferInterval(savedRows, parameters.schedule) ?: profileInterval
                val (schedule, info) = ScheduleMapping.fromSaved(
                    rows = savedRows,
                    items = details.items,
                    durationMinutes = session.durationMin.toDouble(),
                    intervalMinutes = interval.toDouble(),
                    names = namesOf(lines),
                    parameters = parameters.schedule
                )
                restored = info
                // Avertissements recalculés par le moteur : « déplacer » la première prise à son heure le recalcule.
                val checked = schedule.intakes.firstOrNull()?.let { first ->
                    (scheduler.move(schedule, first.index, first.atMinutes) as? EngineResult.Success)?.value
                }?.let { ScheduleMapping.restoreLabels(it, restored) } ?: schedule
                setSchedule(checked, dirty = false, intervalText = interval.toString(), restoredFromSave = true)
            }

            lines.isNotEmpty() -> {
                val sessionInterval = session.intakeIntervalMin?.takeIf { inIntervalRange(it, parameters) }
                _state.update {
                    it.copy(intervalText = intervalText ?: (sessionInterval ?: profileInterval).toString())
                }
                generate(dirty = true)
            }
        }
        _state.update { it.copy(loading = false) }
    }

    private fun namesOf(lines: List<PlanItem>): Map<String, String> = lines.associate { it.key to it.snapshot.name }

    private fun setSchedule(
        schedule: IntakeSchedule?,
        dirty: Boolean,
        intervalText: String? = null,
        restoredFromSave: Boolean = restored.isNotEmpty(),
        errors: List<InputError> = emptyList()
    ) {
        _state.update {
            it.copy(
                schedule = schedule,
                errors = errors,
                dirty = dirty,
                intervalText = intervalText ?: it.intervalText,
                intervalFormatError = false,
                restoredFromSave = restoredFromSave
            )
        }
        val stored = schedule?.let {
            PersistenceJson.encodeToString(StoredSchedule.serializer(), ScheduleMapping.toStored(it))
        }
        savedState[KEY_SCHEDULE] = stored
        savedState[KEY_RESTORED] = PersistenceJson.encodeToString(RESTORED_SERIALIZER, restored)
        savedState[KEY_DIRTY] = dirty
        savedState[KEY_INTERVAL] = _state.value.intervalText
    }

    fun setIntervalText(text: String) {
        _state.update { it.copy(intervalText = text.filter(Char::isDigit).take(MAX_INTERVAL_DIGITS)) }
        savedState[KEY_INTERVAL] = _state.value.intervalText
    }

    /** (Re)calcule l'échéancier à partir du plan avec l'intervalle saisi ; remplace les modifications manuelles. */
    fun generate(dirty: Boolean = true) {
        val state = _state.value
        val interval = state.intervalValue
        if (interval == null) {
            _state.update { it.copy(intervalFormatError = true) }
            return
        }
        if (state.lines.isEmpty() || state.session == null) return
        val result = scheduler.schedule(
            lines = state.lines.map { it.line },
            durationMinutes = state.session.durationMin.toDouble(),
            names = namesOf(state.lines),
            intervalMinutes = interval.toDouble()
        )
        when (result) {
            is EngineResult.Success -> {
                restored = emptyMap()
                setSchedule(result.value, dirty = dirty, restoredFromSave = false)
            }

            // Refus (ex. intervalle hors bornes) : l'échéancier en cours et ses modifications sont gardés, seule
            // l'erreur s'affiche (revue 014, remarque 4). Sans échéancier (premier calcul), rien à garder.
            is EngineResult.Invalid ->
                if (state.schedule != null) {
                    _state.update { it.copy(errors = result.errors) }
                } else {
                    setSchedule(null, dirty = dirty, restoredFromSave = false, errors = result.errors)
                }
        }
    }

    /** Fait de l'intervalle saisi le réglage global (prochaines séances) ; refusé hors bornes (BUG-026). */
    fun saveIntervalAsDefault() {
        val state = _state.value
        val interval = state.intervalValue ?: return
        if (!inIntervalRange(interval, state.parameters)) {
            _state.update { it.copy(errors = listOf(InputError.INTERVAL_OUT_OF_RANGE)) }
            return
        }
        viewModelScope.launch {
            val message = try {
                profileRepository.update { it.copy(reminderIntervalMin = interval) }
                _state.update { it.copy(defaultInterval = interval) }
                ScheduleMessage.DEFAULT_INTERVAL_SAVED
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ScheduleMessage.WRITE_FAILED
            }
            _state.update { it.copy(message = message) }
        }
    }

    private fun applyEdit(result: EngineResult<IntakeSchedule>): Boolean = when (result) {
        is EngineResult.Success -> {
            setSchedule(ScheduleMapping.restoreLabels(result.value, restored), dirty = true)
            _state.update { it.copy(editErrors = emptyList()) }
            true
        }

        is EngineResult.Invalid -> {
            _state.update { it.copy(editErrors = result.errors) }
            false
        }
    }

    /** Déplace la prise [index] à [minutes] du départ (RAV-4 CA3). `false` : refusé, voir `editErrors`. */
    fun move(index: Int, minutes: Int): Boolean {
        val schedule = _state.value.schedule ?: return false
        if (!_state.value.editable) return false
        return applyEdit(scheduler.move(schedule, index, minutes.toDouble()))
    }

    fun remove(index: Int): Boolean {
        val schedule = _state.value.schedule ?: return false
        if (!_state.value.editable) return false
        return applyEdit(scheduler.remove(schedule, index))
    }

    /** Ajoute [quantity] unités du produit [key] du plan à [minutes] du départ. */
    fun add(key: String, quantity: Double, minutes: Int): Boolean {
        val state = _state.value
        val schedule = state.schedule ?: return false
        val line = state.lines.firstOrNull { it.key == key } ?: return false
        if (!state.editable) return false
        return applyEdit(scheduler.add(schedule, minutes.toDouble(), listOf(PlanLine(line.fuelItem, quantity))))
    }

    fun clearEditErrors() = _state.update { it.copy(editErrors = emptyList()) }

    /**
     * Enregistre les prises (`PENDING`, décalage depuis le départ) avec le plan inchangé : `replacePlan` remplace
     * les prises `PENDING` et les éléments du plan. Séance `PLANNED` seulement : aucune prise non `PENDING`, donc
     * pas d'élément conservé en double (note M8 du ticket 013).
     */
    fun save() {
        val state = _state.value
        if (!state.canSave) return
        val schedule = state.schedule ?: return
        val lines = state.lines
        val intakes = ScheduleMapping.toPlannedIntakes(schedule, lines, restored)
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            var done = false
            try {
                sessionRepository.replaceSchedule(
                    sessionId,
                    lines.map { it.toPlannedItem() },
                    intakes,
                    schedule.intervalMinutes.roundToInt()
                )
                done = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Échec signalé ; l'échéancier en cours est conservé.
            } finally {
                _state.update {
                    it.copy(
                        saving = false,
                        dirty = if (done) false else it.dirty,
                        hasSaved = it.hasSaved || done,
                        message = if (done) ScheduleMessage.SAVED else ScheduleMessage.WRITE_FAILED
                    )
                }
                if (done) savedState[KEY_DIRTY] = false
            }
        }
    }

    fun onMessageShown() = _state.update { it.copy(message = null) }

    private companion object {
        const val KEY_SCHEDULE = "schedule_current"
        const val KEY_RESTORED = "schedule_restored"
        const val KEY_DIRTY = "schedule_dirty"
        const val KEY_INTERVAL = "schedule_interval"
        const val MAX_INTERVAL_DIGITS = 3
        val RESTORED_SERIALIZER = MapSerializer(String.serializer(), RestoredIntake.serializer())
    }
}
