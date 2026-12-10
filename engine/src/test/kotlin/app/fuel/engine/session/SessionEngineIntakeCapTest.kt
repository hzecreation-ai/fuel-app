package app.fuel.engine.session

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.Sport
import app.fuel.engine.SportRules
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterVenue
import app.fuel.engine.schedule.IntakeScheduler
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Plafond par prise en natation (ticket 119, moteur v9 ; CA2 à CA4), par `SessionEngine` avec `EngineParameters.DEFAULT`
 * (règles livrées). Valeurs de référence de la fiche : 70 kg, eau libre avec ravitaillement, intervalle du sport
 * (30 min) ; « avant » = moteur v8 (`docs/tests.md` § 133.3).
 */
class SessionEngineIntakeCapTest {
    private val engine = SessionEngine(EngineParameters.DEFAULT)

    private fun fed(
        minutes: Double,
        level: IntensityLevel,
        water: Double? = 22.0,
        trainedGut: Boolean = false,
        engine: SessionEngine = this.engine
    ): SessionResult {
        val input = SessionInput(
            Sport.SWIMMING,
            SessionIntensity.Perceived.Level(level),
            minutes,
            athlete = Athlete(bodyMassKg = 70.0, trainedGut = trainedGut),
            water = WaterConditions(WaterVenue.OPEN_WATER, water),
            feedSupport = true
        )
        val result = engine.calculate(input)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }

    private fun carbSteps(result: SessionResult) = result.carbs.steps.map { it.id }

    private fun waterSteps(result: SessionResult) = result.hydration.steps.map { it.id }

    // --- CA2 : un seul arrêt (1 h 31 à 1 h 44) ------------------------------------------------------------------

    @Test
    fun `1 h 35 race at 22 degrees - one stop, 60 g and 300 mL instead of 75 g and 380 mL`() {
        val r = fed(95.0, IntensityLevel.RACE)
        assertEquals(60.0, r.carbs.values.totalGrams, 1e-9)
        assertEquals(60.0 / (95.0 / 60.0), r.carbs.values.targetGramsPerHour, 1e-9)
        assertEquals(300.0, r.hydration.values.waterTotalMl, 1e-9)
        assertEquals(1.0, r.carbs.step(StepId.INTAKE_STOPS))
        assertEquals(60.0, r.carbs.step(StepId.MAX_CARBS_PER_INTAKE))
        assertEquals(1.0, r.hydration.step(StepId.INTAKE_STOPS))
        assertEquals(300.0, r.hydration.step(StepId.MAX_WATER_PER_INTAKE))
        assertTrue(WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE in r.carbs.warnings)
        assertTrue(WarningCode.WATER_LIMITED_BY_INTAKE_SIZE in r.hydration.warnings)
        // Avant : 75,2 g (matrice, sous le plafond de 60 g/h × 1,58 h = 95 g) ; la cible brute et `capped` ne bougent pas.
        assertEquals(75.2, r.carbs.step(StepId.MATRIX_TARGET_PER_HOUR)!! * 95.0 / 60.0, 0.05)
        assertFalse(r.carbs.values.capped)
    }

    @Test
    fun `1 h 44 race at 30 degrees - 60 g and 300 mL instead of 90 g and 520 mL`() {
        val r = fed(104.0, IntensityLevel.RACE, water = 30.0)
        assertEquals(60.0, r.carbs.values.totalGrams, 1e-9)
        assertEquals(300.0, r.hydration.values.waterTotalMl, 1e-9)
        assertTrue(WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE in r.carbs.warnings)
        assertTrue(WarningCode.WATER_LIMITED_BY_INTAKE_SIZE in r.hydration.warnings)
    }

    @Test
    fun `1 h 31 tempo at 22 degrees - carbs unchanged, water limited`() {
        val r = fed(91.0, IntensityLevel.TEMPO)
        assertEquals(53.6, r.carbs.values.totalGrams, 0.05)
        assertFalse(WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE in r.carbs.warnings)
        assertEquals(300.0, r.hydration.values.waterTotalMl, 1e-9)
        assertTrue(WarningCode.WATER_LIMITED_BY_INTAKE_SIZE in r.hydration.warnings)
    }

    @Test
    fun `sodium and the expected loss follow the reduced water`() {
        val capped = fed(95.0, IntensityLevel.RACE)
        val uncapped = fed(95.0, IntensityLevel.RACE, engine = SessionEngine(withoutPerIntakeCap()))
        assertEquals(380.0, uncapped.hydration.values.waterTotalMl, 0.5)
        val concentration = capped.hydration.step(StepId.SWEAT_SODIUM_CONCENTRATION)!!
        // Sodium nécessaire = eau retenue × concentration (puis garde-fous existants : ici relevé au plancher de 200 mg/h).
        assertEquals(
            capped.hydration.values.waterMlPerHour * concentration / 1_000.0,
            capped.hydration.step(StepId.SODIUM_NEEDED_PER_HOUR)!!,
            1e-9
        )
        assertTrue(capped.hydration.values.sodiumTotalMg <= uncapped.hydration.values.sodiumTotalMg)
        val sweat = capped.hydration.values.sweatRateMlPerHour
        val hours = 95.0 / 60.0
        assertEquals(
            (sweat - capped.hydration.values.waterMlPerHour) * hours / 70_000.0 * 100.0,
            capped.hydration.values.expectedBodyMassLossPercent,
            1e-9
        )
        assertTrue(
            capped.hydration.values.expectedBodyMassLossPercent > uncapped.hydration.values.expectedBodyMassLossPercent
        )
    }

