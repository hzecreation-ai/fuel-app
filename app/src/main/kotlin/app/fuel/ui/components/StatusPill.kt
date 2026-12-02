package app.fuel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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

/** État affiché par une [StatusPill] (§2) : toujours couleur + icône + mot. */
enum class StatusPillState(@DrawableRes internal val icon: Int) {
    /** Prêt (« Ravito prêt »), vert. */
    Ready(R.drawable.ic_kit_check),

    /** Dans la cible, vert. */
    InTarget(R.drawable.ic_kit_check),

    /** Sous la cible, en retard : jaune, flèche vers le bas. */
    Below(R.drawable.ic_kit_arrow_down),

    /** Au-dessus de la cible : corail, flèche vers le haut. */
    Above(R.drawable.ic_kit_arrow_up),

    /** Ravito à composer : ambre. */
    ToCompose(R.drawable.ic_kit_add_circle),

    /** Séance pas démarrée : ambre, sablier. */
    NotStarted(R.drawable.ic_kit_hourglass),

    /** Séance terminée : indigo (ticket 045). */
    Done(R.drawable.ic_kit_flag),

    /** Séance Intervals.icu pas encore planifiée (ticket 082) : cyan « à planifier », cercle ouvert. */
    ToPlan(R.drawable.ic_kit_to_plan),

    /** Information neutre. */
    Neutral(R.drawable.ic_kit_dot),

    /** Réglage à surveiller (ticket 078 : alarmes refusées, batterie optimisée) : jaune, triangle. */
    Warning(R.drawable.ic_kit_warning),

    /** Réglage bloquant (ticket 078 : notifications bloquées, clé refusée) : corail, pictogramme d'erreur. */
    Problem(R.drawable.ic_kit_error)
}

/** Couleurs (fond, texte et icône) d'un état, tirées de la palette. */
internal fun StatusPillState.colors(palette: FuelPalette): Pair<Color, Color> = when (this) {
    StatusPillState.Ready, StatusPillState.InTarget -> palette.inTargetContainer to palette.inTarget
    StatusPillState.Below, StatusPillState.Warning -> palette.belowTargetContainer to palette.belowTarget
    StatusPillState.Above, StatusPillState.Problem -> palette.errorContainer to palette.onErrorContainer
    StatusPillState.ToCompose, StatusPillState.NotStarted -> palette.tertiaryContainer to palette.onTertiaryContainer
    StatusPillState.Done -> palette.doneContainer to palette.done
    StatusPillState.ToPlan -> palette.toPlanContainer to palette.onToPlanContainer
    StatusPillState.Neutral -> palette.surfaceContainerHighest to palette.onSurfaceVariant
}

/**
 * Pastille d'état non cliquable (§2 `StatusPill`) : icône 16 + mot, 28 dp de haut, coins pleins. Jamais tronquée :
 * le mot passe sur 2 lignes (coins de 14 dp). Lue par son mot (icône décorative).
 */
@Composable
fun StatusPill(state: StatusPillState, text: String, modifier: Modifier = Modifier) {
    val (container, content) = state.colors(LocalFuelPalette.current)
    Surface(
        shape = RoundedCornerShape(FuelDimens.statusPillHeight / 2),
        color = container,
        contentColor = content,
        modifier = modifier.semantics(mergeDescendants = true) {}
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = FuelDimens.statusPillHeight)
                .padding(horizontal = GapLarge, vertical = GapSmall / 2)
        ) {
            Icon(
                painterResource(state.icon),
                contentDescription = null,
                modifier = Modifier.size(FuelDimens.iconInPill)
            )
            Spacer(Modifier.width(GapSmall + GapSmall / 2))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}
