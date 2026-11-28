package app.fuel.network.weather

import app.fuel.network.common.HttpClientFactory
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.net.UnknownHostException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Client Open-Meteo avec `MockEngine` et réponses réelles enregistrées le 25/11/2026 à 14 h 22 UTC
 * (Paris, `past_hours=1`) : `forecast_paris_6h.json` (`forecast_hours=6`), `forecast_paris_384h.json`
 * (`forecast_hours=384`, derniers créneaux `null`), `error_400_latitude.json`.
 */
class OpenMeteoClientTest {
    private val now: Instant = Instant.parse("2026-11-25T14:22:15Z")
    private val clock: Clock = Clock.fixed(now, ZoneOffset.UTC)
    private val requests = mutableListOf<HttpRequestData>()

    private fun client(
        requestTimeoutMs: Long = HttpClientFactory.REQUEST_TIMEOUT_MS,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData
    ): OpenMeteoClient {
        val engine = MockEngine { request ->
            requests += request
            handler(request)
        }
        return OpenMeteoClient(HttpClientFactory.create(engine, requestTimeoutMs), clock)
    }

    private fun fixture(name: String): String = requireNotNull(javaClass.getResource("/openmeteo/$name")) {
        name
    }.readText()

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    @Test
    fun `forecast at departure hour is read from the recorded response`() = runTest {
        val client = client { json(fixture("forecast_paris_6h.json")) }

        val result = client.forecastAt(48.8566, 2.3522, Instant.parse("2026-11-25T16:10:00Z"))

        assertEquals(
            NetworkResult.Success(WeatherForecast(5.5, 91.0, Instant.parse("2026-11-25T16:00:00Z"))),
            result
        )
    }

    @Test
    fun `request uses rounded coordinates, hourly variables, GMT timezone and only the needed hours`() = runTest {
        val client = client { json(fixture("forecast_paris_384h.json")) }

        client.forecastAt(48.856614, 2.352222, Instant.parse("2026-11-26T08:00:00Z"))

        val url = requests.single().url
        assertEquals("api.open-meteo.com", url.host)
        assertEquals("/v1/forecast", url.encodedPath)
        val params = url.parameters
        assertEquals("48.86", params["latitude"])
        assertEquals("2.35", params["longitude"])
        assertEquals("temperature_2m,relative_humidity_2m", params["hourly"])
        assertEquals("GMT", params["timezone"])
        assertEquals("unixtime", params["timeformat"])
        assertEquals("1", params["past_hours"])
        // 14 h → 8 h le lendemain = 18 h d'avance, +1 (créneau visé) +1 (marge).
        assertEquals("20", params["forecast_hours"])
        assertFalse("aucune clé API", params.names().any { it.contains("key", ignoreCase = true) })
        assertEquals("https", url.protocol.name)
    }

    @Test
    fun `departure is rounded to the nearest hour`() = runTest {
        val client = client { json(fixture("forecast_paris_384h.json")) }

        val result = client.forecastAt(48.85, 2.35, Instant.parse("2026-11-26T07:45:00Z"))

        assertEquals(
            NetworkResult.Success(WeatherForecast(3.6, 84.0, Instant.parse("2026-11-26T08:00:00Z"))),
            result
        )
    }

    @Test
    fun `last available slot of the 16-day horizon is read`() = runTest {
        val client = client { json(fixture("forecast_paris_384h.json")) }

        val result = client.forecastAt(48.85, 2.35, Instant.parse("2026-12-11T06:00:00Z"))

        assertEquals(
            NetworkResult.Success(WeatherForecast(-1.8, 38.0, Instant.parse("2026-12-11T06:00:00Z"))),
            result
        )
        // 376 h d'avance + 2.
        assertEquals("378", requests.single().url.parameters["forecast_hours"])
    }

    @Test
    fun `null slot at the end of the horizon gives NoData`() = runTest {
        val client = client { json(fixture("forecast_paris_384h.json")) }

        val result = client.forecastAt(48.85, 2.35, Instant.parse("2026-12-11T13:00:00Z"))

        assertEquals(NetworkResult.Failure(NetworkError.NoData), result)
    }

