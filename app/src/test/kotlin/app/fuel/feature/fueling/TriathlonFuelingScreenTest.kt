package app.fuel.feature.fueling

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionFormat as StoredSessionFormat
import app.fuel.data.model.SessionStatus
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
import app.fuel.engine.Sport
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.GaugeStatus
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.feature.session.SessionFormat
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.waitFor
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.theme.FuelTheme
import kotlin.math.roundToLong
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 085-d2 (maquette 085 § 3) : écran « Composer le ravito » d'un triathlon, Compose sur Robolectric : sélecteur
 * Vélo · bidon / Course · flasque (≥ 64 dp, état couleur + icône + mot), phrase « Ce que tu emportes… », segment sans
 * glucides, « Horaires » une fois le plan enregistré (085-d3), dialogue des changements non enregistrés.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TriathlonFuelingScreenTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val viewModels = ViewModelTracker()
    private val host = SessionForm(sport = Sport.CYCLING, startTimeText = "08:00")
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private fun duration(minutes: Double) =
        SessionFormat.duration(RuntimeEnvironment.getApplication().resources, minutes)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun triathlon(preset: TriathlonPreset): Long {
        val request = TriathlonForm().withFormat(preset, hasFtp = false).toRequest(host, UserProfile())!!
        val calculation = (MultisportCalculator().calculate(request) as MultisportOutcome.Success).calculation
        return runBlocking {
            sessions.createMultisport(
                calculation.toSessionEntity(0L, WeatherSource.NONE),
                calculation.toSegments(emptyMap())
            )
        }
    }

    private fun show(id: Long, onSchedule: () -> Unit = {}, onExit: () -> Unit = {}): FuelingViewModel {
        val vm = viewModels.track(
            FuelingViewModel(id, sessions, products, PlanTemplateRepository(db.planTemplateDao()), SavedStateHandle())
        )
        composeRule.setContent {
            FuelTheme { FuelingRoute(vm, onExit = onExit, onSchedule = onSchedule) }
        }
        composeRule.waitFor { vm.state.value.selectedLeg != null && vm.state.value.evaluation != null }
        return vm
    }

    private fun option(label: Int, container: Int, status: Int) =
        hasContentDescription("${text(label)}, ${text(container)}, ${text(status)}")

    @Test
    fun `selector - bike bottle and run flask, 64 dp, state pill, the run shows its own targets`() {
        val vm = show(triathlon(TriathlonPreset.STANDARD))
        val bike =
            option(
                R.string.fueling_tri_segment_bike,
                R.string.container_bottle_name,
                R.string.fueling_tri_to_compose_pill
            )
        val run =
            option(
                R.string.fueling_tri_segment_run,
                R.string.container_flask_name,
                R.string.fueling_tri_to_compose_pill
            )

        composeRule.onNode(bike).assertIsSelected().assertHeightIsAtLeast(64.dp)
        composeRule.onNode(run).assertIsNotSelected().assertHeightIsAtLeast(64.dp)
        composeRule.onAllNodesWithText(text(R.string.fueling_tri_to_compose_pill), useUnmergedTree = true)
            .assertCountEquals(2)
        val bikeMinutes = vm.state.value.selectedSegment!!.durationMinutes
        composeRule.onNodeWithText(text(R.string.fueling_tri_carry_bike, duration(bikeMinutes))).assertIsDisplayed()
        // Aucune natation dans le sélecteur.
        composeRule.onAllNodesWithText(text(R.string.session_tri_swim)).assertCountEquals(0)

        composeRule.onNode(run).performClick()
        composeRule.waitFor { vm.state.value.selectedLeg == MultisportLeg.RUN }
        composeRule.onNode(run).assertIsSelected()
        val runMinutes = vm.state.value.selectedSegment!!.durationMinutes
        composeRule.onNodeWithText(text(R.string.fueling_tri_carry_run, duration(runMinutes))).assertIsDisplayed()
    }

    @Test
    fun `S - the run has no carbs, its water is given, pill Pas de glucides`() {
        val vm = show(triathlon(TriathlonPreset.SPRINT))
        val run =
            option(R.string.fueling_tri_segment_run, R.string.container_flask_name, R.string.fueling_tri_no_carbs_pill)
        composeRule.onNode(run).performClick()
        composeRule.waitFor { vm.state.value.selectedLeg == MultisportLeg.RUN }

        val water = vm.state.value.selectedSegment!!.waterTotalMl.roundToLong().toDouble()
        composeRule.onNodeWithText(
            text(R.string.fueling_tri_run_nothing, SessionFormat.number(water))
        ).assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.fueling_tri_run_nothing_at_all)).assertCountEquals(0)
        // Rien à composer : ni jauges, ni « Proposer un plan ».
        composeRule.onAllNodesWithText(text(R.string.fueling_gauges)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.fueling_propose)).assertCountEquals(0)
    }

    @Test
    fun `segment without water nor sodium - Rien a emporter and pill Rien a prendre`() {
        val session = SessionEntity(
            sport = Sport.CYCLING,
            plannedStartAt = 0L,
            durationMin = 60,
            intensityMode = IntensityMode.RPE,
            status = SessionStatus.PLANNED,
            inputsJson = "{}",
            engineVersion = 10,
            paramsJson = "{}",
            targetCarbsGph = 40.0,
            targetCarbsTotalG = 40.0,
            targetWaterMlph = 0.0,
            targetSodiumMgph = 0.0,
            calcDetailsJson = "{}",
            format = StoredSessionFormat.MULTISPORT
        )
        val bike = SegmentFueling(MultisportLeg.BIKE, CompositionTargets(1.0, 60.0))
        val run = SegmentFueling(MultisportLeg.RUN, CompositionTargets(0.5, 0.0))
        val state = FuelingUiState(
            loading = false,
            session = session,
            segments = listOf(bike, run)
        ).showing(MultisportLeg.RUN)
        composeRule.setContent {
            FuelTheme {
                FuelingContent(
                    state = state,
                    onBack = {},
                    onPropose = {},
                    onAdjust = { _, _ -> },
                    onAddProduct = {},
                    onSave = {},
                    onSaveTemplate = {},
                    onApplyTemplate = {},
                    onMessageShown = {}
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.fueling_tri_run_nothing_at_all)).assertIsDisplayed()
        composeRule.onNode(
            option(R.string.fueling_tri_segment_run, R.string.container_flask_name, R.string.fueling_tri_nothing_pill)
        ).assertIsSelected()
    }

    @Test
    fun `saved plan - Horaires offered (085-d3), and leaving with an unsaved change on the other segment asks`() {
        val gel = runBlocking {
            products.get(
                products.add(ProductEntity(name = "Gel tri", type = ProductType.GEL, carbsG = 25.0, isFavorite = true))
            )!!
        }
        var scheduled = false
        var exited = false
        val vm =
            show(triathlon(TriathlonPreset.STANDARD), onSchedule = { scheduled = true }, onExit = { exited = true })
        composeRule.waitFor { vm.state.value.library.any { it.id == gel.id } }
        composeRule.runOnIdle { vm.addProduct(gel) }
        composeRule.runOnIdle { vm.savePlan() }
        composeRule.waitFor { !vm.state.value.hasUnsavedChanges && !vm.state.value.saving }
        // Ticket 085-d3 : « Horaires des prises » une fois le plan enregistré, comme pour une séance simple.
        composeRule.onNodeWithText(text(R.string.fueling_open_schedule)).performClick()
        assertEquals(true, scheduled)

        // Changement non enregistré sur la course, puis retour au vélo et sortie : dialogue existant.
        composeRule.runOnIdle {
            vm.selectLeg(MultisportLeg.RUN)
            vm.addProduct(gel)
            vm.selectLeg(MultisportLeg.BIKE)
        }
        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.fueling_unsaved_title)).assertIsDisplayed()
        assertEquals(false, exited)
    }

    @Test
    fun `BUG-217 - saved plan out of target - pill Hors de la cible, A composer only for the empty segment`() {
        val gel = runBlocking {
            products.get(
                products.add(ProductEntity(name = "Gel tri", type = ProductType.GEL, carbsG = 25.0, isFavorite = true))
            )!!
        }
        val vm = show(triathlon(TriathlonPreset.STANDARD))
        composeRule.waitFor { vm.state.value.library.any { it.id == gel.id } }
        composeRule.runOnIdle { vm.addProduct(gel) }
        composeRule.runOnIdle { vm.savePlan() }
        composeRule.waitFor { !vm.state.value.hasUnsavedChanges && !vm.state.value.saving }
        composeRule.onNodeWithText(text(R.string.fueling_open_schedule)).assertExists()
        composeRule.onNode(
            option(
                R.string.fueling_tri_segment_bike,
                R.string.container_bottle_name,
                R.string.fueling_tri_off_target_pill
            )
        ).assertIsSelected()
        composeRule.onNode(
            option(
                R.string.fueling_tri_segment_run,
                R.string.container_flask_name,
                R.string.fueling_tri_to_compose_pill
            )
        ).assertExists()
        composeRule.onAllNodesWithText(text(R.string.fueling_tri_to_compose_pill), useUnmergedTree = true)
            .assertCountEquals(1)
    }

    /**
     * Recette PO du BUG-217 (QA) : sur le segment affiché « Hors de la cible », chaque jauge hors de la cible dit dans
     * quel sens et de combien (« Manque … » / « … de trop »), sinon la pastille jaune ne dit pas quoi regarder.
     */
    @Test
    fun `QA BUG-217 - off-target segment - each off-target gauge says direction and amount`() {
        val gel = runBlocking {
            products.get(
                products.add(ProductEntity(name = "Gel tri", type = ProductType.GEL, carbsG = 25.0, isFavorite = true))
            )!!
        }
        val vm = show(triathlon(TriathlonPreset.STANDARD))
        composeRule.waitFor { vm.state.value.library.any { it.id == gel.id } }
        composeRule.runOnIdle { vm.addProduct(gel) }
        composeRule.waitFor { vm.state.value.lines.isNotEmpty() && vm.state.value.evaluation != null }
        val state = vm.state.value
        assertEquals(SegmentStatus.OFF_TARGET, state.selectedSegment!!.status)
        val offTarget = state.evaluation!!.gauges.filter {
            it.status == GaugeStatus.BELOW ||
                it.status == GaugeStatus.ABOVE
        }
        assertEquals(true, offTarget.isNotEmpty())
        offTarget.forEach { gauge ->
            val display = FuelingGaugeModel.display(gauge, state.parameters.composition, planEmpty = false)
            val unit = text(
                when (gauge.nutrient) {
                    Nutrient.CARBS -> R.string.fueling_j_unit_g
                    Nutrient.WATER -> R.string.fueling_j_unit_ml
                    Nutrient.SODIUM -> R.string.fueling_j_unit_mg
                }
            )
            val expectedPhrase = when (display.phrase) {
                GaugePhrase.MISSING -> R.string.fueling_j_gauge_missing
                GaugePhrase.EXCESS -> R.string.fueling_j_gauge_excess
                else -> error("${gauge.nutrient} hors de la cible sans écart chiffré : ${display.phrase}")
            }
            val phrase = text(expectedPhrase, NutrientKit.widenThousands(display.gap!!), unit)
            composeRule.onAllNodes(hasContentDescription(phrase, substring = true), useUnmergedTree = true)
                .fetchSemanticsNodes().let { assertEquals(phrase, true, it.isNotEmpty()) }
        }
    }

    @Test
    fun `BUG-220 - Proposer un plan on the bike, switch, back, Quitter - nothing saved, both still A composer`() {
        val gel = runBlocking {
            products.get(
                products.add(ProductEntity(name = "Gel tri", type = ProductType.GEL, carbsG = 25.0, isFavorite = true))
            )!!
        }
        var exited = false
        val id = triathlon(TriathlonPreset.FULL)
        val vm = show(id, onExit = { exited = true })
        composeRule.waitFor { vm.state.value.library.any { it.id == gel.id } }
        composeRule.onNodeWithText(text(R.string.fueling_propose)).performScrollTo().performClick()
        composeRule.waitFor { vm.state.value.lines.isNotEmpty() }
        val run =
            option(
                R.string.fueling_tri_segment_run,
                R.string.container_flask_name,
                R.string.fueling_tri_to_compose_pill
            )
        composeRule.onNode(run).performClick()
        composeRule.waitFor { vm.state.value.selectedLeg == MultisportLeg.RUN }
        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.fueling_unsaved_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.fueling_unsaved_discard)).performClick()
        assertEquals(true, exited)

        composeRule.runOnIdle { assertEquals(emptyList<Any>(), runBlocking { sessions.details(id).first() }!!.items) }
        val reopened = viewModels.track(
            FuelingViewModel(id, sessions, products, PlanTemplateRepository(db.planTemplateDao()), SavedStateHandle())
        )
        composeRule.waitFor { !reopened.state.value.loading && reopened.state.value.evaluation != null }
        val state = reopened.state.value
        assertEquals(false, state.hasSavedPlan)
        assertEquals(
            listOf(SegmentStatus.TO_COMPOSE, SegmentStatus.TO_COMPOSE),
            state.synced().segments.map { it.status }
        )
    }
}
