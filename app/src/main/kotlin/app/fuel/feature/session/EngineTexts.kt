package app.fuel.feature.session

import android.content.res.Resources
import app.fuel.R
import app.fuel.domain.SessionCalculation
import app.fuel.engine.AssumptionCode
import app.fuel.engine.EngineParameters
import app.fuel.engine.InputError
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.Sport
import app.fuel.engine.SportRules
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.PlanEvaluation
import app.fuel.engine.session.AdviceWarning
import app.fuel.engine.session.AfterAdvice
import app.fuel.engine.session.BeforeAdvice
import app.fuel.engine.session.CarbMethod
import app.fuel.engine.session.CarbSnackAdvice
import app.fuel.engine.session.IntakesDuringEffort

// Textes des codes du moteur avec leurs valeurs chiffrées, lues dans les paramètres du moteur (et non recopiées
// dans les chaînes) : un garde-fou changé côté moteur est affiché tel quel. Les chaînes concernées portent des
// arguments %1$s / %2$s (res/values/strings_engine.xml) ; test : EngineStringsTest.

private fun n(value: Double, decimals: Int = 2): String = SessionFormat.number(value, decimals)

/** Arguments de format du texte d'un avertissement (vide si le texte n'a pas de valeur). */
fun WarningCode.formatArgs(p: EngineParameters = EngineParameters.DEFAULT): List<String> = when (this) {
    WarningCode.EXPECTED_LOSS_ABOVE_TARGET -> listOf(n(p.hydration.allowedBodyMassLossFraction * 100, 1))

    WarningCode.GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT -> listOf(
        n(p.composition.singleTransporterGlucoseLimitGramsPerHour)
    )

    WarningCode.PLANNED_WATER_ABOVE_MAX_WITHOUT_ESTIMATE -> listOf(n(p.composition.fallbackMaxWaterMlPerHour))

    // Valeurs de repli, sans séance ni plan connus (le plafond absolu) : l'appli affiche ces deux textes avec les
    // valeurs de la séance ([cappedAtSoftCapText]) ou du plan ([planWarningText]) (BUG-172).
    WarningCode.CAPPED_AT_SOFT_CAP -> listOf(n(p.cycling.softCapGramsPerHour, 0))

    WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP -> listOf(
        n(p.composition.carbsSoftCapGramsPerHour, 0),
        n(p.composition.carbsSoftCapGramsPerHour, 0)
    )

    else -> emptyList()
}

/**
 * Variante du texte « cible ramenée au plafond » (`CAPPED_AT_SOFT_CAP`, BUG-172, décision du porteur du 02/12/2026).
 * La case « intestin entraîné » changerait le plafond ⇔ `softCapAt(d, true) > softCapAt(d, false)`.
 */
enum class CappedTextVariant {
    /** A. Vélo, la case ne change rien et le plafond de la durée est sous le plafond absolu (effort court). */
    SHORT_EFFORT,

    /** B. Vélo avec puissance, case non cochée, la case changerait le plafond. */
    TRAINED_GUT_WOULD_HELP,

    /** C. Vélo avec puissance, case cochée (ou plafond absolu déjà atteint). */
    TRAINED_GUT,

    /** D. Course ou trail. */
    RUNNING,

    /** E. Natation (ticket 084-f) : plafond propre au sport, prises à l'arrêt. */
    SWIMMING
}

private const val CAP_EPSILON = 1e-9
private const val MINUTES_PER_HOUR = 60.0

/**
 * Variante du texte « plafonné » de [this] (BUG-172).
 *
 * Hypothèses du développeur (cas non décrits par la décision) : un vélo sans capteur (matrice plafonnée à 90 g/h,
 * case sans effet) prend la variante A ; un vélo dont la case ne change rien mais dont le plafond est déjà le plafond
 * absolu (séance enregistrée avant la version 7 du moteur, plafond fixe de 120 g/h) prend la variante C.
 */
