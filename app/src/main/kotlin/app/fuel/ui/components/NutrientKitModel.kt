package app.fuel.ui.components

import androidx.compose.ui.graphics.Color
import app.fuel.data.model.ProductType
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.theme.FuelPalette

// Logique pure du kit « formes de nutriment » (ticket 059), testée en JVM : niveau des jauges, nutriment principal
// d'un produit, bascule en présentation en ligne, couleurs choisies selon le sens (R2), séparateur des milliers.
// Les composables (`NutrientBadge`, `ShapeGauge`, `ProductIconBadge`) ne décident que de l'apparence (R3).

/**
 * État d'une jauge ou d'un badge d'état : toujours couleur + icône + mot. La tolérance (« dans la cible » à ± x %)
 * est décidée par l'appelant, jamais par le composant.
 */
enum class GaugeState {
    /** Dans la cible : vert, coche. */
    InTarget,

    /** Sous la cible : jaune, flèche vers le bas. */
    Below,

    /** Au-dessus de la cible : corail, flèche vers le haut, forme à 115 % derrière. */
    Above,

    /** Rien de prévu : piste seule, chiffre clair, sans badge d'état. */
    Empty
}

/** Ce que la jauge dessine : niveau de remplissage (0 à 1) et forme débordante derrière. */
data class GaugeVisual(val level: Float, val overflow: Boolean)

object NutrientKit {
    /** Au-delà de cette échelle de police, une forme à taille fixe ne contient plus de texte (§2). */
    const val INLINE_FONT_SCALE: Float = 1.3f

    /** Espace fine insécable produite par le format français des milliers (U+202F). */
    const val NARROW_NO_BREAK_SPACE: Char = ' '

    /** Espace insécable normale (U+00A0), plus large dans Google Sans Flex (BUG-101). */
    const val NO_BREAK_SPACE: Char = ' '

    /**
     * Niveau d'une jauge = réalisé ÷ cible, plafonné à 100 % (§2). Cible nulle, négative ou invalide : pleine dès
     * qu'il y a quelque chose, vide sinon (jamais de division par zéro).
     */
    fun level(realized: Double, target: Double): Float {
        if (realized.isNaN() || realized <= 0.0) return 0f
        if (target.isNaN() || target <= 0.0) return 1f
        return (realized / target).coerceIn(0.0, 1.0).toFloat()
    }

    /** Dessin d'une jauge : `Empty` = piste seule ; la forme ne déborde qu'à l'état `Above` décidé par l'appelant. */
    fun gaugeVisual(realized: Double, target: Double, state: GaugeState): GaugeVisual = when (state) {
        GaugeState.Empty -> GaugeVisual(level = 0f, overflow = false)
        else -> GaugeVisual(level = level(realized, target), overflow = state == GaugeState.Above)
    }

    /** Vrai si la police du téléphone dépasse 130 % : les badges passent en présentation en ligne. */
    fun usesInlineLayout(fontScale: Float): Boolean = fontScale > INLINE_FONT_SCALE

    /**
     * BUG-104 (décision du chef de projet, délégation du porteur, 01/12/2026) : la jauge passe en ligne dès 115 % de
     * police ; entre 115 et 130 %, « / cible unité » ne tenait plus dans la forme de 100 dp.
     */
    const val GAUGE_INLINE_FONT_SCALE: Float = 1.15f

    /** Vrai si la jauge passe en présentation en ligne (dès 115 %, à l'arrondi de l'échelle près). */
    fun usesGaugeInlineLayout(fontScale: Float): Boolean = fontScale >= GAUGE_INLINE_FONT_SCALE - SCALE_EPSILON

    private const val SCALE_EPSILON: Float = 0.001f

    /**
     * BUG-101 : dans Google Sans Flex, l'espace fine des milliers se voit à peine (« 1 500 » lu « 1500 »). Les
     * chiffres du kit la remplacent par une espace insécable normale, à l'affichage seulement.
     */
    fun widenThousands(figure: String): String = figure.replace(NARROW_NO_BREAK_SPACE, NO_BREAK_SPACE)

    /** Gluon (U+2060, invisible) : interdit la coupure de ligne à l'endroit où il est posé. */
    const val WORD_JOINER: Char = '⁠'

    /**
     * BUG-181 : à 200 %, la coupure de ligne autorisée après « / » séparait « mg/ » de « h ». Un gluon après chaque
     * barre oblique garde l'unité d'un seul tenant (« mg/h ») ; le nombre et l'unité restent liés par U+00A0.
     */
    fun unbreakableUnit(unit: String): String = unit.replace("/", "/$WORD_JOINER")

