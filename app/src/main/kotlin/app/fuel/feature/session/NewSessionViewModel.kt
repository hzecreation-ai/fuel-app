package app.fuel.feature.session

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.SessionUpdateResult
import app.fuel.data.model.Sport
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.InputError
import app.fuel.feature.home.UpcomingUi
import app.fuel.feature.home.UpcomingWorkoutsRepository
import app.fuel.feature.home.savedIntervalsSessions
import app.fuel.feature.home.ui
import app.fuel.feature.session.SessionForm.Companion.prefilled
import app.fuel.location.CoarseLocationProvider
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** Écran affiché dans le parcours « Nouvelle séance ». */
enum class SessionStep { FORM, RESULT, DETAIL }

/** Séance déjà enregistrée depuis ce parcours (BUG-014) : ce qui a été enregistré, et sous quel identifiant. */
@Serializable
data class SavedSessionRecord(val id: Long, val request: SessionRequest, val startAtMillis: Long)

/** État du bouton d'enregistrement du résultat affiché. */
enum class SaveStatus {
    /** Rien d'enregistré depuis ce parcours : « Enregistrer la séance ». */
    NEW,

    /** Le résultat affiché est exactement la séance enregistrée : « Séance enregistrée » (désactivé). */
    SAVED,

    /** Une séance a été enregistrée, puis la saisie a changé : « Mettre à jour la séance » (même identifiant). */
    CHANGED
}

/** Séance à modifier introuvable ou en lecture seule (ticket 023, CA4). */
enum class EditUnavailable { NOT_FOUND, READ_ONLY }

/**
 * Modification d'une séance enregistrée (ticket 023).
 *
 * @property sessionId séance ouverte par « Modifier la séance » de l'accueil (`null` : parcours « Nouvelle séance »).
 * @property loading lecture de la séance en cours (formulaire pas encore pré-rempli).
 * @property confirmScheduleReset les besoins changent alors que des horaires de prises sont enregistrés : confirmation
 * demandée avant de les effacer (CA3).
 * @property scheduleReset horaires effacés par la dernière mise à jour : à recalculer (message sur le résultat).
 * @property confirmDelete confirmation de « Supprimer la séance » affichée (CA6).
 * @property deleted séance supprimée : l'écran quitte le parcours.
 */
data class SessionEditUi(
    val sessionId: Long? = null,
    val loading: Boolean = false,
    val unavailable: EditUnavailable? = null,
    val confirmScheduleReset: Boolean = false,
    val scheduleReset: Boolean = false,
    val confirmDelete: Boolean = false,
    val deleting: Boolean = false,
    val deleted: Boolean = false
) {
    val editing: Boolean get() = sessionId != null
}

/**
 * @property form `null` tant que le profil n'est pas lu.
 * @property showErrors erreurs de format affichées (après un premier « Calculer »).
 * @property engineErrors erreurs renvoyées par le moteur au dernier calcul.
 * @property errorFocusRequest incrémenté à chaque « Calculer » refusé : l'écran défile alors jusqu'à
 * [firstErrorField] et lui donne le focus (BUG-016).
 * @property calculation dernier résultat (écrans Résultat et Détail).
 * @property calculationStartAtMillis départ (epoch ms) du résultat affiché.
 * @property savedRecord séance enregistrée depuis ce parcours, s'il y en a une.
 * @property weather état de « Récupérer la météo » (ticket 011) ; non sauvegardé (rien à restaurer).
 * @property weatherAvailable bouton météo proposé (fournisseur et localisation branchés).
 * @property autoCalculating calcul direct d'une séance Intervals.icu en cours (météo puis calcul, ticket 022).
 * @property calculating « Calculer » en cours (attente de la météo puis calcul, BUG-054) : écran bloqué, bouton
 * remplacé par l'indicateur de chargement. Non sauvegardé : après la mort du processus, l'écran n'est jamais bloqué.
 * @property pristineForm saisie de référence (ouverture ou dernier enregistrement) pour [hasUnsavedChanges].
 * @property openedOnResult parcours ouvert directement sur le résultat (ticket 022, CA3) : le retour depuis le
 * résultat quitte le parcours, tant que « Modifier les paramètres » n'a pas été utilisé.
 */
