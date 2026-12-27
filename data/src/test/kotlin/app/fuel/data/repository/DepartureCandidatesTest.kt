package app.fuel.data.repository

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.SessionStatus
import app.fuel.engine.Sport
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Requête du rappel de départ (ticket 126, ADR 015 § 2.2 A) : séances prévues à venir et séance en cours. */
@RunWith(RobolectricTestRunner::class)
class DepartureCandidatesTest {
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { NOW })
    }

    @After
    fun tearDown() = db.close()

    private fun planned(sport: Sport = Sport.CYCLING, plannedStartAt: Long) =
        TestData.session(sport, plannedStartAt).copy(status = SessionStatus.PLANNED)

    @Test
    fun `planned sessions from the window and the running session are returned, oldest first, with their intakes`() =
        runTest {
            val past = sessions.create(planned(plannedStartAt = FROM - 1))
            val next = sessions.create(
                planned(plannedStartAt = FROM + 2 * HOUR),
                intakes = listOf(PlannedIntake(null, TestData.intake(1200, 22.0)))
            )
            val first = sessions.create(planned(Sport.RUNNING, plannedStartAt = FROM))
            val running = sessions.create(planned(plannedStartAt = FROM - 10 * HOUR))
            sessions.updateStatus(running, SessionStatus.RUNNING)
            val done = sessions.create(planned(plannedStartAt = FROM + HOUR))
            sessions.updateStatus(done, SessionStatus.DONE)

            val read = sessions.getDepartureCandidates(FROM)
            assertEquals(listOf(running, first, next), read.map { it.session.id })
            assertEquals(1, read.last().intakes.size)
            assertEquals(read, sessions.departureCandidates(FROM).first())
            // La séance d'avant la fenêtre n'est jamais lue.
            assertEquals(false, read.any { it.session.id == past })
        }

    @Test
    fun `the observed list follows a move, a deletion and a start`() = runTest {
        val id = sessions.create(planned(plannedStartAt = FROM + HOUR))
        assertEquals(listOf(FROM + HOUR), sessions.departureCandidates(FROM).first().map { it.session.plannedStartAt })

        sessions.update(sessions.get(id)!!.copy(plannedStartAt = FROM + 3 * HOUR))
        assertEquals(
            listOf(FROM + 3 * HOUR),
            sessions.departureCandidates(FROM).first().map {
                it.session.plannedStartAt
            }
        )

        sessions.updateStatus(id, SessionStatus.RUNNING)
        assertEquals(SessionStatus.RUNNING, sessions.departureCandidates(FROM).first().single().session.status)

        sessions.delete(id)
        assertEquals(emptyList<Long>(), sessions.departureCandidates(FROM).first().map { it.session.id })
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val FROM = 1_800_000_000_000L
        const val NOW = FROM
    }
}
