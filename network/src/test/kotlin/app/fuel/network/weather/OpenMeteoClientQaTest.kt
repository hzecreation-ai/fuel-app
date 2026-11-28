package app.fuel.network.weather

import app.fuel.network.common.HttpClientFactory
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA ticket 011 : bornes de l'horizon, annulation, fuseaux à demi-heure. */
class OpenMeteoClientQaTest {
    private val now: Instant = Instant.parse("2026-11-25T14:22:15Z")
    private val clock: Clock = Clock.fixed(now, ZoneOffset.UTC)

    @Test
    fun `last hour of the horizon is requested, the next one is refused without call`() = runTest {
        var calls = 0
        var forecastHours: String? = null
        val engine = MockEngine { request ->
            calls++
            forecastHours = request.url.parameters["forecast_hours"]
            respond("""{"hourly":{"time":[],"temperature_2m":[],"relative_humidity_2m":[]}}""", HttpStatusCode.OK)
        }
        val client = OpenMeteoClient(HttpClientFactory.create(engine), clock)

        // 14 h + 383 h : dernier créneau accepté par `forecast_hours=384`.
        client.forecastAt(48.85, 2.35, Instant.parse("2026-12-11T13:00:00Z"))
        assertEquals("384", forecastHours)

        val beyond = client.forecastAt(48.85, 2.35, Instant.parse("2026-12-11T14:00:00Z"))
        assertEquals(NetworkResult.Failure(NetworkError.NoData), beyond)
        assertEquals(1, calls)
    }

    @Test
    fun `cancelling the caller cancels the request instead of returning a failure`() = runTest {
        val started = CompletableDeferred<Unit>()
        val engine = MockEngine {
            started.complete(Unit)
            awaitCancellation()
        }
        val client = OpenMeteoClient(HttpClientFactory.create(engine), clock)

        val call = async { client.forecastAt(48.85, 2.35, Instant.parse("2026-11-25T16:00:00Z")) }
        started.await()
        call.cancel()
        yield()

        assertTrue(call.isCancelled)
    }

    /**
     * Réponse réelle (25/11/2026, New Delhi, `timezone=auto`) : fuseau UTC+5:30, les créneaux tombent à
     * la demi-heure UTC (1795609800 = 13 h 30 UTC). Aucun ne correspond à une heure ronde UTC ⇒ `NoData`.
     */
    @Test
    fun `half-hour timezone still gives a forecast`() = runTest {
        val body = """{"latitude":28.576448,"longitude":77.18678,"utc_offset_seconds":19800,""" +
            """"timezone":"Asia/Kolkata","hourly":{"time":[1795609800,1795613400,1795617000,1795620600],""" +
            """"temperature_2m":[20.0,19.1,18.2,17.3],"relative_humidity_2m":[60,62,64,66]}}"""
        val headers = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine { respond(body, HttpStatusCode.OK, headers) }
        val client = OpenMeteoClient(HttpClientFactory.create(engine), clock)

        val result = client.forecastAt(28.61, 77.21, Instant.parse("2026-11-25T15:00:00Z"))

        assertTrue("obtenu : $result", result is NetworkResult.Success)
    }
}
