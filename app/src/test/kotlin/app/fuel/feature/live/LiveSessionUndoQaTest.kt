package app.fuel.feature.live

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fuel.R
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** QA du ticket 015 (Q-LS15) : message « Prise notée — Annuler » de 5 s après Pris / Sauté (SEC-4). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1300dp")
class LiveSessionUndoQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private val ui = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(status = SessionStatus.RUNNING, startedAt = 0),
        intakes = listOf(LiveFixtures.intake(1, 20, IntakeStatus.TAKEN), LiveFixtures.intake(2, 40))
    )

    private fun show(decision: LiveDecision, undone: MutableList<LiveDecision>) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            FuelTheme {
                LiveSessionContent(
                    ui,
                    nowMs = 21 * 60_000L,
                    actions = LiveScreenActions(onUndo = { undone += it }),
                    decision = decision
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(500)
    }

    @Test
    fun `Annuler within 5 s undoes the taken intake`() {
        val undone = mutableListOf<LiveDecision>()
        val decision = LiveDecision(1, IntakeStatus.TAKEN, IntakeStatus.FIRED, "Gel")
        show(decision, undone)
        composeRule.onNodeWithText(text(R.string.live_noted)).assertExists()
        composeRule.mainClock.advanceTimeBy(4_000)
        composeRule.onNodeWithText(text(R.string.live_undo)).performClick()
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf(decision), undone)
    }

    @Test
    fun `skipped message disappears after 5 s without undoing`() {
        val undone = mutableListOf<LiveDecision>()
        show(LiveDecision(2, IntakeStatus.SKIPPED, IntakeStatus.PENDING, "Gel"), undone)
        composeRule.onNodeWithText(text(R.string.live_skipped_noted)).assertExists()
        composeRule.mainClock.advanceTimeBy(5_500)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.live_skipped_noted)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.live_undo)).assertDoesNotExist()
        assertEquals(emptyList<LiveDecision>(), undone)
    }
}
