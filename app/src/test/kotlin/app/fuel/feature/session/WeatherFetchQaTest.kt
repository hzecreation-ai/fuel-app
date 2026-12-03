package app.fuel.feature.session

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.StartDay
import app.fuel.engine.Sport
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkResult
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * QA ticket 011 : cas limites de « Récupérer la météo » (réponse tardive, départ modifié, rotation).
 * Les tests `@Ignore` documentent des bugs ouverts : retirer l'annotation une fois le bug corrigé.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WeatherFetchQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))

    /** Fournisseur qui ne répond que lorsque le test complète [answer] (requête « en vol »). */
    private class SlowWeather : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        val answer = CompletableDeferred<NetworkResult<WeatherForecast>>()
        val starts = mutableListOf<Instant>()

        override suspend fun forecastAt(
            latitude: Double,
            longitude: Double,
            startAt: Instant
        ): NetworkResult<WeatherForecast> {
            starts += startAt
            return answer.await()
        }
    }

    private class FixedLocation : CoarseLocationProvider {
        override fun hasPermission() = true

        override suspend fun current() = Coordinates(48.8566, 2.3522)
    }

    private val weather = SlowWeather()
    private val forecast = NetworkResult.Success(WeatherForecast(18.4, 72.0, Instant.parse("2026-11-25T09:00:00Z")))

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

    private fun viewModel() = viewModels.track(
        newSessionViewModel(
            profiles,
            sessions,
            clock,
            savedState = SavedStateHandle(),
            weatherProvider = weather,
            locationProvider = FixedLocation()
        )
    )

    private fun NewSessionViewModel.form() = requireNotNull(state.value.form)

    @Test
    fun `tomorrow departure is sent as tomorrow in UTC`() {
        val vm = viewModel()
        vm.edit { it.copy(startTimeText = "07:00", startDay = StartDay.TOMORROW) }

        vm.fetchWeather()
        weather.answer.complete(forecast)

        // 26/11 7 h à Paris = 6 h UTC.
        assertEquals(Instant.parse("2026-11-26T06:00:00Z"), weather.starts.single())
    }

    @Test
    fun `a second tap while loading does not start a second request`() {
        val vm = viewModel()
        vm.edit { it.copy(startTimeText = "10:30") }

        vm.fetchWeather()
        vm.fetchWeather()
        assertEquals(WeatherFetch.Loading, vm.state.value.weather)
        weather.answer.complete(forecast)

        assertEquals(1, weather.starts.size)
        assertEquals(WeatherFetch.Idle, vm.state.value.weather)
    }

    @Test
    fun `a value typed while loading is not overwritten by the late answer`() {
        val vm = viewModel()
        vm.edit { it.copy(startTimeText = "10:30") }
        vm.fetchWeather()

        vm.edit { it.copy(temperatureText = "25", weatherFromForecast = false) }
        weather.answer.complete(forecast)

        assertEquals("25", vm.form().temperatureText)
        assertEquals(WeatherSource.MANUAL, vm.form().weatherSource)
    }

    @Test
    fun `changing the departure after a fetch no longer claims a forecast for the departure time`() {
        val vm = viewModel()
        vm.edit { it.copy(startTimeText = "10:30") }
        vm.fetchWeather()
        weather.answer.complete(forecast)
        assertEquals(WeatherSource.AUTO, vm.form().weatherSource)

        vm.edit { it.copy(startDay = StartDay.TOMORROW) }

        assertNotEquals(WeatherSource.AUTO, vm.form().weatherSource)
    }
}
