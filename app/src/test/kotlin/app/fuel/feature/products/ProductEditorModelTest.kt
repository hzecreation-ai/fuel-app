package app.fuel.feature.products

import app.fuel.R
import app.fuel.data.model.ProductType
import app.fuel.engine.composition.Nutrient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ticket 074 : règles pures de l'éditeur (forme de l'aperçu, CA3 ; phrase d'erreur d'un champ, CA1). */
class ProductEditorModelTest {
    private fun form(type: ProductType, carbs: String = "", sodium: String = "") =
        ProductForm(name = "Produit", type = type, carbsText = carbs, sodiumText = sodium)

    @Test
    fun `the preview follows the main nutrient rules of the PO for every type`() {
        assertEquals(Nutrient.CARBS, ProductEditorModel.previewNutrient(form(ProductType.GEL, "25")))
        assertEquals(Nutrient.CARBS, ProductEditorModel.previewNutrient(form(ProductType.BAR, "40", "300")))
        assertEquals(Nutrient.CARBS, ProductEditorModel.previewNutrient(form(ProductType.FOOD, "20")))
        assertEquals(Nutrient.CARBS, ProductEditorModel.previewNutrient(form(ProductType.HOMEMADE_GEL, "30")))
        // Règle 1 : une boisson est l'arche, même très sucrée ou salée.
        assertEquals(Nutrient.WATER, ProductEditorModel.previewNutrient(form(ProductType.DRINK)))
        assertEquals(Nutrient.WATER, ProductEditorModel.previewNutrient(form(ProductType.DRINK, "80", "800")))
        // Règle 2 : pastille de sel, même sans sodium saisi.
        assertEquals(Nutrient.SODIUM, ProductEditorModel.previewNutrient(form(ProductType.SALT_TABLET)))
    }

    @Test
    fun `an other product follows what is typed, at the PO thresholds`() {
        // Règle 3 : < 5 g de glucides et ≥ 100 mg de sodium ⇒ gemme.
        assertEquals(Nutrient.SODIUM, ProductEditorModel.previewNutrient(form(ProductType.OTHER, "", "200")))
        assertEquals(Nutrient.SODIUM, ProductEditorModel.previewNutrient(form(ProductType.OTHER, "4,9", "100")))
        assertEquals(Nutrient.CARBS, ProductEditorModel.previewNutrient(form(ProductType.OTHER, "5", "100")))
        assertEquals(Nutrient.CARBS, ProductEditorModel.previewNutrient(form(ProductType.OTHER, "0", "99,9")))
        // Rien de saisi (comprimé de caféine) : fleur.
        assertEquals(Nutrient.CARBS, ProductEditorModel.previewNutrient(form(ProductType.OTHER)))
    }

    @Test
    fun `an unreadable value counts as nothing, an out of range value is taken as typed`() {
        assertEquals(Nutrient.SODIUM, ProductEditorModel.previewNutrient(form(ProductType.OTHER, "abc", "200")))
        assertEquals(Nutrient.CARBS, ProductEditorModel.previewNutrient(form(ProductType.OTHER, "", "abc")))
        // Glucides au-delà des bornes (600 g) : l'aperçu reste la fleur, l'erreur est sous le champ.
        assertEquals(Nutrient.CARBS, ProductEditorModel.previewNutrient(form(ProductType.OTHER, "600", "200")))
        // Négatif : illisible pour l'aperçu, compté 0 g.
        assertEquals(Nutrient.SODIUM, ProductEditorModel.previewNutrient(form(ProductType.OTHER, "-3", "200")))
    }

    @Test
    fun `the error of a field is shown only when it must be`() {
        val range = R.string.product_error_carbs_range
        assertNull(ProductEditorModel.errorRes(null, range, showRequired = true))
        // BUG-017 : champ obligatoire vide signalé seulement après une tentative d'enregistrement.
        assertNull(ProductEditorModel.errorRes(ProductFieldError.REQUIRED, range, showRequired = false))
        assertEquals(
            R.string.product_error_required,
            ProductEditorModel.errorRes(ProductFieldError.REQUIRED, range, showRequired = true)
        )
        assertNull(ProductEditorModel.errorRes(ProductFieldError.DRINK_VOLUME_REQUIRED, range, showRequired = false))
        assertEquals(
            R.string.product_error_volume_drink,
            ProductEditorModel.errorRes(ProductFieldError.DRINK_VOLUME_REQUIRED, range, showRequired = true)
        )
        // CA1 : borne et saisie illisible, toujours signalées, avec la borne propre au champ.
        assertEquals(range, ProductEditorModel.errorRes(ProductFieldError.OUT_OF_RANGE, range, showRequired = false))
        assertEquals(
            R.string.product_error_number,
            ProductEditorModel.errorRes(ProductFieldError.NOT_A_NUMBER, range, showRequired = false)
        )
        assertEquals(
            R.string.product_error_too_long,
            ProductEditorModel.errorRes(ProductFieldError.TOO_LONG, range, showRequired = false)
        )
    }
}
