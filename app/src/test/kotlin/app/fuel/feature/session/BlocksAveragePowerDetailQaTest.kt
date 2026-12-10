package app.fuel.feature.session

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.blocksAveragePowerWatts
import app.fuel.engine.Sport
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 096 : ligne « Puissance moyenne déduite des blocs de ta séance » du détail du calcul, rendu natif
 * (vraie police) sur 360 dp, police à 100 % et 200 %, clair et sombre : aucun mot coupé, aucun texte rogné.
 * Les couleurs sont celles des autres lignes du détail (même `SegmentedItem`, même style de chiffre).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class BlocksAveragePowerDetailQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    /** Cas de référence du porteur : 60 min, FTP 210 W, IF 0,76, blocs à 145,6 W (524 160 J). */
    private fun reference(): SessionCalculation {
        val outcome = SessionCalculator().calculate(
            SessionRequest(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.IF,
                durationMinutes = 60.0,
                ftpWatts = 210.0,
                intensityFactor = 0.76,
                bodyMassKg = 70.0,
                plannedWorkJoules = 145.6 * 3600.0,
                blocksAveragePowerWatts = 145.6
            )
        )
        return (outcome as SessionOutcome.Success).calculation
    }

    private fun show(fontScale: Float, dark: Boolean, content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme(darkTheme = dark) { Surface { content() } }
            }
        }
        composeRule.waitForIdle()
    }

    /** Même méthode que `ResultScreenQaTest` : largeur, hauteur, ellipse, mot coupé, sortie d'écran. */
    private fun textDefects(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        val rootWidth = composeRule.onRoot().fetchSemanticsNode().boundsInRoot.width
        return composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val text = layout.layoutInput.text.text
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: text
            buildList {
                val widest =
                    (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                if (widest > layout.size.width + 1f) add("« $label » : déborde en largeur")
                if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » : déborde en hauteur")
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » : tronqué (…)")
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end in 1 until text.length && text[end - 1].isLetter() && text[end].isLetter()) {
                        add("« $label » : coupé « ${text.substring(0, end)}|${text.substring(end)} »")
                    }
                }
                if (node.boundsInRoot.right > rootWidth + 1f) add("« $label » : sort de l'écran")
            }
        }
    }

    private fun check(fontScale: Float, dark: Boolean) {
        show(fontScale, dark) { DetailContent(reference(), onBack = {}) }
        val label = text(R.string.detail_blocks_average_power)
        assertEquals("Puissance moyenne déduite des blocs de ta séance", label)
        composeRule.onNodeWithText(label, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(text(R.string.engine_unit_watts, "146"), useUnmergedTree = true).assertExists()
        val defects = textDefects()
        assertTrue("police ${fontScale * 100} %, sombre=$dark :\n" + defects.joinToString("\n"), defects.isEmpty())
    }

    @Test
    fun `blocks row at 200 percent on 360 dp, light, keeps every text whole`() = check(2f, dark = false)

    @Test
    fun `blocks row at 200 percent on 360 dp, dark, keeps every text whole`() = check(2f, dark = true)

    @Test
    fun `blocks row at 100 percent, light`() = check(1f, dark = false)
}
