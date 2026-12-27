package app.fuel.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.Sport
import app.fuel.testing.LiveFixtures
import app.fuel.testing.inMemoryProfileRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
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

/** Horloge murale simulée (fuseau de Paris), avancée par le test. */
internal class MutableClock(var millis: Long, private val zone: ZoneId = ZoneId.of("Europe/Paris")) : Clock() {
    override fun getZone(): ZoneId = zone

    override fun withZone(zone: ZoneId): Clock = MutableClock(millis, zone)

    override fun instant(): Instant = Instant.ofEpochMilli(millis)

    override fun millis(): Long = millis
}

/** Effets de la séance en cours sans service ni notification (le démarrage reste réel). */
internal class SilentLiveEffects : LiveEffects {
    var service: LiveSnapshot? = null

    override fun showReminder(sessionId: Long, reminder: LiveReminder) = Unit

    override fun cancelReminder(key: String) = Unit

    override fun cancelReminders() = Unit

    override fun syncService(snapshot: LiveSnapshot?) {
        service = snapshot
    }
}

/** Marqueur d'appareil en mémoire. */
internal class MemoryLiveDevice : LiveSessionDevice(RuntimeEnvironment.getApplication()) {
    private var id: Long? = null

    override fun owns(sessionId: Long) = id == sessionId

    override fun mark(sessionId: Long) {
        id = sessionId
    }

    override fun clear() {
        id = null
    }
}

