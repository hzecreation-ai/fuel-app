package app.fuel.feature.session

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionPrecalculator
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.IntervalsSportTypes
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 084-h (CA2) : séance de natation Intervals.icu ouverte dans Nouvelle séance, depuis l'accueil (calcul direct,
 * ticket 022) et depuis la liste « Choisir une séance » (018). Piscine ou eau libre selon le type, sans ravitaillement,
 * eau par défaut, sans position ni prévision, et un résultat sans météo de l'air (note du 084-f).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SwimmingIntervalsFlowTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val zone = ZoneId.of("Europe/Paris")

    // Mercredi 9 décembre 2026, 09:00 à Paris.
    private val clock = Clock.fixed(Instant.parse("2026-12-09T08:00:00Z"), zone)
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    /** Prévision et position comptées : une séance d'eau ne doit jamais les demander. */
    private class CountingWeather : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        var calls = 0

        override suspend fun forecastAt(latitude: Double, longitude: Double, startAt: Instant) =
            NetworkResult.Success(WeatherForecast(30.0, 50.0, startAt)).also { calls++ }
    }

    private class CountingLocation : CoarseLocationProvider {
        var calls = 0

        override fun hasPermission() = true

        override suspend fun current(): Coordinates = Coordinates(45.76, 4.84).also { calls++ }
    }

    private val weather = CountingWeather()
    private val location = CountingLocation()

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { clock.millis() })
        // Profil vélo avec FTP : rien du vélo ne doit passer à la natation.
        runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 250, weightKg = 70.0) } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun swim(venue: WaterVenue) = PlannedWorkout(
        id = "83000002", name = "Traversée du lac", category = "RACE_B", typeLabel = IntervalsSportTypes.typeOf(venue),
        sport = IntervalsSportTypes.sportOf(IntervalsSportTypes.typeOf(venue)),
        start = LocalDateTime.parse("2026-12-10T09:00:00"), durationMinutes = 90, intensityFactor = null,
        level = IntensityLevel.TEMPO, ftpWatts = null, plannedWorkJoules = null, distanceKm = 4.0,
        trainingLoad = 80, carbsPerHour = null, missing = emptySet(), waterVenue = venue
    )

    private fun viewModel(workout: PlannedWorkout? = null) = viewModels.track(
        newSessionViewModel(
            profiles,
            sessions,
            clock,
            savedState = SavedStateHandle(),
            weatherProvider = weather,
            locationProvider = location,
            intervalsWorkout = workout
        )
    )

    @Test
    fun `an OpenWaterSwim opened from home is calculated as open water without feed support`() {
        val vm = viewModel(swim(WaterVenue.OPEN_WATER))
        awaitCondition { !vm.state.value.autoCalculating }

        val state = vm.state.value
        assertEquals(SessionStep.RESULT, state.step)
        val request = state.calculation!!.request
        assertEquals(waterSport, request.sport)
        assertEquals(WaterVenue.OPEN_WATER, request.waterVenue)
        assertFalse(request.feedSupport)
        assertNull(request.waterTemperatureCelsius)
        assertNull(request.ftpWatts)
        assertNull(request.plannedWorkJoules)
        assertEquals(SessionOrigin.INTERVALS, state.form!!.origin.origin)
        assertEquals(WeatherSource.NONE, state.form!!.weatherSource)
        // Bandeau du résultat : la source seule, jamais la météo de l'air (note du 084-f).
        assertFalse(ResultScreenModel.showsAirConditions(state.calculation!!))
        assertEquals(0, weather.calls)
        assertEquals(0, location.calls)
    }

    @Test
    fun `a Swim opened from home is calculated as a pool swim`() {
        val vm = viewModel(swim(WaterVenue.POOL))
        awaitCondition { !vm.state.value.autoCalculating }

        val request = vm.state.value.calculation!!.request
        assertEquals(WaterVenue.POOL, request.waterVenue)
        assertFalse(request.feedSupport)
        assertEquals(0, weather.calls)
        assertEquals(0, location.calls)
    }

    @Test
    fun `picking an OpenWaterSwim in the list prefills the open water form`() {
        val vm = viewModel()
        awaitCondition { vm.state.value.form != null }

        vm.pickWorkout(swim(WaterVenue.OPEN_WATER))

        val form = vm.state.value.form
        assertNotNull(form)
        assertEquals(waterSport, form!!.sport)
        assertEquals(WaterVenue.OPEN_WATER, form.venue)
        assertFalse(form.feedSupport)
        assertEquals("", form.waterTemperatureText)
        assertFalse(form.wetsuit)
        assertEquals("1", form.durationHoursText)
        assertEquals("30", form.durationMinutesText)
        assertEquals(swim(WaterVenue.OPEN_WATER), vm.state.value.intervals.applied)
        assertEquals(0, weather.calls)
        assertEquals(0, location.calls)
    }

    /** Revue + QA du 084-h : le pré-calcul de l'accueil (025) garde l'eau libre, sans ravitaillement ni météo. */
    @Test
    fun `the home pre-calculation of an OpenWaterSwim keeps open water without feed support`() = runBlocking {
        val profile = profiles.profile.first()
        val precalculator =
            SessionPrecalculator(weather, location, clock = clock, dispatcher = Dispatchers.Unconfined)
        val lake = swim(WaterVenue.OPEN_WATER)

        precalculator.precompute(listOf(lake), profile)

        val result = precalculator.get(lake, profile, SessionCalculator().parameters)
        assertNotNull(result)
        val request = result!!.calculation.request
        assertEquals(waterSport, request.sport)
        assertEquals(WaterVenue.OPEN_WATER, request.waterVenue)
        assertFalse(request.feedSupport)
        assertNull(request.waterTemperatureCelsius)
        assertNull(request.ftpWatts)
        assertEquals(WeatherSource.NONE, result.form.weatherSource)
        assertEquals(0, weather.calls)
        assertEquals(0, location.calls)
    }
}
