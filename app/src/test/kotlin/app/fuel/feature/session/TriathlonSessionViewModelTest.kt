package app.fuel.feature.session

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.ProductType
import app.fuel.data.model.SegmentKind
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.EditUnavailable
import app.fuel.domain.MultisportDetailsSnapshot
import app.fuel.domain.SessionField
import app.fuel.domain.TriathlonLegForm
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.storedMultisportRequestOrNull
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 085-d1 : parcours d'un triathlon dans « Nouvelle séance » (entrée réservée aux tests avant le 085-d4) :
 * format, confirmation, erreurs situées, calcul, enregistrement `MULTISPORT`, réouverture (recalcul), modification
 * transactionnelle, jamais de changement de forme.
 */
@RunWith(RobolectricTestRunner::class)
class TriathlonSessionViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private val profiles = inMemoryProfileRepository()
    private val zone = ZoneId.of("Europe/Paris")
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), zone)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        runTest { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 230, weightKg = 70.0) } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun viewModel(
        handle: SavedStateHandle = SavedStateHandle(),
        editId: Long? = null,
        opensResult: Boolean = false
    ): NewSessionViewModel = viewModels.track(
        newSessionViewModel(
            profiles,
            sessions,
            clock,
            savedState = handle,
            editSessionId = editId,
            editOpensResult = opensResult
        )
    ).also { vm -> awaitCondition { vm.state.value.form != null || vm.state.value.edit.unavailable != null } }

    /** Triathlon M saisi, calculé, distances préremplies (1,5 / 40 / 10 km). */
    private fun calculatedM(handle: SavedStateHandle = SavedStateHandle()): NewSessionViewModel {
        val vm = viewModel(handle)
        assertTrue(vm.selectTriathlon())
        vm.chooseTriathlonFormat(TriathlonPreset.STANDARD)
        vm.calculate()
        awaitCondition { vm.state.value.step == SessionStep.RESULT }
        return vm
    }

    private fun NewSessionViewModel.saved(): Long {
        save()
        awaitCondition { state.value.saveStatus == SaveStatus.SAVED }
        return state.value.savedSessionId!!
    }

    @Test
    fun `calculate without a format shows the format error and keeps the form`() {
        val vm = viewModel()
        vm.selectTriathlon()
        vm.calculate()
        val tri = vm.state.value.triathlon!!
        assertTrue(tri.formatMissing)
        assertEquals(SessionStep.FORM, vm.state.value.step)
        vm.chooseTriathlonFormat(null)
        assertFalse(vm.state.value.triathlon!!.formatMissing)
    }

    @Test
    fun `M is calculated with the triathlon engine, distances never sent`() {
        val vm = calculatedM()
        val calculation = vm.state.value.triathlon!!.calculation!!
        assertEquals(165.0, calculation.result.totalDurationMinutes, 0.0)
        assertTrue(vm.state.value.engineErrors.isEmpty())
        listOf(calculation.request.swim, calculation.request.bike, calculation.request.run).forEach {
            assertNull(it.distanceKm)
        }
        assertEquals(SaveStatus.NEW, vm.state.value.saveStatus)
        // Total du formulaire commun = total du triathlon (fenêtre de la météo).
        assertEquals("2", vm.state.value.form!!.durationHoursText)
        assertEquals("45", vm.state.value.form!!.durationMinutesText)
    }

    @Test
    fun `save writes a MULTISPORT session with its five segments and the totals`() {
        val vm = calculatedM()
        val id = vm.saved()
        val calculation = vm.state.value.triathlon!!.calculation!!
        val session = runBlocking { sessions.get(id)!! }
        assertEquals(SessionFormat.MULTISPORT, session.format)
        assertEquals(Sport.CYCLING, session.sport)
        assertNull(session.distanceKm)
        assertEquals(165, session.durationMin)
        assertEquals(SessionStatus.PLANNED, session.status)
        assertEquals(calculation.result.totals.carbsGrams, session.targetCarbsTotalG, 1e-9)
        assertEquals(calculation.result.totals.carbsGramsPerHour, session.targetCarbsGph, 1e-9)
        assertEquals(calculation.result.totals.waterMlPerHour, session.targetWaterMlph, 1e-9)
        assertEquals(calculation.request, session.storedMultisportRequestOrNull())
        val details = PersistenceJson.decodeFromString(MultisportDetailsSnapshot.serializer(), session.calcDetailsJson)
        assertEquals(1, details.formatVersion)
        assertEquals(calculation.result.catchUp.addedGrams, details.catchUpAddedGrams, 1e-9)

        val segments = runBlocking { sessions.segments(id) }
        assertEquals(listOf(0, 1, 2, 3, 4), segments.map { it.position })
        assertEquals(listOf(32, 4, 75, 2, 52), segments.map { it.durationMin })
        assertEquals(
            listOf(
                SegmentKind.SPORT,
                SegmentKind.TRANSITION,
                SegmentKind.SPORT,
                SegmentKind.TRANSITION,
                SegmentKind.SPORT
            ),
            segments.map { it.kind }
        )
        assertEquals(listOf(1.5, null, 40.0, null, 10.0), segments.map { it.distanceKm })
        assertEquals(listOf(Sport.SWIMMING, null, Sport.CYCLING, null, Sport.RUNNING), segments.map { it.sport })
        assertNull(segments[1].intensityMode)
        assertEquals(IntensityMode.IF, segments[2].intensityMode)
        assertEquals(0.85, segments[2].intensityValue1!!, 1e-9)
        assertEquals(IntensityLevel.RACE, segments[4].intensityLevel)
    }

    @Test
    fun `a saved triathlon reopens with the same input, distances and recalculated result`() {
        val vm = calculatedM()
        vm.editTriathlonLeg(MultisportLeg.BIKE) { it.copy(distanceText = "41,5") }
        vm.calculate()
        val id = vm.saved()
        val result = vm.state.value.triathlon!!.calculation!!.result

        val reopened = viewModel(editId = id)
        val tri = reopened.state.value.triathlon!!
        assertEquals(TriathlonPreset.STANDARD, tri.form.preset)
        assertEquals("41,5", tri.form.legs.bike.distanceText)
        assertEquals("1,5", tri.form.legs.swim.distanceText)
        reopened.calculate()
        awaitCondition { reopened.state.value.step == SessionStep.RESULT }
        assertEquals(result, reopened.state.value.triathlon!!.calculation!!.result)
        assertEquals(SaveStatus.SAVED, reopened.state.value.saveStatus)
    }

    @Test
    fun `see advice opens the triathlon result directly`() {
        val id = calculatedM().saved()
        val vm = viewModel(editId = id, opensResult = true)
        awaitCondition { vm.state.value.step == SessionStep.RESULT }
        assertNotNull(vm.state.value.triathlon!!.calculation)
        assertNull(vm.state.value.calculation)
    }

    @Test
    fun `editing replaces snapshot and segments in place, pending intakes deleted after confirmation`() {
        val id = calculatedM().saved()
        addPendingIntakes(id)
        val vm = viewModel(editId = id)
        vm.editTriathlonLeg(MultisportLeg.BIKE) { it.copy(durationHoursText = "1", durationMinutesText = "30") }
        vm.calculate()
        awaitCondition { vm.state.value.step == SessionStep.RESULT }
        assertEquals(SaveStatus.CHANGED, vm.state.value.saveStatus)
        vm.save()
        awaitCondition { vm.state.value.edit.confirmScheduleReset }
        vm.confirmScheduleReset()
        awaitCondition { vm.state.value.saveStatus == SaveStatus.SAVED }

        assertEquals(id, vm.state.value.savedSessionId)
        val details = runBlocking { sessions.getDetails(id)!! }
        assertEquals(180, details.session.durationMin)
        assertTrue(details.intakes.none { it.status == IntakeStatus.PENDING })
        assertEquals(1, details.items.size)
        assertEquals(90, runBlocking { sessions.segments(id) }[2].durationMin)
        assertEquals(5, runBlocking { sessions.segments(id) }.size)
    }

    @Test
    fun `a distance-only change keeps the schedule and updates the segment`() {
        val id = calculatedM().saved()
        addPendingIntakes(id)
        val vm = viewModel(editId = id)
        vm.editTriathlonLeg(MultisportLeg.RUN) { it.copy(distanceText = "10,5") }
        vm.calculate()
        awaitCondition { vm.state.value.step == SessionStep.RESULT }
        assertEquals(SaveStatus.CHANGED, vm.state.value.saveStatus)
        vm.save()
        awaitCondition { vm.state.value.saveStatus == SaveStatus.SAVED }
        assertFalse(vm.state.value.edit.confirmScheduleReset)
        assertEquals(10.5, runBlocking { sessions.segments(id) }[4].distanceKm!!, 0.0)
        assertTrue(runBlocking { sessions.getDetails(id)!! }.intakes.any { it.status == IntakeStatus.PENDING })
    }

    @Test
    fun `a started triathlon is read only`() {
        val id = calculatedM().saved()
        runBlocking { sessions.update(sessions.get(id)!!.copy(status = SessionStatus.RUNNING)) }
        val vm = viewModel(editId = id)
        assertEquals(EditUnavailable.READ_ONLY, vm.state.value.edit.unavailable)
    }

    @Test
    fun `never switch between triathlon and single session once saved or in edit`() {
        val vm = calculatedM()
        vm.saved()
        vm.editParameters()
        vm.selectSport(Sport.RUNNING)
        assertNotNull("un triathlon enregistré reste un triathlon", vm.state.value.triathlon)

        val single = viewModel()
        single.edit { it.copy(durationHoursText = "1", durationMinutesText = "0", intensityMode = IntensityMode.RPE) }
        single.calculate()
        awaitCondition { single.state.value.step == SessionStep.RESULT }
        single.save()
        awaitCondition { single.state.value.saveStatus == SaveStatus.SAVED }
        assertFalse("une séance simple enregistrée ne devient pas un triathlon", single.selectTriathlon())
        val edited = viewModel(editId = single.state.value.savedSessionId)
        assertFalse(edited.selectTriathlon())
        assertNull(edited.state.value.triathlon)
    }

    @Test
    fun `a new triathlon can go back to a single session before saving`() {
        val vm = viewModel()
        vm.selectTriathlon()
        vm.chooseTriathlonFormat(TriathlonPreset.SPRINT)
        vm.selectSport(Sport.RUNNING)
        assertNull(vm.state.value.triathlon)
        assertEquals(Sport.RUNNING, vm.state.value.form!!.sport)
    }

    @Test
    fun `085-d4 - back on Triathlon in the same input restores what was entered`() {
        val vm = viewModel()
        vm.selectTriathlon()
        vm.chooseTriathlonFormat(TriathlonPreset.HALF)
        vm.setTriathlonTransition(MultisportLeg.T2, 6)
        val entered = vm.state.value.triathlon!!.form
        vm.selectSport(Sport.RUNNING)
        assertNull(vm.state.value.triathlon)

        assertTrue(vm.selectTriathlon())
        val back = vm.state.value.triathlon!!
        assertEquals(entered.copy(expanded = null), back.form)
        assertEquals(6, back.form.legs.t2Minutes)
        assertTrue("saisie restituée = modifiée (quitter l'écran la protège)", back.changed)
        val form = vm.state.value.form!!
        assertEquals(
            TriathlonLegForm.ofMinutes(back.form.legs.totalMinutes),
            form.durationHoursText to form.durationMinutesText
        )
    }

    @Test
    fun `085-d4 - the parked triathlon survives process death`() {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        vm.selectTriathlon()
        vm.chooseTriathlonFormat(TriathlonPreset.SPRINT)
        vm.selectSport(Sport.TRAIL)
        val restored = viewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any?>(it) }))
        assertNull(restored.state.value.triathlon)
        assertTrue(restored.selectTriathlon())
        assertEquals(TriathlonPreset.SPRINT, restored.state.value.triathlon!!.form.preset)
    }

    @Test
    fun `085-d4 - no triathlon result stays shown nor savable after switching to a single session`() {
        val vm = calculatedM()
        assertTrue(vm.state.value.triathlon!!.calculation != null)
        vm.selectSport(Sport.RUNNING)
        val state = vm.state.value
        assertNull(state.triathlon)
        assertNull(state.calculation)
        assertEquals(SessionStep.FORM, state.step)
        vm.save()
        assertEquals(emptyList<Any>(), runBlocking { sessions.sessions().first() })
        // Revenir sur « Triathlon » restitue la saisie, pas le résultat : il faut recalculer.
        assertTrue(vm.selectTriathlon())
        assertNull(vm.state.value.triathlon!!.calculation)
        assertEquals(TriathlonPreset.STANDARD, vm.state.value.triathlon!!.form.preset)
    }

    @Test
    fun `changing an edited format asks for confirmation, replacing keeps the weather`() {
        val vm = viewModel()
        vm.selectTriathlon()
        vm.chooseTriathlonFormat(TriathlonPreset.STANDARD)
        vm.edit { it.withManualTemperature("27") }
        vm.setTriathlonTransition(MultisportLeg.T1, 7)
        vm.chooseTriathlonFormat(TriathlonPreset.HALF)
        assertEquals(TriathlonPreset.HALF, vm.state.value.triathlon!!.replaceTarget)
        assertEquals(TriathlonPreset.STANDARD, vm.state.value.triathlon!!.form.preset)
        vm.dismissTriathlonReplace()
        assertNull(vm.state.value.triathlon!!.replaceTarget)
        assertEquals(7, vm.state.value.triathlon!!.form.legs.t1Minutes)
        vm.chooseTriathlonFormat(TriathlonPreset.HALF)
        vm.confirmTriathlonReplace()
        val form = vm.state.value.triathlon!!.form
        assertEquals(TriathlonPreset.HALF, form.preset)
        assertEquals(5, form.legs.t1Minutes)
        assertEquals("27", vm.state.value.form!!.temperatureText)
    }

    @Test
    fun `an engine error opens its leg with focus on the field, others marked to fix`() {
        val vm = viewModel()
        vm.selectTriathlon()
        vm.chooseTriathlonFormat(TriathlonPreset.STANDARD)
        vm.editTriathlonLeg(MultisportLeg.BIKE) { it.copy(intensityFactorText = "3") }
        vm.calculate()
        val tri = vm.state.value.triathlon!!
        assertEquals(SessionStep.FORM, vm.state.value.step)
        assertEquals(listOf(MultisportLeg.BIKE), tri.errors.legs)
        assertEquals(MultisportLeg.BIKE, tri.form.expanded)
        assertEquals(TriathlonFocus(MultisportLeg.BIKE, SessionField.INTENSITY_FACTOR), tri.focus)
        assertEquals("3", tri.form.legs.bike.intensityFactorText)
    }

    @Test
    fun `a form error opens the first leg in error`() {
        val vm = viewModel()
        vm.selectTriathlon()
        vm.chooseTriathlonFormat(null)
        vm.editTriathlonLeg(MultisportLeg.SWIM) { it.copy(durationMinutesText = "30") }
        vm.calculate()
        val tri = vm.state.value.triathlon!!
        assertEquals(MultisportLeg.BIKE, tri.form.expanded)
        assertEquals(TriathlonFocus(MultisportLeg.BIKE, SessionField.DURATION), tri.focus)
        assertTrue(vm.state.value.showErrors)
    }

    @Test
    fun `the triathlon input survives process death`() {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        vm.selectTriathlon()
        vm.chooseTriathlonFormat(TriathlonPreset.HALF)
        vm.setTriathlonTransition(MultisportLeg.T2, 6)
        val restored = viewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any?>(it) }))
        val tri = restored.state.value.triathlon!!
        assertEquals(TriathlonPreset.HALF, tri.form.preset)
        assertEquals(6, tri.form.legs.t2Minutes)
    }

    @Test
    fun `leaving an edited triathlon asks for confirmation`() {
        val vm = viewModel()
        vm.selectTriathlon()
        vm.chooseTriathlonFormat(TriathlonPreset.SPRINT)
        assertTrue(SessionFormLayout.confirmsLeave(vm.state.value))
    }

    @Test
    fun `the default name is computed from the format`() {
        val id = calculatedM().saved()
        val session = runBlocking { sessions.get(id)!! }
        assertNull("nom déduit du format à l'affichage (« Triathlon M »)", session.originName)
        assertEquals(TriathlonPreset.STANDARD, session.storedMultisportRequestOrNull()!!.preset)
        assertEquals(165, (session.durationMin.toDouble()).roundToInt())
    }

    private fun addPendingIntakes(id: Long) = runBlocking {
        val gel = products.get(products.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0)))!!
        sessions.replaceSchedule(
            id,
            listOf(PlannedItem(gel, 2.0)),
            listOf(PlannedIntake(0, intake(1800)), PlannedIntake(0, intake(3600))),
            intervalMinutes = 30
        )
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
}
