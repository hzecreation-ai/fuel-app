package app.fuel.engine.hydration

import app.fuel.engine.AssumptionCode
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.HydrationParameters
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.StepId
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.WarningCode
import app.fuel.engine.cycling.CyclingCarbCalculator
import app.fuel.engine.cycling.CyclingInput
import app.fuel.engine.cycling.CyclingIntensity
import kotlin.math.abs
import kotlin.math.nextDown
import kotlin.math.nextUp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private fun qaOk(result: EngineResult<HydrationResult>): HydrationResult {
    assertTrue(result is EngineResult.Success, "expected success, got $result")
    return (result as EngineResult.Success).value
}

private fun qaKo(result: EngineResult<*>): List<InputError> {
    assertTrue(result is EngineResult.Invalid, "expected invalid, got $result")
    return (result as EngineResult.Invalid).errors
}

private val QA_TEMPO = HydrationIntensity.Level(IntensityLevel.TEMPO)
private const val NAN = Double.NaN
private const val INF = Double.POSITIVE_INFINITY
private const val NEG_INF = Double.NEGATIVE_INFINITY

/**
 * Tests QA du moteur eau et sodium (ticket 005, HYD-1, R5). Identifiants `H-…` repris dans `docs/tests.md` § 5.
 */
class HydrationCalculatorQaTest {
    private val calculator = HydrationCalculator()

    private fun calc(input: HydrationInput) = qaOk(calculator.calculate(input))

    private fun errorsOf(input: HydrationInput) = qaKo(calculator.calculate(input))

