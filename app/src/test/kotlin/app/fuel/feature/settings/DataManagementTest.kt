package app.fuel.feature.settings

import android.app.AlarmManager
import android.app.Application
import app.fuel.data.backup.BackupCheck
import app.fuel.data.backup.BackupError
import app.fuel.data.backup.DataBackup
import app.fuel.data.backup.ImportResult
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.SessionRepository
import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.engine.Sport
import app.fuel.reminders.LiveEffects
import app.fuel.reminders.LiveReminder
import app.fuel.reminders.LiveSessionController
import app.fuel.reminders.LiveSessionDevice
import app.fuel.reminders.LiveSnapshot
import app.fuel.reminders.StartResult
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MemorySecretStore
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
 * Ticket 017 avec le vrai contrôleur de rappels (alarmes Robolectric) : « Supprimer toutes mes données » arrête la
 * séance en cours (alarmes, notifications, service, marqueur) puis vide base, profil et coffre (ENF-4) ; l'import
 * est refusé pendant une séance en cours.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DataManagementTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val now = 1_700_000_000_000L

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val secrets = MemorySecretStore()
    private val effects = RecordingEffects()
    private val device = MemoryDevice()
    private var cachesCleared = 0
    private lateinit var controller: LiveSessionController
    private lateinit var management: AppDataManagement

    private class RecordingEffects : LiveEffects {
        var remindersCancelled = 0
        var service: LiveSnapshot? = null

        override fun showReminder(sessionId: Long, reminder: LiveReminder) = Unit

        override fun cancelReminder(key: String) = Unit

        override fun cancelReminders() {
            remindersCancelled++
        }

        override fun syncService(snapshot: LiveSnapshot?) {
            service = snapshot
        }
    }

    private class MemoryDevice : LiveSessionDevice(RuntimeEnvironment.getApplication()) {
        var id: Long? = null

        override fun owns(sessionId: Long) = id == sessionId

        override fun mark(sessionId: Long) {
            id = sessionId
        }

        override fun clear() {
            id = null
        }
    }

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        db = FuelDatabase.createInMemory(context)
        sessions = SessionRepository(db.sessionDao()) { now }
        controller = LiveSessionController(
            context,
            sessions,
            profiles,
            clock = { now },
            elapsedClock = { 5_000_000L },
            device = device,
            effects = effects
        )
        val backup = DataBackup(db.backupDao(), profiles, secrets, { BuiltInProducts.all(context) }) { now }
        management = AppDataManagement(backup, controller) { cachesCleared++ }
    }

    @After
    fun tearDown() = db.close()

    private val alarms get() = shadowOf(alarmManager).scheduledAlarms

    private fun runningSession(): Long = runBlocking {
        profiles.update { UserProfile(mainSport = Sport.CYCLING, disclaimerAcceptedVersion = 1) }
        IntervalsAccountRepository(secrets).save(IntervalsCredentials("0", "SECRET-KEY-123456"))
        val id = sessions.create(LiveFixtures.plannedEntity(), intakes = LiveFixtures.plannedIntakes(4))
        assertEquals(StartResult.Started, controller.start(id))
        id
    }

    @Test
    fun `delete all stops the running session then empties database, profile and vault (ENF-4)`() {
        val id = runningSession()
        assertTrue(alarms.isNotEmpty())
        assertEquals(id, device.id)

        runBlocking { management.wipeAll() }

        // Rappels : alarmes annulées, notifications retirées, service arrêté, marqueur effacé.
        assertTrue(alarms.isEmpty())
        assertNull(device.id)
        assertTrue(effects.remindersCancelled > 0)
        assertNull(effects.service)
        assertNull(controller.live.value)
        // Données : base vide (génériques seuls), profil vide (retour à l'accueil), coffre vide, caches vidés.
        assertNull(runBlocking { sessions.activeSession() })
        assertNull(runBlocking { sessions.get(id) })
        val products = runBlocking { db.productDao().getAll() }
        assertTrue(products.isNotEmpty() && products.all { it.isBuiltIn })
        assertEquals(UserProfile(), runBlocking { profiles.current() })
        assertTrue(secrets.values.value.isEmpty())
        assertEquals(1, cachesCleared)
        // Une alarme arrivée après coup ne trouve plus rien.
        runBlocking { controller.onAlarm(id, "i1") }
        assertNull(effects.service)
    }

    /** Ticket 054 (CA12) : la révocation est tentée d'abord, puis tout est effacé, même hors ligne. */
    @Test
    fun `delete all revokes the intervals token first, offline does not block the wipe`() {
        val calls = mutableListOf<String>()
        val backup = DataBackup(db.backupDao(), profiles, secrets, { BuiltInProducts.all(context) }) { now }
        val offline = AppDataManagement(
            backup,
            controller,
            revokeIntervals = {
                calls += "revoke"
                assertTrue("révocation avant l'effacement", secrets.values.value.isNotEmpty())
                throw java.io.IOException("hors ligne")
            }
        ) { calls += "caches" }
        runBlocking {
            IntervalsAccountRepository(secrets).saveOAuth("token-054-not-real", "i1", null, "CALENDAR:READ")
        }
        // CA8 : ni le jeton ni l'athlète dans l'export.
        val exported = runBlocking { offline.export() }
        assertTrue(!exported.contains("token-054-not-real") && !exported.contains("\"i1\""))

        runBlocking { offline.wipeAll() }

        assertEquals(listOf("revoke", "caches"), calls)
        assertTrue(secrets.values.value.isEmpty())
    }

    @Test
    fun `delete all also cancels the pending test alarm (review minor 6)`() {
        controller.scheduleTest()
        assertEquals(1, alarms.size)
        runBlocking { management.wipeAll() }
        assertTrue(alarms.isEmpty())
    }

    @Test
    fun `delete all without a running session works too`() {
        runBlocking {
            profiles.update { UserProfile(mainSport = Sport.TRAIL, disclaimerAcceptedVersion = 1) }
            management.wipeAll()
        }
        assertEquals(UserProfile(), runBlocking { profiles.current() })
        assertEquals(1, cachesCleared)
    }

    @Test
    fun `import is refused while a session is running, nothing changes`() {
        val id = runningSession()
        val text = runBlocking { management.export() }
        val backup = (management.check(text) as BackupCheck.Valid).backup

        val result = runBlocking { management.import(backup) }

        assertEquals(ImportResult.Failed(BackupError.SESSION_IN_PROGRESS), result)
        assertEquals(SessionStatus.RUNNING, runBlocking { sessions.get(id) }!!.status)
        assertTrue(alarms.isNotEmpty())
    }

    @Test
    fun `an exported running session is imported interrupted once the session is over`() {
        val id = runningSession()
        val text = runBlocking { management.export() }
        runBlocking { controller.stop() }

        val result = runBlocking { management.import((management.check(text) as BackupCheck.Valid).backup) }

        assertTrue(result is ImportResult.Imported)
        assertEquals(SessionStatus.ABANDONED, runBlocking { sessions.get(id) }!!.status)
        assertNull(runBlocking { sessions.activeSession() })
    }
}
