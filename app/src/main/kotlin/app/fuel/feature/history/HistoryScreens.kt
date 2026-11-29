package app.fuel.feature.history

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.Sport
import app.fuel.data.model.Symptom
import app.fuel.feature.home.IntervalsLogo
import app.fuel.feature.profile.labelRes
import app.fuel.feature.session.SessionFormat
import app.fuel.reminders.ReminderPlan
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CARD_SHAPE = RoundedCornerShape(16.dp)
private val CARD_SPACING = 12.dp
private val MIN_TARGET = 48.dp
private val WHEN_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM yyyy · HH:mm", Locale.FRANCE)

/**
 * Palette validée (`principes.md`) appliquée aux composants Material 3 des écrans de l'historique et du ressenti
 * (puces, boutons, champ de saisie, barre de titre, dialogue) : le schéma M3 global n'est pas encore aligné (ticket
 * 024) et donnait des puces mauves et des boutons bleus, surtout en mode sombre.
 */
@Composable
internal fun HistoryTheme(content: @Composable () -> Unit) {
    val palette = LocalFuelPalette.current
    val scheme = MaterialTheme.colorScheme.copy(
        primary = palette.primary,
        onPrimary = palette.onPrimary,
        primaryContainer = palette.primaryContainer,
        onPrimaryContainer = palette.onPrimaryContainer,
        secondaryContainer = palette.primaryContainer,
        onSecondaryContainer = palette.onPrimaryContainer,
        background = palette.background,
        onBackground = palette.onSurface,
        surface = palette.background,
        onSurface = palette.onSurface,
        onSurfaceVariant = palette.onSurfaceVariant,
        surfaceContainer = palette.surface,
        surfaceContainerHigh = palette.surface,
        surfaceContainerHighest = palette.surface,
        outline = palette.onSurfaceVariant,
        outlineVariant = palette.outline,
        error = palette.error
    )
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, content = content)
}

/** Date et heure de départ (« sam. 28 nov. 2026 · 09:30 »), dans le fuseau du téléphone. */
internal fun formatWhen(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    WHEN_FORMAT.format(Instant.ofEpochMilli(epochMs).atZone(zone))

@StringRes
internal fun HistoryPeriod.labelRes(): Int = when (this) {
    HistoryPeriod.WEEK -> R.string.history_period_week
    HistoryPeriod.MONTH -> R.string.history_period_month
    HistoryPeriod.QUARTER -> R.string.history_period_quarter
    HistoryPeriod.YEAR -> R.string.history_period_year
    HistoryPeriod.ALL -> R.string.history_period_all
}

@StringRes
internal fun Symptom.labelRes(): Int = when (this) {
    Symptom.NAUSEA -> R.string.symptom_nausea
    Symptom.BLOATING -> R.string.symptom_bloating
    Symptom.CRAMPS -> R.string.symptom_cramps
    Symptom.BONK -> R.string.symptom_bonk
    Symptom.URGENCY -> R.string.symptom_urgency
}

private val ENERGY_LABELS = listOf(
    R.string.energy_1,
    R.string.energy_2,
    R.string.energy_3,
    R.string.energy_4,
    R.string.energy_5
)
private val COMFORT_LABELS = listOf(
    R.string.comfort_1,
    R.string.comfort_2,
    R.string.comfort_3,
    R.string.comfort_4,
    R.string.comfort_5
)

/** Libellé d'une note d'énergie (1 à 5). */
@StringRes
internal fun energyLabelRes(value: Int): Int = ENERGY_LABELS[(value - 1).coerceIn(0, ENERGY_LABELS.lastIndex)]

/** Libellé d'une note de confort digestif (1 à 5). */
@StringRes
internal fun comfortLabelRes(value: Int): Int = COMFORT_LABELS[(value - 1).coerceIn(0, COMFORT_LABELS.lastIndex)]

/** Titre d'une séance : nom de la séance Intervals.icu, sinon le sport. */
@Composable
internal fun recordTitle(record: SessionRecord): String =
    record.session.originName?.takeIf { it.isNotBlank() } ?: stringResource(record.session.sport.labelRes())

/** Actions de la liste de l'historique. */
data class HistoryActions(
    val onSelectSport: (Sport?) -> Unit = {},
    val onSelectPeriod: (HistoryPeriod) -> Unit = {},
    val onOpen: (Long) -> Unit = {}
)

/** Onglet « Historique » (HIS-3 CA1) : filtres sport et période, puis les séances, plus récentes d'abord. */
@Composable
fun HistoryContent(ui: HistoryUi, actions: HistoryActions = HistoryActions()) = HistoryTheme {
    val palette = LocalFuelPalette.current
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(CARD_SPACING),
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        item {
            Text(
                stringResource(R.string.history_screen_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Medium,
                color = palette.onSurface,
                modifier = Modifier.semantics { heading() }
            )
        }
        item { HistoryFiltersRow(ui.filters, actions) }
        if (!ui.loading && ui.records.isEmpty()) {
            item {
                val filtered = ui.filters != HistoryFilters()
                Text(
                    stringResource(if (filtered) R.string.history_empty_filtered else R.string.history_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            }
        }
        items(ui.records, key = { it.session.id }) { record -> HistoryItemCard(record, actions.onOpen) }
    }
}

@Composable
private fun HistoryFiltersRow(filters: HistoryFilters, actions: HistoryActions) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ChipRow(
            R.string.history_filter_sport,
            listOf<Sport?>(null) + Sport.entries,
            selected = filters.sport,
            label = { sport -> stringResource(sport?.labelRes() ?: R.string.history_sport_all) },
            onSelect = actions.onSelectSport
        )
        ChipRow(
            R.string.history_filter_period,
            HistoryPeriod.entries,
            selected = filters.period,
            label = { stringResource(it.labelRes()) },
            onSelect = actions.onSelectPeriod
        )
    }
}

@Composable
private fun <T> ChipRow(
    @StringRes titleRes: Int,
    choices: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit
) {
    val title = stringResource(titleRes)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalScroll(rememberScrollState())
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = LocalFuelPalette.current.onSurfaceVariant)
        choices.forEach { choice ->
            val text = label(choice)
            FilterChip(
                selected = choice == selected,
                onClick = { onSelect(choice) },
                label = { Text(text) },
                modifier = Modifier
                    .heightIn(min = MIN_TARGET)
                    .semantics { contentDescription = "$title : $text" }
            )
        }
    }
}

