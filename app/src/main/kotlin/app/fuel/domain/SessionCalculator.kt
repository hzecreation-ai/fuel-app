package app.fuel.domain

import app.fuel.data.model.IntensityMode
import app.fuel.engine.AssumptionCode
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SportRules
import app.fuel.engine.SweatProfile
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterVenue
import app.fuel.engine.hydration.HydrationResult
import app.fuel.engine.session.AirConditions
import app.fuel.engine.session.Athlete
import app.fuel.engine.session.CarbMethod
import app.fuel.engine.session.IntakesDuringEffort
import app.fuel.engine.session.SessionAdvice
import app.fuel.engine.session.SessionCarbs
import app.fuel.engine.session.SessionCourse
import app.fuel.engine.session.SessionEngine
import app.fuel.engine.session.SessionInput
import app.fuel.engine.session.SessionIntensity
import app.fuel.engine.session.SessionResult
import app.fuel.engine.session.WaterConditions
import app.fuel.engine.session.shownAssumptions
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * Entrée complète d'un calcul de séance, telle qu'enregistrée dans `SessionEntity.inputsJson` (versionnée,
 * sérialisée avec `PersistenceJson`) : la séance est recalculable à l'identique avec [EngineParameters] figés.
 *
 * Intensité selon [intensityMode] (convention du ticket 008) : `IF` → [intensityFactor] (+ [variabilityIndex]) ;
 * `POWER_VI` → [averagePowerWatts] (+ [variabilityIndex]) ; `RPE` → [rpe] (entier 1–10) ; `LEVEL` → [level].
 *
 * @property durationMinutes durée saisie ; `null` seulement en trail avec un parcours (durée estimée).
 * @property ftpWatts FTP du profil au moment du calcul (modes `IF` / `POWER_VI`).
 * @property temperatureCelsius / [relativeHumidityPercent] saisis (ou météo, ticket 011) ; `null` ⇒ défaut moteur.
 * @property bodyMassKg poids du profil ; `null` ⇒ poids de référence.
 * @property plannedWorkJoules travail prévu d'une séance Intervals.icu (ticket 018), vélo avec puissance.
 * @property blocksAveragePowerWatts puissance moyenne déduite des blocs de la séance Intervals.icu (ticket 096), dont
 * vient [plannedWorkJoules] ; affichée dans le détail du calcul. `null` sinon (non utilisée par le moteur).
 * @property trainedGut réglage « intestin entraîné » du profil au moment du calcul (ticket 097), vélo avec puissance
 *   seulement (plafond des glucides selon la durée) ; absent d'une entrée enregistrée avant = faux.
 * @property waterVenue lieu de nage (natation, ticket 084-c) ; [waterTemperatureCelsius] et [wetsuit] : eau saisie ;
 *   [feedSupport] : ravitaillement déclaré (eau libre). Absents d'une entrée enregistrée avant = séance à terre ; jamais
 *   écrits à leur valeur par défaut (`EncodeDefault.NEVER`), pour que la saisie d'une séance à terre reste identique
 *   octet pour octet à celle du 084-b (corpus v7, relecture par une version antérieure).
 */
@Serializable
data class SessionRequest(
    val sport: Sport,
    val intensityMode: IntensityMode,
    val durationMinutes: Double? = null,
    val ftpWatts: Double? = null,
    val intensityFactor: Double? = null,
    val averagePowerWatts: Double? = null,
    val variabilityIndex: Double? = null,
    val rpe: Int? = null,
    val level: IntensityLevel? = null,
    val distanceKm: Double? = null,
    val elevationGainM: Double? = null,
    val temperatureCelsius: Double? = null,
    val relativeHumidityPercent: Double? = null,
    val sweatProfile: SweatProfile? = null,
    val bodyMassKg: Double? = null,
    val plannedWorkJoules: Double? = null,
    val formatVersion: Int = FORMAT_VERSION,
    /** Heure la plus chaude de la prévision (BUG-033) : avertissement chaleur seulement ; `null` sinon. */
    val peakTemperatureCelsius: Double? = null,
    val peakRelativeHumidityPercent: Double? = null,
    val blocksAveragePowerWatts: Double? = null,
    val trainedGut: Boolean = false,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val waterVenue: WaterVenue? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val waterTemperatureCelsius: Double? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val wetsuit: Boolean = false,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val feedSupport: Boolean = false
) {
    companion object {
        const val FORMAT_VERSION: Int = 1
        val POWER_MODES: Set<IntensityMode> = setOf(IntensityMode.IF, IntensityMode.POWER_VI)
    }
}

/** Partie glucides d'un résultat, commune aux deux méthodes (type du moteur depuis le ticket 110). */
typealias CarbPart = SessionCarbs

