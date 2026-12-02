package app.fuel.ui.components

import androidx.compose.ui.graphics.Color
import app.fuel.testing.WcagContrast
import app.fuel.testing.WcagContrast.NON_TEXT_AA
import app.fuel.testing.WcagContrast.TEXT_AA
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.LightPalette
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 059, CA4 : les paires de couleurs utilisées par les badges et les jauges sont AA en clair et en sombre.
 * Le chiffre d'une jauge est lisible sur la partie pleine ([GaugeColors.onFill] sur [GaugeColors.fill]) comme sur la
 * partie vide ([GaugeColors.onTrack] sur [GaugeColors.track]), dans chaque état. Les formes elles-mêmes (conteneur sur
 * carte, piste, liseré) sont décoratives (§1.1, §1.2) : l'information est dans le chiffre et le mot.
 */
class NutrientKitContrastTest {
    private val palettes = mapOf("clair" to LightPalette, "sombre" to DarkPalette)

    private data class Pair(val name: String, val foreground: Color, val background: Color, val minimum: Double)

    private fun gaugePairs(mode: String, palette: FuelPalette): List<Pair> = GaugeState.entries.flatMap { state ->
        val c = gaugeColors(palette, state)
        buildList {
            add(Pair("$mode $state chiffre sur la partie vide", c.onTrack, c.track, TEXT_AA))
            if (state != GaugeState.Empty) {
                add(Pair("$mode $state chiffre sur la partie pleine", c.onFill, c.fill, TEXT_AA))
                // Pastille d'état : icône sur la couleur de l'état.
                add(Pair("$mode $state icône d'état", palette.gaugeFillText, c.fill, NON_TEXT_AA))
                // Phrase d'état, sous la jauge, sur la carte et sur le fond.
                add(Pair("$mode $state phrase sur carte", c.fill, palette.surfaceContainer, TEXT_AA))
                add(Pair("$mode $state phrase sur fond", c.fill, palette.background, TEXT_AA))
            }
        }
    } + listOf(
        Pair("$mode Empty phrase sur carte", palette.onSurfaceVariant, palette.surfaceContainer, TEXT_AA),
        Pair("$mode Empty phrase sur fond", palette.onSurfaceVariant, palette.background, TEXT_AA)
    )

    private fun badgePairs(mode: String, palette: FuelPalette): List<Pair> {
        val variants = NutrientBadgeVariant.entries.filter { it != NutrientBadgeVariant.State }.map { it to null } +
            GaugeState.entries.map { NutrientBadgeVariant.State to it }
        return variants.flatMap { (variant, state) ->
            val c = badgeColors(palette, variant, state)
            val name = "$mode $variant${state?.let { " $it" } ?: ""}"
            listOf(
                Pair("$name chiffre", c.figure, c.container, TEXT_AA),
                Pair("$name unité", c.unit, c.container, TEXT_AA),
                Pair("$name pictogramme", c.icon, c.container, NON_TEXT_AA)
            )
        }
    }

    @Test
    fun `gauge figures stay readable on full and empty parts in every state`() {
        val failures = palettes.flatMap { (mode, palette) -> gaugePairs(mode, palette) }.mapNotNull { failure(it) }
        assertTrue("contrastes insuffisants :\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun `badge contents are AA on their shape in every variant`() {
        val failures = palettes.flatMap { (mode, palette) -> badgePairs(mode, palette) }.mapNotNull { failure(it) }
        assertTrue("contrastes insuffisants :\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    private fun failure(pair: Pair): String? {
        val ratio = WcagContrast.ratio(pair.foreground, pair.background)
        return if (ratio + 1e-9 < pair.minimum) "${pair.name} : %.2f < ${pair.minimum}".format(ratio) else null
    }
}