/**
 * Rappel de départ (ticket 126, ADR 015 § 8) sur une vraie base Room en mémoire, un vrai `AlarmManager` et de vraies
 * notifications (Robolectric), horloges murale et `elapsedRealtime` simulées : alarme à l'heure prévue, relances,
 * « Démarrer », « Dans 5 min », « Ne plus rappeler », balayage, séance déplacée, supprimée, démarrée, réglage,
 * natation et triathlon, autorisations.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DepartureRemindersTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val zone = ZoneId.of("Europe/Paris")
    private val min = 60_000L

    /** Séance prévue lundi 28/12/2026 à 8:00 ; le test commence la veille à 20:00. */
    private val h = LocalDate.of(2026, 12, 28).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
    private val clock = MutableClock(h - 12 * 60 * min, zone)
    private var elapsed = 9_000_000L

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val effects = SilentLiveEffects()
    private lateinit var live: LiveSessionController
    private lateinit var departure: DepartureReminders

    private val gel = ProductSnapshot("Gel", ProductType.GEL, carbsG = 25.0)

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
            effects = effects
        )
        departure = newDeparture()
    }

    @After
    fun tearDown() = db.close()

    private fun newDeparture() = DepartureReminders(context, sessions, profiles, live, clock)

    // --- Aides ---

    private fun ready(
        startAt: Long = h,
        durationMin: Double = 240.0,
        transform: (SessionEntity) -> SessionEntity = { it }
    ): Long = runBlocking {
        val entity = LiveFixtures.plannedEntity(durationMin).copy(plannedStartAt = startAt, intakeIntervalMin = 20)
        sessions.create(
            transform(entity),
            items = listOf(PlannedItem(null, gel, 12.0)),
            intakes = LiveFixtures.plannedIntakes(count = 6, everyMin = 20)
        )
    }

    private fun sync(alert: Boolean = false) = runBlocking { departure.sync(alert) }

    private fun advanceTo(wallMs: Long) {
        val delta = wallMs - clock.millis
        clock.millis = wallMs
        elapsed += delta
    }

    private val alarms get() = shadowOf(alarmManager).scheduledAlarms

    private val departureAlarms
        get() = alarms.filter { shadowOf(it.operation).savedIntent.action == AlarmReceiver.ACTION_DEPARTURE }

    private fun departureAlarm(): ShadowAlarmManager.ScheduledAlarm? = departureAlarms.singleOrNull()

    /** Heure murale de l'alarme de départ (RTC : telle quelle ; ELAPSED : convertie depuis l'heure courante). */
    private fun alarmWall(alarm: ShadowAlarmManager.ScheduledAlarm): Long = when (alarm.type) {
        AlarmManager.RTC_WAKEUP, AlarmManager.RTC -> alarm.triggerAtTime
        else -> clock.millis + (alarm.triggerAtTime - elapsed)
    }

    /** Fait sonner l'alarme de départ à son heure. */
    private fun fire(): Long {
        val at = alarmWall(departureAlarm()!!)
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

    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()

    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    private fun key(id: Long) = runBlocking { DepartureKey(id, sessions.get(id)!!.plannedStartAt) }

    // --- Programmation (CA1, CA2) ---

    @Test
    fun `a ready session tomorrow gets one wall clock exact alarm at its planned time, no notification (CA1)`() {
        ready()
        sync()
        val alarm = departureAlarm()!!
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)
        assertEquals(h, alarm.triggerAtTime)
        assertTrue(alarm.isAllowWhileIdle)
        assertEquals(ReminderScheduler.Mechanism.EXACT_ALLOW_WHILE_IDLE, departure.lastMechanism)
        assertNull(shown())
    }

    @Test
    fun `no departure alarm without intake times, with outdated times, for swimming, triathlon or a past session`() {
        ready { it.copy(sport = Sport.SWIMMING) }
        ready { it.copy(format = SessionFormat.MULTISPORT) }
        val outdated = ready()
        runBlocking { sessions.replaceSchedule(outdated, listOf(PlannedItem(null, gel, 12.0)), emptyList(), 20) }
        runBlocking { sessions.create(LiveFixtures.plannedEntity().copy(plannedStartAt = h)) }
        ready(startAt = clock.millis - 30 * min)
        sync()
        assertTrue(departureAlarms.isEmpty())
        assertNull(shown())
    }

    @Test
    fun `a session saved after its planned time gets no reminder (D1 point 3)`() {
        advanceTo(h + 10 * min)
        ready()
        sync()
        assertTrue(departureAlarms.isEmpty())
        assertNull(shown())
    }

    @Test
    fun `without the exact alarm permission the reminder falls back to setWindow (CA2)`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        ready()
        sync()
        assertEquals(ReminderScheduler.Mechanism.WINDOW, departure.lastMechanism)
        assertNotNull(departureAlarm())
    }

    @Test
    fun `without the notification permission no alarm is set (CA10)`() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ready()
        sync()
        assertTrue(departureAlarms.isEmpty())
    }

    // --- Notification et relances (CA5, CA6, D126-1 à D126-3) ---

    @Test
    fun `at the planned time the notification has exactly three actions in order, real icons, no unlock (CA5)`() {
        ready()
        sync()
        assertEquals(h, fire())
        val notification = shown()!!
        assertEquals(DepartureNotifications.CHANNEL_DEPARTURE, notification.channelId)
        assertTrue(notification.title().startsWith("Départ prévu à "))
        assertFalse(notification.title().contains("il y a"))
        assertTrue(notification.text().endsWith("· appuie sur Démarrer"))
        assertTrue(notification.title().length <= 40 && notification.text().length <= 40)
        assertEquals(
            listOf("Démarrer", "Dans 5\u00A0min", "Ne plus rappeler"),
            notification.actions.map { it.title.toString() }
        )
        assertTrue(notification.actions.all { it.getIcon() != null && !it.isAuthenticationRequired })
        assertEquals(
            listOf(R.drawable.ic_play, R.drawable.ic_snooze, R.drawable.ic_notifications_off),
            notification.actions.map { it.getIcon().resId }
        )
        assertNotNull(notification.deleteIntent)
        // Relance à H+5, en temps écoulé.
        val next = departureAlarm()!!
        assertEquals(AlarmManager.ELAPSED_REALTIME_WAKEUP, next.type)
        assertEquals(h + 5 * min, alarmWall(next))
    }

    @Test
    fun `without any press the reminder comes back 12 times up to H+60, last announced, removed at H+65 (CA6)`() {
        ready()
        sync()
        val alerts = mutableListOf<Long>()
        while (departureAlarm() != null) {
            val at = fire()
            if (shown() != null) alerts += at
            // Une seule notification à la fois : la relance remplace la précédente.
            assertTrue(notifications.activeNotifications.count { it.notification.channelId == "departure" } <= 1)
        }
        assertEquals((0..12).map { h + it * 5 * min }, alerts)
        assertEquals(h + 65 * min, clock.millis)
        assertNull(shown())
    }

    @Test
    fun `relaunch titles give the time since the planned start, the last one says it is the last (D126-3)`() {
        ready()
        sync()
        fire()
        fire()
        assertTrue(shown()!!.title().endsWith("· il y a 5\u00A0min"))
        repeat(11) { fire() }
        assertEquals(h + 60 * min, clock.millis)
        assertTrue(shown()!!.title().endsWith("· il y a 1\u00A0h"))
        assertEquals(context.getString(R.string.departure_text_last), shown()!!.text())
    }

    @Test
    fun `a session of 90 min still stops relaunching 1 h after its planned time`() {
        ready(durationMin = 90.0)
        sync()
        var count = 0
        while (departureAlarm() != null) {
            fire()
            if (shown() != null) count++
        }
        assertEquals(13, count)
    }

    // --- « Dans 5 min », balayage, « Ne plus rappeler » (CA7, CA7 bis) ---

    @Test
    fun `snooze at H+2 removes the notification at once and brings it back at H+7 (CA7 bis)`() {
        val id = ready()
        sync()
        fire()
        advanceTo(h + 2 * min)
        runBlocking { departure.snooze(key(id)) }
        assertNull(shown())
        assertEquals(h + 7 * min, alarmWall(departureAlarm()!!))
        fire()
        assertNotNull(shown())
        assertEquals(h + 12 * min, alarmWall(departureAlarm()!!))
    }

    @Test
    fun `snooze at H+58 means nothing more after H+60 (CA7 bis)`() {
        val id = ready()
        sync()
        while (clock.millis < h + 55 * min) fire()
        advanceTo(h + 58 * min)
        runBlocking { departure.snooze(key(id)) }
        assertNull(shown())
        assertTrue(departureAlarms.isEmpty())
        sync()
        assertNull(shown())
    }

    @Test
    fun `a swipe counts as snooze, the reminder comes back at H+8 (owner decision 27 12)`() {
        val id = ready()
        sync()
        fire()
        advanceTo(h + 3 * min)
        runBlocking { departure.snooze(key(id), dismissed = true) }
        assertEquals(h + 8 * min, alarmWall(departureAlarm()!!))
        fire()
        assertNotNull(shown())
    }

    @Test
    fun `stop reminding ends this session reminder only, the session and its intakes are unchanged (CA7)`() {
        val id = ready()
        val other = ready(startAt = h + 4 * 60 * min)
        sync()
        fire()
        val before = runBlocking { sessions.getDetails(id) }
        advanceTo(h + 4 * min)
        runBlocking { departure.stop(key(id)) }
        assertNull(shown())
        assertEquals(before, runBlocking { sessions.getDetails(id) })
        assertEquals(SessionStatus.PLANNED, runBlocking { sessions.get(id)!!.status })
        // L'autre séance garde son rappel.
        assertEquals(runBlocking { sessions.get(other)!!.plannedStartAt }, alarmWall(departureAlarm()!!))
        // Plus aucune relance pour la première, même après un redémarrage.
        advanceTo(h + 30 * min)
        sync()
        assertNull(shown())
    }

    // --- « Démarrer » (CA8, CA9, CA14) ---

    @Test
    fun `start at H+25 starts the session from the press, removes the reminder and confirms the first intake (CA8)`() {
        val id = ready()
        sync()
        while (clock.millis < h + 25 * min) fire()
        assertEquals(h + 25 * min, clock.millis)
        runBlocking { departure.start(key(id)) }
        val session = runBlocking { sessions.get(id)!! }
        assertEquals(SessionStatus.RUNNING, session.status)
        assertEquals(h + 25 * min, session.startedAt)
        assertNull(shown())
        assertTrue(departureAlarms.isEmpty())
        val confirmation = result()!!
        assertEquals("C'est parti", confirmation.title())
        // La confirmation suit le fuseau du téléphone (fuseau par défaut), comme en réel : le serveur de CI est en UTC.
        val firstIntake = DepartureTexts.time(h + 45 * min)
        assertEquals("1re prise à $firstIntake", confirmation.text())
        assertTrue(confirmation.actions.isNullOrEmpty())
        assertEquals(DepartureNotifications.CONFIRMATION_TIMEOUT_MS, confirmation.timeoutAfter)
    }

    @Test
    fun `a double press starts the session once`() {
        val id = ready()
        sync()
        fire()
        runBlocking {
            departure.start(key(id))
            departure.start(key(id))
        }
        assertEquals(SessionStatus.RUNNING, runBlocking { sessions.get(id)!!.status })
        assertEquals("C'est parti", result()!!.title())
    }

    @Test
    fun `start of a session that became outdated starts nothing and says so (CA8)`() {
        val id = ready()
        sync()
        fire()
        // Horaires effacés (« à recalculer », ticket 023) alors que la notification est encore affichée.
        runBlocking { sessions.replaceSchedule(id, listOf(PlannedItem(null, gel, 12.0)), emptyList(), 20) }
        runBlocking { departure.start(key(id)) }
        assertEquals(SessionStatus.PLANNED, runBlocking { sessions.get(id)!!.status })
        assertEquals(context.getString(R.string.departure_failed_title), result()!!.title())
        assertEquals(context.getString(R.string.departure_failed_text), result()!!.text())
        assertNull(shown())
    }

    @Test
    fun `start while another session runs starts nothing and says so (CA8)`() {
        val id = ready()
        val other = ready(startAt = h + 60 * min)
        sync()
        fire()
        runBlocking { live.start(other) }
        runBlocking { departure.start(key(id)) }
        assertEquals(SessionStatus.PLANNED, runBlocking { sessions.get(id)!!.status })
        assertEquals(context.getString(R.string.departure_failed_title), result()!!.title())
    }

    @Test
    fun `nothing starts by itself during a whole hour of relaunches and a reboot (CA14)`() {
        val id = ready()
        sync()
        while (departureAlarm() != null) {
            fire()
            if (clock.millis == h + 30 * min) {
                // Redémarrage : plus aucune alarme, puis filet du démarrage.
                alarms.toList().forEach { alarmManager.cancel(it.operation!!) }
                sync()
            }
        }
        assertEquals(SessionStatus.PLANNED, runBlocking { sessions.get(id)!!.status })
        assertTrue(alarms.isEmpty())
        assertNull(effects.service)
    }

    // --- Le rappel suit la séance (CA3, CA4) ---

    @Test
    fun `a moved session moves its alarm, a shown notification is removed and the cycle restarts`() {
        val id = ready()
        sync()
        fire()
        assertNotNull(shown())
        runBlocking { sessions.update(sessions.get(id)!!.copy(plannedStartAt = h + 2 * 60 * min)) }
        sync()
        assertNull(shown())
        assertEquals(h + 2 * 60 * min, alarmWall(departureAlarm()!!))
        assertEquals(AlarmManager.RTC_WAKEUP, departureAlarm()!!.type)
    }

    @Test
    fun `a deleted, done or schedule cleared session loses its reminder (CA3)`() {
        val deleted = ready()
        sync()
        runBlocking { sessions.delete(deleted) }
        sync()
        assertTrue(departureAlarms.isEmpty())

        val done = ready()
        sync()
        assertNotNull(departureAlarm())
        runBlocking { sessions.recordAsDone(done, UserProfile()) }
        sync()
        assertTrue(departureAlarms.isEmpty())

        val cleared = ready()
        sync()
        fire()
        runBlocking { sessions.replaceSchedule(cleared, listOf(PlannedItem(null, gel, 12.0)), emptyList(), 20) }
        sync()
        assertTrue(departureAlarms.isEmpty())
        assertNull(shown())
    }

    @Test
    fun `a session started from the app before its time has no reminder, nor after a cancelled start (CA3)`() {
        val id = ready()
        sync()
        advanceTo(h - 10 * min)
        runBlocking { live.start(id) }
        sync()
        assertTrue(departureAlarms.isEmpty())
        runBlocking { live.cancel() }
        assertEquals(SessionStatus.PLANNED, runBlocking { sessions.get(id)!!.status })
        // Annulé avant l'heure : redevenue prête, le rappel de 8:00 revient.
        sync()
        assertEquals(h, alarmWall(departureAlarm()!!))
    }

    @Test
    fun `a start from the notification then cancelled brings no new reminder that day (CA3)`() {
        val id = ready()
        sync()
        fire()
        runBlocking { departure.start(key(id)) }
        runBlocking { live.cancel() }
        assertEquals(SessionStatus.PLANNED, runBlocking { sessions.get(id)!!.status })
        advanceTo(h + 10 * min)
        sync(alert = true)
        assertNull(shown())
        assertTrue(departureAlarms.isEmpty())
    }

    @Test
    fun `while another session runs no departure notification is shown (CA4)`() {
        val running = ready(startAt = h - 60 * min)
        ready()
        sync()
        advanceTo(h - 30 * min)
        runBlocking { live.start(running) }
        sync()
        assertTrue(departureAlarms.isEmpty())
        advanceTo(h)
        sync(alert = true)
        assertNull(shown())
    }

    @Test
    fun `two sessions each get their own reminder, the closest first`() {
        val later = ready(startAt = h + 3 * 60 * min)
        val first = ready()
        sync()
        assertEquals(h, alarmWall(departureAlarm()!!))
        fire()
        runBlocking { departure.stop(key(first)) }
        assertEquals(runBlocking { sessions.get(later)!!.plannedStartAt }, alarmWall(departureAlarm()!!))
    }

    // --- Q126-2 : deux séances à moins de 65 min d'écart (CA4) ---

    private fun shownKey(): DepartureKey? = DepartureNotifications.shown(context)

    @Test
    fun `two close sessions without any press, the 8 30 reminder takes over at 8 30, the first stops (Q126-2)`() {
        val first = ready()
        val second = ready(startAt = h + 30 * min)
        sync()
        assertEquals(h, alarmWall(departureAlarm()!!))
        val rings = mutableListOf<Pair<Long, DepartureKey?>>()
        while (departureAlarms.isNotEmpty()) {
            val at = fire()
            rings += at to shownKey()
            // Jamais deux notifications de départ à la fois.
            assertTrue(notifications.activeNotifications.count { it.notification.channelId == "departure" } <= 1)
        }
        val expected = (0..5).map { h + it * 5 * min to key(first) } +
            (6..18).map { h + it * 5 * min to key(second) } +
            listOf(h + 95 * min to null)
        assertEquals(expected, rings)
        // La 1re séance est arrêtée pour de bon (« remplacée ») ; ses relances ne reprennent pas après 9:05.
        assertTrue(key(first) in DepartureStore(context).read().stopped)
    }

    @Test
    fun `the 8 30 reminder rings once at 8 30 with the 8 30 title, the 8 00 one is replaced (Q126-2)`() {
        ready()
        val second = ready(startAt = h + 30 * min)
        sync()
        while (clock.millis < h + 25 * min) fire()
        assertEquals(h + 30 * min, fire())
        assertEquals(key(second), shownKey())
        val notification = shown()!!
        assertNull("notification sonore, pas le groupe silencieux", notification.group)
        val time = DepartureTexts.time(h + 30 * min, java.util.TimeZone.getTimeZone(zone))
        assertTrue(notification.title(), notification.title().contains(time))
        assertEquals(1, notifications.activeNotifications.count { it.notification.channelId == "departure" })
        // Relances calées sur 8:30, pas sur 8:00.
        assertEquals(h + 35 * min, alarmWall(departureAlarm()!!))
    }

    @Test
    fun `8 00 stopped, the 8 30 reminder rings at 8 30 (Q126-2)`() {
        val first = ready()
        val second = ready(startAt = h + 30 * min)
        sync()
        fire()
        advanceTo(h + 2 * min)
        runBlocking { departure.stop(key(first)) }
        assertNull(shown())
        assertEquals(AlarmManager.RTC_WAKEUP, departureAlarm()!!.type)
        assertEquals(h + 30 * min, fire())
        assertEquals(key(second), shownKey())
    }

    @Test
    fun `8 00 snoozed to 8 32, the alarm still rings at 8 30 for the second session (Q126-2)`() {
        val first = ready()
        val second = ready(startAt = h + 30 * min)
        sync()
        fire()
        advanceTo(h + 27 * min)
        runBlocking { departure.snooze(key(first)) }
        assertNull(shown())
        // La relance de 8:00 serait à 8:32 : l'alarme unique vise l'heure de la 2e séance, avant.
        assertEquals(AlarmManager.RTC_WAKEUP, departureAlarm()!!.type)
        assertEquals(h + 30 * min, fire())
        assertEquals(key(second), shownKey())
        assertNull(DepartureStore(context).read().snooze)
        assertEquals(h + 35 * min, alarmWall(departureAlarm()!!))
    }

    @Test
    fun `after the takeover, stopping the 8 30 reminder does not bring back the 8 00 one (Q126-2)`() {
        ready()
        val second = ready(startAt = h + 30 * min)
        sync()
        while (clock.millis < h + 30 * min) fire()
        assertEquals(key(second), shownKey())
        advanceTo(h + 31 * min)
        runBlocking { departure.stop(key(second)) }
        assertNull(shown())
        assertTrue(departureAlarms.isEmpty())
    }

    @Test
    fun `8 00 started and finished before 8 30, the 8 30 reminder rings at 8 30 (Q126-2)`() {
        val first = ready()
        val second = ready(startAt = h + 30 * min)
        sync()
        fire()
        runBlocking { departure.start(key(first)) }
        // Séance en cours (ADR 015 § 3.2, CA4) : aucune alarme de départ.
        assertTrue(departureAlarms.isEmpty())
        advanceTo(h + 20 * min)
        runBlocking { live.stop() }
        sync()
        assertEquals(h + 30 * min, fire())
        assertEquals(key(second), shownKey())
        assertNull(shown()!!.group)
    }

    @Test
    fun `8 00 still running at 8 30, no reminder, at its end the 8 30 one is shown silently (Q126-2, ADR 015 3 2)`() {
        val first = ready()
        val second = ready(startAt = h + 30 * min)
        sync()
        fire()
        runBlocking { departure.start(key(first)) }
        advanceTo(h + 30 * min)
        sync(alert = true)
        assertNull(shown())
        assertTrue(departureAlarms.isEmpty())
        // Comportement de l'ADR 015 § 3.2, inchangé : l'observateur recalcule à la fin de la séance en cours ; le
        // rappel de 8:30, encore dans sa fenêtre, revient sans son et ses relances reprennent.
        advanceTo(h + 40 * min)
        runBlocking { live.stop() }
        sync()
        assertEquals(key(second), shownKey())
        assertNotNull(shown()!!.group)
        assertEquals(h + 45 * min, alarmWall(departureAlarm()!!))
    }

    @Test
    fun `second session at 8 32, 8 30 rings for 8 00 then 8 32 for the second, never twice (QA Q126-2)`() {
        val first = ready()
        val second = ready(startAt = h + 32 * min)
        sync()
        val rings = mutableListOf<Pair<Long, DepartureKey?>>()
        while (clock.millis < h + 40 * min) {
            val at = fire()
            rings += at to shownKey()
            assertTrue(notifications.activeNotifications.count { it.notification.channelId == "departure" } <= 1)
        }
        val expected = (0..6).map { h + it * 5 * min to key(first) } +
            listOf(h + 32 * min to key(second), h + 37 * min to key(second), h + 42 * min to key(second))
        assertEquals(expected, rings)
        assertTrue(key(first) in DepartureStore(context).read().stopped)
    }

    @Test
    fun `after the takeover, deleting or moving the 8 30 session does not bring back the 8 00 one (QA Q126-2)`() {
        ready()
        val second = ready(startAt = h + 30 * min)
        val third = ready(startAt = h + 31 * min)
        sync()
        while (clock.millis < h + 31 * min) fire()
        assertEquals(key(third), shownKey())
        advanceTo(h + 33 * min)
        runBlocking { sessions.delete(third) }
        sync()
        // La 8:30, remplacée par la 8:31, ne revient pas non plus.
        assertNull(shown())
        assertTrue(departureAlarms.isEmpty())
        // Déplacée plus tard : nouvelle clé, nouveau rappel à sa nouvelle heure (ADR 015 Q3), toujours pas la 8:00.
        runBlocking { sessions.update(sessions.get(second)!!.copy(plannedStartAt = h + 60 * min)) }
        sync()
        assertNull(shown())
        assertEquals(h + 60 * min, alarmWall(departureAlarm()!!))
        assertEquals(h + 60 * min, fire())
        assertEquals(key(second), shownKey())
    }

    @Test
    fun `two sessions at the same time, one notification only, stopping it brings nothing back (QA Q126-2)`() {
        val first = ready()
        ready()
        sync()
        assertEquals(h, fire())
        assertEquals(key(first), shownKey())
        assertEquals(1, notifications.activeNotifications.count { it.notification.channelId == "departure" })
        advanceTo(h + 1 * min)
        runBlocking { departure.stop(key(first)) }
        assertNull(shown())
        assertTrue(departureAlarms.isEmpty())
    }

    // --- Réglage (CA12) et filets (CA2) ---

    @Test
    fun `switching the setting off removes alarm and notification, on again sets them back (CA12)`() {
        ready()
        sync()
        fire()
        runBlocking { profiles.update { it.copy(departureReminderEnabled = false) } }
        sync()
        assertTrue(departureAlarms.isEmpty())
        assertNull(shown())
        runBlocking { profiles.update { it.copy(departureReminderEnabled = true) } }
        sync()
        assertNotNull(shown())
        assertNotNull(departureAlarm())
    }

    @Test
    fun `after a reboot during the window the notification is shown again silently with the next relaunch`() {
        ready()
        sync()
        fire()
        advanceTo(h + 12 * min)
        notifications.cancelAll()
        alarms.toList().forEach { alarmManager.cancel(it.operation!!) }
        departure = newDeparture()
        sync()
        val notification = shown()!!
        assertTrue(notification.title().endsWith("· il y a 12\u00A0min"))
        assertEquals(h + 15 * min, alarmWall(departureAlarm()!!))
    }

    @Test
    fun `wiping all data cancels the departure alarm, notifications and memory`() {
        ready()
        sync()
        fire()
        runBlocking { live.stopAllAndRun { } }
        assertTrue(departureAlarms.isEmpty())
        departure.clearAll()
        assertNull(shown())
        assertEquals(DepartureMemory(), DepartureStore(context).read())
    }
}
