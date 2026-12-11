package app.fuel.reminders

import android.app.AlarmManager
import android.app.Application
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakeStatus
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
 * course, un appui par sport (« Je pars à vélo », « Je pars courir ») qui recale les alarmes (en avance, en retard, sans
 * appui jusqu'à la limite de + 50 %), pauses (pendant l'attente comprise), « Sauté » sans report, fin de séance.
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

    private fun press() = runBlocking { controller.startNextSegment(id) }

    /** Décalages (min) des rappels de prise publiés. */
    private fun intakeReminderMinutes() = live.reminders.filter { it.intakeId != null }.map { it.offsetSec / 60.0 }

    private fun planned(shiftMin: Double = 0.0, shiftRunMin: Double = shiftMin) =
        BIKE_INTAKES_MIN.map { BIKE_START_MIN + it + shiftMin } +
            RUN_INTAKES_MIN.map { RUN_START_MIN + it + shiftRunMin }

    /** Alarmes programmées = rappels publiés à venir, à leur heure (temps élapsé), [pausedMs] de pauses comprises. */
    private fun assertAlarmsMatchReminders(pausedMs: Long = 0) = assertEquals(
        live.reminders.map { elapsed0 + pausedMs + it.offsetSec * 1_000L }.filter { it > elapsed }.sorted(),
        alarms.map { it.triggerAtMs }.filter { it > elapsed }.sorted()
    )

    /** Natation de 32 min ; sans appui, elle attend jusqu'à 48 min (+ 50 %), d'où + 16 min au vélo. */
    private val swimMargin = TriathlonLiveFixtures.SWIM_MIN * SegmentTimeline.SPORT_OVERRUN_LIMIT

    /**
     * Vélo de 75 min démarré au bouton : sans « Je pars courir », il attend jusqu'à + 50 % (37,5 min), et la course
     * avec lui.
     */
    private val bikeMargin = TriathlonLiveFixtures.BIKE_MIN * SegmentTimeline.SPORT_OVERRUN_LIMIT

    /** Prises après « Je pars à vélo » décalé de [shiftMin] : la course attend en plus la marge du vélo. */
    private fun afterBikeStart(shiftMin: Double) = planned(shiftMin, shiftMin + bikeMargin)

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
        assertEquals(planned(swimMargin), intakeReminderMinutes())
        val timeline = live.timeline!!
        val bike = (timeline.segment(2)!!.startMs / 1_000).toInt() until (timeline.segment(2)!!.endMs / 1_000).toInt()
        val run = (timeline.segment(4)!!.startMs / 1_000).toInt()..(timeline.segment(4)!!.endMs / 1_000).toInt()
        assertTrue(reminders.all { it.offsetSec in bike || it.offsetSec in run })
        // Glucides : pas avant 15 min de vélo ; eau (gorgées) possible dès le début du vélo.
        val bikeStartSec = bike.first
        val firstCarbs = reminders.filter { it.intakeId != null }.minOf { it.offsetSec }
        assertTrue(firstCarbs >= bikeStartSec + 15 * 60)
        val sips = reminders.filter { it.intakeId == null && it.offsetSec in bike }
        assertTrue("gorgées au vélo", sips.isNotEmpty())
        assertTrue(sips.minOf { it.offsetSec } < bikeStartSec + 15 * 60)
        // Pas de boisson en course (aucune boisson emportée) ; clés uniques dans la séance.
        assertEquals(reminders.size, reminders.map { it.key }.toSet().size)
        assertAlarmsMatchReminders()
        // Numérotation sur toute la séance : la première prise de la course est la 4e sur 5.
        assertTrue(
            reminders.first {
                it.offsetSec == ((RUN_START_MIN + 15 + swimMargin) * 60).toInt()
            }.text.endsWith("4/5")
        )
    }

    @Test
    fun `swim longer than planned - no bike reminder rings while still swimming (QA remark)`() {
        runBlocking { sessions.update(sessions.get(id)!!.copy(sipRemindersEnabled = true)) }
        started()
        // Natation de 32 min prévue, encore dans l'eau à 46 min : aucune alarme avant la limite + T1 (52 min).
        assertTrue(alarms.all { it.triggerAtMs >= elapsed0 + (48 + TriathlonLiveFixtures.T1_MIN) * min })
        advance(46 * min)
        runBlocking { controller.fireDue() }
        assertTrue(effects.shown.isEmpty())
        assertEquals(0, live.timeline!!.current(46 * min).position)
        // Sortie de l'eau, T1, « Je pars à vélo » à 49 min : le vélo part de là (13 min de retard).
        advance(3 * min)
        assertTrue(press())
        assertEquals(afterBikeStart(13.0), intakeReminderMinutes())
        assertTrue(effects.shown.isEmpty())
        assertAlarmsMatchReminders()
    }

    @Test
    fun `late - Je pars a velo at 43 min shifts the remaining intakes and their alarms by 7 min`() {
        started()
        advance(43 * min)
        assertTrue(press())
        assertEquals(now, segments()[2].startedAt)
        assertNull("T1 n'a pas d'appui", segments()[1].startedAt)
        assertEquals(afterBikeStart(7.0), intakeReminderMinutes())
        assertEquals(afterBikeStart(7.0), live.intakes.map { it.plannedOffsetSec / 60.0 })
        assertAlarmsMatchReminders()
        // Heures enregistrées inchangées (l'historique garde le plan).
        val stored = runBlocking { sessions.getDetails(id)!! }.orderedIntakes().map { it.plannedOffsetSec / 60.0 }
        assertEquals(planned(), stored)
    }

    @Test
    fun `early - Je pars a velo at 30 min brings the intakes 6 min forward`() {
        started()
        advance(30 * min)
        assertTrue(press())
        assertEquals(afterBikeStart(-6.0), intakeReminderMinutes())
        assertAlarmsMatchReminders()
    }

    @Test
    fun `the bike started by the athlete keeps its reminders until Je pars courir, the run waits`() {
        started()
        advance(36 * min)
        press()
        // Vélo prévu jusqu'à 111 min ; toujours à vélo à 125 min, sans appui : pas de passage à T2 ni à la course.
        advance(89 * min)
        assertEquals(2, live.timeline!!.current(125 * min).position)
        // Course reportée à la limite du vélo (36 + 112,5 + T2 2 = 150,5) : aucun rappel de course avant.
        assertEquals(afterBikeStart(0.0), intakeReminderMinutes())
        assertTrue(live.reminders.none { it.offsetSec in (111 * 60 + 1)..(150 * 60) })
        // « Je pars courir » à 125 min : la course part de là (12 min de retard sur le plan).
        assertTrue(press())
        assertEquals(planned(0.0, 12.0), intakeReminderMinutes())
        assertAlarmsMatchReminders()
        assertFalse("rien après la course", press())
    }

    @Test
    fun `Je pars courir early - the bike reminders after the press are dropped, never added to the run`() {
        started()
        advance(36 * min)
        press()
        // Vélo écourté : « Je pars courir » à 90 min ; la 3e prise du vélo (96 min) n'est plus prescrite.
        advance(54 * min)
        assertTrue(press())
        val runShift = 90.0 - RUN_START_MIN
        assertEquals(
            BIKE_INTAKES_MIN.take(2).map { BIKE_START_MIN + it.toDouble() } +
                RUN_INTAKES_MIN.map { RUN_START_MIN + it + runShift },
            intakeReminderMinutes()
        )
        assertEquals(4, live.intakes.size)
        assertTrue(live.reminders.filter { it.key.startsWith("h2.") }.all { it.offsetSec <= 90 * 60 })
        assertAlarmsMatchReminders()
        // Prises de la course inchangées : 25 g chacune, rien de reporté.
        assertTrue(live.intakes.filter { it.segmentPosition == 4 }.all { it.carbsG == 25.0 })
    }

    @Test
    fun `run longer than planned - its reminders stop cleanly at the last planned intake`() {
        started()
        advance(36 * min)
        press()
        advance(77 * min)
        press()
        val runEndSec = (RUN_START_MIN + TriathlonLiveFixtures.RUN_MIN) * 60
        assertTrue(live.reminders.all { it.offsetSec <= runEndSec })
        // Course qui dure 30 min de plus : rien à rappeler, aucune alarme reprogrammée, toujours la course.
        advance((TriathlonLiveFixtures.RUN_MIN + 30) * min)
        alarms.toList().forEach { alarmManager.cancel(it.operation!!) }
        runBlocking { controller.reschedule() }
        assertTrue(alarms.isEmpty())
        assertEquals(4, live.timeline!!.current((RUN_START_MIN + TriathlonLiveFixtures.RUN_MIN + 30) * min).position)
        assertNull(live.nextReminder(now))
    }

    @Test
    fun `the button names the next sport - after an automatic passage to the bike it starts the run`() {
        started()
        // Sans appui, vélo à 52 min (limite de la natation + T1) ; à 60 min le bouton démarre la course.
        advance(60 * min)
        assertTrue(press())
        assertNull(segments()[1].startedAt)
        assertNull(segments()[2].startedAt)
        assertEquals(now, segments()[4].startedAt)
        assertFalse(press())
        assertFalse(runBlocking { controller.startNextSegment(id + 1) })
    }

    @Test
    fun `pause - the pause is not lateness, a later pause keeps the confirmed starts`() {
        started()
        advance(20 * min)
        runBlocking { controller.pause() }
        advance(10 * min)
        // Bouton pendant la pause, à 20 min de séance : le vélo commence à 20 min (16 min d'avance), pris en compte.
        press()
        assertEquals(afterBikeStart(-16.0), intakeReminderMinutes())
        runBlocking { controller.resume() }
        assertEquals(now, segments()[2].startedAt)
        assertEquals(afterBikeStart(-16.0), intakeReminderMinutes())
        assertAlarmsMatchReminders(10 * min)
        // Nouvelle pause de 7 min après l'appui : les débuts confirmés ne bougent pas en temps de séance.
        advance(5 * min)
        runBlocking { controller.pause() }
        advance(7 * min)
        runBlocking { controller.resume() }
        assertEquals(20 * min, live.timeline!!.segment(2)!!.startMs)
        assertEquals(afterBikeStart(-16.0), intakeReminderMinutes())
        assertAlarmsMatchReminders(17 * min)
    }

    @Test
    fun `pause while the swim waits for the button - not lateness, limit in session time`() {
        started()
        advance(40 * min)
        runBlocking { controller.pause() }
        advance(15 * min)
        runBlocking { controller.resume() }
        // 40 min de séance : toujours la natation (limite à 48 min de séance, pas d'horloge).
        assertEquals(0, live.timeline!!.current(ReminderPlan.elapsedMs(live.session, now)).position)
        assertEquals(planned(swimMargin), intakeReminderMinutes())
        advance(3 * min)
        press()
        // Vélo à 43 min de séance : 7 min de retard, la pause n'en est pas.
        assertEquals(afterBikeStart(7.0), intakeReminderMinutes())
        assertAlarmsMatchReminders(15 * min)
    }

    @Test
    fun `cancelling the triathlon clears the confirmed segments`() {
        started()
        advance(33 * min)
        press()
        assertEquals(id, runBlocking { controller.cancel() })
        assertTrue(segments().all { it.startedAt == null })
        assertEquals(SessionStatus.PLANNED, runBlocking { sessions.get(id)!! }.status)
    }

    @Test
    fun `an alarm in the bike fires its reminder at the shifted time`() {
        started()
        advance(43 * min)
        press()
        // Première prise du vélo : 36 + 20 + 7 = 63 min.
        val first = live.reminders.first { it.intakeId != null }
        assertEquals(63 * 60, first.offsetSec)
        advance(20 * min)
        runBlocking { controller.onAlarm(id, first.key) }
        assertEquals(listOf(first.key), effects.shown)
    }

    @Test
    fun `Sauté never carries the intake over nor adds it to the next one`() {
        started()
        advance(36 * min)
        press()
        val before = live
        val first = before.intakes.first()
        advance(20 * min)
        runBlocking { controller.onAlarm(id, "i${first.id}") }
        assertEquals(IntakeStatus.FIRED, runBlocking { controller.decide(id, first.id, IntakeStatus.SKIPPED) })
        val after = live
        // Mêmes prises, mêmes heures, mêmes glucides ; aucun rappel ajouté ni déplacé.
        assertEquals(
            before.intakes.drop(1).map { Triple(it.id, it.plannedOffsetSec, it.carbsG) },
            after.intakes.filter { it.id != first.id }.map { Triple(it.id, it.plannedOffsetSec, it.carbsG) }
        )
        assertEquals(before.reminders, after.reminders)
        assertEquals(IntakeStatus.SKIPPED, after.statuses[first.id])
        val stored = runBlocking { sessions.getDetails(id)!! }.orderedIntakes()
        assertTrue(stored.all { it.carbsG == 25.0 })
        assertEquals(planned(), stored.map { it.plannedOffsetSec / 60.0 })
    }

    @Test
    fun `finish - only the intakes of the bike and the run become not confirmed (QA D3, BUG-208)`() {
        // Une prise rangée en natation (que l'écran Horaires ne produit pas aujourd'hui).
        val swimIntakeId = runBlocking {
            db.sessionDao().insertIntakes(
                listOf(
                    ScheduledIntakeEntity(
                        sessionId = id,
                        plannedOffsetSec = 10 * 60,
                        kind = IntakeKind.DRINK,
                        label = "Eau",
                        carbsG = 0.0,
                        waterMl = 100.0,
                        sodiumMg = 0.0,
                        segmentPosition = 0
                    )
                )
            ).single()
        }
        started()
        advance(36 * min)
        press()
        advance(54 * min)
        // « Je pars courir » à 90 min : la 3e prise du vélo n'est plus prescrite.
        press()
        val dropped = runBlocking { sessions.getDetails(id)!! }.orderedIntakes()
            .first { it.segmentPosition == 2 && it.plannedOffsetSec == (BIKE_START_MIN + 60) * 60 }.id
        assertEquals(id, runBlocking { controller.stop() })
        val statuses = runBlocking { sessions.getDetails(id)!! }.orderedIntakes().associate { it.id to it.status }
        assertEquals(IntakeStatus.PENDING, statuses[swimIntakeId])
        assertEquals(IntakeStatus.PENDING, statuses[dropped])
        assertEquals(4, statuses.values.count { it == IntakeStatus.MISSED })
        assertEquals(SessionStatus.DONE, runBlocking { sessions.get(id)!! }.status)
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
        assertEquals(planned(swimMargin), intakeReminderMinutes())
    }

    @Test
    fun `QA - process killed after a late bike start - the restarted controller keeps the shift and its alarms`() {
        started()
        advance(43 * min)
        press()
        // Processus tué, alarmes perdues ; relance à 0:46 (pas de redémarrage du téléphone : même horloge élapsée).
        advance(3 * min)
        alarms.toList().forEach { alarmManager.cancel(it.operation!!) }
        controller = newController()
        runBlocking { controller.reschedule() }
        assertEquals(afterBikeStart(7.0), intakeReminderMinutes())
        assertEquals(afterBikeStart(7.0), live.intakes.map { it.plannedOffsetSec / 60.0 })
        assertAlarmsMatchReminders()
        // Le bouton démarre ensuite la course, jamais le vélo une seconde fois.
        assertEquals(4, live.timeline!!.next(46 * min)!!.position)
    }

    @Test
    fun `QA - stopped while paused - the confirmed starts keep their session time`() {
        started()
        advance(43 * min)
        press()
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
        assertEquals(43 * min, timeline.segment(2)!!.startMs)
    }

    // --- BUG-221 ---

    /** Prise visée par l'action « Pris » de la notification de séance en cours à l'heure simulée. */
    private fun notificationTakenIntakeId(): Long? {
        val notification = ReminderNotifications.buildLive(context, live, degraded = false, nowWallMs = now)
        val taken = notification.actions.orEmpty()
            .firstOrNull { it.title.toString() == context.getString(app.fuel.R.string.action_taken) } ?: return null
        return shadowOf(taken.actionIntent).savedIntent.getLongExtra(NotificationActionReceiver.EXTRA_INTAKE_ID, -1)
    }

    /**
     * BUG-221 (Room en mémoire) : rappel du vélo parti sans réponse, puis « Je pars courir » : la notification propose
     * la prise de la course, à son heure, jamais celle du vélo. La prise du vélo n'est ni déplacée ni fusionnée ; elle
     * garde son statut et passe « Non confirmé » à la fin de la séance (défaut D3), comme avant.
     */
    @Test
    fun `BUG-221 - bike reminder left unanswered then Je pars courir - the run intake is the one to answer`() {
        started()
        advance(36 * min)
        assertTrue(press())
        // Première prise du vélo (56 min) : rappel parti, pas de réponse.
        advance(20 * min)
        runBlocking { controller.fireDue() }
        val bike = live.intakes.single { it.status == IntakeStatus.FIRED }
        assertEquals(2, bike.segmentPosition)
        assertEquals(bike.id, notificationTakenIntakeId())
        // « Je pars courir » à 60 min (course prévue à 113) : les prises de la course avancent de 53 min.
        advance(4 * min)
        assertTrue(press())
        val firstRun = live.intakes.filter { it.segmentPosition == 4 }.minBy { it.plannedOffsetSec }
        assertEquals((RUN_START_MIN + 15 - 53) * 60, firstRun.plannedOffsetSec)
        assertEquals(firstRun.id, notificationTakenIntakeId())
        // Prise du vélo inchangée : même heure, toujours notifiée sans réponse, pas de prise en plus.
        val bikeNow = live.intakes.single { it.id == bike.id }
        assertEquals(bike.plannedOffsetSec, bikeNow.plannedOffsetSec)
        assertEquals(IntakeStatus.FIRED, bikeNow.status)
        assertEquals(1 + RUN_INTAKES_MIN.size, live.intakes.size)
        // À l'heure de la prise de la course : notifiée, c'est elle que visent « Pris » / « Sauté ».
        advance(15 * min)
        runBlocking { controller.fireDue() }
        assertEquals(IntakeStatus.FIRED, live.intakes.single { it.id == firstRun.id }.status)
        assertEquals(firstRun.id, notificationTakenIntakeId())
        // Fin : la prise du vélo restée sans réponse passe « Non confirmé » (D3), rien de plus.
        assertEquals(id, runBlocking { controller.stop() })
        val statuses = runBlocking { sessions.getDetails(id)!! }.orderedIntakes().associate { it.id to it.status }
        assertEquals(IntakeStatus.MISSED, statuses[bike.id])
    }

    /**
     * QA BUG-221 (revue + QA du 11/12/2026) : processus tué puis relancé pendant la course, une prise du vélo restée
     * sans réponse : après la relecture en base (`reschedule`), la notification vise la prise de la course, la prise du
     * vélo reste notifiée à son heure (ni reportée, ni marquée) ; en pause, « Pris » vise toujours la prise de la course.
     */
    @Test
    fun `QA BUG-221 - process killed and restarted in the run - the run intake stays the one to answer`() {
        started()
        advance(36 * min)
        assertTrue(press())
        advance(20 * min)
        runBlocking { controller.fireDue() }
        val bike = live.intakes.single { it.status == IntakeStatus.FIRED }
        advance(4 * min)
        assertTrue(press())
        val firstRun = live.intakes.filter { it.segmentPosition == 4 }.minBy { it.plannedOffsetSec }
        // Processus tué, puis relancé 2 min plus tard, dans la course.
        advance(2 * min)
        controller = newController()
        runBlocking { controller.reschedule() }
        assertEquals(firstRun.id, notificationTakenIntakeId())
        val bikeNow = live.intakes.single { it.id == bike.id }
        assertEquals(IntakeStatus.FIRED, bikeNow.status)
        assertEquals(bike.plannedOffsetSec, bikeNow.plannedOffsetSec)
        // Pause pendant la course : « Pris » / « Sauté » restent sur la prise de la course.
        runBlocking { controller.pause() }
        advance(5 * min)
        assertEquals(firstRun.id, notificationTakenIntakeId())
    }
}
