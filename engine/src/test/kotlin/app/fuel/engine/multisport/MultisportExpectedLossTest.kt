package app.fuel.engine.multisport

import app.fuel.engine.CalcStep
import app.fuel.engine.EngineParameters
import app.fuel.engine.IntensityLevel
import app.fuel.engine.MultisportParameters
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit
import app.fuel.engine.SweatProfile
import app.fuel.engine.WarningCode
import app.fuel.engine.multisport.MultisportFixtures.FULL
import app.fuel.engine.multisport.MultisportFixtures.HALF
import app.fuel.engine.multisport.MultisportFixtures.PRESETS
import app.fuel.engine.multisport.MultisportFixtures.SPRINT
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
 * Perte de poids attendue cumulée du triathlon (ticket 123, moteur v11) : somme des pertes des segments, natation et
 * transitions comprises, rapportée au poids ; `EXPECTED_LOSS_ABOVE_TARGET` une fois pour le triathlon, au-delà du seuil
 * commun (2 %), jamais par segment. Paramètres livrés (`EngineParameters.DEFAULT`) sauf mention.
 */
class MultisportExpectedLossTest {
    private val delta = 1e-9
    private val hot = AirConditions(temperatureCelsius = 30.0, relativeHumidityPercent = 60.0)
    private val cool = AirConditions(temperatureCelsius = 10.0, relativeHumidityPercent = 60.0)
    private val athlete = Athlete(bodyMassKg = 70.0)

    private fun MultisportFixtures.Preset.input(air: AirConditions, t2: Double = this.t2, who: Athlete = athlete) =
        triathlon(swim, t1, bike, t2, run, bikeIf, athlete = who, air = air)

    private fun lossMl(result: SessionResult): Double {
        val v = result.hydration.values
        return (v.sweatRateMlPerHour - v.waterMlPerHour) * result.durationMinutes / 60.0
    }

    private fun MultisportResult.warnsOnce(): Boolean =
        hydrationWarnings == listOf(WarningCode.EXPECTED_LOSS_ABOVE_TARGET)

    private fun MultisportResult.segmentLossWarnings(): List<MultisportLeg> = segments
        .filter { WarningCode.EXPECTED_LOSS_ABOVE_TARGET in it.result.hydration.warnings }
        .map { it.leg }

    // --- Calcul ------------------------------------------------------------------------------------------------------

    @Test
    fun `each segment loss is sweat minus planned water, transitions at the next segment sweat rate`() {
        val input = FULL.input(hot)
        val result = success(input)
        val loss = result.expectedBodyMassLoss
        val swim = alone(input.swim)
        // Ticket 124 : vélo et course avec leur part de la marge du triathlon.
        val bike = withShare(input.bike, result.sharedFluidDeficit.bikeMl)
        val run = withShare(input.run, result.sharedFluidDeficit.runMl)
        // Natation : aucune boisson, toute la sueur de la nage est perdue.
        assertEquals(0.0, swim.hydration.values.waterMlPerHour)
        assertEquals(swim.hydration.values.sweatRateMlPerHour * FULL.swim / 60.0, loss.swimMl, delta)
        assertEquals(bike.hydration.values.sweatRateMlPerHour * FULL.t1 / 60.0, loss.t1Ml, delta)
        assertEquals(lossMl(bike), loss.bikeMl, delta)
        assertEquals(run.hydration.values.sweatRateMlPerHour * FULL.t2 / 60.0, loss.t2Ml, delta)
        assertEquals(lossMl(run), loss.runMl, delta)
        assertEquals(loss.swimMl + loss.t1Ml + loss.bikeMl + loss.t2Ml + loss.runMl, loss.totalMl, delta)
        assertEquals(70.0, loss.bodyMassKg)
        assertEquals(loss.totalMl / 70_000.0 * 100.0, loss.percent, delta)
        assertEquals(2.0, loss.targetPercent, delta)
        // Même chose que la somme des pertes en % des segments seuls, plus les transitions.
        val segmentsPercent = listOf(swim, bike, run).sumOf { it.hydration.values.expectedBodyMassLossPercent }
        assertEquals(segmentsPercent + (loss.t1Ml + loss.t2Ml) / 700.0, loss.percent, 1e-9)
        assertEquals(
            listOf(
                CalcStep(StepId.BODY_MASS, 70.0, StepUnit.KILOGRAMS),
                CalcStep(StepId.EXPECTED_BODY_MASS_LOSS, loss.percent, StepUnit.PERCENT)
            ),
            loss.steps
        )
    }

    @Test
    fun `transitions of zero minutes add nothing`() {
        val loss = success(triathlon(30.0, 0.0, 90.0, 0.0, 60.0, athlete = athlete)).expectedBodyMassLoss
        assertEquals(0.0, loss.t1Ml)
        assertEquals(0.0, loss.t2Ml)
    }

    // --- Le risque : chaque segment sous 2 %, le cumul au-dessus ---------------------------------------------------

