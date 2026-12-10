package app.fuel.engine.cycling

import app.fuel.engine.AssumptionCode
import app.fuel.engine.CyclingParameters
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.PiecewiseLinearTable
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private const val FTP = 210.0

private fun success(result: EngineResult<CarbResult>): CarbResult {
    assertTrue(result is EngineResult.Success, "expected success, got $result")
    return (result as EngineResult.Success).value
}

private fun errors(result: EngineResult<CarbResult>): List<InputError> {
    assertTrue(result is EngineResult.Invalid, "expected invalid, got $result")
    return (result as EngineResult.Invalid).errors
}

private fun CarbResult.stepValue(id: StepId): Double = requireNotNull(step(id)) { "missing step $id" }

class CyclingCarbCalculatorTest {
    private val calculator = CyclingCarbCalculator()

    private fun byIf(minutes: Double, intensityFactor: Double, ftp: Double = FTP, vi: Double? = null) =
        calculator.calculate(CyclingInput(minutes, ftp, CyclingIntensity.ByIntensityFactor(intensityFactor, vi)))

    @Nested
    inner class ReferenceCases {
        /** CAL-1 CA2 : 85 min, IF 0,70, FTP 210 W ⇒ 35 ± 2 g/h, 50 ± 3 g (ticket 003). */
        @Test
        fun `CA2 - 85 min at IF 0_70 with FTP 210 W`() {
            val r = success(byIf(85.0, 0.70))
            assertEquals(147.0, r.stepValue(StepId.NORMALIZED_POWER), 1e-9)
            assertEquals(0.70, r.stepValue(StepId.INTENSITY_FACTOR), 1e-9)
            assertEquals(1.0, r.stepValue(StepId.VARIABILITY_INDEX), 1e-9)
            assertEquals(147.0, r.stepValue(StepId.AVERAGE_POWER), 1e-9)
            assertEquals(529.2, r.stepValue(StepId.WORK_PER_HOUR), 1e-9)
            assertEquals(529.2, r.stepValue(StepId.ENERGY_PER_HOUR), 1e-9)
            assertEquals(0.60, r.stepValue(StepId.CARB_SHARE), 1e-9)
            assertEquals(79.38, r.stepValue(StepId.CARBS_OXIDIZED_PER_HOUR), 1e-9)
            assertEquals(0.44167, r.stepValue(StepId.REPLACEMENT_FACTOR), 1e-5)
            // Ticket 097 : plafond selon la durée à 1 h 25 = 60 + (1,4167 − 1,25) / 0,75 × 20 = 64,44 g/h (non atteint).
            assertEquals(64.444, r.stepValue(StepId.SOFT_CAP), 1e-3)
            assertEquals(35.0, r.values.targetGramsPerHour, 2.0)
            assertEquals(50.0, r.values.totalGrams, 3.0)
            // Valeurs exactes avec les tables par défaut (non-régression).
            assertEquals(35.06, r.values.targetGramsPerHour, 0.01)
            assertEquals(49.67, r.values.totalGrams, 0.01)
            assertFalse(r.values.capped)
            assertTrue(r.warnings.isEmpty())
            assertEquals(
                listOf(AssumptionCode.DEFAULT_VARIABILITY_INDEX, AssumptionCode.MECHANICAL_WORK_AS_KCAL),
                r.assumptions
            )
            assertEquals(ENGINE_VERSION, r.engineVersion)
        }

        /** Variante : même séance en Pmoy 140 W + VI 1,05 ⇒ NP 147 W, IF 0,70, 504 kJ/h ⇒ ≈ 33,4 g/h. */
        @Test
        fun `CA2 variant - average power 140 W and VI 1_05`() {
            val r = success(
                calculator.calculate(CyclingInput(85.0, FTP, CyclingIntensity.ByAveragePower(140.0, 1.05)))
            )
            assertEquals(147.0, r.stepValue(StepId.NORMALIZED_POWER), 1e-9)
            assertEquals(0.70, r.stepValue(StepId.INTENSITY_FACTOR), 1e-9)
            assertEquals(140.0, r.stepValue(StepId.AVERAGE_POWER), 1e-9)
            assertEquals(504.0, r.stepValue(StepId.WORK_PER_HOUR), 1e-9)
            assertEquals(33.4, r.values.targetGramsPerHour, 0.05)
            assertFalse(AssumptionCode.DEFAULT_VARIABILITY_INDEX in r.assumptions)
        }

        /** 2 h à IF 0,75, FTP 210 W : 157,5 W ⇒ 567 kJ/h × 0,65 / 4 = 92,14 g/h × 0,60 ⇒ 55,28 g/h ; 110,6 g. */
        @Test
        fun `2 h at IF 0_75 with FTP 210 W`() {
            val r = success(byIf(120.0, 0.75))
            assertEquals(157.5, r.stepValue(StepId.NORMALIZED_POWER), 1e-9)
            assertEquals(567.0, r.stepValue(StepId.WORK_PER_HOUR), 1e-9)
            assertEquals(0.65, r.stepValue(StepId.CARB_SHARE), 1e-9)
            assertEquals(92.1375, r.stepValue(StepId.CARBS_OXIDIZED_PER_HOUR), 1e-9)
            assertEquals(0.60, r.stepValue(StepId.REPLACEMENT_FACTOR), 1e-9)
            assertEquals(55.2825, r.values.targetGramsPerHour, 1e-9)
            assertEquals(110.565, r.values.totalGrams, 1e-9)
            assertFalse(r.values.capped)
        }

        /** 4 h à IF 0,65, FTP 210 W : 136,5 W ⇒ 491,4 kJ/h × 0,55 / 4 = 67,57 g/h × 0,85 ⇒ 57,43 g/h ; 229,7 g. */
        @Test
        fun `4 h at IF 0_65 with FTP 210 W`() {
            val r = success(byIf(240.0, 0.65))
            assertEquals(136.5, r.stepValue(StepId.NORMALIZED_POWER), 1e-9)
            assertEquals(491.4, r.stepValue(StepId.WORK_PER_HOUR), 1e-9)
            assertEquals(0.55, r.stepValue(StepId.CARB_SHARE), 1e-9)
            assertEquals(0.85, r.stepValue(StepId.REPLACEMENT_FACTOR), 1e-9)
            assertEquals(57.432375, r.values.targetGramsPerHour, 1e-9)
            assertEquals(229.7295, r.values.totalGrams, 1e-9)
        }

        /** Plafond : 5 h à IF 0,85, FTP 300 W : 918 kJ/h × 0,75 / 4 × 0,90 = 154,9 g/h brut ⇒ 90 g/h ; 450 g (097). */
        @Test
        fun `soft cap - 5 h at IF 0_85 with FTP 300 W`() {
            val r = success(byIf(300.0, 0.85, ftp = 300.0))
            assertEquals(154.9125, r.values.rawTargetGramsPerHour, 1e-9)
            assertEquals(154.9125, r.stepValue(StepId.RAW_TARGET_PER_HOUR), 1e-9)
            assertEquals(90.0, r.stepValue(StepId.SOFT_CAP), 1e-9)
            assertEquals(90.0, r.values.targetGramsPerHour, 1e-9)
            assertEquals(90.0, r.stepValue(StepId.TARGET_PER_HOUR), 1e-9)
            assertEquals(450.0, r.values.totalGrams, 1e-9)
            assertTrue(r.values.capped)
            assertEquals(listOf(WarningCode.CAPPED_AT_SOFT_CAP), r.warnings)
        }

        /** Travail prévu (Intervals.icu) : 749 700 J sur 85 min = 529,2 kJ/h ⇒ même résultat que CA2. */
        @Test
        fun `planned work in joules replaces the average power step`() {
            val input = CyclingInput(85.0, FTP, CyclingIntensity.ByIntensityFactor(0.70), plannedWorkJoules = 749_700.0)
            val r = success(calculator.calculate(input))
            assertNull(r.step(StepId.AVERAGE_POWER))
            assertNull(r.step(StepId.WORK_PER_HOUR))
            assertEquals(529.2, r.stepValue(StepId.WORK_PER_HOUR_FROM_PLANNED_WORK), 1e-9)
            assertEquals(35.06, r.values.targetGramsPerHour, 0.01)
            assertTrue(AssumptionCode.PLANNED_WORK_USED in r.assumptions)
        }
    }