    /** H-P01 à H-P08 : propriétés de sécurité sur une grille d'entrées (≈ 340 000 cas). */
    @Nested
    inner class SafetyProperties {
        private val temperatures = (-20..50 step 5).map { it.toDouble() }
        private val humidities = listOf(0.0, 25.0, 50.0, 75.0, 100.0)
        private val masses = listOf(null, 30.0, 52.5, 70.0, 94.5, 120.0, 200.0)
        private val intensities: List<HydrationIntensity> =
            listOf(HydrationIntensity.Rpe(1), HydrationIntensity.Rpe(10)) +
                IntensityLevel.entries.map { HydrationIntensity.Level(it) } +
                listOf(HydrationIntensity.IntensityFactor(0.01), HydrationIntensity.IntensityFactor(1.5))
        private val durations = listOf(10.0, 30.0, 60.0, 120.0, 240.0, 480.0, 1_440.0, 2_880.0)

        private fun grid(): Sequence<HydrationInput> = sequence {
            val weather = temperatures.flatMap { t -> humidities.map { rh -> t to rh } }
            val profiles = SweatProfile.entries.flatMap { p -> SweatSaltiness.entries.map { s -> p to s } }
            val efforts = intensities.flatMap { i -> durations.map { d -> i to d } }
            for ((t, rh) in weather) {
                for (m in masses) {
                    for ((p, s) in profiles) {
                        for ((i, d) in efforts) yield(HydrationInput(d, i, t, rh, p, s, m))
                    }
                }
            }
        }

        @Test
        fun `safety properties hold on the whole grid`() {
            var count = 0
            for (input in grid()) {
                count++
                val r = calc(input)
                val v = r.values
                val msg = { "$input -> $v" }
                val hours = input.durationMinutes / 60.0
                val concentration = r.parameters.sodiumMgPerLiterBySaltiness.getValue(input.sweatSaltiness!!)

                // H-P01 : jamais plus que 80 % de la perte estimée (hyponatrémie, R5) ni que le plafond.
                assertTrue(v.waterMlPerHour <= 0.8 * v.sweatRateMlPerHour + 1e-9, msg)
                assertTrue(v.waterMlPerHour <= 1_200.0, msg)
                assertTrue(v.waterMlPerHour > 0.0, msg)
                // H-P02 : le plancher 300 ne cède que devant la perte, et c'est alors signalé.
                assertTrue(v.waterMlPerHour >= minOf(300.0, 0.8 * v.sweatRateMlPerHour) - 1e-9, msg)
                if (v.waterMlPerHour < 300.0 - 1e-9) {
                    assertTrue(WarningCode.WATER_LIMITED_BY_SWEAT_LOSS in r.warnings, msg)
                }
                // H-P03 : sodium dans ses bornes, = eau × concentration bornée. Plancher effectif (revue M4) :
                // min(200, eau × concentration sudorale maximale) ⇒ jamais plus concentré que la sueur la plus salée.
                val maxConcentration = r.parameters.sodiumMgPerLiterBySaltiness.values.max()
                val sodiumFloor = minOf(200.0, v.waterMlPerHour * maxConcentration / 1_000.0)
                assertTrue(v.sodiumMgPerHour >= sodiumFloor - 1e-9 && v.sodiumMgPerHour <= 1_500.0, msg)
                assertTrue(v.sodiumMgPerHour <= v.waterMlPerHour * maxConcentration / 1_000.0 + 1e-9, msg)
                assertEquals(
                    (v.waterMlPerHour * concentration / 1_000.0).coerceIn(sodiumFloor, 1_500.0),
                    v.sodiumMgPerHour,
                    1e-9,
                    msg
                )
                // H-P04 : totaux = horaire × durée.
                assertEquals(v.waterMlPerHour * hours, v.waterTotalMl, 1e-9 * maxOf(1.0, v.waterTotalMl), msg)
                assertEquals(v.sodiumMgPerHour * hours, v.sodiumTotalMg, 1e-9 * maxOf(1.0, v.sodiumTotalMg), msg)
                assertEquals(hours, r.conditions.durationHours, 1e-12, msg)
                // H-P05 : aucune valeur non finie, perte attendue ≥ 0 et cohérente.
                val outputs = listOf(
                    v.waterMlPerHour,
                    v.waterTotalMl,
                    v.sodiumMgPerHour,
                    v.sodiumTotalMg,
                    v.sweatRateMlPerHour,
                    v.expectedBodyMassLossPercent
                )
                assertTrue(outputs.all { it.isFinite() }, msg)
                assertTrue(r.steps.all { it.value.isFinite() }, msg)
                assertTrue(v.expectedBodyMassLossPercent >= 0.0, msg)
                val mass = input.bodyMassKg ?: 70.0
                val loss = (v.sweatRateMlPerHour - v.waterMlPerHour) * hours / (mass * 1_000.0) * 100.0
                assertEquals(loss, v.expectedBodyMassLossPercent, 1e-9, msg)
                assertEquals(
                    v.expectedBodyMassLossPercent > 2.0 + 1e-9,
                    WarningCode.EXPECTED_LOSS_ABOVE_TARGET in r.warnings,
                    msg
                )
                // H-P06 : avertissement chaleur ⇔ T ≥ 30 °C ou (T ≥ 27 °C et humidité ≥ 70 %, revue M6) ;
                // hors table ⇔ T ∉ [0, 40].
                val t = input.temperatureCelsius!!
                val heat = t >= 30.0 || (t >= 27.0 && input.relativeHumidityPercent!! >= 70.0)
                assertEquals(heat, WarningCode.HEAT_STRESS in r.warnings, msg)
                assertEquals(
                    input.temperatureCelsius !in 0.0..40.0,
                    WarningCode.TEMPERATURE_OUTSIDE_TABLE in r.warnings,
                    msg
                )
                // H-P07 : HYD-1 CA3 — conditions saisies renvoyées, hypothèse poids correcte, pas de défaut signalé.
                assertEquals(input.temperatureCelsius, r.conditions.temperatureCelsius)
                assertEquals(input.relativeHumidityPercent, r.conditions.relativeHumidityPercent)
                assertEquals(input.sweatProfile, r.conditions.sweatProfile)
                assertEquals(input.sweatSaltiness, r.conditions.sweatSaltiness)
                assertEquals(input.bodyMassKg != null, r.conditions.bodyMassEntered)
                val massAssumption = if (input.bodyMassKg == null) {
                    AssumptionCode.REFERENCE_BODY_MASS
                } else {
                    AssumptionCode.BODY_MASS_USED
                }
                assertEquals(listOf(AssumptionCode.HYDRATION_ESTIMATE, massAssumption), r.assumptions, msg)
                // H-P08 : pas d'avertissement en double.
                assertEquals(r.warnings.distinct(), r.warnings, msg)
            }
            assertTrue(count > 300_000, "grid size $count")
        }

        /** H-P09 : sans aucune donnée facultative, mêmes propriétés et toutes les valeurs par défaut signalées. */
        @Test
        fun `defaults keep the safety properties`() {
            for ((i, d) in intensities.flatMap { i -> durations.map { i to it } }) {
                val r = calc(HydrationInput(d, i))
                val v = r.values
                assertTrue(v.waterMlPerHour <= 0.8 * v.sweatRateMlPerHour + 1e-9)
                assertTrue(v.sodiumMgPerHour in 200.0..1_500.0)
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
            }
        }

        /** H-P10 : avec une part maximale personnalisée à 1,0 (borne haute acceptée), l'eau reste ≤ perte estimée. */
        @Test
        fun `custom replacement fraction of 1 still never exceeds sweat loss`() {
            val full = HydrationCalculator(HydrationParameters(maxReplacementFractionOfSweat = 1.0))
            for (t in temperatures) {
                for (p in SweatProfile.entries) {
                    for (d in durations) {
                        val input = HydrationInput(d, HydrationIntensity.Rpe(1), t, 0.0, p, null, 30.0)
                        val v = qaOk(full.calculate(input)).values
                        assertTrue(v.waterMlPerHour <= v.sweatRateMlPerHour + 1e-9, "$t $p $d $v")
                    }
                }
            }
        }
    }

