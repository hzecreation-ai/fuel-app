package app.fuel.data.repository

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.Symptom
import kotlinx.coroutines.flow.first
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

/** Ticket 016 : historique filtré, séance enregistrée a posteriori, corrections de prises, ressenti. */
@RunWith(RobolectricTestRunner::class)
class SessionHistoryTest {
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { NOW })
    }

    @After
    fun tearDown() = db.close()

    private suspend fun create(
        status: SessionStatus,
        startAt: Long,
        sport: Sport = Sport.CYCLING,
        startedAt: Long? = null,
        intakes: List<PlannedIntake> = emptyList()
    ): Long = sessions.create(
        TestData.session(sport, plannedStartAt = startAt).copy(status = status, startedAt = startedAt),
        intakes = intakes
    )

    @Test
    fun `history lists finished, interrupted and past unstarted sessions, newest first`() = runTest {
        val done = create(SessionStatus.DONE, NOW - 2 * DAY, startedAt = NOW - 2 * DAY)
        val abandoned = create(SessionStatus.ABANDONED, NOW - 3 * DAY, startedAt = NOW - 3 * DAY)
        // Prévue hier (3 h), jamais démarrée : à enregistrer a posteriori.
        val pastPlanned = create(SessionStatus.PLANNED, NOW - DAY)
        // Exclues : séance à venir, séance commencée il y a 1 h dont la fin prévue (3 h) n'est pas passée, en cours.
        create(SessionStatus.PLANNED, NOW + DAY)
        create(SessionStatus.PLANNED, NOW - HOUR)
        create(SessionStatus.RUNNING, NOW - HOUR, startedAt = NOW - HOUR)

        val ids = sessions.history().first().map { it.session.id }

        assertEquals(listOf(pastPlanned, done, abandoned), ids)
    }

    @Test
    fun `history filters by sport and by period on the actual start`() = runTest {
        val ride = create(SessionStatus.DONE, NOW - 2 * DAY, Sport.CYCLING, startedAt = NOW - 2 * DAY)
        val run = create(SessionStatus.DONE, NOW - 2 * DAY, Sport.RUNNING, startedAt = NOW - 2 * DAY)
        // Prévue il y a 40 jours, faite il y a 5 jours : la période porte sur le départ réel.
        val late = create(SessionStatus.DONE, NOW - 40 * DAY, Sport.TRAIL, startedAt = NOW - 5 * DAY)
        create(SessionStatus.DONE, NOW - 40 * DAY, Sport.TRAIL, startedAt = NOW - 40 * DAY)

        assertEquals(listOf(run), sessions.history(sport = Sport.RUNNING).first().map { it.session.id })
        assertEquals(
            setOf(ride, run, late),
            sessions.history(fromMs = NOW - 7 * DAY).first().map { it.session.id }.toSet()
        )
        assertEquals(listOf(late), sessions.history(Sport.TRAIL, NOW - 7 * DAY).first().map { it.session.id })
    }

    @Test
    fun `a past planned session is recorded as done as planned, its intakes left to confirm`() = runTest {
        val id = create(
            SessionStatus.PLANNED,
            NOW - DAY,
            intakes = listOf(
                PlannedIntake(null, TestData.intake(1200, 25.0)),
                PlannedIntake(null, TestData.intake(2400, 25.0))
            )
        )

        assertTrue(sessions.recordAsDone(id))

        val details = sessions.getDetails(id)!!
        assertEquals(SessionStatus.DONE, details.session.status)
        assertEquals(NOW - DAY, details.session.startedAt)
        assertEquals(NOW - DAY + 180 * MINUTE, details.session.endedAt)
        assertTrue(details.intakes.all { it.status == IntakeStatus.MISSED })
        // Déjà faite : refusé, rien ne change.
        assertFalse(sessions.recordAsDone(id))
        assertEquals(NOW - DAY, sessions.get(id)!!.startedAt)
    }

    @Test
    fun `a running session is never recorded as done afterwards`() = runTest {
        val id = create(SessionStatus.RUNNING, NOW - HOUR, startedAt = NOW - HOUR)
        assertFalse(sessions.recordAsDone(id))
        assertEquals(SessionStatus.RUNNING, sessions.get(id)!!.status)
    }

    @Test
    fun `a missed intake is corrected to taken and counted in the realized totals`() = runTest {
        val id = create(
            SessionStatus.DONE,
            NOW - DAY,
            startedAt = NOW - DAY,
            intakes = listOf(
                PlannedIntake(null, TestData.intake(1200, 25.0, sodiumMg = 100.0, status = IntakeStatus.MISSED)),
                PlannedIntake(null, TestData.intake(2400, 30.0, status = IntakeStatus.TAKEN))
            )
        )
        val missed = sessions.getDetails(id)!!.orderedIntakes().first()

        assertTrue(sessions.correctIntake(id, missed.id, taken = true))
        assertFalse(sessions.correctIntake(id, missed.id, taken = true))

        val totals = sessions.realizedTotals(id).first()
        assertEquals(55.0, totals.carbsG, 0.0)
        assertEquals(100.0, totals.sodiumMg, 0.0)
        assertEquals(NOW, sessions.getDetails(id)!!.orderedIntakes().first().actedAt)

        // Retour en arrière : « non prise » (SKIPPED), retirée du réalisé.
        assertTrue(sessions.correctIntake(id, missed.id, taken = false))
        assertEquals(IntakeStatus.SKIPPED, sessions.getDetails(id)!!.orderedIntakes().first().status)
        assertEquals(30.0, sessions.realizedTotals(id).first().carbsG, 0.0)
    }

    @Test
    fun `intakes of a session in progress or of another session are not corrected`() = runTest {
        val running = create(
            SessionStatus.RUNNING,
            NOW - HOUR,
            startedAt = NOW - HOUR,
            intakes = listOf(PlannedIntake(null, TestData.intake(1200, 25.0, status = IntakeStatus.FIRED)))
        )
        val done = create(SessionStatus.DONE, NOW - DAY, startedAt = NOW - DAY)
        val intake = sessions.getDetails(running)!!.intakes.single()

        assertFalse(sessions.correctIntake(running, intake.id, taken = true))
        assertFalse(sessions.correctIntake(done, intake.id, taken = true))
        assertEquals(0, sessions.markAllTaken(running))
        assertEquals(IntakeStatus.FIRED, sessions.getDetails(running)!!.intakes.single().status)
    }

    @Test
    fun `mark all taken confirms every intake of a finished session`() = runTest {
        val id = create(
            SessionStatus.ABANDONED,
            NOW - DAY,
            startedAt = NOW - DAY,
            intakes = listOf(
                PlannedIntake(null, TestData.intake(1200, 25.0, status = IntakeStatus.MISSED)),
                PlannedIntake(null, TestData.intake(2400, 25.0, status = IntakeStatus.SKIPPED)),
                PlannedIntake(null, TestData.intake(3600, 25.0, status = IntakeStatus.TAKEN))
            )
        )

        assertEquals(2, sessions.markAllTaken(id))
        assertEquals(75.0, sessions.realizedTotals(id).first().carbsG, 0.0)
    }

    @Test
    fun `feedback is saved, replaced, and deleted with its session`() = runTest {
        val id = create(SessionStatus.DONE, NOW - DAY, startedAt = NOW - DAY)
        sessions.saveFeedback(FeedbackEntity(id, energy = 2, digestiveComfort = 4, createdAt = NOW))
        sessions.saveFeedback(
            FeedbackEntity(
                id,
                4,
                2,
                setOf(Symptom.NAUSEA, Symptom.URGENCY),
                comment = "Gel trop sucré",
                createdAt = NOW
            )
        )

        val feedback = sessions.history().first().single().feedback!!
        assertEquals(4, feedback.energy)
        assertEquals(setOf(Symptom.NAUSEA, Symptom.URGENCY), feedback.symptoms)
        assertEquals("Gel trop sucré", feedback.comment)

        sessions.delete(id)
        assertNull(sessions.getDetails(id))
        assertTrue(sessions.history().first().isEmpty())
    }

    private companion object {
        const val NOW = 1_800_000_000_000L
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
    }
}
