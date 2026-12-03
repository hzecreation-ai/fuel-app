package app.fuel.feature.fueling

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.EngineResult
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.session.toSessionEntity
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.waitFor
import app.fuel.ui.components.ShownProductIcon
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 032, CA3 et CA4 : l'icône du produit est affichée dans la composition du ravito (liste « Ajouter » et
 * lignes du plan) et dans les horaires ; elle est copiée dans l'instantané de la séance.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductIconDisplayTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private val viewModels = ViewModelTracker()

    private fun badge(name: String, icon: ProductIcon) =
        hasContentDescription(name) and SemanticsMatcher.expectValue(ShownProductIcon, icon)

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

    @Test
    fun `the composition shows the product icon and the saved plan keeps it in the snapshot`() {
        runBlocking {
            products.add(
                ProductEntity(
                    name = "Pâte de fruit",
                    type = ProductType.OTHER,
                    carbsG = 20.0,
                    icon = ProductIcon.CANDY,
                    accent = ProductAccent.PLUM
                )
            )
        }
        val request = SessionRequest(Sport.RUNNING, IntensityMode.RPE, durationMinutes = 90.0, rpe = 6)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val sessionId = runBlocking { sessions.create(calculation.toSessionEntity(0L, WeatherSource.NONE)) }
        val viewModel = viewModels.track(
            FuelingViewModel(
                sessionId,
                sessions,
                products,
                PlanTemplateRepository(db.planTemplateDao()),
                SavedStateHandle()
            )
        )
        composeRule.setContent { FuelTheme { FuelingRoute(viewModel, onExit = {}) } }
        composeRule.waitFor { viewModel.state.value.ownProducts.isNotEmpty() }

        // Liste « Ajouter un produit » seule, puis aussi la ligne du plan.
        composeRule.onAllNodes(badge("Pâte de fruit", ProductIcon.CANDY), useUnmergedTree = true).assertCountEquals(1)
        viewModel.addProduct(viewModel.state.value.ownProducts.single())
        composeRule.waitFor { viewModel.state.value.lines.isNotEmpty() }
        composeRule.waitForIdle()
        composeRule.onAllNodes(badge("Pâte de fruit", ProductIcon.CANDY), useUnmergedTree = true).assertCountEquals(2)

        // CA4 : l'instantané enregistré dans la séance garde l'icône et l'accent.
        viewModel.savePlan()
        composeRule.waitFor { !viewModel.state.value.hasUnsavedChanges }
        val item = runBlocking { sessions.details(sessionId).first() }!!.items.single()
        val snapshot = ProductSnapshot.fromJson(item.productSnapshotJson)
        assertEquals(ProductIcon.CANDY, snapshot.icon)
        assertEquals(ProductAccent.PLUM, snapshot.accent)
    }

    @Test
    fun `each intake of the schedule shows the icon of its products`() {
        val coffee = PlanItem(
            "p1",
            1L,
            ProductSnapshot("Gel café", ProductType.GEL, carbsG = 25.0, iconName = ProductIcon.CAFFEINE.name),
            3.0
        )
        // Instantané plus ancien que le ticket 032 : icône du type.
        val old = PlanItem("p2", 2L, ProductSnapshot("Vieux bidon", ProductType.DRINK, 30.0, volumeMl = 500.0), 1.0)
        val schedule = (
            IntakeScheduler().schedule(
                listOf(coffee.line, old.line),
                90.0,
                mapOf("p1" to "Gel café", "p2" to "Vieux bidon"),
                20.0
            ) as EngineResult.Success
            ).value
        val state = ScheduleUiState(
            loading = false,
            session = SESSION,
            lines = listOf(coffee, old),
            schedule = schedule,
            editable = true,
            dirty = true
        )
        composeRule.setContent { FuelTheme { ScheduleContent(state, ScheduleActions()) } }
        // Ticket 030 : la frise est affichée par défaut ; la liste détaillée est derrière la bascule.
        composeRule.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.timeline_view_list))
            .performScrollTo().performClick()

        val coffeeIntakes = schedule.intakes.count { intake -> intake.portions.any { it.item.id == "p1" } }
        val drinkIntakes = schedule.intakes.count { intake -> intake.portions.any { it.item.id == "p2" } }
        assertTrue(coffeeIntakes > 0 && drinkIntakes > 0)
        composeRule.onAllNodes(badge("Gel café", ProductIcon.CAFFEINE), useUnmergedTree = true)
            .assertCountEquals(coffeeIntakes)
        composeRule.onAllNodes(badge("Vieux bidon", ProductIcon.BOTTLE), useUnmergedTree = true)
            .assertCountEquals(drinkIntakes)
    }

    private companion object {
        val SESSION = SessionEntity(
            id = 1,
            sport = Sport.CYCLING,
            plannedStartAt = 0L,
            durationMin = 90,
            intensityMode = IntensityMode.RPE,
            status = SessionStatus.PLANNED,
            inputsJson = "{}",
            engineVersion = 1,
            paramsJson = "{}",
            targetCarbsGph = 60.0,
            targetCarbsTotalG = 90.0,
            targetWaterMlph = 0.0,
            targetSodiumMgph = 0.0,
            calcDetailsJson = "{}"
        )
    }
}
