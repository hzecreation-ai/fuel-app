package app.fuel.ui.components

import android.graphics.Region
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.fuel.engine.composition.Nutrient
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ticket 059, CA1 : les trois formes reproduisent les tracés du §1.4 (points extrêmes, creux de la fleur) et se
 * mettent à l'échelle de 16 à 116 dp. Graphisme natif pour mesurer les vrais contours.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class NutrientShapeTest {
    private val density = Density(1f)

    private fun outline(shape: Shape, side: Float): Outline =
        shape.createOutline(Size(side, side), LayoutDirection.Ltr, density)

    private fun path(shape: Shape, side: Float): Path = (outline(shape, side) as Outline.Generic).path

    /** Contour rasterisé au pixel (les bornes de `Path.getBounds` incluent les points de contrôle). */
    private fun Path.region(): Region {
        val bounds = getBounds()
        return Region().apply {
            setPath(
                asAndroidPath(),
                Region(
                    bounds.left.toInt() - 1,
                    bounds.top.toInt() - 1,
                    bounds.right.toInt() + 1,
                    bounds.bottom.toInt() + 1
                )
            )
        }
    }

    /** Le point (x, y) est-il dans le contour ? */
    private fun Path.contains(x: Float, y: Float): Boolean = region().contains(x.roundToInt(), y.roundToInt())

    /** Bornes réelles du contour, au pixel près. */
    private fun Path.exactBounds(): Rect = region().bounds.let {
        Rect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat())
    }

    private fun assertBounds(expected: Rect, actual: Rect, tolerance: Float) {
        assertEquals("gauche", expected.left, actual.left, tolerance)
        assertEquals("haut", expected.top, actual.top, tolerance)
        assertEquals("droite", expected.right, actual.right, tolerance)
        assertEquals("bas", expected.bottom, actual.bottom, tolerance)
    }

    @Test
    fun `each nutrient has its shape`() {
        assertSame(NutrientShape.Flower, NutrientShape.of(Nutrient.CARBS))
        assertSame(NutrientShape.Arch, NutrientShape.of(Nutrient.WATER))
        assertSame(NutrientShape.Gem, NutrientShape.of(Nutrient.SODIUM))
    }

    @Test
    fun `flower fills its square with outer radius 50 and hollows at 44_4`() {
        val side = 1_000f
        val flower = path(NutrientShape.Flower, side)
        assertBounds(Rect(0f, 0f, side, side), flower.exactBounds(), tolerance = 2f)
        val center = side / 2f
        fun at(angleDeg: Double, radius: Float): Pair<Float, Float> {
            val a = Math.toRadians(angleDeg)
            return (center + radius * cos(a).toFloat()) to (center + radius * sin(a).toFloat())
        }
        for (lobe in 0 until 8) {
            val angle = lobe * 45.0
            // Sommet du lobe (rayon 50) dedans, au-delà dehors.
            at(angle, 490f).let { (x, y) -> assertTrue("lobe $lobe", flower.contains(x, y)) }
            at(angle, 510f).let { (x, y) -> assertFalse("hors lobe $lobe", flower.contains(x, y)) }
            // Creux entre deux lobes à 44,4 : dedans à 43, dehors à 46.
            at(angle + 22.5, 430f).let { (x, y) -> assertTrue("creux $lobe", flower.contains(x, y)) }
            at(angle + 22.5, 460f).let { (x, y) -> assertFalse("hors creux $lobe", flower.contains(x, y)) }
        }
    }

    @Test
    fun `gem is a rounded hexagon pointing up and down`() {
        val side = 1_000f
        val gem = path(NutrientShape.Gem, side)
        // Extrêmes calculés depuis le tracé : x de −47,5 à +47,5, y de −50 à +50,3.
        assertBounds(Rect(25f, 0f, 975f, 1_003f), gem.exactBounds(), tolerance = 3f)
        assertTrue(gem.contains(500f, 10f))
        // Les coins carrés du carré de référence sont hors de la gemme.
        assertFalse(gem.contains(30f, 30f))
        assertFalse(gem.contains(970f, 970f))
    }

    @Test
    fun `arch has half-round top corners and 14 percent bottom corners`() {
        val side = 100f
        val arch = outline(NutrientShape.Arch, side) as Outline.Rounded
        val rect = arch.roundRect
        assertEquals(50f, rect.topLeftCornerRadius.x, 0.01f)
        assertEquals(50f, rect.topRightCornerRadius.x, 0.01f)
        assertEquals(14f, rect.bottomLeftCornerRadius.x, 0.01f)
        assertEquals(14f, rect.bottomRightCornerRadius.x, 0.01f)
    }

    @Test
    fun `shapes scale from 16 to 116 dp`() {
        for (side in listOf(16f, 36f, 56f, 100f, 116f)) {
            assertBounds(Rect(0f, 0f, side, side), path(NutrientShape.Flower, side).exactBounds(), 1f)
            val gem = path(NutrientShape.Gem, side).exactBounds()
            assertEquals(side * 0.95f, gem.width, 1f)
            assertEquals(side, gem.height, 1f)
            val arch = (outline(NutrientShape.Arch, side) as Outline.Rounded).roundRect
            assertEquals(side / 2f, arch.topLeftCornerRadius.x, 0.01f)
        }
    }
}
