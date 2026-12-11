package app.fuel.engine.hydration

import app.fuel.engine.AssumptionCode
import app.fuel.engine.CalcStep
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.HydrationParameters
import app.fuel.engine.InputError
import app.fuel.engine.PerceivedEffortParameters
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.SweatSource
import app.fuel.engine.TableRange
import app.fuel.engine.WarningCode

/**
 * Cibles eau et sodium (non arrondies) — API utilisée par la composition du ravito (ticket 006).
 *
 * @property waterMlPerHour eau conseillée (mL/h), jamais au-dessus du plafond ni de la fraction max de la perte.
 * @property waterTotalMl eau sur la séance (mL).
 * @property sodiumMgPerHour sodium conseillé (mg/h), dans les garde-fous.
 * @property sodiumTotalMg sodium sur la séance (mg).
 * @property sweatRateMlPerHour perte sudorale estimée (mL/h) — limite à ne pas dépasser en eau.
 * @property expectedBodyMassLossPercent perte de poids attendue malgré l'eau conseillée (% du poids retenu).
 */
data class HydrationValues(
    val waterMlPerHour: Double,
    val waterTotalMl: Double,
    val sodiumMgPerHour: Double,
    val sodiumTotalMg: Double,
    val sweatRateMlPerHour: Double,
    val expectedBodyMassLossPercent: Double
)

/**
 * Conditions retenues, à afficher en clair (HYD-1 CA3 : « 25 °C, 60 % d'humidité, profil moyen ») ; les valeurs
 * par défaut sont signalées par les [AssumptionCode] correspondants.
 *
 * @property bodyMassKg poids retenu (saisi ou référence) ; [bodyMassEntered] dit lequel.
 * @property water conditions d'eau d'une sudation dans l'eau (`SweatSource.WATER`, ticket 084-b), `null` à terre. En
 * sudation dans l'eau, [temperatureCelsius], [relativeHumidityPercent] et [sweatProfile] ne servent pas au calcul :
 * ils valent les défauts des paramètres (profil : celui saisi, sinon le défaut), sans hypothèse signalée.
 */
data class HydrationConditions(
    val temperatureCelsius: Double,
    val relativeHumidityPercent: Double,
    val sweatProfile: SweatProfile,
    val sweatSaltiness: SweatSaltiness,
    val bodyMassKg: Double,
    val bodyMassEntered: Boolean,
    val durationHours: Double,
    val water: WaterSweatConditions? = null
)

/**
 * Conditions d'eau retenues pour la sudation dans l'eau (ticket 084-b).
 *
 * @property temperatureCelsius température de l'eau saisie ; `null` = non saisie (ligne par défaut, hypothèse
 * `DEFAULT_WATER_TEMPERATURE`).
 * @property wetsuit combinaison portée.
 */
data class WaterSweatConditions(val temperatureCelsius: Double?, val wetsuit: Boolean)

/** Résultat de l'estimation eau et sodium (même forme que les calculs glucidiques, ADR 006). */
data class HydrationResult(
    val values: HydrationValues,
    val conditions: HydrationConditions,
    val steps: List<CalcStep>,
    val warnings: List<WarningCode>,
    val assumptions: List<AssumptionCode>,
    val engineVersion: Int,
    val parameters: HydrationParameters
) {
    /** Valeur d'une étape, ou `null` si elle n'a pas eu lieu. */
    fun step(id: StepId): Double? = steps.firstOrNull { it.id == id }?.value

    /**
     * Plafond d'eau conseillé pendant l'effort (mL/h, étape `WATER_CEILING`). Séance sans prise pendant (ticket 084-b :
     * étapes de cible retirées, `IntakesDuringEffort.None`) : **0**, rien n'est à boire pendant. Garde-fou de BUG-201
     * (ticket 084-g) : la composition (`PlanComposer`) et le contrôle d'un plan (`HydrationPlanChecker`) ne lèvent plus
     * d'exception sur une telle séance ; ils rendent un résultat typé (jauge Eau « selon ta soif », eau prévue signalée
     * au-dessus du plafond conseillé). Séance avec prises : la valeur de l'étape, inchangée.
     */
    fun waterCeilingMlPerHour(): Double = step(StepId.WATER_CEILING) ?: NO_INTAKE_WATER_CEILING_ML_PER_HOUR

    companion object {
        /** Plafond d'eau d'une séance sans prise pendant (BUG-201) : rien n'est prescrit pendant l'effort. */
        const val NO_INTAKE_WATER_CEILING_ML_PER_HOUR = 0.0
    }
}

