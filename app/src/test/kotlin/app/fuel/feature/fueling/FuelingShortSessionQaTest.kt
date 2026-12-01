package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.ProductType
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.EngineParameters
import app.fuel.engine.composition.ProposalIssue
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.session.toSessionEntity
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * BUG-082, QA : « Proposer un plan » sur une vraie sortie de 45 min (Room en mémoire, cibles du moteur). Séance récente
 * (version 6) : l'eau est proposée et le texte « Sortie courte… » n'a pas lieu d'être. Séance enregistrée avec les
 * paramètres de la version 5 (seuil 60 min) : ancienne règle gardée (ADR 006), texte affiché et pas d'eau.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FuelingShortSessionQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private lateinit var water: ProductEntity
    private lateinit var bar: ProductEntity

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        water = add(
            ProductEntity(name = "EAU", type = ProductType.DRINK, carbsG = 0.0, volumeMl = 750.0, isFavorite = true)
        )
        bar = add(
            ProductEntity(
                name = "Protein bar X",
                type = ProductType.BAR,
                carbsG = 20.0,
                sodiumMg = 200.0,
                isFavorite = true
            )
        )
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

    private fun add(product: ProductEntity): ProductEntity = runBlocking { products.get(products.add(product))!! }

    private fun session(parameters: EngineParameters?): Long {
        val request = SessionRequest(Sport.RUNNING, IntensityMode.RPE, durationMinutes = 45.0, rpe = 5)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val entity = calculation.toSessionEntity(0L, WeatherSource.NONE)
        val stored = parameters?.let {
            entity.copy(paramsJson = PersistenceJson.encodeToString(EngineParameters.serializer(), it))
        } ?: entity
        return runBlocking { sessions.create(stored) }
    }

    private fun viewModel(sessionId: Long): FuelingViewModel {
        val vm = viewModels.track(
            FuelingViewModel(
                sessionId,
                sessions,
                products,
                PlanTemplateRepository(db.planTemplateDao()),
                SavedStateHandle()
            )
        )
        await {
            vm.state.value.takeIf { s -> !s.loading && s.targets != null && s.library.count { it.isFavorite } == 2 }
        }
        return vm
    }

    private fun FuelingUiState.quantityOf(product: ProductEntity): Double =
        lines.singleOrNull { it.productId == product.id }?.quantity ?: 0.0

    private fun FuelingUiState.shortSessionText(): Boolean =
        isShortSession(targets!!.durationHours, evaluation!!.parameters)

    @Test
    fun `Q-082-A1 recent 45 min session - water is proposed, no short session text`() {
        val vm = viewModel(session(parameters = null))
        assertNotNull("la séance doit avoir une estimation hydratation", vm.state.value.targets?.hydration)
        vm.propose()
        val s = vm.state.value
        assertEquals(250.0 / 750.0, s.quantityOf(water), 1e-9)
        assertFalse(s.shortSessionText())
        assertFalse(ProposalIssue.NO_DRINK_FAVORITE in s.issues)
        assertEquals(0.0, s.parameters.composition.minDrinkPlanMinutes, 0.0)
    }

    @Test
    fun `Q-082-A2 45 min session saved with version 5 parameters keeps the former rule`() {
        val v5 = EngineParameters.DEFAULT.copy(
            composition = EngineParameters.DEFAULT.composition.copy(minDrinkPlanMinutes = 60.0),
            schedule = EngineParameters.DEFAULT.schedule.copy(minHydrationPlanMinutes = 60.0)
        )
        val vm = viewModel(session(v5))
        vm.propose()
        val s = vm.state.value
        assertEquals(0.0, s.quantityOf(water), 0.0)
        assertTrue(s.shortSessionText())
        assertEquals(60.0, s.parameters.composition.minDrinkPlanMinutes, 0.0)
    }
}
