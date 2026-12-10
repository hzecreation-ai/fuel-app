package app.fuel.network.intervals

import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Base64
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Client Intervals.icu avec `MockEngine`. Fixture `events_week.json` : réponse **construite** d'après le schéma
 * OpenAPI `Event` (champs `fields`, nulls omis), anonymisée, `icu_intensity` en pourcentage (D5) — aucune vraie clé
 * n'est utilisée.
 */
class IntervalsClientTest {
    private val athleteId = "0"
    private val apiKey = "testkey123456"
    private val today = LocalDate.parse("2026-11-26")
    private val requests = mutableListOf<HttpRequestData>()

    private fun client(
        requestTimeoutMs: Long = HttpClientFactory.REQUEST_TIMEOUT_MS,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData
    ) = IntervalsClient(
        HttpClientFactory.create(
            MockEngine { request ->
                requests += request
                handler(request)
            },
            requestTimeoutMs
        )
    )

    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/intervals/$name")) { name }.readText()

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private suspend fun IntervalsClient.week() = plannedWorkouts(athleteId, apiKey, today, today.plusDays(6))

    @Test
    fun `request uses basic auth API_KEY, the 7-day window, categories and fields`() = runTest {
        client { json(fixture("events_week.json")) }.week()

        val request = requests.single()
        assertEquals("intervals.icu", request.url.host)
        assertEquals("https", request.url.protocol.name)
        assertEquals("/api/v1/athlete/0/events", request.url.encodedPath)
        val expected = "Basic " + Base64.getEncoder().encodeToString("API_KEY:testkey123456".toByteArray())
        assertEquals(expected, request.headers[HttpHeaders.Authorization])
        val params = request.url.parameters
        assertEquals("2026-11-26", params["oldest"])
        assertEquals("2026-12-02", params["newest"])
        assertEquals("WORKOUT,RACE_A,RACE_B,RACE_C", params["category"])
        assertEquals(IntervalsClient.FIELDS, params["fields"])
        // La clé n'est jamais dans l'URL.
        assertFalse(request.url.toString().contains("testkey123456"))
    }

    @Test
    fun `events are mapped, notes dropped and sorted by start`() = runTest {
        val result = client { json(fixture("events_week.json")) }.week()

        val list = (result as NetworkResult.Success).value
        assertEquals(listOf("81000001", "81000002", "81000005", "81000006", "81000003"), list.map { it.id })

        val ride = list[0]
        assertEquals(Sport.CYCLING, ride.sport)
        assertEquals(LocalDateTime.parse("2026-11-26T09:30:00"), ride.start)
        assertEquals(90, ride.durationMinutes)
        assertEquals(0.724, ride.intensityFactor!!, 1e-9)
        assertEquals(IntensityLevel.EASY, ride.level)
        assertEquals(250, ride.ftpWatts)
        assertEquals(918_000.0, ride.plannedWorkJoules!!, 0.0)
        assertEquals(70, ride.carbsPerHour)
        assertTrue(ride.missing.isEmpty())

        val run = list[1]
        assertEquals(Sport.RUNNING, run.sport)
        assertNull(run.intensityFactor)
        assertEquals(IntensityLevel.EASY, run.level)
        assertEquals(10.0, run.distanceKm!!, 0.0)

        val trail = list[4]
        assertEquals(Sport.TRAIL, trail.sport)
        assertEquals("Trail des Crêtes", trail.name)
        assertEquals(setOf(MissingField.DURATION, MissingField.INTENSITY), trail.missing)
        assertEquals(25.0, trail.distanceKm!!, 0.0)

        // Natation reconnue depuis le ticket 084-h (piscine), complète.
        val swim = list[2]
        assertEquals(Sport.SWIMMING, swim.sport)
        assertEquals(WaterVenue.POOL, swim.waterVenue)
        assertTrue(swim.missing.isEmpty())

        // Sans `icu_intensity` : IF déduit de la charge (72 = 1 h × IF² × 100 ⇒ IF ≈ 0,849).
        val zwift = list[3]
        assertEquals(0.8485, zwift.intensityFactor!!, 1e-3)
        assertEquals(IntensityLevel.TEMPO, zwift.level)
    }

    @Test
    fun `decimal numbers are read and one unreadable event does not drop the week`() = runTest {
        val body = """[{"id":1,"category":"WORKOUT","type":"Ride","moving_time":3600.0,"joules":650000.5,""" +
            """"icu_training_load":64.4,"icu_ftp":250.0},{"id":"pas-un-nombre","category":"WORKOUT"},""" +
            """{"id":2,"category":"WORKOUT","type":"Run","moving_time":1800}]"""

        val list = (client { json(body) }.week() as NetworkResult.Success).value

        assertEquals(listOf("1", "2"), list.map { it.id })
        assertEquals(650_000.5, list[0].plannedWorkJoules!!, 0.0)
        assertEquals(64, list[0].trainingLoad)
        assertEquals(250, list[0].ftpWatts)
    }

