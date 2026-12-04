package app.fuel.feature.home

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionPrecalculator
import app.fuel.engine.EngineParameters
import app.fuel.engine.Sport
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.MockIntervals
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Ticket 105 : les séances enregistrées de l'accueil sont lues par un seul abonnement partagé, **sans valeur
 * initiale**. Une séance Intervals.icu déjà enregistrée avant l'ouverture de l'accueil n'apparaît jamais « non
 * enregistrée » sur la vignette, et la première passe de pré-calcul ne la calcule pas (ticket 020, BUG-075).
 *
 * Garde contre un `stateIn(…, emptyMap())` : la vignette montrerait un instant l'événement sans sa séance et la
 * première passe partirait avec une liste vide (position et prévision demandées pour la séance enregistrée).
 *
 * Accueil réel ([HomeViewModel]) sur Room en mémoire, client Intervals.icu sur `MockEngine` (fausse clé), position
 * et météo simulées et comptées (mêmes faux que [PrecalculationAfterDeleteTest]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SavedSessionsSharedAtOpeningTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    private val nowMillis = Instant.parse("2026-11-25T08:07:00Z").toEpochMilli()
    private val clock = Clock.fixed(Instant.ofEpochMilli(nowMillis), ZoneId.of("Europe/Paris"))
    private val intervals = MockIntervals(clock)
    private val repository = UpcomingWorkoutsRepository(intervals.source, nowMillis = { nowMillis })
    private val profiles = inMemoryProfileRepository()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var profile: UserProfile

    /** Météo simulée : garde le départ de chaque prévision demandée (une séance = un départ). */
    private class RecordingWeather : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        val starts = CopyOnWriteArrayList<Instant>()

        override suspend fun forecastAt(
            latitude: Double,
            longitude: Double,
            startAt: Instant
        ): NetworkResult<WeatherForecast> {
            starts += startAt
            return NetworkResult.Success(WeatherForecast(14.0, 70.0, startAt))
        }
    }

    private class CountingLocation : CoarseLocationProvider {
        val calls = AtomicInteger()

        override fun hasPermission() = true

        override suspend fun current(): Coordinates {
            calls.incrementAndGet()
            return Coordinates(45.76, 4.84)
        }
    }

    /** Fil des passes (`Dispatchers.Default`, comme en production), qui compte les tâches lancées et finies (BUG-194). */
    private class PassDispatcher : CoroutineDispatcher() {
        val started = AtomicInteger()
        private val finished = AtomicInteger()

        val idle: Boolean
            get() = finished.get() == started.get()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            started.incrementAndGet()
            Dispatchers.Default.dispatch(
                context,
                Runnable {
                    try {
                        block.run()
                    } finally {
                        finished.incrementAndGet()
                    }
                }
            )
        }
    }

    private val weather = RecordingWeather()
    private val location = CountingLocation()
    private val passes = PassDispatcher()
    private val precalculator = SessionPrecalculator(weather, location, clock = clock, dispatcher = passes)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        runBlocking {
            profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 230) }
            profile = profiles.profile.first()
            intervals.connect()
        }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    /** Séance de l'appli liée à l'événement « Seuil 3 x 12 min » (92000003, aujourd'hui 18 h). */
    private fun linkedSession() = SessionEntity(
        sport = Sport.CYCLING,
        plannedStartAt = EVENT_START.toEpochMilli(),
        durationMin = 75,
        intensityMode = IntensityMode.IF,
        intensityValue1 = 0.85,
        status = SessionStatus.PLANNED,
        origin = SessionOrigin.INTERVALS,
        originExternalId = EVENT,
        originName = "Seuil 3 x 12 min",
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 80.0,
        targetCarbsTotalG = 100.0,
        targetWaterMlph = 600.0,
        targetSodiumMgph = 500.0,
        calcDetailsJson = "{}"
    )

    private fun workout(id: String): PlannedWorkout = repository.state.value.workouts.orEmpty().single { it.id == id }

    @Test
    fun `a session saved before opening the home is never shown unsaved nor precomputed`() {
        // Séance déjà enregistrée et semaine Intervals.icu déjà chargée avant l'ouverture : seule la lecture des
        // séances enregistrées peut retarder le lien sur la vignette.
        val id = runBlocking {
            repository.refresh(force = true)
            sessions.create(linkedSession())
        }
        assertNotNull(repository.state.value.workouts)

        val home = HomeViewModel(
            sessions,
            PlanTemplateRepository(db.planTemplateDao()),
            clock,
            upcomingRepository = repository,
            profileRepository = profiles,
            precalculator = precalculator
        )
        viewModels.track(home)
        val shown = CopyOnWriteArrayList<UpcomingItem>()
        viewModels.launchInBackground {
            home.upcoming.collect { ui -> ui.items.firstOrNull { it.workout.id == EVENT }?.let(shown::add) }
        }
        awaitCondition("vignette reliée et première passe de pré-calcul finie") {
            shown.lastOrNull()?.savedSessionId == id && passes.started.get() > 0 && passes.idle &&
                precalculator.get(workout(OTHER), profile, EngineParameters.DEFAULT) != null
        }

        // (a) Dès qu'elle apparaît, la vignette est reliée à la séance enregistrée (jamais « non enregistrée »).
        assertTrue(shown.isNotEmpty())
        assertFalse(
            "vignette affichée un instant sans sa séance enregistrée : ${shown.map { it.savedSessionId }}",
            shown.any { it.savedSessionId != id }
        )
        // (b) La première passe ne calcule pas la séance enregistrée : seule l'autre séance complète (92000001).
        assertNull(precalculator.get(workout(EVENT), profile, EngineParameters.DEFAULT))
        assertFalse("prévision demandée pour la séance enregistrée", EVENT_START in weather.starts)
        assertEquals(1, weather.starts.size)
        assertEquals(1, location.calls.get())
        assertEquals("une seule passe à l'ouverture", 1, passes.started.get())
    }

    private companion object {
        const val EVENT = "92000003"
        const val OTHER = "92000001"
        val EVENT_START: Instant = Instant.parse("2026-11-25T17:00:00Z")
    }
}