/**
 * Estimation de l'eau et du sodium d'une séance (HYD-1, architecture §6.4) — **estimation prudente**, pas une
 * prescription (R5).
 *
 * Étapes :
 * 1. Conditions : température, humidité (météo, saisie ou défaut), profil, salinité, poids (ou référence).
 * 2. Perte sudorale S = base(profil) × f(°C) × f(humidité) × f(intensité) × f(poids) (mL/h).
 *    Natation (`SweatSource.WATER`, ticket 084-b) : S = palier de la température de l'eau, relevé par la combinaison
 *    en eau chaude (`HydrationParameters.waterSweat`) ; l'air n'est ni lu ni contrôlé, pas d'avertissement chaleur.
 * 3. Déficit toléré D = 2 % × poids (vélo et course d'un triathlon : leur part de la marge du triathlon, fournie par
 *    `MultisportEngine`, ticket 124) ; eau nécessaire = max(0, S × durée − D) / durée.
 * 4. Eau conseillée = min(max(nécessaire, plancher 300), min(plafond 1 200, 0,8 × S)) : **jamais plus que la
 *    perte estimée** — le plancher cède devant cette limite (hyponatrémie, Hew-Butler 2015).
 *    Plafond par prise (ticket 119, natation) : au plus `IntakeWaterCap.maxPerIntakeMl` × arrêts ÷ durée.
 * 5. Sodium = eau conseillée × concentration sudorale, borné entre min(200, eau × concentration max)
 *    et 1 500 mg/h.
 *    La perte sudorale estimée est plafonnée à 3 000 mL/h ; durée minimale 1 min.
 * 6. Totaux et perte de poids attendue = (S − eau) × durée / poids.
 *
 * Fonction pure : aucun accès réseau, disque ni horloge ; la météo est fournie par l'appelant (ADR 005).
 *
 * `internal` à `:engine` (ticket 111, ADR 013 § 3) : hors du moteur, le calcul d'une séance passe par `SessionEngine`.
 */
internal class HydrationCalculator(private val parameters: HydrationParameters = EngineParameters.DEFAULT.hydration) {

