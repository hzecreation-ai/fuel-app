package app.fuel.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette

/** Valeurs propres au compteur (`024-j-specs.md` §2 `QuantityStepper`). */
object QuantityStepperDefaults {
    /** Largeur minimale du compteur « × n » (il s'élargit avec la police). */
    val counterMinWidth: Dp = 40.dp

    /** Appui long : délai avant la première répétition, puis intervalle entre deux répétitions. */
    const val REPEAT_DELAY_MS: Long = 400L
    const val REPEAT_INTERVAL_MS: Long = 100L

    /** Opacité d'un bouton désactivé (§2 : 38 %). */
    const val DISABLED_ALPHA: Float = 0.38f

    /** Le compteur passe sur deux lignes au plus (nombre / unité) avant de rétrécir (BUG-119). */
    const val COUNTER_MAX_LINES: Int = 2
}

/**
 * Compteur « − × n + » (ticket 060, ADR 009 J3) : « − » sur la piste, « + » tonal, connectés. Un appui = ±1 ; un
 * appui long répète l'action tant que le doigt reste posé. « − » est désactivé à 0. Les descriptions des boutons
 * sont fournies par l'écran (il garde ses libellés : « Retirer Gel 25 g », « Ajouter Gel 25 g »). [error] : message
 * de borne affiché sous la ligne, compteur en corail.
 */
@Composable
fun QuantityStepper(
    count: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    decrementDescription: String,
    incrementDescription: String,
    modifier: Modifier = Modifier,
    incrementEnabled: Boolean = true,
    error: String? = null
) {
    QuantityStepper(
        countText = stringResource(R.string.kit_stepper_count, count),
        canDecrement = count > 0,
        onDecrement = onDecrement,
        onIncrement = onIncrement,
        decrementDescription = decrementDescription,
        incrementDescription = incrementDescription,
        modifier = modifier,
        incrementEnabled = incrementEnabled,
        error = error
    )
}

/**
 * Variante dont le compteur est déjà formaté par l'écran ([countText] : « × 1,5 », « 500 mL ») ; [canDecrement] à
 * `false` quand la quantité est à 0.
 */
@Composable
fun QuantityStepper(
    countText: String,
    canDecrement: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    decrementDescription: String,
    incrementDescription: String,
    modifier: Modifier = Modifier,
    incrementEnabled: Boolean = true,
    error: String? = null
) {
    val palette = LocalFuelPalette.current
    val outer = FuelShapes.radiusOuter
    val inner = FuelShapes.radiusInner
    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FuelShapes.gapConnected)
        ) {
            StepperButton(
                iconRes = R.drawable.ic_stepper_remove,
                description = decrementDescription,
                enabled = canDecrement,
                container = palette.surfaceContainerHighest,
                content = palette.onSurface,
                shape = RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner),
                onClick = onDecrement
            )
            // BUG-119 : le compteur est mesuré après les deux boutons (poids), qui gardent toujours 48 dp ; s'il manque
            // de place (police à 200 %, « 2 250 mL »), il passe sur deux lignes puis rétrécit, jamais coupé.
            val figure = FuelTheme.textStyles.figureXSmall
            Text(
                countText,
                style = figure,
                color = if (error != null) palette.error else palette.onSurface,
                textAlign = TextAlign.Center,
                maxLines = QuantityStepperDefaults.COUNTER_MAX_LINES,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = MaterialTheme.typography.labelLarge.fontSize,
                    maxFontSize = figure.fontSize
                ),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(min = QuantityStepperDefaults.counterMinWidth)
            )
            StepperButton(
                iconRes = R.drawable.ic_add,
                description = incrementDescription,
                enabled = incrementEnabled,
                container = palette.primaryContainer,
                content = palette.onContainerAccent,
                shape = RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer),
                onClick = onIncrement
            )
        }
        if (error != null) {
            FieldMessage(text = error, isError = true, modifier = Modifier.padding(top = FuelDimens.gridUnit))
        }
    }
}

/** Bouton 48 × 48 dp : appui = une action, appui long = répétition ; lu comme un bouton avec sa description. */
@Composable
private fun StepperButton(
    iconRes: Int,
    description: String,
    enabled: Boolean,
    container: Color,
    content: Color,
    shape: Shape,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val currentOnClick by rememberUpdatedState(onClick)
    Box(
        modifier = Modifier
            .size(FuelDimens.minTouchTarget)
            .clip(shape)
            .background(container)
            .indication(interaction, ripple())
            .repeatingClick(enabled, interaction) { currentOnClick() }
            .semantics {
                role = Role.Button
                contentDescription = description
                if (!enabled) disabled()
                onClick {
                    if (enabled) onClick()
                    enabled
                }
            }
            .alpha(if (enabled) 1f else QuantityStepperDefaults.DISABLED_ALPHA),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(iconRes),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(FuelDimens.icon)
        )
    }
}

/**
 * Appui court : une action au relâcher (un défilement qui part du bouton l'annule). Appui long : une action après
 * [QuantityStepperDefaults.REPEAT_DELAY_MS], puis une toutes les [QuantityStepperDefaults.REPEAT_INTERVAL_MS] jusqu'au
 * relâcher ou jusqu'à ce que le bouton se désactive (« − » arrivé à 0).
 */
private fun Modifier.repeatingClick(
    enabled: Boolean,
    interaction: MutableInteractionSource,
    onClick: () -> Unit
): Modifier = this.then(
    Modifier.pointerInput(enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown()
            val press = PressInteraction.Press(down.position)
            interaction.tryEmit(press)
            var end: PressInteraction = PressInteraction.Cancel(press)
            try {
                var repeated = false
                var timeout = QuantityStepperDefaults.REPEAT_DELAY_MS
                while (true) {
                    // Enveloppe pour distinguer « délai écoulé » (null) de « geste annulé » (événement null).
                    val outcome = withTimeoutOrNull(timeout) { Released(waitForUpOrCancellation()) }
                    if (outcome == null) {
                        repeated = true
                        onClick()
                        timeout = QuantityStepperDefaults.REPEAT_INTERVAL_MS
                        continue
                    }
                    outcome.change?.let { up ->
                        up.consume()
                        if (!repeated) onClick()
                        end = PressInteraction.Release(press)
                    }
                    break
                }
            } finally {
                // Aussi quand le bouton se désactive pendant l'appui long (« − » arrivé à 0) : l'effet d'appui s'arrête.
                interaction.tryEmit(end)
            }
        }
    }
)

private class Released(val change: PointerInputChange?)
