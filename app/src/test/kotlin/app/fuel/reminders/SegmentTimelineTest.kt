package app.fuel.reminders

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.IntakeStatus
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
 * Ticket 085-e (ADR 014 § 4 amendé par les décisions du porteur du 11/12/2026) : axe de temps d'un triathlon en cours,
 * avec une horloge simulée : un appui par sport (« Je pars à vélo », « Je pars courir ») en avance ou en retard, sport
 * démarré par l'athlète qui attend son appui jusqu'à + 50 %, passage automatique des transitions et des sports non
 * démarrés, décalage des prises, pauses (avant l'appui, pendant l'attente, appui en pause, après l'appui).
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

    private fun timeline(starts: Map<Int, Long> = mapOf(0 to t0), session: SessionEntity = triathlon()) =
        SegmentTimeline.of(session, segments(starts))!!

    private fun bikeIntake(id: Long, minutesInBike: Int, status: IntakeStatus = IntakeStatus.PENDING) =
        LiveFixtures.intake(id, 36 + minutesInBike, status).copy(segmentPosition = 2)

    private fun runIntake(id: Long, minutesInRun: Int) =
        LiveFixtures.intake(id, 113 + minutesInRun).copy(segmentPosition = 4)

    private fun SegmentTimeline.starts() = segments.map { it.startMs / min.toDouble() }

    @Test
    fun `a single session has no timeline`() {
        assertNull(SegmentTimeline.of(LiveFixtures.session(), segments()))
        assertNull(SegmentTimeline.of(triathlon(), emptyList()))
    }

    @Test
    fun `the overrun limit of a sport started by the athlete is 50 percent, in one named constant`() {
        assertEquals(0.5, SegmentTimeline.SPORT_OVERRUN_LIMIT, 0.0)
        // Natation de 32 min démarrée au départ : elle ne passe seule à T1 qu'à 32 × 1,5 = 48 min.
        assertEquals(48 * min, timeline().segment(0)!!.endMs)
    }

    @Test
    fun `not started - planned starts, nothing confirmed or held, no margin`() {
        val timeline = timeline(mapOf(0 to t0, 2 to t0), triathlon(SessionStatus.PLANNED))
        assertEquals(listOf(0L, 32 * min, 36 * min, 111 * min, 113 * min), timeline.segments.map { it.plannedStartMs })
        assertEquals(timeline.segments.map { it.plannedStartMs }, timeline.segments.map { it.startMs })
        assertFalse(timeline.segments.any { it.confirmed || it.held })
        assertEquals(165 * min, timeline.endMs)
    }

    @Test
    fun `no button at all - the swim waits until its limit, then everything passes automatically`() {
        val timeline = timeline()
        assertTrue(timeline.segment(0)!!.held)
        // Natation 0–48 (limite), T1 48–52, vélo 52–127 (passé seul : à sa durée prévue), T2 127–129, course 129–181.
        assertEquals(listOf(0.0, 48.0, 52.0, 127.0, 129.0), timeline.starts())
        assertEquals(181 * min, timeline.endMs)
        assertEquals(0, timeline.current(40 * min).position)
        assertEquals(1, timeline.current(48 * min).position)
        assertEquals(2, timeline.current(52 * min).position)
        assertFalse(timeline.segment(2)!!.held)
        assertEquals(3, timeline.current(127 * min).position)
        assertEquals(4, timeline.current(300 * min).position)
        // Prises du vélo et de la course décalées de la marge de la natation, jamais pendant qu'on nage.
        assertEquals((36 + 20 + 16) * 60, timeline.effective(bikeIntake(1, 20)).plannedOffsetSec)
        assertEquals((113 + 15 + 16) * 60, timeline.effective(runIntake(2, 15)).plannedOffsetSec)
    }

    @Test
    fun `the button names the next sport - bike during the swim and T1, run during the bike and T2, none in the run`() {
        val timeline = timeline()
        assertEquals(2, timeline.next(0)!!.position)
        assertEquals(2, timeline.next(50 * min)!!.position)
        // Vélo passé seul (limite de la natation atteinte sans appui) : le bouton dit « Je pars courir ».
        assertEquals(4, timeline.next(60 * min)!!.position)
        assertEquals(4, timeline.next(128 * min)!!.position)
        assertNull(timeline.next(130 * min))
    }

    @Test
    fun `BUG-215 - the button starts nothing in the first minute of a sport started by the athlete`() {
        assertEquals(60_000L, SegmentTimeline.MIN_SPORT_BEFORE_NEXT_MS)
        // Vélo démarré au bouton à 36 min : « Je pars courir » affiché, mais sans effet pendant 1 min.
        val bike = timeline(mapOf(0 to t0, 2 to t0 + 36 * min))
        assertEquals(4, bike.next(36 * min + 300)!!.position)
        assertNull(bike.startable(36 * min + 300))
        assertNull(bike.startable(37 * min - 1))
        assertEquals(4, bike.startable(37 * min)!!.position)
        // Natation démarrée par « Démarrer la séance » : même délai pour « Je pars à vélo ».
        val swim = timeline()
        assertNull(swim.startable(300))
        assertEquals(2, swim.startable(min)!!.position)
        // Pendant T1 (passée seule) ou un vélo passé seul, rien à protéger : l'appui compte tout de suite.
        assertEquals(1, swim.current(48 * min + 10_000).position)
        assertEquals(2, swim.startable(48 * min + 10_000)!!.position)
        assertEquals(2, swim.current(52 * min + 10_000).position)
        assertEquals(4, swim.startable(52 * min + 10_000)!!.position)
        // Rien pendant la course.
        assertNull(timeline(mapOf(0 to t0, 2 to t0 + 36 * min, 4 to t0 + 113 * min)).startable(114 * min))
    }

    @Test
    fun `late - Je pars a velo at 43 min ends the swim and T1, shifts the bike and run intakes by 7 min`() {
        val timeline = timeline(mapOf(0 to t0, 2 to t0 + 43 * min))
        assertEquals(43 * min, timeline.segment(0)!!.endMs)
        assertEquals(43 * min, timeline.segment(1)!!.startMs)
        assertEquals(43 * min, timeline.segment(1)!!.endMs)
        assertEquals(43 * min, timeline.segment(2)!!.startMs)
        assertEquals(7 * min, timeline.segment(2)!!.shiftMs)
        assertEquals(2, timeline.current(43 * min).position)
        assertEquals((36 + 20 + 7) * 60, timeline.effective(bikeIntake(1, 20)).plannedOffsetSec)
        // La course attend « Je pars courir » : sans appui, elle part à la limite du vélo (+ 37,5 min).
        assertEquals(((113 + 15 + 7 + 37.5) * 60).toInt(), timeline.effective(runIntake(2, 15)).plannedOffsetSec)
        assertEquals(4, timeline.next(43 * min)!!.position)
    }

    @Test
    fun `late after the swim limit - T1 already shown, the button ends it`() {
        val timeline = timeline(mapOf(0 to t0, 2 to t0 + 50 * min))
        assertEquals(48 * min, timeline.segment(1)!!.startMs)
        assertEquals(50 * min, timeline.segment(1)!!.endMs)
        assertEquals(14 * min, timeline.segment(2)!!.shiftMs)
    }

    @Test
    fun `early - Je pars a velo at 30 min brings the next intakes 6 min forward`() {
        val timeline = timeline(mapOf(0 to t0, 2 to t0 + 30 * min))
        assertEquals(-6 * min, timeline.segment(2)!!.shiftMs)
        assertEquals((36 + 20 - 6) * 60, timeline.effective(bikeIntake(1, 20)).plannedOffsetSec)
        assertEquals(2, timeline.current(30 * min).position)
    }

    @Test
    fun `the bike started by the athlete waits for Je pars courir until its limit`() {
        // Vélo démarré à 37 min : 75 × 1,5 = 112,5 min au plus, donc passage seul à T2 à 149,5 min.
        val timeline = timeline(mapOf(0 to t0, 2 to t0 + 37 * min))
        val bike = timeline.segment(2)!!
        assertTrue(bike.held)
        assertEquals(112 * min, bike.expectedEndMs)
        assertEquals(149 * min + 30_000, bike.endMs)
        assertEquals(2, timeline.current(140 * min).position)
        assertEquals(3, timeline.current(150 * min).position)
        assertEquals(4, timeline.current(152 * min).position)
        // Les prises de la course attendent : rien en course tant qu'on roule (et rien les 10 premières minutes).
        assertTrue(timeline.effective(runIntake(2, 10)).plannedOffsetSec * 1_000L >= 151 * min)
    }

    @Test
    fun `Je pars courir ends the bike, its pending intakes after the press are no longer prescribed`() {
        // Vélo à 36, course à 90 (T2 compris) : la 3e prise du vélo (60 min de vélo, à 96) tombe après l'appui.
        val timeline = timeline(mapOf(0 to t0, 2 to t0 + 36 * min, 4 to t0 + 90 * min))
        assertEquals(90 * min, timeline.segment(2)!!.endMs)
        assertEquals(90 * min, timeline.segment(4)!!.startMs)
        assertEquals(-23 * min, timeline.segment(4)!!.shiftMs)
        assertNull(timeline.next(90 * min))
        val intakes = listOf(bikeIntake(1, 20), bikeIntake(2, 40), bikeIntake(3, 60), runIntake(4, 15))
        assertEquals(listOf(1L, 2L, 4L), timeline.prescribed(intakes).map { it.id })
        // Une prise déjà décidée reste (« Pris » en avance), à son heure, jamais reportée ailleurs.
        val taken = timeline.prescribed(intakes.map { if (it.id == 3L) it.copy(status = IntakeStatus.TAKEN) else it })
        assertEquals(setOf(1L, 2L, 3L, 4L), taken.map { it.id }.toSet())
        assertEquals((36 + 60) * 60, taken.first { it.id == 3L }.plannedOffsetSec)
    }

    @Test
    fun `the run, last sport, has no margin and ends at its planned duration`() {
        val timeline = timeline(mapOf(0 to t0, 2 to t0 + 36 * min, 4 to t0 + 113 * min))
        assertEquals(165 * min, timeline.segment(4)!!.endMs)
        assertEquals(165 * min, timeline.endMs)
        assertEquals(4, timeline.current(200 * min).position)
    }

    @Test
    fun `projected end - the margin of the current sport is not announced before its planned end`() {
        val timeline = timeline()
        assertEquals(165 * min, timeline.projectedEndMs(0))
        assertEquals(165 * min, timeline.projectedEndMs(30 * min))
        // Natation qui dure : la fin annoncée recule avec elle, jusqu'à la limite.
        assertEquals(175 * min, timeline.projectedEndMs(42 * min))
        assertEquals(181 * min, timeline.projectedEndMs(60 * min))
        val pressed = timeline(mapOf(0 to t0, 2 to t0 + 30 * min))
        assertEquals((30 + 75 + 2 + 52) * min, pressed.projectedEndMs(30 * min))
    }

    @Test
    fun `a confirmed start never comes before the previous sport start, a transition start is not read`() {
        val before = timeline(mapOf(0 to t0, 2 to t0 - 5 * min))
        assertEquals(0L, before.segment(2)!!.startMs)
        // Heure posée sur T1 par une version précédente : ignorée, la transition passe d'elle-même.
        assertEquals(timeline().starts(), timeline(mapOf(0 to t0, 1 to t0 + 33 * min)).starts())
    }

    @Test
    fun `pause before the button - the pause is not counted as lateness`() {
        // 10 min de pause pendant la natation, vélo démarré à 53 min d'horloge = 43 min de séance : 7 min de retard.
        val session = triathlon(pausedTotalMs = 10 * min)
        val startedAt = SegmentTimeline.startedAtFor(session, t0 + 53 * min)
        assertEquals(t0 + 53 * min, startedAt)
        val timeline = timeline(mapOf(0 to t0 + 10 * min, 2 to startedAt), session)
        assertEquals(43 * min, timeline.segment(2)!!.startMs)
        assertEquals(7 * min, timeline.segment(2)!!.shiftMs)
    }

    @Test
    fun `pause while the swim waits for the button - the limit is in session time`() {
        // Natation dépassée (40 min), pause de 15 min : à 55 min d'horloge, 40 min de séance, toujours la natation.
        val paused = triathlon(SessionStatus.PAUSED, pausedAt = t0 + 40 * min)
        val during = timeline(session = paused)
        val elapsed = ReminderPlan.elapsedMs(paused, t0 + 55 * min)
        assertEquals(40 * min, elapsed)
        assertEquals(0, during.current(elapsed).position)
        assertEquals(2, during.next(elapsed)!!.position)
        // Reprise : 15 min de pause ; la natation passe toujours seule à 48 min de séance.
        val resumed = timeline(mapOf(0 to t0 + 15 * min), triathlon(pausedTotalMs = 15 * min))
        assertEquals(48 * min, resumed.segment(0)!!.endMs)
    }

    @Test
    fun `button pressed during a pause - start at the session time of the pause, shifted at resume`() {
        // Pause à 43 min de séance (t0 + 43), bouton à t0 + 46 : le début retenu est le temps de séance figé (43 min).
        val paused = triathlon(SessionStatus.PAUSED, pausedAt = t0 + 43 * min)
        val startedAt = SegmentTimeline.startedAtFor(paused, t0 + 46 * min)
        assertEquals(t0 + 43 * min, startedAt)
        assertEquals(43 * min, timeline(mapOf(0 to t0, 2 to startedAt), paused).segment(2)!!.startMs)
        // Reprise à t0 + 51 : pause de 8 min ; les débuts sont décalés de la pause, même temps de séance.
        val resumed = timeline(mapOf(0 to t0 + 8 * min, 2 to startedAt + 8 * min), triathlon(pausedTotalMs = 8 * min))
        assertEquals(0L, resumed.segment(0)!!.startMs)
        assertEquals(43 * min, resumed.segment(2)!!.startMs)
        assertEquals(7 * min, resumed.segment(2)!!.shiftMs)
    }

    @Test
    fun `pause after the button - shifting the confirmed starts keeps the segment boundaries`() {
        val before = timeline(mapOf(0 to t0, 2 to t0 + 43 * min))
        // Pause de 12 min plus tard, pendant le vélo : à la reprise, les débuts confirmés sont décalés de 12 min.
        val after = timeline(mapOf(0 to t0 + 12 * min, 2 to t0 + 55 * min), triathlon(pausedTotalMs = 12 * min))
        assertEquals(before.segments.map { it.startMs to it.endMs }, after.segments.map { it.startMs to it.endMs })
        assertEquals(
            before.effective(bikeIntake(1, 40)).plannedOffsetSec,
            after.effective(bikeIntake(1, 40)).plannedOffsetSec
        )
    }

    @Test
    fun `an intake without segment position follows the segment of its planned time`() {
        val timeline = timeline(mapOf(0 to t0, 2 to t0 + 41 * min))
        val loose = LiveFixtures.intake(9, 36 + 30)
        assertEquals(2, timeline.segmentOf(loose).position)
        assertEquals((36 + 30 + 5) * 60, timeline.effective(loose).plannedOffsetSec)
    }

    @Test
    fun `reminders during effort are read by segment`() {
        assertEquals(listOf(false, false, true, false, true), timeline().segments.map { it.remindersDuringEffort })
    }
}
