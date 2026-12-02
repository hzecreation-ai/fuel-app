package app.fuel.reminders

import android.app.AlarmManager
import android.app.Application
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.SessionRepository
import app.fuel.testing.LiveFixtures
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.async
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
 * Cycle de vie de la séance en cours (ticket 015) sur une vraie base Room en mémoire et un vrai `AlarmManager`
 * (Robolectric) : démarrage, déclenchement, Pris / Sauté, pause / reprise, arrêt, redémarrage, restauration.
 * Horloges murale et `elapsedRealtime` simulées ; notifications et service remplacés par un enregistreur.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveSessionControllerTest {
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

    private class RecordingEffects : LiveEffects {
        val shown = mutableListOf<String>()
        var service: LiveSnapshot? = null
        var serviceStops = 0

        /** BUG-065 : nombre de publications du service à faire échouer (démarrage refusé, par exemple). */
        var failingStarts = 0

        override fun showReminder(sessionId: Long, reminder: LiveReminder) {
            shown += reminder.key
        }

        override fun cancelReminder(key: String) = Unit

        var remindersCleared = 0

        override fun cancelReminders() {
            remindersCleared++
        }

        override fun syncService(snapshot: LiveSnapshot?) {
            if (snapshot != null && failingStarts > 0) {
                failingStarts--
                throw IllegalStateException("service refusé")
            }
            service = snapshot
            if (snapshot == null) serviceStops++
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
        controller = newController()
    }

    @After
    fun tearDown() = db.close()

    private val profiles = inMemoryProfileRepository()

    private fun newController() = LiveSessionController(
        context,
        sessions,
        profiles,
        clock = { now },
        elapsedClock = { elapsed },
        device = device,
        effects = effects
    )

    private fun advance(ms: Long) {
        now += ms
        elapsed += ms
    }

    private val alarms get() = shadowOf(alarmManager).scheduledAlarms

    private fun planned(count: Int, everyMin: Int = 20): Long = runBlocking {
        sessions.create(LiveFixtures.plannedEntity(), intakes = LiveFixtures.plannedIntakes(count, everyMin))
    }

    private fun intakes(id: Long) = runBlocking { sessions.getDetails(id)!!.orderedIntakes() }

    private fun session(id: Long) = runBlocking { sessions.get(id)!! }

    @Test
    fun `start runs the session and schedules one exact alarm per intake at its time (RAP-1 CA1)`() {
        val id = planned(3)
        val elapsed0 = elapsed
        assertEquals(StartResult.Started, runBlocking { controller.start(id) })
        assertEquals(SessionStatus.RUNNING, session(id).status)
        assertEquals(now, session(id).startedAt)
        assertEquals(3, alarms.size)
        assertTrue(alarms.all { it.getType() == AlarmManager.ELAPSED_REALTIME_WAKEUP && it.isAllowWhileIdle })
        assertEquals(listOf(20, 40, 60).map { elapsed0 + it * min }, alarms.map { it.triggerAtMs }.sorted())
        assertEquals(id, effects.service?.session?.id)
        assertEquals(ReminderScheduler.Mechanism.EXACT_ALLOW_WHILE_IDLE, controller.lastMechanism)
    }

    @Test
    fun `BUG-065 - a start failing after RUNNING is undone, the next start really starts`() {
        val id = planned(3)
        val before = session(id)
        effects.failingStarts = 1

        val failure = runCatching { runBlocking { controller.start(id) } }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals(before.startedAt, session(id).startedAt)
        assertEquals(before.intakeIntervalMin, session(id).intakeIntervalMin)
        assertEquals(SessionStatus.PLANNED, session(id).status)
        assertNull(device.id)
        assertTrue("alarmes annulées", alarms.isEmpty())
        assertNull(controller.live.value)
        assertNull(effects.service)
        assertTrue(effects.serviceStops >= 1)

        assertEquals(StartResult.Started, runBlocking { controller.start(id) })
        assertEquals(SessionStatus.RUNNING, session(id).status)
        assertEquals(id, device.id)
        assertEquals(id, effects.service?.session?.id)
        assertEquals(id, controller.live.value?.session?.id)
        assertEquals(3, alarms.size)
    }

    @Test
    fun `a second session cannot start while one is running`() {
        val first = planned(2)
        val second = planned(2)
        runBlocking { controller.start(first) }
        assertEquals(StartResult.OtherActive(first), runBlocking { controller.start(second) })
        assertEquals(SessionStatus.PLANNED, session(second).status)
        assertEquals(StartResult.Started, runBlocking { controller.start(first) })
        runBlocking { controller.stop() }
        assertEquals(StartResult.NotStartable, runBlocking { controller.start(first) })
    }

    @Test
    fun `only the next 50 alarms are pending and the window slides on each alarm (ticket 007)`() {
        val id = planned(120, everyMin = 5)
        runBlocking { controller.start(id) }
        assertEquals(ReminderPlan.MAX_SCHEDULED_ALARMS, alarms.size)
        advance(5 * min)
        runBlocking { controller.onAlarm(id, "i${intakes(id).first().id}") }
        // La prise 1 est déclenchée ; la 51ᵉ est maintenant programmée.
        val times = alarms.map { it.triggerAtMs }
        assertTrue(times.contains(elapsed + 50 * 5 * min))
    }

    @Test
    fun `alarm marks the intake fired once and shows its notification`() {
        val id = planned(2)
        runBlocking { controller.start(id) }
        val first = intakes(id).first()
        advance(20 * min)
        runBlocking { controller.onAlarm(id, "i${first.id}") }
        runBlocking { controller.onAlarm(id, "i${first.id}") }
        assertEquals(listOf("i${first.id}"), effects.shown)
        val fired = intakes(id).first()
        assertEquals(IntakeStatus.FIRED, fired.status)
        assertEquals(now, fired.firedAtWall)
        assertEquals(elapsed, fired.firedAtElapsed)
    }

    @Test
    fun `alarms of another session are ignored`() {
        val id = planned(2)
        runBlocking { controller.start(id) }
        runBlocking { controller.onAlarm(id + 99, "i1") }
        assertTrue(effects.shown.isEmpty())
    }

    @Test
    fun `taken and skipped from the notification are recorded once and can be undone (RAP-1 CA4, SEC-4)`() {
        val id = planned(3)
        runBlocking { controller.start(id) }
        val (first, second) = intakes(id)
        advance(20 * min)
        runBlocking { controller.onAlarm(id, "i${first.id}") }
        assertEquals(IntakeStatus.FIRED, runBlocking { controller.decide(id, first.id, IntakeStatus.TAKEN) })
        // Action répétée (montre + téléphone) : ignorée, statut et heure inchangés.
        val actedAt = intakes(id).first().actedAt
        advance(min)
        assertNull(runBlocking { controller.decide(id, first.id, IntakeStatus.TAKEN) })
        assertEquals(actedAt, intakes(id).first().actedAt)
        // Prise suivante sautée en avance : son alarme est annulée, puis « Annuler » la reprogramme.
        val before = alarms.size
        assertEquals(IntakeStatus.PENDING, runBlocking { controller.decide(id, second.id, IntakeStatus.SKIPPED) })
        assertEquals(before - 1, alarms.size)
        runBlocking { controller.undo(id, second.id, IntakeStatus.PENDING) }
        assertEquals(IntakeStatus.PENDING, intakes(id)[1].status)
        assertNull(intakes(id)[1].actedAt)
        assertEquals(before, alarms.size)
        // Action d'une ancienne notification (autre séance) : ignorée.
        assertNull(runBlocking { controller.decide(id + 99, second.id, IntakeStatus.TAKEN) })
    }

    @Test
    fun `pause cancels the alarms and resume shifts them by the pause (RAP-1 CA3)`() {
        val id = planned(3)
        val elapsed0 = elapsed
        runBlocking { controller.start(id) }
        advance(10 * min)
        runBlocking { controller.pause() }
        assertEquals(SessionStatus.PAUSED, session(id).status)
        assertTrue(alarms.isEmpty())
        advance(7 * min)
        runBlocking { controller.resume() }
        val resumed = session(id)
        assertEquals(SessionStatus.RUNNING, resumed.status)
        assertEquals(7 * min, resumed.pausedTotalMs)
        assertNull(resumed.pausedAt)
        assertEquals(listOf(27, 47, 67).map { elapsed0 + it * min }, alarms.map { it.triggerAtMs }.sorted())
    }

    @Test
    fun `stop marks remaining intakes missed, ends the session and clears alarms`() {
        val id = planned(3)
        runBlocking { controller.start(id) }
        val (first) = intakes(id)
        advance(20 * min)
        runBlocking { controller.onAlarm(id, "i${first.id}") }
        advance(5 * min)
        runBlocking { controller.pause() }
        advance(5 * min)
        assertEquals(id, runBlocking { controller.stop() })
        val done = session(id)
        assertEquals(SessionStatus.DONE, done.status)
        assertEquals(now, done.endedAt)
        // La pause en cours est comptée.
        assertEquals(5 * min, done.pausedTotalMs)
        assertEquals(
            listOf(IntakeStatus.MISSED, IntakeStatus.MISSED, IntakeStatus.MISSED),
            intakes(id).map {
                it.status
            }
        )
        assertTrue(alarms.isEmpty())
        assertNull(effects.service)
        assertNull(device.id)
        assertNull(runBlocking { controller.stop() })
    }

    @Test
    fun `BUG-155 - cancel makes the session planned again, clears alarms, notifications and service`() {
        val id = planned(3)
        val startedAt = now
        runBlocking { controller.start(id) }
        val (first) = intakes(id)
        advance(20 * min)
        runBlocking { controller.onAlarm(id, "i${first.id}") }
        runBlocking { controller.decide(id, first.id, IntakeStatus.TAKEN) }
        advance(min)
        runBlocking { controller.pause() }
        val stopsBefore = effects.serviceStops

        assertEquals(id, runBlocking { controller.cancel() })

        val cancelled = session(id)
        assertEquals(SessionStatus.PLANNED, cancelled.status)
        assertNull(cancelled.startedAt)
        assertNull(cancelled.pausedAt)
        assertNull(cancelled.endedAt)
        assertTrue(intakes(id).all { it.status == IntakeStatus.PENDING && it.actedAt == null })
        assertTrue(alarms.isEmpty())
        assertNull(effects.service)
        assertNull(controller.live.value)
        assertEquals(stopsBefore + 1, effects.serviceStops)
        assertEquals(1, effects.remindersCleared)
        assertNull(device.id)
        // Rien à annuler ensuite ; une alarme en retard de la séance annulée est ignorée.
        assertNull(runBlocking { controller.cancel() })
        runBlocking { controller.onAlarm(id, "i${intakes(id)[1].id}") }
        assertEquals(listOf("i${first.id}"), effects.shown)
        // La séance prévue peut être redémarrée normalement.
        assertEquals(StartResult.Started, runBlocking { controller.start(id) })
        assertEquals(3, alarms.size)
        assertTrue(session(id).startedAt!! > startedAt)
    }

    @Test
    fun `BUG-155 - cancel of a running session also works without pause`() {
        val id = planned(2)
        runBlocking { controller.start(id) }
        assertEquals(2, alarms.size)
        assertEquals(id, runBlocking { controller.cancel() })
        assertEquals(SessionStatus.PLANNED, session(id).status)
        assertTrue(alarms.isEmpty())
        assertNull(effects.service)
    }

    @Test
    fun `BUG-155 QA - a finished session cannot be cancelled, nothing changes`() {
        val id = planned(2)
        runBlocking { controller.start(id) }
        advance(5 * min)
        runBlocking { controller.stop() }
        val before = session(id)
        val statusesBefore = intakes(id).map { it.status }
        assertNull(runBlocking { controller.cancel() })
        assertEquals(before, session(id))
        assertEquals(statusesBefore, intakes(id).map { it.status })
    }

    @Test
    fun `BUG-155 QA - two cancels at once - one wins, effects run once`() {
        val id = planned(2)
        runBlocking { controller.start(id) }
        val results = runBlocking {
            val a = async { controller.cancel() }
            val b = async { controller.cancel() }
            listOf(a.await(), b.await())
        }
        assertEquals(listOf(id), results.filterNotNull())
        assertEquals(1, effects.remindersCleared)
        assertEquals(SessionStatus.PLANNED, session(id).status)
    }

    @Test
    fun `BUG-155 QA - late notification actions of the cancelled session are ignored`() {
        val id = planned(3)
        runBlocking { controller.start(id) }
        val (first, second) = intakes(id)
        advance(20 * min)
        runBlocking { controller.onAlarm(id, "i${first.id}") }
        runBlocking { controller.cancel() }
        // « Pris », « Annuler », « Pause », « Reprendre » d'une notification restée affichée : rien ne bouge.
        assertNull(runBlocking { controller.decide(id, first.id, IntakeStatus.TAKEN) })
        runBlocking { controller.undo(id, second.id, IntakeStatus.PENDING) }
        runBlocking { controller.pause(expectedSessionId = id) }
        runBlocking { controller.resume(expectedSessionId = id) }
        runBlocking { controller.fireDue() }
        assertEquals(SessionStatus.PLANNED, session(id).status)
        assertTrue(intakes(id).all { it.status == IntakeStatus.PENDING })
        assertTrue(alarms.isEmpty())
        assertNull(effects.service)
    }

    @Test
    fun `BUG-155 QA - process killed right after the database write - next launch stops the service`() {
        val id = planned(3)
        runBlocking { controller.start(id) }
        val (first, second) = intakes(id)
        advance(20 * min)
        runBlocking { controller.onAlarm(id, "i${first.id}") }
        runBlocking { controller.decide(id, first.id, IntakeStatus.TAKEN) }
        // Mort du processus entre la transaction et les effets : la base est à jour, rien d'autre.
        assertTrue(runBlocking { sessions.cancelStart(id) })
        assertTrue(alarms.isNotEmpty())
        // Relance (ouverture de l'appli ou redémarrage du service) : nouveau contrôleur, filet `reschedule`.
        controller = newController()
        runBlocking { controller.reschedule() }
        assertNull(effects.service)
        assertNull(controller.live.value)
        // Alarme restée dans AlarmManager : elle arrive et est ignorée.
        advance(20 * min)
        val shownBefore = effects.shown.toList()
        runBlocking { controller.onAlarm(id, "i${second.id}") }
        assertEquals(shownBefore, effects.shown)
        assertTrue(intakes(id).all { it.status == IntakeStatus.PENDING })
        // La séance redevenue prévue se redémarre normalement (marqueur réécrit).
        assertEquals(StartResult.Started, runBlocking { controller.start(id) })
        assertEquals(id, device.id)
        assertEquals(SessionStatus.RUNNING, session(id).status)
    }

    @Test
    fun `after a reboot recent intakes are notified, older ones missed, the rest rescheduled`() {
        val id = planned(4, everyMin = 10)
        runBlocking { controller.start(id) }
        // Redémarrage à 0:33 : alarmes perdues, elapsedRealtime repart de zéro.
        advance(33 * min)
        alarms.toList().forEach { alarmManager.cancel(it.operation!!) }
        elapsed = 1_000L
        controller = newController()
        runBlocking { controller.reschedule() }
        val statuses = intakes(id).map { it.status }
        // 0:10 et 0:20 : plus de 5 min de retard ⇒ manquées ; 0:30 (3 min) ⇒ notifiée ; 0:40 ⇒ reprogrammée.
        assertEquals(
            listOf(IntakeStatus.MISSED, IntakeStatus.MISSED, IntakeStatus.FIRED, IntakeStatus.PENDING),
            statuses
        )
        assertEquals(1, effects.shown.size)
        assertEquals(listOf(elapsed + 7 * min), alarms.map { it.triggerAtMs })
    }

    @Test
    fun `a running session restored from another phone is abandoned (revue 008, M5)`() {
        val id = planned(3)
        runBlocking { controller.start(id) }
        alarms.toList().forEach { alarmManager.cancel(it.operation!!) }
        // Restauration : la base revient, pas le marqueur de l'appareil.
        device.clear()
        runBlocking { controller.reschedule() }
        assertEquals(SessionStatus.ABANDONED, session(id).status)
        assertTrue(alarms.isEmpty())
        assertNull(runBlocking { sessions.activeSession() })
    }

    @Test
    fun `degraded mode without exact alarm permission uses window alarms and the timer fires due intakes`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val id = planned(2)
        runBlocking { controller.start(id) }
        assertEquals(ReminderScheduler.Mechanism.WINDOW, controller.lastMechanism)
        assertTrue(alarms.none { it.isAllowWhileIdle })
        advance(21 * min)
        runBlocking { controller.fireDue() }
        assertEquals(IntakeStatus.FIRED, intakes(id).first().status)
        assertEquals(1, effects.shown.size)
    }

    @Test
    fun `start freezes interval, hydration rhythm and sips option in the session (I1)`() {
        runBlocking {
            profiles.update { it.copy(reminderIntervalMin = 25, hydrationRhythmMin = 15, sipRemindersEnabled = true) }
        }
        val id = planned(2)
        runBlocking { controller.start(id) }
        val started = session(id)
        assertEquals(25, started.intakeIntervalMin)
        assertEquals(15, started.hydrationRhythmMin)
        assertEquals(true, started.sipRemindersEnabled)
    }

    @Test
    fun `changing the sips option during the session moves no reminder (I1)`() {
        val bottle = ProductSnapshot("Bidon", ProductType.DRINK, carbsG = 30.0, volumeMl = 500.0)
        val id = runBlocking {
            sessions.create(
                LiveFixtures.plannedEntity(),
                items = listOf(PlannedItem(null, bottle, 2.0)),
                intakes = LiveFixtures.plannedIntakes(4)
            )
        }
        runBlocking { controller.start(id) }
        val before = alarms.map { it.triggerAtMs }.sorted()
        runBlocking { profiles.update { it.copy(sipRemindersEnabled = true, hydrationRhythmMin = 20) } }
        // Reprogrammation complète (ouverture de l'appli, redémarrage) : plan recalculé depuis la séance seule.
        controller = newController()
        runBlocking { controller.reschedule() }
        assertEquals(before, alarms.map { it.triggerAtMs }.sorted())
        assertEquals(false, session(id).sipRemindersEnabled)
    }

    @Test
    fun `an alarm more than 5 minutes late is not notified, the intake is missed (M2)`() {
        val id = planned(2)
        runBlocking { controller.start(id) }
        val first = intakes(id).first()
        advance(26 * min)
        runBlocking { controller.onAlarm(id, "i${first.id}") }
        assertTrue(effects.shown.isEmpty())
        assertEquals(IntakeStatus.MISSED, intakes(id).first().status)
        // Une prise déjà faite n'est jamais déclarée manquée par une alarme tardive.
        runBlocking { controller.decide(id, intakes(id)[1].id, IntakeStatus.TAKEN) }
        advance(30 * min)
        runBlocking { controller.onAlarm(id, "i${intakes(id)[1].id}") }
        assertEquals(IntakeStatus.TAKEN, intakes(id)[1].status)
    }

    @Test
    fun `pause from an old notification of another session is ignored (M4)`() {
        val id = planned(2)
        runBlocking { controller.start(id) }
        runBlocking { controller.pause(expectedSessionId = id + 99) }
        assertEquals(SessionStatus.RUNNING, session(id).status)
        runBlocking { controller.pause(expectedSessionId = id) }
        assertEquals(SessionStatus.PAUSED, session(id).status)
        runBlocking { controller.resume(expectedSessionId = id + 99) }
        assertEquals(SessionStatus.PAUSED, session(id).status)
    }

    @Test
    fun `test reminder is scheduled one minute ahead`() {
        val (at, mechanism) = controller.scheduleTest()
        assertEquals(now + min, at)
        assertEquals(ReminderScheduler.Mechanism.EXACT_ALLOW_WHILE_IDLE, mechanism)
        assertEquals(listOf(elapsed + min), alarms.map { it.triggerAtMs })
    }
}
