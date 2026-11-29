package app.fuel.engine.schedule

import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.composition.PlanLine
import kotlin.math.abs
import kotlin.math.floor

/**
 * Repère « contenant fini vers… » (bidon ou flasque, le nom est choisi par l'appli selon le sport).
 *
 * @property number numéro du contenant, de 1 à n, dans l'ordre où on les boit.
 * @property itemId produit bu.
 * @property volumeMl volume de ce contenant (le dernier d'un produit peut être partiel, ex. 250 mL).
 * @property finishAtMinutes heure (depuis le départ) à laquelle il est fini en buvant au débit régulier.
 */
data class ContainerMilestone(val number: Int, val itemId: String, val volumeMl: Double, val finishAtMinutes: Double)

/**
 * Hydratation en rythme continu (ticket 028) : les boissons ne sont plus des prises ponctuelles ; on boit
 * [sipMl] toutes les [rhythmMinutes] minutes (2 à 4 gorgées), la soif restant le guide.
 *
 * @property planned `false` pour une sortie courte (< `minHydrationPlanMinutes`) ou un plan sans boisson : pas de
 * plan de boisson imposé, on boit selon la soif ([sipTimes] et [containers] sont alors vides).
 * @property drinks boissons du plan (quantités en contenants).
 * @property totalMl / [mlPerHour] volume total et débit ; le débit ne dépend pas du rythme (CA3).
 * @property sipTimes instants des gorgées (multiples du rythme, strictement avant la fin) ; servent à l'option
 * « gorgées » des rappels, désactivée par défaut.
 */
data class HydrationTrack(
    val durationMinutes: Double,
    val rhythmMinutes: Double,
    val planned: Boolean,
    val shortSession: Boolean,
    val drinks: List<PlanLine>,
    val totalMl: Double,
    val mlPerHour: Double,
    val sipMl: Double,
    val carbsGrams: Double,
    val sodiumMg: Double,
    val sipTimes: List<Double>,
    val containers: List<ContainerMilestone>,
    val engineVersion: Int
)

/**
 * Piste « hydratation » séparée des créneaux de prise (ticket 028, CA2–CA3, CA5). Fonction pure et déterministe.
 *
 * Débit régulier sur toute la séance : volume total ÷ durée ; une gorgée-repère toutes les N min (10, 15 ou 20) vaut
 * débit × N. Les contenants sont bus dans l'ordre des lignes (unités entières d'abord, puis la fraction restante) ;
 * chacun est fini quand le volume bu atteint son cumul. Le volume total est celui du plan : aucun plafond d'eau
 * n'est modifié (ils sont contrôlés par la composition, ticket 006).
 */
class HydrationRhythm(private val parameters: ScheduleParameters = EngineParameters.DEFAULT.schedule) {

    /**
     * @param lines lignes du plan ; seules les boissons (eau > 0) sont prises en compte.
     * @param rhythmMinutes rythme ; `null` ⇒ 10 min par défaut. Doit être l'un des choix proposés.
     */
    fun plan(
        lines: List<PlanLine>,
        durationMinutes: Double,
        rhythmMinutes: Double? = null
    ): EngineResult<HydrationTrack> {
        val rhythm = rhythmMinutes ?: parameters.defaultHydrationRhythmMinutes
        val errors = mutableListOf<InputError>()
        when {
            !(durationMinutes > 0.0) -> errors += InputError.DURATION_NOT_POSITIVE
            durationMinutes < parameters.minDurationMinutes -> errors += InputError.DURATION_TOO_SHORT
            !(durationMinutes <= parameters.maxDurationMinutes) -> errors += InputError.DURATION_TOO_LONG
        }
        if (parameters.hydrationRhythmChoicesMinutes.none { abs(it - rhythm) <= EPSILON }) {
            errors += InputError.HYDRATION_RHYTHM_OUT_OF_RANGE
        }
        val badItem = lines.any { !(it.item.waterMl >= 0.0 && it.item.waterMl.isFinite()) }
        if (badItem) errors += InputError.ITEM_WATER_OUT_OF_RANGE
        if (lines.any { !(it.quantity >= 0.0 && it.quantity <= parameters.maxQuantity) }) {
            errors += InputError.QUANTITY_OUT_OF_RANGE
        }
        if (errors.isNotEmpty()) return EngineResult.Invalid(errors)

        val drinks = lines.filter { it.item.isDrink && it.quantity > EPSILON }
        val totalMl = drinks.sumOf { it.item.waterMl * it.quantity }
        val shortSession = durationMinutes < parameters.minHydrationPlanMinutes - EPSILON
        val planned = !shortSession && totalMl > EPSILON
        val sipTimes = if (planned) sipTimes(durationMinutes, rhythm) else emptyList()
        val containers = if (planned) containers(drinks, totalMl, durationMinutes) else emptyList()
        return EngineResult.Success(
            HydrationTrack(
                durationMinutes = durationMinutes,
                rhythmMinutes = rhythm,
                planned = planned,
                shortSession = shortSession,
                drinks = drinks,
                totalMl = totalMl,
                mlPerHour = totalMl / durationMinutes * MINUTES_PER_HOUR,
                sipMl = totalMl / durationMinutes * rhythm,
                carbsGrams = drinks.sumOf { it.item.carbsGrams * it.quantity },
                sodiumMg = drinks.sumOf { it.item.sodiumMg * it.quantity },
                sipTimes = sipTimes,
                containers = containers,
                engineVersion = ENGINE_VERSION
            )
        )
    }

    /** k × rythme, strictement avant la fin (même règle que les créneaux de l'échéancier). */
    private fun sipTimes(durationMinutes: Double, rhythm: Double): List<Double> {
        var count = floor(durationMinutes / rhythm).toInt()
        if (count * rhythm >= durationMinutes - EPSILON) count--
        return (1..count).map { it * rhythm }
    }

    private fun containers(drinks: List<PlanLine>, totalMl: Double, durationMinutes: Double): List<ContainerMilestone> {
        val result = mutableListOf<ContainerMilestone>()
        var cumulative = 0.0
        for ((item, quantity) in drinks) {
            val whole = floor(quantity + EPSILON).toInt()
            val rest = quantity - whole
            val volumes =
                List(whole) { item.waterMl } + if (rest > EPSILON) listOf(item.waterMl * rest) else emptyList()
            for (volume in volumes) {
                cumulative += volume
                val finish = minOf(cumulative / totalMl * durationMinutes, durationMinutes)
                result += ContainerMilestone(result.size + 1, item.id, volume, finish)
            }
        }
        return result
    }

    private companion object {
        const val EPSILON = 1e-9
        const val MINUTES_PER_HOUR = 60.0
    }
}
