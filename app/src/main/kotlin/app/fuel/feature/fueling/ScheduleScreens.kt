package app.fuel.feature.fueling

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.engine.EngineParameters
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.engine.schedule.IntakeLabeler
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.ScheduledIntake
import app.fuel.feature.session.SessionFormat
import app.fuel.feature.session.text
import app.fuel.ui.components.ChoiceGroup
import app.fuel.ui.components.ChoiceOption
import app.fuel.ui.components.DialogButtons
import app.fuel.ui.components.EmptyState
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.FuelTextField
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.components.QuantityStepper
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedFooterAction
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.components.SubScreen
import app.fuel.ui.components.mainNutrient
import app.fuel.ui.labelRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import app.fuel.ui.ui
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.launch

/** Actions de l'écran « Horaires des prises ». */
data class ScheduleActions(
    val onBack: () -> Unit = {},
    val onIntervalText: (String) -> Unit = {},
    val onRegenerate: () -> Unit = {},
    val onSaveDefaultInterval: () -> Unit = {},
    val onRhythm: (Int) -> Unit = {},
    val onSaveDefaultRhythm: () -> Unit = {},
    val onMove: (Int, Int) -> Boolean = { _, _ -> false },
    val onRemove: (Int) -> Unit = {},
    val onAdd: (String, Double, Int) -> Boolean = { _, _, _ -> false },
    val onClearEditErrors: () -> Unit = {},
    val onSave: () -> Unit = {},
    /** « Démarrer la séance » : `null` tant que le ticket 015 n'est pas branché (bouton inactif). */
    val onStart: (() -> Unit)? = null,
    /** Ticket 084-g : « Carte accompagnateur » d'une séance sans rappel (natation) ; `null` : pas de bouton. */
    val onCompanionCard: (() -> Unit)? = null,
    val onMessageShown: () -> Unit = {},
    /** Ticket 126 : « Régler » du message de refus des notifications ; `null` : message sans action. */
    val onOpenReminderSettings: (() -> Unit)? = null,
    /** BUG-138 : croix « Fermer » (retour à la racine de l'onglet d'origine) ; `null` : pas de croix. */
    val onClose: (() -> Unit)? = null,
    /** Ticket 085-d3 : actions des sections d'un triathlon (par segment). */
    val triathlon: TriathlonScheduleActions = TriathlonScheduleActions()
)

/**
 * Compteur de l'intervalle (ticket 069) : pas de 5 min, borné par les paramètres du moteur. Une valeur hors pas
 * (17 min, relue d'une séance) passe au multiple de 5 voisin dans le sens demandé.
 */
internal object IntervalSteps {
    const val STEP: Int = 5

    /**
     * Bornes entières de l'intervalle accepté par le moteur (5–120 min par défaut), lues dans les réglages
     * **effectifs** de l'échéancier de la séance (`ScheduleUiState.scheduleParameters`, ticket 112).
     */
    fun bounds(parameters: ScheduleParameters): IntRange =
        ceil(parameters.minIntervalMinutes).toInt()..floor(parameters.maxIntervalMinutes).toInt()

    fun previous(current: Int, bounds: IntRange): Int =
        (Math.floorDiv(current - 1, STEP) * STEP).coerceIn(bounds.first, bounds.last)

    fun next(current: Int, bounds: IntRange): Int =
        ((Math.floorDiv(current, STEP) + 1) * STEP).coerceIn(bounds.first, bounds.last)
}

/**
 * « Horaires à recalculer » (spécifications J §3.8) : le plan a changé depuis les derniers horaires enregistrés, qui ont
 * été effacés (ticket 023 ; même règle que l'accueil : intervalle connu, plus d'horaires) ; l'échéancier affiché vient
 * d'être recalculé et reste à vérifier puis enregistrer.
 */
internal val ScheduleUiState.scheduleOutdated: Boolean
    get() = editable && !hasSaved && schedule != null && lines.isNotEmpty() && session?.intakeIntervalMin != null

