package app.fuel.feature.products

import android.database.sqlite.SQLiteException
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.dao.ProductDao
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** ViewModels de la bibliothèque sur une base Room en mémoire (RAV-1 CA1–CA3, favoris). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductsViewModelsTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var db: FuelDatabase
    private lateinit var repository: ProductRepository
    private val viewModels = ViewModelTracker()

    private fun editor(
        productId: Long? = null,
        copyFromId: Long? = null,
        savedState: SavedStateHandle = SavedStateHandle()
    ) = viewModels.track(ProductEditorViewModel(repository, productId, copyFromId, savedState))

    private fun list() = viewModels.track(ProductListViewModel(repository))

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

    private fun builtIn(key: String): ProductEntity = runBlocking {
        repository.products.first().first {
            it.builtInKey ==
                key
        }
    }

    private fun editorReady(viewModel: ProductEditorViewModel): ProductEditorUiState =
        await { viewModel.state.value.takeIf { it.form != null || it.notFound } }

    private fun finished(viewModel: ProductEditorViewModel) = await { viewModel.state.value.takeIf { it.finished } }

    /** Ticket 052 : création d'un produit au stock vide ⇒ rappel d'abord, puis « Continuer ». */
    private fun saveWithoutStock(viewModel: ProductEditorViewModel) {
        viewModel.save()
        assertTrue(viewModel.state.value.stockReminder)
        assertFalse(viewModel.state.value.saving)
        viewModel.saveWithoutStock()
    }

    @Test
    fun `list groups favorites, own products and models, a model never becomes a favorite`() {
        val ownId =
            runBlocking {
                repository.add(ProductEntity(name = "Pâte de fruits", type = ProductType.FOOD, carbsG = 20.0))
            }
        val bar = builtIn(BuiltInProducts.KEY_BAR_40G)
        val viewModel = list()

        val state = runBlocking { withTimeout(5_000) { viewModel.state.first { it.loaded } } }
        assertEquals(listOf(ownId), state.own.map { it.id })
        assertEquals(4, state.builtIn.size)
        assertTrue(state.favorites.isEmpty())

        // Ticket 029, CA1 : un modèle ne devient pas favori ; un produit à soi, si.
        viewModel.setFavorite(bar.id, true)
        viewModel.setFavorite(ownId, true)
        val after = runBlocking { withTimeout(5_000) { viewModel.state.first { it.favorites.isNotEmpty() } } }
        assertEquals(listOf(ownId), after.favorites.map { it.id })
        assertEquals(4, after.builtIn.size)
        assertEquals(listOf(ownId), runBlocking { repository.favorites.first() }.map { it.id })
    }

    /** Ticket 029, CA4 : un modèle marqué favori par une ancienne donnée reste dans « Modèles ». */
    @Test
    fun `a model flagged favorite by old data stays in the models section`() {
        val gel = builtIn(BuiltInProducts.KEY_GEL_25G).copy(isFavorite = true)
        val state = ProductListUiState.of(listOf(gel))
        assertTrue(state.favorites.isEmpty())
        assertEquals(listOf(gel), state.builtIn)
        assertFalse(state.hasOwnProducts)
    }

    /** Ticket 029, CA3 : le modèle d'un type est le générique de ce type ; « Autre » n'en a pas. */
    @Test
    fun `each proposed type finds its model, except other`() {
        val products = runBlocking { repository.products.first() }
        assertEquals(BuiltInProducts.KEY_GEL_25G, modelFor(ProductType.GEL, products)!!.builtInKey)
        assertEquals(BuiltInProducts.KEY_BAR_40G, modelFor(ProductType.BAR, products)!!.builtInKey)
        assertEquals(BuiltInProducts.KEY_DRINK_500ML_60GPL, modelFor(ProductType.DRINK, products)!!.builtInKey)
        assertEquals(BuiltInProducts.KEY_SALT_TABLET_200MG, modelFor(ProductType.SALT_TABLET, products)!!.builtInKey)
        assertNull(modelFor(ProductType.OTHER, products))
    }

    /** Ticket 029, CA3 : création sans modèle, formulaire vide du type choisi. */
    @Test
    fun `a new product without model starts empty with the chosen type`() {
        val state = editorReady(
            viewModels.track(ProductEditorViewModel(repository, null, null, SavedStateHandle(), ProductType.OTHER))
        )
        assertEquals(ProductType.OTHER, state.form!!.type)
        assertEquals("", state.form!!.carbsText)
        assertFalse(state.hasUnsavedChanges)
    }

    @Test
    fun `creating a product saves it with its values`() {
        val viewModel = editor(savedState = SavedStateHandle())
        assertEquals(EditorMode.CREATE, editorReady(viewModel).mode)
        assertFalse(viewModel.state.value.hasUnsavedChanges)

        viewModel.edit {
            it.copy(
                name = "Boisson iso",
                type = ProductType.DRINK,
                carbsText = "40",
                volumeText = "500",
                sodiumText = "300",
                fructoseRatioText = "0,8",
                isFavorite = true
            )
        }
        viewModel.save()
        finished(viewModel)

        val saved = runBlocking { repository.products.first() }.single { !it.isBuiltIn }
        assertEquals("Boisson iso", saved.name)
        assertEquals(500.0, saved.volumeMl!!, 0.0)
        assertEquals(0.8, saved.fructoseRatio!!, 0.0)
        assertTrue(saved.isFavorite)
    }

    @Test
    fun `an invalid form is not saved`() {
        val viewModel = editor(savedState = SavedStateHandle())
        editorReady(viewModel)
        viewModel.edit { it.copy(name = "Gel", carbsText = "-2") }
        viewModel.save()

        assertFalse(viewModel.state.value.finished)
        // Les champs en cause sont maintenant signalés (BUG-017).
        assertTrue(viewModel.state.value.showErrors)
        assertTrue(runBlocking { repository.products.first() }.all { it.isBuiltIn })
    }

    @Test
    fun `the form in progress survives process death`() {
        val savedState = SavedStateHandle()
        val first = editor(savedState = savedState)
        editorReady(first)
        first.edit { it.copy(name = "Gel citron", carbsText = "22,5", fructoseRatioText = "2:1") }
        // Mort du processus : seul le contenu du SavedStateHandle survit.
        val restoredHandle = SavedStateHandle(savedState.keys().associateWith { savedState.get<Any>(it) })

        val second = editor(savedState = restoredHandle)
        val state = editorReady(second)
        assertEquals("Gel citron", state.form!!.name)
        assertEquals("22,5", state.form!!.carbsText)
        assertEquals("2:1", state.form!!.fructoseRatioText)
        assertTrue(state.hasUnsavedChanges)
    }

    @Test
    fun `a failed write keeps the form and lets the user retry`() {
        // BUG-036 : écriture refusée par le DAO plutôt que base fermée en cours de test (le collecteur des noms de
        // la bibliothèque relisait alors une base fermée et l'exception tombait dans un test suivant).
        var writesFail = true
        val dao = db.productDao()
        val failing = ProductRepository(
            object : ProductDao by dao {
                override suspend fun insert(product: ProductEntity): Long =
                    if (writesFail) throw SQLiteException("écriture impossible") else dao.insert(product)
            }
        )
        val viewModel = viewModels.track(ProductEditorViewModel(failing, savedState = SavedStateHandle()))
        editorReady(viewModel)
        viewModel.edit { it.copy(name = "Gel", carbsText = "20") }

        saveWithoutStock(viewModel)
        val state = await { viewModel.state.value.takeIf { it.writeFailed } }
        assertFalse(state.saving)
        assertFalse(state.finished)
        assertEquals("Gel", state.form!!.name)

        writesFail = false
        saveWithoutStock(viewModel)
        finished(viewModel)
        assertTrue(runBlocking { repository.products.first() }.any { it.name == "Gel" && !it.isBuiltIn })
    }

    @Test
    fun `editing a user product updates it`() {
        val id = runBlocking { repository.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 20.0)) }
        val viewModel = editor(productId = id, savedState = SavedStateHandle())
        val state = editorReady(viewModel)
        assertEquals(EditorMode.EDIT, state.mode)
        assertTrue(state.canDelete)
        assertEquals("20", state.form!!.carbsText)
        assertFalse(state.hasUnsavedChanges)

        viewModel.edit { it.copy(carbsText = "22,5") }
        assertTrue(viewModel.state.value.hasUnsavedChanges)
        viewModel.save()
        finished(viewModel)

        assertEquals(22.5, runBlocking { repository.get(id) }!!.carbsG, 0.0)
    }

    @Test
    fun `a generic product is never edited nor deleted, it is copied`() {
        val gel = builtIn(BuiltInProducts.KEY_GEL_25G)
        val viewModel = editor(productId = gel.id, savedState = SavedStateHandle())
        val state = editorReady(viewModel)
        assertEquals(EditorMode.CREATE, state.mode)
        assertTrue(state.copiedFromBuiltIn)
        assertFalse(state.canDelete)
        // Ticket 027, CA2 : nom distinct de l'original.
        assertEquals("Gel 25 g (copie)", state.form!!.name)
        assertEquals("Gel 25 g", state.sourceName)
        assertFalse(state.nameTaken)

        viewModel.delete()
        assertFalse(viewModel.state.value.finished)

        viewModel.edit { it.copy(name = "Mon gel", carbsText = "30") }
        // Ticket 052 : une copie de générique est une création ⇒ rappel du stock.
        saveWithoutStock(viewModel)
        finished(viewModel)

        val products = runBlocking { repository.products.first() }
        val original = products.single { it.id == gel.id }
        assertEquals("Gel 25 g", original.name)
        assertEquals(25.0, original.carbsG, 0.0)
        val copy = products.single { it.name == "Mon gel" }
        assertFalse(copy.isBuiltIn)
        assertEquals(30.0, copy.carbsG, 0.0)
        assertEquals(5, products.size)
    }

    @Test
    fun `copy from a generic product starts as a new, non favorite product`() {
        val drink = builtIn(BuiltInProducts.KEY_DRINK_500ML_60GPL)
        runBlocking { repository.setFavorite(drink.id, true) }
        val state =
            editorReady(editor(copyFromId = drink.id, savedState = SavedStateHandle()))
        assertEquals(EditorMode.CREATE, state.mode)
        assertEquals("500", state.form!!.volumeText)
        assertFalse(state.form!!.isFavorite)
        // Simple consultation : pas de confirmation en quittant tant que rien n'est modifié.
        assertFalse(state.hasUnsavedChanges)
    }

    @Test
    fun `deleting a product hides it and keeps past sessions readable`() {
        val id = runBlocking {
            repository.add(
                ProductEntity(name = "Barre perso", type = ProductType.BAR, carbsG = 35.0, isFavorite = true)
            )
        }
        // Une séance passée qui utilise ce produit (instantané copié dans l'élément de séance).
        val sessionId = runBlocking { insertSessionUsing(repository.get(id)!!) }

        val viewModel = editor(productId = id, savedState = SavedStateHandle())
        editorReady(viewModel)
        viewModel.delete()
        finished(viewModel)

        assertTrue(runBlocking { repository.products.first() }.none { it.id == id })
        assertTrue(runBlocking { repository.favorites.first() }.none { it.id == id })
        assertNotNull(runBlocking { repository.get(id) }!!.deletedAt)
        val item = runBlocking { db.sessionDao().observeDetails(sessionId).firstOrNull() }!!.items.single()
        assertEquals("Barre perso", ProductSnapshot.fromJson(item.productSnapshotJson).name)
    }

    @Test
    fun `a name already used by another product is flagged, without blocking the save (ticket 027 CA3)`() {
        val viewModel = editor(savedState = SavedStateHandle())
        editorReady(viewModel)
        await { viewModel.state.value.libraryNames.takeIf { it.isNotEmpty() } }
        viewModel.edit { it.copy(name = " gel 25 G ", carbsText = "25") }
        assertTrue(viewModel.state.value.nameTaken)
        saveWithoutStock(viewModel)
        finished(viewModel)
        assertEquals(2, runBlocking { repository.products.first() }.count { it.name.equals("gel 25 g", true) })
    }

    @Test
    fun `editing tells how many planned sessions use the product, its own name is not a duplicate (CA4)`() {
        val id =
            runBlocking { repository.add(ProductEntity(name = "Gel perso", type = ProductType.GEL, carbsG = 20.0)) }
        runBlocking {
            insertSessionUsing(repository.get(id)!!, SessionStatus.PLANNED)
            insertSessionUsing(repository.get(id)!!)
        }
        val viewModel = editor(productId = id, savedState = SavedStateHandle())
        val state = editorReady(viewModel)
        assertEquals(1, state.plannedSessionsUsing)
        await { viewModel.state.value.libraryNames.takeIf { it.isNotEmpty() } }
        assertFalse(viewModel.state.value.nameTaken)
    }

    @Test
    fun `duplicate turns a personal product into a new copy, kept after process death (CA4)`() {
        val id = runBlocking {
            repository.add(ProductEntity(name = "Gel perso", type = ProductType.GEL, carbsG = 20.0, sodiumMg = 100.0))
        }
        val handle = SavedStateHandle()
        val viewModel = editor(productId = id, savedState = handle)
        editorReady(viewModel)
        viewModel.edit { it.copy(sodiumText = "300") }
        viewModel.duplicate()
        val state = viewModel.state.value
        assertEquals(EditorMode.CREATE, state.mode)
        assertEquals("Gel perso (copie)", state.form!!.name)
        assertEquals("Gel perso", state.sourceName)
        assertFalse(state.canDelete)
        // La modification faite avant « Dupliquer » passe dans la copie, toujours signalée comme non enregistrée.
        assertTrue(state.hasUnsavedChanges)

        val restored = editor(
            productId = id,
            savedState = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
        )
        assertEquals("Gel perso (copie)", editorReady(restored).form!!.name)
        assertEquals(EditorMode.CREATE, restored.state.value.mode)

        // Ticket 052 : « Dupliquer » fait une création, la copie part sans stock ⇒ rappel.
        saveWithoutStock(viewModel)
        finished(viewModel)
        val products = runBlocking { repository.products.first() }
        assertEquals(20.0, products.single { it.id == id }.carbsG, 0.0)
        assertEquals(100.0, products.single { it.id == id }.sodiumMg!!, 0.0)
        assertEquals(300.0, products.single { it.name == "Gel perso (copie)" }.sodiumMg!!, 0.0)
    }

    @Test
    fun `a deleted or unknown product shows not found`() {
        assertTrue(
            editorReady(editor(productId = 999, savedState = SavedStateHandle())).notFound
        )
    }

    private suspend fun insertSessionUsing(product: ProductEntity, status: SessionStatus = SessionStatus.DONE): Long {
        val session = SessionEntity(
            sport = Sport.CYCLING,
            plannedStartAt = 0,
            durationMin = 60,
            intensityMode = IntensityMode.RPE,
            intensityValue1 = 5.0,
            status = status,
            engineVersion = 1,
            paramsJson = "{}",
            inputsJson = "{}",
            targetCarbsGph = 40.0,
            targetCarbsTotalG = 40.0,
            targetWaterMlph = 500.0,
            targetSodiumMgph = 300.0,
            calcDetailsJson = "{}"
        )
        return SessionRepository(db.sessionDao()).create(session, listOf(PlannedItem(product, 1.0)))
    }
}
