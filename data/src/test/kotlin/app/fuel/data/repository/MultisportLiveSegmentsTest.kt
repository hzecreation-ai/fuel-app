package app.fuel.data.repository

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.SegmentSchedule
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SegmentKind
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 085-e : état « séance en cours » des segments d'un triathlon : heure de début posée par le bouton, décalée à la
 * reprise après une pause, effacée quand la séance est annulée (BUG-155) ; réglages des rappels figés au démarrage.
 */
@RunWith(RobolectricTestRunner::class)
class MultisportLiveSegmentsTest {
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { 1_700_000_000_000L })
    }

    @After
    fun tearDown() = db.close()

    private val triathlon = TestData.session(sport = Sport.CYCLING).copy(format = SessionFormat.MULTISPORT)

    private fun sport(position: Int, sport: Sport, minutes: Int) = SessionSegmentEntity(
        sessionId = 0,
        position = position,
        kind = SegmentKind.SPORT,
        sport = sport,
        durationMin = minutes,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.RACE
    )

    private fun transition(position: Int, minutes: Int) =
        SessionSegmentEntity(sessionId = 0, position = position, kind = SegmentKind.TRANSITION, durationMin = minutes)

    private val segments = listOf(
        sport(0, Sport.SWIMMING, 32),
        transition(1, 4),
        sport(2, Sport.CYCLING, 75),
        transition(3, 2),
        sport(4, Sport.RUNNING, 52)
    )

    @Test
    fun `start of a segment is set, shifted only when confirmed, and cleared`() = runTest {
        val id = sessions.createMultisport(triathlon, segments)
        assertTrue(sessions.setSegmentStartedAt(id, 0, 1_000L))
        assertTrue(sessions.setSegmentStartedAt(id, 1, 5_000L))
        assertFalse(sessions.setSegmentStartedAt(id, 9, 5_000L))

        sessions.shiftSegmentStarts(id, 300L)
        assertEquals(listOf(1_300L, 5_300L, null, null, null), sessions.segments(id).map { it.startedAt })

        sessions.clearSegmentStarts(id)
        assertTrue(sessions.segments(id).all { it.startedAt == null })
    }

    @Test
    fun `segment settings are frozen at start, others untouched`() = runTest {
        val id = sessions.createMultisport(triathlon, segments)
        sessions.freezeSegmentSchedules(id, mapOf(2 to SegmentSchedule(20, 15), 4 to SegmentSchedule(25, 10)))
        val saved = sessions.segments(id)
        assertEquals(listOf(null, null, 20, null, 25), saved.map { it.intakeIntervalMin })
        assertEquals(listOf(null, null, 15, null, 10), saved.map { it.hydrationRhythmMin })
    }

    @Test
    fun `cancelling a started triathlon clears the start of its segments (BUG-155)`() = runTest {
        val id = sessions.createMultisport(triathlon, segments)
        val session = sessions.get(id)!!
        sessions.update(session.copy(status = SessionStatus.RUNNING, startedAt = 1_000L))
        sessions.setSegmentStartedAt(id, 0, 1_000L)
        sessions.setSegmentStartedAt(id, 1, 2_000L)

        assertTrue(sessions.cancelStart(id))
        assertEquals(SessionStatus.PLANNED, sessions.get(id)!!.status)
        assertTrue(sessions.segments(id).all { it.startedAt == null })
    }

    @Test
    fun `resuming a triathlon writes the session and shifts the confirmed starts together (QA D2)`() = runTest {
        val id = sessions.createMultisport(triathlon, segments)
        val running = sessions.get(id)!!.copy(status = SessionStatus.PAUSED, startedAt = 1_000L, pausedAt = 5_000L)
        sessions.update(running)
        sessions.setSegmentStartedAt(id, 0, 1_000L)
        sessions.setSegmentStartedAt(id, 2, 3_000L)

        val resumed = running.copy(status = SessionStatus.RUNNING, pausedAt = null, pausedTotalMs = 700L)
        sessions.resumeTriathlon(resumed, 700L)
        assertEquals(SessionStatus.RUNNING, sessions.get(id)!!.status)
        assertEquals(700L, sessions.get(id)!!.pausedTotalMs)
        assertEquals(listOf(1_700L, null, 3_700L, null, null), sessions.segments(id).map { it.startedAt })
    }

    @Test
    fun `finishing a triathlon closes only the given intakes, shifts the starts and ends the session (QA D2, D3)`() =
        runTest {
            val id = sessions.createMultisport(triathlon, segments)
            val running = sessions.get(id)!!.copy(status = SessionStatus.PAUSED, startedAt = 1_000L, pausedAt = 5_000L)
            sessions.update(running)
            sessions.setSegmentStartedAt(id, 0, 1_000L)
            val ids = db.sessionDao().insertIntakes(
                listOf(
                    TestData.intake(600, 0.0, waterMl = 100.0).copy(sessionId = id, segmentPosition = 0),
                    TestData.intake(3_000, 25.0).copy(sessionId = id, segmentPosition = 2),
                    TestData.intake(4_000, 25.0, status = IntakeStatus.TAKEN).copy(sessionId = id, segmentPosition = 2)
                )
            )
            val ended = running.copy(
                status = SessionStatus.DONE,
                pausedAt = null,
                endedAt = 9_000L,
                pausedTotalMs = 400L
            )
            sessions.finishTriathlon(ended, 400L, ids.drop(1))
            val statuses = sessions.getDetails(id)!!.orderedIntakes().map { it.status }
            assertEquals(listOf(IntakeStatus.PENDING, IntakeStatus.MISSED, IntakeStatus.TAKEN), statuses)
            assertEquals(SessionStatus.DONE, sessions.get(id)!!.status)
            assertEquals(1_400L, sessions.segments(id).first().startedAt)
        }

    @Test
    fun `segment writes of another session change nothing here`() = runTest {
        val id = sessions.createMultisport(triathlon, segments)
        val other = sessions.createMultisport(triathlon, segments)
        sessions.setSegmentStartedAt(other, 0, 1_000L)
        sessions.shiftSegmentStarts(other, 500L)
        assertNull(sessions.segments(id).first().startedAt)
        assertEquals(1_500L, sessions.segments(other).first().startedAt)
    }
}
