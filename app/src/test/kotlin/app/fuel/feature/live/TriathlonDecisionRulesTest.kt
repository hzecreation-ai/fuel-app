package app.fuel.feature.live

import android.app.Application
import android.app.Notification
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import app.fuel.R
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.domain.toSegments
import app.fuel.domain.toSessionEntity
import app.fuel.reminders.LiveReminder
import app.fuel.reminders.LiveSnapshot
import app.fuel.reminders.NotificationActionReceiver
import app.fuel.reminders.ReminderNotifications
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * BUG-221 et BUG-222 : prise courante et actions « Pris » / « Sauté » d'un triathlon en cours, à l'écran et dans la
 * notification de séance en cours (Compose et notification sur Robolectric).
 *
 * - BUG-221 : une prise du vélo restée sans réponse cesse d'être la prise « À prendre » dès que la course a commencé
 *   (« Je pars courir » ou passage automatique) ; elle le reste en T2 (BUG-219). Ni reportée, ni fusionnée.
 * - BUG-222 : la notification suit la règle de l'écran (BUG-219) : ni « Pris » ni « Sauté » en natation, T1 et T2 tant
 *   que rien n'est dû ; « Pause » reste.
 *
 * Séance simple inchangée.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1300dp")
class TriathlonDecisionRulesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val min = 60_000L
    private val t0 = 1_700_000_000_000L
    private val calculation = TriathlonLiveFixtures.calculation()

    private val session = calculation.toSessionEntity(0L, WeatherSource.NONE)
        .copy(id = 1, status = SessionStatus.RUNNING, startedAt = t0)

    private fun segments(starts: Map<Int, Long>) =
        calculation.toSegments(emptyMap()).map { it.copy(sessionId = 1, startedAt = starts[it.position]) }

    private val bikeMin = TriathlonLiveFixtures.BIKE_START_MIN + 20
    private val runMin = TriathlonLiveFixtures.RUN_START_MIN + 15

    private fun intakes(bike: IntakeStatus = IntakeStatus.PENDING) = listOf(
        LiveFixtures.intake(1, bikeMin, bike, label = "Gel vélo").copy(segmentPosition = 2),
        LiveFixtures.intake(2, runMin, label = "Gel course").copy(segmentPosition = 4)
    )

    /** Vélo au bouton à 36 min (à l'heure) ; course au bouton à 100 min (prévue à 113) : sa prise passe à 115 min. */
    private val runAt100 = mapOf(0 to t0, 2 to t0 + 36 * min, 4 to t0 + 100 * min)
    private val bikeAt36 = mapOf(0 to t0, 2 to t0 + 36 * min)

    private fun ui(starts: Map<Int, Long>, intakes: List<ScheduledIntakeEntity>): LiveSessionUi {
        val timeline = SegmentTimeline.of(session, segments(starts))!!
        return LiveSessionUi(
            loading = false,
            session = session,
            intakes = timeline.prescribed(intakes),
            timeline = timeline
        )
    }

    private fun snapshot(
        starts: Map<Int, Long>,
        intakes: List<ScheduledIntakeEntity>,
        session: SessionEntity = this.session
    ): LiveSnapshot {
        val timeline = SegmentTimeline.of(session, segments(starts))!!
        val prescribed = timeline.prescribed(intakes)
        val reminders = prescribed.map { LiveReminder("i${it.id}", it.id, it.plannedOffsetSec, it.label, "25 g") }
        return LiveSnapshot(session, reminders, prescribed, segments(starts))
    }

    private fun show(ui: LiveSessionUi, now: Long) {
        composeRule.setContent { FuelTheme { LiveSessionContent(ui, now, LiveScreenActions()) } }
    }

    private fun Notification.actionTitles() = actions.orEmpty().map { it.title.toString() }

    /** Prise visée par l'action « Pris » de la notification. */
    private fun Notification.takenIntakeId(): Long {
        val taken = actions.first { it.title.toString() == context.getString(R.string.action_taken) }
        return shadowOf(taken.actionIntent).savedIntent.getLongExtra(NotificationActionReceiver.EXTRA_INTAKE_ID, -1)
    }

    private val pris get() = context.getString(R.string.action_taken)
    private val saute get() = context.getString(R.string.action_skipped)
    private val pause get() = context.getString(R.string.live_action_pause)

    // --- BUG-221 : écran ---

    @Test
    fun `BUG-221 - after Je pars courir the screen shows the run intake, never the bike one left unanswered`() {
        val ui = ui(runAt100, intakes(bike = IntakeStatus.FIRED))
        // 101 min : la course a commencé, sa prise (115 min) est à venir.
        show(ui, t0 + 101 * min)
        composeRule.onNodeWithTag(LIVE_CARD_TAG).assertExists()
        composeRule.onAllNodesWithTag(LIVE_CARD_DUE_TAG).assertCountEquals(0)
        composeRule.onNodeWithText("Gel course").assertExists()
        composeRule.onAllNodesWithText("Gel vélo").assertCountEquals(0)
    }

    @Test
    fun `BUG-221 - in the run, the run intake is due at its time, not hidden by the bike one`() {
        val ui = ui(runAt100, intakes(bike = IntakeStatus.FIRED))
        // 125 min : la prise de la course (115 min) est due depuis 10 min.
        show(ui, t0 + 125 * min)
        composeRule.onNodeWithTag(LIVE_CARD_DUE_TAG).assertExists()
        composeRule.onNodeWithText("Gel course").assertExists()
        composeRule.onAllNodesWithText("Gel vélo").assertCountEquals(0)
        // Pas de « +1 en attente » pour la prise du vélo : on ne la compense pas en course.
        composeRule.onAllNodesWithText(context.getString(R.string.live_waiting, 1)).assertCountEquals(0)
    }

    @Test
    fun `BUG-221 - automatic passage to the run - the run intake replaces the bike one`() {
        // Vélo au bouton, sans « Je pars courir » : passage seul à la limite (+ 50 %), puis T2, puis la course.
        val timeline = SegmentTimeline.of(session, segments(bikeAt36))!!
        val runStart = timeline.segment(4)!!.startMs
        val ui = ui(bikeAt36, intakes(bike = IntakeStatus.FIRED))
        show(ui, t0 + runStart + min)
        composeRule.onNodeWithText("Gel course").assertExists()
        composeRule.onAllNodesWithText("Gel vélo").assertCountEquals(0)
    }

    @Test
    fun `BUG-221 - T2 keeps the bike intake due (BUG-219 choice), with Pris and Sauté`() {
        val timeline = SegmentTimeline.of(session, segments(bikeAt36))!!
        val inT2 = t0 + timeline.segment(3)!!.startMs + min
        show(ui(bikeAt36, intakes(bike = IntakeStatus.FIRED)), inT2)
        composeRule.onNodeWithTag(LIVE_CARD_DUE_TAG).assertExists()
        composeRule.onNodeWithText("Gel vélo").assertExists()
        composeRule.onNodeWithText(context.getString(R.string.live_taken)).assertExists()
    }

    // --- BUG-221 : notification ---

    @Test
    fun `BUG-221 - notification in the run - next intake and Pris target the run intake`() {
        val notification = ReminderNotifications.buildLive(
            context,
            snapshot(runAt100, intakes(bike = IntakeStatus.FIRED)),
            degraded = false,
            nowWallMs = t0 + 101 * min
        )
        val body = notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue(body, body.endsWith("Gel course"))
        assertEquals(listOf(pris, saute, pause), notification.actionTitles())
        assertEquals(2L, notification.takenIntakeId())
    }

    @Test
    fun `BUG-221 - notification in T2 - the bike intake left unanswered stays the one to answer`() {
        val timeline = SegmentTimeline.of(session, segments(bikeAt36))!!
        val notification = ReminderNotifications.buildLive(
            context,
            snapshot(bikeAt36, intakes(bike = IntakeStatus.FIRED)),
            degraded = false,
            nowWallMs = t0 + timeline.segment(3)!!.startMs + min
        )
        assertEquals(listOf(pris, saute, pause), notification.actionTitles())
        assertEquals(1L, notification.takenIntakeId())
    }

    // --- BUG-222 : actions de la notification ---

    @Test
    fun `BUG-222 - notification in the swim - Pause only, no Pris nor Sauté`() {
        val notification = ReminderNotifications.buildLive(
            context,
            snapshot(mapOf(0 to t0), intakes()),
            degraded = false,
            nowWallMs = t0 + 12 * min
        )
        assertEquals(listOf(pause), notification.actionTitles())
    }

    @Test
    fun `BUG-222 - notification in T1 after an overlong swim - Pause only`() {
        // Natation sans appui jusqu'à sa limite (48 min), puis T1 de lui-même.
        val notification = ReminderNotifications.buildLive(
            context,
            snapshot(mapOf(0 to t0), intakes()),
            degraded = false,
            nowWallMs = t0 + 49 * min
        )
        assertEquals(listOf(pause), notification.actionTitles())
    }

    @Test
    fun `BUG-222 - notification on the bike - Pris, Sauté and Pause unchanged`() {
        val notification = ReminderNotifications.buildLive(
            context,
            snapshot(mapOf(0 to t0, 2 to t0 + 37 * min), intakes()),
            degraded = false,
            nowWallMs = t0 + 40 * min
        )
        assertEquals(listOf(pris, saute, pause), notification.actionTitles())
        assertEquals(1L, notification.takenIntakeId())
    }

    @Test
    fun `BUG-222 - notification in T2 with the bike intake answered - Pause only`() {
        val timeline = SegmentTimeline.of(session, segments(bikeAt36))!!
        val notification = ReminderNotifications.buildLive(
            context,
            snapshot(bikeAt36, intakes(bike = IntakeStatus.TAKEN)),
            degraded = false,
            nowWallMs = t0 + timeline.segment(3)!!.startMs + min
        )
        assertEquals(listOf(pause), notification.actionTitles())
    }

    @Test
    fun `BUG-222 - notification paused in the swim - Reprendre only`() {
        val paused = session.copy(status = SessionStatus.PAUSED, pausedAt = t0 + 10 * min)
        val notification = ReminderNotifications.buildLive(
            context,
            snapshot(mapOf(0 to t0), intakes(), paused),
            degraded = false,
            nowWallMs = t0 + 12 * min
        )
        assertEquals(listOf(context.getString(R.string.live_action_resume)), notification.actionTitles())
    }

    // --- Non-régression : séance simple ---

    @Test
    fun `single session - notification keeps Pris, Sauté and Pause on the oldest unanswered intake`() {
        val simple = LiveFixtures.session(startedAt = t0)
        val intakes = listOf(
            LiveFixtures.intake(1, 20, IntakeStatus.FIRED),
            LiveFixtures.intake(2, 40)
        )
        val reminders = intakes.map { LiveReminder("i${it.id}", it.id, it.plannedOffsetSec, it.label, "25 g") }
        val notification = ReminderNotifications.buildLive(
            context,
            LiveSnapshot(simple, reminders, intakes),
            degraded = false,
            nowWallMs = t0 + 45 * min
        )
        assertEquals(listOf(pris, saute, pause), notification.actionTitles())
        assertEquals(1L, notification.takenIntakeId())
    }

    @Test
    fun `single session - screen keeps the oldest unanswered intake and its +1 en attente`() {
        val simple = LiveFixtures.session(startedAt = t0)
        val ui = LiveSessionUi(
            loading = false,
            session = simple,
            intakes = listOf(
                LiveFixtures.intake(1, 20, IntakeStatus.FIRED, label = "Gel A"),
                LiveFixtures.intake(2, 40, IntakeStatus.FIRED, label = "Gel B")
            )
        )
        show(ui, t0 + 45 * min)
        composeRule.onNodeWithTag(LIVE_CARD_DUE_TAG).assertExists()
        composeRule.onNodeWithText("Gel A").assertExists()
        composeRule.onNodeWithText(context.getString(R.string.live_waiting, 1)).assertExists()
    }

    // --- Règles pures (SegmentTimeline, LiveSessionUi) ---

    @Test
    fun `pure - a bike intake is passed once the run has started, never in T2 nor before`() {
        val auto = SegmentTimeline.of(session, segments(bikeAt36))!!
        val bike = auto.prescribed(intakes(bike = IntakeStatus.FIRED)).first { it.id == 1L }
        val run = auto.prescribed(intakes()).first { it.id == 2L }
        val runStart = auto.segment(4)!!.startMs
        assertFalse(auto.isPassed(bike, 0))
        assertFalse(auto.isPassed(bike, 60 * min))
        assertFalse("T2 : encore due", auto.isPassed(bike, auto.segment(3)!!.startMs + min))
        assertTrue("passage automatique à la course", auto.isPassed(bike, runStart))
        assertFalse("la course est le dernier sport", auto.isPassed(run, runStart + 60 * min))
        val pressed = SegmentTimeline.of(session, segments(runAt100))!!
        assertFalse(pressed.isPassed(bike, 100 * min - 1))
        assertTrue("« Je pars courir »", pressed.isPassed(bike, 100 * min))
    }

    @Test
    fun `pure - current intake and waiting count of a triathlon, by time`() {
        val ui = ui(runAt100, intakes(bike = IntakeStatus.FIRED))
        val inT2 = ui(bikeAt36, intakes(bike = IntakeStatus.FIRED))
        val t2 = t0 + inT2.timeline!!.segment(3)!!.startMs + min
        assertEquals(1L, inT2.currentAt(t2)?.id)
        assertEquals(IntakeCardState.DUE, inT2.cardState(t2))
        assertEquals(2L, ui.currentAt(t0 + 101 * min)?.id)
        assertEquals(IntakeCardState.UPCOMING, ui.cardState(t0 + 101 * min))
        assertEquals(IntakeCardState.DUE, ui.cardState(t0 + 125 * min))
        assertEquals(0, ui.unansweredAt(t0 + 125 * min))
        // L'état enregistré ne change pas : la prise du vélo reste notifiée, à son heure (56 min).
        val bike = ui.intakes.first { it.id == 1L }
        assertEquals(IntakeStatus.FIRED, bike.status)
        assertEquals(bikeMin * 60, bike.plannedOffsetSec)
        // Tout est répondu : plus de prise courante.
        val done = ui(runAt100, intakes(bike = IntakeStatus.FIRED).map { it.copy(status = IntakeStatus.TAKEN) })
        assertNull(done.currentAt(t0 + 101 * min))
    }

    @Test
    fun `pure - quiet segment rule shared by the screen and the notification`() {
        val swim = SegmentTimeline.of(session, segments(mapOf(0 to t0)))!!
        val pending = swim.prescribed(intakes())
        assertTrue(swim.quiet(12 * min, swim.currentIntake(pending, 12 * min)))
        assertTrue("rien à prendre", swim.quiet(12 * min, null))
        val bike = SegmentTimeline.of(session, segments(bikeAt36))!!
        assertFalse(bike.quiet(40 * min, bike.currentIntake(bike.prescribed(intakes()), 40 * min)))
        val t2 = bike.segment(3)!!.startMs + min
        val fired = bike.prescribed(intakes(bike = IntakeStatus.FIRED))
        assertFalse("prise due en T2", bike.quiet(t2, bike.currentIntake(fired, t2)))
        val answered = bike.prescribed(intakes(bike = IntakeStatus.TAKEN))
        assertTrue(bike.quiet(t2, bike.currentIntake(answered, t2)))
    }

    @Test
    fun `single session - currentAt and unansweredAt are the time-free current and unanswered`() {
        val ui = LiveSessionUi(
            loading = false,
            session = LiveFixtures.session(startedAt = t0),
            intakes = listOf(
                LiveFixtures.intake(1, 20, IntakeStatus.FIRED),
                LiveFixtures.intake(2, 40, IntakeStatus.FIRED),
                LiveFixtures.intake(3, 60)
            )
        )
        for (now in listOf(t0, t0 + 45 * min, t0 + 200 * min)) {
            assertEquals(ui.current, ui.currentAt(now))
            assertEquals(ui.unanswered, ui.unansweredAt(now))
            assertFalse(ui.quietSegment(now))
        }
        assertEquals(1L, ui.currentAt(t0 + 45 * min)?.id)
        assertEquals(1, ui.unansweredAt(t0 + 45 * min))
    }

    // --- QA BUG-221 / BUG-222 (revue + QA du 11/12/2026) ---

    @Test
    fun `QA BUG-221 - paused in the run - Pris of the notification still targets the run intake, Reprendre stays`() {
        // Pause à 101 min (course au bouton à 100), pas encore reprise : temps de séance figé à 101 min.
        val paused = session.copy(status = SessionStatus.PAUSED, pausedAt = t0 + 101 * min)
        val snapshot = snapshot(runAt100, intakes(bike = IntakeStatus.FIRED), paused)
        val notification = ReminderNotifications.buildLive(context, snapshot, degraded = false, t0 + 130 * min)
        assertEquals(listOf(pris, saute, context.getString(R.string.live_action_resume)), notification.actionTitles())
        assertEquals(2L, notification.takenIntakeId())
        val ui = ui(runAt100, intakes(bike = IntakeStatus.FIRED)).copy(session = paused)
        assertEquals(2L, ui.currentAt(t0 + 130 * min)?.id)
        assertEquals(0, ui.unansweredAt(t0 + 130 * min))
    }

    @Test
    fun `QA BUG-222 - paused in T2 with the bike intake due - Pris targets the bike intake`() {
        val auto = SegmentTimeline.of(session, segments(bikeAt36))!!
        val t2 = t0 + auto.segment(3)!!.startMs + min
        val paused = session.copy(status = SessionStatus.PAUSED, pausedAt = t2)
        val snapshot = snapshot(bikeAt36, intakes(bike = IntakeStatus.FIRED), paused)
        val notification = ReminderNotifications.buildLive(context, snapshot, degraded = false, t2 + 10 * min)
        assertEquals(listOf(pris, saute, context.getString(R.string.live_action_resume)), notification.actionTitles())
        assertEquals(1L, notification.takenIntakeId())
    }

    @Test
    fun `QA BUG-221 - timeline in the run - the next pearl is the run intake, the bike one keeps its status`() {
        val ui = ui(runAt100, intakes(bike = IntakeStatus.FIRED))
        val now = t0 + 101 * min
        val state = WavyTimelineModel.of(ui.session!!, ui.intakes, now, ui.currentAt(now))
        assertEquals(ui.intakes.first { it.id == 2L }.plannedOffsetSec, state.nextOffsetSec)
        assertEquals(2, state.total)
        assertEquals(0, state.done)
        // La perle de la course est la prise en cours ; celle du vélo, notifiée sans réponse, garde l'aspect d'une prise
        // notifiée (règle de la frise du ticket 068, comme en séance simple) : constat de la QA, à trancher au besoin.
        assertEquals(listOf(PearlKind.CURRENT, PearlKind.CURRENT), state.pearls.map { it.kind })
    }
}
