package app.fuel.data.repository

import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.IntakeTotals
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.Symptom
import app.fuel.engine.IntensityLevel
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

@RunWith(RobolectricTestRunner::class)
class SessionRepositoryTest {
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { NOW })
        products = ProductRepository(db.productDao(), clock = { NOW })
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `session keeps a readable product snapshot after the product is edited and deleted`() = runTest {
        val gelId = products.add(
            ProductEntity(name = "Gel citron", type = ProductType.GEL, carbsG = 22.0, sodiumMg = 50.0)
        )
        val gel = products.get(gelId)!!
        val sessionId = sessions.create(
            TestData.session(),
            items = listOf(PlannedItem(gel, quantity = 3.0)),
            intakes = listOf(PlannedIntake(0, TestData.intake(1200, 22.0)))
        )

        products.update(gel.copy(name = "Gel renommé", carbsG = 99.0))
        products.delete(gelId)

        assertTrue(products.products.first().none { it.id == gelId })
        val item = sessions.getDetails(sessionId)!!.items.single()
        val snapshot = item.productSnapshot()
        assertEquals("Gel citron", snapshot.name)
        assertEquals(22.0, snapshot.carbsG, 0.0)
        assertEquals(50.0, snapshot.sodiumMg!!, 0.0)
        assertEquals(ProductType.GEL, snapshot.type)
        assertEquals(gelId, item.productId)
        assertEquals(3.0, item.quantity, 0.0)
    }

    @Test
    fun `realized totals sum only TAKEN intakes`() = runTest {
        val sessionId = sessions.create(
            TestData.session(),
            intakes = listOf(
                PlannedIntake(null, TestData.intake(1200, 25.0, waterMl = 150.0, sodiumMg = 100.0)),
                PlannedIntake(null, TestData.intake(2400, 40.0, waterMl = 250.0, sodiumMg = 200.0)),
                PlannedIntake(null, TestData.intake(3600, 30.0, waterMl = 500.0, sodiumMg = 300.0))
            )
        )
        val (first, second, third) = sessions.intakes(sessionId).first()

        sessions.realizedTotals(sessionId).test {
            assertEquals(IntakeTotals.ZERO, awaitItem())

            sessions.setIntakeStatus(first.id, IntakeStatus.TAKEN)
            assertEquals(IntakeTotals(25.0, 150.0, 100.0), awaitItem())

            // Une prise sautée ne change pas le réalisé (le flux est dédoublonné : aucune émission).
            sessions.setIntakeStatus(second.id, IntakeStatus.SKIPPED)

            sessions.setIntakeStatus(third.id, IntakeStatus.TAKEN)
            assertEquals(IntakeTotals(55.0, 650.0, 400.0), awaitItem())

            sessions.addManualIntake(sessionId, TestData.intake(4000, 10.0, waterMl = 100.0, sodiumMg = 0.0))
            assertEquals(IntakeTotals(65.0, 750.0, 400.0), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `fired intake keeps timestamps and is fired only once`() = runTest {
        val sessionId = sessions.create(
            TestData.session(),
            intakes = listOf(PlannedIntake(null, TestData.intake(60, 20.0)))
        )
        val intake = sessions.intakes(sessionId).first().single()

        assertTrue(sessions.markIntakeFired(intake.id, firedAtElapsed = 123L, firedAtWall = 456L))
        assertFalse(sessions.markIntakeFired(intake.id, firedAtElapsed = 999L, firedAtWall = 999L))

        val fired = sessions.intakes(sessionId).first().single()
        assertEquals(IntakeStatus.FIRED, fired.status)
        assertEquals(123L, fired.firedAtElapsed)
        assertEquals(456L, fired.firedAtWall)
    }

    @Test
    fun `plan links intakes to their items and keeps schedule order`() = runTest {
        val bar = products.products.first().first { it.type == ProductType.BAR }
        val drink = products.products.first().first { it.type == ProductType.DRINK }
        val sessionId = sessions.create(
            TestData.session(),
            items = listOf(PlannedItem(bar, 1.0), PlannedItem(drink, 2.0)),
            intakes = listOf(
                PlannedIntake(1, TestData.intake(3600, 30.0)),
                PlannedIntake(0, TestData.intake(1800, 40.0)),
                PlannedIntake(null, TestData.intake(2700, 0.0, waterMl = 150.0))
            )
        )

        val details = sessions.getDetails(sessionId)!!
        val itemsById = details.items.associateBy { it.id }
        val ordered = details.orderedIntakes()
        assertEquals(listOf(1800, 2700, 3600), ordered.map { it.plannedOffsetSec })
        assertEquals(bar.id, itemsById.getValue(ordered[0].sessionItemId!!).productId)
        assertNull(ordered[1].sessionItemId)
        assertEquals(drink.id, itemsById.getValue(ordered[2].sessionItemId!!).productId)
    }

    @Test
    fun `history filters by sport and period, most recent first`() = runTest {
        sessions.create(TestData.session(Sport.CYCLING, plannedStartAt = 1_000))
        sessions.create(TestData.session(Sport.TRAIL, plannedStartAt = 2_000))
        sessions.create(TestData.session(Sport.CYCLING, plannedStartAt = 3_000))

        assertEquals(listOf(3_000L, 2_000L, 1_000L), sessions.sessions().first().map { it.plannedStartAt })
        assertEquals(listOf(3_000L, 1_000L), sessions.sessions(Sport.CYCLING).first().map { it.plannedStartAt })
        assertEquals(listOf(2_000L), sessions.sessions(fromMs = 1_500, toMs = 3_000).first().map { it.plannedStartAt })
    }

    @Test
    fun `intervals origin, feedback and cascade delete`() = runTest {
        val sessionId = sessions.create(
            TestData.session().copy(
                origin = SessionOrigin.INTERVALS,
                originExternalId = "evt-42",
                originName = "Sortie Z2"
            ),
            intakes = listOf(PlannedIntake(null, TestData.intake(60, 20.0)))
        )
        sessions.updateStatus(sessionId, SessionStatus.DONE)
        sessions.saveFeedback(
            FeedbackEntity(
                sessionId = sessionId,
                effort = 3,
                form = 4,
                digestion = 2,
                symptoms = setOf(Symptom.NAUSEA, Symptom.CRAMPS),
                comment = "Trop de gels",
                createdAt = NOW
            )
        )

        val details = sessions.getDetails(sessionId)!!
        assertEquals(SessionOrigin.INTERVALS, details.session.origin)
        assertEquals("evt-42", details.session.originExternalId)
        assertEquals("Sortie Z2", details.session.originName)
        assertEquals(SessionStatus.DONE, details.session.status)
        assertEquals(setOf(Symptom.NAUSEA, Symptom.CRAMPS), details.feedback!!.symptoms)

        sessions.delete(sessionId)
        assertNull(sessions.getDetails(sessionId))
        assertTrue(sessions.intakes(sessionId).first().isEmpty())
    }

    @Test
    fun `active session is the running or paused one`() = runTest {
        assertNull(sessions.activeSession())
        val id = sessions.create(TestData.session())
        sessions.updateStatus(id, SessionStatus.PAUSED)
        assertEquals(id, sessions.activeSession()!!.id)
    }

    @Test
    fun `replacePlan replaces only pending intakes and unreferenced items`() = runTest {
        val (bar, drink, gel) = products.products.first()
        val sessionId = sessions.create(
            TestData.session(),
            items = listOf(PlannedItem(gel, 2.0), PlannedItem(bar, 1.0)),
            intakes = listOf(
                PlannedIntake(0, TestData.intake(1200, 25.0)),
                PlannedIntake(0, TestData.intake(2400, 25.0)),
                PlannedIntake(1, TestData.intake(3600, 40.0)),
                PlannedIntake(null, TestData.intake(4800, 0.0, waterMl = 200.0))
            )
        )
        val (taken, fired, _, skipped) = sessions.intakes(sessionId).first()
        sessions.setIntakeStatus(taken.id, IntakeStatus.TAKEN)
        sessions.markIntakeFired(fired.id, firedAtElapsed = 1L, firedAtWall = 2L)
        sessions.setIntakeStatus(skipped.id, IntakeStatus.SKIPPED)
        val manualId = sessions.addManualIntake(sessionId, TestData.intake(3000, 10.0))

        // Recomposition en cours de séance : le reste du plan devient 1 bidon à 1 h 30.
        sessions.replacePlan(
            sessionId,
            items = listOf(PlannedItem(drink, 1.0)),
            intakes = listOf(PlannedIntake(0, TestData.intake(5400, 30.0, waterMl = 500.0)))
        )

        val details = sessions.getDetails(sessionId)!!
        val intakes = details.orderedIntakes()
        assertEquals(listOf(1200, 2400, 3000, 4800, 5400), intakes.map { it.plannedOffsetSec })
        assertEquals(setOf(taken.id, fired.id, skipped.id, manualId), intakes.dropLast(1).map { it.id }.toSet())
        assertEquals(IntakeStatus.PENDING, intakes.last().status)
        // Le gel (référencé par des prises conservées) reste ; la barre (prise en attente supprimée) disparaît.
        assertEquals(
            setOf(gel.id, drink.id),
            details.items.map { it.productId }.toSet()
        )
        assertEquals(gel.id, details.items.first { it.id == taken.sessionItemId }.productId)
        assertEquals(IntakeTotals(35.0, 0.0, 0.0), sessions.realizedTotals(sessionId).first())
    }

    @Test
    fun `purged rows set references to null and keep the snapshot`() = runTest {
        val gelId = products.add(ProductEntity(name = "Gel purgé", type = ProductType.GEL, carbsG = 21.0))
        val sessionId = sessions.create(
            TestData.session(),
            items = listOf(PlannedItem(products.get(gelId)!!, 1.0)),
            intakes = listOf(PlannedIntake(0, TestData.intake(600, 21.0)))
        )
        val sql = db.openHelper.writableDatabase

        sql.execSQL("DELETE FROM product WHERE id = $gelId")
        val item = sessions.getDetails(sessionId)!!.items.single()
        assertNull(item.productId)
        assertEquals("Gel purgé", item.productSnapshot().name)

        sql.execSQL("DELETE FROM session_item WHERE id = ${item.id}")
        assertNull(sessions.intakes(sessionId).first().single().sessionItemId)
    }

    @Test
    fun `an item without library product is stored by its snapshot only (ticket 013)`() = runTest {
        val gel = products.products.first().first { it.type == ProductType.GEL }
        val homemade = ProductSnapshot(name = "Gel maison 25 g", type = ProductType.HOMEMADE_GEL, carbsG = 25.0)
        val sessionId = sessions.create(TestData.session())

        sessions.replacePlan(sessionId, listOf(PlannedItem(gel, 2.0), PlannedItem(null, homemade, 4.0)), emptyList())
        sessions.replacePlan(sessionId, listOf(PlannedItem(null, homemade, 3.0)), emptyList())

        val item = sessions.details(sessionId).first()!!.items.single()
        assertNull(item.productId)
        assertEquals(3.0, item.quantity, 0.0)
        assertEquals(homemade, ProductSnapshot.fromJson(item.productSnapshotJson))
    }

    @Test
    fun `deleting a session cascades to items, intakes and feedback`() = runTest {
        val gel = products.products.first().first { it.type == ProductType.GEL }
        val sessionId = sessions.create(
            TestData.session(),
            items = listOf(PlannedItem(gel, 1.0)),
            intakes = listOf(PlannedIntake(0, TestData.intake(600, 25.0)))
        )
        sessions.saveFeedback(
            FeedbackEntity(sessionId = sessionId, effort = 3, form = 3, digestion = 1, createdAt = NOW)
        )

        sessions.delete(sessionId)

        val sql = db.openHelper.readableDatabase
        listOf("session_item", "scheduled_intake", "feedback").forEach { table ->
            sql.query("SELECT COUNT(*) FROM $table").use { cursor ->
                cursor.moveToFirst()
                assertEquals(table, 0, cursor.getInt(0))
            }
        }
        assertEquals(gel.id, products.get(gel.id)!!.id)
    }

    @Test
    fun `intake transitions are idempotent and end of session marks missed`() = runTest {
        val sessionId = sessions.create(
            TestData.session(),
            intakes = listOf(
                PlannedIntake(null, TestData.intake(600, 20.0)),
                PlannedIntake(null, TestData.intake(1200, 20.0)),
                PlannedIntake(null, TestData.intake(1800, 20.0)),
                PlannedIntake(null, TestData.intake(2400, 20.0))
            )
        )
        val (taken, skipped, fired, pending) = sessions.intakes(sessionId).first()

        assertTrue(sessions.setIntakeStatus(taken.id, IntakeStatus.TAKEN, actedAt = 10L))
        assertFalse(sessions.setIntakeStatus(taken.id, IntakeStatus.TAKEN, actedAt = 99L))
        assertFalse(sessions.markIntakeFired(taken.id, firedAtElapsed = 1L, firedAtWall = 1L))
        sessions.setIntakeStatus(skipped.id, IntakeStatus.SKIPPED)
        sessions.markIntakeFired(fired.id, firedAtElapsed = 1L, firedAtWall = 1L)

        assertEquals(2, sessions.markMissed(sessionId))
        assertEquals(0, sessions.markMissed(sessionId))

        val byId = sessions.intakes(sessionId).first().associateBy { it.id }
        assertEquals(IntakeStatus.TAKEN, byId.getValue(taken.id).status)
        assertEquals(10L, byId.getValue(taken.id).actedAt)
        assertEquals(IntakeStatus.SKIPPED, byId.getValue(skipped.id).status)
        assertEquals(IntakeStatus.MISSED, byId.getValue(fired.id).status)
        assertEquals(IntakeStatus.MISSED, byId.getValue(pending.id).status)
    }

    @Test
    fun `session stores level, distance, pause and engine inputs`() = runTest {
        val session = TestData.session(Sport.TRAIL).copy(
            intensityMode = IntensityMode.LEVEL,
            intensityValue1 = null,
            intensityLevel = IntensityLevel.TEMPO,
            distanceKm = 42.2,
            elevationGainM = 2150.5,
            status = SessionStatus.PAUSED,
            pausedAt = 5_000L,
            inputsJson = """{"formatVersion":1}"""
        )
        val stored = sessions.getDetails(sessions.create(session))!!.session

        assertEquals(session.copy(id = stored.id), stored)
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
    }
}