data class NewSessionUiState(
    val profile: UserProfile = UserProfile(),
    val form: SessionForm? = null,
    val step: SessionStep = SessionStep.FORM,
    val showErrors: Boolean = false,
    val engineErrors: List<InputError> = emptyList(),
    val errorFocusRequest: Int = 0,
    val firstErrorField: SessionField? = null,
    val calculation: SessionCalculation? = null,
    val calculationStartAtMillis: Long? = null,
    val saving: Boolean = false,
    val savedRecord: SavedSessionRecord? = null,
    val weather: WeatherFetch = WeatherFetch.Idle,
    val weatherAvailable: Boolean = false,
    val intervals: IntervalsUi = IntervalsUi(),
    val autoCalculating: Boolean = false,
    val calculating: Boolean = false,
    val openedOnResult: Boolean = false,
    val edit: SessionEditUi = SessionEditUi(),
    val pristineForm: SessionForm? = null
) {
    val hasFtp: Boolean get() = profile.ftpW != null

    /**
     * Modifications non enregistrées (BUG-029) : saisie différente de celle d'ouverture ou du dernier
     * enregistrement, ou résultat recalculé non enregistré.
     */
    val hasUnsavedChanges: Boolean
        get() = form != null && edit.unavailable == null && !edit.deleted &&
            (form != pristineForm || saveStatus == SaveStatus.CHANGED)

    val saveStatus: SaveStatus
        get() {
            val record = savedRecord ?: return SaveStatus.NEW
            val same = calculation?.request == record.request && calculationStartAtMillis == record.startAtMillis
            return if (same) SaveStatus.SAVED else SaveStatus.CHANGED
        }
}

/**
 * Parcours « Nouvelle séance » → « Résultat » → « Comment c'est calculé » (ticket 010).
 *
 * - Calcul local, sans réseau (CAL-1 CA5). [prefill] : valeurs pré-remplies (séance Intervals.icu, ticket 018).
 * - Le profil est suivi en continu (une FTP modifiée dans les Réglages est prise en compte, R13).
 * - Survie à la mort du processus (R4) : saisie, étape et séance enregistrée sont gardées dans [savedState] ;
 *   le résultat est recalculé à la restauration (calcul pur et rapide).
 * - Enregistrer deux fois la même séance ne crée pas de doublon ; si la saisie a changé, la séance déjà
 *   enregistrée est **mise à jour** (BUG-014).
 * - Météo (ticket 011) : [fetchWeather] localise l'appareil (approximatif), interroge [weatherProvider] pour
 *   l'heure de départ et remplit le formulaire via [SessionForm.withWeather] (source `AUTO`). Les coordonnées
 *   restent des variables locales : ni état, ni [savedState], ni base (HYD-2 CA3). Un échec n'efface rien.
 * - Séance choisie sur l'accueil ([intervalsWorkout], ticket 022) : même pré-remplissage que la liste du 018, puis
 *   météo (si la position est déjà autorisée) et **calcul direct** : le parcours s'ouvre sur le résultat (CA3). Si
 *   une donnée indispensable manque ([needsInput]), il s'ouvre sur le formulaire, champs à compléter signalés (CA3c).
 *   Seul le formulaire (sans la clé) est gardé dans [savedState] ; rien n'est écrit en base avant « Enregistrer ».
 *   Ticket 025 : si l'accueil l'a déjà calculée ([precalculator]), le résultat s'affiche aussitôt, sans position ni
 *   météo ; sinon (pré-calcul absent, périmé ou en échec) calcul à la demande avec l'indicateur de chargement.
 * - Modifier une séance enregistrée ([editSessionId], ticket 023) : formulaire pré-rempli avec la séance (CA1),
 *   mise à jour sur la même ligne (CA2), horaires conservés ou à recalculer selon le changement (CA3), séances en
 *   cours ou terminées en lecture seule (CA4), suppression confirmée (CA6).
 */
