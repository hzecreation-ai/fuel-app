package app.fuel.feature.fueling

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import app.fuel.R
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.engine.InputError
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.engine.schedule.IntakeLabeler
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.ScheduledIntake
import app.fuel.feature.session.SessionFormat
import app.fuel.feature.session.text
import app.fuel.ui.components.ChoiceGroup
import app.fuel.ui.components.ChoiceOption
import app.fuel.ui.components.EmptyState
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.FuelTextField
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.components.QuantityStepper
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedFooterAction
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.components.SubScreen
import app.fuel.ui.components.mainNutrient
import app.fuel.ui.iconRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import app.fuel.ui.ui
import kotlinx.coroutines.launch

/**
 * Actions des sections d'un triathlon (ticket 085-d3) : chacune vise **un** segment ; les heures sont en minutes depuis
 * le départ de la séance. Vides par défaut (séance simple, tests).
 */
data class TriathlonScheduleActions(
    val onIntervalText: (MultisportLeg, String) -> Unit = { _, _ -> },
    val onRegenerate: (MultisportLeg) -> Unit = {},
    val onRhythm: (MultisportLeg, Int) -> Unit = { _, _ -> },
    val onMove: (MultisportLeg, Int, Int) -> Boolean = { _, _, _ -> false },
    val onRemove: (MultisportLeg, Int) -> Unit = { _, _ -> },
    val onAdd: (MultisportLeg, String, Double, Int) -> Boolean = { _, _, _, _ -> false },
    val onClearEditErrors: (MultisportLeg) -> Unit = {}
)

/** Nom d'un segment dans le titre de sa section : « Natation », « T1 », « Vélo », « T2 », « Course ». */
@StringRes
internal fun MultisportLeg.scheduleTitleRes(): Int = when (this) {
    MultisportLeg.SWIM -> R.string.schedule_tri_leg_swim
    MultisportLeg.T1 -> R.string.schedule_tri_leg_t1
    MultisportLeg.BIKE -> R.string.schedule_tri_leg_bike
    MultisportLeg.T2 -> R.string.schedule_tri_leg_t2
    MultisportLeg.RUN -> R.string.schedule_tri_leg_run
}

/** Segment dans « après 15 min de vélo » ; `null` pour un segment sans prise. */
@StringRes
private fun MultisportLeg.afterRes(): Int? = when (this) {
    MultisportLeg.BIKE -> R.string.schedule_tri_leg_bike_lower
    MultisportLeg.RUN -> R.string.schedule_tri_leg_run_lower
    else -> null
}

/**
 * Horaires d'un triathlon (ticket 085-d3, maquette 085 § 4) : titre « N prises sur 2 h 45 », frise à 5 bandes (vue Liste
 * au-delà de 130 % de police), puis une section par segment dans l'ordre, chacune avec sa règle et ses heures ; vélo et
 * course : bornes, compteur d'intervalle avec « Recalculer », prises, « Ajouter une prise », boisson avec le contenant du
 * sport. « Enregistrer les horaires », puis, une fois enregistrés, « Démarrer la séance » (ticket 085-e, comme une séance
 * simple) ; jamais « Carte accompagnateur ».
 */
