package app.fuel.feature.products

import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.components.NutrientKit

/** Règles pures de l'éditeur de produit J (ticket 074, ADR 009 R3), testées en JVM. */
object ProductEditorModel {
    /**
     * Nutriment principal du produit en cours de saisie, qui donne la forme de l'aperçu et des cases d'icône (CA3) :
     * règles du PO du ticket 059 ([NutrientKit.mainNutrient]) appliquées aux valeurs saisies. Une valeur illisible ou
     * vide compte pour 0 g de glucides / sodium absent ; une valeur hors bornes est prise telle quelle (l'aperçu suit
     * la saisie, l'erreur est signalée sous le champ). Une boisson est toujours l'arche, une pastille de sel la gemme.
     */
    fun previewNutrient(form: ProductForm): Nutrient {
        val carbs = ProductForm.parse(form.carbsText, ANY_VALUE).value ?: 0.0
        val sodium = ProductForm.parse(form.sodiumText, ANY_VALUE).value
        return NutrientKit.mainNutrient(form.type, carbs, sodium)
    }

    /**
     * Phrase d'erreur d'un champ numérique, `null` s'il n'y en a pas à montrer (l'aide est alors affichée). Un champ
     * obligatoire vide (ou une boisson sans volume) n'est signalé que si [showRequired] (BUG-017 : rien en erreur à
     * l'ouverture) ; [rangeErrorRes] dit les bornes propres au champ.
     */
    @StringRes
    fun errorRes(error: ProductFieldError?, @StringRes rangeErrorRes: Int, showRequired: Boolean): Int? = when (error) {
        null -> null
        ProductFieldError.REQUIRED -> R.string.product_error_required.takeIf { showRequired }
        ProductFieldError.DRINK_VOLUME_REQUIRED -> R.string.product_error_volume_drink.takeIf { showRequired }
        ProductFieldError.NOT_A_NUMBER -> R.string.product_error_number
        ProductFieldError.OUT_OF_RANGE -> rangeErrorRes
        ProductFieldError.TOO_LONG -> R.string.product_error_too_long
    }

    private val ANY_VALUE = 0.0..Double.MAX_VALUE
}
