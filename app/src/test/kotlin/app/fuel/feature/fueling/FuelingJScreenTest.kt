package app.fuel.feature.fueling

import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.Sport
import app.fuel.engine.composition.Nutrient
import app.fuel.feature.session.SessionFormat
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.ownCopiesOfModels
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 066 : écran « Composer le ravito » de la direction J (jauges en forme, compteur, bouton géant). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp")
class FuelingJScreenTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var db: FuelDatabase
    private lateinit var viewModel: FuelingViewModel
    private val viewModels = ViewModelTracker()

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        val sessions = SessionRepository(db.sessionDao())
        val products = ProductRepository(db.productDao())
        runBlocking { products.ownCopiesOfModels() }
        val request = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val sessionId = runBlocking { sessions.create(calculation.toSessionEntity(0L, WeatherSource.NONE)) }
        viewModel = viewModels.track(
            FuelingViewModel(
                sessionId,
                sessions,
                products,
                PlanTemplateRepository(db.planTemplateDao()),
                SavedStateHandle()
            )
        )
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun show() {
        composeRule.setContent { FuelTheme { FuelingRoute(viewModel, onExit = {}) } }
        composeRule.waitFor {
            viewModel.state.value.evaluation != null && viewModel.state.value.ownProducts.isNotEmpty()
        }
    }

    private fun addGel() {
        val gel = viewModel.state.value.ownProducts.first { it.type == ProductType.GEL }
        composeRule.runOnIdle { viewModel.addProduct(gel) }
        composeRule.waitFor { viewModel.state.value.lines.isNotEmpty() }
    }

    @Test
    fun `empty plan shows the empty state and each gauge says what is missing (CA1, CA6)`() {
        show()
        composeRule.onNodeWithText(text(R.string.fueling_j_plan_empty)).performScrollTo().assertIsDisplayed()
        val carbs = viewModel.state.value.evaluation!!.gauge(Nutrient.CARBS)!!.targetTotal
        val missing = text(R.string.fueling_j_gauge_missing, SessionFormat.number(carbs), "g")
        composeRule.onNode(
            hasContentDescription(text(R.string.gauge_carbs) + ", 0\u00A0g sur", substring = true) and
                hasContentDescription(missing, substring = true)
        ).assertIsDisplayed()
    }

    @Test
    fun `stepper buttons keep their descriptions, are 48 dp and update the gauges (CA2, CA4)`() {
        show()
        addGel()
        val minus = composeRule.onNodeWithContentDescription(text(R.string.fueling_decrease, "Gel 25 g"))
        val plus = composeRule.onNodeWithContentDescription(text(R.string.fueling_increase, "Gel 25 g"))
        listOf(minus, plus).forEach {
            it.performScrollTo().assertWidthIsAtLeast(FuelDimens.minTouchTarget)
                .assertHeightIsAtLeast(FuelDimens.minTouchTarget)
        }
        plus.performClick()
        composeRule.waitFor { viewModel.state.value.lines.single().quantity == 2.0 }
        composeRule.onNode(hasContentDescription(text(R.string.gauge_carbs) + ", 50\u00A0g sur", substring = true))
            .assertIsDisplayed()
    }

    @Test
    fun `gauges and save button stay visible while the plan scrolls`() {
        show()
        addGel()
        composeRule.onNodeWithText(text(R.string.fueling_add_title)).performScrollTo()
        composeRule.onNodeWithText(text(R.string.fueling_gauges)).assertIsDisplayed()
        composeRule.onNode(hasContentDescription(text(R.string.gauge_water) + ",", substring = true))
            .assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.fueling_save)).assertIsDisplayed().assertIsEnabled()
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent the gauges are in lines and scroll with the plan (CA5)`() {
        show()
        composeRule.onNodeWithText(text(R.string.fueling_gauges)).performScrollTo().assertIsDisplayed()
        val gauges = listOf(R.string.gauge_carbs, R.string.gauge_water, R.string.gauge_sodium).map {
            composeRule.onNode(hasContentDescription(text(it) + ",", substring = true))
        }
        // BUG-198 : « en lignes » vérifié, pas seulement la présence. Ici la jauge en ligne ne remplit pas la largeur
        // (forme puis texte, ≈ 234 dp mesurés), d'où pas de seuil « ≥ 300 dp » comme `HistoryJScreensTest` CA7 :
        // chaque jauge est plus large que haute (forme à côté du texte ; la jauge compacte est une colonne de
        // 100 dp de large, plus haute que large) et les trois sont l'une sous l'autre.
        gauges.forEach { it.performScrollTo().assertIsDisplayed() }
        // Positions non rognées, relevées au même instant (sans défilement entre deux lectures).
        val boxes = gauges.map { gauge ->
            gauge.fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }
        }
        boxes.forEach { assertTrue("jauge pas en ligne : $it", it.width > it.height) }
        // Revue QA (vague 7) : chaque jauge reste entière dans la largeur de l'écran (`assertIsDisplayed` se contente
        // d'une partie visible).
        val screenWidth = composeRule.onRoot().fetchSemanticsNode().size.width
        boxes.forEach {
            assertTrue(
                "jauge hors écran : $it (écran $screenWidth px)",
                it.left >= 0f && it.right <= screenWidth
            )
        }
        boxes.zipWithNext().forEach { (above, below) ->
            assertTrue("jauges côte à côte : $boxes", above.bottom <= below.top)
        }
        composeRule.onNodeWithText(text(R.string.fueling_save)).assertIsDisplayed()
    }

    @Test
    fun `engine warnings are in a block under the plan with a reminder near the button`() {
        show()
        val drink = viewModel.state.value.ownProducts.first { it.type == ProductType.DRINK }
        composeRule.runOnIdle { repeat(16) { viewModel.addProduct(drink) } }
        composeRule.waitFor { viewModel.state.value.excessWarnings.isNotEmpty() }
        composeRule.onNodeWithText(text(R.string.fueling_warnings_count, 1).substringBefore("("), substring = true)
            .performScrollTo().assertIsDisplayed()
        val reminder = RuntimeEnvironment.getApplication().resources
            .getQuantityString(R.plurals.fueling_j_reminder_warnings, 2, 2).substringAfter("2 ")
        composeRule.onNodeWithText(reminder, substring = true).assertIsDisplayed()
    }
}
