package app.fuel.repository

import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.testing.MockIntervals
import app.fuel.testing.MockIntervals.Companion.json
import app.fuel.testing.TestClocks
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Séances Intervals.icu en mode OAuth (ticket 054, CA9 et CA10) : source réelle et cache de l'accueil sur un faux
 * serveur ; jeton inventé.
 */
class IntervalsOAuthSourceTest {
    private val clock = TestClocks.noonOf(java.time.LocalDate.parse("2026-11-25"))
    private val intervals = MockIntervals(clock)
    private val repository = UpcomingWorkoutsRepository(intervals.source, nowMillis = clock::millis)

    @Test
    fun `oauth calls use the bearer header and athlete 0, same results as with the key`() = runTest {
        intervals.connectOAuth()

        repository.refresh()

        val request = intervals.requests.single()
        assertEquals("Bearer ${MockIntervals.FAKE_TOKEN}", request.headers[HttpHeaders.Authorization])
        assertEquals("/api/v1/athlete/0/events", request.url.encodedPath)
        assertTrue(repository.state.value.workouts.orEmpty().isNotEmpty())
        assertTrue(intervals.source.usesOAuth())
    }

    @Test
    fun `refused token stops automatic calls and shows expired`() = runTest {
        intervals.connectOAuth()
        intervals.handler = { json("{}", HttpStatusCode.Unauthorized) }

        repository.refresh(force = true)
        assertEquals(UpcomingError.EXPIRED, repository.state.value.error)
        assertTrue(intervals.account.rejected.value)

        // Aucun deuxième appel, ni pour la semaine ni pour un mois, même forcé.
        repository.refresh(force = true)
        repository.loadMonth(java.time.YearMonth.of(2026, 12), force = true)
        assertEquals(1, intervals.requests.size)
        assertEquals(UpcomingError.EXPIRED, repository.state.value.error)
        assertNull(repository.state.value.workouts)
        assertEquals(NetworkResult.Failure(NetworkError.Unauthorized), intervals.source.week())
        assertEquals(1, intervals.requests.size)
    }

    @Test
    fun `a 403 on read is also an expiry`() = runTest {
        intervals.connectOAuth()
        intervals.handler = { json("{}", HttpStatusCode.Forbidden) }

        repository.refresh(force = true)

        assertEquals(UpcomingError.EXPIRED, repository.state.value.error)
    }

    @Test
    fun `a new connection clears the refusal and calls again`() = runTest {
        intervals.connectOAuth()
        intervals.handler = { json("{}", HttpStatusCode.Unauthorized) }
        repository.refresh(force = true)

        intervals.handler = { json(MockIntervals.WEEK_JSON) }
        intervals.connectOAuth()
        repository.refresh(force = true)

        assertEquals(2, intervals.requests.size)
        assertNull(repository.state.value.error)
        assertFalse(intervals.account.rejected.value)
    }

    @Test
    fun `a refused api key stays a key refusal and is retried`() = runTest {
        intervals.connect()
        intervals.handler = { json("{}", HttpStatusCode.Unauthorized) }

        repository.refresh(force = true)
        repository.refresh(force = true)

        assertEquals(UpcomingError.UNAUTHORIZED, repository.state.value.error)
        assertEquals(2, intervals.requests.size)
        assertFalse(intervals.source.usesOAuth())
    }

    @Test
    fun `disabled source (plan B) is never connected and sends nothing`() = runTest {
        assertFalse(DisabledPlannedWorkoutSource.connected.first())
        assertEquals(NetworkResult.Failure(NetworkError.Unauthorized), DisabledPlannedWorkoutSource.week())
    }

    @Test
    fun `error mapping`() {
        assertEquals(UpcomingError.EXPIRED, UpcomingError.of(NetworkError.Unauthorized, oauth = true))
        assertEquals(UpcomingError.UNAUTHORIZED, UpcomingError.of(NetworkError.Unauthorized))
        assertEquals(UpcomingError.OFFLINE, UpcomingError.of(NetworkError.NoNetwork, oauth = true))
        assertTrue(UpcomingError.EXPIRED.isAccessRefused)
        assertTrue(UpcomingError.UNAUTHORIZED.isAccessRefused)
        assertFalse(UpcomingError.OTHER.isAccessRefused)
    }
}