    @Test
    fun `XXL in the heat warns once for the triathlon although no segment alone does`() {
        val input = FULL.input(hot)
        val result = success(input)
        // Séances simples de même durée : ni le vélo ni la course n'avertissent seuls (chacun tient ses 2 %).
        for (segment in listOf(input.bike, input.run)) {
            val simple = alone(segment).hydration
            assertFalse(WarningCode.EXPECTED_LOSS_ABOVE_TARGET in simple.warnings)
            assertTrue(simple.values.expectedBodyMassLossPercent <= 2.0 + delta)
        }
        assertTrue(result.expectedBodyMassLoss.percent > 4.0, "cumul ${result.expectedBodyMassLoss.percent}")
        assertTrue(result.expectedBodyMassLoss.aboveTarget)
        assertTrue(result.warnsOnce())
        assertEquals(emptyList<MultisportLeg>(), result.segmentLossWarnings())
    }

    @Test
    fun `M in the cool does not warn`() {
        val result = success(STANDARD.input(cool))
        assertTrue(result.expectedBodyMassLoss.percent < 2.0, "cumul ${result.expectedBodyMassLoss.percent}")
        assertFalse(result.expectedBodyMassLoss.aboveTarget)
        assertEquals(emptyList<WarningCode>(), result.hydrationWarnings)
    }

    @Test
    fun `M with the default air no longer warns, its plan aims at 2 percent for the whole triathlon`() {
        // 20 °C, 50 % (air par défaut) : moteur v11 ≈ 2,3 % et averti (2 % par segment) ; v12 : marge partagée.
        val result = success(STANDARD.input(AirConditions()))
        assertTrue(result.segments.all { it.result.hydration.values.expectedBodyMassLossPercent < 2.0 })
        assertEquals(2.0, result.expectedBodyMassLoss.percent, delta)
        assertFalse(result.expectedBodyMassLoss.aboveTarget)
        assertEquals(emptyList<WarningCode>(), result.hydrationWarnings)
    }

    // --- Bornes ----------------------------------------------------------------------------------------------------
    // Moteur v12 (ticket 124) : sans garde-fou qui lie, le cumul vaut exactement 2 % ; il ne passe au-dessus que si
    // l'eau d'un segment bute sur son plafond (80 % de la sueur). Sprint à 30 °C : eau au plancher, cumul sous 2 %.
    // 70.3 à 10 °C, 50 % : T2 (longue, ≈ 38 min) réglée pour que l'eau du vélo et de la course atteigne juste 80 % de
    // leur sueur ; l'eau de la course y reste sous son plafond du triathlon (800 mL/h), qui ne joue donc pas.

    private val warm = AirConditions(temperatureCelsius = 10.0, relativeHumidityPercent = 50.0)

    /** 70.3 à 10 °C : durée de T2 qui amène l'eau du vélo et de la course exactement à 80 % de leur sueur. */
    private fun t2AtCeiling(): Double {
        val base = success(HALF.input(warm)).sharedFluidDeficit
        val bike = alone(HALF.input(warm).bike).hydration
        val run = alone(HALF.input(warm).run).hydration
        val sweatMl =
            bike.values.sweatRateMlPerHour * HALF.bike / 60.0 + run.values.sweatRateMlPerHour * HALF.run / 60.0
        val t2Ml = run.values.sweatRateMlPerHour * HALF.t2 / 60.0
        val withoutT2 = base.allowedMl - base.swimMl - (base.transitionsMl - t2Ml)
        return (withoutT2 - 0.2 * sweatMl) / run.values.sweatRateMlPerHour * 60.0
    }

    @Test
    fun `a sprint whose water stays at its floor ends under the target`() {
        val result = success(SPRINT.input(hot))
        assertEquals(300.0, result.run.result.hydration.values.waterMlPerHour, delta)
        assertTrue(result.expectedBodyMassLoss.percent < 2.0)
        assertEquals(emptyList<WarningCode>(), result.hydrationWarnings)
    }

    @Test
    fun `water just under its ceiling keeps the loss at the target, without warning`() {
        val result = success(HALF.input(warm, t2 = t2AtCeiling() - 0.01))
        assertEquals(2.0, result.expectedBodyMassLoss.percent, delta)
        assertFalse(result.expectedBodyMassLoss.aboveTarget)
        assertEquals(emptyList<WarningCode>(), result.hydrationWarnings)
        assertFalse(WarningCode.WATER_LIMITED_BY_SWEAT_LOSS in result.run.result.hydration.warnings)
    }

    @Test
    fun `water just above its ceiling pushes the loss above the target and warns`() {
        val result = success(HALF.input(warm, t2 = t2AtCeiling() + 0.01))
        assertTrue(result.expectedBodyMassLoss.percent > 2.0 + delta)
        assertTrue(result.expectedBodyMassLoss.percent < 2.001)
        assertTrue(result.warnsOnce())
        assertTrue(WarningCode.WATER_LIMITED_BY_SWEAT_LOSS in result.run.result.hydration.warnings)
        assertTrue(WarningCode.WATER_LIMITED_BY_SWEAT_LOSS in result.bike.result.hydration.warnings)
    }

