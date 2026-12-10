package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.MultisportCalculation
import app.fuel.domain.MultisportCalculator
import app.fuel.domain.MultisportOutcome
import app.fuel.domain.SessionForm
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.toSegments
import app.fuel.domain.toSessionEntity
import app.fuel.engine.EngineParameters
import app.fuel.engine.Sport
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitValue
import app.fuel.testing.inMemoryProfileRepository
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import org.robolectric.annotation.Config

/**
 * Ticket 085-d3 (revue de l'architecte du 085-d § 6) : écran Horaires d'un triathlon enregistré, sur une vraie base (Room
 * en mémoire) : réglages lus dans le résultat de chaque segment, prises calculées sur la durée du segment et décalées de
 * son début, recalcul par segment, bornes, un seul enregistrement (prises avec `segmentPosition`, réglages par segment),
 * réouverture.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TriathlonScheduleViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private val host = SessionForm(sport = Sport.CYCLING, startTimeText = "08:00")
    private val profiles = inMemoryProfileRepository()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private lateinit var gel: ProductEntity
    private lateinit var drink: ProductEntity
    private lateinit var calculation: MultisportCalculation
    private var sessionId = 0L

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        val request =
            TriathlonForm().withFormat(TriathlonPreset.STANDARD, hasFtp = false).toRequest(host, UserProfile())!!
        calculation = (MultisportCalculator().calculate(request) as MultisportOutcome.Success).calculation
        runBlocking {
            val library = products.products.first()
            gel = library.first { it.builtInKey == "generic_gel_25g" }
            drink = library.first { it.builtInKey == "generic_drink_500ml_60gpl" }
            // Plan du 085-d2 : 3 gels et un bidon sur le vélo, 2 gels sur la course.
            sessionId = sessions.createMultisport(
                calculation.toSessionEntity(0L, WeatherSource.NONE),
                calculation.toSegments(emptyMap()),
                items = listOf(
                    PlannedItem(gel, 3.0).copy(segmentPosition = MultisportLeg.BIKE.position),
                    PlannedItem(drink, 1.0).copy(segmentPosition = MultisportLeg.BIKE.position),
                    PlannedItem(gel, 2.0).copy(segmentPosition = MultisportLeg.RUN.position)
                )
            )
        }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle()) =
        viewModels.track(ScheduleViewModel(sessionId, sessions, profiles, handle))

    private fun ready(vm: ScheduleViewModel): ScheduleUiState = awaitValue { vm.state.value.takeIf { !it.loading } }

    private fun ScheduleUiState.leg(leg: MultisportLeg) = triathlon!!.first { it.leg == leg }

    private fun saveAndWait(vm: ScheduleViewModel) {
        vm.save()
        awaitValue { vm.state.value.takeIf { !it.saving && it.message != null } }
        assertEquals(ScheduleMessage.SAVED, vm.state.value.message)
        vm.onMessageShown()
    }

    @Test
    fun `five sections in order, swim and transitions with nothing during`() {
        val state = ready(viewModel())
        assertFalse(state.notFound)
        val legs = state.triathlon!!
        assertEquals(MultisportLeg.entries, legs.map { it.leg })
        assertEquals(listOf(false, false, true, false, true), legs.map { it.scheduled })
        assertEquals(TriathlonScheduleModel.spans(calculation.result), legs.map { it.span })
        // Les champs d'une séance simple ne servent pas.
        assertNull(state.schedule)
    }

    @Test
    fun `each segment reads its own engine settings, never scheduleFor of the session sport`() {
        val state = ready(viewModel())
        val bike = state.leg(MultisportLeg.BIKE)
        val run = state.leg(MultisportLeg.RUN)

        assertEquals(calculation.result.bike.schedule, bike.scheduleParameters)
        assertEquals(calculation.result.run.schedule, run.scheduleParameters)
        // La séance est enregistrée en « vélo » : lire `scheduleFor(CYCLING)` donnerait 10 min au lieu de 15.
        assertEquals(Sport.CYCLING, state.session!!.sport)
        assertEquals(15.0, bike.scheduleParameters!!.noCarbFirstMinutes, 0.0)
        assertNotEquals(
            EngineParameters.DEFAULT.scheduleFor(Sport.CYCLING).noCarbFirstMinutes,
            bike.scheduleParameters!!.noCarbFirstMinutes,
            0.0
        )
        assertEquals(0.0, bike.scheduleParameters!!.noCarbLastMinutes, 0.0)
        // Prises calculées sur la durée de chaque segment, dans ses bornes.
        val bikeTimes = bike.schedule!!.intakes.map { it.atMinutes }
        assertTrue(bikeTimes.isNotEmpty())
        assertTrue(bikeTimes.all { it >= 15.0 && it <= bike.span.durationMinutes })
        assertEquals(bike.span.durationMinutes, bike.schedule!!.durationMinutes, 0.0)
        val runTimes = run.schedule!!.intakes.map { it.atMinutes }
        assertTrue(runTimes.isNotEmpty())
        assertTrue(runTimes.all { it >= 10.0 && it <= run.span.durationMinutes - 15.0 })
        // Le bidon du vélo est sur sa piste « boire en continu », jamais en prise.
        assertTrue(bike.hydration!!.planned)
        assertEquals(500.0, bike.hydration!!.totalMl, 1e-9)
        assertNull(run.hydration?.takeIf { it.planned })
    }

    @Test
    fun `default interval of a segment is intervalFor(sport, profile preference)`() {
        val state = ready(viewModel())
        val parameters = state.parameters
        val profile = UserProfile()
        val bike = state.leg(MultisportLeg.BIKE)
        val run = state.leg(MultisportLeg.RUN)
        assertEquals(
            parameters.intervalFor(Sport.CYCLING, profile.reminderIntervalMin.toDouble()).roundToInt(),
            bike.defaultInterval
        )
        assertEquals(
            parameters.intervalFor(Sport.RUNNING, profile.reminderIntervalMin.toDouble()).roundToInt(),
            run.defaultInterval
        )
        assertEquals(bike.defaultInterval.toString(), bike.intervalText)
    }

    @Test
    fun `the title count is the sum of the segment intakes`() {
        val state = ready(viewModel())
        val combined = state.triathlonCombined!!
        val sum = state.triathlon!!.sumOf { it.schedule?.intakes?.size ?: 0 }
        assertEquals(sum, combined.schedule.intakes.size)
    }

    @Test
    fun `Recalculer of a section only changes its own intakes`() {
        val vm = viewModel()
        val before = ready(vm)
        vm.setLegIntervalText(MultisportLeg.BIKE, "30")
        vm.generateLeg(MultisportLeg.BIKE)
        val after = vm.state.value

        assertEquals(30.0, after.leg(MultisportLeg.BIKE).schedule!!.intervalMinutes, 0.0)
        assertNotEquals(before.leg(MultisportLeg.BIKE).schedule, after.leg(MultisportLeg.BIKE).schedule)
        assertEquals(before.leg(MultisportLeg.RUN).schedule, after.leg(MultisportLeg.RUN).schedule)
        assertEquals("30", after.leg(MultisportLeg.BIKE).intervalText)
    }

    @Test
    fun `moving or adding outside the segment bounds is refused, inside is accepted`() {
        val vm = viewModel()
        val state = ready(vm)
        val bike = state.leg(MultisportLeg.BIKE)
        val first = bike.schedule!!.intakes.first()
        val start = bike.span.startMinutes.roundToInt()

        // 10 min après le départ du vélo : avant les premiers glucides (15 min).
        assertFalse(vm.moveLeg(MultisportLeg.BIKE, first.index, start + 10))
        assertEquals(bike.schedule, vm.state.value.leg(MultisportLeg.BIKE).schedule)
        // Pendant la course : hors du vélo.
        val runStart = state.leg(MultisportLeg.RUN).span.startMinutes.roundToInt()
        assertFalse(vm.moveLeg(MultisportLeg.BIKE, first.index, runStart + 20))
        assertFalse(vm.addLeg(MultisportLeg.BIKE, "p${gel.id}", 1.0, start + 5))

        // Dans les bornes : accepté, en temps du segment.
        assertTrue(vm.moveLeg(MultisportLeg.BIKE, first.index, start + 16))
        assertTrue(vm.state.value.leg(MultisportLeg.BIKE).schedule!!.intakes.any { it.atMinutes == 16.0 })
        // Fin du vélo : une prise reste possible.
        val end = bike.span.endMinutes.roundToInt()
        assertTrue(vm.addLeg(MultisportLeg.BIKE, "p${gel.id}", 1.0, end))
        // Course : rien dans les 15 dernières minutes.
        val runEnd = state.leg(MultisportLeg.RUN).span.endMinutes.roundToInt()
        assertFalse(vm.addLeg(MultisportLeg.RUN, "p${gel.id}", 1.0, runEnd - 5))
    }

    @Test
    fun `save writes intakes with their segment and the settings of each segment, then reopens the same`() {
        val vm = viewModel()
        ready(vm)
        vm.setLegIntervalText(MultisportLeg.RUN, "25")
        vm.generateLeg(MultisportLeg.RUN)
        vm.setLegRhythm(MultisportLeg.BIKE, 15)
        val state = vm.state.value
        assertTrue(state.canSave)
        saveAndWait(vm)

        val details = runBlocking { sessions.getDetails(sessionId)!! }
        val rows = details.orderedIntakes()
        val bike = state.leg(MultisportLeg.BIKE)
        val run = state.leg(MultisportLeg.RUN)
        assertEquals(bike.schedule!!.intakes.size + run.schedule!!.intakes.size, rows.size)
        assertTrue(rows.all { it.status == IntakeStatus.PENDING })
        val bikeRows = rows.filter { it.segmentPosition == MultisportLeg.BIKE.position }
        val runRows = rows.filter { it.segmentPosition == MultisportLeg.RUN.position }
        assertEquals(
            bike.schedule!!.intakes.map { ((bike.span.startMinutes + it.atMinutes) * 60).roundToInt() },
            bikeRows.map { it.plannedOffsetSec }
        )
        assertEquals(
            run.schedule!!.intakes.map { ((run.span.startMinutes + it.atMinutes) * 60).roundToInt() },
            runRows.map { it.plannedOffsetSec }
        )
        // Produits gardés avec leur segment ; chaque prise rattachée à un produit de son segment.
        val items = details.items.associateBy { it.id }
        assertEquals(listOf(2, 2, 4), details.items.sortedBy { it.id }.map { it.segmentPosition })
        rows.forEach { assertEquals(it.segmentPosition, items.getValue(it.sessionItemId!!).segmentPosition) }
        // Réglages par segment ; ceux de la séance restent nuls.
        val segments = runBlocking { sessions.segments(sessionId) }
        assertEquals(bike.schedule!!.intervalMinutes.roundToInt(), segments[2].intakeIntervalMin)
        assertEquals(15, segments[2].hydrationRhythmMin)
        assertEquals(25, segments[4].intakeIntervalMin)
        assertNull(segments[0].intakeIntervalMin)
        assertNull(details.session.intakeIntervalMin)
        assertNull(details.session.hydrationRhythmMin)

        // Rouvert : mêmes heures, même intervalle et même rythme par segment, rien à enregistrer.
        val reopened = ready(viewModel())
        assertTrue(reopened.hasSaved)
        assertFalse(reopened.dirty)
        assertEquals(
            bike.schedule!!.intakes.map { it.atMinutes },
            reopened.leg(MultisportLeg.BIKE).schedule!!.intakes.map { it.atMinutes }
        )
        assertEquals(
            run.schedule!!.intakes.map { it.atMinutes },
            reopened.leg(MultisportLeg.RUN).schedule!!.intakes.map { it.atMinutes }
        )
        assertEquals("25", reopened.leg(MultisportLeg.RUN).intervalText)
        assertEquals(15, reopened.leg(MultisportLeg.BIKE).rhythm)
        assertTrue(reopened.leg(MultisportLeg.BIKE).restoredFromSave)
    }

    @Test
    fun `a started triathlon is read only and never saved (BUG-052)`() {
        runBlocking { sessions.update(sessions.get(sessionId)!!.copy(status = SessionStatus.RUNNING)) }
        val vm = viewModel()
        val state = ready(vm)
        assertFalse(state.editable)
        assertFalse(state.canSave)
        assertFalse(vm.moveLeg(MultisportLeg.BIKE, 1, state.leg(MultisportLeg.BIKE).span.startMinutes.toInt() + 20))
    }

    @Test
    fun `the schedule in progress survives process death`() {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        ready(vm)
        vm.setLegIntervalText(MultisportLeg.BIKE, "30")
        vm.generateLeg(MultisportLeg.BIKE)
        val expected = vm.state.value.leg(MultisportLeg.BIKE).schedule

        val restored = ready(viewModel(handle))
        assertEquals(expected, restored.leg(MultisportLeg.BIKE).schedule)
        assertEquals("30", restored.leg(MultisportLeg.BIKE).intervalText)
        assertTrue(restored.dirty)
    }
}
