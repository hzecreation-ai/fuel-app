package app.fuel.reminders

import android.app.AlarmManager
import android.app.Application
import android.content.ComponentName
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
 * Programmation des alarmes selon la variante et l'autorisation, cycle de vie d'une séance (Robolectric).
 * Horloges murale et `elapsedRealtime` simulées, partagées par le contrôleur et le planificateur.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReminderControllerTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private var now = 1_700_000_000_000L
    private var elapsed = 5_000_000L
    private lateinit var controller: ReminderController

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        LiveSessionService.running = false
        controller = ReminderController(context, clock = { now }, elapsedClock = { elapsed })
        controller.clearLog()
    }

    @After
    fun tearDown() {
        LiveSessionService.running = false
    }

    /** Avance les deux horloges ensemble, comme le temps réel. */
    private fun advance(ms: Long) {
        now += ms
        elapsed += ms
    }

    private val alarms get() = shadowOf(alarmManager).scheduledAlarms
    private fun events(event: LogEvent) = controller.logEntries().filter { it.event == event }

    @Test
    fun variantASchedulesOneExactAllowWhileIdleAlarmPerIntakeAtPlannedElapsedTimes() {
        val elapsed0 = elapsed
        controller.start(3, 60_000, AlarmVariant.EXACT_ALLOW_WHILE_IDLE, FgsMode.NONE)
        assertEquals(3, alarms.size)
        assertTrue(alarms.all { it.getType() == AlarmManager.ELAPSED_REALTIME_WAKEUP && it.isAllowWhileIdle })
        assertEquals(
            listOf(elapsed0 + 60_000, elapsed0 + 120_000, elapsed0 + 180_000),
            alarms.map { it.triggerAtMs }.sorted()
        )
    }

    @Test
    fun variantBSchedulesAlarmClocksAtPlannedWallTimes() {
        val start = now
        controller.start(2, 60_000, AlarmVariant.ALARM_CLOCK, FgsMode.NONE)
        assertEquals(2, alarms.size)
        assertTrue(alarms.all { it.alarmClockInfo != null })
        assertEquals(listOf(start + 60_000, start + 120_000), alarms.map { it.alarmClockInfo!!.triggerTime }.sorted())
        assertNotNull(alarmManager.nextAlarmClock)
    }

    @Test
    fun withoutExactPermissionFallsBackToWindowAlarms() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        controller.start(2, 60_000, AlarmVariant.EXACT_ALLOW_WHILE_IDLE, FgsMode.NONE)
        assertEquals(2, alarms.size)
        assertTrue(alarms.all { it.windowLengthMs == ReminderScheduler.FALLBACK_WINDOW_MS && !it.isAllowWhileIdle })
    }

    @Test
    fun grantingPermissionSwitchesWindowAlarmsToExactWithoutDuplicates() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        controller.start(2, 60_000, AlarmVariant.EXACT_ALLOW_WHILE_IDLE, FgsMode.NONE)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        controller.reschedule("SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED")
        assertEquals(2, alarms.size)
        assertTrue(alarms.all { it.isAllowWhileIdle })
    }

    @Test
    fun alarmFiresOnceAndDriftIsLoggedWithElapsedTimeAndNotificationState() {
        controller.start(2, 60_000, AlarmVariant.EXACT_ALLOW_WHILE_IDLE, FgsMode.NONE)
        val id = controller.session.value!!.id
        advance(60_000 + 800)
        controller.onAlarm(id, 1)
        controller.onAlarm(id, 1) // doublon ignoré
        controller.onAlarm(id + 1, 2) // alarme d'une autre séance ignorée
        val fired = events(LogEvent.FIRED).single()
        assertEquals(800L, fired.driftMs)
        assertEquals(elapsed, fired.elapsedMs)
        assertTrue(fired.detail.startsWith("notif_ok="))
        assertEquals(setOf(1), controller.session.value!!.handledIndices)
    }

    @Test
    fun pauseCancelsAlarmsAndResumeReschedulesShiftedByPauseDuration() {
        val elapsed0 = elapsed
        controller.start(3, 60_000, AlarmVariant.EXACT_ALLOW_WHILE_IDLE, FgsMode.NONE)
        controller.pause()
        assertEquals(0, alarms.size)
        advance(30_000)
        controller.resume()
        assertEquals(30_000L, controller.session.value!!.pausedTotalMs)
        assertEquals(
            listOf(elapsed0 + 90_000, elapsed0 + 150_000, elapsed0 + 210_000),
            alarms.map { it.triggerAtMs }.sorted()
        )
    }

    @Test
    fun doubleRescheduleDoesNotDuplicateAlarmsOrNotifications() {
        controller.start(3, 60_000, AlarmVariant.EXACT_ALLOW_WHILE_IDLE, FgsMode.NONE)
        val scheduled = alarms.size
        advance(61_000)
        controller.reschedule("APP_OPEN")
        controller.reschedule("APP_OPEN")
        // Même PendingIntent par prise : la reprogrammation remplace, elle n'ajoute pas.
        assertEquals(scheduled, alarms.size)
        assertEquals(listOf(1), events(LogEvent.FIRED).map { it.index })
    }

    @Test
    fun rescheduleAfterRebootCatchesUpRecentAndMarksOldAsMissed() {
        controller.start(3, 60_000, AlarmVariant.EXACT_ALLOW_WHILE_IDLE, FgsMode.NONE)
        // Redémarrage : alarmes perdues ; 7 min 30 plus tard, prises 1 et 2 en retard de plus de 5 min, 3 de 4 min 30.
        advance(7 * 60_000 + 30_000)
        controller.reschedule("BOOT_COMPLETED")
        assertEquals(listOf(1, 2), events(LogEvent.MISSED).map { it.index })
        assertEquals(listOf(3), events(LogEvent.FIRED).map { it.index })
        assertEquals(SessionStatus.FINISHED, controller.session.value!!.status)
    }

    @Test
    fun rebootDuringPauseKeepsSessionPausedWithoutAlarmsNorMissedIntakes() {
        controller.start(3, 60_000, AlarmVariant.EXACT_ALLOW_WHILE_IDLE, FgsMode.NONE)
        controller.pause()
        advance(10 * 60_000)
        controller.reschedule("BOOT_COMPLETED")
        assertEquals(SessionStatus.PAUSED, controller.session.value!!.status)
        assertEquals(0, alarms.size)
        assertTrue(events(LogEvent.MISSED).isEmpty())
        assertTrue(events(LogEvent.FIRED).isEmpty())
    }

    @Test
    fun timerFiresOnlyDueIntakesWithTimerSource() {
        controller.start(3, 60_000, AlarmVariant.EXACT_ALLOW_WHILE_IDLE, FgsMode.NONE)
        controller.fireDue(FireSource.TIMER)
        assertTrue(events(LogEvent.FIRED).isEmpty())
        advance(125_000)
        controller.fireDue(FireSource.TIMER)
        val fired = events(LogEvent.FIRED)
        assertEquals(listOf(1, 2), fired.map { it.index })
        assertTrue(fired.all { it.source == FireSource.TIMER })
    }

    @Test
    fun actionsAreLoggedOnlyForCurrentSessionAndValidIndex() {
        controller.start(2, 60_000, AlarmVariant.EXACT_ALLOW_WHILE_IDLE, FgsMode.NONE)
        val id = controller.session.value!!.id
        controller.onAction(id, 1, taken = true)
        controller.onAction(id, 2, taken = false)
        controller.onAction(id - 1, 1, taken = true) // séance périmée
        controller.onAction(id, 99, taken = true) // index hors plan
        assertEquals(listOf(1), events(LogEvent.TAKEN).map { it.index })
        assertEquals(listOf(2), events(LogEvent.SKIPPED).map { it.index })
    }

    @Test
    fun startOnActiveSessionRestartsForegroundService() {
        controller.start(2, 60_000, AlarmVariant.EXACT_ALLOW_WHILE_IDLE, FgsMode.SPECIAL_USE)
        val app = shadowOf(context)
        assertEquals(LiveSessionService::class.java.name, app.nextStartedService.component!!.className)
        // Le service passe au premier plan (onStartCommand n'est pas exécuté par Robolectric ici).
        LiveSessionService.running = true
        controller.start(2, 60_000, AlarmVariant.EXACT_ALLOW_WHILE_IDLE, FgsMode.SPECIAL_USE)
        assertFalse(events(LogEvent.STOPPED).isEmpty())
        val restarted = app.nextStartedService
        assertNotNull("le nouveau test doit relancer le service", restarted)
        assertEquals(ComponentName(context, LiveSessionService::class.java), restarted.component)
        assertNull(app.nextStartedService)
    }

    @Test
    fun stopMarksDueIntakesMissedAndCancelsAlarms() {
        controller.start(3, 60_000, AlarmVariant.EXACT_ALLOW_WHILE_IDLE, FgsMode.NONE)
        advance(61_000)
        controller.stop()
        assertEquals(0, alarms.size)
        assertEquals(SessionStatus.STOPPED, controller.session.value!!.status)
        assertEquals(1, events(LogEvent.MISSED).size)
    }

    @Test
    fun intakeTitleFitsWatchLimitForLongSessions() {
        val session = PocSession(
            id = 1,
            startWallMs = 0,
            intervalMs = 20 * 60_000L,
            intakeCount = 200,
            variant = AlarmVariant.EXACT_ALLOW_WHILE_IDLE,
            fgsMode = FgsMode.NONE,
            status = SessionStatus.RUNNING
        )
        val title = ReminderNotifications.intakeTitle(context, session, 200)
        assertEquals("Prise 200/200 · 66:40", title)
        assertTrue(title.length <= ReminderPlan.MAX_NOTIFICATION_TEXT)
    }
}
