package app.fuel.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.fuel.data.model.ProductAccent
import app.fuel.feature.home.NEUTRAL_BAR_ALPHA
import app.fuel.feature.home.zoneColor
import app.fuel.feature.live.PAUSED_CHRONO_ALPHA
import app.fuel.testing.WcagContrast
import app.fuel.testing.WcagContrast.NON_TEXT_AA
import app.fuel.testing.WcagContrast.TEXT_AA
import app.fuel.ui.components.BACKGROUND_ALPHA
import app.fuel.ui.components.color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tickets 020 et 056 (ENF-10, niveau minimal) : contrastes WCAG AA du thème J, en clair et en sombre : texte
 * ≥ 4,5:1, pictogramme ≥ 3:1. Une seule source de couleurs (ADR 009 J1) : le schéma Material 3 construit par
 * `FuelTheme` depuis `FuelPalette`, la palette elle-même (rôles maison) et la palette fixe de la séance en cours.
 * Les paires déclarées décoratives par les spécifications (`024-j-specs.md` §1.1, §1.2) sont mesurées à part, sans
 * seuil. Les états désactivés sont exclus (WCAG 1.4.3).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ThemeContrastTest {
    @get:Rule
    val composeRule = createComposeRule()

    private class Theme(val palette: FuelPalette, val scheme: ColorScheme)

    private lateinit var light: Theme
    private lateinit var dark: Theme

    private data class Pair(val name: String, val foreground: Color, val background: Color, val minimum: Double)

    @Before
    fun setUp() {
        composeRule.setContent {
            for (isDark in listOf(false, true)) {
                FuelTheme(darkTheme = isDark) {
                    val theme = Theme(LocalFuelPalette.current, MaterialTheme.colorScheme)
                    if (isDark) dark = theme else light = theme
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun text(prefix: String, vararg pairs: kotlin.Pair<String, kotlin.Pair<Color, Color>>) =
        pairs.map { (name, colors) -> Pair("$prefix $name", colors.first, colors.second, TEXT_AA) }

    /** Paires du schéma Material 3 : textes des composants standard sur leurs fonds. */
    private fun schemePairs(prefix: String, s: ColorScheme): List<Pair> {
        val text = text(
            prefix,
            "onSurface / surface" to (s.onSurface to s.surface),
            "onBackground / background" to (s.onBackground to s.background),
            "onSurfaceVariant / surface" to (s.onSurfaceVariant to s.surface),
            "onSurfaceVariant / background" to (s.onSurfaceVariant to s.background),
            // Barre d'onglets, menus, dialogues, cartes, champs.
            "onSurface / surfaceContainerLowest" to (s.onSurface to s.surfaceContainerLowest),
            "onSurface / surfaceContainerLow" to (s.onSurface to s.surfaceContainerLow),
            "onSurface / surfaceContainer" to (s.onSurface to s.surfaceContainer),
            "onSurfaceVariant / surfaceContainer" to (s.onSurfaceVariant to s.surfaceContainer),
            "onSurface / surfaceContainerHigh" to (s.onSurface to s.surfaceContainerHigh),
            "onSurfaceVariant / surfaceContainerHigh" to (s.onSurfaceVariant to s.surfaceContainerHigh),
            "onSurface / surfaceContainerHighest" to (s.onSurface to s.surfaceContainerHighest),
            "onSurfaceVariant / surfaceContainerHighest" to (s.onSurfaceVariant to s.surfaceContainerHighest),
            "onSurfaceVariant / surfaceVariant" to (s.onSurfaceVariant to s.surfaceVariant),
            "onSurface / surfaceBright" to (s.onSurface to s.surfaceBright),
            "onSurface / surfaceDim" to (s.onSurface to s.surfaceDim),
            "onSecondaryContainer / secondaryContainer" to (s.onSecondaryContainer to s.secondaryContainer),
            "onPrimaryContainer / primaryContainer" to (s.onPrimaryContainer to s.primaryContainer),
            "onTertiaryContainer / tertiaryContainer" to (s.onTertiaryContainer to s.tertiaryContainer),
            "onErrorContainer / errorContainer" to (s.onErrorContainer to s.errorContainer),
            "onPrimaryFixed / primaryFixed" to (s.onPrimaryFixed to s.primaryFixed),
            "onPrimaryFixedVariant / primaryFixed" to (s.onPrimaryFixedVariant to s.primaryFixed),
            "onTertiaryFixed / tertiaryFixed" to (s.onTertiaryFixed to s.tertiaryFixed),
            // Boutons pleins.
            "onPrimary / primary" to (s.onPrimary to s.primary),
            "onSecondary / secondary" to (s.onSecondary to s.secondary),
            "onTertiary / tertiary" to (s.onTertiary to s.tertiary),
            "onError / error" to (s.onError to s.error),
            // Boutons texte, liens, titres et messages d'erreur sur les fonds.
            "primary / surface" to (s.primary to s.surface),
            "primary / surfaceContainer" to (s.primary to s.surfaceContainer),
            "primary / surfaceContainerHigh" to (s.primary to s.surfaceContainerHigh),
            "tertiary / surface" to (s.tertiary to s.surface),
            "tertiary / surfaceContainer" to (s.tertiary to s.surfaceContainer),
            "error / surface" to (s.error to s.surface),
            "error / surfaceContainer" to (s.error to s.surfaceContainer),
            // Message en bas d'écran (Snackbar) et son action.
            "inverseOnSurface / inverseSurface" to (s.inverseOnSurface to s.inverseSurface),
            "inversePrimary / inverseSurface" to (s.inversePrimary to s.inverseSurface)
        )
        val nonText = listOf(
            // Contour de bouton, bordure d'un champ de saisie (seul repère du champ), case à cocher.
            "outline / surface" to (s.outline to s.surface),
            "outline / surfaceContainer" to (s.outline to s.surfaceContainer),
            "outline / surfaceContainerHigh" to (s.outline to s.surfaceContainerHigh)
        ).map { (name, colors) -> Pair("$prefix $name", colors.first, colors.second, NON_TEXT_AA) }
        return text + nonText
    }

    /** Paires de la palette (rôles maison du §1.2 et champs hérités lus par les écrans). */
    private fun palettePairs(prefix: String, p: FuelPalette): List<Pair> {
        val grounds = listOf("background" to p.background, "surface" to p.surfaceContainer)
        val onGrounds = listOf(
            "onSurface" to p.onSurface,
            "onSurfaceVariant" to p.onSurfaceVariant,
            "primary" to p.primary,
            "accentText" to p.accentText,
            "tertiary" to p.tertiary,
            "below" to p.below,
            "error" to p.error,
            "inTarget" to p.inTarget,
            "done" to p.done
        )
        val onGroundsText = onGrounds.flatMap { (fore, color) ->
            grounds.map { (back, ground) -> Pair("$prefix $fore / $back", color, ground, TEXT_AA) }
        }
        val onContainers = text(
            prefix,
            "onPrimary / primary" to (p.onPrimary to p.primary),
            "onPrimaryContainer / primaryContainer" to (p.onPrimaryContainer to p.primaryContainer),
            "onSurface / primaryContainer" to (p.onSurface to p.primaryContainer),
            "onContainerAccent / primaryContainer" to (p.onContainerAccent to p.primaryContainer),
            "onContainerVariant / primaryContainer" to (p.onContainerVariant to p.primaryContainer),
            "onTertiary / tertiary" to (p.onTertiary to p.tertiary),
            "onTertiaryContainer / tertiaryContainer" to (p.onTertiaryContainer to p.tertiaryContainer),
            "below / belowContainer" to (p.below to p.belowContainer),
            "onSurface / belowContainer" to (p.onSurface to p.belowContainer),
            "inTarget / inTargetContainer" to (p.inTarget to p.inTargetContainer),
            "onSurface / inTargetContainer" to (p.onSurface to p.inTargetContainer),
            "onErrorContainer / errorContainer" to (p.onErrorContainer to p.errorContainer),
            "onError / error" to (p.onError to p.error),
            "done / doneContainer" to (p.done to p.doneContainer),
            // Ticket 082 : « à planifier » (pastille, bouton « Planifier », disque du calendrier et son icône), numéro
            // d'aujourd'hui en citron sur un jour tonal de la bande, icône sur les disques d'état du calendrier.
            "onToPlanContainer / toPlanContainer" to (p.onToPlanContainer to p.toPlanContainer),
            "onToPlan / toPlan" to (p.onToPlan to p.toPlan),
            "accentText / primaryContainer" to (p.accentText to p.primaryContainer),
            "gaugeFillText / done" to (p.gaugeFillText to p.done),
            "onSurface / surfaceContainerHigh" to (p.onSurface to p.surfaceContainerHigh),
            "onSurfaceVariant / surfaceContainerHigh" to (p.onSurfaceVariant to p.surfaceContainerHigh),
            "onSurfaceVariant / surfaceContainerHighest" to (p.onSurfaceVariant to p.surfaceContainerHighest),
            // Bandeau d'erreur des séances Intervals.icu (hors ligne, clé refusée) : texte et bouton sur fond `surfaceContainerHigh`.
            "onSurface / surfaceContainerHigh" to (p.onSurface to p.surfaceContainerHigh),
            "primary / surfaceContainerHigh" to (p.primary to p.surfaceContainerHigh),
            "inverseOnSurface / inverseSurface" to (p.inverseOnSurface to p.inverseSurface),
            "inversePrimary / inverseSurface" to (p.inversePrimary to p.inverseSurface)
        )
        // Chiffre posé sur une forme remplie (§1.2 `gaugeFillText`) : formes d'action et d'état.
        val fills = listOf(
            "primary" to p.primary,
            "inTarget" to p.inTarget,
            "below" to p.below,
            "error" to p.error,
            "tertiary" to p.tertiary
        ).map { (fill, color) -> Pair("$prefix gaugeFillText / $fill", p.gaugeFillText, color, TEXT_AA) }
        // Barres du profil d'une séance à venir (ticket 026) : la hauteur double la couleur, mais la barre doit se voir.
        val bars = (1..5).map { zone -> "barre zone $zone" to p.zoneColor(zone) }
        val graphics = listOf("iconTeal" to p.iconTeal, "iconPlum" to p.iconPlum) + listOf(
            // Ticket 082 : disques d'état du calendrier (séance prête, à composer, terminée, à planifier).
            "disque inTarget" to p.inTarget,
            "disque tertiary" to p.tertiary,
            "disque done" to p.done,
            "disque toPlan" to p.toPlan
        ) + bars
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
        return onGroundsText + onContainers + fills + nonText + badges
    }

    /** Séance en cours (§1.2, dernière ligne) : palette fixe, fond noir, quel que soit le mode du téléphone. */
    private fun livePairs(): List<Pair> {
        val p = LiveSessionPalette
        val onGrounds = listOf(
            "onSurface" to p.onSurface,
            "onSurfaceVariant" to p.onSurfaceVariant,
            "primary" to p.primary,
            "tertiary" to p.tertiary,
            "below" to p.below,
            "error" to p.error,
            "inTarget" to p.inTarget
        ).flatMap { (fore, color) ->
            listOf(
                Pair("séance $fore / background", color, p.background, TEXT_AA),
                Pair("séance $fore / surface", color, p.surfaceContainer, TEXT_AA)
            )
        }
        return onGrounds + text(
            "séance",
            "onPrimary / primary" to (p.onPrimary to p.primary),
            "onTertiary / tertiary" to (p.onTertiary to p.tertiary),
            // Bouton « Pause » et piste (`surfaceContainerHigh`).
            "onSurface / surfaceContainerHigh" to (p.onSurface to p.surfaceContainerHigh),
            "onSurfaceVariant / surfaceContainerHigh" to (p.onSurfaceVariant to p.surfaceContainerHigh),
            "error / surfaceContainerHigh" to (p.error to p.surfaceContainerHigh),
            // Ticket 067 : pastille « En pause » jaune, « +N en attente », bandeau des rappels dégradés.
            "onPrimary / below" to (p.onPrimary to p.below),
            "tertiary / onTertiary" to (p.tertiary to p.onTertiary),
            "onErrorContainer / errorContainer" to (p.onErrorContainer to p.errorContainer),
            "error / errorContainer" to (p.error to p.errorContainer),
            // Chrono en pause : texte clair à 60 % d'opacité sur le noir.
            "onSurface 60 % / background" to
                (p.onSurface.copy(alpha = PAUSED_CHRONO_ALPHA).compositeOver(p.background) to p.background)
        )
    }

    private fun allPairs(): List<Pair> = listOf("clair" to light, "sombre" to dark).flatMap { (mode, theme) ->
        schemePairs("[$mode, Material 3]", theme.scheme) + palettePairs("[$mode, palette]", theme.palette)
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
     * Paires décoratives selon les spécifications (filets, piste d'une forme, liseré de débordement, conteneur tonal
     * sur carte) : jamais seul porteur d'information, donc sans seuil. Elles sont mesurées et affichées pour mémoire.
     */
    @Test
    fun `decorative pairs are listed without threshold`() {
        val decorative = listOf("clair" to light, "sombre" to dark).flatMap { (mode, t) ->
            val p = t.palette
            listOf(
                "[$mode] filet outline / background" to (p.outlineVariant to p.background),
                "[$mode] filet outline / surface" to (p.outlineVariant to p.surfaceContainer),
                "[$mode] outlineVariant / surface (Material 3)" to (t.scheme.outlineVariant to t.scheme.surface),
                "[$mode] gaugeTrack / surface" to (p.gaugeTrack to p.surfaceContainer),
                "[$mode] overflowRim / surface" to (p.overflowRim to p.surfaceContainer),
                "[$mode] primaryContainer / surface" to (p.primaryContainer to p.surfaceContainer)
            )
        } + listOf("[séance] piste gaugeTrack / background" to (LiveSessionPalette.gaugeTrack to Color(0xFF000000)))
        decorative.forEach { (name, colors) ->
            val ratio = WcagContrast.ratio(colors.first, colors.second)
            println("Décoratif $name : %.2f:1".format(ratio))
            assertTrue(name, ratio >= 1.0)
        }
    }

    /**
     * QA 020 : barre neutre du profil d'une séance à venir (intensité inconnue, `UpcomingTiles.neutralBar`, privée :
     * la formule `onSurfaceVariant` à 75 % est recopiée ici), posée sur la vignette (`palette.surfaceContainer`).
     */
    private fun neutralBarRatios(): List<kotlin.Pair<String, Double>> =
        listOf("clair" to light.palette, "sombre" to dark.palette).map { (mode, p) ->
            val bar = p.onSurfaceVariant.copy(alpha = NEUTRAL_BAR_ALPHA).compositeOver(p.surfaceContainer)
            "[$mode] barre neutre / surface" to WcagContrast.ratio(bar, p.surfaceContainer)
        }

    @Test
    fun `neutral bar of the upcoming workout profile meets 3 to 1`() {
        val ratios = neutralBarRatios()
        ratios.forEach { (name, ratio) -> println("QA 020 $name : %.2f:1".format(ratio)) }
        val failures = ratios.filter { (_, ratio) -> ratio < NON_TEXT_AA }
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
        // Spécifications J (§1.1) : texte sur fond sombre 18,2:1, citron sur fond sombre 14,9:1.
        assertEquals(18.2, WcagContrast.ratio(Color(0xFFF5F7F5), Color(0xFF0A0C0F)), 0.1)
        assertEquals(14.9, WcagContrast.ratio(Color(0xFFC8F03C), Color(0xFF0A0C0F)), 0.1)
    }
}
