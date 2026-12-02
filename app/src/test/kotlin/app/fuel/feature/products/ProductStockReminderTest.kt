package app.fuel.feature.products

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.data.repository.ProductRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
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
import org.robolectric.annotation.Config

/**
 * Ticket 052 (CA3) : rappel « Stock non renseigné » à l'enregistrement d'un **nouveau** produit (copie comprise) dont
 * le stock est laissé vide ; jamais pour une boisson ni à la modification.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductStockReminderTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var db: FuelDatabase
    private lateinit var repository: ProductRepository
    private val viewModels = ViewModelTracker()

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

    @Test
    fun `the stock is left empty only for a product that can have one`() {
        val gel = ProductForm(name = "Gel", type = ProductType.GEL, carbsText = "25")
        assertTrue(gel.stockLeftEmpty)
        assertTrue(gel.copy(stockText = "  ").stockLeftEmpty)
        assertFalse(gel.copy(stockText = "0").stockLeftEmpty)
        assertFalse(gel.copy(stockText = "12").stockLeftEmpty)
        // Seuil seul : le stock reste vide.
        assertTrue(gel.copy(stockThresholdText = "3").stockLeftEmpty)
        // Boisson : pas de stock, donc rien à rappeler.
        assertFalse(gel.copy(type = ProductType.DRINK, volumeText = "500").stockLeftEmpty)
        for (type in ProductType.entries.filter { it != ProductType.DRINK }) {
            assertTrue("$type", ProductForm(type = type).stockLeftEmpty)
        }
    }

    @Test
    fun `a new product without stock asks first, continue saves it without stock`() {
        val viewModel = editor(type = ProductType.GEL)
        ready(viewModel)
        viewModel.edit { it.copy(name = "Gel citron", carbsText = "25") }
        viewModel.save()
        val asking = viewModel.state.value
        assertTrue(asking.stockReminder)
        assertFalse(asking.saving)
        assertFalse(asking.finished)
        assertTrue(ownProducts().isEmpty())

        viewModel.saveWithoutStock()
        finished(viewModel)
        assertFalse(viewModel.state.value.stockReminder)
        val saved = ownProducts().single()
        assertEquals("Gel citron", saved.name)
        assertNull(saved.stock)
    }

    @Test
    fun `cancel closes the reminder, saves nothing and asks for the focus on the stock field`() {
        val viewModel = editor(type = ProductType.BAR)
        ready(viewModel)
        viewModel.edit { it.copy(name = "Barre", carbsText = "40") }
        viewModel.save()
        assertTrue(viewModel.state.value.stockReminder)

        viewModel.cancelStockReminder()
        val cancelled = viewModel.state.value
        assertFalse(cancelled.stockReminder)
        assertTrue(cancelled.focusStock)
        assertFalse(cancelled.saving)
        assertFalse(cancelled.finished)
        assertTrue(ownProducts().isEmpty())
        // La saisie est gardée.
        assertEquals("Barre", cancelled.form!!.name)
        viewModel.stockFocused()
        assertFalse(viewModel.state.value.focusStock)
        // « Continuer » n'a plus d'effet une fois le dialogue fermé.
        viewModel.saveWithoutStock()
        assertFalse(viewModel.state.value.saving)
        assertTrue(ownProducts().isEmpty())

        // Stock saisi : plus de rappel, le produit est enregistré avec son stock.
        viewModel.edit { it.withStockText("6") }
        viewModel.save()
        assertFalse(viewModel.state.value.stockReminder)
        finished(viewModel)
        assertEquals(6.0, ownProducts().single().stock!!, 0.0)
    }

    @Test
    fun `a stock of 0 is a value, no reminder`() {
        val viewModel = editor(type = ProductType.GEL)
        ready(viewModel)
        viewModel.edit { it.copy(name = "Gel épuisé", carbsText = "25").withStockText("0") }
        viewModel.save()
        assertFalse(viewModel.state.value.stockReminder)
        finished(viewModel)
        assertEquals(0.0, ownProducts().single().stock!!, 0.0)
    }

    @Test
    fun `no reminder for a drink`() {
        val viewModel = editor(type = ProductType.DRINK)
        ready(viewModel)
        viewModel.edit { it.copy(name = "Iso", carbsText = "30", volumeText = "500") }
        viewModel.save()
        assertFalse(viewModel.state.value.stockReminder)
        finished(viewModel)
        assertEquals("Iso", ownProducts().single().name)
    }

    @Test
    fun `no reminder when editing a product without stock`() {
        val id = runBlocking { repository.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 20.0)) }
        val viewModel = editor(productId = id)
        ready(viewModel)
        viewModel.edit { it.copy(carbsText = "22") }
        viewModel.save()
        assertFalse(viewModel.state.value.stockReminder)
        finished(viewModel)
        assertEquals(22.0, runBlocking { repository.get(id)!!.carbsG }, 0.0)
        assertNull(runBlocking { repository.get(id)!!.stock })
    }

    @Test
    fun `an invalid form shows its errors first, without reminder`() {
        val viewModel = editor(type = ProductType.GEL)
        ready(viewModel)
        viewModel.edit { it.copy(name = "Gel") }
        viewModel.save()
        assertTrue(viewModel.state.value.showErrors)
        assertFalse(viewModel.state.value.stockReminder)
    }

    @Test
    fun `a copy of a model or a duplicate is a creation, so it asks`() {
        val model = runBlocking { repository.products.first() }.first { it.builtInKey == BuiltInProducts.KEY_GEL_25G }
        val copy = editor(productId = model.id)
        ready(copy)
        copy.save()
        assertTrue(copy.state.value.stockReminder)

        val id = runBlocking {
            repository.add(ProductEntity(name = "Gel perso", type = ProductType.GEL, carbsG = 20.0, stock = 8.0))
        }
        val duplicate = editor(productId = id)
        ready(duplicate)
        duplicate.duplicate()
        // La copie part sans stock (ticket 049) : rappel.
        duplicate.save()
        assertTrue(duplicate.state.value.stockReminder)
        duplicate.saveWithoutStock()
        finished(duplicate)
        assertNull(ownProducts().single { it.name == "Gel perso (copie)" }.stock)
        assertEquals(8.0, runBlocking { repository.get(id)!!.stock!! }, 0.0)
    }

    @Test
    fun `the reminder survives process death`() {
        val handle = SavedStateHandle()
        val viewModel = editor(type = ProductType.GEL, handle = handle)
        ready(viewModel)
        viewModel.edit { it.copy(name = "Gel", carbsText = "25") }
        viewModel.save()
        assertTrue(viewModel.state.value.stockReminder)

        val restored = editor(
            type = ProductType.GEL,
            handle = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
        )
        ready(restored)
        assertTrue(restored.state.value.stockReminder)
        restored.saveWithoutStock()
        finished(restored)
        assertEquals("Gel", ownProducts().single().name)
    }
}
