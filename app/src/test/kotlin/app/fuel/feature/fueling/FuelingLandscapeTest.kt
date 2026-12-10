package app.fuel.feature.fueling

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.Sport
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.TestScreens
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.ownCopiesOfModels
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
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
 * BUG-200 : « Composer le ravito » en fenêtre basse (téléphone en paysage, [TestScreens.PHONE_LANDSCAPE]). Avant la
 * correction, l'en-tête fixe (barre, titre, jauges) et l'action « Enregistrer » prenaient toute la hauteur : zone
 * défilante de 0 dp, plan et « Réinitialiser » inaccessibles. Sous 480 dp de haut, les jauges défilent avec le plan
 * (règle `FuelingGaugeModel.pinGauges`). Rendu `NATIVE` (défaut de la suite) ; écran fixé méthode par méthode.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FuelingLandscapeTest {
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
    private lateinit var vm: FuelingViewModel

    private fun text(id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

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
        // BUG-036 : coroutines arrêtées avant de fermer la base.
        viewModels.stopAll()
        db.close()
    }

    private fun show() {
        vm = viewModels.track(
            FuelingViewModel(
                sessionId,
                sessions,
                products,
                PlanTemplateRepository(db.planTemplateDao()),
                SavedStateHandle()
            )
        )
        composeRule.setContent { FuelTheme { FuelingRoute(vm, onExit = {}) } }
        composeRule.waitFor {
            val s = vm.state.value
            !s.loading && s.evaluation != null && s.library.count { it.isFavorite } == 2
        }
    }

    /** Bornes non rognées (`docs/tests.md` § 1.2). */
    private fun SemanticsNodeInteraction.unclipped(): Rect =
        fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }

    private fun rootHeight(): Int = composeRule.onRoot().fetchSemanticsNode().size.height

    private fun gauge(id: Int) = composeRule.onNode(hasContentDescription(text(id) + ",", substring = true))

    private val gauges = listOf(R.string.gauge_carbs, R.string.gauge_water, R.string.gauge_sodium)

    /** La zone qui défile a une vraie hauteur (0 dp avant la correction). */
    private fun assertScrollZoneAtLeast(minDp: Int) {
        val zone = composeRule.onNode(hasScrollAction())
        val heightDp = with(composeRule.density) { zone.fetchSemanticsNode().size.height.toDp() }
        assertTrue("zone défilante de $heightDp (au moins $minDp dp attendus)", heightDp >= minDp.dp)
    }

    /** « Enregistrer » visible et entier dans l'écran (bornes non rognées). */
    private fun assertSaveFullyOnScreen() {
        val save = composeRule.onNodeWithText(text(R.string.fueling_save)).assertIsDisplayed()
        val box = save.unclipped()
        assertTrue(
            "« Enregistrer » hors écran : $box (hauteur ${rootHeight()} px)",
            box.top >= 0f && box.bottom <= rootHeight()
        )
    }

    @Test
    @Config(qualifiers = TestScreens.PHONE_LANDSCAPE)
    fun `in landscape the plan, reset and products to add are reachable by scrolling (CA1)`() {
        show()
        assertScrollZoneAtLeast(MIN_SCROLL_ZONE_DP)
        assertSaveFullyOnScreen()

        composeRule.onNodeWithText(text(R.string.fueling_j_plan_empty)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.fueling_propose)).performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitFor { vm.state.value.showReset }

        // Une ligne du plan proposé : son bouton « + » atteint et cliqué.
        val line = vm.state.value.lines.first()
        val quantity = line.quantity
        composeRule.onNodeWithContentDescription(text(R.string.fueling_increase, line.snapshot.name))
            .performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitFor { vm.state.value.lines.first { it.key == line.key }.quantity > quantity }

        composeRule.onNode(hasText(text(R.string.fueling_reset)) and hasClickAction())
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitFor { vm.state.value.lines.isEmpty() }

        // Produit à ajouter, en bas de la liste.
        composeRule.onNodeWithContentDescription(text(R.string.fueling_add_product, "Gel 25 g"))
            .performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitFor { vm.state.value.lines.singleOrNull()?.quantity == 1.0 }
        assertSaveFullyOnScreen()
    }

    @Test
    @Config(qualifiers = TestScreens.PHONE_LANDSCAPE)
    fun `in landscape the gauges scroll with the plan and stay three abreast`() {
        show()
        // Jauges dans le contenu, trois de front (même rendu qu'en portrait, mais dans le défilement).
        composeRule.onNodeWithText(text(R.string.fueling_gauges)).performScrollTo().assertIsDisplayed()
        val boxes = gauges.map { gauge(it).assertIsDisplayed().unclipped() }
        boxes.zipWithNext().forEach { (left, right) ->
            assertEquals("jauges pas sur une rangée : $boxes", left.top, right.top, 1f)
            assertTrue("jauges pas côte à côte : $boxes", left.right <= right.left)
        }
        // En bas du contenu, les jauges sont sorties de l'écran : elles ne sont plus épinglées.
        composeRule.onNodeWithText(text(R.string.fueling_add_title)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.fueling_gauges)).assertIsNotDisplayed()
        assertSaveFullyOnScreen()
    }

    @Test
    fun `in portrait at 100 percent the gauges stay pinned (CA2)`() {
        show()
        composeRule.onNodeWithText(text(R.string.fueling_add_title)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.fueling_gauges)).assertIsDisplayed()
        gauges.forEach { gauge(it).assertIsDisplayed() }
        assertSaveFullyOnScreen()
    }

    @Test
    @Config(qualifiers = TestScreens.PHONE_LANDSCAPE, fontScale = 2.0f)
    fun `in landscape at 200 percent the plan and reset stay reachable`() {
        show()
        assertScrollZoneAtLeast(MIN_SCROLL_ZONE_DP_200)
        assertSaveFullyOnScreen()
        // Jauges en lignes, l'une sous l'autre, dans le défilement.
        gauges.forEach {
            val box = gauge(it).performScrollTo().assertIsDisplayed().unclipped()
            assertTrue("jauge pas en ligne : $box", box.width > box.height)
        }

        composeRule.onNodeWithText(text(R.string.fueling_propose)).performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitFor { vm.state.value.showReset }
        composeRule.onNode(hasText(text(R.string.fueling_reset)) and hasClickAction())
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitFor { vm.state.value.lines.isEmpty() }
        composeRule.onNodeWithContentDescription(text(R.string.fueling_add_product, "Gel 25 g"))
            .performScrollTo().assertIsDisplayed()
        assertSaveFullyOnScreen()
    }

    /**
     * CA5 : le plan modifié non enregistré est conservé à la rotation (activité recréée : état sauvegardé puis
     * restauré), et l'écran recréé en paysage applique la règle de la fenêtre basse. `RuntimeEnvironment.setQualifiers`
     * recrée l'activité de test et perd le contenu Compose : la recréation est émulée par `StateRestorationTester`
     * dans l'écran paysage (le ViewModel survit à la rotation, comme dans l'appli).
     */
    @Test
    @Config(qualifiers = TestScreens.PHONE_LANDSCAPE)
    fun `a modified plan survives the rotation to landscape (CA5)`() {
        vm = viewModels.track(
            FuelingViewModel(
                sessionId,
                sessions,
                products,
                PlanTemplateRepository(db.planTemplateDao()),
                SavedStateHandle()
            )
        )
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { FuelingRoute(vm, onExit = {}) } }
        composeRule.waitFor {
            val s = vm.state.value
            !s.loading && s.evaluation != null && s.library.count { it.isFavorite } == 2
        }
        composeRule.onNodeWithContentDescription(text(R.string.fueling_add_product, "Gel 25 g"))
            .performScrollTo().performClick()
        composeRule.waitFor { vm.state.value.lines.singleOrNull()?.quantity == 1.0 }

        tester.emulateSavedInstanceStateRestore()

        assertEquals(1.0, vm.state.value.lines.single().quantity, 0.0)
        assertTrue(vm.state.value.hasUnsavedChanges)
        composeRule.onNodeWithContentDescription(text(R.string.fueling_increase, "Gel 25 g"))
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.fueling_add_title)).performScrollTo()
        composeRule.onNodeWithText(text(R.string.fueling_gauges)).assertIsNotDisplayed()
        assertSaveFullyOnScreen()
    }

    /**
     * QA BUG-200 : la hauteur de fenêtre change **dans la même composition** (fenêtre redimensionnée, écran partagé
     * sans recréation) : la règle suit la hauteur lue dans `LocalWindowInfo` (substituée ici), le plan non enregistré
     * reste, et les jauges passent d'épinglées (780 dp) à « dans le défilement » (360 dp), puis reviennent.
     */
    @Test
    fun `the pinning follows a window height change within the same composition`() {
        vm = viewModels.track(
            FuelingViewModel(
                sessionId,
                sessions,
                products,
                PlanTemplateRepository(db.planTemplateDao()),
                SavedStateHandle()
            )
        )
        val tall = with(composeRule.density) { IntSize(360.dp.roundToPx(), 780.dp.roundToPx()) }
        val low = with(composeRule.density) { IntSize(780.dp.roundToPx(), 360.dp.roundToPx()) }
        val window = ResizableWindowInfo(tall)
        composeRule.setContent {
            CompositionLocalProvider(LocalWindowInfo provides window) {
                FuelTheme { FuelingRoute(vm, onExit = {}) }
            }
        }
        composeRule.waitFor {
            val s = vm.state.value
            !s.loading && s.evaluation != null && s.library.count { it.isFavorite } == 2
        }
        composeRule.onNodeWithContentDescription(text(R.string.fueling_add_product, "Gel 25 g"))
            .performScrollTo().performClick()
        composeRule.waitFor { vm.state.value.lines.singleOrNull()?.quantity == 1.0 }
        // Fenêtre haute : épinglées, toujours visibles en bas du contenu.
        composeRule.onNodeWithText(text(R.string.fueling_add_title)).performScrollTo()
        composeRule.onNodeWithText(text(R.string.fueling_gauges)).assertIsDisplayed()

        window.size = low
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.fueling_add_title)).performScrollTo()
        composeRule.onNodeWithText(text(R.string.fueling_gauges)).assertIsNotDisplayed()
        composeRule.onNodeWithText(text(R.string.fueling_gauges)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.fueling_increase, "Gel 25 g"))
            .performScrollTo().assertIsDisplayed()
        assertEquals(1.0, vm.state.value.lines.single().quantity, 0.0)

        window.size = tall
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.fueling_add_title)).performScrollTo()
        composeRule.onNodeWithText(text(R.string.fueling_gauges)).assertIsDisplayed()
        assertEquals(1.0, vm.state.value.lines.single().quantity, 0.0)
        assertSaveFullyOnScreen()
    }

    /** Fenêtre dont la taille change sans recréation (substitut de `LocalWindowInfo`). */
    private class ResizableWindowInfo(initial: IntSize) : WindowInfo {
        var size by mutableStateOf(initial)
        override val isWindowFocused: Boolean = true
        override val containerSize: IntSize get() = size
    }

    private companion object {
        /** Zone défilante minimale exigée en paysage : 360 − barre (56) − action (≈ 56 à 80) laisse ≈ 220 dp. */
        const val MIN_SCROLL_ZONE_DP = 150

        /** À 200 %, barre et action grandissent avec la police : on exige seulement une zone utilisable. */
        const val MIN_SCROLL_ZONE_DP_200 = 100
    }
}