    fun calculate(input: HydrationInput): EngineResult<HydrationResult> {
        val errors = validate(input)
        if (errors.isNotEmpty()) return EngineResult.Invalid(errors)

        val steps = mutableListOf<CalcStep>()
        val warnings = mutableListOf<WarningCode>()
        val assumptions = mutableListOf(AssumptionCode.HYDRATION_ESTIMATE)
        fun step(id: StepId, value: Double, unit: StepUnit) = value.also { steps += CalcStep(id, it, unit) }

        val hours = step(StepId.DURATION, input.durationMinutes / MINUTES_PER_HOUR, StepUnit.HOURS)

        // Ticket 084-b : en sudation dans l'eau, ni l'air ni le profil de sudation ne sont lus (aucune hypothèse sur
        // eux) ; les conditions gardent les défauts des paramètres (voir HydrationConditions).
        val inAir = input.sweatSource == SweatSource.AIR
        val temperature: Double
        val humidity: Double
        val profile: SweatProfile
        if (inAir) {
            temperature = input.temperatureCelsius
                ?: parameters.defaultTemperatureCelsius.also { assumptions += AssumptionCode.DEFAULT_TEMPERATURE }
            humidity = input.relativeHumidityPercent
                ?: parameters.defaultRelativeHumidityPercent.also { assumptions += AssumptionCode.DEFAULT_HUMIDITY }
            profile = input.sweatProfile
                ?: parameters.defaultSweatProfile.also { assumptions += AssumptionCode.DEFAULT_SWEAT_PROFILE }
        } else {
            if (input.waterTemperatureCelsius == null) assumptions += AssumptionCode.DEFAULT_WATER_TEMPERATURE
            temperature = parameters.defaultTemperatureCelsius
            humidity = parameters.defaultRelativeHumidityPercent
            profile = input.sweatProfile ?: parameters.defaultSweatProfile
        }
        val saltiness = input.sweatSaltiness
            ?: parameters.defaultSweatSaltiness.also { assumptions += AssumptionCode.DEFAULT_SWEAT_SALTINESS }
        val bodyMass = input.bodyMassKg ?: parameters.referenceBodyMassKg
        assumptions += when {
            input.bodyMassKg == null -> AssumptionCode.REFERENCE_BODY_MASS

            // Ticket 084-c : dans l'eau, le poids ne sert qu'à la perte tolérée et à la perte de poids attendue.
            inAir -> AssumptionCode.BODY_MASS_USED

            else -> AssumptionCode.BODY_MASS_USED_IN_WATER
        }

        val rawSweat = if (inAir) {
            airSweatRate(input, AirSweat(temperature, humidity, profile, bodyMass), warnings, ::step)
        } else {
            waterSweatRate(input, bodyMass, warnings, ::step)
        }
        if (rawSweat > parameters.maxSweatRateMlPerHour) warnings += WarningCode.SWEAT_LOSS_CAPPED
        val sweat = step(
            StepId.SWEAT_RATE,
            minOf(rawSweat, parameters.maxSweatRateMlPerHour),
            StepUnit.MILLILITERS_PER_HOUR
        )

        // Ticket 124 (moteur v12) : le vélo et la course d'un triathlon reçoivent leur part de la marge du triathlon.
        val allowedDeficit = step(
            StepId.ALLOWED_FLUID_DEFICIT,
            input.allowedFluidDeficitMl ?: (parameters.allowedBodyMassLossFraction * bodyMass * ML_PER_KG),
            StepUnit.MILLILITERS
        )
        val needed = step(
            StepId.WATER_NEEDED_PER_HOUR,
            maxOf(0.0, sweat * hours - allowedDeficit) / hours,
            StepUnit.MILLILITERS_PER_HOUR
        )
        val floor = step(StepId.WATER_FLOOR, parameters.minWaterMlPerHour, StepUnit.MILLILITERS_PER_HOUR)
        val sweatLimit = parameters.maxReplacementFractionOfSweat * sweat
        // Ticket 111 : plafond absolu, et plafond propre au sport s'il y en a un.
        val maxWater =
            input.sportMaxWaterMlPerHour?.let { minOf(parameters.maxWaterMlPerHour, it) }
                ?: parameters.maxWaterMlPerHour
        val ceiling = step(StepId.WATER_CEILING, minOf(maxWater, sweatLimit), StepUnit.MILLILITERS_PER_HOUR)
        val wanted = maxOf(needed, floor)
        if (wanted > ceiling) {
            warnings += if (sweatLimit < maxWater) {
                WarningCode.WATER_LIMITED_BY_SWEAT_LOSS
            } else {
                WarningCode.WATER_CAPPED_AT_MAX
            }
        }
        val beforeIntakeCap = minOf(wanted, ceiling)
        // Ticket 119 (moteur v9) : au plus tant par arrêt ; étapes présentes même si ce plafond ne limite pas.
        val intakeCap = input.intakeWaterCap?.let { cap ->
            val stops = step(StepId.INTAKE_STOPS, cap.stops.toDouble(), StepUnit.COUNT)
            val perIntake = step(StepId.MAX_WATER_PER_INTAKE, cap.maxPerIntakeMl, StepUnit.MILLILITERS)
            step(StepId.WATER_INTAKE_CAP_PER_HOUR, perIntake * stops / hours, StepUnit.MILLILITERS_PER_HOUR)
        }
        if (intakeCap != null && beforeIntakeCap > intakeCap) warnings += WarningCode.WATER_LIMITED_BY_INTAKE_SIZE
        val water = step(
            StepId.WATER_TARGET_PER_HOUR,
            intakeCap?.let { minOf(beforeIntakeCap, it) } ?: beforeIntakeCap,
            StepUnit.MILLILITERS_PER_HOUR
        )
        val waterTotal = step(StepId.WATER_TOTAL, water * hours, StepUnit.MILLILITERS)

        val lossPercent = step(
            StepId.EXPECTED_BODY_MASS_LOSS,
            (sweat - water) * hours / (bodyMass * ML_PER_KG) * PERCENT,
            StepUnit.PERCENT
        )
        if (lossPercent > parameters.allowedBodyMassLossFraction * PERCENT + EPSILON) {
            warnings += WarningCode.EXPECTED_LOSS_ABOVE_TARGET
        }

        val concentration = step(
            StepId.SWEAT_SODIUM_CONCENTRATION,
            parameters.sodiumMgPerLiterBySaltiness.getValue(saltiness),
            StepUnit.MILLIGRAMS_PER_LITER
        )
        val sodiumNeeded = step(
            StepId.SODIUM_NEEDED_PER_HOUR,
            water * concentration / ML_PER_LITER,
            StepUnit.MILLIGRAMS_PER_HOUR
        )
        // Plancher effectif : jamais une concentration plus forte que la sueur la plus salée (revue 005, M4).
        val maxConcentration = parameters.sodiumMgPerLiterBySaltiness.values.max()
        val sodiumFloor = step(
            StepId.SODIUM_FLOOR,
            minOf(parameters.minSodiumMgPerHour, water * maxConcentration / ML_PER_LITER),
            StepUnit.MILLIGRAMS_PER_HOUR
        )
        if (sodiumNeeded > parameters.maxSodiumMgPerHour) warnings += WarningCode.SODIUM_CAPPED_AT_MAX
        if (sodiumNeeded < sodiumFloor) warnings += WarningCode.SODIUM_RAISED_TO_MIN
        val sodium = step(
            StepId.SODIUM_TARGET_PER_HOUR,
            sodiumNeeded.coerceIn(sodiumFloor, parameters.maxSodiumMgPerHour),
            StepUnit.MILLIGRAMS_PER_HOUR
        )
        val sodiumTotal = step(StepId.SODIUM_TOTAL, sodium * hours, StepUnit.MILLIGRAMS)

        return EngineResult.Success(
            HydrationResult(
                values = HydrationValues(water, waterTotal, sodium, sodiumTotal, sweat, lossPercent),
                conditions = HydrationConditions(
                    temperature,
                    humidity,
                    profile,
                    saltiness,
                    bodyMass,
                    input.bodyMassKg != null,
                    hours,
                    water = if (inAir) null else WaterSweatConditions(input.waterTemperatureCelsius, input.wetsuit)
                ),
                steps = steps.toList(),
                warnings = warnings.toList(),
                assumptions = assumptions.toList(),
                engineVersion = ENGINE_VERSION,
                parameters = parameters
            )
        )
    }

