package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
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
import app.fuel.domain.SessionForm
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.toSegments
import app.fuel.domain.toSessionEntity
import app.fuel.engine.EngineParameters
import app.fuel.engine.Sport
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.ProposalIssue
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * BUG-217, BUG-218 et BUG-220 : « Composer le ravito » d'un triathlon sur une vraie base (Room en mémoire) — pastilles
 * des segments après enregistrement, plafond cité par la raison « Glucides hors de la cible », et rien d'écrit sans
 * « Enregistrer le plan ».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TriathlonFuelingDefectsTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private val host = SessionForm(sport = Sport.CYCLING, startTimeText = "08:00")
    private val resources = RuntimeEnvironment.getApplication().resources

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

    private fun triathlon(
        preset: TriathlonPreset = TriathlonPreset.STANDARD,
        profile: UserProfile = UserProfile()
    ): Long {
        val request = TriathlonForm().withFormat(preset, hasFtp = false).toRequest(host, profile)!!
        val calculation = (MultisportCalculator().calculate(request) as MultisportOutcome.Success).calculation
        return runBlocking {
            sessions.createMultisport(
                calculation.toSessionEntity(0L, WeatherSource.NONE),
                calculation.toSegments(emptyMap())
            )
        }
    }

    private fun add(product: ProductEntity): ProductEntity = runBlocking { products.get(products.add(product))!! }

    private fun favorites() = listOf(
        add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0, sodiumMg = 50.0, isFavorite = true)),
        add(
            ProductEntity(
                name = "Boisson",
                type = ProductType.DRINK,
                carbsG = 40.0,
                sodiumMg = 300.0,
                volumeMl = 500.0,
                isFavorite = true
            )
        ),
        add(ProductEntity(name = "Eau", type = ProductType.DRINK, carbsG = 0.0, volumeMl = 500.0, isFavorite = true)),
        add(
            ProductEntity(
                name = "Sel",
                type = ProductType.SALT_TABLET,
                carbsG = 0.0,
                sodiumMg = 200.0,
                isFavorite = true
            )
        )
    )

    private fun viewModel(id: Long) =
        viewModels.track(FuelingViewModel(id, sessions, products, templates, SavedStateHandle()))

    private fun ready(vm: FuelingViewModel, libraryCount: Int): FuelingUiState = awaitValue {
        vm.state.value.takeIf {
            !it.loading && it.selectedLeg != null && it.evaluation != null &&
                it.library.count { p -> !p.isBuiltIn } >= libraryCount
        }
    }

    private fun save(vm: FuelingViewModel) {
        vm.savePlan()
        awaitValue { vm.state.value.message?.takeIf { it == FuelingMessage.PLAN_SAVED } }
        vm.onMessageShown()
    }

    private fun FuelingUiState.status(leg: MultisportLeg) = synced().segments.first { it.leg == leg }.status

    @Test
    fun `BUG-217 - run then bike composed and saved, out of target - pills say Hors de la cible, not A composer`() {
        val all = favorites()
        val id = triathlon()
        val vm = viewModel(id)
        ready(vm, libraryCount = all.size)
        // Parcours du porteur : la course d'abord (« Proposer un plan », « Enregistrer »), puis le vélo.
        vm.selectLeg(MultisportLeg.RUN)
        vm.propose()
        save(vm)
        vm.selectLeg(MultisportLeg.BIKE)
        vm.propose()
        save(vm)

        val state = vm.state.value
        assertTrue(state.hasSavedPlan)
        assertFalse(state.hasUnsavedChanges)
        // Avec ces favoris, la proposition dépasse l'eau (pas de 250 mL) : composé et enregistré, mais hors de la cible.
        assertEquals(SegmentStatus.OFF_TARGET, state.status(MultisportLeg.BIKE))
        assertEquals(SegmentStatus.OFF_TARGET, state.status(MultisportLeg.RUN))
        // Même état à la réouverture.
        val again = ready(viewModel(id), libraryCount = all.size)
        assertEquals(SegmentStatus.OFF_TARGET, again.status(MultisportLeg.BIKE))
        assertEquals(SegmentStatus.OFF_TARGET, again.status(MultisportLeg.RUN))
    }

    @Test
    fun `BUG-217 - statuses - empty A composer, composed off target Hors de la cible, opening unchanged`() {
        val gel = add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0, isFavorite = true))
        val vm = viewModel(triathlon())
        val opened = ready(vm, libraryCount = 1)
        assertEquals(SegmentStatus.TO_COMPOSE, opened.status(MultisportLeg.BIKE))
        assertEquals(SegmentStatus.TO_COMPOSE, opened.status(MultisportLeg.RUN))

        // Un seul gel sur le vélo : plan composé, glucides sous la cible.
        vm.addProduct(gel)
        assertEquals(SegmentStatus.OFF_TARGET, vm.state.value.status(MultisportLeg.BIKE))
        assertEquals(SegmentStatus.TO_COMPOSE, vm.state.value.status(MultisportLeg.RUN))
        // Ouverture : un segment hors de la cible compte comme avant (premier à reprendre).
        val bike = vm.state.value.synced().segments.first { it.leg == MultisportLeg.BIKE }
        val inTarget = SegmentFueling(MultisportLeg.RUN, CompositionTargets(1.0, 0.0))
        assertEquals(MultisportLeg.BIKE, openingLeg(listOf(bike, inTarget)))
        vm.reset()
        assertEquals(SegmentStatus.TO_COMPOSE, vm.state.value.status(MultisportLeg.BIKE))
    }

    @Test
    fun `BUG-218 - run of a triathlon - the reason quotes the run cap (60 g per h), not 120`() {
        // Une seule unité énorme : la course (≈ 50 g) ne peut pas tomber dans ± 10 %.
        add(ProductEntity(name = "Barre XXL", type = ProductType.BAR, carbsG = 100.0, isFavorite = true))
        val vm = viewModel(triathlon())
        ready(vm, libraryCount = 1)
        vm.selectLeg(MultisportLeg.RUN)
        vm.propose()

        val state = vm.state.value
        assertTrue(state.issues.toString(), ProposalIssue.CARB_TARGET_NOT_REACHED in state.issues)
        val runCap = EngineParameters.DEFAULT.multisport.runCarbCapGramsPerHour
        assertEquals(runCap, state.issueCarbsCapGramsPerHour!!, 1e-9)
        assertEquals(
            resources.getString(R.string.proposal_issue_carb_target_not_reached, "60"),
            ProposalIssue.CARB_TARGET_NOT_REACHED.text(resources, state.parameters, state.issueCarbsCapGramsPerHour)
        )
        // Le vélo cite son propre plafond, jamais au-dessus de 120 g/h.
        vm.selectLeg(MultisportLeg.BIKE)
        val bikeCap = vm.state.value.issueCarbsCapGramsPerHour!!
        assertTrue(bikeCap <= EngineParameters.DEFAULT.composition.carbsSoftCapGramsPerHour)
        assertEquals(minOf(120.0, vm.state.value.targets!!.sessionCarbsSoftCapGramsPerHour!!), bikeCap, 1e-9)
    }

    /** QA : intestin entraîné, la course cite son plafond relevé (90 g/h), le vélo jamais plus de 120 g/h. */
    @Test
    fun `QA BUG-218 - trained gut - the run reason quotes 90 g per h`() {
        add(ProductEntity(name = "Barre XXL", type = ProductType.BAR, carbsG = 100.0, isFavorite = true))
        val vm = viewModel(triathlon(TriathlonPreset.STANDARD, UserProfile(trainedGut = true)))
        ready(vm, libraryCount = 1)
        vm.selectLeg(MultisportLeg.RUN)
        vm.propose()

        val state = vm.state.value
        assertTrue(state.issues.toString(), ProposalIssue.CARB_TARGET_NOT_REACHED in state.issues)
        val trainedRunCap = EngineParameters.DEFAULT.multisport.trainedGutRunCarbCapGramsPerHour
        assertEquals(90.0, trainedRunCap, 1e-9)
        assertEquals(trainedRunCap, state.issueCarbsCapGramsPerHour!!, 1e-9)
        assertEquals(
            resources.getString(R.string.proposal_issue_carb_target_not_reached, "90"),
            ProposalIssue.CARB_TARGET_NOT_REACHED.text(resources, state.parameters, state.issueCarbsCapGramsPerHour)
        )
        vm.selectLeg(MultisportLeg.BIKE)
        assertTrue(
            vm.state.value.issueCarbsCapGramsPerHour!! <= EngineParameters.DEFAULT.composition.carbsSoftCapGramsPerHour
        )
    }

    @Test
    fun `BUG-218 - single session unchanged - 120 g per h, and ABOVE_SOFT_CAP keeps 120`() {
        val single = FuelingUiState(loading = false)
        assertNull(single.issueCarbsCapGramsPerHour)
        assertEquals(
            resources.getString(R.string.proposal_issue_carb_target_not_reached, "120"),
            ProposalIssue.CARB_TARGET_NOT_REACHED.text(resources, EngineParameters.DEFAULT, null)
        )
        assertEquals(
            listOf("120"),
            ProposalIssue.CARB_TARGET_ABOVE_SOFT_CAP.formatArgs(EngineParameters.DEFAULT, carbsCapGramsPerHour = 60.0)
        )
    }

    @Test
    fun `BUG-220 - propose on the bike, switch segments, leave without saving - nothing written`() {
        val all = favorites()
        val id = triathlon(TriathlonPreset.FULL)
        val vm = viewModel(id)
        ready(vm, libraryCount = all.size)
        vm.propose()
        vm.selectLeg(MultisportLeg.RUN)
        vm.selectLeg(MultisportLeg.BIKE)
        assertTrue(vm.state.value.hasUnsavedChanges)
        assertTrue(vm.state.value.lines.isNotEmpty())
        // La course n'a jamais été touchée : rien de proposé pour elle.
        assertTrue(vm.state.value.synced().segments.first { it.leg == MultisportLeg.RUN }.lines.isEmpty())
        // « Quitter » : l'écran sort sans appeler `savePlan` ; le ViewModel est détruit avec l'entrée de navigation.
        viewModels.stopAll()

        assertTrue(runBlocking { sessions.details(id).first() }!!.items.isEmpty())
        val again = ready(viewModel(id), libraryCount = all.size)
        assertFalse(again.hasSavedPlan)
        assertEquals(SegmentStatus.TO_COMPOSE, again.status(MultisportLeg.BIKE))
        assertEquals(SegmentStatus.TO_COMPOSE, again.status(MultisportLeg.RUN))
    }
}
