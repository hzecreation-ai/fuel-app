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
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Règles par sport appliquées par `SessionEngine` (ticket 111, CA4 et CA5) : pour chaque champ de [SportRules], une
 * valeur commune (calcul v7 inchangé) et une valeur non commune **construite dans le test** (aucun sport n'en a avant
 * la natation, 084), qui montre l'effet attendu. Les champs de l'échéancier (intervalle, fenêtres, piste continue) et
 * la source de sudation sont testés dans `SportRulesTest`.
 */
class SessionEngineRulesTest {
    private val running = SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(8), 240.0)
    private val hot = running.copy(
        air = AirConditions(32.0, 60.0),
        athlete = Athlete(sweatProfile = SweatProfile.HEAVY, bodyMassKg = 80.0)
    )

    private fun parameters(rules: SportRules, sport: Sport = Sport.RUNNING) =
        EngineParameters.DEFAULT.copy(sportRules = EngineParameters.DEFAULT.sportRules + (sport to rules))

    private fun success(input: SessionInput, rules: SportRules? = null): SessionResult {
        val engine = rules?.let { SessionEngine(parameters(it, input.sport)) } ?: SessionEngine()
        val result = engine.calculate(input)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }

    /** Sans la partie « paramètres » (qui diffère par construction) : glucides, eau, durée, méthode. */
    private fun SessionResult.figures() = listOf(durationMinutes, carbs, hydration, carbMethod)

    @Test
    fun `explicit common rules, an empty block and the default parameters give the same result`() {
        val default = success(hot)
        val empty = (
            SessionEngine(EngineParameters.DEFAULT.copy(sportRules = emptyMap())).calculate(hot) as
                EngineResult.Success
            ).value
        val explicit = success(hot, SportRules())

        assertEquals(default.figures(), empty.figures())
        assertEquals(default.figures(), explicit.figures())
        listOf(default, empty, explicit).forEach {
            assertEquals(SportRules(), it.rules)
            assertEquals(IntakesDuringEffort.Allowed, it.intakesDuring)
        }
    }

    @Test
    fun `the result carries the rules of its sport`() {
        val rules = SportRules(carbSoftCapGramsPerHour = 70.0)
        assertEquals(rules, success(running, rules).rules)
        assertEquals(SportRules(), success(running.copy(sport = Sport.TRAIL), rules = null).rules)
        // Règle posée sur la course : le trail garde les règles communes.
        val trail = (
            SessionEngine(parameters(rules)).calculate(running.copy(sport = Sport.TRAIL)) as
                EngineResult.Success
            ).value
        assertEquals(SportRules(), trail.rules)
    }

    // --- duringEffort ---------------------------------------------------------------------------------------------

    @Test
    fun `during effort ALWAYS allows intakes`() {
        val result = success(hot, SportRules(duringEffort = DuringEffortPolicy.ALWAYS))
        assertEquals(IntakesDuringEffort.Allowed, result.intakesDuring)
        assertEquals(success(hot).figures(), result.figures())
    }

    @Test
    fun `during effort NEVER sets the targets during the effort to zero and keeps the sweat loss`() {
        val common = success(hot)
        val result = success(hot, SportRules(duringEffort = DuringEffortPolicy.NEVER))

        assertEquals(IntakesDuringEffort.None(NoIntakeReason.SPORT), result.intakesDuring)
        assertNoIntakes(common, result)
    }

    @Test
    fun `during effort WITH_FEED_SUPPORT gives no intake without a declared feed support`() {
        val result = success(hot, SportRules(duringEffort = DuringEffortPolicy.WITH_FEED_SUPPORT))

        assertEquals(IntakesDuringEffort.None(NoIntakeReason.NO_FEED_SUPPORT), result.intakesDuring)
        assertNoIntakes(success(hot), result)
    }

    /**
     * Séance sans prise (ticket 111, rendue cohérente au 084-b, CA2) : cibles à 0, perte sudorale gardée, perte de
     * poids attendue sans eau bue ; plus aucune étape ni aucun avertissement de cible pendant (détail dans
     * `SessionEngineNoIntakeTest`).
     */
    private fun assertNoIntakes(common: SessionResult, result: SessionResult) {
        assertTrue(common.carbs.values.targetGramsPerHour > 0.0)
        assertTrue(common.hydration.values.waterMlPerHour > 0.0)
        assertEquals(CarbValues(0.0, 0.0, 0.0, false), result.carbs.values)
        listOf(StepId.TARGET_PER_HOUR, StepId.TOTAL, StepId.SOFT_CAP).forEach {
            assertEquals(null, result.carbs.step(it), "$it")
        }
        assertEquals(listOf(StepId.DURATION), result.carbs.steps.map { it.id })
        assertEquals(emptyList<WarningCode>(), result.carbs.warnings)
        assertEquals(common.carbs.assumptions, result.carbs.assumptions)
        assertEquals(common.carbs.recovery, result.carbs.recovery)
        assertEquals(null, result.compositionTargets().sessionCarbsSoftCapGramsPerHour)

        val water = result.hydration.values
        assertEquals(0.0, water.waterMlPerHour)
        assertEquals(0.0, water.waterTotalMl)
        assertEquals(0.0, water.sodiumMgPerHour)
        assertEquals(0.0, water.sodiumTotalMg)
        listOf(
            StepId.WATER_FLOOR,
            StepId.WATER_CEILING,
            StepId.WATER_TARGET_PER_HOUR,
            StepId.WATER_TOTAL,
            StepId.SODIUM_TARGET_PER_HOUR,
            StepId.SODIUM_TOTAL
        ).forEach { assertEquals(null, result.hydration.step(it), "$it") }
        // Perte sudorale gardée ; perte de poids attendue sans rien boire : 4 h × S / 80 kg.
        val sweat = common.hydration.values.sweatRateMlPerHour
        assertEquals(sweat, water.sweatRateMlPerHour)
        val loss = sweat * 4.0 / 80_000.0 * 100.0
        assertEquals(loss, water.expectedBodyMassLossPercent, 1e-12)
        assertEquals(loss, result.hydration.step(StepId.EXPECTED_BODY_MASS_LOSS)!!, 1e-12)
        assertTrue(loss > common.hydration.values.expectedBodyMassLossPercent)
        assertEquals(common.hydration.step(StepId.SWEAT_RATE), result.hydration.step(StepId.SWEAT_RATE))
        // Chaleur (estimation de la perte) gardée ; perte au-delà de l'objectif recalculée sans eau bue.
        assertEquals(
            listOf(WarningCode.HEAT_STRESS, WarningCode.EXPECTED_LOSS_ABOVE_TARGET),
            result.hydration.warnings
        )
        assertEquals(common.hydration.assumptions, result.hydration.assumptions)
        assertEquals(common.hydration.conditions, result.hydration.conditions)
        assertEquals(common.durationMinutes, result.durationMinutes)
    }

    // --- minDurationForIntakesMinutes ----------------------------------------------------------------------------

    @Test
    fun `minimum duration for intakes - zero allows every session, otherwise shorter sessions get none`() {
        val short = running.copy(durationMinutes = 60.0)
        assertEquals(
            IntakesDuringEffort.Allowed,
            success(short, SportRules(minDurationForIntakesMinutes = 0.0)).intakesDuring
        )

        val rules = SportRules(minDurationForIntakesMinutes = 90.0)
        val none = success(short, rules)
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.DURATION), none.intakesDuring)
        assertEquals(0.0, none.carbs.values.targetGramsPerHour)
        assertEquals(0.0, none.hydration.values.waterMlPerHour)
        // Ticket 084-b (décision PO du 08/12/2026, Q3) : à la limite, aucune prise ; au-delà, calcul commun.
        val limit = running.copy(durationMinutes = 90.0)
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.DURATION), success(limit, rules).intakesDuring)
        val above = running.copy(durationMinutes = 91.0)
        assertEquals(IntakesDuringEffort.Allowed, success(above, rules).intakesDuring)
        assertEquals(success(above).figures(), success(above, rules).figures())
    }

    @Test
    fun `the minimum duration is compared to the duration estimated from a trail course`() {
        val course = SessionInput(
            Sport.TRAIL,
            SessionIntensity.Perceived.Level(IntensityLevel.EASY),
            course = SessionCourse(distanceKm = 5.0)
        )
        val estimated = success(course).durationMinutes
        assertTrue(estimated < 90.0, "$estimated")
        assertEquals(
            IntakesDuringEffort.None(NoIntakeReason.DURATION),
            success(course, SportRules(minDurationForIntakesMinutes = 90.0)).intakesDuring
        )
        assertEquals(
            IntakesDuringEffort.None(NoIntakeReason.DURATION),
            success(course, SportRules(minDurationForIntakesMinutes = estimated)).intakesDuring
        )
        assertEquals(
            IntakesDuringEffort.Allowed,
            success(course, SportRules(minDurationForIntakesMinutes = estimated - 0.01)).intakesDuring
        )
    }

    @Test
    fun `the sport policy takes precedence over the duration as the reason`() {
        val rules = SportRules(duringEffort = DuringEffortPolicy.NEVER, minDurationForIntakesMinutes = 600.0)
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.SPORT), success(running, rules).intakesDuring)
    }

    // --- carbSoftCapGramsPerHour / trainedGutCarbSoftCapGramsPerHour ---------------------------------------------

    @Test
    fun `a sport carb cap lower than the method cap is the retained cap`() {
        val common = success(running)
        assertTrue(common.carbs.values.rawTargetGramsPerHour > 60.0)
        assertEquals(common.figures(), success(running, SportRules(carbSoftCapGramsPerHour = null)).figures())

        val result = success(running, SportRules(carbSoftCapGramsPerHour = 60.0))

        assertEquals(60.0, result.carbs.step(StepId.SOFT_CAP))
        assertEquals(60.0, result.carbs.values.targetGramsPerHour)
        assertEquals(240.0, result.carbs.values.totalGrams)
        assertTrue(result.carbs.values.capped)
        assertTrue(WarningCode.CAPPED_AT_SOFT_CAP in result.carbs.warnings)
        assertEquals(60.0, result.compositionTargets().sessionCarbsSoftCapGramsPerHour)
        assertEquals(common.hydration, result.hydration)
    }

    @Test
    fun `a sport carb cap above the method cap changes nothing`() {
        assertEquals(
            success(running).figures(),
            success(running, SportRules(carbSoftCapGramsPerHour = 150.0)).figures()
        )
    }

    @Test
    fun `with power, the lower of the duration cap and the sport cap is retained`() {
        val cycling = SessionInput(Sport.CYCLING, SessionIntensity.Power.ByIntensityFactor(0.85, 280.0), 300.0)
        val common = success(cycling)
        assertEquals(90.0, common.carbs.step(StepId.SOFT_CAP))

        assertEquals(
            75.0,
            success(cycling, SportRules(carbSoftCapGramsPerHour = 75.0)).carbs.step(StepId.SOFT_CAP)
        )
        assertEquals(
            90.0,
            success(cycling, SportRules(carbSoftCapGramsPerHour = 100.0)).carbs.step(StepId.SOFT_CAP)
        )
    }

    @Test
    fun `the trained gut sport cap applies only with a trained gut`() {
        val rules = SportRules(carbSoftCapGramsPerHour = 50.0, trainedGutCarbSoftCapGramsPerHour = 70.0)
        val trained = running.copy(athlete = Athlete(trainedGut = true))

        assertEquals(50.0, success(running, rules).carbs.values.targetGramsPerHour)
        assertEquals(70.0, success(trained, rules).carbs.values.targetGramsPerHour)
        // Valeur commune (null) : le plafond du sport vaut aussi pour l'intestin entraîné.
        assertEquals(
            50.0,
            success(trained, SportRules(carbSoftCapGramsPerHour = 50.0)).carbs.values.targetGramsPerHour
        )
    }

    // --- maxWaterMlPerHour --------------------------------------------------------------------------------------

    @Test
    fun `a sport water cap lowers the water ceiling, sodium follows`() {
        val common = success(hot)
        assertTrue(common.hydration.values.waterMlPerHour > 400.0, "${common.hydration.values}")
        assertEquals(common.figures(), success(hot, SportRules(maxWaterMlPerHour = null)).figures())

        val result = success(hot, SportRules(maxWaterMlPerHour = 400.0)).hydration

        assertEquals(400.0, result.step(StepId.WATER_CEILING))
        assertEquals(400.0, result.values.waterMlPerHour)
        assertEquals(1_600.0, result.values.waterTotalMl)
        assertTrue(WarningCode.WATER_CAPPED_AT_MAX in result.warnings)
        assertTrue(result.values.sodiumMgPerHour < common.hydration.values.sodiumMgPerHour)
        assertEquals(common.hydration.values.sweatRateMlPerHour, result.values.sweatRateMlPerHour)
    }

    @Test
    fun `a sport water cap above the existing guardrails changes nothing`() {
        assertEquals(success(hot).figures(), success(hot, SportRules(maxWaterMlPerHour = 5_000.0)).figures())
    }

    @Test
    fun `when the sweat loss limit is the lowest, the sweat warning is kept`() {
        val light = hot.copy(
            air = AirConditions(10.0, 40.0),
            athlete = Athlete(sweatProfile = SweatProfile.LIGHT, bodyMassKg = 50.0)
        )
        val common = success(light).hydration
        val sweatLimit = 0.8 * common.values.sweatRateMlPerHour
        val result = success(light, SportRules(maxWaterMlPerHour = sweatLimit + 1.0)).hydration
        assertEquals(common.values, result.values)
        assertEquals(common.warnings, result.warnings)
    }

    // --- champs sans effet sur les cibles ------------------------------------------------------------------------

    @Test
    fun `schedule rules and continuous hydration do not change the targets`() {
        val rules = SportRules(
            intakeIntervalMinutes = 30.0,
            noCarbFirstMinutes = 45.0,
            noCarbLastMinutes = 5.0,
            continuousHydration = false
        )
        assertEquals(success(hot).figures(), success(hot, rules).figures())
    }
}
