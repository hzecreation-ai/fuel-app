package app.fuel.engine.perceived

import app.fuel.engine.AssumptionCode
import app.fuel.engine.Breakpoint
import app.fuel.engine.CyclingParameters
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.IntensityDurationMatrix
import app.fuel.engine.IntensityLevel
import app.fuel.engine.MatrixRow
import app.fuel.engine.PerceivedEffortParameters
import app.fuel.engine.PiecewiseLinearTable
import app.fuel.engine.RecoveryParameters
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.engine.cycling.CyclingCarbCalculator
import app.fuel.engine.cycling.CyclingInput
import app.fuel.engine.cycling.CyclingIntensity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private fun success(result: EngineResult<PerceivedEffortCarbResult>): PerceivedEffortCarbResult {
    assertTrue(result is EngineResult.Success, "expected success, got $result")
    return (result as EngineResult.Success).value
}

private fun errors(result: EngineResult<*>): List<InputError> {
    assertTrue(result is EngineResult.Invalid, "expected invalid, got $result")
    return (result as EngineResult.Invalid).errors
}

private fun PerceivedEffortCarbResult.stepValue(id: StepId): Double = requireNotNull(step(id)) { "missing step $id" }

private fun level(l: IntensityLevel) = PerceivedIntensity.Level(l)

private fun rpe(v: Int) = PerceivedIntensity.Rpe(v)

/**
 * Calculs de référence de la méthode sans capteur (CAL-2, ticket 004), calculés à la main dans le ticket avec la
 * matrice par défaut (ENF-13).
 */
class PerceivedEffortCarbCalculatorTest {
    private val calculator = PerceivedEffortCarbCalculator()

    private fun run(minutes: Double, intensity: PerceivedIntensity, sport: EnduranceSport = EnduranceSport.RUNNING) =
        calculator.calculate(PerceivedEffortInput(sport, intensity, durationMinutes = minutes))

    @Nested
    inner class ReferenceCases {
        /** C-R01 : course 1 h 30, Tempo (indice 5) ⇒ matrice(1,5 h ; 5) = 35 g/h ; 52,5 g. */
        @Test
        fun `running 90 min at tempo`() {
            val r = success(run(90.0, level(IntensityLevel.TEMPO)))
            assertEquals(1.5, r.stepValue(StepId.DURATION), 1e-9)
            assertEquals(5.0, r.stepValue(StepId.INTENSITY_INDEX), 1e-9)
            assertEquals(35.0, r.stepValue(StepId.MATRIX_TARGET_PER_HOUR), 1e-9)
            assertEquals(90.0, r.stepValue(StepId.SOFT_CAP), 1e-9)
            assertEquals(35.0, r.values.targetGramsPerHour, 1e-9)
            assertEquals(52.5, r.values.totalGrams, 1e-9)
            assertFalse(r.values.capped)
            assertTrue(r.warnings.isEmpty())
            assertEquals(listOf(AssumptionCode.PERCEIVED_EFFORT_ESTIMATE), r.assumptions)
            assertEquals(EnduranceSport.RUNNING, r.sport)
            assertEquals(ENGINE_VERSION, r.engineVersion)
            assertEquals(EngineParameters.DEFAULT.perceivedEffort, r.parameters)
        }

        /** C-R02 : course 2 h 30, RPE 6 ⇒ entre Tempo (50) et Seuil (60) à 2,5 h ⇒ 55 g/h ; 137,5 g. */
        @Test
        fun `running 150 min at RPE 6 interpolates between rows`() {
            val r = success(run(150.0, rpe(6)))
            assertEquals(55.0, r.values.targetGramsPerHour, 1e-9)
            assertEquals(137.5, r.values.totalGrams, 1e-9)
        }

        /** C-R03 : course 1 h 25, RPE 4 ⇒ Facile 23,33 et Tempo 32,5 à 1,4167 h ⇒ 27,92 g/h. */
        @Test
        fun `running 85 min at RPE 4 is bilinear`() {
            val r = success(run(85.0, rpe(4)))
            assertEquals(27.9167, r.values.targetGramsPerHour, 1e-4)
            assertEquals(27.9167 * 85.0 / 60.0, r.values.totalGrams, 1e-3)
        }

        /** C-R04 : 45 min au Seuil ⇒ 15 g/h ; 11,25 g. */
        @Test
        fun `short threshold session`() {
            val r = success(run(45.0, level(IntensityLevel.THRESHOLD)))
            assertEquals(15.0, r.values.targetGramsPerHour, 1e-9)
            assertEquals(11.25, r.values.totalGrams, 1e-9)
        }

        /** C-R05 : 30 min, même en Course ⇒ 0 g/h (rien sous 30–45 min). */
        @Test
        fun `nothing for 30 minutes`() {
            val r = success(run(30.0, level(IntensityLevel.RACE)))
            assertEquals(0.0, r.values.targetGramsPerHour, 1e-9)
            assertEquals(0.0, r.values.totalGrams, 1e-9)
            assertEquals(listOf(WarningCode.SHORT_SESSION_NO_INTAKE), r.warnings)
            // Dès que la matrice donne une valeur > 0, plus d'avertissement « séance courte ».
            assertFalse(WarningCode.SHORT_SESSION_NO_INTAKE in success(run(45.0, rpe(3))).warnings)
            assertEquals(listOf(WarningCode.SHORT_SESSION_NO_INTAKE), success(run(45.0, rpe(2))).warnings)
        }

        /** C-R06 : 7 h en Course ⇒ borné à la colonne 6 h (90 g/h), avertissement durée ; 630 g. */
        @Test
        fun `beyond 6 h the matrix is clamped`() {
            val r = success(run(420.0, level(IntensityLevel.RACE)))
            assertEquals(90.0, r.values.targetGramsPerHour, 1e-9)
            assertEquals(630.0, r.values.totalGrams, 1e-9)
            assertEquals(listOf(WarningCode.DURATION_ABOVE_TABLE), r.warnings)
            assertFalse(r.values.capped)
        }
    }