    /** H-I01 à H-I08 : NaN et infinis sur chaque entrée ⇒ erreur typée, jamais de résultat. */
    @Nested
    inner class NonFiniteInputs {
        @Test
        fun `non finite duration`() {
            assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), errorsOf(HydrationInput(NAN, QA_TEMPO)))
            assertEquals(listOf(InputError.DURATION_TOO_LONG), errorsOf(HydrationInput(INF, QA_TEMPO)))
            assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), errorsOf(HydrationInput(NEG_INF, QA_TEMPO)))
        }

        @Test
        fun `non finite temperature, humidity and body mass`() {
            for (x in listOf(NAN, INF, NEG_INF)) {
                assertEquals(
                    listOf(InputError.TEMPERATURE_OUT_OF_RANGE),
                    errorsOf(HydrationInput(60.0, QA_TEMPO, temperatureCelsius = x))
                )
                assertEquals(
                    listOf(InputError.HUMIDITY_OUT_OF_RANGE),
                    errorsOf(HydrationInput(60.0, QA_TEMPO, relativeHumidityPercent = x))
                )
                assertEquals(
                    listOf(InputError.BODY_MASS_OUT_OF_RANGE),
                    errorsOf(HydrationInput(60.0, QA_TEMPO, bodyMassKg = x))
                )
            }
        }

        @Test
        fun `non finite or non positive intensity factor and extreme RPE`() {
            for (f in listOf(NAN, INF, NEG_INF, 0.0, -0.0, -0.5)) {
                assertEquals(
                    listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE),
                    errorsOf(HydrationInput(60.0, HydrationIntensity.IntensityFactor(f)))
                )
            }
            for (rpe in listOf(Int.MIN_VALUE, -1, 0, 11, Int.MAX_VALUE)) {
                assertEquals(
                    listOf(InputError.RPE_OUT_OF_RANGE),
                    errorsOf(HydrationInput(60.0, HydrationIntensity.Rpe(rpe)))
                )
            }
        }

        @Test
        fun `every field NaN at once gives every error`() {
            assertEquals(
                listOf(
                    InputError.DURATION_NOT_POSITIVE,
                    InputError.INTENSITY_FACTOR_OUT_OF_RANGE,
                    InputError.TEMPERATURE_OUT_OF_RANGE,
                    InputError.HUMIDITY_OUT_OF_RANGE,
                    InputError.BODY_MASS_OUT_OF_RANGE
                ),
                errorsOf(HydrationInput(NAN, HydrationIntensity.IntensityFactor(NAN), NAN, NAN, null, null, NAN))
            )
        }

        /**
         * H-I06 : durée minuscule mais > 0 (0,001 min, 1e-300 min) ⇒ erreur typée `DURATION_TOO_SHORT` depuis la
         * correction de BUG-003 (durée minimale 1 min) ; 1 min pile ⇒ résultat fini.
         */
        @Test
        fun `tiny positive durations give finite results`() {
            for (d in listOf(1e-3, 1e-12, 1e-300)) {
                val input = HydrationInput(d, HydrationIntensity.Rpe(10), 50.0, 100.0, SweatProfile.HEAVY)
                assertEquals(listOf(InputError.DURATION_TOO_SHORT), errorsOf(input), "$d")
            }
            val r = calc(HydrationInput(1.0, HydrationIntensity.Rpe(10), 50.0, 100.0, SweatProfile.HEAVY))
            assertTrue(r.steps.all { it.value.isFinite() })
            assertTrue(r.values.waterMlPerHour <= 0.8 * r.values.sweatRateMlPerHour)
        }

        /**
         * H-I07 — BUG-003 : `Double.MIN_VALUE` minute (accepté car > 0) ⇒ durée en heures arrondie à 0 ⇒
         * eau nécessaire 0 / 0 = NaN, eau conseillée NaN, perte attendue NaN.
         */
        @Test
        fun `smallest positive duration gives finite results or a typed error`() {
            val result = calculator.calculate(HydrationInput(Double.MIN_VALUE, QA_TEMPO))
            if (result is EngineResult.Success) {
                assertTrue(result.value.steps.all { it.value.isFinite() }, "${result.value.values}")
            } else {
                assertEquals(listOf(InputError.DURATION_TOO_SHORT), qaKo(result))
            }
        }
    }

    /** H-L01 à H-L09 : bornes exactes. */
    @Nested
    inner class ExactBounds {
        @Test
        fun `duration bounds`() {
            calc(HydrationInput(2_880.0, QA_TEMPO))
            assertEquals(listOf(InputError.DURATION_TOO_LONG), errorsOf(HydrationInput(2_880.0.nextUp(), QA_TEMPO)))
            assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), errorsOf(HydrationInput(-0.0, QA_TEMPO)))
            calc(HydrationInput(10.0, QA_TEMPO))
        }

        @Test
        fun `temperature, humidity and body mass bounds`() {
            for (t in listOf(-20.0, 50.0)) calc(HydrationInput(60.0, QA_TEMPO, temperatureCelsius = t))
            for (t in listOf((-20.0).nextDown(), 50.0.nextUp())) {
                assertEquals(
                    listOf(InputError.TEMPERATURE_OUT_OF_RANGE),
                    errorsOf(HydrationInput(60.0, QA_TEMPO, temperatureCelsius = t))
                )
            }
            for (h in listOf(0.0, -0.0, 100.0)) calc(HydrationInput(60.0, QA_TEMPO, relativeHumidityPercent = h))
            for (h in listOf((0.0).nextDown(), 100.0.nextUp())) {
                assertEquals(
                    listOf(InputError.HUMIDITY_OUT_OF_RANGE),
                    errorsOf(HydrationInput(60.0, QA_TEMPO, relativeHumidityPercent = h))
                )
            }
            for (m in listOf(30.0, 200.0)) calc(HydrationInput(60.0, QA_TEMPO, bodyMassKg = m))
            for (m in listOf(30.0.nextDown(), 200.0.nextUp())) {
                assertEquals(
                    listOf(InputError.BODY_MASS_OUT_OF_RANGE),
                    errorsOf(HydrationInput(60.0, QA_TEMPO, bodyMassKg = m))
                )
            }
        }

        @Test
        fun `intensity bounds`() {
            calc(HydrationInput(60.0, HydrationIntensity.IntensityFactor(1.5)))
            assertEquals(
                listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE),
                errorsOf(HydrationInput(60.0, HydrationIntensity.IntensityFactor(1.5.nextUp())))
            )
            val tiny = calc(HydrationInput(60.0, HydrationIntensity.IntensityFactor(Double.MIN_VALUE)))
            assertEquals(listOf(WarningCode.INTENSITY_BELOW_TABLE), tiny.warnings)
            assertEquals(2.0, tiny.step(StepId.INTENSITY_INDEX))
            // Bornes de la table IF : 0,50 et 1,20 sans avertissement.
            assertTrue(calc(HydrationInput(60.0, HydrationIntensity.IntensityFactor(0.5))).warnings.isEmpty())
            assertTrue(calc(HydrationInput(60.0, HydrationIntensity.IntensityFactor(1.2))).warnings.isEmpty())
            assertEquals(0.5, calc(HydrationInput(60.0, HydrationIntensity.Rpe(1))).step(StepId.INTENSITY_SWEAT_FACTOR))
            val rpe10 = calc(HydrationInput(60.0, HydrationIntensity.Rpe(10)))
            assertEquals(1.45, rpe10.step(StepId.INTENSITY_SWEAT_FACTOR))
        }

        /** H-L04 : chaleur à 30 °C pile, pas juste en dessous ; table bornée à 0 et 40 °C pile. */
        @Test
        fun `heat and table thresholds`() {
            fun warningsAt(t: Double) = calc(HydrationInput(60.0, QA_TEMPO, temperatureCelsius = t)).warnings
            assertTrue(WarningCode.HEAT_STRESS in warningsAt(30.0))
            assertFalse(WarningCode.HEAT_STRESS in warningsAt(30.0.nextDown()))
            assertFalse(WarningCode.TEMPERATURE_OUTSIDE_TABLE in warningsAt(0.0))
            assertFalse(WarningCode.TEMPERATURE_OUTSIDE_TABLE in warningsAt(40.0))
            assertTrue(WarningCode.TEMPERATURE_OUTSIDE_TABLE in warningsAt(0.0.nextDown()))
            assertTrue(WarningCode.TEMPERATURE_OUTSIDE_TABLE in warningsAt(40.0.nextUp()))
        }

        /**
         * H-L05 (revu après la revue I2) : plus de borne basse qui relève le facteur — 30 kg ⇒ 30/70, 52,4 kg ⇒
         * 52,4/70, sans avertissement ; seule la borne haute (1,35, dès 94,5 kg) est signalée.
         */
        @Test
        fun `body mass factor bounds`() {
            val atMin = calc(HydrationInput(60.0, QA_TEMPO, bodyMassKg = 30.0))
            assertEquals(30.0 / 70.0, atMin.step(StepId.BODY_MASS_SWEAT_FACTOR))
            // 30 kg : S = 800 × 30/70 = 342,9 ⇒ 0,8 × S = 274 < 300 ⇒ seule la limite par la perte est signalée.
            assertEquals(listOf(WarningCode.WATER_LIMITED_BY_SWEAT_LOSS), atMin.warnings)
            val below = calc(HydrationInput(60.0, QA_TEMPO, bodyMassKg = 52.4))
            assertEquals(52.4 / 70.0, below.step(StepId.BODY_MASS_SWEAT_FACTOR))
            assertTrue(below.warnings.isEmpty())
            val atMax = calc(HydrationInput(60.0, QA_TEMPO, bodyMassKg = 94.5))
            assertEquals(1.35, atMax.step(StepId.BODY_MASS_SWEAT_FACTOR)!!, 1e-12)
            val above = calc(HydrationInput(60.0, QA_TEMPO, bodyMassKg = 95.0))
            assertEquals(1.35, above.step(StepId.BODY_MASS_SWEAT_FACTOR))
            assertEquals(listOf(WarningCode.BODY_MASS_FACTOR_BOUNDED), above.warnings)
        }

        /** H-L06 : 0,8 × perte = 300 pile (léger, 10 °C, Tempo ⇒ S = 375) ⇒ 300 mL/h, sans avertissement. */
        @Test
        fun `sweat limit equal to the floor`() {
            val r = calc(HydrationInput(60.0, QA_TEMPO, 10.0, 50.0, SweatProfile.LIGHT, SweatSaltiness.AVERAGE))
            assertEquals(375.0, r.values.sweatRateMlPerHour, 1e-9)
            assertEquals(300.0, r.values.waterMlPerHour, 1e-9)
            assertTrue(r.warnings.isEmpty(), "${r.warnings}")
        }

        /**
         * H-L07 (revu après les revues I2 et M4) : sueur la plus faible possible (léger, −20 °C, 0 %, RPE 1, 30 kg) ⇒
         * S = 500 × 0,60 × 0,90 × 0,50 × 30/70 = 57,857 ; eau 0,8 × S = 46,286 mL/h ; sodium relevé au plancher
         * effectif 46,286 × 1,3 = 60,17 mg/h (pas 200 : jamais plus concentré que la sueur la plus salée).
         */
        @Test
        fun `lowest sweat loss`() {
            val rpe1 = HydrationIntensity.Rpe(1)
            val lowest = HydrationInput(60.0, rpe1, -20.0, 0.0, SweatProfile.LIGHT, SweatSaltiness.LOW, 30.0)
            val r = calc(lowest)
            val sweat = 500.0 * 0.60 * 0.90 * 0.50 * 30.0 / 70.0
            assertEquals(sweat, r.values.sweatRateMlPerHour, 1e-9)
            assertEquals(0.8 * sweat, r.values.waterMlPerHour, 1e-9)
            assertEquals(0.8 * sweat * 1.3, r.values.sodiumMgPerHour, 1e-9)
            assertEquals(
                listOf(
                    WarningCode.TEMPERATURE_OUTSIDE_TABLE,
                    WarningCode.WATER_LIMITED_BY_SWEAT_LOSS,
                    WarningCode.SODIUM_RAISED_TO_MIN
                ),
                r.warnings
            )
        }

        /** H-L08 : sueur la plus forte possible (fort, 50 °C, 100 %, RPE 10, 200 kg, 48 h) ⇒ plafonds. */
        @Test
        fun `highest sweat loss over 48 h`() {
            val r = calc(
                HydrationInput(
                    2_880.0,
                    HydrationIntensity.Rpe(10),
                    50.0,
                    100.0,
                    SweatProfile.HEAVY,
                    SweatSaltiness.HIGH,
                    200.0
                )
            )
            // 1 200 × 1,60 × 1,15 × 1,45 × 1,35 = 4 322,16 mL/h ⇒ plafonné à 3 000 mL/h (revue M5).
            assertEquals(3_000.0, r.values.sweatRateMlPerHour, 1e-6)
            assertEquals(1_200.0, r.values.waterMlPerHour, 1e-9)
            assertEquals(57_600.0, r.values.waterTotalMl, 1e-6)
            assertEquals(1_500.0, r.values.sodiumMgPerHour, 1e-9)
            assertEquals(72_000.0, r.values.sodiumTotalMg, 1e-6)
            assertEquals((3_000.0 - 1_200.0) * 48.0 / 200_000.0 * 100.0, r.values.expectedBodyMassLossPercent, 1e-6)
            assertEquals(
                listOf(
                    WarningCode.HEAT_STRESS,
                    WarningCode.TEMPERATURE_OUTSIDE_TABLE,
                    WarningCode.BODY_MASS_FACTOR_BOUNDED,
                    WarningCode.SWEAT_LOSS_CAPPED,
                    WarningCode.WATER_CAPPED_AT_MAX,
                    WarningCode.EXPECTED_LOSS_ABOVE_TARGET,
                    WarningCode.SODIUM_CAPPED_AT_MAX
                ),
                r.warnings
            )
        }

        /** H-L09 : sodium = plafond pile (1 250 mg/L × 1 200 mL/h) ⇒ pas d'avertissement. */
        @Test
        fun `sodium exactly at the cap is not flagged`() {
            val params = HydrationParameters(
                sodiumMgPerLiterBySaltiness =
                    HydrationParameters.DEFAULT_SWEAT_SODIUM + (SweatSaltiness.HIGH to 1_250.0)
            )
            val r = qaOk(
                HydrationCalculator(params).calculate(
                    HydrationInput(240.0, QA_TEMPO, 35.0, 80.0, SweatProfile.HEAVY, SweatSaltiness.HIGH, 80.0)
                )
            )
            assertEquals(1_200.0, r.values.waterMlPerHour, 1e-9)
            assertEquals(1_500.0, r.values.sodiumMgPerHour, 1e-9)
            assertFalse(WarningCode.SODIUM_CAPPED_AT_MAX in r.warnings)
        }
    }

    /** H-C01 à H-C07 : contrôle de plan (API pour le ticket 006). Cible : H-R02 (S = 1 040 mL/h, 4 h). */
    @Nested
    inner class PlanChecker {
        private val target = calc(
            HydrationInput(240.0, QA_TEMPO, 30.0, 50.0, SweatProfile.MEDIUM, SweatSaltiness.AVERAGE, 70.0)
        )

        private fun check(t: HydrationResult, water: Double, sodium: Double) =
            (HydrationPlanChecker.check(t, water, sodium) as EngineResult.Success).value

        @Test
        fun `all four warnings at once`() {
            // Cinq depuis la revue I3 (plafond conseillé en plus).
            assertEquals(
                listOf(
                    WarningCode.PLANNED_WATER_ABOVE_RECOMMENDED_CEILING,
                    WarningCode.PLANNED_WATER_ABOVE_SWEAT_LOSS,
                    WarningCode.PLANNED_WATER_ABOVE_MAX,
                    WarningCode.HIGH_WATER_LOW_SODIUM,
                    WarningCode.PLANNED_SODIUM_ABOVE_MAX
                ),
                check(target, 6_000.0, 1_501.0)
            )
        }

        @Test
        fun `exact thresholds`() {
            val sweat = target.values.sweatRateMlPerHour
            // Revue I3 : plafond conseillé = 0,8 × 1 040 = 832 mL/h (pile : rien ; au-dessus : alerte simple).
            val ceiling = target.step(StepId.WATER_CEILING)!!
            assertEquals(832.0, ceiling, 1e-9)
            assertTrue(check(target, ceiling, 900.0).isEmpty())
            val aboveCeiling = listOf(WarningCode.PLANNED_WATER_ABOVE_RECOMMENDED_CEILING)
            assertEquals(aboveCeiling, check(target, ceiling.nextUp(), 900.0))
            assertEquals(aboveCeiling, check(target, sweat, 900.0))
            assertEquals(
                aboveCeiling + WarningCode.PLANNED_WATER_ABOVE_SWEAT_LOSS,
                check(target, sweat.nextUp(), 900.0)
            )
            val heavy = calc(HydrationInput(240.0, QA_TEMPO, 35.0, 80.0, SweatProfile.HEAVY, SweatSaltiness.HIGH))
            assertTrue(check(heavy, 1_200.0, 900.0).isEmpty())
            assertEquals(
                aboveCeiling + WarningCode.PLANNED_WATER_ABOVE_MAX,
                check(heavy, 1_200.0.nextUp(), 900.0)
            )
            assertTrue(check(target, 690.0, 1_500.0).isEmpty())
            assertEquals(listOf(WarningCode.PLANNED_SODIUM_ABOVE_MAX), check(target, 690.0, 1_500.0.nextUp()))
            // 600 mL/h et 300 mg/L pile : pas d'alerte ; juste sous 300 mg/L : alerte.
            assertTrue(check(target, 600.0, 180.0).isEmpty())
            assertEquals(listOf(WarningCode.HIGH_WATER_LOW_SODIUM), check(target, 600.0, 180.0.nextDown()))
            assertTrue(check(target, 600.0.nextDown(), 0.0).isEmpty())
        }

        @Test
        fun `low sodium warning starts at exactly 2 h`() {
            val twoHours = calc(HydrationInput(120.0, QA_TEMPO, 30.0, 50.0))
            assertEquals(listOf(WarningCode.HIGH_WATER_LOW_SODIUM), check(twoHours, 700.0, 0.0))
            val justUnder = calc(HydrationInput(120.0.nextDown(), QA_TEMPO, 30.0, 50.0))
            assertTrue(check(justUnder, 700.0, 0.0).isEmpty())
        }

        @Test
        fun `zero plan is accepted without warning`() {
            assertTrue(check(target, 0.0, 0.0).isEmpty())
            assertTrue(check(target, -0.0, -0.0).isEmpty())
        }

        @Test
        fun `non finite and negative plan values are typed errors`() {
            for (x in listOf(NAN, INF, NEG_INF, -1e-9)) {
                assertEquals(
                    listOf(InputError.PLANNED_WATER_INVALID),
                    qaKo(HydrationPlanChecker.check(target, x, 100.0))
                )
                assertEquals(
                    listOf(InputError.PLANNED_SODIUM_INVALID),
                    qaKo(HydrationPlanChecker.check(target, 500.0, x))
                )
            }
        }

        /** H-C06 : les seuils viennent des paramètres de la cible. */
        @Test
        fun `thresholds follow the target parameters`() {
            val params = HydrationParameters(planHighWaterMlPerHour = 400.0, planLowSodiumMinDurationHours = 1.0)
            val custom = qaOk(HydrationCalculator(params).calculate(HydrationInput(60.0, QA_TEMPO, 30.0, 50.0)))
            assertEquals(listOf(WarningCode.HIGH_WATER_LOW_SODIUM), check(custom, 450.0, 100.0))
            val default = calc(HydrationInput(60.0, QA_TEMPO, 30.0, 50.0))
            assertTrue(check(default, 450.0, 100.0).isEmpty())
        }

        /** H-C07 : la cible conseillée ne déclenche jamais le contrôle (cohérence 005/006). */
        @Test
        fun `recommended targets never trigger the plan checker`() {
            val inputs = (-20..50 step 10).flatMap { t ->
                SweatProfile.entries.flatMap { p ->
                    SweatSaltiness.entries.flatMap { s ->
                        listOf(10.0, 120.0, 480.0, 2_880.0).flatMap { d ->
                            listOf(1, 5, 10).map { rpe ->
                                HydrationInput(d, HydrationIntensity.Rpe(rpe), t.toDouble(), 100.0, p, s, 120.0)
                            }
                        }
                    }
                }
            }
            for (input in inputs) {
                val r = calc(input)
                val w = check(r, r.values.waterMlPerHour, r.values.sodiumMgPerHour)
                assertTrue(w.isEmpty(), "$input $w")
            }
        }
    }

    /** H-PA1 : paramètres non finis ou NaN rejetés à la construction (leçon de BUG-002). */
    @Nested
    inner class Parameters {
        @Test
        fun `every scalar parameter rejects NaN and infinity`() {
            val d = HydrationParameters()
            val setters = listOf<(Double) -> HydrationParameters>(
                { d.copy(maxIntensityFactor = it) },
                { d.copy(referenceBodyMassKg = it) },
                { d.copy(minBodyMassFactor = it) },
                { d.copy(maxBodyMassFactor = it) },
                { d.copy(minBodyMassKg = it) },
                { d.copy(maxBodyMassKg = it) },
                { d.copy(allowedBodyMassLossFraction = it) },
                { d.copy(maxReplacementFractionOfSweat = it) },
                { d.copy(minWaterMlPerHour = it) },
                { d.copy(maxWaterMlPerHour = it) },
                { d.copy(minSodiumMgPerHour = it) },
                { d.copy(maxSodiumMgPerHour = it) },
                { d.copy(defaultTemperatureCelsius = it) },
                { d.copy(defaultRelativeHumidityPercent = it) },
                { d.copy(minTemperatureCelsius = it) },
                { d.copy(maxTemperatureCelsius = it) },
                { d.copy(heatStressTemperatureCelsius = it) },
                { d.copy(maxDurationMinutes = it) },
                { d.copy(planHighWaterMlPerHour = it) },
                { d.copy(planLowSodiumMgPerLiter = it) },
                { d.copy(planLowSodiumMinDurationHours = it) }
            )
            for ((i, set) in setters.withIndex()) {
                for (x in listOf(NAN, INF, NEG_INF)) {
                    assertThrows<IllegalArgumentException>("setter $i, $x") { set(x) }
                }
            }
            for (x in listOf(NAN, INF, 0.0, -1.0)) {
                assertThrows<IllegalArgumentException>("profile $x") {
                    HydrationParameters(
                        baseSweatRateMlPerHourByProfile = HydrationParameters.DEFAULT_BASE_SWEAT_RATE +
                            (SweatProfile.LIGHT to x)
                    )
                }
                assertThrows<IllegalArgumentException>("salt $x") {
                    HydrationParameters(
                        sodiumMgPerLiterBySaltiness = HydrationParameters.DEFAULT_SWEAT_SODIUM +
                            (SweatSaltiness.LOW to x)
                    )
                }
            }
        }

        @Test
        fun `default parameters are the engine defaults`() {
            assertEquals(EngineParameters.DEFAULT.hydration, HydrationParameters())
        }
    }

    @Nested
    inner class NonRegression {
        /** H-NR1 = V-R01 : vélo avec puissance 85 min, IF 0,70, FTP 210 W ⇒ 35,06 g/h ; 49,67 g ; inchangé. */
        @Test
        fun `cycling CAL-1 CA2 is unchanged`() {
            val input = CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70))
            val r = CyclingCarbCalculator().calculate(input)
            val v = (r as EngineResult.Success).value
            assertEquals(35.06, v.values.targetGramsPerHour, 0.005)
            assertEquals(49.67, v.values.totalGrams, 0.005)
            assertTrue(v.warnings.isEmpty())
        }

        /** H-NR2 : les cas de référence du ticket restent identiques (H-R01, H-R02, H-R04). */
        @Test
        fun `ticket reference values are unchanged`() {
            val r1 = calc(HydrationInput(120.0, QA_TEMPO, 20.0, 50.0, SweatProfile.MEDIUM, SweatSaltiness.AVERAGE))
            assertEquals(300.0, r1.values.waterMlPerHour, 1e-9)
            assertEquals(255.0, r1.values.sodiumMgPerHour, 1e-9)
            val r2 =
                calc(HydrationInput(240.0, QA_TEMPO, 30.0, 50.0, SweatProfile.MEDIUM, SweatSaltiness.AVERAGE, 70.0))
            assertEquals(690.0, r2.values.waterMlPerHour, 1e-9)
            assertEquals(586.5, r2.values.sodiumMgPerHour, 1e-9)
            assertTrue(abs(r2.values.expectedBodyMassLossPercent - 2.0) < 1e-9)
            assertFalse(WarningCode.EXPECTED_LOSS_ABOVE_TARGET in r2.warnings)
        }
    }
}
