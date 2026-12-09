package app.fuel.feature.fueling

import android.content.res.Resources
import app.fuel.R
import app.fuel.engine.EngineParameters
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.WarningCode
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
