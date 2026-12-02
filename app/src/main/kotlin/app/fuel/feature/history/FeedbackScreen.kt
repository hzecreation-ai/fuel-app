package app.fuel.feature.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.fuel.R
import app.fuel.data.model.Symptom
import app.fuel.engine.composition.Nutrient
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.ActionPair
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.FuelTextField
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.components.ShapeGauge
import app.fuel.ui.components.SubScreen
import app.fuel.ui.components.labelRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette

/** Actions du formulaire de ressenti. */
data class FeedbackActions(
    /** Réponse à une question (effort, forme, digestion). */
    val onSelect: (FeedbackScale, Int) -> Unit = { _, _ -> },
    val onToggleSymptom: (Symptom) -> Unit = {},
    val onComment: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    /** « Plus tard » (fin de séance) ou « Annuler » (depuis la fiche) : rien n'est enregistré, la séance reste. */
    val onDismiss: () -> Unit = {}
)

/**
 * Formulaire de ressenti (HIS-2 CA1, direction J, ticket 072), ignorable. [afterSession] : ouvert à l'arrêt de la
 * séance (titre « Séance terminée », résumé en trois jauges « réalisé sur prévu », « Plus tard ») ; sinon depuis la
 * fiche (« Annuler »).
 *
 * Rapide (ticket 034, ≤ 30 s, sans clavier) : une question par bloc ([FeelingScale], aucune présélection), symptômes
 * en bascules, note libre facultative ; paire « Plus tard » + « Enregistrer le ressenti » flottante, toujours visible,
 * le principal actif dès que les trois questions ont une réponse (4 appuis en tout).
 *
 * BUG-112 : avec une saisie non enregistrée ([FeedbackUi.hasUnsavedChanges]), la flèche, le retour système, « Plus
 * tard » et « Annuler » demandent confirmation ; sans saisie, sortie directe. La boîte survit à la rotation.
 */
