package app.fuel.feature.products

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Validation de la saisie d'un produit (RAV-1 CA1). */
class ProductFormTest {
    private val gel = ProductForm(name = "Gel citron", type = ProductType.GEL, carbsText = "25")

    @Test
    fun `a copy gets a distinct name within the length limit (ticket 027 CA2)`() {
        assertEquals("Gel 25 g (copie)", ProductForm.copyName(" Gel 25 g "))
        val long = "x".repeat(ProductLimits.NAME_MAX_LENGTH)
        val copy = ProductForm.copyName(long)
        assertEquals(ProductLimits.NAME_MAX_LENGTH, copy.length)
        assertTrue(copy.endsWith(ProductForm.COPY_SUFFIX))
        assertEquals(null, ProductForm().copy(name = copy).nameError)
    }

    @Test
    fun `name, type and carbs are required, the rest is optional`() {
        assertTrue(gel.isValid)
        assertEquals(ProductFieldError.REQUIRED, gel.copy(name = "  ").nameError)
        assertEquals(ProductFieldError.REQUIRED, gel.copy(carbsText = "").carbsError)
        assertFalse(ProductForm().isValid)
        assertNull(gel.sodiumError)
        assertNull(gel.volumeError)
        assertNull(gel.caffeineError)
        assertNull(gel.fructoseRatioError)
    }

    @Test
    fun `decimal comma or point is accepted and rounded to 2 decimals`() {
        assertEquals(22.5, ProductForm.parse("22,5", ProductLimits.CARBS_G).value!!, 0.0)
        assertEquals(22.5, ProductForm.parse(" 22.5 ", ProductLimits.CARBS_G).value!!, 0.0)
        assertEquals(25.0, ProductForm.parse("25,", ProductLimits.CARBS_G).value!!, 0.0)
        assertEquals(0.5, ProductForm.parse(",5", ProductLimits.CARBS_G).value!!, 0.0)
        assertEquals(0.33, ProductForm.parse("0,333", ProductLimits.CARBS_G).value!!, 0.0)
        assertNull(ProductForm.parse("", ProductLimits.CARBS_G).value)
        assertNull(ProductForm.parse("", ProductLimits.CARBS_G).error)
    }

    @Test
    fun `not a number and out of range are reported`() {
        listOf("abc", "1e3", "2,5,1", "12 g", "-").forEach {
            assertEquals(it, ProductFieldError.NOT_A_NUMBER, gel.copy(carbsText = it).carbsError)
        }
        assertEquals(ProductFieldError.OUT_OF_RANGE, gel.copy(carbsText = "-1").carbsError)
        assertEquals(ProductFieldError.OUT_OF_RANGE, gel.copy(carbsText = "500,01").carbsError)
        assertNull(gel.copy(carbsText = "500").carbsError)
        assertNull(gel.copy(carbsText = "0").carbsError)
        assertEquals(ProductFieldError.OUT_OF_RANGE, gel.copy(sodiumText = "5001").sodiumError)
        assertEquals(
            ProductFieldError.OUT_OF_RANGE,
            gel.copy(type = ProductType.OTHER, volumeText = "3000,5").volumeError
        )
        assertEquals(ProductFieldError.OUT_OF_RANGE, gel.copy(caffeineText = "501").caffeineError)
        assertEquals(ProductFieldError.OUT_OF_RANGE, gel.copy(sodiumText = "-5").sodiumError)
        assertEquals(ProductFieldError.OUT_OF_RANGE, gel.copy(carbsText = "99999999999999999999").carbsError)
    }

    @Test
    fun `limits follow the composition engine guards and the texts shown`() {
        // Les textes d'erreur (strings_products.xml) citent ces bornes.
        assertEquals(0.0..500.0, ProductLimits.CARBS_G)
        assertEquals(0.0..5_000.0, ProductLimits.SODIUM_MG)
        assertEquals(0.0..3_000.0, ProductLimits.VOLUME_ML)
        assertEquals(0.0..500.0, ProductLimits.CAFFEINE_MG)
        assertEquals(0.0..2.0, ProductLimits.FRUCTOSE_RATIO)
        assertEquals(40, ProductLimits.NAME_MAX_LENGTH)
    }