    @Nested
    inner class IntensityConversion {
        /** CAL-2 CA1 : niveau nommé et RPE équivalent donnent le même résultat. */
        @Test
        fun `levels map to the common RPE index`() {
            val expected = mapOf(
                IntensityLevel.VERY_EASY to 2,
                IntensityLevel.EASY to 3,
                IntensityLevel.TEMPO to 5,
                IntensityLevel.THRESHOLD to 7,
                IntensityLevel.RACE to 8
            )
            for ((l, v) in expected) {
                assertEquals(v.toDouble(), calculator.intensityIndex(level(l)), 1e-9)
                assertEquals(
                    success(run(200.0, rpe(v))).values,
                    success(run(200.0, level(l))).values,
                    "level $l vs RPE $v"
                )
            }
        }

        @Test
        fun `RPE outside the matrix rows is clamped with a warning`() {
            val low = success(run(120.0, rpe(1)))
            assertEquals(20.0, low.values.targetGramsPerHour, 1e-9)
            assertEquals(listOf(WarningCode.INTENSITY_BELOW_TABLE), low.warnings)
            val high = success(run(120.0, rpe(10)))
            assertEquals(60.0, high.values.targetGramsPerHour, 1e-9)
            assertEquals(listOf(WarningCode.INTENSITY_ABOVE_TABLE), high.warnings)
        }

        @Test
        fun `custom level mapping is used`() {
            val custom = PerceivedEffortParameters(
                rpeByLevel = PerceivedEffortParameters.DEFAULT_RPE_BY_LEVEL + (IntensityLevel.TEMPO to 6.0)
            )
            assertEquals(6.0, PerceivedEffortCarbCalculator(custom).intensityIndex(level(IntensityLevel.TEMPO)))
        }
    }