    /** Chaleur (≥ 30 °C) ou chaleur humide (≥ 27 °C et ≥ 70 %), seuils de [HydrationParameters]. */
    private fun heatStress(temperature: Double, humidity: Double): Boolean =
        temperature >= parameters.heatStressTemperatureCelsius ||
            (
                temperature >= parameters.heatStressHumidTemperatureCelsius &&
                    humidity >= parameters.heatStressHumidityPercent
                )

    private fun intensityIndex(intensity: HydrationIntensity, warnings: MutableList<WarningCode>): Double =
        when (intensity) {
            is HydrationIntensity.Rpe -> intensity.value.toDouble()

            is HydrationIntensity.Level -> parameters.rpeByLevel.getValue(intensity.level)

            is HydrationIntensity.IntensityFactor -> {
                val lookup = parameters.intensityIndexByIntensityFactor.lookup(intensity.intensityFactor)
                when (lookup.range) {
                    TableRange.BELOW -> warnings += WarningCode.INTENSITY_BELOW_TABLE
                    TableRange.ABOVE -> warnings += WarningCode.INTENSITY_ABOVE_TABLE
                    TableRange.WITHIN -> Unit
                }
                lookup.value
            }
        }

    private fun validate(input: HydrationInput): List<InputError> {
        val errors = mutableListOf<InputError>()
        // Formes `!(a > min && a <= max)` : rejettent aussi NaN et ±∞.
        val minutes = input.durationMinutes
        if (!(minutes > 0.0)) {
            errors += InputError.DURATION_NOT_POSITIVE
        } else if (minutes < parameters.minDurationMinutes || !(minutes / MINUTES_PER_HOUR > 0.0)) {
            // BUG-003 : une durée infime donnait 0 h puis 0 / 0 = NaN ; `heures > 0` vérifié aussi par sécurité.
            errors += InputError.DURATION_TOO_SHORT
        } else if (!(minutes <= parameters.maxDurationMinutes)) {
            errors += InputError.DURATION_TOO_LONG
        }
        when (val intensity = input.intensity) {
            is HydrationIntensity.Rpe -> {
                val range = PerceivedEffortParameters.MIN_RPE..PerceivedEffortParameters.MAX_RPE
                if (intensity.value !in range) errors += InputError.RPE_OUT_OF_RANGE
            }

            is HydrationIntensity.IntensityFactor -> {
                val f = intensity.intensityFactor
                if (!(f > 0.0 && f <= parameters.maxIntensityFactor)) errors += InputError.INTENSITY_FACTOR_OUT_OF_RANGE
            }

            is HydrationIntensity.Level -> Unit
        }
        // Ticket 084-b : l'air n'est ni lu ni contrôlé pour une sudation dans l'eau.
        if (input.sweatSource == SweatSource.AIR) {
            input.temperatureCelsius?.let {
                if (!(it >= parameters.minTemperatureCelsius && it <= parameters.maxTemperatureCelsius)) {
                    errors += InputError.TEMPERATURE_OUT_OF_RANGE
                }
            }
            input.relativeHumidityPercent?.let {
                if (!(it >= 0.0 && it <= MAX_HUMIDITY)) errors += InputError.HUMIDITY_OUT_OF_RANGE
            }
        }
        input.bodyMassKg?.let {
            if (!(it >= parameters.minBodyMassKg && it <= parameters.maxBodyMassKg)) {
                errors += InputError.BODY_MASS_OUT_OF_RANGE
            }
        }
        // Garde-fou de saisie (ticket 084-b), contrôlé dès que la température de l'eau est fournie.
        input.waterTemperatureCelsius?.let {
            val water = parameters.waterSweat
            if (!(it >= water.minTemperatureCelsius && it <= water.maxTemperatureCelsius)) {
                errors += InputError.WATER_TEMPERATURE_OUT_OF_RANGE
            }
        }
        return errors
    }

