package app.fuel.engine.hydration

import app.fuel.engine.AssumptionCode
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.HydrationParameters
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.PiecewiseLinearTable
import app.fuel.engine.StepId
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.WarningCode
import kotlin.math.nextDown
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private fun ok(result: EngineResult<HydrationResult>): HydrationResult {
    assertTrue(result is EngineResult.Success, "expected success, got $result")
    return (result as EngineResult.Success).value
}

private fun ko(result: EngineResult<*>): List<InputError> {
    assertTrue(result is EngineResult.Invalid, "expected invalid, got $result")
    return (result as EngineResult.Invalid).errors
}

private fun HydrationResult.v(id: StepId): Double = requireNotNull(step(id)) { "missing step $id" }

private val TEMPO = HydrationIntensity.Level(IntensityLevel.TEMPO)

/** Cas de référence de l'estimation eau et sodium (HYD-1, ticket 005), calculés à la main dans le ticket. */
class HydrationCalculatorTest {
    private val calculator = HydrationCalculator()

    private fun calc(input: HydrationInput) = ok(calculator.calculate(input))

    @Nested
    inner class ReferenceCases {
        /**
         * H-R01 : 2 h Tempo, 20 °C, 50 %, MEDIUM, AVERAGE, sans poids ⇒ S = 800 mL/h ; D = 1 400 mL ;
         * nécessaire (1 600 − 1 400) / 2 = 100 ⇒ plancher 300 mL/h (plafond 640) ; 600 mL ; sodium 300 × 0,85 = 255 mg/h.
         */
        @Test
        fun `2 h tempo in temperate conditions`() {
            val r = calc(
                HydrationInput(120.0, TEMPO, 20.0, 50.0, SweatProfile.MEDIUM, SweatSaltiness.AVERAGE)
            )
            assertEquals(800.0, r.v(StepId.SWEAT_RATE), 1e-9)
            assertEquals(1_400.0, r.v(StepId.ALLOWED_FLUID_DEFICIT), 1e-9)
            assertEquals(100.0, r.v(StepId.WATER_NEEDED_PER_HOUR), 1e-9)
            assertEquals(640.0, r.v(StepId.WATER_CEILING), 1e-9)
            assertEquals(300.0, r.values.waterMlPerHour, 1e-9)
            assertEquals(600.0, r.values.waterTotalMl, 1e-9)
            assertEquals(255.0, r.values.sodiumMgPerHour, 1e-9)
            assertEquals(510.0, r.values.sodiumTotalMg, 1e-9)
            assertEquals(1.428571, r.values.expectedBodyMassLossPercent, 1e-6)
            assertTrue(r.warnings.isEmpty())
            assertEquals(listOf(AssumptionCode.HYDRATION_ESTIMATE, AssumptionCode.REFERENCE_BODY_MASS), r.assumptions)
            assertEquals(ENGINE_VERSION, r.engineVersion)
            assertEquals(EngineParameters.DEFAULT.hydration, r.parameters)
        }

        /** H-R02 : 4 h Tempo, 30 °C, 50 %, 70 kg ⇒ S = 1 040 ; (4 160 − 1 400) / 4 = 690 mL/h ; 586,5 mg/h ; 2,0 %. */
        @Test
        fun `4 h tempo in the heat`() {
            val r = calc(
                HydrationInput(240.0, TEMPO, 30.0, 50.0, SweatProfile.MEDIUM, SweatSaltiness.AVERAGE, 70.0)
            )
            assertEquals(1_040.0, r.v(StepId.SWEAT_RATE), 1e-9)
            assertEquals(832.0, r.v(StepId.WATER_CEILING), 1e-9)
            assertEquals(690.0, r.values.waterMlPerHour, 1e-9)
            assertEquals(2_760.0, r.values.waterTotalMl, 1e-9)
            assertEquals(586.5, r.values.sodiumMgPerHour, 1e-9)
            assertEquals(2_346.0, r.values.sodiumTotalMg, 1e-9)
            assertEquals(2.0, r.values.expectedBodyMassLossPercent, 1e-9)
            assertEquals(listOf(WarningCode.HEAT_STRESS), r.warnings)
            assertEquals(listOf(AssumptionCode.HYDRATION_ESTIMATE, AssumptionCode.BODY_MASS_USED), r.assumptions)
        }

        /**
         * H-R03 : 4 h Seuil, 35 °C, 80 %, HEAVY, HIGH, 80 kg ⇒ S = 1 200 × 1,45 × 1,09 × 1,2 × 80/70 = 2 601,05 ;
         * eau plafonnée 1 200 ; sodium 1 560 ⇒ 1 500 ; perte attendue 7,0 %.
         */
        @Test
        fun `heavy salty sweater in hot humid weather hits every guard rail`() {
            val r = calc(
                HydrationInput(
                    240.0,
                    HydrationIntensity.Level(IntensityLevel.THRESHOLD),
                    35.0,
                    80.0,
                    SweatProfile.HEAVY,
                    SweatSaltiness.HIGH,
                    80.0
                )
            )
            assertEquals(1.09, r.v(StepId.HUMIDITY_SWEAT_FACTOR), 1e-9)
            assertEquals(2_601.0514, r.v(StepId.SWEAT_RATE), 1e-3)
            assertEquals(1_200.0, r.values.waterMlPerHour, 1e-9)
            assertEquals(1_500.0, r.values.sodiumMgPerHour, 1e-9)
            assertEquals(1_560.0, r.v(StepId.SODIUM_NEEDED_PER_HOUR), 1e-9)
            assertEquals(4_800.0, r.values.waterTotalMl, 1e-9)
            assertEquals(6_000.0, r.values.sodiumTotalMg, 1e-9)
            assertEquals(7.00526, r.values.expectedBodyMassLossPercent, 1e-4)
            assertEquals(
                listOf(
                    WarningCode.HEAT_STRESS,
                    WarningCode.WATER_CAPPED_AT_MAX,
                    WarningCode.EXPECTED_LOSS_ABOVE_TARGET,
                    WarningCode.SODIUM_CAPPED_AT_MAX
                ),
                r.warnings
            )
        }

        /**
         * H-R04 : 1 h Facile, 10 °C, LIGHT, LOW ⇒ S = 500 × 0,75 × 0,75 = 281,25 ; plafond 0,8 × S = 225 < plancher
         * 300 ⇒ eau 225 mL/h (la perte prime) ; sodium 112,5 ⇒ 200 mg/h.
         */
        @Test
        fun `low sweat loss wins over the water floor`() {
            val r = calc(
                HydrationInput(
                    60.0,
                    HydrationIntensity.Level(IntensityLevel.EASY),
                    10.0,
                    50.0,
                    SweatProfile.LIGHT,
                    SweatSaltiness.LOW
                )
            )
            assertEquals(281.25, r.values.sweatRateMlPerHour, 1e-9)
            assertEquals(225.0, r.values.waterMlPerHour, 1e-9)
            assertEquals(200.0, r.values.sodiumMgPerHour, 1e-9)
            assertEquals(0.080357, r.values.expectedBodyMassLossPercent, 1e-6)
            // Plancher sodium effectif = min(200, 0,225 L × 1 300 mg/L = 292,5) = 200 > 112,5 ⇒ relevé et signalé.
            assertEquals(200.0, r.v(StepId.SODIUM_FLOOR), 1e-9)
            assertEquals(
                listOf(WarningCode.WATER_LIMITED_BY_SWEAT_LOSS, WarningCode.SODIUM_RAISED_TO_MIN),
                r.warnings
            )
        }

        /** H-R05 : sans météo ni profil ⇒ 20 °C, 50 %, MEDIUM, AVERAGE, 70 kg, tous signalés ; valeurs de H-R01. */
        @Test
        fun `defaults are used and reported`() {
            val r = calc(HydrationInput(120.0, TEMPO))
            assertEquals(300.0, r.values.waterMlPerHour, 1e-9)
            assertEquals(255.0, r.values.sodiumMgPerHour, 1e-9)
            assertEquals(
                listOf(
                    AssumptionCode.HYDRATION_ESTIMATE,
                    AssumptionCode.DEFAULT_TEMPERATURE,
                    AssumptionCode.DEFAULT_HUMIDITY,
                    AssumptionCode.DEFAULT_SWEAT_PROFILE,
                    AssumptionCode.DEFAULT_SWEAT_SALTINESS,
                    AssumptionCode.REFERENCE_BODY_MASS
                ),
                r.assumptions
            )
            assertEquals(
                HydrationConditions(20.0, 50.0, SweatProfile.MEDIUM, SweatSaltiness.AVERAGE, 70.0, false, 2.0),
                r.conditions
            )
        }

        /** H-R06 : vélo IF 0,75 ⇒ indice 4 ⇒ facteur 0,875 ⇒ S = 700 mL/h ; eau 300 mL/h. */
        @Test
        fun `cycling intensity factor is converted to the common index`() {
            val r = calc(HydrationInput(120.0, HydrationIntensity.IntensityFactor(0.75)))
            assertEquals(4.0, r.v(StepId.INTENSITY_INDEX), 1e-9)
            assertEquals(0.875, r.v(StepId.INTENSITY_SWEAT_FACTOR), 1e-9)
            assertEquals(700.0, r.values.sweatRateMlPerHour, 1e-9)
            assertEquals(300.0, r.values.waterMlPerHour, 1e-9)
            val low = calc(HydrationInput(60.0, HydrationIntensity.IntensityFactor(0.4)))
            assertEquals(listOf(WarningCode.INTENSITY_BELOW_TABLE), low.warnings)
            val high = calc(HydrationInput(60.0, HydrationIntensity.IntensityFactor(1.3)))
            assertEquals(listOf(WarningCode.INTENSITY_ABOVE_TABLE), high.warnings)
        }

        @Test
        fun `steps are in display order`() {
            val r = calc(HydrationInput(120.0, TEMPO))
            assertEquals(
                listOf(
                    StepId.DURATION,
                    StepId.TEMPERATURE,
                    StepId.RELATIVE_HUMIDITY,
                    StepId.BASE_SWEAT_RATE,
                    StepId.TEMPERATURE_SWEAT_FACTOR,
                    StepId.HUMIDITY_SWEAT_FACTOR,
                    StepId.INTENSITY_INDEX,
                    StepId.INTENSITY_SWEAT_FACTOR,
                    StepId.BODY_MASS,
                    StepId.BODY_MASS_SWEAT_FACTOR,
                    StepId.SWEAT_RATE,
                    StepId.ALLOWED_FLUID_DEFICIT,
                    StepId.WATER_NEEDED_PER_HOUR,
                    StepId.WATER_FLOOR,
                    StepId.WATER_CEILING,
                    StepId.WATER_TARGET_PER_HOUR,
                    StepId.WATER_TOTAL,
                    StepId.EXPECTED_BODY_MASS_LOSS,
                    StepId.SWEAT_SODIUM_CONCENTRATION,
                    StepId.SODIUM_NEEDED_PER_HOUR,
                    StepId.SODIUM_FLOOR,
                    StepId.SODIUM_TARGET_PER_HOUR,
                    StepId.SODIUM_TOTAL
                ),
                r.steps.map { it.id }
            )
        }
    }

