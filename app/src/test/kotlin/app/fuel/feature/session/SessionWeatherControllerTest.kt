package app.fuel.feature.session

import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionForm
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.weather.ForecastCoverage
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.testing.TestClocks
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 091 : contrôleur météo de « Nouvelle séance », sans ViewModel (ticket 011, BUG-020, BUG-033, BUG-046). */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionWeatherControllerTest {
    private val clock = TestClocks.fixed()

    /** Départ aujourd'hui à 14:00 (Paris), 2 h. */
    private val form = SessionForm(startTimeText = "14:00", durationHoursText = "2")

    private val forecast = WeatherForecast(
        temperatureCelsius = 21.0,
        relativeHumidityPercent = 55.0,
        forecastTime = Instant.parse("2026-11-25T13:00:00Z")
    )

    private class FakeWeather(var result: NetworkResult<WeatherForecast>) : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        val calls = mutableListOf<Pair<Instant, Duration>>()
        var coverage = ForecastCoverage.COVERED

        /** Réponse retenue jusqu'à [CompletableDeferred.complete] (récupération en cours). */
        var gate: CompletableDeferred<Unit>? = null

        override fun coverage(startAt: Instant) = coverage

        override suspend fun forecastAt(latitude: Double, longitude: Double, startAt: Instant) =
            error("forecastFor attendu")

        override suspend fun forecastFor(
            latitude: Double,
            longitude: Double,
            startAt: Instant,
            duration: Duration
        ): NetworkResult<WeatherForecast> {
            calls += startAt to duration
            gate?.await()
            return result
        }
    }

    private class FakeLocation(var granted: Boolean = true, var here: Coordinates? = Coordinates(45.2, 5.7)) :
        CoarseLocationProvider {
        var reads = 0

        override fun hasPermission() = granted

        override suspend fun current(): Coordinates? {
            reads++
            return here
        }
    }

    private val weather = FakeWeather(NetworkResult.Success(forecast))
    private val location = FakeLocation()
    private val state = MutableStateFlow(NewSessionUiState(form = form))
    private var formChanges = 0

    private fun TestScope.controller() =
        SessionWeatherController(weather, location, clock, backgroundScope, state) { formChanges++ }

    private fun editForm(transform: (SessionForm) -> SessionForm) =
        state.update { it.copy(form = transform(it.form!!)) }

    @Test
    fun `fetch fills the form from the forecast of the whole window`() = runTest {
        val controller = controller()

        controller.fetch()
        runCurrent()

        val filled = state.value.form!!
        assertEquals(WeatherFetch.Idle, state.value.weather)
        assertEquals("21", filled.temperatureText)
        assertEquals(WeatherSource.AUTO, filled.weatherSource)
        assertEquals(1, formChanges)
        assertEquals(listOf(Instant.parse("2026-11-25T13:00:00Z") to Duration.ofHours(2)), weather.calls)
        assertEquals("https://open-meteo.com/", controller.attributionUrl)
    }

    @Test
    fun `without permission nothing is read and the user is told`() = runTest {
        location.granted = false
        val controller = controller()

        controller.fetch()
        runCurrent()

        assertEquals(WeatherFetch.Failed(WeatherFailure.PERMISSION_DENIED), state.value.weather)
        assertEquals(0, location.reads)
        assertTrue(weather.calls.isEmpty())
        assertFalse(controller.hasPermission())
    }

    @Test
    fun `a start time is needed, and the horizon is checked before the position`() = runTest {
        val controller = controller()
        editForm { it.copy(startTimeText = "") }
        controller.fetch()
        assertEquals(WeatherFetch.Failed(WeatherFailure.START_TIME_NEEDED), state.value.weather)

        editForm { it.copy(startTimeText = "14:00") }
        weather.coverage = ForecastCoverage.TOO_FAR
        controller.fetch()
        runCurrent()

        assertEquals(WeatherFetch.Failed(WeatherFailure.OUT_OF_RANGE), state.value.weather)
        assertEquals(0, location.reads)
        assertEquals(form.copy(startTimeText = "14:00"), state.value.form)
    }

    @Test
    fun `no position or no network leave the form untouched`() = runTest {
        val controller = controller()
        location.here = null
        controller.fetch()
        runCurrent()
        assertEquals(WeatherFetch.Failed(WeatherFailure.NO_LOCATION), state.value.weather)

        location.here = Coordinates(45.2, 5.7)
        weather.result = NetworkResult.Failure(NetworkError.NoNetwork)
        controller.fetch()
        runCurrent()

        assertEquals(WeatherFetch.Failed(WeatherFailure.NO_NETWORK), state.value.weather)
        assertEquals(form, state.value.form)
        assertEquals(0, formChanges)
    }

    @Test
    fun `fetch waits while calculating, but the calculation itself can start it (BUG-054, BUG-044)`() = runTest {
        val controller = controller()
        state.update { it.copy(calculating = true) }

        controller.fetch()
        runCurrent()
        assertTrue(weather.calls.isEmpty())

        controller.startFetch()
        runCurrent()
        assertEquals(1, weather.calls.size)
        assertEquals("21", state.value.form!!.temperatureText)
    }

    @Test
    fun `a departure or a duration changed during the fetch drops the forecast (BUG-020, BUG-033 R2)`() = runTest {
        val controller = controller()
        weather.gate = CompletableDeferred()
        controller.fetch()
        runCurrent()
        assertEquals(WeatherFetch.Loading, state.value.weather)
        // Pas de deuxième requête pendant un chargement.
        controller.fetch()
        assertEquals(1, weather.calls.size)

        editForm { it.copy(startTimeText = "15:00") }
        weather.gate!!.complete(Unit)
        runCurrent()
        assertEquals(WeatherFetch.Failed(WeatherFailure.DEPARTURE_CHANGED), state.value.weather)
        assertEquals("", state.value.form!!.temperatureText)

        weather.gate = CompletableDeferred()
        controller.fetch()
        runCurrent()
        editForm { it.copy(durationHoursText = "3") }
        weather.gate!!.complete(Unit)
        runCurrent()
        assertEquals(WeatherFetch.Failed(WeatherFailure.DURATION_CHANGED), state.value.weather)
        assertEquals(0, formChanges)
    }

    @Test
    fun `a forecast arriving on the result screen no longer changes the form (BUG-046)`() = runTest {
        val controller = controller()
        weather.gate = CompletableDeferred()
        controller.fetch()
        runCurrent()

        state.update { it.copy(step = SessionStep.RESULT) }
        weather.gate!!.complete(Unit)
        runCurrent()

        assertEquals(WeatherFetch.Idle, state.value.weather)
        assertEquals(form, state.value.form)
    }

    @Test
    fun `an outdated forecast is fetched again after a typing pause, once per window (BUG-033 CA3, BUG-045)`() =
        runTest {
            val controller = controller()
            controller.fetch()
            runCurrent()
            assertFalse(controller.needsRefresh())

            editForm { it.copy(startTimeText = "16:00") }
            assertTrue(controller.needsRefresh())
            controller.refreshOutdated()
            advanceTimeBy(1_499)
            runCurrent()
            assertEquals(1, weather.calls.size)

            advanceTimeBy(2)
            runCurrent()
            assertEquals(2, weather.calls.size)
            assertEquals(Instant.parse("2026-11-25T15:00:00Z"), weather.calls.last().first)
            assertFalse(controller.needsRefresh())
        }

    @Test
    fun `a pending refresh can be cancelled, and manual weather is never overwritten (BUG-046)`() = runTest {
        val controller = controller()
        controller.fetch()
        runCurrent()

        editForm { it.copy(startTimeText = "16:00") }
        controller.refreshOutdated()
        controller.cancelRefresh()
        advanceUntilIdle()
        assertEquals(1, weather.calls.size)

        editForm { it.withManualTemperature("12") }
        assertFalse(controller.needsRefresh())
        state.update { it.copy(form = it.form!!.copy(temperatureText = "", humidityText = "")) }
        state.update { it.copy(step = SessionStep.RESULT) }
        assertFalse(controller.needsRefresh())
    }

    @Test
    fun `refusal and dismissal only change the message`() = runTest {
        val controller = controller()

        controller.onPermissionDenied()
        assertEquals(WeatherFetch.Failed(WeatherFailure.PERMISSION_DENIED), state.value.weather)
        controller.dismissMessage()

        assertEquals(WeatherFetch.Idle, state.value.weather)
        assertEquals(form, state.value.form)
        assertNull(state.value.form!!.forecastDeparture)
    }
}
