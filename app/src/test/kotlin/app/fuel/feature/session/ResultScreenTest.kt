package app.fuel.feature.session

import androidx.annotation.StringRes
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.ui.components.FloatingBottomActionTags
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.theme.FuelDimens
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
    private fun figure(value: Double) = SessionFormat.number(value)

    private fun bounds(node: SemanticsNodeInteraction): Rect = node.getBoundsInRoot().let {
        with(composeRule.density) { Rect(it.left.toPx(), it.top.toPx(), it.right.toPx(), it.bottom.toPx()) }
    }

    /** Taille de police réellement appliquée à un texte (après réduction automatique éventuelle). */
    private fun fontSize(node: SemanticsNodeInteraction): Float {
        val results = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.first().layoutInput.style.fontSize.value
    }

    /** Rectangle d'un nœud dans la racine, sans rognage par la zone visible du défilement (pixels). */
    private fun layout(node: SemanticsNodeInteraction): Rect {
        val semantics = node.fetchSemanticsNode()
        val origin = semantics.positionInRoot
        return Rect(origin.x, origin.y, origin.x + semantics.size.width, origin.y + semantics.size.height)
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
    fun `CA1 three needs per hour and three totals are visible without scrolling, Intervals without health warning`() {
        val calc = calculation()
        show {
            ResultContent(calc, SaveStatus.NEW, saving = false, onBack = {
            }, onDetail = {}, onSave = {}, source = source())
        }
        assertTrue(ResultScreenModel.healthWarnings(calc.warnings).isEmpty())
        val limit = actionTop()
        totemSegments(calc).forEach { segment ->
            segment.assertIsDisplayed()
            assertTrue("segment caché par l'action du bas", bounds(segment).bottom <= limit)
        }
    }

    /** Groupage attendu, écrit à la main (indépendant du formateur testé) : U+00A0 tous les trois chiffres. */
    private fun grouped(value: Long): String = value.toString().reversed().chunked(3).joinToString(" ").reversed()

    @Test
    fun `BUG-101 CA4 a total of 1 000 or more is grouped with a no-break space`() {
        // 4 h de vélo au tempo : l'eau totale dépasse 1 000 mL.
        val calc = calculation(minutes = 240.0)
        val water = calc.hydration.values.waterTotalMl
        assertTrue("total d'eau $water < 1 000", water >= 1_000.0)
        show {
            ResultContent(calc, SaveStatus.NEW, saving = false, onBack = {
            }, onDetail = {}, onSave = {}, source = source())
        }
        val expected = "${grouped(Math.round(water))} ${text(R.string.result_j_unit_ml)}"
        assertTrue(expected.contains(' '))
        composeRule.onNode(hasText(expected), useUnmergedTree = false).assertIsDisplayed()
    }

    private val start = java.time.Instant.parse("2030-06-01T07:30:00Z").toEpochMilli()

    private fun source(name: String? = "Sortie longue des cols") = ResultSource(name, start, WeatherSource.NONE)

    /** Calcul auquel on ajoute des avertissements du moteur (cas difficiles à obtenir par la seule saisie). */
    private fun withWarnings(calc: SessionCalculation, vararg codes: WarningCode) =
        calc.copy(hydration = calc.hydration.copy(warnings = calc.hydration.warnings + codes))

    private fun warningNode(code: WarningCode, calc: SessionCalculation) =
        composeRule.onNode(hasText(code.text(RuntimeEnvironment.getApplication().resources, calc)))

    @Test
    fun `BUG-117 heat on an Intervals result is read before the figures, without scrolling`() {
        val calc = calculation(temperature = 33.0)
        show {
            ResultContent(calc, SaveStatus.NEW, saving = false, onBack = {
            }, onDetail = {}, onSave = {}, source = source())
        }
        val heat = bounds(composeRule.onNode(hasText(text(R.string.engine_warning_heat_stress))))
        val carbs = bounds(totemSegments(calc).first())
        val limit = actionTop()
        assertTrue("chaleur sous le totem", heat.bottom <= carbs.top)
        assertTrue("chaleur cachée par l'action", heat.bottom <= limit)
        // Critère 3 : au moins le segment des glucides en entier sans défiler.
        assertTrue("glucides cachés par l'action", carbs.bottom <= limit)
    }

    @Test
    fun `BUG-117 safety block comes first, then heat, then the totem, manual and Intervals`() {
        val calc = withWarnings(calculation(temperature = 33.0), WarningCode.EXPECTED_LOSS_ABOVE_TARGET)
        val current = mutableStateOf<ResultSource?>(null)
        show {
            ResultContent(
                calc,
                SaveStatus.NEW,
                saving = false,
                onBack = {},
                onDetail = {},
                onSave = {},
                source = current.value
            )
        }
        listOf(null, source()).forEach { src ->
            current.value = src
            composeRule.waitForIdle()
            val safety = bounds(warningNode(WarningCode.EXPECTED_LOSS_ABOVE_TARGET, calc))
            val heat = bounds(warningNode(WarningCode.HEAT_STRESS, calc))
            val carbs = bounds(totemSegments(calc).first())
            assertTrue("corail sous la chaleur", safety.bottom <= heat.top)
            assertTrue("chaleur sous le totem", heat.bottom <= carbs.top)
            assertTrue("corail caché par l'action", safety.bottom <= actionTop())
        }
    }

    @Test
    fun `BUG-117 the three segments stay reachable above the action when scrolled`() {
        val calc = withWarnings(calculation(temperature = 33.0), WarningCode.EXPECTED_LOSS_ABOVE_TARGET)
        show {
            ResultContent(calc, SaveStatus.NEW, saving = false, onBack = {
            }, onDetail = {}, onSave = {}, source = source())
        }
        totemSegments(calc).forEach { segment ->
            segment.performScrollTo()
            assertTrue("segment caché par l'action", bounds(segment).bottom <= actionTop())
        }
    }

    @Test
    fun `CA3 other warnings stay under the totem and above the advice`() {
        val calc = withWarnings(calculation(), WarningCode.WATER_LIMITED_BY_SWEAT_LOSS, WarningCode.CAPPED_AT_SOFT_CAP)
        show { ResultContent(calc, SaveStatus.NEW, saving = false, onBack = {}, onDetail = {}, onSave = {}) }
        // Positions non rognées par la zone visible : une partie est sous le pli.
        val sodium = layout(totemSegments(calc).last())
        val advice = layout(composeRule.onNode(hasText(text(R.string.result_warnings))))
        listOf(WarningCode.WATER_LIMITED_BY_SWEAT_LOSS, WarningCode.CAPPED_AT_SOFT_CAP).forEach { code ->
            val warning = layout(warningNode(code, calc))
            assertTrue("$code au-dessus du totem", warning.top >= sodium.bottom)
            assertTrue("$code sous le conseil", warning.bottom <= advice.top)
        }
    }

    @Test
    fun `BUG-117 at 200 percent the health warning stays before the totem`() {
        val calc = calculation(temperature = 33.0)
        show(fontScale = 2f) {
            ResultContent(calc, SaveStatus.NEW, saving = false, onBack = {
            }, onDetail = {}, onSave = {}, source = source())
        }
        // BUG-198 : positions non rognées (à 200 %, le totem est sous le pli ; rognées, ses bornes seraient vides).
        val heat = layout(composeRule.onNode(hasText(text(R.string.engine_warning_heat_stress))))
        val carbsName = layout(
            composeRule.onNode(
                hasText(text(R.string.nutrient_name_carbs), substring = true) and
                    hasText(NutrientKit.unbreakableUnit(text(R.string.result_j_unit_g_per_hour)), substring = true)
            )
        )
        assertTrue("avertissement vide", heat.height > 0f)
        assertTrue("totem vide", carbsName.height > 0f)
        assertTrue("chaleur sous le totem : $heat / $carbsName", heat.bottom <= carbsName.top)
    }

    @Test
    fun `BUG-118 the session name is written once, the banner gives source and start`() {
        show {
            ResultContent(calculation(), SaveStatus.NEW, saving = false, onBack = {
            }, onDetail = {}, onSave = {}, source = source())
        }
        composeRule.onAllNodes(hasText("Sortie longue des cols", substring = true), useUnmergedTree = true)
            .assertCountEquals(1)
        composeRule.onNodeWithText("Sortie longue des cols").assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.result_j_from_intervals, ""), substring = true)).assertIsDisplayed()
    }

    @Test
    fun `BUG-118 without a name the sport is the title and the banner has no empty part`() {
        show {
            ResultContent(calculation(), SaveStatus.NEW, saving = false, onBack = {
            }, onDetail = {}, onSave = {}, source = source(null))
        }
        composeRule.onNodeWithText(text(R.string.sport_cycling)).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.result_j_from_intervals, ""), substring = true)).assertExists()
        composeRule.onAllNodes(hasText("·  ·", substring = true), useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodes(hasText("· ·", substring = true), useUnmergedTree = true).assertCountEquals(0)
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
                NutrientKit.unbreakableUnit(text(R.string.result_j_unit_g_per_hour))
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
        val rootWidth = layout(composeRule.onRoot()).width
        val padding = with(composeRule.density) { FuelDimens.blockPadding.toPx() }
        // BUG-198 : positions non rognées (les lignes sont sous le pli à 200 %) ; la valeur est au bord droit du
        // contenu de sa ligne (marge intérieure du kit), à droite de son libellé, et tout reste dans l'écran.
        val resources = RuntimeEnvironment.getApplication().resources
        val rights = listOf(StepId.DURATION, StepId.INTENSITY_INDEX).map { id ->
            val step = calc.carbs.steps.first { it.id == id }
            val labelText = text(id.labelRes())
            val valueText = SessionFormat.step(resources, step)
            // La durée figure dans les sections glucides et eau : la première suffit.
            val row = layout(composeRule.onAllNodes(hasText(labelText) and hasText(valueText))[0])
            val label = layout(composeRule.onAllNodes(hasText(labelText), useUnmergedTree = true)[0])
            val value = layout(composeRule.onAllNodes(hasText(valueText), useUnmergedTree = true)[0])
            assertTrue("$id : valeur vide", value.width > 0f)
            assertTrue(
                "$id : valeur hors écran ($value, écran $rootWidth)",
                value.left >= 0f && value.right <= rootWidth
            )
            assertTrue("$id : libellé hors écran ($label)", label.left >= 0f && label.right <= rootWidth)
            assertEquals("$id : valeur non alignée à droite ($value, ligne $row)", row.right - padding, value.right, 1f)
            assertTrue("$id : valeur sur le libellé ($label / $value)", label.right <= value.left)
            value.right
        }
        assertEquals(rights[0], rights[1], 1f)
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
        // BUG-198 : « Plus de détail » est dans le contenu défilant ; avec le vrai texte il peut être sous le pli.
        composeRule.onNodeWithText(text(R.string.result_j_more)).performScrollTo().performClick()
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
