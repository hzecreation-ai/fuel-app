package app.fuel.domain

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.SessionFormat
import app.fuel.engine.EngineParameters

/*
 * Lecture des calculs enregistrés avec une séance (reproductibilité, PRO-3 CA2, ENF-13, ticket 087). Seul endroit
 * qui décode `paramsJson` et `inputsJson` ; l'écriture est dans `SessionSnapshot.kt` (`toSessionEntity`).
 *
 * Lecture tolérante : un JSON absent ou illisible ne fait jamais échouer l'appelant. Un JSON écrit par une version
 * plus récente de l'appli reste lisible (`PersistenceJson` ignore les clés inconnues).
 */

/** Paramètres du moteur enregistrés avec la séance ; `null` s'ils sont absents ou illisibles. */
fun SessionEntity.storedParametersOrNull(): EngineParameters? = runCatching {
    PersistenceJson.decodeFromString(EngineParameters.serializer(), paramsJson)
}.getOrNull()

/** Paramètres du moteur enregistrés avec la séance ; [EngineParameters.DEFAULT] s'ils sont absents ou illisibles. */
fun SessionEntity.storedParameters(): EngineParameters = storedParametersOrNull() ?: EngineParameters.DEFAULT

/** Entrée d'une séance telle qu'enregistrée dans `inputsJson`, selon son format (ADR 014 § 1, ticket 085-c). */
sealed interface StoredInputs {
    /** Séance simple : une [SessionRequest]. */
    data class Single(val request: SessionRequest) : StoredInputs

    /** Triathlon : une [MultisportRequest]. */
    data class Multisport(val request: MultisportRequest) : StoredInputs
}

/**
 * **Décodeur unique** d'`inputsJson` (ADR 014 § 1) selon le format de la séance (`session.format`, base 10, ticket
 * 085-b) : [MultisportRequest] pour `MULTISPORT`, [SessionRequest] pour `SINGLE` ; `null` si le JSON est absent,
 * illisible ou d'un autre format.
 */
fun decodeStoredInputs(inputsJson: String, format: SessionFormat): StoredInputs? = runCatching {
    when (format) {
        SessionFormat.SINGLE ->
            StoredInputs.Single(PersistenceJson.decodeFromString(SessionRequest.serializer(), inputsJson))

        SessionFormat.MULTISPORT ->
            StoredInputs.Multisport(PersistenceJson.decodeFromString(MultisportRequest.serializer(), inputsJson))
    }
}.getOrNull()

/** Entrée enregistrée avec la séance, lue selon son format ([decodeStoredInputs]) ; `null` si absente ou illisible. */
fun SessionEntity.storedInputsOrNull(): StoredInputs? = decodeStoredInputs(inputsJson, format)

/**
 * Entrée moteur figée dans la séance simple ; `null` si elle est absente ou illisible, ou si la séance est un
 * triathlon ([storedInputsOrNull]).
 */
fun SessionEntity.storedRequestOrNull(): SessionRequest? = (storedInputsOrNull() as? StoredInputs.Single)?.request

/** Entrée moteur figée dans la séance ; à défaut (JSON absent ou illisible), reconstruite depuis les colonnes. */
fun SessionEntity.storedRequest(): SessionRequest = storedRequestOrNull() ?: SessionRequest(
    sport = sport,
    intensityMode = intensityMode,
    durationMinutes = durationMin.toDouble(),
    intensityFactor = intensityValue1.takeIf { intensityMode == IntensityMode.IF },
    averagePowerWatts = intensityValue1.takeIf { intensityMode == IntensityMode.POWER_VI },
    variabilityIndex = intensityValue2,
    rpe = intensityValue1?.toInt().takeIf { intensityMode == IntensityMode.RPE },
    level = intensityLevel,
    distanceKm = distanceKm,
    elevationGainM = elevationGainM,
    temperatureCelsius = tempC,
    relativeHumidityPercent = humidityPct,
    // Colonnes d'eau (ticket 084-d), `null` à terre : relues pour la modification et la replanification (084-e, CA5).
    waterVenue = waterVenue,
    waterTemperatureCelsius = waterTempC,
    wetsuit = wetsuit == true,
    feedSupport = feedSupport == true
)
