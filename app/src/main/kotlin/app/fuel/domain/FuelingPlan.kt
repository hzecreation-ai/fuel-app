package app.fuel.domain

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.Stock
import app.fuel.data.repository.PlannedItem
import app.fuel.engine.CompositionParameters
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.GaugeStatus
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.multisport.MultisportLeg
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.ceil
import kotlin.math.floor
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
 * @property quantity nombre d'unités ; pour une boisson, nombre de contenants (fraction possible : 250 mL d'un
 * bidon de 750 mL = 1/3), toujours affiché en mL (ticket 028).
 */
@Serializable
data class PlanItem(val key: String, val productId: Long?, val snapshot: ProductSnapshot, val quantity: Double) {
    val fuelItem: FuelItem get() = snapshot.toFuelItem(key)

    val line: PlanLine get() = PlanLine(fuelItem, quantity)

    /** Volume d'un contenant de boisson (mL) ; `null` pour un autre produit (ou une boisson sans volume). */
    val drinkVolumeMl: Double? get() = drinkVolumeOf(snapshot)

    /** Volume total d'une boisson du plan (mL), arrondi au mL ; `null` pour un autre produit. */
    val drinkMl: Long? get() = drinkVolumeMl?.let { Math.round(it * quantity) }

    /** Pas d'ajout / retrait : 250 mL pour une boisson (ticket 028), une unité sinon. */
    val step: Double get() = drinkVolumeMl?.let { DRINK_STEP_ML / it } ?: 1.0

    fun toPlannedItem(): PlannedItem = PlannedItem(productId, snapshot, quantity)

