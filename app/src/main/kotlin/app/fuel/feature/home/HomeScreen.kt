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
import app.fuel.R
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.data.db.entity.SessionEntity
import app.fuel.domain.SessionCapabilities
import app.fuel.domain.needsInput
import app.fuel.engine.session.SessionAdvice
import app.fuel.feature.session.DeleteSessionDialog
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.repository.UpcomingError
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
import kotlinx.coroutines.delay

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
    val intakeCount: Int = 0,
    /** Aucune prise pendant la séance (ticket 084-f, CA6 : `SavedSessionIntakes.nothingDuring`, calcul refait). */
    val nothingDuring: Boolean = false,
    /** Conseils avant / après du moteur (ticket 084-g : heures des conseils « avant » d'une séance sans prise). */
    val advice: SessionAdvice = SessionAdvice.NONE
) {
    /**
     * Ticket 085-d1 : séance qui se consulte et se modifie seulement (un triathlon sans glucides à prendre ou illisible) :
     * ni « Horaires », ni « Démarrer » ; l'appui ouvre son résultat (ticket 085-e, décision du porteur du 11/12/2026 : un
     * triathlon sans glucides lisible se démarre quand même, `SessionCapabilities.startsWithoutSchedule`). Ticket 085-d2 : un triathlon avec des glucides à
     * prendre propose d'abord « Composer le ravito » ; ticket 085-d3 : puis ses « Horaires » ; ticket 085-e : puis
     * « Démarrer », comme une séance simple.
     */
    val consultOnly: Boolean
        get() = !SessionCapabilities.canComposeFueling(session) ||
            (hasPlan && !SessionCapabilities.canSchedule(session))
}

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
 * ([onNewSession]). [clock] : horloge commune de l'appli (`AppContainer.clock`, ticket 100).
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
    today: LocalDate? = null,
    onEditSession: (Long) -> Unit = {},
    /** Ticket 084-g : « Voir les conseils » d'une séance sans prise pendant (résultat de la séance). */
    onShowAdvice: (Long) -> Unit = {},
    onDeleteSession: (Long) -> Unit = {},
    active: SessionEntity? = null,
    onOpenLive: (Long) -> Unit = {},
    onStartSession: (Long) -> Unit = {},
    clock: Clock,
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
    // Jour courant : [today] imposé par l'appelant (tests), sinon celui de [clock], recalculé à chaque minute pleine
    // (passage de minuit).
    val day = today ?: Instant.ofEpochMilli(nowMs).atZone(clock.zone).toLocalDate()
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
    var selectedEpochDay by rememberSaveable { mutableStateOf(day.toEpochDay()) }
    var shownToday by rememberSaveable { mutableStateOf(day.toEpochDay()) }
    if (shownToday != day.toEpochDay()) {
        shownToday = day.toEpochDay()
        selectedEpochDay = day.toEpochDay()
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
                    onAdvice = onShowAdvice,
                    onDelete = { pendingDelete = it },
                    onStart = heroApp?.takeIf { PlannedSessionStart.canStart(it, day) }?.let { onStartSession },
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
                    today = day,
                    ui = upcoming,
                    agendaError = shown.error,
                    agendaFetchedAt = shown.fetchedAtMillis,
                    actions = actions,
                    appActions = AppRowActions(
                        onCompose = onCompose,
                        onSchedule = onSchedule,
                        onEdit = onEditSession,
                        onAdvice = onShowAdvice,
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
