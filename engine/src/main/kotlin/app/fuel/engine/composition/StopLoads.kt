package app.fuel.engine.composition

import kotlin.math.abs
import kotlin.math.floor

/**
 * Charge par arrêt d'un plan (BUG-209, ticket 119) : la **même** répartition que l'échéancier, pour que la composition
 * prévoie les prises que l'échéancier posera. Fichier neutre de `composition` : `schedule` en dépend déjà, l'inverse
 * créerait un cycle.
 *
 * Pose des solides ([assignUnits]) : celle de `IntakeScheduler` depuis le ticket 084, extraite sans changement (corpus
 * v7 et v8 inchangés). Boissons : fractionnées à parts égales sur les arrêts (sucrées sur les créneaux des glucides,
 * eau plate sur les mêmes créneaux quand les fenêtres valent pour toutes les prises : seule configuration où une limite
 * par arrêt est définie, voir [StopLimits]).
 */
internal object StopLoads {
    private const val EPSILON = 1e-9

    /** Une unité posée : [unit] (quantité 1, ou la fraction restante) va au créneau d'indice [slot]. */
    data class Placed(val unit: PlanLine, val slot: Int)

    /** Plus forte charge d'un arrêt : glucides (g) et eau (mL), pas forcément au même arrêt. */
    data class MaxLoad(val carbsGrams: Double, val waterMl: Double)

    /** Solides glucidiques du plan, dans l'ordre de pose : glucides décroissants, puis identifiant. */
    fun carbSolids(lines: List<PlanLine>): List<PlanLine> = lines
        .filter { it.quantity > 0.0 && !it.item.isDrink && it.item.carbsGrams > 0.0 }
        .sortedBy { it.item.id }
        .sortedWith(compareBy({ -it.item.carbsGrams }, { it.item.id }))

    /**
     * Pose unité par unité de [lines] (déjà dans l'ordre de pose) sur [slotCount] créneaux (≥ 1) : unités entières,
     * puis la fraction restante comme dernière « unité » (BUG-011). La j-ème des k unités d'un produit vise le créneau
     * ⌊(j + ½) × m / k⌋ ; parmi les créneaux les moins chargés selon [load], le plus proche de cette position, puis le
     * premier.
     */
    fun assignUnits(lines: List<PlanLine>, slotCount: Int, load: (FuelItem) -> Double): List<Placed> {
        require(slotCount > 0) { "slotCount must be > 0" }
        val units = lines.flatMap { (item, quantity) ->
            val whole = floor(quantity + EPSILON).toInt()
            val rest = quantity - whole
            val partial = if (rest > EPSILON) listOf(PlanLine(item, rest)) else emptyList()
            List(whole) { PlanLine(item, 1.0) } + partial
        }
        val loads = DoubleArray(slotCount)
        val unitsPerItem = units.groupingBy { it.item.id }.eachCount()
        val rank = mutableMapOf<String, Int>()
        return units.map { unit ->
            val j = rank.merge(unit.item.id, 1, Int::plus)!! - 1
            val ideal = floor((j + 0.5) * slotCount / unitsPerItem.getValue(unit.item.id)).toInt()
            val minLoad = loads.min()
            val chosen = (0 until slotCount)
                .filter { loads[it] <= minLoad + EPSILON }
                .minWith(compareBy({ abs(it - ideal) }, { it }))
            loads[chosen] += load(unit.item) * unit.quantity
            Placed(unit, chosen)
        }
    }

    /**
     * Plus forte charge par arrêt de [lines] posées sur [stops] arrêts : glucides = solides posés par [assignUnits]
     * + boissons sucrées ÷ arrêts ; eau = eau des boissons ÷ arrêts. Sans arrêt ([stops] ≤ 0), un plan qui apporte
     * des glucides ou de l'eau a une charge infinie (rien ne peut être pris).
     */
    fun max(lines: List<PlanLine>, stops: Int): MaxLoad {
        val active = lines.filter { it.quantity > 0.0 }
        val drinkCarbs = active.filter { it.item.isDrink }.sumOf { it.item.carbsGrams * it.quantity }
        val drinkWater = active.filter { it.item.isDrink }.sumOf { it.item.waterMl * it.quantity }
        val solids = carbSolids(active)
        if (stops <= 0) {
            val carbs = drinkCarbs + solids.sumOf { it.item.carbsGrams * it.quantity }
            return MaxLoad(
                if (carbs > 0.0) Double.POSITIVE_INFINITY else 0.0,
                if (drinkWater > 0.0) Double.POSITIVE_INFINITY else 0.0
            )
        }
        val solidCarbs = DoubleArray(stops)
        assignUnits(solids, stops) { it.carbsGrams }.forEach { (unit, slot) ->
            solidCarbs[slot] += unit.item.carbsGrams * unit.quantity
        }
        return MaxLoad(solidCarbs.max() + drinkCarbs / stops, drinkWater / stops)
    }
}
