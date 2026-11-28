package app.fuel.engine.recovery

import app.fuel.engine.EngineParameters
import app.fuel.engine.RecoveryParameters

/**
 * Conseil de récupération renvoyé avec chaque résultat glucidique (CAL-3 CA1) : prendre entre [minCarbGrams] et
 * [maxCarbGrams] g de glucides dans les [withinMinutes] minutes suivant la fin de l'effort. Le texte affiché est
 * rédigé dans `:app` (ENF-6, texte original).
 */
data class RecoveryAdvice(val minCarbGrams: Double, val maxCarbGrams: Double, val withinMinutes: Double)

/** Produit le [RecoveryAdvice] à partir des paramètres (recommandation fixe paramétrable, architecture §6.3). */
class RecoveryAdvisor(private val parameters: RecoveryParameters = EngineParameters.DEFAULT.recovery) {
    fun advise(): RecoveryAdvice =
        RecoveryAdvice(parameters.minCarbGrams, parameters.maxCarbGrams, parameters.withinMinutes)
}
