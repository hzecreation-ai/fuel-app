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
 */
data class HydrationConditions(
    val temperatureCelsius: Double,
    val relativeHumidityPercent: Double,
    val sweatProfile: SweatProfile,
    val sweatSaltiness: SweatSaltiness,
    val bodyMassKg: Double,
    val bodyMassEntered: Boolean,
    val durationHours: Double
)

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
}

/**
 * Estimation de l'eau et du sodium d'une séance (HYD-1, architecture §6.4) — **estimation prudente**, pas une
 * prescription (R5).
 *
 * Étapes :
 * 1. Conditions : température, humidité (météo, saisie ou défaut), profil, salinité, poids (ou référence).
 * 2. Perte sudorale S = base(profil) × f(°C) × f(humidité) × f(intensité) × f(poids) (mL/h).
 * 3. Déficit toléré D = 2 % × poids ; eau nécessaire = max(0, S × durée − D) / durée.
 * 4. Eau conseillée = min(max(nécessaire, plancher 300), min(plafond 1 200, 0,8 × S)) : **jamais plus que la
 *    perte estimée** — le plancher cède devant cette limite (hyponatrémie, Hew-Butler 2015).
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

        val temperature = input.temperatureCelsius
            ?: parameters.defaultTemperatureCelsius.also { assumptions += AssumptionCode.DEFAULT_TEMPERATURE }
        val humidity = input.relativeHumidityPercent
            ?: parameters.defaultRelativeHumidityPercent.also { assumptions += AssumptionCode.DEFAULT_HUMIDITY }
        val profile = input.sweatProfile
            ?: parameters.defaultSweatProfile.also { assumptions += AssumptionCode.DEFAULT_SWEAT_PROFILE }
        val saltiness = input.sweatSaltiness
            ?: parameters.defaultSweatSaltiness.also { assumptions += AssumptionCode.DEFAULT_SWEAT_SALTINESS }
        val bodyMass = input.bodyMassKg ?: parameters.referenceBodyMassKg
        assumptions +=
            if (input.bodyMassKg == null) AssumptionCode.REFERENCE_BODY_MASS else AssumptionCode.BODY_MASS_USED

        step(StepId.TEMPERATURE, temperature, StepUnit.CELSIUS)
        step(StepId.RELATIVE_HUMIDITY, humidity, StepUnit.PERCENT)
        // Chaleur : moyenne de la séance, ou heure la plus chaude de la fenêtre météo si connue (BUG-033).
        val peakTemperature = input.peakTemperatureCelsius
        val peakHumidity = input.peakRelativeHumidityPercent ?: humidity
        if (heatStress(temperature, humidity) ||
            (peakTemperature != null && heatStress(peakTemperature, peakHumidity))
        ) {
            warnings += WarningCode.HEAT_STRESS
        }

        val base =
            step(
                StepId.BASE_SWEAT_RATE,
                parameters.baseSweatRateMlPerHourByProfile.getValue(profile),
                StepUnit.MILLILITERS_PER_HOUR
            )
        val temperatureLookup = parameters.temperatureSweatFactor.lookup(temperature)
        if (temperatureLookup.range != TableRange.WITHIN) warnings += WarningCode.TEMPERATURE_OUTSIDE_TABLE
        val temperatureFactor = step(StepId.TEMPERATURE_SWEAT_FACTOR, temperatureLookup.value, StepUnit.RATIO)
        val humidityFactor =
            step(StepId.HUMIDITY_SWEAT_FACTOR, parameters.humiditySweatFactor.valueAt(humidity), StepUnit.RATIO)

        val index = step(StepId.INTENSITY_INDEX, intensityIndex(input.intensity, warnings), StepUnit.RPE)
        val intensityFactor =
            step(StepId.INTENSITY_SWEAT_FACTOR, parameters.intensitySweatFactor.valueAt(index), StepUnit.RATIO)

        step(StepId.BODY_MASS, bodyMass, StepUnit.KILOGRAMS)
        val rawMassFactor = bodyMass / parameters.referenceBodyMassKg
        // La borne basse n'agit jamais pour un poids accepté (vérifié dans HydrationParameters) : seule la borne
        // haute peut réduire le facteur, jamais l'augmenter pour une personne légère (revue 005, I2).
        val massFactor = rawMassFactor.coerceIn(parameters.minBodyMassFactor, parameters.maxBodyMassFactor)
        if (rawMassFactor > parameters.maxBodyMassFactor) warnings += WarningCode.BODY_MASS_FACTOR_BOUNDED
        step(StepId.BODY_MASS_SWEAT_FACTOR, massFactor, StepUnit.RATIO)

        val rawSweat = base * temperatureFactor * humidityFactor * intensityFactor * massFactor
        if (rawSweat > parameters.maxSweatRateMlPerHour) warnings += WarningCode.SWEAT_LOSS_CAPPED
        val sweat = step(
            StepId.SWEAT_RATE,
            minOf(rawSweat, parameters.maxSweatRateMlPerHour),
            StepUnit.MILLILITERS_PER_HOUR
        )

        val allowedDeficit = step(
            StepId.ALLOWED_FLUID_DEFICIT,
            parameters.allowedBodyMassLossFraction * bodyMass * ML_PER_KG,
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
        val water = step(StepId.WATER_TARGET_PER_HOUR, minOf(wanted, ceiling), StepUnit.MILLILITERS_PER_HOUR)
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
                    hours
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
        input.temperatureCelsius?.let {
            if (!(it >= parameters.minTemperatureCelsius && it <= parameters.maxTemperatureCelsius)) {
                errors += InputError.TEMPERATURE_OUT_OF_RANGE
            }
        }
        input.relativeHumidityPercent?.let {
            if (!(it >= 0.0 && it <= MAX_HUMIDITY)) errors += InputError.HUMIDITY_OUT_OF_RANGE
        }
        input.bodyMassKg?.let {
            if (!(it >= parameters.minBodyMassKg && it <= parameters.maxBodyMassKg)) {
                errors += InputError.BODY_MASS_OUT_OF_RANGE
            }
        }
        return errors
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
