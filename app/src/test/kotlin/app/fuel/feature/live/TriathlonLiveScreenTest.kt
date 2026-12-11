package app.fuel.feature.live

import android.app.Application
import android.app.Notification
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.domain.toSegments
import app.fuel.domain.toSessionEntity
import app.fuel.feature.session.SessionFormat
import app.fuel.reminders.LiveReminder
import app.fuel.reminders.LiveSnapshot
import app.fuel.reminders.ReminderNotifications
import app.fuel.reminders.SegmentTimeline
import app.fuel.testing.LiveFixtures
import app.fuel.testing.TriathlonLiveFixtures
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 085-e : écran « Séance en cours » d'un triathlon (Compose sur Robolectric) et sa notification : segment en
 * cours et temps passé dedans, passage automatique annoncé, bouton qui nomme le segment qu'il démarre (≥ 48 dp), ni
 * cumuls « réalisé / cible » ni nom « Vélo » ; séance simple inchangée (tests existants).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1300dp")
class TriathlonLiveScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val min = 60_000L
    private val t0 = 1_700_000_000_000L
    private val calculation = TriathlonLiveFixtures.calculation()

    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private fun duration(minutes: Int) = SessionFormat.duration(context.resources, minutes.toDouble())

    private val session = calculation.toSessionEntity(0L, WeatherSource.NONE)
        .copy(id = 1, status = SessionStatus.RUNNING, startedAt = t0)

    private fun segments(starts: Map<Int, Long>) =
        calculation.toSegments(emptyMap()).map { it.copy(sessionId = 1, startedAt = starts[it.position]) }

    private val intakes = listOf(
        LiveFixtures.intake(1, TriathlonLiveFixtures.BIKE_START_MIN + 20).copy(segmentPosition = 2),
        LiveFixtures.intake(2, TriathlonLiveFixtures.RUN_START_MIN + 15).copy(segmentPosition = 4)
    )

    private fun ui(starts: Map<Int, Long> = mapOf(0 to t0)): LiveSessionUi {
        val timeline = SegmentTimeline.of(session, segments(starts))!!
        return LiveSessionUi(
            loading = false,
            session = session,
            intakes = timeline.effective(intakes),
            timeline = timeline
        )
    }

    private fun show(ui: LiveSessionUi, now: Long, actions: LiveScreenActions = LiveScreenActions()) {
        composeRule.setContent { FuelTheme { LiveSessionContent(ui, now, actions) } }
    }

    @Test
    fun `swim - segment, time in it, next passage, no reminder, button names T1`() {
        var pressed = 0
        show(ui(), t0 + 10 * min, LiveScreenActions(onNextSegment = { pressed++ }))
        composeRule.onNodeWithText(text(R.string.live_tri_segment, "Natation", "0:10", duration(32))).assertExists()
        composeRule.onNodeWithText(text(R.string.live_tri_then, "T1", "0:22")).assertExists()
        composeRule.onNodeWithText(text(R.string.live_tri_quiet_swim)).assertExists()
        composeRule.onNodeWithTag(LIVE_TRI_NEXT_TAG).performScrollTo().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(text(R.string.live_tri_start_t1)).performClick()
        assertEquals(1, pressed)
    }

    @Test
    fun `bike after a late T1 - shifted bike, button names the bike, no cumuls, never Vélo as name`() {
        show(ui(mapOf(0 to t0, 1 to t0 + 33 * min)), t0 + 40 * min)
        // T1 confirmé à 33 min : vélo à 37 min (prévu 36).
        composeRule.onNodeWithText(text(R.string.live_tri_segment, "Vélo", "0:03", duration(75))).assertExists()
        composeRule.onNodeWithText(text(R.string.live_tri_start_bike)).assertExists()
        composeRule.onAllNodesWithText(text(R.string.live_tri_quiet_swim)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.live_progress_title, "0:40")).assertCountEquals(0)
        composeRule.onNodeWithText("Triathlon M").assertExists()
    }

    @Test
    fun `all segments confirmed - no button`() {
        val all = mapOf(0 to t0, 1 to t0 + 32 * min, 2 to t0 + 36 * min, 3 to t0 + 111 * min, 4 to t0 + 113 * min)
        show(ui(all), t0 + 120 * min)
        composeRule.onNodeWithText(text(R.string.live_tri_segment, "Course", "0:07", duration(52))).assertExists()
        composeRule.onAllNodesWithText(text(R.string.live_tri_start_run)).assertCountEquals(0)
        composeRule.onNodeWithTag(LIVE_TRI_SEGMENT_TAG).assertExists()
    }

    @Test
    fun `persistent notification - current segment and time in it, next intake`() {
        val timeline = SegmentTimeline.of(session, segments(mapOf(0 to t0)))!!
        val snapshot = LiveSnapshot(
            session,
            listOf(LiveReminder("i1", 1, (TriathlonLiveFixtures.BIKE_START_MIN + 20) * 60, "Gel + boire", "25 g")),
            timeline.effective(intakes),
            segments(mapOf(0 to t0))
        )
        val notification = ReminderNotifications.buildLive(
            context,
            snapshot,
            degraded = false,
            nowWallMs =
                t0 + 12 * min
        )
        assertEquals(
            text(R.string.live_tri_notification_title, "Natation", "0:12"),
            notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        )
        val body = notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue(body, body.endsWith("Gel + boire"))
        // En T1 : le titre suit le passage automatique.
        val inT1 = ReminderNotifications.buildLive(context, snapshot, degraded = false, nowWallMs = t0 + 33 * min)
        assertEquals(
            text(R.string.live_tri_notification_title, "T1", "0:01"),
            inT1.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        )
    }

    @Test
    fun `pure model - following segment and the button segment`() {
        val timeline = SegmentTimeline.of(session, segments(mapOf(0 to t0)))!!
        val state = TriathlonLiveModel.state(timeline, 40 * min)
        assertEquals(2, state.current.position)
        assertEquals(4 * min, state.inSegmentMs)
        assertEquals(3, state.following!!.position)
        assertEquals(71 * min, state.followingInMs)
        assertEquals(1, state.next!!.position)
        assertEquals(R.string.live_tri_start_t1, TriathlonLiveModel.startLabelRes(state.next!!))
        assertEquals(null, TriathlonLiveModel.quietRes(state.current))
        assertEquals(R.string.live_tri_quiet_transition, TriathlonLiveModel.quietRes(timeline.segment(1)!!))
    }
}
