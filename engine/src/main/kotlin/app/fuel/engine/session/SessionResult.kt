package app.fuel.engine.session

import app.fuel.engine.AssumptionCode
import app.fuel.engine.CalcStep
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.cycling.CarbValues
import app.fuel.engine.hydration.HydrationResult
import app.fuel.engine.recovery.RecoveryAdvice

/** Partie glucides d'une séance, commune aux deux méthodes (CAL-1, CAL-2) avec la récupération (CAL-3). */
data class SessionCarbs(
    val values: CarbValues,
    val steps: List<CalcStep>,
    val warnings: List<WarningCode>,
    val assumptions: List<AssumptionCode>,
    val recovery: RecoveryAdvice
) {
    /** Valeur d'une étape, ou `null` si elle n'a pas eu lieu. */
    fun step(id: StepId): Double? = steps.firstOrNull { it.id == id }?.value
}

/**
 * Résultat de [SessionEngine] : glucides, eau et sodium d'un segment, avec la version du moteur et les paramètres
 * utilisés (reproductibilité, PRO-3 CA2).
 *
 * @property durationMinutes durée retenue (saisie, ou estimée d'un parcours de trail), en minutes.
 * @property carbMethod méthode des glucides retenue ([SessionEngine.carbMethod], ticket 111) ; sans valeur par défaut.
 */
data class SessionResult(
    val durationMinutes: Double,
    val carbs: SessionCarbs,
    val hydration: HydrationResult,
    val carbMethod: CarbMethod,
    val engineVersion: Int = ENGINE_VERSION,
    val parameters: EngineParameters = EngineParameters.DEFAULT
)

/**
 * Cibles de la composition du ravito (RAV-2) : durée en heures, cible glucides, eau et sodium, plafond des glucides
 * de la séance = étape « Plafond » du calcul (BUG-172).
 */
fun SessionResult.compositionTargets(): CompositionTargets = CompositionTargets(
    durationHours = durationMinutes / MINUTES_PER_HOUR,
    carbsGramsPerHour = carbs.values.targetGramsPerHour,
    hydration = hydration,
    sessionCarbsSoftCapGramsPerHour = carbs.step(StepId.SOFT_CAP)
)

private const val MINUTES_PER_HOUR = 60.0