    @Test
    fun `a loss exactly at the target does not warn, as for a simple session`() {
        val result = success(HALF.input(warm, t2 = t2AtCeiling()))
        assertEquals(2.0, result.expectedBodyMassLoss.percent, 1e-9)
        assertFalse(result.expectedBodyMassLoss.aboveTarget)
    }

    @Test
    fun `a swim above the target alone cannot be ignored`() {
        // 50 kg : 2 % = 1 000 mL ; natation de 4 h sans boisson, vélo et course courts au frais.
        val light = Athlete(bodyMassKg = 50.0)
        val input = triathlon(240.0, 0.0, 31.0, 0.0, 31.0, athlete = light, air = cool)
        val result = success(input)
        val loss = result.expectedBodyMassLoss
        assertTrue(loss.swimMl / 50_000.0 * 100.0 > 2.0, "natation seule ${loss.swimMl} mL")
        assertTrue(result.warnsOnce())
        assertEquals(emptyList<WarningCode>(), result.swim.result.hydration.warnings)
    }

    // --- Une seule fois, au niveau du triathlon ---------------------------------------------------------------------

    @Test
    fun `the loss warning is never on a segment and is on the triathlon iff the sum is above the target`() {
        val airs = listOf(AirConditions(), cool, hot, AirConditions(35.0, 80.0))
        val athletes =
            listOf(
                athlete,
                Athlete(SweatProfile.HEAVY, bodyMassKg = 90.0),
                Athlete(SweatProfile.LIGHT, bodyMassKg = 55.0)
            )
        for (p in PRESETS) {
            for (air in airs) {
                for (who in athletes) {
                    val result = success(p.input(air, who = who))
                    assertEquals(emptyList<MultisportLeg>(), result.segmentLossWarnings(), p.name)
                    val above = result.expectedBodyMassLoss.aboveTarget
                    assertEquals(result.expectedBodyMassLoss.percent > 2.0 + delta, above)
                    assertEquals(
                        listOfNotNull(
                            WarningCode.EXPECTED_LOSS_ABOVE_TARGET.takeIf {
                                above
                            }
                        ),
                        result.hydrationWarnings
                    )
                }
            }
        }
    }

    @Test
    fun `the other water warnings of the segments are kept, in order`() {
        // Forte chaleur, gros transpirant : le vélo et la course seuls avertissent aussi de la perte ; seul ce code part.
        val who = Athlete(SweatProfile.HEAVY, bodyMassKg = 90.0)
        val input = triathlon(80.0, 5.0, 300.0, 3.0, 240.0, athlete = who, air = AirConditions(35.0, 80.0))
        // Plafond d'eau de la course du triathlon relevé à 1 200 mL/h (ticket 124) : l'eau de chaque segment au plafond.
        val parameters = EngineParameters.DEFAULT.copy(
            multisport = MultisportParameters(runMaxWaterMlPerHour = 1_200.0)
        )
        val result = success(input, parameters)
        for ((segment, simple) in listOf(result.bike to alone(input.bike), result.run to alone(input.run))) {
            assertTrue(WarningCode.EXPECTED_LOSS_ABOVE_TARGET in simple.hydration.warnings)
            assertTrue(WarningCode.HEAT_STRESS in segment.result.hydration.warnings)
            assertEquals(
                simple.hydration.warnings - WarningCode.EXPECTED_LOSS_ABOVE_TARGET,
                segment.result.hydration.warnings
            )
            // Valeur et étape du segment seul gardées (information du détail du segment).
            assertEquals(
                simple.hydration.values.expectedBodyMassLossPercent,
                segment.result.hydration.values.expectedBodyMassLossPercent
            )
            assertEquals(
                simple.hydration.step(StepId.EXPECTED_BODY_MASS_LOSS),
                segment.result.hydration.step(StepId.EXPECTED_BODY_MASS_LOSS)
            )
        }
        assertTrue(result.warnsOnce())
    }

    @Test
    fun `the threshold is the common one from the parameters`() {
        val hydration = EngineParameters.DEFAULT.hydration.copy(allowedBodyMassLossFraction = 0.03)
        val parameters = EngineParameters.DEFAULT.copy(hydration = hydration)
        val result = success(STANDARD.input(AirConditions(), who = athlete), parameters)
        assertEquals(3.0, result.expectedBodyMassLoss.targetPercent, delta)
        assertEquals(result.expectedBodyMassLoss.percent > 3.0 + delta, result.expectedBodyMassLoss.aboveTarget)
    }

    @Test
    fun `body mass of the result is the bike one, reference mass without input`() {
        val result =
            success(triathlon(30.0, 3.0, 90.0, 2.0, 60.0, swimLevel = IntensityLevel.EASY, athlete = Athlete()))
        val reference = EngineParameters.DEFAULT.hydration.referenceBodyMassKg
        assertEquals(reference, result.expectedBodyMassLoss.bodyMassKg)
        assertEquals(
            result.expectedBodyMassLoss.totalMl / (reference * 1_000.0) * 100.0,
            result.expectedBodyMassLoss.percent,
            delta
        )
    }
}
