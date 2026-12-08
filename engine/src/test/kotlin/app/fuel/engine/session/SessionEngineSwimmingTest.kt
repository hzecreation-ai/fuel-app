package app.fuel.engine.session

import app.fuel.engine.AssumptionCode
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterVenue
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.recovery.RecoveryAdvice
import app.fuel.engine.schedule.IntakeScheduler
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Règles de la natation (ticket 084-c, CA2 à CA5 ; CA3 à CA12 et CA19 du 084), par `SessionEngine` avec
 * `EngineParameters.DEFAULT` : aucune règle construite dans le test, ce sont les règles livrées.
 */
class SessionEngineSwimmingTest {
    private val engine = SessionEngine(EngineParameters.DEFAULT)

    private fun swim(
        minutes: Double,
        venue: WaterVenue = WaterVenue.OPEN_WATER,
        feedSupport: Boolean = false,
        level: IntensityLevel = IntensityLevel.TEMPO,
        temperature: Double? = null,
        wetsuit: Boolean = false,
        trainedGut: Boolean = false
    ) = SessionInput(
        Sport.SWIMMING,
        SessionIntensity.Perceived.Level(level),
        minutes,
        athlete = Athlete(trainedGut = trainedGut),
        water = WaterConditions(venue, temperature, wetsuit),
        feedSupport = feedSupport
    )

    private fun pool(minutes: Double) = swim(minutes, venue = WaterVenue.POOL)

    private fun fed(minutes: Double, level: IntensityLevel = IntensityLevel.TEMPO, trainedGut: Boolean = false) =
        swim(minutes, feedSupport = true, level = level, trainedGut = trainedGut)

    private fun success(input: SessionInput): SessionResult {
        val result = engine.calculate(input)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }

    /** Rien pendant : 0 g, 0 mL, 0 mg, aucune étape de cible (glucides, eau, sodium). */
    private fun assertNothingDuring(result: SessionResult, reason: NoIntakeReason) {
        assertEquals(IntakesDuringEffort.None(reason), result.intakesDuring)
        assertEquals(0.0, result.carbs.values.targetGramsPerHour)
        assertEquals(0.0, result.carbs.values.totalGrams)
        assertEquals(0.0, result.hydration.values.waterMlPerHour)
        assertEquals(0.0, result.hydration.values.waterTotalMl)
        assertEquals(0.0, result.hydration.values.sodiumMgPerHour)
        assertEquals(0.0, result.hydration.values.sodiumTotalMg)
        val targetSteps = listOf(
            StepId.SOFT_CAP,
            StepId.TARGET_PER_HOUR,
            StepId.WATER_FLOOR,
            StepId.WATER_TARGET_PER_HOUR,
            StepId.SODIUM_TARGET_PER_HOUR
        )
        targetSteps.forEach {
            assertNull(result.carbs.step(it), "$it")
            assertNull(result.hydration.step(it), "$it")
        }
    }

    // --- Piscine (CA3 à CA5 du 084) ---------------------------------------------------------------------------

    @Test
    fun `a 60 minute pool session has nothing during, advice before and after`() {
        val result = success(pool(60.0))
        assertNothingDuring(result, NoIntakeReason.NO_FEED_SUPPORT)
        assertEquals(listOf(BeforeAdvice.CARB_MEAL, BeforeAdvice.WATER_GLASS), result.advice.before)
        assertNull(result.advice.snack)
        assertEquals(listOf(AfterAdvice.DRINK_TO_THIRST, AfterAdvice.USUAL_MEAL), result.advice.after)
        assertEquals(emptyList<AdviceWarning>(), result.advice.warnings)
    }

    @Test
    fun `a 2 hour pool session has nothing during and a snack in the hour before`() {
        val result = success(pool(120.0))
        assertNothingDuring(result, NoIntakeReason.NO_FEED_SUPPORT)
        assertEquals(
            listOf(BeforeAdvice.CARB_MEAL, BeforeAdvice.WATER_GLASS, BeforeAdvice.CARB_SNACK),
            result.advice.before
        )
        assertEquals(CarbSnackAdvice(30.0, 60.0, 60.0), result.advice.snack)
    }

    /** CA5 du 084 : en piscine, rien pendant quelle que soit la durée ; jamais de message « accompagnateur » (Q8). */
    @Test
    fun `a pool session never has intakes nor the escort message`() {
        for (minutes in listOf(1.0, 30.0, 91.0, 180.0, 240.0, 600.0)) {
            val result = success(pool(minutes))
            assertNothingDuring(result, NoIntakeReason.NO_FEED_SUPPORT)
            assertEquals(emptyList<AdviceWarning>(), result.advice.warnings, "$minutes")
        }
    }

