package app.fuel.feature.settings

import android.app.Application
import app.fuel.data.backup.DataBackup
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.repository.SessionRepository
import app.fuel.feature.session.PlannedWorkoutSource
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.reminders.LiveSessionController
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.testing.MemorySecretStore
import app.fuel.testing.inMemoryProfileRepository
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * QA du ticket 093 (§86, point 2) : `clearCaches` est devenu `suspend` (le dépôt des séances à venir prend son verrou).
 * « Supprimer toutes mes données » vide le cache mémoire et rend la main même si une requête Intervals.icu attend
 * le réseau ; la réponse tardive de cette requête ne remet rien dans le cache.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DataWipe093QaTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val now = 1_700_000_000_000L
    private lateinit var db: FuelDatabase
    private lateinit var controller: LiveSessionController

    /** Réseau qui ne répond qu'à l'ouverture de [gate]. */
    private class StuckSource : PlannedWorkoutSource {
        override val connected = MutableStateFlow(true)
        val gate = CompletableDeferred<Unit>()

        @Volatile
        var started = 0

        override suspend fun week(): NetworkResult<List<PlannedWorkout>> {
            started++
            gate.await()
            return NetworkResult.Success(listOf(workout("w")))
        }

        override suspend fun range(oldest: LocalDate, newest: LocalDate): NetworkResult<List<PlannedWorkout>> {
            started++
            gate.await()
            return NetworkResult.Success(listOf(workout("m")))
        }
    }

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        db = FuelDatabase.createInMemory(context)
    }

    @After
    fun tearDown() {
        runBlocking { controller.stopAllAndRun { } }
        db.close()
    }

    @Test
    fun `QA-093-09 delete all empties the upcoming cache without waiting for a pending request`() = runBlocking {
        val source = StuckSource()
        val upcoming = UpcomingWorkoutsRepository(source, nowMillis = { now })
        val profiles = inMemoryProfileRepository()
        val sessions = SessionRepository(db.sessionDao()) { now }
        controller = LiveSessionController(context, sessions, profiles, clock = { now }, elapsedClock = { 5_000L })
        val backup = DataBackup(db.backupDao(), profiles, MemorySecretStore(), { BuiltInProducts.all(context) }) { now }
        var precalcCleared = false
        val management = AppDataManagement(backup, controller) {
            upcoming.clear()
            precalcCleared = true
        }

        // Une requête du mois bloquée sur le réseau pendant la suppression.
        val pending = launch(Dispatchers.Default) { upcoming.loadMonth(YearMonth.of(2026, 11)) }
        withTimeout(TIMEOUT_MS) { while (source.started == 0) yield() }
        assertTrue(upcoming.months.value.getValue(YearMonth.of(2026, 11)).loading)

        withTimeout(TIMEOUT_MS) { management.wipeAll() }
        assertTrue("caches vidés après la suppression", precalcCleared)
        assertTrue(upcoming.months.value.isEmpty())
        assertNull(upcoming.state.value.workouts)
        assertFalse(upcoming.state.value.loading)

        // La réponse arrive après la suppression : rien ne revient dans le cache.
        source.gate.complete(Unit)
        withTimeout(TIMEOUT_MS) { pending.join() }
        assertTrue(upcoming.months.value.isEmpty())
        assertNull(upcoming.find("m"))
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L

        fun workout(id: String) = PlannedWorkout(
            id = id, name = "Séance $id", category = "WORKOUT", typeLabel = null, sport = null,
            start = null, durationMinutes = 60, intensityFactor = null, level = null, ftpWatts = null,
            plannedWorkJoules = null, distanceKm = null, trainingLoad = null, carbsPerHour = null,
            missing = emptySet()
        )
    }
}
