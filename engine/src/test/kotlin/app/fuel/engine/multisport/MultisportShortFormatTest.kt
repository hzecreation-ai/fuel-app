package app.fuel.engine.multisport

import app.fuel.engine.IntensityLevel
import app.fuel.engine.StepId
import app.fuel.engine.multisport.MultisportFixtures.alone
import app.fuel.engine.multisport.MultisportFixtures.success
import app.fuel.engine.multisport.MultisportFixtures.triathlon
import app.fuel.engine.multisport.MultisportFixtures.withShare
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Format court du triathlon (ticket 085-c ; valeurs 2, 3a et 3b du PO) aux bornes : durée totale 75 / 76 et 150 / 151 min
 * (natation et transitions comprises, seuils inclus), segment vélo ou course de 30 / 31 min.
 */
class MultisportShortFormatTest {
    private val delta = 1e-9

    @Test
    fun `150 min in total is the short format, 151 min is not`() {
        // Natation 20, T1 3, vélo 70, T2 2, course 55 = 150 min ; puis course 56 = 151 min.
        val at = success(triathlon(20.0, 3.0, 70.0, 2.0, 55.0))
        assertEquals(150.0, at.totalDurationMinutes)
        assertTrue(at.shortFormat)
        assertEquals(60.0, at.totalCarbsCap.gramsPerHour)
        assertEquals(150.0, at.totalCarbsCap.grams, delta)

        val above = success(triathlon(20.0, 3.0, 70.0, 2.0, 56.0))
        assertEquals(151.0, above.totalDurationMinutes)
        assertFalse(above.shortFormat)
        // Plafond total : table du vélo sur la durée totale (2 h 31 ⇒ 90 g/h).
        assertEquals(90.0, above.totalCarbsCap.gramsPerHour, delta)
    }

    @Test
    fun `in short format bike and run stay between 30 and 60 g per hour`() {
        for (bikeIf in listOf(0.55, 0.75, 1.0)) {
            for (level in IntensityLevel.entries) {
                val result = success(triathlon(15.0, 3.0, 70.0, 2.0, 60.0, bikeIf = bikeIf, runLevel = level))
                assertTrue(result.shortFormat)
                for (segment in listOf(result.bike, result.run)) {
                    val target = segment.result.carbs.values.targetGramsPerHour
                    assertTrue(target in 30.0..60.0, "${segment.leg} IF $bikeIf $level : $target")
                    assertTrue(segment.result.carbs.step(StepId.SOFT_CAP)!! <= 60.0)
                }
            }
        }
    }

    @Test
    fun `the floor raises a low target and the cap lowers a high one`() {
        // Vélo IF 0,55 sur 70 min : bas ; course très facile : bas ⇒ 30 g/h tous deux.
        val low = success(triathlon(15.0, 3.0, 70.0, 2.0, 60.0, bikeIf = 0.55, runLevel = IntensityLevel.VERY_EASY))
        assertTrue(low.bike.baseCarbsGramsPerHour < 30.0)
        assertEquals(30.0, low.bike.result.carbs.values.targetGramsPerHour)
        assertEquals(listOf(CarbAdjustment.SHORT_FORMAT_FLOOR), low.bike.adjustments)
        assertEquals(30.0, low.run.result.carbs.values.targetGramsPerHour)
        assertEquals(30.0 * 60.0 / 60.0, low.run.result.carbs.values.totalGrams, delta)
        assertEquals(listOf(CarbAdjustment.SHORT_FORMAT_FLOOR), low.run.adjustments)

        // Vélo IF 1,0 sur 100 min (plafond du vélo seul ≈ 71 g/h) : ramené à 60, étape « Plafond » comprise.
        val high = success(triathlon(15.0, 3.0, 100.0, 2.0, 30.0, bikeIf = 1.0))
        assertTrue(high.bike.baseCarbsGramsPerHour > 60.0)
        assertTrue(
            alone(triathlon(15.0, 3.0, 100.0, 2.0, 30.0, bikeIf = 1.0).bike).carbs.step(StepId.SOFT_CAP)!! > 60.0
        )
        assertEquals(60.0, high.bike.result.carbs.values.targetGramsPerHour)
        assertEquals(60.0, high.bike.result.carbs.step(StepId.SOFT_CAP)!!)
        assertEquals(listOf(CarbAdjustment.SHORT_FORMAT_CAP), high.bike.adjustments)
        // Vélo au plafond du format court : le rattrapage n'a aucune place.
        assertEquals(0.0, high.catchUp.addedGrams)
    }

    @Test
    fun `a target already within 30 to 60 is kept`() {
        val result = success(triathlon(15.0, 3.0, 70.0, 2.0, 60.0, bikeIf = 0.75, swimLevel = IntensityLevel.VERY_EASY))
        val base = result.bike.baseCarbsGramsPerHour
        assertTrue(base in 30.0..60.0, "$base")
        assertEquals(base, result.bike.result.carbs.values.targetGramsPerHour)
        assertEquals(emptyList<CarbAdjustment>(), result.bike.adjustments)
    }