@Composable
internal fun TriathlonScheduleContent(state: ScheduleUiState, actions: ScheduleActions) {
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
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
    val legs = state.triathlon.orEmpty()
    val editing = rememberTriathlonEditing()
    val floatingAction: (@Composable () -> Unit)? = when {
        // Ticket 085-e : horaires enregistrés, rien à enregistrer : « Démarrer la séance », comme une séance simple.
        state.readyToStart -> {
            {
                FuelButton(
                    text = stringResource(R.string.schedule_start),
                    onClick = { actions.onStart?.invoke() },
                    enabled = actions.onStart != null,
                    size = FuelButtonSize.Giant,
                    icon = R.drawable.ic_play,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        state.editable && legs.any { it.schedule != null || it.hydration?.planned == true } -> {
            {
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

        else -> null
    }
    SubScreen(
        titleRes = R.string.schedule_title,
        onBack = { requestLeave(false) },
        onClose = actions.onClose?.let { { requestLeave(true) } },
        snackbar = snackbar,
        floatingAction = floatingAction
    ) {
        TriathlonBody(state, legs, actions.triathlon, editing)
        Spacer(Modifier.height(FuelDimens.sectionGap))
    }
}

/** Dialogue ouvert (déplacer, supprimer, ajouter, recalculer) : segment et prise, gardés à la rotation. */
private class TriathlonEditing(
    val moving: MutableState<String>,
    val removing: MutableState<String>,
    val adding: MutableState<String>,
    val regenerating: MutableState<String>,
    val handEdited: MutableState<String>
)

/** Clé « SEGMENT:index » d'une prise d'un segment (vide : aucun dialogue). */
private fun intakeKey(leg: MultisportLeg, index: Int): String = "${leg.name}:$index"

private fun parseKey(key: String): Pair<MultisportLeg, Int>? {
    val (name, index) = key.split(':').takeIf { it.size == 2 } ?: return null
    val leg = MultisportLeg.entries.firstOrNull { it.name == name } ?: return null
    return index.toIntOrNull()?.let { leg to it }
}

@Composable
private fun rememberTriathlonEditing(): TriathlonEditing {
    val moving = rememberSaveable { mutableStateOf("") }
    val removing = rememberSaveable { mutableStateOf("") }
    val adding = rememberSaveable { mutableStateOf("") }
    val regenerating = rememberSaveable { mutableStateOf("") }
    val handEdited = rememberSaveable { mutableStateOf("") }
    return remember { TriathlonEditing(moving, removing, adding, regenerating, handEdited) }
}

/** Segments retouchés à la main (noms séparés par des virgules) : leur recalcul demande confirmation. */
private fun TriathlonEditing.markEdited(leg: MultisportLeg) {
    val names = handEdited.value.split(',').filter { it.isNotEmpty() }.toSet() + leg.name
    handEdited.value = names.joinToString(",")
}

private fun TriathlonEditing.isEdited(leg: MultisportLeg): Boolean = leg.name in handEdited.value.split(',')

private fun TriathlonEditing.clearEdited(leg: MultisportLeg) {
    handEdited.value = handEdited.value.split(',').filter { it.isNotEmpty() && it != leg.name }.joinToString(",")
}

@Composable
private fun TriathlonBody(
    state: ScheduleUiState,
    legs: List<LegScheduleState>,
    actions: TriathlonScheduleActions,
    editing: TriathlonEditing
) {
    val session = state.session
    when {
        state.notFound -> {
            EmptyState(stringResource(R.string.schedule_not_found))
            return
        }

        session == null -> return

        legs.all { it.lines.isEmpty() } -> {
            EmptyState(stringResource(R.string.schedule_no_plan))
            return
        }
    }
    val start = requireNotNull(session).plannedStartAt
    val combined = remember(legs) { state.triathlonCombined }
    EditDialogs(state, legs, actions, editing, start)
    TriathlonHeadline(legs, combined?.schedule?.intakes?.size ?: 0, start)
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
    }
    var view by rememberSaveable { mutableStateOf(ScheduleView.TIMELINE) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val fontScale = LocalDensity.current.fontScale
    val shownView = ScheduleViewRules.shownView(view, fontScale)
    if (combined != null && combined.schedule.intakes.isNotEmpty()) {
        ScheduleViewToggle(
            view = shownView,
            onView = { view = it },
            timelineAvailable = ScheduleViewRules.timelineAvailable(fontScale)
        )
        if (shownView == ScheduleView.TIMELINE) {
            val products = legs.flatMap { leg ->
                leg.lines.map { TriathlonScheduleModel.displayKey(leg.leg, it.key) to it.snapshot }
            }.toMap()
            val restoredKeys = legs.flatMap { leg ->
                leg.restoredKeys.map { (id, key) ->
                    TriathlonScheduleModel.displayKey(leg.leg, id) to
                        key?.let { TriathlonScheduleModel.displayKey(leg.leg, it) }
                }
            }.toMap()
            ScheduleTimelineSection(
                schedule = combined.schedule,
                products = products,
                restoredKeys = restoredKeys,
                // La boisson se lit dans la section de chaque segment (bidon sur le vélo, flasque sur la course).
                hydration = null,
                sport = session.sport,
                startAtMs = start,
                selected = selected,
                onSelect = { selected = it },
                editable = state.editable,
                onMove = { intake ->
                    combined.origin[intake.index]?.let { (leg, index) ->
                        actions.onClearEditErrors(leg)
                        selected = 0
                        editing.moving.value = intakeKey(leg, index)
                    }
                },
                onRemove = { intake ->
                    combined.origin[intake.index]?.let { (leg, index) ->
                        editing.removing.value = intakeKey(leg, index)
                    }
                },
                segments = legs.map { it.span },
                nothingLegs = legs.filterNot { it.scheduled }.map { it.leg }.toSet()
            )
        }
    }
    legs.forEach { leg ->
        LegSection(state, leg, start, shownView == ScheduleView.LIST, actions, editing)
    }
}

/** Titre en phrase (« 4 prises sur 2 h 45 ») et sous-titre (départ, fin) : nombre = somme des prises des segments. */
@Composable
private fun TriathlonHeadline(legs: List<LegScheduleState>, count: Int, startAtMs: Long) {
    val resources = LocalResources.current
    val total = legs.lastOrNull()?.span?.endMinutes ?: 0.0
    val duration = SessionFormat.duration(resources, total).replace(' ', NBSP)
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
            ScheduleFormat.clock(startAtMs, total)
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant
    )
}

/** Titre de la section : « Vélo · toutes les 20 min » ou « T1 · rien pendant ». */
@Composable
internal fun legSectionTitle(leg: LegScheduleState): String {
    val name = stringResource(leg.leg.scheduleTitleRes())
    val interval = leg.schedule?.intervalMinutes?.let { Math.round(it).toInt() } ?: leg.intervalValue
    return if (leg.scheduled && interval != null) {
        stringResource(R.string.schedule_tri_section_every, name, interval)
    } else {
        stringResource(R.string.schedule_tri_section_nothing, name)
    }
}

/**
 * Une section : en-tête (icône du segment, titre avec sa règle, heures d'horloge), puis selon le segment : texte « rien
 * pendant », ou bornes, compteur d'intervalle, prises, ajout et boisson.
 */
@Composable
private fun LegSection(
    state: ScheduleUiState,
    leg: LegScheduleState,
    startAtMs: Long,
    showIntakes: Boolean,
    actions: TriathlonScheduleActions,
    editing: TriathlonEditing
) {
    val palette = LocalFuelPalette.current
    val title = legSectionTitle(leg)
    val times = stringResource(
        R.string.schedule_tri_section_times,
        ScheduleFormat.clock(startAtMs, leg.span.startMinutes),
        ScheduleFormat.clock(startAtMs, leg.span.endMinutes)
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = FuelDimens.sectionGap)
            .heightIn(min = FuelDimens.minTouchTarget)
            .semantics(mergeDescendants = true) { heading() }
    ) {
        Icon(
            painterResource(leg.leg.sport?.iconRes() ?: R.drawable.ic_sport_triathlon),
            contentDescription = null,
            tint = palette.onSurfaceVariant,
            modifier = Modifier.size(FuelDimens.icon)
        )
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text(times, style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
    }
    when {
        leg.leg == MultisportLeg.SWIM -> SectionText(stringResource(R.string.schedule_tri_swim_text))

        leg.leg.sport == null -> Unit

        !leg.scheduled -> SectionText(
            if (leg.waterMl > WATER_EPSILON || leg.sodiumMg > WATER_EPSILON) {
                stringResource(R.string.schedule_tri_nothing_drink, SessionFormat.number(leg.waterMl))
            } else {
                stringResource(R.string.schedule_tri_nothing_at_all)
            }
        )

        else -> ScheduledLeg(state, leg, startAtMs, showIntakes, actions, editing)
    }
}

@Composable
private fun SectionText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = FuelDimens.gridUnit))
}

/** Texte des bornes du segment, lu dans ses réglages d'échéancier (fenêtres sans glucides). */
@Composable
internal fun legBoundsText(leg: LegScheduleState, startAtMs: Long): String? {
    val parameters = leg.scheduleParameters ?: return null
    val first = Math.round(parameters.noCarbFirstMinutes).toInt()
    val last = Math.round(parameters.noCarbLastMinutes).toInt()
    return if (leg.leg == MultisportLeg.BIKE && last == 0) {
        stringResource(
            R.string.schedule_tri_bike_bounds,
            ScheduleFormat.clock(startAtMs, leg.span.startMinutes + parameters.noCarbFirstMinutes),
            first
        )
    } else {
        stringResource(R.string.schedule_tri_run_bounds, first, last)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduledLeg(
    state: ScheduleUiState,
    leg: LegScheduleState,
    startAtMs: Long,
    showIntakes: Boolean,
    actions: TriathlonScheduleActions,
    editing: TriathlonEditing
) {
    val palette = LocalFuelPalette.current
    val parameters = requireNotNull(leg.scheduleParameters)
    legBoundsText(leg, startAtMs)?.let { text ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit * 2),
            modifier = Modifier.padding(top = FuelDimens.gridUnit)
        ) {
            Icon(
                painterResource(R.drawable.ic_kit_hourglass),
                contentDescription = null,
                tint = palette.onSurfaceVariant,
                modifier = Modifier.size(FuelDimens.iconInPill)
            )
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (leg.lines.isEmpty()) {
        SectionText(stringResource(R.string.schedule_tri_no_plan))
        return
    }
    if (state.editable) {
        val bounds = IntervalSteps.bounds(parameters)
        val current = leg.intervalValue ?: leg.defaultInterval
        val legName = stringResource(leg.leg.scheduleTitleRes())
        SegmentedGroup(Modifier.padding(top = FuelDimens.blockGap)) {
            SegmentedItem(
                title = stringResource(R.string.schedule_interval_title),
                subtitle = stringResource(R.string.schedule_interval_subtitle),
                position = SegmentPosition.First,
                trailing = {
                    QuantityStepper(
                        countText = stringResource(R.string.schedule_interval_count, current),
                        canDecrement = current > bounds.first,
                        onDecrement = {
                            actions.onIntervalText(leg.leg, IntervalSteps.previous(current, bounds).toString())
                        },
                        onIncrement = {
                            actions.onIntervalText(leg.leg, IntervalSteps.next(current, bounds).toString())
                        },
                        decrementDescription = stringResource(R.string.schedule_interval_decrease),
                        incrementDescription = stringResource(R.string.schedule_interval_increase),
                        incrementEnabled = current < bounds.last,
                        error = if (leg.intervalFormatError) {
                            stringResource(
                                R.string.schedule_interval_invalid
                            )
                        } else {
                            null
                        }
                    )
                }
            )
            val regenerateFor = stringResource(R.string.schedule_tri_regenerate_for, legName)
            SegmentedFooterAction(
                text = stringResource(R.string.schedule_regenerate),
                onClick = {
                    if (editing.isEdited(leg.leg) || leg.restoredFromSave) {
                        editing.regenerating.value = leg.leg.name
                    } else {
                        actions.onRegenerate(leg.leg)
                    }
                },
                icon = R.drawable.ic_refresh,
                modifier = Modifier.semantics { contentDescription = regenerateFor }
            )
        }
    }
    LegProblems(state, leg)
    val schedule = leg.schedule
    if (schedule != null && showIntakes) {
        if (schedule.intakes.isEmpty()) {
            SectionText(stringResource(R.string.schedule_empty))
        } else {
            val products = leg.lines.associate { it.key to it.snapshot }
            SegmentedGroup(Modifier.padding(top = FuelDimens.blockGap)) {
                schedule.intakes.forEachIndexed { i, intake ->
                    LegIntakeRow(
                        leg = leg,
                        intake = intake,
                        schedule = schedule,
                        products = products,
                        startAtMs = startAtMs,
                        position = SegmentPosition.of(i, schedule.intakes.size),
                        editable = state.editable,
                        onMove = {
                            actions.onClearEditErrors(leg.leg)
                            editing.moving.value = intakeKey(leg.leg, intake.index)
                        },
                        onRemove = { editing.removing.value = intakeKey(leg.leg, intake.index) }
                    )
                }
            }
        }
    }
    if (state.editable && schedule != null && leg.addableLines.isNotEmpty()) {
        val legName = stringResource(leg.leg.scheduleTitleRes())
        val addFor = stringResource(R.string.schedule_tri_add_for, legName)
        FuelButton(
            text = stringResource(R.string.schedule_add),
            onClick = {
                actions.onClearEditErrors(leg.leg)
                editing.adding.value = leg.leg.name
            },
            variant = FuelButtonVariant.Tonal,
            size = FuelButtonSize.Medium,
            icon = R.drawable.ic_add,
            modifier = Modifier
                .padding(top = FuelDimens.blockGap)
                .semantics { contentDescription = addFor }
        )
    }
    leg.hydration?.let { LegDrink(state, leg, it, startAtMs, actions) }
}

/** Erreurs du moteur, avertissements et produits non placés du segment. */
@Composable
private fun LegProblems(state: ScheduleUiState, leg: LegScheduleState) {
    val resources = LocalResources.current
    val schedule = leg.schedule
    val parameters = leg.scheduleParameters ?: return
    val warnings = schedule?.warnings.orEmpty()
    val unplaced = schedule?.unplaced.orEmpty()
    if (leg.errors.isEmpty() && warnings.isEmpty() && unplaced.isEmpty()) return
    val lines = buildList {
        leg.errors.forEach { add("• " + it.text(resources, state.parameters, parameters)) }
        warnings.forEach { warning ->
            val text = schedule?.let { warning.scheduleWarningText(resources, it.parameters, state.parameters) }
                ?: warning.text(resources, state.parameters)
            add("• $text")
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

/**
 * Prise d'un segment (vue Liste) : heure d'horloge en `figureSmall`, « après 15 min de vélo », contenu, « Déplacer » /
 * « Supprimer » (48 dp).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LegIntakeRow(
    leg: LegScheduleState,
    intake: ScheduledIntake,
    schedule: IntakeSchedule,
    products: Map<String, ProductSnapshot>,
    startAtMs: Long,
    position: SegmentPosition,
    editable: Boolean,
    onMove: () -> Unit,
    onRemove: () -> Unit
) {
    val resources = LocalResources.current
    val palette = LocalFuelPalette.current
    val global = leg.span.startMinutes + intake.atMinutes
    val clock = ScheduleFormat.clock(startAtMs, global)
    val relative = ScheduleFormat.relative(global)
    val after = leg.leg.afterRes()?.let { res ->
        stringResource(
            R.string.schedule_tri_after_segment,
            SessionFormat.duration(resources, intake.atMinutes),
            stringResource(res)
        )
    }.orEmpty()
    val values = stringResource(
        R.string.schedule_intake_values,
        SessionFormat.number(intake.carbsGrams),
        SessionFormat.number(intake.waterMl),
        SessionFormat.number(intake.sodiumMg)
    )
    val forbidden = ScheduleMapping.inNoCarbWindow(intake, schedule)
    val forbiddenText = schedule.parameters.outsideWindowLineText(resources)
    val description =
        stringResource(R.string.schedule_intake_description, intake.index, relative, clock, intake.label, values) +
            " $after" + (if (forbidden) " $forbiddenText" else "")
    val icons = intake.portions.mapNotNull { products[it.item.id] }.distinct().take(MAX_ICONS)
    SegmentedItem(
        title = intake.label,
        subtitle = values,
        position = position,
        leading = {
            Column(Modifier.clearAndSetSemantics { contentDescription = description }) {
                Text(clock, style = FuelTheme.textStyles.figureSmall)
                Text(after, style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant)
            }
        },
        trailing = if (icons.isEmpty() && !forbidden && !editable) {
            null
        } else {
            {
                Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit * 2)) {
                    if (icons.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)) {
                            icons.forEach { ProductIconBadge(it, size = FuelDimens.nutrientBadgeXSmall) }
                        }
                    }
                    if (forbidden) {
                        Text(forbiddenText, style = MaterialTheme.typography.bodySmall, color = palette.error)
                    }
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

/** Boisson du segment avec le contenant de son sport (bidon sur le vélo, flasque sur la course) et son rythme. */
@Composable
private fun LegDrink(
    state: ScheduleUiState,
    leg: LegScheduleState,
    track: HydrationTrack,
    startAtMs: Long,
    actions: TriathlonScheduleActions
) {
    val palette = LocalFuelPalette.current
    val words = leg.leg.sport?.ui?.container
    val title = words?.let { stringResource(R.string.schedule_tri_drink_title, stringResource(it.name)) }
        ?: stringResource(R.string.schedule_hydration_title)
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier
            .padding(top = FuelDimens.blockGap)
            .semantics { heading() }
    )
    when {
        track.shortSession -> SectionText(stringResource(R.string.schedule_hydration_short))

        !track.planned -> SectionText(stringResource(R.string.schedule_hydration_no_drink))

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
            val milestone = words?.scheduleDone
            if (milestone != null) {
                track.containers.forEach { container ->
                    val at = leg.span.startMinutes + container.finishAtMinutes
                    Text(
                        stringResource(
                            milestone,
                            container.number,
                            SessionFormat.number(container.volumeMl),
                            ScheduleFormat.relative(at),
                            ScheduleFormat.clock(startAtMs, at)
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
        selected = leg.rhythm,
        onSelect = { actions.onRhythm(leg.leg, it) }
    )
}

/** Dialogues : déplacer, supprimer, ajouter une prise d'un segment, recalculer un segment retouché. */
@Composable
private fun EditDialogs(
    state: ScheduleUiState,
    legs: List<LegScheduleState>,
    actions: TriathlonScheduleActions,
    editing: TriathlonEditing,
    startAtMs: Long
) {
    fun legOf(leg: MultisportLeg) = legs.firstOrNull { it.leg == leg }
    parseKey(editing.moving.value)?.let { (legId, index) ->
        val leg = legOf(legId)
        val intake = leg?.schedule?.intakes?.firstOrNull { it.index == index }
        if (leg == null || intake == null) {
            editing.moving.value = ""
        } else {
            LegMoveDialog(
                state,
                leg,
                intake,
                startAtMs,
                onMove = { minutes ->
                    actions.onMove(leg.leg, index, minutes).also { if (it) editing.markEdited(leg.leg) }
                },
                onClose = { editing.moving.value = "" }
            )
        }
    }
    parseKey(editing.removing.value)?.let { (legId, index) ->
        val leg = legOf(legId)
        val intake = leg?.schedule?.intakes?.firstOrNull { it.index == index }
        if (leg == null || intake == null) {
            editing.removing.value = ""
        } else {
            ConfirmDialog(
                title = stringResource(R.string.schedule_remove_confirm_title),
                text = stringResource(
                    R.string.schedule_remove_confirm_text,
                    ScheduleFormat.relative(leg.span.startMinutes + intake.atMinutes),
                    intake.label
                ),
                confirm = stringResource(R.string.schedule_remove_confirm),
                onConfirm = {
                    editing.removing.value = ""
                    editing.markEdited(leg.leg)
                    actions.onRemove(leg.leg, index)
                },
                onDismiss = { editing.removing.value = "" },
                danger = true
            )
        }
    }
    MultisportLeg.entries.firstOrNull { it.name == editing.adding.value }?.let { legId ->
        val leg = legOf(legId)
        if (leg == null || leg.schedule == null || leg.addableLines.isEmpty()) {
            editing.adding.value = ""
        } else {
            LegAddDialog(
                state,
                leg,
                startAtMs,
                onAdd = { key, quantity, minutes ->
                    actions.onAdd(leg.leg, key, quantity, minutes).also { if (it) editing.markEdited(leg.leg) }
                },
                onClose = { editing.adding.value = "" }
            )
        }
    }
    MultisportLeg.entries.firstOrNull { it.name == editing.regenerating.value }?.let { legId ->
        ConfirmDialog(
            title = stringResource(R.string.schedule_regenerate_confirm_title),
            text = stringResource(R.string.schedule_regenerate_confirm_text),
            confirm = stringResource(R.string.schedule_regenerate_confirm),
            onConfirm = {
                editing.regenerating.value = ""
                editing.clearEdited(legId)
                actions.onRegenerate(legId)
            },
            onDismiss = { editing.regenerating.value = "" },
            danger = true
        )
    }
}

/**
 * Message d'une heure hors des bornes du segment : « Dans ce segment, choisis une heure entre 08:51 et 09:51. » ; `null`
 * si [minutes] (depuis le départ de la séance) tombe dans les bornes.
 */
@Composable
private fun outOfSegmentText(leg: LegScheduleState, minutes: Int, startAtMs: Long): String? {
    val bounds = leg.bounds ?: return null
    if (TriathlonScheduleModel.inBounds(minutes.toDouble(), leg)) return null
    return stringResource(
        R.string.schedule_tri_out_of_segment,
        ScheduleFormat.clock(startAtMs, bounds.start),
        ScheduleFormat.clock(startAtMs, bounds.endInclusive)
    )
}

/** Champ de l'heure (depuis le départ) ; erreur sous le champ, contour corail et icône (kit). */
@Composable
private fun LegTimeField(text: String, onText: (String) -> Unit, error: String?) {
    FuelTextField(
        value = text,
        onValueChange = onText,
        label = stringResource(R.string.schedule_time_label),
        error = error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun LegEditErrors(state: ScheduleUiState, leg: LegScheduleState) {
    val resources = LocalResources.current
    val parameters = leg.scheduleParameters ?: return
    leg.editErrors.forEach { error: InputError ->
        Text(
            error.text(resources, state.parameters, parameters),
            color = LocalFuelPalette.current.error,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun LegMoveDialog(
    state: ScheduleUiState,
    leg: LegScheduleState,
    intake: ScheduledIntake,
    startAtMs: Long,
    onMove: (Int) -> Boolean,
    onClose: () -> Unit
) {
    var text by rememberSaveable(intake.index) {
        mutableStateOf(ScheduleFormat.relative(leg.span.startMinutes + intake.atMinutes))
    }
    var invalid by rememberSaveable { mutableStateOf(false) }
    var outside by rememberSaveable { mutableStateOf<Int?>(null) }
    val outsideText = outside?.let { outOfSegmentText(leg, it, startAtMs) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.schedule_move_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit * 2)) {
                Text(intake.label)
                LegTimeField(
                    text,
                    {
                        text = it
                        invalid = false
                        outside = null
                    },
                    if (invalid) stringResource(R.string.schedule_time_invalid) else outsideText
                )
                LegEditErrors(state, leg)
            }
        },
        confirmButton = {
            ConfirmButtons(onClose) {
                val minutes = ScheduleFormat.parseMinutes(text)
                when {
                    minutes == null -> invalid = true
                    !TriathlonScheduleModel.inBounds(minutes.toDouble(), leg) -> outside = minutes
                    onMove(minutes) -> onClose()
                }
            }
        }
    )
}

@Composable
private fun LegAddDialog(
    state: ScheduleUiState,
    leg: LegScheduleState,
    startAtMs: Long,
    onAdd: (String, Double, Int) -> Boolean,
    onClose: () -> Unit
) {
    val choices = leg.addableLines
    var key by rememberSaveable { mutableStateOf(choices.first().key) }
    val line = choices.firstOrNull { it.key == key } ?: choices.first()
    var quantityText by rememberSaveable(key) { mutableStateOf(SessionFormat.number(line.step, 1)) }
    var timeText by rememberSaveable { mutableStateOf("") }
    var quantityInvalid by rememberSaveable { mutableStateOf(false) }
    var timeInvalid by rememberSaveable { mutableStateOf(false) }
    var outside by rememberSaveable { mutableStateOf<Int?>(null) }
    val outsideText = outside?.let { outOfSegmentText(leg, it, startAtMs) }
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
                LegTimeField(
                    timeText,
                    {
                        timeText = it
                        timeInvalid = false
                        outside = null
                    },
                    if (timeInvalid) stringResource(R.string.schedule_time_invalid) else outsideText
                )
                LegEditErrors(state, leg)
            }
        },
        confirmButton = {
            ConfirmButtons(onClose) {
                val quantity = quantityText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }
                val minutes = ScheduleFormat.parseMinutes(timeText)
                quantityInvalid = quantity == null
                timeInvalid = minutes == null
                when {
                    quantity == null || minutes == null -> Unit
                    !TriathlonScheduleModel.inBounds(minutes.toDouble(), leg) -> outside = minutes
                    onAdd(line.key, quantity, minutes) -> onClose()
                }
            }
        }
    )
}

private const val MAX_ICONS = 3
private const val WATER_EPSILON = 1e-6

/** Espace insécable entre un nombre et son unité. */
private const val NBSP = '\u00A0'
