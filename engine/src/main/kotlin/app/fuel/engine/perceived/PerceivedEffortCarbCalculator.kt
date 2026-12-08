package app.fuel.engine.perceived

import app.fuel.engine.AssumptionCode
import app.fuel.engine.CalcStep
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.PerceivedEffortParameters
import app.fuel.engine.RecoveryParameters
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit
import app.fuel.engine.TableRange
import app.fuel.engine.WarningCode
import app.fuel.engine.cycling.CarbValues
import app.fuel.engine.recovery.RecoveryAdvice
import app.fuel.engine.recovery.RecoveryAdvisor

/**
 * Résultat du calcul sans capteur : valeurs, étapes, avertissements, hypothèses, conseil de récupération (CAL-3),
 * version du moteur et paramètres utilisés (reproductibilité).
 */
data class PerceivedEffortCarbResult(
    val sport: Sport,
    val values: CarbValues,
    val steps: List<CalcStep>,
    val warnings: List<WarningCode>,
    val assumptions: List<AssumptionCode>,
    val recovery: RecoveryAdvice,
    val engineVersion: Int,
    val parameters: PerceivedEffortParameters
) {
    /** Valeur d'une étape, ou `null` si elle n'a pas eu lieu (ex. durée estimée quand la durée est saisie). */
    fun step(id: StepId): Double? = steps.firstOrNull { it.id == id }?.value
}

/**
 * Calcul glucidique sans capteur — course, trail, vélo sans capteur (CAL-2, architecture §6.2, R6).
 *
 * **Estimation** : sans mesure de la dépense, la cible est lue dans une matrice durée × intensité paramétrable,
 * construite sur les recommandations publiées (Jeukendrup 2014 ; Thomas, Erdman & Burke 2016) et modulée par
 * l'intensité perçue (sources dans le KDoc de [PerceivedEffortParameters] et dans `engine/SOURCES.md`).
 *
 * Étapes :
 * 1. Trail sans durée saisie : distance-effort = km + D+ / 100 (km-effort de l'ITRA) ; durée = km-effort / vitesse.
 *    Une durée saisie prime (CAL-2 CA2).
 * 2. Indice d'intensité commun = RPE saisi, ou RPE équivalent au niveau nommé (CAL-2 CA1).
 * 3. Cible matrice = f(durée, indice), interpolation bilinéaire bornée.
 * 4. Cible = min(matrice, plafond doux). 5. Total = cible × durée.
 *
 * Le sport ne change pas la matrice (même matrice pour les trois, architecture §6.2) ; il conditionne
 * l'estimation de durée ([Sport.supportsCourseEstimate] : trail). Fonction pure : aucun accès réseau, disque
 * ni horloge.
 *
 * `internal` à `:engine` (ticket 111, ADR 013 § 3) : hors du moteur, le calcul d'une séance passe par `SessionEngine`.
 */
