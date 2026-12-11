package app.fuel.feature.session

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.MultisportCalculator
import app.fuel.domain.MultisportOutcome
import app.fuel.domain.ReplanResult
import app.fuel.domain.SessionCapabilities
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionReplanner
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.toSegments
import app.fuel.domain.toSessionEntity
import app.fuel.engine.Sport
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.feature.fueling.FuelingViewModel
import app.fuel.feature.fueling.ScheduleViewModel
import app.fuel.feature.fueling.SessionTargets
import app.fuel.feature.home.HeroStep
import app.fuel.feature.home.PlannedSession
import app.fuel.feature.home.PlannedSessionStart
import app.fuel.feature.home.PlannedSessionSteps
import app.fuel.feature.home.heroStep
import app.fuel.feature.live.CompanionCardViewModel
import app.fuel.feature.live.LiveSessionViewModel
import app.fuel.reminders.LiveEffects
import app.fuel.reminders.LiveReminder
import app.fuel.reminders.LiveSessionActions
import app.fuel.reminders.LiveSessionController
import app.fuel.reminders.LiveSessionDevice
import app.fuel.reminders.LiveSnapshot
import app.fuel.reminders.StartResult
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Ticket 085-d1 (architecte § 7, risque 2) : un triathlon enregistré (`MULTISPORT`) ouvert par les écrans qui lisent une
 * séance comme simple (ravito, horaires, séance en cours, carte accompagnateur, replanification) est refusé proprement
 * (« introuvable »), jamais affiché comme un vélo. Ticket 085-d2 : le ravito s'ouvre par segment ; l'accueil propose
 * « Composer le ravito », puis « Voir les conseils ». Ticket 085-e : un triathlon lisible démarre (séance en cours à
 * segments) ; illisible, il reste refusé.
 */
