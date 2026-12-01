package app.fuel.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.fuel.data.model.ProductAccent
import app.fuel.ui.components.color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 056 : valeurs du thème J (`docs/design/024-j-specs.md` §1.1 et §1.2) dans `FuelPalette` et dans le schéma
 * Material 3 donné par `FuelTheme`, en clair et en sombre (CA2) ; citron jamais en texte sur surface claire (CA5) ;
 * le thème suit le mode demandé (CA6) ; séance en cours sur fond noir pur (CA4).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ThemeValuesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var lightPalette: FuelPalette
    private lateinit var darkPalette: FuelPalette
    private lateinit var lightScheme: ColorScheme
    private lateinit var darkScheme: ColorScheme

    @Before
    fun setUp() {
        composeRule.setContent {
            FuelTheme(darkTheme = false) {
                lightPalette = LocalFuelPalette.current
                lightScheme = MaterialTheme.colorScheme
            }
            FuelTheme(darkTheme = true) {
                darkPalette = LocalFuelPalette.current
                darkScheme = MaterialTheme.colorScheme
            }
        }
        composeRule.waitForIdle()
    }

    private fun hex(color: Color) = "#%06X".format(color.toArgb() and 0xFFFFFF)

    /** Compare chaque rôle (nom → couleur réelle) à sa valeur attendue (`#RRGGBB`), et liste tous les écarts. */
    private fun check(mode: String, expected: List<Triple<String, Color, String>>) {
        val wrong = expected.filter { (_, actual, value) -> hex(actual) != value }
            .map { (name, actual, value) -> "$mode $name : ${hex(actual)} au lieu de $value" }
        assertEquals(wrong.joinToString("\n"), emptyList<String>(), wrong)
    }

    private infix fun Pair<String, Color>.isHex(value: String) = Triple(first, second, value)

    @Test
    fun `color scheme roles are the J values of section 1_1`() {
        for ((mode, s, dark) in listOf(Triple("sombre", darkScheme, true), Triple("clair", lightScheme, false))) {
            fun v(d: String, l: String) = if (dark) d else l
            check(
                mode,
                listOf(
                    ("background" to s.background) isHex v("#0A0C0F", "#F4F5F0"),
                    ("surface" to s.surface) isHex v("#0A0C0F", "#F4F5F0"),
                    ("surfaceContainer" to s.surfaceContainer) isHex v("#181C20", "#FFFFFF"),
                    ("surfaceContainerHigh" to s.surfaceContainerHigh) isHex v("#1E2329", "#F1F2EE"),
                    ("surfaceContainerHighest" to s.surfaceContainerHighest) isHex v("#2A3037", "#E3E6E0"),
                    ("onSurface" to s.onSurface) isHex v("#F5F7F5", "#0E1113"),
                    ("onBackground" to s.onBackground) isHex v("#F5F7F5", "#0E1113"),
                    ("onSurfaceVariant" to s.onSurfaceVariant) isHex v("#A0A8B0", "#4A5058"),
                    ("outline" to s.outline) isHex v("#A0A8B0", "#4A5058"),
                    ("outlineVariant" to s.outlineVariant) isHex v("#2A3037", "#E3E6E0"),
                    ("primary" to s.primary) isHex v("#C8F03C", "#14171A"),
                    ("onPrimary" to s.onPrimary) isHex v("#0A0C0F", "#C8F03C"),
                    ("primaryContainer" to s.primaryContainer) isHex v("#36451A", "#E0F08C"),
                    ("secondaryContainer" to s.secondaryContainer) isHex v("#36451A", "#E0F08C"),
                    ("onPrimaryContainer" to s.onPrimaryContainer) isHex v("#F5F7F5", "#0E1113"),
                    ("tertiary" to s.tertiary) isHex v("#FFB870", "#9A4A00"),
                    ("onTertiary" to s.onTertiary) isHex v("#2B1700", "#FFFFFF"),
                    ("tertiaryContainer" to s.tertiaryContainer) isHex v("#3A2410", "#FFE3C7"),
                    ("onTertiaryContainer" to s.onTertiaryContainer) isHex v("#FFB870", "#9A4A00"),
                    ("error" to s.error) isHex v("#FF7A6E", "#B3261E"),
                    ("errorContainer" to s.errorContainer) isHex v("#46182A", "#FCE3E0"),
                    ("onErrorContainer" to s.onErrorContainer) isHex v("#FF7A6E", "#B3261E"),
                    ("inverseSurface" to s.inverseSurface) isHex v("#F5F7F5", "#14171A"),
                    ("inverseOnSurface" to s.inverseOnSurface) isHex v("#0E1113", "#F5F7F5")
                )
            )
        }
    }

    @Test
    fun `palette roles are the J values of sections 1_1 and 1_2`() {
        for ((mode, p, dark) in listOf(Triple("sombre", darkPalette, true), Triple("clair", lightPalette, false))) {
            fun v(d: String, l: String) = if (dark) d else l
            check(
                mode,
                listOf(
                    ("background" to p.background) isHex v("#0A0C0F", "#F4F5F0"),
                    // Champs hérités (ADR 009 J1) : carte, filet, sous la cible, chargement.
                    ("surface (= surfaceContainer)" to p.surface) isHex v("#181C20", "#FFFFFF"),
                    ("outline (= outlineVariant)" to p.outline) isHex v("#2A3037", "#E3E6E0"),
                    ("belowTarget (= below)" to p.belowTarget) isHex v("#FFE066", "#6B5A00"),
                    ("skeleton (= surfaceContainerHigh)" to p.skeleton) isHex v("#1E2329", "#F1F2EE"),
                    ("surfaceContainerHigh" to p.surfaceContainerHigh) isHex v("#1E2329", "#F1F2EE"),
                    ("surfaceContainerHighest" to p.surfaceContainerHighest) isHex v("#2A3037", "#E3E6E0"),
                    ("onSurface" to p.onSurface) isHex v("#F5F7F5", "#0E1113"),
                    ("onSurfaceVariant" to p.onSurfaceVariant) isHex v("#A0A8B0", "#4A5058"),
                    ("primary" to p.primary) isHex v("#C8F03C", "#14171A"),
                    ("onPrimary" to p.onPrimary) isHex v("#0A0C0F", "#C8F03C"),
                    ("primaryContainer" to p.primaryContainer) isHex v("#36451A", "#E0F08C"),
                    ("onPrimaryContainer" to p.onPrimaryContainer) isHex v("#F5F7F5", "#0E1113"),
                    ("accentText" to p.accentText) isHex v("#C8F03C", "#4A6B00"),
                    ("onContainerAccent" to p.onContainerAccent) isHex v("#C8F03C", "#3D5800"),
                    ("onContainerVariant" to p.onContainerVariant) isHex v("#CFDCA6", "#3D5800"),
                    ("tertiary (ravito)" to p.tertiary) isHex v("#FFB870", "#9A4A00"),
                    ("onTertiary" to p.onTertiary) isHex v("#2B1700", "#FFFFFF"),
                    ("tertiaryContainer" to p.tertiaryContainer) isHex v("#3A2410", "#FFE3C7"),
                    ("onTertiaryContainer" to p.onTertiaryContainer) isHex v("#FFB870", "#9A4A00"),
                    ("inTarget" to p.inTarget) isHex v("#5BE38A", "#1E6B3A"),
                    ("inTargetContainer" to p.inTargetContainer) isHex v("#173A28", "#DDF3E4"),
                    ("belowTargetContainer" to p.belowTargetContainer) isHex v("#3A3410", "#FFF4B8"),
                    ("error (above)" to p.error) isHex v("#FF7A6E", "#B3261E"),
                    ("errorContainer" to p.errorContainer) isHex v("#46182A", "#FCE3E0"),
                    ("onErrorContainer" to p.onErrorContainer) isHex v("#FF7A6E", "#B3261E"),
                    ("gaugeFillText" to p.gaugeFillText) isHex v("#0A0C0F", "#FFFFFF"),
                    ("gaugeTrack" to p.gaugeTrack) isHex v("#2A3037", "#E3E6E0"),
                    ("overflowRim" to p.overflowRim) isHex v("#8A3038", "#F2B8B5"),
                    ("done" to p.done) isHex v("#B4C0FF", "#3A4A9F"),
                    ("doneContainer" to p.doneContainer) isHex v("#28316A", "#E1E5FF"),
                    ("inverseSurface" to p.inverseSurface) isHex v("#F5F7F5", "#14171A"),
                    ("inverseOnSurface" to p.inverseOnSurface) isHex v("#0E1113", "#F5F7F5")
                )
            )
        }
    }

    @Test
    fun `live session palette is fixed and black whatever the phone mode`() {
        val p = LiveSessionPalette
        check(
            "séance",
            listOf(
                ("fond" to p.background) isHex "#000000",
                ("texte" to p.onSurface) isHex "#F5F7F5",
                ("secondaire" to p.onSurfaceVariant) isHex "#A0A8B0",
                ("piste" to p.gaugeTrack) isHex "#2A3037",
                ("prise" to p.tertiary) isHex "#FFB870",
                ("sur prise" to p.onTertiary) isHex "#2B1700",
                ("action" to p.primary) isHex "#C8F03C",
                ("sur action" to p.onPrimary) isHex "#0A0C0F",
                ("pause" to p.skeleton) isHex "#1E2329",
                ("danger" to p.error) isHex "#FF7A6E",
                ("OK" to p.inTarget) isHex "#5BE38A",
                ("retard" to p.belowTarget) isHex "#FFE066"
            )
        )
        assertEquals(1f, p.background.alpha)
    }

    @Test
    fun `lime is never a text or pictogram color on a light surface`() {
        val lime = Color(0xFFC8F03C)
        assertNotEquals(lime, lightPalette.primary)
        assertNotEquals(lime, lightScheme.primary)
        assertNotEquals(lime, lightPalette.accentText)
        assertNotEquals(lime, lightPalette.onContainerAccent)
        assertNotEquals(lime, (null as ProductAccent?).color(lightPalette))
        assertNotEquals(lime, ProductAccent.GREEN.color(lightPalette))
        // En sombre, l'accent par défaut des produits est le citron (Q4).
        assertEquals(lime, ProductAccent.GREEN.color(darkPalette))
    }

    @Test
    fun `the theme follows the requested mode`() {
        assertEquals("#0A0C0F", hex(darkScheme.background))
        assertEquals("#0A0C0F", hex(darkPalette.background))
        assertEquals("#F4F5F0", hex(lightScheme.background))
        assertEquals("#F4F5F0", hex(lightPalette.background))
    }
}