    @Test
    fun `steps come in the engine order, between the soft cap and the target`() {
        val r = fed(95.0, IntensityLevel.RACE)
        val carbs = carbSteps(r)
        assertEquals(
            listOf(StepId.SOFT_CAP, StepId.INTAKE_STOPS, StepId.MAX_CARBS_PER_INTAKE, StepId.CARBS_INTAKE_CAP_PER_HOUR),
            carbs.subList(carbs.indexOf(StepId.SOFT_CAP), carbs.indexOf(StepId.TARGET_PER_HOUR))
        )
        val water = waterSteps(r)
        assertEquals(
            listOf(
                StepId.WATER_CEILING,
                StepId.INTAKE_STOPS,
                StepId.MAX_WATER_PER_INTAKE,
                StepId.WATER_INTAKE_CAP_PER_HOUR
            ),
            water.subList(water.indexOf(StepId.WATER_CEILING), water.indexOf(StepId.WATER_TARGET_PER_HOUR))
        )
        assertEquals(StepUnit.COUNT, r.carbs.steps.first { it.id == StepId.INTAKE_STOPS }.unit)
        assertEquals(StepUnit.GRAMS, r.carbs.steps.first { it.id == StepId.MAX_CARBS_PER_INTAKE }.unit)
        assertEquals(StepUnit.MILLILITERS, r.hydration.steps.first { it.id == StepId.MAX_WATER_PER_INTAKE }.unit)
        // Total et cible : étapes recalculées avec la cible retenue.
        assertEquals(r.carbs.values.targetGramsPerHour, r.carbs.step(StepId.TARGET_PER_HOUR))
        assertEquals(r.carbs.values.totalGrams, r.carbs.step(StepId.TOTAL))
        assertEquals(60.0 * 1 / (95.0 / 60.0), r.carbs.step(StepId.CARBS_INTAKE_CAP_PER_HOUR)!!, 1e-9)
        assertEquals(300.0 * 1 / (95.0 / 60.0), r.hydration.step(StepId.WATER_INTAKE_CAP_PER_HOUR)!!, 1e-9)
    }

    // --- CA3 : plusieurs arrêts ----------------------------------------------------------------------------------

    @Test
    fun `2 h 10 race at 30 degrees - two stops, 120 g and 600 mL instead of 130 g and 650 mL`() {
        val r = fed(130.0, IntensityLevel.RACE, water = 30.0)
        assertEquals(2.0, r.carbs.step(StepId.INTAKE_STOPS))
        assertEquals(120.0, r.carbs.values.totalGrams, 1e-9)
        assertEquals(600.0, r.hydration.values.waterTotalMl, 1e-9)
    }

    @Test
    fun `2 h 10 threshold at 22 degrees - unchanged, steps present, no warning`() {
        val r = fed(130.0, IntensityLevel.THRESHOLD)
        assertEquals(115.6, r.carbs.values.totalGrams, 0.05)
        assertEquals(520.0, r.hydration.values.waterTotalMl, 0.5)
        assertEquals(2.0, r.carbs.step(StepId.INTAKE_STOPS))
        assertEquals(2.0, r.hydration.step(StepId.INTAKE_STOPS))
        assertFalse(WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE in r.carbs.warnings)
        assertFalse(WarningCode.WATER_LIMITED_BY_INTAKE_SIZE in r.hydration.warnings)
        // Sans plafond par prise (paramètres v8), mêmes valeurs exactes.
        val v8 = fed(130.0, IntensityLevel.THRESHOLD, engine = SessionEngine(withoutPerIntakeCap()))
        assertEquals(v8.carbs.values, r.carbs.values)
        assertEquals(v8.hydration.values, r.hydration.values)
    }

    @Test
    fun `1 h 45 has two stops, and 3 h race with a trained gut four stops and at most 240 g`() {
        assertEquals(2.0, fed(105.0, IntensityLevel.RACE).carbs.step(StepId.INTAKE_STOPS))
        val r = fed(180.0, IntensityLevel.RACE, trainedGut = true)
        assertEquals(4.0, r.carbs.step(StepId.INTAKE_STOPS))
        assertTrue(r.carbs.values.totalGrams <= 240.0 + 1e-9, "${r.carbs.values.totalGrams}")
    }

