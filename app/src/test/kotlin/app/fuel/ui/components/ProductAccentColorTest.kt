package app.fuel.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.fuel.data.model.ProductAccent
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 035 : couleurs d'accent des icônes de produits. Contrastes (≥ 3:1 pictogramme / fond, ≥ 4,5:1 sur la pastille
 * teintée) en clair et en sombre, et teintes bleu canard / prune distinctes des couleurs d'état et de l'ambre. Ticket
 * 056 : l'accent par défaut suit `accentText` (citron en sombre, olive en clair).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductAccentColorTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var light: FuelPalette
    private lateinit var dark: FuelPalette

    @Before
    fun setUp() {
        composeRule.setContent {
            FuelTheme(darkTheme = false) { light = LocalFuelPalette.current }
            FuelTheme(darkTheme = true) { dark = LocalFuelPalette.current }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `every accent keeps the pictogram and tinted badge contrasts in light and dark`() {
        for ((mode, p) in listOf("clair" to light, "sombre" to dark)) {
            for (accent in ProductAccent.entries) {
                val color = accent.color(p)
                for ((ground, bg) in listOf("carte" to p.surfaceContainer, "fond" to p.background)) {
                    val onGround = contrast(color, bg)
                    assertTrue("$mode, $accent / $ground : $onGround < 3", onGround >= 3.0)
                    val badge = color.copy(alpha = BACKGROUND_ALPHA).compositeOver(bg)
                    val onBadge = contrast(color, badge)
                    assertTrue("$mode, $accent / pastille sur $ground : $onBadge < 4,5", onBadge >= 4.5)
                }
            }
        }
    }

    @Test
    fun `teal and plum are icon-only tints, distinct from state colors and the ravito amber`() {
        for ((mode, p) in listOf("clair" to light, "sombre" to dark)) {
            val reserved = mapOf(
                "sous la cible" to p.below,
                "erreur" to p.error,
                "ambre ravito" to p.tertiary,
                "vert (dans la cible)" to p.inTarget,
                "accent par défaut (citron ou olive)" to p.accentText
            )
            for (accent in listOf(ProductAccent.TEAL, ProductAccent.PLUM)) {
                val color = accent.color(p)
                reserved.forEach { (what, other) ->
                    assertTrue("$mode, $accent = $what", color != other)
                    val distance = hueDistance(color, other)
                    assertTrue("$mode, $accent trop proche de $what : $distance°", distance >= MIN_HUE_DISTANCE)
                }
            }
        }
    }

    @Test
    fun `the four accents are four different colors`() {
        for (p in listOf(light, dark)) {
            assertEquals(ProductAccent.entries.size, ProductAccent.entries.map { it.color(p) }.distinct().size)
        }
        assertEquals(light.accentText, (null as ProductAccent?).color(light))
        assertEquals(dark.accentText, (null as ProductAccent?).color(dark))
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }

    /** Écart de teinte (cercle HSV, en degrés) entre deux couleurs. */
    private fun hueDistance(a: Color, b: Color): Float {
        val d = abs(hue(a) - hue(b))
        return minOf(d, 360f - d)
    }

    private fun hue(c: Color): Float {
        val max = maxOf(c.red, c.green, c.blue)
        val delta = max - minOf(c.red, c.green, c.blue)
        if (delta == 0f) return 0f
        val h = when (max) {
            c.red -> ((c.green - c.blue) / delta).mod(6f)
            c.green -> (c.blue - c.red) / delta + 2f
            else -> (c.red - c.green) / delta + 4f
        }
        return h * 60f
    }

    private companion object {
        const val MIN_HUE_DISTANCE = 30f
    }
}
