package app.fuel.feature.products

import app.fuel.data.model.ProductType
import app.fuel.domain.toFuelItem
import app.fuel.engine.EngineResult
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.PlanComposer
import app.fuel.engine.composition.PlanLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA ticket 012 (RAV-1 CA1) : cas limites de la saisie et cohérence avec le moteur de composition (un produit
 * accepté par l'éditeur est toujours accepté par `PlanComposer`).
 */
class ProductQaTest {
    private val composer = PlanComposer()
    private val targets = CompositionTargets(durationHours = 2.0, carbsGramsPerHour = 60.0)

    private fun form(type: ProductType, carbs: String, volume: String = "", sodium: String = "", ratio: String = "") =
        ProductForm(
            name = "P",
            type = type,
            carbsText = carbs,
            volumeText = volume,
            sodiumText = sodium,
            caffeineText = "500",
            fructoseRatioText = ratio
        )

    @Test
    fun `QA-P01 extreme valid products are accepted by the composition engine`() {
        val extremes = listOf(
            form(ProductType.DRINK, carbs = "500", volume = "3000", sodium = "5000", ratio = "2"),
            form(ProductType.DRINK, carbs = "0", volume = "0,01", sodium = "0", ratio = "0"),
            form(ProductType.GEL, carbs = "499,999", volume = "3000", sodium = "4999,995", ratio = "1:1,999"),
            form(ProductType.HOMEMADE_GEL, carbs = "0,001")
        )
        extremes.forEachIndexed { index, f ->
            assertTrue("form $index should be valid", f.isValid)
            val item = f.toEntity(id = index + 1L).toFuelItem()
            val result = composer.evaluate(listOf(PlanLine(item, 1.0)), targets)
            assertTrue("engine refused $item: $result", result is EngineResult.Success)
        }
    }

    @Test
    fun `QA-P02 rounding never pushes a value above its bound`() {
        assertEquals(500.0, ProductForm.parse("499,999", ProductLimits.CARBS_G).value!!, 0.0)
        assertEquals(ProductFieldError.OUT_OF_RANGE, ProductForm.parse("500,001", ProductLimits.CARBS_G).error)
        assertEquals(ProductFieldError.OUT_OF_RANGE, ProductForm.parse("-0,001", ProductLimits.CARBS_G).error)
        assertEquals(0.0, ProductForm.parse("-0", ProductLimits.CARBS_G).value!!, 0.0)
        assertEquals(ProductFieldError.OUT_OF_RANGE, ProductForm.parseRatio("2,001").error)
    }

    @Test
    fun `QA-P03 a drink whose volume rounds to zero is refused`() {
        val drink = form(ProductType.DRINK, carbs = "30", volume = "0,004")
        assertEquals(ProductFieldError.DRINK_VOLUME_REQUIRED, drink.volumeError)
        assertFalse(drink.isValid)
        // Changer le type en gel rend la saisie valide (le volume d'un gel est informatif).
        assertTrue(drink.copy(type = ProductType.GEL).isValid)
    }

    @Test
    fun `QA-P04 ratio notations`() {
        assertEquals(0.8, ProductForm.parseRatio("1 : 0,8").value!!, 0.0)
        assertEquals(0.8, ProductForm.parseRatio(" 1:0.8 ").value!!, 0.0)
        // Mis à jour par le développeur après la revue 012 (point 4) : « 2:1 » est converti en 1:0,5 et « 1: »
        // seul est refusé.
        assertEquals(0.5, ProductForm.parseRatio("2:1").value!!, 0.0)
        assertEquals(ProductFieldError.NOT_A_NUMBER, ProductForm.parseRatio("1:0,8:1").error)
        val onlyPrefix = ProductForm.parseRatio("1:")
        assertNull(onlyPrefix.value)
        assertEquals(ProductFieldError.NOT_A_NUMBER, onlyPrefix.error)
    }

    @Test
    fun `QA-P05 name of 40 characters with surrounding spaces is kept trimmed`() {
        val name = "a".repeat(ProductLimits.NAME_MAX_LENGTH)
        val f = form(ProductType.GEL, carbs = "25").copy(name = "  $name  ")
        assertTrue(f.isValid)
        assertEquals(name, f.toEntity().name)
        assertEquals(ProductFieldError.TOO_LONG, f.copy(name = name + "b").nameError)
    }

    @Test
    fun `QA-P06 values survive an edit round trip without drift`() {
        val f = form(ProductType.DRINK, carbs = "40", volume = "500", sodium = "350,5", ratio = "1:0,8")
        val entity = f.toEntity(id = 7)
        val back = ProductForm.from(entity)
        assertEquals(entity, back.toEntity(id = 7))
        assertEquals("0,8", back.fructoseRatioText)
        assertEquals("350,5", back.sodiumText)
    }
}
