package app.fuel.feature.products

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductType
import app.fuel.data.model.Stock
import app.fuel.data.model.StockChange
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
 *
 * Une boisson saisie **par litre** (ticket 029, CA3) est ramenée au contenant avant ces contrôles.
 */
object ProductLimits {
    private val composition = EngineParameters.DEFAULT.composition

    const val NAME_MAX_LENGTH: Int = 40
    val CARBS_G: ClosedFloatingPointRange<Double> = 0.0..composition.maxItemCarbsGrams
    val SODIUM_MG: ClosedFloatingPointRange<Double> = 0.0..composition.maxItemSodiumMg
    val VOLUME_ML: ClosedFloatingPointRange<Double> = 0.0..composition.maxItemWaterMl
    val CAFFEINE_MG: ClosedFloatingPointRange<Double> = 0.0..500.0
    val FRUCTOSE_RATIO: ClosedFloatingPointRange<Double> = 0.0..composition.maxItemFructoseRatio

    /** Stock et seuil d'alerte, en unités (ticket 049) : 10 000 couvre largement un achat en gros. */
    val STOCK: ClosedFloatingPointRange<Double> = 0.0..Stock.MAX

    /** Décimales conservées à l'enregistrement. */
    const val DECIMALS: Int = 2
}

/** Erreur d'un champ du produit ; le texte est choisi par l'écran (ENF-6). */
enum class ProductFieldError {
    /** Champ obligatoire vide (nom, glucides, sodium d'une pastille de sel). */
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

/**
 * Types proposés à la création, dans l'ordre d'affichage (ticket 029, CA3). `FOOD` et `HOMEMADE_GEL` ne sont plus
 * proposés : un produit enregistré avec l'un d'eux s'ouvre en « Autre » ou « Gel » ([ProductForm.from]).
 */
val PRODUCT_TYPES: List<ProductType> = listOf(
    ProductType.GEL,
    ProductType.BAR,
    ProductType.DRINK,
    ProductType.SALT_TABLET,
    ProductType.OTHER
)

/** Base de saisie des glucides et du sodium d'une boisson (ticket 029, CA3). */
enum class DrinkBasis {
    /** Valeurs pour le contenant entier (un bidon, une flasque). */
    PER_CONTAINER,

