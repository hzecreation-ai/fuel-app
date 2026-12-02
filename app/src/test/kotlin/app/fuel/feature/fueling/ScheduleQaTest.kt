package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.EngineParameters
import app.fuel.engine.WarningCode
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.session.toSessionEntity
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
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
import org.robolectric.annotation.Config

/**
 * QA du ticket 014 (horaires des prises) : cas non couverts par `ScheduleViewModelTest` (échéancier relu puis
 * réédité, intervalle retrouvé, mort du processus après enregistrement, bornes des fenêtres sans glucides,
 * hypothèse 3). BUG-026 et BUG-027 : corrigés, tests réactivés.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScheduleQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private var sessionId = 0L
    private lateinit var gel: ProductEntity
    private lateinit var drink: ProductEntity

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        val products = ProductRepository(db.productDao())
        // Vélo 2 h ; plan : 4 gels de 25 g et 2 bidons de 500 mL à 30 g (160 g, 1 000 mL).
        val request = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        runBlocking {
            val library = products.products.first()
            gel = library.first { it.builtInKey == "generic_gel_25g" }
            drink = library.first { it.builtInKey == "generic_drink_500ml_60gpl" }
            sessionId = sessions.create(
                calculation.toSessionEntity(0L, WeatherSource.NONE),
                items = listOf(PlannedItem(gel, 4.0), PlannedItem(drink, 2.0))
            )
        }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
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

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle(), id: Long = sessionId) =
        viewModels.track(ScheduleViewModel(id, sessions, profiles, handle))

    private fun ready(vm: ScheduleViewModel): ScheduleUiState = await { vm.state.value.takeIf { !it.loading } }

    private fun rows(): List<ScheduledIntakeEntity> = runBlocking { sessions.getDetails(sessionId)!!.orderedIntakes() }

    private fun saveAndWait(vm: ScheduleViewModel) {
        vm.save()
        await { vm.state.value.takeIf { !it.saving && it.message != null } }
        assertEquals(ScheduleMessage.SAVED, vm.state.value.message)
        vm.onMessageShown()
    }

    @Test
    fun `restored schedule can be merged, extended and saved again without doubling the plan`() {
        val first = viewModel()
        ready(first)
        saveAndWait(first)
        // Ticket 028 : 4 prises de gel (les bidons sont sur la piste hydratation).
        assertEquals(4, rows().size)

        val vm = viewModel()
        val reopened = ready(vm).schedule!!
        assertTrue(vm.state.value.restoredFromSave)
        // Prise 2 déplacée sur la prise 1 (fusion de deux prises relues), puis un gel du plan ajouté.
        assertTrue(vm.move(2, reopened.intakes[0].atMinutes.toInt()))
        assertEquals(3, vm.state.value.schedule!!.intakes.size)
        assertTrue(vm.add(PlanItem.keyOf(gel), 1.0, 50))
        // Une boisson ne s'ajoute pas à une prise (piste hydratation).
        assertFalse(vm.add(PlanItem.keyOf(drink), 0.5, 50))
        saveAndWait(vm)

        val saved = rows()
        assertEquals(4, saved.size)
        assertTrue(saved.all { it.status == IntakeStatus.PENDING && it.sessionItemId != null })
        assertTrue(saved.all { it.label.length <= ScheduledIntakeEntity.LABEL_MAX_LENGTH })
        // Totaux des prises : les 4 gels du plan (100 g) plus le gel ajouté ; aucune eau dans les prises.
        assertEquals(125.0, saved.sumOf { it.carbsG }, 1e-9)
        assertEquals(0.0, saved.sumOf { it.waterMl }, 1e-9)
        // Prise fusionnée : deux gels.
        assertEquals(IntakeKind.EAT, saved.first().kind)
        // Le plan lui-même n'est ni doublé ni modifié.
        val items = runBlocking { sessions.getDetails(sessionId)!!.items }
        assertEquals(listOf(4.0, 2.0), FuelingPlanOps.fromSession(items).map { it.quantity })
    }

    @Test
    fun `a saved 30 minute interval is found again on reopening`() {
        val vm = viewModel()
        ready(vm)
        vm.setIntervalText("30")
        vm.generate()
        saveAndWait(vm)
        assertEquals(listOf(1_800, 3_600, 5_400), rows().map { it.plannedOffsetSec })
        assertEquals("30", ready(viewModel()).intervalText)
    }

    @Test
    fun `process death after saving keeps the schedule ready to start`() {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        ready(vm)
        saveAndWait(vm)
        // BUG-036 : « enregistré » est écrit dans le handle juste après la mise à jour de l'état (fil de Room).
        await { handle.get<Boolean>("schedule_dirty")?.takeIf { !it } }
        val restored = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
        val state = ready(viewModel(restored))
        assertFalse(state.dirty)
        assertTrue(state.readyToStart)
        assertFalse(state.canSave)
    }

    @Test
    fun `no carb window boundaries follow RAV-4 CA2`() {
        val vm = viewModel()
        ready(vm)
        // 10 min : autorisé (borne incluse).
        assertTrue(vm.move(1, 10))
        var schedule = vm.state.value.schedule!!
        assertFalse(WarningCode.INTAKE_IN_NO_CARB_WINDOW in schedule.warnings)
        assertFalse(ScheduleMapping.inNoCarbWindow(schedule.intakes.first(), schedule))
        // Fin − 15 min (105) : autorisé ; fin − 14 min (106) : signalé.
        val last = schedule.intakes.last().index
        assertTrue(vm.move(last, 105))
        schedule = vm.state.value.schedule!!
        assertFalse(WarningCode.INTAKE_IN_NO_CARB_WINDOW in schedule.warnings)
        assertTrue(vm.move(schedule.intakes.last().index, 106))
        schedule = vm.state.value.schedule!!
        assertTrue(WarningCode.INTAKE_IN_NO_CARB_WINDOW in schedule.warnings)
        assertTrue(ScheduleMapping.inNoCarbWindow(schedule.intakes.last(), schedule))
    }

    @Test
    fun `re-saving the plan clears the schedule, which is generated again (hypothesis 3)`() {
        val vm = viewModel()
        ready(vm)
        vm.move(1, 5)
        saveAndWait(vm)
        runBlocking {
            sessions.replacePlan(sessionId, listOf(PlannedItem(gel, 4.0), PlannedItem(drink, 2.0)), emptyList())
        }
        val state = ready(viewModel())
        assertFalse(state.hasSaved)
        assertFalse(state.restoredFromSave)
        assertTrue(state.dirty && state.canSave)
        assertEquals(20.0, state.schedule!!.intakes.first().atMinutes, 1e-9)
    }

    @Test
    fun `an intake added by hand does not change the interval found on reopening`() {
        // Échéancier à 20 min (2 h), 1re prise déplacée à 0:05, 0:40 supprimée, gel ajouté à 1:30 (parcours émulateur).
        val rows = listOf(5, 60, 80, 90, 100).map {
            ScheduledIntakeEntity(
                sessionId = 1,
                plannedOffsetSec = it * 60,
                kind = IntakeKind.EAT,
                label = "Gel 25 g",
                carbsG = 25.0,
                waterMl = 0.0,
                sodiumMg = 0.0
            )
        }
        assertEquals(20, ScheduleMapping.inferInterval(rows, EngineParameters.DEFAULT.schedule))
    }

    @Test
    fun `an out of range interval is not saved as the global default`() {
        val vm = viewModel()
        ready(vm)
        vm.setIntervalText("200")
        vm.saveIntervalAsDefault()
        runBlocking { delay(200) }
        assertEquals(20, runBlocking { profiles.current().reminderIntervalMin })
        // Séance suivante : un échéancier doit être proposé.
        val next = runBlocking {
            sessions.create(sessions.getDetails(sessionId)!!.session, listOf(PlannedItem(gel, 2.0)))
        }
        assertTrue(ready(viewModel(id = next)).schedule != null)
    }
}
