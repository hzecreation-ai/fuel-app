package app.fuel.feature.settings

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.cycling.CyclingCarbCalculator
import app.fuel.engine.cycling.CyclingInput
import app.fuel.engine.cycling.CyclingIntensity
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * QA du ticket 110 (CA6) : l'exemple vélo de la page « méthode », calculé désormais par `SessionEngine`, donne
 * exactement les chiffres que donnait l'appel direct au calculateur vélo (les tests de la page tolèrent ± 2 g/h).
 */
class MethodFactsEngineEntryQaTest {
    @Test
    fun `the cycling example is exactly the direct cycling calculation, with default and custom parameters`() {
        val defaults = EngineParameters.DEFAULT
        val custom = defaults.copy(cycling = defaults.cycling.copy(softCapGramsPerHour = 30.0))
        for (parameters in listOf(defaults, custom)) {
            val direct = CyclingCarbCalculator(parameters.cycling, parameters.recovery)
                .calculate(CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70)))
            val values = (direct as EngineResult.Success).value.values
            val example = requireNotNull(MethodFacts.from(parameters).cycling.example)
            assertEquals(values.targetGramsPerHour, example.gramsPerHour, 0.0)
            assertEquals(values.totalGrams, example.totalGrams, 0.0)
        }
    }
}
