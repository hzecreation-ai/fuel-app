package app.fuel.network.intervals

import app.fuel.data.model.Sport
import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.engine.IntensityLevel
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Base64
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA du ticket 018 (client Intervals.icu) : unité de `icu_intensity` (D5, pourcentage **et** fraction), bornes du
 * mapper, robustesse des champs, et non-fuite de la clé (en-tête, redirections, erreurs). Aucune vraie clé.
 */
class IntervalsClientQaTest {
    private val key = "qa-fake-key-0123456789"
    private val credentials = IntervalsCredentials("0", key)
    private val today = LocalDate.parse("2026-11-26")
    private val requests = mutableListOf<HttpRequestData>()

    private fun client(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): IntervalsClient {
        val engine = MockEngine { request ->
            requests += request
            handler(request)
        }
        return IntervalsClient(HttpClientFactory.create(engine))
    }

    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/intervals/$name")) { name }.readText()

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private suspend fun IntervalsClient.week() = plannedWorkouts(credentials, today, today.plusDays(6))

    private fun weekOf(fixtureName: String): List<PlannedWorkout> = kotlinx.coroutines.runBlocking {
        (client { json(fixture(fixtureName)) }.week() as NetworkResult.Success).value
    }

    @Test
    fun `icu_intensity in percent and in fraction give the same IF and level (D5)`() {
        val byId = weekOf("events_intensity_units.json").associateBy { it.id }

        val percent = byId.getValue("82000001")
        val fraction = byId.getValue("82000002")
        assertEquals(0.724, percent.intensityFactor!!, 1e-9)
        assertEquals(0.724, fraction.intensityFactor!!, 1e-9)
        assertEquals(percent.level, fraction.level)
        assertEquals(percent.plannedWorkJoules, fraction.plannedWorkJoules)

        // 100 % et 1,0 : même IF ; IF = 1,00 tombe dans « compétition » (seuil strict < 1,00 pour « seuil »).
        assertEquals(1.0, byId.getValue("82000003").intensityFactor!!, 1e-9)
        assertEquals(1.0, byId.getValue("82000004").intensityFactor!!, 1e-9)
        assertEquals(IntensityLevel.RACE, byId.getValue("82000003").level)
    }

    @Test
    fun `normalization bounds (percent threshold 3, IF range 0,30 to 1,50)`() {
        assertEquals(1.5, PlannedWorkoutMapper.normalizeIntensity(150.0)!!, 1e-9)
        assertNull(PlannedWorkoutMapper.normalizeIntensity(150.1))
        assertEquals(0.3, PlannedWorkoutMapper.normalizeIntensity(30.0)!!, 1e-9)
        assertNull(PlannedWorkoutMapper.normalizeIntensity(29.9))
        assertEquals(1.5, PlannedWorkoutMapper.normalizeIntensity(1.5)!!, 1e-9)
        // Zone ambiguë ]1,5 ; 3] : prise comme fraction, donc hors bornes ⇒ ignorée (pas d'IF absurde).
        assertNull(PlannedWorkoutMapper.normalizeIntensity(2.0))
        assertNull(PlannedWorkoutMapper.normalizeIntensity(3.0))
        assertNull(PlannedWorkoutMapper.normalizeIntensity(3.1))
        assertNull(PlannedWorkoutMapper.normalizeIntensity(-72.0))
        assertNull(PlannedWorkoutMapper.normalizeIntensity(Double.NaN))
        assertNull(PlannedWorkoutMapper.normalizeIntensity(Double.POSITIVE_INFINITY))
    }

