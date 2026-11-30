package app.fuel.feature.home

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.feature.fueling.DefaultScheduleWriter
import app.fuel.feature.fueling.ScheduleMessage
import app.fuel.feature.fueling.ScheduleViewModel
import app.fuel.reminders.LiveEffects
import app.fuel.reminders.LiveReminder
import app.fuel.reminders.LiveSessionController
import app.fuel.reminders.LiveSessionDevice
import app.fuel.reminders.LiveSnapshot
import app.fuel.reminders.StartResult
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * Ticket 040 : démarrage depuis la carte de l'accueil, sur une vraie base Room en mémoire et le vrai
 * `LiveSessionController` (alarmes Robolectric, notifications et service remplacés). CA2 (même démarrage que les
 * horaires), CA3 (horaires par défaut générés, identiques à ceux de l'écran Horaires, ou horaires enregistrés gardés),
 * CA4 (autre séance en cours).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlannedSessionStarterTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private val context: Application = RuntimeEnvironment.getApplication()
    private val now = 1_700_000_000_000L

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var starter: PlannedSessionStarter
    private val profiles = inMemoryProfileRepository()
    private lateinit var gel: ProductEntity
    private lateinit var drink: ProductEntity

    private class NoEffects : LiveEffects {
        override fun showReminder(sessionId: Long, reminder: LiveReminder) = Unit

        override fun cancelReminder(key: String) = Unit

        override fun cancelReminders() = Unit

        override fun syncService(snapshot: LiveSnapshot?) = Unit
    }

    private class MemoryDevice : LiveSessionDevice(RuntimeEnvironment.getApplication()) {
        override fun owns(sessionId: Long) = true

        override fun mark(sessionId: Long) = Unit

        override fun clear() = Unit
    }

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        db = FuelDatabase.createInMemory(context)
        sessions = SessionRepository(db.sessionDao()) { now }
        val controller = LiveSessionController(
            context,
            sessions,
            profiles,
            clock = { now },
            elapsedClock = { 5_000_000L },
            device = MemoryDevice(),
            effects = NoEffects()
        )
        starter = PlannedSessionStarter(sessions, DefaultScheduleWriter(sessions, profiles), controller::start)
        runBlocking {
            val library = ProductRepository(db.productDao()).products.first()
            gel = library.first { it.builtInKey == "generic_gel_25g" }
            drink = library.first { it.builtInKey == "generic_drink_500ml_60gpl" }
        }
    }

    @After
    fun tearDown() {
        // Règle BUG-036 : ViewModels arrêtés avant la fermeture de la base.
        viewModels.stopAll()
        db.close()
    }

    /** Vélo 2 h, plan de 4 gels et 2 bidons, sans horaires enregistrés. */
    private fun plannedWithPlan(): Long = runBlocking {
        sessions.create(LiveFixtures.plannedEntity(), items = listOf(PlannedItem(gel, 4.0), PlannedItem(drink, 2.0)))
    }

    private fun intakes(id: Long): List<ScheduledIntakeEntity> = runBlocking {
        sessions.getDetails(id)!!.orderedIntakes()
    }

    private fun session(id: Long) = runBlocking { sessions.get(id)!! }

    private fun start(id: Long) = runBlocking { starter.start(id) }

    /** Ce qui compte d'une prise, sans les identifiants. */
    private fun ScheduledIntakeEntity.content() =
        listOf(plannedOffsetSec, kind, label, carbsG, waterMl, sodiumMg, status)

    /** Horaires enregistrés par l'écran « Horaires des prises » tel qu'il s'ouvre (par défaut), puis « Enregistrer ». */
    private fun saveFromScheduleScreen(id: Long) {
        val vm = viewModels.track(ScheduleViewModel(id, sessions, profiles, SavedStateHandle()))
        await { vm.state.value.takeIf { !it.loading } }
        vm.save()
        await { vm.state.value.takeIf { !it.saving && it.message != null } }
        assertEquals(ScheduleMessage.SAVED, vm.state.value.message)
    }

    private fun <T : Any> await(block: () -> T?): T = runBlocking {
        withTimeout(5_000) {
            var value = block()
            while (value == null) {
                delay(10)
                value = block()
            }
            value
        }
    }

    @Test
    fun `without saved intake times, the default schedule is saved then the session starts (CA2, CA3)`() {
        val fromHome = plannedWithPlan()
        val fromSchedule = plannedWithPlan()
        assertTrue(intakes(fromHome).isEmpty())

        assertEquals(StartResult.Started, start(fromHome))

        // Même échéancier que l'écran Horaires ouvert puis enregistré sans modification.
        saveFromScheduleScreen(fromSchedule)
        val expected = intakes(fromSchedule)
        assertEquals(listOf(20, 40, 80, 100).map { it * 60 }, expected.map { it.plannedOffsetSec })
        assertEquals(expected.map { it.content() }, intakes(fromHome).map { it.content() })
        assertEquals(session(fromSchedule).intakeIntervalMin, session(fromHome).intakeIntervalMin)
        assertEquals(session(fromSchedule).hydrationRhythmMin, session(fromHome).hydrationRhythmMin)
        // Démarrée par le contrôleur de la séance en cours (ticket 015).
        assertEquals(SessionStatus.RUNNING, session(fromHome).status)
        assertEquals(now, session(fromHome).startedAt)
    }

    @Test
    fun `saved intake times are kept as they are (CA3)`() {
        val id = runBlocking {
            sessions.create(
                LiveFixtures.plannedEntity(),
                items = listOf(PlannedItem(gel, 4.0)),
                intakes = LiveFixtures.plannedIntakes(3, everyMin = 30)
            )
        }
        val before = intakes(id)

        assertEquals(StartResult.Started, start(id))

        assertEquals(before.map { it.id }, intakes(id).map { it.id })
        assertEquals(listOf(30, 60, 90).map { it * 60 }, intakes(id).map { it.plannedOffsetSec })
        assertEquals(SessionStatus.RUNNING, session(id).status)
    }

    @Test
    fun `another running session prevents a second start, nothing is written (CA4)`() {
        val running = plannedWithPlan()
        assertEquals(StartResult.Started, start(running))
        val other = plannedWithPlan()

        assertEquals(StartResult.OtherActive(running), start(other))

        assertEquals(SessionStatus.PLANNED, session(other).status)
        assertTrue(intakes(other).isEmpty())
        // Second appui sur la séance déjà démarrée : simplement rouverte.
        assertEquals(StartResult.Started, start(running))
    }

    @Test
    fun `a session without a plan is not started`() {
        val id = runBlocking { sessions.create(LiveFixtures.plannedEntity()) }

        assertEquals(StartResult.NotStartable, start(id))

        assertEquals(SessionStatus.PLANNED, session(id).status)
    }
}
