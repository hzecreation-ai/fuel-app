package app.fuel.repository

import app.fuel.feature.session.PlannedWorkoutSource
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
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
 * QA du ticket 093 (§86) : cas limites du verrou unique de [UpcomingWorkoutsRepository], sur de vrais fils
 * (`Dispatchers.Default`) : `clear()` jamais bloqué par le réseau, annulations (BUG-028 semaine, mois), déconnexion
 * pendant une requête, rafales répétées **pendant** que les requêtes attendent le réseau.
 */
class UpcomingWorkoutsRepositoryQaTest {

    /** Réseau lent : chaque requête attend [gate] ; compte les appels. */
    private class SlowSource : PlannedWorkoutSource {
        override val connected = MutableStateFlow(true)
        val weekCalls = AtomicInteger()
        val rangeCalls = AtomicInteger()
        val started = AtomicInteger()

        @Volatile
        var gate = CompletableDeferred<Unit>()

        override suspend fun week(): NetworkResult<List<PlannedWorkout>> {
            weekCalls.incrementAndGet()
            started.incrementAndGet()
            gate.await()
            return NetworkResult.Success(listOf(workout("w")))
        }

        override suspend fun range(oldest: LocalDate, newest: LocalDate): NetworkResult<List<PlannedWorkout>> {
            rangeCalls.incrementAndGet()
            started.incrementAndGet()
            gate.await()
            return NetworkResult.Success(listOf(workout("m-$oldest")))
        }
    }

    private val source = SlowSource()
    private var now = 5_000_000L
    private val repository = UpcomingWorkoutsRepository(source, nowMillis = { now })
    private val november = YearMonth.of(2026, 11)

    private suspend fun awaitStarted(count: Int) = withTimeout(TIMEOUT_MS) {
        while (source.started.get() < count) yield()
    }

    @Test
    fun `QA-093-01 clear never waits for a request stuck on the network`() = runBlocking {
        val week = launch(Dispatchers.Default) { repository.refresh() }
        val month = launch(Dispatchers.Default) { repository.loadMonth(november) }
        awaitStarted(2)

        // Le réseau ne répond jamais : clear() (déconnexion, « Supprimer toutes mes données ») rend la main.
        withTimeout(TIMEOUT_MS) { repository.clear() }
        assertNull(repository.state.value.workouts)
        assertFalse(repository.state.value.loading)
        assertTrue(repository.months.value.isEmpty())

        week.cancel()
        month.cancel()
        withTimeout(TIMEOUT_MS) {
            week.join()
            month.join()
        }
        // Les annulations d'une ancienne génération ne réécrivent rien.
        assertFalse(repository.state.value.loading)
        assertTrue(repository.months.value.isEmpty())
    }

    @Test
    fun `QA-093-02 BUG-028 a cancelled week request leaves nothing loading and does not use up the minute`() =
        runBlocking {
            val job = launch(Dispatchers.Default) { repository.refresh() }
            awaitStarted(1)
            assertTrue(repository.state.value.loading)
            job.cancel()
            withTimeout(TIMEOUT_MS) { job.join() }
            assertFalse(repository.state.value.loading)

            // Prochaine ouverture de l'accueil dans la même minute : la requête part (minute non consommée).
            source.gate.complete(Unit)
            withTimeout(TIMEOUT_MS) { repository.refresh(force = false) }
            assertEquals(2, source.weekCalls.get())
            assertEquals(listOf("w"), repository.state.value.workouts?.map { it.id })
        }

    @Test
    fun `QA-093-03 a cancelled month request is not marked loading nor already asked`() = runBlocking {
        val job = launch(Dispatchers.Default) { repository.loadMonth(november) }
        awaitStarted(1)
        assertTrue(repository.months.value.getValue(november).loading)
        job.cancel()
        withTimeout(TIMEOUT_MS) { job.join() }
        assertFalse(repository.months.value.getValue(november).loading)

        source.gate.complete(Unit)
        withTimeout(TIMEOUT_MS) { repository.loadMonth(november) }
        assertEquals(2, source.rangeCalls.get())
        assertEquals(listOf("m-2026-11-01"), repository.months.value.getValue(november).workouts?.map { it.id })
    }