    /** Q9 : la récupération CAL-3 est rendue aussi après la natation. */
    @Test
    fun `the CAL-3 recovery advice is given after a pool session`() {
        assertEquals(RecoveryAdvice(24.0, 30.0, 15.0), success(pool(60.0)).carbs.recovery)
    }

    // --- Eau libre sans ravitaillement (CA6 du 084) -------------------------------------------------------------

    @Test
    fun `open water without feed support has nothing during and the escort message strictly beyond 2 hours`() {
        val expected = mapOf(60.0 to false, 120.0 to false, 121.0 to true, 240.0 to true)
        for ((minutes, escort) in expected) {
            val result = success(swim(minutes))
            assertNothingDuring(result, NoIntakeReason.NO_FEED_SUPPORT)
            assertEquals(
                if (escort) listOf(AdviceWarning.ESCORT_WITHOUT_FEED_SUPPORT) else emptyList(),
                result.advice.warnings,
                "$minutes"
            )
        }
    }

    // --- Eau libre avec ravitaillement (CA7 à CA9 du 084) ---------------------------------------------------------

    @Test
    fun `with a feed support, intakes only strictly beyond 90 minutes`() {
        assertNothingDuring(success(fed(89.0)), NoIntakeReason.DURATION)
        assertNothingDuring(success(fed(90.0)), NoIntakeReason.DURATION)
        val beyond = success(fed(91.0))
        assertEquals(IntakesDuringEffort.Allowed, beyond.intakesDuring)
        assertTrue(beyond.carbs.values.targetGramsPerHour > 0.0)
        // Jamais de message « accompagnateur » avec un ravitaillement déclaré.
        assertEquals(emptyList<AdviceWarning>(), success(fed(240.0)).advice.warnings)
    }

    @Test
    fun `at 2 hours the matrix target applies under the 60 g cap`() {
        val result = success(fed(120.0))
        assertEquals(45.0, result.carbs.values.targetGramsPerHour, 1e-9)
        assertEquals(60.0, result.carbs.step(StepId.SOFT_CAP))
    }

    /** Q4 : à 2 h 30 pile, 60 g/h même avec l'intestin entraîné ; au-delà, 90 g/h. */
    @Test
    fun `the trained gut cap of 90 g applies only beyond 2 hours 30`() {
        val atBound = success(fed(150.0, IntensityLevel.RACE, trainedGut = true))
        assertEquals(60.0, atBound.carbs.step(StepId.SOFT_CAP))
        assertEquals(60.0, atBound.carbs.values.targetGramsPerHour)
        assertTrue(atBound.carbs.values.capped)
        assertTrue(WarningCode.CAPPED_AT_SOFT_CAP in atBound.carbs.warnings)

        val beyond = success(fed(151.0, IntensityLevel.RACE, trainedGut = true))
        assertEquals(90.0, beyond.carbs.step(StepId.SOFT_CAP))
        assertEquals(70.0 + 10.0 / 30.0, beyond.carbs.values.targetGramsPerHour, 1e-9)
        assertFalse(beyond.carbs.values.capped)
    }

    /** Q5 : pas de plancher de 30 g/h ; la matrice telle quelle (Très facile à 1 h 45 : 17,5 g/h). */
    @Test
    fun `a very easy 1 hour 45 session keeps the matrix target without a floor`() {
        val result = success(fed(105.0, IntensityLevel.VERY_EASY))
        assertEquals(17.5, result.carbs.values.targetGramsPerHour, 1e-9)
    }

    /** CA9 du 084 : 3 h, ≤ 60 g/h sans intestin entraîné, ≤ 90 g/h avec ; eau ≤ 400 mL/h et ≤ perte estimée. */
    @Test
    fun `a 3 hour open water session with a feed support`() {
        val usual = success(fed(180.0, IntensityLevel.RACE))
        assertEquals(60.0, usual.carbs.values.targetGramsPerHour)
        val trained = success(fed(180.0, IntensityLevel.RACE, trainedGut = true))
        assertEquals(80.0, trained.carbs.values.targetGramsPerHour, 1e-9)
        assertEquals(90.0, trained.carbs.step(StepId.SOFT_CAP))

        for (result in listOf(usual, trained)) {
            val values = result.hydration.values
            assertTrue(values.waterMlPerHour <= 400.0)
            assertTrue(values.waterMlPerHour <= values.sweatRateMlPerHour)
            // Sodium : règle existante appliquée à ce volume, plancher effectif min(200, eau × concentration max).
            val floor = minOf(200.0, values.waterMlPerHour * 1.3)
            assertEquals(floor, result.hydration.step(StepId.SODIUM_FLOOR)!!, 1e-9)
            assertEquals(maxOf(values.waterMlPerHour * 0.85, floor), values.sodiumMgPerHour, 1e-9)
        }
        // Eau par défaut (sans température) : 300 mL/h de perte, eau limitée à 80 % de la perte.
        assertEquals(240.0, usual.hydration.values.waterMlPerHour, 1e-9)
    }

