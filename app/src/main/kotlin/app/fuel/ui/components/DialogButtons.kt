package app.fuel.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints

/**
 * Boutons d'une boîte de dialogue (BUG-152) : à poser seuls dans `confirmButton` d'un `AlertDialog`, sans
 * `dismissButton`. Deux boutons texte de 48 dp au moins, côte à côte à droite (« Annuler » puis l'action) quand les
 * deux libellés tiennent chacun sur une ligne ; sinon empilés en pleine largeur, l'action au-dessus, sans jamais se
 * recouvrir (la rangée de Material 3 posait « Annuler » sur un libellé passé sur deux lignes, police à 200 %).
 *
 * Les deux boutons ont le même poids (BUG-112 : l'action qui fait perdre la saisie n'est pas mise en avant).
 * [destructive] écrit l'action en corail (jamais citron, §2) pour une suppression ou un remplacement de données.
 * Sans [confirmText], seul le bouton [dismissText] est posé (boîte de choix dans une liste).
 */
@Composable
fun DialogButtons(
    confirmText: String?,
    onConfirm: () -> Unit,
    dismissText: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false
) {
    Layout(
        content = {
            DialogTextButton(dismissText, onDismiss, FuelButtonVariant.Text, enabled = true, id = DISMISS_ID)
            if (confirmText != null) {
                val variant = if (destructive) FuelButtonVariant.DangerText else FuelButtonVariant.Text
                DialogTextButton(confirmText, onConfirm, variant, confirmEnabled, CONFIRM_ID)
            }
        },
        modifier = modifier.fillMaxWidth()
    ) { measurables, constraints ->
        val dismiss = measurables.first { it.layoutId == DISMISS_ID }
        val confirm = measurables.firstOrNull { it.layoutId == CONFIRM_ID }
        // Ordre de lecture et d'empilement : l'action d'abord, puis « Annuler ».
        val buttons = listOfNotNull(confirm, dismiss)
        val gap = GapMedium.roundToPx()
        val widths = buttons.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val available = if (constraints.hasBoundedWidth) constraints.maxWidth else widths.sum() + gap * widths.size
        if (DialogButtonsLayout.shouldStack(widths, gap, available)) {
            val full = Constraints.fixedWidth(available)
            val placeables = buttons.map { it.measure(full) }
            val height = placeables.sumOf { it.height } + gap * (placeables.size - 1)
            layout(available, height) {
                var y = 0
                placeables.forEach {
                    it.placeRelative(0, y)
                    y += it.height + gap
                }
            }
        } else {
            // En ligne : « Annuler » à gauche de l'action, l'ensemble calé à droite, centrés en hauteur.
            val placeables = buttons.reversed().zip(widths.reversed()).map { (button, width) ->
                button.measure(Constraints(maxWidth = width))
            }
            val height = placeables.maxOf { it.height }
            layout(available, height) {
                var x = available - placeables.sumOf { it.width } - gap * (placeables.size - 1)
                placeables.forEach {
                    it.placeRelative(x, (height - it.height) / 2)
                    x += it.width + gap
                }
            }
        }
    }
}

@Composable
private fun DialogTextButton(
    text: String,
    onClick: () -> Unit,
    variant: FuelButtonVariant,
    enabled: Boolean,
    id: String
) {
    FuelButton(
        text = text,
        onClick = onClick,
        variant = variant,
        size = FuelButtonSize.Medium,
        enabled = enabled,
        modifier = Modifier.layoutId(id)
    )
}

private const val DISMISS_ID = "dismiss"
private const val CONFIRM_ID = "confirm"

/** Règle de mise en page de [DialogButtons] (BUG-152). Pure, testée en JVM. */
internal object DialogButtonsLayout {
    /**
     * Empile si les boutons, chacun à sa largeur naturelle (libellé sur une ligne), ne tiennent pas côte à côte avec
     * leurs écarts dans [available] pixels.
     */
    fun shouldStack(naturalWidths: List<Int>, gap: Int, available: Int): Boolean =
        naturalWidths.sum() + gap * (naturalWidths.size - 1).coerceAtLeast(0) > available
}
