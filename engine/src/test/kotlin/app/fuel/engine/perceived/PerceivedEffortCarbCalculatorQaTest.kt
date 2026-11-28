package app.fuel.engine.perceived

import app.fuel.engine.AssumptionCode
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.PerceivedEffortParameters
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

/**
 * Tests ajoutés par la QA (ticket 004, 25/11/2026) : cas limites, valeurs non finies, trail, plafond, monotonie,
 * récupération pour tous les sports, non-régression du vélo. Identifiants des cas : voir `docs/tests.md`, section
 * « Moteur course/trail (004) ». Matrice et paramètres par défaut sauf mention.
 */
class PerceivedEffortCarbCalculatorQaTest {
    private val calculator = PerceivedEffortCarbCalculator()

    private fun ok(result: EngineResult<PerceivedEffortCarbResult>): PerceivedEffortCarbResult {
        assertTrue(result is EngineResult.Success, "expected success, got $result")
        return (result as EngineResult.Success).value
    }

    private fun ko(result: EngineResult<*>): List<InputError> {
        assertTrue(result is EngineResult.Invalid, "expected invalid, got $result")
        return (result as EngineResult.Invalid).errors
    }

    private fun PerceivedEffortCarbResult.v(id: StepId): Double = requireNotNull(step(id)) { "missing step $id" }

    private fun rpe(v: Int) = PerceivedIntensity.Rpe(v)

    private fun level(l: IntensityLevel) = PerceivedIntensity.Level(l)

    private fun run(
        minutes: Double?,
        intensity: PerceivedIntensity = rpe(5),
        sport: EnduranceSport = EnduranceSport.RUNNING,
        course: TrailCourse? = null,
        calc: PerceivedEffortCarbCalculator = calculator
    ) = calc.calculate(PerceivedEffortInput(sport, intensity, minutes, course))

    private fun trail(course: TrailCourse, minutes: Double? = null, intensity: PerceivedIntensity = rpe(5)) =
        run(minutes, intensity, EnduranceSport.TRAIL, course)