    @Test
    fun `water during is capped at 400 mL per hour in warm water`() {
        val result = success(swim(240.0, feedSupport = true, temperature = 30.0))
        assertEquals(800.0, result.hydration.values.sweatRateMlPerHour)
        assertEquals(400.0, result.hydration.values.waterMlPerHour)
        assertEquals(400.0, result.hydration.step(StepId.WATER_CEILING))
        assertTrue(WarningCode.WATER_CAPPED_AT_MAX in result.hydration.warnings)
    }

    // --- Conseils avant (Q8) ----------------------------------------------------------------------------------

    @Test
    fun `the snack before is given from 75 minutes included, in the pool and in open water`() {
        for (input in listOf(::pool, { m: Double -> swim(m) }, { m: Double -> fed(m) })) {
            assertNull(success(input(74.0)).advice.snack)
            assertEquals(CarbSnackAdvice(30.0, 60.0, 60.0), success(input(75.0)).advice.snack)
            assertTrue(BeforeAdvice.CARB_SNACK in success(input(75.0)).advice.before)
            assertFalse(BeforeAdvice.CARB_SNACK in success(input(74.0)).advice.before)
        }
    }

    /** Vélo, course, trail : aucun conseil (règles communes). */
    @Test
    fun `land sports have no advice`() {
        for (sport in Sport.entries.filter { it.waterVenues.isEmpty() }) {
            val result = success(SessionInput(sport, SessionIntensity.Perceived.Rpe(5), 240.0))
            assertEquals(SessionAdvice.NONE, result.advice)
        }
    }

    // --- Eau chaude (Q11, CA21 du 084) ------------------------------------------------------------------------

    @Test
    fun `the warm water warning is strictly above 28 degrees, or 24 degrees with a wetsuit, even without intakes`() {
        fun warned(temperature: Double, wetsuit: Boolean) = WarningCode.WARM_WATER in
            success(pool(60.0).copy(water = WaterConditions(WaterVenue.POOL, temperature, wetsuit)))
                .hydration.warnings
        assertFalse(warned(28.0, wetsuit = false))
        assertTrue(warned(28.1, wetsuit = false))
        assertFalse(warned(24.0, wetsuit = true))
        assertTrue(warned(24.1, wetsuit = true))
        assertFalse(warned(26.0, wetsuit = false))
        // Distinct de la chaleur de l'air, jamais émise dans l'eau.
        val warm = success(swim(60.0, temperature = 30.0).copy(air = AirConditions(40.0, 90.0)))
        assertTrue(WarningCode.WARM_WATER in warm.hydration.warnings)
        assertFalse(WarningCode.HEAT_STRESS in warm.hydration.warnings)
        // Sans température saisie, même avec la combinaison : pas d'avertissement.
        assertFalse(WarningCode.WARM_WATER in success(swim(60.0, wetsuit = true)).hydration.warnings)
    }

    // --- Sudation dans l'eau (CA11, CA12 du 084) --------------------------------------------------------------

    @Test
    fun `the water sweat table is read with the shipped rules`() {
        fun sweat(temperature: Double?, wetsuit: Boolean = false) =
            success(swim(60.0, temperature = temperature, wetsuit = wetsuit)).hydration.values.sweatRateMlPerHour
        assertEquals(200.0, sweat(15.0))
        assertEquals(300.0, sweat(21.0))
        assertEquals(500.0, sweat(26.0))
        assertEquals(800.0, sweat(30.0))
        assertEquals(500.0, sweat(22.0, wetsuit = true))
        assertEquals(300.0, sweat(null))
        assertEquals(300.0, sweat(null, wetsuit = true))
        val byDefault = success(swim(60.0))
        assertTrue(AssumptionCode.DEFAULT_WATER_TEMPERATURE in byDefault.hydration.assumptions)
        assertTrue(AssumptionCode.REFERENCE_BODY_MASS in byDefault.hydration.assumptions)
        val weighed = success(swim(60.0).copy(athlete = Athlete(bodyMassKg = 60.0)))
        assertTrue(AssumptionCode.BODY_MASS_USED_IN_WATER in weighed.hydration.assumptions)
        assertFalse(AssumptionCode.BODY_MASS_USED in weighed.hydration.assumptions)
    }