    /**
     * Nutriment principal d'un produit, qui donne la forme de sa pastille (décision du PO du 01/12/2026, ticket 059).
     * Règles dans l'ordre : boisson (y compris l'eau plate) → eau ; pastille de sel → sodium ; autre produit à moins
     * de 5 g de glucides et au moins 100 mg de sodium → sodium ; sinon glucides. [sodiumMg] absent = 0.
     */
    fun mainNutrient(type: ProductType, carbsG: Double, sodiumMg: Double?): Nutrient = when {
        type == ProductType.DRINK -> Nutrient.WATER
        type == ProductType.SALT_TABLET -> Nutrient.SODIUM
        carbsG < SALTY_MAX_CARBS_G && (sodiumMg ?: 0.0) >= SALTY_MIN_SODIUM_MG -> Nutrient.SODIUM
        else -> Nutrient.CARBS
    }

    /** Seuils de la règle 3 (choix du projet, [INCERTAIN] selon le PO). */
    const val SALTY_MAX_CARBS_G: Double = 5.0
    const val SALTY_MIN_SODIUM_MG: Double = 100.0
}

/**
 * Couleurs d'une jauge pour un état. Le chiffre est dessiné deux fois : [onFill] sur la partie pleine, [onTrack] sur
 * la partie vide (CA4 : AA dans les deux cas). [rim] = forme à 115 % de l'état `Above` (décorative).
 */
data class GaugeColors(val fill: Color, val onFill: Color, val track: Color, val onTrack: Color, val rim: Color)

fun gaugeColors(palette: FuelPalette, state: GaugeState): GaugeColors = GaugeColors(
    fill = stateColor(palette, state),
    onFill = palette.gaugeFillText,
    track = palette.gaugeTrack,
    onTrack = palette.onSurface,
    rim = palette.overflowRim
)

/** Couleur d'un état (§1.2) ; `Empty` n'a pas de couleur d'état : piste. */
fun stateColor(palette: FuelPalette, state: GaugeState): Color = when (state) {
    GaugeState.InTarget -> palette.inTarget
    GaugeState.Below -> palette.below
    GaugeState.Above -> palette.error
    GaugeState.Empty -> palette.gaugeTrack
}

/**
 * Variante d'un badge de nutriment, choisie selon son sens (R2). [showsState] : le pictogramme devient l'icône du
 * [GaugeState] donné (s'il y en a un).
 */
enum class NutrientBadgeVariant(val showsState: Boolean = false) {
    /** Conteneur tonal (défaut). */
    Tonal,

    /** Bloc héros : citron en sombre, encre en clair (le citron n'est jamais posé sur une surface claire). */
    Hero,

    /** Couleur d'état + icône (avec un [GaugeState]). */
    State(showsState = true),

    /** Sur une carte ambre (prochaine prise) : forme brune, contenu ambre. */
    OnAmber,

    /**
     * Neutre, sans couleur d'état (ticket 068) : forme couleur de piste, contenu clair. « Eau — À la soif », cible
     * avant le départ, ou cumul « En avance » (l'icône d'un [GaugeState] éventuel, jamais sa couleur : l'appli
     * prescrit, elle ne contrôle pas).
     */
    Neutral(showsState = true)
}

/** Couleurs d'un badge : forme, chiffre, unité, pictogramme. */
data class BadgeColors(val container: Color, val figure: Color, val unit: Color, val icon: Color)

fun badgeColors(palette: FuelPalette, variant: NutrientBadgeVariant, state: GaugeState?): BadgeColors = when (variant) {
    NutrientBadgeVariant.Tonal -> BadgeColors(
        container = palette.primaryContainer,
        figure = palette.onPrimaryContainer,
        unit = palette.onContainerVariant,
        icon = palette.onContainerAccent
    )

    NutrientBadgeVariant.Hero -> palette.onPrimary.let {
        BadgeColors(container = palette.primary, figure = it, unit = it, icon = it)
    }

    NutrientBadgeVariant.OnAmber -> palette.tertiary.let {
        BadgeColors(container = palette.onTertiary, figure = it, unit = it, icon = it)
    }

    NutrientBadgeVariant.Neutral -> BadgeColors(
        container = palette.gaugeTrack,
        figure = palette.onSurface,
        unit = palette.onSurfaceVariant,
        icon = palette.onSurface
    )

    NutrientBadgeVariant.State -> when (state ?: GaugeState.Empty) {
        GaugeState.InTarget -> palette.inTarget.let {
            BadgeColors(container = palette.inTargetContainer, figure = it, unit = it, icon = it)
        }

        GaugeState.Below -> palette.below.let {
            BadgeColors(container = palette.belowContainer, figure = it, unit = it, icon = it)
        }

        GaugeState.Above -> palette.onErrorContainer.let {
            BadgeColors(container = palette.errorContainer, figure = it, unit = it, icon = it)
        }

        GaugeState.Empty -> palette.onSurface.let {
            BadgeColors(container = palette.gaugeTrack, figure = it, unit = it, icon = it)
        }
    }
}
