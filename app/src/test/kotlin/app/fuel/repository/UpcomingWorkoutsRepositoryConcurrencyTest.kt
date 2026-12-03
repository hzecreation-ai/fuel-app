package app.fuel.repository

import app.fuel.feature.session.PlannedWorkoutSource
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 093 (CA1, CA4) : un seul verrou protège tout le cache de [UpcomingWorkoutsRepository]. Appels simultanés sur
 * de vrais fils (`Dispatchers.Default`), `clear()` pendant un chargement, et rafale mêlant les trois opérations.
 */
class UpcomingWorkoutsRepositoryConcurrencyTest {

    /** Source dont chaque requête attend [gate] (réseau lent) ; compte les appels de la semaine et de chaque mois. */
    private class GatedSource : PlannedWorkoutSource {
        override val connected = MutableStateFlow(true)
        val weekCalls = AtomicInteger()
        val rangeCalls = AtomicInteger()
        val started = AtomicInteger()

        @Volatile
        var gate = CompletableDeferred<Unit>()

        @Volatile
        var weekAnswer: NetworkResult<List<PlannedWorkout>> = NetworkResult.Success(listOf(workout("w1")))

        override suspend fun week(): NetworkResult<List<PlannedWorkout>> {
            weekCalls.incrementAndGet()
            started.incrementAndGet()
            gate.await()
            return weekAnswer
        }

        override suspend fun range(oldest: LocalDate, newest: LocalDate): NetworkResult<List<PlannedWorkout>> {
            rangeCalls.incrementAndGet()
            started.incrementAndGet()
            gate.await()
            return NetworkResult.Success(listOf(workout("m-$oldest")))
        }
    }

    private val source = GatedSource()
    private var now = 1_000_000L
    private val repository = UpcomingWorkoutsRepository(source, nowMillis = { now })
    private val november = YearMonth.of(2026, 11)

    @Test
    fun `simultaneous refreshes send a single request and leave a consistent state`() = runBlocking {
        val calls = List(CALLERS) { async(Dispatchers.Default) { repository.refresh(force = true) } }
        awaitStarted(1)
        assertTrue("chargement affiché pendant la requête", repository.state.value.loading)
        // Tous les autres appels sont refusés (requête déjà en cours) avant que la première ne réponde.
        awaitCompleted(calls, CALLERS - 1)
        source.gate.complete(Unit)
        withTimeout(TIMEOUT_MS) { calls.awaitAll() }

        assertEquals("une seule requête de la semaine en même temps", 1, source.weekCalls.get())
        assertEquals(listOf("w1"), repository.state.value.workouts?.map { it.id })
        assertFalse(repository.state.value.loading)
    }

    @Test
    fun `simultaneous loads of the same month send a single request, other months load in parallel`() = runBlocking {
        val december = YearMonth.of(2026, 12)
        val calls = List(CALLERS) { i ->
            async(Dispatchers.Default) { repository.loadMonth(if (i % 2 == 0) november else december, force = true) }
        }
        awaitStarted(2)
        awaitCompleted(calls, CALLERS - 2)
        source.gate.complete(Unit)
        withTimeout(TIMEOUT_MS) { calls.awaitAll() }

        assertEquals("une requête par mois", 2, source.rangeCalls.get())
        val months = repository.months.value
        assertEquals(listOf("m-2026-11-01"), months.getValue(november).workouts?.map { it.id })
        assertEquals(listOf("m-2026-12-01"), months.getValue(december).workouts?.map { it.id })
        assertTrue(months.values.none { it.loading })
    }

    @Test
    fun `clear during the week request ignores its answer and lets the next connection load at once`() = runBlocking {
        val first = launch(Dispatchers.Default) { repository.refresh() }
        awaitStarted(1)

        repository.clear()
        assertNull(repository.state.value.workouts)
        assertFalse("plus de chargement après la déconnexion", repository.state.value.loading)

        // Reconnexion pendant que l'ancienne requête attend encore : la nouvelle part sans attendre.
        source.gate.complete(Unit)
        withTimeout(TIMEOUT_MS) { first.join() }
        assertNull("réponse d'avant la déconnexion ignorée", repository.state.value.workouts)
        withTimeout(TIMEOUT_MS) { repository.refresh() }
        assertEquals(2, source.weekCalls.get())
        assertEquals(listOf("w1"), repository.state.value.workouts?.map { it.id })
    }

