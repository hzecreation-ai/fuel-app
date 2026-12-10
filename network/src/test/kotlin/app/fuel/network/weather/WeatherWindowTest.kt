package app.fuel.network.weather

import app.fuel.network.common.HttpClientFactory
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Météo sur la fenêtre départ → fin (BUG-033 CA2) : moyennes pondérées, écart, heure la plus chaude. */
class WeatherWindowTest {
    private fun at(time: String) = Instant.parse(time)

    private fun slot(time: String, temperature: Double?, humidity: Double? = 60.0) =
        HourlySlot(at(time).epochSecond, temperature, humidity)

    private val morning = listOf(
        slot("2026-12-01T09:00:00Z", 14.0, 80.0),
        slot("2026-12-01T10:00:00Z", 18.0, 70.0),
        slot("2026-12-01T11:00:00Z", 20.0, 60.0),
        slot("2026-12-01T12:00:00Z", 24.0, 50.0),
        slot("2026-12-01T13:00:00Z", 30.0, 40.0)
    )

    private fun success(result: NetworkResult<WeatherForecast>) = (result as NetworkResult.Success).value

    @Test
    fun `10_00 to 12_30 weights each hour by its share of the window`() {
        val forecast = success(WeatherWindow.of(morning, at("2026-12-01T10:00:00Z"), at("2026-12-01T12:30:00Z")))

        // 10 h : 30 min, 11 h : 60 min, 12 h : 60 min ; 9 h et 13 h hors fenêtre.
        // (18 × 30 + 20 × 60 + 24 × 60) / 150 = 21,2 °C ; (70 × 30 + 60 × 60 + 50 × 60) / 150 = 58 %.
        assertEquals(21.2, forecast.temperatureCelsius, 1e-9)
        assertEquals(58.0, requireNotNull(forecast.relativeHumidityPercent), 1e-9)
        assertEquals(18.0, forecast.minTemperatureCelsius, 1e-9)
        assertEquals(24.0, forecast.peakTemperatureCelsius, 1e-9)
        assertEquals(50.0, requireNotNull(forecast.peakRelativeHumidityPercent), 1e-9)
        assertEquals(at("2026-12-01T10:00:00Z"), forecast.forecastTime)
    }

    @Test
    fun `a window inside a single hour keeps that hour`() {
        val forecast = success(WeatherWindow.of(morning, at("2026-12-01T10:40:00Z"), at("2026-12-01T11:10:00Z")))

        assertEquals(20.0, forecast.temperatureCelsius, 1e-9)
        assertEquals(20.0, forecast.minTemperatureCelsius, 1e-9)
        assertEquals(20.0, forecast.peakTemperatureCelsius, 1e-9)
    }

    @Test
    fun `missing end of horizon is ignored while half of the window stays covered`() {
        val partial = morning.map {
            if (it.time >=
                at("2026-12-01T12:00:00Z").epochSecond
            ) {
                it.copy(temperature = null)
            } else {
                it
            }
        }

        val forecast = success(WeatherWindow.of(partial, at("2026-12-01T10:00:00Z"), at("2026-12-01T12:30:00Z")))
        // 10 h (30 min) et 11 h (60 min) : 90 / 150 min couvertes.
        assertEquals((18.0 * 30 + 20.0 * 60) / 90, forecast.temperatureCelsius, 0.05)

        val mostlyMissing = WeatherWindow.of(partial, at("2026-12-01T11:00:00Z"), at("2026-12-01T13:30:00Z"))
        assertEquals(NetworkResult.Failure(NetworkError.NoData), mostlyMissing)
    }

    @Test
    fun `humidity unknown everywhere gives a temperature without humidity`() {
        val dry = morning.map { it.copy(humidity = null) }

        val forecast = success(WeatherWindow.of(dry, at("2026-12-01T10:00:00Z"), at("2026-12-01T12:00:00Z")))

        assertNull(forecast.relativeHumidityPercent)
        assertNull(forecast.peakRelativeHumidityPercent)
    }

    @Test
    fun `client asks for the hours up to the end of the session and averages the window`() = runTest {
        val now = at("2026-12-01T08:10:00Z")
        val requests = mutableListOf<HttpRequestData>()
        val times = (7..14).map { at("2026-12-01T%02d:00:00Z".format(it)).epochSecond }
        val body = """{"hourly":{"time":$times,
            "temperature_2m":[10,12,18,18,20,24,30,31],
            "relative_humidity_2m":[90,85,70,70,60,50,40,40]}}"""
        val engine = MockEngine { request ->
            requests += request
            respond(body, headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val client = OpenMeteoClient(HttpClientFactory.create(engine), Clock.fixed(now, ZoneOffset.UTC))

        val result = client.forecastFor(48.86, 2.35, at("2026-12-01T10:00:00Z"), Duration.ofMinutes(150))

        // Fin 12 h 30 ⇒ créneau 13 h à 5 h de l'heure courante (8 h) : 5 + 2 heures demandées.
        assertEquals("7", requests.single().url.parameters["forecast_hours"])
        val forecast = success(result)
        assertEquals(21.2, forecast.temperatureCelsius, 1e-9)
        assertEquals(24.0, forecast.peakTemperatureCelsius, 1e-9)
    }

    @Test
    fun `departure beyond the horizon or in the past makes no request`() = runTest {
        val now = at("2026-12-01T08:10:00Z")
        val requests = mutableListOf<HttpRequestData>()
        val engine = MockEngine { request ->
            requests += request
            respond("{}")
        }
        val client = OpenMeteoClient(HttpClientFactory.create(engine), Clock.fixed(now, ZoneOffset.UTC))

        val far = client.forecastFor(48.86, 2.35, now.plus(Duration.ofDays(17)), Duration.ofHours(2))
        val past = client.forecastFor(48.86, 2.35, now.minus(Duration.ofHours(3)), Duration.ofHours(2))

        assertEquals(NetworkResult.Failure(NetworkError.NoData), far)
        assertEquals(NetworkResult.Failure(NetworkError.NoData), past)
        assertTrue(requests.isEmpty())
    }
}
