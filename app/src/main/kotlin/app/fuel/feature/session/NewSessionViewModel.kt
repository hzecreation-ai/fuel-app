package app.fuel.feature.session

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.SessionFormat as StoredSessionFormat
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.EditUnavailable
import app.fuel.domain.PrecomputedSession
import app.fuel.domain.SaveSessionCalculation
import app.fuel.domain.SavedSessionRecord
import app.fuel.domain.SavedTriathlonRecord
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionEditing
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionForm.Companion.prefilled
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionPrecalculator
import app.fuel.domain.SessionPrefill
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonLegForm
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.blocksAveragePowerWatts
import app.fuel.domain.editable
import app.fuel.domain.needsInput
import app.fuel.domain.savedIntervalsSessions
import app.fuel.domain.storedMultisportRequestOrNull
import app.fuel.domain.storedRequest
import app.fuel.domain.toPrefill
import app.fuel.engine.Sport
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.feature.home.UpcomingUi
import app.fuel.location.CoarseLocationProvider
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.WeatherProvider
import app.fuel.repository.UpcomingWorkoutsRepository
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Parcours « Nouvelle séance » → « Résultat » → « Comment c'est calculé » (ticket 010).
 *
 * - Calcul local, sans réseau (CAL-1 CA5). [prefill] : valeurs pré-remplies (séance Intervals.icu, ticket 018).
 * - Le profil est suivi en continu (une FTP modifiée dans les Réglages est prise en compte, R13).
 * - Survie à la mort du processus (R4) : saisie, étape et séance enregistrée sont gardées dans [savedState] ;
 *   le résultat est recalculé à la restauration (calcul pur et rapide).
 * - Enregistrer deux fois la même séance ne crée pas de doublon ; si la saisie a changé, la séance déjà
 *   enregistrée est **mise à jour** (BUG-014). Règles dans [SaveSessionCalculation] (ticket 091).
 * - Météo (ticket 011) : [SessionWeatherController] (ticket 091).
 * - Liste « Choisir une séance Intervals.icu » (tickets 018, 036) : [IntervalsListController] (ticket 091). Pas de
 *   liste en modification d'une séance enregistrée.
 * - Séance choisie sur l'accueil ([intervalsWorkout], ticket 022) : même pré-remplissage que la liste du 018, puis
 *   météo (si la position est déjà autorisée) et **calcul direct** : le parcours s'ouvre sur le résultat (CA3). Si
 *   une donnée indispensable manque ([needsInput]), il s'ouvre sur le formulaire, champs à compléter signalés (CA3c).
 *   Seul le formulaire (sans la clé) est gardé dans [savedState] ; rien n'est écrit en base avant « Enregistrer ».
 *   Ticket 025 : si l'accueil l'a déjà calculée ([precalculator]), le résultat s'affiche aussitôt, sans position ni
 *   météo ; sinon (pré-calcul absent, périmé ou en échec) calcul à la demande avec l'indicateur de chargement.
 * - Modifier une séance enregistrée ([editSessionId], ticket 023) : formulaire pré-rempli avec la séance (CA1),
 *   mise à jour sur la même ligne (CA2), horaires conservés ou à recalculer selon le changement (CA3), séances en
 *   cours ou terminées en lecture seule (CA4), suppression confirmée (CA6).
 *
 * Toutes les dépendances sont obligatoires (ticket 091) : les tests passent leurs doubles. [prefill],
 * [intervalsWorkout] et [editSessionId] ne sont pas des dépendances mais le point d'entrée du parcours.
 */
