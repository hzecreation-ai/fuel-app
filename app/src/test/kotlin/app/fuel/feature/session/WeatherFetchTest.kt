package app.fuel.feature.session

import android.Manifest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.weather.ForecastCoverage
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** « Récupérer la météo » (ticket 011) : pré-remplissage `AUTO`, échecs non bloquants, coordonnées non gardées. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WeatherFetchTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))

    private class FakeWeather(var result: NetworkResult<WeatherForecast>) : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        val calls = mutableListOf<Triple<Double, Double, Instant>>()
        var coverage = ForecastCoverage.COVERED

        override fun coverage(startAt: Instant) = coverage

        override suspend fun forecastAt(
            latitude: Double,
            longitude: Double,
            startAt: Instant
        ): NetworkResult<WeatherForecast> {
            calls += Triple(latitude, longitude, startAt)
            return result
        }
    }

    private class FakeLocation(var granted: Boolean = true, var position: Coordinates? = Coordinates(48.8566, 2.3522)) :
        CoarseLocationProvider {
        override fun hasPermission() = granted

        override suspend fun current() = position
    }

    private val forecast = WeatherForecast(18.4, 72.0, Instant.parse("2026-11-25T09:00:00Z"))
    private val weather = FakeWeather(NetworkResult.Success(forecast))
    private val location = FakeLocation()

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        runTest { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle()) = viewModels.track(
        NewSessionViewModel(
            profiles,
            sessions,
            clock,
            savedState = handle,
            weatherProvider = weather,
            locationProvider = location
        )
    )

    private fun NewSessionViewModel.form() = requireNotNull(state.value.form)

    @Test
    fun `success fills temperature and humidity for the departure time with AUTO source`() {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        vm.edit { it.copy(startTimeText = "10:30") }

        vm.fetchWeather()

        assertEquals("18,4", vm.form().temperatureText)
        assertEquals("72", vm.form().humidityText)
        assertEquals(WeatherSource.AUTO, vm.form().weatherSource)
        assertEquals(WeatherFetch.Idle, vm.state.value.weather)
        // 10 h 30 à Paris = 9 h 30 UTC.
        assertEquals(Instant.parse("2026-11-25T09:30:00Z"), weather.calls.single().third)
        // Coordonnées jamais gardées dans l'état sauvegardé (HYD-2 CA3).
        val saved = handle.keys().joinToString { handle.get<Any>(it).toString() }
        assertFalse(saved.contains("48.85") || saved.contains("2.35"))
    }

    @Test
    fun `editing a prefilled value turns the source to MANUAL`() {
        val vm = viewModel()
        vm.edit { it.copy(startTimeText = "10:30") }
        vm.fetchWeather()

        vm.edit { it.copy(temperatureText = "20", weatherFromForecast = false) }

        assertEquals(WeatherSource.MANUAL, vm.form().weatherSource)
    }

    @Test
    fun `network failures keep the form unchanged and show a non-blocking message`() {
        val cases = mapOf(
            NetworkError.NoNetwork to WeatherFailure.NO_NETWORK,
            NetworkError.Timeout to WeatherFailure.TIMEOUT,
            NetworkError.NoData to WeatherFailure.NO_FORECAST,
            NetworkError.Http(503) to WeatherFailure.SERVICE,
            NetworkError.InvalidResponse to WeatherFailure.SERVICE
        )
        cases.forEach { (error, failure) ->
            weather.result = NetworkResult.Failure(error)
            val vm = viewModel()
            vm.edit { it.copy(startTimeText = "10:30", temperatureText = "25") }

            vm.fetchWeather()

            assertEquals(WeatherFetch.Failed(failure), vm.state.value.weather)
            assertEquals("25", vm.form().temperatureText)
            assertEquals(WeatherSource.MANUAL, vm.form().weatherSource)
            // Le calcul reste possible (HYD-2 CA2).
            vm.edit { it.copy(durationHoursText = "1", intensityFactorText = "0,7") }
            vm.calculate()
            assertEquals(SessionStep.RESULT, vm.state.value.step)
        }
    }

    @Test
    fun `no permission, no position or no start time give a message without network call`() {
        location.granted = false
        val vm = viewModel()
        vm.edit { it.copy(startTimeText = "10:30") }
        vm.fetchWeather()
        assertEquals(WeatherFetch.Failed(WeatherFailure.PERMISSION_DENIED), vm.state.value.weather)

        location.granted = true
        location.position = null
        vm.fetchWeather()
        assertEquals(WeatherFetch.Failed(WeatherFailure.NO_LOCATION), vm.state.value.weather)

        location.position = Coordinates(48.85, 2.35)
        vm.edit { it.copy(startTimeText = "") }
        vm.fetchWeather()
        assertEquals(WeatherFetch.Failed(WeatherFailure.START_TIME_NEEDED), vm.state.value.weather)

        vm.onLocationPermissionDenied()
        assertEquals(WeatherFetch.Failed(WeatherFailure.PERMISSION_DENIED), vm.state.value.weather)
        vm.dismissWeatherMessage()
        assertEquals(WeatherFetch.Idle, vm.state.value.weather)
        assertTrue(weather.calls.isEmpty())
    }

    @Test
    fun `past or too far departure gets its own message before any location request (BUG-022, R7)`() {
        var located = 0
        val counting = object : CoarseLocationProvider {
            override fun hasPermission() = true

            override suspend fun current(): Coordinates {
                located++
                return Coordinates(48.85, 2.35)
            }
        }
        val vm = viewModels.track(
            NewSessionViewModel(
                profiles,
                sessions,
                clock,
                savedState = SavedStateHandle(),
                weatherProvider = weather,
                locationProvider = counting
            )
        )
        vm.edit { it.copy(startTimeText = "10:30") }

        weather.coverage = ForecastCoverage.PAST
        vm.fetchWeather()
        assertEquals(WeatherFetch.Failed(WeatherFailure.PAST_START), vm.state.value.weather)

        weather.coverage = ForecastCoverage.TOO_FAR
        vm.fetchWeather()
        assertEquals(WeatherFetch.Failed(WeatherFailure.OUT_OF_RANGE), vm.state.value.weather)
        assertEquals(0, located)
        assertTrue(weather.calls.isEmpty())
    }

    @Test
    fun `changing the departure keeps the values but drops AUTO, restoring it brings AUTO back (BUG-019)`() {
        val vm = viewModel()
        vm.edit { it.copy(startTimeText = "10:30") }
        vm.fetchWeather()

        vm.edit { it.copy(startTimeText = "11:00") }
        assertTrue(vm.form().forecastOutdated)
        assertEquals(WeatherSource.MANUAL, vm.form().weatherSource)
        assertEquals("18,4", vm.form().temperatureText)

        // Même départ écrit autrement : toujours la prévision de ce départ.
        vm.edit { it.copy(startTimeText = "10h30") }
        assertFalse(vm.form().forecastOutdated)
        assertEquals(WeatherSource.AUTO, vm.form().weatherSource)
    }

    @Test
    fun `departure changed while loading discards the answer with a message (BUG-020)`() {
        val pending = CompletableDeferred<NetworkResult<WeatherForecast>>()
        val slow = object : WeatherProvider {
            override val attributionUrl = "https://open-meteo.com/"

            override suspend fun forecastAt(latitude: Double, longitude: Double, startAt: Instant) = pending.await()
        }
        val vm = viewModels.track(
            NewSessionViewModel(
                profiles,
                sessions,
                clock,
                savedState = SavedStateHandle(),
                weatherProvider = slow,
                locationProvider = location
            )
        )
        vm.edit { it.copy(startTimeText = "10:30") }
        vm.fetchWeather()

        vm.edit { it.copy(startDay = StartDay.TOMORROW) }
        pending.complete(NetworkResult.Success(forecast))

        assertEquals("", vm.form().temperatureText)
        assertEquals(WeatherFetch.Failed(WeatherFailure.DEPARTURE_CHANGED), vm.state.value.weather)
    }

    @Test
    fun `outdated forecast shows the departure changed hint instead of the forecast label`() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val vm = viewModel()
        vm.edit { it.copy(startTimeText = "10:30") }
        vm.fetchWeather()
        vm.edit { it.copy(startTimeText = "12:00") }
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }
        val app = RuntimeEnvironment.getApplication()

        composeRule.onNodeWithText(
            app.getString(R.string.weather_departure_changed)
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.weather_forecast_filled)).assertDoesNotExist()
    }

    @Test
    fun `without providers the weather button is not offered`() {
        val vm = viewModels.track(NewSessionViewModel(profiles, sessions, clock, savedState = SavedStateHandle()))

        assertFalse(vm.state.value.weatherAvailable)
        vm.fetchWeather()
        assertNull(weather.calls.firstOrNull())
    }

    @Test
    fun `button fills the fields and shows the Open-Meteo attribution`() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val vm = viewModel()
        vm.edit { it.copy(startTimeText = "10:30") }
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }
        val app = RuntimeEnvironment.getApplication()

        composeRule.onNodeWithText(app.getString(R.string.weather_fetch)).performScrollTo().performClick()

        composeRule.onNodeWithText(app.getString(R.string.weather_attribution)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("18,4").assertIsDisplayed()
        assertEquals(WeatherSource.AUTO, vm.form().weatherSource)
    }

    @Test
    fun `failure message is shown and the fields stay editable`() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        weather.result = NetworkResult.Failure(NetworkError.NoNetwork)
        val vm = viewModel()
        vm.edit { it.copy(startTimeText = "10:30") }
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }
        val app = RuntimeEnvironment.getApplication()

        composeRule.onNodeWithText(app.getString(R.string.weather_fetch)).performScrollTo().performClick()

        composeRule.onNodeWithText(app.getString(R.string.weather_error_network)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.weather_attribution)).assertDoesNotExist()
    }
}