fun SessionCalculation.cappedTextVariant(): CappedTextVariant {
    // `when` exhaustif (ticket 083) : un nouveau sport doit choisir son texte.
    val fixed = when (request.sport) {
        Sport.CYCLING -> null

        Sport.RUNNING, Sport.TRAIL -> CappedTextVariant.RUNNING

        // Natation : texte propre (ticket 084-f, note de la revue du 084-c : la variante D dit « à pied »).
        Sport.SWIMMING -> CappedTextVariant.SWIMMING
    }
    if (fixed != null) return fixed
    if (carbMethod != CarbMethod.POWER) return CappedTextVariant.SHORT_EFFORT
    val cycling = parameters.cycling
    val hours = durationMinutes / MINUTES_PER_HOUR
    val untrainedCap = cycling.softCapAt(hours, trainedGut = false)
    val settingWouldChange = cycling.softCapAt(hours, trainedGut = true) > untrainedCap + CAP_EPSILON
    return when {
        !settingWouldChange && untrainedCap < cycling.softCapGramsPerHour - CAP_EPSILON ->
            CappedTextVariant.SHORT_EFFORT

        !settingWouldChange || request.trainedGut -> CappedTextVariant.TRAINED_GUT

        else -> CappedTextVariant.TRAINED_GUT_WOULD_HELP
    }
}

/** Texte de `CAPPED_AT_SOFT_CAP` pour cette séance : variante A à D, plafond lu dans l'étape « Plafond » du calcul. */
fun SessionCalculation.cappedAtSoftCapText(resources: Resources): String {
    val cap = carbs.step(StepId.SOFT_CAP) ?: carbs.values.targetGramsPerHour
    val res = when (cappedTextVariant()) {
        CappedTextVariant.SHORT_EFFORT -> R.string.engine_warning_capped_at_soft_cap_short_effort
        CappedTextVariant.TRAINED_GUT_WOULD_HELP -> R.string.engine_warning_capped_at_soft_cap
        CappedTextVariant.TRAINED_GUT -> R.string.engine_warning_capped_at_soft_cap_trained_gut
        CappedTextVariant.RUNNING -> R.string.engine_warning_capped_at_soft_cap_running
        CappedTextVariant.SWIMMING -> R.string.engine_warning_capped_at_soft_cap_swimming
    }
    return resources.getString(res, n(cap, 0))
}

/** Texte d'un avertissement du résultat d'une séance (le texte « plafonné » dépend de la séance, BUG-172). */
fun WarningCode.text(resources: Resources, calculation: SessionCalculation): String =
    if (this == WarningCode.CAPPED_AT_SOFT_CAP) {
        calculation.cappedAtSoftCapText(resources)
    } else {
        text(resources, calculation.parameters)
    }

/**
 * Texte d'un avertissement du plan (ravito) : `PLANNED_CARBS_ABOVE_SOFT_CAP` cite les glucides prévus par heure et le
 * plafond retenu pour la séance ([PlanEvaluation.carbsSoftCapGramsPerHour], BUG-172).
 */
fun WarningCode.planWarningText(resources: Resources, evaluation: PlanEvaluation, p: EngineParameters): String =
    if (this == WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP) {
        resources.getString(
            textRes(),
            n(evaluation.perHour.carbsGrams, 0),
            n(evaluation.carbsSoftCapGramsPerHour, 0)
        )
    } else {
        text(resources, p)
    }

/** Arguments de format du texte d'une hypothèse. */
fun AssumptionCode.formatArgs(p: EngineParameters = EngineParameters.DEFAULT): List<String> = when (this) {
    AssumptionCode.DEFAULT_VARIABILITY_INDEX -> listOf(n(p.cycling.defaultVariabilityIndex))
    AssumptionCode.DEFAULT_EFFORT_SPEED -> listOf(n(p.perceivedEffort.defaultEffortSpeedKmPerHour, 1))
    AssumptionCode.DEFAULT_TEMPERATURE -> listOf(n(p.hydration.defaultTemperatureCelsius, 1))
    AssumptionCode.DEFAULT_HUMIDITY -> listOf(n(p.hydration.defaultRelativeHumidityPercent))
    AssumptionCode.REFERENCE_BODY_MASS -> listOf(n(p.hydration.referenceBodyMassKg, 1))
    AssumptionCode.DEFAULT_WATER_TEMPERATURE -> listOf(n(p.hydration.waterSweat.withoutTemperatureMlPerHour))
    else -> emptyList()
}

