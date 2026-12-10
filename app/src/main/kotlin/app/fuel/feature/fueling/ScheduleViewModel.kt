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
import app.fuel.domain.FuelingPlanOps
import app.fuel.domain.PlanItem
import app.fuel.domain.SessionCapabilities
import app.fuel.domain.hasSavedSchedule
import app.fuel.domain.storedParameters
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.HydrationRhythm
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.engine.schedule.PlannedReminder
import app.fuel.engine.schedule.ReminderPlanner
import app.fuel.runSuspendCatching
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
enum class ScheduleMessage { SAVED, WRITE_FAILED, DEFAULT_INTERVAL_SAVED, DEFAULT_RHYTHM_SAVED }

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
 * @property hydration piste « hydratation » (ticket 028) : boissons du plan bues en continu, hors des créneaux.
 * @property rhythm rythme de la piste (10, 15 ou 20 min) choisi pour la séance ; [defaultRhythm] : celui du profil.
 * @property restoredKeys prise relue (`r<n>`) → clé du produit principal dans le plan (icône de la frise, ticket 030).
 * @property parameters paramètres du moteur enregistrés avec la séance (textes des erreurs et avertissements).
 * @property scheduleParameters réglages **effectifs** de l'échéancier pour le sport de la séance
 * (`parameters.scheduleFor(sport)`, ADR 013 § 2, ticket 112) : bornes de l'intervalle, fenêtres sans prise. Avant le
 * chargement : les réglages communs.
 * @property continuousHydration piste « boire en continu » du sport (`SportRules.continuousHydration`, ticket 084-g) ;
 * faux (natation) : pas de piste, les boissons du plan sont des prises de l'échéancier ([addableLines]).
 * @property sportInterval intervalle par défaut propre au sport (`SportRules.intakeIntervalMinutes`, 30 min en
 * natation), qui prime sur la préférence du profil (décision PO du 08/12/2026, Q1) ; `null` = celui du profil. Défini,
 * « Utiliser N min pour mes prochaines séances » n'est pas proposé : la préférence du profil ne sert pas à ce sport.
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
    val hydration: HydrationTrack? = null,
    val rhythm: Int = UserProfile.DEFAULT_HYDRATION_RHYTHM_MIN,
    val defaultRhythm: Int = UserProfile.DEFAULT_HYDRATION_RHYTHM_MIN,
    val sipRemindersEnabled: Boolean = false,
    val parameters: EngineParameters = EngineParameters.DEFAULT,
    val scheduleParameters: ScheduleParameters = ScheduleParameters(),
    val restoredKeys: Map<String, String?> = emptyMap(),
    val continuousHydration: Boolean = true,
    val sportInterval: Int? = null
) {
    /** Totaux du plan, pour signaler un écart avec l'échéancier (produits non placés ou supprimés). */
    val planTotals: NutrientTotals
        get() = NutrientTotals(
            lines.sumOf { it.fuelItem.carbsGrams * it.quantity },
            lines.sumOf { it.fuelItem.waterMl * it.quantity },
            lines.sumOf { it.fuelItem.sodiumMg * it.quantity }
        )

    val canSave: Boolean
        get() = editable && !saving && schedule != null && hasSomethingToSave && (dirty || !hasSaved)

    /** Des prises, ou au moins une piste hydratation (plan fait seulement de boissons, ticket 028). */
    private val hasSomethingToSave: Boolean
        get() = schedule?.intakes?.isNotEmpty() == true || hydration?.planned == true

    /** Produits que l'on peut ajouter à une prise : les boissons ont leur piste à part (ticket 028, CA2). */
    val addableLines: List<PlanItem>
        get() = if (continuousHydration) lines.filter { it.drinkVolumeMl == null } else lines

    /** Rappels prévus (préparés pour le ticket 015) : prises + boisson, contenants à finir, gorgées en option. */
    val reminders: List<PlannedReminder>
        get() = schedule?.let { ReminderPlanner(it.parameters).plan(it, hydration, sipRemindersEnabled) }.orEmpty()

    /**
     * Ticket 119 (T5b) : `LARGE_INTAKE` vient de modifications à la main (prises déplacées, fusionnées ou ajoutées)
     * quand l'échéancier recalculé par le moteur à ce même intervalle, sur les mêmes produits, ne l'a pas. Faux sans
     * cet avertissement.
     */
    val largeIntakeByHand: Boolean
        get() {
            val current = schedule ?: return false
            if (WarningCode.LARGE_INTAKE !in current.warnings) return false
            val generated = IntakeScheduler(current.parameters).schedule(
                lines = addableLines.map { it.line },
                durationMinutes = current.durationMinutes,
                names = current.names,
                intervalMinutes = current.intervalMinutes
            )
            return (generated as? EngineResult.Success)?.value?.warnings?.contains(WarningCode.LARGE_INTAKE) != true
        }

    /** Modifications non enregistrées (confirmation de sortie, BUG-029). */
    val hasUnsavedChanges: Boolean get() = editable && dirty && schedule != null

    /** Prêt à démarrer : échéancier enregistré, sans modification en attente. */
    val readyToStart: Boolean get() = editable && hasSaved && !dirty && !saving

    val intervalValue: Int? get() = intervalText.trim().toIntOrNull()

    /** Intervalle saisi dans les bornes du moteur (5–120 min par défaut). */
    val intervalInRange: Boolean
        get() = intervalValue?.let { inIntervalRange(it, scheduleParameters) } == true

    /** « Utiliser N min pour mes prochaines séances » : seulement pour une valeur valide et différente (BUG-026). */
    val canSaveDefaultInterval: Boolean
        get() = sportInterval == null && intervalInRange && intervalValue != defaultInterval

    /** Écart entre les prises et le plan : en moins (produits non placés, prises supprimées) et / ou en plus. */
    val totalsBelowPlan: Boolean get() = compareToPlan { scheduled, plan -> scheduled < plan - TOTALS_TOLERANCE }
    val totalsAbovePlan: Boolean get() = compareToPlan { scheduled, plan -> scheduled > plan + TOTALS_TOLERANCE }

    /**
     * Totaux de la séance : prises + piste hydratation (ticket 028 : les boissons sont bues en continu, hors des
     * prises). Affichés par l'écran (revue 030) et comparés au plan ; `null` sans échéancier.
     */
    val sessionTotals: NutrientTotals?
        get() {
            val s = schedule ?: return null
            val h = hydration
            return NutrientTotals(
                s.carbsGrams + (h?.carbsGrams ?: 0.0),
                s.waterMl + (h?.totalMl ?: 0.0),
                s.sodiumMg + (h?.sodiumMg ?: 0.0)
            )
        }

    private fun compareToPlan(test: (Double, Double) -> Boolean): Boolean {
        val totals = sessionTotals ?: return false
        val plan = planTotals
        return test(totals.carbsGrams, plan.carbsGrams) || test(totals.waterMl, plan.waterMl) ||
            test(totals.sodiumMg, plan.sodiumMg)
    }

    private companion object {
        /** Écart affiché à l'unité près (arrondi au demi supérieur). */
        const val TOTALS_TOLERANCE = 0.5
    }
}