    /** Facteurs de la sudation à terre (HYD-1) : conditions retenues de l'air, du profil et du poids. */
    private class AirSweat(
        val temperature: Double,
        val humidity: Double,
        val profile: SweatProfile,
        val bodyMass: Double
    )

    /**
     * Perte sudorale à terre avant plafond (HYD-1) : base(profil) × f(°C) × f(humidité) × f(intensité) × f(poids), avec
     * l'avertissement chaleur (moyenne, ou heure la plus chaude de la fenêtre météo, BUG-033). Étapes et
     * avertissements dans l'ordre de la v7.
     */
    private fun airSweatRate(
        input: HydrationInput,
        air: AirSweat,
        warnings: MutableList<WarningCode>,
        step: (StepId, Double, StepUnit) -> Double
    ): Double {
        step(StepId.TEMPERATURE, air.temperature, StepUnit.CELSIUS)
        step(StepId.RELATIVE_HUMIDITY, air.humidity, StepUnit.PERCENT)
        val peakTemperature = input.peakTemperatureCelsius
        val peakHumidity = input.peakRelativeHumidityPercent ?: air.humidity
        if (heatStress(air.temperature, air.humidity) ||
            (peakTemperature != null && heatStress(peakTemperature, peakHumidity))
        ) {
            warnings += WarningCode.HEAT_STRESS
        }

        val base = step(
            StepId.BASE_SWEAT_RATE,
            parameters.baseSweatRateMlPerHourByProfile.getValue(air.profile),
            StepUnit.MILLILITERS_PER_HOUR
        )
        val temperatureLookup = parameters.temperatureSweatFactor.lookup(air.temperature)
        if (temperatureLookup.range != TableRange.WITHIN) warnings += WarningCode.TEMPERATURE_OUTSIDE_TABLE
        val temperatureFactor = step(StepId.TEMPERATURE_SWEAT_FACTOR, temperatureLookup.value, StepUnit.RATIO)
        val humidityFactor =
            step(StepId.HUMIDITY_SWEAT_FACTOR, parameters.humiditySweatFactor.valueAt(air.humidity), StepUnit.RATIO)

        val index = step(StepId.INTENSITY_INDEX, intensityIndex(input.intensity, warnings), StepUnit.RPE)
        val intensityFactor =
            step(StepId.INTENSITY_SWEAT_FACTOR, parameters.intensitySweatFactor.valueAt(index), StepUnit.RATIO)

        step(StepId.BODY_MASS, air.bodyMass, StepUnit.KILOGRAMS)
        val rawMassFactor = air.bodyMass / parameters.referenceBodyMassKg
        // La borne basse n'agit jamais pour un poids accepté (vérifié dans HydrationParameters) : seule la borne
        // haute peut réduire le facteur, jamais l'augmenter pour une personne légère (revue 005, I2).
        val massFactor = rawMassFactor.coerceIn(parameters.minBodyMassFactor, parameters.maxBodyMassFactor)
        if (rawMassFactor > parameters.maxBodyMassFactor) warnings += WarningCode.BODY_MASS_FACTOR_BOUNDED
        step(StepId.BODY_MASS_SWEAT_FACTOR, massFactor, StepUnit.RATIO)

        return base * temperatureFactor * humidityFactor * intensityFactor * massFactor
    }

