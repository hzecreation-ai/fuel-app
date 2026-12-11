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
import app.fuel.engine.StepUnit
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterVenue
import app.fuel.engine.cycling.CarbValues
import app.fuel.engine.cycling.CyclingCarbCalculator
import app.fuel.engine.cycling.CyclingInput
import app.fuel.engine.cycling.CyclingIntensity
import app.fuel.engine.hydration.HydrationCalculator
import app.fuel.engine.hydration.HydrationInput
import app.fuel.engine.hydration.HydrationIntensity
import app.fuel.engine.hydration.IntakeWaterCap
import app.fuel.engine.perceived.PerceivedEffortCarbCalculator
import app.fuel.engine.perceived.PerceivedEffortInput
import app.fuel.engine.perceived.PerceivedIntensity
import app.fuel.engine.perceived.TrailCourse
import app.fuel.engine.schedule.IntakeScheduler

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
 * « prises pendant » ([intakesDuring], cibles pendant à 0 si aucune). Plafond par prise (ticket 119, moteur v9) :
 * cibles des glucides et de l'eau ramenées à « au plus par arrêt × arrêts ÷ durée » ([intakeStops]). Règles communes :
 * calcul v7 inchangé.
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

    /**
     * Calcul d'une séance. Erreurs, dans l'ordre et sans doublon : glucides, puis eau et sodium (BUG-013), puis
     * contrôles liés au catalogue ([catalogErrors], ticket 084-c).
     */
    fun calculate(input: SessionInput): EngineResult<SessionResult> = calculate(input, allowedFluidDeficitMl = null)

    /**
     * Calcul d'une séance avec un déficit hydrique toléré fourni (mL, étape `ALLOWED_FLUID_DEFICIT`) : réservé au vélo et
     * à la course d'un triathlon (`MultisportEngine`, ticket 124, moteur v12 : part de la marge de 2 % partagée sur tout
     * le triathlon). `null` : celui de la séance simple. Le reste du calcul (glucides, garde-fous de l'eau, sodium) est
     * celui de [calculate].
     */
    internal fun calculate(input: SessionInput, allowedFluidDeficitMl: Double?): EngineResult<SessionResult> {
        val outcome = calculateTargets(input, allowedFluidDeficitMl)
        val catalog = catalogErrors(input)
        if (catalog.isEmpty()) return outcome
        val previous = (outcome as? EngineResult.Invalid)?.errors.orEmpty()
        return EngineResult.Invalid((previous + catalog).distinct())
    }

    /**
     * Contrôles liés au catalogue (ticket 084-c, décision D2) :
     * - conditions d'eau pour un sport sans variante d'eau ⇒ `WATER_CONDITIONS_NOT_ALLOWED` (elles ne sont alors pas
     *   lues : ni sudation dans l'eau ni contrôle de leur température, note de la revue du 084-b) ;
     * - sport d'eau sans conditions d'eau, ou variante qu'il ne propose pas ⇒ `WATER_VENUE_INVALID` ;
     * - ravitaillement déclaré sans variante d'eau qui le permette (piscine, sport à terre) ⇒ `FEED_SUPPORT_NOT_ALLOWED`.
     */
    internal fun catalogErrors(input: SessionInput): List<InputError> {
        val venues = input.sport.waterVenues
        val venue = input.water?.venue?.takeIf { it in venues }
        return listOfNotNull(
            InputError.WATER_CONDITIONS_NOT_ALLOWED.takeIf { venues.isEmpty() && input.water != null },
            InputError.WATER_VENUE_INVALID.takeIf { venues.isNotEmpty() && venue == null },
            InputError.FEED_SUPPORT_NOT_ALLOWED.takeIf { input.feedSupport && venue?.feedSupportPossible != true }
        )
    }

    private fun calculateTargets(input: SessionInput, allowedFluidDeficitMl: Double?): EngineResult<SessionResult> {
        val carbOutcome = when (carbMethod(input)) {
            CarbMethod.POWER -> calculatePower(input, input.intensity as SessionIntensity.Power)
            CarbMethod.PERCEIVED -> calculatePerceived(input)
        }
        val carbs = when (carbOutcome) {
            is EngineResult.Invalid ->
                return EngineResult.Invalid((carbOutcome.errors + hydrationErrorsAfterCarbFailure(input)).distinct())

            is EngineResult.Success -> carbOutcome.value
        }
        return withCarbs(input, carbs, allowedFluidDeficitMl)
    }

    /**
     * Suite du calcul une fois les glucides acceptés : durée retenue, puis eau et sodium (déficit toléré
     * [allowedFluidDeficitMl] s'il est fourni, ticket 124). `DURATION_MISSING` si aucune durée n'est connue (défensif :
     * les calculateurs de glucides refusent déjà une séance sans durée ni parcours).
     */
    internal fun withCarbs(
        input: SessionInput,
        carbs: SessionCarbs,
        allowedFluidDeficitMl: Double? = null
    ): EngineResult<SessionResult> {
        val durationMinutes = input.durationMinutes
            ?: carbs.step(StepId.ESTIMATED_DURATION)?.times(MINUTES_PER_HOUR)
            ?: return EngineResult.Invalid(listOf(InputError.DURATION_MISSING))
        val rules = parameters.rulesFor(input.sport)
        val decision = intakesDuring(rules, durationMinutes, input.feedSupport)
        // Ticket 119 (moteur v9) : plafond par prise, seulement si le sport en a un et que les prises sont permises.
        val stops = intakeStops(input.sport, rules, durationMinutes).takeIf { decision is IntakesDuringEffort.Allowed }
        val waterCap = stops?.let { n -> rules.maxWaterPerIntakeMl?.let { IntakeWaterCap(n, it) } }
        val hydrationOutcome = hydration.calculate(
            hydrationInput(input, durationMinutes, hydrationIntensity(input.intensity, carbs))
                .copy(intakeWaterCap = waterCap, allowedFluidDeficitMl = allowedFluidDeficitMl)
        )
        val cappedCarbs = stops?.let { n ->
            rules.maxCarbsPerIntakeGrams?.let { withIntakeCap(carbs, durationMinutes, n, it) }
        } ?: carbs
        return when (hydrationOutcome) {
            is EngineResult.Invalid -> EngineResult.Invalid(hydrationOutcome.errors.distinct())

            is EngineResult.Success -> {
                val result = SessionResult(
                    durationMinutes,
                    cappedCarbs,
                    hydrationOutcome.value,
                    carbMethod(input),
                    rules,
                    decision,
                    advice(rules, durationMinutes, input),
                    ENGINE_VERSION,
                    parameters
                )
                EngineResult.Success(
                    if (decision is IntakesDuringEffort.None) {
                        // Ticket 085-c : besoin théorique gardé avant la mise à zéro (rattrapage du triathlon).
                        withoutIntakes(result).copy(theoreticalCarbs = cappedCarbs.values)
                    } else {
                        result
                    }
                )
            }
        }
    }

    /**
     * Nombre d'arrêts de la fenêtre des prises (ticket 119, D1) : créneaux de l'échéancier effectif du sport
     * ([EngineParameters.scheduleFor]) à l'intervalle **du sport** ([EngineParameters.intervalFor] sans préférence du
     * profil : l'intervalle du sport y prime toujours, exigé par `SportRules` dès qu'un plafond par prise est défini) —
     * la règle du bloc « À l'arrêt » du résultat (084-g). `null` si le sport n'a aucun plafond par prise.
     */
    internal fun intakeStops(sport: Sport, rules: SportRules, durationMinutes: Double): Int? {
        if (rules.maxCarbsPerIntakeGrams == null && rules.maxWaterPerIntakeMl == null) return null
        return IntakeScheduler(parameters.scheduleFor(sport))
            .carbSlots(durationMinutes, parameters.intervalFor(sport, null))
            .size
    }

    /**
     * Glucides avec le plafond par prise (ticket 119, D1 et D3) : après le calcul de la méthode, quelle qu'elle soit.
     * Étapes `INTAKE_STOPS`, `MAX_CARBS_PER_INTAKE`, `CARBS_INTAKE_CAP_PER_HOUR` insérées avant `TARGET_PER_HOUR`
     * (présentes même si le plafond ne limite pas) ; cible retenue = min(cible, [maxPerIntake] × [stops] ÷ durée), total =
     * cible × durée ; `CARBS_LIMITED_BY_INTAKE_SIZE` seulement si la cible baisse. `capped` (plafond doux) et la cible
     * brute ne changent pas. 0 arrêt ⇒ cible 0, sans division par zéro (la durée est > 0).
     */
    private fun withIntakeCap(
        carbs: SessionCarbs,
        durationMinutes: Double,
        stops: Int,
        maxPerIntake: Double
    ): SessionCarbs {
        val hours = durationMinutes / MINUTES_PER_HOUR
        val capPerHour = maxPerIntake * stops / hours
        val target = carbs.values.targetGramsPerHour
        val limited = target > capPerHour
        val retained = if (limited) capPerHour else target
        val total = if (limited) retained * hours else carbs.values.totalGrams
        val capSteps = listOf(
            CalcStep(StepId.INTAKE_STOPS, stops.toDouble(), StepUnit.COUNT),
            CalcStep(StepId.MAX_CARBS_PER_INTAKE, maxPerIntake, StepUnit.GRAMS),
            CalcStep(StepId.CARBS_INTAKE_CAP_PER_HOUR, capPerHour, StepUnit.GRAMS_PER_HOUR)
        )
        val steps = carbs.steps.flatMap { step ->
            when (step.id) {
                StepId.TARGET_PER_HOUR -> capSteps + step.copy(value = retained)
                StepId.TOTAL -> listOf(step.copy(value = total))
                else -> listOf(step)
            }
        }
        return carbs.copy(
            values = carbs.values.copy(targetGramsPerHour = retained, totalGrams = total),
            steps = steps,
            warnings = carbs.warnings + listOfNotNull(WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE.takeIf { limited })
        )
    }

    /**
     * Décision « prises pendant » (ticket 111, 084-b) : la politique du sport ([DuringEffortPolicy]) d'abord, puis la
     * durée minimale. [DuringEffortPolicy.WITH_FEED_SUPPORT] : prises seulement si un ravitaillement est déclaré
     * ([SessionInput.feedSupport]), sinon [NoIntakeReason.NO_FEED_SUPPORT]. Durée : prises seulement si la durée
     * retenue est **strictement** supérieure à `minDurationForIntakesMinutes` (décision PO du 08/12/2026, Q3 : à
     * 90 min pile, aucune prise) ; sans effet pour les règles communes (seuil 0, durée d'au moins 1 min).
     */
    internal fun intakesDuring(rules: SportRules, durationMinutes: Double, feedSupport: Boolean): IntakesDuringEffort {
        val policyReason = when (rules.duringEffort) {
            DuringEffortPolicy.ALWAYS -> null
            DuringEffortPolicy.NEVER -> NoIntakeReason.SPORT
            DuringEffortPolicy.WITH_FEED_SUPPORT -> NoIntakeReason.NO_FEED_SUPPORT.takeUnless { feedSupport }
        }
        val reason = policyReason
            ?: NoIntakeReason.DURATION.takeIf { durationMinutes <= rules.minDurationForIntakesMinutes }
        return reason?.let { IntakesDuringEffort.None(it) } ?: IntakesDuringEffort.Allowed
    }

    /**
     * Séance sans prise pendant l'effort (note technique (b) de la fiche 084, réalisée au 084-b) : le résultat ne
     * contient plus rien qui décrive une cible pendant l'effort.
     * - Valeurs : cibles et totaux de glucides, d'eau et de sodium à 0, cible brute à 0, `capped = false` ; perte
     *   sudorale gardée, perte de poids attendue recalculée sans eau bue.
     * - Glucides : avertissements retirés (tous décrivent la cible) ; étapes gardées seulement pour la durée
     *   ([noIntakeScope] = [NoIntakeScope.DURATION]) ; hypothèses et récupération gardées dans le résultat (liste
     *   figée par le corpus v8) ; celles à présenter sont triées par [shownAssumptions] (BUG-205).
     * - Eau et sodium : étapes et avertissements classés par [noIntakeScope] ; « cible pendant » retirés, estimation
     *   de la perte gardée ; `EXPECTED_LOSS_ABOVE_TARGET` et l'étape `EXPECTED_BODY_MASS_LOSS` recalculés.
     * Sans étape `SOFT_CAP`, `compositionTargets()` n'a plus de plafond de séance.
     */
    private fun withoutIntakes(result: SessionResult): SessionResult {
        val carbs = result.carbs
        val hydration = result.hydration
        val conditions = hydration.conditions
        val lossPercent = hydration.values.sweatRateMlPerHour * conditions.durationHours /
            (conditions.bodyMassKg * ML_PER_KG) * PERCENT
        val lossAboveTarget = lossPercent > hydration.parameters.allowedBodyMassLossFraction * PERCENT + EPSILON
        val hydrationSteps = hydration.steps.mapNotNull {
            when (noIntakeScope(it.id)) {
                NoIntakeScope.DURING_TARGET -> null
                NoIntakeScope.EXPECTED_LOSS -> it.copy(value = lossPercent)
                NoIntakeScope.DURATION, NoIntakeScope.SWEAT_LOSS -> it
            }
        }
        // Les avertissements gardés (estimation de la perte) précèdent toujours `EXPECTED_LOSS_ABOVE_TARGET` dans le
        // calcul de l'eau : l'ordre du calcul est conservé.
        val hydrationWarnings = hydration.warnings.filter { noIntakeScope(it) == NoIntakeScope.SWEAT_LOSS } +
            listOfNotNull(WarningCode.EXPECTED_LOSS_ABOVE_TARGET.takeIf { lossAboveTarget })
        return result.copy(
            carbs = carbs.copy(
                values = CarbValues(
                    targetGramsPerHour = 0.0,
                    totalGrams = 0.0,
                    rawTargetGramsPerHour = 0.0,
                    capped = false
                ),
                steps = carbs.steps.filter { noIntakeScope(it.id) == NoIntakeScope.DURATION },
                warnings = emptyList()
            ),
            hydration = hydration.copy(
                values = hydration.values.copy(
                    waterMlPerHour = 0.0,
                    waterTotalMl = 0.0,
                    sodiumMgPerHour = 0.0,
                    sodiumTotalMg = 0.0,
                    expectedBodyMassLossPercent = lossPercent
                ),
                steps = hydrationSteps,
                warnings = hydrationWarnings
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
            sportMaxWaterMlPerHour = parameters.rulesFor(input.sport).maxWaterMlPerHour,
            sweatSource = parameters.rulesFor(input.sport).sweatSource,
            waterTemperatureCelsius = waterOf(input)?.temperatureCelsius,
            wetsuit = waterOf(input)?.wetsuit ?: false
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

    /**
     * Plafond des glucides propre au sport (ticket 111), selon le réglage « intestin entraîné » et, pour son plafond, la
     * durée saisie (ticket 084-c, Q4) ; `null` = aucun.
     */
    private fun sportCarbCap(input: SessionInput): Double? =
        parameters.rulesFor(input.sport).carbSoftCapFor(input.athlete.trainedGut, input.durationMinutes)

    /**
     * Conditions d'eau lues par le calcul : seulement pour un sport qui a des variantes d'eau (ticket 084-c) ; pour un
     * sport à terre, elles sont refusées par [catalogErrors] et jamais lues.
     */
    private fun waterOf(input: SessionInput): WaterConditions? =
        input.water?.takeIf { input.sport.waterVenues.isNotEmpty() }

    /**
     * Conseils de la séance (ticket 084-c, décision D4), d'après les règles du sport ; aucun pour les règles communes :
     * - avant : repas et verre d'eau à partir de `beforeMealAndWaterFromMinutes` ; collation à partir de
     *   `beforeCarbSnack.fromMinutes` (seuils **inclus**, décision PO du 08/12/2026, Q8) ;
     * - après : soif et repas habituel à partir de `afterThirstAndMealFromMinutes` (en plus de CAL-3, Q9) ;
     * - « prévois un accompagnateur » : durée **strictement** au-delà de `escortWithoutFeedSupportAfterMinutes`, dans une
     *   variante d'eau où un ravitaillement est possible ([WaterVenue.feedSupportPossible], eau libre) mais non déclaré
     *   (Q3 ; jamais en piscine, Q8).
     */
    internal fun advice(rules: SportRules, durationMinutes: Double, input: SessionInput): SessionAdvice {
        val mealAndWater = rules.beforeMealAndWaterFromMinutes?.let { durationMinutes >= it } == true
        val snack = rules.beforeCarbSnack?.takeIf { durationMinutes >= it.fromMinutes }
        val after = rules.afterThirstAndMealFromMinutes?.let { durationMinutes >= it } == true
        val venue = waterOf(input)?.venue?.takeIf { it in input.sport.waterVenues }
        val escort = rules.escortWithoutFeedSupportAfterMinutes?.let { durationMinutes > it } == true &&
            venue?.feedSupportPossible == true && !input.feedSupport
        return SessionAdvice(
            before = listOfNotNull(
                BeforeAdvice.CARB_MEAL.takeIf { mealAndWater },
                BeforeAdvice.WATER_GLASS.takeIf { mealAndWater },
                BeforeAdvice.CARB_SNACK.takeIf { snack != null }
            ),
            snack = snack?.let { CarbSnackAdvice(it.minCarbGrams, it.maxCarbGrams, it.withinMinutesBefore) },
            after = listOfNotNull(
                AfterAdvice.DRINK_TO_THIRST.takeIf { after },
                AfterAdvice.USUAL_MEAL.takeIf { after }
            ),
            warnings = listOfNotNull(AdviceWarning.ESCORT_WITHOUT_FEED_SUPPORT.takeIf { escort })
        )
    }

    private companion object {
        const val NEUTRAL_RPE = 5
        const val MAX_RPE = 10
        const val MINUTES_PER_HOUR = 60.0
        const val ML_PER_KG = 1_000.0
        const val PERCENT = 100.0
        const val EPSILON = 1e-9
    }
}
