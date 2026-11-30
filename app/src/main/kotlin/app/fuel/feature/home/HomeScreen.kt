package app.fuel.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
import app.fuel.feature.profile.labelRes
import app.fuel.feature.session.DeleteSessionDialog
import app.fuel.feature.session.SessionFormat
import app.fuel.feature.session.SessionPrecalculator
import app.fuel.feature.session.needsInput
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
 * [plan] : produits du plan, montrés en icônes sur la carte (ticket 031, CA1).
 */
data class PlannedSession(
    val session: SessionEntity,
    val hasPlan: Boolean,
    val scheduleOutdated: Boolean = false,
    val plan: List<PlanPreviewItem> = emptyList()
)

/**
 * Séance planifiée Intervals.icu affichée sur l'accueil (ticket 022), **sans aucun résultat de calcul** (CA2).
 *
 * @property savedSessionId séance déjà enregistrée depuis cet événement (même id externe, CA4) : l'appui l'ouvre.
 * @property needsInput calcul direct impossible (CA3c) : pastille « À compléter », l'appui ouvre le formulaire.
 */
data class UpcomingItem(val workout: PlannedWorkout, val savedSessionId: Long?, val needsInput: Boolean)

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
                                PlannedSession(
                                    session,
                                    hasPlan = hasPlan,
                                    // Horaires déjà calculés une fois (intervalle connu), puis effacés (ticket 023).
                                    scheduleOutdated = hasPlan && details?.intakes?.isEmpty() == true &&
                                        details.session.intakeIntervalMin != null,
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

    /** Séances Intervals.icu déjà enregistrées (tous statuts, depuis aujourd'hui) : id externe → id local (CA4). */
    private val savedByExternalId: Flow<Map<String, Long>> = startOfDay
        .flatMapLatest { fromMs -> sessionRepository.sessions(fromMs = fromMs) }
        .map { list ->
            list.filter { it.origin == SessionOrigin.INTERVALS && it.originExternalId != null }
                .sortedBy { it.id }
                .associate { it.originExternalId!! to it.id }
        }
        .distinctUntilChanged()

    val upcoming: StateFlow<UpcomingUi> = if (upcomingRepository == null) {
        flowOf(UpcomingUi())
    } else {
        combine(
            upcomingRepository.connected,
            upcomingRepository.state,
            savedByExternalId,
            profileRepository?.profile ?: flowOf(UserProfile())
        ) { connected, snapshot, saved, profile ->
            if (!connected) {
                UpcomingUi(available = true)
            } else {
                UpcomingUi(
                    available = true,
                    connected = true,
                    loading = snapshot.loading,
                    loaded = snapshot.workouts != null,
                    items = snapshot.workouts.orEmpty().map { workout ->
                        UpcomingItem(workout, saved[workout.id], workout.needsInput(profile))
                    },
                    error = snapshot.error,
                    lastUpdateMillis = snapshot.fetchedAtMillis
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UpcomingUi())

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
                combine(
                    upcomingRepository.state.map { it.workouts to it.fetchedAtMillis }.distinctUntilChanged(),
                    savedByExternalId,
                    profileRepository?.profile ?: flowOf(UserProfile())
                ) { (workouts, _), saved, profile -> Triple(workouts, saved, profile) }
                    .collectLatest { (workouts, saved, profile) ->
                        if (workouts == null) {
                            precalculator.clear()
                        } else {
                            precalculator.precompute(workouts.filter { it.id !in saved }, profile)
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
 * Accueil (architecture §7, maquette 022, revu au ticket 031) : séances à venir Intervals.icu en vignettes (026,
 * sans calcul affiché), séances prévues avec les icônes de leur plan ou l'invitation « Composer le ravito » et leur
 * origine, modèles, puis le bouton « Nouvelle séance » (ticket 038 : plus d'accès rapides, produits et historique
 * passent par les onglets). Tirer pour rafraîchir recharge les séances Intervals.icu. La séance en cours (ticket 015)
 * vient en tête. Bouton flottant « + » en bas à droite (ticket 033), masqué tant que « Nouvelle séance » est visible
 * (ticket 038).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNewSession: () -> Unit,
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
    onStartSession: (Long) -> Unit = {}
) {
    val palette = LocalFuelPalette.current
    // CA7 : séance dont la suppression attend confirmation (survit à la rotation).
    var pendingDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    // Ticket 038, CA2 : visibilité de « Nouvelle séance » dans la zone affichée (null tant qu'il n'est pas placé).
    // Écrire la même valeur à chaque image du défilement n'invalide rien : seul un changement recompose le « + ».
    var newSessionVisible by remember { mutableStateOf<Boolean?>(null) }
    pendingDelete?.let { id ->
        DeleteSessionDialog(
            onConfirm = {
                pendingDelete = null
                onDeleteSession(id)
            },
            onDismiss = { pendingDelete = null }
        )
    }
    PullToRefreshBox(
        isRefreshing = upcoming.refreshing,
        onRefresh = actions.onRefresh,
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        // Ticket 031, CA2 : marges 16 dp, 24 dp entre sections, 12 dp entre cartes (principes.md) ; ordre : séance en
        // cours (ticket 015), séances Intervals.icu en vignettes, séances prévues, modèles, « Nouvelle séance » (038).
        // Ticket 038, CA3 : marge basse de 16 dp seulement, le « + » étant masqué quand le bas de l'accueil s'affiche.
        Column(
            verticalArrangement = Arrangement.spacedBy(SECTION_SPACING),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.home_title),
                    // Titre d'écran : 22 sp Medium.
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Medium,
                    color = palette.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() }
                )
                if (upcoming.available && upcoming.connected) {
                    IconButton(onClick = actions.onRefresh) {
                        Icon(
                            painterResource(R.drawable.ic_refresh),
                            contentDescription = stringResource(R.string.upcoming_refresh),
                            tint = palette.primary
                        )
                    }
                }
            }
            // Ticket 015 : séance en cours en tête (031, CA2).
            active?.let { LiveSessionCard(it, onOpenLive) }
            if (upcoming.available) {
                UpcomingSection(upcoming, actions, today)
            }
            if (planned.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(CARD_SPACING)) {
                    SectionHeading(R.string.home_planned_title)
                    planned.forEach { item ->
                        // Ticket 040 : « lecture » seulement sur une séance démarrable (CA1, CA5).
                        val onStart = onStartSession.takeIf { PlannedSessionStart.canStart(item, today) }
                        PlannedSessionCard(item, onCompose, onSchedule, onEditSession, onStart) { pendingDelete = it }
                    }
                }
            }
            if (templates.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(CARD_SPACING)) {
                    SectionHeading(R.string.home_templates_title)
                    templates.forEach { template -> TemplateCard(template, onNewSessionFromTemplate) }
                }
            }
            NewSessionButton(
                onNewSession,
                Modifier.onGloballyPositioned { newSessionVisible = it.boundsInWindow().isPartlyShown() }
            )
        }
        // Ticket 033 : bouton flottant « + » en bas à droite, sur l'accueil uniquement ; ticket 038 : masqué tant que
        // « Nouvelle séance » est visible. L'état n'est lu que dans ce bouton, seul recomposé à chaque changement.
        ContextualHomeAddButton(
            shown = { isAddButtonShown(newSessionVisible) },
            items = homeAddItems(onNewSession),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        )
    }
}

