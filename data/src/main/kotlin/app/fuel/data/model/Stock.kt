package app.fuel.data.model

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * Part d'un produit dans une prise (ticket 049) : [quantity] unités du produit [productId] (contenants pour une
 * boisson). Une prise mixte en a plusieurs.
 *
 * @property deducted unités réellement retirées du stock tant que la prise est « Pris » (au plus [quantity] : le
 * stock ne descend pas sous 0) ; `null` = rien n'est retiré (prise pas encore prise, annulée, ou produit sans stock au
 * moment de la prise). C'est cette valeur, et non [quantity], qui est rendue au stock quand la prise n'est plus
 * « Pris » : aucun double décompte, et un stock corrigé à 0 n'est pas gonflé à l'annulation.
 */
@Serializable
data class IntakePortion(val productId: Long, val quantity: Double, val deducted: Double? = null)

/**
 * Modification du stock demandée par l'éditeur (ticket 049, BUG-078), appliquée dans la transaction qui enregistre le
 * produit.
 */
sealed interface StockChange {
    /** Le stock n'a pas été touché : la valeur en base (éventuellement décomptée entre-temps) est gardée. */
    data object None : StockChange

    /** Valeur tapée dans le champ : écrite telle quelle (`null` = plus suivi). */
    data class Set(val stock: Double?) : StockChange

    /** Boutons −1, +1, « + N » : variation ajoutée à la valeur **en base** au moment d'enregistrer. */
    data class Add(val delta: Double) : StockChange
}

/** Calculs purs du stock des produits (ticket 049) ; testés sans Android. */
object Stock {
    /** Stock et seuil au plus (ticket 049) : 10 000 unités couvrent largement un achat en gros. */
    const val MAX: Double = 10_000.0

    /** [stock] (vide = 0) plus [delta], borné à 0..[MAX]. */
    fun added(stock: Double?, delta: Double): Double = normalize(((stock ?: 0.0) + delta).coerceIn(0.0, MAX))

    /**
     * Un produit de ce type peut avoir un stock : tous sauf la boisson (décision du porteur du 30/11/2026). Une boisson
     * n'est jamais décomptée, même dans une prise mixte.
     */
    fun tracks(type: ProductType): Boolean = type != ProductType.DRINK

    /** Précision gardée en base : 6 décimales, assez pour une fraction d'unité. */
    private const val SCALE = 1_000_000.0

    /**
     * Écart sous lequel une valeur est ramenée à l'entier le plus proche : trois tiers de bidon (0,333333 chacun)
     * retirés de 3 laissent 2 et non 2,000001, qui ne serait pas « ≤ 2 » pour le seuil d'alerte.
     */
    private const val SNAP = 1e-4

    private val portionsSerializer = ListSerializer(IntakePortion.serializer())

    /** Arrondi à 6 décimales (à l'entier s'il en est à moins de [SNAP]), jamais négatif. */
    fun normalize(value: Double): Double {
        val whole = Math.round(value).toDouble()
        val rounded = if (abs(value - whole) < SNAP) whole else (value * SCALE).roundToLong() / SCALE
        return max(0.0, rounded)
    }

    /** Unités à retirer d'un stock [stock] pour [quantity] unités consommées : jamais plus que le stock (plancher 0). */
    fun deductible(stock: Double, quantity: Double): Double = normalize(min(max(stock, 0.0), max(quantity, 0.0)))

    /** Stock bas (CA3) : stock et seuil renseignés, stock ≤ seuil. */
    fun isLow(stock: Double?, threshold: Double?): Boolean = stock != null && threshold != null && stock <= threshold

    /** Stock épuisé : renseigné et à 0. */
    fun isEmpty(stock: Double?): Boolean = stock != null && stock <= 0.0

    /**
     * Parts d'une prise, une par produit (quantités du même produit additionnées, quantités nulles ou négatives
     * ignorées), dans l'ordre des identifiants.
     */
    fun portionsOf(quantities: List<Pair<Long, Double>>): List<IntakePortion> = quantities
        .filter { (_, quantity) -> quantity > 0.0 && quantity.isFinite() }
        .groupBy({ it.first }, { it.second })
        .map { (productId, values) -> IntakePortion(productId, normalize(values.sum())) }
        .sortedBy { it.productId }

    /** Colonne `scheduled_intake.portionsJson` ; `null` pour une prise sans produit connu. */
    fun encode(portions: List<IntakePortion>): String? =
        portions.takeIf { it.isNotEmpty() }?.let { PersistenceJson.encodeToString(portionsSerializer, it) }

    /** Lecture de la colonne ; vide si absente ou illisible (une prise illisible n'est jamais décomptée). */
    fun decode(json: String?): List<IntakePortion> = json?.let {
        runCatching { PersistenceJson.decodeFromString(portionsSerializer, it) }.getOrNull()
    }.orEmpty()
}