    /**
     * HYD-1 CA1 : le résultat varie avec chaque paramètre. Base : 4 h Tempo, 25 °C, 50 %, MEDIUM, AVERAGE, 70 kg ⇒
     * S = 920 ; eau (3 680 − 1 400) / 4 = 570 mL/h (ni plancher ni plafond).
     */
    @Nested
    inner class EachInputMatters {
        private val base = HydrationInput(240.0, TEMPO, 25.0, 50.0, SweatProfile.MEDIUM, SweatSaltiness.AVERAGE, 70.0)
        private val baseResult = calc(base)

        @Test
        fun `base case`() {
            assertEquals(570.0, baseResult.values.waterMlPerHour, 1e-9)
            assertEquals(484.5, baseResult.values.sodiumMgPerHour, 1e-9)
        }

        @Test
        fun `each input changes the result`() {
            val expectedWater = mapOf(
                base.copy(durationMinutes = 300.0) to 640.0,
                base.copy(intensity = HydrationIntensity.Level(IntensityLevel.THRESHOLD)) to 754.0,
                base.copy(sweatProfile = SweatProfile.HEAVY) to 1_030.0,
                base.copy(temperatureCelsius = 30.0) to 690.0,
                base.copy(relativeHumidityPercent = 80.0) to 652.8,
                base.copy(bodyMassKg = 80.0) to (920.0 * 8.0 / 7.0 * 4.0 - 1_600.0) / 4.0
            )
            for ((input, water) in expectedWater) {
                assertEquals(water, calc(input).values.waterMlPerHour, 1e-6, "$input")
            }
            val salty = calc(base.copy(sweatSaltiness = SweatSaltiness.HIGH))
            assertEquals(baseResult.values.waterMlPerHour, salty.values.waterMlPerHour, 1e-9)
            assertEquals(741.0, salty.values.sodiumMgPerHour, 1e-9)
            val lowSalt = calc(base.copy(bodyMassKg = null, sweatSaltiness = SweatSaltiness.LOW))
            assertNotEquals(baseResult.values, lowSalt.values)
        }

        @Test
        fun `body mass factor is bounded`() {
            val heavy = calc(base.copy(bodyMassKg = 200.0))
            assertEquals(1.35, heavy.v(StepId.BODY_MASS_SWEAT_FACTOR), 1e-9)
            assertTrue(WarningCode.BODY_MASS_FACTOR_BOUNDED in heavy.warnings)
            // Revue I2 : pas de borne basse relevant le facteur d'une personne légère ; 30 kg ⇒ facteur 30/70.
            val light = calc(base.copy(bodyMassKg = 30.0))
            assertEquals(30.0 / 70.0, light.v(StepId.BODY_MASS_SWEAT_FACTOR), 1e-12)
            assertFalse(WarningCode.BODY_MASS_FACTOR_BOUNDED in light.warnings)
            val realSweat = 920.0 * 30.0 / 70.0
            assertEquals(realSweat, light.values.sweatRateMlPerHour, 1e-9)
            assertTrue(light.values.waterMlPerHour <= 0.8 * realSweat + 1e-9)
            assertEquals(300.0, light.values.waterMlPerHour, 1e-9)
            for (m in listOf(30.0, 40.0, 52.4)) {
                val r = calc(HydrationInput(60.0, HydrationIntensity.Rpe(1), -20.0, 0.0, SweatProfile.LIGHT, null, m))
                assertTrue(r.values.waterMlPerHour <= 0.8 * r.values.sweatRateMlPerHour + 1e-9, "$m")
                assertFalse(WarningCode.BODY_MASS_FACTOR_BOUNDED in r.warnings)
            }
        }

        /** Revue M5 : perte sudorale estimée plafonnée à 3 000 mL/h. */
        @Test
        fun `sweat loss is capped`() {
            val r = calc(
                HydrationInput(240.0, HydrationIntensity.Rpe(10), 45.0, 100.0, SweatProfile.HEAVY, null, 120.0)
            )
            // 1 200 × 1,60 × 1,15 × 1,45 × 1,35 = 4 322 > 3 000.
            assertEquals(3_000.0, r.values.sweatRateMlPerHour, 1e-9)
            assertTrue(WarningCode.SWEAT_LOSS_CAPPED in r.warnings)
            assertFalse(WarningCode.SWEAT_LOSS_CAPPED in calc(base).warnings)
        }

        /** Revue M6 : chaleur humide — avertissement dès 27 °C si humidité ≥ 70 %. */
        @Test
        fun `humid heat triggers the heat warning`() {
            fun heat(t: Double, rh: Double) = WarningCode.HEAT_STRESS in
                calc(base.copy(temperatureCelsius = t, relativeHumidityPercent = rh)).warnings
            assertTrue(heat(27.0, 70.0))
            assertFalse(heat(26.9, 90.0))
            assertFalse(heat(29.0, 69.0))
            assertTrue(heat(30.0, 10.0))
        }

        /** BUG-033 : avertissement chaleur sur l'heure la plus chaude ; besoins calculés sur la moyenne. */
        @Test
        fun `hottest hour of the forecast triggers the heat warning without changing the needs`() {
            val mean = base.copy(temperatureCelsius = 24.0, relativeHumidityPercent = 50.0)
            val peak = mean.copy(peakTemperatureCelsius = 31.0, peakRelativeHumidityPercent = 40.0)
            val humidPeak = mean.copy(peakTemperatureCelsius = 28.0, peakRelativeHumidityPercent = 75.0)
            val mildPeak = mean.copy(peakTemperatureCelsius = 26.0, peakRelativeHumidityPercent = 90.0)

            assertFalse(WarningCode.HEAT_STRESS in calc(mean).warnings)
            assertTrue(WarningCode.HEAT_STRESS in calc(peak).warnings)
            assertTrue(WarningCode.HEAT_STRESS in calc(humidPeak).warnings)
            assertFalse(WarningCode.HEAT_STRESS in calc(mildPeak).warnings)
            assertEquals(calc(mean).values, calc(peak).values)
        }

        /** Revue M4 : plancher sodium jamais plus concentré que la sueur la plus salée (1 300 mg/L). */
        @Test
        fun `sodium floor never exceeds the saltiest sweat concentration`() {
            // Léger, −20 °C, 0 %, RPE 1, 30 kg : S = 500 × 0,6 × 0,9 × 0,5 × 30/70 = 57,857 ; eau 46,286 mL/h.
            val r =
                calc(
                    HydrationInput(
                        60.0,
                        HydrationIntensity.Rpe(1),
                        -20.0,
                        0.0,
                        SweatProfile.LIGHT,
                        SweatSaltiness.LOW,
                        30.0
                    )
                )
            assertEquals(46.2857, r.values.waterMlPerHour, 1e-4)
            assertEquals(46.2857 * 1.3, r.v(StepId.SODIUM_FLOOR), 1e-3)
            assertEquals(46.2857 * 1.3, r.values.sodiumMgPerHour, 1e-3)
            assertTrue(WarningCode.SODIUM_RAISED_TO_MIN in r.warnings)
            assertTrue(r.values.sodiumMgPerHour / r.values.waterMlPerHour * 1_000.0 <= 1_300.0 + 1e-9)
        }

        @Test
        fun `temperature outside the table is clamped with a warning`() {
            val cold = calc(base.copy(temperatureCelsius = -10.0))
            assertEquals(0.60, cold.v(StepId.TEMPERATURE_SWEAT_FACTOR), 1e-9)
            assertEquals(listOf(WarningCode.TEMPERATURE_OUTSIDE_TABLE), cold.warnings)
            val hot = calc(base.copy(temperatureCelsius = 45.0))
            assertEquals(1.60, hot.v(StepId.TEMPERATURE_SWEAT_FACTOR), 1e-9)
            assertTrue(WarningCode.TEMPERATURE_OUTSIDE_TABLE in hot.warnings)
        }
    }

