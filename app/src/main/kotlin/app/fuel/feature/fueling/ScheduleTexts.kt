package app.fuel.feature.fueling

import android.content.res.Resources
import app.fuel.R
import app.fuel.engine.EngineParameters
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.WarningCode
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.engine.schedule.ScheduledIntake
import app.fuel.feature.session.SessionFormat
import app.fuel.feature.session.text

/**
 * Texte d'un avertissement de l'échéancier : `INTAKE_IN_NO_CARB_WINDOW` a une variante quand la fenêtre vaut pour toute
 * prise ([ScheduleParameters.windowsApplyToAllIntakes], natation ; relecture PO du 084-g, Q2, ticket 084-j), avec les
 * minutes lues dans les réglages effectifs de l'échéancier [schedule]. Les autres codes : texte commun.
 */
fun WarningCode.scheduleWarningText(resources: Resources, schedule: ScheduleParameters, p: EngineParameters): String =
    if (this == WarningCode.INTAKE_IN_NO_CARB_WINDOW && schedule.windowsApplyToAllIntakes) {
        resources.getString(
            R.string.engine_warning_intake_outside_stops_window,
            SessionFormat.number(schedule.noCarbFirstMinutes, 0),
            SessionFormat.number(schedule.noCarbLastMinutes, 0)
        )
    } else {
        text(resources, p)
    }

/** Repère d'une prise hors de la fenêtre sur sa ligne (RAV-4 CA2) ; variante « arrêts » comme [scheduleWarningText]. */
fun ScheduleParameters.outsideWindowLineText(resources: Resources): String = if (windowsApplyToAllIntakes) {
    resources.getString(
        R.string.schedule_intake_outside_stops_window,
        SessionFormat.number(noCarbFirstMinutes, 0),
        SessionFormat.number(noCarbLastMinutes, 0)
    )
} else {
    resources.getString(R.string.schedule_intake_no_carb_window)
}

/**
 * Avertissement « grosse prise d'un coup » (`LARGE_INTAKE`, ticket 119, T5b) : variante glucides si une prise dépasse le
 * seuil des glucides (même si l'eau dépasse aussi), sinon variante eau ; valeur = la plus grosse prise signalée, lue
 * dans l'échéancier (prédicats du moteur, aucun seuil recopié). [byHand] : échéancier modifié à la main (prises
 * déplacées ou ajoutées, voir `ScheduleUiState.largeIntakeByHand`). `null` si aucune prise n'est signalée.
 */
fun IntakeSchedule.largeIntakeWarningText(resources: Resources, byHand: Boolean): String? {
    intakes.filter { largeCarbsIntake(it) }.maxOfOrNull { it.carbsGrams }?.let { carbs ->
        val id = if (byHand) {
            R.string.engine_warning_large_intake_carbs_by_hand
        } else {
            R.string.engine_warning_large_intake_carbs
        }
        return resources.getString(id, SessionFormat.number(carbs, 0))
    }
    val water = intakes.filter { largeWaterIntake(it) }.maxOfOrNull { it.waterMl } ?: return null
    val id = if (byHand) {
        R.string.engine_warning_large_intake_water_by_hand
    } else {
        R.string.engine_warning_large_intake_water
    }
    return resources.getString(id, SessionFormat.number(water, 0))
}

/**
 * Aucun arrêt possible à l'intervalle choisi (ticket 119, D2 et T6) : texte propre aux arrêts à la place du texte
 * générique de `ITEMS_NOT_SCHEDULED`, quand la fenêtre vaut pour toute prise (`windowsApplyToAllIntakes`, natation) et
 * que l'échéancier du moteur n'a aucun créneau à cet intervalle (`IntakeScheduler.carbSlots`). [sportIntervalMinutes] :
 * intervalle du sport, proposé à la place. `null` sinon (vélo, course, trail : texte générique inchangé).
 */
fun IntakeSchedule.noStopsText(resources: Resources, sportIntervalMinutes: Double): String? {
    if (WarningCode.ITEMS_NOT_SCHEDULED !in warnings || !parameters.windowsApplyToAllIntakes) return null
    if (IntakeScheduler(parameters).carbSlots(durationMinutes, intervalMinutes).isNotEmpty()) return null
    return resources.getString(
        R.string.schedule_no_stops,
        SessionFormat.number(intervalMinutes, 0),
        SessionFormat.number(parameters.noCarbFirstMinutes, 0),
        SessionFormat.number(parameters.noCarbLastMinutes, 0),
        SessionFormat.number(sportIntervalMinutes, 0)
    )
}

/** Repère d'une grosse prise sur sa ligne (ticket 119, T5a) ; `null` si [intake] n'est pas signalée. */
fun IntakeSchedule.largeIntakeLineText(resources: Resources, intake: ScheduledIntake): String? =
    if (largeIntake(intake)) resources.getString(R.string.schedule_large_intake) else null
