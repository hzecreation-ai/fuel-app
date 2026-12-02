package app.fuel.feature.home

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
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
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Ticket 040 (règle du porteur du 30/11/2026 : « lecture » seulement si plan **et** horaires enregistrés), sur une
 * vraie base Room en mémoire, le vrai `HomeViewModel` et le vrai `LiveSessionController` : affichage de « lecture »
 * selon le plan et les horaires (enregistrés par l'écran Horaires, effacés par une modification du plan, plan de
 * boissons seules), démarrage sans génération d'horaires, double appui, autre séance en cours, séance du jour à
 * l'heure dépassée, retour à l'accueil, BUG-052 (horaires non réécrits une fois la séance démarrée). Reprend et
 * adapte les cas QA du 30/11.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlannedSessionStartQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private val context: Application = RuntimeEnvironment.getApplication()
    private val zone: ZoneId = ZoneId.systemDefault()

    /** 30/11/2026 à 18:00 (heure locale de la machine). */
    private val now = LocalDate.of(2026, 11, 30).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
    private val today = LocalDate.of(2026, 11, 30)

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var controller: LiveSessionController
    private lateinit var home: HomeViewModel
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
        controller = LiveSessionController(
            context,
            sessions,
            profiles,
            clock = { now },
            elapsedClock = { 5_000_000L },
            device = MemoryDevice(),
            effects = NoEffects()
        )
        runBlocking {
            val library = ProductRepository(db.productDao()).products.first()
            gel = library.first { it.builtInKey == "generic_gel_25g" }
            drink = library.first { it.builtInKey == "generic_drink_500ml_60gpl" }
        }
        val clock = Clock.fixed(Instant.ofEpochMilli(now), zone)
        home = viewModels.track(HomeViewModel(sessions, PlanTemplateRepository(db.planTemplateDao()), clock))
        viewModels.launchInBackground { home.planned.collect {} }
        viewModels.launchInBackground { home.active.collect {} }
    }

    @After
    fun tearDown() {
        // Règle BUG-036 : ViewModels et abonnés arrêtés avant la fermeture de la base.
        viewModels.stopAll()
        db.close()
    }

    /** Séance prévue aujourd'hui à [hour] h (heure locale), 2 h de vélo, avec [items] et sans horaires. */
    private fun planned(
        items: List<PlannedItem> = listOf(PlannedItem(gel, 4.0), PlannedItem(drink, 2.0)),
        hour: Int = 19
    ) = runBlocking {
        val startAt = today.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        sessions.create(LiveFixtures.plannedEntity().copy(plannedStartAt = startAt), items = items)
    }

    private fun intakes(id: Long): List<ScheduledIntakeEntity> = runBlocking {
        sessions.getDetails(id)!!.orderedIntakes()
    }

    private fun session(id: Long) = runBlocking { sessions.get(id)!! }

    private fun start(id: Long) = runBlocking { controller.start(id) }

    private fun scheduleScreen(id: Long): ScheduleViewModel {
        val vm = viewModels.track(ScheduleViewModel(id, sessions, profiles, SavedStateHandle()))
        await { vm.state.value.takeIf { !it.loading } }
        return vm
    }

    private fun saveAndWait(vm: ScheduleViewModel): ScheduleMessage? {
        vm.save()
        return await { vm.state.value.takeIf { !it.saving && it.message != null } }.message
    }

    /** Horaires enregistrés par l'écran « Horaires des prises » tel qu'il s'ouvre, puis « Enregistrer ». */
    private fun saveFromScheduleScreen(id: Long) = assertEquals(ScheduleMessage.SAVED, saveAndWait(scheduleScreen(id)))

    /** Carte de la séance [id] vue par l'accueil, une fois [condition] remplie. */
    private fun card(id: Long, condition: (PlannedSession) -> Boolean = { true }): PlannedSession =
        await { home.planned.value.firstOrNull { it.session.id == id && condition(it) } }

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
    fun `plan without intake times - no play, once saved from the schedule screen - play`() {
        val id = planned()
        val before = card(id) { it.hasPlan }
        assertFalse(before.hasSchedule)
        assertFalse(PlannedSessionStart.canStart(before, today, zone))

        saveFromScheduleScreen(id)

        val after = card(id) { it.hasSchedule }
        assertFalse(after.scheduleOutdated)
        assertTrue(PlannedSessionStart.canStart(after, today, zone))
    }

    @Test
    fun `starting never generates intake times - the saved ones are used as they are`() {
        val id = planned()
        saveFromScheduleScreen(id)
        val saved = intakes(id)

        assertEquals(StartResult.Started, start(id))

        assertEquals(saved.map { it.id }, intakes(id).map { it.id })
        assertEquals(SessionStatus.RUNNING, session(id).status)
    }

    @Test
    fun `plan changed after saved intake times - intake times to recompute, no play`() {
        val id = planned()
        saveFromScheduleScreen(id)
        card(id) { it.hasSchedule }
        // Plan modifié dans l'écran Ravito (`FuelingViewModel.save`) : prises effacées (ticket 023).
        runBlocking { sessions.replacePlan(id, listOf(PlannedItem(gel, 6.0)), emptyList()) }

        val outdated = card(id) { it.scheduleOutdated }
        assertFalse(outdated.hasSchedule)
        assertFalse(PlannedSessionStart.canStart(outdated, today, zone))
    }

    @Test
    fun `drinks only plan - saved hydration rhythm counts as intake times, play shown`() {
        val id = planned(listOf(PlannedItem(drink, 2.0)))
        assertFalse(PlannedSessionStart.canStart(card(id) { it.hasPlan }, today, zone))

        saveFromScheduleScreen(id)

        val ready = card(id) { it.hasSchedule }
        assertTrue(intakes(id).isEmpty())
        // Aucune prise, mais pas « à recalculer » : le rythme enregistré vaut horaires enregistrés.
        assertFalse(ready.scheduleOutdated)
        assertTrue(PlannedSessionStart.canStart(ready, today, zone))
        assertEquals(StartResult.Started, start(id))
    }

    @Test
    fun `session of today whose start time has passed keeps play and starts (late start)`() {
        // Départ 09:00, il est 18:00 : séance finie depuis 7 h, mais toujours du jour (décision du porteur).
        val id = planned(hour = 9)
        saveFromScheduleScreen(id)

        assertTrue(PlannedSessionStart.canStart(card(id) { it.hasSchedule }, today, zone))
        assertEquals(StartResult.Started, start(id))
        assertEquals(now, session(id).startedAt)
    }

    @Test
    fun `double tap - one start, intakes untouched, session reopened`() {
        val id = planned()
        saveFromScheduleScreen(id)

        assertEquals(StartResult.Started, start(id))
        val afterFirst = intakes(id).map { it.id }
        assertEquals(StartResult.Started, start(id))

        assertEquals(afterFirst, intakes(id).map { it.id })
        assertEquals(id, runBlocking { sessions.activeSession() }!!.id)
    }

    @Test
    fun `another running session - no second start (CA4)`() {
        val running = planned()
        val other = planned(hour = 20)
        saveFromScheduleScreen(running)
        saveFromScheduleScreen(other)
        assertEquals(StartResult.Started, start(running))

        assertEquals(StartResult.OtherActive(running), start(other))
        assertEquals(SessionStatus.PLANNED, session(other).status)
    }

    @Test
    fun `intake times saved after the session started are refused, intakes kept (BUG-052)`() {
        val id = planned()
        saveFromScheduleScreen(id)
        // Écran Horaires ouvert, échéancier recalculé, puis séance démarrée (▶ de l'accueil) avant d'enregistrer.
        val vm = scheduleScreen(id)
        vm.setIntervalText("30")
        vm.generate()
        assertEquals(StartResult.Started, start(id))
        val scheduled = intakes(id).map { it.id }

        assertEquals(ScheduleMessage.WRITE_FAILED, saveAndWait(vm))

        // Les rappels programmés portent les identifiants des prises (`i<id>`) : ils restent valides.
        assertEquals(scheduled, intakes(id).map { it.id })
        assertEquals(SessionStatus.RUNNING, session(id).status)
    }

    @Test
    fun `back on home after the start - play gone, live card on top`() {
        val id = planned()
        saveFromScheduleScreen(id)
        assertTrue(PlannedSessionStart.canStart(card(id) { it.hasSchedule }, today, zone))

        assertEquals(StartResult.Started, start(id))

        await { home.active.value?.takeIf { it.id == id } }
        await { home.planned.value.takeIf { list -> list.none { it.session.id == id } } }
        val running = PlannedSession(session(id), hasPlan = true, hasSchedule = true)
        assertFalse(PlannedSessionStart.canStart(running, today, zone))
    }
}
