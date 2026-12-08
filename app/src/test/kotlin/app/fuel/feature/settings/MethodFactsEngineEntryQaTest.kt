package app.fuel.feature.settings

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.Sport
import app.fuel.engine.session.SessionEngine
import app.fuel.engine.session.SessionInput
import app.fuel.engine.session.SessionIntensity
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * QA du ticket 110 (CA6) : l'exemple vélo de la page « méthode », calculé désormais par `SessionEngine`, donne
 * exactement les chiffres que donnait l'appel direct au calculateur vélo (les tests de la page tolèrent ± 2 g/h).
 *
 * Ticket 111 (D1) : le calculateur vélo est `internal` au moteur. L'exemple est comparé ici à `SessionEngine` appelé
 * avec une entrée écrite en clair ; `SessionEngineTest` prouve que ces deux entrées, avec ces deux jeux de paramètres,
 * donnent exactement le calcul vélo direct (égalité transitive, même force).
 */
class MethodFactsEngineEntryQaTest {
    @Test
    fun `the cycling example is exactly the direct cycling calculation, with default and custom parameters`() {
        val defaults = EngineParameters.DEFAULT
        val custom = defaults.copy(cycling = defaults.cycling.copy(softCapGramsPerHour = 30.0))
        for (parameters in listOf(defaults, custom)) {
            val direct = SessionEngine(parameters).calculate(
                SessionInput(Sport.CYCLING, SessionIntensity.Power.ByIntensityFactor(0.70, ftpWatts = 210.0), 85.0)
            )
            val values = (direct as EngineResult.Success).value.carbs.values
            val example = requireNotNull(MethodFacts.from(parameters).cycling.example)
            assertEquals(values.targetGramsPerHour, example.gramsPerHour, 0.0)
            assertEquals(values.totalGrams, example.totalGrams, 0.0)
        }
    }
}
