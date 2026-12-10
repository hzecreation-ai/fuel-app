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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.fuel.R
import app.fuel.data.model.Symptom
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.ActionPair
import app.fuel.ui.components.DialogButtons
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.FuelTextField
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
    val onDismiss: () -> Unit = {},
    /** « Supprimer le ressenti », après confirmation (ticket 106) : la séance reste. */
    val onDelete: () -> Unit = {}
)

/**
 * Formulaire de ressenti (HIS-2 CA1, direction J, ticket 072), ignorable. [afterSession] : ouvert à l'arrêt de la
 * séance (titre « Séance terminée », résumé en trois jauges « réalisé sur prévu », « Plus tard ») ; sinon depuis la
 * fiche (« Annuler »).
 *
 * Rapide (ticket 034, ≤ 30 s, sans clavier) : une question par bloc ([FeelingScale], aucune présélection), symptômes
 * en bascules, note libre facultative ; paire « Plus tard » + « Enregistrer le ressenti » flottante, toujours visible,
 * le principal actif dès qu'une information est donnée (une réponse, un symptôme ou une note, ticket 099) ; les
 * questions restées sans réponse s'enregistrent vides.
 *
 * BUG-112 : avec une saisie non enregistrée ([FeedbackUi.hasUnsavedChanges]), la flèche, le retour système, « Plus
 * tard » et « Annuler » demandent confirmation ; sans saisie, sortie directe. La boîte survit à la rotation.
 *
 * Ticket 106 : en modification d'un ressenti enregistré (jamais à la fin de la séance), « Supprimer le ressenti » en
 * corail sous le formulaire, avec boîte de confirmation (BUG-163) ; la boîte survit à la mort du processus sans rien
 * supprimer.
 */
@Composable
fun FeedbackContent(ui: FeedbackUi, afterSession: Boolean, actions: FeedbackActions = FeedbackActions()) {
    val form = ui.form
    val unsaved = ui.hasUnsavedChanges
    val deletable = !afterSession && ui.editing
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    if (confirmDelete && deletable) {
        FeedbackDeleteDialog(
            onDelete = {
                confirmDelete = false
                actions.onDelete()
            },
            onCancel = { confirmDelete = false }
        )
    }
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
            { FeedbackAction(form, ui.saving, ui.busy, afterSession, actions.onSave, requestLeave) }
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
            if (deletable) {
                FuelButton(
                    text = stringResource(R.string.feedback_delete),
                    onClick = { confirmDelete = true },
                    variant = FuelButtonVariant.Danger,
                    enabled = !ui.busy,
                    loading = ui.deleting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = FuelDimens.sectionGap)
                )
            }
        }
    }
}

/**
 * Boîte de confirmation de la suppression du ressenti (ticket 106), modèle des actions irréversibles (BUG-163). Titre
 * seul, sans message (décision du porteur, 04/12/2026). Partagée avec la fiche de la séance (CA8).
 */
@Composable
internal fun FeedbackDeleteDialog(onDelete: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.feedback_delete_title)) },
        confirmButton = {
            DialogButtons(
                confirmText = stringResource(R.string.feedback_delete_confirm),
                onConfirm = onDelete,
                dismissText = stringResource(R.string.feedback_delete_cancel),
                onDismiss = onCancel,
                destructive = true
            )
        }
    )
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
            DialogButtons(
                confirmText = stringResource(R.string.feedback_unsaved_leave),
                onConfirm = onLeave,
                dismissText = stringResource(R.string.feedback_unsaved_stay),
                onDismiss = onStay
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
    busy: Boolean,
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
            primaryEnabled = form.canSave && !busy,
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
        // Ticket 084-g (CA9) : sport sans rappel, ni prises comptées ni jauges : le prévu seul.
        if (record.intakes.isNotEmpty() && record.tracksIntakes) {
            Text(
                stringResource(R.string.record_intakes_count, record.takenCount, record.intakes.size),
                style = MaterialTheme.typography.bodyLarge,
                color = palette.onSurfaceVariant
            )
        }
        when {
            comparison.showsGauges -> RecordGaugesRow(comparison)

            !record.tracksIntakes -> Text(
                if (record.hasPlan) {
                    stringResource(R.string.history_planned_carbs, SessionFormat.number(record.carbs.planned))
                } else {
                    stringResource(R.string.history_nothing_during)
                },
                style = MaterialTheme.typography.bodyLarge
            )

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
    Surface(shape = FuelShapes.outer, color = palette.surfaceContainer, contentColor = palette.onSurface) {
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
                painterResource(R.drawable.ic_kit_check),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(FuelDimens.iconInBadge)
            )
        }
        Text(label, style = MaterialTheme.typography.bodyLarge, color = content)
    }
}
