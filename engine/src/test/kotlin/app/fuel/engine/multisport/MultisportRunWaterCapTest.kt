package app.fuel.engine.multisport

import app.fuel.engine.EngineParameters
import app.fuel.engine.MultisportParameters
import app.fuel.engine.StepId
import app.fuel.engine.SweatProfile
import app.fuel.engine.WarningCode
import app.fuel.engine.multisport.MultisportFixtures.FULL
import app.fuel.engine.multisport.MultisportFixtures.HALF
import app.fuel.engine.multisport.MultisportFixtures.PRESETS
import app.fuel.engine.multisport.MultisportFixtures.STANDARD
import app.fuel.engine.multisport.MultisportFixtures.alone
import app.fuel.engine.multisport.MultisportFixtures.success
import app.fuel.engine.multisport.MultisportFixtures.triathlon
import app.fuel.engine.multisport.MultisportFixtures.withShare
import app.fuel.engine.session.AirConditions
import app.fuel.engine.session.Athlete
import app.fuel.engine.session.SessionResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Eau de la course du triathlon au plus 800 mL/h (ticket 124, recette PO, décision du porteur du 10/12/2026) : l'eau de
 * la course au-delà est reportée sur le vélo, dans ses garde-fous (≤ 80 % de la sueur, ≤ 1 200 mL/h) ; ce que le vélo
 * ne peut pas boire reste en perte, avec l'avertissement du triathlon au-delà de 2 %. Séances simples inchangées.
 */
class MultisportRunWaterCapTest {
    private val delta = 1e-9
    private val athlete = Athlete(bodyMassKg = 70.0)

    private fun MultisportFixtures.Preset.input(air: AirConditions, who: Athlete = athlete) =
        triathlon(swim, t1, bike, t2, run, bikeIf, athlete = who, air = air)

    private fun SessionResult.water() = hydration.values.waterMlPerHour

    private fun SessionResult.sweat() = hydration.values.sweatRateMlPerHour

    private val noRunCap = EngineParameters.DEFAULT.copy(multisport = MultisportParameters(runMaxWaterMlPerHour = 1e6))

    @Test
    fun `the run water of a triathlon never exceeds 800 mL per hour, a simple run session is unchanged`() {
        val airs =
            listOf(AirConditions(10.0, 60.0), AirConditions(), AirConditions(30.0, 60.0), AirConditions(35.0, 80.0))
        val athletes =
            listOf(
                athlete,
                Athlete(SweatProfile.HEAVY, bodyMassKg = 90.0),
                Athlete(SweatProfile.LIGHT, bodyMassKg = 55.0)
            )
        var aboveAlone = 0
        for (p in PRESETS) {
            for (air in airs) {
                for (who in athletes) {
                    val input = p.input(air, who)
                    val result = success(input)
                    assertTrue(result.run.result.water() <= 800.0 + 1e-6, "${p.name} $air $who")
                    val bike = result.bike.result
                    assertTrue(bike.water() <= 0.8 * bike.sweat() + delta && bike.water() <= 1_200.0 + delta)
                    if (alone(input.run).water() > 800.0) aboveAlone++
                }
            }
        }
        assertTrue(aboveAlone > 0, "séances de course seule au-delà de 800 mL/h, inchangées")
    }

    @Test
    fun `the run surplus goes to the bike, which absorbs it and keeps the triathlon at 2 percent`() {
        // 70.3 à 20 °C, 60 % : course à ≈ 815 mL/h après le partage, ≈ 31 mL reportés sur le vélo.
        val input = HALF.input(AirConditions(20.0, 60.0))
        val result = success(input)
        val uncapped = success(input, noRunCap)
        val margin = result.sharedFluidDeficit
        val runHours = HALF.run / 60.0
        assertTrue(uncapped.run.result.water() > 800.0)
        assertEquals((uncapped.run.result.water() - 800.0) * runHours, margin.movedToBikeMl, 1e-6)
        assertEquals(800.0, result.run.result.water(), 1e-6)
        assertEquals(margin.bikeShareMl - margin.movedToBikeMl, margin.bikeMl, delta)
        assertEquals((result.run.result.sweat() - 800.0) * runHours, margin.runMl, delta)
        assertEquals(margin.runMl, result.run.result.hydration.step(StepId.ALLOWED_FLUID_DEFICIT)!!, delta)
        assertEquals(withShare(input.bike, margin.bikeMl).hydration, result.bike.result.hydration)
        // Le vélo boit exactement ce que la course ne boit plus.
        assertEquals(
            uncapped.totals.waterMl,
            result.totals.waterMl,
            1e-6
        )
        assertEquals(2.0, result.expectedBodyMassLoss.percent, 1e-9)
        assertEquals(emptyList<WarningCode>(), result.hydrationWarnings)
    }

