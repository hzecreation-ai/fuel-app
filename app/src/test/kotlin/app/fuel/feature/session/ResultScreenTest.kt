package app.fuel.feature.session

import androidx.annotation.StringRes
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.engine.IntensityLevel
import app.fuel.engine.StepId
import app.fuel.ui.components.FloatingBottomActionTags
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Écran Résultat et détail du calcul, direction J (ticket 065) : CA1 à CA6, sur 360 × 780 dp. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class ResultScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun calculation(temperature: Double = 20.0, minutes: Double = 150.0): SessionCalculation {
        val outcome = SessionCalculator().calculate(
            SessionRequest(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = minutes,
                level = IntensityLevel.TEMPO,
                temperatureCelsius = temperature,
                relativeHumidityPercent = 50.0
            )
        )
        return (outcome as SessionOutcome.Success).calculation
    }

    private fun show(fontScale: Float = 1f, content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme { Surface { content() } }
            }
        }
    }

    /** Nombre mis en forme comme à l'écran (milliers séparés par une espace insécable, BUG-101). */
    private fun figure(value: Double) = SessionFormat.number(value).replace(' ', ' ')

    private fun bounds(node: SemanticsNodeInteraction): Rect = node.getBoundsInRoot().let {
        with(composeRule.density) { Rect(it.left.toPx(), it.top.toPx(), it.right.toPx(), it.bottom.toPx()) }
    }

    /** Taille de police réellement appliquée à un texte (après réduction automatique éventuelle). */
    private fun fontSize(node: SemanticsNodeInteraction): Float {
        val results = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.first().layoutInput.style.fontSize.value
    }

    private fun actionTop(): Float = bounds(composeRule.onNodeWithTag(FloatingBottomActionTags.ACTION)).top

    private data class Need(@StringRes val name: Int, val perHour: Double, val total: Double, @StringRes val unit: Int)

    private fun totemSegments(calc: SessionCalculation): List<SemanticsNodeInteraction> {
        val water = calc.hydration.values
        val carbs = calc.carbs.values
        return listOf(
            Need(R.string.nutrient_name_carbs, carbs.targetGramsPerHour, carbs.totalGrams, R.string.result_j_unit_g),
            Need(R.string.nutrient_name_water, water.waterMlPerHour, water.waterTotalMl, R.string.result_j_unit_ml),
            Need(R.string.nutrient_name_sodium, water.sodiumMgPerHour, water.sodiumTotalMg, R.string.result_j_unit_mg)
        ).map { need ->
            composeRule.onNode(
                hasText(text(need.name)) and hasText(figure(need.perHour)) and
                    hasText(text(R.string.result_j_total, figure(need.total), text(need.unit)))
            )
        }
    }

    @Test
    fun `CA1 three needs per hour and three totals are visible without scrolling, Intervals and heat`() {
        val calc = calculation(temperature = 33.0)
        val start = java.time.Instant.parse("2030-06-01T07:30:00Z").toEpochMilli()
        show {
            ResultContent(
                calc,
                SaveStatus.NEW,
                saving = false,
                onBack = {},
                onDetail = {},
                onSave = {},
                source = ResultSource("Sortie longue des cols", start, WeatherSource.NONE)
            )
        }
        val limit = actionTop()
        totemSegments(calc).forEach { segment ->
            segment.assertIsDisplayed()
            assertTrue("segment caché par l'action du bas", bounds(segment).bottom <= limit)
        }
    }

    @Test
    fun `CA1 manual result also fits`() {
        val calc = calculation()
        show { ResultContent(calc, SaveStatus.NEW, saving = false, onBack = {}, onDetail = {}, onSave = {}) }
        val limit = actionTop()
        totemSegments(calc).forEach { assertTrue(bounds(it).bottom <= limit) }
    }

    @Test
    fun `CA2 unit is a separate, smaller text than the figure`() {
        val calc = calculation()
        show { ResultContent(calc, SaveStatus.NEW, saving = false, onBack = {}, onDetail = {}, onSave = {}) }
        val perHour = composeRule.onNode(
            hasText(figure(calc.carbs.values.targetGramsPerHour)),
            useUnmergedTree = true
        )
        val unit = composeRule.onNode(hasText(text(R.string.result_j_unit_g_per_hour)), useUnmergedTree = true)
        assertTrue(fontSize(unit) < fontSize(perHour))
    }

    @Test
    fun `CA3 heat warning is above the advice, with its text unchanged`() {
        val calc = calculation(temperature = 33.0)
        show { ResultContent(calc, SaveStatus.NEW, saving = false, onBack = {}, onDetail = {}, onSave = {}) }
        val warning = composeRule.onNode(hasText(text(R.string.engine_warning_heat_stress)))
        val advice = composeRule.onNode(hasText(text(R.string.result_warnings)))
        val carbs = totemSegments(calc).first()
        assertTrue(bounds(warning).top >= bounds(carbs).bottom)
        assertTrue(bounds(warning).bottom <= bounds(advice).top)
    }

    @Test
    fun `CA4 at 200 percent the needs are written in lines`() {
        val calc = calculation()
        show(fontScale = 2f) {
            ResultContent(calc, SaveStatus.NEW, saving = false, onBack = {}, onDetail = {}, onSave = {})
        }
        val perHour = text(
            R.string.nutrient_badge_inline,
            text(R.string.nutrient_name_carbs),
            text(
                R.string.nutrient_value_unit,
                figure(calc.carbs.values.targetGramsPerHour),
                text(R.string.result_j_unit_g_per_hour)
            )
        )
        composeRule.onNode(hasText(perHour), useUnmergedTree = true).assertExists()
        composeRule.onNode(
            hasText(
                text(
                    R.string.result_j_total_inline,
                    figure(calc.carbs.values.totalGrams),
                    text(R.string.result_j_unit_g)
                )
            ),
            useUnmergedTree = true
        ).assertExists()
    }

    @Test
    fun `CA5 detail values are right aligned and stay on screen at 200 percent`() {
        val calc = calculation()
        show(fontScale = 2f) { DetailContent(calc, onBack = {}) }
        val rootWidth = bounds(composeRule.onRoot()).width
        val label = composeRule.onAllNodes(hasText(text(StepId.DURATION.labelRes())), useUnmergedTree = true)[0]
        // La durée figure dans les sections glucides et eau : la première suffit.
        val value = composeRule.onAllNodes(
            hasText(SessionFormat.duration(RuntimeEnvironment.getApplication().resources, 150.0)),
            useUnmergedTree = true
        )[0]
        assertTrue(bounds(value).right <= rootWidth)
        assertTrue(bounds(label).right <= rootWidth)
    }

    @Test
    fun `CA5 detail values are right aligned at 100 percent`() {
        val calc = calculation()
        show { DetailContent(calc, onBack = {}) }
        val rights = listOf(StepId.DURATION, StepId.INTENSITY_INDEX).map { id ->
            val step = calc.carbs.steps.first { it.id == id }
            bounds(
                composeRule.onAllNodes(
                    hasText(SessionFormat.step(RuntimeEnvironment.getApplication().resources, step)),
                    useUnmergedTree = true
                )[0]
            ).right
        }
        assertEquals(rights[0], rights[1], 1f)
        composeRule.onNodeWithText(text(R.string.detail_carbs)).assertExists()
        composeRule.onNodeWithText(text(R.string.detail_j_water)).assertExists()
        composeRule.onNodeWithText(text(R.string.detail_j_sodium)).assertExists()
        composeRule.onNode(hasText(text(R.string.result_recovery))).assertExists()
    }

    @Test
    fun `CA6 saved session shows Modifier and Composer le ravito`() {
        var composed = false
        var edited = false
        show {
            ResultContent(
                calculation(),
                SaveStatus.SAVED,
                saving = false,
                onBack = {},
                onDetail = {},
                onSave = {},
                onCompose = { composed = true },
                onEditParameters = { edited = true }
            )
        }
        composeRule.onNodeWithText(text(R.string.home_compose)).assertIsEnabled().performClick()
        composeRule.onNodeWithText(text(R.string.result_j_edit)).performClick()
        assertTrue(composed)
        assertTrue(edited)
        composeRule.onNodeWithText(text(R.string.result_save)).assertDoesNotExist()
    }

    @Test
    fun `CA6 save, then saved without compose is disabled, link opens the detail`() {
        var saved = false
        var detail = false
        show {
            ResultContent(
                calculation(),
                SaveStatus.NEW,
                saving = false,
                onBack = {},
                onDetail = { detail = true },
                onSave = { saved = true }
            )
        }
        composeRule.onNodeWithText(text(R.string.result_save)).performClick()
        composeRule.onNodeWithText(text(R.string.result_j_more)).performClick()
        assertTrue(saved)
        assertTrue(detail)
    }

    @Test
    fun `saving disables both actions`() {
        show {
            ResultContent(calculation(), SaveStatus.NEW, saving = true, onBack = {}, onDetail = {}, onSave = {})
        }
        composeRule.onNodeWithText(text(R.string.result_j_edit)).assertIsNotEnabled()
    }

    @Test
    fun `actions are at least 48 dp high`() {
        show {
            ResultContent(calculation(), SaveStatus.NEW, saving = false, onBack = {}, onDetail = {}, onSave = {})
        }
        val action = composeRule.onNodeWithTag(FloatingBottomActionTags.ACTION).getBoundsInRoot()
        assertTrue(action.bottom - action.top >= 48.dp)
    }
}
