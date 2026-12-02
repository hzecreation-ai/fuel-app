package app.fuel.feature.products

import app.fuel.data.model.ProductType
import app.fuel.engine.composition.Nutrient
import org.junit.Assert.assertEquals
import org.junit.Test

/** Ticket 073 : valeurs par unité de la liste des produits (nutriment, montant formaté, unité). */
class ProductListValuesTest {
    private val nbsp = ProductListValues.NO_BREAK_SPACE

    @Test
    fun `a drink shows carbs, volume and sodium in that order`() {
        val values = ProductListValues.unitValues(ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0, sodiumMg = 350.5)

        assertEquals(
            listOf(
                UnitValue(Nutrient.CARBS, "40", UnitValueUnit.GRAM),
                UnitValue(Nutrient.WATER, "500", UnitValueUnit.MILLILITER),
                UnitValue(Nutrient.SODIUM, "350,5", UnitValueUnit.MILLIGRAM)
            ),
            values
        )
    }

    @Test
    fun `a gel without sodium nor volume shows its carbs only, even at 0 g`() {
        assertEquals(
            listOf(UnitValue(Nutrient.CARBS, "25", UnitValueUnit.GRAM)),
            ProductListValues.unitValues(ProductType.GEL, carbsG = 25.0, volumeMl = null, sodiumMg = null)
        )
        assertEquals(
            listOf(UnitValue(Nutrient.CARBS, "0", UnitValueUnit.GRAM)),
            ProductListValues.unitValues(ProductType.OTHER, carbsG = 0.0, volumeMl = null, sodiumMg = null)
        )
    }

    @Test
    fun `a salt tablet hides its 0 g of carbs but keeps carbs it would have`() {
        assertEquals(
            listOf(UnitValue(Nutrient.SODIUM, "215", UnitValueUnit.MILLIGRAM)),
            ProductListValues.unitValues(ProductType.SALT_TABLET, carbsG = 0.0, volumeMl = null, sodiumMg = 215.0)
        )
        assertEquals(
            listOf(Nutrient.CARBS, Nutrient.SODIUM),
            ProductListValues.unitValues(ProductType.SALT_TABLET, carbsG = 2.0, volumeMl = null, sodiumMg = 215.0)
                .map { it.nutrient }
        )
    }

    @Test
    fun `a zero or missing volume is not shown, a zero sodium is`() {
        val values = ProductListValues.unitValues(ProductType.DRINK, carbsG = 0.0, volumeMl = 0.0, sodiumMg = 0.0)

        assertEquals(listOf(Nutrient.CARBS, Nutrient.SODIUM), values.map { it.nutrient })
        assertEquals("0", values.last().amount)
    }

    @Test
    fun `numbers use a decimal comma and group thousands with a no-break space`() {
        assertEquals("350,5", ProductListValues.format(350.5))
        assertEquals("999", ProductListValues.format(999.0))
        assertEquals("1${nbsp}000", ProductListValues.format(1000.0))
        assertEquals("10${nbsp}000", ProductListValues.format(10_000.0))
        assertEquals("1${nbsp}234${nbsp}567,25", ProductListValues.format(1_234_567.25))
        assertEquals("0,8", ProductListValues.format(0.8))
        assertEquals("-1${nbsp}500", ProductListValues.format(-1500.0))
    }
}
