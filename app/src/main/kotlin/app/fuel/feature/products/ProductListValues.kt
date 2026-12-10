package app.fuel.feature.products

import app.fuel.data.model.ProductType
import app.fuel.engine.composition.Nutrient

/** Unité d'une valeur par unité de produit (liste des produits, ticket 073). */
enum class UnitValueUnit {
    GRAM,
    MILLILITER,
    MILLIGRAM
}

/**
 * Une valeur par unité, précédée dans la liste de la petite forme de son [nutrient] (fleur 40 g, arche 500 mL,
 * gemme 350,5 mg) ; [amount] est déjà formaté (virgule décimale, milliers séparés par une espace insécable).
 */
data class UnitValue(val nutrient: Nutrient, val amount: String, val unit: UnitValueUnit)

/** Règles pures de la ligne d'un produit dans la liste (ticket 073, `024-j-specs.md` §3.13). Testées en JVM. */
object ProductListValues {
    /** Espace insécable (U+00A0) : milliers et séparation nombre / unité, jamais coupés en fin de ligne. */
    const val NO_BREAK_SPACE: Char = ' '

    private const val THOUSANDS_GROUP = 3

    /**
     * Valeurs par unité dans l'ordre glucides, eau, sodium. Glucides : toujours, sauf pour un type qui ne les saisit
     * pas (pastille de sel) s'ils sont nuls ; volume : s'il est renseigné et positif ; sodium : s'il est renseigné.
     */
    fun unitValues(type: ProductType, carbsG: Double, volumeMl: Double?, sodiumMg: Double?): List<UnitValue> =
        buildList {
            if (ProductTypeFields.of(type).carbsRequired || carbsG > 0.0) {
                add(UnitValue(Nutrient.CARBS, format(carbsG), UnitValueUnit.GRAM))
            }
            if (volumeMl != null && volumeMl > 0.0) {
                add(UnitValue(Nutrient.WATER, format(volumeMl), UnitValueUnit.MILLILITER))
            }
            if (sodiumMg != null) add(UnitValue(Nutrient.SODIUM, format(sodiumMg), UnitValueUnit.MILLIGRAM))
        }

    /** « 350,5 », « 1 000 » (espace insécable), « 12 500,25 » : format de l'éditeur, milliers groupés. */
    fun format(value: Double): String {
        val plain = ProductForm.formatNumber(value)
        val negative = plain.startsWith('-')
        val unsigned = plain.removePrefix("-")
        val integer = unsigned.substringBefore(',')
        val decimals = unsigned.substringAfter(',', missingDelimiterValue = "")
        val grouped = integer.reversed().chunked(THOUSANDS_GROUP).joinToString(NO_BREAK_SPACE.toString()).reversed()
        return buildString {
            if (negative) append('-')
            append(grouped)
            if (decimals.isNotEmpty()) append(',').append(decimals)
        }
    }
}
