package app.fuel.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.max
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.R
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.feature.fueling.FuelingPlanOps
import app.fuel.feature.fueling.hasSavedSchedule
import app.fuel.feature.session.DeleteSessionDialog
import app.fuel.feature.session.SessionPrecalculator
import app.fuel.feature.session.needsInput
import app.fuel.network.intervals.IntervalsClient
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.components.LocalBottomBarClearance
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Séance prévue affichée sur l'accueil ; [hasPlan] : un plan de ravito y est déjà enregistré (revue 013, M9) ;
 * [scheduleOutdated] : ses horaires de prises ont été effacés par une modification des besoins (ticket 023) ;
 * [plan] : produits du plan, montrés en icônes sur la carte (ticket 031, CA1) ; [hasSchedule] : horaires des prises
 * enregistrés (ticket 040 : condition de « lecture ») ; [intakeCount] : nombre de prises enregistrées, déjà lu avec
 * les horaires (ticket 063 : « Voir le plan · 6 prises »).
 */
data class PlannedSession(
    val session: SessionEntity,
    val hasPlan: Boolean,
    val scheduleOutdated: Boolean = false,
    val plan: List<PlanPreviewItem> = emptyList(),
    val hasSchedule: Boolean = false,
    val intakeCount: Int = 0
)

/**
 * Séance planifiée Intervals.icu affichée sur l'accueil (ticket 022), **sans aucun résultat de calcul** (CA2).
 *
 * @property savedSessionId séance déjà enregistrée depuis cet événement (même id externe, CA4) : l'appui l'ouvre.
 * @property needsInput calcul direct impossible (CA3c) : pastille « À compléter », l'appui ouvre le formulaire.
 * @property done la séance enregistrée est terminée (ticket 045) : pastille « Terminée », l'appui ouvre sa fiche
 *   (comme depuis l'historique).
 */
data class UpcomingItem(
    val workout: PlannedWorkout,
    val savedSessionId: Long?,
    val needsInput: Boolean,
    val done: Boolean = false
)

/**
 * Section « Séances à venir » (ticket 022).
 *
 * @property available section branchée (source Intervals.icu fournie) ; sinon rien n'est affiché.
 * @property connected une clé est enregistrée ; sinon ligne « Connecter Intervals.icu ».
 * @property loaded au moins une liste reçue dans la session (cache mémoire).
 * @property lastUpdateMillis heure de la liste affichée (affichée hors ligne).
 */
