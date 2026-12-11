package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.MultisportCalculator
import app.fuel.domain.MultisportOutcome
import app.fuel.domain.PlanItem
import app.fuel.domain.SessionForm
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.toSegments
import app.fuel.domain.toSessionEntity
import app.fuel.engine.EngineResult
import app.fuel.engine.Sport
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.composition.PlanComposer
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitValue
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 085-d2 (architecte du 085-d § 5) : « Composer le ravito » d'un triathlon enregistré, sur une vraie base (Room en
 * mémoire) : segment affiché, cibles par segment, saisie gardée d'un segment à l'autre, proposition et stock, un seul
 * enregistrement avec `segmentPosition`, réouverture, modèles.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TriathlonFuelingViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private val host = SessionForm(sport = Sport.CYCLING, startTimeText = "08:00")

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private lateinit var templates: PlanTemplateRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        templates = PlanTemplateRepository(db.planTemplateDao())
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun triathlon(preset: TriathlonPreset = TriathlonPreset.STANDARD): Long {
        val request = TriathlonForm().withFormat(preset, hasFtp = false).toRequest(host, UserProfile())!!
        val calculation = (MultisportCalculator().calculate(request) as MultisportOutcome.Success).calculation
        return runBlocking {
            sessions.createMultisport(
                calculation.toSessionEntity(0L, WeatherSource.NONE),
                calculation.toSegments(emptyMap())
            )
        }
    }

    private fun add(product: ProductEntity): ProductEntity = runBlocking { products.get(products.add(product))!! }

    private fun gel(stock: Double? = null) =
        add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 20.0, isFavorite = true, stock = stock))

    private fun water() = add(
        ProductEntity(name = "Eau", type = ProductType.DRINK, carbsG = 0.0, volumeMl = 500.0, isFavorite = true)
    )

    private fun viewModel(id: Long, savedState: SavedStateHandle = SavedStateHandle()) =
        viewModels.track(FuelingViewModel(id, sessions, products, templates, savedState))

    private fun ready(vm: FuelingViewModel, libraryCount: Int = 0): FuelingUiState = awaitValue {
        vm.state.value.takeIf {
            !it.loading && it.selectedLeg != null && it.evaluation != null &&
                it.library.count { p -> !p.isBuiltIn } >= libraryCount
        }
    }

    private fun FuelingUiState.segment(leg: MultisportLeg) = synced().segments.first { it.leg == leg }

    private fun FuelingUiState.quantityOf(product: ProductEntity): Double =
        lines.firstOrNull { it.productId == product.id }?.quantity ?: 0.0

    @Test
    fun `opens on the bike, bike and run only, each with its own targets`() {
        val id = triathlon()
        val vm = viewModel(id)
        val state = ready(vm)
        val expected = SegmentTargets.of(state.session!!, runBlocking { sessions.segments(id) })

        assertEquals(MultisportLeg.BIKE, state.selectedLeg)
        assertEquals(listOf(MultisportLeg.BIKE, MultisportLeg.RUN), state.segments.map { it.leg })
        assertEquals(expected.getValue(MultisportLeg.BIKE).targets, state.targets)
        assertEquals(SegmentStatus.TO_COMPOSE, state.segment(MultisportLeg.BIKE).status)
        assertEquals(SegmentStatus.TO_COMPOSE, state.segment(MultisportLeg.RUN).status)

        vm.selectLeg(MultisportLeg.RUN)
        val run = vm.state.value
        assertEquals(MultisportLeg.RUN, run.selectedLeg)
        assertEquals(expected.getValue(MultisportLeg.RUN).targets, run.targets)
        assertNotEquals(state.targets!!.carbsGramsPerHour, run.targets!!.carbsGramsPerHour, 1e-6)
        // Jauges recalculées sur les cibles de la course (`PlanComposer` inchangé, cibles du segment affiché).
        val carbsGauge = run.evaluation!!.gauges.first { it.nutrient == Nutrient.CARBS }
        assertEquals(run.targets!!.carbsGramsPerHour * run.targets!!.durationHours, carbsGauge.targetTotal, 1e-6)
    }

    @Test
    fun `switching segment keeps the input of the other one`() {
        val gel = gel()
        val water = water()
        val vm = viewModel(triathlon())
        ready(vm, libraryCount = 2)

        vm.addProduct(gel)
        vm.addProduct(gel)
        vm.selectLeg(MultisportLeg.RUN)
        assertTrue(vm.state.value.lines.isEmpty())
        vm.addProduct(water)
        vm.selectLeg(MultisportLeg.BIKE)

        val state = vm.state.value
        assertEquals(2.0, state.quantityOf(gel), 0.0)
        assertEquals(0.0, state.quantityOf(water), 0.0)
        assertEquals(listOf(PlanItem.keyOf(water)), state.segment(MultisportLeg.RUN).lines.map { it.key })
        assertTrue(state.hasUnsavedChanges)
    }

    @Test
    fun `an unsaved change in the other segment still counts`() {
        val gel = gel()
        val vm = viewModel(triathlon())
        ready(vm, libraryCount = 1)
        vm.selectLeg(MultisportLeg.RUN)
        vm.addProduct(gel)
        vm.selectLeg(MultisportLeg.BIKE)

        val state = vm.state.value
        assertTrue(state.lines.isEmpty())
        assertTrue(state.hasUnsavedChanges)
        // « Enregistrer le plan » actif même si un seul segment est composé.
        assertTrue(state.canSave)
    }

    @Test
    fun `propose touches only the displayed segment and the run deducts the gels planned for the bike`() {
        val gel = gel(stock = 2.0)
        water()
        val vm = viewModel(triathlon())
        ready(vm, libraryCount = 2)

        vm.propose()
        val bike = awaitValue { vm.state.value.takeIf { it.lines.isNotEmpty() } }
        assertEquals("le vélo prend tout le stock suivi", 2.0, bike.quantityOf(gel), 0.0)
        assertTrue(bike.segment(MultisportLeg.RUN).lines.isEmpty())

        vm.selectLeg(MultisportLeg.RUN)
        vm.propose()
        val run = vm.state.value
        // Sans la déduction, la course (≈ 21 g de glucides, un gel de 20 g) aurait reçu un gel de plus que le stock.
        assertEquals(0.0, run.quantityOf(gel), 0.0)
        assertEquals(2.0, run.segment(MultisportLeg.BIKE).lines.first { it.productId == gel.id }.quantity, 0.0)
    }

    @Test
    fun `without the bike plan, the run may use the tracked gel`() {
        val gel = gel(stock = 2.0)
        water()
        val vm = viewModel(triathlon())
        ready(vm, libraryCount = 2)
        vm.selectLeg(MultisportLeg.RUN)
        vm.propose()
        assertTrue(vm.state.value.quantityOf(gel) > 0.0)
    }

    @Test
    fun `save writes both segments with their position, and reopened each product is back in its segment`() {
        val gel = gel()
        val water = water()
        val id = triathlon()
        val vm = viewModel(id)
        ready(vm, libraryCount = 2)
        repeat(3) { vm.addProduct(gel) }
        vm.addProduct(water)
        vm.selectLeg(MultisportLeg.RUN)
        vm.addProduct(gel)

        vm.savePlan()
        awaitValue { vm.state.value.message?.takeIf { it == FuelingMessage.PLAN_SAVED } }
        assertFalse(vm.state.value.hasUnsavedChanges)
        val items = runBlocking { sessions.details(id).first() }!!.items
        assertEquals(
            setOf(
                Triple(gel.id, 3.0, MultisportLeg.BIKE.position),
                Triple(water.id, 0.5, MultisportLeg.BIKE.position),
                Triple(gel.id, 1.0, MultisportLeg.RUN.position)
            ),
            items.map { Triple(it.productId, it.quantity, it.segmentPosition) }.toSet()
        )

        val again = ready(viewModel(id), libraryCount = 2)
        assertEquals(MultisportLeg.BIKE, again.selectedLeg)
        assertEquals(3.0, again.quantityOf(gel), 0.0)
        assertEquals(0.5, again.quantityOf(water), 0.0)
        assertEquals(
            listOf(PlanItem.keyOf(gel) to 1.0),
            again.segment(MultisportLeg.RUN).lines.map { it.key to it.quantity }
        )
        assertFalse(again.hasUnsavedChanges)
    }

    @Test
    fun `save with only the bike composed`() {
        val gel = gel()
        val id = triathlon()
        val vm = viewModel(id)
        ready(vm, libraryCount = 1)
        vm.addProduct(gel)
        assertTrue(vm.state.value.canSave)

        vm.savePlan()
        awaitValue { vm.state.value.message?.takeIf { it == FuelingMessage.PLAN_SAVED } }
        val items = runBlocking { sessions.details(id).first() }!!.items
        assertEquals(listOf(MultisportLeg.BIKE.position), items.map { it.segmentPosition })
    }

    @Test
    fun `templates act on the displayed segment, with its sport and duration`() {
        val gel = gel()
        val id = triathlon()
        val vm = viewModel(id)
        ready(vm, libraryCount = 1)
        vm.addProduct(gel)
        vm.selectLeg(MultisportLeg.RUN)
        vm.addProduct(gel)
        vm.addProduct(gel)
        vm.saveTemplate("Course du M")
        val template = awaitValue { vm.state.value.templates.firstOrNull() }
        val runMinutes = vm.state.value.segment(MultisportLeg.RUN).durationMinutes.roundToInt()
        assertEquals(Sport.RUNNING, template.template.sport)
        assertEquals(runMinutes, template.template.durationMin)
        assertEquals(listOf(gel.id to 2.0), template.items.map { it.productId to it.quantity })

        vm.selectLeg(MultisportLeg.BIKE)
        vm.applyTemplate(template)
        val state = vm.state.value
        assertEquals(2.0, state.quantityOf(gel), 0.0)
        // La course garde sa saisie.
        assertEquals(2.0, state.segment(MultisportLeg.RUN).lines.single().quantity, 0.0)
    }

    @Test
    fun `the displayed segment and both plans survive process death`() {
        val gel = gel()
        val handle = SavedStateHandle()
        val id = triathlon()
        val vm = viewModel(id, handle)
        ready(vm, libraryCount = 1)
        vm.addProduct(gel)
        vm.selectLeg(MultisportLeg.RUN)
        vm.addProduct(gel)
        vm.addProduct(gel)

        val restored = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
        val again = ready(viewModel(id, restored), libraryCount = 1)
        assertEquals(MultisportLeg.RUN, again.selectedLeg)
        assertEquals(2.0, again.quantityOf(gel), 0.0)
        assertEquals(1.0, again.segment(MultisportLeg.BIKE).lines.single().quantity, 0.0)
        assertTrue(again.hasUnsavedChanges)
    }

    @Test
    fun `S - the run has no carbs, its water stays, nothing to compose`() {
        val vm = viewModel(triathlon(TriathlonPreset.SPRINT))
        val state = ready(vm)
        val run = state.segment(MultisportLeg.RUN)
        assertTrue(run.nothingToCompose)
        assertEquals(SegmentStatus.NO_CARBS, run.status)
        assertTrue(run.waterTotalMl > 0.0)
        // Ouverture sur le premier segment à composer : le vélo.
        assertEquals(MultisportLeg.BIKE, state.selectedLeg)
        assertFalse(state.canSave)
    }

    @Test
    fun `opening - first segment to compose, otherwise the bike`() {
        val nothing = SegmentFueling(MultisportLeg.BIKE, CompositionTargets(1.0, 0.0))
        val toCompose = SegmentFueling(MultisportLeg.RUN, CompositionTargets(1.0, 60.0))
        assertEquals(SegmentStatus.NOTHING, nothing.status)
        assertEquals(MultisportLeg.RUN, openingLeg(listOf(nothing, toCompose)))

        // Vélo dans la cible, course sans glucides : rien « À composer », ouverture sur le vélo.
        val targets = CompositionTargets(1.0, 60.0)
        val evaluation = (
            PlanComposer().evaluate(listOf(PlanLine(FuelItem("p1", 60.0), 1.0)), targets) as
                EngineResult.Success
            ).value
        val gel = PlanItem.of(ProductEntity(id = 1, name = "Gel", type = ProductType.GEL, carbsG = 60.0), 1.0)
        val inTarget = SegmentFueling(
            MultisportLeg.BIKE,
            targets,
            lines = listOf(gel),
            evaluation = evaluation
        )
        assertEquals(SegmentStatus.IN_TARGET, inTarget.status)
        val runNothing = SegmentFueling(MultisportLeg.RUN, CompositionTargets(0.5, 0.0))
        assertEquals(MultisportLeg.BIKE, openingLeg(listOf(inTarget, runNothing)))
    }
}