/**
 * « Nouvelle séance » en fin d'accueil (maquette 022 ; tickets 031 et 038, CA1) : bouton plein vert sapin de 56 dp,
 * pleine largeur.
 */
@Composable
private fun NewSessionButton(onNewSession: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalFuelPalette.current
    Button(
        onClick = onNewSession,
        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
    ) {
        Text(stringResource(R.string.home_new_session))
    }
}

@Composable
internal fun SectionHeading(titleRes: Int) {
    Text(
        stringResource(titleRes),
        style = MaterialTheme.typography.titleMedium,
        color = LocalFuelPalette.current.onSurface,
        modifier = Modifier.semantics { heading() }
    )
}

/** Marqueur d'origine (CA8) : logo Intervals.icu, rien pour une séance créée à la main. */
@Composable
internal fun IntervalsLogo(modifier: Modifier = Modifier) {
    Icon(
        painterResource(R.drawable.ic_intervals_icu),
        // Annoncé avec le texte de la carte (lecture d'un seul tenant).
        contentDescription = null,
        tint = Color.Unspecified,
        modifier = modifier
    )
}

@Composable
private fun PlannedSessionCard(
    item: PlannedSession,
    onCompose: (Long) -> Unit,
    onSchedule: (Long) -> Unit,
    onEdit: (Long) -> Unit,
    onStart: ((Long) -> Unit)?,
    onDelete: (Long) -> Unit
) {
    val resources = LocalResources.current
    val palette = LocalFuelPalette.current
    val session = item.session
    val summary = stringResource(
        R.string.home_planned_item,
        stringResource(session.sport.labelRes()),
        START_FORMAT.format(Instant.ofEpochMilli(session.plannedStartAt).atZone(ZoneId.systemDefault())),
        // Ticket 040 : durée insécable (« 1 h 15 » jamais coupé en fin de ligne, titre resserré par « lecture »).
        SessionFormat.duration(resources, session.durationMin.toDouble()).replace(' ', NO_BREAK_SPACE)
    )
    val fromIntervals = session.origin == SessionOrigin.INTERVALS
    val origin = stringResource(if (fromIntervals) R.string.origin_intervals else R.string.origin_manual)
    Card(
        shape = CARD_SHAPE,
        colors = CardDefaults.cardColors(containerColor = palette.surface, contentColor = palette.onSurface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    // CA8 : l'origine est lue avec le résumé (« … Séance Intervals.icu » / « Séance créée à la main »).
                    Text(
                        summary,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { contentDescription = "$summary. $origin" }
                    )
                    // Ticket 040, CA1 : logo d'origine dans la ligne d'information (le coin est pris par « lecture »).
                    if (fromIntervals) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            IntervalsLogo(Modifier.size(20.dp))
                            session.originName?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }
                }
                if (onStart != null) {
                    // Ticket 040, CA1 : « lecture » en haut à droite, cible 48 dp, libellé lu avec la séance. Horaires
                    // effacés par une modification des besoins (023) : « lecture » ouvre les horaires à recalculer
                    // (puis « Démarrer la séance » de cet écran) et le dit dans son libellé.
                    val outdated = item.scheduleOutdated
                    val startAction = stringResource(
                        if (outdated) R.string.home_start_outdated_for else R.string.home_start_for,
                        summary
                    )
                    FilledIconButton(
                        onClick = { if (outdated) onSchedule(session.id) else onStart(session.id) },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = palette.primary,
                            contentColor = palette.onPrimary
                        ),
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .size(48.dp)
                    ) {
                        Icon(painterResource(R.drawable.ic_play), contentDescription = startAction)
                    }
                }
            }
            if (item.hasPlan) {
                PlannedWithPlan(item, summary, onCompose, onSchedule)
            } else {
                PlannedWithoutPlan(session.id, summary, onCompose)
            }
            // Ticket 023 : formulaire pré-rempli (mise à jour sur la même séance) ; suppression confirmée (CA7).
            val editAction = stringResource(R.string.session_edit_for, summary)
            val deleteAction = stringResource(R.string.session_delete_for, summary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = { onEdit(session.id) },
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.primary),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = editAction }
                ) { Text(stringResource(R.string.session_edit)) }
                TextButton(
                    onClick = { onDelete(session.id) },
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.error),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = deleteAction }
                ) { Text(stringResource(R.string.session_delete_confirm)) }
            }
        }
    }
}

