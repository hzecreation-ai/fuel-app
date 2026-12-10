package app.fuel.engine.multisport

import app.fuel.engine.CalcStep
import app.fuel.engine.EngineParameters
import app.fuel.engine.IntensityLevel
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit
import app.fuel.engine.SweatProfile
import app.fuel.engine.WarningCode
import app.fuel.engine.multisport.MultisportFixtures.FULL
import app.fuel.engine.multisport.MultisportFixtures.HALF
import app.fuel.engine.multisport.MultisportFixtures.PRESETS
import app.fuel.engine.multisport.MultisportFixtures.STANDARD
import app.fuel.engine.multisport.MultisportFixtures.alone
import app.fuel.engine.multisport.MultisportFixtures.success
import app.fuel.engine.multisport.MultisportFixtures.triathlon
import app.fuel.engine.session.AirConditions
import app.fuel.engine.session.Athlete
import app.fuel.engine.session.SessionResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Marge d'eau de 2 % partagée sur tout le triathlon (ticket 124, moteur v12 ; décision du porteur du 10/12/2026, revue
 * du PO du ticket 123, § 2) : 2 % du poids − perte de la natation − perte des transitions, le reste réparti entre vélo
 * et course au prorata de leur sueur estimée ; garde-fous de l'eau inchangés ; plafond de la course du triathlon
 * appliqué après le partage. Paramètres livrés (`EngineParameters.DEFAULT`) sauf mention.
 */
class MultisportSharedFluidMarginTest {
    private val delta = 1e-9
    private val athlete = Athlete(bodyMassKg = 70.0)
    private val hot = AirConditions(temperatureCelsius = 30.0, relativeHumidityPercent = 60.0)

    private fun MultisportFixtures.Preset.input(air: AirConditions, who: Athlete = athlete) =
        triathlon(swim, t1, bike, t2, run, bikeIf, athlete = who, air = air)

    private fun sweatMl(result: SessionResult): Double =
        result.hydration.values.sweatRateMlPerHour * result.durationMinutes / 60.0

    private fun SessionResult.water() = hydration.values.waterMlPerHour

    private fun SessionResult.sweat() = hydration.values.sweatRateMlPerHour

    /** Natation de 4 h sans boisson, 50 kg, sudation faible au frais : la natation seule dépasse déjà les 2 %. */
    private val swimAboveMargin = triathlon(
        240.0,
        0.0,
        60.0,
        0.0,
        60.0,
        bikeIf = 0.5,
        runLevel = IntensityLevel.VERY_EASY,
        athlete = Athlete(SweatProfile.LIGHT, bodyMassKg = 50.0),
        air = AirConditions(10.0, 50.0)
    )

    // --- Règle ---------------------------------------------------------------------------------------------------------

    @Test
    fun `the margin is 2 percent minus swim and transitions, the rest shared by estimated sweat`() {
        val input = HALF.input(AirConditions())
        val result = success(input)
        val margin = result.sharedFluidDeficit
        val loss = result.expectedBodyMassLoss
        val bike = alone(input.bike)
        val run = alone(input.run)
        assertEquals(0.02 * 70_000.0, margin.allowedMl, delta)
        assertEquals(loss.swimMl, margin.swimMl, delta)
        assertEquals(loss.t1Ml + loss.t2Ml, margin.transitionsMl, delta)
        assertEquals(margin.allowedMl - margin.swimMl - margin.transitionsMl, margin.remainingMl, delta)
        assertTrue(margin.remainingMl > 0.0)
        val sweat = sweatMl(bike) + sweatMl(run)
        assertEquals(margin.remainingMl * sweatMl(bike) / sweat, margin.bikeMl, delta)
        assertEquals(margin.remainingMl * sweatMl(run) / sweat, margin.runMl, delta)
        assertEquals(margin.remainingMl, margin.bikeMl + margin.runMl, 1e-6)
        // Étapes lisibles : marge du triathlon, puis part de chaque segment dans son propre calcul d'eau.
        assertEquals(
            listOf(CalcStep(StepId.ALLOWED_FLUID_DEFICIT, margin.allowedMl, StepUnit.MILLILITERS)),
            margin.steps
        )
        assertEquals(margin.bikeMl, result.bike.result.hydration.step(StepId.ALLOWED_FLUID_DEFICIT)!!, delta)
        assertEquals(margin.runMl, result.run.result.hydration.step(StepId.ALLOWED_FLUID_DEFICIT)!!, delta)
        // Seul segment simple : sa propre marge de 2 %.
        assertEquals(1_400.0, bike.hydration.step(StepId.ALLOWED_FLUID_DEFICIT)!!, delta)
    }

