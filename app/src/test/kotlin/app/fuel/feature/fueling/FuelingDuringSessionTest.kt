package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Note M8 de la revue du ticket 013, vérifiée au ticket 015 : « Composer le ravito » reste en lecture seule pendant
 * une séance (`RUNNING` / `PAUSED`) ou après ; recomposer après une prise `TAKEN` ne change pas le total au
 * rechargement (aucun enregistrement possible, donc aucun doublon d'éléments).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FuelingDuringSessionTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private lateinit var gel: ProductEntity

    // BUG-036 : ViewModels arrêtés avant la fermeture de la base.
    private val viewModels = ViewModelTracker()

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        gel = runBlocking { products.products.first().first { it.builtInKey == "generic_gel_25g" } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun <T : Any> await(block: () -> T?): T = runBlocking {
        withTimeout(5_000) {
            var value = block()
            while (value == null) {
                delay(10)
                value = block()
            }
            value
        }
    }

    private fun totalQuantity(id: Long) = runBlocking { sessions.getDetails(id)!!.items.sumOf { it.quantity } }

    @Test
    fun `plan cannot be saved once the session has started, totals stay the same after an intake is taken`() {
        for (status in listOf(SessionStatus.RUNNING, SessionStatus.PAUSED, SessionStatus.DONE)) {
            val id = runBlocking {
                sessions.create(
                    LiveFixtures.plannedEntity(),
                    items = listOf(PlannedItem(gel, 4.0)),
                    intakes = LiveFixtures.plannedIntakes(4).map { PlannedIntake(0, it.intake) }
                )
            }
            runBlocking {
                val session = sessions.get(id)!!
                sessions.update(session.copy(status = status, startedAt = 0))
                val first = sessions.getDetails(id)!!.orderedIntakes().first()
                sessions.setIntakeStatus(first.id, IntakeStatus.TAKEN)
            }
            val vm =
                viewModels.track(
                    FuelingViewModel(
                        id,
                        sessions,
                        products,
                        PlanTemplateRepository(db.planTemplateDao()),
                        SavedStateHandle()
                    )
                )
            val state = await { vm.state.value.takeIf { !it.loading && it.library.isNotEmpty() } }
            assertTrue(state.lines.isNotEmpty())
            assertFalse("$status : enregistrement refusé", state.canSave)
            vm.adjust(state.lines.first().key, increase = true)
            vm.savePlan()
            assertEquals("$status : total inchangé", 4.0, totalQuantity(id), 1e-9)
            val reloaded =
                viewModels.track(
                    FuelingViewModel(
                        id,
                        sessions,
                        products,
                        PlanTemplateRepository(db.planTemplateDao()),
                        SavedStateHandle()
                    )
                )
            val again = await { reloaded.state.value.takeIf { !it.loading && it.library.isNotEmpty() } }
            assertEquals(4.0, again.lines.sumOf { it.quantity }, 1e-9)
        }
    }
}