/**
 * Séance prévue avec un plan (ticket 031, CA1) : icônes des produits du plan (repli sur « Plan de ravito prêt » si
 * aucun n'est lisible), puis « Modifier le ravito » et « Horaires des prises » (ticket 014).
 */
@Composable
private fun PlannedWithPlan(
    item: PlannedSession,
    summary: String,
    onCompose: (Long) -> Unit,
    onSchedule: (Long) -> Unit
) {
    val palette = LocalFuelPalette.current
    val id = item.session.id
    if (item.plan.isNotEmpty()) {
        PlanIconsRow(item.plan)
    } else {
        Text(
            stringResource(R.string.home_plan_ready),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant
        )
    }
    if (item.scheduleOutdated) {
        Text(
            stringResource(R.string.home_schedule_outdated),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurface
        )
    }
    val editPlan = stringResource(R.string.home_edit_plan_for, summary)
    val scheduleAction = stringResource(R.string.home_schedule_for, summary)
    val colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary)
    val border = BorderStroke(1.dp, palette.primary)
    // Même hauteur pour les deux boutons, même si un libellé passe sur deux lignes.
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
        OutlinedButton(
            onClick = { onCompose(id) },
            colors = colors,
            border = border,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .heightIn(min = 48.dp)
                .semantics { contentDescription = editPlan }
        ) { Text(stringResource(R.string.home_edit_plan), textAlign = TextAlign.Center) }
        OutlinedButton(
            onClick = { onSchedule(id) },
            colors = colors,
            border = border,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .heightIn(min = 48.dp)
                .semantics { contentDescription = scheduleAction }
        ) { Text(stringResource(R.string.home_schedule), textAlign = TextAlign.Center) }
    }
}

