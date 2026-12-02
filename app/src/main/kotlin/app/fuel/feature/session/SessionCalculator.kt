package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.Sport
import app.fuel.data.model.UserProfile
import app.fuel.engine.AssumptionCode
import app.fuel.engine.CalcStep
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.StepId
import app.fuel.engine.SweatProfile
import app.fuel.engine.WarningCode
import app.fuel.engine.cycling.CarbValues
import app.fuel.engine.cycling.CyclingCarbCalculator
import app.fuel.engine.cycling.CyclingInput
import app.fuel.engine.cycling.CyclingIntensity
import app.fuel.engine.hydration.HydrationCalculator
import app.fuel.engine.hydration.HydrationInput
import app.fuel.engine.hydration.HydrationIntensity
import app.fuel.engine.hydration.HydrationResult
import app.fuel.engine.perceived.EnduranceSport
import app.fuel.engine.perceived.PerceivedEffortCarbCalculator
import app.fuel.engine.perceived.PerceivedEffortInput
import app.fuel.engine.perceived.PerceivedIntensity
import app.fuel.engine.perceived.TrailCourse
import app.fuel.engine.recovery.RecoveryAdvice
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
    val trainedGut: Boolean = false
) {
    /** Calcul « vélo avec puissance » (CAL-1) plutôt que méthode sans capteur (CAL-2). */
    val usesPower: Boolean get() = sport == Sport.CYCLING && intensityMode in POWER_MODES

    companion object {
        const val FORMAT_VERSION: Int = 1
        val POWER_MODES: Set<IntensityMode> = setOf(IntensityMode.IF, IntensityMode.POWER_VI)
    }
}

/** Partie glucides d'un résultat, commune aux deux méthodes. */
data class CarbPart(
    val values: CarbValues,
    val steps: List<CalcStep>,
    val warnings: List<WarningCode>,
    val assumptions: List<AssumptionCode>,
    val recovery: RecoveryAdvice
) {
    fun step(id: StepId): Double? = steps.firstOrNull { it.id == id }?.value
}

/** Résultat complet d'une séance : glucides (CAL-1/CAL-2), récupération (CAL-3), eau et sodium (HYD-1). */
data class SessionCalculation(
    val request: SessionRequest,
    val carbs: CarbPart,
    val hydration: HydrationResult,
    /** Durée retenue (saisie ou estimée pour le trail), en minutes. */
    val durationMinutes: Double,
    val engineVersion: Int = ENGINE_VERSION,
    val parameters: EngineParameters = EngineParameters.DEFAULT
) {
    /** Avertissements des deux calculs, sans doublon, dans l'ordre. */
    val warnings: List<WarningCode> get() = (carbs.warnings + hydration.warnings).distinct()

    /** Hypothèses des deux calculs, sans doublon, dans l'ordre. */
    val assumptions: List<AssumptionCode> get() = (carbs.assumptions + hydration.assumptions).distinct()
}

/** Issue d'un calcul de séance. */
sealed interface SessionOutcome {
    data class Success(val calculation: SessionCalculation) : SessionOutcome

    /** Saisie refusée par le moteur ; erreurs des deux calculs, sans doublon. */
    data class Invalid(val errors: List<InputError>) : SessionOutcome
}

/**
 * Pont entre la saisie de l'appli et le moteur (`:engine`), sans Android ni I/O (CAL-1 CA5 : hors ligne).
 *
 * Correspondance des sports et des modes (note héritée M9 du ticket 008) :
 * - `CYCLING` + `IF` / `POWER_VI` → [CyclingCarbCalculator] (FTP du profil obligatoire) ;
 * - `CYCLING` + `RPE` / `LEVEL` → [PerceivedEffortCarbCalculator] avec [EnduranceSport.CYCLING_WITHOUT_POWER] ;
 * - `RUNNING` → [EnduranceSport.RUNNING] ; `TRAIL` → [EnduranceSport.TRAIL] (+ parcours si saisi).
 * Eau et sodium : [HydrationCalculator] avec l'IF (calculé par le moteur vélo, y compris en mode Pmoy + VI),
 * le RPE ou le niveau, sur la durée saisie ou estimée.
 */
class SessionCalculator(val parameters: EngineParameters = EngineParameters.DEFAULT) {
    private val cycling = CyclingCarbCalculator(parameters.cycling, parameters.recovery)
    private val perceived = PerceivedEffortCarbCalculator(parameters.perceivedEffort, parameters.recovery)
    private val hydration = HydrationCalculator(parameters.hydration)

