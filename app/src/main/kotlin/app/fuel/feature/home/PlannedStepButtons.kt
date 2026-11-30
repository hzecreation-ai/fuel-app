package app.fuel.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.theme.LocalFuelPalette

/** État montré par l'icône d'un bouton d'étape (tests : coche ou sablier, sans dépendre du dessin). */
internal val ShownStepState: SemanticsPropertyKey<StepState> = SemanticsPropertyKey("ShownStepState")

private var SemanticsPropertyReceiver.shownStepState by ShownStepState

/** Style des libellés de boutons de la carte : celui des boutons Material, sans coupure au milieu d'un mot. */
@Composable
internal fun cardButtonTextStyle(): TextStyle = MaterialTheme.typography.labelLarge.copy(lineBreak = LineBreak.Heading)

/** Largeur (dp) du mot le plus large de [labels] au style [style], à la taille de police du téléphone. */
@Composable
internal fun rememberWidestWordDp(labels: List<String>, style: TextStyle): Float {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(labels, style, density) {
        val px = CardButtonLayout.words(labels).maxOfOrNull { word ->
            measurer.measure(word, style, softWrap = false, maxLines = 1).size.width
        } ?: 0
        with(density) { px.toDp().value }
    }
}

/**
 * Ticket 047 : boutons « Ravito » et « Horaires » de la carte d'une séance prévue, de même style et de même taille
 * (CA1). Chacun porte une icône d'état : coche verte (« dans la cible ») si l'étape est faite, sablier ambre
 * (« ravito ») si elle est en attente (CA2) ; le libellé lu à voix haute dit l'état. Sans plan, « Ravito » ouvre la
 * composition et « Horaires » est désactivé, la raison étant lue avec l'état (CA4).
 *
 * BUG-076 : disposition adaptative ([CardButtonLayout.stepLayout]) pour qu'aucun mot ne soit coupé, police agrandie
 * comprise : côte à côte (icône devant), côte à côte (icône au-dessus), puis l'un sous l'autre en pleine largeur.
 */
