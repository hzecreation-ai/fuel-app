package app.fuel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.LocalFuelPalette

/** Sens d'un bloc de conseil (§2 `InfoBlock`). */
enum class InfoBlockVariant(@DrawableRes internal val icon: Int) {
    /** Conseil « À savoir » : icône d'info citron (olive en clair) sur carte. */
    Info(R.drawable.ic_kit_info),

    /** Avertissement : jaune, triangle. */
    Warning(R.drawable.ic_kit_warning),

    /** Sécurité, santé : corail. */
    Safety(R.drawable.ic_kit_safety)
}

/** Couleurs (fond, icône) d'une variante ; le texte reste en `onSurface` (contraste maximal). */
internal fun InfoBlockVariant.colors(palette: FuelPalette): Pair<Color?, Color> = when (this) {
    InfoBlockVariant.Info -> null to palette.accentText
    InfoBlockVariant.Warning -> palette.belowTargetContainer to palette.belowTarget
    InfoBlockVariant.Safety -> palette.errorContainer to palette.onErrorContainer
}

/**
 * Bloc de conseil (§2 `InfoBlock`) : icône, titre facultatif, texte ; lien de suite facultatif en ligne connectée
 * dessous (chevron). Grandit en hauteur avec la police.
 */
@Composable
fun InfoBlock(
    variant: InfoBlockVariant,
    text: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    linkLabel: String? = null,
    onLink: (() -> Unit)? = null
) {
    val palette = LocalFuelPalette.current
    val (container, iconColor) = variant.colors(palette)
    val hasLink = linkLabel != null && onLink != null
    SegmentedGroup(modifier) {
        SegmentSurface(
            position = if (hasLink) SegmentPosition.First else SegmentPosition.Single,
            container = container,
            modifier = Modifier.semantics(mergeDescendants = true) {}
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(GapSmall),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.blockPadding)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(variant.icon),
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(FuelDimens.icon)
                    )
                    if (title != null) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(start = GapMedium)
                        )
                    }
                }
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (hasLink) {
            SegmentedItem(
                title = linkLabel.orEmpty(),
                position = SegmentPosition.Last,
                onClick = onLink,
                trailing = {
                    Icon(
                        painterResource(R.drawable.ic_kit_chevron_right),
                        contentDescription = null,
                        tint = palette.onSurfaceVariant,
                        modifier = Modifier.size(FuelDimens.icon)
                    )
                }
            )
        }
    }
}
