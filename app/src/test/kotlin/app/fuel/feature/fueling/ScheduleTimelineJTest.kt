package app.fuel.feature.fueling

import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.domain.PlanItem
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.schedule.ScheduledIntake
import app.fuel.feature.session.SessionFormat
import app.fuel.testing.TimelineFixtures
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.components.ShownNutrient
import app.fuel.ui.components.ShownProductIcon
import app.fuel.ui.components.mainNutrient
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Frise J du ticket 070 : bascule en liste au-delà de 130 % (CA4), prise choisie (CA2), formes des badges, phrase de
 * la ligne de boisson (CA3), « Ajouter » sur la rangée Frise / Liste, et carte de la prise choisie entière à 130 %
 * sur 360 dp (rendu natif).
 */
@RunWith(RobolectricTestRunner::class)
// Écran haut : la frise est entière à l'écran, hors de l'action flottante du bas.
@Config(sdk = [36], qualifiers = "w411dp-h1800dp")
class ScheduleTimelineJTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private val start = TimelineFixtures.START_AT_MS

    private val timelinePoints = SemanticsMatcher("point de la frise") { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any {
            it.startsWith("Prise à ") || it.startsWith("Prises regroupées")
        }
    }
    private val listRows = SemanticsMatcher("ligne de la liste") { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any {
            Regex("^Prise \\d+ à ").containsMatchIn(it)
        }
    }
    private val badges = SemanticsMatcher.keyIsDefined(ShownProductIcon)

    private fun show(state: ScheduleUiState, actions: ScheduleActions = ScheduleActions(), fontScale: Float = 1f) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme { ScheduleContent(state, actions) }
            }
        }
    }

    private fun pointDescription(intake: ScheduledIntake) = text(
        R.string.timeline_point,
        ScheduleFormat.relative(intake.atMinutes),
        ScheduleFormat.clock(start, intake.atMinutes),
        intake.label + " " + text(R.string.timeline_detail_drink)
    )

    @Test
    fun `beyond 130 percent the list replaces the timeline (CA4)`() {
        val state = TimelineFixtures.state()
        show(state, fontScale = 1.5f)

        composeRule.onAllNodes(timelinePoints).assertCountEquals(0)
        composeRule.onAllNodes(listRows).assertCountEquals(state.schedule!!.intakes.size)
        composeRule.onNodeWithText(text(R.string.timeline_view_list)).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.timeline_view_timeline)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.timeline_list_only)).assertExists()
        // « Ajouter » reste proposé, sous le choix.
        composeRule.onNodeWithContentDescription(text(R.string.schedule_add)).assertExists()
    }

    @Test
    fun `at 130 percent the timeline is still shown`() {
        val state = TimelineFixtures.state()
        show(state, fontScale = 1.3f)
        composeRule.onAllNodes(timelinePoints).assertCountEquals(state.schedule!!.intakes.size)
        composeRule.onNodeWithText(text(R.string.timeline_view_timeline)).assertIsSelected()
        composeRule.onAllNodes(hasText(text(R.string.timeline_list_only))).assertCountEquals(0)
    }

    @Test
    fun `the chosen intake is larger and marked as shown, the others stay small (CA2)`() {
        val state = TimelineFixtures.state()
        val intake = state.schedule!!.intakes[2]
        show(state)
        composeRule.onNodeWithContentDescription(pointDescription(intake)).performScrollTo().performClick()

        composeRule.onNodeWithContentDescription(pointDescription(intake))
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        val selected = composeRule.onAllNodes(
            SemanticsMatcher("prise choisie") {
                it.config.getOrNull(SemanticsProperties.StateDescription) == text(R.string.timeline_point_selected)
            }
        ).fetchSemanticsNodes()
        assertEquals(1, selected.size)
        // Badges de la frise : un seul à 44 dp (la prise choisie), les autres à 36 dp ; repères de bidon à 24 dp.
        val widths = with(composeRule.density) {
            composeRule.onAllNodes(badges, useUnmergedTree = true).fetchSemanticsNodes()
                .map { it.size.width.toDp().value.toInt() }
        }
        val large = FuelDimens.nutrientBadgeSmall.value.toInt()
        val small = FuelDimens.nutrientBadgeXSmall.value.toInt()
        assertEquals(widths.toString(), 1, widths.count { it == large })
        // Badges de la frise (une prise par point), plus les pastilles des produits dans la carte de la prise choisie.
        val products = intakeProducts(intake, emptyMap()).size
        assertEquals(widths.toString(), state.schedule!!.intakes.size - 1 + products, widths.count { it == small })
    }

    @Test
    fun `each badge takes the shape of the main nutrient, finished bottles the water arch`() {
        val state = TimelineFixtures.state()
        show(state)
        val products = state.lines.associate { it.key to it.snapshot }
        val expected = state.schedule!!.intakes.map { intake ->
            products.getValue(intakeProducts(intake, emptyMap()).first().key).mainNutrient
        }
        val bottles = state.hydration!!.containers.size
        Nutrient.entries.forEach { nutrient ->
            val count = expected.count { it == nutrient } + if (nutrient == Nutrient.WATER) bottles else 0
            composeRule.onAllNodes(SemanticsMatcher.expectValue(ShownNutrient, nutrient), useUnmergedTree = true)
                .assertCountEquals(count)
        }
    }

    private fun assertDrinkPhrase(state: ScheduleUiState, plurals: Int) {
        val hydration = state.hydration!!
        show(state)
        val containers = hydration.containers
        assertTrue(containers.size >= 2)
        val phrase = RuntimeEnvironment.getApplication().resources.getQuantityString(
            plurals,
            containers.size,
            containers.size,
            ScheduleFormat.relative(containers.minOf { it.finishAtMinutes })
        )
        val rhythm = text(
            R.string.timeline_drink_rhythm,
            SessionFormat.number(hydration.sipMl),
            SessionFormat.number(hydration.rhythmMinutes)
        )
        composeRule.onNodeWithText("$phrase $rhythm").performScrollTo().assertIsDisplayed()
    }

    /** CA3 et BUG-131 : boisson sucrée et salée dans les bidons ⇒ « Boisson : », jamais « Eau : ». */
    @Test
    fun `the drink line tells the number of bottles and when the first is finished (CA3)`() {
        assertDrinkPhrase(TimelineFixtures.state(), R.plurals.timeline_drink_mix_bottles)
        composeRule.onAllNodes(hasText("Eau : ", substring = true)).assertCountEquals(0)
    }

    /** BUG-131 : bidons d'eau plate (0 g, ≤ 50 mg/L de sodium) ⇒ « Eau : ». */
    @Test
    fun `plain water bottles are told as water`() {
        val water = PlanItem(
            "p6",
            6L,
            ProductSnapshot("Eau 500 mL", ProductType.DRINK, carbsG = 0.0, sodiumMg = 10.0, volumeMl = 500.0),
            2.0
        )
        val state = with(TimelineFixtures) { state(lines = listOf(gel, caffeine, bar, salt, water)) }
        assertDrinkPhrase(state, R.plurals.timeline_drink_bottles)
        composeRule.onAllNodes(hasText("Boisson : ", substring = true)).assertCountEquals(0)
    }

    @Test
    // Configuration par défaut : un dialogue à champ ne se stabilise pas sous Robolectric sur un écran haut ou à
    // 360 dp sans rendu natif (docs/tests.md §59.1).
    @Config(qualifiers = "w320dp-h470dp")
    fun `add sits on the timeline and list row and opens the add dialog`() {
        var cleared = 0
        show(TimelineFixtures.state(), ScheduleActions(onClearEditErrors = { cleared++ }))
        composeRule.onNodeWithText(text(R.string.timeline_add)).assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.schedule_add))
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, cleared)
        composeRule.onNodeWithText(text(R.string.schedule_add_product)).assertIsDisplayed()
    }

    @Test
    fun `the product badge exposes the nutrient that gives its shape`() {
        composeRule.setContent {
            FuelTheme {
                ProductIconBadge(ProductSnapshot("Sel", ProductType.SALT_TABLET, carbsG = 0.0, sodiumMg = 250.0))
            }
        }
        composeRule.onNode(SemanticsMatcher.expectValue(ShownNutrient, Nutrient.SODIUM), useUnmergedTree = true)
            .assertExists()
    }

    @Test
    @Config(qualifiers = "w360dp-h1600dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // vraies mesures de texte
    fun `at 130 percent on 360 dp the chosen intake card cuts no text`() {
        val state = TimelineFixtures.state()
        show(state, fontScale = 1.3f)
        val intake = state.schedule!!.intakes.first { it.atMinutes >= 60.0 }
        composeRule.onNodeWithContentDescription(pointDescription(intake)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_remove)).assertIsDisplayed()

        val nodes = composeRule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        assertTrue(nodes.size > 20)
        nodes.forEach { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            results.forEach { layout ->
                val content = layout.layoutInput.text.text
                assertFalse("ellipse : $content", (0 until layout.lineCount).any { layout.isLineEllipsized(it) })
                assertFalse(
                    "texte rogné : $content (${node.size}, ${layout.size})",
                    (0 until layout.lineCount).any {
                        layout.getLineRight(it) - layout.getLineLeft(it) > node.size.width + 1
                    } || layout.multiParagraph.height > node.size.height + 1
                )
                for (line in 0 until layout.lineCount - 1) {
                    val end = layout.getLineEnd(line)
                    val cut = end in 1 until content.length &&
                        content[end - 1].isLetterOrDigit() && content[end].isLetterOrDigit()
                    assertFalse("mot coupé : $content", cut)
                }
            }
        }
    }
}
