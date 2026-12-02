package app.fuel.feature.fueling

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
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
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.session.toSessionEntity
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.ownCopiesOfModels
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
 * QA du ticket 046 (« Proposer un plan » devient « Réinitialiser ») : proposer → réinitialiser → proposer à nouveau,
 * séance au plan enregistré (« Réinitialiser » d'emblée) réinitialisée puis quittée (confirmation) ou enregistrée (plan vide en base), rotation,
 * produit modifié (BUG-031), séance démarrée (rien d'enregistrable), cible tactile.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FuelingResetQaTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private lateinit var ownModels: Map<String, ProductEntity>
    private var sessionId = 0L
    private val viewModels = ViewModelTracker()

    private fun text(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        ownModels = runBlocking { products.ownCopiesOfModels() }
        val request = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        sessionId = runBlocking { sessions.create(calculation.toSessionEntity(0L, WeatherSource.NONE)) }
        runBlocking {
            products.setFavorite(ownModels.getValue(BuiltInProducts.KEY_GEL_25G).id, true)
            products.setFavorite(ownModels.getValue(BuiltInProducts.KEY_DRINK_500ML_60GPL).id, true)
        }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle()) = viewModels.track(
        FuelingViewModel(sessionId, sessions, products, PlanTemplateRepository(db.planTemplateDao()), handle)
    )

    private fun awaitReady(vm: FuelingViewModel) = composeRule.waitUntil(5_000) {
        val s = vm.state.value
        !s.loading && s.evaluation != null && s.library.count { it.isFavorite } == 2
    }

    private fun savedItems() = runBlocking { sessions.details(sessionId).first() }!!.items

    private fun gel() = ownModels.getValue(BuiltInProducts.KEY_GEL_25G)

    @Test
    fun `propose, reset, then propose again gives the same plan and the reset button back`() {
        val vm = viewModel()
        awaitReady(vm)
        vm.propose()
        val first = vm.state.value.lines
        val firstIssues = vm.state.value.issues
        assertTrue(first.isNotEmpty())
        assertTrue(vm.state.value.showReset)

        vm.reset()
        assertTrue(vm.state.value.lines.isEmpty())
        assertTrue(vm.state.value.issues.isEmpty())
        assertFalse(vm.state.value.showReset)
        assertFalse(vm.state.value.hasUnsavedChanges)

        vm.propose()
        assertEquals(first, vm.state.value.lines)
        assertEquals(firstIssues, vm.state.value.issues)
        assertTrue(vm.state.value.showReset)
        assertTrue(savedItems().isEmpty())
    }

    @Test
    fun `saved plan, reset, leave - the unsaved dialog shows and the session keeps its plan`() {
        runBlocking { sessions.replacePlan(sessionId, listOf(PlannedItem(gel(), 3.0)), emptyList()) }
        val vm = viewModel()
        var exited = 0
        composeRule.setContent { FuelTheme { FuelingRoute(vm, onExit = { exited++ }) } }
        awaitReady(vm)
        composeRule.waitUntil(5_000) { vm.state.value.savedLines.isNotEmpty() }

        // Plan enregistré rouvert : « Réinitialiser » d'emblée, plus de « Proposer un plan » (porteur, 30/11).
        assertTrue(vm.state.value.showReset)
        composeRule.onAllNodesWithText(text(R.string.fueling_propose)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.fueling_reset)).performScrollTo().performClick()
        composeRule.waitUntil(5_000) { vm.state.value.lines.isEmpty() }
        assertTrue(vm.state.value.hasUnsavedChanges)

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.fueling_unsaved_title)).assertIsDisplayed()
        assertEquals(0, exited)
        composeRule.onNodeWithText(text(R.string.fueling_unsaved_discard)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, exited)
        assertEquals(listOf(3.0), savedItems().map { it.quantity })
    }

    @Test
    fun `saved plan, reset, save - the session plan is empty in the database`() {
        runBlocking { sessions.replacePlan(sessionId, listOf(PlannedItem(gel(), 3.0)), emptyList()) }
        val vm = viewModel()
        var exited = 0
        composeRule.setContent { FuelTheme { FuelingRoute(vm, onExit = { exited++ }) } }
        awaitReady(vm)
        composeRule.waitUntil(5_000) { vm.state.value.savedLines.isNotEmpty() }

        // Plan enregistré rouvert : « Réinitialiser » d'emblée, plus de « Proposer un plan » (porteur, 30/11).
        assertTrue(vm.state.value.showReset)
        composeRule.onAllNodesWithText(text(R.string.fueling_propose)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.fueling_reset)).performScrollTo().performClick()
        composeRule.waitUntil(5_000) { vm.state.value.lines.isEmpty() }
        assertEquals(listOf(3.0), savedItems().map { it.quantity })

        composeRule.onNode(hasText(text(R.string.fueling_save)) and hasClickAction()).performClick()
        composeRule.waitUntil(5_000) { !vm.state.value.saving && vm.state.value.savedLines.isEmpty() }
        assertTrue(savedItems().isEmpty())
        assertFalse(vm.state.value.hasUnsavedChanges)

        // Plus rien à enregistrer : retour direct, sans confirmation.
        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(text(R.string.fueling_unsaved_title)).assertCountEquals(0)
        assertEquals(1, exited)
    }

    @Test
    fun `rotation keeps the reset button and its touch target`() {
        val vm = viewModel()
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { FuelingRoute(vm, onExit = {}) } }
        awaitReady(vm)
        composeRule.onNodeWithText(text(R.string.fueling_propose)).performScrollTo().performClick()
        composeRule.waitUntil(5_000) { vm.state.value.showReset }

        tester.emulateSavedInstanceStateRestore()

        composeRule.onNode(hasText(text(R.string.fueling_reset)) and hasClickAction())
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(text(R.string.fueling_reset_help)).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.fueling_propose)).assertCountEquals(0)
    }

    @Test
    fun `a product of the proposed plan changed meanwhile keeps the reset button (BUG-031)`() {
        val vm = viewModel()
        awaitReady(vm)
        vm.propose()
        val gelLine = vm.state.value.lines.first { it.productId == gel().id }
        val issues = vm.state.value.issues
        runBlocking { products.update(gel().copy(sodiumMg = 321.0)) }
        composeRule.waitUntil(5_000) {
            vm.state.value.lines.firstOrNull { it.key == gelLine.key }?.snapshot?.sodiumMg == 321.0
        }
        assertTrue(vm.state.value.showReset)
        assertEquals(issues, vm.state.value.issues)
    }

    @Test
    fun `a started session - reset changes nothing in the database and nothing can be saved`() {
        runBlocking {
            sessions.replacePlan(sessionId, listOf(PlannedItem(gel(), 3.0)), emptyList())
            sessions.updateStatus(sessionId, SessionStatus.RUNNING)
        }
        val vm = viewModel()
        awaitReady(vm)
        vm.propose()
        assertTrue(vm.state.value.showReset)
        vm.reset()
        assertTrue(vm.state.value.lines.isEmpty())
        assertFalse(vm.state.value.canSave)
        vm.savePlan()
        assertEquals(listOf(3.0), savedItems().map { it.quantity })
    }
}