    /** Valeurs pour un litre (g/L, mg/L) : converties au contenant avec son volume. */
    PER_LITER
}

/**
 * Champs affichés et enregistrés pour un type (ticket 029, CA3) ; un champ masqué n'est ni contrôlé ni enregistré.
 *
 * @property carbsRequired glucides affichés et obligatoires (pastille de sel : 0 g, champ masqué).
 * @property sodiumRequired sodium obligatoire (pastille de sel).
 */
data class ProductTypeFields(
    val carbsRequired: Boolean,
    val volume: Boolean,
    val sodiumRequired: Boolean,
    val caffeine: Boolean,
    val fructoseRatio: Boolean
) {
    companion object {
        fun of(type: ProductType): ProductTypeFields = when (type) {
            // Gel, barre : par unité ; ratio fructose facultatif.
            ProductType.GEL, ProductType.BAR, ProductType.HOMEMADE_GEL ->
                ProductTypeFields(
                    carbsRequired = true,
                    volume = false,
                    sodiumRequired = false,
                    caffeine = true,
                    fructoseRatio = true
                )

            // Boisson : volume du contenant, glucides et sodium par contenant ou par litre. Ratio fructose gardé
            // (facultatif) : une boisson glucose + fructose ne doit pas compter comme du glucose seul (transporteurs).
            ProductType.DRINK ->
                ProductTypeFields(
                    carbsRequired = true,
                    volume = true,
                    sodiumRequired = false,
                    caffeine = true,
                    fructoseRatio = true
                )

            // Pastille de sel : sodium seul, sans glucides.
            ProductType.SALT_TABLET ->
                ProductTypeFields(
                    carbsRequired = false,
                    volume = false,
                    sodiumRequired = true,
                    caffeine = false,
                    fructoseRatio = false
                )

            // Autre (et ancien « Aliment ») : tous les champs.
            ProductType.OTHER, ProductType.FOOD ->
                ProductTypeFields(
                    carbsRequired = true,
                    volume = true,
                    sodiumRequired = false,
                    caffeine = true,
                    fructoseRatio = true
                )
        }
    }
}

/**
 * Saisie d'un produit, telle que tapée (texte brut, virgule ou point décimal). Obligatoires : nom, type, glucides
 * (sauf pastille de sel : sodium) ; volume obligatoire pour une boisson. Les champs utiles dépendent du type
 * ([ProductTypeFields], ticket 029) ; une boisson peut être saisie par contenant ou par litre ([drinkBasis]).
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
    val isFavorite: Boolean = false,
    val drinkBasis: DrinkBasis = DrinkBasis.PER_CONTAINER,
    /** Icône choisie (ticket 032), `null` = icône du type, qui suit alors un changement de type. */
    val icon: ProductIcon? = null,
    /** Accent de l'icône (ticket 032), `null` = vert. */
    val accent: ProductAccent? = null,
    /** Stock en unités (contenants pour une boisson), vide = non suivi (ticket 049). */
    val stockText: String = "",
    /** Seuil d'alerte « Stock bas », vide = aucun (ticket 049). */
    val stockThresholdText: String = "",
    /** Une valeur a été tapée dans le champ du stock : elle sera écrite telle quelle (BUG-078). */
    val stockTyped: Boolean = false,
    /** Variation des boutons −1, +1, « + N » depuis l'ouverture, ajoutée à la valeur en base (BUG-078). */
    val stockDelta: Double = 0.0
) {
    val fields: ProductTypeFields get() = ProductTypeFields.of(type)

    /** Icône affichée : celle choisie, sinon celle du type (ticket 032, CA2). */
    val displayIcon: ProductIcon get() = icon ?: ProductIcon.defaultFor(type)

    /** Glucides et sodium saisis par litre (boisson seulement). */
    val perLiter: Boolean get() = type == ProductType.DRINK && drinkBasis == DrinkBasis.PER_LITER

    val nameError: ProductFieldError?
        get() = when {
            name.isBlank() -> ProductFieldError.REQUIRED
            name.trim().length > ProductLimits.NAME_MAX_LENGTH -> ProductFieldError.TOO_LONG
            else -> null
        }

    val carbsError: ProductFieldError?
        get() = when {
            !fields.carbsRequired -> null
            carbsText.isBlank() -> ProductFieldError.REQUIRED
            else -> perUnit(carbsText, ProductLimits.CARBS_G).error
        }

    val sodiumError: ProductFieldError?
        get() = if (fields.sodiumRequired && sodiumText.isBlank()) {
            ProductFieldError.REQUIRED
        } else {
            perUnit(sodiumText, ProductLimits.SODIUM_MG).error
        }

    val caffeineError: ProductFieldError?
        get() = if (fields.caffeine) parse(caffeineText, ProductLimits.CAFFEINE_MG).error else null

    val volumeError: ProductFieldError?
        get() {
            if (!fields.volume) return null
            val parsed = parse(volumeText, ProductLimits.VOLUME_ML)
            if (parsed.error != null) return parsed.error
            val volume = parsed.value
            return if (type == ProductType.DRINK && (volume == null || volume <= 0.0)) {
                ProductFieldError.DRINK_VOLUME_REQUIRED
            } else {
                null
            }
        }

    val fructoseRatioError: ProductFieldError?
        get() = if (fields.fructoseRatio) parseRatio(fructoseRatioText).error else null

    /** Stock suivi possible : tout type sauf la boisson (décision du porteur, ticket 049). */
    val tracksStock: Boolean get() = Stock.tracks(type)

    val stockError: ProductFieldError?
        get() = if (tracksStock) parse(stockText, ProductLimits.STOCK).error else null

    val stockThresholdError: ProductFieldError?
        get() = if (tracksStock) parse(stockThresholdText, ProductLimits.STOCK).error else null

    /**
     * Stock possible mais laissé vide : le produit sera proposé sans limite (ticket 050). Ticket 052 : à la création,
     * l'éditeur le rappelle avant d'enregistrer. Jamais vrai pour une boisson (pas de stock).
     */
    val stockLeftEmpty: Boolean get() = tracksStock && stockText.isBlank()

    val isValid: Boolean
        get() = listOf(
            nameError,
            carbsError,
            sodiumError,
            volumeError,
            caffeineError,
            fructoseRatioError,
            stockError,
            stockThresholdError
        ).all { it == null }

    /** Stock affiché, `null` s'il est vide (non suivi) ou illisible. */
    private val stockValue: Double? get() = parse(stockText, 0.0..Double.MAX_VALUE).value

    private val stockReadable: Boolean get() = parse(stockText, 0.0..Double.MAX_VALUE).error == null

    /** −1 possible : stock suivi et positif (−1 sur un produit non suivi ne démarre pas le suivi). */
    val canRemoveStock: Boolean get() = stockReadable && (stockValue ?: 0.0) > 0.0

    /** Unités qu'on peut encore ajouter avant [ProductLimits.STOCK] ; 0 si le stock saisi est illisible. */
    val stockRoom: Double
        get() = if (stockReadable) (ProductLimits.STOCK.endInclusive - (stockValue ?: 0.0)).coerceAtLeast(0.0) else 0.0

    /** Valeur tapée dans le champ : elle sera écrite telle quelle (BUG-078). */
    fun withStockText(text: String): ProductForm = copy(stockText = text, stockTyped = true, stockDelta = 0.0)

    /**
     * Boutons rapides du stock (ticket 049, CA2) : +1, −1, « + N » (réception d'un achat). Le champ montre le résultat,
     * borné à [ProductLimits.STOCK] ; un stock vide part de 0 pour un ajout, un retrait n'y fait rien. Sauf si une valeur
     * a été tapée, c'est la **variation** qui est enregistrée, ajoutée à la valeur en base (BUG-078) : un décompte fait
     * pendant que la fiche est ouverte est gardé. Sans effet si le stock saisi n'est pas un nombre.
     */
    fun withStockDelta(delta: Double): ProductForm {
        if (!stockReadable) return this
        val current = stockValue
        if (current == null && delta < 0.0) return this
        val before = current ?: 0.0
        val next = (before + delta).coerceIn(ProductLimits.STOCK)
        val applied = BigDecimal.valueOf(next).subtract(BigDecimal.valueOf(before)).toDouble()
        return copy(
            stockText = formatNumber(next),
            stockDelta = if (stockTyped) {
                0.0
            } else {
                BigDecimal.valueOf(
                    stockDelta
                ).add(BigDecimal.valueOf(applied)).toDouble()
            }
        )
    }

    /**
     * Ce que l'enregistrement doit faire du stock, [saved] étant le formulaire lu en base : rien, la valeur tapée, ou
     * la variation des boutons (BUG-078). Jamais rien pour une boisson.
     */
    fun stockChange(saved: ProductForm?): StockChange = when {
        !tracksStock -> StockChange.None
        stockTyped -> if (stockText == saved?.stockText) StockChange.None else StockChange.Set(stockValue)
        stockDelta != 0.0 -> StockChange.Add(stockDelta)
        else -> StockChange.None
    }

    /**
     * Saisie restaurée après la mort du processus, recalée sur [fresh] (relu en base) : sauf valeur tapée, le stock
     * affiché redevient la valeur en base plus la variation des boutons, pour ne jamais réécrire un ancien stock.
     */
    fun rebasedOn(fresh: ProductForm): ProductForm {
        if (stockTyped || !tracksStock) return this
        val base = parse(fresh.stockText, 0.0..Double.MAX_VALUE).value
        val text = if (base == null && stockDelta == 0.0) "" else formatNumber(Stock.added(base, stockDelta))
        return copy(stockText = text)
    }

    /** Volume valide (> 0) du contenant d'une boisson, sinon `null`. */
    private val drinkVolume: Double?
        get() = parse(volumeText, ProductLimits.VOLUME_ML).value?.takeIf { it > 0.0 }

    /**
     * Valeur **par unité** du texte [text] : telle quelle, ou convertie depuis « par litre » (× volume / 1 000).
     * Par litre sans volume valide : pas d'erreur ici (le volume est signalé), valeur inconnue.
     */
    private fun perUnit(text: String, range: ClosedFloatingPointRange<Double>): Parsed {
        if (!perLiter) return parse(text, range)
        val perLiterValue = parse(text, 0.0..Double.MAX_VALUE)
        if (perLiterValue.error != null || perLiterValue.value == null) return perLiterValue
        val volume = drinkVolume ?: return Parsed(null, null)
        return inRange(
            BigDecimal.valueOf(perLiterValue.value).multiply(BigDecimal.valueOf(volume)).movePointLeft(3),
            range
        )
    }

    /** Glucides par contenant d'une boisson saisie par litre (aperçu de la conversion), sinon `null`. */
    val carbsPerContainer: Double? get() = if (perLiter) perUnit(carbsText, ProductLimits.CARBS_G).value else null

    /** Sodium par contenant d'une boisson saisie par litre (aperçu de la conversion), sinon `null`. */
    val sodiumPerContainer: Double? get() = if (perLiter) perUnit(sodiumText, ProductLimits.SODIUM_MG).value else null

    /**
     * Change de type ; une boisson saisie par litre repasse d'abord par contenant, pour que les valeurs gardent
     * leur sens (un gel n'a pas de « par litre »).
     */
    fun withType(newType: ProductType): ProductForm {
        if (newType == type) return this
        val base = if (type == ProductType.DRINK &&
            newType != ProductType.DRINK
        ) {
            withDrinkBasis(DrinkBasis.PER_CONTAINER)
        } else {
            this
        }
        // Décision du porteur (ticket 049) : pas de stock pour une boisson ; passer en boisson l'efface.
        val stockCleared = if (newType ==
            ProductType.DRINK
        ) {
            base.copy(stockText = "", stockThresholdText = "", stockTyped = false, stockDelta = 0.0)
        } else {
            base
        }
        return stockCleared.copy(type = newType)
    }

    /**
     * Change la base de saisie d'une boisson ; les glucides et le sodium déjà saisis sont convertis (g par contenant
     * ↔ g/L) si le volume est connu, sinon laissés tels quels.
     */
    fun withDrinkBasis(basis: DrinkBasis): ProductForm {
        if (basis == drinkBasis) return this
        val volume = drinkVolume ?: return copy(drinkBasis = basis)
        fun convert(text: String): String {
            val value = parse(text, 0.0..Double.MAX_VALUE).value ?: return text
            return formatNumber(DrinkConversion.convert(value, volume, basis))
        }
        return copy(drinkBasis = basis, carbsText = convert(carbsText), sodiumText = convert(sodiumText))
    }

    /**
     * Produit à enregistrer ([id] = 0 pour une création). Lève [IllegalStateException] si le formulaire n'est pas
     * valide : une valeur hors bornes n'est jamais enregistrée. Les champs masqués pour le type sont vidés.
     */
    fun toEntity(id: Long = 0): ProductEntity {
        check(isValid) { "Invalid product form" }
        return ProductEntity(
            id = id,
            name = name.trim(),
            type = type,
            carbsG = if (fields.carbsRequired) perUnit(carbsText, ProductLimits.CARBS_G).value!! else 0.0,
            sodiumMg = perUnit(sodiumText, ProductLimits.SODIUM_MG).value,
            volumeMl = if (fields.volume) parse(volumeText, ProductLimits.VOLUME_ML).value else null,
            caffeineMg = if (fields.caffeine) parse(caffeineText, ProductLimits.CAFFEINE_MG).value else null,
            fructoseRatio = if (fields.fructoseRatio) parseRatio(fructoseRatioText).value else null,
            isFavorite = isFavorite,
            icon = icon,
            accent = accent,
            stock = if (tracksStock) parse(stockText, ProductLimits.STOCK).value else null,
            stockAlertThreshold = if (tracksStock) parse(stockThresholdText, ProductLimits.STOCK).value else null
        )
    }

    companion object {
        /**
         * Formulaire pré-rempli depuis un produit enregistré (valeurs par contenant). Les anciens types ne sont plus
         * proposés (ticket 029) : « Gel maison » s'ouvre en « Gel », « Aliment » en « Autre ».
         */
        fun from(product: ProductEntity): ProductForm = ProductForm(
            name = product.name,
            type = when (product.type) {
                ProductType.HOMEMADE_GEL -> ProductType.GEL
                ProductType.FOOD -> ProductType.OTHER
                else -> product.type
            },
            carbsText = formatNumber(product.carbsG),
            sodiumText = product.sodiumMg?.let(::formatNumber).orEmpty(),
            volumeText = product.volumeMl?.let(::formatNumber).orEmpty(),
            caffeineText = product.caffeineMg?.let(::formatNumber).orEmpty(),
            fructoseRatioText = product.fructoseRatio?.let(::formatNumber).orEmpty(),
            isFavorite = product.isFavorite,
            icon = product.icon,
            accent = product.accent,
            stockText = product.stock?.let(::formatNumber).orEmpty(),
            stockThresholdText = product.stockAlertThreshold?.let(::formatNumber).orEmpty()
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

/** Conversions d'une boisson entre « par contenant » et « par litre » (ticket 029, CA3). */
object DrinkConversion {
    /** Valeur par contenant de [volumeMl] mL → par litre : × 1 000 / volume. */
    fun perLiter(perContainer: Double, volumeMl: Double): Double = perContainer * MILLILITERS_PER_LITER / volumeMl

    /** Valeur par litre → par contenant de [volumeMl] mL : × volume / 1 000. */
    fun perContainer(perLiter: Double, volumeMl: Double): Double = perLiter * volumeMl / MILLILITERS_PER_LITER

    /** Convertit [value], exprimée dans l'autre base, vers [target]. */
    fun convert(value: Double, volumeMl: Double, target: DrinkBasis): Double = when (target) {
        DrinkBasis.PER_LITER -> perLiter(value, volumeMl)
        DrinkBasis.PER_CONTAINER -> perContainer(value, volumeMl)
    }

    private const val MILLILITERS_PER_LITER = 1_000.0
}
