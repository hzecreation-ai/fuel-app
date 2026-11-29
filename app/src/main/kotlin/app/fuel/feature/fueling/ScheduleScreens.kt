package app.fuel.feature.fueling

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.Sport
import app.fuel.data.model.UserProfile
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.engine.schedule.IntakeLabeler
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.ScheduledIntake
import app.fuel.feature.session.SessionFormat
import app.fuel.feature.session.text
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.components.SubScreen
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
    val onMessageShown: () -> Unit = {}
)

@Composable
fun ScheduleRoute(viewModel: ScheduleViewModel, onExit: () -> Unit, onStart: (() -> Unit)? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()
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
            onMessageShown = viewModel::onMessageShown
        )
    )
}

/**
 * Horaires des prises, sans état (RAV-4) : intervalle, liste chronologique (heure relative et heure réelle, libellé,
 * glucides / eau / sodium), déplacer / supprimer / ajouter, totaux, éléments non placés, avertissements traduits,
 * enregistrement puis « Démarrer la séance ».
 */
@Composable
fun ScheduleContent(state: ScheduleUiState, actions: ScheduleActions) {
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
            }
        )
        scope.launch { snackbar.showSnackbar(text) }
        actions.onMessageShown()
    }

    val unsaved = state.hasUnsavedChanges
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = unsaved) { confirmLeave = true }
    if (confirmLeave && unsaved) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.schedule_unsaved_title)) },
            text = { Text(stringResource(R.string.schedule_unsaved_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    actions.onBack()
                }) { Text(stringResource(R.string.schedule_unsaved_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.schedule_cancel)) }
            }
        )
    }

    // Dialogues : prise à déplacer (index, 0 = aucun) et ajout ; survivent à la rotation.
    var moving by rememberSaveable { mutableIntStateOf(0) }
    var adding by rememberSaveable { mutableStateOf(false) }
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
        MoveDialog(state, intake, actions) { moving = 0 }
    }
    if (adding && schedule != null && state.addableLines.isNotEmpty()) {
        AddDialog(state, actions) { adding = false }
    }

    SubScreen(
        titleRes = R.string.schedule_title,
        onBack = { if (unsaved) confirmLeave = true else actions.onBack() },
        snackbar = snackbar,
        bottomBar = { if (state.editable && schedule != null) BottomActions(state, actions) }
    ) {
        val session = state.session
        when {
            state.notFound -> {
                Text(stringResource(R.string.schedule_not_found), modifier = Modifier.padding(vertical = 16.dp))
                return@SubScreen
            }

            state.lines.isEmpty() && schedule == null -> {
                Text(stringResource(R.string.schedule_no_plan), modifier = Modifier.padding(vertical = 16.dp))
                return@SubScreen
            }
        }
        if (session == null) return@SubScreen
        val start = session.plannedStartAt
        Text(
            stringResource(
                R.string.schedule_header,
                SessionFormat.duration(resources, session.durationMin.toDouble()),
                ScheduleFormat.clock(start, 0.0)
            ),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 8.dp)
        )
        if (!state.editable) {
            Text(stringResource(R.string.schedule_not_editable), modifier = Modifier.padding(vertical = 8.dp))
        } else {
            IntervalSection(state, actions)
        }

        Problems(state)

        Section(R.string.schedule_list_title)
        if (schedule != null) {
            if (schedule.intakes.isNotEmpty()) ScheduleViewToggle(view) { view = it }
            Totals(state, schedule)
            if (state.restoredFromSave) {
                Text(
                    stringResource(R.string.schedule_restored),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (schedule.intakes.isEmpty()) {
                Text(stringResource(R.string.schedule_empty), modifier = Modifier.padding(vertical = 8.dp))
            }
            // Ticket 032 : produits du plan par clé, pour afficher l'icône de chaque produit d'une prise.
            val products = state.lines.associate { it.key to it.snapshot }
            if (view == ScheduleView.TIMELINE && schedule.intakes.isNotEmpty()) {
                // Ticket 030 : frise dans le temps ; toucher un point en affiche le détail (déplacer / supprimer).
                ScheduleTimelineSection(
                    schedule = schedule,
                    products = products,
                    restoredKeys = state.restoredKeys,
                    hydration = state.hydration,
                    sport = session.sport,
                    startAtMs = start,
                    selected = selectedIntake,
                    onSelect = { selectedIntake = it },
                    editable = state.editable,
                    onMove = {
                        actions.onClearEditErrors()
                        // Les prises sont renumérotées après un déplacement : le détail se referme.
                        selectedIntake = 0
                        moving = it.index
                    },
                    onRemove = {
                        selectedIntake = 0
                        actions.onRemove(it.index)
                    }
                )
            }
            // Liste détaillée du ticket 014, accessible par la bascule (ticket 030, CA3).
            if (view == ScheduleView.LIST) {
                schedule.intakes.forEach { intake ->
                    IntakeRow(
                        intake = intake,
                        schedule = schedule,
                        products = products,
                        startAtMs = start,
                        editable = state.editable,
                        onMove = {
                            actions.onClearEditErrors()
                            moving = intake.index
                        },
                        onRemove = { actions.onRemove(intake.index) }
                    )
                }
            }
            if (state.editable && state.addableLines.isNotEmpty()) {
                OutlinedButton(
                    onClick = {
                        actions.onClearEditErrors()
                        adding = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.schedule_add)) }
            }
        }
        state.hydration?.let { HydrationSection(state, it, session.sport, start, actions) }
        Spacer(Modifier.height(16.dp))
    }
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
    Section(R.string.schedule_hydration_title)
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
            val milestone = if (sport == Sport.CYCLING) {
                R.string.schedule_hydration_bottle_done
            } else {
                R.string.schedule_hydration_flask_done
            }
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
            Text(
                stringResource(R.string.schedule_hydration_thirst),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    if (!state.editable || track.shortSession || !track.planned) return
    Text(
        stringResource(R.string.schedule_hydration_rhythm_label),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = 8.dp)
    )
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        UserProfile.HYDRATION_RHYTHM_CHOICES_MIN.forEach { minutes ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = minutes == state.rhythm,
                        onClick = { actions.onRhythm(minutes) },
                        role = Role.RadioButton
                    )
                    .padding(end = 8.dp)
            ) {
                RadioButton(selected = minutes == state.rhythm, onClick = null)
                Text(stringResource(R.string.schedule_hydration_rhythm_choice, minutes))
            }
        }
    }
    if (state.rhythm != state.defaultRhythm) {
        TextButton(onClick = actions.onSaveDefaultRhythm, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.schedule_default_rhythm, state.rhythm))
        }
    }
}

