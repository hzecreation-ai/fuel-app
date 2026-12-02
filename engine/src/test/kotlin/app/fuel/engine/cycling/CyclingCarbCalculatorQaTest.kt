package app.fuel.engine.cycling

import app.fuel.engine.CyclingParameters
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.PiecewiseLinearTable
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit
import app.fuel.engine.WarningCode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/**
 * Tests ajoutés par la QA (ticket 003, 25/11/2026) : cas limites, cohérence joules / puissance, reproductibilité.
 * Identifiants des cas : voir `docs/tests.md`, section « Moteur vélo (003) ».
 */
class CyclingCarbCalculatorQaTest {
    private val calculator = CyclingCarbCalculator()

    private fun ok(result: EngineResult<CarbResult>): CarbResult {
        assertTrue(result is EngineResult.Success, "expected success, got $result")
        return (result as EngineResult.Success).value
    }

    private fun ko(result: EngineResult<CarbResult>): List<InputError> {
        assertTrue(result is EngineResult.Invalid, "expected invalid, got $result")
        return (result as EngineResult.Invalid).errors
    }

    private fun CarbResult.v(id: StepId): Double = requireNotNull(step(id)) { "missing step $id" }

    private fun byIf(minutes: Double, intensityFactor: Double, ftp: Double = 210.0, vi: Double? = null) =
        calculator.calculate(CyclingInput(minutes, ftp, CyclingIntensity.ByIntensityFactor(intensityFactor, vi)))

    private fun byPower(minutes: Double, watts: Double, vi: Double?, ftp: Double = 210.0, joules: Double? = null) =
        calculator.calculate(CyclingInput(minutes, ftp, CyclingIntensity.ByAveragePower(watts, vi), joules))