    @Test
    fun `clear during a new request does not wait for the abandoned one`() = runBlocking {
        val abandoned = launch(Dispatchers.Default) { repository.refresh() }
        awaitStarted(1)
        repository.clear()

        // L'ancienne requête n'a pas répondu : une nouvelle peut partir tout de suite (ancienne génération).
        source.gate = CompletableDeferred<Unit>().also { it.complete(Unit) }
        withTimeout(TIMEOUT_MS) { repository.refresh() }
        assertEquals(2, source.weekCalls.get())
        assertEquals(listOf("w1"), repository.state.value.workouts?.map { it.id })

        abandoned.cancel()
        withTimeout(TIMEOUT_MS) { abandoned.join() }
        assertEquals("l'annulation de l'ancienne ne touche pas au nouvel état", "w1", repository.find("w1")?.id)
        assertFalse(repository.state.value.loading)
    }

    @Test
    fun `clear during a month request forgets the month, even when the answer arrives afterwards`() = runBlocking {
        val load = launch(Dispatchers.Default) { repository.loadMonth(november) }
        awaitStarted(1)
        assertTrue(repository.months.value.getValue(november).loading)

        repository.clear()
        source.gate.complete(Unit)
        withTimeout(TIMEOUT_MS) { load.join() }

        assertTrue("aucun mois d'avant la déconnexion", repository.months.value.isEmpty())
        assertNull(repository.find("m-2026-11-01"))
        // Le mois n'est plus « déjà demandé » : le prochain affichage le recharge.
        withTimeout(TIMEOUT_MS) { repository.loadMonth(november) }
        assertEquals(2, source.rangeCalls.get())
    }

    @Test
    fun `a refused key on a month empties the week too, under the same lock`() = runBlocking {
        source.gate.complete(Unit)
        val refusing = object : PlannedWorkoutSource by source {
            override suspend fun range(oldest: LocalDate, newest: LocalDate) =
                NetworkResult.Failure(NetworkError.Unauthorized)
        }
        val shared = UpcomingWorkoutsRepository(refusing, nowMillis = { now })
        shared.refresh()
        shared.loadMonth(november)

        assertNull(shared.state.value.workouts)
        assertEquals(UpcomingError.UNAUTHORIZED, shared.state.value.error)
        assertTrue(shared.months.value.isEmpty())
    }

    @Test
    fun `a burst of refreshes, month loads and clears never leaves a request stuck in flight`() = runBlocking {
        source.gate.complete(Unit)
        val months = List(3) { november.plusMonths(it.toLong()) }
        val jobs = List(BURST) { i ->
            launch(Dispatchers.Default) {
                when (i % 4) {
                    0 -> repository.refresh(force = true)
                    1 -> repository.loadMonth(months[i % months.size], force = true)
                    2 -> repository.clear()
                    else -> repository.refresh()
                }
                yield()
            }
        }
        withTimeout(TIMEOUT_MS) { jobs.forEach { it.join() } }

        assertFalse(repository.state.value.loading)
        assertTrue(repository.months.value.values.none { it.loading })
        // Rien n'est resté « en cours » : un chargement forcé part encore, la semaine comme chaque mois.
        val weekBefore = source.weekCalls.get()
        val rangeBefore = source.rangeCalls.get()
        repository.refresh(force = true)
        months.forEach { repository.loadMonth(it, force = true) }
        assertEquals(weekBefore + 1, source.weekCalls.get())
        assertEquals(rangeBefore + months.size, source.rangeCalls.get())
        assertEquals(listOf("w1"), repository.state.value.workouts?.map { it.id })
        assertEquals(months.toSet(), repository.months.value.keys)
    }

    private suspend fun awaitStarted(count: Int) = withTimeout(TIMEOUT_MS) {
        while (source.started.get() < count) yield()
    }

    private suspend fun awaitCompleted(calls: List<Job>, count: Int) = withTimeout(TIMEOUT_MS) {
        while (calls.count { it.isCompleted } < count) yield()
    }

    private companion object {
        const val CALLERS = 32
        const val BURST = 400
        const val TIMEOUT_MS = 5_000L

        fun workout(id: String) = PlannedWorkout(
            id = id, name = "Séance $id", category = "WORKOUT", typeLabel = null, sport = null,
            start = null, durationMinutes = 60, intensityFactor = null, level = null, ftpWatts = null,
            plannedWorkJoules = null, distanceKm = null, trainingLoad = null, carbsPerHour = null,
            missing = emptySet()
        )
    }
}