    /** HYD-1 CA2 : garde-fous jamais dépassés ; eau ≤ perte sudorale estimée (prévention de l'hyponatrémie). */
    @Nested
    inner class GuardRails {
        @Test
        fun `guard rails hold on a grid of inputs`() {
            val durations = listOf(10.0, 30.0, 60.0, 120.0, 240.0, 480.0, 1_440.0, 2_880.0)
            val masses = listOf(null, 30.0, 70.0, 120.0, 200.0)
            val conditions = (-20..50 step 5).flatMap { t ->
                (0..100 step 25).flatMap { rh -> SweatProfile.entries.map { Triple(t.toDouble(), rh.toDouble(), it) } }
            }
            val inputs = conditions.flatMap { (t, rh, profile) ->
                SweatSaltiness.entries.flatMap { salt ->
                    listOf(1, 3, 5, 8, 10).flatMap { rpe ->
                        durations.flatMap { d ->
                            masses.map { m -> HydrationInput(d, HydrationIntensity.Rpe(rpe), t, rh, profile, salt, m) }
                        }
                    }
                }
            }
            assertTrue(inputs.size > 100_000)
            for (input in inputs) checkGuardRails(input)
        }

        private fun checkGuardRails(input: HydrationInput) {
            val r = calc(input)
            val v = r.values
            val msg = "$input"
            assertTrue(v.waterMlPerHour <= 1_200.0 + 1e-9, msg)
            assertTrue(v.waterMlPerHour <= 0.8 * v.sweatRateMlPerHour + 1e-9, msg)
            assertTrue(v.waterMlPerHour >= minOf(300.0, 0.8 * v.sweatRateMlPerHour) - 1e-9, msg)
            val sodiumFloor = minOf(200.0, v.waterMlPerHour * 1.3)
            assertTrue(v.sodiumMgPerHour >= sodiumFloor - 1e-9 && v.sodiumMgPerHour <= 1_500.0, msg)
            assertTrue(v.sodiumMgPerHour / v.waterMlPerHour * 1_000.0 <= 1_300.0 + 1e-6, msg)
            assertTrue(r.steps.all { it.value.isFinite() }, msg)
            assertEquals(v.waterMlPerHour * input.durationMinutes / 60.0, v.waterTotalMl, 1e-6)
        }

        @Test
        fun `water and sweat never decrease with temperature, humidity and intensity`() {
            val cases = SweatProfile.entries.flatMap { p -> listOf(60.0, 240.0).map { p to it } }
            for ((profile, d) in cases) {
                var previous = -1.0
                for (t in -20..50) {
                    val w = calc(HydrationInput(d, TEMPO, t.toDouble(), 50.0, profile)).values.waterMlPerHour
                    assertTrue(w >= previous - 1e-9)
                    previous = w
                }
                previous = -1.0
                for (rh in 0..100) {
                    val w = calc(HydrationInput(d, TEMPO, 25.0, rh.toDouble(), profile)).values.waterMlPerHour
                    assertTrue(w >= previous - 1e-9)
                    previous = w
                }
                previous = -1.0
                for (rpe in 1..10) {
                    val s = calc(HydrationInput(d, HydrationIntensity.Rpe(rpe), 25.0, 50.0, profile)).values
                    assertTrue(s.sweatRateMlPerHour >= previous - 1e-9)
                    previous = s.sweatRateMlPerHour
                }
            }
        }
    }

