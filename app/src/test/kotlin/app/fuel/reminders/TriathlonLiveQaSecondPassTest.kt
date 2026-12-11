package app.fuel.reminders

import android.app.AlarmManager
import android.app.Application
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.MultisportCalculator
import app.fuel.domain.MultisportOutcome
import app.fuel.domain.SessionCapabilities
import app.fuel.domain.SessionForm
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.toSegments
import app.fuel.domain.toSessionEntity
import app.fuel.engine.Sport
import app.fuel.testing.TriathlonLiveFixtures
import app.fuel.testing.TriathlonLiveFixtures.BIKE_INTAKES_MIN
import app.fuel.testing.TriathlonLiveFixtures.BIKE_START_MIN
import app.fuel.testing.TriathlonLiveFixtures.RUN_INTAKES_MIN
import app.fuel.testing.TriathlonLiveFixtures.RUN_START_MIN
import app.fuel.testing.inMemoryProfileRepository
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
 * Ticket 085-e, revue + QA (2e passe) : cas complémentaires des décisions du porteur du 11/12/2026, sur une vraie base
 * Room en mémoire et un vrai `AlarmManager` (Robolectric) : processus relancé pendant la marge de la natation, vélo
 * démarré sans jamais « Je pars courir » (rappels de course après la limite du vélo, déclenchés), triathlon sans
 * glucides démarré (aucune alarme ni notification de prise, gorgées activées comprises).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TriathlonLiveQaSecondPassTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private var now = 1_700_000_000_000L
    private var elapsed = 5_000_000L
    private val min = 60_000L

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var controller: LiveSessionController
    private val effects = RecordingEffects()
    private val device = MemoryDevice()
    private var elapsed0 = 0L

    private class RecordingEffects : LiveEffects {
        val shown = mutableListOf<String>()
        var service: LiveSnapshot? = null

        override fun showReminder(sessionId: Long, reminder: LiveReminder) {
            shown += reminder.key
        }

        override fun cancelReminder(key: String) = Unit

        override fun cancelReminders() = Unit

        override fun syncService(snapshot: LiveSnapshot?) {
            service = snapshot
        }
    }

    private class MemoryDevice : LiveSessionDevice(RuntimeEnvironment.getApplication()) {
        var owner: Long? = null

        override fun owns(sessionId: Long) = owner == sessionId

        override fun mark(sessionId: Long) {
            owner = sessionId
        }

        override fun clear() {
            owner = null
        }
    }

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        db = FuelDatabase.createInMemory(context)
        sessions = SessionRepository(db.sessionDao()) { now }
        controller = newController()
    }

    @After
    fun tearDown() = db.close()

    private fun newController() = LiveSessionController(
        context,
        sessions,
        inMemoryProfileRepository(),
        clock = { now },
        elapsedClock = { elapsed },
        device = device,
        effects = effects
    )

    private fun advance(ms: Long) {
        now += ms
        elapsed += ms
    }

    private fun start(id: Long) {
        elapsed0 = elapsed
        assertEquals(StartResult.Started, runBlocking { controller.start(id) })
    }

    private val alarms get() = shadowOf(alarmManager).scheduledAlarms

    private val live get() = controller.live.value!!

    private fun press(id: Long) = runBlocking { controller.startNextSegment(id) }

    private fun intakeReminderMinutes() = live.reminders.filter { it.intakeId != null }.map { it.offsetSec / 60.0 }

    private fun assertAlarmsMatchReminders() = assertEquals(
        live.reminders.map { elapsed0 + it.offsetSec * 1_000L }.filter { it > elapsed }.sorted(),
        alarms.map { it.triggerAtMs }.filter { it > elapsed }.sorted()
    )

    private val swimMargin = TriathlonLiveFixtures.SWIM_MIN * SegmentTimeline.SPORT_OVERRUN_LIMIT
    private val bikeMargin = TriathlonLiveFixtures.BIKE_MIN * SegmentTimeline.SPORT_OVERRUN_LIMIT

    private fun planned(shiftMin: Double, shiftRunMin: Double) =
        BIKE_INTAKES_MIN.map { BIKE_START_MIN + it + shiftMin } +
            RUN_INTAKES_MIN.map { RUN_START_MIN + it + shiftRunMin }

    private fun triathlonM() = runBlocking {
        TriathlonLiveFixtures.create(sessions, ProductRepository(db.productDao()))
    }

    /** Triathlon S tel que l'enregistre l'appli quand il n'y a aucun glucide à prendre : ni ravito ni horaires. */
    private fun triathlonWithoutCarbs(): Long = runBlocking {
        val request = TriathlonForm().withFormat(TriathlonPreset.SPRINT, hasFtp = false)
            .toRequest(SessionForm(sport = Sport.CYCLING, startTimeText = "08:00"), UserProfile())!!
        val calculation = (MultisportCalculator().calculate(request) as MultisportOutcome.Success).calculation
        val entity = calculation.toSessionEntity(0L, WeatherSource.NONE).copy(targetCarbsTotalG = 0.0)
        val id = sessions.createMultisport(entity, calculation.toSegments(emptyMap()))
        sessions.update(sessions.get(id)!!.copy(sipRemindersEnabled = true))
        assertTrue(SessionCapabilities.startsWithoutSchedule(sessions.get(id)!!))
        id
    }

    @Test
    fun `QA2 - process killed during the swim margin - restarted controller keeps the swim, its limit and alarms`() {
        val id = triathlonM()
        start(id)
        // Toujours dans l'eau à 40 min (prévu 32) : processus tué, alarmes perdues, relance.
        advance(40 * min)
        alarms.toList().forEach { alarmManager.cancel(it.operation!!) }
        controller = newController()
        runBlocking { controller.reschedule() }
        assertEquals(0, live.timeline!!.current(40 * min).position)
        assertEquals(planned(swimMargin, swimMargin), intakeReminderMinutes())
        assertAlarmsMatchReminders()
        assertTrue("rien n'a sonné pendant la natation", effects.shown.isEmpty())
        // « Je pars à vélo » à 42 min après la relance : vélo à 42 min (6 min de retard), course avec la marge du vélo.
        advance(2 * min)
        assertTrue(press(id))
        assertEquals(planned(6.0, 6.0 + bikeMargin), intakeReminderMinutes())
        assertAlarmsMatchReminders()
    }

    @Test
    fun `QA2 - Je pars a velo without ever Je pars courir - run reminders ring only after the bike limit`() {
        val id = triathlonM()
        start(id)
        advance(BIKE_START_MIN * min)
        assertTrue(press(id))
        // Course prévue après la limite du vélo : 36 + 112,5 + 2 = 150,5 min.
        val runStartMin = BIKE_START_MIN + TriathlonLiveFixtures.BIKE_MIN + bikeMargin + TriathlonLiveFixtures.T2_MIN
        assertEquals(planned(0.0, bikeMargin), intakeReminderMinutes())
        // Minute par minute jusqu'à la fin, sans aucun autre appui : les prises sonnent à leur heure, dans l'ordre.
        val firedAt = mutableMapOf<String, Long>()
        val endMin = (runStartMin + TriathlonLiveFixtures.RUN_MIN).toLong()
        for (minute in BIKE_START_MIN + 1..endMin) {
            advance(min)
            runBlocking { controller.fireDue() }
            effects.shown.filter { it !in firedAt }.forEach { firedAt[it] = minute }
        }
        val intakeKeys = live.reminders.filter { it.intakeId != null }
        assertEquals(intakeKeys.map { it.key }.toSet(), firedAt.keys.filter { it.startsWith("i") }.toSet())
        val runKeys = intakeKeys.filter { it.offsetSec >= runStartMin * 60 }.map { it.key }
        assertEquals(2, runKeys.size)
        assertTrue(runKeys.all { firedAt.getValue(it) >= runStartMin })
        // Segment courant : T2 entre la limite du vélo et la course.
        assertEquals(3, live.timeline!!.current(((runStartMin - 1) * min).toLong()).position)
        assertEquals(SessionStatus.RUNNING, runBlocking { sessions.get(id)!! }.status)
    }

    @Test
    fun `BUG-215 - double press on Je pars a velo starts the bike only, Je pars courir works after 1 min`() {
        val id = triathlonM()
        start(id)
        advance(BIKE_START_MIN * min)
        assertTrue(press(id))
        // Second appui 300 ms plus tard (doigts mouillés, rebond) : refusé, la course n'est pas démarrée.
        advance(300)
        assertFalse(press(id))
        val bikeStart = runBlocking { sessions.segments(id) }.first { it.position == 2 }.startedAt
        assertNotNull(bikeStart)
        assertNull(runBlocking { sessions.segments(id) }.first { it.position == 4 }.startedAt)
        assertEquals(2, live.timeline!!.current(BIKE_START_MIN * min + 300).position)
        assertEquals("rappels du vélo présents", planned(0.0, bikeMargin), intakeReminderMinutes())
        assertAlarmsMatchReminders()
        // « Je pars courir » 1 min après le départ du vélo : accepté, la course démarre, plus de rappel du vélo.
        advance(min - 300)
        assertTrue(press(id))
        assertNotNull(runBlocking { sessions.segments(id) }.first { it.position == 4 }.startedAt)
        val runShift = (BIKE_START_MIN + 1 - RUN_START_MIN).toDouble()
        assertEquals(RUN_INTAKES_MIN.map { RUN_START_MIN + it + runShift }, intakeReminderMinutes())
        assertAlarmsMatchReminders()
    }

    @Test
    fun `QA2 - triathlon without carbs starts, follows its segments, no intake nor sip alarm ever`() {
        val id = triathlonWithoutCarbs()
        start(id)
        assertNotNull("service et notification persistante", effects.service)
        assertNotNull(live.timeline)
        assertTrue(live.reminders.isEmpty())
        assertTrue(alarms.isEmpty())
        advance(20 * min)
        assertTrue(press(id))
        assertTrue(live.reminders.isEmpty())
        assertTrue(alarms.isEmpty())
        advance(40 * min)
        assertTrue(press(id))
        advance(40 * min)
        runBlocking { controller.fireDue() }
        assertTrue(effects.shown.isEmpty())
        assertEquals(id, runBlocking { controller.stop() })
        assertEquals(SessionStatus.DONE, runBlocking { sessions.get(id)!! }.status)
    }
}
