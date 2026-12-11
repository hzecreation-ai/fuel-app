package app.fuel.reminders

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SegmentKind
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.testing.LiveFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 085-e (ADR 014 § 4) : axe de temps d'un triathlon en cours, avec une horloge simulée : passage automatique à
 * la durée prévue, bouton qui confirme le premier segment non confirmé (en avance, en retard), décalage des prises du
 * segment et des suivants, pauses (avant, pendant et après la confirmation).
 */
class SegmentTimelineTest {
    private val min = 60_000L
    private val t0 = 1_700_000_000_000L

    private fun sport(position: Int, sport: Sport, minutes: Int, startedAt: Long? = null) = SessionSegmentEntity(
        sessionId = 1,
        position = position,
        kind = SegmentKind.SPORT,
        sport = sport,
        durationMin = minutes,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.RACE,
        startedAt = startedAt
    )

    private fun transition(position: Int, minutes: Int, startedAt: Long? = null) = SessionSegmentEntity(
        sessionId = 1,
        position = position,
        kind = SegmentKind.TRANSITION,
        durationMin = minutes,
        startedAt = startedAt
    )

    /** Natation 32 · T1 4 · vélo 75 · T2 2 · course 52 ; [starts] : heure de début posée de chaque position. */
    private fun segments(starts: Map<Int, Long> = mapOf(0 to t0)) = listOf(
        sport(0, Sport.SWIMMING, 32, starts[0]),
        transition(1, 4, starts[1]),
        sport(2, Sport.CYCLING, 75, starts[2]),
        transition(3, 2, starts[3]),
        sport(4, Sport.RUNNING, 52, starts[4])
    )

    private fun triathlon(
        status: SessionStatus = SessionStatus.RUNNING,
        pausedAt: Long? = null,
        pausedTotalMs: Long = 0
    ): SessionEntity = LiveFixtures.session(
        status = status,
        startedAt = t0.takeIf { status != SessionStatus.PLANNED },
        pausedAt = pausedAt,
        pausedTotalMs = pausedTotalMs,
        durationMin = 165,
        intervalMin = null
    ).copy(format = SessionFormat.MULTISPORT)

    private fun bikeIntake(id: Long, minutesInBike: Int) =
        LiveFixtures.intake(id, 36 + minutesInBike).copy(segmentPosition = 2)

    private fun runIntake(id: Long, minutesInRun: Int) =
        LiveFixtures.intake(id, 113 + minutesInRun).copy(segmentPosition = 4)

    @Test
    fun `a single session has no timeline`() {
        assertNull(SegmentTimeline.of(LiveFixtures.session(), segments()))
        assertNull(SegmentTimeline.of(triathlon(), emptyList()))
    }

    @Test
    fun `planned starts are the sum of the previous durations, transitions included`() {
        val timeline = SegmentTimeline.of(triathlon(), segments())!!
        assertEquals(listOf(0L, 32 * min, 36 * min, 111 * min, 113 * min), timeline.segments.map { it.plannedStartMs })
        assertEquals(165 * min, timeline.endMs)
        // Rien confirmé hormis la natation (au départ) : aucun écart.
        assertTrue(timeline.segments.all { it.shiftMs == 0L })
        assertEquals(1, timeline.next()!!.position)
    }

    @Test
    fun `automatic passage to the next segment at its planned duration`() {
        val timeline = SegmentTimeline.of(triathlon(), segments())!!
        assertEquals(0, timeline.current(0).position)
        assertEquals(0, timeline.current(32 * min - 1).position)
        assertEquals(1, timeline.current(32 * min).position)
        assertEquals(2, timeline.current(36 * min).position)
        assertEquals(3, timeline.current(111 * min).position)
        assertEquals(4, timeline.current(113 * min).position)
        // Au-delà de la durée prévue : toujours la course.
        assertEquals(4, timeline.current(300 * min).position)
    }

    @Test
    fun `late swim - T1 confirmed 5 min late shifts the bike and the run intakes by 5 min`() {
        val timeline = SegmentTimeline.of(triathlon(), segments(mapOf(0 to t0, 1 to t0 + 37 * min)))!!
        assertEquals(37 * min, timeline.segment(1)!!.startMs)
        assertEquals(41 * min, timeline.segment(2)!!.startMs)
        assertEquals(5 * min, timeline.segment(2)!!.shiftMs)
        assertEquals(5 * min, timeline.segment(4)!!.shiftMs)
        assertEquals((36 + 20 + 5) * 60, timeline.effective(bikeIntake(1, 20)).plannedOffsetSec)
        assertEquals((113 + 15 + 5) * 60, timeline.effective(runIntake(2, 15)).plannedOffsetSec)
        // Relu après le bouton : à 36 min, la natation continuait (T1 n'a commencé qu'à 37 min).
        assertEquals(0, timeline.current(36 * min).position)
        assertEquals(170 * min, timeline.endMs)
        assertEquals(2, timeline.next()!!.position)
    }

    @Test
    fun `early swim - T1 confirmed 2 min early brings the next intakes 2 min forward`() {
        val timeline = SegmentTimeline.of(triathlon(), segments(mapOf(0 to t0, 1 to t0 + 30 * min)))!!
        assertEquals(-2 * min, timeline.segment(2)!!.shiftMs)
        assertEquals((36 + 20 - 2) * 60, timeline.effective(bikeIntake(1, 20)).plannedOffsetSec)
        assertEquals(1, timeline.current(30 * min).position)
        assertEquals(2, timeline.current(34 * min).position)
    }