@Composable
fun ScheduleRoute(
    viewModel: ScheduleViewModel,
    onExit: () -> Unit,
    onStart: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    /** Ticket 084-g : carte accompagnateur (séance sans rappel pendant l'effort seulement). */
    onCompanionCard: (() -> Unit)? = null,
    /** Ticket 126 : horaires enregistrés (demande anticipée de l'autorisation des notifications). */
    onSaved: (() -> Unit)? = null,
    /** Ticket 126 : « Régler » du message de refus des notifications. */
    onOpenReminderSettings: (() -> Unit)? = null
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.message) {
        if (state.message == ScheduleMessage.SAVED) onSaved?.invoke()
    }
    ScheduleContent(
        state,
        ScheduleActions(
            onBack = onExit,
            onIntervalText = viewModel::setIntervalText,
            onRegenerate = { viewModel.generate() },
            onSaveDefaultInterval = viewModel::saveIntervalAsDefault,
            onRhythm = viewModel::setRhythm,
            onSaveDefaultRhythm = viewModel::saveRhythmAsDefault,
            onMove = viewModel::move,
            onRemove = { viewModel.remove(it) },
            onAdd = viewModel::add,
            onClearEditErrors = viewModel::clearEditErrors,
            onSave = viewModel::save,
            onStart = onStart,
            // Ticket 084-g : seulement pour un sport sans rappel pendant l'effort (lu dans le catalogue des sports).
            onCompanionCard = onCompanionCard.takeIf { state.session?.sport?.remindersDuringEffort == false },
            onMessageShown = viewModel::onMessageShown,
            onOpenReminderSettings = onOpenReminderSettings,
            onClose = onClose,
            triathlon = TriathlonScheduleActions(
                onIntervalText = viewModel::setLegIntervalText,
                onRegenerate = viewModel::generateLeg,
                onRhythm = viewModel::setLegRhythm,
                onMove = viewModel::moveLeg,
                onRemove = { leg, index -> viewModel.removeLeg(leg, index) },
                onAdd = viewModel::addLeg,
                onClearEditErrors = viewModel::clearLegEditErrors
            )
        )
    )
}

/**
 * Horaires des prises, sans état (RAV-4, direction J du ticket 069) : titre en phrase (« 6 prises sur 3 h 00 »),
 * intervalle en compteur avec « Recalculer » en pied, frise (070) ou liste segmentée (heure de course, heure
 * d'horloge, contenu, « Déplacer » / « Supprimer »), totaux, piste hydratation, avertissements en blocs, puis
 * « Enregistrer les horaires » ou « Démarrer la séance » en bouton géant flottant. Séance démarrée : lecture seule.
 */
@Composable
fun ScheduleContent(state: ScheduleUiState, actions: ScheduleActions) {
    // Ticket 085-d3 : un triathlon a ses sections par segment ; le parcours d'une séance simple est inchangé.
    if (state.triathlon != null) {
        TriathlonScheduleContent(state, actions)
    } else {
        SingleScheduleContent(state, actions)
    }
}

