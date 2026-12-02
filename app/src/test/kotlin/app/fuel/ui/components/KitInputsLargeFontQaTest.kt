package app.fuel.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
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
 * QA du ticket 060 (§52 de `docs/tests.md`) : cas limites à 200 % de police sur 360 dp, au-delà du catalogue —
 * option dont le libellé seul dépasse la largeur, compteur à trois chiffres avec une longue erreur de borne, champ
 * au libellé et à l'unité longs en erreur. Aucun texte tronqué, débordant ni coupé au milieu d'un mot ; cibles ≥ 48 dp.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
class KitInputsLargeFontQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent {
            FuelTheme {
                Surface {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(FuelDimens.screenMargin)
                    ) { content() }
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** Même règle que `KitInputsLargeFontTest` : débordement, ellipse, mot coupé entre deux lettres. */
    private fun textDefects(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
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
            }
        }
    }

    @Test
    fun `an option wider than the screen wraps between words and stays inside the screen`() {
        val long = "Sortie longue en endurance fondamentale"
        show {
            ChoiceGroup(
                listOf(ChoiceOption("a", "Vélo"), ChoiceOption("b", long)),
                selected = "b",
                onSelect = {}
            )
        }
        val defects = textDefects()
        assertTrue(defects.joinToString("\n"), defects.isEmpty())
        val bounds = composeRule.onNodeWithText(long).getUnclippedBoundsInRoot()
        assertTrue("l'option reste dans l'écran : $bounds", bounds.right <= 360.dp)
        composeRule.onNodeWithText(long).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `a three digit count and a long bound error stay whole, buttons stay 48 dp`() {
        show {
            QuantityStepper(
                count = 999,
                onDecrement = {},
                onIncrement = {},
                decrementDescription = "Retirer Gel 25 g",
                incrementDescription = "Ajouter Gel 25 g",
                incrementEnabled = false,
                error = "Tu as atteint la quantité maximale prévue pour cette séance"
            )
        }
        val defects = textDefects()
        assertTrue(defects.joinToString("\n"), defects.isEmpty())
        listOf("Retirer Gel 25 g", "Ajouter Gel 25 g").forEach {
            composeRule.onNodeWithContentDescription(it).assertWidthIsEqualTo(48.dp).assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun `a field with a long label, a long unit and an error stays whole`() {
        show {
            FuelNumberField(
                value = "1250",
                onValueChange = {},
                label = "Quantité de boisson d'effort par heure",
                unit = "mL/h",
                error = "Au-delà de 1 000 mL par heure, vérifie ta saisie"
            )
        }
        val defects = textDefects()
        assertTrue(defects.joinToString("\n"), defects.isEmpty())
        composeRule.onNodeWithText("Quantité de boisson d'effort par heure").assertHeightIsAtLeast(56.dp)
    }
}