class NewSessionViewModel(
    private val profileRepository: ProfileRepository,
    private val sessionRepository: SessionRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val prefill: SessionPrefill? = null,
    private val calculator: SessionCalculator = SessionCalculator(),
    private val savedState: SavedStateHandle,
    private val weatherProvider: WeatherProvider? = null,
    private val locationProvider: CoarseLocationProvider? = null,
    private val upcomingWorkouts: UpcomingWorkoutsRepository? = null,
    private val intervalsWorkout: PlannedWorkout? = null,
    private val editSessionId: Long? = null,
    private val precalculator: SessionPrecalculator? = null
) : ViewModel() {
    private val _state = MutableStateFlow(
        NewSessionUiState(
            weatherAvailable = weatherProvider != null && locationProvider != null,
            // Pas de formulaire affiché le temps de lire le profil quand on vient d'une séance de l'accueil.
            autoCalculating = intervalsWorkout != null,
            edit = SessionEditUi(sessionId = editSessionId, loading = editSessionId != null)
        )
    )
    val state: StateFlow<NewSessionUiState> = _state.asStateFlow()

    /**
     * Ticket 036 : séances de la liste « Choisir une séance Intervals.icu », calculées comme sur l'accueil (même cache
     * mémoire, mêmes pastilles « Enregistrée » / « Terminée » / « À compléter », mêmes états d'erreur et de connexion).
     */
    val upcoming: StateFlow<UpcomingUi> = (
        upcomingWorkouts?.ui(sessionRepository.savedIntervalsSessions(clock), profileRepository.profile)
            ?: flowOf(UpcomingUi())
        ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UpcomingUi())

    /** Jour courant de l'horloge du parcours : regroupement par jour de la liste Intervals.icu (ticket 036). */
    val today: LocalDate get() = LocalDate.now(clock)

    /** Relance de la météo après un changement de départ ou de durée (BUG-033 CA3). */
    private var weatherRefresh: Job? = null

    /** « Calculer » en attente de la météo (BUG-054) : annulé par le retour. */
    private var calculationJob: Job? = null

    /** Fenêtre (départ + durée) de la dernière récupération tentée (BUG-045). */
    private var lastFetchWindowKey: String? = null

    // Déclaré avant `init` : le profil peut être reçu (et la lecture lancée) pendant l'initialisation.
    private var editLoadStarted = false

    init {
        viewModelScope.launch {
            profileRepository.profile.collect { profile -> onProfile(profile) }
        }
        upcomingWorkouts?.let { source ->
            viewModelScope.launch {
                source.connected.collect { connected ->
                    _state.update { it.copy(intervals = it.intervals.copy(available = connected)) }
                }
            }
        }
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
        _state.update {
            it.copy(
                profile = profile,
                form = form,
                savedRecord = record,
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
            if (_state.value.calculation != null) _state.update { it.copy(step = step) }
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
            val form = SessionEditing.formOf(session, profile.ftpW != null, clock.instant(), clock.zone)
            val record = SavedSessionRecord(session.id, SessionEditing.storedRequest(session), session.plannedStartAt)
            _state.update {
                it.copy(form = form, pristineForm = form, savedRecord = record, edit = it.edit.copy(loading = false))
            }
            persist()
        }
    }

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
        precalculator?.get(workout, profile, calculator.parameters)?.let { precomputed ->
            showPrecomputed(precomputed)
            return
        }
        _state.update { it.copy(autoCalculating = true) }
        viewModelScope.launch {
            if (locationProvider?.hasPermission() == true) {
                fetchWeather()
                // Météo récupérée ou échec (valeurs par défaut, signalées sur le résultat) : on calcule.
                _state.first { it.weather != WeatherFetch.Loading }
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
        refreshOutdatedForecast()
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
        refreshOutdatedForecast()
    }

    fun selectSport(sport: Sport) = edit { it.withSport(sport, _state.value.hasFtp) }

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
        if (current.weather != WeatherFetch.Loading && !needsWeatherRefresh()) {
            calculate(silent = false)
            return
        }
        weatherRefresh?.cancel()
        weatherRefresh = null
        _state.update { it.copy(calculating = true) }
        calculationJob = viewModelScope.launch {
            try {
                _state.first { it.weather != WeatherFetch.Loading }
                if (needsWeatherRefresh()) {
                    startWeatherFetch()
                    _state.first { it.weather != WeatherFetch.Loading }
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
        if (!silent) {
            // Passage au résultat : plus de relance météo qui changerait le formulaire en arrière-plan (BUG-046).
            weatherRefresh?.cancel()
            weatherRefresh = null
        }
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
        _state.update { if (it.calculation != null) it.copy(step = SessionStep.DETAIL) else it }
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
     * Enregistre la séance calculée (statut `PLANNED`, instantané complet). Déjà enregistrée à l'identique :
     * rien. Enregistrée puis modifiée : mise à jour de la même séance (pas de doublon, BUG-014, ticket 023 CA2).
     *
     * Ticket 023, CA3 : départ seul modifié ⇒ plan et horaires conservés (décalages relatifs inchangés). Besoins
     * modifiés alors que des horaires de prises sont enregistrés ⇒ confirmation ([SessionEditUi.confirmScheduleReset])
     * avant de les effacer ; le plan est toujours conservé (réévalué par « Composer le ravito »).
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
        val calculation = state.calculation ?: return
        val form = state.form ?: return
        val start = state.calculationStartAtMillis ?: return
        if (state.saving || state.saveStatus == SaveStatus.SAVED) return
        val existing = state.savedRecord
        val weather: WeatherSource = form.weatherSource
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val entity = calculation.toSessionEntity(start, weather, form.origin)
            val record = SavedSessionRecord(0, calculation.request, start)
            if (existing == null) {
                val id = sessionRepository.create(entity)
                _state.update { it.copy(saving = false, savedRecord = record.copy(id = id), pristineForm = form) }
                persist()
                return@launch
            }
            val targetsChanged = SessionEditing.changeOf(existing, calculation.request, start) == SessionChange.TARGETS
            val reset = targetsChanged && hasPendingIntakes(existing.id)
            if (reset && !confirmed) {
                _state.update { it.copy(saving = false, edit = it.edit.copy(confirmScheduleReset = true)) }
                persist()
                return@launch
            }
            when (sessionRepository.updateCalculation(existing.id, entity, resetSchedule = reset)) {
                SessionUpdateResult.UPDATED -> _state.update {
                    it.copy(
                        saving = false,
                        savedRecord = record.copy(id = existing.id),
                        pristineForm = form,
                        edit = it.edit.copy(scheduleReset = it.edit.scheduleReset || reset)
                    )
                }

                // Supprimée entre-temps : parcours « Nouvelle séance » ⇒ nouvelle séance ; modification ⇒ message.
                SessionUpdateResult.NOT_FOUND -> if (state.edit.editing) {
                    _state.update {
                        it.copy(saving = false, edit = it.edit.copy(unavailable = EditUnavailable.NOT_FOUND))
                    }
                } else {
                    val id = sessionRepository.create(entity)
                    _state.update { it.copy(saving = false, savedRecord = record.copy(id = id), pristineForm = form) }
                }

                // Démarrée entre-temps (CA4) : lecture seule.
                SessionUpdateResult.NOT_EDITABLE -> _state.update {
                    it.copy(saving = false, edit = it.edit.copy(unavailable = EditUnavailable.READ_ONLY))
                }
            }
            persist()
        }
    }

    private suspend fun hasPendingIntakes(sessionId: Long): Boolean =
        sessionRepository.getDetails(sessionId)?.intakes.orEmpty().any { it.status == IntakeStatus.PENDING }

    // -----------------------------------------------------------------------------------------------------
    // Suppression d'une séance prévue (ticket 023, CA6)
    // -----------------------------------------------------------------------------------------------------

    /** « Supprimer la séance » : demande confirmation ; seulement pour une séance enregistrée. */
    fun requestDelete() {
        if (_state.value.savedRecord == null || _state.value.calculating) return
        _state.update { it.copy(edit = it.edit.copy(confirmDelete = true)) }
        persist()
    }

    fun dismissDelete() {
        _state.update { it.copy(edit = it.edit.copy(confirmDelete = false)) }
        persist()
    }

    /** Confirmation : supprime la séance si elle est encore prévue ; sinon (démarrée) lecture seule. */
    fun confirmDelete() {
        val id = _state.value.savedRecord?.id ?: return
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
    // Séance planifiée Intervals.icu (ticket 018)
    // -----------------------------------------------------------------------------------------------------

    /**
     * « Choisir une séance Intervals.icu » : ouvre la liste des 7 prochains jours. Même règle que l'accueil (022, CA6) :
     * la liste déjà reçue s'affiche aussitôt, et une requête part seulement si la précédente date d'au moins 1 min.
     */
    fun openIntervals() {
        val repository = upcomingWorkouts ?: return
        if (_state.value.calculating) return
        _state.update { it.copy(intervals = it.intervals.copy(listOpen = true)) }
        viewModelScope.launch { repository.refresh(force = false) }
    }

    /** « Réessayer » de la liste (ticket 036, CA3) : requête forcée, comme sur l'accueil. */
    fun refreshIntervals() {
        val repository = upcomingWorkouts ?: return
        viewModelScope.launch { repository.refresh(force = true) }
    }

    fun closeIntervals() = _state.update { it.copy(intervals = it.intervals.copy(listOpen = false)) }

    /**
     * Sélection : nouveau formulaire pré-rempli (sport, départ, durée, intensité, origine `INTERVALS`), modifiable ;
     * puis la météo de l'heure de départ si la position est déjà autorisée (ticket 011).
     */
    fun pickWorkout(workout: PlannedWorkout) {
        applyWorkout(workout)
        if (locationProvider?.hasPermission() == true) fetchWeather()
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

    /** URL de la source météo, affichée avec l'attribution (CC BY 4.0). */
    val weatherAttributionUrl: String? get() = weatherProvider?.attributionUrl

    /**
     * « Récupérer la météo » : à appeler une fois la permission de localisation approximative accordée
     * (sinon [onLocationPermissionDenied]). Sans effet pendant un chargement, ni pendant le calcul (BUG-054).
     */
    fun fetchWeather() {
        if (_state.value.calculating) return
        startWeatherFetch()
    }

    private fun startWeatherFetch() {
        val provider = weatherProvider ?: return
        val location = locationProvider ?: return
        val form = _state.value.form ?: return
        if (_state.value.weather == WeatherFetch.Loading) return
        val startMillis = form.startAtMillis(clock.instant(), clock.zone)
        if (startMillis == null) {
            failWeather(WeatherFailure.START_TIME_NEEDED)
            return
        }
        val startAt = Instant.ofEpochMilli(startMillis)
        // Fenêtre tentée : pas de nouvelle relance automatique tant qu'elle ne change pas (BUG-045).
        lastFetchWindowKey = form.weatherWindowKey
        // Toute la fenêtre départ → fin, pas une seule heure (BUG-033 CA2).
        val endMillis = form.endAtMillis(startMillis)
        val duration = Duration.ofMillis(endMillis - startMillis)
        // Horizon vérifié avant la position : pas d'attente inutile (R7), message propre au départ passé (BUG-022),
        // séance surtout au-delà de l'horizon (BUG-047).
        WeatherFailure.of(provider.coverage(startAt, duration))?.let {
            failWeather(it)
            return
        }
        if (!location.hasPermission()) {
            failWeather(WeatherFailure.PERMISSION_DENIED)
            return
        }
        val launchedFor = form.weatherFetchKey
        _state.update { it.copy(weather = WeatherFetch.Loading) }
        viewModelScope.launch {
            val here = location.current()
            if (here == null) {
                failWeather(WeatherFailure.NO_LOCATION)
                return@launch
            }
            when (val result = provider.forecastFor(here.latitude, here.longitude, startAt, duration)) {
                is NetworkResult.Success -> applyForecast(result.value, launchedFor, startMillis, endMillis)
                is NetworkResult.Failure -> failWeather(WeatherFailure.of(result.error))
            }
        }
    }

    /**
     * Départ ou durée modifiés après une prévision ou pendant une récupération (BUG-033 CA3) : nouvelle
     * récupération après une courte pause de saisie, si la position est déjà autorisée (aucune boîte de dialogue) ;
     * sinon le message « Départ modifié » (BUG-019) reste affiché. Revenir à la fenêtre d'origine annule la relance.
     * - Une seule tentative par fenêtre : hors ligne, les autres saisies ne relancent rien (BUG-045).
     * - Jamais par-dessus une météo saisie à la main, ni une fois le résultat affiché (BUG-046).
     */
    private fun refreshOutdatedForecast() {
        weatherRefresh?.cancel()
        weatherRefresh = null
        if (!needsWeatherRefresh()) return
        weatherRefresh = viewModelScope.launch {
            delay(WEATHER_REFRESH_DELAY_MS)
            _state.first { it.weather != WeatherFetch.Loading }
            if (needsWeatherRefresh()) fetchWeather()
        }
    }

    private fun needsWeatherRefresh(): Boolean {
        val state = _state.value
        val form = state.form ?: return false
        if (weatherProvider == null || locationProvider?.hasPermission() != true) return false
        if (state.step != SessionStep.FORM) return false
        // Valeurs venues de la prévision, ou encore vides : rien de saisi à la main à écraser.
        val fromForecast = form.weatherFromForecast ||
            (form.temperatureText.isBlank() && form.humidityText.isBlank())
        // Fenêtre de la dernière tentative ; à défaut (séance rouverte), celle de la prévision enregistrée.
        val lastWindow = lastFetchWindowKey ?: form.forecastDeparture.takeIf { form.weatherFromForecast }
        return fromForecast && lastWindow != null && lastWindow != form.weatherWindowKey &&
            form.startAtMillis(clock.instant(), clock.zone) != null
    }

    /**
     * Applique la prévision seulement si ni la météo ni le départ n'ont changé depuis le lancement (BUG-020) :
     * une saisie faite pendant le chargement l'emporte ; un départ modifié demande une nouvelle récupération.
     */
    private fun applyForecast(forecast: WeatherForecast, launchedFor: String, startMillis: Long, endMillis: Long) {
        val form = _state.value.form ?: return
        // Résultat déjà affiché : le formulaire ne change plus en arrière-plan (BUG-046).
        if (_state.value.step != SessionStep.FORM) {
            _state.update { it.copy(weather = WeatherFetch.Idle) }
            return
        }
        if (form.weatherFetchKey != launchedFor) {
            val launchedWindow = launchedFor.substringBefore('|')
            val failure = when {
                form.weatherWindowKey == launchedWindow -> null

                // Seule la durée a changé : message propre (R2).
                form.departureKey == SessionForm.departureOf(launchedWindow) -> WeatherFailure.DURATION_CHANGED

                else -> WeatherFailure.DEPARTURE_CHANGED
            }
            _state.update { it.copy(weather = failure?.let(WeatherFetch::Failed) ?: WeatherFetch.Idle) }
            return
        }
        _state.update { state ->
            state.copy(
                form = state.form?.withForecast(forecast, startMillis, endMillis),
                engineErrors = emptyList(),
                weather = WeatherFetch.Idle
            )
        }
        persist()
    }

    /** Permission de localisation refusée : message, saisie manuelle (HYD-2 CA2). */
    fun onLocationPermissionDenied() = failWeather(WeatherFailure.PERMISSION_DENIED)

    /** Ferme le message d'échec météo. */
    fun dismissWeatherMessage() = _state.update { it.copy(weather = WeatherFetch.Idle) }

    private fun failWeather(failure: WeatherFailure) = _state.update { it.copy(weather = WeatherFetch.Failed(failure)) }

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

        /** Pause de saisie avant de relancer la météo (évite une requête par chiffre tapé, BUG-033). */
        const val WEATHER_REFRESH_DELAY_MS = 1_500L
        const val STOP_TIMEOUT_MS = 5_000L
        const val KEY_PRISTINE = "new_session_pristine_form"
        const val KEY_STEP = "new_session_step"
        const val KEY_RECORD = "new_session_saved_record"
        const val KEY_OPENED_ON_RESULT = "new_session_opened_on_result"
        const val KEY_SCHEDULE_RESET = "new_session_schedule_reset"
        const val KEY_CONFIRM_RESET = "new_session_confirm_schedule_reset"
        const val KEY_CONFIRM_DELETE = "new_session_confirm_delete"
    }
}

/** Clé de la saisie dans le `SavedStateHandle` : sa présence signale un parcours restauré (ticket 022). */
const val NEW_SESSION_FORM_KEY: String = "new_session_form"
