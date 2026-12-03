package app.fuel.feature.products

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.domain.toFuelItem
import app.fuel.engine.composition.FuelItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Conversion produit → `FuelItem` du moteur (préparée pour le ticket 013). */
class ProductFuelMappingTest {
    @Test
    fun `a drink brings its volume as water`() {
        val drink = ProductEntity(
            id = 3,
            name = "Bidon",
            type = ProductType.DRINK,
            carbsG = 30.0,
            sodiumMg = 250.0,
            volumeMl = 500.0,
            fructoseRatio = 0.8
        )
        val item = drink.toFuelItem()
        assertEquals(
            FuelItem(id = "3", carbsGrams = 30.0, sodiumMg = 250.0, waterMl = 500.0, fructoseRatio = 0.8),
            item
        )
        assertTrue(item.isDrink)
    }

    @Test
    fun `a gel or a bar brings no water, even with a volume`() {
        val gel = ProductEntity(id = 1, name = "Gel", type = ProductType.GEL, carbsG = 25.0, volumeMl = 60.0)
        val bar = ProductEntity(id = 2, name = "Barre", type = ProductType.BAR, carbsG = 40.0)
        assertEquals(0.0, gel.toFuelItem().waterMl, 0.0)
        assertFalse(gel.toFuelItem().isDrink)
        assertEquals(0.0, bar.toFuelItem().waterMl, 0.0)
    }

    @Test
    fun `missing sodium counts as 0 and unknown ratio stays null`() {
        val item = ProductEntity(id = 9, name = "Gel maison", type = ProductType.HOMEMADE_GEL, carbsG = 30.0)
            .toFuelItem()
        assertEquals(0.0, item.sodiumMg, 0.0)
        assertEquals(null, item.fructoseRatio)
        assertEquals("9", item.id)
    }

    @Test
    fun `a drink without volume brings no water`() {
        val item = ProductEntity(id = 4, name = "?", type = ProductType.DRINK, carbsG = 30.0).toFuelItem()
        assertEquals(0.0, item.waterMl, 0.0)
    }

    @Test
    fun `a session snapshot converts with the given id`() {
        val snapshot = ProductSnapshot(
            name = "Bidon",
            type = ProductType.DRINK,
            carbsG = 30.0,
            sodiumMg = null,
            volumeMl = 500.0,
            fructoseRatio = 0.5
        )
        assertEquals(
            FuelItem(id = "item-1", carbsGrams = 30.0, sodiumMg = 0.0, waterMl = 500.0, fructoseRatio = 0.5),
            snapshot.toFuelItem("item-1")
        )
    }
}
