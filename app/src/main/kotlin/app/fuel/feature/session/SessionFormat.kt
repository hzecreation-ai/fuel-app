package app.fuel.feature.session

import android.content.res.Resources
import app.fuel.R
import app.fuel.engine.CalcStep
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/** Mise en forme des nombres pour l'affichage (français, PRO-4 : unités métriques). */
object SessionFormat {
    private val locale: Locale = Locale.FRANCE

    /**
     * Séparateur des milliers (BUG-101, décision du designer du 03/12/2026, §1.3) : espace insécable U+00A0, fixée
     * ici plutôt que tirée du CLDR (U+202F sur Android récent et sur la JVM des tests, U+00A0 sur d'anciens Android).
     * U+202F est trop étroite dans Google Sans Flex : « 1 500 » s'y lit « 1500 ».
     */
    const val THOUSANDS_SEPARATOR: Char = ' '

    /** Symboles français, séparateur des milliers et signe moins fixés (même rendu sur tous les appareils). */
    private val symbols: DecimalFormatSymbols = DecimalFormatSymbols(locale).apply {
        groupingSeparator = THOUSANDS_SEPARATOR
        minusSign = '-'
    }

    /**
     * Nombre avec au plus [maxDecimals] décimales, séparateur français (« 1 234,5 »), milliers groupés dès 1 000 par
     * [THOUSANDS_SEPARATOR] (partie entière seulement). Arrondi au demi supérieur par défaut (`HALF_UP`, revue 014) :
     * 350,5 mg s'affiche « 351 mg » partout, comme les jauges (`gaugeDecimals`). Seul formateur de nombres pour
     * l'affichage (BUG-101) : `IntervalsStepFormat` y délègue avec son propre [roundingMode].
     */
    fun number(value: Double, maxDecimals: Int = 0, roundingMode: RoundingMode = RoundingMode.HALF_UP): String =
        (NumberFormat.getNumberInstance(locale) as DecimalFormat).apply {
            decimalFormatSymbols = symbols
            isGroupingUsed = true
            maximumFractionDigits = maxDecimals
            minimumFractionDigits = 0
            this.roundingMode = roundingMode
        }.format(value)

    /** Jour court (« ven. 28 nov. »), pour une date de départ au-delà de demain (ticket 018). */
    fun day(date: java.time.LocalDate): String =
        java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", locale).format(date)

    /** Décimales affichées selon l'unité d'une étape. */
    fun decimals(unit: StepUnit, value: Double): Int = when (unit) {
        StepUnit.RATIO, StepUnit.HOURS -> 2
        StepUnit.KILOMETERS, StepUnit.KILOMETERS_PER_HOUR, StepUnit.RPE, StepUnit.CELSIUS, StepUnit.KILOGRAMS -> 1
        StepUnit.PERCENT -> if (value < 10) 1 else 0
        else -> 0
    }

    /** Étapes qui sont des parts (ratio 0–1) : affichées en pourcentage (R10). */
    private val SHARE_STEPS = setOf(StepId.CARB_SHARE, StepId.REPLACEMENT_FACTOR)

    /** Valeur d'une étape avec son unité (« 147 W », « 60 % », « 1 h 25 »). */
    fun step(resources: Resources, step: CalcStep): String = when {
        step.unit == StepUnit.HOURS -> duration(resources, step.value * 60)

        step.unit == StepUnit.RATIO && step.id in SHARE_STEPS ->
            resources.getString(StepUnit.PERCENT.formatRes(), number(step.value * 100))

        else -> resources.getString(step.unit.formatRes(), number(step.value, decimals(step.unit, step.value)))
    }

    /**
     * Durée « 1 h 25 », « 45 min ». [wholeHours] : une heure ronde s'écrit « 1 h » au lieu de « 1 h 00 » (dans une
     * phrase, relecture PO du 084-g) ; la valeur par défaut garde « 1 h 00 » (colonnes alignées, autres écrans).
     */
    fun duration(resources: Resources, minutes: Double, wholeHours: Boolean = false): String {
        val total = minutes.roundToInt()
        return when {
            total < 60 -> resources.getString(R.string.duration_min, total.toString())
            wholeHours && total % 60 == 0 -> resources.getString(R.string.duration_h, (total / 60).toString())
            else -> resources.getString(R.string.duration_h_min, (total / 60).toString(), "%02d".format(total % 60))
        }
    }
}
