package app.fuel.feature.products

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.engine.EngineParameters
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.Serializable

/**
 * Bornes de saisie d'un produit (RAV-1 CA1), **par unité**. Glucides, sodium, volume et ratio fructose reprennent
 * les garde-fous du moteur de composition (`CompositionParameters`) : un produit accepté ici est toujours accepté
 * par « Composer le ravito » (ticket 013).
 *
 * - glucides 0–500 g (0 permis : pastille d'électrolytes) ;
 * - sodium 0–5 000 mg ; volume 0–3 000 mL (une boisson doit avoir un volume > 0) ;
 * - caféine 0–500 mg (choix du projet : au-delà de la dose quotidienne jugée sûre par l'EFSA, 400 mg, erreur
 *   de saisie probable) ;
 * - ratio glucose:fructose 1:x, x de 0 à 2 ;
 * - nom de 1 à 40 caractères (le libellé d'une prise sur la montre est limité à 40 caractères, RAP-2 CA2).
 */
object ProductLimits {
    private val composition = EngineParameters.DEFAULT.composition

    const val NAME_MAX_LENGTH: Int = 40
    val CARBS_G: ClosedFloatingPointRange<Double> = 0.0..composition.maxItemCarbsGrams
    val SODIUM_MG: ClosedFloatingPointRange<Double> = 0.0..composition.maxItemSodiumMg
    val VOLUME_ML: ClosedFloatingPointRange<Double> = 0.0..composition.maxItemWaterMl
    val CAFFEINE_MG: ClosedFloatingPointRange<Double> = 0.0..500.0
    val FRUCTOSE_RATIO: ClosedFloatingPointRange<Double> = 0.0..composition.maxItemFructoseRatio

    /** Décimales conservées à l'enregistrement. */
    const val DECIMALS: Int = 2
}

/** Erreur d'un champ du produit ; le texte est choisi par l'écran (ENF-6). */
enum class ProductFieldError {
    /** Champ obligatoire vide (nom, glucides). */
    REQUIRED,

    /** Ce n'est pas un nombre (« abc », « 1e3 »). */
    NOT_A_NUMBER,

    /** Nombre hors des bornes de [ProductLimits] (négatif compris). */
    OUT_OF_RANGE,

    /** Nom trop long. */
    TOO_LONG,

    /** Une boisson doit avoir un volume supérieur à 0 (c'est lui qui apporte l'eau). */
    DRINK_VOLUME_REQUIRED
}

/** Types proposés, dans l'ordre d'affichage. */
val PRODUCT_TYPES: List<ProductType> = listOf(
    ProductType.GEL,
    ProductType.BAR,
    ProductType.DRINK,
    ProductType.FOOD,
    ProductType.HOMEMADE_GEL,
    ProductType.OTHER
)

/**
 * Saisie d'un produit, telle que tapée (texte brut, virgule ou point décimal). Obligatoires : nom, type,
 * glucides ; facultatifs : sodium, volume (obligatoire pour une boisson), caféine, ratio fructose.
 *
 * Sérialisable : gardée dans le `SavedStateHandle` de l'éditeur (JSON `PersistenceJson`).
 */
