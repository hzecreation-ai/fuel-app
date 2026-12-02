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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.max
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.R
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.feature.fueling.FuelingPlanOps
import app.fuel.feature.fueling.hasSavedSchedule
import app.fuel.feature.session.DeleteSessionDialog
import app.fuel.feature.session.SessionPrecalculator
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.components.LocalBottomBarClearance
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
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
    profileRepository: ProfileRepository? = null,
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
        .flatMapLatest { sessions ->
            if (sessions.isEmpty()) {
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
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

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

    /** « Actualiser », « Réessayer », tirer pour rafraîchir. */
    fun refresh() {
        val repository = upcomingRepository ?: return
        viewModelScope.launch { repository.refresh(force = true) }
    }

    private companion object {
        const val MAX = 5
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/**
 * Actions de la section « Séances à venir » ; vides par défaut (tests des autres sections).
 *
 * @property onOpen appui sur une séance : séance existante (CA4), résultat calculé (CA3) ou formulaire (CA3c).
 * @property onConnect « Connecter Intervals.icu » / « Vérifier la clé » : Réglages › Intervals.icu.
 */
data class HomeActions(
    val onOpen: (UpcomingItem) -> Unit = {},
    val onRefresh: () -> Unit = {},
    /** « Tout voir » du bandeau : planning de la semaine (ticket 026). */
    val onSeeAll: () -> Unit = {},
    val onConnect: () -> Unit = {}
)

/**
 * Accueil (architecture §7, refondu aux tickets 063 et 064, direction J) : titre en phrase et bloc héros de la séance
 * la plus proche ([HomeHeadlineModel], horloge [clock]), bandeau d'erreur Intervals.icu sous le titre, puis « Cette
 * semaine » : bande des 7 jours (un appui sur un jour fait défiler jusqu'à ses séances, décision du porteur) et
 * séances à venir de l'appli et d'Intervals.icu en liste segmentée ([HomeWeekModel], sans calcul affiché pour une
 * séance Intervals.icu non enregistrée, 022 CA2), enfin les modèles. La séance du bloc héros n'est pas répétée dans la
 * liste. Tirer pour rafraîchir recharge les séances Intervals.icu. « Nouvelle séance » s'ouvre par le « + » de la
 * barre flottante (ticket 062) ou par l'état vide ([onNewSession]).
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
    onNewSession: (() -> Unit)? = null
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
    // Ticket 064 : liste « Cette semaine » (séance du héros exclue) et bande des 7 jours.
    val rows = remember(planned, upcoming.items, headline.subject, clock) {
        HomeWeekModel.rows(planned, upcoming.items, headline.subject, clock.zone)
    }
    val heroDate = HomeWeekModel.heroDate(headline.subject, clock.zone)
    val days = remember(today, rows, heroDate) { HomeWeekModel.days(today, rows, heroDate) }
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
    // Décision du porteur (01/12/2026) : un appui sur un jour de la bande fait défiler jusqu'à ses séances (première
    // ligne du jour, sinon le bloc héros si c'est sa seule séance) ; le jour choisi est entouré.
    var selectedEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val placements = remember { ScrollTargets() }
    val onDayClick: (LocalDate) -> Unit = { date ->
        selectedEpochDay = date.toEpochDay()
        val target = HomeWeekModel.firstRowOf(date, rows)?.let { placements.rows[it] }
            ?: placements.hero.takeIf { heroDate == date }
        placements.offsetOf(target)?.let { y -> scope.launch { scrollState.animateScrollTo(y) } }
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
                .verticalScroll(scrollState)
                .onGloballyPositioned { placements.content = it }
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
                    onNewSession = onNewSession
                ),
                Modifier.onGloballyPositioned { placements.hero = it }
            )
            Column {
                HomeWeekSection(
                    rows = rows,
                    days = days,
                    showWeek = rows.isNotEmpty() || heroDate != null,
                    ui = upcoming,
                    actions = actions,
                    appActions = AppRowActions(
                        onCompose = onCompose,
                        onSchedule = onSchedule,
                        onEdit = onEditSession,
                        onDelete = { pendingDelete = it },
                        onStart = onStartSession
                    ),
                    today = today,
                    selected = selectedEpochDay?.let(LocalDate::ofEpochDay),
                    onDayClick = onDayClick,
                    onRowPlaced = { index, coordinates -> placements.rows[index] = coordinates }
                )
            }
            Column { TemplatesSection(templates, onNewSessionFromTemplate) }
        }
    }
}

/** Positions mémorisées pour le défilement vers un jour (ticket 064) : contenu défilant, bloc héros, lignes. */
private class ScrollTargets {
    var content: LayoutCoordinates? = null
    var hero: LayoutCoordinates? = null
    val rows: MutableMap<Int, LayoutCoordinates> = mutableMapOf()

    /** Défilement qui amène [target] en haut de l'écran, marge comprise (`null` : pas encore placé). */
    fun offsetOf(target: LayoutCoordinates?): Int? {
        val origin = content?.takeIf { it.isAttached } ?: return null
        val placed = target?.takeIf { it.isAttached } ?: return null
        return origin.localPositionOf(placed, Offset.Zero).y.toInt().coerceAtLeast(0)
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
