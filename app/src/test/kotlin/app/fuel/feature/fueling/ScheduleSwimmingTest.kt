package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitValue
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 084-g (CA2, CA3, CA7) : horaires d'une séance d'eau libre avec ravitaillement (toutes les 30 min, première
 * prise à 60 min, boissons en prises, aucune piste « boire en continu ») ; piscine : aucun plan. Un trail garde ses
 * 20 min (contre-épreuve 2 du 112).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScheduleSwimmingTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private val profiles = inMemoryProfileRepository()

    private fun swim(venue: WaterVenue, minutes: Double) = SessionRequest(
        sport = Sport.SWIMMING,
        intensityMode = IntensityMode.LEVEL,
        durationMinutes = minutes,
        level = IntensityLevel.TEMPO,
        bodyMassKg = 68.0,
        waterVenue = venue,
        waterTemperatureCelsius = 20.0,
        wetsuit = venue == WaterVenue.OPEN_WATER,
        feedSupport = venue == WaterVenue.OPEN_WATER
    )

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun save(request: SessionRequest, withPlan: Boolean): Long = runBlocking {
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val library = products.products.first()
        val gel = library.first { it.builtInKey == "generic_gel_25g" }
        val drink = library.first { it.builtInKey == "generic_drink_500ml_60gpl" }
        sessions.create(
            calculation.toSessionEntity(0L, WeatherSource.NONE),
            items = if (withPlan) listOf(PlannedItem(gel, 4.0), PlannedItem(drink, 1.0)) else emptyList()
        )
    }

    private fun ready(id: Long): ScheduleUiState {
        val vm = viewModels.track(ScheduleViewModel(id, sessions, profiles, SavedStateHandle()))
        return awaitValue { vm.state.value.takeIf { !it.loading } }
    }

    @Test
    fun `open water 3 h - intakes every 30 min from 60, drinks placed in intakes, none in the last 15 min`() {
        val state = ready(save(swim(WaterVenue.OPEN_WATER, 180.0), withPlan = true))
        val schedule = state.schedule!!

        assertEquals("30", state.intervalText)
        assertEquals(30, state.sportInterval)
        assertFalse(state.continuousHydration)
        // Aucune piste « boire en continu » : la boisson est dans les prises.
        assertNull(state.hydration)
        assertTrue(schedule.intakes.all { it.atMinutes in listOf(60.0, 90.0, 120.0, 150.0) })
        assertEquals(60.0, schedule.intakes.minOf { it.atMinutes }, 1e-9)
        assertTrue(schedule.intakes.none { it.atMinutes > 180.0 - 15.0 })
        assertEquals(500.0, schedule.waterMl, 1e-9)
        assertEquals(4 * 25.0 + 30.0, schedule.carbsGrams, 1e-9)
        // Les boissons sont des lignes à placer, et l'intervalle du sport ne s'enregistre pas au profil.
        assertEquals(2, state.addableLines.size)
        assertFalse(state.canSaveDefaultInterval)
        // Bornes de la natation (20 à 45 min).
        assertEquals(20.0, state.scheduleParameters.minIntervalMinutes, 1e-9)
        assertEquals(45.0, state.scheduleParameters.maxIntervalMinutes, 1e-9)
    }

    @Test
    fun `pool - no plan, nothing to schedule`() {
        val state = ready(save(swim(WaterVenue.POOL, 60.0), withPlan = false))
        assertTrue(state.lines.isEmpty())
        assertNull(state.schedule)
        assertNull(state.hydration)
    }

    @Test
    fun `trail keeps the profile interval of 20 min and its continuous drinking`() {
        val trail = SessionRequest(Sport.TRAIL, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5)
        val state = ready(save(trail, withPlan = true))
        assertEquals("20", state.intervalText)
        assertNull(state.sportInterval)
        assertTrue(state.continuousHydration)
        assertTrue(state.schedule!!.intakes.all { it.atMinutes.toInt() % 20 == 0 })
    }
}