internal class PerceivedEffortCarbCalculator(
    private val parameters: PerceivedEffortParameters = EngineParameters.DEFAULT.perceivedEffort,
    recoveryParameters: RecoveryParameters = EngineParameters.DEFAULT.recovery
) {
    private val recoveryAdvisor = RecoveryAdvisor(recoveryParameters)

    fun calculate(input: PerceivedEffortInput): EngineResult<PerceivedEffortCarbResult> {
        val errors = validate(input)
        if (errors.isNotEmpty()) return EngineResult.Invalid(errors)

        val steps = mutableListOf<CalcStep>()
        val warnings = mutableListOf<WarningCode>()
        val assumptions = mutableListOf(AssumptionCode.PERCEIVED_EFFORT_ESTIMATE)
        fun step(id: StepId, value: Double, unit: StepUnit) = value.also { steps += CalcStep(id, it, unit) }

        val course = input.course
        val durationHours = if (input.durationMinutes != null) {
            if (course != null) assumptions += AssumptionCode.ENTERED_DURATION_TAKES_PRECEDENCE
            step(StepId.DURATION, input.durationMinutes / MINUTES_PER_HOUR, StepUnit.HOURS)
        } else {
            // validate() garantit : trail avec parcours valide et durée estimée ≤ durée maximale.
            val estimated = estimateHours(requireNotNull(course), steps)
            assumptions += AssumptionCode.DURATION_ESTIMATED_FROM_COURSE
            if (course.effortSpeedKmPerHour == null) assumptions += AssumptionCode.DEFAULT_EFFORT_SPEED
            step(StepId.DURATION, estimated, StepUnit.HOURS)
        }

        val index = step(StepId.INTENSITY_INDEX, intensityIndex(input.intensity), StepUnit.RPE)

        val lookup = parameters.carbsByDurationAndIntensity.lookup(durationHours, index)
        when (lookup.intensityRange) {
            TableRange.BELOW -> warnings += WarningCode.INTENSITY_BELOW_TABLE
            TableRange.ABOVE -> warnings += WarningCode.INTENSITY_ABOVE_TABLE
            TableRange.WITHIN -> Unit
        }
        if (lookup.durationRange == TableRange.ABOVE) warnings += WarningCode.DURATION_ABOVE_TABLE
        val raw = step(StepId.MATRIX_TARGET_PER_HOUR, lookup.value, StepUnit.GRAMS_PER_HOUR)
        if (raw == 0.0) warnings += WarningCode.SHORT_SESSION_NO_INTAKE
        // Ticket 111 : plafond de la méthode, et plafond propre au sport s'il y en a un (étape = plafond retenu).
        val methodCap = parameters.softCapGramsPerHour
        val cap = step(
            StepId.SOFT_CAP,
            input.sportSoftCapGramsPerHour?.let { minOf(methodCap, it) } ?: methodCap,
            StepUnit.GRAMS_PER_HOUR
        )
        val capped = raw > cap
        if (capped) warnings += WarningCode.CAPPED_AT_SOFT_CAP
        val target = step(StepId.TARGET_PER_HOUR, minOf(raw, cap), StepUnit.GRAMS_PER_HOUR)
        val total = step(StepId.TOTAL, target * durationHours, StepUnit.GRAMS)

        return EngineResult.Success(
            PerceivedEffortCarbResult(
                sport = input.sport,
                values = CarbValues(target, total, raw, capped),
                steps = steps.toList(),
                warnings = warnings.toList(),
                assumptions = assumptions.toList(),
                recovery = recoveryAdvisor.advise(),
                engineVersion = ENGINE_VERSION,
                parameters = parameters
            )
        )
    }

    /** Indice commun (équivalent RPE) d'une intensité saisie (CAL-2 CA1). */
    fun intensityIndex(intensity: PerceivedIntensity): Double = when (intensity) {
        is PerceivedIntensity.Rpe -> intensity.value.toDouble()
        is PerceivedIntensity.Level -> parameters.rpeByLevel.getValue(intensity.level)
    }

    private fun effortDistanceKm(course: TrailCourse): Double =
        course.distanceKm + course.elevationGainMeters / parameters.elevationGainMetersPerEffortKm

    private fun effortSpeed(course: TrailCourse): Double =
        course.effortSpeedKmPerHour ?: parameters.defaultEffortSpeedKmPerHour

    private fun estimateHours(course: TrailCourse, steps: MutableList<CalcStep>): Double {
        val effortKm = effortDistanceKm(course)
        val speed = effortSpeed(course)
        val hours = effortKm / speed
        steps += CalcStep(StepId.COURSE_DISTANCE, course.distanceKm, StepUnit.KILOMETERS)
        steps += CalcStep(StepId.COURSE_ELEVATION_GAIN, course.elevationGainMeters, StepUnit.METERS)
        steps += CalcStep(StepId.EFFORT_DISTANCE, effortKm, StepUnit.KILOMETERS)
        steps += CalcStep(StepId.EFFORT_SPEED, speed, StepUnit.KILOMETERS_PER_HOUR)
        steps += CalcStep(StepId.ESTIMATED_DURATION, hours, StepUnit.HOURS)
        return hours
    }

    private fun validate(input: PerceivedEffortInput): List<InputError> {
        val errors = mutableListOf<InputError>()
        val intensity = input.intensity
        if (intensity is PerceivedIntensity.Rpe &&
            intensity.value !in PerceivedEffortParameters.MIN_RPE..PerceivedEffortParameters.MAX_RPE
        ) {
            errors += InputError.RPE_OUT_OF_RANGE
        }

        val duration = input.durationMinutes
        if (duration != null) {
            if (!(duration > 0.0)) {
                errors += InputError.DURATION_NOT_POSITIVE
            } else if (!(duration <= parameters.maxDurationMinutes)) {
                errors += InputError.DURATION_TOO_LONG
            }
        }

        val course = input.course
        if (course != null && !input.sport.supportsCourseEstimate) {
            errors += InputError.COURSE_ESTIMATE_TRAIL_ONLY
        } else if (course != null) {
            val courseErrors = validateCourse(course)
            errors += courseErrors
            if (duration == null && courseErrors.isEmpty()) {
                val estimatedMinutes = effortDistanceKm(course) / effortSpeed(course) * MINUTES_PER_HOUR
                if (estimatedMinutes > parameters.maxDurationMinutes) errors += InputError.DURATION_TOO_LONG
            }
        }
        if (duration == null && (course == null || !input.sport.supportsCourseEstimate)) {
            errors += InputError.DURATION_MISSING
        }
        return errors
    }

    private fun validateCourse(course: TrailCourse): List<InputError> {
        val errors = mutableListOf<InputError>()
        // Formes `!(a > 0 && a <= max)` : rejettent aussi NaN et ±∞.
        if (!(course.distanceKm > 0.0 && course.distanceKm <= parameters.maxCourseDistanceKm)) {
            errors += InputError.DISTANCE_OUT_OF_RANGE
        }
        if (!(course.elevationGainMeters >= 0.0 && course.elevationGainMeters <= parameters.maxElevationGainMeters)) {
            errors += InputError.ELEVATION_GAIN_OUT_OF_RANGE
        }
        val speed = course.effortSpeedKmPerHour
        if (speed != null &&
            !(speed >= parameters.minEffortSpeedKmPerHour && speed <= parameters.maxEffortSpeedKmPerHour)
        ) {
            errors += InputError.EFFORT_SPEED_OUT_OF_RANGE
        }
        return errors
    }

    private companion object {
        const val MINUTES_PER_HOUR = 60.0
    }
}
