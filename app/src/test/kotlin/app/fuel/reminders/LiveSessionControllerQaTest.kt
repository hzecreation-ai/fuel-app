package app.fuel.reminders

import android.app.AlarmManager
import android.app.Application
import android.content.Intent
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.SessionRepository
import app.fuel.testing.LiveFixtures
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
 * QA du ticket 015 (cas Q-LSnn de `docs/tests.md` § 19) : séance en cours sur une vraie base Room en mémoire et le
 * vrai `AlarmManager` de Robolectric. Les alarmes déclenchées sont retirées à la main (comme le ferait le système).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveSessionControllerQaTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private var now = 1_700_000_000_000L
    private var elapsed = 5_000_000L
    private val min = 60_000L

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var controller: LiveSessionController
    private val profiles = inMemoryProfileRepository()
    private val effects = Recorder()
    private val device = Device()

    private class Recorder : LiveEffects {
        val shown = mutableListOf<LiveReminder>()
        var service: LiveSnapshot? = null

        override fun showReminder(sessionId: Long, reminder: LiveReminder) {
            shown += reminder
        }

        override fun cancelReminder(key: String) = Unit

        override fun cancelReminders() = Unit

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

    private val alarmKeys: List<String>
        get() = alarms.map { shadowOf(it.operation).savedIntent.getStringExtra(AlarmReceiver.EXTRA_KEY)!! }

    /** Simule la livraison de l'alarme [key] par le système : retirée de la file, puis reçue. */
    private fun deliver(id: Long, key: String) {
        alarms.firstOrNull { shadowOf(it.operation).savedIntent.getStringExtra(AlarmReceiver.EXTRA_KEY) == key }
            ?.let { alarmManager.cancel(it.operation!!) }
        runBlocking { controller.onAlarm(id, key) }
    }

    /** Redémarrage : alarmes perdues, `elapsedRealtime` repart de zéro, nouveau processus. */
    private fun reboot() {
        alarms.toList().forEach { alarmManager.cancel(it.operation!!) }
        elapsed = 1_000L
        controller = newController()
        runBlocking { controller.reschedule() }
    }

    private fun create(offsetsMin: List<Int>, label: String = "Gel", items: List<PlannedItem> = emptyList()) =
        runBlocking {
            sessions.create(
                LiveFixtures.plannedEntity(),
                items = items,
                intakes = offsetsMin.map {
                    PlannedIntake(null, LiveFixtures.intake(0, it, label = label, sessionId = 0))
                }
            )
        }

    private fun planned(count: Int, everyMin: Int) = create((1..count).map { it * everyMin })

    private fun intakes(id: Long) = runBlocking { sessions.getDetails(id)!!.orderedIntakes() }

    private fun session(id: Long) = runBlocking { sessions.get(id)!! }

    private val bottle = ProductSnapshot("Bidon", ProductType.DRINK, carbsG = 30.0, volumeMl = 500.0)

    // Q-LS01
    @Test
    fun `start schedules each irregular intake at its own time (RAP-1 CA1)`() {
        val id = create(listOf(7, 25, 26, 58, 119))
        val e0 = elapsed
        assertEquals(StartResult.Started, runBlocking { controller.start(id) })
        assertEquals(listOf(7, 25, 26, 58, 119).map { e0 + it * min }, alarms.map { it.triggerAtMs }.sorted())
        assertTrue(alarms.all { it.getType() == AlarmManager.ELAPSED_REALTIME_WAKEUP && it.isAllowWhileIdle })
        // Chaque déclenchement notifie la prise (libellé + quantité).
        advance(7 * min)
        deliver(id, "i${intakes(id).first().id}")
        val shown = effects.shown.single()
        assertEquals("Gel", shown.title)
        assertEquals("25\u00A0g glucides · prise 1/5", shown.text)
    }

    // Q-LS02
    @Test
    fun `600 intakes over 48 h never exceed 50 pending alarms and the window follows each alarm (ticket 007)`() {
        val id = planned(600, everyMin = 5)
        val e0 = elapsed
        runBlocking { controller.start(id) }
        assertEquals(50, alarms.size)
        assertEquals((1..50).map { e0 + it * 5 * min }, alarms.map { it.triggerAtMs }.sorted())
        val rows = intakes(id)
        for (n in 1..120) {
            advance(5 * min)
            deliver(id, "i${rows[n - 1].id}")
            assertTrue("après $n alarmes : ${alarms.size}", alarms.size <= 50)
        }
        assertEquals(50, alarms.size)
        assertEquals((121..170).map { e0 + it * 5 * min }, alarms.map { it.triggerAtMs }.sorted())
        assertEquals(120, intakes(id).count { it.status == IntakeStatus.FIRED })
        // Redémarrage au milieu : 50 alarmes, pas plus.
        reboot()
        assertEquals(50, alarms.size)
        assertEquals((121..170).map { 1_000L + (it - 120) * 5 * min }, alarms.map { it.triggerAtMs }.sorted())
        // Dernière prise (49:60 = 50 h) : programmée une fois la fenêtre arrivée au bout.
        assertEquals(600, intakes(id).size)
    }

    // Q-LS03
    @Test
    fun `pause of 10 min then resume shifts every remaining reminder by exactly 10 min (RAP-1 CA3)`() {
        val id = create(listOf(20, 40, 60, 80), items = listOf(PlannedItem(null, bottle, 2.0)))
        val e0 = elapsed
        runBlocking { controller.start(id) }
        val before = alarms.map { it.triggerAtMs }.sorted()
        val keysBefore = alarmKeys.sorted()
        advance(15 * min)
        runBlocking { controller.pause() }
        assertTrue(alarms.isEmpty())
        // Une alarme reçue pendant la pause (déjà en vol) est ignorée.
        advance(5 * min)
        runBlocking { controller.onAlarm(id, "i${intakes(id).first().id}") }
        assertTrue(effects.shown.isEmpty())
        assertEquals(IntakeStatus.PENDING, intakes(id).first().status)
        advance(5 * min)
        runBlocking { controller.resume() }
        assertEquals(keysBefore, alarmKeys.sorted())
        assertEquals(before.map { it + 10 * min }, alarms.map { it.triggerAtMs }.sorted())
        // Seconde pause de 3 min : décalage cumulé de 13 min.
        runBlocking { controller.pause() }
        advance(3 * min)
        runBlocking { controller.resume() }
        assertEquals(13 * min, session(id).pausedTotalMs)
        assertEquals(e0 + 33 * min, alarms.map { it.triggerAtMs }.minOrNull())
        // Pause / reprise répétées : sans effet de plus.
        runBlocking { controller.resume() }
        assertEquals(13 * min, session(id).pausedTotalMs)
    }

    // Q-LS04
    @Test
    fun `stop leaves no alarm, PENDING and FIRED become MISSED, TAKEN and SKIPPED are kept, session DONE`() {
        val id = create(listOf(10, 20, 30, 40, 50), items = listOf(PlannedItem(null, bottle, 2.0)))
        runBlocking { controller.start(id) }
        val rows = intakes(id)
        advance(10 * min)
        deliver(id, "i${rows[0].id}")
        runBlocking { controller.decide(id, rows[0].id, IntakeStatus.TAKEN) }
        advance(10 * min)
        deliver(id, "i${rows[1].id}")
        runBlocking { controller.decide(id, rows[1].id, IntakeStatus.SKIPPED) }
        advance(10 * min)
        deliver(id, "i${rows[2].id}")
        assertEquals(id, runBlocking { controller.stop() })
        assertTrue("alarmes restantes : $alarmKeys", alarms.isEmpty())
        assertEquals(SessionStatus.DONE, session(id).status)
        assertEquals(
            listOf(
                IntakeStatus.TAKEN,
                IntakeStatus.SKIPPED,
                IntakeStatus.MISSED,
                IntakeStatus.MISSED,
                IntakeStatus.MISSED
            ),
            intakes(id).map { it.status }
        )
        assertNull(effects.service)
        // Alarme ou action tardive d'une séance terminée : sans effet.
        val shownCount = effects.shown.size
        runBlocking { controller.onAlarm(id, "i${rows[3].id}") }
        assertNull(runBlocking { controller.decide(id, rows[3].id, IntakeStatus.TAKEN) })
        assertEquals(shownCount, effects.shown.size)
        assertEquals(IntakeStatus.MISSED, intakes(id)[3].status)
        assertTrue(alarms.isEmpty())
    }

    // Q-LS05
    @Test
    fun `taken then skipped then taken repeated from the notification ends on one coherent status`() {
        val id = planned(3, everyMin = 20)
        runBlocking { controller.start(id) }
        val first = intakes(id).first()
        advance(20 * min)
        deliver(id, "i${first.id}")
        val actions = listOf(
            IntakeStatus.TAKEN,
            IntakeStatus.SKIPPED,
            IntakeStatus.TAKEN,
            IntakeStatus.TAKEN,
            IntakeStatus.SKIPPED,
            IntakeStatus.TAKEN
        )
        for (status in actions) {
            advance(1_000)
            runBlocking { controller.decide(id, first.id, status) }
        }
        val rows = intakes(id)
        assertEquals(3, rows.size)
        assertEquals(IntakeStatus.TAKEN, rows.first().status)
        assertEquals(now, rows.first().actedAt)
        assertEquals(25.0, controller.live.value!!.realizedCarbsG, 1e-9)
        // Les autres prises ne sont pas touchées, leurs alarmes sont toujours là.
        assertEquals(listOf(IntakeStatus.PENDING, IntakeStatus.PENDING), rows.drop(1).map { it.status })
        assertEquals(2, alarms.size)
    }

    // Q-LS05 bis
    @Test
    fun `concurrent taken and skipped from watch and phone leave a single consistent row`() {
        val id = planned(2, everyMin = 20)
        runBlocking { controller.start(id) }
        val first = intakes(id).first()
        advance(20 * min)
        deliver(id, "i${first.id}")
        runBlocking(Dispatchers.Default) {
            (0 until 40).map { i ->
                async {
                    controller.decide(id, first.id, if (i % 2 == 0) IntakeStatus.TAKEN else IntakeStatus.SKIPPED)
                }
            }.awaitAll()
        }
        val rows = intakes(id)
        assertEquals(2, rows.size)
        val final = rows.first().status
        assertTrue(final == IntakeStatus.TAKEN || final == IntakeStatus.SKIPPED)
        // L'état publié (service, écran) est celui de la base.
        assertEquals(final, controller.live.value!!.statuses[first.id])
    }

    // Q-LS06
    @Test
    fun `undo restores FIRED after a notified intake and PENDING with its alarm after an early one`() {
        val id = planned(3, everyMin = 20)
        runBlocking { controller.start(id) }
        val (first, second) = intakes(id)
        advance(20 * min)
        deliver(id, "i${first.id}")
        val previous = runBlocking { controller.decide(id, first.id, IntakeStatus.TAKEN) }
        assertEquals(IntakeStatus.FIRED, previous)
        runBlocking { controller.undo(id, first.id, previous!!) }
        assertEquals(IntakeStatus.FIRED, intakes(id).first().status)
        assertNull(intakes(id).first().actedAt)
        // « Annuler » ne remet jamais une prise dans un statut final.
        runBlocking { controller.undo(id, first.id, IntakeStatus.TAKEN) }
        assertEquals(IntakeStatus.FIRED, intakes(id).first().status)
        // Prise suivante sautée en avance puis annulée : alarme reprogrammée à la même heure.
        val before = alarms.map { it.triggerAtMs }.sorted()
        runBlocking { controller.decide(id, second.id, IntakeStatus.SKIPPED) }
        runBlocking { controller.undo(id, second.id, IntakeStatus.PENDING) }
        assertEquals(before, alarms.map { it.triggerAtMs }.sorted())
    }

    // Q-LS06 bis
    @Test
    fun `undo of an early decision whose time has passed meanwhile still notifies the intake`() {
        val id = planned(3, everyMin = 20)
        runBlocking { controller.start(id) }
        val second = intakes(id)[1]
        // Prise de 0:20 « sautée » en avance à 0:19:58, « Annuler » à 0:20:02 (dans les 5 s).
        advance(20 * min - 2_000)
        assertEquals(
            IntakeStatus.PENDING,
            runBlocking {
                controller.decide(id, intakes(id)[0].id, IntakeStatus.SKIPPED)
            }
        )
        advance(4_000)
        runBlocking { controller.undo(id, intakes(id)[0].id, IntakeStatus.PENDING) }
        val key = "i${intakes(id)[0].id}"
        // Attendu : la prise redevenue PENDING, échue depuis 2 s, est notifiée tout de suite ou reprogrammée.
        assertTrue(
            "prise annulée ni notifiée ni programmée : alarmes ${alarmKeys.sorted()}",
            effects.shown.any { it.key == key } || key in alarmKeys
        )
        // Et elle ne reste pas PENDING indéfiniment : à la prise suivante, elle est au moins déclarée manquée.
        advance(20 * min)
        deliver(id, "i${second.id}")
        assertTrue(intakes(id)[0].status != IntakeStatus.PENDING)
    }

    // Q-LS07
    @Test
    fun `reboot during a pause schedules nothing, resume then schedules shifted alarms`() {
        val id = planned(3, everyMin = 20)
        runBlocking { controller.start(id) }
        advance(10 * min)
        runBlocking { controller.pause() }
        advance(5 * min)
        reboot()
        assertTrue(alarms.isEmpty())
        assertEquals(SessionStatus.PAUSED, session(id).status)
        advance(5 * min)
        runBlocking { controller.resume() }
        // Reprise 5 min après le redémarrage, à 0:10 de séance : prises à 0:20, 0:40, 1:00 dans 10, 30, 50 min.
        assertEquals(listOf(15, 35, 55).map { 1_000L + it * min }, alarms.map { it.triggerAtMs }.sorted())
    }

    // Q-LS07 bis
    @Test
    fun `boot, package update and exact alarm permission change reach BootReceiver`() {
        val pm = context.packageManager
        for (action in listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        )) {
            val receivers = pm.queryBroadcastReceivers(Intent(action).setPackage(context.packageName), 0)
            assertTrue(action, receivers.any { it.activityInfo.name == BootReceiver::class.java.name })
        }
    }

    // Q-LS08
    @Test
    fun `paused session restored without the device marker is abandoned, its intakes missed`() {
        val id = planned(3, everyMin = 20)
        runBlocking { controller.start(id) }
        advance(20 * min)
        deliver(id, "i${intakes(id).first().id}")
        runBlocking { controller.pause() }
        device.clear()
        reboot()
        assertEquals(SessionStatus.ABANDONED, session(id).status)
        assertTrue(intakes(id).all { it.status == IntakeStatus.MISSED })
        assertTrue(alarms.isEmpty())
        assertNull(controller.live.value)
        // Une nouvelle séance peut ensuite démarrer.
        assertEquals(StartResult.Started, runBlocking { controller.start(planned(1, 20)) })
    }

    // Q-LS09
    @Test
    fun `degraded mode tolerates 15 min of lateness, beyond the intake is missed`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val id = planned(3, everyMin = 20)
        runBlocking { controller.start(id) }
        assertEquals(ReminderScheduler.Mechanism.WINDOW, controller.lastMechanism)
        val (first, second) = intakes(id)
        advance(20 * min + 15 * min)
        deliver(id, "i${first.id}")
        assertEquals(IntakeStatus.FIRED, intakes(id).first().status)
        advance(5 * min + 15 * min + 1_000)
        deliver(id, "i${second.id}")
        assertEquals(IntakeStatus.MISSED, intakes(id)[1].status)
        assertEquals(1, effects.shown.size)
    }

    // Q-LS10
    @Test
    fun `notification titles and texts stay within 40 characters with long names, emoji and 600 intakes`() {
        val long = "Gel énergétique saveur fruits rouges et caféine extra 🍓🍓"
        val id = runBlocking {
            sessions.create(
                LiveFixtures.plannedEntity(),
                items = listOf(PlannedItem(null, bottle, 2.0)),
                intakes = (1..600).map {
                    PlannedIntake(
                        null,
                        LiveFixtures.intake(0, it * 5, label = long, carbs = 1234.0, sessionId = 0)
                    )
                }
            )
        }
        runBlocking { profiles.update { it.copy(sipRemindersEnabled = true) } }
        runBlocking { controller.start(id) }
        val reminders = controller.live.value!!.reminders
        assertTrue(reminders.size >= 600)
        for (r in reminders) {
            assertTrue("titre ${r.title.length} : ${r.title}", r.title.length <= 40)
            assertTrue("texte ${r.text.length} : ${r.text}", r.text.length <= 40)
            assertTrue(r.title.isNotBlank())
            assertTrue("demi-émoji : ${r.title}", r.title.none { it.isSurrogate() } || r.title.pairsOk())
        }
        // BUG-101 : milliers séparés par U+00A0, comme partout ailleurs.
        assertEquals("1 234\u00A0g glucides · prise 600/600", reminders.last { it.intakeId != null }.text)
    }

    private fun String.pairsOk(): Boolean {
        var i = 0
        while (i < length) {
            val c = this[i]
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= length || !Character.isLowSurrogate(this[i + 1])) return false
                i += 2
            } else {
                if (Character.isLowSurrogate(c)) return false
                i++
            }
        }
        return true
    }

    // Q-LS11
    @Test
    fun `5 min rule - exactly 5 min late is notified, one second more is missed, at alarm and at reschedule`() {
        val id = planned(4, everyMin = 20)
        runBlocking { controller.start(id) }
        val rows = intakes(id)
        advance(20 * min + 5 * min)
        deliver(id, "i${rows[0].id}")
        assertEquals(IntakeStatus.FIRED, intakes(id)[0].status)
        advance(20 * min + 1_000)
        deliver(id, "i${rows[1].id}")
        assertEquals(IntakeStatus.MISSED, intakes(id)[1].status)
        // Reprogrammation (ouverture de l'appli) à 1:05 pile puis 1:25 + 1 s.
        advance(20 * min - 1_000)
        alarms.toList().forEach { alarmManager.cancel(it.operation!!) }
        runBlocking { controller.reschedule() }
        assertEquals(IntakeStatus.FIRED, intakes(id)[2].status)
        advance(20 * min + 1_000)
        alarms.toList().forEach { alarmManager.cancel(it.operation!!) }
        runBlocking { controller.reschedule() }
        assertEquals(IntakeStatus.MISSED, intakes(id)[3].status)
        assertEquals(2, effects.shown.size)
    }

    // Q-LS12
    @Test
    fun `changing interval, hydration rhythm and sips in the profile during the session moves no reminder`() {
        runBlocking {
            profiles.update { it.copy(reminderIntervalMin = 20, hydrationRhythmMin = 15, sipRemindersEnabled = false) }
        }
        val id = create(listOf(20, 40, 60, 80, 100), items = listOf(PlannedItem(null, bottle, 2.0)))
        runBlocking { controller.start(id) }
        val plan = controller.live.value!!.reminders
        val times = alarms.map { it.triggerAtMs }.sorted()
        runBlocking {
            profiles.update { it.copy(reminderIntervalMin = 10, hydrationRhythmMin = 10, sipRemindersEnabled = true) }
        }
        // Après une alarme (fenêtre glissante), une pause / reprise et une reprogrammation complète.
        advance(20 * min)
        deliver(id, "i${intakes(id).first().id}")
        assertEquals(plan, controller.live.value!!.reminders)
        runBlocking { controller.pause() }
        runBlocking { controller.resume() }
        controller = newController()
        runBlocking { controller.reschedule() }
        assertEquals(plan, controller.live.value!!.reminders)
        assertEquals(times.drop(1), alarms.map { it.triggerAtMs }.sorted())
        val frozen = session(id)
        assertEquals(20, frozen.intakeIntervalMin)
        assertEquals(15, frozen.hydrationRhythmMin)
        assertEquals(false, frozen.sipRemindersEnabled)
    }
}
