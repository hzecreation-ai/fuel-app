package app.fuel.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.FuelingPlanOps
import app.fuel.domain.SavedIntervalsSession
import app.fuel.domain.SavedSessionIntakes
import app.fuel.domain.SessionPrecalculator
import app.fuel.domain.hasSavedSchedule
import app.fuel.domain.needsInput
import app.fuel.domain.savedIntervalsSessions
import app.fuel.network.intervals.IntervalsClient
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.repository.UpcomingError
import app.fuel.repository.UpcomingWorkoutsRepository
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Accueil (tickets 013 et 022) :
 * - séances prévues à venir (statut `PLANNED`, départ depuis le début de la journée **courante** : le jour est
 *   recalculé à chaque abonnement, revue M9), les plus proches d'abord, avec l'état de leur plan et leur origine ;
 * - modèles de ravito, point de départ de « Nouvelle séance avec ce modèle » (RAV-2 CA3) ;
 * - séances planifiées Intervals.icu des 7 prochains jours ([upcoming], ticket 022), chargées par [onStart]
 *   (ouverture et retour au premier plan, au plus une requête par minute) et [refresh] (forcé).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val sessionRepository: SessionRepository,
    templateRepository: PlanTemplateRepository,
    private val clock: Clock,
    private val upcomingRepository: UpcomingWorkoutsRepository? = null,
    private val profileRepository: ProfileRepository? = null,
    private val precalculator: SessionPrecalculator? = null
) : ViewModel() {
    // Jour courant calculé à chaque abonnement (revue M9) : l'accueil revenu au premier plan (abonnement relancé
    // par `collectAsStateWithLifecycle` + `WhileSubscribed`) repart du bon jour, même après minuit. Pas de minuterie
    // permanente (elle empêcherait les tests Compose d'atteindre l'inactivité).
    private val startOfDay: Flow<Long> = flow {
        emit(LocalDate.now(clock).atStartOfDay(clock.zone).toInstant().toEpochMilli())
    }

    val planned: StateFlow<List<PlannedSession>> = startOfDay
        .flatMapLatest { fromMs -> sessionRepository.sessions(fromMs = fromMs) }
        .map { list -> list.filter { it.status == SessionStatus.PLANNED }.sortedBy { it.plannedStartAt }.take(MAX) }
        .flatMapLatest(::withDetails)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** Séances avec l'état de leur plan (ravito, horaires, prises), lu dans leurs détails. */
    private fun withDetails(sessions: List<SessionEntity>): Flow<List<PlannedSession>> = if (sessions.isEmpty()) {
        flowOf(emptyList())
    } else {
        combine(
            sessions.map { session ->
                sessionRepository.details(session.id)
                    .map { details ->
                        val hasPlan = details?.items?.isNotEmpty() == true
                        // Ticket 040 : même règle que l'écran Horaires (plan de boissons seules : rythme).
                        val hasSchedule = hasPlan && details != null && runCatching {
                            hasSavedSchedule(details, FuelingPlanOps.fromSession(details.items))
                        }.getOrDefault(details.intakes.isNotEmpty())
                        // Ticket 084-f (CA6) / 084-g : « rien pendant » et conseils d'après le calcul refait.
                        val outlook = SavedSessionIntakes.outlook(session)
                        PlannedSession(
                            session,
                            hasPlan = hasPlan,
                            // Horaires déjà calculés une fois (intervalle connu), puis effacés (ticket 023).
                            scheduleOutdated = hasPlan && !hasSchedule &&
                                details?.session?.intakeIntervalMin != null,
                            hasSchedule = hasSchedule,
                            // Ticket 063 : prises déjà lues avec la séance (aucune requête de plus).
                            intakeCount = details?.intakes?.size ?: 0,
                            plan = details?.items?.let(PlanPreviews::itemsOf).orEmpty(),
                            nothingDuring = outlook.nothingDuring,
                            advice = outlook.advice
                        )
                    }
            }
        ) { it.toList() }
    }

    /**
     * Ticket 082 : jours affichés par « Mes séances » (semaine de la liste et mois du calendrier) et mois à charger
     * depuis Intervals.icu, donnés ensemble par l'écran (ticket 093 : un seul état, plus de champ `@Volatile`).
     * `null` tant que l'écran ne les a pas donnés.
     */
    private val visible = MutableStateFlow<VisibleRange?>(null)

    private val visibleDays: Flow<ClosedRange<LocalDate>?> = visible.map { it?.days }.distinctUntilChanged()

    /**
     * Séances de l'appli des jours affichés (ticket 082), tous jours compris (passés : terminées, interrompues ou pas
     * démarrées), avec l'état de leur plan.
     */
    private val agendaSessions: Flow<List<PlannedSession>> = visibleDays
        .filterNotNull()
        .flatMapLatest { days ->
            sessionRepository.sessions(
                fromMs = days.start.atStartOfDay(clock.zone).toInstant().toEpochMilli(),
                toMs = days.endInclusive.plusDays(1).atStartOfDay(clock.zone).toInstant().toEpochMilli()
            )
        }
        .map { list -> list.filter { it.status in HomeAgendaModel.SHOWN_STATUSES }.sortedBy { it.plannedStartAt } }
        .distinctUntilChanged()
        .flatMapLatest(::withDetails)

    /**
     * Ticket 081 : réglage « Afficher les produits du ravito sur les séances planifiées » (profil), suivi en direct :
     * un changement dans les Réglages s'applique à l'accueil sans redémarrer. Désactivé sans profil ou avant lecture.
     */
    val showPlanProducts: StateFlow<Boolean> = planProductsSetting()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    private fun planProductsSetting(): Flow<Boolean> =
        profileRepository?.profile?.map { it.showPlanProducts }?.distinctUntilChanged() ?: flowOf(false)

    /** Séance en cours ou en pause (ticket 015), affichée en tête de l'accueil (ticket 031, CA2). */
    val active: StateFlow<SessionEntity?> = sessionRepository.sessions()
        .map { list -> list.firstOrNull { it.status == SessionStatus.RUNNING || it.status == SessionStatus.PAUSED } }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val templates: StateFlow<List<PlanTemplateWithItems>> = templateRepository.templates
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /**
     * Séances Intervals.icu déjà enregistrées (tous statuts, depuis aujourd'hui) : id externe → séance locale (CA4).
     *
     * Ticket 105 : un seul abonnement Room, partagé par ses trois lecteurs (vignettes [upcoming], « Mes séances »
     * [agenda] et entrée des passes de pré-calcul du bloc `init`). `shareIn` sans valeur initiale : chaque lecteur
     * attend la première vraie lecture (une table vide d'abord ferait afficher « non enregistrée » un instant et
     * calculer à tort les séances enregistrées) ; `replay = 1` rend la dernière valeur à un lecteur revenu, sans
     * nouvelle requête. Le jour de début est fixé au premier abonnement et gardé tant qu'un lecteur reste abonné (le
     * pré-calcul l'est en permanence) : après minuit, la table contient en plus les séances de la veille, sur-ensemble
     * sans effet visible (la vignette ne montre qu'aujourd'hui à J+6, l'agenda relie les jours affichés par
     * [agendaSessions]).
     */
    private val savedByExternalId: Flow<Map<String, SavedIntervalsSession>> =
        sessionRepository.savedIntervalsSessions(clock)
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), replay = 1)

    // Même calcul que la liste « Choisir une séance Intervals.icu » de Nouvelle séance (ticket 036).
    val upcoming: StateFlow<UpcomingUi> = (
        upcomingRepository?.ui(savedByExternalId, profileRepository?.profile ?: flowOf(UserProfile()))
            ?: flowOf(UpcomingUi())
        ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UpcomingUi())

    /**
     * « Mes séances » (ticket 082) : séances de l'appli et séances Intervals.icu des jours affichés (semaine chargée à
     * l'ouverture et mois chargés à la demande, sans doublon), reliées à leur séance de l'appli. `null` tant que
     * l'écran n'a pas donné ses jours.
     */
    val agenda: StateFlow<HomeAgenda?> = agendaFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    private fun agendaFlow(): Flow<HomeAgenda?> {
        val repository = upcomingRepository
        val profile = profileRepository?.profile ?: flowOf(UserProfile())
        val workouts: Flow<Triple<List<PlannedWorkout>, UpcomingError?, Long?>> = if (repository == null) {
            flowOf(Triple(emptyList(), null, null))
        } else {
            combine(
                repository.connected,
                repository.state,
                repository.months,
                visible
            ) { connected, week, months, range ->
                if (!connected || range == null) return@combine Triple(emptyList(), null, null)
                val today = LocalDate.now(clock)
                val shown = range.months.mapNotNull { months[it] }
                Triple(
                    HomeAgendaModel.mergeWorkouts(
                        week.workouts,
                        today..today.plusDays(IntervalsClient.DAYS - 1),
                        shown.mapNotNull { it.workouts }
                    ),
                    shown.firstNotNullOfOrNull { it.error },
                    shown.mapNotNull { it.fetchedAtMillis }.minOrNull()
                )
            }
        }
        return combine(
            visibleDays,
            agendaSessions,
            workouts,
            savedByExternalId,
            profile
        ) { days, sessions, (list, error, at), saved, userProfile ->
            if (days == null) return@combine null
            // Séances enregistrées depuis Intervals.icu : depuis aujourd'hui (064) et celles des jours affichés (passé).
            val linked = saved + sessions.map { it.session }
                .filter { it.origin == SessionOrigin.INTERVALS && it.originExternalId != null }
                .associate { it.originExternalId!! to SavedIntervalsSession(it.id, it.status == SessionStatus.DONE) }
            HomeAgenda(
                sessions = sessions,
                items = list.map { workout ->
                    val link = linked[workout.id]
                    UpcomingItem(workout, link?.sessionId, workout.needsInput(userProfile), done = link?.done == true)
                },
                error = error,
                fetchedAtMillis = at
            )
        }.distinctUntilChanged()
    }

    init {
        upcomingRepository?.let { repository ->
            viewModelScope.launch {
                // Connexion (clé enregistrée) : chargement immédiat ; déconnexion : cache vidé (CA7).
                repository.connected.distinctUntilChanged().collect { connected ->
                    if (connected) repository.refresh() else repository.clear()
                }
            }
        }
        if (upcomingRepository != null && precalculator != null) {
            viewModelScope.launch {
                // Ticket 025 : à chaque liste reçue (ouverture, actualisation) ou profil modifié, pré-calcul en
                // arrière-plan des séances non encore enregistrées ; rien de plus n'est affiché sur l'accueil.
                // BUG-075 : les séances enregistrées ne sont pas calculées mais leur pré-calcul est gardé ; une
                // suppression (fiche, carte, import) relance la passe, qui le réutilise ou le refait s'il a vieilli.
                // Ticket 020 : seuls les identifiants des séances enregistrées comptent ; une même entrée ne relance pas
                // la passe. Room réémet la liste à chaque écriture des tables liées (statut, prises, plan) : sans ce
                // filtre, `collectLatest` annulait la passe en cours et la refaisait (position demandée deux fois).
                // Ticket 105 : séances enregistrées lues par le même abonnement partagé que les vignettes, mais traitées
                // dans une coroutine distincte : voir la vignette changer ne dit pas que cette passe est finie.
                combine(
                    upcomingRepository.state.map { it.workouts to it.fetchedAtMillis }.distinctUntilChanged(),
                    savedByExternalId.map { it.keys }.distinctUntilChanged(),
                    profileRepository?.profile ?: flowOf(UserProfile())
                ) { (workouts, fetchedAt), savedIds, profile -> PrecalcInput(workouts, fetchedAt, savedIds, profile) }
                    .distinctUntilChanged()
                    .collectLatest { input ->
                        if (input.workouts == null) {
                            precalculator.clear()
                        } else {
                            precalculator.precompute(input.workouts, input.profile, saved = input.savedIds)
                        }
                    }
            }
        }
    }

    /** Accueil affiché ou revenu au premier plan (CA6) : requête seulement si la précédente date d'au moins 1 min. */
    fun onStart() {
        val repository = upcomingRepository ?: return
        viewModelScope.launch { repository.refresh(force = false) }
    }

    /**
     * « Supprimer » sur la carte d'une séance prévue, après confirmation (ticket 023, CA7) : seulement si elle est
     * encore `DRAFT`/`PLANNED` ; [onDeleted] est appelé si la séance a bien été supprimée.
     */
    fun deletePlanned(sessionId: Long, onDeleted: () -> Unit = {}) {
        viewModelScope.launch { if (sessionRepository.deletePlanned(sessionId)) onDeleted() }
    }

    /**
     * Ticket 082 : jours affichés par « Mes séances » ([from] → [to] inclus) et mois à charger depuis Intervals.icu
     * ([months] : semaine de la liste et mois du calendrier). Un mois déjà chargé reste en cache
     * ([UpcomingWorkoutsRepository.loadMonth]).
     */
    fun onVisibleDays(from: LocalDate, to: LocalDate, months: Set<YearMonth>) {
        visible.value = VisibleRange(from..to, months)
        val repository = upcomingRepository ?: return
        months.forEach { month -> viewModelScope.launch { repository.loadMonth(month) } }
    }

    /** « Actualiser », « Réessayer », tirer pour rafraîchir. */
    fun refresh() {
        val repository = upcomingRepository ?: return
        viewModelScope.launch { repository.refresh(force = true) }
        // Ticket 082 : les mois affichés par « Mes séances » sont rechargés aussi.
        visible.value?.months.orEmpty().forEach { month ->
            viewModelScope.launch { repository.loadMonth(month, force = true) }
        }
    }

    private companion object {
        const val MAX = 5
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** Jours affichés par « Mes séances » et mois Intervals.icu correspondants (ticket 082), modifiés ensemble (093). */
private data class VisibleRange(val days: ClosedRange<LocalDate>, val months: Set<YearMonth>)

/** Entrée d'une passe de pré-calcul de l'accueil (ticket 025) : une même entrée ne relance pas la passe (ticket 020). */
private data class PrecalcInput(
    val workouts: List<PlannedWorkout>?,
    val fetchedAtMillis: Long?,
    val savedIds: Set<String>,
    val profile: UserProfile
)