    @Test
    fun `QA-093-04 disconnection during a request, the late answer does not bring back the old account`() =
        runBlocking {
            val job = launch(Dispatchers.Default) { repository.refresh() }
            val month = launch(Dispatchers.Default) { repository.loadMonth(november) }
            awaitStarted(2)

            // Déconnexion : l'appel suivant voit la source déconnectée et vide le cache.
            source.connected.value = false
            withTimeout(TIMEOUT_MS) { repository.refresh() }
            source.gate.complete(Unit)
            withTimeout(TIMEOUT_MS) {
                job.join()
                month.join()
            }
            assertNull("aucune séance du compte déconnecté", repository.state.value.workouts)
            assertTrue(repository.months.value.isEmpty())
            assertNull(repository.find("w"))
            assertEquals("sans clé, aucune requête de plus", 1, source.weekCalls.get())
        }

    @Test
    fun `QA-093-05 repeated bursts while requests wait on the network never leave anything stuck`() = runBlocking {
        val months = List(3) { november.plusMonths(it.toLong()) }
        repeat(ROUNDS) { round ->
            val local = SlowSource()
            val repo = UpcomingWorkoutsRepository(local, nowMillis = { now })
            val jobs = List(BURST) { i ->
                launch(Dispatchers.Default) {
                    when (i % 5) {
                        0 -> repo.refresh(force = true)
                        1 -> repo.loadMonth(months[i % months.size], force = true)
                        2 -> repo.clear()
                        3 -> repo.loadMonth(months[(i + 1) % months.size])
                        else -> repo.refresh()
                    }
                }
            }
            // Le réseau répond au milieu de la rafale : clear() croise des requêtes en vol.
            while (local.started.get() == 0) yield()
            local.gate.complete(Unit)
            withTimeout(TIMEOUT_MS) { jobs.forEach { it.join() } }

            assertFalse("tour $round : semaine en chargement", repo.state.value.loading)
            assertTrue("tour $round : mois en chargement", repo.months.value.values.none { it.loading })
            val weekBefore = local.weekCalls.get()
            val rangeBefore = local.rangeCalls.get()
            withTimeout(TIMEOUT_MS) {
                repo.refresh(force = true)
                months.forEach { repo.loadMonth(it, force = true) }
            }
            assertEquals("tour $round : semaine restée « en cours »", weekBefore + 1, local.weekCalls.get())
            assertEquals("tour $round : mois resté « en cours »", rangeBefore + months.size, local.rangeCalls.get())
        }
    }

    @Test
    fun `QA-093-06 after clear the next automatic load does not wait for the minute`() = runBlocking {
        source.gate.complete(Unit)
        repository.refresh()
        repository.loadMonth(november)
        repository.clear()
        // Reconnexion dans la même minute : chargement immédiat de la semaine et du mois.
        repository.refresh(force = false)
        repository.loadMonth(november, force = false)
        assertEquals(2, source.weekCalls.get())
        assertEquals(2, source.rangeCalls.get())
        assertEquals("w", repository.find("w")?.id)
        assertEquals("m-2026-11-01", repository.find("m-2026-11-01")?.id)
    }

    private companion object {
        const val ROUNDS = 50
        const val BURST = 200
        const val TIMEOUT_MS = 5_000L

        fun workout(id: String) = PlannedWorkout(
            id = id, name = "Séance $id", category = "WORKOUT", typeLabel = null, sport = null,
            start = null, durationMinutes = 60, intensityFactor = null, level = null, ftpWatts = null,
            plannedWorkJoules = null, distanceKm = null, trainingLoad = null, carbsPerHour = null,
            missing = emptySet()
        )
    }
}
