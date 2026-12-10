package app.fuel.data.repository

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.SessionUpdateResult
import app.fuel.data.model.WeatherSource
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

/** Ticket 023 : mise à jour d'une séance enregistrée sans doublon, plan conservé, horaires à recalculer, suppression. */
@RunWith(RobolectricTestRunner::class)
class SessionUpdateTest {
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { 0L })
        products = ProductRepository(db.productDao(), clock = { 0L })
    }

    @After
    fun tearDown() = db.close()

    /** Séance prévue avec un gel au plan, deux prises `PENDING` et un intervalle d'horaires de 25 min. */
    private suspend fun plannedWithSchedule(status: SessionStatus = SessionStatus.PLANNED): Long {
        val gel = products.get(products.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0)))!!
        val id = sessions.create(
            TestData.session().copy(
                status = status,
                origin = SessionOrigin.INTERVALS,
                originExternalId = "evt-1",
                originName = "Sortie Z2"
            ),
            items = listOf(PlannedItem(gel, 2.0)),
            intakes = listOf(
                PlannedIntake(0, TestData.intake(1500, 25.0)),
                PlannedIntake(0, TestData.intake(3000, 25.0))
            )
        )
        sessions.replaceSchedule(
            id,
            listOf(PlannedItem(gel, 2.0)),
            listOf(PlannedIntake(0, TestData.intake(1500, 25.0)), PlannedIntake(0, TestData.intake(3000, 25.0))),
            intervalMinutes = 25
        )
        return id
    }

    private fun newSnapshot() = TestData.session(plannedStartAt = 9_000_000L).copy(
        durationMin = 120,
        intensityValue1 = 0.8,
        tempC = 28.0,
        weatherSource = WeatherSource.MANUAL,
        status = SessionStatus.DRAFT,
        origin = SessionOrigin.INTERVALS,
        originExternalId = "evt-1",
        originName = "Sortie Z2",
        inputsJson = "{\"new\":true}",
        engineVersion = 2,
        paramsJson = "{\"p\":2}",
        targetCarbsGph = 70.0,
        targetCarbsTotalG = 140.0,
        targetWaterMlph = 700.0,
        targetSodiumMgph = 600.0,
        calcDetailsJson = "[\"new\"]",
        intakeIntervalMin = null
    )

    @Test
    fun `update replaces the snapshot on the same row and keeps plan, schedule, status and interval`() = runTest {
        val id = plannedWithSchedule()

        assertEquals(SessionUpdateResult.UPDATED, sessions.updateCalculation(id, newSnapshot()))

        val all = sessions.sessions().first()
        assertEquals(1, all.size)
        val details = sessions.getDetails(id)!!
        val session = details.session
        assertEquals(id, session.id)
        assertEquals(9_000_000L, session.plannedStartAt)
        assertEquals(120, session.durationMin)
        assertEquals(28.0, session.tempC!!, 0.0)
        assertEquals("{\"new\":true}", session.inputsJson)
        assertEquals(2, session.engineVersion)
        assertEquals("{\"p\":2}", session.paramsJson)
        assertEquals(70.0, session.targetCarbsGph, 0.0)
        assertEquals("[\"new\"]", session.calcDetailsJson)
        // Conservés : statut, intervalle des horaires, origine Intervals.icu (CA5).
        assertEquals(SessionStatus.PLANNED, session.status)
        assertEquals(25, session.intakeIntervalMin)
        assertEquals(SessionOrigin.INTERVALS, session.origin)
        assertEquals("evt-1", session.originExternalId)
        assertEquals(1, details.items.size)
        assertEquals(listOf(1500, 3000), details.intakes.map { it.plannedOffsetSec })
    }

    @Test
    fun `reset clears only pending intakes and keeps the plan`() = runTest {
        val id = plannedWithSchedule()
        val firstIntake = sessions.getDetails(id)!!.intakes.first()
        // Prise déjà traitée (cas défensif) : elle n'est pas effacée.
        sessions.setIntakeStatus(firstIntake.id, IntakeStatus.SKIPPED)

        assertEquals(SessionUpdateResult.UPDATED, sessions.updateCalculation(id, newSnapshot(), resetSchedule = true))

        val details = sessions.getDetails(id)!!
        assertEquals(listOf(IntakeStatus.SKIPPED), details.intakes.map { it.status })
        assertEquals(1, details.items.size)
        assertEquals(2.0, details.items.single().quantity, 0.0)
        assertEquals(25, details.session.intakeIntervalMin)
    }

    @Test
    fun `running, finished or missing sessions are not updated nor deleted`() = runTest {
        listOf(SessionStatus.RUNNING, SessionStatus.PAUSED, SessionStatus.DONE, SessionStatus.ABANDONED).forEach {
            val id = plannedWithSchedule(status = it)
            assertEquals(SessionUpdateResult.NOT_EDITABLE, sessions.updateCalculation(id, newSnapshot(), true))
            assertEquals(180, sessions.get(id)!!.durationMin)
            assertEquals(2, sessions.getDetails(id)!!.intakes.size)
            assertFalse(sessions.deletePlanned(id))
            assertEquals(it, sessions.get(id)!!.status)
        }
        assertEquals(SessionUpdateResult.NOT_FOUND, sessions.updateCalculation(9_999, newSnapshot()))
        assertFalse(sessions.deletePlanned(9_999))
    }

    @Test
    fun `a planned session is deleted with its plan and schedule`() = runTest {
        val id = plannedWithSchedule()

        assertTrue(sessions.deletePlanned(id))

        assertNull(sessions.getDetails(id))
        assertTrue(sessions.sessions().first().isEmpty())
        assertTrue(sessions.intakes(id).first().isEmpty())
    }

    /** BUG-052 : une séance démarrée garde ses prises (ses rappels sont programmés sur leurs identifiants). */
    @Test
    fun `intake times are not replaced once the session is running or done`() = runTest {
        val id = plannedWithSchedule()
        val gel = sessions.getDetails(id)!!.items.single()
        val before = sessions.getDetails(id)!!.intakes.map { it.id }
        for (status in listOf(SessionStatus.RUNNING, SessionStatus.PAUSED, SessionStatus.DONE)) {
            sessions.update(sessions.get(id)!!.copy(status = status))
            val written = sessions.replaceSchedule(
                id,
                emptyList(),
                listOf(PlannedIntake(null, TestData.intake(600, 10.0))),
                intervalMinutes = 10
            )
            assertFalse(status.name, written)
            val details = sessions.getDetails(id)!!
            assertEquals(status.name, before, details.intakes.map { it.id })
            assertEquals(listOf(gel.id), details.items.map { it.id })
            assertEquals(25, details.session.intakeIntervalMin)
        }
        assertFalse(sessions.replaceSchedule(404L, emptyList(), emptyList(), intervalMinutes = 10))
    }
}