    @Nested
    inner class Limits {
        /** V-L01 : 10 min, IF 0,70 : facteur interpolé 0,15 × (1/6) / 0,5 = 0,05 ⇒ 79,38 × 0,05 = 3,969 g/h. */
        @Test
        fun `very short ride - 10 min`() {
            val r = ok(byIf(10.0, 0.70))
            assertEquals(10.0 / 60.0, r.v(StepId.DURATION), 1e-12)
            assertEquals(0.05, r.v(StepId.REPLACEMENT_FACTOR), 1e-12)
            assertEquals(3.969, r.values.targetGramsPerHour, 1e-9)
            assertEquals(0.6615, r.values.totalGrams, 1e-9)
            assertTrue(r.warnings.isEmpty())
        }

        /** V-L02 : 12 h, IF 0,60 : 126 W ⇒ 453,6 kJ/h × 0,50 / 4 = 56,7 g/h × 0,95 (borné) = 53,865 g/h. */
        @Test
        fun `very long ride - 12 h`() {
            val r = ok(byIf(720.0, 0.60))
            assertEquals(0.95, r.v(StepId.REPLACEMENT_FACTOR), 1e-12)
            assertEquals(53.865, r.values.targetGramsPerHour, 1e-9)
            assertEquals(646.38, r.values.totalGrams, 1e-9)
            assertEquals(listOf(WarningCode.DURATION_ABOVE_TABLE), r.warnings)
        }

        /** V-L03 : 24 h pile = borne haute acceptée. */
        @Test
        fun `exactly 24 h is accepted`() {
            val r = ok(byIf(1440.0, 0.60))
            assertEquals(24.0, r.v(StepId.DURATION), 1e-12)
            assertEquals(53.865 * 24.0, r.values.totalGrams, 1e-9)
        }

        /** V-L04 : IF 0,30 (très bas), 60 min : 63 W ⇒ 226,8 kJ/h × 0,40 (borné) / 4 × 0,30 = 6,804 g/h. */
        @Test
        fun `very low IF 0_3`() {
            val r = ok(byIf(60.0, 0.30))
            assertEquals(63.0, r.v(StepId.NORMALIZED_POWER), 1e-9)
            assertEquals(0.40, r.v(StepId.CARB_SHARE), 1e-12)
            assertEquals(6.804, r.values.targetGramsPerHour, 1e-9)
            assertEquals(listOf(WarningCode.INTENSITY_BELOW_TABLE), r.warnings)
        }

        /** V-L05 : IF 1,5 pile = borne haute acceptée (part bornée 0,88, avertissement). */
        @Test
        fun `IF exactly 1_5 is accepted`() {
            val r = ok(byIf(60.0, 1.5))
            assertEquals(0.88, r.v(StepId.CARB_SHARE), 1e-12)
            assertTrue(WarningCode.INTENSITY_ABOVE_TABLE in r.warnings)
        }

        /** V-L06 : VI 1,3 saisi avec l'IF : NP 147 W, Pmoy = 147 / 1,3 ⇒ moins de kJ/h qu'à VI 1,0. */
        @Test
        fun `high VI 1_3 with IF`() {
            val r = ok(byIf(85.0, 0.70, vi = 1.3))
            assertEquals(147.0, r.v(StepId.NORMALIZED_POWER), 1e-9)
            assertEquals(147.0 / 1.3, r.v(StepId.AVERAGE_POWER), 1e-9)
            assertEquals(147.0 / 1.3 * 3.6, r.v(StepId.WORK_PER_HOUR), 1e-9)
            assertEquals(0.60, r.v(StepId.CARB_SHARE), 1e-12)
            val expected = 147.0 / 1.3 * 3.6 * 0.60 / 4.0 * r.v(StepId.REPLACEMENT_FACTOR)
            assertEquals(expected, r.values.targetGramsPerHour, 1e-9)
            assertEquals(26.97, r.values.targetGramsPerHour, 0.01)
        }

        /** V-L07 : Pmoy 113 W + VI 1,3 : NP 146,9 W, IF 0,6995 (part interpolée), 406,8 kJ/h. */
        @Test
        fun `high VI 1_3 with average power`() {
            val r = ok(byPower(85.0, 113.0, 1.3))
            assertEquals(146.9, r.v(StepId.NORMALIZED_POWER), 1e-9)
            assertEquals(146.9 / 210.0, r.v(StepId.INTENSITY_FACTOR), 1e-12)
            assertEquals(113.0, r.v(StepId.AVERAGE_POWER), 1e-9)
            assertEquals(406.8, r.v(StepId.WORK_PER_HOUR), 1e-9)
            assertTrue(r.warnings.isEmpty())
        }

        /** V-L08 : VI exactement 1,0 accepté. */
        @Test
        fun `VI exactly 1_0 is accepted`() {
            assertTrue(byIf(60.0, 0.7, vi = 1.0) is EngineResult.Success)
            assertTrue(byPower(60.0, 150.0, 1.0) is EngineResult.Success)
        }

        /** V-L09 : FTP 50 W, 2 h, IF 0,70 : 35 W ⇒ 126 kJ/h × 0,60 / 4 × 0,60 = 11,34 g/h ; 22,68 g. */
        @Test
        fun `minimum FTP 50 W`() {
            val r = ok(byIf(120.0, 0.70, ftp = 50.0))
            assertEquals(35.0, r.v(StepId.NORMALIZED_POWER), 1e-9)
            assertEquals(11.34, r.values.targetGramsPerHour, 1e-9)
            assertEquals(22.68, r.values.totalGrams, 1e-9)
            assertFalse(r.values.capped)
        }

        /** V-L10 : FTP 600 W, 2 h, IF 0,70 : 420 W ⇒ 1 512 kJ/h × 0,60 / 4 × 0,60 = 136,08 g/h brut ⇒ 80 g/h (plafond à 2 h, 097). */
        @Test
        fun `maximum FTP 600 W is capped`() {
            val r = ok(byIf(120.0, 0.70, ftp = 600.0))
            assertEquals(420.0, r.v(StepId.NORMALIZED_POWER), 1e-9)
            assertEquals(136.08, r.values.rawTargetGramsPerHour, 1e-9)
            assertEquals(80.0, r.values.targetGramsPerHour, 1e-12)
            assertEquals(160.0, r.values.totalGrams, 1e-9)
            assertTrue(r.values.capped)
            assertEquals(listOf(WarningCode.CAPPED_AT_SOFT_CAP), r.warnings)
        }

        /** V-L11 : combinaison extrême valide (FTP 600, IF 1,5, 24 h) : plafonné à 90 g/h (097), total = 90 × 24. */
        @Test
        fun `extreme valid combination`() {
            val r = ok(byIf(1440.0, 1.5, ftp = 600.0))
            assertEquals(90.0, r.values.targetGramsPerHour, 1e-12)
            assertEquals(2160.0, r.values.totalGrams, 1e-9)
            assertEquals(
                setOf(
                    WarningCode.INTENSITY_ABOVE_TABLE,
                    WarningCode.DURATION_ABOVE_TABLE,
                    WarningCode.CAPPED_AT_SOFT_CAP
                ),
                r.warnings.toSet()
            )
        }

        /** V-L12 : durée infime (0,1 min) : valide, résultat fini et quasi nul. */
        @Test
        fun `tiny duration gives a finite near-zero result`() {
            val r = ok(byIf(0.1, 0.70))
            assertTrue(r.values.targetGramsPerHour.isFinite() && r.values.targetGramsPerHour < 0.1)
            assertTrue(r.values.totalGrams >= 0.0)
        }
    }

