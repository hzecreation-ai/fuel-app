package app.fuel.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Formes de la direction J (ticket 057, `docs/design/024-j-specs.md` §1.4). Les trois formes de nutriment (fleur,
 * arche, gemme) sont faites au ticket 059.
 */
object FuelShapes {
    /** Coins intérieurs d'une liste segmentée, cellule de jour. */
    val radiusInner = 8.dp

    /** Coins intérieurs d'un bloc héros et d'une paire d'actions. */
    val radiusInnerLarge = 10.dp

    /** Badge de sport, champ de saisie. Aussi les coins intérieurs d'un bouton appuyé (§1.7). */
    val radiusBadge = 16.dp

    /** Bouton « + ». */
    val radiusFab = 20.dp

    /** Extrémités d'une liste segmentée, barre flottante, bouton « Sauté ». */
    val radiusOuter = 24.dp

    /** Extrémités d'un bloc héros, carte de la prochaine prise. */
    val radiusHero = 36.dp

    /** Écart dans un groupe connecté, et entre les jours de la semaine. */
    val gapConnected = 4.dp
    val gapConnectedDays = 3.dp

    /** Pourcentage d'arrondi des pilules (50 % : demi-cercle aux extrémités). */
    const val FULL_PERCENT: Int = 50

    val inner = RoundedCornerShape(radiusInner)
    val innerLarge = RoundedCornerShape(radiusInnerLarge)
    val badge = RoundedCornerShape(radiusBadge)
    val fab = RoundedCornerShape(radiusFab)
    val outer = RoundedCornerShape(radiusOuter)
    val hero = RoundedCornerShape(radiusHero)

    /** Pilules, pastilles, jour courant. */
    val full = RoundedCornerShape(FULL_PERCENT)
}

/**
 * `Shapes` Material 3 alignées sur [FuelShapes] : les composants Material non encore remplacés par le kit (058 à
 * 060) prennent déjà les rayons de J (cartes : `medium` = 16 dp ; dialogues : `extraLarge` = 36 dp).
 */
val FuelMaterialShapes: Shapes = Shapes(
    extraSmall = FuelShapes.inner,
    small = FuelShapes.innerLarge,
    medium = FuelShapes.badge,
    large = FuelShapes.outer,
    extraLarge = FuelShapes.hero
)