    @Nested
    inner class Trail {
        private fun trail(
            course: TrailCourse?,
            minutes: Double? = null,
            intensity: PerceivedIntensity = level(IntensityLevel.EASY)
        ) = calculator.calculate(PerceivedEffortInput(EnduranceSport.TRAIL, intensity, minutes, course))

        /**
         * C-T01 : 22 km, 2 000 m D+, vitesse par défaut 8 km-effort/h ⇒ 22 + 20 = 42 km-effort ⇒ 5,25 h ;
         * Facile entre 5 h (55) et 6 h (60) ⇒ 56,25 g/h ; 295,31 g.
         */
        @Test
        fun `duration estimated from distance and elevation gain`() {
            val r = success(trail(TrailCourse(22.0, 2_000.0)))
            assertEquals(22.0, r.stepValue(StepId.COURSE_DISTANCE), 1e-9)
            assertEquals(2_000.0, r.stepValue(StepId.COURSE_ELEVATION_GAIN), 1e-9)
            assertEquals(42.0, r.stepValue(StepId.EFFORT_DISTANCE), 1e-9)
            assertEquals(8.0, r.stepValue(StepId.EFFORT_SPEED), 1e-9)
            assertEquals(5.25, r.stepValue(StepId.ESTIMATED_DURATION), 1e-9)
            assertEquals(5.25, r.stepValue(StepId.DURATION), 1e-9)
            assertEquals(56.25, r.values.targetGramsPerHour, 1e-9)
            assertEquals(295.3125, r.values.totalGrams, 1e-9)
            assertEquals(
                listOf(
                    AssumptionCode.PERCEIVED_EFFORT_ESTIMATE,
                    AssumptionCode.DURATION_ESTIMATED_FROM_COURSE,
                    AssumptionCode.DEFAULT_EFFORT_SPEED
                ),
                r.assumptions
            )
            assertEquals(
                listOf(
                    StepId.COURSE_DISTANCE,
                    StepId.COURSE_ELEVATION_GAIN,
                    StepId.EFFORT_DISTANCE,
                    StepId.EFFORT_SPEED,
                    StepId.ESTIMATED_DURATION,
                    StepId.DURATION,
                    StepId.INTENSITY_INDEX,
                    StepId.MATRIX_TARGET_PER_HOUR,
                    StepId.SOFT_CAP,
                    StepId.TARGET_PER_HOUR,
                    StepId.TOTAL
                ),
                r.steps.map { it.id }
            )
        }

        /** C-T02 : même parcours à 7 km-effort/h ⇒ 6 h ⇒ 60 g/h ; 360 g ; pas d'hypothèse de vitesse. */
        @Test
        fun `personal effort speed`() {
            val r = success(trail(TrailCourse(22.0, 2_000.0, effortSpeedKmPerHour = 7.0)))
            assertEquals(6.0, r.stepValue(StepId.DURATION), 1e-9)
            assertEquals(60.0, r.values.targetGramsPerHour, 1e-9)
            assertEquals(360.0, r.values.totalGrams, 1e-9)
            assertFalse(AssumptionCode.DEFAULT_EFFORT_SPEED in r.assumptions)
        }

        /** C-T03 : D+ allonge la durée estimée (CAL-2 CA2). */
        @Test
        fun `elevation gain lengthens the estimated duration`() {
            val flat = success(trail(TrailCourse(20.0, 0.0))).stepValue(StepId.DURATION)
            val hilly = success(trail(TrailCourse(20.0, 1_000.0))).stepValue(StepId.DURATION)
            assertEquals(2.5, flat, 1e-9)
            assertEquals(3.75, hilly, 1e-9)
        }

        /** C-T04 : la durée saisie prime : 4 h Facile ⇒ 50 g/h, 200 g, aucune étape d'estimation. */
        @Test
        fun `entered duration takes precedence`() {
            val r = success(trail(TrailCourse(22.0, 2_000.0), minutes = 240.0))
            assertEquals(4.0, r.stepValue(StepId.DURATION), 1e-9)
            assertNull(r.step(StepId.ESTIMATED_DURATION))
            assertNull(r.step(StepId.EFFORT_DISTANCE))
            assertEquals(50.0, r.values.targetGramsPerHour, 1e-9)
            assertEquals(200.0, r.values.totalGrams, 1e-9)
            assertTrue(AssumptionCode.ENTERED_DURATION_TAKES_PRECEDENCE in r.assumptions)
            assertFalse(AssumptionCode.DURATION_ESTIMATED_FROM_COURSE in r.assumptions)
        }

        @Test
        fun `trail with duration only behaves like running`() {
            val t = success(trail(null, minutes = 180.0))
            val r = success(run(180.0, level(IntensityLevel.EASY)))
            assertEquals(r.values, t.values)
            assertEquals(EnduranceSport.TRAIL, t.sport)
        }

        @Test
        fun `invalid course fields are typed errors`() {
            assertEquals(listOf(InputError.DISTANCE_OUT_OF_RANGE), errors(trail(TrailCourse(0.0))))
            assertEquals(listOf(InputError.DISTANCE_OUT_OF_RANGE), errors(trail(TrailCourse(Double.NaN))))
            assertEquals(listOf(InputError.DISTANCE_OUT_OF_RANGE), errors(trail(TrailCourse(501.0))))
            assertEquals(listOf(InputError.ELEVATION_GAIN_OUT_OF_RANGE), errors(trail(TrailCourse(10.0, -1.0))))
            assertEquals(
                listOf(InputError.ELEVATION_GAIN_OUT_OF_RANGE),
                errors(trail(TrailCourse(10.0, Double.POSITIVE_INFINITY)))
            )
            assertEquals(listOf(InputError.ELEVATION_GAIN_OUT_OF_RANGE), errors(trail(TrailCourse(10.0, 30_001.0))))
            for (speed in listOf(0.0, 0.5, 25.1, Double.NaN)) {
                assertEquals(
                    listOf(InputError.EFFORT_SPEED_OUT_OF_RANGE),
                    errors(trail(TrailCourse(10.0, 0.0, speed))),
                    "speed $speed"
                )
            }
            // Le parcours est vérifié même quand la durée saisie prime.
            assertEquals(listOf(InputError.DISTANCE_OUT_OF_RANGE), errors(trail(TrailCourse(-5.0), minutes = 60.0)))
        }

        @Test
        fun `estimated duration beyond the limit is rejected`() {
            // 400 km + 20 000 m = 600 km-effort / 8 = 75 h > 48 h.
            assertEquals(listOf(InputError.DURATION_TOO_LONG), errors(trail(TrailCourse(400.0, 20_000.0))))
            // Pile 48 h : 384 km-effort / 8 ⇒ accepté, borné à 6 h dans la matrice.
            val r = success(trail(TrailCourse(384.0)))
            assertEquals(48.0, r.stepValue(StepId.DURATION), 1e-9)
            assertTrue(WarningCode.DURATION_ABOVE_TABLE in r.warnings)
        }

        @Test
        fun `trail without duration nor course`() {
            assertEquals(listOf(InputError.DURATION_MISSING), errors(trail(null)))
        }
    }