    @Nested
    inner class Validation {
        @Test
        fun `invalid inputs give typed errors`() {
            for (d in listOf(0.0, -1.0, Double.NaN)) {
                assertEquals(
                    listOf(InputError.DURATION_NOT_POSITIVE),
                    ko(calculator.calculate(HydrationInput(d, TEMPO)))
                )
            }
            // BUG-003 : durée minimale 1 min.
            for (d in listOf(Double.MIN_VALUE, 1e-300, 0.5, 1.0.nextDown())) {
                assertEquals(
                    listOf(InputError.DURATION_TOO_SHORT),
                    ko(calculator.calculate(HydrationInput(d, TEMPO)))
                )
            }
            for (d in listOf(2_881.0, Double.POSITIVE_INFINITY)) {
                assertEquals(listOf(InputError.DURATION_TOO_LONG), ko(calculator.calculate(HydrationInput(d, TEMPO))))
            }
            for (t in listOf(-20.1, 50.1, Double.NaN, Double.POSITIVE_INFINITY)) {
                assertEquals(
                    listOf(InputError.TEMPERATURE_OUT_OF_RANGE),
                    ko(calculator.calculate(HydrationInput(60.0, TEMPO, temperatureCelsius = t)))
                )
            }
            for (h in listOf(-0.1, 100.1, Double.NaN)) {
                assertEquals(
                    listOf(InputError.HUMIDITY_OUT_OF_RANGE),
                    ko(calculator.calculate(HydrationInput(60.0, TEMPO, relativeHumidityPercent = h)))
                )
            }
            for (m in listOf(29.9, 200.1, Double.NaN)) {
                assertEquals(
                    listOf(InputError.BODY_MASS_OUT_OF_RANGE),
                    ko(calculator.calculate(HydrationInput(60.0, TEMPO, bodyMassKg = m)))
                )
            }
            for (rpe in listOf(0, 11)) {
                assertEquals(
                    listOf(InputError.RPE_OUT_OF_RANGE),
                    ko(calculator.calculate(HydrationInput(60.0, HydrationIntensity.Rpe(rpe))))
                )
            }
            for (f in listOf(0.0, 1.51, Double.NaN)) {
                assertEquals(
                    listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE),
                    ko(calculator.calculate(HydrationInput(60.0, HydrationIntensity.IntensityFactor(f))))
                )
            }
            assertEquals(
                listOf(
                    InputError.DURATION_NOT_POSITIVE,
                    InputError.RPE_OUT_OF_RANGE,
                    InputError.TEMPERATURE_OUT_OF_RANGE,
                    InputError.HUMIDITY_OUT_OF_RANGE,
                    InputError.BODY_MASS_OUT_OF_RANGE
                ),
                ko(calculator.calculate(HydrationInput(0.0, HydrationIntensity.Rpe(0), 99.0, 101.0, bodyMassKg = 1.0)))
            )
            // Bornes incluses.
            ok(calculator.calculate(HydrationInput(2_880.0, TEMPO, -20.0, 0.0, bodyMassKg = 30.0)))
            ok(calculator.calculate(HydrationInput(1.0, TEMPO, 50.0, 100.0, bodyMassKg = 200.0)))
        }