@Composable
private fun SingleScheduleContent(state: ScheduleUiState, actions: ScheduleActions) {
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Même schéma que BUG-023 : affichage dans une portée indépendante du message, puis consommation.
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        val text = resources.getString(
            when (message) {
                ScheduleMessage.SAVED -> R.string.schedule_saved
                ScheduleMessage.WRITE_FAILED -> R.string.schedule_write_failed
                ScheduleMessage.DEFAULT_INTERVAL_SAVED -> R.string.schedule_default_saved
                ScheduleMessage.DEFAULT_RHYTHM_SAVED -> R.string.schedule_default_rhythm_saved
                ScheduleMessage.NOTIFICATIONS_REFUSED -> R.string.departure_notifications_refused
            }
        )
        // Ticket 126 : « Régler » ouvre « Rappels & batterie » après un refus des notifications.
        val settings = actions.onOpenReminderSettings.takeIf { message == ScheduleMessage.NOTIFICATIONS_REFUSED }
        scope.launch {
            val result = snackbar.showSnackbar(
                text,
                actionLabel = settings?.let { resources.getString(R.string.reminders_fix) },
                duration = if (settings != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) settings?.invoke()
        }
        actions.onMessageShown()
    }

    val unsaved = state.hasUnsavedChanges
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    // BUG-138 : même confirmation pour la flèche (écran précédent) et la croix (tout le parcours).
    var leaveByClose by rememberSaveable { mutableStateOf(false) }
    val leave = { byClose: Boolean -> if (byClose) actions.onClose?.invoke() else actions.onBack() }
    val requestLeave = { byClose: Boolean ->
        leaveByClose = byClose
        if (unsaved) confirmLeave = true else leave(byClose)
    }
    BackHandler(enabled = unsaved) { requestLeave(false) }
    if (confirmLeave && unsaved) {
        ConfirmDialog(
            title = stringResource(R.string.schedule_unsaved_title),
            text = stringResource(R.string.schedule_unsaved_text),
            confirm = stringResource(R.string.schedule_unsaved_discard),
            onConfirm = {
                confirmLeave = false
                leave(leaveByClose)
            },
            onDismiss = { confirmLeave = false }
        )
    }

    // Dialogues : prise à déplacer / à supprimer (index, 0 = aucun), ajout, recalcul ; survivent à la rotation.
    var moving by rememberSaveable { mutableIntStateOf(0) }
    var removing by rememberSaveable { mutableIntStateOf(0) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var confirmRegenerate by rememberSaveable { mutableStateOf(false) }
    // Modifications faites à la main depuis l'ouverture ou le dernier recalcul : le recalcul les remplacerait.
    var handEdited by rememberSaveable { mutableStateOf(false) }
    // Ticket 030 : frise par défaut, liste détaillée à la demande ; prise touchée sur la frise (0 = aucune).
    var view by rememberSaveable { mutableStateOf(ScheduleView.TIMELINE) }
    var selectedIntake by rememberSaveable { mutableIntStateOf(0) }
    val schedule = state.schedule
    // Revue 030 : les prises sont renumérotées à chaque changement de l'échéancier (recalcul, ajout, suppression,
    // déplacement, y compris depuis la liste) ; le détail se referme. `remember` (et non `rememberSaveable`) : après
    // une rotation, l'échéancier relu est le même, la prise touchée reste affichée.
    var shownSchedule by remember { mutableStateOf(schedule) }
    LaunchedEffect(schedule) {
        if (schedule != shownSchedule) {
            shownSchedule = schedule
            selectedIntake = 0
        }
    }
    schedule?.intakes?.firstOrNull { it.index == moving }?.let { intake ->
        MoveDialog(
            state,
            intake,
            onMove = { index, minutes -> actions.onMove(index, minutes).also { if (it) handEdited = true } },
            onClose = { moving = 0 }
        )
    }
    schedule?.intakes?.firstOrNull { it.index == removing }?.let { intake ->
        ConfirmDialog(
            title = stringResource(R.string.schedule_remove_confirm_title),
            text = stringResource(
                R.string.schedule_remove_confirm_text,
                ScheduleFormat.relative(intake.atMinutes),
                intake.label
            ),
            confirm = stringResource(R.string.schedule_remove_confirm),
            onConfirm = {
                removing = 0
                selectedIntake = 0
                handEdited = true
                actions.onRemove(intake.index)
            },
            onDismiss = { removing = 0 },
            danger = true
        )
    }
    if (adding && schedule != null && state.addableLines.isNotEmpty()) {
        AddDialog(
            state,
            onAdd = { key, quantity, minutes ->
                actions.onAdd(key, quantity, minutes).also { if (it) handEdited = true }
            },
            onClose = { adding = false }
        )
    }
    val regenerate = {
        handEdited = false
        actions.onRegenerate()
    }
    if (confirmRegenerate) {
        ConfirmDialog(
            title = stringResource(R.string.schedule_regenerate_confirm_title),
            text = stringResource(R.string.schedule_regenerate_confirm_text),
            confirm = stringResource(R.string.schedule_regenerate_confirm),
            onConfirm = {
                confirmRegenerate = false
                regenerate()
            },
            onDismiss = { confirmRegenerate = false },
            // BUG-163 : les horaires retouchés à la main sont remplacés sans retour.
            danger = true
        )
    }

    // Action flottante du kit (065) : SubScreen gère dégradé, clavier et marge du bas (point d'intégration du 058).
    val floatingAction: (@Composable () -> Unit)? =
        if (state.editable && schedule != null) {
            { BottomAction(state, actions) }
        } else {
            null
        }
    SubScreen(
        titleRes = R.string.schedule_title,
        onBack = { requestLeave(false) },
        onClose = actions.onClose?.let { { requestLeave(true) } },
        snackbar = snackbar,
        floatingAction = floatingAction
    ) {
        ScheduleBody(
            state = state,
            actions = actions,
            view = view,
            onView = { view = it },
            selectedIntake = selectedIntake,
            onSelect = { selectedIntake = it },
            onRegenerate = {
                // Spécifications J §3.8 : recalcul après des horaires retouchés à la main → confirmation.
                if (handEdited || state.restoredFromSave) confirmRegenerate = true else regenerate()
            },
            onMove = {
                actions.onClearEditErrors()
                // Les prises sont renumérotées après un déplacement : le détail se referme.
                selectedIntake = 0
                moving = it
            },
            onRemove = { removing = it },
            onAdd = {
                actions.onClearEditErrors()
                adding = true
            }
        )
        Spacer(Modifier.height(FuelDimens.sectionGap))
    }
}

@Composable
private fun ScheduleBody(
    state: ScheduleUiState,
    actions: ScheduleActions,
    view: ScheduleView,
    onView: (ScheduleView) -> Unit,
    selectedIntake: Int,
    onSelect: (Int) -> Unit,
    onRegenerate: () -> Unit,
    onMove: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onAdd: () -> Unit
) {
    val schedule = state.schedule
    val session = state.session
    when {
        state.notFound -> {
            EmptyState(stringResource(R.string.schedule_not_found))
            return
        }

        state.lines.isEmpty() && schedule == null -> {
            EmptyState(stringResource(R.string.schedule_no_plan))
            return
        }
    }
    if (session == null) return
    val start = session.plannedStartAt
    Headline(state, schedule, start)
    // Ticket 084-g (CA4, CA22 du 084) : sport d'eau, conseil de choix des produits au ravitaillement.
    if (session.sport.waterVenues.isNotEmpty()) WaterFeedHint(Modifier.padding(top = FuelDimens.blockGap))
    if (!state.editable) {
        InfoBlock(
            variant = InfoBlockVariant.Info,
            text = stringResource(
                if (session.status == SessionStatus.RUNNING || session.status == SessionStatus.PAUSED) {
                    R.string.schedule_read_only_live
                } else {
                    R.string.schedule_not_editable
                }
            ),
            modifier = Modifier.padding(top = FuelDimens.blockGap)
        )
    } else {
        IntervalBlock(state, actions, onRegenerate)
    }
    if (state.scheduleOutdated) {
        InfoBlock(
            variant = InfoBlockVariant.Warning,
            title = stringResource(R.string.schedule_outdated_title),
            text = stringResource(R.string.schedule_outdated_text),
            modifier = Modifier.padding(top = FuelDimens.blockGap)
        )
    }
    Problems(state)

    SectionHeader(R.string.schedule_list_title)
    if (schedule == null) {
        state.hydration?.let { HydrationSection(state, it, session.sport, start, actions) }
        return
    }
    Totals(state, schedule)
    if (state.restoredFromSave) {
        Text(
            stringResource(R.string.schedule_restored),
            style = MaterialTheme.typography.bodySmall,
            color = LocalFuelPalette.current.onSurfaceVariant
        )
    }
    val canAdd = state.editable && state.addableLines.isNotEmpty()
    // Ticket 070 : au-delà de 130 % de police, la liste remplace la frise ; « Ajouter » sur la rangée Frise / Liste.
    val fontScale = LocalDensity.current.fontScale
    val shownView = ScheduleViewRules.shownView(view, fontScale)
    if (schedule.intakes.isNotEmpty()) {
        ScheduleViewToggle(
            view = shownView,
            onView = onView,
            timelineAvailable = ScheduleViewRules.timelineAvailable(fontScale),
            onAdd = if (canAdd) onAdd else null
        )
    }
    // Ticket 032 : produits du plan par clé, pour afficher l'icône de chaque produit d'une prise.
    val products = state.lines.associate { it.key to it.snapshot }
    when {
        schedule.intakes.isEmpty() -> EmptyState(
            message = stringResource(R.string.schedule_empty),
            icon = R.drawable.ic_kit_add_circle,
            actionLabel = if (canAdd) stringResource(R.string.schedule_add) else null,
            onAction = if (canAdd) onAdd else null
        )

        shownView == ScheduleView.TIMELINE -> ScheduleTimelineSection(
            // Ticket 030 : frise dans le temps ; toucher un point en affiche le détail (déplacer / supprimer).
            schedule = schedule,
            products = products,
            restoredKeys = state.restoredKeys,
            hydration = state.hydration,
            sport = session.sport,
            startAtMs = start,
            selected = selectedIntake,
            onSelect = onSelect,
            editable = state.editable,
            onMove = { onMove(it.index) },
            onRemove = { onRemove(it.index) }
        )

        // Liste détaillée du ticket 014, accessible par la bascule (ticket 030, CA3).
        else -> SegmentedGroup(Modifier.padding(top = FuelDimens.blockGap)) {
            val count = schedule.intakes.size
            schedule.intakes.forEachIndexed { i, intake ->
                IntakeRow(
                    intake = intake,
                    schedule = schedule,
                    products = products,
                    startAtMs = start,
                    position = SegmentPosition.of(i, count),
                    editable = state.editable,
                    onMove = { onMove(intake.index) },
                    onRemove = { onRemove(intake.index) }
                )
            }
        }
    }
    state.hydration?.let { HydrationSection(state, it, session.sport, start, actions) }
}

/** Titre en phrase (« 6 prises sur 3 h 00 ») et sous-titre (départ, fin). */
@Composable
private fun Headline(state: ScheduleUiState, schedule: IntakeSchedule?, startAtMs: Long) {
    val resources = LocalResources.current
    val session = state.session ?: return
    // Espaces insécables : « 3 h 00 » ne se coupe pas (police à 200 %).
    val duration = SessionFormat.duration(resources, session.durationMin.toDouble()).replace(' ', NBSP)
    val count = schedule?.intakes?.size ?: 0
    val title = if (count == 0) {
        stringResource(R.string.schedule_headline_none, duration)
    } else {
        pluralStringResource(R.plurals.schedule_headline, count, count, duration)
    }
    Text(
        title,
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier
            .padding(top = FuelDimens.gridUnit * 2)
            .semantics { heading() }
    )
    Text(
        stringResource(
            R.string.schedule_subtitle,
            ScheduleFormat.clock(startAtMs, 0.0),
            ScheduleFormat.clock(startAtMs, session.durationMin.toDouble())
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant
    )
}

/**
 * Piste « hydratation » (ticket 028, CA2–CA3, CA5) : débit continu, rythme réglable, repères « bidon / flasque fini
 * vers… », la soif restant le guide ; sortie courte ou plan sans boisson : boire selon la soif.
 */
@Composable
private fun HydrationSection(
    state: ScheduleUiState,
    track: HydrationTrack,
    sport: Sport,
    startAtMs: Long,
    actions: ScheduleActions
) {
    val palette = LocalFuelPalette.current
    SectionHeader(R.string.schedule_hydration_title)
    when {
        track.shortSession -> Text(stringResource(R.string.schedule_hydration_short))

        !track.planned -> Text(stringResource(R.string.schedule_hydration_no_drink))

        else -> {
            Text(
                stringResource(
                    R.string.schedule_hydration_rhythm_text,
                    SessionFormat.number(track.sipMl),
                    SessionFormat.number(track.rhythmMinutes)
                ),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                stringResource(
                    R.string.schedule_hydration_rate,
                    SessionFormat.number(track.mlPerHour),
                    SessionFormat.number(track.totalMl)
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            // Sport sans contenant (natation, 084-c) : aucune ligne de contenant fini.
            val milestone = sport.ui.container?.scheduleDone
            if (milestone != null) {
                track.containers.forEach { container ->
                    Text(
                        stringResource(
                            milestone,
                            container.number,
                            SessionFormat.number(container.volumeMl),
                            ScheduleFormat.relative(container.finishAtMinutes),
                            ScheduleFormat.clock(startAtMs, container.finishAtMinutes)
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            Text(
                stringResource(R.string.schedule_hydration_thirst),
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant
            )
        }
    }
    if (!state.editable || track.shortSession || !track.planned) return
    Text(
        stringResource(R.string.schedule_hydration_rhythm_label),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = FuelDimens.blockGap, bottom = FuelDimens.gridUnit * 2)
    )
    ChoiceGroup(
        options = UserProfile.HYDRATION_RHYTHM_CHOICES_MIN.map {
            ChoiceOption(it, stringResource(R.string.schedule_hydration_rhythm_choice, it))
        },
        selected = state.rhythm,
        onSelect = actions.onRhythm
    )
    if (state.rhythm != state.defaultRhythm) {
        FuelButton(
            text = stringResource(R.string.schedule_default_rhythm, state.rhythm),
            onClick = actions.onSaveDefaultRhythm,
            variant = FuelButtonVariant.Text,
            size = FuelButtonSize.Medium,
            modifier = Modifier.padding(top = FuelDimens.gridUnit)
        )
    }
}

/** Intervalle en compteur (pas de 5 min) et « Recalculer les horaires » en pied du bloc (spécifications J §3.8). */
@Composable
private fun IntervalBlock(state: ScheduleUiState, actions: ScheduleActions, onRegenerate: () -> Unit) {
    val palette = LocalFuelPalette.current
    val bounds = IntervalSteps.bounds(state.scheduleParameters)
    val current = state.intervalValue ?: state.defaultInterval
    SegmentedGroup(Modifier.padding(top = FuelDimens.blockGap)) {
        SegmentedItem(
            title = stringResource(R.string.schedule_interval_title),
            subtitle = stringResource(R.string.schedule_interval_subtitle),
            position = SegmentPosition.First,
            trailing = {
                QuantityStepper(
                    countText = stringResource(R.string.schedule_interval_count, current),
                    canDecrement = current > bounds.first,
                    onDecrement = { actions.onIntervalText(IntervalSteps.previous(current, bounds).toString()) },
                    onIncrement = { actions.onIntervalText(IntervalSteps.next(current, bounds).toString()) },
                    decrementDescription = stringResource(R.string.schedule_interval_decrease),
                    incrementDescription = stringResource(R.string.schedule_interval_increase),
                    incrementEnabled = current < bounds.last,
                    error = if (state.intervalFormatError) stringResource(R.string.schedule_interval_invalid) else null
                )
            }
        )
        SegmentedFooterAction(
            text = stringResource(R.string.schedule_regenerate),
            onClick = onRegenerate,
            icon = R.drawable.ic_refresh
        )
    }
    Text(
        stringResource(R.string.schedule_regenerate_help),
        style = MaterialTheme.typography.bodySmall,
        color = palette.onSurfaceVariant,
        modifier = Modifier.padding(top = FuelDimens.gridUnit * 2)
    )
    val value = state.intervalValue
    val sport = state.session?.sport
    if (state.sportInterval != null && sport != null) {
        // Ticket 084-g (CA2) : intervalle propre au sport (il prime sur le profil) ; bornes lues dans ses règles.
        Text(
            stringResource(
                R.string.schedule_interval_sport_range,
                bounds.first,
                bounds.last,
                stringResource(sport.labelRes()).lowercase(Locale.FRENCH)
            ),
            style = MaterialTheme.typography.bodySmall,
            color = palette.onSurfaceVariant,
            modifier = Modifier.padding(top = FuelDimens.gridUnit)
        )
    } else if (value != null && state.canSaveDefaultInterval) {
        // Seulement pour une valeur dans les bornes (BUG-026).
        FuelButton(
            text = stringResource(R.string.schedule_default_interval, value.toString()),
            onClick = actions.onSaveDefaultInterval,
            variant = FuelButtonVariant.Text,
            size = FuelButtonSize.Medium
        )
    } else {
        Text(
            stringResource(R.string.schedule_default_interval_current, state.defaultInterval.toString()),
            style = MaterialTheme.typography.bodySmall,
            color = palette.onSurfaceVariant,
            modifier = Modifier.padding(top = FuelDimens.gridUnit)
        )
    }
}

/** Erreurs du moteur, avertissements traduits et produits non placés, en bloc d'avertissement. */
@Composable
private fun Problems(state: ScheduleUiState) {
    val resources = LocalResources.current
    val schedule = state.schedule
    val warnings = schedule?.warnings.orEmpty()
    val unplaced = schedule?.unplaced.orEmpty()
    if (state.errors.isEmpty() && warnings.isEmpty() && unplaced.isEmpty()) return
    val lines = buildList {
        state.errors.forEach { add("• " + it.text(resources, state.parameters, state.scheduleParameters)) }
        warnings.forEach { warning ->
            val text = schedule?.let { current ->
                // Ticket 119 : grosse prise (T5b) et aucun arrêt à cet intervalle (T6), lus dans l'échéancier.
                when (warning) {
                    WarningCode.LARGE_INTAKE -> current.largeIntakeWarningText(resources, state.largeIntakeByHand)

                    WarningCode.ITEMS_NOT_SCHEDULED ->
                        state.sportInterval?.let { current.noStopsText(resources, it.toDouble()) }

                    else -> null
                } ?: warning.scheduleWarningText(resources, current.parameters, state.parameters)
            } ?: warning.text(resources, state.parameters)
            add("• " + text)
        }
        if (unplaced.isNotEmpty() && schedule != null) {
            val label = IntakeLabeler(schedule.parameters.maxLabelLength).label(unplaced, schedule.names)
            add(stringResource(R.string.schedule_unplaced_title) + " : " + label)
        }
    }
    InfoBlock(
        variant = InfoBlockVariant.Warning,
        title = stringResource(R.string.schedule_warnings_title),
        text = lines.joinToString("\n"),
        modifier = Modifier.padding(top = FuelDimens.blockGap)
    )
}

@Composable
private fun Totals(state: ScheduleUiState, schedule: IntakeSchedule) {
    val palette = LocalFuelPalette.current
    val plan = state.planTotals
    // Revue 030 : total de la séance (prises + boisson bue en continu), comme la comparaison au plan.
    val totals = state.sessionTotals ?: NutrientTotals(schedule.carbsGrams, schedule.waterMl, schedule.sodiumMg)
    Text(
        stringResource(
            R.string.schedule_totals,
            SessionFormat.number(totals.carbsGrams),
            SessionFormat.number(totals.waterMl),
            SessionFormat.number(totals.sodiumMg)
        ),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(top = FuelDimens.gridUnit * 2)
    )
    val drink = state.hydration?.takeIf { it.totalMl > 0.0 }
    if (drink != null) {
        Text(
            stringResource(
                R.string.schedule_totals_drink,
                SessionFormat.number(drink.totalMl),
                SessionFormat.number(drink.carbsGrams),
                SessionFormat.number(drink.sodiumMg)
            ),
            style = MaterialTheme.typography.bodySmall,
            color = palette.onSurfaceVariant
        )
    }
    // Écart avec le plan (revue 014, remarque 5) : en moins (non placés, prises supprimées) et / ou en plus (ajouts).
    val gaps = buildList {
        if (state.totalsBelowPlan) add(stringResource(R.string.schedule_totals_below))
        if (state.totalsAbovePlan) add(stringResource(R.string.schedule_totals_above))
    }
    if (gaps.isNotEmpty()) {
        Text(
            gaps.joinToString(" ") + " " + stringResource(
                R.string.schedule_plan_totals,
                SessionFormat.number(plan.carbsGrams),
                SessionFormat.number(plan.waterMl),
                SessionFormat.number(plan.sodiumMg)
            ),
            style = MaterialTheme.typography.bodySmall,
            color = palette.error
        )
    }
}

/**
 * Prise de la vue Liste : heure de course en `figureSmall` et heure d'horloge au début, libellé et apports, icônes des
 * produits ; « Déplacer » (tonal) et « Supprimer » (`Danger`) en boutons de 48 dp, qui passent sous le texte.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntakeRow(
    intake: ScheduledIntake,
    schedule: IntakeSchedule,
    products: Map<String, ProductSnapshot>,
    startAtMs: Long,
    position: SegmentPosition,
    editable: Boolean,
    onMove: () -> Unit,
    onRemove: () -> Unit
) {
    val palette = LocalFuelPalette.current
    val relative = ScheduleFormat.relative(intake.atMinutes)
    val clock = ScheduleFormat.clock(startAtMs, intake.atMinutes)
    val values = stringResource(
        R.string.schedule_intake_values,
        SessionFormat.number(intake.carbsGrams),
        SessionFormat.number(intake.waterMl),
        SessionFormat.number(intake.sodiumMg)
    )
    val forbidden = ScheduleMapping.inNoCarbWindow(intake, schedule)
    val forbiddenText = schedule.parameters.outsideWindowLineText(LocalResources.current)
    // Ticket 119 (T5a) : repère « grosse prise d'un coup ».
    val largeText = schedule.largeIntakeLineText(LocalResources.current, intake)
    val description =
        stringResource(R.string.schedule_intake_description, intake.index, relative, clock, intake.label, values) +
            (if (forbidden) " $forbiddenText" else "") + largeText?.let { " $it" }.orEmpty()
    val icons = intake.portions.mapNotNull { products[it.item.id] }.distinct().take(MAX_INTAKE_ICONS)
    SegmentedItem(
        title = intake.label,
        subtitle = values,
        position = position,
        leading = {
            // La prise se lit d'un seul tenant (heure relative, heure réelle, libellé, valeurs).
            Column(Modifier.clearAndSetSemantics { contentDescription = description }) {
                Text(relative, style = FuelTheme.textStyles.figureSmall)
                Text(
                    stringResource(R.string.schedule_intake_clock, clock),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onSurfaceVariant
                )
            }
        },
        trailing = if (icons.isEmpty() && !forbidden && largeText == null && !editable) {
            null
        } else {
            {
                Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit * 2)) {
                    if (icons.isNotEmpty()) {
                        // Ticket 032 : icône de chaque produit de la prise (forme de son nutriment), libellée par son nom.
                        Row(horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)) {
                            icons.forEach { ProductIconBadge(it, size = FuelDimens.nutrientBadgeXSmall) }
                        }
                    }
                    if (forbidden) {
                        Text(forbiddenText, style = MaterialTheme.typography.bodySmall, color = palette.error)
                    }
                    largeText?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = palette.error) }
                    if (editable) {
                        val moveFor = stringResource(R.string.schedule_move_for, relative, intake.label)
                        val removeFor = stringResource(R.string.schedule_remove_for, relative, intake.label)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
                            verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)
                        ) {
                            FuelButton(
                                text = stringResource(R.string.schedule_move),
                                onClick = onMove,
                                variant = FuelButtonVariant.Tonal,
                                size = FuelButtonSize.Medium,
                                modifier = Modifier.semantics { contentDescription = moveFor }
                            )
                            FuelButton(
                                text = stringResource(R.string.schedule_remove),
                                onClick = onRemove,
                                variant = FuelButtonVariant.Danger,
                                size = FuelButtonSize.Medium,
                                modifier = Modifier.semantics { contentDescription = removeFor }
                            )
                        }
                    }
                }
            }
        }
    )
}

/** « Enregistrer les horaires », puis « Démarrer la séance » une fois enregistrés : bouton géant flottant. */
@Composable
private fun BottomAction(state: ScheduleUiState, actions: ScheduleActions) {
    if (state.readyToStart) {
        Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)) {
            if (actions.onStart == null) {
                Text(
                    stringResource(R.string.schedule_start_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalFuelPalette.current.onSurfaceVariant
                )
            }
            val onCompanionCard = actions.onCompanionCard
            if (onCompanionCard != null) {
                // Ticket 084-g (maquette 084-a § 5) : « Carte accompagnateur » (tonal) au-dessus de « Démarrer » (citron) ;
                // empilés, les deux libellés tiennent sans couper de mot à 360 dp.
                FuelButton(
                    text = stringResource(R.string.schedule_companion_card),
                    onClick = onCompanionCard,
                    variant = FuelButtonVariant.Tonal,
                    size = FuelButtonSize.Large,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            FuelButton(
                text = stringResource(R.string.schedule_start),
                onClick = { actions.onStart?.invoke() },
                enabled = actions.onStart != null,
                size = FuelButtonSize.Giant,
                icon = R.drawable.ic_play,
                modifier = Modifier.fillMaxWidth()
            )
        }
    } else {
        FuelButton(
            text = stringResource(R.string.schedule_save),
            onClick = actions.onSave,
            enabled = state.canSave,
            loading = state.saving,
            size = FuelButtonSize.Giant,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Dialogue de confirmation : « Annuler » et action, boutons texte du kit (BUG-152) ; action en corail si elle détruit
 * ([danger]). « Quitter sans enregistrer ? » : deux boutons de même poids (BUG-112).
 */
@Composable
internal fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            DialogButtons(
                confirmText = confirm,
                onConfirm = onConfirm,
                dismissText = stringResource(R.string.schedule_cancel),
                onDismiss = onDismiss,
                destructive = danger
            )
        }
    )
}

/** « Valider » et « Annuler » des boîtes de saisie (déplacer, ajouter une prise). */
@Composable
internal fun ConfirmButtons(onClose: () -> Unit, onConfirm: () -> Unit) {
    DialogButtons(
        confirmText = stringResource(R.string.schedule_confirm),
        onConfirm = onConfirm,
        dismissText = stringResource(R.string.schedule_cancel),
        onDismiss = onClose
    )
}

@Composable
private fun TimeField(text: String, onText: (String) -> Unit, invalid: Boolean) {
    FuelTextField(
        value = text,
        onValueChange = onText,
        label = stringResource(R.string.schedule_time_label),
        error = if (invalid) stringResource(R.string.schedule_time_invalid) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun EditErrors(state: ScheduleUiState) {
    val resources = LocalResources.current
    state.editErrors.forEach {
        Text(
            it.text(resources, state.parameters, state.scheduleParameters),
            color = LocalFuelPalette.current.error,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun MoveDialog(
    state: ScheduleUiState,
    intake: ScheduledIntake,
    onMove: (Int, Int) -> Boolean,
    onClose: () -> Unit
) {
    var text by rememberSaveable(intake.index) { mutableStateOf(ScheduleFormat.relative(intake.atMinutes)) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.schedule_move_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit * 2)) {
                Text(intake.label)
                TimeField(text, {
                    text = it
                    invalid = false
                }, invalid)
                EditErrors(state)
            }
        },
        confirmButton = {
            ConfirmButtons(onClose) {
                val minutes = ScheduleFormat.parseMinutes(text)
                if (minutes == null) {
                    invalid = true
                } else if (onMove(intake.index, minutes)) {
                    onClose()
                }
            }
        }
    )
}

@Composable
private fun AddDialog(state: ScheduleUiState, onAdd: (String, Double, Int) -> Boolean, onClose: () -> Unit) {
    val choices = state.addableLines
    var key by rememberSaveable { mutableStateOf(choices.first().key) }
    val line = choices.firstOrNull { it.key == key } ?: choices.first()
    var quantityText by rememberSaveable(key) { mutableStateOf(SessionFormat.number(line.step, 1)) }
    var timeText by rememberSaveable { mutableStateOf("") }
    var quantityInvalid by rememberSaveable { mutableStateOf(false) }
    var timeInvalid by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.schedule_add_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit * 2)
            ) {
                Text(stringResource(R.string.schedule_add_product), style = MaterialTheme.typography.titleSmall)
                SegmentedGroup {
                    choices.forEachIndexed { i, item ->
                        SegmentedItem(
                            title = item.snapshot.name,
                            position = SegmentPosition.of(i, choices.size),
                            selected = item.key == key,
                            onClick = { key = item.key },
                            leading = {
                                ProductIconBadge(
                                    icon = item.snapshot.displayIcon,
                                    accent = item.snapshot.accent,
                                    contentDescription = null, // le nom suit en texte
                                    size = FuelDimens.nutrientBadgeXSmall,
                                    nutrient = item.snapshot.mainNutrient
                                )
                            }
                        )
                    }
                }
                FuelTextField(
                    value = quantityText,
                    onValueChange = {
                        quantityText = it
                        quantityInvalid = false
                    },
                    label = stringResource(R.string.schedule_quantity_label),
                    error = if (quantityInvalid) stringResource(R.string.schedule_quantity_invalid) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth()
                )
                TimeField(timeText, {
                    timeText = it
                    timeInvalid = false
                }, timeInvalid)
                EditErrors(state)
            }
        },
        confirmButton = {
            ConfirmButtons(onClose) {
                val quantity = quantityText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }
                val minutes = ScheduleFormat.parseMinutes(timeText)
                quantityInvalid = quantity == null
                timeInvalid = minutes == null
                if (quantity != null && minutes != null && onAdd(line.key, quantity, minutes)) onClose()
            }
        }
    )
}

/** Icônes affichées au plus sur une prise (ticket 032) : le libellé nomme de toute façon tous les produits. */
private const val MAX_INTAKE_ICONS = 3

/** Espace insécable entre un nombre et son unité. */
private const val NBSP = ' '
