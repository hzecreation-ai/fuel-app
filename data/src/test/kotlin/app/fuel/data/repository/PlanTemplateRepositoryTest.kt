package app.fuel.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.Sport
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlanTemplateRepositoryTest {
    private lateinit var db: FuelDatabase
    private lateinit var templates: PlanTemplateRepository
    private lateinit var products: ProductRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        templates = PlanTemplateRepository(db.planTemplateDao(), clock = { 42L })
        products = ProductRepository(db.productDao())
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `editing keeps the creation date, export lists all, product rows are protected`() = runTest {
        val gel = products.products.first().first { it.name.startsWith("Gel") }
        var now = 100L
        val repository = PlanTemplateRepository(db.planTemplateDao(), clock = { now })
        val id = repository.save("Course 2 h", Sport.RUNNING, 120, mapOf(gel.id to 3.0))

        now = 200L
        repository.save("Course 2 h 30", Sport.RUNNING, 150, mapOf(gel.id to 4.0), id = id)

        val saved = repository.allForExport().single()
        assertEquals("Course 2 h 30", saved.template.name)
        assertEquals(100L, saved.template.createdAt)

        // RESTRICT : la ligne d'un produit utilisé par un modèle ne peut pas être supprimée physiquement.
        assertThrows(SQLiteConstraintException::class.java) {
            db.openHelper.writableDatabase.execSQL("DELETE FROM product WHERE id = ${gel.id}")
        }
    }

    @Test
    fun `save, replace and delete a template`() = runTest {
        val (bar, drink, gel) = products.products.first()
        val id = templates.save("Sortie longue 3 h", Sport.CYCLING, 180, mapOf(gel.id to 4.0, drink.id to 2.0))

        templates.template(id).first()!!.let {
            assertEquals("Sortie longue 3 h", it.template.name)
            assertEquals(42L, it.template.createdAt)
            val quantities = it.items.associate { item -> item.productId to item.quantity }
            assertEquals(mapOf(gel.id to 4.0, drink.id to 2.0), quantities)
        }

        templates.save("Sortie longue 3 h", Sport.CYCLING, 180, mapOf(bar.id to 0.5), id = id)
        assertEquals(listOf(bar.id to 0.5), templates.template(id).first()!!.items.map { it.productId to it.quantity })

        // Un produit supprimé (logiquement) reste lisible depuis le modèle.
        products.delete(bar.id)
        assertEquals(bar.name, products.get(templates.template(id).first()!!.items.single().productId)!!.name)

        templates.delete(id)
        assertTrue(templates.templates.first().isEmpty())
    }
}
