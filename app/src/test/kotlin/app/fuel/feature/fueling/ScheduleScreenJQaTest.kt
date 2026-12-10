package app.fuel.feature.fueling

import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.engine.EngineResult
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.testing.TestScreens
import app.fuel.testing.TimelineFixtures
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
 * Revue + QA du ticket 069 : protections des horaires retouchés (suppression, ajout, horaires relus, recréation de
 * l'écran), « Démarrer la séance », rythme de boisson et écran entier à 200 % sur 360 dp en sombre.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScheduleScreenJQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private fun openList() {
        composeRule.onNodeWithText(text(R.string.timeline_view_list)).performScrollTo().performClick()
    }

    private fun clickRegenerate() {
        composeRule.onNodeWithText(text(R.string.schedule_regenerate)).performScrollTo().performClick()
    }

    @Test
    fun `schedules read back from the session ask before recalculating`() {
        var regenerated = 0
        val state = TimelineFixtures.state().copy(restoredFromSave = true, hasSaved = true, dirty = false)
        composeRule.setContent {
            FuelTheme { ScheduleContent(state, ScheduleActions(onRegenerate = { regenerated++ })) }
        }
        clickRegenerate()
        composeRule.onNodeWithText(text(R.string.schedule_regenerate_confirm_title)).assertIsDisplayed()
        assertEquals(0, regenerated)
        composeRule.onNodeWithText(text(R.string.schedule_regenerate_confirm)).performClick()
        assertEquals(1, regenerated)
    }

    @Test
    fun `a confirmed removal counts as a manual edit before recalculating`() {
        var state by mutableStateOf(TimelineFixtures.state())
        var regenerated = 0
        val actions = ScheduleActions(
            onRegenerate = { regenerated++ },
            onRemove = { index ->
                state = state.copy(
                    schedule = (IntakeScheduler().remove(state.schedule!!, index) as EngineResult.Success).value
                )
            }
        )
        composeRule.setContent { FuelTheme { ScheduleContent(state, actions) } }
        openList()
        val first = state.schedule!!.intakes.first()
        composeRule.onNodeWithContentDescription(
            text(R.string.schedule_remove_for, ScheduleFormat.relative(first.atMinutes), first.label)
        ).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_remove_confirm)).performClick()
        clickRegenerate()
        composeRule.onNodeWithText(text(R.string.schedule_regenerate_confirm_title)).assertIsDisplayed()
        assertEquals(0, regenerated)
    }

    @Test
    @Config(qualifiers = TestScreens.DIALOG_WITH_FIELD) // piège du dialogue à champ (BUG-198)
    fun `the manual edit mark survives the recreation of the screen`() {
        var state by mutableStateOf(TimelineFixtures.state())
        var regenerated = 0
        val actions = ScheduleActions(
            onRegenerate = { regenerated++ },
            onMove = { index, minutes ->
                state = state.copy(
                    schedule = (
                        IntakeScheduler().move(state.schedule!!, index, minutes.toDouble()) as EngineResult.Success
                        ).value
                )
                true
            }
        )
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { ScheduleContent(state, actions) } }
        openList()
        val first = state.schedule!!.intakes.first()
        composeRule.onNodeWithContentDescription(
            text(R.string.schedule_move_for, ScheduleFormat.relative(first.atMinutes), first.label)
        ).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_confirm)).performClick()
        composeRule.waitForIdle()

        // Rotation ou mort du processus : l'état `rememberSaveable` de l'écran est sauvé puis relu.
        tester.emulateSavedInstanceStateRestore()
        clickRegenerate()
        composeRule.onNodeWithText(text(R.string.schedule_regenerate_confirm_title)).assertIsDisplayed()
        assertEquals(0, regenerated)
    }

    @Test
    fun `saved schedules offer start the session as the giant action`() {
        var started = 0
        val state = TimelineFixtures.state().copy(hasSaved = true, dirty = false)
        composeRule.setContent { FuelTheme { ScheduleContent(state, ScheduleActions(onStart = { started++ })) } }
        composeRule.onAllNodesWithText(text(R.string.schedule_save)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.schedule_start_unavailable)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.schedule_start)).assertHeightIsAtLeast(56.dp).performClick()
        assertEquals(1, started)
    }

    @Test
    fun `drink rhythm choices are 48 dp targets and call back`() {
        val rhythms = mutableListOf<Int>()
        composeRule.setContent {
            FuelTheme { ScheduleContent(TimelineFixtures.state(), ScheduleActions(onRhythm = { rhythms += it })) }
        }
        composeRule.onNodeWithText(text(R.string.schedule_hydration_rhythm_label)).performScrollTo()
        listOf(10, 15, 20).forEach {
            composeRule.onNode(hasText(text(R.string.schedule_hydration_rhythm_choice, it)) and hasClickAction())
                .performScrollTo()
                .assertHeightIsAtLeast(48.dp)
        }
        composeRule.onNode(hasText(text(R.string.schedule_hydration_rhythm_choice, 15)) and hasClickAction())
            .performClick()
        assertEquals(listOf(15), rhythms)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-night")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `at 200 percent in dark theme no text of the whole list screen is cut`() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                FuelTheme(darkTheme = true) { ScheduleContent(TimelineFixtures.state(), ScheduleActions()) }
            }
        }
        openList()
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
                    "texte rogné en largeur : $content (${node.size}, ${layout.lineCount} lignes, " +
                        "${(0 until layout.lineCount).map { layout.getLineLeft(it) to layout.getLineRight(it) }}, " +
                        "${layout.size}, ${layout.layoutInput.constraints}, ${node.boundsInRoot})",
                    // Largeur de chaque ligne (et non sa droite : un texte centré est placé dans la largeur offerte).
                    (0 until layout.lineCount).any {
                        layout.getLineRight(it) - layout.getLineLeft(it) > node.size.width + 1
                    }
                )
                for (line in 0 until layout.lineCount - 1) {
                    val end = layout.getLineEnd(line)
                    val cut = end in 1 until content.length &&
                        content[end - 1].isLetterOrDigit() && content[end].isLetterOrDigit()
                    assertFalse("mot coupé : $content", cut)
                    val before = content.substring(0, end).trimEnd()
                    assertFalse(
                        "unité séparée de son nombre : $content",
                        before.lastOrNull()?.isDigit() == true && UNIT_AT_START.containsMatchIn(content.substring(end))
                    )
                }
            }
        }
    }
}

private val UNIT_AT_START = Regex("""^(g|mL|mg|min|h)\b""")
