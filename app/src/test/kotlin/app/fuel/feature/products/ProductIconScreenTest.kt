package app.fuel.feature.products

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductType
import app.fuel.data.repository.ProductRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.ui.components.ShownProductIcon
import app.fuel.ui.components.labelRes
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 032 : choix de l'icône dans l'éditeur et affichage dans la liste des produits (Compose sur Robolectric). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductIconScreenTest {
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

    /** Pastille libellée [name] qui affiche [icon]. */
    private fun badge(name: String, icon: ProductIcon) =
        hasContentDescription(name) and SemanticsMatcher.expectValue(ShownProductIcon, icon)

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
    fun `the editor preselects the icon of the type, then saves the chosen icon and color`() {
        val viewModel = viewModels.track(
            ProductEditorViewModel(repository, savedState = SavedStateHandle(), initialType = ProductType.GEL)
        )
        var exited = false
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = { exited = true }) } }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(text(R.string.product_name)).fetchSemanticsNodes().isNotEmpty()
        }

        // CA2 : sans choix, l'icône du type (gel) et le vert sont sélectionnés.
        composeRule.onNodeWithContentDescription(iconCell(ProductIcon.GEL)).performScrollTo().assertIsSelected()
        composeRule.onNodeWithContentDescription(accentCell(ProductAccent.GREEN)).performScrollTo().assertIsSelected()

        composeRule.onNodeWithText(text(R.string.product_name)).performTextInput("Gel café")
        composeRule.onNodeWithText(text(R.string.product_carbs)).performScrollTo().performTextInput("25")
        // CA1 et CA5 : grille d'icônes et de couleurs, cases d'au moins 48 dp.
        composeRule.onNodeWithContentDescription(iconCell(ProductIcon.CAFFEINE)).performScrollTo()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
            .assertIsSelected()
        composeRule.onNodeWithContentDescription(iconCell(ProductIcon.GEL)).assertIsNotSelected()
        composeRule.onNodeWithContentDescription(accentCell(ProductAccent.TEAL)).performScrollTo()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
            .assertIsSelected()

        composeRule.onNodeWithText(text(R.string.product_save)).performClick()
        // Ticket 052 : stock laissé vide à la création ⇒ rappel, « Continuer » enregistre.
        composeRule.onNodeWithText(text(R.string.product_stock_reminder_continue)).performClick()
        composeRule.waitUntil(5_000) { exited }
        val saved = runBlocking { repository.products.first() }.single { !it.isBuiltIn }
        assertEquals(ProductIcon.CAFFEINE, saved.icon)
        assertEquals(ProductAccent.TEAL, saved.accent)
    }

    @Test
    fun `a product saved without choosing keeps the icon of its type`() {
        val viewModel = viewModels.track(
            ProductEditorViewModel(repository, savedState = SavedStateHandle(), initialType = ProductType.DRINK)
        )
        var exited = false
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = { exited = true }) } }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(text(R.string.product_name)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(iconCell(ProductIcon.BOTTLE)).performScrollTo().assertIsSelected()
        composeRule.onNodeWithText(text(R.string.product_name)).performTextInput("Iso")
        composeRule.onNodeWithText(text(R.string.product_volume_drink)).performScrollTo().performTextInput("500")
        composeRule.onNodeWithText(text(R.string.product_carbs_per_container)).performScrollTo().performTextInput("30")
        composeRule.onNodeWithText(text(R.string.product_save)).performClick()
        composeRule.waitUntil(5_000) { exited }

        val saved = runBlocking { repository.products.first() }.single { !it.isBuiltIn }
        assertNull(saved.icon)
        assertEquals(ProductIcon.BOTTLE, saved.displayIcon)
    }

    @Test
    fun `the product list shows each product icon, labelled with its name`() {
        runBlocking {
            repository.add(
                ProductEntity(name = "Gaufre perso", type = ProductType.BAR, carbsG = 22.0, icon = ProductIcon.WAFFLE)
            )
            repository.add(ProductEntity(name = "Barre perso", type = ProductType.BAR, carbsG = 35.0))
        }
        val viewModel = viewModels.track(ProductListViewModel(repository))
        composeRule.setContent { FuelTheme { ProductListRoute(viewModel, onAdd = { _, _ -> }, onOpen = {}) } }
        composeRule.waitUntil(5_000) { viewModel.state.value.own.size == 2 }

        val list = composeRule.onNodeWithTag(PRODUCT_LIST_TAG)
        list.performScrollToNode(hasText("Gaufre perso"))
        composeRule.onNode(badge("Gaufre perso", ProductIcon.WAFFLE), useUnmergedTree = true).assertExists()
        // Sans choix : icône du type ; les modèles aussi (CA2).
        composeRule.onNode(badge("Barre perso", ProductIcon.BAR), useUnmergedTree = true).assertExists()
        list.performScrollToNode(hasText("Pastille de sel 200 mg"))
        composeRule.onNode(badge("Pastille de sel 200 mg", ProductIcon.TABLET), useUnmergedTree = true).assertExists()
    }
}