@Serializable
data class ProductForm(
    val name: String = "",
    val type: ProductType = ProductType.GEL,
    val carbsText: String = "",
    val sodiumText: String = "",
    val volumeText: String = "",
    val caffeineText: String = "",
    val fructoseRatioText: String = "",
    val isFavorite: Boolean = false
) {
    val nameError: ProductFieldError?
        get() = when {
            name.isBlank() -> ProductFieldError.REQUIRED
            name.trim().length > ProductLimits.NAME_MAX_LENGTH -> ProductFieldError.TOO_LONG
            else -> null
        }

    val carbsError: ProductFieldError?
        get() = if (carbsText.isBlank()) ProductFieldError.REQUIRED else parse(carbsText, ProductLimits.CARBS_G).error

    val sodiumError: ProductFieldError? get() = parse(sodiumText, ProductLimits.SODIUM_MG).error
    val caffeineError: ProductFieldError? get() = parse(caffeineText, ProductLimits.CAFFEINE_MG).error

    val volumeError: ProductFieldError?
        get() {
            val parsed = parse(volumeText, ProductLimits.VOLUME_ML)
            if (parsed.error != null) return parsed.error
            val volume = parsed.value
            return if (type == ProductType.DRINK && (volume == null || volume <= 0.0)) {
                ProductFieldError.DRINK_VOLUME_REQUIRED
            } else {
                null
            }
        }

    val fructoseRatioError: ProductFieldError? get() = parseRatio(fructoseRatioText).error

    val isValid: Boolean
        get() = listOf(nameError, carbsError, sodiumError, volumeError, caffeineError, fructoseRatioError)
            .all { it == null }

    /**
     * Produit à enregistrer ([id] = 0 pour une création). Lève [IllegalStateException] si le formulaire n'est pas
     * valide : une valeur hors bornes n'est jamais enregistrée.
     */
    fun toEntity(id: Long = 0): ProductEntity {
        check(isValid) { "Invalid product form" }
        return ProductEntity(
            id = id,
            name = name.trim(),
            type = type,
            carbsG = parse(carbsText, ProductLimits.CARBS_G).value!!,
            sodiumMg = parse(sodiumText, ProductLimits.SODIUM_MG).value,
            volumeMl = parse(volumeText, ProductLimits.VOLUME_ML).value,
            caffeineMg = parse(caffeineText, ProductLimits.CAFFEINE_MG).value,
            fructoseRatio = parseRatio(fructoseRatioText).value,
            isFavorite = isFavorite
        )
    }

    companion object {
        /** Formulaire pré-rempli depuis un produit enregistré. */
        fun from(product: ProductEntity): ProductForm = ProductForm(
            name = product.name,
            type = product.type,
            carbsText = formatNumber(product.carbsG),
            sodiumText = product.sodiumMg?.let(::formatNumber).orEmpty(),
            volumeText = product.volumeMl?.let(::formatNumber).orEmpty(),
            caffeineText = product.caffeineMg?.let(::formatNumber).orEmpty(),
            fructoseRatioText = product.fructoseRatio?.let(::formatNumber).orEmpty(),
            isFavorite = product.isFavorite
        )

        /** Suffixe du nom proposé pour une copie (ticket 027, CA2) ; l'appli n'existe qu'en français. */
        const val COPY_SUFFIX: String = " (copie)"

        /**
         * Nom proposé pour la copie de [name] : « Gel 25 g » → « Gel 25 g (copie) ». Le nom d'origine est raccourci
         * si besoin pour rester dans [ProductLimits.NAME_MAX_LENGTH].
         */
        fun copyName(name: String): String =
            name.trim().take(ProductLimits.NAME_MAX_LENGTH - COPY_SUFFIX.length).trimEnd() + COPY_SUFFIX

        /** Décimal simple, signe moins toléré (un négatif est « hors bornes ») : « 25 », « 0,8 », « 2.5 », « 25, ». */
        private val DECIMAL = Regex("""^-?(\d+([.,]\d*)?|[.,]\d+)$""")

        /** Notation d'étiquette « a:b » (glucose:fructose), espaces tolérés autour des deux-points. */
        private val RATIO_NOTATION = Regex("""^([^:]+?)\s*:\s*([^:]+)$""")

        /** Vide → `null` sans erreur ; sinon nombre dans [range], arrondi à [ProductLimits.DECIMALS] décimales. */
        fun parse(text: String, range: ClosedFloatingPointRange<Double>): Parsed {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return Parsed(null, null)
            val raw = decimal(trimmed) ?: return Parsed(null, ProductFieldError.NOT_A_NUMBER)
            return inRange(raw, range)
        }

        /**
         * Ratio glucose:fructose, ramené à 1:x. Saisies acceptées : « x » (« 0,8 »), « 1:x » (« 1:0,8 ») et la notation
         * des étiquettes « a:b » (« 2:1 » → 1:0,5). Vide = inconnu. « 1: » seul, « :1 », « 0:1 » sont refusés.
         */
        fun parseRatio(text: String): Parsed {
            val trimmed = text.trim()
            if (!trimmed.contains(':')) return parse(trimmed, ProductLimits.FRUCTOSE_RATIO)
            val match = RATIO_NOTATION.matchEntire(trimmed) ?: return Parsed(null, ProductFieldError.NOT_A_NUMBER)
            val glucose = decimal(match.groupValues[1].trim()) ?: return Parsed(null, ProductFieldError.NOT_A_NUMBER)
            val fructose = decimal(match.groupValues[2].trim()) ?: return Parsed(null, ProductFieldError.NOT_A_NUMBER)
            if (glucose.signum() <= 0) return Parsed(null, ProductFieldError.OUT_OF_RANGE)
            return inRange(fructose.divide(glucose, RATIO_SCALE, RoundingMode.HALF_UP), ProductLimits.FRUCTOSE_RATIO)
        }

        /** Nombre décimal simple (virgule ou point), sinon `null`. BigDecimal lit aussi « 25. » et « .5 ». */
        private fun decimal(text: String): BigDecimal? =
            if (DECIMAL.matches(text)) BigDecimal(text.replace(',', '.')) else null

        private fun inRange(raw: BigDecimal, range: ClosedFloatingPointRange<Double>): Parsed {
            if (raw < BigDecimal.valueOf(range.start) || raw > BigDecimal.valueOf(range.endInclusive)) {
                return Parsed(null, ProductFieldError.OUT_OF_RANGE)
            }
            return Parsed(raw.setScale(ProductLimits.DECIMALS, RoundingMode.HALF_UP).toDouble(), null)
        }

        private const val RATIO_SCALE = 10

        /** 25.0 → « 25 », 0.8 → « 0,8 » (séparateur décimal français, zéros inutiles retirés). */
        fun formatNumber(value: Double): String =
            BigDecimal.valueOf(value).setScale(ProductLimits.DECIMALS, RoundingMode.HALF_UP).stripTrailingZeros()
                .toPlainString().replace('.', ',')
    }

    /** Résultat d'une lecture : [value] si valide (ou `null` si vide), sinon [error]. */
    data class Parsed(val value: Double?, val error: ProductFieldError?)
}
