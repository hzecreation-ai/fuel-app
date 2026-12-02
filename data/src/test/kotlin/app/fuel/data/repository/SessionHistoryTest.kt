package app.fuel.data.repository

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.Symptom
import app.fuel.data.model.UserProfile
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

    /**
     * Prises « Pris » de la séance, base du réalisé (HIS-1 CA2) que l'historique additionne (`HistoryModel.recordOf`,
     * testé dans `:app`). Ticket 089 : remplace l'ancienne requête `realizedTotals`, seconde source de la même règle.
     */
    private suspend fun taken(id: Long) = sessions.getDetails(id)!!.intakes.filter { it.status == IntakeStatus.TAKEN }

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

        assertTrue(sessions.recordAsDone(id, UserProfile()))

        val details = sessions.getDetails(id)!!
        assertEquals(SessionStatus.DONE, details.session.status)
        assertEquals(NOW - DAY, details.session.startedAt)
        assertEquals(NOW - DAY + 180 * MINUTE, details.session.endedAt)
        assertTrue(details.intakes.all { it.status == IntakeStatus.MISSED })
        // Déjà faite : refusé, rien ne change.
        assertFalse(sessions.recordAsDone(id, UserProfile()))
        assertEquals(NOW - DAY, sessions.get(id)!!.startedAt)
    }

    @Test
    fun `recording afterwards freezes the effective reminder settings, the session's own first`() = runTest {
        val profile = UserProfile(reminderIntervalMin = 25, hydrationRhythmMin = 15, sipRemindersEnabled = true)
        val bare = create(SessionStatus.PLANNED, NOW - DAY)
        val own = sessions.create(
            TestData.session(plannedStartAt = NOW - DAY).copy(
                status = SessionStatus.PLANNED,
                intakeIntervalMin = 30,
                hydrationRhythmMin = 20,
                sipRemindersEnabled = false
            )
        )
        // Rythme hors des choix proposés : remplacé par celui du profil.
        val odd = sessions.create(
            TestData.session(plannedStartAt = NOW - DAY).copy(status = SessionStatus.PLANNED, hydrationRhythmMin = 7)
        )

        listOf(bare, own, odd).forEach { assertTrue(sessions.recordAsDone(it, profile)) }

        with(sessions.get(bare)!!) {
            assertEquals(25, intakeIntervalMin)
            assertEquals(15, hydrationRhythmMin)
            assertEquals(true, sipRemindersEnabled)
        }
        with(sessions.get(own)!!) {
            assertEquals(30, intakeIntervalMin)
            assertEquals(20, hydrationRhythmMin)
            assertEquals(false, sipRemindersEnabled)
        }
        assertEquals(15, sessions.get(odd)!!.hydrationRhythmMin)
    }

    @Test
    fun `deletion from history is refused for a session in progress or paused`() = runTest {
        val running = create(SessionStatus.RUNNING, NOW - HOUR, startedAt = NOW - HOUR)
        val paused = create(SessionStatus.PAUSED, NOW - HOUR, startedAt = NOW - HOUR)
        val done = create(SessionStatus.DONE, NOW - DAY, startedAt = NOW - DAY)
        val planned = create(SessionStatus.PLANNED, NOW - DAY)

        assertFalse(sessions.deleteIfNotActive(running))
        assertFalse(sessions.deleteIfNotActive(paused))
        assertTrue(sessions.deleteIfNotActive(done))
        assertTrue(sessions.deleteIfNotActive(planned))
        assertFalse(sessions.deleteIfNotActive(done))

        assertEquals(SessionStatus.RUNNING, sessions.get(running)!!.status)
        assertEquals(SessionStatus.PAUSED, sessions.get(paused)!!.status)
        assertNull(sessions.get(done))
        assertNull(sessions.get(planned))
    }

    @Test
    fun `a running session is never recorded as done afterwards`() = runTest {
        val id = create(SessionStatus.RUNNING, NOW - HOUR, startedAt = NOW - HOUR)
        assertFalse(sessions.recordAsDone(id, UserProfile()))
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

        val confirmed = taken(id)
        assertEquals(55.0, confirmed.sumOf { it.carbsG }, 0.0)
        assertEquals(100.0, confirmed.sumOf { it.sodiumMg }, 0.0)
        assertEquals(NOW, sessions.getDetails(id)!!.orderedIntakes().first().actedAt)

        // Retour en arrière : « non prise » (SKIPPED), retirée du réalisé.
        assertTrue(sessions.correctIntake(id, missed.id, taken = false))
        assertEquals(IntakeStatus.SKIPPED, sessions.getDetails(id)!!.orderedIntakes().first().status)
        assertEquals(30.0, taken(id).sumOf { it.carbsG }, 0.0)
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
        assertEquals(75.0, taken(id).sumOf { it.carbsG }, 0.0)
    }

    @Test
    fun `feedback is saved, replaced, and deleted with its session`() = runTest {
        val id = create(SessionStatus.DONE, NOW - DAY, startedAt = NOW - DAY)
        sessions.saveFeedback(FeedbackEntity(id, effort = 2, form = 2, digestion = 4, createdAt = NOW))
        sessions.saveFeedback(
            FeedbackEntity(
                id,
                effort = 3,
                form = 4,
                digestion = 2,
                symptoms = setOf(Symptom.NAUSEA, Symptom.URGENCY),
                comment = "Gel trop sucré",
                createdAt = NOW
            )
        )

        val feedback = sessions.history().first().single().feedback!!
        assertEquals(4, feedback.form)
        assertEquals(3, feedback.effort)
        assertEquals(2, feedback.digestion)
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
