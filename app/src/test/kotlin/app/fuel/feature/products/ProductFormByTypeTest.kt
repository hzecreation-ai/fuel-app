package app.fuel.feature.products

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Saisie adaptée au type de produit et boissons par litre (ticket 029, CA3). */
class ProductFormByTypeTest {
    private val drink = ProductForm(name = "Iso", type = ProductType.DRINK, volumeText = "500")

    @Test
    fun `proposed types are gel, bar, drink, salt tablet and other`() {
        assertEquals(
            listOf(ProductType.GEL, ProductType.BAR, ProductType.DRINK, ProductType.SALT_TABLET, ProductType.OTHER),
            PRODUCT_TYPES
        )
    }

    @Test
    fun `each type shows only its useful fields`() {
        ProductTypeFields.of(ProductType.GEL).let {
            assertTrue(it.carbsRequired && it.caffeine && it.fructoseRatio)
            assertFalse(it.volume || it.sodiumRequired)
        }
        assertEquals(ProductTypeFields.of(ProductType.GEL), ProductTypeFields.of(ProductType.BAR))
        ProductTypeFields.of(ProductType.DRINK).let {
            assertTrue(it.carbsRequired && it.volume && it.caffeine)
            assertFalse(it.sodiumRequired)
        }
        ProductTypeFields.of(ProductType.SALT_TABLET).let {
            assertTrue(it.sodiumRequired)
            assertFalse(it.carbsRequired || it.volume || it.caffeine || it.fructoseRatio)
        }
        ProductTypeFields.of(ProductType.OTHER).let {
            assertTrue(it.carbsRequired && it.volume && it.caffeine && it.fructoseRatio)
        }
    }

    @Test
    fun `fields hidden for the type are neither checked nor saved`() {
        val gel = ProductForm(
            name = "Gel",
            type = ProductType.GEL,
            carbsText = "25",
            volumeText = "abc",
            caffeineText = "50"
        )
        assertTrue(gel.isValid)
        val entity = gel.toEntity()
        assertNull(entity.volumeMl)
        assertEquals(50.0, entity.caffeineMg!!, 0.0)
    }

    @Test
    fun `a salt tablet needs sodium, has no carbs`() {
        val tablet =
            ProductForm(name = "Sel", type = ProductType.SALT_TABLET, carbsText = "12", fructoseRatioText = "1")
        assertEquals(ProductFieldError.REQUIRED, tablet.sodiumError)
        assertNull(tablet.carbsError)
        assertFalse(tablet.isValid)
        val entity = tablet.copy(sodiumText = "215").toEntity()
        assertEquals(0.0, entity.carbsG, 0.0)
        assertEquals(215.0, entity.sodiumMg!!, 0.0)
        assertNull(entity.fructoseRatio)
        assertNull(entity.caffeineMg)
    }

    @Test
    fun `drink conversion per liter and per container`() {
        assertEquals(60.0, DrinkConversion.perLiter(30.0, 500.0), 1e-9)
        assertEquals(30.0, DrinkConversion.perContainer(60.0, 500.0), 1e-9)
        assertEquals(45.0, DrinkConversion.convert(60.0, 750.0, DrinkBasis.PER_CONTAINER), 1e-9)
        assertEquals(80.0, DrinkConversion.convert(60.0, 750.0, DrinkBasis.PER_LITER), 1e-9)
    }

    @Test
    fun `a drink entered per liter is saved per container`() {
        val form = drink.copy(
            volumeText = "750",
            drinkBasis = DrinkBasis.PER_LITER,
            carbsText = "60",
            sodiumText = "800"
        )
        assertTrue(form.perLiter)
        assertEquals(45.0, form.carbsPerContainer!!, 0.0)
        assertEquals(600.0, form.sodiumPerContainer!!, 0.0)
        val entity = form.toEntity()
        assertEquals(45.0, entity.carbsG, 0.0)
        assertEquals(600.0, entity.sodiumMg!!, 0.0)
        assertEquals(750.0, entity.volumeMl!!, 0.0)
    }

    @Test
    fun `per liter values beyond the per container limits are refused`() {
        // 2 L à 300 g/L = 600 g par contenant (> 500 g) ; 3 000 mg/L × 2 L = 6 000 mg (> 5 000 mg).
        val form = drink.copy(
            volumeText = "2000",
            drinkBasis = DrinkBasis.PER_LITER,
            carbsText = "300",
            sodiumText = "3000"
        )
        assertEquals(ProductFieldError.OUT_OF_RANGE, form.carbsError)
        assertEquals(ProductFieldError.OUT_OF_RANGE, form.sodiumError)
        assertEquals(ProductFieldError.NOT_A_NUMBER, form.copy(carbsText = "abc").carbsError)
    }

    @Test
    fun `per liter without volume only flags the volume`() {
        val form = drink.copy(volumeText = "", drinkBasis = DrinkBasis.PER_LITER, carbsText = "60")
        assertNull(form.carbsError)
        assertEquals(ProductFieldError.DRINK_VOLUME_REQUIRED, form.volumeError)
        assertFalse(form.isValid)
        assertNull(form.carbsPerContainer)
    }

    @Test
    fun `switching the basis converts the values both ways`() {
        val perContainer = drink.copy(carbsText = "30", sodiumText = "250")
        val perLiter = perContainer.withDrinkBasis(DrinkBasis.PER_LITER)
        assertEquals("60", perLiter.carbsText)
        assertEquals("500", perLiter.sodiumText)
        assertEquals(perContainer.toEntity(), perLiter.toEntity())
        val back = perLiter.withDrinkBasis(DrinkBasis.PER_CONTAINER)
        assertEquals("30", back.carbsText)
        assertEquals("250", back.sodiumText)
        // Empty or invalid texts are kept; without volume, only the basis changes.
        assertEquals("", drink.withDrinkBasis(DrinkBasis.PER_LITER).carbsText)
        val noVolume = drink.copy(volumeText = "", carbsText = "30").withDrinkBasis(DrinkBasis.PER_LITER)
        assertEquals("30", noVolume.carbsText)
        assertEquals(DrinkBasis.PER_LITER, noVolume.drinkBasis)
    }

    @Test
    fun `a 750 mL bottle keeps its per container value after a round trip`() {
        val form = drink.copy(volumeText = "750", carbsText = "25")
        val roundTrip = form.withDrinkBasis(DrinkBasis.PER_LITER).withDrinkBasis(DrinkBasis.PER_CONTAINER)
        assertEquals("33,33", form.withDrinkBasis(DrinkBasis.PER_LITER).carbsText)
        assertEquals(25.0, roundTrip.toEntity().carbsG, 0.0)
    }

    @Test
    fun `leaving the drink type goes back to per container values`() {
        val perLiter = drink.copy(carbsText = "30").withDrinkBasis(DrinkBasis.PER_LITER)
        val gel = perLiter.withType(ProductType.GEL)
        assertEquals(ProductType.GEL, gel.type)
        assertEquals("30", gel.carbsText)
        assertFalse(gel.perLiter)
    }

    @Test
    fun `legacy types open as gel or other`() {
        val homemade = ProductEntity(name = "Gel maison", type = ProductType.HOMEMADE_GEL, carbsG = 25.0)
        assertEquals(ProductType.GEL, ProductForm.from(homemade).type)
        val food = ProductEntity(name = "Banane", type = ProductType.FOOD, carbsG = 27.0)
        assertEquals(ProductType.OTHER, ProductForm.from(food).type)
    }
}
