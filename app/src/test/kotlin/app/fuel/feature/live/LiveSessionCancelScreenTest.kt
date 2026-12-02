package app.fuel.feature.live

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.engine.EngineResult
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.HydrationRhythm
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * BUG-155 : croix « Annuler la séance » et sa confirmation (la séance n'est annulée qu'après « Annuler la séance »).
 * BUG-156 : au démarrage, cumuls « À venir » sans « OK ».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h1300dp")
class LiveSessionCancelScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val min = 60_000L

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val cross get() = composeRule.onNodeWithContentDescription(text(R.string.live_cancel))

    /** Deux bidons sur 2 h (eau, glucides et sodium bus en continu). */
    private fun bottles(): HydrationTrack = (
        HydrationRhythm().plan(listOf(PlanLine(FuelItem("b", 30.0, 200.0, 500.0), 2.0)), 120.0, 10.0)
            as EngineResult.Success
        ).value

    private fun ui(status: SessionStatus) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(
            status = status,
            startedAt = if (status == SessionStatus.PLANNED) null else 0,
            pausedAt = if (status == SessionStatus.PAUSED) 30 * min else null
        ),
        intakes = (1..3).map { LiveFixtures.intake(it.toLong(), 20 * it) },
        hydration = bottles()
    )

    private var cancels = 0

    private val actions = LiveScreenActions(onCancel = { cancels++ })

    private fun show(ui: LiveSessionUi, now: Long = 35 * min) {
        composeRule.setContent { FuelTheme { LiveSessionContent(ui, now, actions) } }
    }

    @Test
    fun `CA1 - the cross is there while running and paused, at least 48 dp, not before the start`() {
        var status by mutableStateOf(SessionStatus.RUNNING)
        composeRule.setContent { FuelTheme { LiveSessionContent(ui(status), 35 * min, actions) } }
        cross.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        status = SessionStatus.PAUSED
        composeRule.waitForIdle()
        cross.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        status = SessionStatus.PLANNED
        composeRule.waitForIdle()
        composeRule.onAllNodesWithContentDescription(text(R.string.live_cancel)).assertCountEquals(0)
    }

    @Test
    fun `CA2 - Continuer closes the box and changes nothing`() {
        show(ui(SessionStatus.RUNNING))
        cross.performClick()
        composeRule.onNodeWithText(text(R.string.live_cancel_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.live_cancel_text)).assertExists()
        composeRule.onNodeWithText(text(R.string.live_cancel_keep)).performClick()
        composeRule.onNodeWithText(text(R.string.live_cancel_title)).assertDoesNotExist()
        assertEquals(0, cancels)
    }

    @Test
    fun `CA3 - only the confirmation cancels the session`() {
        show(ui(SessionStatus.PAUSED))
        cross.performClick()
        assertEquals(0, cancels)
        composeRule.onNodeWithText(text(R.string.live_cancel_confirm)).performClick()
        composeRule.onNodeWithText(text(R.string.live_cancel_title)).assertDoesNotExist()
        assertEquals(1, cancels)
    }

    @Test
    fun `CA5 - the box survives a rotation or a process death, without cancelling`() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { FuelTheme { LiveSessionContent(ui(SessionStatus.RUNNING), 35 * min, actions) } }
        cross.performClick()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText(text(R.string.live_cancel_title)).assertExists()
        assertEquals(0, cancels)
    }

    @Test
    fun `BUG-156 - at 0 09 the cumuls are not yet, never OK`() {
        show(ui(SessionStatus.RUNNING), now = 9_000L)
        val notYet = text(R.string.live_state_not_yet)
        composeRule.onAllNodesWithContentDescription(notYet, substring = true).assertCountEquals(3)
        composeRule.onNodeWithContentDescription(
            "${text(R.string.nutrient_name_carbs)}, ${text(R.string.live_rate_g, "60")}, $notYet"
        ).assertExists()
        composeRule.onAllNodesWithContentDescription(text(R.string.live_state_ok), substring = true)
            .assertCountEquals(0)
    }
}