    @Nested
    inner class Cap {
        /** V-P01 : brut exactement égal au plafond ⇒ non plafonné, pas d'avertissement (comparaison stricte). */
        @Test
        fun `raw equal to the cap is not flagged`() {
            val flat = CyclingParameters(
                carbShareByIntensityFactor = PiecewiseLinearTable.of(0.0 to 1.0),
                replacementFactorByDurationHours = PiecewiseLinearTable.of(0.0 to 1.0),
                softCapGramsPerHour = 90.0
            )
            // 100 W ⇒ 360 kJ/h ⇒ 360 / 4 = 90 g/h = plafond.
            val input = CyclingInput(60.0, 200.0, CyclingIntensity.ByIntensityFactor(0.5))
            val r = ok(CyclingCarbCalculator(flat).calculate(input))
            assertEquals(90.0, r.values.rawTargetGramsPerHour, 0.0)
            assertEquals(90.0, r.values.targetGramsPerHour, 0.0)
            assertFalse(r.values.capped)
            // Tables à un seul palier en x = 0 : seuls des avertissements « au-dessus de la table » sont attendus.
            assertFalse(WarningCode.CAPPED_AT_SOFT_CAP in r.warnings)
        }

        /** V-P02 : le plafond s'applique aussi au chemin « travail prévu ». */
        @Test
        fun `cap applies to planned work path`() {
            // 4 h, 4 000 kJ ⇒ 1 000 kJ/h × 0,60 / 4 × 0,85 = 127,5 g/h brut.
            val input = CyclingInput(240.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70), plannedWorkJoules = 4.0e6)
            val r = ok(calculator.calculate(input))
            assertEquals(127.5, r.values.rawTargetGramsPerHour, 1e-9)
            assertEquals(90.0, r.values.targetGramsPerHour, 1e-12)
            assertTrue(r.values.capped)
        }

