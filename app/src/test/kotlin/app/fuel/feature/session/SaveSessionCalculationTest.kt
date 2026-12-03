package app.fuel.feature.session

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.EditUnavailable
import app.fuel.domain.SaveSessionCalculation
import app.fuel.domain.SaveSessionCalculation.Outcome
import app.fuel.domain.SavedSessionRecord
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOriginInfo
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Ticket 091 : cas d'usage d'enregistrement d'une séance calculée, sans ViewModel (BUG-014, ticket 023 CA2 à CA4). */
@RunWith(RobolectricTestRunner::class)
class SaveSessionCalculationTest {
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private lateinit var save: SaveSessionCalculation

    private val start = 1_796_000_000_000L
    private val origin = SessionOriginInfo(SessionOrigin.INTERVALS, "evt-1", "Sortie Z2")

    private val ride = SessionRequest(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.IF,
        durationMinutes = 120.0,
        ftpWatts = 210.0,
        intensityFactor = 0.70,
        sweatProfile = SweatProfile.MEDIUM
    )

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        save = SaveSessionCalculation(sessions)
    }

    @After
    fun tearDown() = db.close()

    private fun calculation(request: SessionRequest = ride) =
        (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation

    private fun save(
        calculation: SessionCalculation,
        startAt: Long = start,
        existing: SavedSessionRecord? = null,
        editing: Boolean = false,
        confirmed: Boolean = false
    ): Outcome = runBlocking {
        save(calculation, startAt, WeatherSource.NONE, origin, existing, editing, confirmed)
    }

    /** Enregistre [ride] avec un plan (1 gel) et, si demandé, deux prises prévues ; renvoie la séance enregistrée. */
    private fun saved(withSchedule: Boolean = false): SavedSessionRecord = runBlocking {
        val gel = products.get(products.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0)))!!
        val entity = calculation().toSessionEntity(start, WeatherSource.NONE, origin)
        val id = sessions.create(entity, listOf(PlannedItem(gel, 2.0)))
        if (withSchedule) {
            sessions.replaceSchedule(
                id,
                listOf(PlannedItem(gel, 2.0)),
                listOf(PlannedIntake(0, intake(1800)), PlannedIntake(0, intake(3600))),
                intervalMinutes = 30
            )
        }
        SavedSessionRecord(id, ride, start)
    }

    private fun intake(offsetSec: Int) = ScheduledIntakeEntity(
        sessionId = 0,
        plannedOffsetSec = offsetSec,
        kind = IntakeKind.EAT,
        label = "Gel",
        carbsG = 25.0,
        waterMl = 0.0,
        sodiumMg = 0.0
    )

    private fun allSessions() = runBlocking { sessions.sessions().first() }

    private fun details(id: Long) = runBlocking { sessions.getDetails(id)!! }

    @Test
    fun `nothing saved yet creates a planned session with its origin`() {
        val outcome = save(calculation()) as Outcome.Saved

        assertEquals(SavedSessionRecord(outcome.record.id, ride, start), outcome.record)
        assertEquals(false, outcome.scheduleReset)
        val session = details(outcome.record.id).session
        assertEquals(SessionStatus.PLANNED, session.status)
        assertEquals(start, session.plannedStartAt)
        assertEquals("evt-1", session.originExternalId)
    }

    @Test
    fun `a saved session is updated in place, never duplicated (BUG-014)`() {
        val existing = saved()
        val longer = ride.copy(durationMinutes = 150.0)

        val outcome = save(calculation(longer), existing = existing) as Outcome.Saved

        assertEquals(SavedSessionRecord(existing.id, longer, start), outcome.record)
        assertEquals(1, allSessions().size)
        assertEquals(150, details(existing.id).session.durationMin)
    }

    @Test
    fun `moving the start only keeps the schedule without asking (023 CA3)`() {
        val existing = saved(withSchedule = true)
        val later = start + 3_600_000L

        val outcome = save(calculation(), startAt = later, existing = existing) as Outcome.Saved

        assertEquals(false, outcome.scheduleReset)
        assertEquals(later, details(existing.id).session.plannedStartAt)
        assertEquals(listOf(1800, 3600), details(existing.id).intakes.map { it.plannedOffsetSec })
    }

    @Test
    fun `new targets with a schedule ask first and write nothing, then clear it once confirmed (023 CA3)`() {
        val existing = saved(withSchedule = true)
        val longer = calculation(ride.copy(durationMinutes = 180.0))

        assertEquals(Outcome.ScheduleResetToConfirm, save(longer, existing = existing))
        assertEquals(120, details(existing.id).session.durationMin)
        assertEquals(2, details(existing.id).intakes.size)

        val outcome = save(longer, existing = existing, confirmed = true) as Outcome.Saved

        assertTrue(outcome.scheduleReset)
        assertEquals(180, details(existing.id).session.durationMin)
        assertTrue(details(existing.id).intakes.isEmpty())
        // Le plan est conservé (réévalué par « Composer le ravito »).
        assertEquals(1, details(existing.id).items.size)
    }

    @Test
    fun `new targets without a schedule are saved at once`() {
        val existing = saved(withSchedule = false)

        val outcome = save(calculation(ride.copy(durationMinutes = 180.0)), existing = existing) as Outcome.Saved

        assertEquals(false, outcome.scheduleReset)
        assertEquals(existing.id, outcome.record.id)
    }

    @Test
    fun `deleted meanwhile, a new session is created again from the new session flow`() {
        val existing = saved()
        runBlocking { sessions.deletePlanned(existing.id) }

        val outcome = save(calculation(ride.copy(durationMinutes = 90.0)), existing = existing) as Outcome.Saved

        assertNotEquals(existing.id, outcome.record.id)
        assertEquals(listOf(outcome.record.id), allSessions().map { it.id })
    }

    @Test
    fun `deleted meanwhile while editing, the session is reported missing and nothing is created (023)`() {
        val existing = saved()
        runBlocking { sessions.deletePlanned(existing.id) }

        val outcome = save(calculation(ride.copy(durationMinutes = 90.0)), existing = existing, editing = true)

        assertEquals(Outcome.Unavailable(EditUnavailable.NOT_FOUND), outcome)
        assertTrue(allSessions().isEmpty())
    }

    @Test
    fun `started meanwhile, the session becomes read-only and is left untouched (023 CA4)`() {
        val existing = saved()
        runBlocking { sessions.updateStatus(existing.id, SessionStatus.RUNNING) }

        val outcome = save(calculation(ride.copy(durationMinutes = 90.0)), existing = existing, editing = true)

        assertEquals(Outcome.Unavailable(EditUnavailable.READ_ONLY), outcome)
        assertEquals(120, details(existing.id).session.durationMin)
    }
}