    fun calculate(request: SessionRequest): SessionOutcome {
        val carbOutcome = if (request.usesPower) calculatePower(request) else calculatePerceived(request)
        val carbs = when (carbOutcome) {
            is EngineResult.Invalid -> {
                // BUG-013 : afficher ensemble les erreurs glucides et eau/sodium. L'hydratation est validée avec
                // la durée saisie (sans durée, elle n'apporterait que DURATION_MISSING, déjà signalé).
                val duration = request.durationMinutes
                val hydrationErrors = if (duration == null) {
                    emptyList()
                } else {
                    (
                        hydration.calculate(
                            hydrationInput(request, duration, fallbackIntensity(request))
                        ) as? EngineResult.Invalid
                        )
                        ?.errors.orEmpty()
                }
                return SessionOutcome.Invalid((carbOutcome.errors + hydrationErrors).distinct())
            }

            is EngineResult.Success -> carbOutcome.value
        }
        val durationMinutes = request.durationMinutes ?: (carbs.step(StepId.ESTIMATED_DURATION)?.times(60.0))
            ?: return SessionOutcome.Invalid(listOf(InputError.DURATION_MISSING))
        val hydrationIntensity = when (request.intensityMode) {
            IntensityMode.IF, IntensityMode.POWER_VI ->
                HydrationIntensity.IntensityFactor(
                    carbs.step(StepId.INTENSITY_FACTOR) ?: request.intensityFactor ?: 0.0
                )

            IntensityMode.RPE -> HydrationIntensity.Rpe(request.rpe ?: 0)

            IntensityMode.LEVEL -> HydrationIntensity.Level(request.level ?: IntensityLevel.EASY)
        }
        val hydrationOutcome = hydration.calculate(hydrationInput(request, durationMinutes, hydrationIntensity))
        return when (hydrationOutcome) {
            is EngineResult.Invalid -> SessionOutcome.Invalid(hydrationOutcome.errors.distinct())

            is EngineResult.Success -> SessionOutcome.Success(
                SessionCalculation(request, carbs, hydrationOutcome.value, durationMinutes, parameters = parameters)
            )
        }
    }

    private fun hydrationInput(request: SessionRequest, durationMinutes: Double, intensity: HydrationIntensity) =
        HydrationInput(
            durationMinutes = durationMinutes,
            intensity = intensity,
            temperatureCelsius = request.temperatureCelsius,
            relativeHumidityPercent = request.relativeHumidityPercent,
            sweatProfile = request.sweatProfile,
            bodyMassKg = request.bodyMassKg,
            peakTemperatureCelsius = request.peakTemperatureCelsius,
            peakRelativeHumidityPercent = request.peakRelativeHumidityPercent
        )

    /**
     * Intensité pour valider l'hydratation quand le calcul glucides a échoué : la valeur saisie si elle est
     * utilisable par l'hydratation, sinon un indice neutre (pour ne pas inventer une erreur d'intensité de plus).
     */
    private fun fallbackIntensity(request: SessionRequest): HydrationIntensity {
        val neutral = HydrationIntensity.Rpe(NEUTRAL_RPE)
        return when (request.intensityMode) {
            IntensityMode.IF ->
                request.intensityFactor
                    ?.takeIf { it > 0 && it <= parameters.hydration.maxIntensityFactor }
                    ?.let { HydrationIntensity.IntensityFactor(it) } ?: neutral

            IntensityMode.POWER_VI -> neutral

            IntensityMode.RPE -> request.rpe?.takeIf { it in 1..10 }?.let { HydrationIntensity.Rpe(it) } ?: neutral

            IntensityMode.LEVEL -> HydrationIntensity.Level(request.level ?: IntensityLevel.EASY)
        }
    }

    private companion object {
        const val NEUTRAL_RPE = 5
    }

    private fun calculatePower(request: SessionRequest): EngineResult<CarbPart> {
        val intensity = when (request.intensityMode) {
            IntensityMode.POWER_VI -> CyclingIntensity.ByAveragePower(
                request.averagePowerWatts ?: 0.0,
                request.variabilityIndex
            )

            else -> CyclingIntensity.ByIntensityFactor(request.intensityFactor ?: 0.0, request.variabilityIndex)
        }
        val input = CyclingInput(
            durationMinutes = request.durationMinutes ?: 0.0,
            ftpWatts = request.ftpWatts ?: 0.0,
            intensity = intensity,
            plannedWorkJoules = request.plannedWorkJoules,
            trainedGut = request.trainedGut
        )
        return when (val result = cycling.calculate(input)) {
            is EngineResult.Invalid -> result

            is EngineResult.Success -> result.value.let {
                EngineResult.Success(CarbPart(it.values, it.steps, it.warnings, it.assumptions, it.recovery))
            }
        }
    }

    private fun calculatePerceived(request: SessionRequest): EngineResult<CarbPart> {
        val sport = when (request.sport) {
            Sport.CYCLING -> EnduranceSport.CYCLING_WITHOUT_POWER
            Sport.RUNNING -> EnduranceSport.RUNNING
            Sport.TRAIL -> EnduranceSport.TRAIL
        }
        val intensity = when (request.intensityMode) {
            IntensityMode.LEVEL -> PerceivedIntensity.Level(request.level ?: IntensityLevel.EASY)
            else -> PerceivedIntensity.Rpe(request.rpe ?: 0)
        }
        val course = if (request.sport == Sport.TRAIL && request.distanceKm != null) {
            TrailCourse(distanceKm = request.distanceKm, elevationGainMeters = request.elevationGainM ?: 0.0)
        } else {
            null
        }
        val input = PerceivedEffortInput(sport, intensity, request.durationMinutes, course)
        return when (val result = perceived.calculate(input)) {
            is EngineResult.Invalid -> result

            is EngineResult.Success -> result.value.let {
                EngineResult.Success(CarbPart(it.values, it.steps, it.warnings, it.assumptions, it.recovery))
            }
        }
    }
}