    // --- Contrôles liés au catalogue (CA2) --------------------------------------------------------------------

    @Test
    fun `catalogue checks refuse inconsistent water entries, after the other errors`() {
        fun errors(input: SessionInput) = (engine.calculate(input) as EngineResult.Invalid).errors
        val noWater = swim(60.0).copy(water = null)
        assertEquals(listOf(InputError.WATER_VENUE_INVALID), errors(noWater))
        assertEquals(listOf(InputError.FEED_SUPPORT_NOT_ALLOWED), errors(pool(120.0).copy(feedSupport = true)))
        val land = SessionInput(Sport.TRAIL, SessionIntensity.Perceived.Rpe(5), 90.0)
        assertEquals(listOf(InputError.FEED_SUPPORT_NOT_ALLOWED), errors(land.copy(feedSupport = true)))
        assertEquals(
            listOf(InputError.WATER_CONDITIONS_NOT_ALLOWED, InputError.FEED_SUPPORT_NOT_ALLOWED),
            errors(land.copy(water = WaterConditions(WaterVenue.OPEN_WATER), feedSupport = true))
        )
        // Ordre de la fusion (BUG-013) : glucides, eau et sodium, puis catalogue ; sans doublon.
        val cumulated = noWater.copy(
            intensity = SessionIntensity.Perceived.Rpe(11),
            athlete = Athlete(bodyMassKg = 10.0),
            feedSupport = true
        )
        assertEquals(
            listOf(
                InputError.RPE_OUT_OF_RANGE,
                InputError.BODY_MASS_OUT_OF_RANGE,
                InputError.WATER_VENUE_INVALID,
                InputError.FEED_SUPPORT_NOT_ALLOWED
            ),
            errors(cumulated)
        )
        assertEquals(
            listOf(InputError.WATER_TEMPERATURE_OUT_OF_RANGE),
            errors(swim(60.0, temperature = 41.0))
        )
    }

    // --- Échéancier (CA3 bis, CA5) ----------------------------------------------------------------------------

    /** Intervalle 30 min, première prise entre 45 et 60 min, eau plate et sel compris (rien à 30 min). */
    @Test
    fun `the swimming schedule places every intake from 60 minutes, plain water included`() {
        val schedule = EngineParameters.DEFAULT.scheduleFor(Sport.SWIMMING)
        val gel = FuelItem("gel", carbsGrams = 25.0)
        val water = FuelItem("water", carbsGrams = 0.0, waterMl = 250.0)
        val salt = FuelItem("salt", carbsGrams = 0.0, sodiumMg = 200.0)
        val lines = listOf(PlanLine(gel, 4.0), PlanLine(water, 4.0), PlanLine(salt, 2.0))

        val result = IntakeScheduler(schedule).schedule(lines, 180.0) as EngineResult.Success
        val intakes = result.value.intakes
        assertEquals(30.0, result.value.intervalMinutes)
        assertEquals(listOf(60.0, 90.0, 120.0, 150.0), intakes.map { it.atMinutes })
        assertTrue(intakes.first().atMinutes in 45.0..60.0)
        assertTrue(intakes.all { intake -> intake.portions.any { it.item == water } })
        assertEquals(emptyList<PlanLine>(), result.value.unplaced)
        // Vélo : l'eau plate garde tous les créneaux (10 min de fenêtre des glucides seulement).
        val cycling = IntakeScheduler(EngineParameters.DEFAULT.scheduleFor(Sport.CYCLING)).schedule(lines, 180.0)
        assertEquals(20.0, (cycling as EngineResult.Success).value.intakes.first().atMinutes)
    }

    /** CA3 ter : intervalle modifiable de 20 à 45 min seulement. */
    @Test
    fun `the swimming interval can be changed from 20 to 45 minutes only`() {
        val scheduler = IntakeScheduler(EngineParameters.DEFAULT.scheduleFor(Sport.SWIMMING))
        val lines = listOf(PlanLine(FuelItem("gel", carbsGrams = 25.0), 2.0))
        for (interval in listOf(20.0, 45.0)) {
            assertTrue(
                scheduler.schedule(lines, 180.0, intervalMinutes = interval) is EngineResult.Success,
                "$interval"
            )
        }
        for (interval in listOf(19.0, 46.0)) {
            assertEquals(
                EngineResult.Invalid(listOf(InputError.INTERVAL_OUT_OF_RANGE)),
                scheduler.schedule(lines, 180.0, intervalMinutes = interval),
                "$interval"
            )
        }
    }
}
