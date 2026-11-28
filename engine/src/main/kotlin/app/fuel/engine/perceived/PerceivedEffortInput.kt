package app.fuel.engine.perceived

import app.fuel.engine.IntensityLevel

/** Sports couverts par la méthode simplifiée sans capteur (CAL-2). */
enum class EnduranceSport { RUNNING, TRAIL, CYCLING_WITHOUT_POWER }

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
 * @property sport course, trail ou vélo sans capteur.
 * @property intensity RPE 1–10 ou niveau nommé.
 * @property durationMinutes durée prévue (min). Obligatoire hors trail ; en trail, elle prime sur le parcours.
 * @property course parcours de trail (distance + D+), accepté seulement pour [EnduranceSport.TRAIL]. Ses champs
 * sont toujours vérifiés, même quand une durée saisie le rend inutile.
 */
data class PerceivedEffortInput(
    val sport: EnduranceSport,
    val intensity: PerceivedIntensity,
    val durationMinutes: Double? = null,
    val course: TrailCourse? = null
)
