package app.fuel.engine.multisport

import app.fuel.engine.CyclingParameters
import app.fuel.engine.EngineParameters
import app.fuel.engine.IntensityLevel
import app.fuel.engine.MultisportParameters
import app.fuel.engine.StepId
import app.fuel.engine.SweatProfile
import app.fuel.engine.WarningCode
import app.fuel.engine.multisport.MultisportFixtures.PRESETS
import app.fuel.engine.multisport.MultisportFixtures.alone
import app.fuel.engine.multisport.MultisportFixtures.bikePerceived
import app.fuel.engine.multisport.MultisportFixtures.preset
import app.fuel.engine.multisport.MultisportFixtures.run
import app.fuel.engine.multisport.MultisportFixtures.success
import app.fuel.engine.multisport.MultisportFixtures.swim
import app.fuel.engine.multisport.MultisportFixtures.triathlon
import app.fuel.engine.multisport.MultisportFixtures.withShare
import app.fuel.engine.session.AirConditions
import app.fuel.engine.session.Athlete
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Plafond des glucides totaux (ticket 085-c ; valeur 6 du PO) et plafonds d'eau par segment, aux bornes.
 *
 * Avec les paramètres livrés, le plafond total ne lie jamais (natation à 0 g, rattrapage borné par le plafond du vélo,
 * table non décroissante : remarque du PO, justification 6). Les bornes se vérifient donc avec un plafond total abaissé
 * (`cycling.softCapGramsPerHour`, sans table) et un vélo au ressenti (plafond de la méthode : 90 g/h, indépendant).
 */
class MultisportTotalCapTest {
    private val delta = 1e-9

    /** Plafond total abaissé ; plafond de la course du triathlon relevé (120 g/h) pour isoler le plafond total. */
    private fun withTotalCap(gramsPerHour: Double) = EngineParameters.DEFAULT.copy(
        cycling = CyclingParameters(softCapGramsPerHour = gramsPerHour),
        multisport = MultisportParameters(runCarbCapGramsPerHour = 120.0, trainedGutRunCarbCapGramsPerHour = 120.0)
    )

    /** Natation très facile de 10 min (aucun déficit), vélo et course Course de 4 h : 494 min au total. */
    private val noDeficit = MultisportInput(
        swim(10.0, IntensityLevel.VERY_EASY),
        2.0,
        bikePerceived(240.0, IntensityLevel.RACE),
        2.0,
        run(240.0)
    )

    /** Natation Course de 80 min (déficit), vélo Tempo (place sous son plafond), course Course. */
    private val withDeficit = MultisportInput(
        swim(80.0),
        5.0,
        bikePerceived(240.0, IntensityLevel.TEMPO),
        3.0,
        run(240.0)
    )

    @Test
    fun `with the shipped parameters the total cap never binds`() {
        for (p in PRESETS) {
            for (gut in listOf(false, true)) {
                val result = success(preset(p, Athlete(bodyMassKg = 70.0, trainedGut = gut)))
                assertEquals(0.0, result.totalCarbsCap.reducedGrams, "${p.name} $gut")
                assertTrue(result.totals.carbsGrams <= result.totalCarbsCap.grams)
            }
        }
    }

    @Test
    fun `the total cap reads the bike cap table on the total duration, trained gut included`() {
        val parameters = EngineParameters.DEFAULT
        val result = success(preset(MultisportFixtures.HALF))
        val hours = result.totalDurationMinutes / 60.0
        assertEquals(parameters.cycling.softCapAt(hours, trainedGut = false), result.totalCarbsCap.gramsPerHour)
        assertEquals(result.totalCarbsCap.gramsPerHour * hours, result.totalCarbsCap.grams, delta)
        // 70.3 avec un vélo de 2 h 55 : sur la durée totale (5 h 48) la table vaut 90 ; intestin entraîné : 120.
        val gut = success(preset(MultisportFixtures.HALF, Athlete(bodyMassKg = 70.0, trainedGut = true)))
        assertEquals(parameters.cycling.softCapAt(hours, trainedGut = true), gut.totalCarbsCap.gramsPerHour)
        assertEquals(120.0, gut.totalCarbsCap.gramsPerHour)
    }

    @Test
    fun `at the total cap nothing is reduced, just below it bike and run are reduced alike`() {
        val free = success(noDeficit, withTotalCap(120.0))
        assertEquals(0.0, free.totalCarbsCap.reducedGrams)
        val hours = free.totalDurationMinutes / 60.0
        val sum = free.totals.carbsGrams

        val at = success(noDeficit, withTotalCap(sum / hours))
        assertEquals(free.bike.result.carbs.values, at.bike.result.carbs.values)
        assertEquals(free.run.result.carbs.values, at.run.result.carbs.values)
        assertEquals(0.0, at.totalCarbsCap.reducedGrams)
        assertEquals(emptyList<CarbAdjustment>(), at.run.adjustments)

        val below = success(noDeficit, withTotalCap(sum / hours - 1.0))
        assertEquals(below.totalCarbsCap.grams, below.totals.carbsGrams, 1e-6)
        assertEquals(hours, below.totalCarbsCap.reducedGrams, 1e-6)
        val bikeFactor =
            below.bike.result.carbs.values.targetGramsPerHour / free.bike.result.carbs.values.targetGramsPerHour
        val runFactor =
            below.run.result.carbs.values.targetGramsPerHour / free.run.result.carbs.values.targetGramsPerHour
        assertEquals(bikeFactor, runFactor, delta)
        assertTrue(bikeFactor < 1.0)
        assertEquals(listOf(CarbAdjustment.TOTAL_CAP), below.bike.adjustments)
        assertEquals(listOf(CarbAdjustment.TOTAL_CAP), below.run.adjustments)
        // Étapes du segment cohérentes avec la cible retenue.
        assertEquals(
            below.bike.result.carbs.values.targetGramsPerHour,
            below.bike.result.carbs.step(StepId.TARGET_PER_HOUR)!!,
            delta
        )
    }