    companion object {
        /** Pas d'une boisson (mL), comme la proposition du moteur (`CompositionParameters.drinkStepMl`). */
        const val DRINK_STEP_ML: Double = 250.0

        fun drinkVolumeOf(snapshot: ProductSnapshot): Double? =
            snapshot.volumeMl?.takeIf { snapshot.type == ProductType.DRINK && it > 0.0 && it.isFinite() }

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
 * pour 89,6 g). [lowerTolerance] : borne basse propre au sodium (− 20 %, BUG-042), [tolerance] sinon.
 */
fun gaugeDecimals(
    planned: Double,
    target: Double,
    status: GaugeStatus,
    tolerance: Double,
    lowerTolerance: Double = tolerance
): Int {
    if (target <= 0.0 || status == GaugeStatus.BY_THIRST) return 0
    val lower = target * (1.0 - lowerTolerance)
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

/**
 * Sortie courte (ticket 028, CA5) : sous `minDrinkPlanMinutes`, pas de plan de boisson imposé. Seuil de 60 min pour une
 * séance enregistrée jusqu'à la version 5 du moteur ; 0 depuis BUG-082 (l'eau est proposée quelle que soit la durée) :
 * jamais vrai pour une séance récente.
 */
fun isShortSession(durationHours: Double, parameters: CompositionParameters): Boolean =
    durationHours * MINUTES_PER_HOUR < parameters.minDrinkPlanMinutes - 1e-9

private const val MINUTES_PER_HOUR = 60.0

/** Opérations pures sur la liste des lignes (ordre conservé, une ligne par clé). */
object FuelingPlanOps {
    /**
     * Ticket 050 : unités disponibles par clé de plan, pour limiter « Proposer un plan » au stock. Seuls les produits
     * dont le stock est suivi y figurent (stock renseigné, type suivi : jamais une boisson, `Stock.tracks`) ; les
     * autres sont sans limite. Le stock lu est celui du moment : aucune réservation.
     */
    fun stockLimits(products: List<ProductEntity>): Map<String, Double> = products
        .filter { Stock.tracks(it.type) }
        .mapNotNull { product -> product.stock?.let { PlanItem.keyOf(product) to it } }
        .toMap()

    /**
     * Ticket 085-d2 (architecte du 085-d § 5) : [stockLimits] diminué des quantités déjà prévues ailleurs dans la même
     * séance ([reserved] : lignes de l'autre segment d'un triathlon), jamais sous 0. Sinon « Proposer un plan » pour la
     * course proposerait les gels déjà emportés sur le vélo.
     */
    fun stockLimits(products: List<ProductEntity>, reserved: List<PlanItem>): Map<String, Double> {
        val used = reserved.groupBy { it.key }.mapValues { (_, lines) -> lines.sumOf { it.quantity } }
        return stockLimits(products).mapValues { (key, stock) -> maxOf(0.0, round(stock - (used[key] ?: 0.0))) }
    }

    /**
     * Ticket 085-d2 : lignes d'un triathlon enregistré, par segment (`session_item.segmentPosition`), chaque segment
     * regroupé comme [fromSession]. Un élément sans segment connu (ne devrait pas exister) va dans [default].
     */
    fun fromSessionByLeg(
        items: List<SessionItemEntity>,
        legs: List<MultisportLeg>,
        default: MultisportLeg
    ): Map<MultisportLeg, List<PlanItem>> = items
        .groupBy { item -> legs.firstOrNull { it.position == item.segmentPosition } ?: default }
        .mapValues { (_, legItems) -> fromSession(legItems) }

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

    /**
     * Ajoute [delta] unités à la ligne [key] (créée depuis [template] si absente) ; une ligne à 0 disparaît.
     * Boisson (ticket 028) : [delta] compte des pas de 250 mL et le volume retombe sur un multiple de 250 mL
     * (375 mL + 1 pas = 500 mL ; 375 mL − 1 pas = 250 mL).
     */
    fun adjust(lines: List<PlanItem>, key: String, delta: Double, template: PlanItem? = null): List<PlanItem> {
        val existing = lines.firstOrNull { it.key == key }
        return if (existing == null) {
            if (template == null || delta <= 0.0) {
                lines
            } else {
                lines + template.copy(key = key, quantity = stepped(template.copy(quantity = 0.0), delta))
            }
        } else {
            val quantity = stepped(existing, delta)
            if (quantity <= EPSILON) {
                lines.filterNot { it.key == key }
            } else {
                lines.map { if (it.key == key) it.copy(quantity = quantity) else it }
            }
        }
    }

    /** Lignes d'une séance enregistrée ; deux éléments du même produit sont regroupés. */
    fun fromSession(items: List<SessionItemEntity>): List<PlanItem> =
        items.sortedBy { it.id }.map(PlanItem::of).groupBy { it.key }.map { (_, same) ->
            val first = same.first()
            first.copy(quantity = roundFor(first, same.sumOf { it.quantity }))
        }

    /** [quantity] de [line] arrondie : au mL près pour une boisson, au centième sinon. */
    fun roundFor(line: PlanItem, quantity: Double): Double {
        val volume = line.drinkVolumeMl ?: return round(quantity)
        return Math.round(quantity * volume) / volume
    }

    /** Quantités arrondies au centième (évite 0,30000000004 après des ½). */
    fun round(value: Double): Double = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()

    private fun stepped(line: PlanItem, delta: Double): Double {
        val volume = line.drinkVolumeMl ?: return round(line.quantity + delta)
        val steps = Math.rint(delta / line.step)
        val grid = line.quantity * volume / PlanItem.DRINK_STEP_ML
        val base = if (steps > 0.0) floor(grid + EPSILON) else ceil(grid - EPSILON)
        return maxOf(0.0, (base + steps) * PlanItem.DRINK_STEP_ML) / volume
    }

    private const val EPSILON = 1e-6
}

/**
 * Horaires des prises enregistrés : des prises, ou un rythme enregistré pour un plan fait seulement de boissons (aucune
 * prise : le rythme vaut horaires enregistrés). Partagé avec l'accueil, qui n'affiche « lecture » qu'à cette condition
 * (ticket 040).
 */
fun hasSavedSchedule(details: SessionDetails, lines: List<PlanItem>): Boolean = details.intakes.isNotEmpty() ||
    (details.session.hydrationRhythmMin != null && lines.all { it.drinkVolumeMl != null })