@Composable
fun FeedbackContent(ui: FeedbackUi, afterSession: Boolean, actions: FeedbackActions = FeedbackActions()) {
    val form = ui.form
    val unsaved = ui.hasUnsavedChanges
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val requestLeave = { if (unsaved) confirmLeave = true else actions.onDismiss() }
    BackHandler(enabled = unsaved) { confirmLeave = true }
    if (confirmLeave && unsaved) {
        LeaveDialog(
            onLeave = {
                confirmLeave = false
                actions.onDismiss()
            },
            onStay = { confirmLeave = false }
        )
    }
    val record = ui.record
    SubScreen(
        titleRes = if (afterSession) R.string.feedback_done_title else R.string.feedback_title,
        onBack = requestLeave,
        floatingAction = if (record != null) {
            { FeedbackAction(form, ui.saving, afterSession, actions.onSave, requestLeave) }
        } else {
            null
        }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
            modifier = Modifier.padding(vertical = FuelDimens.blockGap)
        ) {
            if (ui.notFound) {
                Text(stringResource(R.string.record_not_found), style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            if (record == null) return@Column
            if (afterSession) {
                SessionSummary(record)
            } else {
                Text(
                    "${recordTitle(record)} · ${formatWhen(record.startMs)}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = LocalFuelPalette.current.onSurfaceVariant
                )
            }
            FeelingScale(
                FeedbackScale.EFFORT,
                form.effort,
                actions.onSelect,
                instruction = R.string.feedback_effort_instruction
            )
            FeelingScale(FeedbackScale.FORM, form.form, actions.onSelect)
            FeelingScale(
                FeedbackScale.DIGESTION,
                form.digestion,
                actions.onSelect,
                footer = if (form.digestion == null) {
                    { LegacyComfortNote(form.legacyDigestiveComfort) }
                } else {
                    null
                }
            )
            SymptomsBlock(form.symptoms, actions.onToggleSymptom)
            FuelTextField(
                value = form.comment,
                onValueChange = actions.onComment,
                label = stringResource(R.string.feedback_comment),
                singleLine = false,
                supportingText = stringResource(
                    R.string.feedback_comment_counter,
                    form.comment.length,
                    FeedbackForm.COMMENT_MAX_LENGTH
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Boîte de BUG-112 : deux choix de même poids (boutons texte), l'action destructrice « Quitter » n'est pas mise en
 * avant. « Annuler » ferme la boîte et laisse l'écran tel quel.
 */
@Composable
private fun LeaveDialog(onLeave: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text(stringResource(R.string.feedback_unsaved_title)) },
        text = { Text(stringResource(R.string.feedback_unsaved_text)) },
        confirmButton = {
            FuelButton(
                text = stringResource(R.string.feedback_unsaved_leave),
                onClick = onLeave,
                variant = FuelButtonVariant.Text,
                size = FuelButtonSize.Medium
            )
        },
        dismissButton = {
            FuelButton(
                text = stringResource(R.string.feedback_unsaved_stay),
                onClick = onStay,
                variant = FuelButtonVariant.Text,
                size = FuelButtonSize.Medium
            )
        }
    )
}

/**
 * Action flottante : rappel des réponses manquantes, puis la paire « Plus tard » (ou « Annuler ») + « Enregistrer le
 * ressenti ». À 200 %, la paire s'empile d'elle-même (principal en bas).
 */
@Composable
private fun FeedbackAction(
    form: FeedbackForm,
    saving: Boolean,
    afterSession: Boolean,
    onSave: () -> Unit,
    onLeave: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)) {
        if (!form.canSave) {
            Text(
                stringResource(R.string.feedback_missing),
                style = MaterialTheme.typography.bodySmall,
                color = LocalFuelPalette.current.onSurfaceVariant
            )
        }
        ActionPair(
            primaryText = stringResource(R.string.feedback_save),
            onPrimary = onSave,
            primaryEnabled = form.canSave && !saving,
            primaryLoading = saving,
            secondaryText = stringResource(if (afterSession) R.string.feedback_later else R.string.feedback_cancel),
            onSecondary = onLeave
        )
    }
}

/**
 * Résumé de fin de séance (§3.10) : nom, durée, prises « Pris », puis trois jauges « réalisé sur prévu » (mêmes
 * écarts et mêmes phrases que la fiche, ticket 071). Sans plan : glucides réalisés seuls.
 */
@Composable
private fun SessionSummary(record: SessionRecord) {
    val resources = LocalResources.current
    val palette = LocalFuelPalette.current
    val comparison = remember(record) { RecordComparisonModel.of(record) }
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)) {
        Text(recordTitle(record), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.feedback_summary_duration, durationText(resources, record.actualMinutes)),
            style = MaterialTheme.typography.bodyLarge
        )
        if (record.intakes.isNotEmpty()) {
            Text(
                stringResource(R.string.record_intakes_count, record.takenCount, record.intakes.size),
                style = MaterialTheme.typography.bodyLarge,
                color = palette.onSurfaceVariant
            )
        }
        when {
            comparison.showsGauges -> SummaryGauges(comparison)

            record.hasPlan -> Text(
                stringResource(
                    R.string.feedback_summary_carbs,
                    SessionFormat.number(record.carbs.realized),
                    SessionFormat.number(record.carbs.planned)
                ),
                style = MaterialTheme.typography.bodyLarge
            )

            else -> Text(
                stringResource(R.string.feedback_summary_carbs_no_plan, SessionFormat.number(record.carbs.realized)),
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

/** Les trois jauges de front ; en lignes dès que la police agrandie fait passer la jauge en ligne. */
@Composable
private fun SummaryGauges(comparison: RecordComparison) {
    val inline = NutrientKit.usesGaugeInlineLayout(LocalDensity.current.fontScale)
    if (inline) {
        Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)) {
            comparison.nutrients.forEach { SummaryGauge(it, inline, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            comparison.nutrients.forEach { SummaryGauge(it, inline, Modifier.width(FuelDimens.gauge)) }
        }
    }
}

/** Unité affichée d'un nutriment. */
@Composable
private fun unitOf(nutrient: Nutrient): String = stringResource(
    when (nutrient) {
        Nutrient.CARBS -> R.string.history_j_unit_g
        Nutrient.WATER -> R.string.history_j_unit_ml
        Nutrient.SODIUM -> R.string.history_j_unit_mg
    }
)

/** Phrase d'écart au plan : courte (affichée sous la jauge) et longue (lue). */
@Composable
private fun gapTexts(comparison: NutrientComparison, unit: String): Pair<String, String> {
    val amount = NutrientKit.widenThousands(SessionFormat.number(comparison.amount))
    return when (comparison.gap) {
        PlanGap.AS_PLANNED -> stringResource(R.string.history_j_gap_as_planned).let { it to it }

        PlanGap.LESS -> stringResource(R.string.history_j_gap_less, amount, unit) to
            stringResource(R.string.history_j_gap_less_description, amount, unit)

        PlanGap.MORE -> stringResource(R.string.history_j_gap_more, amount, unit) to
            stringResource(R.string.history_j_gap_more_description, amount, unit)

        PlanGap.OFF_PLAN -> stringResource(R.string.history_j_gap_off_plan, amount, unit) to
            stringResource(R.string.history_j_gap_off_plan_description, amount, unit)

        PlanGap.NOT_PLANNED -> stringResource(R.string.history_j_gap_not_planned).let { it to it }

        PlanGap.BY_THIRST -> stringResource(R.string.history_j_gap_by_thirst) to
            stringResource(R.string.history_j_gap_by_thirst_description)
    }
}

/**
 * Jauge d'un nutriment au résumé : réalisé sur prévu, phrase d'écart, part estimée. Mêmes textes que la jauge de la
 * fiche (ticket 071), lue d'un seul tenant (« Glucides : 65 g réalisés sur 90 g prévus, … »).
 */
@Composable
private fun SummaryGauge(comparison: NutrientComparison, inline: Boolean, modifier: Modifier) {
    val unit = unitOf(comparison.nutrient)
    val label = stringResource(comparison.nutrient.labelRes())
    val realized = SessionFormat.number(comparison.realized)
    val planned = SessionFormat.number(comparison.planned)
    val byThirst = comparison.gap == PlanGap.BY_THIRST
    val (short, long) = gapTexts(comparison, unit)
    val estimate = comparison.estimated.takeIf { it > 0.0 }?.let {
        stringResource(R.string.history_j_estimated, NutrientKit.widenThousands(SessionFormat.number(it)), unit)
    }
    val values = if (byThirst) {
        stringResource(R.string.history_j_gauge_description_by_thirst, label, realized, unit)
    } else {
        stringResource(R.string.history_j_gauge_description, label, realized, planned, unit)
    }
    val description = listOfNotNull(values, long, estimate).joinToString(", ")
    Column(
        horizontalAlignment = if (inline) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
        modifier = modifier.clearAndSetSemantics { contentDescription = description }
    ) {
        ShapeGauge(
            nutrient = comparison.nutrient,
            realized = comparison.realized,
            target = comparison.planned,
            state = comparison.gap.gaugeState,
            value = realized,
            targetValue = if (byThirst) null else planned,
            unit = unit,
            statusText = short,
            modifier = if (inline) Modifier.fillMaxWidth() else Modifier
        )
        if (estimate != null) {
            Text(
                estimate,
                style = MaterialTheme.typography.bodySmall,
                color = LocalFuelPalette.current.onSurfaceVariant,
                textAlign = if (inline) TextAlign.Start else TextAlign.Center,
                // En ligne : sous le nom, à droite de la petite forme.
                modifier = if (inline) {
                    Modifier.padding(start = FuelDimens.nutrientBadgeMedium + FuelDimens.blockGap)
                } else {
                    Modifier.widthIn(min = FuelDimens.gauge)
                }
            )
        }
    }
}

/** Ancien confort digestif d'un ressenti saisi avant le ticket 034, rappelé sous la question « digestion ». */
@Composable
private fun LegacyComfortNote(value: Int?) {
    val label = legacyComfortLabelRes(value) ?: return
    Text(
        stringResource(R.string.feedback_legacy_comfort, stringResource(label)),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant
    )
}

/** Symptômes (facultatifs, plusieurs possibles) : un bloc, une bascule par symptôme. */
@Composable
private fun SymptomsBlock(selected: Set<Symptom>, onToggle: (Symptom) -> Unit) {
    val palette = LocalFuelPalette.current
    Surface(shape = FuelShapes.outer, color = palette.surface, contentColor = palette.onSurface) {
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
            modifier = Modifier
                .fillMaxWidth()
                .padding(FuelDimens.blockPadding)
        ) {
            Text(
                stringResource(R.string.feedback_symptoms),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
                verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)
            ) {
                Symptom.entries.forEach { symptom ->
                    SymptomToggle(stringResource(symptom.labelRes()), symptom in selected) { onToggle(symptom) }
                }
            }
        }
    }
}

/**
 * Bascule d'un symptôme, à l'image d'une option du `ChoiceGroup` du kit (qui est à choix unique) : pilule ; cochée =
 * conteneur tonal + contour de 2 dp + coche (repérable sans la couleur) ; rôle « case à cocher », cible ≥ 48 dp.
 */
@Composable
private fun SymptomToggle(label: String, checked: Boolean, onToggle: () -> Unit) {
    val palette = LocalFuelPalette.current
    val content = if (checked) palette.onContainerAccent else palette.onSurface
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
        modifier = Modifier
            .heightIn(min = FuelDimens.minTouchTarget)
            .widthIn(min = FuelDimens.minTouchTarget)
            .clip(FuelShapes.full)
            .background(if (checked) palette.primaryContainer else palette.surfaceContainerHigh)
            .then(
                if (checked) Modifier.border(FuelDimens.iconStroke, palette.primary, FuelShapes.full) else Modifier
            )
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = FuelDimens.blockPadding, vertical = FuelDimens.targetGap)
    ) {
        if (checked) {
            Icon(
                painterResource(R.drawable.ic_choice_check),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(FuelDimens.iconInBadge)
            )
        }
        Text(label, style = MaterialTheme.typography.bodyLarge, color = content)
    }
}
