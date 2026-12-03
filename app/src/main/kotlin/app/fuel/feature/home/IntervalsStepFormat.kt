package app.fuel.feature.home

import app.fuel.feature.session.SessionFormat
import app.fuel.network.intervals.StepTarget
import app.fuel.network.intervals.WorkoutStep
import java.math.RoundingMode
import kotlin.math.roundToLong

/**
 * Textes des étapes d'une séance Intervals.icu (ticket 082, détail) : durée, distance et cible **telles qu'écrites dans
 * Intervals.icu** (puissance en % FTP ou W, zones, FC, allure). Pur, testé en JVM ; textes français (l'appli n'existe
 * qu'en français), comme `SessionFormat`. Un nombre et son unité sont séparés par une espace insécable.
 */
object IntervalsStepFormat {
    private const val NBSP = ' '
    private const val SEPARATOR = " · "
    private const val ARROW = " → "
    private const val MINUTE = 60L
    private const val HOUR = 3600L
    private const val KM = 1000.0

    /**
     * Formateur commun (BUG-101 : milliers séparés par U+00A0 dès 1 000), arrondi au pair (`HALF_EVEN`) comme avant :
     * les valeurs viennent telles quelles d'Intervals.icu.
     */
    private fun number(value: Double, decimals: Int = 1): String =
        SessionFormat.number(value, decimals, RoundingMode.HALF_EVEN)

    /** « 15 s », « 3 min », « 3 min 45 s », « 1 h », « 1 h 05 ». */
    fun duration(seconds: Double): String {
        val total = seconds.roundToLong().coerceAtLeast(0)
        val h = total / HOUR
        val m = (total % HOUR) / MINUTE
        val s = total % MINUTE
        return when {
            h > 0 && m == 0L -> "$h${NBSP}h"
            h > 0 -> "$h${NBSP}h$NBSP${m.toString().padStart(2, '0')}"
            m > 0 && s == 0L -> "$m${NBSP}min"
            m > 0 -> "$m${NBSP}min$NBSP$s${NBSP}s"
            else -> "$s${NBSP}s"
        }
    }

    /** « 400 m », « 1,5 km ». */
    fun distance(meters: Double): String =
        if (meters >= KM) "${number(meters / KM)}${NBSP}km" else "${number(meters, 0)}${NBSP}m"

    /** Cible : « 106 % », « 50 → 75 % », « 250 W », « Z2 », « 85 % FC seuil », « Z2 FC », « 90 % allure ». */
    fun target(target: StepTarget): String {
        val values = if (target.isRange) {
            "${number(target.start)}$ARROW${number(target.end)}"
        } else {
            number(target.start)
        }
        val zones = if (target.isRange) {
            "Z${number(target.start, 0)}${ARROW}Z${number(target.end, 0)}"
        } else {
            "Z${number(target.start, 0)}"
        }
        return when (target.units) {
            "%ftp" -> "$values$NBSP%"
            "w", "watts" -> "$values${NBSP}W"
            "power_zone" -> zones
            "%lthr" -> "$values$NBSP% FC seuil"
            "%hr" -> "$values$NBSP% FC max"
            "hr_zone" -> "$zones FC"
            "%pace" -> "$values$NBSP% allure"
            "pace_zone" -> "$zones allure"
            else -> "$values$NBSP${target.units}"
        }
    }

    /** Valeur d'une étape simple : « 15 min · 50 → 75 % », « 400 m · 90 % allure », « 5 min · libre ». */
    fun value(step: WorkoutStep.Single): String {
        val amount = step.durationSec?.let(::duration) ?: step.distanceMeters?.let(::distance)
        val intensity = when {
            step.freeride -> "libre"
            else -> step.target?.let(::target)
        }
        return listOfNotNull(amount, intensity).joinToString(SEPARATOR)
    }
}