    @Nested
    inner class Steps {
        /** CAL-1 CA4 : kJ/h, NP, IF, % glucides, facteur, plafond présents, dans l'ordre d'affichage. */
        @Test
        fun `steps contain all CA4 items in display order`() {
            val ids = success(byIf(85.0, 0.70)).steps.map { it.id }
            val expected = listOf(
                StepId.DURATION, StepId.NORMALIZED_POWER, StepId.INTENSITY_FACTOR, StepId.VARIABILITY_INDEX,
                StepId.AVERAGE_POWER, StepId.WORK_PER_HOUR, StepId.ENERGY_PER_HOUR, StepId.CARB_SHARE,
                StepId.CARBS_OXIDIZED_PER_HOUR, StepId.REPLACEMENT_FACTOR, StepId.RAW_TARGET_PER_HOUR,
                StepId.SOFT_CAP, StepId.TARGET_PER_HOUR, StepId.TOTAL
            )
            assertEquals(expected, ids)
        }
    }

    @Nested
    inner class Bounds {
        @Test
        fun `intensity below the share table is clamped with a warning`() {
            val r = success(byIf(60.0, 0.40))
            assertEquals(0.40, r.stepValue(StepId.CARB_SHARE), 1e-9)
            assertTrue(WarningCode.INTENSITY_BELOW_TABLE in r.warnings)
        }

        @Test
        fun `intensity above the share table is clamped with a warning`() {
            val r = success(byIf(60.0, 1.20))
            assertEquals(0.88, r.stepValue(StepId.CARB_SHARE), 1e-9)
            assertTrue(WarningCode.INTENSITY_ABOVE_TABLE in r.warnings)
        }

        @Test
        fun `duration beyond the factor table is clamped with a warning`() {
            val r = success(byIf(8 * 60.0, 0.60))
            assertEquals(0.95, r.stepValue(StepId.REPLACEMENT_FACTOR), 1e-9)
            assertTrue(WarningCode.DURATION_ABOVE_TABLE in r.warnings)
        }

        @Test
        fun `custom soft cap is honoured`() {
            val custom = CyclingCarbCalculator(CyclingParameters(softCapGramsPerHour = 30.0))
            val r = success(custom.calculate(CyclingInput(85.0, FTP, CyclingIntensity.ByIntensityFactor(0.70))))
            assertEquals(30.0, r.values.targetGramsPerHour, 1e-9)
            assertTrue(r.values.capped)
            assertEquals(30.0, r.parameters.softCapGramsPerHour, 1e-9)
        }

        /** CAL-1 CA3 en propriété : la cible n'excède jamais le plafond, sur une grille large d'entrées valides. */
        @Test
        fun `target never exceeds the soft cap`() {
            for (ftp in listOf(50.0, 150.0, 210.0, 350.0, 600.0)) {
                for (intensityFactor in listOf(0.3, 0.6, 0.9, 1.2, 1.5)) {
                    for (minutes in listOf(1.0, 45.0, 120.0, 360.0, 1440.0)) {
                        val r = success(byIf(minutes, intensityFactor, ftp = ftp))
                        val cap = r.parameters.softCapAt(minutes / 60.0, trainedGut = false)
                        assertTrue(cap <= 90.0)
                        assertTrue(r.values.targetGramsPerHour <= cap)
                        assertEquals(r.values.rawTargetGramsPerHour > cap, r.values.capped)
                        assertEquals(r.values.capped, WarningCode.CAPPED_AT_SOFT_CAP in r.warnings)
                    }
                }
            }
        }
    }

