package app.fuel.ui.components

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import app.fuel.R
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ticket 059 : badges et jauges en Compose. CA2 : le mot du nutriment est toujours écrit, un état est toujours
 * couleur + icône (décrite) + mot. CA5 : à 200 % de police, présentation en ligne et aucune valeur tronquée
 * (graphisme natif : mesures de la vraie police, écran de 360 dp).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1600dp-xxhdpi")
class NutrientKitComposeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private fun show(fontScale: Float = 1f, dark: Boolean = false, content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme(darkTheme = dark) { Surface { content() } }
            }
        }
        composeRule.waitForIdle()
    }

    @Composable
    private fun ThreeGauges() {
        Row(horizontalArrangement = Arrangement.SpaceEvenly) {
            ShapeGauge(
                Nutrient.CARBS,
                180.0,
                188.0,
                GaugeState.InTarget,
                "180",
                "188",
                "g",
                "Dans la cible"
            )
            ShapeGauge(
                Nutrient.WATER,
                1_000.0,
                1_500.0,
                GaugeState.Below,
                "1 000",
                "1 500",
                "mL",
                "Manque 500 mL"
            )
            ShapeGauge(
                Nutrient.SODIUM,
                1_400.0,
                1_250.0,
                GaugeState.Above,
                "1 400",
                "1 250",
                "mg",
                "150 mg de trop"
            )
        }
    }

    @Composable
    private fun Badges() {
        Column {
            NutrientBadge(Nutrient.CARBS, size = NutrientBadgeSize.Large, value = "75", unit = "g/h")
            NutrientBadge(Nutrient.WATER, size = NutrientBadgeSize.Small)
            NutrientBadge(
                Nutrient.SODIUM,
                variant = NutrientBadgeVariant.State,
                state = GaugeState.Above,
                size = NutrientBadgeSize.XLarge,
                value = "1 400",
                unit = "mg"
            )
        }
    }

    @Test
    fun `gauges show nutrient word, figures, state icon and caller sentence`() {
        show { ThreeGauges() }
        listOf(R.string.nutrient_name_carbs, R.string.nutrient_name_water, R.string.nutrient_name_sodium).forEach {
            composeRule.onNodeWithText(text(it)).assertIsDisplayed()
        }
        // Chiffre dessiné deux fois, mais une seule fois dans l'arbre d'accessibilité ; milliers élargis (BUG-101).
        composeRule.onAllNodesWithText("1 000").assertCountEquals(1)
        composeRule.onNodeWithText(text(R.string.gauge_target, "1 500", "mL")).assertIsDisplayed()
        composeRule.onNodeWithText("Manque 500 mL").assertIsDisplayed()
        composeRule.onNodeWithText("150 mg de trop").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.gauge_state_in_target)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.gauge_state_below)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.gauge_state_above)).assertIsDisplayed()
    }

    @Test
    fun `empty gauge has no state icon`() {
        show {
            ShapeGauge(Nutrient.WATER, 0.0, 1_500.0, GaugeState.Empty, "0", "1 500", "mL", "Rien de prévu")
        }
        composeRule.onNodeWithText(text(R.string.nutrient_name_water)).assertIsDisplayed()
        composeRule.onNodeWithText("Rien de prévu").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.gauge_state_below)).assertDoesNotExist()
    }

    @Test
    fun `badges always write the nutrient word and the state word`() {
        show { Badges() }
        composeRule.onNodeWithText(text(R.string.nutrient_name_carbs)).assertIsDisplayed()
        composeRule.onNodeWithText("75").assertIsDisplayed()
        composeRule.onNodeWithText("g/h").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.nutrient_name_water)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.nutrient_name_sodium)).assertIsDisplayed()
        // État : icône décrite + mot écrit.
        composeRule.onNodeWithContentDescription(text(R.string.gauge_state_above)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.gauge_state_above)).assertIsDisplayed()
        composeRule.onNodeWithText("1 400").assertIsDisplayed()
    }

    @Test
    fun `at 200 percent badges go inline with every value whole`() {
        show(fontScale = 2f) { Badges() }
        val carbs =
            text(
                R.string.nutrient_badge_inline,
                text(R.string.nutrient_name_carbs),
                NutrientKit.unbreakableUnit("75 g/h")
            )
        composeRule.onNodeWithText(carbs).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.nutrient_name_water)).assertIsDisplayed()
        val sodium = text(R.string.nutrient_badge_inline, text(R.string.nutrient_name_sodium), "1 400 mg")
        composeRule.onNodeWithText(sodium).assertIsDisplayed()
        assertNoDefect()
    }

    @Test
    fun `at 200 percent gauges go inline with every value whole`() {
        show(fontScale = 2f) { Column { ThreeGaugesInline() } }
        composeRule.onNodeWithText(text(R.string.gauge_inline_values, "1 000", "1 500", "mL"))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Manque 500 mL").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.gauge_state_below)).assertIsDisplayed()
        assertNoDefect()
    }

    /** À 200 %, l'écran pose les jauges en colonne (une ligne par nutriment). */
    @Composable
    private fun ThreeGaugesInline() {
        ShapeGauge(Nutrient.CARBS, 180.0, 188.0, GaugeState.InTarget, "180", "188", "g", "Dans la cible")
        ShapeGauge(
            Nutrient.WATER,
            1_000.0,
            1_500.0,
            GaugeState.Below,
            "1 000",
            "1 500",
            "mL",
            "Manque 500 mL"
        )
        ShapeGauge(
            Nutrient.SODIUM,
            1_400.0,
            1_250.0,
            GaugeState.Above,
            "1 400",
            "1 250",
            "mg",
            "150 mg de trop"
        )
    }

    /** Textes tronqués, débordants ou coupés au milieu d'un mot (même mesure que `ThemeJTextOverflowQaTest`). */
    private fun assertNoDefect() {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        val defects = composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: ""
            val textValue = layout.layoutInput.text.text
            buildList {
                val widest =
                    (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                if (widest > layout.size.width + 1f) add("« $label » : déborde en largeur")
                if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » : déborde en hauteur")
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » : tronqué")
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end in 1 until textValue.length && textValue[end - 1].isLetterOrDigit() &&
                        textValue[end].isLetterOrDigit()
                    ) {
                        add("« $label » : coupé")
                    }
                }
            }
        }
        assertTrue("textes abîmés à 200 % :\n" + defects.joinToString("\n"), defects.isEmpty())
    }
}
