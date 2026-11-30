package app.fuel.feature.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 047 : boutons « Ravito » et « Horaires » de la carte d'une séance prévue (même style et même taille, icône
 * d'état, libellé lu avec l'état, « Horaires » désactivé sans plan) ; les éléments des tickets 031, 040 et 043 restent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h891dp")
class PlannedStepButtonsTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int, vararg args: Any) = composeRule.activity.getString(id, *args)

    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0)

    private val noPlan = plannedFixture(1)
    private val planOnly = plannedFixture(2).copy(hasPlan = true, plan = listOf(PlanPreviewItem("p1", gel, 2.0)))
    private val complete = plannedFixture(3).copy(
        hasPlan = true,
        hasSchedule = true,
        plan = listOf(PlanPreviewItem("p1", gel, 3.0))
    )
    private val outdated = planOnly.copy(session = planOnly.session.copy(id = 4), scheduleOutdated = true)

    private fun show(
        planned: List<PlannedSession>,
        dark: Boolean = false,
        onCompose: (Long) -> Unit = {},
        onSchedule: (Long) -> Unit = {}
    ) {
        composeRule.setContent {
            FuelTheme(darkTheme = dark) {
                HomeScreen(onNewSession = {}, planned = planned, onCompose = onCompose, onSchedule = onSchedule)
            }
        }
    }

    private fun ravito(index: Int = 0) = composeRule.onAllNodesWithText(text(R.string.home_step_plan))[index]
    private fun horaires(index: Int = 0) = composeRule.onAllNodesWithText(text(R.string.home_step_schedule))[index]

    private fun SemanticsNodeInteraction.description(): String =
        fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()

    /** États montrés par les icônes, dans l'ordre d'affichage (Ravito puis Horaires de chaque carte). */
    private fun shownStates(): List<StepState> =
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(ShownStepState), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.config[ShownStepState] }

    @Test
    fun `labels are Ravito and Horaires, spoken text tells the state`() {
        assertEquals("Ravito", text(R.string.home_step_plan))
        assertEquals("Horaires", text(R.string.home_step_schedule))
        assertEquals(
            "Ravito : fait. Vélo",
            text(R.string.home_step_for, "Ravito", text(R.string.home_step_done), "Vélo")
        )
        assertEquals(
            "Horaires : en attente. Vélo",
            text(R.string.home_step_for, "Horaires", text(R.string.home_step_pending), "Vélo")
        )
    }

    @Test
    fun `both buttons share size and line, at least 48 dp, on a 360 dp screen`() {
        show(listOf(planOnly))

        val plan = ravito().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
        val schedule = horaires().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).fetchSemanticsNode()
            .boundsInRoot
        assertEquals(plan.height, schedule.height, 1f)
        assertEquals(plan.width, schedule.width, 1f)
        assertEquals(plan.top, schedule.top, 1f)
        assertTrue("Ravito à gauche de Horaires", plan.right <= schedule.left)
    }

    @Test
    fun `without a plan, Ravito pending opens the composition and Horaires pending is disabled`() {
        var composed = 0L
        var scheduled = 0L
        show(listOf(noPlan), onCompose = { composed = it }, onSchedule = { scheduled = it })

        // Plus d'invitation ambre « Composer le ravito » (031) : remplacée par les deux boutons.
        composeRule.onNodeWithText(text(R.string.home_compose)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.home_plan_none)).assertExists()
        // « Horaires » désactivé : pas d'icône, un seul sablier affiché (porteur, 30/11).
        assertEquals(listOf(StepState.PENDING), shownStates())
        assertTrue(ravito().description().startsWith("Ravito : en attente."))
        assertTrue(
            horaires().description().startsWith("Horaires : en attente. Ajoute d'abord des produits au ravito.")
        )

        horaires().assertIsNotEnabled().performClick()
        assertEquals(0L, scheduled)
        ravito().assertIsEnabled().assertHasClickAction().performClick()
        assertEquals(1L, composed)
    }

    @Test
    fun `a plan without intake times shows Ravito done and Horaires pending`() {
        var scheduled = 0L
        show(listOf(planOnly), onSchedule = { scheduled = it })

        assertEquals(listOf(StepState.DONE, StepState.PENDING), shownStates())
        assertTrue(ravito().description().startsWith("Ravito : fait."))
        assertTrue(horaires().description().startsWith("Horaires : en attente."))
        assertFalse(horaires().description().contains("Ajoute d'abord"))
        horaires().assertIsEnabled().performClick()
        assertEquals(2L, scheduled)
    }

    @Test
    fun `a complete session shows both steps done, play icon and plan icons kept`() {
        show(listOf(complete))

        assertEquals(listOf(StepState.DONE, StepState.DONE), shownStates())
        assertTrue(ravito().description().startsWith("Ravito : fait."))
        assertTrue(horaires().description().startsWith("Horaires : fait."))
        // CA5 : quantité du plan (043), modifier / supprimer inchangés.
        composeRule.onNodeWithText("×3", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(text(R.string.session_edit)).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(text(R.string.session_delete_confirm)).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `intake times to be recomputed are pending, the outdated line stays`() {
        show(listOf(outdated))

        assertEquals(listOf(StepState.DONE, StepState.PENDING), shownStates())
        assertTrue(horaires().description().startsWith("Horaires : en attente."))
        composeRule.onNodeWithText(text(R.string.home_schedule_outdated)).assertExists()
    }

    @Test
    fun `spoken label carries the session summary`() {
        show(listOf(complete))

        val description = ravito().description()
        assertTrue(description, description.contains(text(R.string.sport_cycling)))
    }

    @Test
    fun `every card shows exactly one Ravito and one Horaires, dark theme included`() {
        show(listOf(noPlan, planOnly, complete), dark = true)

        composeRule.onAllNodes(hasText(text(R.string.home_step_plan))).assertCountEquals(3)
        composeRule.onAllNodes(hasText(text(R.string.home_step_schedule))).assertCountEquals(3)
        // Sans plan : « Horaires » désactivé sans icône (porteur, 30/11).
        assertEquals(
            listOf(
                StepState.PENDING,
                StepState.DONE,
                StepState.PENDING,
                StepState.DONE,
                StepState.DONE
            ),
            shownStates()
        )
    }

    @Test
    fun `check and hourglass colours keep AA contrast on the card, light and dark`() {
        lateinit var light: FuelPalette
        lateinit var dark: FuelPalette
        composeRule.setContent {
            FuelTheme(darkTheme = false) { light = LocalFuelPalette.current }
            FuelTheme(darkTheme = true) { dark = LocalFuelPalette.current }
        }
        composeRule.waitForIdle()
        assertEquals(Color(0xFF1E6B3A), light.inTarget)
        assertEquals(Color(0xFF7DD99A), dark.inTarget)
        for ((mode, p) in listOf("clair" to light, "sombre" to dark)) {
            listOf("coche" to p.inTarget, "sablier" to p.tertiary).forEach { (what, color) ->
                val ratio = contrast(color, p.surface)
                assertTrue("$mode, $what / carte : $ratio < 4,5", ratio >= AA_TEXT)
            }
        }
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }

    private companion object {
        const val AA_TEXT = 4.5
    }
}
