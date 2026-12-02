package app.fuel.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * BUG-119 : compteur à texte large (« 2 250 mL ») à 200 % dans une place étroite. Les deux boutons gardent 48 × 48 dp
 * (le « + » était écrasé à 16 dp) ; le compteur passe à la ligne ou rétrécit, sans déborder ni être tronqué.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi", fontScale = 2.0f)
class QuantityStepperNarrowTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun show(width: Int, count: String) {
        composeRule.setContent {
            FuelTheme {
                Surface {
                    Box(Modifier.width(width.dp)) {
                        QuantityStepper(
                            countText = count,
                            canDecrement = true,
                            onDecrement = {},
                            onIncrement = {},
                            decrementDescription = "Retirer",
                            incrementDescription = "Ajouter"
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun counterDefects(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        return composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "?"
            buildList {
                val widest =
                    (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                if (widest > layout.size.width + 1f) add("« $label » déborde en largeur")
                if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » déborde en hauteur")
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » tronqué")
            }
        }
    }

    private fun assertButtonsAndCounter() {
        listOf("Retirer", "Ajouter").forEach {
            composeRule.onNodeWithContentDescription(it)
                .assertWidthIsAtLeast(FuelDimens.minTouchTarget)
                .assertHeightIsAtLeast(FuelDimens.minTouchTarget)
        }
        val defects = counterDefects()
        assertTrue(defects.joinToString("\n"), defects.isEmpty())
    }

    @Test
    fun `a wide volume keeps both buttons at 48 dp at 200 percent`() {
        // Largeur laissée au compteur sous le nom d'un produit, sur 360 dp à 200 % (mesure du BUG-119).
        show(width = 200, count = "2 250 mL")
        assertButtonsAndCounter()
    }

    @Test
    fun `a very narrow place still keeps both buttons at 48 dp`() {
        show(width = 150, count = "12 250 mL")
        assertButtonsAndCounter()
    }
}