        @Test
        fun `invalid parameters are rejected`() {
            val inf = Double.POSITIVE_INFINITY
            val builders = listOf<() -> HydrationParameters>(
                { HydrationParameters(baseSweatRateMlPerHourByProfile = mapOf(SweatProfile.LIGHT to 500.0)) },
                {
                    HydrationParameters(
                        baseSweatRateMlPerHourByProfile = HydrationParameters.DEFAULT_BASE_SWEAT_RATE +
                            (SweatProfile.HEAVY to 400.0)
                    )
                },
                {
                    HydrationParameters(
                        sodiumMgPerLiterBySaltiness = HydrationParameters.DEFAULT_SWEAT_SODIUM +
                            (SweatSaltiness.HIGH to inf)
                    )
                },
                { HydrationParameters(temperatureSweatFactor = PiecewiseLinearTable.of(0.0 to 1.0, 10.0 to 0.5)) },
                { HydrationParameters(humiditySweatFactor = PiecewiseLinearTable.of(0.0 to 0.0)) },
                { HydrationParameters(maxWaterMlPerHour = inf) },
                { HydrationParameters(maxWaterMlPerHour = 200.0) },
                { HydrationParameters(maxSodiumMgPerHour = 100.0) },
                { HydrationParameters(maxReplacementFractionOfSweat = 1.1) },
                { HydrationParameters(allowedBodyMassLossFraction = 1.0) },
                { HydrationParameters(minBodyMassFactor = 1.1) },
                { HydrationParameters(minBodyMassFactor = 0.75) },
                { HydrationParameters(maxSweatRateMlPerHour = inf) },
                { HydrationParameters(minDurationMinutes = 0.0) },
                { HydrationParameters(minDurationMinutes = 3_000.0) },
                { HydrationParameters(heatStressHumidityPercent = 120.0) },
                { HydrationParameters(heatStressHumidTemperatureCelsius = inf) },
                { HydrationParameters(referenceBodyMassKg = 250.0) },
                { HydrationParameters(maxTemperatureCelsius = -30.0) },
                { HydrationParameters(defaultTemperatureCelsius = 60.0) },
                { HydrationParameters(defaultRelativeHumidityPercent = 120.0) },
                { HydrationParameters(heatStressTemperatureCelsius = Double.NaN) },
                {
                    HydrationParameters(
                        rpeByLevel = app.fuel.engine.PerceivedEffortParameters.DEFAULT_RPE_BY_LEVEL +
                            (IntensityLevel.RACE to 12.0)
                    )
                }
            )
            builders.forEachIndexed { i, b -> assertThrows<IllegalArgumentException>("case $i") { b() } }
        }

