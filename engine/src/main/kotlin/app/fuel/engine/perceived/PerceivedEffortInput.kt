package app.fuel.engine.perceived

import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport

/** Intensité perçue, saisie de l'une des deux façons prévues par CAL-2 CA1, convertie en un indice commun. */
sealed interface PerceivedIntensity {
    /** RPE sur l'échelle 1–10 (CR10 modifiée) ; l'indice commun vaut directement ce RPE. */
    data class Rpe(val value: Int) : PerceivedIntensity

    /** Niveau nommé ; l'indice commun est lu dans `PerceivedEffortParameters.rpeByLevel`. */
    data class Level(val level: IntensityLevel) : PerceivedIntensity
}

/**
 * Parcours de trail servant à estimer la durée quand elle n'est pas saisie (CAL-2 CA2).
 *
 * @property distanceKm distance (km, > 0).
 * @property elevationGainMeters dénivelé positif (m, ≥ 0).
 * @property effortSpeedKmPerHour vitesse personnelle en km-effort/h ; à défaut, la valeur des paramètres.
 */
data class TrailCourse(
    val distanceKm: Double,
    val elevationGainMeters: Double = 0.0,
    val effortSpeedKmPerHour: Double? = null
)

/**
 * Entrée du calcul glucidique sans capteur (CAL-2).
 *
 * @property sport sport de la séance : tous passent par cette méthode quand la puissance n'est pas utilisée (vélo
 * sans capteur compris, ticket 083 : plus d'énumération propre à la méthode).
 * @property intensity RPE 1–10 ou niveau nommé.
 * @property durationMinutes durée prévue (min). Obligatoire sans parcours ; avec un parcours, elle prime sur lui.
 * @property course parcours (distance + D+), accepté seulement si [Sport.supportsCourseEstimate] (trail). Ses champs
 * sont toujours vérifiés, même quand une durée saisie le rend inutile.
 * @property sportSoftCapGramsPerHour plafond propre au sport (`SportRules`, ticket 111), en plus du plafond de la
 * méthode (le plus bas des deux) ; `null` = aucun.
 */
data class PerceivedEffortInput(
    val sport: Sport,
    val intensity: PerceivedIntensity,
    val durationMinutes: Double? = null,
    val course: TrailCourse? = null,
    val sportSoftCapGramsPerHour: Double? = null
)