    /**
     * Perte sudorale dans l'eau avant plafond (ticket 084-b, décisions Q6 et Q12 du PO) : palier de la température de
     * l'eau (sans température saisie : valeur par défaut, combinaison sans effet) ; combinaison à partir de
     * `wetsuitFromCelsius` : au moins `wetsuitMinSweatRateMlPerHour`. Ni air, ni profil, ni intensité, ni poids ; le
     * poids retenu est affiché (étape `BODY_MASS`) car il sert au déficit toléré et à la perte de poids attendue.
     * Avertissement « eau chaude » (`WARM_WATER`, ticket 084-c, Q11) selon les seuils de `waterSweat`.
     */
    private fun waterSweatRate(
        input: HydrationInput,
        bodyMass: Double,
        warnings: MutableList<WarningCode>,
        step: (StepId, Double, StepUnit) -> Double
    ): Double {
        val table = parameters.waterSweat
        val temperature = input.waterTemperatureCelsius?.let { step(StepId.WATER_TEMPERATURE, it, StepUnit.CELSIUS) }
        if (table.isWarm(temperature, input.wetsuit)) warnings += WarningCode.WARM_WATER
        val line = step(
            StepId.WATER_SWEAT_RATE,
            temperature?.let(table::bandRateAt) ?: table.withoutTemperatureMlPerHour,
            StepUnit.MILLILITERS_PER_HOUR
        )
        val wetsuitFloor = temperature
            ?.takeIf { input.wetsuit && it >= table.wetsuitFromCelsius }
            ?.let {
                step(StepId.WETSUIT_SWEAT_FLOOR, table.wetsuitMinSweatRateMlPerHour, StepUnit.MILLILITERS_PER_HOUR)
            }
        step(StepId.BODY_MASS, bodyMass, StepUnit.KILOGRAMS)
        return maxOf(line, wetsuitFloor ?: line)
    }

    private companion object {
        const val MINUTES_PER_HOUR = 60.0
        const val ML_PER_KG = 1_000.0
        const val ML_PER_LITER = 1_000.0
        const val PERCENT = 100.0
        const val MAX_HUMIDITY = 100.0
        const val EPSILON = 1e-9
    }
}