/** Résultat complet d'une séance : glucides (CAL-1/CAL-2), récupération (CAL-3), eau et sodium (HYD-1). */
data class SessionCalculation(
    val request: SessionRequest,
    val carbs: CarbPart,
    val hydration: HydrationResult,
    /** Durée retenue (saisie ou estimée pour le trail), en minutes. */
    val durationMinutes: Double,
    /**
     * Méthode des glucides retenue par le moteur (`SessionEngine.carbMethod`, ticket 111) : seule source pour
     * l'affichage et l'enregistrement. Sans valeur par défaut : un oubli doit casser la compilation.
     */
    val carbMethod: CarbMethod,
    /** Règles du sport appliquées et décision « prises pendant » (moteur, ticket 111), recopiées du résultat. */
    val rules: SportRules,
    val intakesDuring: IntakesDuringEffort,
    /** Conseils avant / après et avertissements de la séance (moteur, ticket 084-c), recopiés du résultat. */
    val advice: SessionAdvice,
    val engineVersion: Int = ENGINE_VERSION,
    val parameters: EngineParameters = EngineParameters.DEFAULT
) {
    /** Avertissements des deux calculs, sans doublon, dans l'ordre. */
    val warnings: List<WarningCode> get() = (carbs.warnings + hydration.warnings).distinct()

    /** Hypothèses des deux calculs, sans doublon, dans l'ordre. */
    val assumptions: List<AssumptionCode> get() = (carbs.assumptions + hydration.assumptions).distinct()

    /**
     * Hypothèses à présenter (détail du calcul, historique) : triées par le moteur d'après la décision « prises
     * pendant » (BUG-205 : sans prise, rien sur une cible pendant l'effort). [assumptions] garde la liste complète du
     * calcul (corpus figé v8).
     */
    val shownAssumptions: List<AssumptionCode> get() = intakesDuring.shownAssumptions(assumptions)
}

/** Issue d'un calcul de séance. */
sealed interface SessionOutcome {
    data class Success(val calculation: SessionCalculation) : SessionOutcome

    /** Saisie refusée par le moteur ; erreurs des deux calculs, sans doublon. */
    data class Invalid(val errors: List<InputError>) : SessionOutcome
}

/**
 * Adaptateur entre la saisie de l'appli et la porte d'entrée du moteur ([SessionEngine], ADR 013 § 2, ticket 110),
 * sans règle de calcul : [SessionRequest] → [SessionInput], appel du moteur, [SessionResult] → [SessionCalculation].
 * Le choix de la méthode, de l'intensité de l'hydratation et la fusion des erreurs (BUG-013) sont dans le moteur.
 */
class SessionCalculator(val parameters: EngineParameters = EngineParameters.DEFAULT) {
    private val engine = SessionEngine(parameters)

    fun calculate(request: SessionRequest): SessionOutcome = when (val result = engine.calculate(request.toInput())) {
        is EngineResult.Invalid -> SessionOutcome.Invalid(result.errors)

        is EngineResult.Success -> SessionOutcome.Success(
            result.value.let {
                SessionCalculation(
                    request,
                    it.carbs,
                    it.hydration,
                    it.durationMinutes,
                    it.carbMethod,
                    it.rules,
                    it.intakesDuring,
                    it.advice,
                    it.engineVersion,
                    it.parameters
                )
            }
        )
    }
}

/** Entrée du moteur correspondant à la saisie enregistrée (pure correspondance des champs ; salinité jamais fournie). */
fun SessionRequest.toInput(): SessionInput = SessionInput(
    sport = sport,
    intensity = when (intensityMode) {
        IntensityMode.IF -> SessionIntensity.Power.ByIntensityFactor(
            intensityFactor = intensityFactor,
            ftpWatts = ftpWatts,
            variabilityIndex = variabilityIndex,
            plannedWorkJoules = plannedWorkJoules,
            rpe = rpe
        )

        IntensityMode.POWER_VI -> SessionIntensity.Power.ByAveragePower(
            averagePowerWatts = averagePowerWatts,
            ftpWatts = ftpWatts,
            variabilityIndex = variabilityIndex,
            plannedWorkJoules = plannedWorkJoules,
            rpe = rpe,
            intensityFactor = intensityFactor
        )

        IntensityMode.RPE -> SessionIntensity.Perceived.Rpe(rpe)

        IntensityMode.LEVEL -> SessionIntensity.Perceived.Level(level)
    },
    durationMinutes = durationMinutes,
    course = distanceKm?.let { SessionCourse(distanceKm = it, elevationGainMeters = elevationGainM) },
    air = AirConditions(
        temperatureCelsius = temperatureCelsius,
        relativeHumidityPercent = relativeHumidityPercent,
        peakTemperatureCelsius = peakTemperatureCelsius,
        peakRelativeHumidityPercent = peakRelativeHumidityPercent
    ),
    athlete = Athlete(sweatProfile = sweatProfile, bodyMassKg = bodyMassKg, trainedGut = trainedGut),
    water = waterVenue?.let { WaterConditions(it, waterTemperatureCelsius, wetsuit) },
    feedSupport = feedSupport
)

/** Résultat du moteur correspondant à un calcul de séance (cibles de composition : `compositionTargets()` du moteur). */
fun SessionCalculation.toResult(): SessionResult = SessionResult(
    durationMinutes,
    carbs,
    hydration,
    carbMethod,
    rules,
    intakesDuring,
    advice,
    engineVersion,
    parameters
)