    @Test
    fun `75 min in total gives no carbs during, 76 min imposes the floor`() {
        // 10 + 2 + 31 + 2 + 30 = 75 : aucun glucide sur le vélo (31 min) ni la course.
        val at = success(triathlon(10.0, 2.0, 31.0, 2.0, 30.0, bikeIf = 0.55))
        assertEquals(75.0, at.totalDurationMinutes)
        for (segment in listOf(at.bike, at.run)) {
            assertEquals(0.0, segment.result.carbs.values.targetGramsPerHour)
            assertEquals(0.0, segment.result.carbs.values.totalGrams)
            assertEquals(listOf(CarbAdjustment.SHORT_FORMAT_NO_CARBS), segment.adjustments)
        }
        assertEquals(0.0, at.totals.carbsGrams)
        // L'eau du vélo et de la course reste prescrite (seuls les glucides sont retirés).
        assertTrue(at.bike.result.hydration.values.waterTotalMl > 0.0)
        assertEquals(
            withShare(
                triathlon(10.0, 2.0, 31.0, 2.0, 30.0, bikeIf = 0.55).bike,
                at.sharedFluidDeficit.bikeMl
            ).hydration,
            at.bike.result.hydration
        )

        // 76 min : vélo de 32 min au plancher de 30 g/h ; course de 30 min : rien.
        val above = success(triathlon(10.0, 2.0, 32.0, 2.0, 30.0, bikeIf = 0.55))
        assertEquals(76.0, above.totalDurationMinutes)
        assertEquals(30.0, above.bike.result.carbs.values.targetGramsPerHour)
        assertEquals(listOf(CarbAdjustment.SHORT_FORMAT_FLOOR), above.bike.adjustments)
        assertEquals(0.0, above.run.result.carbs.values.targetGramsPerHour)
        assertEquals(listOf(CarbAdjustment.SHORT_SEGMENT_NO_CARBS), above.run.adjustments)
    }

    @Test
    fun `a bike or run segment of 30 min gets no carbs, 31 min does`() {
        val bike30 = success(triathlon(15.0, 3.0, 30.0, 2.0, 50.0))
        assertEquals(0.0, bike30.bike.result.carbs.values.targetGramsPerHour)
        assertEquals(listOf(CarbAdjustment.SHORT_SEGMENT_NO_CARBS), bike30.bike.adjustments)
        assertTrue(bike30.run.result.carbs.values.targetGramsPerHour >= 30.0)

        val bike31 = success(triathlon(15.0, 3.0, 31.0, 2.0, 50.0))
        assertTrue(bike31.bike.result.carbs.values.targetGramsPerHour >= 30.0)

        val run30 = success(triathlon(15.0, 3.0, 50.0, 2.0, 30.0))
        assertEquals(0.0, run30.run.result.carbs.values.targetGramsPerHour)
        assertEquals(listOf(CarbAdjustment.SHORT_SEGMENT_NO_CARBS), run30.run.adjustments)

        val run31 = success(triathlon(15.0, 3.0, 50.0, 2.0, 31.0))
        assertTrue(run31.run.result.carbs.values.targetGramsPerHour >= 30.0)
    }

    @Test
    fun `the 30 min segment rule belongs to the short format only`() {
        // Total > 150 min : une course de 30 min garde sa cible.
        val result = success(triathlon(60.0, 5.0, 120.0, 3.0, 30.0))
        assertFalse(result.shortFormat)
        val alone = alone(triathlon(60.0, 5.0, 120.0, 3.0, 30.0).run)
        assertEquals(alone.carbs.values, result.run.result.carbs.values)
        assertEquals(emptyList<CarbAdjustment>(), result.run.adjustments)
    }

    @Test
    fun `a bike without carbs in short format takes no catch-up`() {
        // Natation Course de 40 min (déficit > 0), vélo de 30 min : rien sur le vélo, tout le déficit est abandonné.
        val result = success(triathlon(40.0, 3.0, 30.0, 2.0, 60.0))
        assertTrue(result.shortFormat)
        assertTrue(result.catchUp.deficitGrams > 0.0)
        assertEquals(0.0, result.catchUp.addedGrams)
        assertEquals(result.catchUp.deficitGrams, result.catchUp.droppedGrams)
        assertEquals(0.0, result.bike.result.carbs.values.targetGramsPerHour)
    }

    @Test
    fun `the short format catch-up stays under 60 g per hour`() {
        // Vélo bas (IF 0,55, plancher 30 g/h) : le déficit de la natation monte la cible, sans dépasser 60.
        val result = success(triathlon(40.0, 3.0, 60.0, 2.0, 40.0, bikeIf = 0.55))
        assertTrue(result.shortFormat)
        assertTrue(result.catchUp.addedGrams > 0.0)
        val target = result.bike.result.carbs.values.targetGramsPerHour
        assertEquals(30.0 + result.catchUp.addedGrams, target * 1.0, delta)
        assertTrue(target <= 60.0)
        assertEquals(listOf(CarbAdjustment.SHORT_FORMAT_FLOOR, CarbAdjustment.CATCH_UP), result.bike.adjustments)
    }
}
