package app.fuel.reminders

import android.app.Application
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductType
import app.fuel.data.model.Stock
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.testing.LiveFixtures
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * Ticket 049, CA4 : « Pris », « Sauté » et « Annuler » de la séance en cours (écran, notification ou montre passent
 * tous par `decide` / `undo`) décomptent et rétablissent le stock, sans double décompte.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveStockTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private var now = 1_700_000_000_000L

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private lateinit var controller: LiveSessionController

    private object NoEffects : LiveEffects {
        override fun showReminder(sessionId: Long, reminder: LiveReminder) = Unit

        override fun cancelReminder(key: String) = Unit

        override fun cancelReminders() = Unit

        override fun syncService(snapshot: LiveSnapshot?) = Unit
    }

    private class MemoryDevice : LiveSessionDevice(RuntimeEnvironment.getApplication()) {
        var id: Long? = null

        override fun owns(sessionId: Long) = id == sessionId

        override fun mark(sessionId: Long) {
            id = sessionId
        }

        override fun clear() {
            id = null
        }
    }

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        db = FuelDatabase.createInMemory(context)
        sessions = SessionRepository(db.sessionDao()) { now }
        products = ProductRepository(db.productDao()) { now }
        controller = LiveSessionController(
            context,
            sessions,
            inMemoryProfileRepository(),
            clock = { now },
            elapsedClock = { 5_000_000L },
            device = MemoryDevice(),
            effects = NoEffects
        )
    }

    @After
    fun tearDown() = db.close()

    private fun stockOf(id: Long) = runBlocking { products.get(id)!!.stock!! }

    @Test
    fun `taken, repeated, skipped and undone from the live session keep the stock exact`() {
        val gel =
            runBlocking {
                products.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0, stock = 5.0))
            }
        val bar =
            runBlocking {
                products.add(ProductEntity(name = "Barre", type = ProductType.BAR, carbsG = 40.0, stock = 2.0))
            }
        val portions = Stock.encode(Stock.portionsOf(listOf(gel to 1.0, bar to 0.5)))
        val id = runBlocking {
            sessions.create(
                LiveFixtures.plannedEntity(),
                intakes = LiveFixtures.plannedIntakes(2).map {
                    it.copy(intake = it.intake.copy(portionsJson = portions))
                }
            )
        }
        runBlocking { controller.start(id) }
        val (first, second) = runBlocking { sessions.getDetails(id)!!.orderedIntakes() }

        // « Pris » depuis l'écran, puis la même action depuis la notification (ignorée).
        runBlocking { controller.decide(id, first.id, IntakeStatus.TAKEN) }
        runBlocking { controller.decide(id, first.id, IntakeStatus.TAKEN) }
        assertEquals(4.0, stockOf(gel), 0.0)
        assertEquals(1.5, stockOf(bar), 0.0)

        // « Annuler » dans les 5 s : la prise redevient en attente, le stock est rétabli.
        runBlocking { controller.undo(id, first.id, IntakeStatus.PENDING) }
        assertEquals(5.0, stockOf(gel), 0.0)
        assertEquals(2.0, stockOf(bar), 0.0)

        // « Sauté » ne décompte rien.
        runBlocking { controller.decide(id, second.id, IntakeStatus.SKIPPED) }
        assertEquals(5.0, stockOf(gel), 0.0)
    }
}
