package app.fuel.engine.multisport

import app.fuel.engine.EngineParameters
import app.fuel.engine.MultisportParameters
import app.fuel.engine.StepId
import app.fuel.engine.multisport.MultisportFixtures.FULL
import app.fuel.engine.multisport.MultisportFixtures.HALF
import app.fuel.engine.multisport.MultisportFixtures.SPRINT
import app.fuel.engine.multisport.MultisportFixtures.STANDARD
import app.fuel.engine.multisport.MultisportFixtures.alone
import app.fuel.engine.multisport.MultisportFixtures.preset
import app.fuel.engine.multisport.MultisportFixtures.run
import app.fuel.engine.multisport.MultisportFixtures.success
import app.fuel.engine.multisport.MultisportFixtures.withShare
import app.fuel.engine.session.Athlete
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Plafond de la course du triathlon (décision du porteur du 09/12/2026, recette PO du 085-c, point 3) : 60 g/h si
 * l'intestin n'est pas entraîné, 90 g/h s'il l'est ; les séances de course seule ne changent pas.
 */
class MultisportRunCapTest {
    private val delta = 1e-9
    private val untrained = Athlete(bodyMassKg = 70.0)
    private val trained = Athlete(bodyMassKg = 70.0, trainedGut = true)

    private fun MultisportSegmentResult.softCap() = result.carbs.steps.first { it.id == StepId.SOFT_CAP }.value

    @Test
    fun `the triathlon run is capped at 60 g per hour without a trained gut`() {
        for (p in listOf(HALF, FULL)) {
            val result = success(preset(p, untrained))
            val alone = alone(run(p.run, athlete = untrained))
            assertTrue(alone.carbs.values.targetGramsPerHour > 60.0, "${p.name} : course seule au-dessus de 60 g/h")
            assertEquals(60.0, result.run.result.carbs.values.targetGramsPerHour, delta, p.name)
            assertEquals(60.0 * p.run / 60.0, result.run.result.carbs.values.totalGrams, delta, p.name)
            assertEquals(60.0, result.run.softCap(), delta, p.name)
            assertEquals(listOf(CarbAdjustment.RUN_CAP), result.run.adjustments, p.name)
            assertEquals(alone.carbs.values.targetGramsPerHour, result.run.baseCarbsGramsPerHour, delta, p.name)
            // Eau et sodium de la course : ceux de la course seule avec sa part de la marge du triathlon (ticket 124).
            val shared = withShare(run(p.run, athlete = untrained), result.sharedFluidDeficit.runMl)
            assertEquals(shared.hydration.values, result.run.result.hydration.values, p.name)
        }
    }

    @Test
    fun `with a trained gut the run cap is 90 g per hour`() {
        for (p in listOf(HALF, FULL)) {
            val result = success(preset(p, trained))
            val alone = alone(run(p.run, athlete = trained))
            val expected = minOf(90.0, alone.carbs.values.targetGramsPerHour)
            assertEquals(expected, result.run.result.carbs.values.targetGramsPerHour, delta, p.name)
            assertTrue(result.run.softCap() <= 90.0 + delta, p.name)
            val adjustments = if (alone.carbs.values.targetGramsPerHour >
                90.0
            ) {
                listOf(CarbAdjustment.RUN_CAP)
            } else {
                emptyList()
            }
            assertEquals(adjustments, result.run.adjustments, p.name)
        }
    }

    /** Bornes : cible de la course égale au plafond ⇒ rien ; plafond juste en dessous ⇒ `RUN_CAP`. */
    @Test
    fun `the run cap binds strictly above the target`() {
        val base = success(preset(FULL, untrained)).run.baseCarbsGramsPerHour
        fun withRunCap(cap: Double) = EngineParameters.DEFAULT.copy(
            multisport = MultisportParameters(runCarbCapGramsPerHour = cap, trainedGutRunCarbCapGramsPerHour = 120.0)
        )

        val atCap = success(preset(FULL, untrained), withRunCap(base))
        assertEquals(base, atCap.run.result.carbs.values.targetGramsPerHour, delta)
        assertEquals(emptyList<CarbAdjustment>(), atCap.run.adjustments)

        val below = success(preset(FULL, untrained), withRunCap(base - 0.5))
        assertEquals(base - 0.5, below.run.result.carbs.values.targetGramsPerHour, delta)
        assertEquals(listOf(CarbAdjustment.RUN_CAP), below.run.adjustments)
    }

    /**
     * Le vélo n'est pas concerné ; ni la course du sprint (format court : le plafond du format court, 60 g/h, s'applique
     * seul), ni celle du M (hors format court, déjà sous 60 g/h).
     */
    @Test
    fun `the bike and the short format are unaffected`() {
        for (p in listOf(HALF, FULL)) {
            val result = success(preset(p, untrained))
            assertTrue(CarbAdjustment.RUN_CAP !in result.bike.adjustments, p.name)
            assertTrue(result.bike.result.carbs.values.targetGramsPerHour > 60.0, p.name)
        }
        for (p in listOf(SPRINT, STANDARD)) {
            assertTrue(CarbAdjustment.RUN_CAP !in success(preset(p, untrained)).run.adjustments, p.name)
        }
    }

    @Test
    fun `run cap parameters are checked`() {
        assertEquals(60.0, MultisportParameters().runCarbCapGramsPerHour)
        assertEquals(90.0, MultisportParameters().trainedGutRunCarbCapGramsPerHour)
        assertThrows(IllegalArgumentException::class.java) { MultisportParameters(runCarbCapGramsPerHour = 0.0) }
        assertThrows(IllegalArgumentException::class.java) {
            MultisportParameters(trainedGutRunCarbCapGramsPerHour = Double.NaN)
        }
        // Sous le plafond du format court, ou intestin entraîné plus bas que l'autre.
        assertThrows(IllegalArgumentException::class.java) { MultisportParameters(runCarbCapGramsPerHour = 50.0) }
        assertThrows(IllegalArgumentException::class.java) {
            MultisportParameters(runCarbCapGramsPerHour = 80.0, trainedGutRunCarbCapGramsPerHour = 70.0)
        }
    }
}
