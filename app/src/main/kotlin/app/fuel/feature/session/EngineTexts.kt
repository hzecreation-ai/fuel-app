package app.fuel.feature.session

import android.content.res.Resources
import app.fuel.engine.AssumptionCode
import app.fuel.engine.EngineParameters
import app.fuel.engine.InputError
import app.fuel.engine.WarningCode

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

    else -> emptyList()
}

/** Arguments de format du texte d'une hypothèse. */
fun AssumptionCode.formatArgs(p: EngineParameters = EngineParameters.DEFAULT): List<String> = when (this) {
    AssumptionCode.DEFAULT_VARIABILITY_INDEX -> listOf(n(p.cycling.defaultVariabilityIndex))

    AssumptionCode.DEFAULT_EFFORT_SPEED -> listOf(n(p.perceivedEffort.defaultEffortSpeedKmPerHour, 1))

    AssumptionCode.DEFAULT_TEMPERATURE -> listOf(n(p.hydration.defaultTemperatureCelsius, 1))

    AssumptionCode.DEFAULT_HUMIDITY -> listOf(n(p.hydration.defaultRelativeHumidityPercent))

    AssumptionCode.REFERENCE_BODY_MASS -> listOf(n(p.hydration.referenceBodyMassKg, 1))

    AssumptionCode.DEFAULT_FRUCTOSE_RATIO -> listOf(n(p.homemadeGel.defaultFructoseRatio))

    AssumptionCode.POWDER_CARB_CONTENT_ASSUMED -> listOf(
        n(p.homemadeGel.maltodextrinCarbFraction * 100, 0),
        n(p.homemadeGel.fructoseCarbFraction * 100, 0)
    )

    else -> emptyList()
}

/** Arguments de format du texte d'une erreur de saisie. */
fun InputError.formatArgs(p: EngineParameters = EngineParameters.DEFAULT): List<String> = when (this) {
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

    InputError.INTERVAL_OUT_OF_RANGE -> listOf(n(p.schedule.minIntervalMinutes), n(p.schedule.maxIntervalMinutes))

    InputError.TOO_MANY_INTAKES -> listOf(p.schedule.maxIntakes.toString())

    else -> emptyList()
}

private fun Resources.text(id: Int, args: List<String>): String =
    if (args.isEmpty()) getString(id) else getString(id, *args.toTypedArray())

fun WarningCode.text(resources: Resources, p: EngineParameters = EngineParameters.DEFAULT): String =
    resources.text(textRes(), formatArgs(p))

fun AssumptionCode.text(resources: Resources, p: EngineParameters = EngineParameters.DEFAULT): String =
    resources.text(textRes(), formatArgs(p))

fun InputError.text(resources: Resources, p: EngineParameters = EngineParameters.DEFAULT): String =
    resources.text(textRes(), formatArgs(p))
