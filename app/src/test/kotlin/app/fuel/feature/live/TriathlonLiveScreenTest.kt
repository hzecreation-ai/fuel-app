package app.fuel.feature.live

import android.app.Application
import android.app.Notification
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.domain.toSegments
import app.fuel.domain.toSessionEntity
import app.fuel.feature.session.SessionFormat
import app.fuel.reminders.LiveReminder
import app.fuel.reminders.LiveSnapshot
import app.fuel.reminders.ReminderNotifications
import app.fuel.reminders.ReminderPlan
import app.fuel.reminders.SegmentTimeline
import app.fuel.testing.LiveFixtures
import app.fuel.testing.TriathlonLiveFixtures
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 085-e : écran « Séance en cours » d'un triathlon (Compose sur Robolectric) et sa notification : segment en
 * cours et minutes passées dedans, passage prévu annoncé, bouton qui nomme le sport qu'il démarre (≥ 48 dp), ni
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
            intakes = timeline.prescribed(intakes),
            timeline = timeline
        )
    }

    private fun show(ui: LiveSessionUi, now: Long, actions: LiveScreenActions = LiveScreenActions()) {
        composeRule.setContent { FuelTheme { LiveSessionContent(ui, now, actions) } }
    }

    @Test
    fun `swim - segment, minutes in it, planned passage, nothing to take, button Je pars a velo`() {
        var pressed = 0
        show(ui(), t0 + 10 * min, LiveScreenActions(onNextSegment = { pressed++ }))
        composeRule.onNodeWithText(text(R.string.live_tri_segment, "Natation", duration(10), duration(32)))
            .assertExists()
        composeRule.onNodeWithText(text(R.string.live_tri_then, "T1", duration(22))).assertExists()
        composeRule.onNodeWithText("Rien à prendre pendant la natation.").assertExists()
        composeRule.onNodeWithTag(LIVE_TRI_NEXT_TAG).performScrollTo().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Je pars à vélo").performClick()
        assertEquals(1, pressed)
    }

    @Test
    fun `swim longer than planned - still the swim, no countdown, button Je pars a velo`() {
        show(ui(), t0 + 40 * min)
        composeRule.onNodeWithText(text(R.string.live_tri_segment, "Natation", duration(40), duration(32)))
            .assertExists()
        composeRule.onAllNodesWithText(text(R.string.live_tri_then, "T1", duration(8))).assertCountEquals(0)
        composeRule.onNodeWithText("Je pars à vélo").assertExists()
    }

    @Test
    fun `bike started late - shifted bike, button Je pars courir, no cumuls, never Vélo as name`() {
        show(ui(mapOf(0 to t0, 2 to t0 + 37 * min)), t0 + 40 * min)
        composeRule.onNodeWithText(text(R.string.live_tri_segment, "Vélo", duration(3), duration(75))).assertExists()
        composeRule.onNodeWithText(text(R.string.live_tri_then, "T2", duration(72))).assertExists()
        composeRule.onNodeWithText("Je pars courir").assertExists()
        composeRule.onAllNodesWithText(text(R.string.live_tri_quiet_swim)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.live_progress_title, "0:40")).assertCountEquals(0)
        composeRule.onNodeWithText("Triathlon M").assertExists()
    }

    @Test
    fun `BUG-215 - Je pars courir shown but disabled in the first minute of the bike, enabled after`() {
        var pressed = 0
        val actions = LiveScreenActions(onNextSegment = { pressed++ })
        show(ui(mapOf(0 to t0, 2 to t0 + 36 * min)), t0 + 36 * min + 300, actions)
        composeRule.onNodeWithText("Je pars courir").assertExists().assertIsNotEnabled().performClick()
        assertEquals(0, pressed)
    }

    @Test
    fun `BUG-215 - Je pars courir enabled once the bike has lasted 1 min`() {
        var pressed = 0
        show(ui(mapOf(0 to t0, 2 to t0 + 36 * min)), t0 + 37 * min, LiveScreenActions(onNextSegment = { pressed++ }))
        composeRule.onNodeWithText("Je pars courir").assertIsEnabled().performClick()
        assertEquals(1, pressed)
    }

    @Test
    fun `run - no button`() {
        show(ui(mapOf(0 to t0, 2 to t0 + 36 * min, 4 to t0 + 113 * min)), t0 + 120 * min)
        composeRule.onNodeWithText(text(R.string.live_tri_segment, "Course", duration(7), duration(52))).assertExists()
        composeRule.onAllNodesWithTag(LIVE_TRI_NEXT_TAG).assertCountEquals(0)
        composeRule.onNodeWithTag(LIVE_TRI_SEGMENT_TAG).assertExists()
    }

    @Test
    fun `triathlon without carbs - drink to thirst on the bike, nothing to take in T1`() {
        val timeline = SegmentTimeline.of(session, segments(mapOf(0 to t0, 2 to t0 + 36 * min)))!!
        show(LiveSessionUi(loading = false, session = session, timeline = timeline), t0 + 50 * min)
        composeRule.onNodeWithText("Bois selon ta soif.").assertExists()
        assertEquals(
            R.string.live_tri_quiet_transition,
            TriathlonLiveModel.quietRes(timeline.segment(1)!!, timeline, emptyList())
        )
    }

    @Test
    fun `persistent notification - current segment and minutes in it, next intake`() {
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
            text(R.string.live_tri_notification_title, "Natation", duration(12)),
            notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        )
        val body = notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue(body, body.endsWith("Gel + boire"))
        // Natation sans appui jusqu'à sa limite (48 min), puis T1 de lui-même.
        val inT1 = ReminderNotifications.buildLive(context, snapshot, degraded = false, nowWallMs = t0 + 49 * min)
        assertEquals(
            text(R.string.live_tri_notification_title, "T1", duration(1)),
            inT1.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        )
        // Au-delà d'une heure : « 1 h 05 ».
        val bike = SegmentTimeline.of(session, segments(mapOf(0 to t0, 2 to t0 + 36 * min)))!!
        assertEquals(
            text(R.string.live_tri_notification_title, "Vélo", duration(65)),
            ReminderNotifications.liveSegmentTitle(context, bike, (36 + 65) * min + 30_000)
        )
    }

    @Test
    fun `pure model - following segment, countdown and the button sport`() {
        val timeline = SegmentTimeline.of(session, segments(mapOf(0 to t0)))!!
        val swim = TriathlonLiveModel.state(timeline, 10 * min)
        assertEquals(22 * min, swim.followingInMs)
        assertEquals(R.string.live_tri_start_bike, TriathlonLiveModel.startLabelRes(swim.next!!))
        // Natation dépassée : plus de compte à rebours (elle attend l'appui, jusqu'à la limite).
        assertNull(TriathlonLiveModel.state(timeline, 40 * min).followingInMs)
        // Vélo passé seul (sans appui) : compte à rebours jusqu'à T2, bouton « Je pars courir ».
        val bike = TriathlonLiveModel.state(timeline, 60 * min)
        assertEquals(2, bike.current.position)
        assertEquals(8 * min, bike.inSegmentMs)
        assertEquals(3, bike.following!!.position)
        assertEquals(67 * min, bike.followingInMs)
        assertEquals(R.string.live_tri_start_run, TriathlonLiveModel.startLabelRes(bike.next!!))
        assertNull(TriathlonLiveModel.quietRes(bike.current, timeline, intakes))
        assertNull(TriathlonLiveModel.state(timeline, 140 * min).next)
        // Arrondis : minutes passées à l'inférieur, minutes restantes au supérieur.
        assertEquals(22.0, TriathlonLiveModel.elapsedMinutes(22 * min + 59_000), 0.0)
        assertEquals(1.0, TriathlonLiveModel.remainingMinutes(1_000), 0.0)
        assertEquals(0.0, TriathlonLiveModel.remainingMinutes(0), 0.0)
    }

    private fun assertNoDecisionButtons() {
        composeRule.onAllNodesWithText(text(R.string.live_taken)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.live_skipped)).assertCountEquals(0)
    }

    private fun quietLine(ui: LiveSessionUi, now: Long) = text(
        R.string.live_tri_next_intake,
        ReminderPlan.formatCountdown(LiveSessionModel.countdownMs(session, ui.current!!, now)),
        ui.current!!.label
    )

    @Test
    fun `BUG-219 - swim - no Pris nor Sauté, next intake in one sober line with its countdown`() {
        val ui = ui()
        val now = t0 + 10 * min
        assertTrue(ui.quietSegment(now))
        show(ui, now)
        assertNoDecisionButtons()
        composeRule.onAllNodesWithTag(LIVE_CARD_TAG).assertCountEquals(0)
        composeRule.onNodeWithTag(LIVE_QUIET_NEXT_TAG).assertExists()
        composeRule.onNodeWithText(quietLine(ui, now)).assertExists()
        // Le bouton du sport suivant reste là, ≥ 48 dp.
        composeRule.onNodeWithTag(LIVE_TRI_NEXT_TAG).performScrollTo().assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `BUG-219 - T1 after an overlong swim - no Pris nor Sauté`() {
        val swimOnly = ui()
        val inT1 = t0 + 49 * min
        assertEquals(1, swimOnly.timeline!!.current(inT1 - t0).position)
        assertTrue(swimOnly.quietSegment(inT1))
        show(swimOnly, inT1)
        assertNoDecisionButtons()
    }

    @Test
    fun `BUG-219 - T2 with the bike intake answered - quiet, next intake is the run one`() {
        val starts = mapOf(0 to t0, 2 to t0 + 36 * min)
        val timeline = SegmentTimeline.of(session, segments(starts))!!
        val answered = listOf(intakes[0].copy(status = IntakeStatus.TAKEN), intakes[1])
        val ui = LiveSessionUi(
            loading = false,
            session = session,
            intakes = timeline.prescribed(answered),
            timeline = timeline
        )
        val t2 = timeline.segment(3)!!
        val now = t0 + t2.startMs + min
        assertEquals(3, timeline.current(now - t0).position)
        assertTrue(ui.quietSegment(now))
        show(ui, now)
        assertNoDecisionButtons()
        composeRule.onNodeWithText(quietLine(ui, now)).assertExists()
    }

    @Test
    fun `BUG-219 - bike - card and Pris Sauté unchanged, and a due intake in T2 keeps them`() {
        val bikeUi = ui(mapOf(0 to t0, 2 to t0 + 37 * min))
        val onBike = t0 + 40 * min
        assertFalse(bikeUi.quietSegment(onBike))
        show(bikeUi, onBike)
        composeRule.onNodeWithTag(LIVE_CARD_TAG).assertExists()
        composeRule.onNodeWithText(text(R.string.live_taken)).assertExists()
        composeRule.onNodeWithText(text(R.string.live_skipped)).assertExists()
        composeRule.onAllNodesWithTag(LIVE_QUIET_NEXT_TAG).assertCountEquals(0)

        // Rappel du vélo parti sans réponse au passage en T2 : la carte « À prendre » et ses boutons restent.
        val starts = mapOf(0 to t0, 2 to t0 + 36 * min)
        val timeline = SegmentTimeline.of(session, segments(starts))!!
        val fired = LiveSessionUi(
            loading = false,
            session = session,
            intakes = timeline.prescribed(listOf(intakes[0].copy(status = IntakeStatus.FIRED), intakes[1])),
            timeline = timeline
        )
        val inT2 = t0 + timeline.segment(3)!!.startMs + min
        assertFalse(fired.quietSegment(inT2))
    }

    @Test
    fun `BUG-219 - single session and ready triathlon are never quiet`() {
        assertFalse(LiveSessionUi(loading = false, session = session, intakes = intakes).quietSegment(t0 + 10 * min))
        val ready = ui().copy(session = session.copy(status = SessionStatus.PLANNED, startedAt = null))
        assertFalse(ready.quietSegment(t0))
    }

    /**
     * Recette PO du BUG-219 (QA) : la prise du vélo restée due en T2 n'est, après « Je pars courir », ni déplacée sur la
     * course ni fusionnée avec la première prise de la course (heures et nombre de prises inchangés). Depuis
     * BUG-221, elle n'est plus la carte « À prendre » pendant la course (`TriathlonDecisionRulesTest`).
     */
    @Test
    fun `QA BUG-219 - bike intake still due after Je pars courir - neither moved nor merged into the run`() {
        val starts = mapOf(0 to t0, 2 to t0 + 36 * min, 4 to t0 + 100 * min)
        val timeline = SegmentTimeline.of(session, segments(starts))!!
        val fired = listOf(intakes[0].copy(status = IntakeStatus.FIRED), intakes[1])
        val ui = LiveSessionUi(
            loading = false,
            session = session,
            intakes = timeline.prescribed(fired),
            timeline = timeline
        )
        assertEquals(4, timeline.current(101 * min).position)
        assertEquals(2, ui.intakes.size)
        val bike = ui.intakes.first { it.id == intakes[0].id }
        val run = ui.intakes.first { it.id == intakes[1].id }
        // Vélo démarré à 36 min (prévu 36) : la prise du vélo garde son heure (56 min).
        assertEquals((TriathlonLiveFixtures.BIKE_START_MIN + 20) * 60, bike.plannedOffsetSec)
        // Course démarrée à 100 min (prévue 113) : sa prise est avancée de l'écart, rien d'autre.
        assertEquals((TriathlonLiveFixtures.RUN_START_MIN + 15 - 13) * 60, run.plannedOffsetSec)
        assertEquals(IntakeStatus.PENDING, run.status)
        assertEquals(intakes[1].label, run.label)
    }
}