    @Nested
    inner class Monotonicity {
        @Test
        fun `target g per h is non-decreasing with IF`() {
            for (minutes in listOf(30.0, 85.0, 180.0, 360.0)) {
                var previous = -1.0
                for (hundredths in 30..150) {
                    val intensityFactor = hundredths / 100.0
                    val target = success(byIf(minutes, intensityFactor)).values.targetGramsPerHour
                    assertTrue(target >= previous - 1e-9, "IF $intensityFactor, $minutes min")
                    previous = target
                }
            }
        }

        @Test
        fun `target g per h and total are non-decreasing with duration`() {
            for (intensityFactor in listOf(0.55, 0.70, 0.85, 1.0)) {
                var previousTarget = -1.0
                var previousTotal = -1.0
                var minutes = 5.0
                while (minutes <= 600.0) {
                    val values = success(byIf(minutes, intensityFactor, ftp = 400.0)).values
                    assertTrue(values.targetGramsPerHour >= previousTarget - 1e-9, "IF $intensityFactor, $minutes min")
                    assertTrue(values.totalGrams >= previousTotal - 1e-9, "IF $intensityFactor, $minutes min")
                    previousTarget = values.targetGramsPerHour
                    previousTotal = values.totalGrams
                    minutes += 5.0
                }
            }
        }
    }

