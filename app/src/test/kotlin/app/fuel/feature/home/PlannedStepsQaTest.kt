package app.fuel.feature.home

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.feature.fueling.ScheduleMessage
import app.fuel.feature.fueling.ScheduleViewModel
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

/**
 * QA ticket 047 (CA3, CA4) sur une vraie base Room en mémoire, le vrai `HomeViewModel` et le vrai écran Horaires :
 * états « Ravito » / « Horaires » au fil de la préparation (plan enregistré puis vidé, horaires à recalculer puis
 * recalculés, plan de boissons seules), toujours d'accord avec le ▶ du ticket 040.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlannedStepsQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private val context: Application = RuntimeEnvironment.getApplication()
    private val zone: ZoneId = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 11, 30)
    private val now = today.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var home: HomeViewModel
    private val profiles = inMemoryProfileRepository()
    private lateinit var gel: ProductEntity
    private lateinit var drink: ProductEntity

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(context)
        sessions = SessionRepository(db.sessionDao()) { now }
        runBlocking {
            val library = ProductRepository(db.productDao()).products.first()
            gel = library.first { it.builtInKey == "generic_gel_25g" }
            drink = library.first { it.builtInKey == "generic_drink_500ml_60gpl" }
        }
        val clock = Clock.fixed(Instant.ofEpochMilli(now), zone)
        home = viewModels.track(HomeViewModel(sessions, PlanTemplateRepository(db.planTemplateDao()), clock))
        viewModels.launchInBackground { home.planned.collect {} }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun planned(items: List<PlannedItem>) = runBlocking {
        val startAt = today.atTime(17, 0).atZone(zone).toInstant().toEpochMilli()
        sessions.create(LiveFixtures.plannedEntity().copy(plannedStartAt = startAt), items = items)
    }

    private fun saveFromScheduleScreen(id: Long) {
        val vm = viewModels.track(ScheduleViewModel(id, sessions, profiles, SavedStateHandle()))
        await { vm.state.value.takeIf { !it.loading } }
        vm.save()
        val message = await { vm.state.value.takeIf { !it.saving && it.message != null } }.message
        assertEquals(ScheduleMessage.SAVED, message)
    }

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

    private fun states(item: PlannedSession) = PlannedSessionSteps.plan(item) to PlannedSessionSteps.schedule(item)

    private fun assertSameAsPlay(item: PlannedSession) = assertEquals(
        PlannedSessionSteps.schedule(item) == StepState.DONE,
        PlannedSessionStart.canStart(item, today, zone)
    )

    @Test
    fun `plan saved then emptied - Ravito back to hourglass, Horaires pending and disabled`() {
        val id = planned(listOf(PlannedItem(gel, 4.0)))
        saveFromScheduleScreen(id)
        val complete = card(id) { it.hasSchedule }
        assertEquals(StepState.DONE to StepState.DONE, states(complete))
        assertSameAsPlay(complete)

        // Plan vidé (« Réinitialiser » du 046 puis « Enregistrer ») : `replacePlan` sans élément.
        runBlocking { sessions.replacePlan(id, emptyList(), emptyList()) }

        val emptied = card(id) { !it.hasPlan }
        assertEquals(StepState.PENDING to StepState.PENDING, states(emptied))
        assertFalse(PlannedSessionSteps.scheduleEnabled(emptied))
        assertFalse(emptied.scheduleOutdated)
        assertSameAsPlay(emptied)
    }

    @Test
    fun `intake times to recompute then recomputed - Horaires goes hourglass then check`() {
        val id = planned(listOf(PlannedItem(gel, 4.0)))
        saveFromScheduleScreen(id)
        card(id) { it.hasSchedule }
        // Plan modifié dans l'écran Ravito : prises effacées (ticket 023).
        runBlocking { sessions.replacePlan(id, listOf(PlannedItem(gel, 6.0)), emptyList()) }

        val outdated = card(id) { it.scheduleOutdated }
        assertEquals(StepState.DONE to StepState.PENDING, states(outdated))
        assertTrue(PlannedSessionSteps.scheduleEnabled(outdated))
        assertSameAsPlay(outdated)

        saveFromScheduleScreen(id)

        val recomputed = card(id) { it.hasSchedule && !it.scheduleOutdated }
        assertEquals(StepState.DONE to StepState.DONE, states(recomputed))
        assertSameAsPlay(recomputed)
    }

    @Test
    fun `drinks only plan - Ravito done, Horaires done once the hydration rhythm is saved`() {
        val id = planned(listOf(PlannedItem(drink, 2.0)))
        val before = card(id) { it.hasPlan }
        assertEquals(StepState.DONE to StepState.PENDING, states(before))
        assertSameAsPlay(before)

        saveFromScheduleScreen(id)

        val ready = card(id) { it.hasSchedule }
        assertEquals(StepState.DONE to StepState.DONE, states(ready))
        assertSameAsPlay(ready)
    }
}
