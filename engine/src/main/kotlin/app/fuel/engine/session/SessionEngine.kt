package app.fuel.engine.session

import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.cycling.CyclingCarbCalculator
import app.fuel.engine.cycling.CyclingInput
import app.fuel.engine.cycling.CyclingIntensity
import app.fuel.engine.hydration.HydrationCalculator
import app.fuel.engine.hydration.HydrationInput
import app.fuel.engine.hydration.HydrationIntensity
import app.fuel.engine.perceived.PerceivedEffortCarbCalculator
import app.fuel.engine.perceived.PerceivedEffortInput
import app.fuel.engine.perceived.PerceivedIntensity
import app.fuel.engine.perceived.TrailCourse

/**
 * Porte d'entrée unique « séance → cibles » du moteur (ADR 013 § 2, ticket 110) : fonction pure, sans réseau, disque
 * ni horloge. Reprend tel quel l'aiguillage que faisait l'appli jusqu'au ticket 109 (moteur v7) :
 * - méthode ([carbMethod], ticket 111) : [CyclingCarbCalculator] si le sport a la méthode puissance
 *   ([Sport.supportsPower]) et que l'intensité est [SessionIntensity.Power] ; sinon [PerceivedEffortCarbCalculator]
 *   avec le sport tel quel, et le parcours seulement si [Sport.supportsCourseEstimate] ;
 * - durée retenue : saisie, sinon estimée du parcours (trail), sinon `DURATION_MISSING` ;
 * - eau et sodium ([HydrationCalculator]) : intensité = IF calculé par le vélo (étape `INTENSITY_FACTOR`, y compris
 *   en Pmoy + VI), à défaut l'IF déclaré ; RPE ; niveau ;
 * - glucides refusés : erreurs glucides puis eau/sodium, dans l'ordre et sans doublon (BUG-013), l'eau/sodium étant
 *   validée sur la durée saisie avec l'intensité de [fallbackIntensity].
 */
class SessionEngine(val parameters: EngineParameters = EngineParameters.DEFAULT) {
    private val cycling = CyclingCarbCalculator(parameters.cycling, parameters.recovery)
    private val perceived = PerceivedEffortCarbCalculator(parameters.perceivedEffort, parameters.recovery)
    private val hydration = HydrationCalculator(parameters.hydration)

    /**
     * Méthode des glucides de [input] (ticket 111, D2) : [CarbMethod.POWER] si le sport a la méthode puissance
     * ([Sport.supportsPower]) et que l'intensité est [SessionIntensity.Power], sinon [CarbMethod.PERCEIVED]. **Seule**
     * source de cette règle : [calculate] l'applique, l'appli la lit dans le résultat. Membre du moteur (et non
     * fonction libre) : une future règle de sport la fera dépendre des paramètres de la séance.
     */
    fun carbMethod(input: SessionInput): CarbMethod =
        if (input.sport.supportsPower && input.intensity is SessionIntensity.Power) {
            CarbMethod.POWER
        } else {
            CarbMethod.PERCEIVED
        }

    fun calculate(input: SessionInput): EngineResult<SessionResult> {
        val carbOutcome = when (carbMethod(input)) {
            CarbMethod.POWER -> calculatePower(input, input.intensity as SessionIntensity.Power)
            CarbMethod.PERCEIVED -> calculatePerceived(input)
        }
        val carbs = when (carbOutcome) {
            is EngineResult.Invalid ->
                return EngineResult.Invalid((carbOutcome.errors + hydrationErrorsAfterCarbFailure(input)).distinct())

            is EngineResult.Success -> carbOutcome.value
        }
        return withCarbs(input, carbs)
    }

    /**
     * Suite du calcul une fois les glucides acceptés : durée retenue, puis eau et sodium. `DURATION_MISSING` si aucune
     * durée n'est connue (défensif : les calculateurs de glucides refusent déjà une séance sans durée ni parcours).
     */
    internal fun withCarbs(input: SessionInput, carbs: SessionCarbs): EngineResult<SessionResult> {
        val durationMinutes = input.durationMinutes
            ?: carbs.step(StepId.ESTIMATED_DURATION)?.times(MINUTES_PER_HOUR)
            ?: return EngineResult.Invalid(listOf(InputError.DURATION_MISSING))
        val hydrationOutcome =
            hydration.calculate(hydrationInput(input, durationMinutes, hydrationIntensity(input.intensity, carbs)))
        return when (hydrationOutcome) {
            is EngineResult.Invalid -> EngineResult.Invalid(hydrationOutcome.errors.distinct())

            is EngineResult.Success -> EngineResult.Success(
                SessionResult(
                    durationMinutes,
                    carbs,
                    hydrationOutcome.value,
                    carbMethod(input),
                    ENGINE_VERSION,
                    parameters
                )
            )
        }
    }

    /**
     * BUG-013 : erreurs eau/sodium à afficher avec celles des glucides. Sans durée saisie, l'hydratation n'apporterait
     * que `DURATION_MISSING`, déjà signalé : rien.
     */
    private fun hydrationErrorsAfterCarbFailure(input: SessionInput) = input.durationMinutes?.let { duration ->
        (
            hydration.calculate(
                hydrationInput(input, duration, fallbackIntensity(input.intensity))
            ) as? EngineResult.Invalid
            )
            ?.errors
    }.orEmpty()