@RunWith(RobolectricTestRunner::class)
class MultisportElsewhereTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private val context: Application = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Paris")
    private val now = Instant.parse("2026-11-25T08:07:00Z")
    private val clock = Clock.fixed(now, zone)
    private val start = now.plusSeconds(26 * 3600).toEpochMilli()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private var triathlonId = 0L

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(context)
        sessions = SessionRepository(db.sessionDao())
        val host = SessionForm(sport = Sport.CYCLING, startTimeText = "08:00")
        val request = TriathlonForm().withFormat(
            TriathlonPreset.STANDARD,
            hasFtp = false
        ).toRequest(host, UserProfile())!!
        val calculation = (MultisportCalculator().calculate(request) as MultisportOutcome.Success).calculation
        triathlonId = runBlocking {
            sessions.createMultisport(
                calculation.toSessionEntity(start, WeatherSource.NONE),
                calculation.toSegments(emptyMap())
            )
        }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun triathlon(): SessionEntity = runBlocking { sessions.get(triathlonId)!! }

    @Test
    fun `capabilities - a triathlon is consulted, its ravito composed (085-d2) and its schedule set (085-d3)`() {
        val session = triathlon()
        // Ticket 085-e : un triathlon lisible se démarre ; illisible, non.
        assertTrue(SessionCapabilities.canStart(session))
        assertFalse(SessionCapabilities.canStart(session.copy(inputsJson = "{oops")))
        // Ticket 085-d2 : ravito par segment ; illisible, le triathlon se lit seulement.
        assertTrue(SessionCapabilities.canComposeFueling(session))
        assertFalse(SessionCapabilities.canComposeFueling(session.copy(inputsJson = "{oops")))
        // Ticket 085-d3 : Horaires à segments, avec la même condition que le ravito.
        assertTrue(SessionCapabilities.canSchedule(session))
        assertFalse(SessionCapabilities.canSchedule(session.copy(inputsJson = "{oops")))
        assertFalse(SessionCapabilities.canSchedule(session.copy(targetCarbsTotalG = 0.0)))
        assertFalse(SessionCapabilities.canShowCompanionCard(session))
        assertFalse(SessionCapabilities.readsAsSingle(session))
        assertFalse(SessionCapabilities.canReplan(session))
    }

    @Test
    fun `SessionTargets of refuses a triathlon`() {
        assertThrows(IllegalArgumentException::class.java) { SessionTargets.of(triathlon()) }
    }

    @Test
    fun `fueling screen opens a triathlon by segment (085-d2), refuses an unreadable one`() {
        val vm = viewModels.track(
            FuelingViewModel(
                triathlonId,
                sessions,
                ProductRepository(db.productDao()),
                PlanTemplateRepository(db.planTemplateDao()),
                SavedStateHandle()
            )
        )
        awaitCondition { !vm.state.value.loading }
        assertFalse(vm.state.value.notFound)
        assertEquals(MultisportLeg.BIKE, vm.state.value.selectedLeg)

        runBlocking { sessions.update(triathlon().copy(inputsJson = "{oops")) }
        val unreadable = viewModels.track(
            FuelingViewModel(
                triathlonId,
                sessions,
                ProductRepository(db.productDao()),
                PlanTemplateRepository(db.planTemplateDao()),
                SavedStateHandle()
            )
        )
        awaitCondition { unreadable.state.value.notFound }
    }

    @Test
    fun `schedule screen opens a triathlon by segment (085-d3), refuses an unreadable one`() {
        val vm = viewModels.track(
            ScheduleViewModel(triathlonId, sessions, inMemoryProfileRepository(), SavedStateHandle())
        )
        awaitCondition { !vm.state.value.loading }
        assertFalse(vm.state.value.notFound)
        assertEquals(5, vm.state.value.triathlon!!.size)

        runBlocking { sessions.update(triathlon().copy(inputsJson = "{oops")) }
        val unreadable = viewModels.track(
            ScheduleViewModel(triathlonId, sessions, inMemoryProfileRepository(), SavedStateHandle())
        )
        awaitCondition { unreadable.state.value.notFound }
    }

    private fun liveViewModel() = viewModels.track(
        LiveSessionViewModel(
            triathlonId,
            sessions,
            inMemoryProfileRepository(),
            NoActions,
            CoroutineExceptionHandler {
                    _,
                    _
                ->
            },
            clock = { 0L }
        )
    )

    @Test
    fun `live screen opens a triathlon with its segments (085-e), refuses an unreadable one`() {
        val vm = liveViewModel()
        viewModels.launchInBackground { vm.state.collect {} }
        awaitCondition { !vm.state.value.loading }
        assertFalse(vm.state.value.notFound)
        assertTrue(vm.state.value.triathlon)
        assertEquals(5, vm.state.value.timeline!!.segments.size)
        // Jamais lu comme un vélo : ni piste « boire en continu » de séance, ni séance sans rappel.
        assertNull(vm.state.value.hydration)
        assertFalse(vm.state.value.silent)

        runBlocking { sessions.update(triathlon().copy(inputsJson = "{oops")) }
        val unreadable = liveViewModel()
        viewModels.launchInBackground { unreadable.state.collect {} }
        awaitCondition { unreadable.state.value.notFound }
    }

    @Test
    fun `companion card refuses a triathlon`() {
        val vm = viewModels.track(CompanionCardViewModel(triathlonId, sessions))
        viewModels.launchInBackground { vm.state.collect {} }
        awaitCondition { vm.state.value.loaded }
        assertNull(vm.state.value.details)
    }

    @Test
    fun `replanning refuses a triathlon`() {
        val result = runBlocking {
            SessionReplanner(sessions, clock = clock).replan(triathlonId, start + 3_600_000L, UserProfile())
        }
        assertEquals(ReplanResult.NotFound, result)
    }

    private fun controller() = LiveSessionController(
        context,
        sessions,
        inMemoryProfileRepository(),
        clock = { now.toEpochMilli() },
        elapsedClock = { 5_000_000L },
        device = MemoryDevice(),
        effects = NoEffects()
    )

    @Test
    fun `the live session controller starts a readable triathlon only (085-e)`() {
        runBlocking { sessions.update(triathlon().copy(inputsJson = "{oops")) }
        assertEquals(StartResult.NotStartable, runBlocking { controller().start(triathlonId) })
        assertNull(runBlocking { sessions.get(triathlonId)!! }.startedAt)
    }

    @Test
    fun `the live session controller starts a triathlon and confirms its swim (085-e)`() {
        assertEquals(StartResult.Started, runBlocking { controller().start(triathlonId) })
        assertEquals(now.toEpochMilli(), runBlocking { sessions.get(triathlonId)!! }.startedAt)
        assertEquals(now.toEpochMilli(), runBlocking { sessions.segments(triathlonId) }.first().startedAt)
    }

    @Test
    fun `home - compose the ravito first, then the schedule (085-d3), then start (085-e)`() {
        // Ticket 085-d2 : sans plan, « Composer le ravito » (étape COMPOSE, pastille « À composer »).
        val toCompose = PlannedSession(triathlon(), hasPlan = false)
        assertFalse(toCompose.consultOnly)
        assertEquals(HeroStep.COMPOSE, toCompose.heroStep())
        assertFalse(PlannedSessionStart.canStart(toCompose, LocalDate.of(2026, 11, 25), zone))
        assertFalse(PlannedSessionSteps.scheduleEnabled(toCompose))

        // Ticket 085-d3 : plan enregistré, « Caler les horaires » comme une séance simple.
        val toSchedule = PlannedSession(triathlon(), hasPlan = true)
        assertFalse(toSchedule.consultOnly)
        assertEquals(HeroStep.SCHEDULE, toSchedule.heroStep())
        assertTrue(PlannedSessionSteps.scheduleEnabled(toSchedule))

        // Ticket 085-e : horaires enregistrés, « Démarrer » comme une séance simple.
        val item = PlannedSession(triathlon(), hasPlan = true, hasSchedule = true, intakeCount = 3)
        assertFalse(item.consultOnly)
        assertEquals(HeroStep.READY, item.heroStep())
        assertTrue(PlannedSessionStart.canStart(item, LocalDate.of(2026, 11, 25), zone))
        assertTrue(PlannedSessionSteps.scheduleEnabled(item))
        // Saisie illisible : pas de « Démarrer », les horaires restent l'action principale.
        val unreadable = item.copy(session = triathlon().copy(inputsJson = "{oops"))
        assertFalse(PlannedSessionStart.canStart(unreadable, LocalDate.of(2026, 11, 25), zone))

        // Sans glucides à prendre : ni ravito ni horaires, mais « Démarrer » (décision du porteur du 11/12/2026), sans
        // plan ni horaires ; illisible, toujours consulté seulement.
        val nothing = PlannedSession(triathlon().copy(targetCarbsTotalG = 0.0), hasPlan = false)
        assertTrue(nothing.consultOnly)
        assertEquals(HeroStep.FOLLOW, nothing.heroStep())
        assertFalse(PlannedSessionSteps.scheduleEnabled(nothing))
        assertTrue(PlannedSessionStart.canStart(nothing, LocalDate.of(2026, 11, 25), zone))
        assertTrue(SessionCapabilities.canStart(nothing.session))
        assertFalse(PlannedSessionStart.canStart(nothing, LocalDate.of(2026, 11, 28), zone))
        val nothingUnreadable = nothing.copy(session = nothing.session.copy(inputsJson = "{oops"))
        assertEquals(HeroStep.CONSULT, nothingUnreadable.heroStep())
        assertFalse(PlannedSessionStart.canStart(nothingUnreadable, LocalDate.of(2026, 11, 25), zone))
    }

    @Test
    fun `a triathlon without carbs starts and follows its segments, with no reminder (085-e)`() {
        runBlocking { sessions.update(triathlon().copy(targetCarbsTotalG = 0.0)) }
        val controller = controller()
        assertEquals(StartResult.Started, runBlocking { controller.start(triathlonId) })
        val live = controller.live.value!!
        assertTrue(live.reminders.isEmpty())
        assertEquals(5, live.timeline!!.segments.size)
    }

    private object NoActions : LiveSessionActions {
        override suspend fun pause() = Unit

        override suspend fun resume() = Unit

        override suspend fun stop(): Long? = null

        override suspend fun cancel(): Long? = null

        override suspend fun decide(sessionId: Long, intakeId: Long, status: IntakeStatus): IntakeStatus? = null

        override suspend fun undo(sessionId: Long, intakeId: Long, previous: IntakeStatus) = Unit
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
}
