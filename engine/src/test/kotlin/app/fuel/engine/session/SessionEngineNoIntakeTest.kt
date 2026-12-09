package app.fuel.engine.session

import app.fuel.engine.DuringEffortPolicy
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SportRules
import app.fuel.engine.StepId
import app.fuel.engine.SweatProfile
import app.fuel.engine.WarningCode
import app.fuel.engine.cycling.CarbValues
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Séance sans prise pendant l'effort cohérente (ticket 084-b, CA2 ; note technique (b) de la fiche 084) : le résultat
 * ne contient plus rien qui décrive une cible pendant l'effort. Règles non communes **construites dans le test**
 * (aucun sport n'en a avant la natation, 084-c), pour les trois raisons `SPORT`, `DURATION` et `NO_FEED_SUPPORT`.
 */
class SessionEngineNoIntakeTest {
    private val running = SessionInput(
        Sport.RUNNING,
        SessionIntensity.Perceived.Rpe(8),
        240.0,
        air = AirConditions(32.0, 60.0),
        athlete = Athlete(sweatProfile = SweatProfile.HEAVY, bodyMassKg = 80.0)
    )

    private fun success(input: SessionInput, rules: SportRules? = null): SessionResult {
        val parameters = rules?.let {
            EngineParameters.DEFAULT.copy(sportRules = EngineParameters.DEFAULT.sportRules + (input.sport to it))
        } ?: EngineParameters.DEFAULT
        val result = SessionEngine(parameters).calculate(input)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }

    /** Étapes de l'eau gardées à terre, dans l'ordre du calcul (liste fixée au 084-b). */
    private val airSweatSteps = listOf(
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
        StepId.EXPECTED_BODY_MASS_LOSS
    )

    /** Contrôles communs aux trois raisons. */
    private fun assertNothingDuring(common: SessionResult, result: SessionResult) {
        // Valeurs : cibles, totaux et cible brute à 0, non plafonné.
        assertEquals(CarbValues(0.0, 0.0, 0.0, false), result.carbs.values)
        val water = result.hydration.values
        assertEquals(
            listOf(0.0, 0.0, 0.0, 0.0),
            listOf(water.waterMlPerHour, water.waterTotalMl, water.sodiumMgPerHour, water.sodiumTotalMg)
        )
        assertEquals(common.hydration.values.sweatRateMlPerHour, water.sweatRateMlPerHour)
        // Glucides : aucun avertissement (tous décrivent la cible), étapes de durée seulement.
        assertEquals(emptyList<WarningCode>(), result.carbs.warnings)
        assertTrue(result.carbs.steps.all { noIntakeScope(it.id) == NoIntakeScope.DURATION }, "${result.carbs.steps}")
        assertEquals(common.carbs.assumptions, result.carbs.assumptions)
        assertEquals(common.carbs.recovery, result.carbs.recovery)
        // Eau : aucune étape de cible, de plancher, de plafond ni de sodium.
        assertTrue(result.hydration.steps.none { noIntakeScope(it.id) == NoIntakeScope.DURING_TARGET })
        assertTrue(result.hydration.warnings.none { noIntakeScope(it) == NoIntakeScope.DURING_TARGET })
        // Composition : cibles à 0 et aucun plafond de séance.
        val targets = result.compositionTargets()
        assertEquals(0.0, targets.carbsGramsPerHour)
        assertNull(targets.sessionCarbsSoftCapGramsPerHour)
        assertEquals(0.0, targets.hydration!!.values.waterMlPerHour)
        assertEquals(common.durationMinutes / 60.0, targets.durationHours)
    }

    @Test
    fun `None SPORT - the result describes no target during the effort`() {
        val common = success(running)
        // Le calcul commun a bien des cibles, un plafond et des avertissements de cible.
        assertTrue(common.carbs.values.targetGramsPerHour > 0.0)
        assertTrue(common.carbs.step(StepId.SOFT_CAP) != null)
        assertTrue(common.hydration.step(StepId.WATER_FLOOR) != null)

        val result = success(running, SportRules(duringEffort = DuringEffortPolicy.NEVER))

        assertEquals(IntakesDuringEffort.None(NoIntakeReason.SPORT), result.intakesDuring)
        assertNothingDuring(common, result)
        assertEquals(listOf(StepId.DURATION), result.carbs.steps.map { it.id })
        assertEquals(airSweatSteps, result.hydration.steps.map { it.id })
        // Étapes gardées : mêmes valeurs ; perte attendue recalculée sans eau bue (4 h × S / 80 kg).
        airSweatSteps.dropLast(1).forEach { assertEquals(common.hydration.step(it), result.hydration.step(it), "$it") }
        val loss = common.hydration.values.sweatRateMlPerHour * 4.0 / 80_000.0 * 100.0
        assertEquals(loss, result.hydration.step(StepId.EXPECTED_BODY_MASS_LOSS)!!, 1e-12)
        assertEquals(loss, result.hydration.values.expectedBodyMassLossPercent, 1e-12)
        assertEquals(listOf(WarningCode.HEAT_STRESS, WarningCode.EXPECTED_LOSS_ABOVE_TARGET), result.hydration.warnings)
    }

    @Test
    fun `None DURATION - durations estimated from a trail course are kept`() {
        val trail = SessionInput(
            Sport.TRAIL,
            SessionIntensity.Perceived.Level(IntensityLevel.TEMPO),
            course = SessionCourse(distanceKm = 12.0, elevationGainMeters = 600.0)
        )
        val common = success(trail)
        val result = success(trail, SportRules(minDurationForIntakesMinutes = 600.0))

        assertEquals(IntakesDuringEffort.None(NoIntakeReason.DURATION), result.intakesDuring)
        assertNothingDuring(common, result)
        assertEquals(
            listOf(
                StepId.COURSE_DISTANCE,
                StepId.COURSE_ELEVATION_GAIN,
                StepId.EFFORT_DISTANCE,
                StepId.EFFORT_SPEED,
                StepId.ESTIMATED_DURATION
            ),
            result.carbs.steps.map { it.id }.filter { it != StepId.DURATION }
        )
        assertEquals(common.carbs.step(StepId.ESTIMATED_DURATION), result.carbs.step(StepId.ESTIMATED_DURATION))
        assertEquals(common.durationMinutes, result.durationMinutes)
    }

    @Test
    fun `None NO_FEED_SUPPORT - with power, the power chain and the carb warnings are removed`() {
        // IF 1,3 : au-delà des tables des glucides (1,05) et de l'indice de transpiration (1,2).
        val cycling = SessionInput(
            Sport.CYCLING,
            SessionIntensity.Power.ByIntensityFactor(1.3, ftpWatts = 250.0),
            durationMinutes = 120.0
        )
        val common = success(cycling)
        assertTrue(WarningCode.INTENSITY_ABOVE_TABLE in common.carbs.warnings)
        assertTrue(WarningCode.INTENSITY_ABOVE_TABLE in common.hydration.warnings)

        val result = success(cycling, SportRules(duringEffort = DuringEffortPolicy.WITH_FEED_SUPPORT))

        assertEquals(IntakesDuringEffort.None(NoIntakeReason.NO_FEED_SUPPORT), result.intakesDuring)
        assertNothingDuring(common, result)
        assertEquals(listOf(StepId.DURATION), result.carbs.steps.map { it.id })
        // Dans le calcul de l'eau, l'IF hors table décrit la perte sudorale : gardé.
        assertTrue(WarningCode.INTENSITY_ABOVE_TABLE in result.hydration.warnings)
        assertEquals(common.hydration.step(StepId.INTENSITY_INDEX), result.hydration.step(StepId.INTENSITY_INDEX))
        assertEquals(common.carbMethod, result.carbMethod)
    }

    @Test
    fun `warnings of the sweat loss estimate are kept in order, warnings of the targets are removed`() {
        // 45 °C (hors table, chaleur), 150 kg (facteur borné), profil fort et RPE 10 (perte plafonnée à 3 000 mL/h).
        val extreme = running.copy(
            intensity = SessionIntensity.Perceived.Rpe(10),
            air = AirConditions(45.0, 90.0),
            athlete = Athlete(sweatProfile = SweatProfile.HEAVY, bodyMassKg = 150.0)
        )
        val common = success(extreme)
        assertEquals(
            listOf(
                WarningCode.HEAT_STRESS,
                WarningCode.TEMPERATURE_OUTSIDE_TABLE,
                WarningCode.BODY_MASS_FACTOR_BOUNDED,
                WarningCode.SWEAT_LOSS_CAPPED,
                WarningCode.WATER_CAPPED_AT_MAX,
                WarningCode.EXPECTED_LOSS_ABOVE_TARGET
            ),
            common.hydration.warnings
        )

        val result = success(extreme, SportRules(duringEffort = DuringEffortPolicy.NEVER))

        assertEquals(
            listOf(
                WarningCode.HEAT_STRESS,
                WarningCode.TEMPERATURE_OUTSIDE_TABLE,
                WarningCode.BODY_MASS_FACTOR_BOUNDED,
                WarningCode.SWEAT_LOSS_CAPPED,
                WarningCode.EXPECTED_LOSS_ABOVE_TARGET
            ),
            result.hydration.warnings
        )
        assertEquals(emptyList<WarningCode>(), result.carbs.warnings)
    }

    @Test
    fun `the expected loss warning is recalculated on the loss without water drunk`() {
        // 2 h à 20 °C, profil moyen, 70 kg : l'eau conseillée garde la perte sous 2 % ; sans boire, elle la dépasse.
        val moderate = SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(7), 120.0)
        val common = success(moderate)
        assertTrue(WarningCode.EXPECTED_LOSS_ABOVE_TARGET !in common.hydration.warnings, "${common.hydration}")
        val none = success(moderate, SportRules(duringEffort = DuringEffortPolicy.NEVER))
        assertTrue(none.hydration.values.expectedBodyMassLossPercent > 2.0)
        assertEquals(listOf(WarningCode.EXPECTED_LOSS_ABOVE_TARGET), none.hydration.warnings)

        // 30 min au frais, profil léger : même sans boire, la perte reste sous 2 % ; plancher d'eau limité par la
        // perte (avertissement de cible) retiré.
        val short = SessionInput(
            Sport.RUNNING,
            SessionIntensity.Perceived.Rpe(3),
            30.0,
            air = AirConditions(10.0, 40.0),
            athlete = Athlete(sweatProfile = SweatProfile.LIGHT)
        )
        val shortCommon = success(short)
        assertTrue(WarningCode.WATER_LIMITED_BY_SWEAT_LOSS in shortCommon.hydration.warnings)
        val shortNone = success(short, SportRules(duringEffort = DuringEffortPolicy.NEVER))
        assertTrue(shortNone.hydration.values.expectedBodyMassLossPercent < 2.0)
        assertEquals(emptyList<WarningCode>(), shortNone.hydration.warnings)
    }

    @Test
    fun `the exact lists of steps and warnings removed from a session without intakes`() {
        val removedSteps = StepId.entries.filter { noIntakeScope(it) == NoIntakeScope.DURING_TARGET }
        assertEquals(
            listOf(
                StepId.NORMALIZED_POWER,
                StepId.INTENSITY_FACTOR,
                StepId.VARIABILITY_INDEX,
                StepId.AVERAGE_POWER,
                StepId.WORK_PER_HOUR,
                StepId.WORK_PER_HOUR_FROM_PLANNED_WORK,
                StepId.ENERGY_PER_HOUR,
                StepId.CARB_SHARE,
                StepId.CARBS_OXIDIZED_PER_HOUR,
                StepId.REPLACEMENT_FACTOR,
                StepId.RAW_TARGET_PER_HOUR,
                StepId.SOFT_CAP,
                // Ticket 119 (moteur v9) : plafond par prise, retiré d'une séance sans prise.
                StepId.INTAKE_STOPS,
                StepId.MAX_CARBS_PER_INTAKE,
                StepId.CARBS_INTAKE_CAP_PER_HOUR,
                StepId.TARGET_PER_HOUR,
                StepId.TOTAL,
                StepId.MATRIX_TARGET_PER_HOUR,
                StepId.ALLOWED_FLUID_DEFICIT,
                StepId.WATER_NEEDED_PER_HOUR,
                StepId.WATER_FLOOR,
                StepId.WATER_CEILING,
                StepId.MAX_WATER_PER_INTAKE,
                StepId.WATER_INTAKE_CAP_PER_HOUR,
                StepId.WATER_TARGET_PER_HOUR,
                StepId.WATER_TOTAL,
                StepId.SWEAT_SODIUM_CONCENTRATION,
                StepId.SODIUM_NEEDED_PER_HOUR,
                StepId.SODIUM_FLOOR,
                StepId.SODIUM_TARGET_PER_HOUR,
                StepId.SODIUM_TOTAL
            ),
            removedSteps
        )
        assertEquals(
            listOf(StepId.EXPECTED_BODY_MASS_LOSS),
            StepId.entries.filter { noIntakeScope(it) == NoIntakeScope.EXPECTED_LOSS }
        )
        assertEquals(
            listOf(
                StepId.DURATION,
                StepId.COURSE_DISTANCE,
                StepId.COURSE_ELEVATION_GAIN,
                StepId.EFFORT_DISTANCE,
                StepId.EFFORT_SPEED,
                StepId.ESTIMATED_DURATION
            ),
            StepId.entries.filter { noIntakeScope(it) == NoIntakeScope.DURATION }
        )
        assertEquals(
            listOf(
                WarningCode.INTENSITY_BELOW_TABLE,
                WarningCode.INTENSITY_ABOVE_TABLE,
                WarningCode.HEAT_STRESS,
                WarningCode.TEMPERATURE_OUTSIDE_TABLE,
                WarningCode.BODY_MASS_FACTOR_BOUNDED,
                WarningCode.SWEAT_LOSS_CAPPED,
                // Ticket 084-c : avertissement « eau chaude », gardé même sans prise (Q11).
                WarningCode.WARM_WATER
            ),
            WarningCode.entries.filter { noIntakeScope(it) == NoIntakeScope.SWEAT_LOSS }
        )
        assertEquals(
            listOf(WarningCode.EXPECTED_LOSS_ABOVE_TARGET),
            WarningCode.entries.filter { noIntakeScope(it) == NoIntakeScope.EXPECTED_LOSS }
        )
        // Aucun avertissement n'est une « durée ».
        assertTrue(WarningCode.entries.none { noIntakeScope(it) == NoIntakeScope.DURATION })
    }

    @Test
    fun `with intakes allowed, nothing is removed`() {
        val result = success(running, SportRules(duringEffort = DuringEffortPolicy.ALWAYS))
        assertEquals(success(running).carbs, result.carbs)
        assertEquals(success(running).hydration, result.hydration)
    }
}
