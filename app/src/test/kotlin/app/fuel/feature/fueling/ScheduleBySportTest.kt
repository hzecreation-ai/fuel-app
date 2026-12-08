package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.EngineParameters
import app.fuel.engine.Sport
import app.fuel.engine.SportRules
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitValue
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
 * Échéancier par sport (ticket 112, CA1, CA3, CA8) : `ScheduleViewModel` construit l'échéancier avec les réglages
 * effectifs du sport de la séance ouverte (`parameters.scheduleFor(sport)`) et les expose à l'écran
 * (`ScheduleUiState.scheduleParameters`, bornes du compteur d'intervalle).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScheduleBySportTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private val profiles = inMemoryProfileRepository()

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

    /** Séance de 2 h du [sport] (ressenti 5), plan de 4 gels de 25 g ; [parameters] : paramètres enregistrés. */
    private fun session(sport: Sport, parameters: EngineParameters? = null): Long {
        val request = SessionRequest(sport, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val entity = calculation.toSessionEntity(0L, WeatherSource.NONE).let { entity ->
            parameters?.let {
                entity.copy(paramsJson = PersistenceJson.encodeToString(EngineParameters.serializer(), it))
            } ?: entity
        }
        return runBlocking {
            val gel = products.products.first().first { it.builtInKey == "generic_gel_25g" }
            sessions.create(entity, items = listOf(PlannedItem(gel, 4.0)))
        }
    }

    private fun ready(id: Long): ScheduleUiState {
        val vm = viewModels.track(ScheduleViewModel(id, sessions, profiles, SavedStateHandle()))
        return awaitValue { vm.state.value.takeIf { !it.loading } }
    }

    @Test
    fun `every land sport of the catalogue keeps the common schedule`() {
        // La natation (ticket 084-c) a son échéancier : son écran arrive au 084-g.
        Sport.entries.filter { it.waterVenues.isEmpty() }.forEach { sport ->
            val state = ready(session(sport))
            // Règles communes (CA8) : mêmes horaires, mêmes bornes 5–120 min, réglages effectifs = bloc `schedule`.
            assertEquals(sport.name, listOf(20.0, 40.0, 80.0, 100.0), state.schedule!!.intakes.map { it.atMinutes })
            assertEquals(sport.name, 5..120, IntervalSteps.bounds(state.scheduleParameters))
            assertEquals(sport.name, state.parameters.scheduleFor(sport), state.scheduleParameters)
            assertEquals(sport.name, state.parameters.schedule, state.scheduleParameters)
        }
    }

    @Test
    fun `the schedule follows the rules of the sport of the opened session`() {
        // Paramètres enregistrés construits pour le test : règle non commune pour le trail seulement.
        val parameters = EngineParameters.DEFAULT.copy(
            sportRules = EngineParameters.DEFAULT.sportRules + (Sport.TRAIL to SportRules(noCarbFirstMinutes = 30.0))
        )

        val trail = ready(session(Sport.TRAIL, parameters))
        assertEquals(parameters.scheduleFor(Sport.TRAIL), trail.scheduleParameters)
        assertEquals(30.0, trail.scheduleParameters.noCarbFirstMinutes, 0.0)
        val first = trail.schedule!!.intakes.first().atMinutes
        assertTrue("première prise du trail à $first min, avant la fenêtre de 30 min", first >= 30.0)

        // Même jeu de paramètres, autre sport : règles communes, horaires inchangés.
        val cycling = ready(session(Sport.CYCLING, parameters))
        assertEquals(parameters.schedule, cycling.scheduleParameters)
        assertEquals(listOf(20.0, 40.0, 80.0, 100.0), cycling.schedule!!.intakes.map { it.atMinutes })
    }
}