        @Test
        fun `same input gives the same result`() {
            val input = HydrationInput(200.0, HydrationIntensity.Rpe(6), 27.0, 65.0, SweatProfile.HEAVY, null, 64.0)
            assertEquals(HydrationCalculator().calculate(input), HydrationCalculator().calculate(input))
            assertEquals(SweatSaltiness.AVERAGE, ok(HydrationCalculator().calculate(input)).conditions.sweatSaltiness)
        }
    }

    /** Contrôle d'un plan de boisson (API pour le ticket 006). Cible : H-R02 (S = 1 040 mL/h, 4 h). */
    @Nested
    inner class PlanCheck {
        private val target = calc(
            HydrationInput(240.0, TEMPO, 30.0, 50.0, SweatProfile.MEDIUM, SweatSaltiness.AVERAGE, 70.0)
        )

        private fun check(water: Double, sodium: Double) =
            (HydrationPlanChecker.check(target, water, sodium) as EngineResult.Success).value

        @Test
        fun `plan matching the target is fine`() {
            assertTrue(check(690.0, 586.5).isEmpty())
        }

        @Test
        fun `too much water or sodium is flagged`() {
            // Revue I3 : au-dessus du plafond conseillé (832 = 0,8 × 1 040) mais sous la perte ⇒ alerte simple.
            assertEquals(listOf(WarningCode.PLANNED_WATER_ABOVE_RECOMMENDED_CEILING), check(900.0, 900.0))
            assertTrue(check(832.0, 900.0).isEmpty())
            assertEquals(
                listOf(WarningCode.PLANNED_WATER_ABOVE_RECOMMENDED_CEILING, WarningCode.PLANNED_WATER_ABOVE_SWEAT_LOSS),
                check(1_100.0, 900.0)
            )
            assertEquals(
                listOf(
                    WarningCode.PLANNED_WATER_ABOVE_RECOMMENDED_CEILING,
                    WarningCode.PLANNED_WATER_ABOVE_SWEAT_LOSS,
                    WarningCode.PLANNED_WATER_ABOVE_MAX
                ),
                check(1_300.0, 900.0)
            )
            assertEquals(listOf(WarningCode.PLANNED_SODIUM_ABOVE_MAX), check(690.0, 1_600.0))
        }

        @Test
        fun `high water with little sodium on a long session is flagged`() {
            assertEquals(listOf(WarningCode.HIGH_WATER_LOW_SODIUM), check(700.0, 0.0))
            assertEquals(listOf(WarningCode.HIGH_WATER_LOW_SODIUM), check(600.0, 179.0))
            assertTrue(check(600.0, 180.0).isEmpty())
            assertTrue(check(599.0, 0.0).isEmpty())
            val short = calc(HydrationInput(60.0, TEMPO, 30.0, 50.0))
            assertTrue((HydrationPlanChecker.check(short, 700.0, 0.0) as EngineResult.Success).value.isEmpty())
        }

        @Test
        fun `invalid plan values are typed errors`() {
            assertEquals(
                listOf(InputError.PLANNED_WATER_INVALID, InputError.PLANNED_SODIUM_INVALID),
                ko(HydrationPlanChecker.check(target, -1.0, Double.NaN))
            )
            val inf = Double.POSITIVE_INFINITY
            assertEquals(listOf(InputError.PLANNED_WATER_INVALID), ko(HydrationPlanChecker.check(target, inf, 0.0)))
            assertEquals(listOf(InputError.PLANNED_SODIUM_INVALID), ko(HydrationPlanChecker.check(target, 0.0, inf)))
        }
    }
}
