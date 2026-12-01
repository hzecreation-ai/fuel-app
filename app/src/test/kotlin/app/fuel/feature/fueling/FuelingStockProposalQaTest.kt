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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 050, revue et QA : « Proposer un plan » limité au stock, sur une vraie base (Room en mémoire) et une vraie
 * séance vélo de 2 h (cibles glucides, eau et sodium du moteur).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FuelingStockProposalQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private var sessionId = 0L

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        val request = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        sessionId = runBlocking { sessions.create(calculation.toSessionEntity(0L, WeatherSource.NONE)) }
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

    private fun viewModel(favorites: Int): FuelingViewModel {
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
            vm.state.value.takeIf { s ->
                !s.loading && s.targets != null && s.library.count { it.isFavorite } == favorites
            }
        }
        return vm
    }

    private fun FuelingUiState.quantityOf(product: ProductEntity): Double =
        lines.singleOrNull { it.productId == product.id }?.quantity ?: 0.0

    @Test
    fun `Q-050-7 a tracked salt tablet is limited to its stock and named when it runs short`() {
        val gel = add(ProductEntity(name = "Gel QA", type = ProductType.GEL, carbsG = 25.0, isFavorite = true))
        val drink = add(
            ProductEntity(name = "Eau QA", type = ProductType.DRINK, carbsG = 0.0, volumeMl = 500.0, isFavorite = true)
        )
        val tablet = add(
            ProductEntity(
                name = "Pastille comptée",
                type = ProductType.SALT_TABLET,
                carbsG = 0.0,
                sodiumMg = 100.0,
                isFavorite = true,
                stock = 1.0
            )
        )
        val vm = viewModel(favorites = 3)
        assertNotNull("la séance doit avoir une cible sodium", vm.state.value.targets?.hydration)
        vm.propose()
        val s = vm.state.value
        assertEquals(1.0, s.quantityOf(tablet), 0.0)
        assertTrue(s.quantityOf(gel) > 0.0)
        assertTrue(s.quantityOf(drink) > 0.0)
        assertTrue("${s.issues}", ProposalIssue.STOCK_INSUFFICIENT in s.issues)
        assertEquals(listOf("Pastille comptée"), s.stockShortNames)
        // CA4 : la proposition ne réserve rien.
        assertEquals(1.0, runBlocking { products.get(tablet.id)!!.stock }!!, 0.0)

        // Stock fractionnaire (1,9 après une prise partielle) : toujours une seule pastille.
        runBlocking { products.setStock(tablet.id, 1.9) }
        await { vm.state.value.library.firstOrNull { it.id == tablet.id }?.takeIf { it.stock == 1.9 } }
        vm.propose()
        assertEquals(1.0, vm.state.value.quantityOf(tablet), 0.0)
    }

    @Test
    fun `Q-050-8 mixed plan - a limited gel and an untracked drink`() {
        val gel = add(
            ProductEntity(name = "Gel compté", type = ProductType.GEL, carbsG = 25.0, isFavorite = true, stock = 2.0)
        )
        val drink = add(
            ProductEntity(
                name = "Boisson QA",
                type = ProductType.DRINK,
                carbsG = 30.0,
                volumeMl = 500.0,
                isFavorite = true,
                stock = 1.0
            )
        )
        // Une boisson n'a jamais de stock (049) : la valeur passée est ignorée à l'enregistrement.
        assertEquals(null, drink.stock)
        val vm = viewModel(favorites = 2)
        vm.propose()
        val s = vm.state.value
        assertEquals(2.0, s.quantityOf(gel), 0.0)
        assertTrue("${s.lines}", s.quantityOf(drink) > 0.0)
        assertFalse(s.stockShortNames.contains("Boisson QA"))
        if (ProposalIssue.STOCK_INSUFFICIENT in s.issues) assertEquals(listOf("Gel compté"), s.stockShortNames)
        assertEquals(2.0, runBlocking { products.get(gel.id)!!.stock }!!, 0.0)
    }

    @Test
    fun `Q-050-9 every favorite sold out - empty plan, stock reason with the three names`() {
        val names = listOf("Gel énergie citron vert", "Barre céréales abricot", "Pâte de fruits coing")
        val types = listOf(ProductType.GEL, ProductType.BAR, ProductType.FOOD)
        names.zip(types).forEach { (name, type) ->
            add(ProductEntity(name = name, type = type, carbsG = 25.0, isFavorite = true, stock = 0.0))
        }
        val vm = viewModel(favorites = 3)
        vm.propose()
        val s = vm.state.value
        assertTrue("${s.lines}", s.lines.isEmpty())
        assertEquals(ProposalIssue.STOCK_INSUFFICIENT, s.issues.first())
        assertFalse(ProposalIssue.CARB_TARGET_NOT_REACHED in s.issues)
        // Ordre des favoris = ordre de la bibliothèque (alphabétique).
        assertEquals(names.sorted(), s.stockShortNames)
        val text = ProposalIssue.STOCK_INSUFFICIENT.text(
            RuntimeEnvironment.getApplication().resources,
            stockShortNames = s.stockShortNames
        )
        assertTrue(text, text.contains("Barre céréales abricot, Gel énergie citron vert et Pâte de fruits coing"))
        // « Réinitialiser » efface le motif et les noms (comme les autres raisons).
        vm.reset()
        assertTrue(vm.state.value.issues.isEmpty())
        assertTrue(vm.state.value.stockShortNames.isEmpty())
    }
}