    @Test
    fun `the bike confirmed after T1 sets its own shift, intakes before it are not moved`() {
        val starts = mapOf(0 to t0, 1 to t0 + 37 * min, 2 to t0 + 43 * min)
        val timeline = SegmentTimeline.of(triathlon(), segments(starts))!!
        assertEquals(7 * min, timeline.segment(2)!!.shiftMs)
        assertEquals((36 + 40 + 7) * 60, timeline.effective(bikeIntake(1, 40)).plannedOffsetSec)
        assertEquals(7 * min, timeline.segment(4)!!.shiftMs)
        assertEquals(3, timeline.next()!!.position)
    }

    @Test
    fun `a forgotten T1 - the button still confirms T1 first, never skips a segment`() {
        // Passage automatique au vélo à 36 min ; l'athlète appuie à 40 : c'est T1 qui est confirmé, puis le vélo.
        val timeline = SegmentTimeline.of(triathlon(), segments())!!
        assertEquals(2, timeline.current(40 * min).position)
        assertEquals(1, timeline.next()!!.position)
    }

    @Test
    fun `all confirmed - no more button`() {
        val starts = mapOf(0 to t0, 1 to t0 + 32 * min, 2 to t0 + 36 * min, 3 to t0 + 111 * min, 4 to t0 + 113 * min)
        assertNull(SegmentTimeline.of(triathlon(), segments(starts))!!.next())
    }

    @Test
    fun `a confirmed start never comes before the previous segment start`() {
        val timeline = SegmentTimeline.of(triathlon(), segments(mapOf(0 to t0 + 10 * min, 1 to t0 + 5 * min)))!!
        assertEquals(10 * min, timeline.segment(0)!!.startMs)
        assertEquals(10 * min, timeline.segment(1)!!.startMs)
    }

    @Test
    fun `a session not started has no confirmed segment`() {
        val timeline = SegmentTimeline.of(triathlon(SessionStatus.PLANNED), segments(mapOf(0 to t0, 1 to t0)))!!
        assertFalse(timeline.segments.any { it.confirmed })
        assertEquals(0, timeline.next()!!.position)
    }

    @Test
    fun `pause before the button - the pause is not counted as lateness`() {
        // 10 min de pause pendant la natation, T1 confirmé à 47 min d'horloge = 37 min de séance : 5 min de retard.
        val session = triathlon(pausedTotalMs = 10 * min)
        val startedAt = SegmentTimeline.startedAtFor(session, t0 + 47 * min)
        assertEquals(t0 + 47 * min, startedAt)
        val timeline = SegmentTimeline.of(session, segments(mapOf(0 to t0, 1 to startedAt)))!!
        assertEquals(37 * min, timeline.segment(1)!!.startMs)
        assertEquals(5 * min, timeline.segment(2)!!.shiftMs)
    }

    @Test
    fun `button pressed during a pause - start at the session time of the pause, shifted at resume`() {
        // Pause à 37 min de séance (t0 + 37), bouton à t0 + 40 : le début retenu est le temps de séance figé (37 min).
        val paused = triathlon(SessionStatus.PAUSED, pausedAt = t0 + 37 * min)
        val startedAt = SegmentTimeline.startedAtFor(paused, t0 + 40 * min)
        assertEquals(t0 + 37 * min, startedAt)
        val during = SegmentTimeline.of(paused, segments(mapOf(0 to t0, 1 to startedAt)))!!
        assertEquals(37 * min, during.segment(1)!!.startMs)
        // Reprise à t0 + 45 : pause de 8 min ; le début est décalé de la pause (shiftSegmentStarts), même temps de séance.
        val resumed = triathlon(pausedTotalMs = 8 * min)
        val timeline = SegmentTimeline.of(resumed, segments(mapOf(0 to t0 + 8 * min, 1 to startedAt + 8 * min)))!!
        assertEquals(0L, timeline.segment(0)!!.startMs)
        assertEquals(37 * min, timeline.segment(1)!!.startMs)
        assertEquals(5 * min, timeline.segment(2)!!.shiftMs)
    }

    @Test
    fun `pause after the button - shifting the confirmed starts keeps the segment boundaries`() {
        val before = SegmentTimeline.of(triathlon(), segments(mapOf(0 to t0, 1 to t0 + 37 * min)))!!
        // Pause de 12 min plus tard, pendant le vélo : à la reprise, les débuts confirmés sont décalés de 12 min.
        val after = SegmentTimeline.of(
            triathlon(pausedTotalMs = 12 * min),
            segments(mapOf(0 to t0 + 12 * min, 1 to t0 + 49 * min))
        )!!
        assertEquals(before.segments.map { it.startMs }, after.segments.map { it.startMs })
        assertEquals(
            before.effective(bikeIntake(1, 40)).plannedOffsetSec,
            after.effective(bikeIntake(1, 40)).plannedOffsetSec
        )
    }

    @Test
    fun `an intake without segment position follows the segment of its planned time`() {
        val timeline = SegmentTimeline.of(triathlon(), segments(mapOf(0 to t0, 1 to t0 + 37 * min)))!!
        val loose = LiveFixtures.intake(9, 36 + 30)
        assertEquals(2, timeline.segmentOf(loose).position)
        assertEquals((36 + 30 + 5) * 60, timeline.effective(loose).plannedOffsetSec)
    }

    @Test
    fun `reminders during effort are read by segment`() {
        val timeline = SegmentTimeline.of(triathlon(), segments())!!
        assertEquals(listOf(false, false, true, false, true), timeline.segments.map { it.remindersDuringEffort })
    }
}
