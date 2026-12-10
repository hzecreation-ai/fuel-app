package app.fuel.domain

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.multisport.MultisportEngine
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.engine.multisport.MultisportResult
import app.fuel.engine.multisport.MultisportSegmentResult
import app.fuel.engine.session.SessionEngine

/**
 * Résultat d'un triathlon (ticket 085-d1) : la saisie et le résultat de `MultisportEngine`, tel quel. Aucune règle :
 * les cibles, plafonds et réglages d'échéancier de chaque segment sont ceux du moteur.
 */
data class MultisportCalculation(val request: MultisportRequest, val result: MultisportResult) {
    val engineVersion: Int get() = result.engineVersion
    val parameters: EngineParameters get() = result.parameters

    /** Résultat d'un segment sportif ; `null` pour une transition. */
    fun segment(leg: MultisportLeg): MultisportSegmentResult? = when (leg) {
        MultisportLeg.SWIM -> result.swim
        MultisportLeg.BIKE -> result.bike
        MultisportLeg.RUN -> result.run
        MultisportLeg.T1, MultisportLeg.T2 -> null
    }

    /**
     * Le segment sportif [leg] sous la forme d'un calcul de séance simple (revue de l'architecte du 085-d § 2) : entrée
     * du segment **avec** les conditions communes ([segmentRequest]) et `SessionResult` du segment rendu par le moteur.
     * Permet de réutiliser les règles d'affichage d'une séance (`ResultScreenModel`) segment par segment.
     */
    fun legCalculation(leg: MultisportLeg): SessionCalculation {
        val segment = requireNotNull(segment(leg)) { "transition sans calcul : $leg" }
        val r = segment.result
        return SessionCalculation(
            request = request.segmentRequest(leg),
            carbs = r.carbs,
            hydration = r.hydration,
            durationMinutes = r.durationMinutes,
            carbMethod = r.carbMethod,
            rules = r.rules,
            intakesDuring = r.intakesDuring,
            advice = r.advice,
            engineVersion = r.engineVersion,
            parameters = r.parameters
        )
    }
}

/** Issue du calcul d'un triathlon. */
sealed interface MultisportOutcome {
    data class Success(val calculation: MultisportCalculation) : MultisportOutcome

    /** Saisie refusée : erreurs du moteur ([errors], dans son ordre) et leur place dans le formulaire ([located]). */
    data class Invalid(val errors: List<InputError>, val located: TriathlonErrorLocation) : MultisportOutcome
}

/**
 * Adaptateur entre la saisie d'un triathlon et `MultisportEngine` (ADR 014 § 2), sans règle de calcul. Quand le moteur
 * refuse la saisie, les erreurs sont situées sur leur segment par [TriathlonErrors.locate] (revue de l'architecte du
 * 085-d § 1).
 */
class MultisportCalculator(val parameters: EngineParameters = EngineParameters.DEFAULT) {
    private val engine = MultisportEngine(parameters)

    fun calculate(request: MultisportRequest): MultisportOutcome = when (val r = engine.calculate(request.toInput())) {
        is EngineResult.Success -> MultisportOutcome.Success(MultisportCalculation(request, r.value))

        is EngineResult.Invalid -> MultisportOutcome.Invalid(
            r.errors,
            TriathlonErrors.locate(request, r.errors, parameters)
        )
    }
}

/**
 * Place des erreurs d'un triathlon refusé (revue de l'architecte du 085-d § 1).
 *
 * @property byLeg erreurs rendues par un segment sportif (sous son champ, ou dans le bloc « À corriger » préfixé du nom
 * du segment) ; une erreur liée à un champ de segment (durée, IF…) reste sur **chaque** segment qui la rend.
 * @property shared erreurs sans champ de segment rendues par plusieurs segments (conditions communes : température,
 * humidité, poids) : affichées **une seule fois**.
 * @property unlocated erreurs que la relance ne retrouve dans aucun segment (`MULTISPORT_INCONSISTENT`, transition) :
 * bloc « À corriger », texte seul.
 */
data class TriathlonErrorLocation(
    val byLeg: Map<MultisportLeg, List<InputError>>,
    val shared: List<InputError>,
    val unlocated: List<InputError>
) {
    /** Toutes les erreurs situées, sans doublon. */
    val all: Set<InputError> get() = (byLeg.values.flatten() + shared + unlocated).toSet()

    /** Segments en erreur, dans l'ordre de la course. */
    val legs: List<MultisportLeg> get() = MultisportLeg.entries.filter { byLeg[it].orEmpty().isNotEmpty() }

    companion object {
        val NONE = TriathlonErrorLocation(emptyMap(), emptyList(), emptyList())
    }
}

/**
 * Situer une erreur du moteur sur son segment **sans toucher au moteur** (revue de l'architecte du 085-d § 1) :
 * `MultisportEngine` appelle `SessionEngine` sur chaque segment et concatène leurs erreurs, de façon déterministe ; la
 * même `SessionInput` redonne donc les mêmes erreurs. Seulement quand le triathlon est refusé, chaque segment est
 * recalculé seul par `SessionEngine` (porte d'entrée publique, ADR 013) pour savoir lequel la rend.
 */
object TriathlonErrors {
    /** Champs d'un segment affichés dans sa ligne ouverte (une erreur liée reste sur le segment). */
    private val LEG_FIELDS = setOf(
        SessionField.DURATION,
        SessionField.INTENSITY_FACTOR,
        SessionField.AVERAGE_POWER,
        SessionField.VARIABILITY_INDEX
    )

    /** Situe [errors] (erreurs de `MultisportEngine` pour [request]) en relançant `SessionEngine` par segment. */
    fun locate(
        request: MultisportRequest,
        errors: List<InputError>,
        parameters: EngineParameters
    ): TriathlonErrorLocation {
        val engine = SessionEngine(parameters)
        val input = request.toInput()
        val perLeg: Map<MultisportLeg, List<InputError>> = mapOf(
            MultisportLeg.SWIM to input.swim,
            MultisportLeg.BIKE to input.bike,
            MultisportLeg.RUN to input.run
        ).mapValues { (_, segment) -> (engine.calculate(segment) as? EngineResult.Invalid)?.errors.orEmpty() }
        val byLeg = mutableMapOf<MultisportLeg, MutableList<InputError>>()
        val shared = mutableListOf<InputError>()
        val unlocated = mutableListOf<InputError>()
        errors.distinct().forEach { error ->
            val legs = perLeg.filterValues { error in it }.keys
            when {
                legs.isEmpty() -> unlocated += error

                legs.size == 1 || SessionForm.fieldOf(error) in LEG_FIELDS ->
                    legs.forEach { byLeg.getOrPut(it) { mutableListOf() } += error }

                else -> shared += error
            }
        }
        return TriathlonErrorLocation(byLeg, shared, unlocated)
    }

    /** Relance seule, sans le résultat du moteur : erreurs que chaque segment rend (test d'équivalence). */
    fun relaunch(request: MultisportRequest, parameters: EngineParameters): Set<InputError> {
        val engine = SessionEngine(parameters)
        val input = request.toInput()
        return listOf(input.swim, input.bike, input.run)
            .flatMap { (engine.calculate(it) as? EngineResult.Invalid)?.errors.orEmpty() }
            .toSet()
    }
}