@Composable
internal fun PlannedStepButtons(
    item: PlannedSession,
    summary: String,
    onCompose: (Long) -> Unit,
    onSchedule: (Long) -> Unit
) {
    val id = item.session.id
    val planLabel = stringResource(R.string.home_step_plan)
    val scheduleLabel = stringResource(R.string.home_step_schedule)
    val style = cardButtonTextStyle()
    val widestWord = rememberWidestWordDp(listOf(planLabel, scheduleLabel), style)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val layout = CardButtonLayout.stepLayout(maxWidth.value, widestWord)
        val iconAbove = layout == StepButtonsLayout.ROW_ICON_ABOVE
        val plan: @Composable (Modifier) -> Unit = { modifier ->
            StepButton(
                StepSpec(planLabel, PlannedSessionSteps.plan(item), enabled = true, iconAbove = iconAbove),
                summary,
                style,
                onClick = { onCompose(id) },
                modifier = modifier
            )
        }
        val schedule: @Composable (Modifier) -> Unit = { modifier ->
            StepButton(
                StepSpec(
                    scheduleLabel,
                    PlannedSessionSteps.schedule(item),
                    enabled = PlannedSessionSteps.scheduleEnabled(item),
                    iconAbove = iconAbove
                ),
                summary,
                style,
                onClick = { onSchedule(id) },
                modifier = modifier
            )
        }
        if (layout == StepButtonsLayout.STACKED) {
            Column(verticalArrangement = Arrangement.spacedBy(CardButtonLayout.SPACING_DP.dp)) {
                plan(Modifier.fillMaxWidth())
                schedule(Modifier.fillMaxWidth())
            }
        } else {
            // Même hauteur pour les deux boutons, même si un libellé passe sur deux lignes.
            Row(
                horizontalArrangement = Arrangement.spacedBy(CardButtonLayout.SPACING_DP.dp),
                modifier = Modifier.height(IntrinsicSize.Min)
            ) {
                plan(Modifier.weight(1f).fillMaxHeight())
                schedule(Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

/** Contenu d'un bouton d'étape : libellé, état, bouton utilisable, icône au-dessus du libellé (sinon devant). */
private data class StepSpec(val label: String, val state: StepState, val enabled: Boolean, val iconAbove: Boolean)

@Composable
private fun StepButton(spec: StepSpec, summary: String, style: TextStyle, onClick: () -> Unit, modifier: Modifier) {
    val palette = LocalFuelPalette.current
    val done = spec.state == StepState.DONE
    val stateText = stringResource(if (done) R.string.home_step_done else R.string.home_step_pending)
    val description = stringResource(
        if (spec.enabled) R.string.home_step_for else R.string.home_step_disabled_for,
        spec.label,
        stateText,
        summary
    )
    OutlinedButton(
        onClick = onClick,
        enabled = spec.enabled,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
        border = BorderStroke(1.dp, if (spec.enabled) palette.primary else palette.outline),
        contentPadding = PaddingValues(horizontal = CardButtonLayout.STEP_PADDING_DP.dp, vertical = 8.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = description }
    ) {
        // Icône décorative pour la lecture vocale (l'état est dans le libellé du bouton). Bouton désactivé (pas encore
        // de ravito) : aucune icône, pour ne jamais afficher deux sabliers à la fois (porteur, 30/11).
        val icon: @Composable () -> Unit = icon@{
            if (!spec.enabled) return@icon
            Icon(
                painterResource(if (done) R.drawable.ic_step_done else R.drawable.ic_step_pending),
                contentDescription = null,
                tint = if (done) palette.inTarget else palette.tertiary,
                modifier = Modifier
                    .size(CardButtonLayout.ICON_DP.dp)
                    .semantics { shownStepState = spec.state }
            )
        }
        if (spec.iconAbove) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                icon()
                Text(
                    spec.label,
                    style = style,
                    textAlign = TextAlign.Center,
                    modifier = if (spec.enabled) Modifier.padding(top = 4.dp) else Modifier
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon()
                Text(
                    spec.label,
                    style = style,
                    textAlign = TextAlign.Center,
                    modifier = if (spec.enabled) Modifier.padding(start = CardButtonLayout.ICON_GAP_DP.dp) else Modifier
                )
            }
        }
    }
}

/**
 * « Modifier la séance » et « Supprimer » d'une carte de séance prévue (ticket 023). BUG-077 : côte à côte si leur mot
 * le plus large tient ([CardButtonLayout.actionsSideBySide]), sinon l'un sous l'autre en pleine largeur ; jamais de
 * coupure au milieu d'un mot.
 */
@Composable
internal fun PlannedSessionActions(sessionId: Long, summary: String, onEdit: (Long) -> Unit, onDelete: (Long) -> Unit) {
    val palette = LocalFuelPalette.current
    val editLabel = stringResource(R.string.session_edit)
    val deleteLabel = stringResource(R.string.session_delete_confirm)
    val editAction = stringResource(R.string.session_edit_for, summary)
    val deleteAction = stringResource(R.string.session_delete_for, summary)
    val style = cardButtonTextStyle()
    val widestWord = rememberWidestWordDp(listOf(editLabel, deleteLabel), style)
    val padding = PaddingValues(horizontal = CardButtonLayout.ACTION_PADDING_DP.dp, vertical = 8.dp)
    val action: @Composable (String, String, Color, () -> Unit, Modifier) -> Unit =
        { label, description, color, onClick, modifier ->
            TextButton(
                onClick = onClick,
                colors = ButtonDefaults.textButtonColors(contentColor = color),
                contentPadding = padding,
                modifier = modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = description }
            ) { Text(label, style = style, textAlign = TextAlign.Center) }
        }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (CardButtonLayout.actionsSideBySide(maxWidth.value, widestWord)) {
            Row(horizontalArrangement = Arrangement.spacedBy(CardButtonLayout.SPACING_DP.dp)) {
                action(editLabel, editAction, palette.primary, { onEdit(sessionId) }, Modifier.weight(1f))
                action(deleteLabel, deleteAction, palette.error, { onDelete(sessionId) }, Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(CardButtonLayout.SPACING_DP.dp)) {
                action(editLabel, editAction, palette.primary, { onEdit(sessionId) }, Modifier.fillMaxWidth())
                action(deleteLabel, deleteAction, palette.error, { onDelete(sessionId) }, Modifier.fillMaxWidth())
            }
        }
    }
}
