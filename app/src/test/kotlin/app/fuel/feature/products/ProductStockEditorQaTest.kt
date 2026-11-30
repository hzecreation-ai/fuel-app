package app.fuel.feature.products

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductType
import app.fuel.data.model.Stock
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.reminders.LiveEffects
import app.fuel.reminders.LiveReminder
import app.fuel.reminders.LiveSessionController
import app.fuel.reminders.LiveSessionDevice
import app.fuel.reminders.LiveSnapshot
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * QA ticket 049 (CA2, CA4) : « Pris » depuis la notification (contrôleur de séance) pendant que l'éditeur du produit
 * est ouvert, et enchaînement Pris → Annuler → Pris de la séance en cours. Les tests `@Ignore` documentent un bug
 * ouvert : retirer l'annotation une fois corrigé.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductStockEditorQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val now = 1_700_000_000_000L
    private lateinit var db: FuelDatabase
    private lateinit var products: ProductRepository
    private lateinit var sessions: SessionRepository
    private lateinit var controller: LiveSessionController
    private val viewModels = ViewModelTracker()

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
        products = ProductRepository(db.productDao()) { now }
        sessions = SessionRepository(db.sessionDao()) { now }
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
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun stockOf(id: Long) = runBlocking { products.get(id)!!.stock!! }

    private fun <T> await(block: suspend () -> T?): T = runBlocking {
        withTimeout(5_000) {
            var value: T? = block()
            while (value == null) {
                delay(10)
                value = block()
            }
            value
        }
    }

    /** Gel au stock [stock] et séance démarrée avec deux prises d'un gel ; retourne (gel, séance, prises). */
    private fun runningSession(stock: Double): Triple<Long, Long, List<Long>> {
        val gel = runBlocking {
            products.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0, stock = stock))
        }
        val portions = Stock.encode(Stock.portionsOf(listOf(gel to 1.0)))
        val id = runBlocking {
            sessions.create(
                LiveFixtures.plannedEntity(),
                intakes = LiveFixtures.plannedIntakes(2).map {
                    it.copy(intake = it.intake.copy(portionsJson = portions))
                }
            )
        }
        runBlocking { controller.start(id) }
        return Triple(gel, id, runBlocking { sessions.getDetails(id)!!.orderedIntakes().map { it.id } })
    }

    private fun openEditor(id: Long): ProductEditorViewModel {
        val viewModel = viewModels.track(ProductEditorViewModel(products, id, null, SavedStateHandle()))
        await { viewModel.state.value.form }
        return viewModel
    }

    private fun saveAndWait(viewModel: ProductEditorViewModel) {
        viewModel.save()
        await { viewModel.state.value.takeIf { it.finished } }
    }

    @Test
    fun `taken, undo, taken again from the live session counts once`() {
        val (gel, id, intakes) = runningSession(stock = 5.0)

        runBlocking { controller.decide(id, intakes[0], IntakeStatus.TAKEN) }
        assertEquals(4.0, stockOf(gel), 0.0)
        runBlocking { controller.undo(id, intakes[0], IntakeStatus.PENDING) }
        assertEquals(5.0, stockOf(gel), 0.0)
        runBlocking { controller.decide(id, intakes[0], IntakeStatus.TAKEN) }
        runBlocking { controller.decide(id, intakes[0], IntakeStatus.TAKEN) }
        assertEquals(4.0, stockOf(gel), 0.0)
    }

    @Test
    fun `taken from the notification while the editor is open is kept when other fields are saved`() {
        val (gel, id, intakes) = runningSession(stock = 5.0)
        val editor = openEditor(gel)

        runBlocking { controller.decide(id, intakes[0], IntakeStatus.TAKEN) }
        assertEquals(4.0, stockOf(gel), 0.0)
        editor.edit { it.copy(name = "Gel citron", stockThresholdText = "3") }
        saveAndWait(editor)

        val saved = runBlocking { products.get(gel)!! }
        assertEquals("Gel citron", saved.name)
        assertEquals(4.0, saved.stock!!, 0.0)
        assertEquals(3.0, saved.stockAlertThreshold!!, 0.0)
    }

    /** BUG-078 : « + N » (achat reçu, « Elle s'ajoute au stock actuel ») écrit le stock lu à l'ouverture + N. */
    @Ignore("BUG-078 : un décompte fait pendant que l'éditeur est ouvert est écrasé par « + N », +1 ou −1")
    @Test
    fun `a purchase added while an intake was taken meanwhile keeps the deduction`() {
        val (gel, id, intakes) = runningSession(stock = 5.0)
        val editor = openEditor(gel)

        runBlocking { controller.decide(id, intakes[0], IntakeStatus.TAKEN) }
        assertEquals(4.0, stockOf(gel), 0.0)
        editor.edit { it.withStockDelta(10.0) } // « + N » : 10 reçus
        saveAndWait(editor)

        // Attendu : 4 + 10 = 14. Obtenu : 15 (5 lus à l'ouverture + 10), le gel pris est « rendu ».
        assertEquals(14.0, stockOf(gel), 0.0)
        // « Annuler » ensuite rend le gel : 15.
        runBlocking { controller.undo(id, intakes[0], IntakeStatus.PENDING) }
        assertEquals(15.0, stockOf(gel), 0.0)
    }
}