/** Intervalle accepté par le moteur : bornes des réglages effectifs de l'échéancier de la séance. */
fun inIntervalRange(minutes: Int, parameters: ScheduleParameters): Boolean =
    minutes >= parameters.minIntervalMinutes && minutes <= parameters.maxIntervalMinutes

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
    private var hydrationRhythm = HydrationRhythm()
    private var continuousHydration = true
    private var restored: Map<String, RestoredIntake> = emptyMap()

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val details = sessionRepository.getDetails(sessionId)
        // Ticket 085-d1 : Horaires d'une séance simple seulement (Horaires à segments : 085-d3).
        if (details == null || !SessionCapabilities.readsAsSingle(details.session)) {
            _state.update { it.copy(loading = false, notFound = true) }
            return
        }
        val session = details.session
        val parameters = session.storedParameters()
        // Réglages effectifs du sport de la séance (ADR 013 § 2, ticket 112) : aucune comparaison de sport ici.
        val scheduleParameters = parameters.scheduleFor(session.sport)
        scheduler = IntakeScheduler(scheduleParameters)
        hydrationRhythm = HydrationRhythm(scheduleParameters)
        val profile = runSuspendCatching { profileRepository.current() }.getOrDefault(UserProfile())
        val profileInterval = profile.reminderIntervalMin
        // Ticket 084-g (CA2, décision PO du 08/12, Q1) : l'intervalle du sport, s'il en a un, prime sur la préférence
        // du profil ; lu dans les paramètres enregistrés, sans comparaison de sport (vélo, course, trail : le profil).
        val rules = parameters.rulesFor(session.sport)
        val sessionDefaultInterval = parameters.intervalFor(session.sport, profileInterval.toDouble()).roundToInt()
        // Sans piste « boire en continu » (natation), les boissons sont des prises : pas de piste hydratation.
        continuousHydration = rules.continuousHydration
        // Rythme : celui de l'état sauvegardé, sinon celui de la séance, sinon celui du profil (ticket 028, CA3).
        val rhythm = savedState.get<Int>(KEY_RHYTHM)
            ?: session.hydrationRhythmMin?.takeIf { it in UserProfile.HYDRATION_RHYTHM_CHOICES_MIN }
            ?: profile.hydrationRhythmMin
        val lines = FuelingPlanOps.fromSession(details.items)
        val savedRows = details.intakes
        _state.update {
            it.copy(
                // `loading` reste vrai jusqu’à ce que l’échéancier soit prêt (pas d’état intermédiaire visible).
                session = session,
                lines = lines,
                parameters = parameters,
                scheduleParameters = scheduleParameters,
                defaultInterval = profileInterval,
                continuousHydration = rules.continuousHydration,
                sportInterval = rules.intakeIntervalMinutes?.roundToInt(),
                rhythm = rhythm,
                defaultRhythm = profile.hydrationRhythmMin,
                sipRemindersEnabled = profile.sipRemindersEnabled,
                hydration = hydrationOf(lines, session.durationMin.toDouble(), rhythm),
                editable = session.status == SessionStatus.PLANNED,
                hasSaved = hasSavedSchedule(details, lines)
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
                        restoredKeys = restored.mapValues { entry -> entry.value.key },
                        intervalText = intervalText ?: stored.intervalMinutes.toInt().toString(),
                        dirty = savedState.get<Boolean>(KEY_DIRTY) ?: false,
                        restoredFromSave = restored.isNotEmpty()
                    )
                }
            }

            savedRows.isNotEmpty() -> {
                // Intervalle enregistré avec la séance (BUG-027) ; déduit des prises seulement pour une séance d'avant la v3.
                val interval = session.intakeIntervalMin?.takeIf { inIntervalRange(it, scheduleParameters) }
                    ?: ScheduleMapping.inferInterval(savedRows, scheduleParameters) ?: sessionDefaultInterval
                val (schedule, info) = ScheduleMapping.fromSaved(
                    rows = savedRows,
                    items = details.items,
                    durationMinutes = session.durationMin.toDouble(),
                    intervalMinutes = interval.toDouble(),
                    names = namesOf(lines),
                    parameters = scheduleParameters
                )
                restored = info
                // Avertissements recalculés par le moteur : « déplacer » la première prise à son heure le recalcule.
                val checked = schedule.intakes.firstOrNull()?.let { first ->
                    (scheduler.move(schedule, first.index, first.atMinutes) as? EngineResult.Success)?.value
                }?.let { ScheduleMapping.restoreLabels(it, restored) } ?: schedule
                setSchedule(checked, dirty = false, intervalText = interval.toString(), restoredFromSave = true)
            }

            lines.isNotEmpty() -> {
                val sessionInterval = session.intakeIntervalMin?.takeIf { inIntervalRange(it, scheduleParameters) }
                _state.update {
                    it.copy(intervalText = intervalText ?: (sessionInterval ?: sessionDefaultInterval).toString())
                }
                generate(dirty = true)
            }
        }
        _state.update { it.copy(loading = false) }
    }

    private fun namesOf(lines: List<PlanItem>): Map<String, String> = lines.associate { it.key to it.snapshot.name }

    /**
     * Piste hydratation des boissons du plan ; `null` si le moteur la refuse (durée hors bornes) ou si le sport n'a pas
     * de piste « boire en continu » (natation, ticket 084-g : ses boissons sont des prises).
     */
    private fun hydrationOf(lines: List<PlanItem>, durationMinutes: Double, rhythm: Int): HydrationTrack? {
        if (!continuousHydration) return null
        val result = hydrationRhythm.plan(lines.map { it.line }, durationMinutes, rhythm.toDouble())
        return (result as? EngineResult.Success)?.value
    }

    /**
     * Change le rythme de la piste hydratation de la séance (10, 15 ou 20 min) : le débit horaire et le total ne
     * changent pas (CA3), seule la taille des gorgées. Les horaires des prises sont gardés.
     */
    fun setRhythm(minutes: Int) {
        val state = _state.value
        if (minutes !in UserProfile.HYDRATION_RHYTHM_CHOICES_MIN || minutes == state.rhythm || !state.editable) return
        val session = state.session ?: return
        _state.update {
            it.copy(
                rhythm = minutes,
                hydration = hydrationOf(it.lines, session.durationMin.toDouble(), minutes),
                dirty = it.dirty || it.schedule != null
            )
        }
        savedState[KEY_RHYTHM] = minutes
        savedState[KEY_DIRTY] = _state.value.dirty
    }

    /** Fait du rythme choisi le réglage du profil (prochaines séances). */
    fun saveRhythmAsDefault() {
        val rhythm = _state.value.rhythm
        viewModelScope.launch {
            val message = try {
                profileRepository.update { it.copy(hydrationRhythmMin = rhythm) }
                _state.update { it.copy(defaultRhythm = rhythm) }
                ScheduleMessage.DEFAULT_RHYTHM_SAVED
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ScheduleMessage.WRITE_FAILED
            }
            _state.update { it.copy(message = message) }
        }
    }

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
                restoredFromSave = restoredFromSave,
                restoredKeys = restored.mapValues { entry -> entry.value.key }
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
        // Ticket 028, CA2 : les boissons sortent des créneaux de prise (piste hydratation séparée).
        val result = scheduler.schedule(
            lines = state.addableLines.map { it.line },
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
        if (!inIntervalRange(interval, state.scheduleParameters)) {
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
        // Une boisson n'est pas une prise (ticket 028, CA2) : elle reste sur la piste hydratation.
        val line = state.addableLines.firstOrNull { it.key == key } ?: return false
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
                // Séance démarrée entre-temps (BUG-052) : rien d'écrit, signalé comme un échec d'écriture.
                done = sessionRepository.replaceSchedule(
                    sessionId,
                    lines.map { it.toPlannedItem() },
                    intakes,
                    schedule.intervalMinutes.roundToInt(),
                    state.rhythm
                )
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
        const val KEY_RHYTHM = "schedule_hydration_rhythm"
        const val MAX_INTERVAL_DIGITS = 3
        val RESTORED_SERIALIZER = MapSerializer(String.serializer(), RestoredIntake.serializer())
    }
}