    @Nested
    inner class Validation {
        @Test
        fun `non positive duration is rejected`() {
            assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), errors(byIf(0.0, 0.7)))
            assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), errors(byIf(-10.0, 0.7)))
            assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), errors(byIf(Double.NaN, 0.7)))
        }

        @Test
        fun `duration above 24 h is rejected`() {
            assertEquals(listOf(InputError.DURATION_TOO_LONG), errors(byIf(1441.0, 0.7)))
        }

        @Test
        fun `FTP outside 50 to 600 W is rejected`() {
            assertEquals(listOf(InputError.FTP_OUT_OF_RANGE), errors(byIf(60.0, 0.7, ftp = 49.9)))
            assertEquals(listOf(InputError.FTP_OUT_OF_RANGE), errors(byIf(60.0, 0.7, ftp = 600.1)))
            assertTrue(byIf(60.0, 0.7, ftp = 50.0) is EngineResult.Success)
            assertTrue(byIf(60.0, 0.7, ftp = 600.0) is EngineResult.Success)
        }

        @Test
        fun `VI below 1 is rejected`() {
            assertEquals(listOf(InputError.VARIABILITY_INDEX_BELOW_ONE), errors(byIf(60.0, 0.7, vi = 0.99)))
            val byPower = calculator.calculate(CyclingInput(60.0, FTP, CyclingIntensity.ByAveragePower(150.0, 0.9)))
            assertEquals(listOf(InputError.VARIABILITY_INDEX_BELOW_ONE), errors(byPower))
        }

        @Test
        fun `IF out of range is rejected`() {
            assertEquals(listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE), errors(byIf(60.0, 0.0)))
            assertEquals(listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE), errors(byIf(60.0, 1.51)))
            val tooHard = calculator.calculate(CyclingInput(60.0, FTP, CyclingIntensity.ByAveragePower(300.0, 1.1)))
            assertEquals(listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE), errors(tooHard))
        }

        @Test
        fun `non positive average power is rejected`() {
            val r = calculator.calculate(CyclingInput(60.0, FTP, CyclingIntensity.ByAveragePower(0.0)))
            assertEquals(listOf(InputError.AVERAGE_POWER_NOT_POSITIVE), errors(r))
        }

        @Test
        fun `non positive planned work is rejected`() {
            val r = calculator.calculate(
                CyclingInput(60.0, FTP, CyclingIntensity.ByIntensityFactor(0.7), plannedWorkJoules = 0.0)
            )
            assertEquals(listOf(InputError.PLANNED_WORK_NOT_POSITIVE), errors(r))
        }

        @Test
        fun `all errors are reported together`() {
            val r = calculator.calculate(
                CyclingInput(0.0, 10.0, CyclingIntensity.ByIntensityFactor(2.0, 0.5), plannedWorkJoules = -1.0)
            )
            assertEquals(
                listOf(
                    InputError.DURATION_NOT_POSITIVE,
                    InputError.FTP_OUT_OF_RANGE,
                    InputError.INTENSITY_FACTOR_OUT_OF_RANGE,
                    InputError.VARIABILITY_INDEX_BELOW_ONE,
                    InputError.PLANNED_WORK_NOT_POSITIVE
                ),
                errors(r)
            )
        }

        @Test
        fun `invalid result requires at least one error`() {
            assertThrows<IllegalArgumentException> { EngineResult.Invalid(emptyList()) }
        }

        @Test
        fun `invalid parameters are rejected at construction`() {
            assertThrows<IllegalArgumentException> { CyclingParameters(softCapGramsPerHour = 0.0) }
            assertThrows<IllegalArgumentException> { CyclingParameters(kcalPerMechanicalKj = 0.0) }
            assertThrows<IllegalArgumentException> { CyclingParameters(kcalPerGramCarb = 0.0) }
            assertThrows<IllegalArgumentException> { CyclingParameters(defaultVariabilityIndex = 0.9) }
            assertThrows<IllegalArgumentException> { CyclingParameters(minFtpWatts = 600.0, maxFtpWatts = 50.0) }
            assertThrows<IllegalArgumentException> { CyclingParameters(minFtpWatts = 0.0) }
            assertThrows<IllegalArgumentException> { CyclingParameters(maxIntensityFactor = 0.0) }
            assertThrows<IllegalArgumentException> { CyclingParameters(maxDurationMinutes = 0.0) }
        }

        @Test
        fun `custom tables are used`() {
            val flat = CyclingParameters(
                carbShareByIntensityFactor = PiecewiseLinearTable.of(0.0 to 1.0),
                replacementFactorByDurationHours = PiecewiseLinearTable.of(0.0 to 1.0)
            )
            val r =
                success(
                    CyclingCarbCalculator(
                        flat
                    ).calculate(CyclingInput(60.0, 200.0, CyclingIntensity.ByIntensityFactor(0.5)))
                )
            // 100 W ⇒ 360 kJ/h ⇒ 360 kcal/h × 1,0 / 4 = 90 g/h.
            assertEquals(90.0, r.values.targetGramsPerHour, 1e-9)
        }
    }

    @Nested
    inner class ReviewFixes {
        /** Revue 003 point 8 : IF 0,70 avec VI 1,05 saisi ⇒ Pmoy 140 W, 504 kJ/h, sans hypothèse de VI par défaut. */
        @Test
        fun `IF mode with an explicit VI`() {
            val r = success(byIf(85.0, 0.70, vi = 1.05))
            assertEquals(147.0, r.stepValue(StepId.NORMALIZED_POWER), 1e-9)
            assertEquals(1.05, r.stepValue(StepId.VARIABILITY_INDEX), 1e-12)
            assertEquals(140.0, r.stepValue(StepId.AVERAGE_POWER), 1e-9)
            assertEquals(504.0, r.stepValue(StepId.WORK_PER_HOUR), 1e-9)
            assertEquals(33.39, r.values.targetGramsPerHour, 0.01)
            assertFalse(AssumptionCode.DEFAULT_VARIABILITY_INDEX in r.assumptions)
        }

        /** Revue 003 point 5 : en saisie IF + travail prévu, le VI n'intervient pas ⇒ ni étape ni hypothèse. */
        @Test
        fun `VI step and default VI assumption only when VI is used`() {
            val withWork = success(
                calculator.calculate(
                    CyclingInput(85.0, FTP, CyclingIntensity.ByIntensityFactor(0.70), plannedWorkJoules = 749_700.0)
                )
            )
            assertNull(withWork.step(StepId.VARIABILITY_INDEX))
            assertFalse(AssumptionCode.DEFAULT_VARIABILITY_INDEX in withWork.assumptions)
            assertTrue(withWork.warnings.isEmpty())

            // Saisie Pmoy + travail prévu : le VI sert à calculer NP ⇒ étape et hypothèse présentes.
            val byPowerWithWork = success(
                calculator.calculate(
                    CyclingInput(85.0, FTP, CyclingIntensity.ByAveragePower(147.0), plannedWorkJoules = 749_700.0)
                )
            )
            assertEquals(1.0, byPowerWithWork.stepValue(StepId.VARIABILITY_INDEX), 1e-12)
            assertTrue(AssumptionCode.DEFAULT_VARIABILITY_INDEX in byPowerWithWork.assumptions)
        }

        /** Revue 003 point 2 : VI au-delà de 2,0 ou non fini ⇒ erreur ; 2,0 pile accepté. */
        @Test
        fun `VI above the plausibility bound is rejected`() {
            assertTrue(byIf(60.0, 0.7, vi = 2.0) is EngineResult.Success)
            for (vi in listOf(2.01, Double.POSITIVE_INFINITY, Double.NaN)) {
                assertEquals(
                    listOf(InputError.VARIABILITY_INDEX_OUT_OF_RANGE),
                    errors(byIf(60.0, 0.7, vi = vi)),
                    "VI $vi"
                )
            }
            val byPower = calculator.calculate(CyclingInput(60.0, FTP, CyclingIntensity.ByAveragePower(150.0, 2.5)))
            assertEquals(
                listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE, InputError.VARIABILITY_INDEX_OUT_OF_RANGE),
                errors(byPower)
            )
        }

        /** BUG-001 : travail prévu cohérent à ± 5 % accepté sans avertissement ; au-delà, avertissement. */
        @Test
        fun `planned work consistency tolerance`() {
            // NP 147 W sur 85 min (5 100 s) : 147 × 1,05 = 154,35 W ⇒ seuil haut 787 185 J.
            fun warningsFor(joules: Double) = success(
                calculator.calculate(
                    CyclingInput(85.0, FTP, CyclingIntensity.ByIntensityFactor(0.70), plannedWorkJoules = joules)
                )
            ).warnings
            val inconsistent = WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY
            assertFalse(inconsistent in warningsFor(147.0 * 5_100.0))
            assertFalse(inconsistent in warningsFor(154.0 * 5_100.0))
            assertTrue(inconsistent in warningsFor(155.0 * 5_100.0))
            // Seuil bas : NP / VI max × 0,95 = 69,825 W.
            assertFalse(inconsistent in warningsFor(70.0 * 5_100.0))
            assertTrue(inconsistent in warningsFor(69.0 * 5_100.0))
            // Seuil d'erreur : 1,5 × 210 = 315 W (accepté pile, refusé au-delà).
            assertTrue(inconsistent in warningsFor(315.0 * 5_100.0))
            val tooMuch = CyclingInput(
                85.0,
                FTP,
                CyclingIntensity.ByIntensityFactor(0.70),
                plannedWorkJoules =
                    316.0 * 5_100.0
            )
            assertEquals(listOf(InputError.PLANNED_WORK_OUT_OF_RANGE), errors(calculator.calculate(tooMuch)))
        }

        /** Revue 003 point 8 : NaN / infini pour FTP, Pmoy et travail prévu. */
        @Test
        fun `non finite FTP, average power and planned work are rejected`() {
            for (ftp in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
                assertEquals(listOf(InputError.FTP_OUT_OF_RANGE), errors(byIf(60.0, 0.7, ftp = ftp)), "FTP $ftp")
            }
            fun byPower(watts: Double) =
                calculator.calculate(CyclingInput(60.0, FTP, CyclingIntensity.ByAveragePower(watts, 1.0)))
            assertEquals(listOf(InputError.AVERAGE_POWER_NOT_POSITIVE), errors(byPower(Double.NaN)))
            assertEquals(listOf(InputError.AVERAGE_POWER_NOT_POSITIVE), errors(byPower(Double.NEGATIVE_INFINITY)))
            assertEquals(listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE), errors(byPower(Double.POSITIVE_INFINITY)))
            fun withWork(joules: Double) = calculator.calculate(
                CyclingInput(60.0, FTP, CyclingIntensity.ByIntensityFactor(0.7), plannedWorkJoules = joules)
            )
            assertEquals(listOf(InputError.PLANNED_WORK_NOT_POSITIVE), errors(withWork(Double.NaN)))
            assertEquals(listOf(InputError.PLANNED_WORK_NOT_POSITIVE), errors(withWork(Double.NEGATIVE_INFINITY)))
            assertEquals(listOf(InputError.PLANNED_WORK_OUT_OF_RANGE), errors(withWork(Double.POSITIVE_INFINITY)))
        }

        /** Revue 003 point 8 : monotonie en saisie puissance moyenne (VI par défaut et VI 1,1). */
        @Test
        fun `target is non-decreasing with average power`() {
            for (vi in listOf(null, 1.1)) {
                for (minutes in listOf(30.0, 85.0, 240.0)) {
                    var previous = -1.0
                    for (watts in 20..280 step 5) {
                        val input = CyclingInput(minutes, FTP, CyclingIntensity.ByAveragePower(watts.toDouble(), vi))
                        val target = success(calculator.calculate(input)).values.targetGramsPerHour
                        assertTrue(target >= previous - 1e-9, "$watts W, VI $vi, $minutes min")
                        previous = target
                    }
                }
            }
        }

        /** Revue 003 point 4 : tables hors [0, 1] ou décroissantes refusées. */
        @Test
        fun `invalid tables are rejected`() {
            val decreasing = PiecewiseLinearTable.of(0.5 to 0.6, 1.0 to 0.5)
            val aboveOne = PiecewiseLinearTable.of(0.5 to 0.6, 1.0 to 1.2)
            val negative = PiecewiseLinearTable.of(0.0 to -0.1)
            for (table in listOf(decreasing, aboveOne, negative)) {
                assertThrows<IllegalArgumentException> { CyclingParameters(carbShareByIntensityFactor = table) }
                assertThrows<IllegalArgumentException> { CyclingParameters(replacementFactorByDurationHours = table) }
            }
            assertThrows<IllegalArgumentException> { CyclingParameters(maxVariabilityIndex = 0.99) }
            assertThrows<IllegalArgumentException> { CyclingParameters(plannedWorkTolerance = -0.01) }
            assertThrows<IllegalArgumentException> { CyclingParameters(plannedWorkTolerance = 1.5) }
        }
    }
}
