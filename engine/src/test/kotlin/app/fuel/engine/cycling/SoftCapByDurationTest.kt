package app.fuel.engine.cycling

import app.fuel.engine.CyclingParameters
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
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

/**
 * Ticket 097 : plafond des glucides vélo selon la durée (60 g/h jusqu'à 1 h 15, 80 g/h à 2 h, 90 g/h dès 2 h 30) et
 * réglage « intestin entraîné » (montée linéaire de 60 g/h à 1 h 15 jusqu'à 120 g/h à 2 h 30). Décisions du porteur du
 * 02/12/2026 (P2, puis suite du 097 : courbe entraînée sans palier à 2 h).
 */
class SoftCapByDurationTest {
    private val parameters = EngineParameters.DEFAULT.cycling
    private val calculator = CyclingCarbCalculator()

    private fun run(minutes: Double, intensityFactor: Double, ftp: Double, trainedGut: Boolean = false): CarbResult {
        val input =
            CyclingInput(minutes, ftp, CyclingIntensity.ByIntensityFactor(intensityFactor), trainedGut = trainedGut)
        val result = calculator.calculate(input)
        assertTrue(result is EngineResult.Success, "expected success, got $result")
        return (result as EngineResult.Success).value
    }

    @Nested
    inner class Table {
        /** CA1 : paliers et interpolation linéaire, intestin non entraîné. */
        @Test
        fun `default cap follows the duration table`() {
            val expected = listOf(
                0.25 to 60.0,
                1.0 to 60.0,
                1.25 to 60.0,
                1.5 to 60.0 + 20.0 / 3.0,
                2.0 to 80.0,
                2.25 to 85.0,
                2.5 to 90.0,
                3.0 to 90.0,
                24.0 to 90.0
            )
            for ((hours, cap) in expected) {
                assertEquals(cap, parameters.softCapAt(hours, trainedGut = false), 1e-9, "$hours h")
            }
        }

        /** CA2 (suite du 097) : intestin entraîné ⇒ 60 g/h jusqu'à 1 h 15, montée linéaire jusqu'à 120 g/h à 2 h 30. */
        @Test
        fun `trained gut cap reaches 120 g per hour from 2 h 30`() {
            val expected = listOf(
                1.0 to 60.0,
                1.25 to 60.0,
                1.5 to 72.0,
                2.0 to 96.0,
                2.25 to 108.0,
                2.5 to 120.0,
                5.0 to 120.0,
                24.0 to 120.0
            )
            for ((hours, cap) in expected) {
                assertEquals(cap, parameters.softCapAt(hours, trainedGut = true), 1e-9, "$hours h")
            }
        }

        /** Suite du 097 : la courbe entraînée reste au-dessus de la courbe par défaut et ne décroît jamais. */
        @Test
        fun `trained gut cap is above the default cap and non decreasing`() {
            var previous = 0.0
            for (hours in (0..120).map { it * 0.05 }) {
                val trained = parameters.softCapAt(hours, trainedGut = true)
                assertTrue(trained >= parameters.softCapAt(hours, trainedGut = false) - 1e-9, "$hours h")
                assertTrue(trained >= previous - 1e-9, "$hours h")
                previous = trained
            }
        }

        @Test
        fun `absolute soft cap bounds the duration table`() {
            val lowered = parameters.copy(softCapGramsPerHour = 70.0)
            assertEquals(60.0, lowered.softCapAt(1.0, trainedGut = false), 1e-9)
            assertEquals(70.0, lowered.softCapAt(2.0, trainedGut = false), 1e-9)
            assertEquals(70.0, lowered.softCapAt(4.0, trainedGut = true), 1e-9)
        }

        /** Paramètres sans tables (bloc enregistré avant la version 7) : plafond fixe, avec ou sans intestin entraîné. */
        @Test
        fun `parameters without tables keep the fixed cap`() {
            val legacy = CyclingParameters()
            assertNull(legacy.softCapByDurationHours)
            assertNull(legacy.trainedGutSoftCapByDurationHours)
            for (hours in listOf(0.5, 1.0, 2.0, 3.0, 6.0)) {
                assertEquals(120.0, legacy.softCapAt(hours, trainedGut = false), 0.0)
                assertEquals(120.0, legacy.softCapAt(hours, trainedGut = true), 0.0)
            }
        }

        @Test
        fun `trained gut falls back to the common table when its own table is absent`() {
            val p = parameters.copy(trainedGutSoftCapByDurationHours = null)
            assertEquals(90.0, p.softCapAt(4.0, trainedGut = true), 1e-9)
        }

        @Test
        fun `cap tables are validated`() {
            val decreasing = PiecewiseLinearTable.of(1.0 to 90.0, 2.0 to 60.0)
            val zero = PiecewiseLinearTable.of(1.0 to 0.0, 2.0 to 60.0)
            assertThrows<IllegalArgumentException> { CyclingParameters(softCapByDurationHours = decreasing) }
            assertThrows<IllegalArgumentException> { CyclingParameters(softCapByDurationHours = zero) }
            assertThrows<IllegalArgumentException> { CyclingParameters(trainedGutSoftCapByDurationHours = decreasing) }
            assertThrows<IllegalArgumentException> { CyclingParameters(trainedGutSoftCapByDurationHours = zero) }
        }

        @Test
        fun `default parameters carry both tables`() {
            assertEquals(CyclingParameters.DEFAULT_SOFT_CAP_BY_DURATION, parameters.softCapByDurationHours)
            assertEquals(
                CyclingParameters.DEFAULT_TRAINED_GUT_SOFT_CAP_BY_DURATION,
                parameters.trainedGutSoftCapByDurationHours
            )
            assertEquals(120.0, parameters.softCapGramsPerHour, 0.0)
        }
    }

