package app.fuel.reminders

import android.app.AlarmManager
import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.testing.InMemoryPreferencesDataStore
import app.fuel.testing.LiveFixtures
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * QA 088 (hypothèse 2 du développeur) : `cancel()` et `stopAllAndRun()` dont la coroutine est annulée pendant la
 * lecture du profil (`runSuspendCatching`) s'arrêtent **avant** toute écriture : la séance reste en cours, cohérente
 * (statut `RUNNING`, alarmes, marqueur, service), et une nouvelle demande aboutit normalement.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveSessionCancellationTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val now = 1_700_000_000_000L
    private val elapsed = 5_000_000L

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var controller: LiveSessionController
    private val effects = Effects()
    private val device = Device()

    /** Profil dont la lecture reste bloquée tant que [blocked] est vrai (signale [reached] en y entrant). */
    private class GatedDataStore(private val inner: DataStore<Preferences>) : DataStore<Preferences> {
        @Volatile var blocked = false
        var reached = CompletableDeferred<Unit>()

        override val data: Flow<Preferences> = flow {
            if (blocked) {
                reached.complete(Unit)
                awaitCancellation()
            }
            emitAll(inner.data)
        }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) =
            inner.updateData(transform)
    }

    private class Effects : LiveEffects {
        var service: LiveSnapshot? = null
        var remindersCleared = 0

        override fun showReminder(sessionId: Long, reminder: LiveReminder) = Unit

        override fun cancelReminder(key: String) = Unit

        override fun cancelReminders() {
            remindersCleared++
        }

        override fun syncService(snapshot: LiveSnapshot?) {
            service = snapshot
        }
    }

    private class Device : LiveSessionDevice(RuntimeEnvironment.getApplication()) {
        var id: Long? = null

        override fun owns(sessionId: Long) = id == sessionId

        override fun mark(sessionId: Long) {
            id = sessionId
        }

        override fun clear() {
            id = null
        }
    }

    private val store = GatedDataStore(InMemoryPreferencesDataStore())

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        db = FuelDatabase.createInMemory(context)
        sessions = SessionRepository(db.sessionDao()) { now }
        controller = LiveSessionController(
            context,
            sessions,
            ProfileRepository(store),
            clock = { now },
            elapsedClock = { elapsed },
            device = device,
            effects = effects
        )
    }

    @After
    fun tearDown() = db.close()

    private val alarms get() = shadowOf(alarmManager).scheduledAlarms

    private fun runningSession(): Long = runBlocking {
        val id = sessions.create(LiveFixtures.plannedEntity(), intakes = LiveFixtures.plannedIntakes(3))
        controller.start(id)
        id
    }

    /** Lance [action], attend qu'elle bloque sur la lecture du profil, puis annule sa coroutine. */
    private fun cancelledDuringProfileRead(action: suspend () -> Unit) = runBlocking {
        store.blocked = true
        store.reached = CompletableDeferred()
        val job = launch { action() }
        store.reached.await()
        job.cancelAndJoin()
        store.blocked = false
        assertTrue(job.isCancelled)
    }

    private fun assertStillRunning(id: Long) {
        assertEquals(SessionStatus.RUNNING, runBlocking { sessions.get(id)!!.status })
        assertEquals(3, alarms.size)
        assertEquals(id, device.id)
        assertNotNull(effects.service)
        assertNotNull(controller.live.value)
        assertEquals(0, effects.remindersCleared)
    }

    @Test
    fun `cancel interrupted while reading the profile leaves the session running and consistent`() {
        val id = runningSession()
        assertEquals(3, alarms.size)

        cancelledDuringProfileRead { controller.cancel() }

        assertStillRunning(id)
        // Verrou libéré : un nouvel « Annuler » aboutit et défait tout.
        assertEquals(id, runBlocking { controller.cancel() })
        assertEquals(SessionStatus.PLANNED, runBlocking { sessions.get(id)!!.status })
        assertTrue(alarms.isEmpty())
        assertNull(device.id)
        assertNull(effects.service)
        assertNull(controller.live.value)
    }

    @Test
    fun `stopAllAndRun interrupted while reading the profile neither wipes nor half stops`() {
        val id = runningSession()
        var wiped = false

        cancelledDuringProfileRead { controller.stopAllAndRun { wiped = true } }

        assertFalse(wiped)
        assertStillRunning(id)
        // Nouvelle demande : alarmes, marqueur et service défaits, puis effacement.
        runBlocking { controller.stopAllAndRun { wiped = true } }
        assertTrue(wiped)
        assertTrue(alarms.isEmpty())
        assertNull(device.id)
        assertNull(effects.service)
    }
}
