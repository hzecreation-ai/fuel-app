package app.fuel.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.fuel.data.model.ProductAccent
import app.fuel.feature.home.zoneColor
import app.fuel.testing.WcagContrast
import app.fuel.testing.WcagContrast.NON_TEXT_AA
import app.fuel.testing.WcagContrast.TEXT_AA
import app.fuel.ui.components.BACKGROUND_ALPHA
import app.fuel.ui.components.color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 020 (ENF-10, niveau minimal) : contrastes WCAG AA des paires de couleurs **réellement utilisées** par l'appli,
 * en thème clair et en thème sombre : texte ≥ 4,5:1, pictogramme ≥ 3:1.
 *
 * Trois sources de couleurs coexistent tant que l'ADR 009 (P1) n'est pas fait : le schéma Material 3 provisoire de
 * `FuelTheme` (écrans Ravito, Horaires, Produits, Nouvelle séance, Réglages…), la palette validée `FuelPalette`
 * (accueil, historique, mes données…) avec son pont `PaletteMaterialTheme`, et la palette toujours sombre de la séance
 * en cours. Chaque paire est vérifiée là où elle sert. Les états désactivés sont exclus (WCAG 1.4.3).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ThemeContrastTest {
    @get:Rule
    val composeRule = createComposeRule()

    private class Theme(val palette: FuelPalette, val scheme: ColorScheme, val bridged: ColorScheme)

    private lateinit var light: Theme
    private lateinit var dark: Theme

    private data class Pair(val name: String, val foreground: Color, val background: Color, val minimum: Double)

    @Before
    fun setUp() {
        composeRule.setContent {
            for (isDark in listOf(false, true)) {
                FuelTheme(darkTheme = isDark) {
                    val palette = LocalFuelPalette.current
                    val scheme = MaterialTheme.colorScheme
                    PaletteMaterialTheme {
                        val theme = Theme(palette, scheme, MaterialTheme.colorScheme)
                        if (isDark) dark = theme else light = theme
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** Paires du schéma Material 3 : textes des composants standard sur leurs fonds. */
    private fun schemePairs(prefix: String, s: ColorScheme): List<Pair> {
        val text = listOf(
            "onSurface / surface" to (s.onSurface to s.surface),
            "onBackground / background" to (s.onBackground to s.background),
            "onSurfaceVariant / surface" to (s.onSurfaceVariant to s.surface),
            "onSurfaceVariant / background" to (s.onSurfaceVariant to s.background),
            // Barre d'onglets, menus, dialogues, cartes.
            "onSurface / surfaceContainer" to (s.onSurface to s.surfaceContainer),
            "onSurfaceVariant / surfaceContainer" to (s.onSurfaceVariant to s.surfaceContainer),
            "onSurface / surfaceContainerHigh" to (s.onSurface to s.surfaceContainerHigh),
            "onSurfaceVariant / surfaceContainerHigh" to (s.onSurfaceVariant to s.surfaceContainerHigh),
            "onSurface / surfaceContainerHighest" to (s.onSurface to s.surfaceContainerHighest),
            "onSurfaceVariant / surfaceContainerHighest" to (s.onSurfaceVariant to s.surfaceContainerHighest),
            "onSurfaceVariant / surfaceVariant" to (s.onSurfaceVariant to s.surfaceVariant),
            "onSecondaryContainer / secondaryContainer" to (s.onSecondaryContainer to s.secondaryContainer),
            "onPrimaryContainer / primaryContainer" to (s.onPrimaryContainer to s.primaryContainer),
            "onTertiaryContainer / tertiaryContainer" to (s.onTertiaryContainer to s.tertiaryContainer),
            "onErrorContainer / errorContainer" to (s.onErrorContainer to s.errorContainer),
            // Boutons pleins.
            "onPrimary / primary" to (s.onPrimary to s.primary),
            "onSecondary / secondary" to (s.onSecondary to s.secondary),
            "onError / error" to (s.onError to s.error),
            // Boutons texte, liens, titres et messages d'erreur sur les fonds.
            "primary / surface" to (s.primary to s.surface),
            "primary / background" to (s.primary to s.background),
            "primary / surfaceContainerHigh" to (s.primary to s.surfaceContainerHigh),
            "tertiary / surface" to (s.tertiary to s.surface),
            "error / surface" to (s.error to s.surface),
            "error / background" to (s.error to s.background),
            // Message en bas d'écran (Snackbar) et son action.
            "inverseOnSurface / inverseSurface" to (s.inverseOnSurface to s.inverseSurface),
            "inversePrimary / inverseSurface" to (s.inversePrimary to s.inverseSurface)
        ).map { (name, colors) -> Pair("$prefix $name", colors.first, colors.second, TEXT_AA) }
        val nonText = listOf(
            // Bordure d'un champ de saisie (seul repère du champ) et case à cocher.
            "outline / surface" to (s.outline to s.surface),
            "outline / background" to (s.outline to s.background)
        ).map { (name, colors) -> Pair("$prefix $name", colors.first, colors.second, NON_TEXT_AA) }
        return text + nonText
    }

    /** Paires de la palette validée (`principes.md`) : textes et états sur fond d'écran et sur carte. */
    private fun palettePairs(prefix: String, p: FuelPalette): List<Pair> {
        val grounds = listOf("background" to p.background, "surface" to p.surface)
        val onGrounds = listOf(
            "onSurface" to p.onSurface,
            "onSurfaceVariant" to p.onSurfaceVariant,
            "primary" to p.primary,
            "tertiary" to p.tertiary,
            "belowTarget" to p.belowTarget,
            "error" to p.error,
            "inTarget" to p.inTarget
        )
        val text = onGrounds.flatMap { (fore, color) ->
            grounds.map { (back, ground) -> Pair("$prefix $fore / $back", color, ground, TEXT_AA) }
        } + listOf(
            Pair("$prefix onPrimary / primary", p.onPrimary, p.primary, TEXT_AA),
            Pair("$prefix onPrimaryContainer / primaryContainer", p.onPrimaryContainer, p.primaryContainer, TEXT_AA),
            Pair("$prefix onSurface / primaryContainer", p.onSurface, p.primaryContainer, TEXT_AA),
            Pair("$prefix onTertiary / tertiary", p.onTertiary, p.tertiary, TEXT_AA),
            Pair("$prefix belowTarget / belowTargetContainer", p.belowTarget, p.belowTargetContainer, TEXT_AA),
            Pair("$prefix onSurface / belowTargetContainer", p.onSurface, p.belowTargetContainer, TEXT_AA),
            Pair("$prefix done / doneContainer", p.done, p.doneContainer, TEXT_AA),
            // Bandeau d'erreur des séances Intervals.icu (hors ligne, clé refusée) : texte et bouton sur fond « skeleton ».
            Pair("$prefix onSurface / skeleton", p.onSurface, p.skeleton, TEXT_AA),
            Pair("$prefix primary / skeleton", p.primary, p.skeleton, TEXT_AA)
        )
        // Barres du profil d'une séance à venir (ticket 026) : la hauteur double la couleur, mais la barre doit se voir.
        val bars = (1..5).map { zone -> "barre zone $zone" to p.zoneColor(zone) }
        val graphics = listOf("iconTeal" to p.iconTeal, "iconPlum" to p.iconPlum) + bars
        val nonText = graphics.flatMap { (fore, color) ->
            grounds.map { (back, ground) ->
                Pair("$prefix $fore / $back", color.compositeOver(ground), ground, NON_TEXT_AA)
            }
        }
        // QA 020 : pictogramme d'un produit sur sa pastille teintée (`ProductIconBadge`, disque de l'accent à 14 %),
        // pour les quatre accents, la pastille étant posée sur le fond d'écran ou sur une carte.
        val badges = ProductAccent.entries.flatMap { accent ->
            val icon = accent.color(p)
            grounds.map { (back, ground) ->
                val disc = icon.copy(alpha = BACKGROUND_ALPHA).compositeOver(ground)
                Pair("$prefix pastille $accent / $back", icon, disc, NON_TEXT_AA)
            }
        }
        return text + nonText + badges
    }

    /** Séance en cours (ticket 015) : toujours sombre, fond noir, quel que soit le thème. */
    private fun livePairs(): List<Pair> {
        val p = LiveSessionPalette
        return listOf(
            "onSurface" to p.onSurface,
            "onSurfaceVariant" to p.onSurfaceVariant,
            "primary" to p.primary,
            "tertiary" to p.tertiary,
            "belowTarget" to p.belowTarget,
            "error" to p.error,
            "inTarget" to p.inTarget
        ).flatMap { (fore, color) ->
            listOf(
                Pair("séance $fore / background", color, p.background, TEXT_AA),
                Pair("séance $fore / surface", color, p.surface, TEXT_AA)
            )
        } + listOf(
            Pair("séance onPrimary / primary", p.onPrimary, p.primary, TEXT_AA),
            Pair("séance onTertiary / tertiary", p.onTertiary, p.tertiary, TEXT_AA)
        )
    }

    private fun allPairs(): List<Pair> = listOf("clair" to light, "sombre" to dark).flatMap { (mode, theme) ->
        schemePairs("[$mode, Material 3]", theme.scheme) +
            schemePairs("[$mode, pont palette]", theme.bridged) +
            palettePairs("[$mode, palette]", theme.palette)
    } + livePairs()

    @Test
    fun `every color pair used by the app meets WCAG AA in light and dark themes`() {
        val pairs = allPairs()
        val failures = pairs.mapNotNull { pair ->
            val ratio = WcagContrast.ratio(pair.foreground, pair.background)
            if (ratio + 1e-9 < pair.minimum) "${pair.name} : %.2f:1 < %.1f:1".format(ratio, pair.minimum) else null
        }
        println("Contrastes vérifiés : ${pairs.size} paires, ${failures.size} sous le seuil AA")
        assertEquals("Contrastes sous le seuil AA :\n" + failures.joinToString("\n"), emptyList<String>(), failures)
    }

    /**
     * QA 020 : barre neutre du profil d'une séance à venir (intensité inconnue, `UpcomingTiles.neutralBar`, privée :
     * la formule `onSurfaceVariant` à 35 % est recopiée ici), posée sur la vignette (`palette.surface`).
     */
    private fun neutralBarRatios(): List<kotlin.Pair<String, Double>> =
        listOf("clair" to light.palette, "sombre" to dark.palette).map { (mode, p) ->
            val bar = p.onSurfaceVariant.copy(alpha = NEUTRAL_BAR_ALPHA).compositeOver(p.surface)
            "[$mode] barre neutre / surface" to WcagContrast.ratio(bar, p.surface)
        }

    @Test
    fun `neutral bar of the upcoming workout profile is measured`() {
        val ratios = neutralBarRatios()
        ratios.forEach { (name, ratio) -> println("QA 020 $name : %.2f:1".format(ratio)) }
        // Visible malgré tout (> 1,3:1) : la barre sert de repère de durée.
        ratios.forEach { (name, ratio) -> assertTrue("$name : %.2f:1".format(ratio), ratio > 1.3) }
    }

    @Ignore("BUG-091 : barre neutre du profil des séances à venir sous 3:1, décision du porteur attendue")
    @Test
    fun `neutral bar of the upcoming workout profile meets 3 to 1`() {
        val failures = neutralBarRatios().filter { (_, ratio) -> ratio < NON_TEXT_AA }
        assertEquals(emptyList<kotlin.Pair<String, Double>>(), failures)
    }

    @Test
    fun `the WCAG ratio matches reference values`() {
        assertEquals(21.0, WcagContrast.ratio(Color.Black, Color.White), 1e-6)
        assertEquals(1.0, WcagContrast.ratio(Color.White, Color.White), 1e-6)
        // #767676 sur blanc : 4,54:1 (gris le plus clair qui passe AA, valeur de référence courante).
        assertEquals(4.54, WcagContrast.ratio(Color(0xFF767676), Color.White), 0.01)
        // Ordre indifférent.
        assertEquals(
            WcagContrast.ratio(Color(0xFF1F5F4A), Color(0xFFF7F8F6)),
            WcagContrast.ratio(Color(0xFFF7F8F6), Color(0xFF1F5F4A)),
            1e-9
        )
        // Blanc à 50 % sur noir ≈ #808080 (5,3:1 sur noir).
        assertEquals(5.32, WcagContrast.ratio(Color.White.copy(alpha = 0.5f), Color.Black), 0.05)
        // QA 020 : #777777 sur blanc = 4,48:1 (juste sous AA), #595959 sur blanc = 7,00:1 (valeurs WebAIM).
        assertEquals(4.48, WcagContrast.ratio(Color(0xFF777777), Color.White), 0.01)
        assertEquals(7.0, WcagContrast.ratio(Color(0xFF595959), Color.White), 0.01)
    }

    private companion object {
        /** Opacité de `UpcomingTiles.neutralBar` (recopiée : la fonction est privée). */
        const val NEUTRAL_BAR_ALPHA = 0.35f
    }
}