    @Nested
    inner class Calculation {
        /** CA5 : cas du porteur (60 min, FTP 210 W, IF 0,76) inchangé : 28,4 g/h, sous le plafond de 60 g/h. */
        @Test
        fun `owner case is unchanged`() {
            val r = run(60.0, 0.76, 210.0)
            assertEquals(28.44, r.values.targetGramsPerHour, 0.01)
            assertEquals(60.0, r.step(StepId.SOFT_CAP)!!, 1e-9)
            assertFalse(r.values.capped)
        }

        /** CA5 : cas de référence CAL-1 CA2 (85 min, IF 0,70, FTP 210 W) inchangé : 35 g/h. */
        @Test
        fun `reference case CA2 is unchanged`() {
            val r = run(85.0, 0.70, 210.0)
            assertEquals(35.06, r.values.targetGramsPerHour, 0.01)
            assertFalse(r.values.capped)
        }

        /** Étude du PO (P2) : FTP 300 W, IF 0,76 : 2 h 81 → 80 g/h ; 3 h 102 → 90 g/h. */
        @Test
        fun `strong rider is brought back to the duration cap`() {
            val twoHours = run(120.0, 0.76, 300.0)
            assertEquals(81.26, twoHours.values.rawTargetGramsPerHour, 0.01)
            assertEquals(80.0, twoHours.values.targetGramsPerHour, 1e-9)
            assertEquals(160.0, twoHours.values.totalGrams, 1e-9)
            assertTrue(twoHours.values.capped)
            assertEquals(listOf(WarningCode.CAPPED_AT_SOFT_CAP), twoHours.warnings)

            val threeHours = run(180.0, 0.76, 300.0)
            assertEquals(101.57, threeHours.values.rawTargetGramsPerHour, 0.01)
            assertEquals(90.0, threeHours.values.targetGramsPerHour, 1e-9)
            assertTrue(WarningCode.CAPPED_AT_SOFT_CAP in threeHours.warnings)
        }

        /** Étude du PO (P2) : FTP 300 W, IF 0,90, 1 h 30 : 89,5 → ≈ 66,7 g/h. */
        @Test
        fun `high intensity at 1 h 30 is capped near 67 g per hour`() {
            val r = run(90.0, 0.90, 300.0)
            assertEquals(89.46, r.values.rawTargetGramsPerHour, 0.01)
            assertEquals(66.667, r.values.targetGramsPerHour, 1e-3)
            assertEquals(66.667, r.step(StepId.SOFT_CAP)!!, 1e-3)
            assertTrue(r.values.capped)
        }

        /** CA2 : intestin entraîné ⇒ 3 h à FTP 300 W, IF 0,76 n'est plus plafonné (101,6 < 120). */
        @Test
        fun `trained gut lifts the cap on long rides`() {
            val r = run(180.0, 0.76, 300.0, trainedGut = true)
            assertEquals(120.0, r.step(StepId.SOFT_CAP)!!, 1e-9)
            assertEquals(101.57, r.values.targetGramsPerHour, 0.01)
            assertFalse(r.values.capped)
            assertTrue(r.warnings.isEmpty())

            val extreme = run(300.0, 0.85, 300.0, trainedGut = true)
            assertEquals(120.0, extreme.values.targetGramsPerHour, 1e-9)
            assertTrue(extreme.values.capped)
        }

        /** L'intestin entraîné ne change rien jusqu'à 1 h 15 (60 g/h dans les deux courbes). */
        @Test
        fun `trained gut does not change short rides`() {
            for (minutes in listOf(30.0, 45.0, 60.0, 75.0)) {
                val normal = run(minutes, 0.95, 300.0)
                val trained = run(minutes, 0.95, 300.0, trainedGut = true)
                assertEquals(normal.values, trained.values, "$minutes min")
            }
        }

        /** Propriétés : cible ≤ plafond de la durée, `capped` ⇔ avertissement, cible non décroissante avec la durée. */
        @Test
        fun `target stays under the duration cap and grows with duration`() {
            for (trainedGut in listOf(false, true)) {
                for (ftp in listOf(150.0, 210.0, 300.0, 450.0, 600.0)) {
                    for (intensityFactor in listOf(0.6, 0.76, 0.9, 1.05)) {
                        var previous = 0.0
                        for (minutes in (1..48).map { it * 15.0 }) {
                            val r = run(minutes, intensityFactor, ftp, trainedGut)
                            val cap = parameters.softCapAt(minutes / 60.0, trainedGut)
                            val label = "ftp=$ftp if=$intensityFactor min=$minutes gut=$trainedGut"
                            assertTrue(r.values.targetGramsPerHour <= cap + 1e-9, label)
                            assertTrue(r.values.targetGramsPerHour <= if (trainedGut) 120.0 else 90.0, label)
                            if (minutes <= 75.0) assertTrue(r.values.targetGramsPerHour <= 60.0 + 1e-9, label)
                            assertEquals(r.values.capped, WarningCode.CAPPED_AT_SOFT_CAP in r.warnings, label)
                            assertTrue(r.values.targetGramsPerHour >= previous - 1e-9, label)
                            previous = r.values.targetGramsPerHour
                        }
                    }
                }
            }
        }
    }
}
