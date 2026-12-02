package app.fuel.feature.products

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.data.repository.ProductRepository
import app.fuel.feature.home.pressBack
import app.fuel.feature.home.windowRootViews
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
 * Ticket 052, revue et QA : cas limites du rappel « Stock non renseigné » (double appui, stock fait d'espaces, mort du
 * processus sur une copie ou après « Annuler », copie par `copyFromId`, retour système sur le dialogue).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductStockReminderQaTest {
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

    private fun editor(
        productId: Long? = null,
        copyFromId: Long? = null,
        handle: SavedStateHandle = SavedStateHandle(),
        type: ProductType? = null
    ) = viewModels.track(ProductEditorViewModel(repository, productId, copyFromId, handle, type))

    private fun <T> await(block: suspend () -> T?): T = runBlocking {
        withTimeout(5_000) {
            var value: T? = block()
            while (value == null) {
                delay(10)
                value = block()
            }
            value
        }
    }

    private fun ready(viewModel: ProductEditorViewModel) = await { viewModel.state.value.form }

    private fun finished(viewModel: ProductEditorViewModel) = await { viewModel.state.value.takeIf { it.finished } }

    private fun ownProducts() = runBlocking { repository.products.first() }.filter { !it.isBuiltIn }

    private fun SavedStateHandle.copied() = SavedStateHandle(keys().associateWith { get<Any>(it) })

    @Test
    fun `Q-052-1 a double tap on continue saves a single product`() {
        val viewModel = editor(type = ProductType.GEL)
        ready(viewModel)
        viewModel.edit { it.copy(name = "Gel double", carbsText = "25") }
        viewModel.save()
        viewModel.saveWithoutStock()
        viewModel.saveWithoutStock()
        viewModel.save()
        finished(viewModel)
        // Laisse le temps à une éventuelle seconde écriture.
        runBlocking { delay(200) }
        assertEquals(1, ownProducts().count { it.name == "Gel double" })
    }

    @Test
    fun `Q-052-2 a stock made of spaces is empty - reminder, then saved without stock`() {
        val viewModel = editor(type = ProductType.FOOD)
        ready(viewModel)
        viewModel.edit { it.copy(name = "Pâte de fruits", carbsText = "20").withStockText("   ") }
        viewModel.save()
        assertTrue(viewModel.state.value.stockReminder)
        viewModel.saveWithoutStock()
        finished(viewModel)
        assertNull(ownProducts().single().stock)
    }

    @Test
    fun `Q-052-3 a duplicate waiting for the reminder survives process death`() {
        val id = runBlocking {
            repository.add(ProductEntity(name = "Barre perso", type = ProductType.BAR, carbsG = 40.0, stock = 5.0))
        }
        val handle = SavedStateHandle()
        val viewModel = editor(productId = id, handle = handle)
        ready(viewModel)
        viewModel.duplicate()
        viewModel.save()
        assertTrue(viewModel.state.value.stockReminder)

        val restored = editor(productId = id, handle = handle.copied())
        ready(restored)
        assertEquals(EditorMode.CREATE, restored.state.value.mode)
        assertTrue(restored.state.value.stockReminder)
        restored.saveWithoutStock()
        finished(restored)
        assertNull(ownProducts().single { it.name == "Barre perso (copie)" }.stock)
        assertEquals(5.0, runBlocking { repository.get(id)!!.stock!! }, 0.0)
    }

    @Test
    fun `Q-052-4 after cancel, process death does not bring the reminder back`() {
        val handle = SavedStateHandle()
        val viewModel = editor(type = ProductType.GEL, handle = handle)
        ready(viewModel)
        viewModel.edit { it.copy(name = "Gel", carbsText = "25") }
        viewModel.save()
        viewModel.cancelStockReminder()

        val restored = editor(type = ProductType.GEL, handle = handle.copied())
        ready(restored)
        assertFalse(restored.state.value.stockReminder)
        assertEquals("Gel", restored.state.value.form!!.name)
        assertTrue(ownProducts().isEmpty())
    }

    @Test
    fun `Q-052-5 a copy opened with copyFromId is a creation and asks`() {
        val model = runBlocking { repository.products.first() }.first { it.builtInKey == BuiltInProducts.KEY_GEL_25G }
        val viewModel = editor(copyFromId = model.id)
        ready(viewModel)
        assertEquals(EditorMode.CREATE, viewModel.state.value.mode)
        viewModel.save()
        assertTrue(viewModel.state.value.stockReminder)
        viewModel.saveWithoutStock()
        finished(viewModel)
        assertNull(ownProducts().single().stock)
    }

    @Test
    fun `Q-052-6 system back on the reminder acts as cancel - focus on the stock field, nothing saved`() {
        val viewModel = editor(type = ProductType.GEL)
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = { exited = true }) } }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(text(R.string.product_name)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(text(R.string.product_name)).performTextInput("Gel retour")
        composeRule.onNodeWithText(text(R.string.product_carbs)).performScrollTo().performTextInput("25")
        composeRule.onNodeWithText(text(R.string.product_save)).performClick()
        composeRule.waitUntil(5_000) { viewModel.state.value.stockReminder }
        composeRule.waitForIdle()

        // Le dialogue est la dernière fenêtre ouverte.
        composeRule.runOnUiThread { windowRootViews().last().pressBack() }
        composeRule.waitUntil(5_000) { !viewModel.state.value.stockReminder }
        composeRule.waitForIdle()
        assertTrue(
            composeRule.onAllNodesWithText(text(R.string.product_stock_reminder_text)).fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNodeWithTag(PRODUCT_STOCK_FIELD_TAG).assertIsFocused()
        assertFalse(exited)
        assertTrue(ownProducts().isEmpty())
    }
}
