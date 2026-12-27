package app.fuel.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import app.fuel.FuelApplication
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.SessionRepository
import app.fuel.testing.LiveFixtures
import app.fuel.testing.StrictFuelApplication
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.useClock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * Branchements du rappel de départ (ticket 126, ADR 015 § 2.2 A, § 3.7 et § 8) : l'observateur de la base suit chaque
 * chemin d'écriture, les récepteurs reçoivent heure, fuseau, alarme et actions, et l'appli réelle lance l'observateur.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DepartureWiringTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val zone = ZoneId.of("Europe/Paris")
    private val min = 60_000L
    private val h = LocalDate.of(2026, 12, 28).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
    private val gel = ProductSnapshot("Gel", ProductType.GEL, carbsG = 25.0)

    private val departureAlarms
        get() = shadowOf(alarmManager).scheduledAlarms
            .filter { shadowOf(it.operation).savedIntent.action == AlarmReceiver.ACTION_DEPARTURE }

    private fun shownDeparture() =
        notifications.activeNotifications.firstOrNull { it.id == DepartureNotifications.DEPARTURE_NOTIFICATION_ID }

    private fun grant() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ReminderNotifications.ensureChannels(context)
    }

    private suspend fun SessionRepository.ready(startAt: Long = h): Long = create(
        LiveFixtures.plannedEntity(240.0).copy(plannedStartAt = startAt, intakeIntervalMin = 20),
        items = listOf(PlannedItem(null, gel, 12.0)),
        intakes = LiveFixtures.plannedIntakes(count = 6, everyMin = 20)
    )

    @Test
    fun `time and time zone changes reach BootReceiver, next to boot, update and exact alarm permission`() {
        val pm = context.packageManager
        for (action in listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            "android.intent.action.TIME_SET",
            Intent.ACTION_TIMEZONE_CHANGED
        )) {
            val receivers = pm.queryBroadcastReceivers(Intent(action).setPackage(context.packageName), 0)
            assertTrue(action, receivers.any { it.activityInfo.name == BootReceiver::class.java.name })
        }
    }

    @Test
    fun `the observer follows every write path without any call from the screens (ADR 015 option 2-2 A)`() {
        grant()
        val clock = MutableClock(h - 12 * 60 * min, zone)
        val db = FuelDatabase.createInMemory(context)
        val sessions = SessionRepository(db.sessionDao()) { clock.millis }
        val profiles = inMemoryProfileRepository()
        val live = LiveSessionController(
            context,
            sessions,
            profiles,
            clock = { clock.millis },
            elapsedClock = { 1_000_000L },
            device = MemoryLiveDevice(),
            effects = SilentLiveEffects()
        )
        val departure = DepartureReminders(context, sessions, profiles, live, clock)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineName("test"))
        val errors = mutableListOf<Throwable>()
        try {
            departure.observe(scope) { _, error -> errors += error }
            fun alarmAt(): Long? = departureAlarms.singleOrNull()?.triggerAtTime
            fun alarmIs(what: String, expected: Long?) = awaitCondition(what) { alarmAt() == expected }

            val id = runBlocking { sessions.ready() }
            alarmIs("création", h)
            runBlocking { sessions.update(sessions.get(id)!!.copy(plannedStartAt = h + 60 * min)) }
            alarmIs("déplacement", h + 60 * min)
            runBlocking { sessions.replaceSchedule(id, listOf(PlannedItem(null, gel, 12.0)), emptyList(), 20) }
            alarmIs("horaires effacés", null)
            runBlocking {
                sessions.replaceSchedule(id, listOf(PlannedItem(null, gel, 12.0)), LiveFixtures.plannedIntakes(6), 20)
            }
            alarmIs("horaires refaits", h + 60 * min)
            runBlocking { profiles.update { it.copy(departureReminderEnabled = false) } }
            alarmIs("réglage coupé", null)
            runBlocking { profiles.update { it.copy(departureReminderEnabled = true) } }
            alarmIs("réglage rallumé", h + 60 * min)
            runBlocking { live.start(id) }
            alarmIs("démarrée depuis l'appli", null)
            runBlocking { live.cancel() }
            alarmIs("démarrage annulé", h + 60 * min)
            runBlocking { sessions.recordAsDone(id, UserProfile()) }
            alarmIs("marquée faite", null)
            val other = runBlocking { sessions.ready(h + 2 * 60 * min) }
            alarmIs("autre séance", h + 2 * 60 * min)
            runBlocking { sessions.delete(other) }
            alarmIs("supprimée", null)
            assertTrue(errors.toString(), errors.isEmpty())
        } finally {
            scope.cancel()
            db.close()
        }
    }

    @Test
    fun `alarm, start action and stop action go through the real receivers and the app container`() {
        grant()
        val app = context as StrictFuelApplication
        val clock = MutableClock(h - 60 * min, zone)
        app.container.useClock(clock)
        val sessions = app.container.data.sessionRepository
        val first = runBlocking { sessions.ready() }
        val second = runBlocking { sessions.ready(h + 3 * 60 * min) }

        // Mise à l'heure : le récepteur système recalcule le rappel.
        context.sendBroadcast(Intent(context, BootReceiver::class.java).setAction("android.intent.action.TIME_SET"))
        awaitCondition("alarme posée") { departureAlarms.singleOrNull()?.triggerAtTime == h }

        // Alarme à l'heure prévue : la notification arrive.
        clock.millis = h
        context.sendBroadcast(Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_DEPARTURE))
        awaitCondition("notification affichée") { shownDeparture() != null }

        // « Ne plus rappeler » par son vrai PendingIntent : relances arrêtées, la séance suivante prend le relais.
        shownDeparture()!!.notification.actions[2].actionIntent.send()
        awaitCondition("rappel arrêté") {
            shownDeparture() == null && departureAlarms.singleOrNull()?.triggerAtTime == h + 3 * 60 * min
        }
        assertEquals(SessionStatus.PLANNED, runBlocking { sessions.get(first)!!.status })

        // « Démarrer » de la seconde séance, par son vrai PendingIntent (récepteur, contrôleur, service).
        clock.millis = h + 3 * 60 * min
        context.sendBroadcast(Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_DEPARTURE))
        awaitCondition("seconde notification") { shownDeparture() != null }
        shownDeparture()!!.notification.actions[0].actionIntent.send()
        awaitCondition("séance démarrée") { sessions.get(second)!!.status == SessionStatus.RUNNING }
        assertEquals(h + 3 * 60 * min, runBlocking { sessions.get(second)!!.startedAt })
        awaitCondition("confirmation") {
            notifications.activeNotifications.any { it.id == DepartureNotifications.RESULT_NOTIFICATION_ID }
        }
        runBlocking { app.container.liveSession.stop() }
        awaitCondition("fond terminé") { app.container.appScope.coroutineContext.job.children.none { it.isActive } }
    }

    @Test
    @Config(application = FuelApplication::class)
    fun `the real application starts the departure observer`() {
        val app = context as FuelApplication
        val observer = app.container.appScope.coroutineContext.job.children
            .firstOrNull { (it as? CoroutineScope)?.coroutineContext?.get(CoroutineName)?.name == "departure-observer" }
        try {
            assertTrue(observer?.isActive == true)
        } finally {
            app.container.appScope.coroutineContext.job.children.forEach { it.cancel() }
        }
    }
}
