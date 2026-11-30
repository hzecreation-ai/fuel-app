package app.fuel.feature.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.Symptom
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.LocalFuelPalette

/** Hauteur minimale des tuiles de réponse (design 015 : cibles ≥ 56 dp pour le ressenti). */
private val TILE_MIN_HEIGHT = 56.dp

/** Écart entre deux tuiles (principes : 8 dp minimum entre deux cibles). */
private val TILE_SPACING = 8.dp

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
 * Formulaire de ressenti (HIS-2 CA1), ignorable. [afterSession] : ouvert à l'arrêt de la séance (titre « Séance
 * terminée », court résumé, « Plus tard ») ; sinon depuis la fiche (« Annuler »).
 *
 * Rapide (ticket 034, ≤ 30 s, sans clavier) : trois questions en tuiles émoticône + libellé (≥ 56 dp, aucune
 * présélection), symptômes en puces, note libre facultative ; « Enregistrer » toujours visible en bas, actif dès que
 * les trois questions ont une réponse (4 appuis en tout).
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
                ScaleQuestion(FeedbackScale.EFFORT, form.effort, actions.onSelect)
                ScaleQuestion(FeedbackScale.FORM, form.form, actions.onSelect)
                ScaleQuestion(FeedbackScale.DIGESTION, form.digestion, actions.onSelect) {
                    if (form.digestion == null) LegacyComfortNote(form.legacyDigestiveComfort)
                }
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
 * Une question du ressenti (ticket 034) : une rangée de tuiles (choix unique, rôle « bouton radio »), chacune avec son
 * émoticône **et** son libellé, lue « Effort : Difficile » ; repère du niveau choisi écrit sous la rangée. Aucune
 * tuile n'est présélectionnée. [footer] : ligne d'information sous la question (ancienne échelle).
 */
@Composable
private fun ScaleQuestion(
    scale: FeedbackScale,
    selected: Int?,
    onSelect: (FeedbackScale, Int) -> Unit,
    footer: (@Composable () -> Unit)? = null
) {
    val palette = LocalFuelPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(scale.titleRes),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        if (scale == FeedbackScale.EFFORT) {
            Text(
                stringResource(R.string.feedback_effort_instruction),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        }
        ScaleChoices(scale, selected, onSelect)
        scale.hintRes(selected)?.let { hint ->
            Text(
                stringResource(hint),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        }
        footer?.invoke()
    }
}

/**
 * Tuiles d'une question, disposées pour qu'aucun libellé ne soit coupé au milieu d'un mot (BUG-050) : le mot le plus
 * large des libellés (mesuré en gras, à la taille de police du téléphone) doit tenir dans une tuile. Sinon on passe de
 * toutes les tuiles sur une rangée à deux rangées équilibrées (3 + 2, 2 + 2), puis à une liste verticale « émoticône +
 * libellé ». Les libellés passent à la ligne entre les mots seulement ; les cibles gardent au moins 56 dp de haut.
 */
@Composable
private fun ScaleChoices(scale: FeedbackScale, selected: Int?, onSelect: (FeedbackScale, Int) -> Unit) {
    val style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
    val labels = scale.levels.map { stringResource(scale.labelRes(it) ?: R.string.feeling_not_rated) }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val widestWordDp = remember(labels, style, density) {
        val px = labels.flatMap { it.split(' ') }.maxOf { word ->
            measurer.measure(word, style, softWrap = false, maxLines = 1).size.width
        }
        with(density) { px.toDp().value }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = TileLayout.columnsFor(maxWidth.value, widestWordDp, scale.levels.size)
        Column(
            verticalArrangement = Arrangement.spacedBy(TILE_SPACING),
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
        ) {
            if (columns == null) {
                scale.levels.forEach { value ->
                    ScaleTile(
                        scale,
                        value,
                        value == selected,
                        { onSelect(scale, value) },
                        Modifier.fillMaxWidth(),
                        horizontal = true
                    )
                }
            } else {
                scale.levels.chunked(columns).forEach { row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(TILE_SPACING),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                    ) {
                        row.forEach { value ->
                            ScaleTile(scale, value, value == selected, { onSelect(scale, value) }, Modifier.weight(1f))
                        }
                        // Dernière rangée incomplète : tuiles de même largeur que les autres.
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** Choix de la disposition des tuiles (BUG-050), pur et testé en JVM. Largeurs en dp. */
internal object TileLayout {
    /** Écart entre deux tuiles. */
    const val SPACING_DP: Float = 8f

    /** Marge intérieure horizontale d'une tuile, de chaque côté. */
    const val PADDING_DP: Float = 2f

    /** Marge de sécurité (arrondis de mesure). */
    private const val MARGIN_DP: Float = 1f

    /** Largeur de texte utile d'une tuile quand [columns] tuiles se partagent [availableDp]. */
    fun textWidth(availableDp: Float, columns: Int): Float =
        (availableDp - SPACING_DP * (columns - 1)) / columns - 2 * PADDING_DP

    /**
     * Nombre de tuiles par rangée pour que le mot le plus large ([widestWordDp]) tienne dans une tuile ; `null` ⇒ liste
     * verticale (une tuile pleine largeur par niveau).
     */
    fun columnsFor(availableDp: Float, widestWordDp: Float, levelCount: Int): Int? =
        // Toutes les tuiles sur une rangée, puis deux rangées équilibrées (5 ⇒ 3 + 2, 4 ⇒ 2 + 2).
        listOf(levelCount, (levelCount + 1) / 2)
            .filter { it in 1..levelCount }
            .distinct()
            .firstOrNull { textWidth(availableDp, it) >= widestWordDp + MARGIN_DP }
}

/**
 * Tuile d'un niveau : émoticône au-dessus du libellé, ou à sa gauche en liste verticale ([horizontal]). Le libellé
 * passe à la ligne entre les mots seulement (la disposition garantit que chaque mot tient).
 */
@Composable
private fun ScaleTile(
    scale: FeedbackScale,
    value: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    horizontal: Boolean = false
) {
    val palette = LocalFuelPalette.current
    val label = stringResource(scale.labelRes(value) ?: return)
    val iconRes = scale.iconRes(value) ?: return
    val description = stringResource(R.string.feedback_choice, stringResource(scale.shortNameRes), label)
    val tint = if (isSelected) palette.onPrimary else palette.primary
    val weight = if (isSelected) FontWeight.Bold else FontWeight.Normal
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) palette.primary else palette.surface,
        contentColor = if (isSelected) palette.onPrimary else palette.onSurface,
        border = if (isSelected) null else ButtonDefaults.outlinedButtonBorder(enabled = true),
        modifier = modifier
            .then(if (horizontal) Modifier else Modifier.fillMaxHeight())
            .heightIn(min = TILE_MIN_HEIGHT)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description }
    ) {
        if (horizontal) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                FeelingIcon(iconRes, tint = tint)
                Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = weight)
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = TileLayout.PADDING_DP.dp, vertical = 8.dp)
            ) {
                FeelingIcon(iconRes, tint = tint)
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
                    fontWeight = weight,
                    textAlign = TextAlign.Center
                )
            }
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
