package app.fuel.feature.live

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import app.fuel.R
import app.fuel.data.db.entity.ScheduledIntakeEntity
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

/** Ticket 037, revue et QA : carte « À prendre » sur un petit écran (360 dp) et cas limites. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h1000dp")
class LiveDueCardScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val min = 60_000L

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun ui(intakes: List<ScheduledIntakeEntity>, status: SessionStatus = SessionStatus.RUNNING) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(
            status = status,
            startedAt = 0,
            pausedAt = if (status == SessionStatus.PAUSED) 30 * min else null,
            durationMin = 300
        ),
        intakes = intakes
    )

    private fun lineCount(text: String): Int {
        val node = composeRule.onNodeWithText(text).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.single().lineCount
    }

    @Test
    fun `delay beyond one hour stays on one line on a 360 dp screen`() {
        val intakes = listOf(LiveFixtures.intake(1, 20, IntakeStatus.FIRED), LiveFixtures.intake(2, 200))
        // 1:25:00 de séance, prise prévue à 0:20 : −1:05:00.
        composeRule.setContent {
            FuelTheme(darkTheme = false) { LiveSessionContent(ui(intakes), 85 * min, LiveScreenActions()) }
        }
        composeRule.onNodeWithText(text(R.string.live_to_take)).assertExists()
        assertEquals(1, lineCount("−1:05:00"))
    }

    @Test
    fun `taking the oldest of two unanswered intakes shows the next one, without the waiting badge`() {
        val first = LiveFixtures.intake(1, 20, IntakeStatus.FIRED, label = "Gel citron")
        val second = LiveFixtures.intake(2, 40, IntakeStatus.FIRED, label = "Barre amande")
        val third = LiveFixtures.intake(3, 60)
        val state = mutableStateOf(ui(listOf(first, second, third)))
        composeRule.setContent {
            FuelTheme(darkTheme = false) { LiveSessionContent(state.value, 41 * min, LiveScreenActions()) }
        }
        composeRule.onNodeWithText("Gel citron").assertExists()
        composeRule.onNodeWithText("−21:00").assertExists()
        composeRule.onNodeWithText(text(R.string.live_waiting, 1)).assertExists()

        state.value = ui(listOf(first.copy(status = IntakeStatus.TAKEN), second, third))
        composeRule.onNodeWithTag(LIVE_CARD_DUE_TAG).assertExists()
        composeRule.onNodeWithText("Barre amande").assertExists()
        composeRule.onNodeWithText("−1:00").assertExists()
        composeRule.onNodeWithText(text(R.string.live_waiting, 1)).assertDoesNotExist()

        state.value =
            ui(listOf(first.copy(status = IntakeStatus.TAKEN), second.copy(status = IntakeStatus.SKIPPED), third))
        composeRule.onNodeWithTag(LIVE_CARD_TAG).assertExists()
        composeRule.onNodeWithText(text(R.string.live_next_in)).assertExists()
    }

    @Test
    fun `in pause the due card keeps Pris and Sauté disabled, as before 037`() {
        val intakes = listOf(LiveFixtures.intake(1, 20, IntakeStatus.FIRED, label = "Gel citron"))
        composeRule.setContent {
            FuelTheme(darkTheme = false) {
                LiveSessionContent(ui(intakes, SessionStatus.PAUSED), 50 * min, LiveScreenActions())
            }
        }
        composeRule.onNodeWithText("−10:00").assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.live_taken_for, "Gel citron")).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(text(R.string.live_skipped_for, "Gel citron")).assertIsNotEnabled()
    }

    @Test
    fun `long product label and many waiting intakes keep the title and the badge`() {
        val label = "Gel caféiné double dose framboise et citron vert avec électrolytes"
        val intakes = (1..12).map { LiveFixtures.intake(it.toLong(), it * 2, IntakeStatus.FIRED, label = label) }
        composeRule.setContent {
            FuelTheme(darkTheme = false) { LiveSessionContent(ui(intakes), 29 * min, LiveScreenActions()) }
        }
        composeRule.onNodeWithText(text(R.string.live_to_take)).assertExists()
        composeRule.onNodeWithText(text(R.string.live_waiting, 11)).assertExists()
        composeRule.onNodeWithText("−27:00").assertExists()
        assertEquals(1, lineCount(text(R.string.live_to_take)))
    }
}