        /** V-P03 : total = cible × durée, y compris plafonné, sur une grille. */
        @Test
        fun `total is target times duration`() {
            for (ftp in listOf(50.0, 210.0, 600.0)) {
                for (minutes in listOf(10.0, 85.0, 300.0, 720.0)) {
                    val r = ok(byIf(minutes, 0.8, ftp = ftp))
                    assertEquals(r.values.targetGramsPerHour * minutes / 60.0, r.values.totalGrams, 1e-9)
                    assertEquals(r.values.targetGramsPerHour, r.v(StepId.TARGET_PER_HOUR), 0.0)
                    assertEquals(r.values.totalGrams, r.v(StepId.TOTAL), 0.0)
                }
            }
        }
    }

    @Nested
    inner class Monotonicity {
        /** V-M01 : cible et total non décroissants avec la durée, minute par minute, jusqu'à 24 h. */
        @Test
        fun `non-decreasing with duration minute by minute`() {
            for (ftp in listOf(50.0, 210.0, 600.0)) {
                for (intensityFactor in listOf(0.3, 0.7, 1.2)) {
                    var previousTarget = -1.0
                    var previousTotal = -1.0
                    for (minutes in 1..1440) {
                        val values = ok(byIf(minutes.toDouble(), intensityFactor, ftp = ftp)).values
                        val ctx = "FTP $ftp, IF $intensityFactor, $minutes min"
                        assertTrue(values.targetGramsPerHour >= previousTarget - 1e-9, ctx)
                        assertTrue(values.totalGrams >= previousTotal - 1e-9, ctx)
                        previousTarget = values.targetGramsPerHour
                        previousTotal = values.totalGrams
                    }
                }
            }
        }

        /** V-M02 : cible non décroissante avec la FTP (même IF, même durée). */
        @Test
        fun `non-decreasing with FTP`() {
            for (minutes in listOf(10.0, 85.0, 240.0)) {
                var previous = -1.0
                for (ftp in 50..600 step 5) {
                    val target = ok(byIf(minutes, 0.75, ftp = ftp.toDouble())).values.targetGramsPerHour
                    assertTrue(target >= previous - 1e-9, "FTP $ftp, $minutes min")
                    previous = target
                }
            }
        }

        /** V-M03 : à NP fixée, cible non croissante avec le VI (Pmoy baisse) ; saisie par IF. */
        @Test
        fun `non-increasing with VI at fixed NP`() {
            var previous = Double.MAX_VALUE
            for (hundredths in 100..150) {
                val target = ok(byIf(120.0, 0.75, vi = hundredths / 100.0)).values.targetGramsPerHour
                assertTrue(target <= previous + 1e-9, "VI ${hundredths / 100.0}")
                previous = target
            }
        }

        /** V-M04 : cible non décroissante avec la puissance moyenne saisie (VI fixé). */
        @Test
        fun `non-decreasing with average power`() {
            var previous = -1.0
            for (watts in 10..300 step 2) {
                val target = ok(byPower(150.0, watts.toDouble(), 1.05)).values.targetGramsPerHour
                assertTrue(target >= previous - 1e-9, "$watts W")
                previous = target
            }
        }
    }

    @Nested
    inner class PlannedWorkConsistency {
        /** V-J01 : joules = Pmoy × durée(s) ⇒ mêmes kJ/h et même cible que le chemin puissance. */
        @Test
        fun `coherent joules give the same result as the power path`() {
            val cases = listOf(
                Triple(85.0, 0.70, 1.0),
                Triple(120.0, 0.75, 1.0),
                Triple(240.0, 0.65, 1.0),
                Triple(10.0, 0.90, 1.0),
                Triple(720.0, 0.60, 1.0),
                Triple(150.0, 0.80, 1.2)
            )
            for ((minutes, intensityFactor, vi) in cases) {
                val viaPower = ok(byIf(minutes, intensityFactor, vi = vi))
                val joules = viaPower.v(StepId.AVERAGE_POWER) * minutes * 60.0
                val input = CyclingInput(
                    minutes,
                    210.0,
                    CyclingIntensity.ByIntensityFactor(intensityFactor, vi),
                    plannedWorkJoules = joules
                )
                val viaJoules = ok(calculator.calculate(input))
                val ctx = "$minutes min, IF $intensityFactor, VI $vi"
                val kjhFromJoules = viaJoules.v(StepId.WORK_PER_HOUR_FROM_PLANNED_WORK)
                assertEquals(viaPower.v(StepId.WORK_PER_HOUR), kjhFromJoules, 1e-9, ctx)
                assertEquals(viaPower.values.targetGramsPerHour, viaJoules.values.targetGramsPerHour, 1e-9, ctx)
                assertEquals(viaPower.values.totalGrams, viaJoules.values.totalGrams, 1e-9, ctx)
            }
        }

        /** V-J02 : idem en saisie Pmoy + VI (variante CA2 : 140 W × 5 100 s = 714 000 J ⇒ 504 kJ/h). */
        @Test
        fun `coherent joules with average power input`() {
            val r = ok(byPower(85.0, 140.0, 1.05, joules = 714_000.0))
            assertEquals(504.0, r.v(StepId.WORK_PER_HOUR_FROM_PLANNED_WORK), 1e-9)
            assertEquals(33.4, r.values.targetGramsPerHour, 0.05)
        }

        /** V-J03 : l'étape joules est placée là où étaient Pmoy + kJ/h, avec la bonne unité. */
        @Test
        fun `planned work step order and unit`() {
            val input =
                CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70), plannedWorkJoules = 749_700.0)
            val r = ok(calculator.calculate(input))
            val ids = r.steps.map { it.id }
            // Saisie IF + travail prévu : le VI n'intervient pas, pas d'étape VI (revue 003, point 5).
            assertFalse(StepId.VARIABILITY_INDEX in ids)
            assertEquals(StepId.WORK_PER_HOUR_FROM_PLANNED_WORK, ids[ids.indexOf(StepId.INTENSITY_FACTOR) + 1])
            assertEquals(StepId.ENERGY_PER_HOUR, ids[ids.indexOf(StepId.WORK_PER_HOUR_FROM_PLANNED_WORK) + 1])
            assertEquals(
                StepUnit.KILOJOULES_PER_HOUR,
                r.steps.first { it.id == StepId.WORK_PER_HOUR_FROM_PLANNED_WORK }.unit
            )
        }

        /**
         * V-J04 : kJ/h = joules / 1 000 / durée(h) — même travail sur une durée double ⇒ kJ/h divisé par 2.
         * (Adapté après BUG-001 : 1,8 MJ en 1 h = 500 W > 1,5 × FTP serait désormais rejeté ; 0,9 MJ = 250 W.)
         */
        @Test
        fun `work per hour scales inversely with duration`() {
            fun kjh(minutes: Double) = ok(
                calculator.calculate(
                    CyclingInput(minutes, 210.0, CyclingIntensity.ByIntensityFactor(0.7), plannedWorkJoules = 0.9e6)
                )
            ).v(StepId.WORK_PER_HOUR_FROM_PLANNED_WORK)
            assertEquals(900.0, kjh(60.0), 1e-9)
            assertEquals(450.0, kjh(120.0), 1e-9)
            assertEquals(90.0, kjh(600.0), 1e-9)
        }

        /** V-J05 : joules NaN ou négatifs ⇒ erreur typée. */
        @Test
        fun `NaN or negative joules are rejected`() {
            for (joules in listOf(Double.NaN, -1.0, -1.0e6)) {
                val input =
                    CyclingInput(60.0, 210.0, CyclingIntensity.ByIntensityFactor(0.7), plannedWorkJoules = joules)
                assertEquals(listOf(InputError.PLANNED_WORK_NOT_POSITIVE), ko(calculator.calculate(input)), "$joules J")
            }
        }

        /**
         * V-J06 (BUG-001) : joules incohérents avec la durée et l'intensité. 85 min à IF 0,70 / FTP 210 W
         * (NP 147 W) avec 10 MJ ⇒ Pmoy implicite 1 961 W > NP (VI implicite 0,075 < 1), et 50 kJ ⇒ Pmoy implicite
         * 9,8 W (VI implicite 15). Attendu : erreur typée ou avertissement dédié. Obtenu : calcul accepté sans
         * signal (seul le plafond masque le premier cas).
         */
        @Test
        fun `incoherent joules are flagged`() {
            for (joules in listOf(10.0e6, 50_000.0)) {
                val input =
                    CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70), plannedWorkJoules = joules)
                val result = calculator.calculate(input)
                val flagged = result is EngineResult.Invalid ||
                    (result as EngineResult.Success).value.warnings.any { it != WarningCode.CAPPED_AT_SOFT_CAP }
                assertTrue(flagged, "$joules J accepted without any error or warning: $result")
            }
            // Correction BUG-001 : 10 MJ (Pmoy implicite 1 961 W > 1,5 × FTP) ⇒ erreur ; 50 kJ ⇒ avertissement.
            val tooMuch =
                CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70), plannedWorkJoules = 10.0e6)
            assertEquals(listOf(InputError.PLANNED_WORK_OUT_OF_RANGE), ko(calculator.calculate(tooMuch)))
            val tooLittle =
                CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70), plannedWorkJoules = 50_000.0)
            assertTrue(
                WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY in ok(calculator.calculate(tooLittle)).warnings
            )
        }

        /** V-J07 (BUG-001) : joules infinis acceptés (kJ/h infini). Attendu : erreur typée. */
        @Test
        fun `infinite joules are rejected`() {
            val input = CyclingInput(
                60.0,
                210.0,
                CyclingIntensity.ByIntensityFactor(0.7),
                plannedWorkJoules = Double.POSITIVE_INFINITY
            )
            assertEquals(listOf(InputError.PLANNED_WORK_OUT_OF_RANGE), ko(calculator.calculate(input)))
        }
    }

    @Nested
    inner class Invalid {
        /** V-I01 : IF négatif ou NaN. */
        @Test
        fun `negative or NaN IF is rejected`() {
            for (intensityFactor in listOf(-0.5, Double.NaN, Double.POSITIVE_INFINITY)) {
                assertEquals(listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE), ko(byIf(60.0, intensityFactor)))
            }
        }

        /** V-I02 : FTP NaN / infinie / nulle / négative. */
        @Test
        fun `non finite or non positive FTP is rejected`() {
            for (ftp in listOf(Double.NaN, Double.POSITIVE_INFINITY, 0.0, -210.0)) {
                assertEquals(listOf(InputError.FTP_OUT_OF_RANGE), ko(byIf(60.0, 0.7, ftp = ftp)), "FTP $ftp")
            }
        }

        /** V-I03 : durée infinie ⇒ trop longue ; durée 24 h + 1 s ⇒ trop longue. */
        @Test
        fun `infinite or slightly too long duration is rejected`() {
            assertEquals(listOf(InputError.DURATION_TOO_LONG), ko(byIf(Double.POSITIVE_INFINITY, 0.7)))
            assertEquals(listOf(InputError.DURATION_TOO_LONG), ko(byIf(1440.0 + 1.0 / 60.0, 0.7)))
            assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), ko(byIf(Double.NEGATIVE_INFINITY, 0.7)))
        }

        /** V-I04 : VI NaN ⇒ erreur VI ; Pmoy négative ou NaN ⇒ erreur Pmoy. */
        @Test
        fun `NaN VI and invalid average power are rejected`() {
            assertEquals(listOf(InputError.VARIABILITY_INDEX_OUT_OF_RANGE), ko(byIf(60.0, 0.7, vi = Double.NaN)))
            assertEquals(listOf(InputError.AVERAGE_POWER_NOT_POSITIVE), ko(byPower(60.0, -100.0, 1.0)))
            assertEquals(listOf(InputError.AVERAGE_POWER_NOT_POSITIVE), ko(byPower(60.0, Double.NaN, null)))
        }

        /** V-I05 : IF dérivé de Pmoy × VI exactement 1,5 accepté ; juste au-dessus refusé. */
        @Test
        fun `derived IF boundary`() {
            assertTrue(byPower(60.0, 315.0, null) is EngineResult.Success)
            assertEquals(listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE), ko(byPower(60.0, 315.5, null)))
        }

        /** V-I06 : FTP invalide + Pmoy : seule l'erreur FTP est remontée (IF dérivé non calculable). */
        @Test
        fun `invalid FTP with average power reports only FTP`() {
            assertEquals(listOf(InputError.FTP_OUT_OF_RANGE), ko(byPower(60.0, 2000.0, 1.0, ftp = 10.0)))
        }

        /**
         * V-I07 (BUG-001) : VI infini accepté avec l'IF ⇒ Pmoy = 0 W, 0 g/h sans avertissement. Attendu : erreur
         * typée (valeur non finie).
         */
        @Test
        fun `infinite VI is rejected`() {
            assertTrue(byIf(60.0, 0.7, vi = Double.POSITIVE_INFINITY) is EngineResult.Invalid)
            assertEquals(
                listOf(InputError.VARIABILITY_INDEX_OUT_OF_RANGE),
                ko(byIf(60.0, 0.7, vi = Double.POSITIVE_INFINITY))
            )
        }
    }

    @Nested
    inner class Reproducibility {
        /** V-RP1 (ENF-13) : même entrée ⇒ résultat identique ; paramètres et version tracés. */
        @Test
        fun `same input gives identical result`() {
            val input = CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70))
            val a = ok(CyclingCarbCalculator().calculate(input))
            val b = ok(CyclingCarbCalculator().calculate(input))
            assertEquals(a, b)
            assertEquals(EngineParameters.DEFAULT.cycling, a.parameters)
        }

        /** V-RP2 : toute sortie valide est finie et ≥ 0 sur une grille large. */
        @Test
        fun `outputs are finite and non negative`() {
            for (ftp in listOf(50.0, 210.0, 600.0)) {
                for (intensityFactor in listOf(0.01, 0.3, 0.7, 1.05, 1.5)) {
                    for (minutes in listOf(0.5, 10.0, 85.0, 720.0, 1440.0)) {
                        for (vi in listOf(null, 1.0, 1.3, 2.0)) {
                            val r = ok(byIf(minutes, intensityFactor, ftp = ftp, vi = vi))
                            for (s in r.steps) {
                                assertTrue(s.value.isFinite() && s.value >= 0.0, "${s.id}=${s.value}")
                            }
                        }
                    }
                }
            }
        }
    }
}
