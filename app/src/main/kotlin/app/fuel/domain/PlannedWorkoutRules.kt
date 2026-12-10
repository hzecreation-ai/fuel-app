package app.fuel.domain

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.UserProfile
import app.fuel.network.intervals.PlannedWorkout
import java.time.ZoneId

/**
 * Le calcul direct n'est pas possible sans saisie (ticket 022, CA3c) : champ manquant (sport non pris en charge,
 * durée, intensité) ou IF Intervals.icu d'une sortie vélo alors que le profil n'a pas de FTP. Même règle pour la
 * pastille « À compléter » de l'accueil et pour l'ouverture du formulaire au lieu du résultat.
 */
fun PlannedWorkout.needsInput(profile: UserProfile): Boolean = missing.isNotEmpty() || ftpNeeded(profile)

/** IF prévu pour le vélo, mais pas de FTP au profil : l'IF n'est pas utilisable (aide « FTP nécessaire »). */
fun PlannedWorkout.ftpNeeded(profile: UserProfile): Boolean =
    sport?.supportsPower == true && intensityFactor != null && profile.ftpW == null

/**
 * Puissance moyenne déduite des blocs de la séance (ticket 096), en watts : FTP du profil × fraction déduite par
 * [PlannedWorkout.blocksPowerFraction]. La FTP du profil est aussi celle de la NP du moteur (NP = IF × FTP) : le VI
 * implicite reste celui vérifié sur les blocs. `null` si le travail prévu d'Intervals.icu (`joules`) existe (CA4),
 * si l'IF n'est pas utilisable ou si la déduction n'est pas fiable.
 */
fun PlannedWorkout.blocksAveragePowerWatts(profile: UserProfile): Double? {
    val ftp = profile.ftpW ?: return null
    val powerSport = sport?.supportsPower == true
    if (!powerSport || intensityFactor == null || plannedWorkJoules != null || durationMinutes == null) return null
    return blocksPowerFraction?.let { it * ftp }
}

/** Pré-remplissage à partir d'une séance planifiée (ADR 004). Tous les champs restent modifiables. */
fun PlannedWorkout.toPrefill(profile: UserProfile, zone: ZoneId): SessionPrefill {
    val ifUsable = sport?.supportsPower == true && intensityFactor != null && profile.ftpW != null
    val blocksPower = blocksAveragePowerWatts(profile)
    // Sans `joules`, travail prévu = Pmoy déduite des blocs × durée (ticket 096), par le même chemin que `joules`.
    val blocksWork = blocksPower?.let { watts -> durationMinutes?.let { watts * it * SECONDS_PER_MINUTE } }
    return SessionPrefill(
        sport = sport,
        startAtMillis = start?.atZone(zone)?.toInstant()?.toEpochMilli(),
        startTimeDefaulted = startTimeDefaulted,
        durationMinutes = durationMinutes,
        intensityMode = when {
            ifUsable -> IntensityMode.IF
            level != null -> IntensityMode.LEVEL
            else -> null
        },
        intensityFactor = intensityFactor.takeIf { ifUsable },
        level = level,
        distanceKm = distanceKm.takeIf { sport?.supportsCourseEstimate == true },
        plannedWorkJoules = (plannedWorkJoules ?: blocksWork).takeIf { ifUsable },
        blocksAveragePowerWatts = blocksPower.takeIf { ifUsable && blocksWork != null },
        origin = SessionOriginInfo(SessionOrigin.INTERVALS, externalId = id, name = name),
        // Natation (084-h) : piscine ou eau libre selon le type ; ravitaillement à faux, eau par défaut du moteur.
        waterVenue = waterVenue
    )
}

private const val SECONDS_PER_MINUTE = 60.0