@Composable
private fun Section(@StringRes title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier
            .padding(top = 20.dp, bottom = 4.dp)
            .semantics { heading() }
    )
}

@Composable
private fun IntervalSection(state: ScheduleUiState, actions: ScheduleActions) {
    Section(R.string.schedule_interval_title)
    OutlinedTextField(
        value = state.intervalText,
        onValueChange = actions.onIntervalText,
        label = { Text(stringResource(R.string.schedule_interval_label)) },
        singleLine = true,
        isError = state.intervalFormatError,
        supportingText = if (state.intervalFormatError) {
            { Text(stringResource(R.string.schedule_interval_invalid)) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth()
    )
    OutlinedButton(
        onClick = actions.onRegenerate,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .heightIn(min = 48.dp)
    ) { Text(stringResource(R.string.schedule_regenerate)) }
    Text(
        stringResource(R.string.schedule_regenerate_help),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    val value = state.intervalValue
    // Seulement pour une valeur dans les bornes (BUG-026).
    if (value != null && state.canSaveDefaultInterval) {
        TextButton(
            onClick = actions.onSaveDefaultInterval,
            modifier = Modifier.heightIn(min = 48.dp)
        ) { Text(stringResource(R.string.schedule_default_interval, value.toString())) }
    } else {
        Text(
            stringResource(R.string.schedule_default_interval_current, state.defaultInterval.toString()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

/** Erreurs du moteur, avertissements traduits et produits non placés. */
@Composable
private fun Problems(state: ScheduleUiState) {
    val resources = LocalResources.current
    val schedule = state.schedule
    val warnings = schedule?.warnings.orEmpty()
    val unplaced = schedule?.unplaced.orEmpty()
    if (state.errors.isEmpty() && warnings.isEmpty() && unplaced.isEmpty()) return
    Card(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.schedule_warnings_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() }
            )
            state.errors.forEach { Text("• " + it.text(resources, state.parameters)) }
            warnings.forEach { Text("• " + it.text(resources, state.parameters)) }
            if (unplaced.isNotEmpty() && schedule != null) {
                val label = IntakeLabeler(schedule.parameters.maxLabelLength).label(unplaced, schedule.names)
                Text(stringResource(R.string.schedule_unplaced_title) + " : " + label)
            }
        }
    }
}

@Composable
private fun Totals(state: ScheduleUiState, schedule: IntakeSchedule) {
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
        style = MaterialTheme.typography.bodyMedium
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
            color = MaterialTheme.colorScheme.onSurfaceVariant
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
            color = MaterialTheme.colorScheme.error
        )
    }
}

@Composable
private fun IntakeRow(
    intake: ScheduledIntake,
    schedule: IntakeSchedule,
    products: Map<String, ProductSnapshot>,
    startAtMs: Long,
    editable: Boolean,
    onMove: () -> Unit,
    onRemove: () -> Unit
) {
    val relative = ScheduleFormat.relative(intake.atMinutes)
    val clock = ScheduleFormat.clock(startAtMs, intake.atMinutes)
    val values = stringResource(
        R.string.schedule_intake_values,
        SessionFormat.number(intake.carbsGrams),
        SessionFormat.number(intake.waterMl),
        SessionFormat.number(intake.sodiumMg)
    )
    val forbidden = ScheduleMapping.inNoCarbWindow(intake, schedule)
    val forbiddenText = stringResource(R.string.schedule_intake_no_carb_window)
    val description =
        stringResource(R.string.schedule_intake_description, intake.index, relative, clock, intake.label, values) +
            if (forbidden) " $forbiddenText" else ""
    Card(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                // TalkBack lit la prise d'un seul tenant (heure relative, heure réelle, libellé, valeurs).
                Column(
                    Modifier
                        .weight(1f)
                        .clearAndSetSemantics { contentDescription = description }
                ) {
                    Text(
                        stringResource(R.string.schedule_intake_time, relative, clock),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(intake.label, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        values,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (forbidden) {
                        Text(
                            forbiddenText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                // Ticket 032 : icône de chaque produit de la prise, libellée par son nom.
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(start = 8.dp)) {
                    intake.portions.mapNotNull { products[it.item.id] }.distinct().take(MAX_INTAKE_ICONS).forEach {
                        ProductIconBadge(it, size = 36.dp)
                    }
                }
            }
            if (editable) {
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    val moveFor = stringResource(R.string.schedule_move_for, relative, intake.label)
                    val removeFor = stringResource(R.string.schedule_remove_for, relative, intake.label)
                    TextButton(
                        onClick = onMove,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = moveFor }
                    ) { Text(stringResource(R.string.schedule_move)) }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = onRemove,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = removeFor }
                    ) { Text(stringResource(R.string.schedule_remove)) }
                }
            }
        }
    }
}

