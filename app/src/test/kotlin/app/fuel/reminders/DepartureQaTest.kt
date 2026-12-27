package app.fuel.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import app.fuel.MainActivity
import app.fuel.data.backup.BackupCheck
import app.fuel.data.backup.DataBackup
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.SessionRepository
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MemorySecretStore
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
 * Passe « revue + QA » du ticket 126 (27/12/2026) : cas non couverts par les tests du développeur. Restauration d'une
 * sauvegarde (CA2, CA12), notifications de l'appli coupées (CA10), `PendingIntent` immuables et distincts (ADR 015
 * § 3.1 point 5), action périmée d'une séance déplacée, balayage après la fin, séance de 40 min sur le vrai
 * planificateur (CA6), propriétés de la notification et de l'erreur (D126-1, D126-5).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DepartureQaTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val zone = ZoneId.of("Europe/Paris")
    private val min = 60_000L
    private val h = LocalDate.of(2026, 12, 28).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
    private val clock = MutableClock(h - 12 * 60 * min, zone)
    private var elapsed = 9_000_000L
    private val gel = ProductSnapshot("Gel", ProductType.GEL, carbsG = 25.0)

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private lateinit var live: LiveSessionController
    private lateinit var departure: DepartureReminders

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ReminderNotifications.ensureChannels(context)
        db = FuelDatabase.createInMemory(context)
        sessions = SessionRepository(db.sessionDao()) { clock.millis }
        live = LiveSessionController(
            context,
            sessions,
            profiles,
            clock = { clock.millis },
            elapsedClock = { elapsed },
            device = MemoryLiveDevice(),
            effects = SilentLiveEffects()
        )
        departure = DepartureReminders(context, sessions, profiles, live, clock)
    }

    @After
    fun tearDown() = db.close()

    private fun ready(startAt: Long = h, durationMin: Double = 240.0): Long = runBlocking {
        sessions.create(
            LiveFixtures.plannedEntity(durationMin).copy(plannedStartAt = startAt, intakeIntervalMin = 20),
            items = listOf(PlannedItem(null, gel, 12.0)),
            intakes = LiveFixtures.plannedIntakes(count = 6, everyMin = 20)
        )
    }

    private fun sync(alert: Boolean = false) = runBlocking { departure.sync(alert) }

    private fun advanceTo(wallMs: Long) {
        elapsed += wallMs - clock.millis
        clock.millis = wallMs
    }

    private val departureAlarms
        get() = shadowOf(alarmManager).scheduledAlarms
            .filter { shadowOf(it.operation).savedIntent.action == AlarmReceiver.ACTION_DEPARTURE }

    private fun alarmWall(): Long? = departureAlarms.singleOrNull()?.let {
        if (it.type == AlarmManager.RTC_WAKEUP) it.triggerAtTime else clock.millis + (it.triggerAtTime - elapsed)
    }

    private fun fire(): Long {
        val at = alarmWall()!!
        advanceTo(at)
        sync(alert = true)
        return at
    }

    private fun shown(): Notification? =
        notifications.activeNotifications.firstOrNull { it.id == DepartureNotifications.DEPARTURE_NOTIFICATION_ID }
            ?.notification

    private fun result(): Notification? =
        notifications.activeNotifications.firstOrNull { it.id == DepartureNotifications.RESULT_NOTIFICATION_ID }
            ?.notification

    private fun key(id: Long) = runBlocking { DepartureKey(id, sessions.get(id)!!.plannedStartAt) }

    @Test
    fun `restoring a backup brings the departure alarm back through the observer, with its setting (CA2, CA12)`() {
        val backup = DataBackup(db.backupDao(), profiles, MemorySecretStore(), { BuiltInProducts.all(context) }) {
            clock.millis
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineName("qa-126"))
        val errors = mutableListOf<Throwable>()
        try {
            departure.observe(scope) { _, error -> errors += error }
            ready()
            awaitCondition("alarme posée") { alarmWall() == h }
            val exported = runBlocking { backup.export() }

            runBlocking { backup.wipeAll() }
            awaitCondition("effacement : plus d'alarme") { departureAlarms.isEmpty() }

            val parsed = (backup.check(exported) as BackupCheck.Valid).backup
            runBlocking { backup.restore(parsed) }
            awaitCondition("restauration : alarme revenue") { alarmWall() == h }

            // Le réglage coupé voyage avec la sauvegarde : restauré, il retire l'alarme.
            runBlocking { profiles.update { it.copy(departureReminderEnabled = false) } }
            awaitCondition("réglage coupé") { departureAlarms.isEmpty() }
            val withSettingOff = runBlocking { backup.export() }
            runBlocking { profiles.update { it.copy(departureReminderEnabled = true) } }
            awaitCondition("réglage rallumé") { alarmWall() == h }
            runBlocking { backup.restore((backup.check(withSettingOff) as BackupCheck.Valid).backup) }
            awaitCondition("réglage restauré coupé") { departureAlarms.isEmpty() }
            assertFalse(runBlocking { profiles.current().departureReminderEnabled })
            assertTrue(errors.toString(), errors.isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `app notifications switched off in Android set no departure alarm (CA10)`() {
        shadowOf(notifications).setNotificationsEnabled(false)
        ready()
        sync()
        assertTrue(departureAlarms.isEmpty())
        shadowOf(notifications).setNotificationsEnabled(true)
        sync()
        assertEquals(h, alarmWall())
    }

    @Test
    fun `alarm and action PendingIntents are immutable, the actions distinct per session and per action`() {
        val first = ready()
        val second = ready(startAt = h + 3 * 60 * min)
        sync()
        assertTrue(shadowOf(departureAlarms.single().operation).flags and PendingIntent.FLAG_IMMUTABLE != 0)

        fun actionsOf(id: Long): List<PendingIntent> {
            val notification = DepartureNotifications.build(context, key(id), "t", "x", alert = true, timeoutMs = 1)
            return notification.actions.map { it.actionIntent } + notification.deleteIntent
        }
        val all = actionsOf(first) + actionsOf(second)
        assertTrue(all.all { shadowOf(it).flags and PendingIntent.FLAG_IMMUTABLE != 0 })
        assertTrue(all.all { shadowOf(it).isBroadcast })
        // Une donnée par séance et par action : aucun PendingIntent n'en écrase un autre.
        assertEquals(all.size, all.map { shadowOf(it).savedIntent.data }.toSet().size)
        assertEquals(
            listOf(
                NotificationActionReceiver.ACTION_DEPARTURE_START,
                NotificationActionReceiver.ACTION_DEPARTURE_SNOOZE,
                NotificationActionReceiver.ACTION_DEPARTURE_STOP,
                NotificationActionReceiver.ACTION_DEPARTURE_DISMISSED
            ),
            actionsOf(first).map { shadowOf(it).savedIntent.action }
        )
        // Récepteur non exporté : seules l'appli et le système (notification, montre) le joignent.
        val receiver = context.packageManager.getReceiverInfo(
            android.content.ComponentName(context, NotificationActionReceiver::class.java),
            0
        )
        assertFalse(receiver.exported)
    }

    @Test
    fun `the departure notification is public, a reminder, not ongoing, and is replaced on each relaunch (CA5, CA6)`() {
        ready()
        sync()
        fire()
        val notification = shown()!!
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
        assertEquals(Notification.CATEGORY_REMINDER, notification.category)
        assertEquals(0, notification.flags and Notification.FLAG_ONGOING_EVENT)
        assertEquals(0, notification.flags and Notification.FLAG_ONLY_ALERT_ONCE)
        // Retrait par le système en filet : à H+65 au plus tard.
        assertEquals(65 * min, notification.timeoutAfter)
        val channel = notifications.getNotificationChannel(DepartureNotifications.CHANNEL_DEPARTURE)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertEquals(Notification.VISIBILITY_PUBLIC, channel.lockscreenVisibility)
        fire()
        assertEquals(1, notifications.activeNotifications.count { it.notification.channelId == "departure" })
    }

    @Test
    fun `a 40 min session is relaunched 8 times at most, up to its planned end (CA6)`() {
        ready(durationMin = 40.0)
        sync()
        val alerts = mutableListOf<Long>()
        while (departureAlarms.isNotEmpty()) {
            val at = fire()
            if (shown() != null) alerts += at
        }
        assertEquals((0..8).map { h + it * 5 * min }, alerts)
        assertNull(shown())
    }

    @Test
    fun `a stale snooze from a moved session does not touch the new reminder`() {
        val id = ready()
        sync()
        fire()
        val old = key(id)
        runBlocking { sessions.update(sessions.get(id)!!.copy(plannedStartAt = h + 2 * 60 * min)) }
        sync()
        // Appui tardif sur « Dans 5 min » de l'ancienne notification (relais montre).
        runBlocking { departure.snooze(old) }
        assertEquals(h + 2 * 60 * min, alarmWall())
        assertEquals(AlarmManager.RTC_WAKEUP, departureAlarms.single().type)
        assertNull(DepartureStore(context).read().snooze)
    }

    @Test
    fun `a swipe reported after the reminder ended changes nothing`() {
        val id = ready()
        sync()
        while (departureAlarms.isNotEmpty()) fire()
        assertEquals(h + 65 * min, clock.millis)
        val before = DepartureStore(context).read()
        // Retrait par le système (setTimeoutAfter) : la diffusion de balayage arrive après la fin.
        runBlocking { departure.snooze(key(id), dismissed = true) }
        assertEquals(before, DepartureStore(context).read())
        assertTrue(departureAlarms.isEmpty())
        assertNull(shown())
    }

    @Test
    fun `a recalculation one second before the planned time keeps the ringing reminder at H (QA 126)`() {
        ready()
        sync()
        // Ouverture de l'appli (ou écriture en base) à 7:59:59 : rien ne s'affiche encore, l'alarme reste à 8:00.
        advanceTo(h - 1_000)
        sync()
        assertNull(shown())
        assertEquals(h, alarmWall())
        fire()
        val notification = shown()!!
        assertNull("notification sonore, pas le groupe silencieux", notification.group)
    }

    @Test
    fun `a recalculation one second before a relaunch does not skip it (QA 126)`() {
        ready()
        sync()
        fire()
        advanceTo(h + 5 * min - 1_000)
        sync()
        assertEquals(h + 5 * min, alarmWall())
        assertEquals(h + 5 * min, fire())
        assertTrue(shown()!!.extras.getCharSequence(Notification.EXTRA_TITLE).toString().endsWith("5\u00A0min"))
    }

    @Test
    fun `an exact alarm a little early still rings once per relaunch`() {
        ready()
        sync()
        fire()
        // Relance de H+5 tirée 500 ms en avance : elle sonne et la suivante est à H+10, pas H+5 une seconde fois.
        advanceTo(h + 5 * min - 500)
        sync(alert = true)
        assertNotNull(shown())
        assertEquals(h + 10 * min, alarmWall())
    }

    @Test
    fun `the failure notice is silent, has no action and opens the app (D126-5)`() {
        val id = ready()
        sync()
        fire()
        runBlocking { sessions.replaceSchedule(id, listOf(PlannedItem(null, gel, 12.0)), emptyList(), 20) }
        runBlocking { departure.start(key(id)) }
        val failed = result()!!
        assertTrue(failed.actions.isNullOrEmpty())
        val open = shadowOf(failed.contentIntent)
        assertTrue(open.isActivity)
        assertEquals(MainActivity::class.java.name, open.savedIntent.component?.className)
        // Sans son ni vibration pour cette notification (setSilent de NotificationCompat).
        assertNull(failed.sound)
        assertNull(failed.vibrate)
        assertNotNull(failed.group)
    }
}
