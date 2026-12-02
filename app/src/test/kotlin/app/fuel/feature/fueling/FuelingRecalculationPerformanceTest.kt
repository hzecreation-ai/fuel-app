package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ENF-9 (ticket 020) : un « + » ou un « − » de l'écran Ravito recalcule les jauges en moins de 100 ms.
 *
 * Mesure de bout en bout côté ViewModel (`FuelingViewModel.adjust`) : nouvelle liste de lignes, sauvegarde de l'état
 * (JSON dans le `SavedStateHandle`), recalcul des 3 jauges par le moteur, publication de l'état. Plan de 12 lignes sur
 * une séance de 6 h (un plan réel en compte moins de 10). Médiane et 95e centile après échauffement ; le pire essai est
 * affiché seulement (pauses du ramasse-miettes sur un runner chargé).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FuelingRecalculationPerformanceTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private lateinit var templates: PlanTemplateRepository
    private var sessionId = 0L

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        templates = PlanTemplateRepository(db.planTemplateDao())
        val request = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 360.0, rpe = 6)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        runBlocking {
            val own = (0 until LINES).map { i ->
                val product = when (i % 3) {
                    0 -> ProductEntity(name = "Gel $i", type = ProductType.GEL, carbsG = 25.0, sodiumMg = 50.0)

                    1 -> ProductEntity(name = "Barre $i", type = ProductType.BAR, carbsG = 40.0, sodiumMg = 120.0)

                    else -> ProductEntity(
                        name = "Boisson $i",
                        type = ProductType.DRINK,
                        carbsG = 30.0,
                        sodiumMg = 300.0,
                        volumeMl = 500.0
                    )
                }
                products.get(products.add(product))!!
            }
            sessionId = sessions.create(
                calculation.toSessionEntity(0L, WeatherSource.NONE),
                items = own.map { PlannedItem(it, 1.0) }
            )
        }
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

    @Test
    fun `plus and minus on the fueling screen recalculate the gauges in less than 100 ms`() {
        val vm = viewModels.track(FuelingViewModel(sessionId, sessions, products, templates, SavedStateHandle()))
        val ready = await { vm.state.value.takeIf { !it.loading && it.evaluation != null && it.library.isNotEmpty() } }
        assertEquals(LINES, ready.lines.size)
        val keys = ready.lines.map { it.key }

        fun step(run: Int) {
            val before = vm.state.value.evaluation
            // Alternance « + » puis « − » sur une ligne différente à chaque fois : le plan reste borné.
            vm.adjust(keys[(run / 2) % keys.size], increase = run % 2 == 0)
            check(vm.state.value.evaluation !== before) { "jauges non recalculées" }
        }
        repeat(WARMUP_RUNS) { step(it) }
        val times = (0 until MEASURED_RUNS).map { run ->
            val start = System.nanoTime()
            step(run)
            (System.nanoTime() - start) / NANOS_PER_MILLI
        }.sorted()

        val median = times[times.size / 2]
        val p95 = times[minOf(times.size * 95 / 100, times.lastIndex)]
        println(
            "ENF-9 « + »/« − » écran Ravito (12 lignes) : médiane %.3f ms, p95 %.3f ms, pire %.3f ms".format(
                median,
                p95,
                times.last()
            )
        )
        assertTrue("médiane $median ms > $REQUIREMENT_MS ms", median <= REQUIREMENT_MS)
        assertTrue("95e centile $p95 ms > $REQUIREMENT_MS ms", p95 <= REQUIREMENT_MS)
    }

    private companion object {
        const val LINES = 12
        const val WARMUP_RUNS = 40
        const val MEASURED_RUNS = 200
        const val REQUIREMENT_MS = 100.0
        const val NANOS_PER_MILLI = 1_000_000.0
    }
}