    private fun hydrationIntensity(intensity: SessionIntensity, carbs: SessionCarbs): HydrationIntensity =
        when (intensity) {
            is SessionIntensity.Power ->
                HydrationIntensity.IntensityFactor(
                    carbs.step(StepId.INTENSITY_FACTOR) ?: intensity.declaredIntensityFactor ?: 0.0
                )

            is SessionIntensity.Perceived.Rpe -> HydrationIntensity.Rpe(intensity.value ?: 0)

            is SessionIntensity.Perceived.Level -> HydrationIntensity.Level(intensity.level ?: IntensityLevel.EASY)
        }

    /**
     * Intensité pour valider l'hydratation quand le calcul glucides a échoué : la valeur saisie si elle est
     * utilisable par l'hydratation, sinon un indice neutre (pour ne pas inventer une erreur d'intensité de plus).
     */
    private fun fallbackIntensity(intensity: SessionIntensity): HydrationIntensity {
        val neutral = HydrationIntensity.Rpe(NEUTRAL_RPE)
        return when (intensity) {
            is SessionIntensity.Power.ByIntensityFactor ->
                intensity.intensityFactor
                    ?.takeIf { it > 0 && it <= parameters.hydration.maxIntensityFactor }
                    ?.let { HydrationIntensity.IntensityFactor(it) } ?: neutral

            is SessionIntensity.Power.ByAveragePower -> neutral

            is SessionIntensity.Perceived.Rpe ->
                intensity.value?.takeIf { it in 1..MAX_RPE }?.let { HydrationIntensity.Rpe(it) } ?: neutral

            is SessionIntensity.Perceived.Level -> HydrationIntensity.Level(intensity.level ?: IntensityLevel.EASY)
        }
    }

    private fun hydrationInput(input: SessionInput, durationMinutes: Double, intensity: HydrationIntensity) =
        HydrationInput(
            durationMinutes = durationMinutes,
            intensity = intensity,
            temperatureCelsius = input.air.temperatureCelsius,
            relativeHumidityPercent = input.air.relativeHumidityPercent,
            sweatProfile = input.athlete.sweatProfile,
            sweatSaltiness = input.athlete.sweatSaltiness,
            bodyMassKg = input.athlete.bodyMassKg,
            peakTemperatureCelsius = input.air.peakTemperatureCelsius,
            peakRelativeHumidityPercent = input.air.peakRelativeHumidityPercent
        )

    private fun calculatePower(input: SessionInput, power: SessionIntensity.Power): EngineResult<SessionCarbs> {
        val intensity = when (power) {
            is SessionIntensity.Power.ByAveragePower ->
                CyclingIntensity.ByAveragePower(power.averagePowerWatts ?: 0.0, power.variabilityIndex)

            is SessionIntensity.Power.ByIntensityFactor ->
                CyclingIntensity.ByIntensityFactor(power.intensityFactor ?: 0.0, power.variabilityIndex)
        }
        val cyclingInput = CyclingInput(
            durationMinutes = input.durationMinutes ?: 0.0,
            ftpWatts = power.ftpWatts ?: 0.0,
            intensity = intensity,
            plannedWorkJoules = power.plannedWorkJoules,
            trainedGut = input.athlete.trainedGut
        )
        return when (val result = cycling.calculate(cyclingInput)) {
            is EngineResult.Invalid -> result

            is EngineResult.Success -> result.value.let {
                EngineResult.Success(SessionCarbs(it.values, it.steps, it.warnings, it.assumptions, it.recovery))
            }
        }
    }

    private fun calculatePerceived(input: SessionInput): EngineResult<SessionCarbs> {
        val intensity = when (val declared = input.intensity) {
            is SessionIntensity.Perceived.Level -> PerceivedIntensity.Level(declared.level ?: IntensityLevel.EASY)
            is SessionIntensity.Perceived.Rpe -> PerceivedIntensity.Rpe(declared.value ?: 0)
            is SessionIntensity.Power -> PerceivedIntensity.Rpe(declared.rpe ?: 0)
        }
        val course = input.course?.takeIf { input.sport.supportsCourseEstimate }?.let {
            TrailCourse(distanceKm = it.distanceKm, elevationGainMeters = it.elevationGainMeters ?: 0.0)
        }
        val perceivedInput = PerceivedEffortInput(input.sport, intensity, input.durationMinutes, course)
        return when (val result = perceived.calculate(perceivedInput)) {
            is EngineResult.Invalid -> result

            is EngineResult.Success -> result.value.let {
                EngineResult.Success(SessionCarbs(it.values, it.steps, it.warnings, it.assumptions, it.recovery))
            }
        }
    }

    private companion object {
        const val NEUTRAL_RPE = 5
        const val MAX_RPE = 10
        const val MINUTES_PER_HOUR = 60.0
    }
}