    @Test
    fun `without guardrail binding, bike and run drink the same share of their sweat and the sum is the target`() {
        val result = success(HALF.input(AirConditions()))
        val bike = result.bike.result
        val run = result.run.result
        assertEquals(bike.water() / bike.sweat(), run.water() / run.sweat(), delta)
        assertEquals(2.0, result.expectedBodyMassLoss.percent, delta)
        assertEquals(result.sharedFluidDeficit.allowedMl, result.expectedBodyMassLoss.totalMl, 1e-6)
    }

    @Test
    fun `a rest at or below zero gives no share and the water of bike and run goes to its ceiling`() {
        val result = success(swimAboveMargin)
        val margin = result.sharedFluidDeficit
        assertTrue(margin.remainingMl < 0.0, "reste ${margin.remainingMl}")
        assertEquals(0.0, margin.bikeMl)
        assertEquals(0.0, margin.runMl)
        for (segment in listOf(result.bike.result, result.run.result)) {
            assertEquals(0.0, segment.hydration.step(StepId.ALLOWED_FLUID_DEFICIT))
            assertEquals(segment.hydration.step(StepId.WATER_CEILING)!!, segment.water(), delta)
        }
        assertEquals(listOf(WarningCode.EXPECTED_LOSS_ABOVE_TARGET), result.hydrationWarnings)
    }

    @Test
    fun `a rest of exactly zero gives no share either`() {
        // T2 réglée pour que natation + transitions = 2 % pile (70 kg, 70.3 à l'air par défaut).
        val base = success(HALF.input(AirConditions())).sharedFluidDeficit
        val runRate = alone(HALF.input(AirConditions()).run).sweat()
        val t2Ml = runRate * HALF.t2 / 60.0
        val t2 = (base.remainingMl + t2Ml) / runRate * 60.0
        val input = triathlon(HALF.swim, HALF.t1, HALF.bike, t2, HALF.run, HALF.bikeIf, athlete = athlete)
        val margin = success(input).sharedFluidDeficit
        assertEquals(0.0, margin.remainingMl, 1e-6)
        assertEquals(0.0, margin.bikeShareMl, 1e-6)
        assertEquals(0.0, margin.runShareMl, 1e-6)
        assertEquals(0.0, margin.bikeMl, 1e-6)
    }

    // --- Garde-fous --------------------------------------------------------------------------------------------------

    @Test
    fun `guardrails hold on every segment and the planned water stays below the estimated sweat`() {
        val airs = listOf(AirConditions(10.0, 60.0), AirConditions(), hot, AirConditions(35.0, 80.0))
        val athletes = listOf(
            athlete,
            Athlete(SweatProfile.HEAVY, bodyMassKg = 90.0),
            Athlete(SweatProfile.LIGHT, bodyMassKg = 50.0)
        )
        val inputs = PRESETS.flatMap { p -> airs.flatMap { air -> athletes.map { p.input(air, it) } } } +
            swimAboveMargin
        for (input in inputs) {
            val result = success(input)
            var water = 0.0
            var sweat = 0.0
            for (segment in listOf(result.bike.result, result.run.result)) {
                assertTrue(segment.water() <= 0.8 * segment.sweat() + delta, "$input")
                assertTrue(segment.water() <= 1_200.0 + delta, "$input")
                water += segment.hydration.values.waterTotalMl
                sweat += sweatMl(segment)
            }
            assertTrue(water < sweat, "$input")
            assertTrue(result.totals.waterMl < sweat + sweatMl(result.swim.result))
        }
    }

