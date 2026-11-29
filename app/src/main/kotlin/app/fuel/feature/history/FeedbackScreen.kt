package app.fuel.feature.history

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fuel.R
import app.fuel.data.model.Symptom
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.LocalFuelPalette

/** Hauteur des boutons de note (design 015 : cibles ≥ 56 dp pour le ressenti). */
private val SCALE_BUTTON_HEIGHT = 56.dp

/** Actions du formulaire de ressenti. */
data class FeedbackActions(
    val onEnergy: (Int) -> Unit = {},
    val onComfort: (Int) -> Unit = {},
    val onToggleSymptom: (Symptom) -> Unit = {},
    val onComment: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    /** « Plus tard » (fin de séance) ou « Annuler » (depuis la fiche) : rien n'est enregistré, la séance reste. */
    val onDismiss: () -> Unit = {}
)

/**
 * Formulaire de ressenti (HIS-2 CA1), ignorable. [afterSession] : ouvert à l'arrêt de la séance (titre « Séance
 * terminée », court résumé, « Plus tard ») ; sinon depuis la fiche (« Annuler »).
 *
 * Rapide (CA2, ≤ 30 s) : deux rangées de 5 grands boutons (≥ 56 dp), symptômes en cases à cocher, note libre
 * facultative ; « Enregistrer » toujours visible en bas, actif dès que les deux notes sont choisies.
 */
@Composable
fun FeedbackContent(ui: FeedbackUi, afterSession: Boolean, actions: FeedbackActions = FeedbackActions()) =
    HistoryTheme {
        val form = ui.form
        SubScreen(
            titleRes = if (afterSession) R.string.feedback_done_title else R.string.feedback_title,
            onBack = actions.onDismiss,
            bottomBar = { FeedbackButtons(form, ui.saving, afterSession, actions) }
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.padding(vertical = 16.dp)
            ) {
                val record = ui.record
                if (ui.notFound) {
                    Text(stringResource(R.string.record_not_found), style = MaterialTheme.typography.bodyLarge)
                    return@Column
                }
                if (afterSession && record != null) SessionSummary(record)
                if (!afterSession && record != null) {
                    Text(
                        "${recordTitle(record)} · ${formatWhen(record.startMs)}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = LocalFuelPalette.current.onSurfaceVariant
                    )
                }
                Text(
                    stringResource(R.string.feedback_question),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() }
                )
                ScaleQuestion(R.string.feedback_energy, form.energy, ::energyLabelRes, actions.onEnergy)
                ScaleQuestion(R.string.feedback_comfort, form.digestiveComfort, ::comfortLabelRes, actions.onComfort)
                SymptomsQuestion(form.symptoms, actions.onToggleSymptom)
                OutlinedTextField(
                    value = form.comment,
                    onValueChange = actions.onComment,
                    label = { Text(stringResource(R.string.feedback_comment)) },
                    minLines = 2,
                    supportingText = {
                        Text(
                            stringResource(
                                R.string.feedback_comment_counter,
                                form.comment.length,
                                FeedbackForm.COMMENT_MAX_LENGTH
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

/** Résumé de fin de séance (design 015) : durée, prises « Pris », glucides réalisés vs prévus. */
@Composable
private fun SessionSummary(record: SessionRecord) {
    val resources = LocalResources.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(recordTitle(record), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.feedback_summary_duration, SessionFormat.duration(resources, record.actualMinutes)),
            style = MaterialTheme.typography.bodyLarge
        )
        if (record.intakes.isNotEmpty()) {
            Text(
                stringResource(R.string.record_intakes_count, record.takenCount, record.intakes.size),
                style = MaterialTheme.typography.bodyLarge
            )
        }
        Text(
            if (record.hasPlan) {
                stringResource(
                    R.string.feedback_summary_carbs,
                    SessionFormat.number(record.carbs.realized),
                    SessionFormat.number(record.carbs.planned)
                )
            } else {
                stringResource(R.string.feedback_summary_carbs_no_plan, SessionFormat.number(record.carbs.realized))
            },
            style = MaterialTheme.typography.bodyLarge
        )
        if (record.carbs.estimatedDrink > 0.0) {
            Text(
                stringResource(
                    R.string.record_estimated,
                    stringResource(R.string.record_value_g, SessionFormat.number(record.carbs.estimatedDrink))
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalFuelPalette.current.onSurfaceVariant
            )
        }
    }
}

/**
 * Note de 1 à 5 : cinq grands boutons (choix unique, rôle « bouton radio »), chacun lu « Énergie : 4 sur 5, Bonne » ;
 * le libellé de la note choisie est écrit sous la rangée (jamais la couleur seule).
 */
@Composable
private fun ScaleQuestion(@StringRes titleRes: Int, selected: Int?, labelOf: (Int) -> Int, onSelect: (Int) -> Unit) {
    val palette = LocalFuelPalette.current
    val title = stringResource(titleRes)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
        ) {
            FeedbackForm.SCALE.forEach { value ->
                val isSelected = value == selected
                val description =
                    stringResource(R.string.feedback_scale_choice, title, value, stringResource(labelOf(value)))
                val shape = RoundedCornerShape(12.dp)
                val modifier = Modifier
                    .weight(1f)
                    .heightIn(min = SCALE_BUTTON_HEIGHT)
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(value) })
                    .semantics { contentDescription = description }
                if (isSelected) {
                    Surface(
                        shape = shape,
                        color = palette.primary,
                        contentColor = palette.onPrimary,
                        modifier = modifier
                    ) {
                        ScaleNumber(value)
                    }
                } else {
                    Surface(
                        shape = shape,
                        color = palette.surface,
                        contentColor = palette.onSurface,
                        border = ButtonDefaults.outlinedButtonBorder(enabled = true),
                        modifier = modifier
                    ) { ScaleNumber(value) }
                }
            }
        }
        Row {
            Text(
                stringResource(labelOf(FeedbackForm.SCALE.first)),
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                stringResource(labelOf(FeedbackForm.SCALE.last)),
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant
            )
        }
        Text(
            if (selected != null) {
                stringResource(R.string.feedback_selected, selected, stringResource(labelOf(selected)))
            } else {
                stringResource(R.string.feedback_choose)
            },
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected != null) FontWeight.Medium else FontWeight.Normal,
            color = if (selected != null) palette.onSurface else palette.onSurfaceVariant
        )
    }
}

@Composable
private fun ScaleNumber(value: Int) {
    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
        Text(
            value.toString(),
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(vertical = 14.dp)
        )
    }
}

@Composable
private fun SymptomsQuestion(selected: Set<Symptom>, onToggle: (Symptom) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.feedback_symptoms),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Symptom.entries.forEach { symptom ->
                FilterChip(
                    selected = symptom in selected,
                    onClick = { onToggle(symptom) },
                    label = { Text(stringResource(symptom.labelRes()), style = MaterialTheme.typography.bodyLarge) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }
    }
}

@Composable
private fun FeedbackButtons(form: FeedbackForm, saving: Boolean, afterSession: Boolean, actions: FeedbackActions) {
    Surface(color = LocalFuelPalette.current.surface) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            if (!form.canSave) {
                Text(
                    stringResource(R.string.feedback_missing),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalFuelPalette.current.onSurfaceVariant
                )
            }
            Button(
                onClick = actions.onSave,
                enabled = form.canSave && !saving,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
            ) { Text(stringResource(R.string.feedback_save)) }
            if (afterSession) {
                TextButton(
                    onClick = actions.onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.feedback_later)) }
            } else {
                OutlinedButton(
                    onClick = actions.onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.feedback_cancel)) }
            }
        }
    }
}