    @Nested
    inner class Validation {
        @Test
        fun `RPE outside 1 to 10`() {
            assertEquals(listOf(InputError.RPE_OUT_OF_RANGE), errors(run(60.0, rpe(0))))
            assertEquals(listOf(InputError.RPE_OUT_OF_RANGE), errors(run(60.0, rpe(11))))
            success(run(60.0, rpe(1)))
            success(run(60.0, rpe(10)))
        }

        @Test
        fun `invalid durations`() {
            for (d in listOf(0.0, -10.0, Double.NaN, Double.NEGATIVE_INFINITY)) {
                assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), errors(run(d, rpe(5))), "duration $d")
            }
            for (d in listOf(48.0 * 60.0 + 1.0, Double.POSITIVE_INFINITY)) {
                assertEquals(listOf(InputError.DURATION_TOO_LONG), errors(run(d, rpe(5))), "duration $d")
            }
            success(run(48.0 * 60.0, rpe(5)))
        }

        @Test
        fun `duration is required outside trail`() {
            for (sport in listOf(EnduranceSport.RUNNING, EnduranceSport.CYCLING_WITHOUT_POWER)) {
                assertEquals(
                    listOf(InputError.DURATION_MISSING),
                    errors(calculator.calculate(PerceivedEffortInput(sport, rpe(5))))
                )
                assertEquals(
                    listOf(InputError.COURSE_ESTIMATE_TRAIL_ONLY, InputError.DURATION_MISSING),
                    errors(calculator.calculate(PerceivedEffortInput(sport, rpe(5), course = TrailCourse(10.0))))
                )
            }
        }

        @Test
        fun `all errors are returned together`() {
            val input = PerceivedEffortInput(
                EnduranceSport.TRAIL,
                rpe(12),
                durationMinutes = -1.0,
                course = TrailCourse(-1.0, -1.0, 0.0)
            )
            assertEquals(
                listOf(
                    InputError.RPE_OUT_OF_RANGE,
                    InputError.DURATION_NOT_POSITIVE,
                    InputError.DISTANCE_OUT_OF_RANGE,
                    InputError.ELEVATION_GAIN_OUT_OF_RANGE,
                    InputError.EFFORT_SPEED_OUT_OF_RANGE
                ),
                errors(calculator.calculate(input))
            )
        }

        @Test
        fun `invalid parameters are rejected at construction`() {
            val defaults = PerceivedEffortParameters.DEFAULT_RPE_BY_LEVEL
            assertThrows<IllegalArgumentException> {
                PerceivedEffortParameters(rpeByLevel = defaults - IntensityLevel.RACE)
            }
            assertThrows<IllegalArgumentException> {
                PerceivedEffortParameters(rpeByLevel = defaults + (IntensityLevel.RACE to 11.0))
            }
            assertThrows<IllegalArgumentException> {
                PerceivedEffortParameters(rpeByLevel = defaults + (IntensityLevel.TEMPO to 2.0))
            }
            assertThrows<IllegalArgumentException> { PerceivedEffortParameters(softCapGramsPerHour = 0.0) }
            assertThrows<IllegalArgumentException> { PerceivedEffortParameters(maxDurationMinutes = 0.0) }
            assertThrows<IllegalArgumentException> { PerceivedEffortParameters(elevationGainMetersPerEffortKm = 0.0) }
            assertThrows<IllegalArgumentException> { PerceivedEffortParameters(minEffortSpeedKmPerHour = 0.0) }
            assertThrows<IllegalArgumentException> { PerceivedEffortParameters(maxEffortSpeedKmPerHour = 1.0) }
            assertThrows<IllegalArgumentException> { PerceivedEffortParameters(defaultEffortSpeedKmPerHour = 30.0) }
            assertThrows<IllegalArgumentException> { PerceivedEffortParameters(maxCourseDistanceKm = 0.0) }
            assertThrows<IllegalArgumentException> { PerceivedEffortParameters(maxElevationGainMeters = 0.0) }
            assertThrows<IllegalArgumentException> { RecoveryParameters(minCarbGrams = 0.0) }
            assertThrows<IllegalArgumentException> { RecoveryParameters(minCarbGrams = 40.0) }
            assertThrows<IllegalArgumentException> { RecoveryParameters(maxCarbGrams = Double.POSITIVE_INFINITY) }
            assertThrows<IllegalArgumentException> { RecoveryParameters(withinMinutes = 0.0) }
            assertThrows<IllegalArgumentException> { RecoveryParameters(withinMinutes = Double.NaN) }
        }

        /** BUG-002 / revue M3 : bornes non finies refusées aussi dans `CyclingParameters`. */
        @Test
        fun `non finite cycling parameters are rejected`() {
            val inf = Double.POSITIVE_INFINITY
            val builders = listOf<() -> CyclingParameters>(
                { CyclingParameters(softCapGramsPerHour = inf) },
                { CyclingParameters(kcalPerMechanicalKj = inf) },
                { CyclingParameters(kcalPerGramCarb = inf) },
                { CyclingParameters(defaultVariabilityIndex = inf) },
                { CyclingParameters(maxVariabilityIndex = inf) },
                { CyclingParameters(minFtpWatts = inf) },
                { CyclingParameters(maxFtpWatts = inf) },
                { CyclingParameters(maxIntensityFactor = inf) },
                { CyclingParameters(maxDurationMinutes = inf) },
                { CyclingParameters(maxDurationMinutes = Double.NaN) }
            )
            builders.forEachIndexed { i, build -> assertThrows<IllegalArgumentException>("case $i") { build() } }
            assertThrows<IllegalArgumentException> { PerceivedEffortParameters(minEffortSpeedKmPerHour = inf) }
        }
    }

    @Nested
    inner class CapAndProperties {
        @Test
        fun `soft cap applies with a custom matrix`() {
            val flat150 = IntensityDurationMatrix(
                listOf(MatrixRow(5.0, PiecewiseLinearTable(listOf(Breakpoint(0.0, 150.0), Breakpoint(6.0, 150.0)))))
            )
            val custom = PerceivedEffortCarbCalculator(PerceivedEffortParameters(carbsByDurationAndIntensity = flat150))
            val r = success(custom.calculate(PerceivedEffortInput(EnduranceSport.RUNNING, rpe(5), 120.0)))
            assertEquals(150.0, r.values.rawTargetGramsPerHour, 1e-9)
            assertEquals(90.0, r.values.targetGramsPerHour, 1e-9)
            assertEquals(180.0, r.values.totalGrams, 1e-9)
            assertTrue(r.values.capped)
            assertEquals(listOf(WarningCode.CAPPED_AT_SOFT_CAP), r.warnings)
        }

        /** Monotonie (non décroissante) avec la durée et l'intensité, et cible jamais au-dessus du plafond. */
        @Test
        fun `target is monotonic and bounded`() {
            for (v in 1..10) {
                var previous = -1.0
                for (minutes in 5..600 step 5) {
                    val target = success(run(minutes.toDouble(), rpe(v))).values.targetGramsPerHour
                    assertTrue(target >= previous - 1e-9, "RPE $v at $minutes min: $target < $previous")
                    assertTrue(target in 0.0..90.0)
                    previous = target
                }
            }
            for (minutes in 5..600 step 5) {
                var previous = -1.0
                for (v in 1..10) {
                    val target = success(run(minutes.toDouble(), rpe(v))).values.targetGramsPerHour
                    assertTrue(target >= previous - 1e-9, "$minutes min at RPE $v: $target < $previous")
                    previous = target
                }
            }
        }

        @Test
        fun `same input gives the same result`() {
            val input = PerceivedEffortInput(EnduranceSport.TRAIL, rpe(6), course = TrailCourse(35.0, 1_800.0))
            assertEquals(
                PerceivedEffortCarbCalculator().calculate(input),
                PerceivedEffortCarbCalculator().calculate(input)
            )
        }
    }

    /**
     * CAL-2 CA4 : écart documenté entre le vélo sans capteur (matrice) et CAL-1 (puissance, FTP 210 W) pour un effort
     * équivalent. Correspondance retenue : IF 0,65–0,70 (endurance) ≈ Facile (indice 3), IF 0,75 ≈ RPE 4.
     * Écarts attendus (ticket 004) : −33 % à 1 h 25, −28 % à 2 h, −13 % à 4 h — la méthode sans capteur, qui ignore
     * la puissance absolue, est plus prudente sur les sorties courtes et rejoint CAL-1 sur les longues.
     */
    @Nested
    inner class CyclingWithoutPowerVsCal1 {
        private val withPower = CyclingCarbCalculator()

        private fun cal1(minutes: Double, intensityFactor: Double): Double {
            val r = withPower.calculate(
                CyclingInput(minutes, 210.0, CyclingIntensity.ByIntensityFactor(intensityFactor))
            )
            return (r as EngineResult.Success).value.values.targetGramsPerHour
        }

        private fun noSensor(minutes: Double, intensity: PerceivedIntensity) =
            success(run(minutes, intensity, EnduranceSport.CYCLING_WITHOUT_POWER)).values.targetGramsPerHour

        @Test
        fun `85 min endurance - CAL-1 CA2 case`() {
            val a = cal1(85.0, 0.70)
            val b = noSensor(85.0, level(IntensityLevel.EASY))
            assertEquals(35.06, a, 0.01)
            assertEquals(23.333, b, 1e-3)
            assertEquals(-0.334, (b - a) / a, 0.005)
        }

        @Test
        fun `2 h at IF 0_75 vs RPE 4`() {
            val a = cal1(120.0, 0.75)
            val b = noSensor(120.0, rpe(4))
            assertEquals(55.28, a, 0.01)
            assertEquals(40.0, b, 1e-9)
            assertEquals(-0.276, (b - a) / a, 0.005)
        }

        @Test
        fun `4 h at IF 0_65 vs easy`() {
            val a = cal1(240.0, 0.65)
            val b = noSensor(240.0, level(IntensityLevel.EASY))
            assertEquals(57.43, a, 0.01)
            assertEquals(50.0, b, 1e-9)
            assertEquals(-0.129, (b - a) / a, 0.005)
        }
    }

    /** CAL-3 CA1 : conseil de récupération renvoyé avec le résultat, paramétrable. */
    @Nested
    inner class Recovery {
        @Test
        fun `default recovery advice is returned with every result`() {
            val r = success(run(60.0, rpe(5)))
            assertEquals(24.0, r.recovery.minCarbGrams, 1e-9)
            assertEquals(30.0, r.recovery.maxCarbGrams, 1e-9)
            assertEquals(15.0, r.recovery.withinMinutes, 1e-9)
            val cycling = withPowerResult()
            assertEquals(r.recovery, cycling.recovery)
        }

        @Test
        fun `recovery advice is configurable`() {
            val params = RecoveryParameters(minCarbGrams = 40.0, maxCarbGrams = 60.0, withinMinutes = 30.0)
            val r = success(
                PerceivedEffortCarbCalculator(recoveryParameters = params)
                    .calculate(PerceivedEffortInput(EnduranceSport.RUNNING, rpe(5), 60.0))
            )
            assertEquals(40.0, r.recovery.minCarbGrams, 1e-9)
            assertEquals(60.0, r.recovery.maxCarbGrams, 1e-9)
            assertEquals(30.0, r.recovery.withinMinutes, 1e-9)
            val cycling = CyclingCarbCalculator(recoveryParameters = params)
                .calculate(CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70)))
            assertEquals(r.recovery, (cycling as EngineResult.Success).value.recovery)
        }

        private fun withPowerResult() = (
            CyclingCarbCalculator().calculate(
                CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70))
            ) as EngineResult.Success
            ).value
    }
}
