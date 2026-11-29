package app.fuel.engine.schedule

import app.fuel.engine.EngineParameters
import app.fuel.engine.ScheduleParameters
import kotlin.math.abs

/**
 * Un rappel à envoyer pendant la séance (préparé pour le ticket 015, qui programme les notifications).
 *
 * @property intake prise de solides à rappeler, `null` pour un rappel de boisson seul.
 * @property drink « + boire » : un plan de boisson est actif (rappel boisson intégré au rappel de prise, CA4).
 * @property container contenant à finir (« Bidon 1 à finir »), seul ou fusionné avec une prise.
 * @property sipMl rappel « gorgées » seul (option désactivée par défaut) : volume à boire.
 */
data class PlannedReminder(
    val atMinutes: Double,
    val intake: ScheduledIntake? = null,
    val drink: Boolean = false,
    val container: ContainerMilestone? = null,
    val sipMl: Double? = null
)

/**
 * Rappels de la séance (ticket 028, CA4) : prises de solides, repères « contenant à finir » et, en option, gorgées.
 *
 * - Par défaut, le rappel boisson est **intégré** aux rappels de prise (« Gel + boire ») et un rappel « bidon à
 *   finir » est envoyé à l'heure où chaque contenant devrait être fini — sauf le dernier, fini à l'arrivée.
 * - Option « gorgées » (désactivée par défaut) : un rappel toutes les N min.
 * - Un rappel de boisson à ± `reminderMergeWindowMinutes` (3 min) d'un rappel de prise est fusionné avec la prise
 *   la plus proche ; une gorgée proche d'un rappel « contenant à finir » est absorbée par lui.
 * - Sortie courte ou plan sans boisson ([HydrationTrack.planned] faux) : aucun rappel de boisson.
 */
class ReminderPlanner(private val parameters: ScheduleParameters = EngineParameters.DEFAULT.schedule) {

    fun plan(
        schedule: IntakeSchedule,
        hydration: HydrationTrack?,
        sipsEnabled: Boolean = false
    ): List<PlannedReminder> {
        val active = hydration?.planned == true
        val window = parameters.reminderMergeWindowMinutes + EPSILON
        val intakes = schedule.intakes.map {
            PlannedReminder(it.atMinutes, intake = it, drink = active)
        }.toMutableList()
        val alone = mutableListOf<PlannedReminder>()
        if (hydration != null && active) {
            val end = hydration.durationMinutes - EPSILON
            for (container in hydration.containers.filter { it.finishAtMinutes < end }) {
                val nearest = nearest(intakes, container.finishAtMinutes, window)
                if (nearest != null && intakes[nearest].container == null) {
                    intakes[nearest] = intakes[nearest].copy(container = container)
                } else {
                    alone += PlannedReminder(container.finishAtMinutes, container = container)
                }
            }
            if (sipsEnabled) {
                for (at in hydration.sipTimes) {
                    val near = nearest(intakes, at, window) != null || nearest(alone, at, window) != null
                    if (!near) alone += PlannedReminder(at, sipMl = hydration.sipMl)
                }
            }
        }
        return (intakes + alone).sortedWith(compareBy({ it.atMinutes }, { if (it.intake != null) 0 else 1 }))
    }

    /** Indice du rappel de [reminders] le plus proche de [at] à moins de [window] (le plus tôt en cas d'égalité). */
    private fun nearest(reminders: List<PlannedReminder>, at: Double, window: Double): Int? = reminders.indices
        .filter { abs(reminders[it].atMinutes - at) <= window }
        .minWithOrNull(compareBy({ abs(reminders[it].atMinutes - at) }, { reminders[it].atMinutes }))

    private companion object {
        const val EPSILON = 1e-9
    }
}