/**
 * Arguments de format du texte d'une erreur de saisie.
 *
 * Les erreurs de l'échéancier (intervalle, nombre de prises, rythme de la piste) lisent leurs bornes dans [schedule],
 * les réglages **effectifs** de l'échéancier de la séance (`parameters.scheduleFor(sport)`, ticket 112) : seul l'écran
 * des horaires les produit et les fournit (`ScheduleUiState.scheduleParameters`). Ailleurs (formulaire, ravito), ces
 * erreurs ne surviennent pas : la valeur par défaut, les réglages communs, n'y sert qu'à garder une signature simple.
 */
fun InputError.formatArgs(
    p: EngineParameters = EngineParameters.DEFAULT,
    schedule: ScheduleParameters = ScheduleParameters()
): List<String> = when (this) {
    InputError.FTP_OUT_OF_RANGE -> listOf(n(p.cycling.minFtpWatts), n(p.cycling.maxFtpWatts))

    InputError.INTENSITY_FACTOR_OUT_OF_RANGE -> listOf(n(p.cycling.maxIntensityFactor))

    InputError.VARIABILITY_INDEX_OUT_OF_RANGE -> listOf(n(p.cycling.maxVariabilityIndex))

    InputError.DURATION_TOO_LONG -> listOf(n(p.perceivedEffort.maxDurationMinutes / 60, 0))

    InputError.DISTANCE_OUT_OF_RANGE -> listOf(n(p.perceivedEffort.maxCourseDistanceKm))

    InputError.ELEVATION_GAIN_OUT_OF_RANGE -> listOf(n(p.perceivedEffort.maxElevationGainMeters))

    InputError.DURATION_TOO_SHORT -> listOf(n(p.hydration.minDurationMinutes))

    InputError.TEMPERATURE_OUT_OF_RANGE -> listOf(
        n(p.hydration.minTemperatureCelsius),
        n(p.hydration.maxTemperatureCelsius)
    )

    InputError.BODY_MASS_OUT_OF_RANGE -> listOf(n(p.hydration.minBodyMassKg), n(p.hydration.maxBodyMassKg))

    InputError.WATER_TEMPERATURE_OUT_OF_RANGE -> listOf(
        n(p.hydration.waterSweat.minTemperatureCelsius),
        n(p.hydration.waterSweat.maxTemperatureCelsius)
    )

    InputError.INTERVAL_OUT_OF_RANGE -> listOf(n(schedule.minIntervalMinutes), n(schedule.maxIntervalMinutes))

    InputError.TOO_MANY_INTAKES -> listOf(schedule.maxIntakes.toString())

    InputError.HYDRATION_RHYTHM_OUT_OF_RANGE ->
        listOf(schedule.hydrationRhythmChoicesMinutes.joinToString(", ") { n(it) })

    else -> emptyList()
}

private fun Resources.text(id: Int, args: List<String>): String =
    if (args.isEmpty()) getString(id) else getString(id, *args.toTypedArray())

fun WarningCode.text(resources: Resources, p: EngineParameters = EngineParameters.DEFAULT): String =
    resources.text(textRes(), formatArgs(p))

fun AssumptionCode.text(resources: Resources, p: EngineParameters = EngineParameters.DEFAULT): String =
    resources.text(textRes(), formatArgs(p))