/** Séance prévue sans plan (ticket 031, CA1) : invitation « Composer le ravito », en ambre (réservé au ravito). */
@Composable
private fun PlannedWithoutPlan(sessionId: Long, summary: String, onCompose: (Long) -> Unit) {
    val palette = LocalFuelPalette.current
    val action = stringResource(R.string.home_compose_for, summary)
    Text(
        stringResource(R.string.home_plan_none),
        style = MaterialTheme.typography.bodyMedium,
        color = palette.onSurfaceVariant
    )
    Button(
        onClick = { onCompose(sessionId) },
        colors = ButtonDefaults.buttonColors(containerColor = palette.tertiary, contentColor = palette.onTertiary),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { contentDescription = action }
    ) { Text(stringResource(R.string.home_compose)) }
}

@Composable
private fun TemplateCard(template: PlanTemplateWithItems, onNewSession: (PlanTemplateWithItems) -> Unit) {
    val resources = LocalResources.current
    val palette = LocalFuelPalette.current
    val summary = stringResource(
        R.string.home_template_item,
        template.template.name,
        stringResource(template.template.sport.labelRes()),
        SessionFormat.duration(resources, template.template.durationMin.toDouble())
    )
    val action = stringResource(R.string.home_template_new_session_for, template.template.name)
    Card(
        shape = CARD_SHAPE,
        colors = CardDefaults.cardColors(containerColor = palette.surface, contentColor = palette.onSurface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(summary, style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(
                onClick = { onNewSession(template) },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                border = BorderStroke(1.dp, palette.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = action }
            ) { Text(stringResource(R.string.home_template_new_session)) }
        }
    }
}

private val START_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM HH:mm", Locale.FRANCE)

/** Espacements et rayon des cartes (`docs/design/principes.md`, ticket 031). */
private val SECTION_SPACING = 24.dp
private val CARD_SPACING = 12.dp
private val CARD_SHAPE = RoundedCornerShape(16.dp)
private const val NO_BREAK_SPACE = ' '

/** Séance en cours ou en pause (ticket 015), en tête de l'accueil : un appui la rouvre (plein écran, fond noir). */
@Composable
private fun LiveSessionCard(session: SessionEntity, onOpen: (Long) -> Unit) {
    val palette = LocalFuelPalette.current
    val name = session.originName?.takeIf { it.isNotBlank() } ?: stringResource(session.sport.labelRes())
    val paused = session.status == SessionStatus.PAUSED
    val status = stringResource(if (paused) R.string.home_live_paused else R.string.home_live_running, name)
    val action = stringResource(R.string.home_live_open_for, name)
    Card(
        shape = CARD_SHAPE,
        colors = CardDefaults.cardColors(
            containerColor = palette.primaryContainer,
            contentColor = palette.onPrimaryContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.home_live_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.semantics { heading() }
            )
            Text(status, style = MaterialTheme.typography.bodyLarge)
            Button(
                onClick = { onOpen(session.id) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primary,
                    contentColor = palette.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = action }
            ) { Text(stringResource(R.string.home_live_open)) }
        }
    }
}
