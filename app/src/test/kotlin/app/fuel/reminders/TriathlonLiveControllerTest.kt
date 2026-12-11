package app.fuel.reminders

import android.app.AlarmManager
import android.app.Application
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.storedParameters
import app.fuel.engine.Sport
import app.fuel.testing.TriathlonLiveFixtures
import app.fuel.testing.TriathlonLiveFixtures.BIKE_INTAKES_MIN
import app.fuel.testing.TriathlonLiveFixtures.BIKE_START_MIN
import app.fuel.testing.TriathlonLiveFixtures.RUN_INTAKES_MIN
import app.fuel.testing.TriathlonLiveFixtures.RUN_START_MIN
import app.fuel.testing.inMemoryProfileRepository
import kotlin.math.roundToInt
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
 * Ticket 085-e : triathlon en cours sur une vraie base Room en mémoire et un vrai `AlarmManager` (Robolectric), avec
 * des horloges simulées : démarrage (natation confirmée, réglages figés par segment), rappels seulement à vélo et en
 * course, bouton qui confirme le premier segment non confirmé et recale les alarmes (en avance, en retard), pause.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TriathlonLiveControllerTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private var now = 1_700_000_000_000L
    private var elapsed = 5_000_000L
    private val min = 60_000L

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var controller: LiveSessionController
    private val effects = RecordingEffects()
    private var id = 0L
    private var start = 0L
    private var elapsed0 = 0L

    private class RecordingEffects : LiveEffects {
        val shown = mutableListOf<String>()
        var service: LiveSnapshot? = null

        /** BUG-065 : nombre de publications du service à faire échouer (démarrage refusé). */
        var failingStarts = 0

        override fun showReminder(sessionId: Long, reminder: LiveReminder) {
            shown += reminder.key
        }

        override fun cancelReminder(key: String) = Unit

        override fun cancelReminders() = Unit

        override fun syncService(snapshot: LiveSnapshot?) {
            if (snapshot != null && failingStarts > 0) {
                failingStarts--
                throw IllegalStateException("service refusé")
            }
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
        id = runBlocking { TriathlonLiveFixtures.create(sessions, ProductRepository(db.productDao())) }
    }

    @After
    fun tearDown() = db.close()

    private val device = MemoryDevice()

    /** Nouveau contrôleur sur la même base et le même appareil (processus tué puis relancé). */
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

    private fun started() {
        start = now
        elapsed0 = elapsed
        assertEquals(StartResult.Started, runBlocking { controller.start(id) })
    }

    private val alarms get() = shadowOf(alarmManager).scheduledAlarms

    private val live get() = controller.live.value!!

    private fun segments() = runBlocking { sessions.segments(id) }

    /** Décalages (min) des rappels de prise publiés. */
    private fun intakeReminderMinutes() = live.reminders.filter { it.intakeId != null }.map { it.offsetSec / 60.0 }

    private fun planned(shiftMin: Int = 0, shiftRunMin: Int = shiftMin) =
        BIKE_INTAKES_MIN.map { (BIKE_START_MIN + it + shiftMin).toDouble() } +
            RUN_INTAKES_MIN.map { (RUN_START_MIN + it + shiftRunMin).toDouble() }

    @Test
    fun `start - swim confirmed at the start, settings frozen by segment, session settings stay null`() {
        started()
        val saved = segments()
        assertEquals(start, saved[0].startedAt)
        assertTrue(saved.drop(1).all { it.startedAt == null })
        assertEquals(SessionStatus.RUNNING, runBlocking { sessions.get(id)!! }.status)
        // Vélo : réglages enregistrés par l'écran Horaires ; course : défaut du sport ou du profil, figé ici.
        assertEquals(20, saved[2].intakeIntervalMin)
        assertEquals(10, saved[2].hydrationRhythmMin)
        val session = runBlocking { sessions.get(id)!! }
        assertEquals(
            session.storedParameters()
                .intervalFor(Sport.RUNNING, UserProfile().reminderIntervalMin.toDouble()).roundToInt(),
            saved[4].intakeIntervalMin
        )
        assertNull(saved[0].intakeIntervalMin)
        assertNull(saved[1].intakeIntervalMin)
        assertNull(session.intakeIntervalMin)
        assertNull(session.hydrationRhythmMin)
    }

    @Test
    fun `reminders only on the bike and the run, never in the swim or transitions`() {
        runBlocking { sessions.update(sessions.get(id)!!.copy(sipRemindersEnabled = true)) }
        started()
        val reminders = live.reminders
        assertEquals(planned(), intakeReminderMinutes())
        val bike = (BIKE_START_MIN * 60) until ((BIKE_START_MIN + TriathlonLiveFixtures.BIKE_MIN) * 60)
        val run = (RUN_START_MIN * 60)..((RUN_START_MIN + TriathlonLiveFixtures.RUN_MIN) * 60)
        assertTrue(reminders.all { it.offsetSec in bike || it.offsetSec in run })
        // Glucides : pas avant 15 min de vélo ; eau (gorgées) possible dès le début du vélo.
        val firstCarbs = reminders.filter { it.intakeId != null }.minOf { it.offsetSec }
        assertTrue(firstCarbs >= (BIKE_START_MIN + 15) * 60)
        val sips = reminders.filter { it.intakeId == null && it.offsetSec in bike }
        assertTrue("gorgées au vélo", sips.isNotEmpty())
        assertTrue(sips.minOf { it.offsetSec } < (BIKE_START_MIN + 15) * 60)
        // Pas de boisson en course (aucune boisson emportée) ; clés uniques dans la séance.
        assertEquals(reminders.size, reminders.map { it.key }.toSet().size)
        // Une alarme par rappel, à son heure.
        assertEquals(
            reminders.map { elapsed0 + it.offsetSec * 1_000L }.sorted(),
            alarms.map { it.triggerAtMs }.sorted()
        )
        // Numérotation sur toute la séance : la première prise de la course est la 4e sur 5.
        assertTrue(reminders.first { it.offsetSec == (RUN_START_MIN + 15) * 60 }.text.endsWith("4/5"))
    }

    @Test
    fun `late - T1 confirmed 5 min late shifts the remaining intakes and their alarms by 5 min`() {
        started()
        advance(37 * min)
        assertTrue(runBlocking { controller.startNextSegment(id) })
        assertEquals(now, segments()[1].startedAt)
        assertEquals(planned(5), intakeReminderMinutes())
        assertEquals(planned(5), live.intakes.map { it.plannedOffsetSec / 60.0 })
        assertEquals(
            live.reminders.map { elapsed0 + it.offsetSec * 1_000L }.sorted(),
            alarms.map { it.triggerAtMs }.sorted()
        )
        // Heures enregistrées inchangées (l'historique garde le plan).
        val stored = runBlocking { sessions.getDetails(id)!! }.orderedIntakes().map { it.plannedOffsetSec / 60.0 }
        assertEquals(planned(), stored)
    }

    @Test
    fun `early - T1 then bike confirmed early bring the intakes forward`() {
        started()
        advance(30 * min)
        runBlocking { controller.startNextSegment(id) }
        assertEquals(planned(-2), intakeReminderMinutes())
        // Vélo pris 1 min après T1 (prévu 4) : 5 min d'avance au total sur le vélo et la course.
        advance(1 * min)
        runBlocking { controller.startNextSegment(id) }
        assertEquals(now, segments()[2].startedAt)
        assertEquals(planned(-5), intakeReminderMinutes())
        assertEquals(
            live.reminders.map { elapsed0 + it.offsetSec * 1_000L }.sorted(),
            alarms.map { it.triggerAtMs }.sorted()
        )
    }

    @Test
    fun `the button never skips a segment and stops once the run is confirmed`() {
        started()
        // Passage automatique au vélo (36 min) sans appui : le bouton confirme d'abord T1, puis le vélo…
        advance(40 * min)
        runBlocking { controller.startNextSegment(id) }
        assertNotNull(segments()[1].startedAt)
        assertNull(segments()[2].startedAt)
        runBlocking { controller.startNextSegment(id) }
        runBlocking { controller.startNextSegment(id) }
        runBlocking { controller.startNextSegment(id) }
        assertTrue(segments().all { it.startedAt != null })
        assertFalse(runBlocking { controller.startNextSegment(id) })
        assertFalse(runBlocking { controller.startNextSegment(id + 1) })
    }

    @Test
    fun `pause - the pause is not lateness, a later pause keeps the confirmed starts`() {
        started()
        advance(20 * min)
        runBlocking { controller.pause() }
        advance(10 * min)
        // Bouton pendant la pause, à 20 min de séance : T1 commence à 20 min (12 min d'avance), pris en compte à la reprise.
        runBlocking { controller.startNextSegment(id) }
        assertEquals(planned(-12), intakeReminderMinutes())
        runBlocking { controller.resume() }
        assertEquals(now, segments()[1].startedAt)
        assertEquals(planned(-12), intakeReminderMinutes())
        assertEquals(
            live.reminders.map { elapsed0 + 10 * min + it.offsetSec * 1_000L }.sorted(),
            alarms.map { it.triggerAtMs }.sorted()
        )
        // Nouvelle pause de 7 min après la confirmation : les débuts confirmés ne bougent pas en temps de séance.
        advance(5 * min)
        runBlocking { controller.pause() }
        advance(7 * min)
        runBlocking { controller.resume() }
        val timeline = live.timeline!!
        assertEquals(20 * min, timeline.segment(1)!!.startMs)
        assertEquals(planned(-12), intakeReminderMinutes())
        assertEquals(
            live.reminders.map { elapsed0 + 17 * min + it.offsetSec * 1_000L }.sorted(),
            alarms.map { it.triggerAtMs }.sorted()
        )
    }

    @Test
    fun `cancelling the triathlon clears the confirmed segments`() {
        started()
        advance(33 * min)
        runBlocking { controller.startNextSegment(id) }
        assertEquals(id, runBlocking { controller.cancel() })
        assertTrue(segments().all { it.startedAt == null })
        assertEquals(SessionStatus.PLANNED, runBlocking { sessions.get(id)!! }.status)
    }

    @Test
    fun `an alarm in the bike fires its reminder at the shifted time`() {
        started()
        advance(37 * min)
        runBlocking { controller.startNextSegment(id) }
        // Première prise du vélo : 36 + 20 + 5 = 61 min.
        val first = live.reminders.first { it.intakeId != null }
        assertEquals(61 * 60, first.offsetSec)
        advance(24 * min)
        runBlocking { controller.onAlarm(id, first.key) }
        assertEquals(listOf(first.key), effects.shown)
    }

    // --- Revue + QA du 085-e ---

    @Test
    fun `QA - a triathlon start failing after RUNNING is undone, segments as before, next start works`() {
        val before = segments()
        effects.failingStarts = 1
        val failure = runCatching { runBlocking { controller.start(id) } }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertEquals(SessionStatus.PLANNED, runBlocking { sessions.get(id)!! }.status)
        assertEquals(before, segments())
        assertTrue("alarmes annulées", alarms.isEmpty())
        assertNull(controller.live.value)

        started()
        assertEquals(start, segments()[0].startedAt)
        assertEquals(planned(), intakeReminderMinutes())
    }

    @Test
    fun `QA - process killed after a late T1 - the restarted controller keeps the shift and its alarms`() {
        started()
        advance(37 * min)
        runBlocking { controller.startNextSegment(id) }
        // Processus tué, alarmes perdues ; relance à 0:40 (pas de redémarrage du téléphone : même horloge élapsée).
        advance(3 * min)
        alarms.toList().forEach { alarmManager.cancel(it.operation!!) }
        controller = newController()
        runBlocking { controller.reschedule() }
        assertEquals(planned(5), intakeReminderMinutes())
        assertEquals(planned(5), live.intakes.map { it.plannedOffsetSec / 60.0 })
        assertEquals(
            live.reminders.filter { it.offsetSec * 1_000L > 40 * min }.map { elapsed0 + it.offsetSec * 1_000L }
                .sorted(),
            alarms.map { it.triggerAtMs }.sorted()
        )
        // Le bouton reprend au segment suivant (le vélo), jamais T1 une seconde fois.
        assertEquals(2, live.timeline!!.next()!!.position)
    }

    @Test
    fun `QA - stopped while paused - the confirmed starts keep their session time`() {
        started()
        advance(37 * min)
        runBlocking { controller.startNextSegment(id) }
        advance(5 * min)
        runBlocking { controller.pause() }
        advance(10 * min)
        assertEquals(id, runBlocking { controller.stop() })
        val session = runBlocking { sessions.get(id)!! }
        assertEquals(SessionStatus.DONE, session.status)
        assertEquals(10 * min, session.pausedTotalMs)
        // Même convention que les heures prévues des prises (`startedAt + pausedTotalMs + temps de séance`).
        val timeline = SegmentTimeline.of(session, segments())!!
        assertEquals(0L, timeline.segment(0)!!.startMs)
        assertEquals(37 * min, timeline.segment(1)!!.startMs)
    }
}
