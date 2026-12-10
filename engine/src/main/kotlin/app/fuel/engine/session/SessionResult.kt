package app.fuel.engine.session

import app.fuel.engine.AssumptionCode
import app.fuel.engine.CalcStep
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.SportRules
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.StopLimits
import app.fuel.engine.cycling.CarbValues
import app.fuel.engine.hydration.HydrationResult
import app.fuel.engine.recovery.RecoveryAdvice
import kotlin.math.roundToInt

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
 * @property rules règles du sport appliquées (`EngineParameters.rulesFor`, ticket 111).
 * @property intakesDuring décision « prises pendant » ; si [IntakesDuringEffort.None], les cibles pendant l'effort
 * (glucides, eau, sodium) valent 0 et la perte sudorale est gardée pour les conseils d'après (ADR 013 § 2).
 * @property advice conseils avant / après et avertissement propre à la séance (ticket 084-c, D4) ; [SessionAdvice.NONE]
 * pour les règles communes. Sans valeur par défaut, comme [carbMethod].
 * @property theoreticalCarbs besoin théorique de glucides **avant mise à zéro** (ticket 085-c, ADR 014 § 2) : valeurs
 * de [carbs] telles que calculées par la méthode et les règles du sport, quand [intakesDuring] est
 * [IntakesDuringEffort.None] ; `null` quand les prises sont permises (la cible est alors [carbs]). Base du rattrapage de
 * la natation d'un triathlon ; simple ajout, aucune autre sortie ne change.
 */
data class SessionResult(
    val durationMinutes: Double,
    val carbs: SessionCarbs,
    val hydration: HydrationResult,
    val carbMethod: CarbMethod,
    val rules: SportRules,
    val intakesDuring: IntakesDuringEffort,
    val advice: SessionAdvice,
    val engineVersion: Int = ENGINE_VERSION,
    val parameters: EngineParameters = EngineParameters.DEFAULT,
    val theoreticalCarbs: CarbValues? = null
)

/**
 * Cibles de la composition du ravito (RAV-2) : durée en heures, cible glucides, eau et sodium, plafond des glucides
 * de la séance = étape « Plafond » du calcul (BUG-172), limite par arrêt ([stopLimits]).
 */
fun SessionResult.compositionTargets(): CompositionTargets = CompositionTargets(
    durationHours = durationMinutes / MINUTES_PER_HOUR,
    carbsGramsPerHour = carbs.values.targetGramsPerHour,
    hydration = hydration,
    sessionCarbsSoftCapGramsPerHour = carbs.step(StepId.SOFT_CAP),
    stopLimits = stopLimits()
)

/**
 * Limite par arrêt de la proposition (BUG-209, ticket 119 ; décision du PO du 09/12/2026 : plafond strict du sport,
 * 60 g / 300 mL en natation, sans tolérance). Arrêts = étape `INTAKE_STOPS` (comptée à l'intervalle du sport, D1).
 * `null` sans cette étape : sport sans plafond par prise (vélo, course, trail), aucune prise pendant (étape retirée),
 * ou séance v8 relue avec ses paramètres (aucun plafond) — la proposition y reste celle d'avant.
 */
private fun SessionResult.stopLimits(): StopLimits? {
    val stops = (carbs.steps + hydration.steps).firstOrNull { it.id == StepId.INTAKE_STOPS }?.value ?: return null
    return StopLimits(stops.roundToInt(), rules.maxCarbsPerIntakeGrams, rules.maxWaterPerIntakeMl)
}

private const val MINUTES_PER_HOUR = 60.0

/** Décision « prises pendant l'effort » d'une séance (ADR 013 § 2, ticket 111). */
sealed interface IntakesDuringEffort {
    /** Prises pendant l'effort (règles communes). */
    data object Allowed : IntakesDuringEffort

    /** Aucune prise pendant l'effort, pour la raison [reason] : tout est reporté avant / après. */
    data class None(val reason: NoIntakeReason) : IntakesDuringEffort
}

/** Raison d'une séance sans prise pendant l'effort. */
enum class NoIntakeReason {
    /** Le sport n'en permet jamais (`DuringEffortPolicy.NEVER`). */
    SPORT,

    /** Séance qui ne dure pas plus que `SportRules.minDurationForIntakesMinutes` (seuil strict, ticket 084-b). */
    DURATION,

    /** Le sport n'en permet qu'avec un ravitaillement déclaré, et aucun ne l'est (`WITH_FEED_SUPPORT`). */
    NO_FEED_SUPPORT
}
