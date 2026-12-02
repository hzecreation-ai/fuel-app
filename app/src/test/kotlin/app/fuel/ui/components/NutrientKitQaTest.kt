package app.fuel.ui.components

import app.fuel.data.model.ProductType
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.LightPalette
import java.text.NumberFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA du ticket 059 (docs/tests.md §51) : cas limites de la logique pure du kit (valeurs extrêmes, valeurs invalides,
 * séparateur des milliers réellement produit par le format français, couleurs selon le sens).
 */
class NutrientKitQaTest {
    @Test
    fun `extreme and infinite values keep the level between 0 and 1`() {
        assertEquals(1f, NutrientKit.level(Double.POSITIVE_INFINITY, 1_500.0), 0f)
        assertEquals(0f, NutrientKit.level(500.0, Double.POSITIVE_INFINITY), 0f)
        assertEquals(1f, NutrientKit.level(Double.MAX_VALUE, Double.MIN_VALUE), 0f)
        assertEquals(1f, NutrientKit.level(1e-9, 1e-12), 0f)
        assertEquals(0f, NutrientKit.level(Double.NEGATIVE_INFINITY, 100.0), 0f)
        // Très longue séance (ultra de 24 h) : 18 L prévus, 9 L réalisés.
        assertEquals(0.5f, NutrientKit.level(9_000.0, 18_000.0), 1e-6f)
    }

    @Test
    fun `above state without overshoot still draws the rim and a partial level`() {
        // L'état vient de l'appelant : le composant ne le corrige pas (pas de décision de tolérance).
        assertEquals(GaugeVisual(0.5f, true), NutrientKit.gaugeVisual(50.0, 100.0, GaugeState.Above))
        assertEquals(GaugeVisual(1f, false), NutrientKit.gaugeVisual(150.0, 100.0, GaugeState.Below))
    }

    @Test
    fun `inline threshold is strictly above 130 percent`() {
        assertFalse(NutrientKit.usesInlineLayout(1.29f))
        assertFalse(NutrientKit.usesInlineLayout(NutrientKit.INLINE_FONT_SCALE))
        assertTrue(NutrientKit.usesInlineLayout(1.31f))
        assertFalse(NutrientKit.usesInlineLayout(Float.NaN))
    }

    @Test
    fun `French format output is widened and only its thousands separator changes`() {
        val format = NumberFormat.getIntegerInstance(Locale.FRANCE)
        val raw = format.format(1_234_567)
        val widened = NutrientKit.widenThousands(raw)
        assertFalse("U+202F restante : $widened", widened.contains(' '))
        assertEquals("1 234 567", widened)
        // Idempotent, et les autres caractères (virgule décimale, espace normale, U+00A0) ne bougent pas.
        assertEquals(widened, NutrientKit.widenThousands(widened))
        assertEquals("350,5 mg", NutrientKit.widenThousands("350,5 mg"))
        assertEquals("", NutrientKit.widenThousands(""))
        // La longueur ne change pas : aucune position de texte (sélection, découpe) n'est décalée.
        assertEquals(raw.length, widened.length)
    }

    @Test
    fun `constants are the expected code points`() {
        assertEquals(0x202F, NutrientKit.NARROW_NO_BREAK_SPACE.code)
        assertEquals(0x00A0, NutrientKit.NO_BREAK_SPACE.code)
    }

    @Test
    fun `invalid nutrition values fall back to the flower except for typed products`() {
        assertEquals(Nutrient.CARBS, NutrientKit.mainNutrient(ProductType.OTHER, Double.NaN, 300.0))
        assertEquals(Nutrient.CARBS, NutrientKit.mainNutrient(ProductType.OTHER, 0.0, Double.NaN))
        // Valeurs négatives (impossible à la saisie, mais pas de forme surprenante) : règle 3 appliquée telle quelle.
        assertEquals(Nutrient.SODIUM, NutrientKit.mainNutrient(ProductType.BAR, -1.0, 100.0))
        assertEquals(Nutrient.WATER, NutrientKit.mainNutrient(ProductType.DRINK, Double.NaN, null))
        assertEquals(Nutrient.SODIUM, NutrientKit.mainNutrient(ProductType.SALT_TABLET, 90.0, 0.0))
    }

    @Test
    fun `state colors are distinct from each other in both themes`() {
        listOf(LightPalette, DarkPalette).forEach { palette ->
            val colors = listOf(GaugeState.InTarget, GaugeState.Below, GaugeState.Above).map { stateColor(palette, it) }
            assertEquals(3, colors.toSet().size)
            assertEquals(palette.gaugeTrack, stateColor(palette, GaugeState.Empty))
            // La piste d'une jauge vide ne se confond pas avec le remplissage d'un état.
            colors.forEach { assertNotEquals(palette.gaugeTrack, it) }
        }
    }

    @Test
    fun `state badge without state falls back to the neutral track`() {
        listOf(LightPalette, DarkPalette).forEach { palette ->
            assertEquals(
                badgeColors(palette, NutrientBadgeVariant.State, GaugeState.Empty),
                badgeColors(palette, NutrientBadgeVariant.State, null)
            )
        }
    }
}
