package app.fuel.data.db

import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import app.fuel.data.TestData
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProductDaoTest {
    private lateinit var db: FuelDatabase
    private lateinit var repository: ProductRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        repository = ProductRepository(db.productDao(), clock = { NOW })
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `generic products are pre-filled at creation, without brand`() = runTest {
        val products = repository.products.first().associateBy { it.builtInKey }

        assertEquals(4, products.size)
        products.getValue(BuiltInProducts.KEY_GEL_25G).let {
            assertEquals("Gel 25 g", it.name)
            assertEquals(ProductType.GEL, it.type)
            assertEquals(25.0, it.carbsG, 0.0)
            assertTrue(it.isBuiltIn)
        }
        products.getValue(BuiltInProducts.KEY_BAR_40G).let {
            assertEquals("Barre 40 g", it.name)
            assertEquals(ProductType.BAR, it.type)
            assertEquals(40.0, it.carbsG, 0.0)
        }
        products.getValue(BuiltInProducts.KEY_DRINK_500ML_60GPL).let {
            assertEquals("Bidon 500 mL boisson 60 g/L", it.name)
            assertEquals(ProductType.DRINK, it.type)
            assertEquals(30.0, it.carbsG, 0.0)
            assertEquals(500.0, it.volumeMl!!, 0.0)
        }
        // Ticket 029 : modèle « Pastille de sel », sodium sans glucides.
        products.getValue(BuiltInProducts.KEY_SALT_TABLET_200MG).let {
            assertEquals("Pastille de sel 200 mg", it.name)
            assertEquals(ProductType.SALT_TABLET, it.type)
            assertEquals(0.0, it.carbsG, 0.0)
            assertEquals(200.0, it.sodiumMg!!, 0.0)
            assertTrue(it.isBuiltIn)
        }
    }

    /** Ticket 029, CA1 : un générique est un modèle, il ne devient jamais favori (ni via le dépôt, ni via la liste). */
    @Test
    fun `a generic product can never become a favorite`() = runTest {
        val generic = repository.products.first().first { it.builtInKey == BuiltInProducts.KEY_GEL_25G }
        repository.setFavorite(generic.id, true)
        assertEquals(false, repository.get(generic.id)!!.isFavorite)
        assertTrue(repository.favorites.first().isEmpty())

        val own = repository.add(ProductEntity(name = "Mon gel", type = ProductType.GEL, carbsG = 22.0))
        repository.setFavorite(own, true)
        assertEquals(listOf(own), repository.favorites.first().map { it.id })
    }

    @Test
    fun `seeding again does not duplicate built-in products`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        BuiltInProducts.insertInto(db.openHelper.writableDatabase, BuiltInProducts.all(context))

        assertEquals(4, repository.products.first().size)
    }

    @Test
    fun `soft delete hides the product from lists but keeps the row`() = runTest {
        val id = repository.add(ProductEntity(name = "Gel maison", type = ProductType.HOMEMADE_GEL, carbsG = 30.0))
        repository.setFavorite(id, true)

        repository.products.test {
            assertTrue(awaitItem().any { it.id == id })
            repository.delete(id)
            assertTrue(awaitItem().none { it.id == id })
        }
        assertTrue(repository.favorites.first().isEmpty())
        val deleted = repository.get(id)
        assertNotNull(deleted)
        assertEquals(NOW, deleted!!.deletedAt)
    }

    @Test
    fun `favorites come first then alphabetical order`() = runTest {
        val zId = repository.add(ProductEntity(name = "Zeste", type = ProductType.FOOD, carbsG = 10.0))
        repository.add(ProductEntity(name = "abricot", type = ProductType.FOOD, carbsG = 10.0))
        repository.setFavorite(zId, true)

        val names = repository.products.first().map { it.name }
        assertEquals("Zeste", names.first())
        assertEquals(
            listOf("abricot", "Barre 40 g", "Bidon 500 mL boisson 60 g/L", "Gel 25 g", "Pastille de sel 200 mg"),
            names.drop(1)
        )
    }

    @Test
    fun `a user product cannot pose as a built-in one`() = runTest {
        val id = repository.add(
            ProductEntity(name = "X", type = ProductType.OTHER, carbsG = 1.0, isBuiltIn = true, builtInKey = "k")
        )
        val product = repository.get(id)!!
        assertNull(product.builtInKey)
        assertEquals(false, product.isBuiltIn)
    }

    @Test
    fun `update edits user products only, never built-in nor deleted ones`() = runTest {
        // Générique : jamais modifié, même en prétendant ne pas l'être (revue 012, point 5).
        val gel = repository.products.first().first { it.builtInKey == BuiltInProducts.KEY_GEL_25G }
        assertFalse(repository.update(gel.copy(name = "Mon gel", carbsG = 27.0, isBuiltIn = false, builtInKey = null)))
        repository.get(gel.id)!!.let {
            assertEquals("Gel 25 g", it.name)
            assertEquals(25.0, it.carbsG, 0.0)
            assertTrue(it.isBuiltIn)
            assertEquals(BuiltInProducts.KEY_GEL_25G, it.builtInKey)
        }

        // Produit de l'utilisateur : modifié ; `isBuiltIn` / `builtInKey` passés en paramètre sont ignorés.
        val id = repository.add(ProductEntity(name = "Barre", type = ProductType.BAR, carbsG = 30.0))
        assertTrue(repository.update(repository.get(id)!!.copy(name = "Barre 2", isBuiltIn = true, builtInKey = "x")))
        repository.get(id)!!.let {
            assertEquals("Barre 2", it.name)
            assertFalse(it.isBuiltIn)
            assertNull(it.builtInKey)
        }

        // Supprimé : ni modifié ni restauré.
        repository.delete(id)
        assertFalse(repository.update(repository.get(id)!!.copy(name = "Encore", deletedAt = null)))
        repository.get(id)!!.let {
            assertEquals("Barre 2", it.name)
            assertEquals(NOW, it.deletedAt)
        }
        assertEquals(5, repository.allForExport().size)
        assertEquals(4, repository.products.first().size)
    }

    @Test
    fun `fructose ratio is stored, updated and copied into the snapshot`() = runTest {
        val id = repository.add(
            ProductEntity(name = "Gel 2:1", type = ProductType.GEL, carbsG = 40.0, fructoseRatio = 0.5)
        )
        assertEquals(0.5, repository.get(id)!!.fructoseRatio!!, 0.0)

        assertTrue(repository.update(repository.get(id)!!.copy(fructoseRatio = 0.8)))
        val updated = repository.get(id)!!
        assertEquals(0.8, updated.fructoseRatio!!, 0.0)

        val snapshot = ProductSnapshot.of(updated)
        assertEquals(0.8, snapshot.fructoseRatio!!, 0.0)
        assertEquals(snapshot, ProductSnapshot.fromJson(snapshot.toJson()))

        assertTrue(repository.update(updated.copy(fructoseRatio = null)))
        assertNull(repository.get(id)!!.fructoseRatio)
    }

    @Test
    fun `planned sessions using a product are counted, started or finished ones are not (ticket 027)`() = runTest {
        val gel = repository.products.first().first()
        val sessions = SessionRepository(db.sessionDao())
        sessions.create(TestData.session(), listOf(PlannedItem(gel, 2.0)))
        sessions.create(TestData.session().copy(status = SessionStatus.PLANNED), listOf(PlannedItem(gel, 1.0)))
        sessions.create(TestData.session().copy(status = SessionStatus.DONE), listOf(PlannedItem(gel, 1.0)))
        sessions.create(TestData.session())

        assertEquals(2, repository.plannedSessionsUsing(gel.id))
        assertEquals(0, repository.plannedSessionsUsing(gel.id + 100))
    }

    @Test
    fun `snapshot JSON written before ticket 012 is read with an unknown fructose ratio`() {
        val legacy = """{"name":"Gel","type":"GEL","carbsG":25.0,"formatVersion":1}"""
        val snapshot = ProductSnapshot.fromJson(legacy)
        assertEquals(25.0, snapshot.carbsG, 0.0)
        assertNull(snapshot.fructoseRatio)
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
    }
}
