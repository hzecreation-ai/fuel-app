package app.fuel.feature.fueling

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.repository.PlannedItem
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.GaugeStatus
import app.fuel.engine.composition.HomemadeGelRecipe
import app.fuel.engine.composition.PlanLine
import app.fuel.feature.products.toFuelItem
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.Serializable

/**
 * Une ligne du plan en cours de composition (RAV-2).
 *
 * @property key identifiant **unique dans le plan**, aussi utilisé comme `FuelItem.id` pour le moteur :
 * - `p<id>` : produit de la bibliothèque ;
 * - `h<n>` : gel maison calculé par l'outil (note M5 du ticket 006 : jamais l'identifiant fixe
 *   `HomemadeGelCalculator.HOMEMADE_GEL_ID`, sinon deux recettes donnent `ITEM_ID_DUPLICATE`) ;
 * - `s<id>` : élément d'une séance enregistrée sans produit en bibliothèque (gel maison, produit purgé).
 * @property productId produit de la bibliothèque, `null` pour un gel maison ou un élément orphelin.
 * @property snapshot valeurs par unité (copiées dans la séance à l'enregistrement).
 * @property quantity nombre d'unités (fractions possibles pour une boisson).
 */
@Serializable
data class PlanItem(val key: String, val productId: Long?, val snapshot: ProductSnapshot, val quantity: Double) {
    val fuelItem: FuelItem get() = snapshot.toFuelItem(key)

    val line: PlanLine get() = PlanLine(fuelItem, quantity)

    /** Pas d'ajout / retrait : ½ bidon pour une boisson, une unité sinon. */
    val step: Double get() = stepFor(snapshot.type)

    fun toPlannedItem(): PlannedItem = PlannedItem(productId, snapshot, quantity)

    companion object {
        fun stepFor(type: ProductType): Double = if (type == ProductType.DRINK) 0.5 else 1.0

        fun keyOf(product: ProductEntity): String = "p${product.id}"

        fun of(product: ProductEntity, quantity: Double): PlanItem =
            PlanItem(keyOf(product), product.id, ProductSnapshot.of(product), quantity)

        /** Élément d'une séance enregistrée : rattaché à son produit s'il existe encore, sinon à son instantané. */
        fun of(item: SessionItemEntity): PlanItem = PlanItem(
            key = item.productId?.let { "p$it" } ?: "s${item.id}",
            productId = item.productId,
            snapshot = ProductSnapshot.fromJson(item.productSnapshotJson),
            quantity = item.quantity
        )

        /**
         * Gel maison calculé par l'outil (RAV-3) : [count] gels, valeurs **par gel** reprises de la recette (glucides,
         * sodium du sel ajouté, ratio utilisé). [index] rend la clé unique dans le plan.
         */
        fun homemade(recipe: HomemadeGelRecipe, count: Int, name: String, index: Int): PlanItem = PlanItem(
            key = "h$index",
            productId = null,
            snapshot = ProductSnapshot(
                name = name,
                type = ProductType.HOMEMADE_GEL,
                carbsG = recipe.gel.carbsGrams,
                sodiumMg = recipe.gel.sodiumMg.takeIf { it > 0.0 },
                fructoseRatio = recipe.gel.fructoseRatio
            ),
            quantity = count.toDouble()
        )
    }
}

/**
 * Décimales d'affichage d'une jauge (revue 013, M5) : le moins possible (0 à 2), mais assez pour que la valeur
 * affichée soit du même côté des bornes ± [tolerance] que l'état calculé (pas de « 90 g sur 100 g — Sous la cible »
 * pour 89,6 g).
 */
fun gaugeDecimals(planned: Double, target: Double, status: GaugeStatus, tolerance: Double): Int {
    if (target <= 0.0) return 0
    val lower = target * (1.0 - tolerance)
    val upper = target * (1.0 + tolerance)
    return (0..2).firstOrNull { decimals ->
        val shown = BigDecimal.valueOf(planned).setScale(decimals, RoundingMode.HALF_UP).toDouble()
        val shownStatus = when {
            shown < lower -> GaugeStatus.BELOW
            shown > upper -> GaugeStatus.ABOVE
            else -> GaugeStatus.IN_RANGE
        }
        shownStatus == status
    } ?: 2
}

/** Opérations pures sur la liste des lignes (ordre conservé, une ligne par clé). */
object FuelingPlanOps {
    /**
     * BUG-031 : lignes rattachées à un produit de [library] (non supprimé) reprises avec ses valeurs à jour ;
     * gels maison, produits supprimés ou absents gardent leur instantané. Renvoie [lines] si rien ne change.
     */
    fun withCurrentProducts(lines: List<PlanItem>, library: List<ProductEntity>): List<PlanItem> {
        val byId = library.associateBy { it.id }
        val updated = lines.map { line ->
            val product = line.productId?.let(byId::get) ?: return@map line
            val snapshot = ProductSnapshot.of(product)
            if (snapshot == line.snapshot) line else line.copy(snapshot = snapshot)
        }
        return if (updated == lines) lines else updated
    }

    /** Ajoute [delta] unités à la ligne [key] (créée depuis [template] si absente) ; une ligne à 0 disparaît. */
    fun adjust(lines: List<PlanItem>, key: String, delta: Double, template: PlanItem? = null): List<PlanItem> {
        val existing = lines.firstOrNull { it.key == key }
        return if (existing == null) {
            if (template == null || delta <= 0.0) lines else lines + template.copy(key = key, quantity = round(delta))
        } else {
            val quantity = round(existing.quantity + delta)
            if (quantity <= 0.0) {
                lines.filterNot { it.key == key }
            } else {
                lines.map { if (it.key == key) it.copy(quantity = quantity) else it }
            }
        }
    }

    /** Lignes d'une séance enregistrée ; deux éléments du même produit sont regroupés. */
    fun fromSession(items: List<SessionItemEntity>): List<PlanItem> =
        items.sortedBy { it.id }.map(PlanItem::of).groupBy { it.key }.map { (_, same) ->
            same.first().copy(quantity = round(same.sumOf { it.quantity }))
        }

    /** Prochain indice libre pour un gel maison (`h<n>`). */
    fun nextHomemadeIndex(lines: List<PlanItem>): Int {
        val used = lines.filter { it.key.startsWith("h") }.mapNotNull { it.key.drop(1).toIntOrNull() }
        return (used.maxOrNull() ?: 0) + 1
    }

    /** Quantités arrondies au centième (évite 0,30000000004 après des ½). */
    fun round(value: Double): Double = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
}
