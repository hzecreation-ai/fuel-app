package app.fuel.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.fuel.R
import app.fuel.engine.composition.Nutrient

/**
 * Les trois formes de nutriment de la direction J (ticket 059, `docs/design/024-j-specs.md` §1.4) : « la forme dit le
 * nutriment, la couleur dit l'état ». Fleur = glucides, arche = eau, gemme = sodium. Fleur et gemme sont tracées
 * depuis les chemins de référence (repère centré de −50 à +50), mis à l'échelle de la taille demandée ; l'arche est
 * un `RoundedCornerShape`. Aucune dépendance nouvelle, pas de `MaterialShapes` (ADR 009 J2).
 */
object NutrientShape {
    /** Côté du carré de référence des tracés (de −50 à +50). */
    internal const val REFERENCE_SIZE: Float = 100f

    /** Fleur à 8 lobes (glucides). */
    internal const val FLOWER_PATH: String =
        "M42.87 -14.52A18.33 18.33 0 0 1 42.87 14.52A6 6 0 0 0 40.58 20.05A18.33 18.33 0 0 1 20.05 40.58" +
            "A6 6 0 0 0 14.52 42.87A18.33 18.33 0 0 1 -14.52 42.87A6 6 0 0 0 -20.05 40.58" +
            "A18.33 18.33 0 0 1 -40.58 20.05A6 6 0 0 0 -42.87 14.52A18.33 18.33 0 0 1 -42.87 -14.52" +
            "A6 6 0 0 0 -40.58 -20.05A18.33 18.33 0 0 1 -20.05 -40.58A6 6 0 0 0 -14.52 -42.87" +
            "A18.33 18.33 0 0 1 14.52 -42.87A6 6 0 0 0 20.05 -40.58A18.33 18.33 0 0 1 40.58 -20.05" +
            "A6 6 0 0 0 42.87 -14.52Z"

    /** Hexagone pointe en haut et en bas, coins arrondis (sodium). */
    internal const val GEM_PATH: String =
        "M-18.43 -43.98Q0 -56 18.43 -43.98L35.95 -32.56Q46 -26 46.48 -14.01L47.52 12.01Q48 24 37.82 30.36" +
            "L11.87 46.58Q0 54 -11.87 46.58L-37.82 30.36Q-48 24 -47.52 12.01L-46.48 -14.01Q-46 -26 -35.95 -32.56Z"

    /** Arrondi des coins de l'arche : 50 % en haut (demi-cercle), 14 % en bas. */
    internal const val ARCH_TOP_PERCENT: Int = 50
    internal const val ARCH_BOTTOM_PERCENT: Int = 14

    val Flower: Shape = ReferencePathShape(FLOWER_PATH)

    val Arch: Shape = RoundedCornerShape(
        topStartPercent = ARCH_TOP_PERCENT,
        topEndPercent = ARCH_TOP_PERCENT,
        bottomEndPercent = ARCH_BOTTOM_PERCENT,
        bottomStartPercent = ARCH_BOTTOM_PERCENT
    )

    val Gem: Shape = ReferencePathShape(GEM_PATH)

    /** Forme d'un nutriment. */
    fun of(nutrient: Nutrient): Shape = when (nutrient) {
        Nutrient.CARBS -> Flower
        Nutrient.WATER -> Arch
        Nutrient.SODIUM -> Gem
    }
}

/** Nom du nutriment, toujours écrit à côté ou sous sa forme (CA2). */
@StringRes
fun Nutrient.labelRes(): Int = when (this) {
    Nutrient.CARBS -> R.string.nutrient_name_carbs
    Nutrient.WATER -> R.string.nutrient_name_water
    Nutrient.SODIUM -> R.string.nutrient_name_sodium
}

/** Pictogramme du nutriment, posé dans un badge de 36, 44 ou 56 dp. */
@DrawableRes
fun Nutrient.iconRes(): Int = when (this) {
    Nutrient.CARBS -> R.drawable.ic_nutrient_carbs
    Nutrient.WATER -> R.drawable.ic_nutrient_water
    Nutrient.SODIUM -> R.drawable.ic_nutrient_sodium
}

/**
 * Forme tracée dans le carré de référence centré (−50 à +50), étirée à la taille demandée. Le tracé est analysé une
 * seule fois ; chaque contour en est une copie transformée.
 */
private class ReferencePathShape(pathData: String) : Shape {
    private val reference: Path = PathParser().parsePathString(pathData).toPath()

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val matrix = Matrix().apply {
            translate(size.width / 2f, size.height / 2f)
            scale(size.width / NutrientShape.REFERENCE_SIZE, size.height / NutrientShape.REFERENCE_SIZE)
        }
        val path = Path().apply {
            addPath(reference)
            transform(matrix)
        }
        return Outline.Generic(path)
    }
}
