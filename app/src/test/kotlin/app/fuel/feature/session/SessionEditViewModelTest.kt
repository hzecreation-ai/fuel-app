package app.fuel.feature.session

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.EditUnavailable
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOriginInfo
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.StartDay
import app.fuel.domain.storedRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.Sport
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Ticket 023 : modifier une séance enregistrée depuis l'accueil (CA1 à CA6, survie à la mort du processus). */
@RunWith(RobolectricTestRunner::class)
class SessionEditViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private val profiles = inMemoryProfileRepository()
    private val zone = ZoneId.of("Europe/Paris")
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), zone)
    private val start = ZonedDateTime.of(2026, 11, 26, 9, 30, 0, 0, zone).toInstant().toEpochMilli()

    private val ride = SessionRequest(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.IF,
        durationMinutes = 120.0,
        ftpWatts = 210.0,
        intensityFactor = 0.70,
        sweatProfile = app.fuel.engine.SweatProfile.MEDIUM,
        plannedWorkJoules = 1_200_000.0
    )

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        runTest { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    /** Séance Intervals.icu prévue, avec un plan (2 gels) et, si demandé, deux prises enregistrées. */
    private fun savedSession(withSchedule: Boolean = true, status: SessionStatus = SessionStatus.PLANNED): Long =
        runBlocking {
            val calculation = (SessionCalculator().calculate(ride) as SessionOutcome.Success).calculation
            val entity = calculation.toSessionEntity(
                start,
                WeatherSource.NONE,
                SessionOriginInfo(SessionOrigin.INTERVALS, "evt-1", "Sortie Z2")
            ).copy(status = status)
            val gel = products.get(products.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0)))!!
            val id = sessions.create(entity, listOf(PlannedItem(gel, 2.0)))
            if (withSchedule) {
                sessions.replaceSchedule(
                    id,
                    listOf(PlannedItem(gel, 2.0)),
                    listOf(PlannedIntake(0, intake(1800)), PlannedIntake(0, intake(3600))),
                    intervalMinutes = 30
                )
            }
            id
        }

    private fun intake(offsetSec: Int) = ScheduledIntakeEntity(
        sessionId = 0,
        plannedOffsetSec = offsetSec,
        kind = IntakeKind.EAT,
        label = "Gel",
        carbsG = 25.0,
        waterMl = 0.0,
        sodiumMg = 0.0
    )

    private fun viewModel(id: Long, handle: SavedStateHandle = SavedStateHandle()) =
        viewModels.track(newSessionViewModel(profiles, sessions, clock, savedState = handle, editSessionId = id))

    private fun NewSessionViewModel.loaded(): NewSessionViewModel = also {
        awaitCondition { state.value.form != null || state.value.edit.unavailable != null }
    }

    private fun details(id: Long) = runBlocking { sessions.getDetails(id)!! }

    @Test
    fun `the form is prefilled and an unchanged calculation is already saved (CA1)`() {
        val id = savedSession()
        val vm = viewModel(id).loaded()

        val form = vm.state.value.form!!
        assertTrue(vm.state.value.edit.editing)
        assertEquals(StartDay.TOMORROW, form.startDay)
        assertEquals("09:30", form.startTimeText)
        assertEquals("2", form.durationHoursText)
        assertEquals("0,7", form.intensityFactorText)
        assertEquals("evt-1", form.origin.externalId)
        vm.calculate()
        assertEquals(SessionStep.RESULT, vm.state.value.step)
        assertEquals(SaveStatus.SAVED, vm.state.value.saveStatus)
    }

    @Test
    fun `moving the start updates the same session and keeps plan and schedule (CA2, CA3)`() {
        val id = savedSession()
        val vm = viewModel(id).loaded()
        vm.edit { it.copy(startTimeText = "07:00") }
        vm.calculate()
        assertEquals(SaveStatus.CHANGED, vm.state.value.saveStatus)

        vm.save()
        awaitCondition { vm.state.value.saveStatus == SaveStatus.SAVED }

        assertFalse(vm.state.value.edit.confirmScheduleReset)
        assertFalse(vm.state.value.edit.scheduleReset)
        assertEquals(1, runBlocking { sessions.sessions().first() }.size)
        val details = details(id)
        assertEquals(start - 150 * 60_000L, details.session.plannedStartAt)
        assertEquals(listOf(1800, 3600), details.intakes.map { it.plannedOffsetSec })
        assertEquals(1, details.items.size)
        assertEquals(30, details.session.intakeIntervalMin)
        // Travail prévu conservé : seule l'heure a changé (BUG-024).
        assertEquals(1_200_000.0, details.session.storedRequest().plannedWorkJoules!!, 0.0)
    }

    @Test
    fun `changing the duration asks before clearing the schedule, then keeps the plan (CA3, CA5)`() {
        val id = savedSession()
        val vm = viewModel(id).loaded()
        val oldTarget = details(id).session.targetCarbsTotalG
        vm.edit { it.copy(durationHoursText = "3") }
        vm.calculate()
        vm.save()
        awaitCondition { vm.state.value.edit.confirmScheduleReset }
        // Rien n'est écrit avant la confirmation.
        assertEquals(2, details(id).intakes.size)
        assertEquals(SaveStatus.CHANGED, vm.state.value.saveStatus)

        // Annuler : rien ne change.
        vm.dismissScheduleReset()
        assertFalse(vm.state.value.edit.confirmScheduleReset)
        assertEquals(120, details(id).session.durationMin)

        vm.save()
        awaitCondition { vm.state.value.edit.confirmScheduleReset }
        vm.confirmScheduleReset()
        awaitCondition { vm.state.value.saveStatus == SaveStatus.SAVED }

        assertTrue(vm.state.value.edit.scheduleReset)
        val details = details(id)
        assertEquals(id, details.session.id)
        assertEquals(180, details.session.durationMin)
        assertNotEquals(oldTarget, details.session.targetCarbsTotalG, 0.1)
        assertTrue(details.intakes.isEmpty())
        assertEquals(1, details.items.size)
        assertEquals(SessionOrigin.INTERVALS, details.session.origin)
        assertEquals("evt-1", details.session.originExternalId)
        assertEquals(SessionStatus.PLANNED, details.session.status)
        // CA5 / BUG-024 : la durée a changé, le travail prévu est effacé.
        assertNull(details.session.storedRequest().plannedWorkJoules)
    }

    @Test
    fun `without saved schedule the update needs no confirmation`() {
        val id = savedSession(withSchedule = false)
        val vm = viewModel(id).loaded()
        vm.edit { it.copy(intensityFactorText = "0,8") }
        vm.calculate()
        vm.save()
        awaitCondition { vm.state.value.saveStatus == SaveStatus.SAVED }
        assertFalse(vm.state.value.edit.scheduleReset)
        assertEquals(1, details(id).items.size)
    }

    @Test
    fun `running or finished sessions are read only (CA4)`() {
        listOf(SessionStatus.RUNNING, SessionStatus.DONE).forEach { status ->
            val vm = viewModel(savedSession(status = status)).loaded()
            assertEquals(EditUnavailable.READ_ONLY, vm.state.value.edit.unavailable)
            assertNull(vm.state.value.form)
        }
        assertEquals(EditUnavailable.NOT_FOUND, viewModel(9_999).loaded().state.value.edit.unavailable)
    }

    @Test
    fun `deleting asks for confirmation then removes the session (CA6)`() {
        val id = savedSession()
        val vm = viewModel(id).loaded()

        vm.requestDelete()
        assertTrue(vm.state.value.edit.confirmDelete)
        vm.dismissDelete()
        assertFalse(vm.state.value.edit.confirmDelete)
        assertEquals(1, runBlocking { sessions.sessions().first() }.size)

        vm.requestDelete()
        vm.confirmDelete()
        awaitCondition { vm.state.value.edit.deleted }
        assertTrue(runBlocking { sessions.sessions().first() }.isEmpty())
    }

    @Test
    fun `edits, step and pending confirmation survive process death`() {
        val id = savedSession()
        val handle = SavedStateHandle()
        val vm = viewModel(id, handle).loaded()
        vm.edit { it.copy(durationHoursText = "3") }
        vm.calculate()
        vm.save()
        // BUG-036 : l'état est publié avant son écriture dans le SavedStateHandle (persist() suit l'update, sur le
        // fil de Room) : on attend que la demande de confirmation soit aussi sauvegardée avant de « tuer » le processus.
        awaitCondition {
            vm.state.value.edit.confirmScheduleReset &&
                handle.get<Boolean>("new_session_confirm_schedule_reset") == true
        }

        val restored = viewModel(id, SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })).also {
            // Résultat recalculé puis étape restaurée : deux mises à jour successives, on attend la seconde.
            awaitCondition { it.state.value.calculation != null && it.state.value.step == SessionStep.RESULT }
        }

        val state = restored.state.value
        assertEquals("3", state.form!!.durationHoursText)
        assertEquals(SessionStep.RESULT, state.step)
        assertEquals(id, state.savedRecord!!.id)
        assertEquals(SaveStatus.CHANGED, state.saveStatus)
        assertTrue(state.edit.confirmScheduleReset)
        restored.confirmScheduleReset()
        awaitCondition { restored.state.value.saveStatus == SaveStatus.SAVED }
        assertEquals(1, runBlocking { sessions.sessions().first() }.size)
        assertTrue(details(id).intakes.isEmpty())
    }
}