    @Test
    fun `absurd values are ignored and flagged, never crash`() {
        val list = weekOf("events_intensity_units.json")
        val byId = list.associateBy { it.id }

        val absurd = byId.getValue("82000005")
        assertNull(absurd.intensityFactor)
        assertNull(absurd.level)
        assertNull(absurd.ftpWatts)
        assertNull(absurd.plannedWorkJoules)
        assertEquals(setOf(MissingField.INTENSITY), absurd.missing)

        val noType = byId.getValue("82000006")
        assertNull(noType.sport)
        assertTrue(MissingField.SPORT in noType.missing)
        assertEquals(LocalDateTime.parse("2026-11-26T14:30:00"), noType.start)
        assertEquals(1, noType.durationMinutes)

        // Sans identifiant : écarté. Date sans heure : départ par défaut à 09:00, signalé (BUG-033 CA1).
        assertEquals(7, list.size)
        val dateOnly = byId.getValue("82000008")
        assertEquals(LocalTime.of(9, 0), dateOnly.start?.toLocalTime())
        assertTrue(dateOnly.startTimeDefaulted)
        assertEquals(Sport.RUNNING, dateOnly.sport)
        assertNull(dateOnly.intensityFactor)
        assertEquals(IntensityLevel.TEMPO, dateOnly.level)
    }

    @Test
    fun `key with colon is sent whole in Basic auth, never in the URL`() = runTest {
        val tricky = IntervalsCredentials("0", "abc:def/ghi+jkl=")
        client { json("[]") }.plannedWorkouts(tricky, today, today)

        val request = requests.single()
        val expected = "Basic " + Base64.getEncoder().encodeToString("API_KEY:abc:def/ghi+jkl=".toByteArray())
        assertEquals(expected, request.headers[HttpHeaders.Authorization])
        assertFalse(request.url.toString().contains("abc"))
        assertEquals("https", request.url.protocol.name)
    }

    @Test
    fun `error body echoing the key never reaches the result`() = runTest {
        val echo = """{"status":401,"error":"bad key $key"}"""
        val result = client { json(echo, HttpStatusCode.Unauthorized) }.week()

        assertEquals(NetworkResult.Failure(NetworkError.Unauthorized), result)
        assertFalse(result.toString().contains(key))
        assertFalse(credentials.toString().contains(key))
    }

    @Test
    fun `redirect to another host does not forward the Authorization header`() = runTest {
        val client = client { request ->
            if (request.url.host == "intervals.icu") {
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://other.example/x"))
            } else {
                json("[]")
            }
        }

        client.week()

        val redirected = requests.lastOrNull { it.url.host == "other.example" }
        if (redirected != null) {
            assertNull(redirected.headers[HttpHeaders.Authorization])
        }
    }

    @Test
    fun `redirect to plain http is not followed`() = runTest {
        val client = client { request ->
            if (request.url.protocol.name == "https") {
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "http://intervals.icu/api/v1/x"))
            } else {
                json("[]")
            }
        }

        val result = client.week()

        assertTrue(requests.none { it.url.protocol.name == "http" })
        assertEquals(NetworkResult.Failure(NetworkError.Http(302)), result)
    }

    @Test
    fun `Retry-After as an HTTP date, 500 and 503 stay typed`() = runTest {
        var status = HttpStatusCode.TooManyRequests
        val client = client {
            respond("", status, headersOf(HttpHeaders.RetryAfter, "Wed, 26 Nov 2026 10:00:00 GMT"))
        }

        assertEquals(NetworkResult.Failure(NetworkError.RateLimited(null)), client.week())
        status = HttpStatusCode.InternalServerError
        assertEquals(NetworkResult.Failure(NetworkError.Http(500)), client.week())
        status = HttpStatusCode.ServiceUnavailable
        assertEquals(NetworkResult.Failure(NetworkError.Http(503)), client.week())
    }

    @Test
    fun `one malformed event (text instead of number) is skipped, the rest of the week is kept`() = runTest {
        // Revue 018 : décodage tolérant, l'événement illisible est ignoré sans rejeter la semaine.
        val body = """[{"id":1,"category":"WORKOUT","type":"Ride","moving_time":"1h"},
            {"id":2,"category":"WORKOUT","type":"Ride","moving_time":3600}]"""
        val result = client { json(body) }.week()

        assertEquals(listOf("2"), (result as NetworkResult.Success).value.map { it.id })
    }
}
