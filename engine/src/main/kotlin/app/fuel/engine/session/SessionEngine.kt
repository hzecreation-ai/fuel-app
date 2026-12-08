package app.fuel.engine.session

import app.fuel.engine.CalcStep
import app.fuel.engine.DuringEffortPolicy
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SportRules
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
 *
 * Règles du sport (`EngineParameters.rulesFor`, ticket 111, ADR 013 § 2) : plafond des glucides du sport en plus de
 * celui de la méthode (étape `SOFT_CAP` = plafond retenu), plafond d'eau du sport en plus des garde-fous, décision
 * « prises pendant » ([intakesDuring], cibles pendant à 0 si aucune). Règles communes : calcul v7 inchangé.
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

            is EngineResult.Success -> {
                val rules = parameters.rulesFor(input.sport)
                val decision = intakesDuring(rules, durationMinutes)
                val result = SessionResult(
                    durationMinutes,
                    carbs,
                    hydrationOutcome.value,
                    carbMethod(input),
                    rules,
                    decision,
                    ENGINE_VERSION,
                    parameters
                )
                EngineResult.Success(if (decision is IntakesDuringEffort.None) withoutIntakes(result) else result)
            }
        }
    }

    /**
     * Décision « prises pendant » (ticket 111) : la politique du sport ([DuringEffortPolicy]) d'abord, puis la durée
     * minimale. Le ravitaillement déclaré n'existe pas encore dans [SessionInput] (natation, 084) : avec
     * [DuringEffortPolicy.WITH_FEED_SUPPORT], aucune prise pendant ([NoIntakeReason.NO_FEED_SUPPORT]).
     */
    internal fun intakesDuring(rules: SportRules, durationMinutes: Double): IntakesDuringEffort {
        val policyReason = when (rules.duringEffort) {
            DuringEffortPolicy.ALWAYS -> null
            DuringEffortPolicy.NEVER -> NoIntakeReason.SPORT
            DuringEffortPolicy.WITH_FEED_SUPPORT -> NoIntakeReason.NO_FEED_SUPPORT
        }
        val reason = policyReason
            ?: NoIntakeReason.DURATION.takeIf { durationMinutes < rules.minDurationForIntakesMinutes }
        return reason?.let { IntakesDuringEffort.None(it) } ?: IntakesDuringEffort.Allowed
    }

    /**
     * Séance sans prise pendant l'effort : cibles glucides, eau et sodium (par heure et totales, valeurs et étapes) à 0 ;
     * perte sudorale gardée, perte de poids attendue recalculée sans eau bue. Avertissements et hypothèses inchangés
     * (leur affichage pour ces séances relève de la natation, 084).
     */
    private fun withoutIntakes(result: SessionResult): SessionResult {
        val carbs = result.carbs
        val hydration = result.hydration
        val conditions = hydration.conditions
        val lossPercent = hydration.values.sweatRateMlPerHour * conditions.durationHours /
            (conditions.bodyMassKg * ML_PER_KG) * PERCENT
        val zeroed = setOf(
            StepId.TARGET_PER_HOUR,
            StepId.TOTAL,
            StepId.WATER_TARGET_PER_HOUR,
            StepId.WATER_TOTAL,
            StepId.SODIUM_TARGET_PER_HOUR,
            StepId.SODIUM_TOTAL
        )
        fun List<CalcStep>.adjusted() = map {
            when (it.id) {
                in zeroed -> it.copy(value = 0.0)
                StepId.EXPECTED_BODY_MASS_LOSS -> it.copy(value = lossPercent)
                else -> it
            }
        }
        return result.copy(
            carbs = carbs.copy(
                values = carbs.values.copy(targetGramsPerHour = 0.0, totalGrams = 0.0, capped = false),
                steps = carbs.steps.adjusted()
            ),
            hydration = hydration.copy(
                values = hydration.values.copy(
                    waterMlPerHour = 0.0,
                    waterTotalMl = 0.0,
                    sodiumMgPerHour = 0.0,
                    sodiumTotalMg = 0.0,
                    expectedBodyMassLossPercent = lossPercent
                ),
                steps = hydration.steps.adjusted()
            )
        )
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
            peakRelativeHumidityPercent = input.air.peakRelativeHumidityPercent,
            sportMaxWaterMlPerHour = parameters.rulesFor(input.sport).maxWaterMlPerHour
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
            trainedGut = input.athlete.trainedGut,
            sportSoftCapGramsPerHour = sportCarbCap(input)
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
        val perceivedInput =
            PerceivedEffortInput(input.sport, intensity, input.durationMinutes, course, sportCarbCap(input))
        return when (val result = perceived.calculate(perceivedInput)) {
            is EngineResult.Invalid -> result

            is EngineResult.Success -> result.value.let {
                EngineResult.Success(SessionCarbs(it.values, it.steps, it.warnings, it.assumptions, it.recovery))
            }
        }
    }

    /** Plafond des glucides propre au sport (ticket 111), selon le réglage « intestin entraîné » ; `null` = aucun. */
    private fun sportCarbCap(input: SessionInput): Double? =
        parameters.rulesFor(input.sport).carbSoftCapFor(input.athlete.trainedGut)

    private companion object {
        const val NEUTRAL_RPE = 5
        const val MAX_RPE = 10
        const val MINUTES_PER_HOUR = 60.0
        const val ML_PER_KG = 1_000.0
        const val PERCENT = 100.0
    }
}