@Composable
private fun HistoryItemCard(record: SessionRecord, onOpen: (Long) -> Unit) {
    val palette = LocalFuelPalette.current
    val resources = LocalResources.current
    val session = record.session
    val title = recordTitle(record)
    Card(
        onClick = { onOpen(session.id) },
        shape = CARD_SHAPE,
        colors = CardDefaults.cardColors(containerColor = palette.surface, contentColor = palette.onSurface),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MIN_TARGET)
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                painterResource(session.sport.iconRes()),
                contentDescription = null,
                tint = palette.primary,
                modifier = Modifier.size(28.dp)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (session.origin == SessionOrigin.INTERVALS) {
                        IntervalsLogo(
                            Modifier
                                .padding(start = 8.dp)
                                .heightIn(max = 20.dp)
                        )
                    }
                }
                Text(
                    formatWhen(record.startMs),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
                Text(
                    stringResource(
                        R.string.history_item_sport_duration,
                        stringResource(session.sport.labelRes()),
                        SessionFormat.duration(resources, record.actualMinutes)
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                KindBadge(record.kind)
                if (record.correctable) {
                    Text(
                        if (record.hasPlan) {
                            stringResource(
                                R.string.history_item_carbs,
                                SessionFormat.number(record.carbs.realized),
                                SessionFormat.number(record.carbs.planned)
                            )
                        } else {
                            stringResource(
                                R.string.history_item_carbs_no_plan,
                                SessionFormat.number(record.carbs.realized)
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    val feedback = record.feedback
                    Text(
                        if (feedback != null) {
                            stringResource(R.string.history_item_feedback, feedback.energy, feedback.digestiveComfort)
                        } else {
                            stringResource(R.string.history_item_no_feedback)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (feedback != null) palette.onSurface else palette.belowTarget
                    )
                }
            }
        }
    }
}

/** Situation écrite (jamais la couleur seule) d'une séance interrompue ou non démarrée. */
@Composable
private fun KindBadge(kind: RecordKind) {
    val text = when (kind) {
        RecordKind.DONE -> return
        RecordKind.ABANDONED -> R.string.history_kind_abandoned
        RecordKind.NOT_STARTED -> R.string.history_kind_not_started
        RecordKind.IN_PROGRESS -> R.string.history_kind_in_progress
    }
    val palette = LocalFuelPalette.current
    Text(
        stringResource(text),
        style = MaterialTheme.typography.labelLarge,
        color = palette.belowTarget,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(palette.belowTargetContainer)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

/** Actions de la fiche d'une séance. */
data class SessionRecordActions(
    val onBack: () -> Unit = {},
    val onSetTaken: (Long, Boolean) -> Unit = { _, _ -> },
    val onMarkAllTaken: () -> Unit = {},
    val onRecordAsDone: () -> Unit = {},
    val onFeedback: () -> Unit = {},
    val onDelete: () -> Unit = {},
    /** Séance en cours (BUG-039) : ouvrir l'écran « Séance en cours ». */
    val onOpenLive: () -> Unit = {}
)

/**
 * Fiche d'une séance (HIS-3 CA2) : origine, prévu vs réalisé (boisson « estimée »), ressenti, prises corrigeables,
 * suppression après confirmation (HIS-1 CA3). Séance en cours (BUG-039) : lecture seule, lien vers l'écran de la
 * séance ; ni « Enregistrer comme faite », ni corrections, ni suppression.
 */
@Composable
fun SessionRecordContent(ui: SessionRecordUi, actions: SessionRecordActions = SessionRecordActions()) = HistoryTheme {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    if (confirmDelete && ui.record?.deletable == true) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.record_delete_title)) },
            text = { Text(stringResource(R.string.record_delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    actions.onDelete()
                }) { Text(stringResource(R.string.record_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.record_delete_cancel)) }
            }
        )
    }
    SubScreen(titleRes = R.string.record_title, onBack = actions.onBack) {
        val record = ui.record
        when {
            ui.loading -> Unit

            record == null -> Text(stringResource(R.string.record_not_found), Modifier.padding(vertical = 16.dp))

            else -> Column(
                verticalArrangement = Arrangement.spacedBy(CARD_SPACING),
                modifier = Modifier.padding(vertical = 16.dp)
            ) {
                RecordHeader(record)
                when (record.kind) {
                    RecordKind.NOT_STARTED -> NotStartedCard(actions.onRecordAsDone)

                    RecordKind.ABANDONED -> Text(
                        stringResource(R.string.record_abandoned_text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LocalFuelPalette.current.onSurfaceVariant
                    )

                    RecordKind.IN_PROGRESS -> InProgressCard(actions.onOpenLive)

                    RecordKind.DONE -> Unit
                }
                PlannedVsRealizedCard(record)
                if (record.correctable) FeedbackCard(record.feedback, actions.onFeedback)
                IntakesCard(record, actions)
                if (record.deletable) {
                    TextButton(
                        onClick = { confirmDelete = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = LocalFuelPalette.current.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MIN_TARGET)
                    ) { Text(stringResource(R.string.record_delete)) }
                }
            }
        }
    }
}

@Composable
private fun RecordHeader(record: SessionRecord) {
    val palette = LocalFuelPalette.current
    val resources = LocalResources.current
    val session = record.session
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            recordTitle(record),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            stringResource(R.string.record_when, formatWhen(record.startMs), stringResource(session.sport.labelRes())),
            style = MaterialTheme.typography.bodyLarge
        )
        Text(
            stringResource(
                R.string.record_duration,
                SessionFormat.duration(resources, record.actualMinutes),
                SessionFormat.duration(resources, session.durationMin.toDouble())
            ),
            style = MaterialTheme.typography.bodyLarge
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            val fromIntervals = session.origin == SessionOrigin.INTERVALS
            val name = session.originName?.takeIf { it.isNotBlank() }
            Text(
                when {
                    !fromIntervals -> stringResource(R.string.record_origin_manual)
                    name != null -> stringResource(R.string.record_origin_intervals, name)
                    else -> stringResource(R.string.record_origin_intervals_unnamed)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (fromIntervals) {
                IntervalsLogo(
                    Modifier
                        .padding(start = 8.dp)
                        .heightIn(max = 20.dp)
                )
            }
        }
    }
}

@Composable
private fun RecordCard(content: @Composable () -> Unit) {
    val palette = LocalFuelPalette.current
    Card(
        shape = CARD_SHAPE,
        colors = CardDefaults.cardColors(containerColor = palette.surface, contentColor = palette.onSurface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
private fun CardTitle(@StringRes titleRes: Int) {
    Text(
        stringResource(titleRes),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun NotStartedCard(onRecordAsDone: () -> Unit) {
    RecordCard {
        Text(stringResource(R.string.record_not_started_text), style = MaterialTheme.typography.bodyLarge)
        Button(
            onClick = onRecordAsDone,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
        ) { Text(stringResource(R.string.record_mark_done)) }
    }
}

/** Séance démarrée depuis l'accueil pendant que sa fiche était ouverte (BUG-039) : elle se suit sur son écran. */
@Composable
private fun InProgressCard(onOpenLive: () -> Unit) {
    RecordCard {
        Text(stringResource(R.string.record_in_progress_text), style = MaterialTheme.typography.bodyLarge)
        Button(
            onClick = onOpenLive,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
        ) { Text(stringResource(R.string.record_open_live)) }
    }
}

@Composable
private fun PlannedVsRealizedCard(record: SessionRecord) {
    val palette = LocalFuelPalette.current
    RecordCard {
        CardTitle(R.string.record_planned_vs_realized)
        Row {
            Spacer(Modifier.weight(1f))
            ColumnHeader(R.string.record_column_planned)
            ColumnHeader(R.string.record_column_realized)
        }
        NutrientRow(R.string.record_carbs, R.string.record_value_g, record.carbs, record.hasPlan)
        HorizontalDivider(color = palette.outline)
        NutrientRow(R.string.record_water, R.string.record_value_ml, record.water, record.hasPlan)
        HorizontalDivider(color = palette.outline)
        NutrientRow(R.string.record_sodium, R.string.record_value_mg, record.sodium, record.hasPlan)
        if (record.intakes.isNotEmpty()) {
            Text(
                stringResource(R.string.record_intakes_count, record.takenCount, record.intakes.size),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        record.realizedCarbsPerHour?.let { rate ->
            Text(
                stringResource(
                    R.string.record_carbs_rate,
                    SessionFormat.number(rate),
                    SessionFormat.number(record.session.targetCarbsGph)
                ),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Text(
            stringResource(R.string.record_declarative_note),
            style = MaterialTheme.typography.bodySmall,
            color = palette.onSurfaceVariant
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.ColumnHeader(@StringRes res: Int) {
    Text(
        stringResource(res),
        style = MaterialTheme.typography.labelLarge,
        color = LocalFuelPalette.current.onSurfaceVariant,
        textAlign = TextAlign.End,
        modifier = Modifier.weight(1f)
    )
}

/**
 * Ligne « Glucides | prévu | réalisé » et sa barre (réalisé / prévu, style des barres du 026 : coins arrondis,
 * palette validée, valeur toujours écrite à côté). Lue d'un seul tenant (« Glucides : prévu 150 g, réalisé 120 g »).
 */
@Composable
private fun NutrientRow(@StringRes labelRes: Int, @StringRes unitRes: Int, value: NutrientRecord, hasPlan: Boolean) {
    val palette = LocalFuelPalette.current
    val label = stringResource(labelRes)
    val planned = when {
        value.byThirst -> stringResource(R.string.record_by_thirst)
        !hasPlan -> stringResource(R.string.record_no_plan)
        else -> stringResource(unitRes, SessionFormat.number(value.planned))
    }
    val realized = stringResource(unitRes, SessionFormat.number(value.realized))
    val estimate = value.estimatedDrink.takeIf { it > 0.0 }
        ?.let { stringResource(R.string.record_estimated, stringResource(unitRes, SessionFormat.number(it))) }
    val description = stringResource(R.string.record_row_description, label, planned, realized) +
        (estimate?.let { ", $it" } ?: "")
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.clearAndSetSemantics { contentDescription = description }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                planned,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
            Text(
                realized,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
        if (!value.byThirst && hasPlan && value.planned > 0.0) {
            val fraction = (value.realized / value.planned).coerceIn(0.0, 1.0).toFloat()
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.outline)
            ) {
                if (fraction > 0f) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.primary)
                    )
                }
            }
        }
        estimate?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant)
        }
    }
}

@Composable
private fun FeedbackCard(feedback: FeedbackEntity?, onFeedback: () -> Unit) {
    RecordCard {
        CardTitle(R.string.record_feedback_title)
        if (feedback == null) {
            Text(stringResource(R.string.record_feedback_none), style = MaterialTheme.typography.bodyLarge)
        } else {
            Text(
                stringResource(
                    R.string.record_energy,
                    feedback.energy,
                    stringResource(energyLabelRes(feedback.energy))
                ),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                stringResource(
                    R.string.record_comfort,
                    feedback.digestiveComfort,
                    stringResource(comfortLabelRes(feedback.digestiveComfort))
                ),
                style = MaterialTheme.typography.bodyLarge
            )
            val symptoms = Symptom.entries.filter { it in feedback.symptoms }.map { stringResource(it.labelRes()) }
            Text(
                if (symptoms.isEmpty()) {
                    stringResource(R.string.record_no_symptoms)
                } else {
                    stringResource(R.string.record_symptoms, symptoms.joinToString(", "))
                },
                style = MaterialTheme.typography.bodyLarge
            )
            feedback.comment?.let { Text("« $it »", style = MaterialTheme.typography.bodyLarge) }
        }
        OutlinedButton(
            onClick = onFeedback,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MIN_TARGET)
        ) {
            Text(stringResource(if (feedback == null) R.string.record_feedback_add else R.string.record_feedback_edit))
        }
    }
}

@StringRes
private fun IntakeStatus.labelRes(): Int = when (this) {
    IntakeStatus.TAKEN -> R.string.record_intake_status_taken
    IntakeStatus.SKIPPED -> R.string.record_intake_status_skipped
    IntakeStatus.MISSED -> R.string.record_intake_status_missed
    IntakeStatus.PENDING, IntakeStatus.FIRED -> R.string.record_intake_status_pending
}

@Composable
private fun IntakesCard(record: SessionRecord, actions: SessionRecordActions) {
    RecordCard {
        CardTitle(R.string.record_intakes_title)
        if (record.intakes.isEmpty()) {
            Text(stringResource(R.string.record_intakes_none), style = MaterialTheme.typography.bodyLarge)
        }
        record.intakes.forEach { intake -> IntakeRow(intake, record.correctable, actions.onSetTaken) }
        if (record.correctable && record.intakes.any { it.status != IntakeStatus.TAKEN }) {
            OutlinedButton(
                onClick = actions.onMarkAllTaken,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MIN_TARGET)
            ) { Text(stringResource(R.string.record_mark_all_taken)) }
        }
    }
}

@Composable
private fun IntakeRow(intake: ScheduledIntakeEntity, correctable: Boolean, onSetTaken: (Long, Boolean) -> Unit) {
    val palette = LocalFuelPalette.current
    val time = ReminderPlan.formatSessionTime(intake.plannedOffsetSec * 1_000L)
    val taken = intake.status == IntakeStatus.TAKEN
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.record_intake_line, time, intake.label),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                stringResource(intake.status.labelRes()),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (taken) FontWeight.Bold else FontWeight.Normal,
                color = if (taken) palette.primary else palette.onSurfaceVariant
            )
        }
        if (correctable) {
            val description = stringResource(
                if (taken) R.string.record_intake_mark_not_taken_for else R.string.record_intake_mark_taken_for,
                intake.label,
                time
            )
            OutlinedButton(
                onClick = { onSetTaken(intake.id, !taken) },
                modifier = Modifier
                    .heightIn(min = MIN_TARGET)
                    .semantics { contentDescription = description }
            ) {
                Text(
                    stringResource(
                        if (taken) R.string.record_intake_mark_not_taken else R.string.record_intake_mark_taken
                    )
                )
            }
        }
    }
}

/** Icône du sport (mêmes dessins que les vignettes de l'accueil, ticket 026). */
private fun Sport.iconRes(): Int = when (this) {
    Sport.CYCLING -> R.drawable.ic_sport_cycling
    Sport.RUNNING -> R.drawable.ic_sport_running
    Sport.TRAIL -> R.drawable.ic_sport_trail
}
