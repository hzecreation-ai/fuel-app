package app.fuel.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.theme.LocalFuelPalette

/** État montré par l'icône d'un bouton d'étape (tests : coche ou sablier, sans dépendre du dessin). */
val ShownStepState: SemanticsPropertyKey<StepState> = SemanticsPropertyKey("ShownStepState")

private var SemanticsPropertyReceiver.shownStepState by ShownStepState

/**
 * Ticket 047 : boutons « Ravito » et « Horaires » de la carte d'une séance prévue, de même style et de même taille,
 * côte à côte (CA1). Chacun porte une icône d'état : coche verte (« dans la cible ») si l'étape est faite, sablier
 * ambre (« ravito ») si elle est en attente (CA2) ; le libellé lu à voix haute dit l'état. Sans plan, « Ravito »
 * ouvre la composition et « Horaires » est désactivé (CA4).
 */
@Composable
internal fun PlannedStepButtons(
    item: PlannedSession,
    summary: String,
    onCompose: (Long) -> Unit,
    onSchedule: (Long) -> Unit
) {
    val id = item.session.id
    // Même hauteur pour les deux boutons, même si un libellé passe sur deux lignes (police agrandie).
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
        StepButton(
            label = stringResource(R.string.home_step_plan),
            state = PlannedSessionSteps.plan(item),
            summary = summary,
            enabled = true,
            onClick = { onCompose(id) }
        )
        StepButton(
            label = stringResource(R.string.home_step_schedule),
            state = PlannedSessionSteps.schedule(item),
            summary = summary,
            enabled = PlannedSessionSteps.scheduleEnabled(item),
            onClick = { onSchedule(id) }
        )
    }
}

@Composable
private fun RowScope.StepButton(
    label: String,
    state: StepState,
    summary: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalFuelPalette.current
    val stateText = stringResource(if (state == StepState.DONE) R.string.home_step_done else R.string.home_step_pending)
    val description = stringResource(R.string.home_step_for, label, stateText, summary)
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
        border = BorderStroke(1.dp, if (enabled) palette.primary else palette.outline),
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .heightIn(min = 48.dp)
            .semantics { contentDescription = description }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Icône décorative pour la lecture vocale (l'état est dans le libellé du bouton) ; couleur gardée même
            // désactivé : l'état reste lisible.
            Icon(
                painterResource(if (state == StepState.DONE) R.drawable.ic_step_done else R.drawable.ic_step_pending),
                contentDescription = null,
                tint = if (state == StepState.DONE) palette.inTarget else palette.tertiary,
                modifier = Modifier
                    .size(20.dp)
                    .semantics { shownStepState = state }
            )
            Text(label, textAlign = TextAlign.Center, modifier = Modifier.padding(start = 8.dp))
        }
    }
}
