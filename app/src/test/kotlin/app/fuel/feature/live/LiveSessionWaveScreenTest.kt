package app.fuel.feature.live

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import app.fuel.R
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 068 : frise ondulée (description) et cumuls avec badge d'état, mode « prête » sans « 0 / 0 g OK ». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1300dp")
class LiveSessionWaveScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val min = 60_000L

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun plural(id: Int, count: Int, vararg args: Any) =
        RuntimeEnvironment.getApplication().resources.getQuantityString(id, count, *args)

    /** Six prises toutes les 20 min : les [taken] premières faites, la 2e sautée si [skipSecond]. */
    private fun intakes(taken: Int, skipSecond: Boolean = false): List<ScheduledIntakeEntity> = (1..6).map { i ->
        val status = when {
            skipSecond && i == 2 -> IntakeStatus.SKIPPED
            i <= taken -> IntakeStatus.TAKEN
            else -> IntakeStatus.PENDING
        }
        LiveFixtures.intake(i.toLong(), 20 * i, status).copy(sodiumMg = 100.0)
    }

    private fun ui(status: SessionStatus, intakes: List<ScheduledIntakeEntity>) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(
            status = status,
            startedAt = if (status == SessionStatus.PLANNED) null else 0,
            pausedAt = if (status == SessionStatus.PAUSED) 70 * min else null
        ),
        intakes = intakes
    )

    private fun show(ui: LiveSessionUi, now: Long) {
        composeRule.setContent { FuelTheme { LiveSessionContent(ui, now, LiveScreenActions()) } }
    }

    private fun description(done: Int, total: Int, next: String) =
        text(R.string.live_timeline_next, plural(R.plurals.live_timeline_done, done, done, total), next)

    @Test
    fun `the timeline is described in one sentence, one pearl per intake (CA1)`() {
        show(ui(SessionStatus.RUNNING, intakes(taken = 3)), now = 72 * min)

        composeRule.onNodeWithContentDescription(description(3, 6, "1:20")).assertExists()
        composeRule.onNodeWithContentDescription("3 prises faites sur 6, prochaine à 1:20").assertExists()
    }

    @Test
    fun `skipped intakes do not count as done, pause keeps the description (CA4)`() {
        show(ui(SessionStatus.PAUSED, intakes(taken = 3, skipSecond = true)), now = 80 * min)

        composeRule.onNodeWithContentDescription(description(2, 6, "1:20")).assertExists()
    }

    @Test
    fun `after the last intake the description has no next intake`() {
        show(ui(SessionStatus.RUNNING, intakes(taken = 6)), now = 119 * min)

        composeRule.onNodeWithContentDescription(plural(R.plurals.live_timeline_done, 6, 6, 6)).assertExists()
    }

    @Test
    fun `each cumul line states its word next to its badge (CA3)`() {
        // À 1:12 : 75 g pour une cible de 72 g ⇒ OK ; sodium 300 mg pour 480 mg (tolérance 133 mg) ⇒ en retard.
        show(ui(SessionStatus.RUNNING, intakes(taken = 3)), now = 72 * min)

        composeRule.onNodeWithContentDescription("Glucides, 75 / 72 g, ${text(R.string.live_state_ok)}")
            .assertExists()
        composeRule.onNodeWithContentDescription("Sodium, 300 / 480 mg, ${text(R.string.live_state_behind)}")
            .assertExists()
        composeRule.onNodeWithContentDescription("Eau, ${text(R.string.live_by_thirst)}").assertExists()
    }

    @Test
    fun `ready mode shows the session target, never 0 of 0 OK`() {
        show(ui(SessionStatus.PLANNED, intakes(taken = 0)), now = 0)

        composeRule.onNodeWithText(text(R.string.live_target_title)).assertExists()
        composeRule.onNodeWithContentDescription("Glucides, 60 g/h").assertExists()
        composeRule.onNodeWithContentDescription("Sodium, 400 mg/h").assertExists()
        composeRule.onNodeWithContentDescription("Eau, ${text(R.string.live_by_thirst)}").assertExists()
        composeRule.onAllNodesWithContentDescription(text(R.string.live_state_ok), substring = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.live_progress_title, "0:00")).assertCountEquals(0)
        composeRule.onNodeWithContentDescription(description(0, 6, "0:20")).assertExists()
    }
}