    @Test
    fun `the catch-up is removed first, then bike and run are reduced`() {
        val free = success(withDeficit, withTotalCap(120.0))
        val added = free.catchUp.addedGrams
        assertTrue(added > 20.0, "$added")
        val hours = free.totalDurationMinutes / 60.0
        val sum = free.totals.carbsGrams

        // 20 g au-dessus du plafond : retirés du rattrapage seulement.
        val partial = success(withDeficit, withTotalCap((sum - 20.0) / hours))
        assertEquals(added - 20.0, partial.catchUp.addedGrams, 1e-6)
        assertEquals(free.catchUp.droppedGrams + 20.0, partial.catchUp.droppedGrams, 1e-6)
        assertEquals(free.run.result.carbs.values, partial.run.result.carbs.values)
        assertEquals(listOf(CarbAdjustment.CATCH_UP, CarbAdjustment.TOTAL_CAP), partial.bike.adjustments)
        assertEquals(emptyList<CarbAdjustment>(), partial.run.adjustments)
        assertEquals(partial.totalCarbsCap.grams, partial.totals.carbsGrams, 1e-6)

        // Plafond sous la somme sans rattrapage : rattrapage nul, vélo et course réduits.
        val full = success(withDeficit, withTotalCap((sum - added - 30.0) / hours))
        assertEquals(0.0, full.catchUp.addedGrams, 1e-6)
        assertEquals(full.catchUp.deficitGrams, full.catchUp.droppedGrams, 1e-6)
        assertEquals(listOf(MultisportWarning.CATCH_UP_SURPLUS_DROPPED), full.warnings)
        assertEquals(listOf(CarbAdjustment.TOTAL_CAP), full.bike.adjustments)
        assertEquals(listOf(CarbAdjustment.TOTAL_CAP), full.run.adjustments)
        assertEquals(full.totalCarbsCap.grams, full.totals.carbsGrams, 1e-6)
        assertEquals(added + 30.0, full.totalCarbsCap.reducedGrams, 1e-6)
    }

    @Test
    fun `water is capped per segment only, never added to the bike`() {
        // Forte chaleur : l'eau du vélo et de la course bute sur le plafond de 1 200 mL/h, comme en séance simple.
        val hot = AirConditions(temperatureCelsius = 35.0, relativeHumidityPercent = 80.0)
        val athlete = Athlete(sweatProfile = SweatProfile.HEAVY, bodyMassKg = 90.0)
        val input = triathlon(80.0, 5.0, 300.0, 3.0, 240.0, athlete = athlete, air = hot)
        // Plafond d'eau de la course du triathlon (800 mL/h, ticket 124) relevé à 1 200 : seul le plafond par segment agit.
        val parameters = EngineParameters.DEFAULT.copy(
            multisport = MultisportParameters(runMaxWaterMlPerHour = 1_200.0)
        )
        val result = success(input, parameters)
        val max = EngineParameters.DEFAULT.hydration.maxWaterMlPerHour
        for (segment in listOf(result.bike, result.run)) {
            val segmentInput = if (segment.leg == MultisportLeg.BIKE) input.bike else input.run
            val simple = alone(segmentInput, parameters)
            val margin = result.sharedFluidDeficit
            val shared = withShare(
                segmentInput,
                if (segment.leg == MultisportLeg.BIKE) margin.bikeMl else margin.runMl,
                parameters
            )
            // Ticket 123 : sans la perte attendue, jugée sur le triathlon entier ; ticket 124 : avec la part de la marge.
            assertEquals(
                shared.hydration.copy(
                    warnings = shared.hydration.warnings - WarningCode.EXPECTED_LOSS_ABOVE_TARGET
                ),
                segment.result.hydration
            )
            // Eau au plafond dans les deux cas : la même que la séance simple.
            assertEquals(simple.hydration.values, segment.result.hydration.values)
            assertTrue(WarningCode.EXPECTED_LOSS_ABOVE_TARGET in simple.hydration.warnings)
            assertEquals(max, segment.result.hydration.values.waterMlPerHour, delta)
            assertTrue(WarningCode.WATER_CAPPED_AT_MAX in segment.result.hydration.warnings)
        }
        assertEquals(0.0, result.swim.result.hydration.values.waterMlPerHour)
        // Total d'eau = somme des segments, sans plafond total en plus.
        assertEquals(
            result.bike.result.hydration.values.waterTotalMl + result.run.result.hydration.values.waterTotalMl,
            result.totals.waterMl,
            delta
        )
    }
}