/**
 * Texte d'une hypothèse du détail d'une séance (BUG-205, propositions du PO du 09/12/2026) : choix d'un texte, pas
 * d'une règle (la liste vient de [SessionCalculation.shownAssumptions], triée par le moteur).
 * - `PERCEIVED_EFFORT_ESTIMATE` : en natation, « Sans capteur de puissance » n'a pas de sens (`when` exhaustif) ;
 * - `BODY_MASS_USED_IN_WATER` : variante « sans prise » quand rien n'est prévu pendant (`intakesDuring`).
 */
fun AssumptionCode.text(resources: Resources, calculation: SessionCalculation): String = when (this) {
    AssumptionCode.PERCEIVED_EFFORT_ESTIMATE -> when (calculation.request.sport) {
        Sport.CYCLING, Sport.RUNNING, Sport.TRAIL -> text(resources, calculation.parameters)
        Sport.SWIMMING -> resources.getString(R.string.engine_assumption_perceived_effort_estimate_swimming)
    }

    AssumptionCode.BODY_MASS_USED_IN_WATER -> when (calculation.intakesDuring) {
        IntakesDuringEffort.Allowed -> text(resources, calculation.parameters)

        is IntakesDuringEffort.None ->
            resources.getString(R.string.engine_assumption_body_mass_used_in_water_no_intake)
    }

    else -> text(resources, calculation.parameters)
}

fun InputError.text(
    resources: Resources,
    p: EngineParameters = EngineParameters.DEFAULT,
    schedule: ScheduleParameters = ScheduleParameters()
): String = resources.text(textRes(), formatArgs(p, schedule))

/** Texte d'un conseil « avant » ; la collation lit ses grammes et sa fenêtre dans [snack] (ticket 084-c). */
fun BeforeAdvice.text(resources: Resources, snack: CarbSnackAdvice?): String = resources.text(
    textRes(),
    if (this == BeforeAdvice.CARB_SNACK && snack != null) {
        listOf(n(snack.minCarbGrams, 0), n(snack.maxCarbGrams, 0), n(snack.withinMinutesBefore, 0))
    } else {
        emptyList()
    }
)

fun AfterAdvice.text(resources: Resources): String = resources.text(textRes(), emptyList())

/** Texte d'un avertissement de conseil ; le seuil de l'accompagnateur est lu dans les règles du sport ([rules]). */
fun AdviceWarning.text(resources: Resources, rules: SportRules): String = resources.text(
    textRes(),
    when (this) {
        AdviceWarning.ESCORT_WITHOUT_FEED_SUPPORT ->
            listOfNotNull(rules.escortWithoutFeedSupportAfterMinutes?.let { n(it / MINUTES_PER_HOUR, 1) })
    }
)

/**
 * Texte d'un avertissement de l'échéancier : `INTAKE_IN_NO_CARB_WINDOW` a une variante quand la fenêtre vaut pour toute
 * prise ([ScheduleParameters.windowsApplyToAllIntakes], natation ; relecture PO du 084-g, Q2, ticket 084-j), avec les
 * minutes lues dans les réglages effectifs de l'échéancier [schedule].
 */
fun WarningCode.scheduleWarningText(resources: Resources, schedule: ScheduleParameters, p: EngineParameters): String =
    if (this == WarningCode.INTAKE_IN_NO_CARB_WINDOW && schedule.windowsApplyToAllIntakes) {
        resources.getString(
            R.string.engine_warning_intake_outside_stops_window,
            n(schedule.noCarbFirstMinutes, 0),
            n(schedule.noCarbLastMinutes, 0)
        )
    } else {
        text(resources, p)
    }

/** Repère d'une prise hors de la fenêtre sur sa ligne (RAV-4 CA2) ; variante « arrêts » comme [scheduleWarningText]. */
fun ScheduleParameters.outsideWindowLineText(resources: Resources): String = if (windowsApplyToAllIntakes) {
    resources.getString(
        R.string.schedule_intake_outside_stops_window,
        n(noCarbFirstMinutes, 0),
        n(noCarbLastMinutes, 0)
    )
} else {
    resources.getString(R.string.schedule_intake_no_carb_window)
}