    @Nested
    inner class DurationLimits {
        /** C-L01 : 10 min, Course ⇒ colonne 0–0,5 h = 0 g/h ; 0 g ; aucun avertissement. */
        @Test
        fun `10 min gives zero without warning`() {
            for (i in 1..10) {
                val r = ok(run(10.0, rpe(i)))
                assertEquals(0.0, r.values.targetGramsPerHour, 1e-12)
                assertEquals(0.0, r.values.totalGrams, 1e-12)
                assertFalse(WarningCode.DURATION_ABOVE_TABLE in r.warnings)
            }
        }

        /** C-L02 : 48 h pile, Course ⇒ borné à 6 h (90 g/h) + `DURATION_ABOVE_TABLE` ; 4 320 g. */
        @Test
        fun `exactly 48 h is accepted`() {
            val r = ok(run(48.0 * 60.0, level(IntensityLevel.RACE)))
            assertEquals(48.0, r.v(StepId.DURATION), 1e-12)
            assertEquals(90.0, r.values.targetGramsPerHour, 1e-9)
            assertEquals(4320.0, r.values.totalGrams, 1e-9)
            assertFalse(r.values.capped)
            assertEquals(listOf(WarningCode.DURATION_ABOVE_TABLE), r.warnings)
        }

        /** C-L03 : 48 h + ε (plus petit double au-dessus, et + 1 s) ⇒ `DURATION_TOO_LONG`. */
        @Test
        fun `48 h plus epsilon is rejected`() {
            for (m in listOf(Math.nextUp(2880.0), 2880.0 + 1.0 / 60.0)) {
                assertEquals(listOf(InputError.DURATION_TOO_LONG), ko(run(m)), "minutes=$m")
            }
        }

        /** C-L04 : durée infime 0,001 min ⇒ résultat fini, 0 g/h. */
        @Test
        fun `tiny duration is finite`() {
            val r = ok(run(0.001, rpe(10)))
            assertEquals(0.0, r.values.totalGrams, 1e-12)
            assertTrue(r.steps.all { it.value.isFinite() })
        }

        /** C-L05 : 0 et −0,0 refusés (`DURATION_NOT_POSITIVE`). */
        @Test
        fun `zero and negative zero are rejected`() {
            for (m in listOf(0.0, -0.0, -1.0)) {
                assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), ko(run(m)), "minutes=$m")
            }
        }
    }

    @Nested
    inner class IntensityLimits {
        /** C-L06 : RPE 1 ⇒ ligne indice 2 (Très facile), `INTENSITY_BELOW_TABLE` ; 2 h ⇒ 20 g/h. */
        @Test
        fun `RPE 1 is clamped to the lowest row`() {
            val r = ok(run(120.0, rpe(1)))
            assertEquals(1.0, r.v(StepId.INTENSITY_INDEX), 1e-12)
            assertEquals(20.0, r.values.targetGramsPerHour, 1e-9)
            assertEquals(listOf(WarningCode.INTENSITY_BELOW_TABLE), r.warnings)
        }

        /** C-L07 : RPE 10 ⇒ ligne indice 8 (Course), `INTENSITY_ABOVE_TABLE` ; 2 h ⇒ 60 g/h ; 120 g. */
        @Test
        fun `RPE 10 is clamped to the highest row`() {
            val r = ok(run(120.0, rpe(10)))
            assertEquals(60.0, r.values.targetGramsPerHour, 1e-9)
            assertEquals(120.0, r.values.totalGrams, 1e-9)
            assertEquals(listOf(WarningCode.INTENSITY_ABOVE_TABLE), r.warnings)
        }

        /** C-L08 : RPE 0 et 11 refusés ; RPE 2 et 8 (lignes extrêmes) sans avertissement. */
        @Test
        fun `RPE bounds`() {
            for (v in listOf(0, 11, -1, Int.MAX_VALUE, Int.MIN_VALUE)) {
                assertEquals(listOf(InputError.RPE_OUT_OF_RANGE), ko(run(60.0, rpe(v))), "rpe=$v")
            }
            for (v in listOf(2, 8)) assertTrue(ok(run(120.0, rpe(v))).warnings.isEmpty())
        }

        /**
         * C-L09 : RPE non entier. La saisie RPE est un `Int` (impossible par le type) ; un indice non entier n'existe
         * que via une correspondance de niveaux personnalisée : Tempo = 4,5, 2 h ⇒ 35 + 0,75 × (45 − 35) = 42,5 g/h.
         */
        @Test
        fun `non integer index through custom level mapping`() {
            val params = PerceivedEffortParameters(
                rpeByLevel = PerceivedEffortParameters.DEFAULT_RPE_BY_LEVEL + (IntensityLevel.TEMPO to 4.5)
            )
            val r = ok(run(120.0, level(IntensityLevel.TEMPO), calc = PerceivedEffortCarbCalculator(params)))
            assertEquals(4.5, r.v(StepId.INTENSITY_INDEX), 1e-12)
            assertEquals(42.5, r.values.targetGramsPerHour, 1e-9)
        }

        /** C-L10 : un RPE NaN ou hors 1–10 dans la correspondance personnalisée est refusé à la construction. */
        @Test
        fun `non finite level mapping is rejected`() {
            for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY, 0.5, 10.5)) {
                assertThrows<IllegalArgumentException> {
                    PerceivedEffortParameters(
                        rpeByLevel = PerceivedEffortParameters.DEFAULT_RPE_BY_LEVEL + (IntensityLevel.RACE to bad)
                    )
                }
            }
        }
    }

    @Nested
    inner class TrailLimits {
        /** C-T05 : D+ = 0 ⇒ km-effort = km ; 16 km à 8 km-effort/h ⇒ 2 h ; Tempo ⇒ 45 g/h ; 90 g. */
        @Test
        fun `zero elevation gain`() {
            val r = ok(trail(TrailCourse(16.0, 0.0), intensity = level(IntensityLevel.TEMPO)))
            assertEquals(16.0, r.v(StepId.EFFORT_DISTANCE), 1e-12)
            assertEquals(2.0, r.v(StepId.ESTIMATED_DURATION), 1e-12)
            assertEquals(45.0, r.values.targetGramsPerHour, 1e-9)
            assertEquals(90.0, r.values.totalGrams, 1e-9)
        }

        /** C-T06 : D+ maximal 30 000 m accepté (100 km à 10 km-effort/h ⇒ 40 h) ; 30 000,1 m refusé. */
        @Test
        fun `huge elevation gain`() {
            val r = ok(trail(TrailCourse(100.0, 30_000.0, 10.0)))
            assertEquals(400.0, r.v(StepId.EFFORT_DISTANCE), 1e-9)
            assertEquals(40.0, r.v(StepId.DURATION), 1e-9)
            assertTrue(WarningCode.DURATION_ABOVE_TABLE in r.warnings)
            assertEquals(
                listOf(InputError.ELEVATION_GAIN_OUT_OF_RANGE),
                ko(trail(TrailCourse(100.0, 30_000.1, 10.0)))
            )
        }

        /** C-T07 : D+ maximal à la vitesse par défaut ⇒ 50 h estimées > 48 h ⇒ `DURATION_TOO_LONG`. */
        @Test
        fun `huge elevation gain at default speed exceeds the limit`() {
            assertEquals(listOf(InputError.DURATION_TOO_LONG), ko(trail(TrailCourse(100.0, 30_000.0))))
        }

        /** C-T08 : estimation à 48 h pile (384 km, D+ 0) acceptée ; 384,01 km refusé. */
        @Test
        fun `estimated duration at the limit`() {
            assertEquals(48.0, ok(trail(TrailCourse(384.0))).v(StepId.DURATION), 1e-12)
            assertEquals(listOf(InputError.DURATION_TOO_LONG), ko(trail(TrailCourse(384.01))))
        }

        /** C-T09 : distance 0 (ou négative) refusée, même avec du D+. */
        @Test
        fun `zero distance is rejected`() {
            for (d in listOf(0.0, -0.0, -5.0)) {
                assertEquals(listOf(InputError.DISTANCE_OUT_OF_RANGE), ko(trail(TrailCourse(d, 1000.0))), "d=$d")
            }
        }

        /** C-T10 : distance 500 km et vitesses 1 / 25 km-effort/h acceptées (bornes) ; au-delà, refusées. */
        @Test
        fun `course bounds`() {
            assertTrue(trail(TrailCourse(500.0, 0.0, 25.0)) is EngineResult.Success)
            assertTrue(trail(TrailCourse(10.0, 0.0, 1.0)) is EngineResult.Success)
            assertEquals(listOf(InputError.DISTANCE_OUT_OF_RANGE), ko(trail(TrailCourse(500.001, 0.0, 25.0))))
            assertEquals(listOf(InputError.EFFORT_SPEED_OUT_OF_RANGE), ko(trail(TrailCourse(10.0, 0.0, 0.999))))
            assertEquals(listOf(InputError.EFFORT_SPEED_OUT_OF_RANGE), ko(trail(TrailCourse(10.0, 0.0, 25.001))))
        }

        /**
         * C-T11 : trail avec durée saisie ET parcours : la durée prime ; aucune étape d'estimation ; hypothèse
         * `ENTERED_DURATION_TAKES_PRECEDENCE` ; résultat identique à la course sur la même durée.
         */
        @Test
        fun `entered duration and course`() {
            val r = ok(trail(TrailCourse(22.0, 2000.0), minutes = 240.0, intensity = level(IntensityLevel.EASY)))
            assertEquals(4.0, r.v(StepId.DURATION), 1e-12)
            assertNull(r.step(StepId.ESTIMATED_DURATION))
            assertNull(r.step(StepId.EFFORT_DISTANCE))
            assertTrue(AssumptionCode.ENTERED_DURATION_TAKES_PRECEDENCE in r.assumptions)
            assertFalse(AssumptionCode.DURATION_ESTIMATED_FROM_COURSE in r.assumptions)
            assertFalse(AssumptionCode.DEFAULT_EFFORT_SPEED in r.assumptions)
            val running = ok(run(240.0, level(IntensityLevel.EASY)))
            assertEquals(running.values, r.values)
        }

        /** C-T12 : durée saisie + parcours dont l'estimation dépasserait 48 h : accepté, la durée prime. */
        @Test
        fun `entered duration wins over an over-long estimate`() {
            val r = ok(trail(TrailCourse(500.0, 30_000.0), minutes = 600.0))
            assertEquals(10.0, r.v(StepId.DURATION), 1e-12)
        }

        /** C-T13 : durée saisie + parcours invalide ⇒ erreurs du parcours quand même (hypothèse 5 du ticket). */
        @Test
        fun `entered duration with invalid course still reports course errors`() {
            assertEquals(
                listOf(InputError.DISTANCE_OUT_OF_RANGE),
                ko(trail(TrailCourse(0.0), minutes = 120.0))
            )
        }
    }

    /** C-I01… : NaN et ±∞ sur chaque champ numérique ⇒ erreur typée, jamais de résultat non fini. */
    @Nested
    inner class NonFinite {
        private val bad = listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)

        @Test
        fun `duration`() {
            for (sport in EnduranceSport.entries) {
                assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), ko(run(Double.NaN, sport = sport)))
                assertEquals(listOf(InputError.DURATION_TOO_LONG), ko(run(Double.POSITIVE_INFINITY, sport = sport)))
                assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), ko(run(Double.NEGATIVE_INFINITY, sport = sport)))
            }
        }

        @Test
        fun `distance`() {
            for (x in bad) {
                assertEquals(listOf(InputError.DISTANCE_OUT_OF_RANGE), ko(trail(TrailCourse(x, 100.0))), "x=$x")
                assertEquals(
                    listOf(InputError.DISTANCE_OUT_OF_RANGE),
                    ko(trail(TrailCourse(x, 100.0), minutes = 60.0)),
                    "x=$x with duration"
                )
            }
        }

        @Test
        fun `elevation gain`() {
            for (x in bad) {
                assertEquals(listOf(InputError.ELEVATION_GAIN_OUT_OF_RANGE), ko(trail(TrailCourse(10.0, x))), "x=$x")
            }
        }

        @Test
        fun `effort speed`() {
            for (x in bad) {
                assertEquals(
                    listOf(InputError.EFFORT_SPEED_OUT_OF_RANGE),
                    ko(trail(TrailCourse(10.0, 100.0, x))),
                    "x=$x"
                )
            }
        }

        @Test
        fun `all course fields non finite at once`() {
            val errors = ko(trail(TrailCourse(Double.NaN, Double.NaN, Double.NaN), minutes = Double.NaN))
            assertEquals(
                setOf(
                    InputError.DURATION_NOT_POSITIVE,
                    InputError.DISTANCE_OUT_OF_RANGE,
                    InputError.ELEVATION_GAIN_OUT_OF_RANGE,
                    InputError.EFFORT_SPEED_OUT_OF_RANGE
                ),
                errors.toSet()
            )
        }

        /**
         * C-I06 — BUG-002 : un paramètre de borne à +∞ (accepté par `PerceivedEffortParameters.init`, contrairement à
         * `RecoveryParameters` qui exige des valeurs finies) désactive le garde-fou : durée +∞ acceptée ⇒ total +∞.
         */
        @Test
        fun `infinite parameter bounds are rejected`() {
            assertThrows<IllegalArgumentException> {
                PerceivedEffortParameters(maxDurationMinutes = Double.POSITIVE_INFINITY)
            }
            assertThrows<IllegalArgumentException> {
                PerceivedEffortParameters(softCapGramsPerHour = Double.POSITIVE_INFINITY)
            }
            assertThrows<IllegalArgumentException> {
                PerceivedEffortParameters(elevationGainMetersPerEffortKm = Double.POSITIVE_INFINITY)
            }
            assertThrows<IllegalArgumentException> {
                PerceivedEffortParameters(maxCourseDistanceKm = Double.POSITIVE_INFINITY)
            }
            assertThrows<IllegalArgumentException> {
                PerceivedEffortParameters(maxElevationGainMeters = Double.POSITIVE_INFINITY)
            }
            assertThrows<IllegalArgumentException> {
                PerceivedEffortParameters(maxEffortSpeedKmPerHour = Double.POSITIVE_INFINITY)
            }
        }
    }

    @Nested
    inner class Sports {
        /** C-S01 : vélo sans capteur = même matrice que la course ; parcours refusé ; durée obligatoire. */
        @Test
        fun `cycling without power`() {
            val bike = ok(run(150.0, rpe(6), EnduranceSport.CYCLING_WITHOUT_POWER))
            assertEquals(55.0, bike.values.targetGramsPerHour, 1e-9)
            assertEquals(EnduranceSport.CYCLING_WITHOUT_POWER, bike.sport)
            assertEquals(ok(run(150.0, rpe(6))).values, bike.values)
            assertEquals(
                listOf(InputError.COURSE_ESTIMATE_TRAIL_ONLY),
                ko(run(150.0, rpe(6), EnduranceSport.CYCLING_WITHOUT_POWER, TrailCourse(40.0, 500.0)))
            )
            assertEquals(
                listOf(InputError.DURATION_MISSING),
                ko(run(null, rpe(6), EnduranceSport.CYCLING_WITHOUT_POWER))
            )
        }

        /** C-S02 : course avec parcours sans durée ⇒ `COURSE_ESTIMATE_TRAIL_ONLY` + `DURATION_MISSING`. */
        @Test
        fun `running with course and no duration`() {
            assertEquals(
                setOf(InputError.COURSE_ESTIMATE_TRAIL_ONLY, InputError.DURATION_MISSING),
                ko(run(null, sport = EnduranceSport.RUNNING, course = TrailCourse(10.0))).toSet()
            )
        }
    }

    @Nested
    inner class SoftCap {
        /** C-P01 : matrice par défaut ⇒ jamais `capped` (maximum 90 = plafond, non signalé). */
        @Test
        fun `default matrix never exceeds the cap`() {
            for (i in 1..10) {
                for (m in listOf(60.0, 300.0, 360.0, 2880.0)) {
                    val r = ok(run(m, rpe(i)))
                    assertTrue(r.values.targetGramsPerHour <= 90.0 + 1e-9)
                    assertFalse(r.values.capped, "rpe=$i minutes=$m")
                    assertFalse(WarningCode.CAPPED_AT_SOFT_CAP in r.warnings)
                }
            }
        }

        /** C-P02 : plafond abaissé à 50 g/h ⇒ 5 h Course : brut 90, cible 50 `capped` ; total 250 g. */
        @Test
        fun `lowered cap applies`() {
            val calc = PerceivedEffortCarbCalculator(PerceivedEffortParameters(softCapGramsPerHour = 50.0))
            val r = ok(run(300.0, level(IntensityLevel.RACE), calc = calc))
            assertEquals(90.0, r.values.rawTargetGramsPerHour, 1e-9)
            assertEquals(50.0, r.values.targetGramsPerHour, 1e-9)
            assertEquals(250.0, r.values.totalGrams, 1e-9)
            assertTrue(r.values.capped)
            assertTrue(WarningCode.CAPPED_AT_SOFT_CAP in r.warnings)
        }
    }

    @Nested
    inner class Monotonicity {
        private val minutes = (1..2880 step 7).map { it.toDouble() } + 2880.0

        /** C-M01 : à durée fixe, cible non décroissante de RPE 1 à 10 et entre les 5 niveaux. */
        @Test
        fun `non-decreasing with intensity`() {
            for (m in minutes) {
                val byRpe = (1..10).map { ok(run(m, rpe(it))).values.targetGramsPerHour }
                assertTrue(byRpe.zipWithNext().all { (a, b) -> b >= a - 1e-9 }, "minutes=$m $byRpe")
                val byLevel = IntensityLevel.entries.map { ok(run(m, level(it))).values.targetGramsPerHour }
                assertTrue(byLevel.zipWithNext().all { (a, b) -> b >= a - 1e-9 }, "minutes=$m $byLevel")
            }
        }

        /** C-M02 : à intensité fixe, cible (g/h) et total non décroissants avec la durée, de 1 min à 48 h. */
        @Test
        fun `non-decreasing with duration`() {
            for (i in 1..10) {
                val results = minutes.map { ok(run(it, rpe(i))).values }
                assertTrue(
                    results.zipWithNext().all { (a, b) -> b.targetGramsPerHour >= a.targetGramsPerHour - 1e-9 },
                    "rpe=$i target"
                )
                assertTrue(
                    results.zipWithNext().all { (a, b) -> b.totalGrams >= a.totalGrams - 1e-9 },
                    "rpe=$i total"
                )
                assertTrue(results.all { it.totalGrams.isFinite() && it.totalGrams >= 0.0 })
            }
        }

        /** C-M03 : trail estimé — total non décroissant avec la distance et avec le D+, non croissant avec la vitesse. */
        @Test
        fun `trail estimate monotonicity`() {
            val byDistance = (1..60).map { ok(trail(TrailCourse(it * 5.0, 1000.0))).values.totalGrams }
            assertTrue(byDistance.zipWithNext().all { (a, b) -> b >= a - 1e-9 })
            val byGain = (0..30).map { ok(trail(TrailCourse(30.0, it * 500.0))).values.totalGrams }
            assertTrue(byGain.zipWithNext().all { (a, b) -> b >= a - 1e-9 })
            val bySpeed = (2..25).map { ok(trail(TrailCourse(30.0, 1500.0, it.toDouble()))).values.totalGrams }
            assertTrue(bySpeed.zipWithNext().all { (a, b) -> b <= a + 1e-9 })
        }
    }

    @Nested
    inner class RecoveryForAllSports {
        /** C-C01 : conseil 24–30 g / 15 min présent pour course, trail (saisi ou estimé), vélo sans et avec capteur. */
        @Test
        fun `recovery advice is present for every sport`() {
            val results = listOf(
                ok(run(60.0, sport = EnduranceSport.RUNNING)),
                ok(run(60.0, sport = EnduranceSport.TRAIL)),
                ok(trail(TrailCourse(22.0, 2000.0))),
                ok(run(60.0, sport = EnduranceSport.CYCLING_WITHOUT_POWER)),
                ok(run(10.0, rpe(1))) // 0 g/h pendant l'effort : conseil quand même renvoyé
            )
            for (r in results) {
                assertEquals(24.0, r.recovery.minCarbGrams, 1e-12)
                assertEquals(30.0, r.recovery.maxCarbGrams, 1e-12)
                assertEquals(15.0, r.recovery.withinMinutes, 1e-12)
            }
            val bike = CyclingCarbCalculator().calculate(
                CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70))
            )
            assertEquals(results.first().recovery, (bike as EngineResult.Success).value.recovery)
        }

        /** C-C02 : des paramètres de récupération invalides sont refusés à la construction. */
        @Test
        fun `invalid recovery parameters`() {
            val bad = listOf(
                { RecoveryParameters(minCarbGrams = 0.0) },
                { RecoveryParameters(minCarbGrams = 40.0, maxCarbGrams = 30.0) },
                { RecoveryParameters(maxCarbGrams = Double.POSITIVE_INFINITY) },
                { RecoveryParameters(withinMinutes = Double.NaN) },
                { RecoveryParameters(minCarbGrams = Double.NaN) }
            )
            for (make in bad) assertThrows<IllegalArgumentException> { make() }
        }
    }

    @Nested
    inner class NonRegression {
        /** C-NR1 = V-R01 : vélo avec puissance 85 min, IF 0,70, FTP 210 W ⇒ 35,06 g/h ; 49,67 g ; inchangé. */
        @Test
        fun `cycling CAL-1 CA2 is unchanged`() {
            val r = CyclingCarbCalculator().calculate(
                CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70))
            )
            val v = (r as EngineResult.Success).value
            assertEquals(35.06, v.values.targetGramsPerHour, 0.005)
            assertEquals(49.67, v.values.totalGrams, 0.005)
            assertTrue(v.warnings.isEmpty())
            assertEquals(EngineParameters.DEFAULT.cycling, v.parameters)
        }

        /** C-RP1 : même entrée trail estimée, deux instances ⇒ résultats égaux. */
        @Test
        fun `reproducible`() {
            val input = PerceivedEffortInput(
                EnduranceSport.TRAIL,
                PerceivedIntensity.Level(IntensityLevel.TEMPO),
                null,
                TrailCourse(42.0, 2500.0)
            )
            assertEquals(
                PerceivedEffortCarbCalculator().calculate(input),
                PerceivedEffortCarbCalculator().calculate(input)
            )
        }
    }
}