class NewSessionViewModel(
    private val profileRepository: ProfileRepository,
    private val sessionRepository: SessionRepository,
    private val clock: Clock,
    private val prefill: SessionPrefill? = null,
    private val savedState: SavedStateHandle,
    weatherProvider: WeatherProvider,
    locationProvider: CoarseLocationProvider,
    upcomingWorkouts: UpcomingWorkoutsRepository,
    private val intervalsWorkout: PlannedWorkout? = null,
    private val editSessionId: Long? = null,
    /** Ticket 084-g : séance enregistrée ouverte sur son résultat (« Voir les conseils »), pas sur le formulaire. */
    private val editOpensResult: Boolean = false,
    private val precalculator: SessionPrecalculator
) : ViewModel() {
    private val calculator = SessionCalculator()
    private val saveCalculation = SaveSessionCalculation(sessionRepository)

    private val _state = MutableStateFlow(
        NewSessionUiState(
            weatherAvailable = true,
            // Pas de formulaire affiché le temps de lire le profil quand on vient d'une séance de l'accueil.
            autoCalculating = intervalsWorkout != null,
            edit = SessionEditUi(sessionId = editSessionId, loading = editSessionId != null)
        )
    )
    val state: StateFlow<NewSessionUiState> = _state.asStateFlow()

    private val weather =
        SessionWeatherController(weatherProvider, locationProvider, clock, viewModelScope, _state, ::persist)

    /** Ticket 085-d1 : saisie, calcul et enregistrement d'un triathlon. */
    private val triathlon = TriathlonController(_state, sessionRepository, clock, ::persist)

    /** Pas de choix Intervals.icu en modification d'une séance enregistrée (ticket 023). */
    private val intervalsList = if (editSessionId == null) {
        IntervalsListController(
            upcomingWorkouts,
            viewModelScope,
            _state,
            sessionRepository.savedIntervalsSessions(clock),
            profileRepository.profile
        )
    } else {
        null
    }

    /** Ticket 036 : séances de la liste « Choisir une séance Intervals.icu », calculées comme sur l'accueil. */
    val upcoming: StateFlow<UpcomingUi> = intervalsList?.upcoming ?: MutableStateFlow(UpcomingUi()).asStateFlow()

    /** Jour courant de l'horloge du parcours : regroupement par jour de la liste Intervals.icu (ticket 036). */
    val today: LocalDate get() = LocalDate.now(clock)

    /** « Calculer » en attente de la météo (BUG-054) : annulé par le retour. */
    private var calculationJob: Job? = null

    // Déclaré avant `init` : le profil peut être reçu (et la lecture lancée) pendant l'initialisation.
    private var editLoadStarted = false

    init {
        viewModelScope.launch {
            profileRepository.profile.collect { profile -> onProfile(profile) }
        }
        intervalsList?.start()
    }

    private fun onProfile(profile: UserProfile) {
        val current = _state.value
        if (current.form == null) {
            // Séance à modifier en cours de lecture, ou introuvable / en lecture seule : pas de formulaire par défaut.
            if ((current.edit.loading && editLoadStarted) || current.edit.unavailable != null) {
                _state.update { it.copy(profile = profile) }
            } else {
                restoreOrCreate(profile)
            }
            return
        }
        // Profil modifié pendant la saisie : garder un mode d'intensité disponible (FTP retirée, R13).
        val form = current.form.withSport(current.form.sport, profile.ftpW != null)
        _state.update { it.copy(profile = profile, form = form) }
        triathlon.onProfile(profile.ftpW != null)
        persist()
    }

    private fun decodeForm(json: String): SessionForm? =
        runCatching { PersistenceJson.decodeFromString(SessionForm.serializer(), json) }.getOrNull()

    private fun restoreOrCreate(profile: UserProfile) {
        val restored = savedState.get<String>(KEY_FORM)?.let(::decodeForm)
        val record = savedState.get<String>(KEY_RECORD)?.let {
            runCatching { PersistenceJson.decodeFromString(SavedSessionRecord.serializer(), it) }.getOrNull()
        }
        if (restored == null && editSessionId != null) {
            // Ticket 023 : formulaire pré-rempli avec la séance enregistrée, lue en base.
            _state.update { it.copy(profile = profile) }
            loadForEdit(editSessionId)
            return
        }
        val now = clock.instant()
        val form = restored ?: SessionForm.initial(profile, now, clock.zone).let { initial ->
            prefill?.let { initial.prefilled(it, profile, now, clock.zone) } ?: initial
        }
        val triathlonForm = savedState.get<String>(KEY_TRIATHLON)?.let(::decodeTriathlon)
        _state.update {
            it.copy(
                profile = profile,
                form = form,
                savedRecord = record,
                // Ticket 085-d1 : triathlon en cours de saisie restauré (saisie, référence, séance enregistrée).
                triathlon = triathlonForm?.let { tri ->
                    TriathlonUi(
                        form = tri,
                        pristine = savedState.get<String>(KEY_TRIATHLON_PRISTINE)?.let(::decodeTriathlon) ?: tri,
                        savedRecord = savedState.get<String>(KEY_TRIATHLON_RECORD)?.let(::decodeTriathlonRecord)
                    )
                },
                parkedTriathlon = savedState.get<String>(KEY_TRIATHLON_PARKED)?.let(::decodeTriathlon),
                pristineForm = savedState.get<String>(KEY_PRISTINE)?.let(::decodeForm) ?: form,
                openedOnResult = savedState.get<Boolean>(KEY_OPENED_ON_RESULT) == true,
                autoCalculating = false,
                edit = it.edit.copy(
                    loading = false,
                    scheduleReset = savedState.get<Boolean>(KEY_SCHEDULE_RESET) == true,
                    confirmScheduleReset = savedState.get<Boolean>(KEY_CONFIRM_RESET) == true,
                    confirmDelete = savedState.get<Boolean>(KEY_CONFIRM_DELETE) == true
                )
            )
        }
        val step = savedState.get<String>(KEY_STEP)?.let { name -> SessionStep.entries.firstOrNull { it.name == name } }
        if (restored != null && step != null && step != SessionStep.FORM) {
            // Restauration après la mort du processus : recalcul silencieux du résultat affiché.
            calculate(silent = true)
            if (_state.value.hasResult) _state.update { it.copy(step = step) }
        }
        persist()
        if (restored == null) intervalsWorkout?.let(::openFromHome)
    }

    /**
     * Ticket 023 (CA1, CA4) : lit la séance ; modifiable ⇒ formulaire pré-rempli avec toutes ses valeurs, et la séance
     * enregistrée devient la référence (« Séance enregistrée » tant que rien ne change, puis « Mettre à jour »).
     */
    private fun loadForEdit(sessionId: Long) {
        if (editLoadStarted) return
        editLoadStarted = true
        viewModelScope.launch {
            val session = sessionRepository.get(sessionId)
            if (session == null || !session.editable) {
                val reason = if (session == null) EditUnavailable.NOT_FOUND else EditUnavailable.READ_ONLY
                _state.update { it.copy(edit = it.edit.copy(loading = false, unavailable = reason)) }
                return@launch
            }
            val profile = _state.value.profile
            // Ticket 085-d1 : un triathlon se rouvre en triathlon (saisie, distances des segments, même résultat).
            if (session.format == StoredSessionFormat.MULTISPORT) {
                loadTriathlonForEdit(session)
                return@launch
            }
            val form = SessionEditing.formOf(session, profile.ftpW != null, clock.instant(), clock.zone)
            val record = SavedSessionRecord(session.id, session.storedRequest(), session.plannedStartAt)
            _state.update {
                it.copy(form = form, pristineForm = form, savedRecord = record, edit = it.edit.copy(loading = false))
            }
            if (editOpensResult) {
                // Ticket 084-g : « Voir les conseils » ⇒ résultat de la séance ; le retour quitte le parcours.
                calculate(silent = false)
                _state.update { it.copy(openedOnResult = it.step == SessionStep.RESULT) }
            }
            persist()
        }
    }

    /**
     * Ticket 085-d1 : triathlon enregistré rouvert (modification, « Voir les conseils ») : même saisie (distances lues
     * dans `session_segment`) et résultat **recalculé** ; la séance enregistrée devient la référence (« Séance
     * enregistrée » tant que rien ne change). Saisie illisible : lecture seule.
     */
    private suspend fun loadTriathlonForEdit(session: app.fuel.data.db.entity.SessionEntity) {
        val request = session.storedMultisportRequestOrNull()
        if (request == null) {
            _state.update { it.copy(edit = it.edit.copy(loading = false, unavailable = EditUnavailable.READ_ONLY)) }
            return
        }
        val segments = sessionRepository.segments(session.id)
        val (host, tri) =
            TriathlonController.formsOf(session, request, segments, _state.value.hasFtp, clock)
        _state.update {
            it.copy(
                form = host,
                pristineForm = host,
                triathlon = TriathlonUi(
                    form = tri,
                    pristine = tri,
                    savedRecord = TriathlonController.recordOf(session, request, tri)
                ),
                edit = it.edit.copy(loading = false)
            )
        }
        if (editOpensResult) {
            calculate(silent = false)
            _state.update { it.copy(openedOnResult = it.step == SessionStep.RESULT) }
        }
        persist()
    }

    private fun decodeTriathlon(json: String): TriathlonForm? =
        runCatching { PersistenceJson.decodeFromString(TriathlonForm.serializer(), json) }.getOrNull()

    private fun decodeTriathlonRecord(json: String): SavedTriathlonRecord? =
        runCatching { PersistenceJson.decodeFromString(SavedTriathlonRecord.serializer(), json) }.getOrNull()

    /**
     * Ticket 022 : séance de l'accueil. Données complètes ⇒ météo si la position est déjà autorisée, puis calcul et
     * résultat (CA3) ; sinon formulaire pré-rempli avec le bandeau « Il manque des informations » (CA3c).
     */
    private fun openFromHome(workout: PlannedWorkout) {
        applyWorkout(workout)
        val profile = _state.value.profile
        if (workout.needsInput(profile)) {
            val form = _state.value.form ?: return
            _state.update {
                it.copy(
                    autoCalculating = false,
                    showErrors = true,
                    firstErrorField = form.firstErrorField(emptyList()),
                    errorFocusRequest = it.errorFocusRequest + 1,
                    intervals = it.intervals.copy(incomplete = true),
                    // Pré-remplissage automatique : rien à confirmer en quittant (BUG-029).
                    pristineForm = it.form
                )
            }
            return
        }
        precalculator.get(workout, profile, calculator.parameters)?.let { precomputed ->
            showPrecomputed(precomputed)
            return
        }
        _state.update { it.copy(autoCalculating = true) }
        viewModelScope.launch {
            if (weather.hasPermission()) {
                weather.fetch()
                // Météo récupérée ou échec (valeurs par défaut, signalées sur le résultat) : on calcule.
                weather.awaitIdle()
            }
            calculate(silent = false)
            val onResult = _state.value.step == SessionStep.RESULT
            // Calcul refusé par le moteur : formulaire avec le bandeau « Il manque des informations » (CA3c).
            _state.update {
                it.copy(
                    autoCalculating = false,
                    openedOnResult = onResult,
                    intervals = it.intervals.copy(incomplete = !onResult),
                    pristineForm = it.form
                )
            }
            persist()
        }
    }

    /** Ticket 025 (CA2) : résultat pré-calculé par l'accueil, affiché sans attente. */
    private fun showPrecomputed(precomputed: PrecomputedSession) {
        _state.update {
            it.copy(
                form = precomputed.form,
                pristineForm = precomputed.form,
                calculation = precomputed.calculation,
                calculationStartAtMillis = precomputed.startAtMillis,
                step = SessionStep.RESULT,
                openedOnResult = true,
                autoCalculating = false,
                showErrors = false,
                engineErrors = emptyList(),
                firstErrorField = null
            )
        }
        persist()
    }

    /** « Modifier les paramètres » (CA3b) : formulaire pré-rempli ; le retour du résultat y ramène désormais. */
    fun editParameters() {
        _state.update { it.copy(step = SessionStep.FORM, openedOnResult = false) }
        persist()
        // Retour au formulaire : une prévision périmée peut de nouveau être relancée (BUG-033 CA3).
        weather.refreshOutdated()
    }

    private fun persist() {
        val state = _state.value
        state.form?.let { savedState[KEY_FORM] = PersistenceJson.encodeToString(SessionForm.serializer(), it) }
        state.pristineForm?.let {
            savedState[KEY_PRISTINE] = PersistenceJson.encodeToString(SessionForm.serializer(), it)
        }
        savedState[KEY_STEP] = state.step.name
        savedState[KEY_OPENED_ON_RESULT] = state.openedOnResult
        savedState[KEY_RECORD] = state.savedRecord?.let {
            PersistenceJson.encodeToString(SavedSessionRecord.serializer(), it)
        }
        val tri = state.triathlon
        savedState[KEY_TRIATHLON] = tri?.form?.let { PersistenceJson.encodeToString(TriathlonForm.serializer(), it) }
        savedState[KEY_TRIATHLON_PRISTINE] =
            tri?.pristine?.let { PersistenceJson.encodeToString(TriathlonForm.serializer(), it) }
        savedState[KEY_TRIATHLON_RECORD] =
            tri?.savedRecord?.let { PersistenceJson.encodeToString(SavedTriathlonRecord.serializer(), it) }
        savedState[KEY_TRIATHLON_PARKED] =
            state.parkedTriathlon?.let { PersistenceJson.encodeToString(TriathlonForm.serializer(), it) }
        savedState[KEY_SCHEDULE_RESET] = state.edit.scheduleReset
        savedState[KEY_CONFIRM_RESET] = state.edit.confirmScheduleReset
        savedState[KEY_CONFIRM_DELETE] = state.edit.confirmDelete
    }

    fun edit(transform: (SessionForm) -> SessionForm) {
        // Écran bloqué pendant le calcul (BUG-054) : la saisie ne change plus sous le calcul.
        if (_state.value.calculating) return
        _state.update { state ->
            state.form?.let { state.copy(form = transform(it).dropStalePlannedWork(), engineErrors = emptyList()) }
                ?: state
        }
        persist()
        weather.refreshOutdated()
    }

    /**
     * Choix d'un sport. Triathlon en cours de saisie (ticket 085-d1) : on revient à une séance simple, sauf en
     * modification ou une fois le triathlon enregistré (jamais de changement de forme, maquette § 1.1).
     */
    fun selectSport(sport: Sport) {
        if (!triathlon.leave()) return
        edit { it.withSport(sport, _state.value.hasFtp) }
    }

    // -----------------------------------------------------------------------------------------------------
    // Triathlon (ticket 085-d1) : [TriathlonController], ouvert par la tuile « Triathlon » (ticket 085-d4).
    // -----------------------------------------------------------------------------------------------------

    /** Passe en triathlon ; `false` en modification ou si une séance simple est déjà enregistrée depuis ce parcours. */
    fun selectTriathlon(): Boolean = triathlon.enter()

    /** Format S, M, L, XXL (`null` = « Libre ») ; confirmation si la saisie a été modifiée. */
    fun chooseTriathlonFormat(preset: TriathlonPreset?) = triathlon.chooseFormat(preset)

    fun confirmTriathlonReplace() = triathlon.confirmReplace()

    fun dismissTriathlonReplace() = triathlon.dismissReplace()

    /** Ouvre ou referme un segment (un seul ouvert à la fois). */
    fun toggleTriathlonLeg(leg: MultisportLeg) = triathlon.toggleLeg(leg)

    fun editTriathlonLeg(leg: MultisportLeg, transform: (TriathlonLegForm) -> TriathlonLegForm) {
        triathlon.editLeg(leg, transform)
        weather.refreshOutdated()
    }

    /** Durée de T1 ou T2 (1 à 30 min). */
    fun setTriathlonTransition(leg: MultisportLeg, minutes: Int) {
        triathlon.setTransition(leg, minutes)
        weather.refreshOutdated()
    }

    /**
     * Calcule ; passe au résultat si la saisie est valide, sinon affiche les erreurs et désigne le premier champ.
     *
     * BUG-054 : un seul calcul à la fois. Quand il faut d'abord attendre la météo, [NewSessionUiState.calculating]
     * bloque l'écran jusqu'au résultat ou aux erreurs ; [back] l'annule sans rien enregistrer.
     */
    fun calculate() {
        val current = _state.value
        if (current.calculating || current.autoCalculating || current.form == null) return
        // Décision du porteur (BUG-044) : départ ou durée modifiés ⇒ prévision du nouveau créneau, puis calcul.
        // Une récupération en cours est attendue ; hors ligne, une seule tentative par fenêtre (BUG-045).
        if (current.weather != WeatherFetch.Loading && !weather.needsRefresh()) {
            calculate(silent = false)
            return
        }
        weather.cancelRefresh()
        _state.update { it.copy(calculating = true) }
        calculationJob = viewModelScope.launch {
            try {
                weather.awaitIdle()
                if (weather.needsRefresh()) {
                    weather.startFetch()
                    weather.awaitIdle()
                }
                calculate(silent = false)
            } finally {
                // Fin, erreur ou annulation : l'écran est toujours débloqué, sauf si un calcul plus récent a pris
                // le relais (revue BUG-054).
                if (calculationJob === coroutineContext[Job]) {
                    calculationJob = null
                    _state.update { it.copy(calculating = false) }
                }
            }
        }
    }

    /** Retour pendant le calcul (BUG-054) : plus de résultat ni d'erreur à venir ; rien n'est enregistré. */
    private fun cancelCalculation() {
        calculationJob?.cancel()
        calculationJob = null
        _state.update { it.copy(calculating = false) }
    }

    private fun calculate(silent: Boolean) {
        val state = _state.value
        if (state.triathlon != null) {
            // Passage au résultat : plus de relance météo qui changerait le formulaire en arrière-plan (BUG-046).
            triathlon.calculate(silent) { if (!silent) weather.cancelRefresh() }
            return
        }
        val form = state.form ?: return
        val request = form.toRequest(state.profile)
        val outcome = request?.let(calculator::calculate)
        if (outcome !is SessionOutcome.Success) {
            if (silent) return
            val errors = (outcome as? SessionOutcome.Invalid)?.errors.orEmpty()
            _state.update {
                it.copy(
                    calculating = false,
                    showErrors = true,
                    engineErrors = errors,
                    firstErrorField = form.firstErrorField(errors),
                    errorFocusRequest = it.errorFocusRequest + 1
                )
            }
            return
        }
        // Passage au résultat : plus de relance météo qui changerait le formulaire en arrière-plan (BUG-046).
        if (!silent) weather.cancelRefresh()
        val start = form.startAtMillis(clock.instant(), clock.zone) ?: clock.millis()
        _state.update {
            it.copy(
                // Résultat et déblocage dans la même mise à jour : jamais de formulaire bloqué sur le résultat.
                calculating = false,
                showErrors = false,
                engineErrors = emptyList(),
                firstErrorField = null,
                calculation = outcome.calculation,
                calculationStartAtMillis = start,
                step = if (silent) it.step else SessionStep.RESULT
            )
        }
        persist()
    }

    fun showDetail() {
        _state.update { if (it.hasResult) it.copy(step = SessionStep.DETAIL) else it }
        persist()
    }

    /**
     * Retour dans le parcours ; `false` si on est déjà sur la saisie (l'appelant quitte l'écran). Pendant le calcul
     * (BUG-054), le calcul est d'abord annulé : l'écran est quitté sans résultat ni enregistrement.
     */
    fun back(): Boolean {
        if (_state.value.calculating) cancelCalculation()
        if (_state.value.intervals.listOpen) {
            closeIntervals()
            return true
        }
        val step = _state.value.step
        if (step == SessionStep.FORM) return false
        // Ouvert directement sur le résultat depuis l'accueil (ticket 022) : retour à l'accueil, pas au formulaire.
        if (step == SessionStep.RESULT && _state.value.openedOnResult) return false
        _state.update { it.copy(step = if (step == SessionStep.DETAIL) SessionStep.RESULT else SessionStep.FORM) }
        persist()
        return true
    }

    /**
     * Enregistre la séance calculée ([SaveSessionCalculation]). Déjà enregistrée à l'identique : rien. Besoins
     * modifiés alors que des horaires de prises sont enregistrés ⇒ confirmation
     * ([SessionEditUi.confirmScheduleReset]) avant de les effacer (ticket 023, CA3).
     */
    fun save() = save(confirmed = false)

    /** « Mettre à jour » dans la confirmation : les horaires enregistrés sont effacés, à recalculer. */
    fun confirmScheduleReset() {
        _state.update { it.copy(edit = it.edit.copy(confirmScheduleReset = false)) }
        save(confirmed = true)
    }

    fun dismissScheduleReset() {
        _state.update { it.copy(edit = it.edit.copy(confirmScheduleReset = false)) }
        persist()
    }

    private fun save(confirmed: Boolean) {
        val state = _state.value
        if (state.triathlon != null) {
            viewModelScope.launch { triathlon.save(confirmed) }
            return
        }
        val calculation = state.calculation ?: return
        val form = state.form ?: return
        val start = state.calculationStartAtMillis ?: return
        if (state.saving || state.saveStatus == SaveStatus.SAVED) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val outcome = saveCalculation(
                calculation,
                start,
                form.weatherSource,
                form.origin,
                existing = state.savedRecord,
                editing = state.edit.editing,
                resetConfirmed = confirmed
            )
            _state.update {
                when (outcome) {
                    is SaveSessionCalculation.Outcome.Saved -> it.copy(
                        saving = false,
                        savedRecord = outcome.record,
                        pristineForm = form,
                        edit = it.edit.copy(scheduleReset = it.edit.scheduleReset || outcome.scheduleReset)
                    )

                    SaveSessionCalculation.Outcome.ScheduleResetToConfirm ->
                        it.copy(saving = false, edit = it.edit.copy(confirmScheduleReset = true))

                    is SaveSessionCalculation.Outcome.Unavailable ->
                        it.copy(saving = false, edit = it.edit.copy(unavailable = outcome.reason))
                }
            }
            persist()
        }
    }

    // -----------------------------------------------------------------------------------------------------
    // Suppression d'une séance prévue (ticket 023, CA6)
    // -----------------------------------------------------------------------------------------------------

    /** « Supprimer la séance » : demande confirmation ; seulement pour une séance enregistrée. */
    fun requestDelete() {
        if (_state.value.savedSessionId == null || _state.value.calculating) return
        _state.update { it.copy(edit = it.edit.copy(confirmDelete = true)) }
        persist()
    }

    fun dismissDelete() {
        _state.update { it.copy(edit = it.edit.copy(confirmDelete = false)) }
        persist()
    }

    /** Confirmation : supprime la séance si elle est encore prévue ; sinon (démarrée) lecture seule. */
    fun confirmDelete() {
        val id = _state.value.savedSessionId ?: return
        if (_state.value.edit.deleting) return
        _state.update { it.copy(edit = it.edit.copy(confirmDelete = false, deleting = true)) }
        viewModelScope.launch {
            val deleted = sessionRepository.deletePlanned(id)
            // Échec : supprimée entre-temps (ex. depuis l'accueil, CA7) ou démarrée (CA4).
            val unavailable = when {
                deleted -> null
                sessionRepository.get(id) == null -> EditUnavailable.NOT_FOUND
                else -> EditUnavailable.READ_ONLY
            }
            _state.update {
                it.copy(edit = it.edit.copy(deleting = false, deleted = deleted, unavailable = unavailable))
            }
            persist()
        }
    }

    // -----------------------------------------------------------------------------------------------------
    // Séance planifiée Intervals.icu (ticket 018) : liste dans [IntervalsListController]
    // -----------------------------------------------------------------------------------------------------

    /** « Choisir une séance Intervals.icu » : ouvre la liste des 7 prochains jours ([IntervalsListController.open]). */
    fun openIntervals() {
        intervalsList?.open()
    }

    /** « Réessayer » de la liste (ticket 036, CA3) : requête forcée, comme sur l'accueil. */
    fun refreshIntervals() {
        intervalsList?.refresh()
    }

    fun closeIntervals() {
        intervalsList?.close()
    }

    /**
     * Sélection : nouveau formulaire pré-rempli (sport, départ, durée, intensité, origine `INTERVALS`), modifiable ;
     * puis la météo de l'heure de départ si la position est déjà autorisée (ticket 011).
     */
    fun pickWorkout(workout: PlannedWorkout) {
        applyWorkout(workout)
        if (weather.hasPermission()) weather.fetch()
    }

    /** Pré-remplissage commun à la liste (018) et à l'accueil (022) : même [SessionPrefill], même origine. */
    private fun applyWorkout(workout: PlannedWorkout) {
        val profile = _state.value.profile
        val now = clock.instant()
        val form = SessionForm.initial(profile, now, clock.zone)
            .prefilled(workout.toPrefill(profile, clock.zone), profile, now, clock.zone)
        _state.update {
            it.copy(
                form = form,
                showErrors = false,
                engineErrors = emptyList(),
                weather = WeatherFetch.Idle,
                intervals = it.intervals.copy(listOpen = false, applied = workout, incomplete = false)
            )
        }
        persist()
    }

    /** Profil sans FTP : adopte celle d'Intervals.icu (`icu_ftp`), puis ré-applique la séance (IF utilisable). */
    fun useIntervalsFtp() {
        if (_state.value.calculating) return
        val workout = _state.value.intervals.applied ?: return
        val ftp = workout.ftpWatts ?: return
        viewModelScope.launch {
            val profile = profileRepository.update { it.copy(ftpW = ftp) }
            _state.update { it.copy(profile = profile) }
            pickWorkout(workout)
        }
    }

    // -----------------------------------------------------------------------------------------------------
    // Météo (ticket 011) : [SessionWeatherController]
    // -----------------------------------------------------------------------------------------------------

    /** URL de la source météo, affichée avec l'attribution (CC BY 4.0). */
    val weatherAttributionUrl: String get() = weather.attributionUrl

    /** « Récupérer la météo » ([SessionWeatherController.fetch]), une fois la permission accordée. */
    fun fetchWeather() = weather.fetch()

    /** Permission de localisation refusée : message, saisie manuelle (HYD-2 CA2). */
    fun onLocationPermissionDenied() = weather.onPermissionDenied()

    /** Ferme le message d'échec météo. */
    fun dismissWeatherMessage() = weather.dismissMessage()

    /** BUG-024 : durée ou intensité modifiée après un pré-remplissage ⇒ le travail prévu est effacé. */
    private fun SessionForm.dropStalePlannedWork(): SessionForm = if (plannedWorkJoules != null &&
        plannedWorkJoulesInUse == null
    ) {
        copy(plannedWorkJoules = null, blocksAveragePowerWatts = null, plannedWorkBasis = null)
    } else {
        this
    }

    private companion object {
        const val KEY_FORM = NEW_SESSION_FORM_KEY
        const val KEY_PRISTINE = "new_session_pristine_form"
        const val KEY_STEP = "new_session_step"
        const val KEY_RECORD = "new_session_saved_record"
        const val KEY_OPENED_ON_RESULT = "new_session_opened_on_result"
        const val KEY_SCHEDULE_RESET = "new_session_schedule_reset"
        const val KEY_CONFIRM_RESET = "new_session_confirm_schedule_reset"
        const val KEY_CONFIRM_DELETE = "new_session_confirm_delete"
        const val KEY_TRIATHLON = "new_session_triathlon"
        const val KEY_TRIATHLON_PRISTINE = "new_session_triathlon_pristine"
        const val KEY_TRIATHLON_RECORD = "new_session_triathlon_record"
        const val KEY_TRIATHLON_PARKED = "new_session_triathlon_parked"
    }
}

/** Clé de la saisie dans le `SavedStateHandle` : sa présence signale un parcours restauré (ticket 022). */
const val NEW_SESSION_FORM_KEY: String = "new_session_form"
