package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.db.entity.SegmentSchedule
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.FuelingPlanOps
import app.fuel.domain.MultisportCalculator
import app.fuel.domain.MultisportOutcome
import app.fuel.domain.PlanItem
import app.fuel.domain.SessionCapabilities
import app.fuel.domain.hasSavedSchedule
import app.fuel.domain.storedMultisportRequestOrNull
import app.fuel.domain.storedParameters
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.multisport.MultisportLeg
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

/**
 * Message ponctuel (snackbar), puis consommé. [NOTIFICATIONS_REFUSED] (ticket 126, maquette 126 écran 7) : autorisation des
 * notifications refusée juste après l'enregistrement, avec « Régler » vers « Rappels & batterie ».
 */
enum class ScheduleMessage { SAVED, WRITE_FAILED, DEFAULT_INTERVAL_SAVED, DEFAULT_RHYTHM_SAVED, NOTIFICATIONS_REFUSED }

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
 * @property triathlon ticket 085-d3 : les cinq segments d'un triathlon, dans l'ordre, chacun avec ses réglages, son plan et
 * son échéancier ([LegScheduleState]) ; `null` pour une séance simple. Les champs propres à une séance simple
 * ([schedule], [intervalText], [hydration]…) restent alors à leur valeur par défaut.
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
    val sportInterval: Int? = null,
    val triathlon: List<LegScheduleState>? = null
) {
    /** Totaux du plan, pour signaler un écart avec l'échéancier (produits non placés ou supprimés). */
    val planTotals: NutrientTotals
        get() = NutrientTotals(
            lines.sumOf { it.fuelItem.carbsGrams * it.quantity },
            lines.sumOf { it.fuelItem.waterMl * it.quantity },
            lines.sumOf { it.fuelItem.sodiumMg * it.quantity }
        )

    val canSave: Boolean
        get() = editable && !saving && (dirty || !hasSaved) &&
            (if (triathlon != null) triathlonHasSomethingToSave else schedule != null && hasSomethingToSave)

    /** Triathlon : des prises dans un segment, ou une piste « boire en continu » prévue. */
    private val triathlonHasSomethingToSave: Boolean
        get() = triathlon.orEmpty().any { it.schedule?.intakes?.isNotEmpty() == true || it.hydration?.planned == true }

    /** Triathlon : échéancier de toute la séance (frise, titre) ; `null` sans aucun échéancier de segment. */
    val triathlonCombined: CombinedSchedule?
        get() = triathlon?.let { legs ->
            TriathlonScheduleModel.combined(legs, legs.lastOrNull()?.span?.endMinutes ?: 0.0)
        }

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
    val hasUnsavedChanges: Boolean
        get() = editable && dirty && (schedule != null || triathlon.orEmpty().any { it.schedule != null })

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
        // Ticket 085-d3 : un triathlon a sa branche (réglages lus dans le résultat de chaque segment, jamais dans
        // `scheduleFor(session.sport)`) ; la suite ne lit qu'une séance simple.
        if (details != null && !SessionCapabilities.readsAsSingle(details.session)) {
            if (SessionCapabilities.canSchedule(details.session)) {
                loadTriathlon(details)
            } else {
                _state.update { it.copy(loading = false, notFound = true) }
            }
            return
        }
        if (details == null) {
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
        if (state.triathlon != null) {
            saveTriathlon(state.triathlon)
            return
        }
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

    /** Ticket 126 : autorisation des notifications refusée après l'enregistrement (rappel de départ et prises). */
    fun onNotificationsRefused() = _state.update { it.copy(message = ScheduleMessage.NOTIFICATIONS_REFUSED) }

    // --- Triathlon (ticket 085-d3, revue de l'architecte du 085-d § 6) ---

    /**
     * Triathlon : résultat **recalculé** depuis la saisie et les paramètres enregistrés (`inputsJson`, `paramsJson`) ;
     * chaque segment prend les réglages d'échéancier rendus par le moteur pour lui (`MultisportResult.<segment>.schedule`),
     * son intervalle par défaut `intervalFor(sport du segment, préférence du profil)` et les produits emportés sur ce
     * segment. Saisie illisible ou refusée : « introuvable » (lecture seule ailleurs, architecte du 085-d § 6).
     */
    private suspend fun loadTriathlon(details: SessionDetails) {
        val session = details.session
        val parameters = session.storedParameters()
        val calculation = session.storedMultisportRequestOrNull()?.let { request ->
            runCatching {
                (MultisportCalculator(parameters).calculate(request) as? MultisportOutcome.Success)?.calculation
            }.getOrNull()
        }
        if (calculation == null) {
            _state.update { it.copy(loading = false, notFound = true) }
            return
        }
        val segments = sessionRepository.segments(sessionId)
        val targets = SegmentTargets.of(session, segments)
        val profile = runSuspendCatching { profileRepository.current() }.getOrDefault(UserProfile())
        val spans = TriathlonScheduleModel.spans(calculation.result)
        val linesByLeg =
            FuelingPlanOps.fromSessionByLeg(details.items, TriathlonScheduleModel.SCHEDULED_LEGS, MultisportLeg.BIKE)
        val legs = spans.map { span ->
            val leg = span.leg
            val sport = leg.sport
            val target = targets[leg]?.targets
            val carbs = target?.carbsGramsPerHour ?: 0.0
            val segmentResult = calculation.segment(leg)
            val scheduled = leg in TriathlonScheduleModel.SCHEDULED_LEGS && sport != null && segmentResult != null &&
                carbs > CARBS_EPSILON
            val base = LegScheduleState(
                span = span,
                scheduleParameters = segmentResult?.schedule?.takeIf { scheduled },
                waterMl = target?.hydration?.values?.waterTotalMl ?: 0.0,
                sodiumMg = target?.hydration?.values?.sodiumTotalMg ?: 0.0,
                lines = linesByLeg[leg].orEmpty()
            )
            if (!scheduled || sport == null) return@map base
            val legParameters = requireNotNull(base.scheduleParameters)
            val row = segments.firstOrNull { it.position == leg.position }
            val defaultInterval = parameters.intervalFor(sport, profile.reminderIntervalMin.toDouble()).roundToInt()
            val rhythm = savedState.get<Int>(legKey(KEY_RHYTHM, leg))
                ?: row?.hydrationRhythmMin?.takeIf { it in UserProfile.HYDRATION_RHYTHM_CHOICES_MIN }
                ?: profile.hydrationRhythmMin
            val interval = row?.intakeIntervalMin?.takeIf { inIntervalRange(it, legParameters) } ?: defaultInterval
            val prepared = base.copy(
                defaultInterval = defaultInterval,
                rhythm = rhythm,
                intervalText = savedState.get<String>(legKey(KEY_INTERVAL, leg)) ?: interval.toString(),
                continuousHydration = parameters.rulesFor(sport).continuousHydration
            ).withHydration()
            restoreLeg(prepared, details, spans, interval)
        }
        val allLines = legs.flatMap { it.lines }
        _state.update {
            it.copy(
                session = session,
                lines = allLines,
                parameters = parameters,
                defaultRhythm = profile.hydrationRhythmMin,
                sipRemindersEnabled = profile.sipRemindersEnabled,
                editable = session.status == SessionStatus.PLANNED,
                hasSaved = details.intakes.isNotEmpty() ||
                    (
                        segments.any { s ->
                            s.hydrationRhythmMin != null
                        } && allLines.all { l -> l.drinkVolumeMl != null }
                        ),
                // Horaires calculés à l'ouverture (pas encore enregistrés) : à enregistrer, comme une séance simple.
                dirty =
                    savedState.get<Boolean>(KEY_DIRTY)
                        ?: legs.any { leg -> !leg.restoredFromSave && leg.schedule != null },
                triathlon = legs,
                loading = false
            )
        }
        savedState[KEY_DIRTY] = _state.value.dirty
    }

    /** Échéancier du segment : état sauvegardé (mort du processus), sinon prises enregistrées, sinon calculé. */
    private fun restoreLeg(
        leg: LegScheduleState,
        details: SessionDetails,
        spans: List<LegSpan>,
        interval: Int
    ): LegScheduleState {
        val parameters = leg.scheduleParameters ?: return leg
        val stored = savedState.get<String>(legKey(KEY_SCHEDULE, leg.leg))?.let {
            runCatching { PersistenceJson.decodeFromString(StoredSchedule.serializer(), it) }.getOrNull()
        }
        if (stored != null) {
            val storedRestored = savedState.get<String>(legKey(KEY_RESTORED, leg.leg))?.let {
                runCatching { PersistenceJson.decodeFromString(RESTORED_SERIALIZER, it) }.getOrNull()
            }.orEmpty()
            return leg.copy(
                schedule = ScheduleMapping.fromStored(stored),
                restored = storedRestored,
                restoredFromSave = storedRestored.isNotEmpty()
            )
        }
        val rows = TriathlonScheduleModel.rowsOf(details.intakes, leg.span, spans)
        if (rows.any { it.status == IntakeStatus.PENDING }) {
            val (schedule, info) = ScheduleMapping.fromSaved(
                rows = rows,
                items = details.items,
                durationMinutes = leg.span.durationMinutes,
                intervalMinutes = interval.toDouble(),
                names = namesOf(leg.lines),
                parameters = parameters
            )
            // Avertissements recalculés par le moteur, comme pour une séance simple.
            val checked = schedule.intakes.firstOrNull()?.let { first ->
                (
                    IntakeScheduler(
                        parameters
                    ).move(schedule, first.index, first.atMinutes) as? EngineResult.Success
                    )?.value
            }?.let { ScheduleMapping.restoreLabels(it, info) } ?: schedule
            return leg.copy(schedule = checked, restored = info, restoredFromSave = true)
        }
        if (leg.lines.isEmpty()) return leg
        return generatedLeg(leg)
    }

    /** Piste « boire en continu » du segment (boissons de son plan), au rythme choisi pour lui. */
    private fun LegScheduleState.withHydration(): LegScheduleState {
        val parameters = scheduleParameters ?: return this
        if (!continuousHydration) return copy(hydration = null)
        val result = HydrationRhythm(parameters).plan(lines.map { it.line }, span.durationMinutes, rhythm.toDouble())
        return copy(hydration = (result as? EngineResult.Success)?.value)
    }

    /** Échéancier du segment recalculé par `IntakeScheduler(réglages du segment)` sur sa durée, à l'intervalle saisi. */
    private fun generatedLeg(leg: LegScheduleState): LegScheduleState {
        val parameters = leg.scheduleParameters ?: return leg
        val interval = leg.intervalValue ?: return leg.copy(intervalFormatError = true)
        val result = IntakeScheduler(parameters).schedule(
            lines = leg.addableLines.map { it.line },
            durationMinutes = leg.span.durationMinutes,
            names = namesOf(leg.lines),
            intervalMinutes = interval.toDouble()
        )
        return when (result) {
            is EngineResult.Success -> leg.copy(
                schedule = result.value,
                errors = emptyList(),
                intervalFormatError = false,
                restored = emptyMap(),
                restoredFromSave = false
            )

            // Refus : l'échéancier en cours du segment est gardé, seule l'erreur s'affiche (comme une séance simple).
            is EngineResult.Invalid -> leg.copy(errors = result.errors, intervalFormatError = false)
        }
    }

    private fun legKey(key: String, leg: MultisportLeg): String = "${key}_${leg.name}"

    /** Met à jour le segment [leg], puis l'état sauvegardé (mort du processus). */
    private fun updateLeg(leg: MultisportLeg, dirty: Boolean, transform: (LegScheduleState) -> LegScheduleState) {
        val legs = _state.value.triathlon ?: return
        val current = legs.firstOrNull { it.leg == leg } ?: return
        val updated = transform(current)
        _state.update { state ->
            state.copy(
                triathlon = legs.map { if (it.leg == leg) updated else it },
                dirty = state.dirty || dirty
            )
        }
        savedState[legKey(KEY_SCHEDULE, leg)] = updated.schedule?.let {
            PersistenceJson.encodeToString(StoredSchedule.serializer(), ScheduleMapping.toStored(it))
        }
        savedState[legKey(KEY_RESTORED, leg)] = PersistenceJson.encodeToString(RESTORED_SERIALIZER, updated.restored)
        savedState[legKey(KEY_INTERVAL, leg)] = updated.intervalText
        savedState[legKey(KEY_RHYTHM, leg)] = updated.rhythm
        savedState[KEY_DIRTY] = _state.value.dirty
    }

    private fun scheduledLeg(leg: MultisportLeg): LegScheduleState? =
        _state.value.triathlon?.firstOrNull { it.leg == leg && it.scheduled }

    /** Triathlon : intervalle saisi pour le segment [leg]. */
    fun setLegIntervalText(leg: MultisportLeg, text: String) {
        if (scheduledLeg(leg) == null) return
        updateLeg(leg, dirty = false) {
            it.copy(intervalText = text.filter(Char::isDigit).take(MAX_INTERVAL_DIGITS), intervalFormatError = false)
        }
    }

    /** Triathlon : « Recalculer » d'une section ; seules les prises du segment [leg] changent. */
    fun generateLeg(leg: MultisportLeg) {
        val current = scheduledLeg(leg) ?: return
        if (!_state.value.editable) return
        val next = generatedLeg(current)
        updateLeg(leg, dirty = next.schedule != current.schedule) { next }
    }

    /** Triathlon : rythme de la piste « boire en continu » du segment [leg] (10, 15 ou 20 min). */
    fun setLegRhythm(leg: MultisportLeg, minutes: Int) {
        val current = scheduledLeg(leg) ?: return
        if (minutes !in UserProfile.HYDRATION_RHYTHM_CHOICES_MIN || minutes == current.rhythm) return
        if (!_state.value.editable) return
        updateLeg(leg, dirty = current.schedule != null) { it.copy(rhythm = minutes).withHydration() }
    }

    private fun applyLegEdit(leg: MultisportLeg, result: EngineResult<IntakeSchedule>): Boolean = when (result) {
        is EngineResult.Success -> {
            updateLeg(leg, dirty = true) {
                it.copy(schedule = ScheduleMapping.restoreLabels(result.value, it.restored), editErrors = emptyList())
            }
            true
        }

        is EngineResult.Invalid -> {
            updateLeg(leg, dirty = false) { it.copy(editErrors = result.errors) }
            false
        }
    }

    /**
     * Triathlon : déplace la prise [index] du segment [leg] à [minutes] **depuis le départ de la séance**. Refusé hors
     * des bornes du segment ([TriathlonScheduleModel.bounds]) : l'écran l'explique sous le champ.
     */
    fun moveLeg(leg: MultisportLeg, index: Int, minutes: Int): Boolean {
        val current = scheduledLeg(leg) ?: return false
        val schedule = current.schedule ?: return false
        if (!_state.value.editable || !TriathlonScheduleModel.inBounds(minutes.toDouble(), current)) return false
        val local = minutes - current.span.startMinutes
        return applyLegEdit(leg, IntakeScheduler(schedule.parameters).move(schedule, index, local))
    }

    fun removeLeg(leg: MultisportLeg, index: Int): Boolean {
        val current = scheduledLeg(leg) ?: return false
        val schedule = current.schedule ?: return false
        if (!_state.value.editable) return false
        return applyLegEdit(leg, IntakeScheduler(schedule.parameters).remove(schedule, index))
    }

    /** Triathlon : ajoute [quantity] unités du produit [key] du segment [leg] à [minutes] du départ de la séance. */
    fun addLeg(leg: MultisportLeg, key: String, quantity: Double, minutes: Int): Boolean {
        val current = scheduledLeg(leg) ?: return false
        val schedule = current.schedule ?: return false
        val line = current.addableLines.firstOrNull { it.key == key } ?: return false
        if (!_state.value.editable || !TriathlonScheduleModel.inBounds(minutes.toDouble(), current)) return false
        val local = minutes - current.span.startMinutes
        return applyLegEdit(
            leg,
            IntakeScheduler(schedule.parameters).add(schedule, local, listOf(PlanLine(line.fuelItem, quantity)))
        )
    }

    fun clearLegEditErrors(leg: MultisportLeg) {
        if (scheduledLeg(leg)?.editErrors?.isNotEmpty() != true) return
        updateLeg(leg, dirty = false) { it.copy(editErrors = emptyList()) }
    }

    /**
     * Triathlon : un seul enregistrement (`replaceMultisportSchedule`, une transaction, garde BUG-052) : tous les produits
     * avec leur segment, les prises de chaque segment décalées du début du segment et avec `segmentPosition`,
     * l'intervalle et le rythme de chaque segment dans `session_segment` ; ceux de la séance restent `null`.
     */
    private fun saveTriathlon(legs: List<LegScheduleState>) {
        val sportLegs = legs.filter { it.leg in TriathlonScheduleModel.SCHEDULED_LEGS }
        val (items, intakes) = TriathlonScheduleModel.toPlanned(sportLegs)
        val settings = sportLegs.filter { it.scheduled }.associate { leg ->
            leg.leg.position to SegmentSchedule(
                intakeIntervalMin = leg.schedule?.intervalMinutes?.roundToInt() ?: leg.intervalValue,
                hydrationRhythmMin = leg.rhythm
            )
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            var done = false
            try {
                done = sessionRepository.replaceMultisportSchedule(sessionId, items, intakes, settings)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Échec signalé ; les horaires en cours sont gardés.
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

    private companion object {
        const val KEY_SCHEDULE = "schedule_current"
        const val KEY_RESTORED = "schedule_restored"
        const val KEY_DIRTY = "schedule_dirty"
        const val KEY_INTERVAL = "schedule_interval"
        const val KEY_RHYTHM = "schedule_hydration_rhythm"
        const val MAX_INTERVAL_DIGITS = 3
        const val CARBS_EPSILON = 1e-6
        val RESTORED_SERIALIZER = MapSerializer(String.serializer(), RestoredIntake.serializer())
    }
}