    @Test
    fun `fructose ratio accepts x or 1 colon x, between 0 and 2, empty means unknown`() {
        assertEquals(0.8, ProductForm.parseRatio("0,8").value!!, 0.0)
        assertEquals(0.8, ProductForm.parseRatio("1:0,8").value!!, 0.0)
        assertEquals(0.5, ProductForm.parseRatio("1 : 0.5").value!!, 0.0)
        assertEquals(0.0, ProductForm.parseRatio("0").value!!, 0.0)
        assertEquals(2.0, ProductForm.parseRatio("2").value!!, 0.0)
        assertEquals(ProductFieldError.OUT_OF_RANGE, ProductForm.parseRatio("2,1").error)
        // Notation des étiquettes a:b ramenée à 1:x (revue 012, point 4).
        assertEquals(0.5, ProductForm.parseRatio("2:1").value!!, 0.0)
        assertEquals(0.8, ProductForm.parseRatio("1,25 : 1").value!!, 0.0)
        assertEquals(ProductFieldError.NOT_A_NUMBER, ProductForm.parseRatio("1:").error)
        assertEquals(ProductFieldError.NOT_A_NUMBER, ProductForm.parseRatio(":1").error)
        assertEquals(ProductFieldError.OUT_OF_RANGE, ProductForm.parseRatio("0:1").error)
        assertEquals(ProductFieldError.OUT_OF_RANGE, ProductForm.parseRatio("1:3").error)
        assertNull(ProductForm.parseRatio("").value)
        assertNull(ProductForm.parseRatio("").error)
    }

    @Test
    fun `a drink needs a volume above zero`() {
        val drink = ProductForm(name = "Boisson", type = ProductType.DRINK, carbsText = "30")
        assertEquals(ProductFieldError.DRINK_VOLUME_REQUIRED, drink.volumeError)
        assertEquals(ProductFieldError.DRINK_VOLUME_REQUIRED, drink.copy(volumeText = "0").volumeError)
        assertNull(drink.copy(volumeText = "500").volumeError)
        // Un gel peut avoir un volume informatif, ou aucun.
        assertNull(gel.copy(volumeText = "0").volumeError)
    }

    @Test
    fun `name is trimmed and limited to 40 characters`() {
        assertEquals(ProductFieldError.TOO_LONG, gel.copy(name = "x".repeat(41)).nameError)
        assertNull(gel.copy(name = "  " + "x".repeat(40) + "  ").nameError)
        assertEquals("Gel citron", gel.copy(name = "  Gel citron ").toEntity().name)
    }

    @Test
    fun `form becomes an entity and back`() {
        val form = ProductForm(
            name = "Boisson iso",
            type = ProductType.DRINK,
            carbsText = "40",
            sodiumText = "350,5",
            volumeText = "500",
            caffeineText = "",
            fructoseRatioText = "1:0,8",
            isFavorite = true
        )
        val entity = form.toEntity(id = 7)
        assertEquals(
            ProductEntity(
                id = 7,
                name = "Boisson iso",
                type = ProductType.DRINK,
                carbsG = 40.0,
                sodiumMg = 350.5,
                volumeMl = 500.0,
                caffeineMg = null,
                fructoseRatio = 0.8,
                isFavorite = true
            ),
            entity
        )
        assertEquals(form.copy(fructoseRatioText = "0,8"), ProductForm.from(entity))
    }

    @Test(expected = IllegalStateException::class)
    fun `an invalid form is never turned into an entity`() {
        gel.copy(carbsText = "-3").toEntity()
    }

    @Test
    fun `numbers are shown with a French decimal comma`() {
        assertEquals("25", ProductForm.formatNumber(25.0))
        assertEquals("0,8", ProductForm.formatNumber(0.8))
        assertEquals("1500", ProductForm.formatNumber(1_500.0))
    }
}
