package app.fuel.data.repository

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Stock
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

/**
 * BUG-155 : annuler une séance démarrée par erreur. En une transaction, la séance en cours ou en pause redevient
 * prévue (même id), ses prises reviennent en attente (stock rendu), plan et horaires sont conservés, et rien
 * n'apparaît dans l'historique.
 */
@RunWith(RobolectricTestRunner::class)
class SessionCancelStartTest {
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

    /** Séance prévue (départ dans 1 h) avec un gel au plan, trois prises et un intervalle de 20 min ; son id. */
    private suspend fun planned(gel: Long): Long {
        val product = products.get(gel)!!
        val intakes = (1..3).map { i ->
            PlannedIntake(
                0,
                TestData.intake(offsetSec = 1200 * i, carbsG = 25.0)
                    .copy(portionsJson = Stock.encode(Stock.portionsOf(listOf(gel to 1.0))))
            )
        }
        val id = sessions.create(
            TestData.session(plannedStartAt = NOW + HOUR).copy(status = SessionStatus.PLANNED),
            items = listOf(PlannedItem(product, 3.0)),
            intakes = intakes
        )
        sessions.replaceSchedule(id, listOf(PlannedItem(product, 3.0)), intakes, intervalMinutes = 20)
        return id
    }

    /** Démarrage tel que le fait le contrôleur : réglages figés, `RUNNING`, heure de départ. */
    private suspend fun start(id: Long) {
        val session = sessions.get(id)!!
        sessions.update(
            session.copy(
                status = SessionStatus.RUNNING,
                startedAt = NOW,
                hydrationRhythmMin = 15,
                sipRemindersEnabled = true
            )
        )
    }

    @Test
    fun `a running session becomes planned again with the same id, intakes pending and stock given back`() = runTest {
        val gel = products.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0, stock = 10.0))
        val id = planned(gel)
        val itemsBefore = sessions.getDetails(id)!!.items
        val offsetsBefore = sessions.getDetails(id)!!.orderedIntakes().map { it.plannedOffsetSec to it.carbsG }
        start(id)
        val (first, second, third) = sessions.getDetails(id)!!.orderedIntakes()
        sessions.markIntakeFired(first.id, firedAtElapsed = 42L)
        sessions.setIntakeStatus(first.id, IntakeStatus.TAKEN)
        sessions.setIntakeStatus(second.id, IntakeStatus.SKIPPED)
        sessions.setIntakeStatus(third.id, IntakeStatus.MISSED, actedAt = null)
        assertEquals(9.0, products.get(gel)!!.stock!!, 0.0)

        assertTrue(sessions.cancelStart(id))

        val session = sessions.get(id)!!
        assertEquals(SessionStatus.PLANNED, session.status)
        assertNull(session.startedAt)
        assertNull(session.pausedAt)
        assertNull(session.endedAt)
        assertEquals(0L, session.pausedTotalMs)
        assertNull(session.sipRemindersEnabled)
        // Horaires conservés : intervalle, rythme et prises (heures, quantités).
        assertEquals(20, session.intakeIntervalMin)
        assertEquals(15, session.hydrationRhythmMin)
        val details = sessions.getDetails(id)!!
        assertEquals(itemsBefore, details.items)
        assertEquals(offsetsBefore, details.orderedIntakes().map { it.plannedOffsetSec to it.carbsG })
        details.orderedIntakes().forEach {
            assertEquals(IntakeStatus.PENDING, it.status)
            assertNull(it.actedAt)
            assertNull(it.firedAtWall)
            assertNull(it.firedAtElapsed)
        }
        // Le gel noté « Pris » retourne au stock.
        assertEquals(10.0, products.get(gel)!!.stock!!, 0.0)
        // Rien dans l'historique (avant la fin prévue, la séance est « à venir »), plus de séance active.
        assertTrue(sessions.history(nowMs = NOW + HOUR).first().none { it.session.id == id })
        assertNull(sessions.activeSession())
        assertEquals(1, sessions.sessions().first().size)
    }

    @Test
    fun `a paused session is cancelled too, its pause is cleared`() = runTest {
        val gel = products.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0))
        val id = planned(gel)
        start(id)
        sessions.update(
            sessions.get(id)!!.copy(status = SessionStatus.PAUSED, pausedAt = NOW + 60_000L, pausedTotalMs = 30_000L)
        )

        assertTrue(sessions.cancelStart(id))

        val session = sessions.get(id)!!
        assertEquals(SessionStatus.PLANNED, session.status)
        assertNull(session.pausedAt)
        assertEquals(0L, session.pausedTotalMs)
    }

    @Test
    fun `only a running or paused session can be cancelled`() = runTest {
        val gel = products.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0))
        for (status in listOf(
            SessionStatus.DRAFT,
            SessionStatus.PLANNED,
            SessionStatus.DONE,
            SessionStatus.ABANDONED
        )) {
            val id = planned(gel)
            sessions.update(sessions.get(id)!!.copy(status = status, startedAt = NOW))
            val before = sessions.getDetails(id)!!
            assertFalse(sessions.cancelStart(id))
            assertEquals(before, sessions.getDetails(id))
        }
        assertFalse(sessions.cancelStart(9_999L))
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
        const val HOUR = 3_600_000L
    }
}