@Composable
private fun BottomActions(state: ScheduleUiState, actions: ScheduleActions) {
    Surface(tonalElevation = 3.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.ime)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            if (state.readyToStart) {
                if (actions.onStart == null) {
                    Text(
                        stringResource(R.string.schedule_start_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = { actions.onStart?.invoke() },
                    enabled = actions.onStart != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.schedule_start)) }
            } else {
                Button(
                    onClick = actions.onSave,
                    enabled = state.canSave,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.schedule_save)) }
            }
        }
    }
}

@Composable
private fun TimeField(text: String, onText: (String) -> Unit, invalid: Boolean) {
    OutlinedTextField(
        value = text,
        onValueChange = onText,
        label = { Text(stringResource(R.string.schedule_time_label)) },
        singleLine = true,
        isError = invalid,
        supportingText = if (invalid) {
            { Text(stringResource(R.string.schedule_time_invalid)) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun EditErrors(state: ScheduleUiState) {
    val resources = LocalResources.current
    state.editErrors.forEach {
        Text(
            it.text(resources, state.parameters),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun MoveDialog(state: ScheduleUiState, intake: ScheduledIntake, actions: ScheduleActions, onClose: () -> Unit) {
    var text by rememberSaveable(intake.index) { mutableStateOf(ScheduleFormat.relative(intake.atMinutes)) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.schedule_move_title)) },
        text = {
            Column {
                Text(intake.label, modifier = Modifier.padding(bottom = 8.dp))
                TimeField(text, {
                    text = it
                    invalid = false
                }, invalid)
                EditErrors(state)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val minutes = ScheduleFormat.parseMinutes(text)
                if (minutes == null) {
                    invalid = true
                } else if (actions.onMove(intake.index, minutes)) {
                    onClose()
                }
            }) { Text(stringResource(R.string.schedule_confirm)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.schedule_cancel)) } }
    )
}

@Composable
private fun AddDialog(state: ScheduleUiState, actions: ScheduleActions, onClose: () -> Unit) {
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
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.schedule_add_product), style = MaterialTheme.typography.titleSmall)
                Column(Modifier.selectableGroup()) {
                    choices.forEach { item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = item.key == key,
                                    onClick = { key = item.key },
                                    role = Role.RadioButton
                                )
                        ) {
                            RadioButton(selected = item.key == key, onClick = null)
                            ProductIconBadge(
                                icon = item.snapshot.displayIcon,
                                accent = item.snapshot.accent,
                                contentDescription = null, // le nom suit en texte
                                modifier = Modifier.padding(start = 8.dp),
                                size = 32.dp
                            )
                            Text(item.snapshot.name, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
                OutlinedTextField(
                    value = quantityText,
                    onValueChange = {
                        quantityText = it
                        quantityInvalid = false
                    },
                    label = { Text(stringResource(R.string.schedule_quantity_label)) },
                    singleLine = true,
                    isError = quantityInvalid,
                    supportingText = if (quantityInvalid) {
                        { Text(stringResource(R.string.schedule_quantity_invalid)) }
                    } else {
                        null
                    },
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
            TextButton(onClick = {
                val quantity = quantityText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }
                val minutes = ScheduleFormat.parseMinutes(timeText)
                quantityInvalid = quantity == null
                timeInvalid = minutes == null
                if (quantity != null && minutes != null && actions.onAdd(line.key, quantity, minutes)) onClose()
            }) { Text(stringResource(R.string.schedule_confirm)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.schedule_cancel)) } }
    )
}

/** Icônes affichées au plus sur une prise (ticket 032) : le libellé nomme de toute façon tous les produits. */
private const val MAX_INTAKE_ICONS = 3