    @Test
    fun `the sweat limit comes before the 300 mL per hour floor`() {
        val result = success(swimAboveMargin)
        for (segment in listOf(result.bike.result, result.run.result)) {
            assertTrue(0.8 * segment.sweat() < 300.0, "sueur ${segment.sweat()}")
            assertEquals(0.8 * segment.sweat(), segment.water(), delta)
            assertTrue(WarningCode.WATER_LIMITED_BY_SWEAT_LOSS in segment.hydration.warnings)
        }
    }

    @Test
    fun `the 1200 mL per hour cap still binds after sharing`() {
        val who = Athlete(SweatProfile.HEAVY, bodyMassKg = 90.0)
        val result = success(FULL.input(AirConditions(35.0, 80.0), who))
        assertEquals(1_200.0, result.bike.result.water(), delta)
        assertTrue(WarningCode.WATER_CAPPED_AT_MAX in result.bike.result.hydration.warnings)
        // La course a son propre plafond du triathlon, plus bas (800 mL/h).
        assertEquals(800.0, result.run.result.water(), 1e-6)
    }

    // --- Plafond de la course du triathlon après le partage ---------------------------------------------------------

    @Test
    fun `the triathlon run carb cap still applies after the water is shared`() {
        for (p in listOf(HALF, FULL)) {
            val input = p.input(AirConditions())
            val result = success(input)
            val runAlone = alone(input.run)
            // L'eau de la course a changé (partage), ses glucides restent plafonnés à 60 g/h.
            assertNotEquals(runAlone.water(), result.run.result.water(), p.name)
            assertTrue(runAlone.carbs.values.targetGramsPerHour > 60.0, p.name)
            assertEquals(60.0, result.run.result.carbs.values.targetGramsPerHour, delta, p.name)
            assertEquals(listOf(CarbAdjustment.RUN_CAP), result.run.adjustments, p.name)
        }
    }

    // --- Critère du PO : M et L tempérés sans avertissement, XXL chaud averti ----------------------------------------

    @Test
    fun `M and L up to 20 degrees, default sweat, 70 kg, stay within 2 percent without warning`() {
        for (p in listOf(STANDARD, HALF)) {
            for (temperature in listOf(5.0, 10.0, 15.0, 20.0)) {
                for (humidity in listOf(30.0, 50.0, 60.0)) {
                    val result = success(p.input(AirConditions(temperature, humidity)))
                    val label = "${p.name} $temperature °C $humidity %"
                    assertTrue(result.expectedBodyMassLoss.percent <= 2.0 + delta, label)
                    assertFalse(result.expectedBodyMassLoss.aboveTarget, label)
                    assertEquals(emptyList<WarningCode>(), result.hydrationWarnings, label)
                }
            }
        }
        // Moteur v11 : 70.3 à 20 °C ≈ 3,1 à 4,5 %, toujours averti ; v12 : 2 % pile.
        assertEquals(2.0, success(HALF.input(AirConditions())).expectedBodyMassLoss.percent, delta)
    }

    @Test
    fun `XXL in the heat is still warned`() {
        for (air in listOf(hot, AirConditions(30.0, 40.0), AirConditions(35.0, 60.0))) {
            val result = success(FULL.input(air))
            assertTrue(result.expectedBodyMassLoss.percent > 2.0, "${result.expectedBodyMassLoss.percent}")
            assertEquals(listOf(WarningCode.EXPECTED_LOSS_ABOVE_TARGET), result.hydrationWarnings)
            assertTrue(result.segments.none { WarningCode.EXPECTED_LOSS_ABOVE_TARGET in it.result.hydration.warnings })
        }
    }

    @Test
    fun `the margin reads the loss fraction of the parameters`() {
        val hydration = EngineParameters.DEFAULT.hydration.copy(allowedBodyMassLossFraction = 0.03)
        val parameters = EngineParameters.DEFAULT.copy(hydration = hydration)
        val result = success(STANDARD.input(AirConditions()), parameters)
        assertEquals(0.03 * 70_000.0, result.sharedFluidDeficit.allowedMl, delta)
        assertEquals(EngineParameters.DEFAULT.multisport, result.parameters.multisport)
    }
}
