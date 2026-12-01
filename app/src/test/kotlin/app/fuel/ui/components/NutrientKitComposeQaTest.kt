package app.fuel.ui.components

import androidx.activity.ComponentActivity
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
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import app.fuel.R
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 059 (docs/tests.md §51) : cas limites des badges et jauges en Compose. Police à 130 % (dernière échelle
 * où le chiffre reste dans la forme), très longues valeurs (ultra de 24 h), valeurs à 200 % qui passent à la ligne
 * sans couper un nombre, badge d'état sans état.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1600dp-xxhdpi")
class NutrientKitComposeQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private fun show(fontScale: Float, content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme(darkTheme = false) { Surface { content() } }
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * Valeurs les plus longues plausibles : ultra de 24 h (U+202F, comme le format français). Trois de front jusqu'à
     * 130 %, en colonne au-delà (l'écran empile les jauges en lignes, §3.7).
     */
    @Composable
    private fun LongGauges(inRow: Boolean = true) {
        if (inRow) Row { LongGaugeItems() } else Column { LongGaugeItems() }
    }

    @Composable
    private fun LongGaugeItems() {
        ShapeGauge(Nutrient.CARBS, 1_150.0, 1_440.0, GaugeState.Below, "1${N}150", "1${N}440", "g", "Manque 290${W}g")
        ShapeGauge(
            Nutrient.WATER,
            12_500.0,
            18_000.0,
            GaugeState.Below,
            "12${N}500",
            "18${N}000",
            "mL",
            "Manque 5${N}500${W}mL"
        )
        ShapeGauge(
            Nutrient.SODIUM,
            14_400.0,
            12_000.0,
            GaugeState.Above,
            "14${N}400",
            "12${N}000",
            "mg",
            "2${N}400${W}mg de trop"
        )
    }

    @Composable
    private fun LongBadges() {
        Column {
            NutrientBadge(Nutrient.WATER, size = NutrientBadgeSize.Large, value = "1${N}250", unit = "mL/h")
            NutrientBadge(Nutrient.SODIUM, size = NutrientBadgeSize.XLarge, value = "14${N}400", unit = "mg")
            NutrientBadge(
                Nutrient.CARBS,
                variant = NutrientBadgeVariant.Hero,
                size = NutrientBadgeSize.XLarge,
                value = "1${N}440",
                unit = "g",
                caption = "au total"
            )
        }
    }

    @Ignore("BUG-104 : « / cible unité » coupée dans la jauge entre 100 et 130 % de police")
    @Test
    fun `at 130 percent ordinary gauge targets are not cut`() {
        show(1.3f) {
            Row {
                ShapeGauge(
                    Nutrient.WATER,
                    1_000.0,
                    1_500.0,
                    GaugeState.Below,
                    "1${N}000",
                    "1${N}500",
                    "mL",
                    "Manque 500${W}mL"
                )
                ShapeGauge(
                    Nutrient.SODIUM,
                    1_400.0,
                    1_250.0,
                    GaugeState.Above,
                    "1${N}400",
                    "1${N}250",
                    "mg",
                    "150${W}mg de trop"
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.gauge_target, "1${W}500", "mL")).assertIsDisplayed()
        assertNoDefect()
    }

    @Ignore("BUG-104 : « / cible unité » coupée dans la jauge entre 100 et 130 % de police")
    @Test
    fun `at 130 percent gauges keep figures inside the shape without overflow`() {
        show(1.3f) { LongGauges() }
        // Encore dans la forme : pastilles d'état présentes, pas de texte « en ligne ».
        composeRule.onNodeWithContentDescription(text(R.string.gauge_state_above)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.gauge_target, "18${W}000", "mL")).assertIsDisplayed()
        composeRule.onNodeWithText("12${W}500").assertIsDisplayed()
        assertNoDefect()
    }

    @Test
    fun `at 130 percent long badge figures shrink instead of overflowing`() {
        show(1.3f) { LongBadges() }
        composeRule.onNodeWithText("14${W}400").assertIsDisplayed()
        composeRule.onNodeWithText("mL/h").assertIsDisplayed()
        composeRule.onNodeWithText("au total").assertIsDisplayed()
        assertNoDefect()
    }

    @Test
    fun `at 100 percent long values fit`() {
        show(1f) {
            Column {
                LongGauges()
                LongBadges()
            }
        }
        assertNoDefect()
    }

    @Test
    fun `at 200 percent long values wrap between numbers, never inside`() {
        show(2f) {
            Column {
                LongGauges(inRow = false)
                LongBadges()
            }
        }
        composeRule.onNodeWithText(text(R.string.gauge_inline_values, "12${W}500", "18${W}000", "mL"))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Manque 5${N}500${W}mL").assertIsDisplayed()
        assertNoDefect(spaceSplitsNumber = true)
    }

    @Test
    fun `state badge without state or empty shows no state icon but the nutrient word`() {
        show(1f) {
            Column {
                NutrientBadge(Nutrient.WATER, variant = NutrientBadgeVariant.State, state = null)
                NutrientBadge(
                    Nutrient.SODIUM,
                    variant = NutrientBadgeVariant.State,
                    state = GaugeState.Empty,
                    size = NutrientBadgeSize.Large,
                    value = "0",
                    unit = "mg"
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.nutrient_name_water)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.nutrient_name_sodium)).assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(text(R.string.gauge_state_below)).assertCountEquals(0)
    }

    @Test
    fun `every state badge at every size writes the state word`() {
        show(1f) {
            Column {
                NutrientBadgeSize.entries.forEach { size ->
                    NutrientBadge(
                        Nutrient.CARBS,
                        variant = NutrientBadgeVariant.State,
                        state = GaugeState.InTarget,
                        size = size,
                        value = "75",
                        unit = "g/h"
                    )
                }
            }
        }
        val word = text(R.string.gauge_state_in_target)
        // Mot écrit sous chaque badge, et icône décrite (dans la forme pour 36/44/56, pastille pour 92/116).
        composeRule.onAllNodesWithText(word).assertCountEquals(NutrientBadgeSize.entries.size)
        composeRule.onAllNodesWithContentDescription(word).assertCountEquals(NutrientBadgeSize.entries.size)
    }

    private fun assertNoDefect(spaceSplitsNumber: Boolean = false) {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        val defects = composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: ""
            val value = layout.layoutInput.text.text
            buildList {
                val widest =
                    (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                if (widest > layout.size.width + 1f) add("« $label » : déborde en largeur")
                if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » : déborde en hauteur")
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » : tronqué")
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end !in 1 until value.length) return@forEach
                    val before = value[end - 1]
                    val after = value[end]
                    if (before.isLetterOrDigit() && after.isLetterOrDigit()) add("« $label » : coupé")
                    // Coupure entre un nombre et ses milliers ou son unité (« 12 / 500 », « 500 / mL »).
                    if (spaceSplitsNumber && before.isWhitespace() && end >= 2 && value[end - 2].isDigit() &&
                        after.isLetterOrDigit()
                    ) {
                        add("« $label » : nombre séparé de sa suite à la ligne $line")
                    }
                }
            }
        }
        assertTrue("textes abîmés :\n" + defects.joinToString("\n"), defects.isEmpty())
    }
}

/** Espace fine des milliers produite par le format français (U+202F), avant élargissement par le kit. */
private const val N = " "

/** Espace insécable normale (U+00A0) : milliers élargis par le kit (BUG-101), et entre un nombre et son unité. */
private const val W = " "
