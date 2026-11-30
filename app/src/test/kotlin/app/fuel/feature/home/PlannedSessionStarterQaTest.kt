package app.fuel.feature.home

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.SavedStateHandle
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.ProfileRepository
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
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
 * QA du ticket 040 (revue + QA du 30/11/2026) : démarrage depuis la carte de l'accueil sur une vraie base Room en
 * mémoire et le vrai `LiveSessionController`. Cas ajoutés : double appui (successif et concurrent, BUG-052), plan
 * modifié après des horaires enregistrés, plan fait seulement de boissons, séance du jour à l'heure dépassée, retour à
 * l'accueil après le démarrage (▶ disparu, carte « en cours » en tête).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlannedSessionStarterQaTest {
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
    private val profiles = inMemoryProfileRepository()
    private lateinit var gel: ProductEntity
    private lateinit var drink: ProductEntity

    /** Profil lu par le rédacteur des horaires ; le prochain appel peut être retenu (course du double appui). */
    private val writerStore = GatedPreferences()
    private lateinit var starter: PlannedSessionStarter

    private class GatedPreferences : DataStore<Preferences> {
        @Volatile var hold: CompletableDeferred<Unit>? = null
        val entered = CompletableDeferred<Unit>()

        override val data: Flow<Preferences> = flow {
            hold?.let { gate ->
                hold = null
                entered.complete(Unit)
                gate.await()
            }
            emit(emptyPreferences())
        }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(emptyPreferences())
    }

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
        starter = PlannedSessionStarter(
            sessions,
            DefaultScheduleWriter(sessions, ProfileRepository(writerStore)),
            controller::start
        )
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

    /** Séance prévue aujourd'hui à [hour] h (heure locale), 2 h de vélo, avec [items] et sans horaires. */
    private fun planned(
        items: List<PlannedItem> = listOf(PlannedItem(gel, 4.0), PlannedItem(drink, 2.0)),
        hour: Int = 9
    ) = runBlocking {
        val startAt = today.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        sessions.create(LiveFixtures.plannedEntity().copy(plannedStartAt = startAt), items = items)
    }

    private fun intakes(id: Long): List<ScheduledIntakeEntity> = runBlocking {
        sessions.getDetails(id)!!.orderedIntakes()
    }

    private fun session(id: Long) = runBlocking { sessions.get(id)!! }

    private fun start(id: Long) = runBlocking { starter.start(id) }

    private fun ScheduledIntakeEntity.content() =
        listOf(plannedOffsetSec, kind, label, carbsG, waterMl, sodiumMg, status)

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
    fun `double tap one after the other - one start, saved intakes untouched, session reopened`() {
        val id = planned()

        assertEquals(StartResult.Started, start(id))
        val afterFirst = intakes(id)
        assertEquals(StartResult.Started, start(id))

        assertEquals(afterFirst.map { it.id }, intakes(id).map { it.id })
        assertEquals(SessionStatus.RUNNING, session(id).status)
        assertEquals(id, runBlocking { sessions.activeSession() }!!.id)
    }

    @Test
    fun `concurrent double tap - the second tap must not rewrite the intakes of the running session`() {
        val id = planned()
        runBlocking {
            // 2e appui : lit la séance (pas d'horaires), puis est retenu à la lecture du profil.
            writerStore.hold = CompletableDeferred()
            val gate = writerStore.hold!!
            val second = async(Dispatchers.Default) { starter.start(id) }
            withTimeout(5_000) { writerStore.entered.await() }
            // 1er appui : horaires enregistrés, séance démarrée, rappels programmés sur ces prises.
            assertEquals(StartResult.Started, starter.start(id))
            val scheduled = intakes(id).map { it.id }
            assertEquals(SessionStatus.RUNNING, session(id).status)

            gate.complete(Unit)
            // Pas de message d'échec (BUG-052, cas B) : la séance en cours est simplement rouverte.
            assertEquals(StartResult.Started, withTimeout(5_000) { second.await() })

            // Les rappels programmés portent les identifiants des prises (`i<id>`) : ils doivent rester valides.
            assertEquals(
                "les prises de la séance en cours ont été réécrites par le 2e appui",
                scheduled,
                intakes(id).map { it.id }
            )
        }
    }

    @Test
    fun `plan changed after saved intake times - default times recomputed for the new plan`() {
        val fromHome = planned()
        val reference = planned()
        for (id in listOf(fromHome, reference)) {
            saveFromScheduleScreen(id)
            // Plan modifié dans l'écran Ravito (`FuelingViewModel.save`) : prises effacées.
            runBlocking { sessions.replacePlan(id, listOf(PlannedItem(gel, 6.0)), emptyList()) }
            assertTrue(intakes(id).isEmpty())
        }

        assertEquals(StartResult.Started, start(fromHome))

        // Même échéancier que l'écran Horaires rouvert sur le nouveau plan puis enregistré.
        saveFromScheduleScreen(reference)
        val expected = intakes(reference)
        assertTrue(expected.isNotEmpty())
        assertEquals(expected.map { it.content() }, intakes(fromHome).map { it.content() })
        assertEquals(session(reference).intakeIntervalMin, session(fromHome).intakeIntervalMin)
        assertEquals(SessionStatus.RUNNING, session(fromHome).status)
    }

    @Test
    fun `drinks only plan without saved rhythm - hydration rhythm saved then started`() {
        val fromHome = planned(listOf(PlannedItem(drink, 2.0)))
        val reference = planned(listOf(PlannedItem(drink, 2.0)))

        assertEquals(StartResult.Started, start(fromHome))
        saveFromScheduleScreen(reference)

        assertNotNull(session(fromHome).hydrationRhythmMin)
        assertEquals(session(reference).hydrationRhythmMin, session(fromHome).hydrationRhythmMin)
        assertEquals(intakes(reference).map { it.content() }, intakes(fromHome).map { it.content() })
        assertEquals(SessionStatus.RUNNING, session(fromHome).status)
    }

    @Test
    fun `session of today whose start time has passed keeps play and starts (late start)`() {
        // Départ 09:00, il est 18:00 : séance finie depuis 7 h, mais toujours du jour.
        val id = planned(hour = 9)
        val item = PlannedSession(session(id), hasPlan = true)

        assertTrue(PlannedSessionStart.canStart(item, today, zone))
        assertEquals(StartResult.Started, start(id))
        assertEquals(now, session(id).startedAt)
    }

    @Test
    fun `back on home after the start - play gone, live card on top`() {
        val id = planned(hour = 19)
        val clock = Clock.fixed(Instant.ofEpochMilli(now), zone)
        val home = viewModels.track(HomeViewModel(sessions, PlanTemplateRepository(db.planTemplateDao()), clock))
        viewModels.launchInBackground { home.planned.collect {} }
        viewModels.launchInBackground { home.active.collect {} }
        val before = await { home.planned.value.firstOrNull { it.session.id == id } }
        assertTrue(PlannedSessionStart.canStart(before, today, zone))

        assertEquals(StartResult.Started, start(id))

        await { home.active.value?.takeIf { it.id == id } }
        await { home.planned.value.takeIf { list -> list.none { it.session.id == id } } }
        // Même si la carte restait affichée un instant (liste pas encore rafraîchie), ▶ n'y serait plus.
        assertFalse(PlannedSessionStart.canStart(PlannedSession(session(id), hasPlan = true), today, zone))
    }
}
