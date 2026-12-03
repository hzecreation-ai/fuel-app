package app.fuel.feature.products

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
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
import app.fuel.data.repository.ProductRepository
import app.fuel.engine.EngineResult
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.feature.fueling.PlanItem
import app.fuel.feature.fueling.ScheduleActions
import app.fuel.feature.fueling.ScheduleContent
import app.fuel.feature.fueling.ScheduleUiState
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.waitFor
import app.fuel.ui.components.ShownProductIcon
import app.fuel.ui.components.labelRes
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
 * QA ticket 032 : cas limites de l'éditeur (changement de type avec et sans icône choisie, modification de la seule
 * icône d'un produit existant) et des horaires (prise de plus de trois produits).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductIconQaTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var db: FuelDatabase
    private lateinit var repository: ProductRepository
    private val viewModels = ViewModelTracker()

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private fun iconCell(icon: ProductIcon) = text(R.string.product_icon_choice, text(icon.labelRes()))

    private fun accentCell(accent: ProductAccent) = text(R.string.product_accent_choice, text(accent.labelRes()))

    private fun waitForEditor() = composeRule.waitFor {
        composeRule.onAllNodesWithText(text(R.string.product_name)).fetchSemanticsNodes().isNotEmpty()
    }

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        repository = ProductRepository(db.productDao())
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    @Test
    fun `without a chosen icon the selected cell follows the type, a chosen icon stays`() {
        val viewModel = viewModels.track(
            ProductEditorViewModel(repository, savedState = SavedStateHandle(), initialType = ProductType.GEL)
        )
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = {}) } }
        waitForEditor()

        composeRule.onNodeWithContentDescription(iconCell(ProductIcon.GEL)).performScrollTo().assertIsSelected()
        composeRule.onNodeWithText(text(R.string.product_type_drink)).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(iconCell(ProductIcon.BOTTLE)).performScrollTo().assertIsSelected()
        composeRule.onNodeWithContentDescription(iconCell(ProductIcon.GEL)).assertIsNotSelected()
        composeRule.onNodeWithText(text(R.string.product_type_salt_tablet)).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(iconCell(ProductIcon.TABLET)).performScrollTo().assertIsSelected()

        // Une fois choisie, l'icône ne suit plus le type.
        composeRule.onNodeWithContentDescription(iconCell(ProductIcon.PUREE)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.product_type_bar)).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(iconCell(ProductIcon.PUREE)).performScrollTo().assertIsSelected()
        composeRule.onNodeWithContentDescription(iconCell(ProductIcon.BAR)).assertIsNotSelected()
        // Une seule case sélectionnée dans chaque grille.
        composeRule.onAllNodes(
            isSelected() and hasContentDescription(text(R.string.product_icon_choice, ""), substring = true)
        )
            .assertCountEquals(1)
        assertEquals(ProductIcon.PUREE, viewModel.state.value.form!!.icon)
    }

    @Test
    fun `changing only the icon of an existing product is an unsaved change and is saved`() {
        val id = runBlocking {
            repository.add(ProductEntity(name = "Gaufre perso", type = ProductType.BAR, carbsG = 22.0))
        }
        val viewModel = viewModels.track(
            ProductEditorViewModel(repository, productId = id, savedState = SavedStateHandle())
        )
        var exited = false
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = { exited = true }) } }
        waitForEditor()

        // Ancien produit sans icône : celle du type est présélectionnée, rien n'est modifié.
        composeRule.onNodeWithContentDescription(iconCell(ProductIcon.BAR)).performScrollTo().assertIsSelected()
        assertEquals(false, viewModel.state.value.hasUnsavedChanges)

        composeRule.onNodeWithContentDescription(iconCell(ProductIcon.WAFFLE)).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(accentCell(ProductAccent.SLATE)).performScrollTo().performClick()
        assertTrue(viewModel.state.value.hasUnsavedChanges)

        composeRule.onNodeWithText(text(R.string.product_save)).assertIsEnabled().performClick()
        composeRule.waitFor { exited }
        val saved = runBlocking { repository.get(id) }!!
        assertEquals(ProductIcon.WAFFLE, saved.icon)
        assertEquals(ProductAccent.SLATE, saved.accent)
        assertEquals("Gaufre perso", saved.name)
        assertEquals(22.0, saved.carbsG, 0.0)
    }

    @Test
    fun `a generic model opened as a copy starts with the icon of its type and no saved icon`() {
        val model = runBlocking { repository.products.first() }
            .first { it.isBuiltIn && it.type == ProductType.SALT_TABLET }
        val viewModel = viewModels.track(
            ProductEditorViewModel(repository, copyFromId = model.id, savedState = SavedStateHandle())
        )
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = {}) } }
        waitForEditor()
        composeRule.onNodeWithContentDescription(iconCell(ProductIcon.TABLET)).performScrollTo().assertIsSelected()
        assertNull(viewModel.state.value.form!!.icon)
    }

    @Test
    fun `an intake with four products shows at most three icons`() {
        val names = listOf("Gel café", "Barre", "Bidon", "Pastille")
        val icons = listOf(ProductIcon.CAFFEINE, ProductIcon.BAR, ProductIcon.BOTTLE, ProductIcon.TABLET)
        val items = names.mapIndexed { i, name ->
            PlanItem(
                "p$i",
                i.toLong(),
                ProductSnapshot(name, ProductType.OTHER, carbsG = 10.0, iconName = icons[i].name),
                1.0
            )
        }
        val base = (
            IntakeScheduler().schedule(
                items.map { it.line },
                60.0,
                items.associate { it.key to it.snapshot.name },
                20.0
            ) as EngineResult.Success
            ).value
        // Une seule prise regroupant les quatre produits (cas d'une prise chargée en fin de séance).
        val single = base.intakes.first().copy(portions = items.map { it.line }, label = names.joinToString(" + "))
        val schedule = base.copy(intakes = listOf(single), unplaced = emptyList())
        val state = ScheduleUiState(
            loading = false,
            session = SESSION,
            lines = items,
            schedule = schedule,
            editable = false,
            dirty = false
        )
        composeRule.setContent { FuelTheme { ScheduleContent(state, ScheduleActions()) } }
        // Ticket 030 : la frise est affichée par défaut ; la liste détaillée est derrière la bascule.
        composeRule.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.timeline_view_list))
            .performScrollTo().performClick()

        val shown = names.count { name ->
            composeRule.onAllNodes(
                hasContentDescription(name) and SemanticsMatcher.keyIsDefined(ShownProductIcon),
                useUnmergedTree = true
            ).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(3, shown)
    }

    private companion object {
        val SESSION = SessionEntity(
            id = 1,
            sport = Sport.CYCLING,
            plannedStartAt = 0L,
            durationMin = 60,
            intensityMode = IntensityMode.RPE,
            status = SessionStatus.PLANNED,
            inputsJson = "{}",
            engineVersion = 1,
            paramsJson = "{}",
            targetCarbsGph = 60.0,
            targetCarbsTotalG = 40.0,
            targetWaterMlph = 0.0,
            targetSodiumMgph = 0.0,
            calcDetailsJson = "{}"
        )
    }
}
