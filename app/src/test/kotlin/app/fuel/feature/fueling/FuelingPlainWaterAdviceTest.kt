package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.composition.GaugeStatus
import app.fuel.engine.composition.Nutrient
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 055 : « Proposer un plan » sur une vraie sortie de 55 min, course facile (Room en mémoire, cibles du moteur :
 * ~ 11 g de glucides, 275 mL, 234 mg), favoris sans eau plate. ISO ta sodium 250 mL apporte l'eau (10 g, 67 mg) : le
 * sodium sort de sa zone, alors qu'avec une eau plate le gel salé l'y ramènerait. La raison « Ajoute de l'eau à tes
 * favoris… » s'affiche, tutoyée. Avec une eau plate en favori, même à 0 en stock, elle n'apparaît pas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FuelingPlainWaterAdviceTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private lateinit var iso: ProductEntity

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        iso = add(
            ProductEntity(
                name = "ISO ta sodium",
                type = ProductType.DRINK,
                carbsG = 30.0,
                sodiumMg = 200.0,
                volumeMl = 750.0,
                isFavorite = true
            )
        )
        add(
            ProductEntity(name = "Gel salé", type = ProductType.GEL, carbsG = 10.0, sodiumMg = 200.0, isFavorite = true)
        )
        add(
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

    private fun session(): Long {
        val request = SessionRequest(Sport.RUNNING, IntensityMode.RPE, durationMinutes = 55.0, rpe = 3)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        return runBlocking { sessions.create(calculation.toSessionEntity(0L, WeatherSource.NONE)) }
    }

    private fun proposed(favorites: Int): FuelingUiState {
        val vm = viewModels.track(
            FuelingViewModel(
                session(),
                sessions,
                products,
                PlanTemplateRepository(db.planTemplateDao()),
                SavedStateHandle()
            )
        )
        await {
            vm.state.value.takeIf { s ->
                !s.loading && s.targets != null && s.library.count { it.isFavorite } == favorites
            }
        }
        vm.propose()
        return vm.state.value
    }

    private fun FuelingUiState.status(nutrient: Nutrient) = evaluation!!.gauge(nutrient)!!.status

    @Test
    fun `Q-055-A1 no plain water favorite - the sugary drink brings the water and the advice is shown`() {
        val s = proposed(favorites = 3)
        assertTrue("${s.lines}", s.lines.any { it.productId == iso.id && it.quantity > 0.0 })
        assertEquals(GaugeStatus.IN_RANGE, s.status(Nutrient.WATER))
        val outOfZone = s.status(Nutrient.CARBS) != GaugeStatus.IN_RANGE ||
            s.status(Nutrient.SODIUM) != GaugeStatus.IN_RANGE
        assertTrue("${s.evaluation!!.gauges}", outOfZone)
        assertTrue("${s.issues}", ProposalIssue.ADD_PLAIN_WATER_FAVORITE in s.issues)
        val resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        val texts = s.issues.map { it.text(resources, s.parameters) }
        assertTrue(
            "$texts",
            "Ajoute de l'eau à tes favoris pour mieux ajuster les glucides et le sodium." in texts
        )
    }

    @Test
    fun `Q-055-A2 a plain water favorite, even with a stock of 0, prevents the advice`() {
        add(
            ProductEntity(
                name = "EAU",
                type = ProductType.DRINK,
                carbsG = 0.0,
                volumeMl = 750.0,
                isFavorite = true,
                stock = 0.0
            )
        )
        val s = proposed(favorites = 4)
        assertFalse("${s.issues}", ProposalIssue.ADD_PLAIN_WATER_FAVORITE in s.issues)
    }
}
