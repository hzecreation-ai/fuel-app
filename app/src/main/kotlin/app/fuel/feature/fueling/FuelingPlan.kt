package app.fuel.feature.fueling

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.repository.PlannedItem
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.GaugeStatus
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
 * - `h<n>` : gel maison de l'ancien outil (retiré au ticket 029), seulement dans un plan en cours restauré ;
 * - `s<id>` : élément d'une séance enregistrée sans produit en bibliothèque (ancien gel maison, produit purgé).
 * @property productId produit de la bibliothèque, `null` pour un élément orphelin (ancien gel maison compris).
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
     * éléments sans produit, produits supprimés ou absents gardent leur instantané. Renvoie [lines] si rien ne change.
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

    /** Clés des lignes rattachées à un modèle (produit générique) de [library] (ticket 029, CA4). */
    fun modelLineKeys(lines: List<PlanItem>, library: List<ProductEntity>): Set<String> {
        val models = library.filter { it.isBuiltIn }.map { it.id }.toSet()
        return lines.filter { it.productId in models }.map { it.key }.toSet()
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

    /** Quantités arrondies au centième (évite 0,30000000004 après des ½). */
    fun round(value: Double): Double = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
}
