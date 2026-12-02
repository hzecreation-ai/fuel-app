package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.GaugeStatus
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.composition.ProposalIssue
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.session.toSessionEntity
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.ownCopiesOfModels
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * QA du ticket 013 (composer le ravito) : cibles recalculées à l'identique, garde-fous R5 visibles dans l'écran,
 * modèles avec produit supprimé. Identifiants Q-F01… (docs/tests.md § 12).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FuelingQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private lateinit var templates: PlanTemplateRepository
    private lateinit var ownModels: Map<String, ProductEntity>

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        templates = PlanTemplateRepository(db.planTemplateDao())
        ownModels = runBlocking { products.ownCopiesOfModels() }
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

    private fun entityOf(request: SessionRequest): SessionEntity {
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        return calculation.toSessionEntity(0L, WeatherSource.MANUAL)
    }

    private fun viewModel(sessionId: Long) =
        viewModels.track(FuelingViewModel(sessionId, sessions, products, templates, SavedStateHandle()))

    private fun ready(vm: FuelingViewModel): FuelingUiState =
        await { vm.state.value.takeIf { !it.loading && it.evaluation != null && it.library.isNotEmpty() } }

    /** Produit de l'utilisateur copié du modèle [key] (ticket 029 : un modèle ne va pas dans un plan). */
    private fun product(key: String): ProductEntity = ownModels.getValue(key)

    /** Q-F01 (R5) : les cibles de l'écran sont exactement celles enregistrées dans la séance. */
    @Test
    fun `Q-F01 targets recomputed from the snapshot equal the stored session targets`() {
        val requests = listOf(
            SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 150.0, rpe = 5),
            SessionRequest(
                Sport.CYCLING,
                IntensityMode.RPE,
                durationMinutes = 360.0,
                rpe = 7,
                temperatureCelsius = 35.0,
                relativeHumidityPercent = 60.0
            ),
            SessionRequest(
                Sport.CYCLING,
                IntensityMode.IF,
                durationMinutes = 85.0,
                ftpWatts = 210.0,
                intensityFactor = 0.70
            ),
            SessionRequest(Sport.RUNNING, IntensityMode.RPE, durationMinutes = 90.0, rpe = 8, temperatureCelsius = -5.0)
        )
        requests.forEach { request ->
            val entity = entityOf(request)
            val id = runBlocking { sessions.create(entity) }
            val targets = ready(viewModel(id)).targets!!
            val hydration = targets.hydration!!
            assertEquals(entity.targetCarbsGph, targets.carbsGramsPerHour, 1e-9)
            assertEquals(entity.targetCarbsTotalG, targets.carbsGramsPerHour * targets.durationHours, 1e-6)
            assertEquals(entity.targetWaterMlph, hydration.values.waterMlPerHour, 1e-9)
            assertEquals(entity.targetSodiumMgph, hydration.values.sodiumMgPerHour, 1e-9)
        }
    }

    /**
     * Q-F02 (cas limite) : séance de 6 h, cible 100 g/h (instantané illisible ⇒ cible glucides enregistrée seule),
     * seules des barres de 40 g en favori : 14 barres, dans la cible, et l'alerte « transporteurs » est levée.
     */
    @Test
    fun `Q-F02 six hours at 100 g per hour with only 40 g bars`() {
        val base = entityOf(SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 360.0, rpe = 6))
        val id = runBlocking {
            sessions.create(base.copy(inputsJson = "{}", targetCarbsGph = 100.0, targetCarbsTotalG = 600.0))
        }
        val vm = viewModel(id)
        ready(vm)
        runBlocking { products.setFavorite(product(BuiltInProducts.KEY_BAR_40G).id, true) }
        await { vm.state.value.takeIf { s -> s.library.any { it.isFavorite } } }
        vm.propose()
        val state = vm.state.value
        assertNull(state.targets!!.hydration)
        // Glouton : s'arrête dès la borne basse (600 g − 10 % = 540 g) atteinte ⇒ 14 barres = 560 g (93,3 g/h).
        assertEquals(listOf(14.0), state.lines.map { it.quantity })
        val evaluation = state.evaluation!!
        assertEquals(GaugeStatus.IN_RANGE, evaluation.gauge(Nutrient.CARBS)!!.status)
        assertNull(evaluation.gauge(Nutrient.WATER))
        assertTrue(WarningCode.GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT in evaluation.warnings)
    }

    /** Q-F03 (R5) : chaleur 6 h, barres seules : la proposition ne dépasse aucun plafond et explique l'eau manquante. */
    @Test
    fun `Q-F03 hot six hour session, bars only, proposal stays under every cap`() {
        val entity = entityOf(
            SessionRequest(
                Sport.CYCLING,
                IntensityMode.RPE,
                durationMinutes = 360.0,
                rpe = 8,
                temperatureCelsius = 35.0,
                relativeHumidityPercent = 70.0
            )
        )
        val id = runBlocking { sessions.create(entity) }
        val vm = viewModel(id)
        ready(vm)
        runBlocking { products.setFavorite(product(BuiltInProducts.KEY_BAR_40G).id, true) }
        await { vm.state.value.takeIf { s -> s.library.any { it.isFavorite } } }
        vm.propose()
        val state = vm.state.value
        val evaluation = state.evaluation!!
        assertTrue(evaluation.perHour.carbsGrams <= 120.0 + 1e-9)
        assertTrue(evaluation.perHour.sodiumMg <= 1_500.0 + 1e-9)
        assertTrue(ProposalIssue.NO_DRINK_FAVORITE in state.issues)
        assertEquals(GaugeStatus.BELOW, evaluation.gauge(Nutrient.WATER)!!.status)
    }

    /** Q-F04 (R5) : un plan saisi au-dessus des plafonds reste évaluable et porte les avertissements à afficher. */
    @Test
    fun `Q-F04 a manual plan above the caps carries the engine warnings`() {
        val entity = entityOf(SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5))
        val id = runBlocking { sessions.create(entity) }
        val vm = viewModel(id)
        val state = ready(vm)
        val bar = product(BuiltInProducts.KEY_BAR_40G)
        repeat(7) { vm.addProduct(bar) } // 280 g sur 2 h = 140 g/h
        val drink = state.ownProducts.first { it.type == ProductType.DRINK }
        repeat(14) { vm.addProduct(drink) } // 7 bidons = 3 500 mL sur 2 h = 1 750 mL/h
        val evaluation = vm.state.value.evaluation!!
        assertTrue(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluation.warnings)
        assertTrue(WarningCode.PLANNED_WATER_ABOVE_MAX in evaluation.warnings)
        assertTrue(WarningCode.GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT in evaluation.warnings)
        assertEquals(GaugeStatus.ABOVE, evaluation.gauge(Nutrient.CARBS)!!.status)
        assertEquals(GaugeStatus.ABOVE, evaluation.gauge(Nutrient.WATER)!!.status)
        assertEquals(3_500.0, evaluation.gauge(Nutrient.WATER)!!.plannedTotal, 1e-9)
    }

    /** Q-F05 : un modèle dont un produit a été supprimé s'applique sans lui (comportement documenté, hyp. 5). */
    @Test
    fun `Q-F05 a template whose product was deleted is applied without it`() {
        val entity = entityOf(SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5))
        val id = runBlocking { sessions.create(entity) }
        val vm = viewModel(id)
        val state = ready(vm)
        val gel = product(BuiltInProducts.KEY_GEL_25G)
        val own = runBlocking {
            products.add(ProductEntity(name = "Barre QA", type = ProductType.BAR, carbsG = 30.0))
        }
        val bar = await { vm.state.value.library.firstOrNull { it.id == own } }
        repeat(2) { vm.addProduct(gel) }
        vm.addProduct(bar)
        vm.saveTemplate("QA 2 h")
        val template = await { vm.state.value.templates.firstOrNull() }
        assertEquals(Sport.CYCLING, template.template.sport)
        assertEquals(120, template.template.durationMin)
        assertEquals(2, template.items.size)

        runBlocking { products.delete(own) }
        await { vm.state.value.takeIf { s -> s.library.none { it.id == own } } }
        vm.applyTemplate(template)
        assertEquals(listOf(PlanItem.keyOf(gel) to 2.0), vm.state.value.lines.map { it.key to it.quantity })
        assertNotNull(vm.state.value.evaluation)
    }
}
