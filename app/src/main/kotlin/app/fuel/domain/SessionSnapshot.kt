package app.fuel.domain

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.engine.CalcStep
import app.fuel.engine.EngineParameters
import app.fuel.engine.session.CarbMethod
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** Étape du calcul figée dans l'historique (codes par leur nom : lisibles même si le moteur évolue). */
@Serializable
data class StepSnapshot(val id: String, val value: Double, val unit: String)

/**
 * Détail du calcul figé dans `SessionEntity.calcDetailsJson` (versionné) : étapes, avertissements, hypothèses,
 * conseil de récupération, conditions de l'hydratation, valeurs non arrondies. Codes stockés par leur nom.
 */
@Serializable
data class CalcDetailsSnapshot(
    val carbSteps: List<StepSnapshot>,
    val hydrationSteps: List<StepSnapshot>,
    val warnings: List<String>,
    val assumptions: List<String>,
    val carbsGramsPerHour: Double,
    val carbsTotalGrams: Double,
    val rawCarbsGramsPerHour: Double,
    val capped: Boolean,
    val waterMlPerHour: Double,
    val waterTotalMl: Double,
    val sodiumMgPerHour: Double,
    val sodiumTotalMg: Double,
    val sweatRateMlPerHour: Double,
    val recoveryMinCarbGrams: Double,
    val recoveryMaxCarbGrams: Double,
    val recoveryWithinMinutes: Double,
    val temperatureCelsius: Double,
    val relativeHumidityPercent: Double,
    val sweatProfile: String,
    val bodyMassKg: Double,
    val durationMinutes: Double,
    val formatVersion: Int = FORMAT_VERSION
) {
    companion object {
        const val FORMAT_VERSION: Int = 1

        fun of(calculation: SessionCalculation): CalcDetailsSnapshot {
            val carbs = calculation.carbs
            val hydration = calculation.hydration
            return CalcDetailsSnapshot(
                carbSteps = carbs.steps.map(::stepSnapshot),
                hydrationSteps = hydration.steps.map(::stepSnapshot),
                warnings = calculation.warnings.map { it.name },
                assumptions = calculation.shownAssumptions.map { it.name },
                carbsGramsPerHour = carbs.values.targetGramsPerHour,
                carbsTotalGrams = carbs.values.totalGrams,
                rawCarbsGramsPerHour = carbs.values.rawTargetGramsPerHour,
                capped = carbs.values.capped,
                waterMlPerHour = hydration.values.waterMlPerHour,
                waterTotalMl = hydration.values.waterTotalMl,
                sodiumMgPerHour = hydration.values.sodiumMgPerHour,
                sodiumTotalMg = hydration.values.sodiumTotalMg,
                sweatRateMlPerHour = hydration.values.sweatRateMlPerHour,
                recoveryMinCarbGrams = carbs.recovery.minCarbGrams,
                recoveryMaxCarbGrams = carbs.recovery.maxCarbGrams,
                recoveryWithinMinutes = carbs.recovery.withinMinutes,
                temperatureCelsius = hydration.conditions.temperatureCelsius,
                relativeHumidityPercent = hydration.conditions.relativeHumidityPercent,
                sweatProfile = hydration.conditions.sweatProfile.name,
                bodyMassKg = hydration.conditions.bodyMassKg,
                durationMinutes = calculation.durationMinutes
            )
        }

        private fun stepSnapshot(step: CalcStep) = StepSnapshot(step.id.name, step.value, step.unit.name)
    }
}

/** Origine d'une séance pré-remplie (Intervals.icu, ticket 018). */
@Serializable
data class SessionOriginInfo(
    val origin: SessionOrigin = SessionOrigin.MANUAL,
    val externalId: String? = null,
    val name: String? = null
)

/**
 * Construit la séance à enregistrer (statut `PLANNED`) avec l'instantané complet (ADR 002, PRO-3 CA2) :
 * entrée (`inputsJson`), paramètres (`paramsJson`), détail (`calcDetailsJson`), version du moteur et cibles.
 * Tout JSON passe par [PersistenceJson] (`encodeDefaults = true`).
 *
 * Natation (ticket 084-d, D7) : lieu de nage, température de l'eau saisie, combinaison et ravitaillement déclaré sont
 * recopiés de la saisie dans leurs colonnes ; tous `null` pour une séance sans lieu de nage (à terre).
 */
fun SessionCalculation.toSessionEntity(
    plannedStartAt: Long,
    weatherSource: WeatherSource,
    origin: SessionOriginInfo = SessionOriginInfo()
): SessionEntity {
    val request = request
    return SessionEntity(
        sport = request.sport,
        plannedStartAt = plannedStartAt,
        durationMin = durationMinutes.roundToInt(),
        distanceKm = request.distanceKm,
        elevationGainM = request.elevationGainM,
        intensityMode = request.intensityMode,
        intensityValue1 = when (request.intensityMode) {
            IntensityMode.IF -> request.intensityFactor
            IntensityMode.POWER_VI -> request.averagePowerWatts
            IntensityMode.RPE -> request.rpe?.toDouble()
            IntensityMode.LEVEL -> null
        },
        intensityValue2 = request.variabilityIndex.takeIf { carbMethod == CarbMethod.POWER },
        intensityLevel = request.level.takeIf { request.intensityMode == IntensityMode.LEVEL },
        tempC = hydration.conditions.temperatureCelsius.takeIf { request.temperatureCelsius != null },
        humidityPct = hydration.conditions.relativeHumidityPercent.takeIf { request.relativeHumidityPercent != null },
        weatherSource = weatherSource,
        status = SessionStatus.PLANNED,
        origin = origin.origin,
        originExternalId = origin.externalId,
        originName = origin.name,
        inputsJson = PersistenceJson.encodeToString(SessionRequest.serializer(), request),
        engineVersion = engineVersion,
        paramsJson = PersistenceJson.encodeToString(EngineParameters.serializer(), parameters),
        targetCarbsGph = carbs.values.targetGramsPerHour,
        targetCarbsTotalG = carbs.values.totalGrams,
        targetWaterMlph = hydration.values.waterMlPerHour,
        targetSodiumMgph = hydration.values.sodiumMgPerHour,
        calcDetailsJson = PersistenceJson.encodeToString(
            CalcDetailsSnapshot.serializer(),
            CalcDetailsSnapshot.of(this)
        ),
        waterVenue = request.waterVenue,
        waterTempC = request.waterTemperatureCelsius.takeIf { request.waterVenue != null },
        wetsuit = request.wetsuit.takeIf { request.waterVenue != null },
        feedSupport = request.feedSupport.takeIf { request.waterVenue != null }
    )
}
