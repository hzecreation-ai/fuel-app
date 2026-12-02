package app.fuel.ui.components

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelPalette

/*
 * Éléments communs au kit de la direction J (ticket 058, `docs/design/024-j-specs.md` §2). Internes au module : les
 * écrans n'utilisent que les composants.
 */

/**
 * Opacité du contenu d'un élément désactivé (§2 : 38 %, valeur Material 3) : seule source pour tout le kit et les
 * écrans (BUG-109).
 */
internal const val DISABLED_CONTENT_ALPHA: Float = 0.38f

/** Opacité du fond d'un bouton plein désactivé (valeur Material 3) : pas de citron (§2 `FuelButton`). */
internal const val DISABLED_CONTAINER_ALPHA: Float = 0.12f

/** Écarts de la grille de 4 dp (§1.5) employés dans le kit. */
internal val GapSmall = FuelDimens.gridUnit
internal val GapMedium = FuelDimens.gridUnit * 2
internal val GapLarge = FuelDimens.gridUnit * 3

/** Aucune marge (lisibilité des appels). */
internal val NoSpace = 0.dp

/**
 * Vrai pour une palette sombre (fond foncé). Sert aux règles de profondeur du §1.6 : ombre douce des blocs en clair,
 * dégradé du bloc héros en sombre.
 */
internal fun FuelPalette.isDark(): Boolean = background.luminance() < HALF_LUMINANCE

private const val HALF_LUMINANCE = 0.5f

/**
 * Échelle d'animation du système (`Settings.Global.ANIMATOR_DURATION_SCALE`) : 0 quand « Supprimer les animations »
 * est actif. Lue une fois par composition (§1.7, CA6 du ticket 058).
 */
@Composable
internal fun animatorDurationScale(): Float {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }
}
