package app.fuel.engine.composition

import app.fuel.engine.AssumptionCode
import app.fuel.engine.EngineResult
import app.fuel.engine.HomemadeGelParameters
import app.fuel.engine.InputError
import app.fuel.engine.StepId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** Gels maison (RAV-3 CA1, PRO-2, ticket 006) : cas calculés à la main dans le ticket. */
class HomemadeGelCalculatorTest {
    private val calculator = HomemadeGelCalculator()

    private fun ok(input: HomemadeGelInput): HomemadeGelResult {
        val r = calculator.calculate(input)
        assertTrue(r is EngineResult.Success, "$r")
        return (r as EngineResult.Success).value
    }

    private fun ko(input: HomemadeGelInput): List<InputError> {
        val r = calculator.calculate(input)
        assertTrue(r is EngineResult.Invalid, "$r")
        return (r as EngineResult.Invalid).errors
    }

    /**
     * G-R01 : 10 gels de 25 g, ratio par défaut 1:0,8 ⇒ 250 g ; maltodextrine 250 / 1,8 = 138,89 g de glucides ⇒
     * 146,20 g de poudre (÷ 0,95) ; fructose 111,11 g ; eau 150 mL ; gel ≈ 40,73 g.
     */
    @Test
    fun `ten gels with the default ratio`() {
        val r = ok(HomemadeGelInput(10, 25.0))
        val recipe = r.recipe
        assertEquals(250.0, recipe.totalCarbsGrams, 1e-9)
        assertEquals(138.8889, r.step(StepId.MALTODEXTRIN_CARBS)!!, 1e-4)
        assertEquals(111.1111, r.step(StepId.FRUCTOSE_CARBS)!!, 1e-4)
        assertEquals(146.1988, recipe.maltodextrinPowderGrams, 1e-4)
        assertEquals(111.1111, recipe.fructosePowderGrams, 1e-4)
        assertEquals(150.0, recipe.waterMl, 1e-9)
        assertEquals(0.0, recipe.saltGrams, 1e-12)
        assertEquals(40.7310, recipe.gelUnitMassGrams, 1e-4)
        assertEquals(FuelItem(HomemadeGelCalculator.HOMEMADE_GEL_ID, 25.0, 0.0, 0.0, 0.8), recipe.gel)
        assertEquals(
            listOf(AssumptionCode.POWDER_CARB_CONTENT_ASSUMED, AssumptionCode.DEFAULT_FRUCTOSE_RATIO),
            r.assumptions
        )
    }

    /** G-R02 : 4 gels de 30 g, ratio 1:0,5, 100 mg de sodium par gel ⇒ 80 g + 40 g ; 72 mL ; sel 400 / 393,4 = 1,017 g. */
    @Test
    fun `custom ratio and sodium`() {
        val r = ok(HomemadeGelInput(4, 30.0, fructoseRatio = 0.5, sodiumPerGelMg = 100.0))
        assertEquals(84.2105, r.recipe.maltodextrinPowderGrams, 1e-4)
        assertEquals(40.0, r.recipe.fructosePowderGrams, 1e-9)
        assertEquals(72.0, r.recipe.waterMl, 1e-9)
        assertEquals(1.01679, r.recipe.saltGrams, 1e-5)
        assertEquals(listOf(AssumptionCode.POWDER_CARB_CONTENT_ASSUMED), r.assumptions)
        assertEquals(100.0, r.recipe.gel.sodiumMg, 1e-9)
    }

    /** G-R03 : bornes du ratio [0 ; 1] : 0 ⇒ maltodextrine seule ; 1 ⇒ moitié-moitié. */
    @Test
    fun `ratio bounds`() {
        val pure = ok(HomemadeGelInput(1, 40.0, fructoseRatio = 0.0))
        assertEquals(0.0, pure.recipe.fructosePowderGrams, 1e-12)
        assertEquals(40.0 / 0.95, pure.recipe.maltodextrinPowderGrams, 1e-9)
        val half = ok(HomemadeGelInput(1, 40.0, fructoseRatio = 1.0))
        assertEquals(20.0, half.step(StepId.MALTODEXTRIN_CARBS)!!, 1e-9)
        assertEquals(20.0, half.step(StepId.FRUCTOSE_CARBS)!!, 1e-9)
    }

    @Test
    fun `invalid inputs`() {
        for (n in listOf(
            0,
            -1,
            101
        )) {
            assertEquals(listOf(InputError.GEL_COUNT_OUT_OF_RANGE), ko(HomemadeGelInput(n, 25.0)))
        }
        for (c in listOf(0.0, Double.NaN, 100.1)) {
            assertEquals(listOf(InputError.CARBS_PER_GEL_OUT_OF_RANGE), ko(HomemadeGelInput(1, c)))
        }
        for (x in listOf(-0.1, 1.1, Double.NaN)) {
            assertEquals(listOf(InputError.FRUCTOSE_RATIO_OUT_OF_RANGE), ko(HomemadeGelInput(1, 25.0, x)))
        }
        for (s in listOf(-1.0, Double.NaN, 1_000.1)) {
            assertEquals(
                listOf(InputError.SODIUM_PER_GEL_OUT_OF_RANGE),
                ko(HomemadeGelInput(1, 25.0, sodiumPerGelMg = s))
            )
        }
        assertEquals(
            listOf(
                InputError.GEL_COUNT_OUT_OF_RANGE,
                InputError.CARBS_PER_GEL_OUT_OF_RANGE,
                InputError.FRUCTOSE_RATIO_OUT_OF_RANGE,
                InputError.SODIUM_PER_GEL_OUT_OF_RANGE
            ),
            ko(HomemadeGelInput(0, 0.0, 2.0, -1.0))
        )
    }

    @Test
    fun `invalid parameters`() {
        val builders = listOf<() -> HomemadeGelParameters>(
            { HomemadeGelParameters(defaultFructoseRatio = 1.2) },
            { HomemadeGelParameters(maxFructoseRatio = Double.NaN) },
            { HomemadeGelParameters(maltodextrinCarbFraction = 0.0) },
            { HomemadeGelParameters(fructoseCarbFraction = 1.1) },
            { HomemadeGelParameters(waterMlPerGramCarb = -1.0) },
            { HomemadeGelParameters(maxGelCount = 0) },
            { HomemadeGelParameters(maxCarbsPerGelGrams = Double.POSITIVE_INFINITY) },
            { HomemadeGelParameters(maxSodiumPerGelMg = 0.0) }
        )
        builders.forEachIndexed { i, b -> assertThrows<IllegalArgumentException>("case $i") { b() } }
    }

    /** Le gel produit s'utilise directement dans la composition. */
    @Test
    fun `homemade gel feeds the plan composer`() {
        val gel = ok(HomemadeGelInput(6, 30.0)).recipe.gel
        val e = PlanComposer().evaluate(listOf(PlanLine(gel, 6.0)), CompositionTargets(3.0, 60.0))
        val v = (e as EngineResult.Success).value
        assertEquals(180.0, v.totals.carbsGrams, 1e-9)
        assertEquals(80.0, v.totals.fructoseGrams, 1e-9)
        assertTrue(v.warnings.isEmpty())
    }
}