    @Test
    fun `departure beyond 16 days or more than one hour ago gives NoData without calling the service`() = runTest {
        val client = client { error("pas d'appel attendu") }

        assertEquals(
            NetworkResult.Failure(NetworkError.NoData),
            client.forecastAt(48.85, 2.35, Instant.parse("2026-12-11T14:00:00Z"))
        )
        assertEquals(
            NetworkResult.Failure(NetworkError.NoData),
            client.forecastAt(48.85, 2.35, Instant.parse("2026-11-25T11:00:00Z"))
        )
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `invalid coordinates are refused before any call`() = runTest {
        val client = client { error("pas d'appel attendu") }

        assertEquals(NetworkResult.Failure(NetworkError.InvalidRequest), client.forecastAt(148.85, 2.35, now))
        assertEquals(NetworkResult.Failure(NetworkError.InvalidRequest), client.forecastAt(48.85, Double.NaN, now))
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `slot missing from the response gives NoData`() = runTest {
        val client = client { json(fixture("forecast_paris_6h.json")) }

        val result = client.forecastAt(48.85, 2.35, Instant.parse("2026-11-26T08:00:00Z"))

        assertEquals(NetworkResult.Failure(NetworkError.NoData), result)
    }

    @Test
    fun `4xx answer is a typed Http error`() = runTest {
        val client = client { json(fixture("error_400_latitude.json"), HttpStatusCode.BadRequest) }

        assertEquals(NetworkResult.Failure(NetworkError.Http(400)), client.forecastAt(48.85, 2.35, now))
    }

    @Test
    fun `5xx and 429 answers are typed errors`() = runTest {
        var status = HttpStatusCode.ServiceUnavailable
        val client = client { respond("", status) }

        assertEquals(NetworkResult.Failure(NetworkError.Http(503)), client.forecastAt(48.85, 2.35, now))
        status = HttpStatusCode.TooManyRequests
        assertEquals(NetworkResult.Failure(NetworkError.RateLimited()), client.forecastAt(48.85, 2.35, now))
    }

    @Test
    fun `invalid or inconsistent body gives InvalidResponse`() = runTest {
        var body = "<html>maintenance</html>"
        val client = client { json(body) }

        assertEquals(NetworkResult.Failure(NetworkError.InvalidResponse), client.forecastAt(48.85, 2.35, now))
        body = """{"hourly":{"time":[1795615200],"temperature_2m":[5.5,5.7],"relative_humidity_2m":[91]}}"""
        assertEquals(NetworkResult.Failure(NetworkError.InvalidResponse), client.forecastAt(48.85, 2.35, now))
        body = """{"latitude":48.85}"""
        assertEquals(NetworkResult.Failure(NetworkError.InvalidResponse), client.forecastAt(48.85, 2.35, now))
    }

    @Test
    fun `missing or out-of-range humidity keeps the temperature`() = runTest {
        val client = client {
            json("""{"hourly":{"time":[1795615200],"temperature_2m":[5.5],"relative_humidity_2m":[null]}}""")
        }

        assertEquals(
            NetworkResult.Success(WeatherForecast(5.5, null, Instant.parse("2026-11-25T14:00:00Z"))),
            client.forecastAt(48.85, 2.35, now)
        )
    }

    @Test
    fun `no network gives NoNetwork`() = runTest {
        val client = client { throw UnknownHostException("api.open-meteo.com") }

        assertEquals(NetworkResult.Failure(NetworkError.NoNetwork), client.forecastAt(48.85, 2.35, now))
    }

    @Test
    fun `slow answer gives Timeout`() = runBlocking {
        val client = client(requestTimeoutMs = 100) {
            delay(5_000)
            json(fixture("forecast_paris_6h.json"))
        }

        assertEquals(NetworkResult.Failure(NetworkError.Timeout), client.forecastAt(48.85, 2.35, now))
    }

    /** Réponses réelles du 25/11/2026 à 21 h 30 UTC (`past_hours=1`, `forecast_hours=6`) : créneaux dès 20 h UTC. */
    private val evening: Clock = Clock.fixed(Instant.parse("2026-11-25T21:30:00Z"), ZoneOffset.UTC)

    private fun eveningClient(fixtureName: String) = OpenMeteoClient(
        HttpClientFactory.create(MockEngine { json(fixture(fixtureName)) }),
        evening
    )

    @Test
    fun `New Delhi with timezone GMT gives the forecast at the round UTC hour (BUG-021)`() = runTest {
        val result = eveningClient("forecast_delhi_gmt_6h.json")
            .forecastAt(28.61, 77.21, Instant.parse("2026-11-25T23:10:00Z"))

        assertEquals(
            NetworkResult.Success(WeatherForecast(14.3, 69.0, Instant.parse("2026-11-25T23:00:00Z"))),
            result
        )
    }

    @Test
    fun `Kathmandu with timezone GMT gives the forecast at the round UTC hour (BUG-021)`() = runTest {
        val result = eveningClient("forecast_kathmandu_gmt_6h.json")
            .forecastAt(27.72, 85.32, Instant.parse("2026-11-26T01:00:00Z"))

        assertEquals(
            NetworkResult.Success(WeatherForecast(7.9, 98.0, Instant.parse("2026-11-26T01:00:00Z"))),
            result
        )
    }

    @Test
    fun `quarter-hour slots of a local-time response are still matched within 30 minutes (BUG-021)`() = runTest {
        // `timezone=auto` à Katmandou (UTC+5:45) : créneaux à :15 UTC (1795641300 = 21 h 15 UTC).
        val result = eveningClient("forecast_kathmandu_auto_6h.json")
            .forecastAt(27.72, 85.32, Instant.parse("2026-11-25T21:30:00Z"))

        assertEquals(
            NetworkResult.Success(WeatherForecast(7.4, 100.0, Instant.parse("2026-11-25T21:15:00Z"))),
            result
        )
    }

    @Test
    fun `coverage tells past and too far departures apart`() {
        val client = OpenMeteoClient(HttpClientFactory.create(MockEngine { error("pas d'appel") }), clock)

        assertEquals(ForecastCoverage.COVERED, client.coverage(Instant.parse("2026-11-25T13:00:00Z")))
        assertEquals(ForecastCoverage.PAST, client.coverage(Instant.parse("2026-11-25T12:00:00Z")))
        assertEquals(ForecastCoverage.COVERED, client.coverage(Instant.parse("2026-12-11T13:00:00Z")))
        assertEquals(ForecastCoverage.TOO_FAR, client.coverage(Instant.parse("2026-12-11T14:00:00Z")))
    }

    @Test
    fun `coordinates are rounded to two decimals`() {
        assertEquals("48.86", OpenMeteoClient.roundCoordinate(48.856614))
        assertEquals("-0.13", OpenMeteoClient.roundCoordinate(-0.1257))
        assertEquals("2.00", OpenMeteoClient.roundCoordinate(2.0))
    }
}
