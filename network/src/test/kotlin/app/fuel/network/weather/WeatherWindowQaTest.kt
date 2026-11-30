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
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA BUG-033 : fenêtre météo à cheval sur minuit, au changement d'heure, en fin d'horizon (16 jours). */
class WeatherWindowQaTest {
    private fun at(time: String) = Instant.parse(time)

    private fun success(result: NetworkResult<WeatherForecast>) = (result as NetworkResult.Success).value

    /** Créneaux horaires UTC de [from] (inclus) pendant [hours] heures, températures [temperature] (indice). */
    private fun slots(from: String, hours: Int, temperature: (Int) -> Double?) = (0 until hours).map {
        HourlySlot(at(from).plus(Duration.ofHours(it.toLong())).epochSecond, temperature(it), 60.0 + it)
    }

    @Test
    fun `six hour session across midnight weights both days`() {
        // 21:00 → 03:00 UTC : créneaux 21 h et 3 h à 30 min, 22 h à 2 h à 60 min.
        val night = slots("2026-12-01T20:00:00Z", 9) { 20.0 - it } // 20 h : 20 °C … 4 h : 12 °C
        val forecast = success(WeatherWindow.of(night, at("2026-12-01T21:00:00Z"), at("2026-12-02T03:00:00Z")))

        // 21 h 19 °C ×30, 22 h 18, 23 h 17, 0 h 16, 1 h 15, 2 h 14 ×60, 3 h 13 ×30 ⇒ 5 760 / 360 = 16 °C.
        assertEquals(16.0, forecast.temperatureCelsius, 1e-9)
        assertEquals(13.0, forecast.minTemperatureCelsius, 1e-9)
        assertEquals(19.0, forecast.peakTemperatureCelsius, 1e-9)
        assertEquals(at("2026-12-01T21:00:00Z"), forecast.forecastTime)
    }

    @Test
    fun `daylight saving change - the window is real time, not wall clock`() {
        // 29/03/2026, Paris : 01:00 → 05:00 heure locale = 00:00 → 03:00 UTC (3 h réelles).
        val spring = slots("2026-03-28T23:00:00Z", 6) { 4.0 + it }
        val forecast = success(WeatherWindow.of(spring, at("2026-03-29T00:00:00Z"), at("2026-03-29T03:00:00Z")))

        // 0 h 5 °C ×30, 1 h 6 ×60, 2 h 7 ×60, 3 h 8 ×30 ⇒ 1 170 / 180 = 6,5 °C.
        assertEquals(6.5, forecast.temperatureCelsius, 1e-9)
        assertEquals(8.0, forecast.peakTemperatureCelsius, 1e-9)
    }

    @Test
    fun `departure at a half hour gives equal weights to both neighbours`() {
        val hours = slots("2026-12-01T09:00:00Z", 4) { 10.0 + 2 * it } // 9 h 10, 10 h 12, 11 h 14, 12 h 16
        // 10:30 → 11:30 : le créneau 10 h vaut pour 9:30–10:30 (0 min), 11 h pour 10:30–11:30 (60 min).
        val forecast = success(WeatherWindow.of(hours, at("2026-12-01T10:30:00Z"), at("2026-12-01T11:30:00Z")))
        assertEquals(14.0, forecast.temperatureCelsius, 1e-9)

        // 10:00 → 11:00 : 10 h (30 min) et 11 h (30 min) ⇒ 13 °C.
        val half = success(WeatherWindow.of(hours, at("2026-12-01T10:00:00Z"), at("2026-12-01T11:00:00Z")))
        assertEquals(13.0, half.temperatureCelsius, 1e-9)
    }

    @Test
    fun `exactly half of the window covered is accepted, just below is refused`() {
        val hours = slots("2026-12-01T10:00:00Z", 2) { 20.0 } // 10 h et 11 h seulement (fin 11:30)
        // 10:30 → 12:30 : couvert 10:30 → 11:30 = 60 / 120 min ⇒ accepté.
        assertTrue(WeatherWindow.of(hours, at("2026-12-01T10:30:00Z"), at("2026-12-01T12:30:00Z")).isSuccess())
        // 10:30 → 12:31 : 60 / 121 min ⇒ refusé.
        assertEquals(
            NetworkResult.Failure(NetworkError.NoData),
            WeatherWindow.of(hours, at("2026-12-01T10:30:00Z"), at("2026-12-01T12:31:00Z"))
        )
    }

    private fun NetworkResult<WeatherForecast>.isSuccess() = this is NetworkResult.Success

    @Test
    fun `departure in 15 days 23 h with the end beyond the horizon`() = runTest {
        val now = at("2026-12-01T08:10:00Z")
        val start = at("2026-12-17T07:00:00Z") // 383 h après l'heure courante (8 h) : dernier créneau couvert
        val requests = mutableListOf<HttpRequestData>()
        // Réponse réaliste : 1 h passée + 384 h ⇒ créneaux de 7 h le 01/12 à 7 h le 17/12.
        val times = (0..384).map { at("2026-12-01T07:00:00Z").plus(Duration.ofHours(it.toLong())).epochSecond }
        val temperatures = times.map { 10.0 }
        val body = """{"hourly":{"time":$times,"temperature_2m":$temperatures,"relative_humidity_2m":$temperatures}}"""
        val engine = MockEngine { request ->
            requests += request
            respond(body, headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val client = OpenMeteoClient(HttpClientFactory.create(engine), Clock.fixed(now, ZoneOffset.UTC))

        assertEquals(ForecastCoverage.COVERED, client.coverage(start))
        // 30 min couvertes sur 6 h : hors horizon, sans requête (BUG-047, test suivant).
        assertEquals(ForecastCoverage.TOO_FAR, client.coverage(start, Duration.ofHours(6)))
        // 30 min sur 1 h (seuil de 50 % atteint) : requête, forecast_hours plafonné à 384 (pas d'erreur 400).
        assertEquals(ForecastCoverage.COVERED, client.coverage(start, Duration.ofHours(1)))
        val result = client.forecastFor(48.86, 2.35, start, Duration.ofHours(1))

        assertEquals("384", requests.single().url.parameters["forecast_hours"])
        assertEquals(10.0, (result as NetworkResult.Success).value.temperatureCelsius, 1e-9)
    }

    @Test
    fun `departure in 15 days 23 h - a request known to be useless should not be sent`() = runTest {
        val now = at("2026-12-01T08:10:00Z")
        val start = at("2026-12-17T07:00:00Z")
        val requests = mutableListOf<HttpRequestData>()
        val engine = MockEngine { request ->
            requests += request
            respond("{}")
        }
        val client = OpenMeteoClient(HttpClientFactory.create(engine), Clock.fixed(now, ZoneOffset.UTC))

        client.forecastFor(48.86, 2.35, start, Duration.ofHours(6))

        // CA4 « pas de requête inutile » : au plus 30 min sur 6 h dans l'horizon, le seuil de 50 % est inatteignable.
        assertTrue("requête envoyée alors que la fenêtre est hors horizon à plus de 50 % (BUG-047)", requests.isEmpty())
    }
}