data class UpcomingUi(
    val available: Boolean = false,
    val connected: Boolean = false,
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val items: List<UpcomingItem> = emptyList(),
    val error: UpcomingError? = null,
    val lastUpdateMillis: Long? = null
) {
    /** Rafraîchissement d'une liste déjà affichée : seul l'indicateur de « tirer pour rafraîchir » tourne. */
    val refreshing: Boolean get() = loading && loaded
}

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
    private val clock: Clock = Clock.systemDefaultZone(),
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
                        PlannedSession(
                            session,
                            hasPlan = hasPlan,
                            // Horaires déjà calculés une fois (intervalle connu), puis effacés (ticket 023).
                            scheduleOutdated = hasPlan && !hasSchedule &&
                                details?.session?.intakeIntervalMin != null,
                            hasSchedule = hasSchedule,
                            // Ticket 063 : prises déjà lues avec la séance (aucune requête de plus).
                            intakeCount = details?.intakes?.size ?: 0,
                            plan = details?.items?.let(PlanPreviews::itemsOf).orEmpty()
                        )
                    }
            }
        ) { it.toList() }
    }

    /**
     * Ticket 082 : jours affichés par « Mes séances » (semaine de la liste et mois du calendrier), donnés par l'écran.
     * `null` tant que l'écran ne les a pas donnés.
     */
    private val visibleDays = MutableStateFlow<ClosedRange<LocalDate>?>(null)

    @Volatile
    private var visibleMonths: Set<YearMonth> = emptySet()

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

    /** Séances Intervals.icu déjà enregistrées (tous statuts, depuis aujourd'hui) : id externe → séance locale (CA4). */
    private val savedByExternalId: Flow<Map<String, SavedIntervalsSession>> =
        sessionRepository.savedIntervalsSessions(clock)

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
                visibleDays
            ) { connected, week, months, days ->
                if (!connected || days == null) return@combine Triple(emptyList(), null, null)
                val today = LocalDate.now(clock)
                val shown = visibleMonths.mapNotNull { months[it] }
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
        visibleMonths = months
        visibleDays.value = from..to
        val repository = upcomingRepository ?: return
        months.forEach { month -> viewModelScope.launch { repository.loadMonth(month) } }
    }

    /** « Actualiser », « Réessayer », tirer pour rafraîchir. */
    fun refresh() {
        val repository = upcomingRepository ?: return
        viewModelScope.launch { repository.refresh(force = true) }
        // Ticket 082 : les mois affichés par « Mes séances » sont rechargés aussi.
        visibleMonths.forEach { month -> viewModelScope.launch { repository.loadMonth(month, force = true) } }
    }

    private companion object {
        const val MAX = 5
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/**
 * Actions de « Mes séances » (tickets 022, 064, 082) ; vides par défaut (tests des autres sections).
 *
 * @property onOpen séance Intervals.icu : séance enregistrée (CA4), fiche si terminée, sinon calcul direct (CA3) ou
 *   formulaire (CA3c) ; c'est aussi l'action du bloc héros et du détail.
 * @property onOpenDetail ticket 082 (CA8) : détail complet d'une séance Intervals.icu pas encore planifiée.
 * @property onShowIntervals ticket 082 : « Voir la séance Intervals.icu » du menu « ⋮ » (id de l'événement, jour).
 * @property onOpenRecord ticket 082 : fiche d'une séance terminée ou interrompue (jours passés).
 * @property onPlanDay ticket 082 : « Planifier » d'un jour vide (Nouvelle séance à cette date).
 * @property onVisibleDays ticket 082 : jours affichés (du, au) et mois à charger depuis Intervals.icu.
 * @property onConnect « Connecter Intervals.icu » / « Vérifier la clé » : Réglages › Intervals.icu.
 */
data class HomeActions(
    val onOpen: (UpcomingItem) -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onConnect: () -> Unit = {},
    val onOpenDetail: (UpcomingItem) -> Unit = {},
    val onShowIntervals: ((eventId: String, date: LocalDate) -> Unit)? = null,
    val onOpenRecord: (Long) -> Unit = {},
    val onPlanDay: (LocalDate) -> Unit = {},
    val onVisibleDays: (from: LocalDate, to: LocalDate, months: Set<YearMonth>) -> Unit = { _, _, _ -> }
)

/**
 * Accueil (architecture §7, refondu aux tickets 063, 064 et 082, direction J) : titre en phrase et bloc héros de la
 * séance la plus proche ([HomeHeadlineModel], horloge [clock]), bandeau d'erreur Intervals.icu sous le titre, puis
 * « Mes séances » en deux onglets ([HomeSessionsSection]) : Liste filtrée par jour et Calendrier du mois, séances de
 * l'appli et d'Intervals.icu de la plage affichée ([agenda] ; à défaut, [planned] et [upcoming]), enfin les modèles.
 * [tab] : onglet mémorisé par l'appelant (préférence locale) ; à défaut, gardé par l'écran. Le jour choisi est commun
 * aux deux onglets : aujourd'hui au lancement et au passage de minuit. Tirer pour rafraîchir recharge les séances
 * Intervals.icu. « Nouvelle séance » s'ouvre par le « + » de la barre flottante (ticket 062) ou par l'état vide
 * ([onNewSession]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    planned: List<PlannedSession> = emptyList(),
    onCompose: (Long) -> Unit = {},
    onSchedule: (Long) -> Unit = {},
    templates: List<PlanTemplateWithItems> = emptyList(),
    onNewSessionFromTemplate: (PlanTemplateWithItems) -> Unit = {},
    upcoming: UpcomingUi = UpcomingUi(),
    actions: HomeActions = HomeActions(),
    today: LocalDate = LocalDate.now(),
    onEditSession: (Long) -> Unit = {},
    onDeleteSession: (Long) -> Unit = {},
    active: SessionEntity? = null,
    onOpenLive: (Long) -> Unit = {},
    onStartSession: (Long) -> Unit = {},
    clock: Clock = Clock.systemDefaultZone(),
    onNewSession: (() -> Unit)? = null,
    agenda: HomeAgenda? = null,
    tab: HomeTab? = null,
    onTabChange: (HomeTab) -> Unit = {},
    showPlanProducts: Boolean = false
) {
    val palette = LocalFuelPalette.current
    // Ticket 063 : l'heure avance à chaque minute pleine tant que l'accueil est affiché (compte à rebours, durée
    // écoulée) ; aucune minuterie hors de l'écran.
    val nowMs by produceState(clock.millis(), clock) {
        while (true) {
            delay(MINUTE_MS - value % MINUTE_MS)
            value = clock.millis()
        }
    }
    val headline = remember(planned, upcoming, active, nowMs, clock) {
        HomeHeadlineModel.state(planned, upcoming, active, nowMs, clock.zone)
    }
    val heroApp = (headline.subject as? HeroSubject.App)?.planned
    // Ticket 082 : séances de la plage affichée (toutes, séance du héros comprise : la liste ne montre qu'un jour).
    val shown = agenda ?: HomeAgenda(sessions = planned, items = upcoming.items)
    val rows = remember(shown.sessions, shown.items, clock) {
        HomeAgendaModel.rows(shown.sessions, shown.items, clock.zone)
    }
    // CA7 : séance dont la suppression attend confirmation (survit à la rotation).
    var pendingDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    pendingDelete?.let { id ->
        DeleteSessionDialog(
            onConfirm = {
                pendingDelete = null
                onDeleteSession(id)
            },
            onDismiss = { pendingDelete = null }
        )
    }
    // Ticket 082 : un seul jour choisi, commun aux deux onglets ; aujourd'hui par défaut, et de nouveau aujourd'hui
    // au passage de minuit.
    var selectedEpochDay by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    var shownToday by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    if (shownToday != today.toEpochDay()) {
        shownToday = today.toEpochDay()
        selectedEpochDay = today.toEpochDay()
    }
    val selected = LocalDate.ofEpochDay(selectedEpochDay)
    var localTab by rememberSaveable { mutableStateOf(HomeTab.LIST) }
    val currentTab = tab ?: localTab
    LaunchedEffect(selected) {
        val week = HomeWeekModel.weekOf(selected)
        val month = YearMonth.from(selected)
        val from = minOf(week.first(), month.atDay(1))
        val to = maxOf(week.last(), month.atEndOfMonth())
        actions.onVisibleDays(from, to, HomeAgendaModel.visibleMonths(selected))
    }
    PullToRefreshBox(
        isRefreshing = upcoming.refreshing,
        onRefresh = actions.onRefresh,
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        // Marges 16 dp, 12 dp entre blocs ; l'écart avant un titre de section (24 dp) est porté par `SectionHeader`.
        // Ticket 062 : marge de fin portée à la hauteur de la barre flottante, pour que le dernier élément ne soit
        // jamais caché (064 CA3).
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = FuelDimens.screenMargin,
                    top = FuelDimens.screenMargin,
                    end = FuelDimens.screenMargin,
                    bottom = max(FuelDimens.screenMargin, LocalBottomBarClearance.current)
                )
        ) {
            // Ticket 063 : titre en phrase puis bloc héros de la séance la plus proche (décisions du PO, D1 à D3).
            Row(verticalAlignment = Alignment.Top) {
                HomeHeadline(headline, Modifier.weight(1f))
                if (upcoming.available && upcoming.connected) {
                    IconButton(onClick = actions.onRefresh) {
                        Icon(
                            painterResource(R.drawable.ic_refresh),
                            contentDescription = stringResource(R.string.upcoming_refresh),
                            tint = palette.accentText
                        )
                    }
                }
            }
            // §3.2 : échec d'Intervals.icu sous le titre ; le reste de l'accueil reste utilisable (064 CA4).
            if (upcoming.available && upcoming.connected) {
                UpcomingErrorBanner(upcoming, onConnect = actions.onConnect, onRetry = actions.onRefresh)
            }
            HeroBlock(
                headline,
                HeroActions(
                    onCompose = onCompose,
                    onSchedule = onSchedule,
                    onEdit = onEditSession,
                    onDelete = { pendingDelete = it },
                    onStart = heroApp?.takeIf { PlannedSessionStart.canStart(it, today) }?.let { onStartSession },
                    onOpenLive = onOpenLive,
                    onOpenUpcoming = actions.onOpen,
                    onNewSession = onNewSession,
                    onShowIntervals = actions.onShowIntervals
                ),
                showPlanProducts = showPlanProducts
            )
            Column {
                HomeSessionsSection(
                    rows = rows,
                    items = shown.items,
                    tab = currentTab,
                    onTabChange = { chosen ->
                        localTab = chosen
                        onTabChange(chosen)
                    },
                    selected = selected,
                    onSelect = { date -> selectedEpochDay = date.toEpochDay() },
                    today = today,
                    ui = upcoming,
                    agendaError = shown.error,
                    agendaFetchedAt = shown.fetchedAtMillis,
                    actions = actions,
                    appActions = AppRowActions(
                        onCompose = onCompose,
                        onSchedule = onSchedule,
                        onEdit = onEditSession,
                        onDelete = { pendingDelete = it },
                        onStart = onStartSession,
                        onShowIntervals = actions.onShowIntervals,
                        onOpenRecord = actions.onOpenRecord
                    ),
                    showPlanProducts = showPlanProducts
                )
            }
            Column { TemplatesSection(templates, onNewSessionFromTemplate) }
        }
    }
}

/** Marqueur d'origine (CA8) : logo Intervals.icu, rien pour une séance créée à la main. */
@Composable
internal fun IntervalsLogo(modifier: Modifier = Modifier) {
    Icon(
        painterResource(R.drawable.ic_intervals_icu),
        // Annoncé avec le texte de la ligne (lecture d'un seul tenant).
        contentDescription = null,
        tint = Color.Unspecified,
        modifier = modifier
    )
}

/**
 * Logo Intervals.icu d'une séance venue d'Intervals.icu sur l'accueil (ticket 064, CA8 du 022). Le mot
 * « Intervals.icu » n'est plus écrit (retour du porteur) : le logo seul dit l'origine à l'écran. Lu par la description
 * de la ligne, ou par [description] là où rien d'autre ne la dit (bloc héros). Étiquette [HomeTestTags.INTERVALS_LOGO].
 */
@Composable
internal fun IntervalsMark(modifier: Modifier = Modifier, description: String? = null) {
    Icon(
        painterResource(R.drawable.ic_intervals_icu),
        contentDescription = description,
        tint = Color.Unspecified,
        modifier = modifier
            .padding(start = FuelDimens.gridUnit)
            .size(FuelDimens.iconInBadge)
            .testTag(HomeTestTags.INTERVALS_LOGO)
    )
}

/** Départ d'une séance prévue dans son résumé (« mar. 1 déc. 08:30 »), fuseau du téléphone. */
internal object PlannedSummaryFormat {
    private val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM HH:mm", Locale.FRANCE)

    fun start(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        FORMAT.format(Instant.ofEpochMilli(epochMs).atZone(zone))
}

private const val MINUTE_MS = 60_000L

/** Entrée d'une passe de pré-calcul de l'accueil (ticket 025) : une même entrée ne relance pas la passe (ticket 020). */
private data class PrecalcInput(
    val workouts: List<PlannedWorkout>?,
    val fetchedAtMillis: Long?,
    val savedIds: Set<String>,
    val profile: UserProfile
)
