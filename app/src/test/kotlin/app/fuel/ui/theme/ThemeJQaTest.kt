package app.fuel.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.fuel.testing.WcagContrast
import app.fuel.testing.WcagContrast.TEXT_AA
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * QA du ticket 056 (§48 de `docs/tests.md`) : compléments aux tests du développeur.
 * - le thème par défaut suit le mode **du téléphone** (qualificatif `night`), et un changement de mode en cours
 *   d'exécution met à jour palette et schéma ;
 * - rôles Material 3 dérivés (hypothèses du développeur, ADR 009 J1) : pas de teinte d'élévation, une seule couleur
 *   d'action, couleurs opaques ;
 * - aucun rôle de contenu du schéma clair ne vaut le citron, sauf ceux posés sur le charbon ;
 * - paires texte / fond utilisées par des écrans hors des paires du test de contrastes : carte Material 3 par défaut
 *   (`surfaceContainerHighest`) et carte tonale `secondaryContainer` (Intervals.icu, météo).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ThemeJQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun hex(color: Color) = "#%06X".format(color.toArgb() and 0xFFFFFF)

    private fun schemes(): kotlin.Pair<ColorScheme, ColorScheme> {
        lateinit var light: ColorScheme
        lateinit var dark: ColorScheme
        composeRule.setContent {
            FuelTheme(darkTheme = false) { light = MaterialTheme.colorScheme }
            FuelTheme(darkTheme = true) { dark = MaterialTheme.colorScheme }
        }
        composeRule.waitForIdle()
        return light to dark
    }

    @Test
    @Config(qualifiers = "notnight")
    fun `default theme is light when the phone is in light mode`() {
        var background = Color.Unspecified
        var palette: FuelPalette? = null
        composeRule.setContent {
            FuelTheme {
                background = MaterialTheme.colorScheme.background
                palette = LocalFuelPalette.current
            }
        }
        composeRule.waitForIdle()
        assertEquals("#F4F5F0", hex(background))
        assertEquals("#F4F5F0", hex(palette!!.background))
    }

    @Test
    @Config(qualifiers = "night")
    fun `default theme is dark when the phone is in dark mode`() {
        var background = Color.Unspecified
        var palette: FuelPalette? = null
        composeRule.setContent {
            FuelTheme {
                background = MaterialTheme.colorScheme.background
                palette = LocalFuelPalette.current
            }
        }
        composeRule.waitForIdle()
        assertEquals("#0A0C0F", hex(background))
        assertEquals("#0A0C0F", hex(palette!!.background))
    }

    @Test
    fun `switching mode at runtime updates palette and scheme`() {
        var dark by mutableStateOf(false)
        var background = Color.Unspecified
        var primary = Color.Unspecified
        composeRule.setContent {
            FuelTheme(darkTheme = dark) {
                background = MaterialTheme.colorScheme.background
                primary = LocalFuelPalette.current.primary
            }
        }
        composeRule.waitForIdle()
        assertEquals("#F4F5F0", hex(background))
        assertEquals("#14171A", hex(primary))
        dark = true
        composeRule.waitForIdle()
        assertEquals("#0A0C0F", hex(background))
        assertEquals("#C8F03C", hex(primary))
    }

    @Test
    fun `derived Material 3 roles follow the palette`() {
        val (light, dark) = schemes()
        for ((mode, s) in listOf("clair" to light, "sombre" to dark)) {
            // §1.6 : pas de teinte d'élévation (la profondeur vient des surfaces tonales).
            assertEquals("$mode surfaceTint", s.background, s.surfaceTint)
            // Une seule couleur d'action.
            assertEquals("$mode secondary", s.primary, s.secondary)
            assertEquals("$mode onSecondary", s.onPrimary, s.onSecondary)
            assertEquals("$mode surfaceVariant", s.surfaceContainerHighest, s.surfaceVariant)
            assertEquals("$mode scrim", Color.Black, s.scrim)
        }
        assertEquals("#FFFFFF", hex(light.onError))
        assertEquals("#0A0C0F", hex(dark.onError))
        assertEquals("#C8F03C", hex(light.inversePrimary))
        assertEquals("#4A6B00", hex(dark.inversePrimary))
    }

    @Test
    fun `every scheme and palette color is opaque`() {
        val (light, dark) = schemes()
        for (s in listOf(light, dark)) {
            val colors = ColorScheme::class.java.declaredFields
                .filter { it.type == Long::class.javaPrimitiveType }
                .onEach { it.isAccessible = true }
                .map { it.name to Color(it.getLong(s).toULong()) }
            assertEquals(true, colors.size >= 40)
            colors.forEach { (name, c) -> assertEquals(name, 1f, c.alpha) }
        }
        for (p in listOf(LightPalette, DarkPalette, LiveSessionPalette)) {
            FuelPalette::class.java.declaredFields
                .filter { it.type == Long::class.javaPrimitiveType }
                .onEach { it.isAccessible = true }
                .forEach { assertEquals(it.name, 1f, Color(it.getLong(p).toULong()).alpha) }
        }
    }

    @Test
    fun `no light content role is lime except those set on charcoal`() {
        val (light, _) = schemes()
        val lime = Color(0xFFC8F03C)
        val content = mapOf(
            "primary" to light.primary,
            "secondary" to light.secondary,
            "tertiary" to light.tertiary,
            "error" to light.error,
            "onSurface" to light.onSurface,
            "onSurfaceVariant" to light.onSurfaceVariant,
            "onBackground" to light.onBackground,
            "outline" to light.outline,
            "onPrimaryContainer" to light.onPrimaryContainer,
            "onSecondaryContainer" to light.onSecondaryContainer,
            "onTertiaryContainer" to light.onTertiaryContainer,
            "onErrorContainer" to light.onErrorContainer,
            "onPrimaryFixedVariant" to light.onPrimaryFixedVariant
        )
        content.forEach { (name, c) -> assertNotEquals("clair $name", lime, c) }
        // Le citron n'apparaît en clair que posé sur le charbon : onPrimary / primary, inversePrimary / inverseSurface.
        assertEquals("#14171A", hex(light.primary))
        assertEquals("#14171A", hex(light.inverseSurface))
    }

    /**
     * Cartes Material 3 sans couleur explicite (`Card()` : fond `surfaceContainerHighest`) dans la composition du
     * ravito, les horaires, les produits ; carte de la séance Intervals.icu appliquée (`surfaceContainer` depuis
     * BUG-097 : texte d'erreur « champs manquants », bouton texte) ; carte tonale `secondaryContainer` de la météo
     * (texte courant et boutons texte, sans texte d'erreur).
     */
    @Test
    fun `text on default and tonal cards meets AA`() {
        val (light, dark) = schemes()
        val failures = listOf("clair" to light, "sombre" to dark).flatMap { (mode, s) ->
            listOf(
                "onSurface / surfaceContainerHighest" to (s.onSurface to s.surfaceContainerHighest),
                "primary / surfaceContainerHighest" to (s.primary to s.surfaceContainerHighest),
                "error / surfaceContainerHighest" to (s.error to s.surfaceContainerHighest),
                "onSurfaceVariant / surfaceContainerHighest" to (s.onSurfaceVariant to s.surfaceContainerHighest),
                "onSecondaryContainer / secondaryContainer" to (s.onSecondaryContainer to s.secondaryContainer),
                "primary / secondaryContainer" to (s.primary to s.secondaryContainer),
                "error / surfaceContainer (carte Intervals.icu)" to (s.error to s.surfaceContainer),
                "primary / surfaceContainer (carte Intervals.icu)" to (s.primary to s.surfaceContainer)
            ).mapNotNull { (name, colors) ->
                val ratio = WcagContrast.ratio(colors.first, colors.second)
                println("QA 056 [$mode] $name : %.2f:1".format(ratio))
                if (ratio + 1e-9 < TEXT_AA) "[$mode] $name : %.2f:1".format(ratio) else null
            }
        }
        assertEquals(failures.joinToString("\n"), emptyList<String>(), failures)
        // Pour mémoire : le texte d'erreur sur le conteneur tonal sombre ne passe pas (4,08:1), d'où BUG-097.
        assertEquals(4.08, WcagContrast.ratio(dark.error, dark.secondaryContainer), 0.01)
    }

    /** BUG-097 : la carte de la séance Intervals.icu appliquée (texte d'erreur) n'est plus sur le conteneur tonal. */
    @Test
    fun `applied Intervals card does not put error text on the tonal container`() {
        val root = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
        val source = File(root, "kotlin/app/fuel/feature/session/IntervalsSection.kt").readText()
        assertTrue(source.contains("colorScheme.error"))
        assertFalse(source.contains("colorScheme.secondaryContainer"))
    }
}
