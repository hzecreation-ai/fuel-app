package app.fuel.feature.products

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.data.repository.ProductRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.ui.theme.FuelTheme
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

/** Ticket 052 (CA3) : dialogue « Stock non renseigné » de l'éditeur, « Continuer » et « Annuler ». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductStockReminderScreenTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var db: FuelDatabase
    private lateinit var repository: ProductRepository
    private val viewModels = ViewModelTracker()
    private var exited = false

    private fun text(@StringRes id: Int): String = RuntimeEnvironment.getApplication().getString(id)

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

    private fun open(productId: Long? = null, type: ProductType? = null): ProductEditorViewModel {
        val viewModel = viewModels.track(ProductEditorViewModel(repository, productId, null, SavedStateHandle(), type))
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = { exited = true }) } }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(text(R.string.product_name)).fetchSemanticsNodes().isNotEmpty()
        }
        return viewModel
    }

    private fun reminderShown() =
        composeRule.onAllNodesWithText(text(R.string.product_stock_reminder_text)).fetchSemanticsNodes().isNotEmpty()

    private fun ownProducts() = runBlocking { repository.products.first() }.filter { !it.isBuiltIn }

    @Test
    fun `continue saves the new product without stock`() {
        open(type = ProductType.GEL)
        composeRule.onNodeWithText(text(R.string.product_name)).performTextInput("Gel citron")
        composeRule.onNodeWithText(text(R.string.product_carbs)).performScrollTo().performTextInput("25")
        composeRule.onNodeWithText(text(R.string.product_save)).performScrollTo().performClick()

        composeRule.onNodeWithText(text(R.string.product_stock_reminder_text)).assertIsDisplayed()
        assertFalse(exited)
        // Cibles d'au moins 48 dp (gants, mouvement).
        composeRule.onNodeWithText(text(R.string.product_cancel)).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(text(R.string.product_stock_reminder_continue))
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitUntil(5_000) { exited }
        assertNull(ownProducts().single().stock)
    }

    @Test
    fun `cancel goes back to the stock field, then a typed stock is saved without asking again`() {
        open(type = ProductType.BAR)
        composeRule.onNodeWithText(text(R.string.product_name)).performTextInput("Barre")
        composeRule.onNodeWithText(text(R.string.product_carbs)).performScrollTo().performTextInput("40")
        composeRule.onNodeWithText(text(R.string.product_save)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.product_cancel)).performClick()

        composeRule.waitUntil(5_000) { !reminderShown() }
        composeRule.onNodeWithTag(PRODUCT_STOCK_FIELD_TAG).assertIsFocused()
        assertFalse(exited)
        assertTrue(ownProducts().isEmpty())

        composeRule.onNodeWithTag(PRODUCT_STOCK_FIELD_TAG).performTextInput("10")
        composeRule.onNodeWithText(text(R.string.product_save)).performScrollTo().performClick()
        composeRule.waitUntil(5_000) { exited }
        assertEquals(10.0, ownProducts().single().stock!!, 0.0)
    }

    @Test
    fun `no reminder for a drink nor when editing`() {
        open(type = ProductType.DRINK)
        composeRule.onNodeWithText(text(R.string.product_name)).performTextInput("Iso")
        composeRule.onNodeWithText(text(R.string.product_volume_drink)).performScrollTo().performTextInput("500")
        composeRule.onNodeWithText(text(R.string.product_carbs_per_container)).performScrollTo().performTextInput("30")
        composeRule.onNodeWithText(text(R.string.product_save)).performScrollTo().performClick()
        composeRule.waitUntil(5_000) { exited }
        assertFalse(reminderShown())
    }

    @Test
    fun `no reminder when editing a product without stock`() {
        val id = runBlocking { repository.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 20.0)) }
        open(productId = id)
        composeRule.onNodeWithText(text(R.string.product_save)).performScrollTo().performClick()
        composeRule.waitUntil(5_000) { exited }
        assertFalse(reminderShown())
    }
}
