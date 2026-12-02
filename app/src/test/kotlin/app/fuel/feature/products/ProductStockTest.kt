package app.fuel.feature.products

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.data.model.StockChange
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

/** Ticket 049 : saisie du stock et du seuil (formulaire, boutons rapides) et enregistrement par l'éditeur. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductStockTest {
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
        handle: SavedStateHandle = SavedStateHandle()
    ) = viewModels.track(ProductEditorViewModel(repository, productId, copyFromId, handle))

    /** « Mort du processus » : la saisie gardée dans [handle] est relue par un nouvel éditeur (BUG-078). */
    private fun afterProcessDeath(handle: SavedStateHandle, id: Long) =
        editor(productId = id, handle = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))

    @Test
    fun `after process death, a restored form never overwrites a deduction made meanwhile (BUG-078)`() {
        val untouched = runBlocking { repository.add(gelForm.copy(stockText = "5").toEntity()) }
        val handle = SavedStateHandle()
        editor(productId = untouched, handle = handle).also { ready(it) }.edit { it.copy(name = "Gel citron") }
        runBlocking { repository.setStock(untouched, 4.0) } // une prise « Pris » pendant ce temps
        val restored = afterProcessDeath(handle, untouched)
        assertEquals("4", ready(restored).stockText)
        restored.save()
        finished(restored)
        assertEquals("Gel citron", runBlocking { repository.get(untouched)!!.name })
        assertEquals(4.0, runBlocking { repository.get(untouched)!!.stock!! }, 0.0)

        val bought = runBlocking { repository.add(gelForm.copy(stockText = "5").toEntity()) }
        val handle2 = SavedStateHandle()
        editor(productId = bought, handle = handle2).also { ready(it) }.edit { it.withStockDelta(10.0) }
        runBlocking { repository.setStock(bought, 4.0) }
        val restored2 = afterProcessDeath(handle2, bought)
        assertEquals("14", ready(restored2).stockText)
        restored2.save()
        finished(restored2)
        assertEquals(14.0, runBlocking { repository.get(bought)!!.stock!! }, 0.0)
    }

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

    private val gelForm = ProductForm(name = "Gel", type = ProductType.GEL, carbsText = "25")

    @Test
    fun `stock and threshold are optional numbers between 0 and 10 000`() {
        assertTrue(gelForm.isValid)
        assertNull(gelForm.toEntity().stock)
        assertNull(gelForm.toEntity().stockAlertThreshold)

        val filled = gelForm.copy(stockText = "12", stockThresholdText = "2,5")
        assertEquals(12.0, filled.toEntity().stock!!, 0.0)
        assertEquals(2.5, filled.toEntity().stockAlertThreshold!!, 0.0)

        assertEquals(ProductFieldError.OUT_OF_RANGE, gelForm.copy(stockText = "-1").stockError)
        assertEquals(ProductFieldError.OUT_OF_RANGE, gelForm.copy(stockThresholdText = "10001").stockThresholdError)
        assertEquals(ProductFieldError.NOT_A_NUMBER, gelForm.copy(stockText = "dix").stockError)
        assertFalse(gelForm.copy(stockText = "-1").isValid)
    }

    @Test
    fun `quick buttons add and remove units, never below 0`() {
        assertEquals("1", gelForm.withStockDelta(1.0).stockText)
        assertEquals("36", gelForm.copy(stockText = "12").withStockDelta(24.0).stockText)
        assertEquals("1,5", gelForm.copy(stockText = "2,5").withStockDelta(-1.0).stockText)
        assertEquals("0", gelForm.copy(stockText = "0,5").withStockDelta(-1.0).stockText)
        // Saisie illisible : les boutons ne l'écrasent pas.
        assertEquals("dix", gelForm.copy(stockText = "dix").withStockDelta(1.0).stockText)
    }

    @Test
    fun `minus one never starts tracking a product without stock, and is disabled at 0`() {
        assertEquals(gelForm, gelForm.withStockDelta(-1.0))
        assertFalse(gelForm.canRemoveStock)
        assertFalse(gelForm.copy(stockText = "0").canRemoveStock)
        assertTrue(gelForm.copy(stockText = "0,5").canRemoveStock)
    }

    @Test
    fun `buttons record a variation, a typed value an absolute stock (BUG-078)`() {
        val opened = gelForm.copy(stockText = "5")
        // −1, +1, + 10 : variation de +10, à ajouter à la valeur en base.
        val buttons = opened.withStockDelta(-1.0).withStockDelta(1.0).withStockDelta(10.0)
        assertEquals("15", buttons.stockText)
        assertEquals(StockChange.Add(10.0), buttons.stockChange(opened))
        // Bouton retenu par le plafond : seule la part appliquée compte.
        val nearMax = gelForm.copy(stockText = "9995").withStockDelta(10.0)
        assertEquals("10000", nearMax.stockText)
        assertEquals(StockChange.Add(5.0), nearMax.stockChange(gelForm.copy(stockText = "9995")))
        // Valeur tapée : écrite telle quelle ; les boutons la modifient alors directement.
        val typed = opened.withStockText("8").withStockDelta(2.0)
        assertEquals(StockChange.Set(10.0), typed.stockChange(opened))
        assertEquals(StockChange.Set(null), opened.withStockText("").stockChange(opened))
        // Rien touché : rien n'est écrit.
        assertEquals(StockChange.None, opened.copy(name = "Autre").stockChange(opened))
        assertEquals(StockChange.None, opened.withStockText("5").stockChange(opened))
    }

    @Test
    fun `room left before the 10 000 ceiling`() {
        assertEquals(10_000.0, gelForm.stockRoom, 0.0)
        assertEquals(9_988.0, gelForm.copy(stockText = "12").stockRoom, 0.0)
        assertEquals(0.0, gelForm.copy(stockText = "10000").stockRoom, 0.0)
        assertEquals(0.0, gelForm.copy(stockText = "dix").stockRoom, 0.0)
    }

    @Test
    fun `a form restored after process death shows the stock in database plus the buttons variation`() {
        val restored = gelForm.copy(stockText = "15", stockDelta = 10.0)
        // Entre-temps, une prise a fait passer le stock de 5 à 4.
        val fresh = gelForm.copy(stockText = "4")
        val rebased = restored.rebasedOn(fresh)
        assertEquals("14", rebased.stockText)
        assertEquals(StockChange.Add(10.0), rebased.stockChange(fresh))
        // Une valeur tapée reste celle de l'utilisateur.
        val typed = gelForm.withStockText("7")
        assertEquals(typed, typed.rebasedOn(fresh))
        // Rien touché : le stock affiché est celui de la base.
        assertEquals("4", gelForm.copy(stockText = "5").rebasedOn(fresh).stockText)
    }

    @Test
    fun `a drink has no stock, switching to drink clears it (owner decision)`() {
        val gelWithStock = gelForm.copy(stockText = "12", stockThresholdText = "3")
        val drink = gelWithStock.copy(volumeText = "500").withType(ProductType.DRINK)
        assertEquals("", drink.stockText)
        assertEquals("", drink.stockThresholdText)
        assertFalse(drink.tracksStock)
        // Une saisie restée invalide sur une boisson ne bloque pas l'enregistrement et n'est pas écrite.
        val stale = drink.copy(stockText = "-5", stockThresholdText = "abc")
        assertTrue(stale.isValid)
        assertNull(stale.toEntity().stock)
        assertNull(stale.toEntity().stockAlertThreshold)
    }

    @Test
    fun `editing a product into a drink erases its stock in the database`() {
        val id = runBlocking { repository.add(gelForm.copy(stockText = "10", stockThresholdText = "3").toEntity()) }
        val viewModel = editor(productId = id)
        ready(viewModel)
        viewModel.edit { it.copy(volumeText = "500").withType(ProductType.DRINK) }
        viewModel.save()
        finished(viewModel)
        val saved = runBlocking { repository.get(id)!! }
        assertEquals(ProductType.DRINK, saved.type)
        assertNull(saved.stock)
        assertNull(saved.stockAlertThreshold)
    }

    @Test
    fun `a saved product reopens with its stock and threshold`() {
        val product = ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0, stock = 2.666667)
        val form = ProductForm.from(product.copy(stockAlertThreshold = 3.0))
        assertEquals("2,67", form.stockText)
        assertEquals("3", form.stockThresholdText)
    }

    @Test
    fun `creating a product saves its stock and threshold`() {
        val viewModel = editor()
        ready(viewModel)
        viewModel.edit { gelForm.copy(stockText = "10", stockThresholdText = "3") }
        viewModel.save()
        finished(viewModel)

        val saved = runBlocking { repository.products.first().single { !it.isBuiltIn } }
        assertEquals(10.0, saved.stock!!, 0.0)
        assertEquals(3.0, saved.stockAlertThreshold!!, 0.0)
    }

    @Test
    fun `editing other fields keeps a stock counted meanwhile, a stock changed by hand is written`() {
        val id = runBlocking { repository.add(gelForm.copy(stockText = "10").toEntity()) }
        val first = editor(productId = id)
        ready(first)
        // Une prise « Pris » décompte pendant que l'éditeur est ouvert.
        runBlocking { repository.setStock(id, 9.0) }
        first.edit { it.copy(name = "Gel citron", stockThresholdText = "4") }
        first.save()
        finished(first)
        val afterRename = runBlocking { repository.get(id)!! }
        assertEquals("Gel citron", afterRename.name)
        assertEquals(9.0, afterRename.stock!!, 0.0)
        assertEquals(4.0, afterRename.stockAlertThreshold!!, 0.0)

        val second = editor(productId = id)
        ready(second)
        second.edit { it.withStockDelta(24.0) }
        second.save()
        finished(second)
        assertEquals(33.0, runBlocking { repository.get(id)!!.stock!! }, 0.0)

        // Stock vidé : il n'est plus suivi.
        val third = editor(productId = id)
        ready(third)
        third.edit { it.withStockText("") }
        third.save()
        finished(third)
        assertNull(runBlocking { repository.get(id)!!.stock })
    }

    @Test
    fun `a copy starts without stock, a model never has one`() {
        val id = runBlocking { repository.add(gelForm.copy(stockText = "10", stockThresholdText = "2").toEntity()) }
        val viewModel = editor(productId = id)
        ready(viewModel)
        viewModel.duplicate()
        val copy = viewModel.state.value.form!!
        assertEquals("", copy.stockText)
        assertEquals("2", copy.stockThresholdText)

        val model = runBlocking { repository.products.first().first { it.builtInKey == BuiltInProducts.KEY_BAR_40G } }
        assertNull(model.stock)
        assertFalse(runBlocking { repository.setStock(model.id, 5.0) })
        assertEquals("", ready(editor(copyFromId = model.id)).stockText)
    }
}