    /** Contre-épreuve 6 : les arrêts se comptent à l'intervalle du sport, pas à la préférence du profil (20 min). */
    @Test
    fun `stops are counted at the sport interval, not at a profile preference`() {
        val parameters = EngineParameters.DEFAULT
        // À 20 min, 1 h 35 aurait 2 arrêts (60 et 80 min) et aucune réduction.
        val at20 = IntakeScheduler(parameters.scheduleFor(Sport.SWIMMING)).carbSlots(95.0, 20.0)
        assertEquals(listOf(60.0, 80.0), at20)
        assertEquals(30.0, parameters.intervalFor(Sport.SWIMMING, profilePreferenceMinutes = 20.0))
        assertEquals(1.0, fed(95.0, IntensityLevel.RACE).carbs.step(StepId.INTAKE_STOPS))
    }

    // --- CA4 : invariant et 0 arrêt ------------------------------------------------------------------------------

    @Test
    fun `swimming with intakes always has at least one stop from 91 to 2 880 min`() {
        val rules = EngineParameters.DEFAULT.rulesFor(Sport.SWIMMING)
        val none = (91..2_880).filter { minutes ->
            (engine.intakeStops(Sport.SWIMMING, rules, minutes.toDouble()) ?: 0) <
                1
        }
        assertEquals(emptyList<Int>(), none)
    }

    @Test
    fun `with test parameters giving no stop, targets during are 0 with both warnings and no exception`() {
        // Fenêtre de test : rien avant 120 min, 30 min avant la fin ⇒ aucun arrêt à 1 h 35.
        val swimming = EngineParameters.DEFAULT.rulesFor(Sport.SWIMMING).copy(noCarbFirstMinutes = 120.0)
        val parameters = EngineParameters.DEFAULT.copy(
            sportRules = EngineParameters.DEFAULT.sportRules + (Sport.SWIMMING to swimming)
        )
        val r = fed(95.0, IntensityLevel.RACE, engine = SessionEngine(parameters))
        assertEquals(IntakesDuringEffort.Allowed, r.intakesDuring)
        assertEquals(0.0, r.carbs.step(StepId.INTAKE_STOPS))
        assertEquals(0.0, r.carbs.values.targetGramsPerHour)
        assertEquals(0.0, r.carbs.values.totalGrams)
        assertEquals(0.0, r.hydration.values.waterMlPerHour)
        assertEquals(0.0, r.hydration.values.waterTotalMl)
        assertEquals(0.0, r.hydration.values.sodiumMgPerHour)
        assertTrue(WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE in r.carbs.warnings)
        assertTrue(WarningCode.WATER_LIMITED_BY_INTAKE_SIZE in r.hydration.warnings)
        assertTrue(r.hydration.values.expectedBodyMassLossPercent.isFinite())
    }

    // --- CA8 : rien d'autre ne change ----------------------------------------------------------------------------

    @Test
    fun `no per-intake step or warning without intakes, nor on land`() {
        val noFeed = engine.calculate(
            SessionInput(
                Sport.SWIMMING,
                SessionIntensity.Perceived.Level(IntensityLevel.RACE),
                95.0,
                water = WaterConditions(WaterVenue.OPEN_WATER, 22.0)
            )
        ) as EngineResult.Success
        val short = fed(90.0, IntensityLevel.RACE)
        val run = engine.calculate(
            SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Level(IntensityLevel.RACE), 95.0)
        ) as EngineResult.Success
        for (r in listOf(noFeed.value, short, run.value)) {
            for (id in listOf(StepId.INTAKE_STOPS, StepId.MAX_CARBS_PER_INTAKE, StepId.CARBS_INTAKE_CAP_PER_HOUR)) {
                assertNull(r.carbs.step(id), "$id")
            }
            for (id in listOf(StepId.INTAKE_STOPS, StepId.MAX_WATER_PER_INTAKE, StepId.WATER_INTAKE_CAP_PER_HOUR)) {
                assertNull(r.hydration.step(id), "$id")
            }
            assertFalse(WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE in r.carbs.warnings)
            assertFalse(WarningCode.WATER_LIMITED_BY_INTAKE_SIZE in r.hydration.warnings)
        }
        // Sports à terre : échéancier effectif sans seuil d'alerte.
        listOf(Sport.CYCLING, Sport.RUNNING, Sport.TRAIL).forEach {
            assertEquals(ScheduleParameters(), EngineParameters.DEFAULT.scheduleFor(it))
            assertEquals(SportRules(), EngineParameters.DEFAULT.rulesFor(it))
        }
    }

    /** Paramètres v9 sans plafond par prise en natation (règles du moteur v8). */
    private fun withoutPerIntakeCap(): EngineParameters {
        val swimming = EngineParameters.DEFAULT.rulesFor(Sport.SWIMMING)
            .copy(maxCarbsPerIntakeGrams = null, maxWaterPerIntakeMl = null)
        return EngineParameters.DEFAULT.copy(
            sportRules = EngineParameters.DEFAULT.sportRules + (Sport.SWIMMING to swimming)
        )
    }
}