    @Test
    fun `what the bike cannot drink stays as loss and warns`() {
        // 70.3 à 25 °C, 60 % : le vélo bute sur 80 % de sa sueur.
        val result = success(HALF.input(AirConditions(25.0, 60.0)))
        val bike = result.bike.result
        assertTrue(result.sharedFluidDeficit.movedToBikeMl > 0.0)
        assertEquals(0.8 * bike.sweat(), bike.water(), delta)
        assertTrue(WarningCode.WATER_LIMITED_BY_SWEAT_LOSS in bike.hydration.warnings)
        assertTrue(result.expectedBodyMassLoss.percent > 2.0)
        assertEquals(listOf(WarningCode.EXPECTED_LOSS_ABOVE_TARGET), result.hydrationWarnings)
    }

    @Test
    fun `a surplus larger than the bike share leaves the bike with no tolerated deficit`() {
        val result = success(FULL.input(AirConditions(30.0, 60.0)))
        val margin = result.sharedFluidDeficit
        assertTrue(margin.movedToBikeMl > margin.bikeShareMl, "${margin.movedToBikeMl} / ${margin.bikeShareMl}")
        assertEquals(0.0, margin.bikeMl)
        assertEquals(0.0, result.bike.result.hydration.step(StepId.ALLOWED_FLUID_DEFICIT))
        assertEquals(result.bike.result.hydration.step(StepId.WATER_CEILING)!!, result.bike.result.water(), delta)
    }

    @Test
    fun `under the cap nothing moves`() {
        // 70.3 à l'air par défaut : course à ≈ 783 mL/h.
        val result = success(HALF.input(AirConditions()))
        val margin = result.sharedFluidDeficit
        assertTrue(result.run.result.water() < 800.0)
        assertEquals(0.0, margin.movedToBikeMl)
        assertEquals(margin.bikeShareMl, margin.bikeMl)
        assertEquals(margin.runShareMl, margin.runMl)
        assertEquals(800.0, margin.runWaterCapMlPerHour)
    }

    @Test
    fun `the cap is read from the parameters`() {
        val input = HALF.input(AirConditions(25.0, 60.0))
        val parameters = EngineParameters.DEFAULT.copy(multisport = MultisportParameters(runMaxWaterMlPerHour = 900.0))
        val result = success(input, parameters)
        assertEquals(900.0, result.sharedFluidDeficit.runWaterCapMlPerHour)
        assertEquals(900.0, result.run.result.water(), 1e-6)
    }

    @Test
    fun `M up to 20 degrees and L at the default air stay without warning`() {
        for (temperature in listOf(10.0, 15.0, 20.0)) {
            for (humidity in listOf(50.0, 60.0, 80.0)) {
                val m = success(STANDARD.input(AirConditions(temperature, humidity)))
                assertEquals(emptyList<WarningCode>(), m.hydrationWarnings, "M $temperature $humidity")
            }
        }
        assertEquals(emptyList<WarningCode>(), success(HALF.input(AirConditions())).hydrationWarnings)
    }

    /**
     * Limite connue (fiche 124) : L à 20 °C et 80 % d'humidité, la course dépasse 800 mL/h et le vélo, déjà près de 80 %
     * de sa sueur, ne peut pas tout boire : averti (≈ 2,15 %). Le critère « M et L tempérés sans avertissement » tient
     * jusqu'à 60 % d'humidité.
     */
    @Test
    fun `L at 20 degrees and 80 percent humidity is warned, the bike being at its sweat limit`() {
        val result = success(HALF.input(AirConditions(20.0, 80.0)))
        val bike = result.bike.result
        assertEquals(0.8 * bike.sweat(), bike.water(), delta)
        assertTrue(result.expectedBodyMassLoss.percent > 2.0)
        assertFalse(result.hydrationWarnings.isEmpty())
    }
}