    @Test
    fun `empty week gives an empty list`() = runTest {
        val result = client { json(fixture("events_empty.json")) }.week()

        assertEquals(NetworkResult.Success(emptyList<PlannedWorkout>()), result)
    }

    @Test
    fun `test connection asks a single event`() = runTest {
        val result = client { json(fixture("events_empty.json")) }.testConnection(athleteId, apiKey, today)

        assertEquals(NetworkResult.Success(Unit), result)
        assertEquals("1", requests.single().url.parameters["limit"])
        assertEquals("2026-11-26", requests.single().url.parameters["newest"])
    }

    @Test
    fun `401 and 403 are Unauthorized, 404 is a typed Http error`() = runTest {
        var status = HttpStatusCode.Unauthorized
        val client = client { json(fixture("error_401.json"), status) }

        assertEquals(NetworkResult.Failure(NetworkError.Unauthorized), client.week())
        status = HttpStatusCode.Forbidden
        assertEquals(NetworkResult.Failure(NetworkError.Unauthorized), client.week())
        status = HttpStatusCode.NotFound
        assertEquals(NetworkResult.Failure(NetworkError.Http(404)), client.week())
    }

    @Test
    fun `429 keeps Retry-After`() = runTest {
        val client = client {
            respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "120"))
        }

        assertEquals(NetworkResult.Failure(NetworkError.RateLimited(120)), client.week())
    }

    @Test
    fun `invalid body, no network and timeout are typed`() = runBlocking {
        assertEquals(
            NetworkResult.Failure(NetworkError.InvalidResponse),
            client { json("""{"not":"a list"}""") }.week()
        )
        assertEquals(
            NetworkResult.Failure(NetworkError.NoNetwork),
            client { throw UnknownHostException("intervals.icu") }.week()
        )
        assertEquals(
            NetworkResult.Failure(NetworkError.Timeout),
            client(requestTimeoutMs = 100) {
                delay(5_000)
                json("[]")
            }.week()
        )
    }

    @Test
    fun `invalid athlete id or key is refused without call`() = runTest {
        val client = client { error("pas d'appel attendu") }

        assertEquals(
            NetworkResult.Failure(NetworkError.InvalidRequest),
            client.plannedWorkouts("../admin", "testkey123456", today, today)
        )
        assertEquals(
            NetworkResult.Failure(NetworkError.InvalidRequest),
            client.plannedWorkouts("0", "short", today, today)
        )
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `athlete id and key rules (moved from data, ticket 083)`() {
        assertTrue(IntervalsClient.isValidAthleteId("i123456"))
        assertTrue(IntervalsClient.isValidAthleteId("0"))
        assertFalse(IntervalsClient.isValidAthleteId("../admin"))
        assertFalse(IntervalsClient.isValidApiKey("short"))
        assertFalse(IntervalsClient.isValidApiKey("with space inside"))
    }

    @Test
    fun `athlete id with i prefix is used in the path`() = runTest {
        client { json("[]") }.plannedWorkouts("i123456", "testkey123456", today, today)

        assertEquals("/api/v1/athlete/i123456/events", requests.single().url.encodedPath)
    }

    @Test
    fun `intensity is normalized from percent or fraction (D5)`() {
        assertEquals(0.724, PlannedWorkoutMapper.normalizeIntensity(72.4)!!, 1e-9)
        assertEquals(0.724, PlannedWorkoutMapper.normalizeIntensity(0.724)!!, 1e-9)
        assertNull(PlannedWorkoutMapper.normalizeIntensity(0.0))
        assertNull(PlannedWorkoutMapper.normalizeIntensity(250.0))
        assertNull(PlannedWorkoutMapper.normalizeIntensity(null))
        // Seuils de la course (inchangés, ticket 098) ; ceux du vélo sans FTP : PowerLevelThresholdsTest.
        assertEquals(IntensityLevel.VERY_EASY, PlannedWorkoutMapper.levelOf(0.6, Sport.RUNNING))
        assertEquals(IntensityLevel.THRESHOLD, PlannedWorkoutMapper.levelOf(0.95, Sport.RUNNING))
        assertEquals(IntensityLevel.RACE, PlannedWorkoutMapper.levelOf(1.05, Sport.RUNNING))
    }
}
