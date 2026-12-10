package app.fuel.engine.session

import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.WaterVenue

/**
 * Intensité d'une séance, telle que saisie (ADR 013 § 2, ticket 110). Les valeurs absentes restent `null` : c'est le
 * moteur qui les valide (erreur typée) ou leur donne leur valeur neutre, comme le faisait l'appli jusqu'à la v7.
 */
sealed interface SessionIntensity {
    /**
     * Mode « avec puissance » (CAL-1). Retenu seulement si le sport a la méthode puissance ([Sport.supportsPower]) ;
     * sinon les glucides passent par la méthode sans capteur avec [rpe] (comportement v7 : RPE 0, donc refusé, s'il
     * est absent) et l'hydratation garde l'IF déclaré.
     *
     * @property ftpWatts FTP du profil au moment du calcul.
     * @property variabilityIndex VI facultatif (défaut des paramètres).
     * @property plannedWorkJoules travail prévu d'une séance Intervals.icu (ticket 018).
     * @property rpe RPE déclaré, lu seulement quand le sport n'a pas de méthode puissance.
     */
    sealed interface Power : SessionIntensity {
        val ftpWatts: Double?
        val variabilityIndex: Double?
        val plannedWorkJoules: Double?
        val rpe: Int?

        /** IF déclaré : intensité de l'hydratation quand le moteur vélo n'en a pas calculé. */
        val declaredIntensityFactor: Double?

        /** IF saisi directement. */
        data class ByIntensityFactor(
            val intensityFactor: Double?,
            override val ftpWatts: Double? = null,
            override val variabilityIndex: Double? = null,
            override val plannedWorkJoules: Double? = null,
            override val rpe: Int? = null
        ) : Power {
            override val declaredIntensityFactor: Double? get() = intensityFactor
        }

        /**
         * Puissance moyenne saisie (+ VI).
         *
         * @property intensityFactor IF éventuellement présent dans la saisie (inutilisé par le vélo, qui calcule le
         * sien ; repris tel quel pour l'hydratation d'un sport sans puissance, comportement v7).
         */
        data class ByAveragePower(
            val averagePowerWatts: Double?,
            override val ftpWatts: Double? = null,
            override val variabilityIndex: Double? = null,
            override val plannedWorkJoules: Double? = null,
            override val rpe: Int? = null,
            val intensityFactor: Double? = null
        ) : Power {
            override val declaredIntensityFactor: Double? get() = intensityFactor
        }
    }

    /** Méthode sans capteur (CAL-2) : RPE 1–10 ou niveau nommé. */
    sealed interface Perceived : SessionIntensity {
        /** RPE ; absent ⇒ 0, refusé par le moteur. */
        data class Rpe(val value: Int?) : Perceived

        /** Niveau nommé ; absent ⇒ [IntensityLevel.EASY]. */
        data class Level(val level: IntensityLevel?) : Perceived
    }
}

/**
 * Parcours (distance + D+), retenu seulement si le sport estime une durée d'un parcours
 * ([Sport.supportsCourseEstimate], trail).
 *
 * @property elevationGainMeters D+ ; absent ⇒ 0 m.
 */
data class SessionCourse(val distanceKm: Double, val elevationGainMeters: Double? = null)

/**
 * Conditions de l'air (saisies ou météo, tickets 011 et BUG-033) ; `null` ⇒ valeurs par défaut du moteur.
 *
 * @property peakTemperatureCelsius / [peakRelativeHumidityPercent] heure la plus chaude : avertissement chaleur seul.
 */
data class AirConditions(
    val temperatureCelsius: Double? = null,
    val relativeHumidityPercent: Double? = null,
    val peakTemperatureCelsius: Double? = null,
    val peakRelativeHumidityPercent: Double? = null
)

/**
 * Sportif au moment du calcul.
 *
 * @property sweatSaltiness salinité de la sueur ; l'appli ne la fournit pas (fiche 113 différée) : `null` ⇒ défaut.
 * @property trainedGut « intestin entraîné » (ticket 097), lu par le vélo avec puissance seulement.
 */
data class Athlete(
    val sweatProfile: SweatProfile? = null,
    val sweatSaltiness: SweatSaltiness? = null,
    val bodyMassKg: Double? = null,
    val trainedGut: Boolean = false
)

/**
 * Conditions d'eau d'une séance de natation (ticket 084-b, décision D2 de l'architecte), lues par la sudation dans
 * l'eau quand la règle du sport est `SweatSource.WATER`.
 *
 * @property venue piscine ou eau libre (contrôles du catalogue au 084-c).
 * @property temperatureCelsius température de l'eau ; `null` ⇒ ligne par défaut (18–24 °C), hypothèse signalée.
 * @property wetsuit combinaison portée.
 */
data class WaterConditions(val venue: WaterVenue, val temperatureCelsius: Double? = null, val wetsuit: Boolean = false)

/**
 * Entrée de la porte d'entrée [SessionEngine] (ADR 013 § 2) : **un segment d'un seul sport**.
 *
 * @property durationMinutes durée saisie ; facultative si un parcours permet de l'estimer (trail).
 * @property water conditions d'eau (natation, ticket 084-b) ; `null` (défaut) : aucune, comportement v7.
 * @property feedSupport ravitaillement déclaré (natation en eau libre, ticket 084-b), lu par la politique
 * `DuringEffortPolicy.WITH_FEED_SUPPORT` ; faux par défaut, comportement v7.
 */
data class SessionInput(
    val sport: Sport,
    val intensity: SessionIntensity,
    val durationMinutes: Double? = null,
    val course: SessionCourse? = null,
    val air: AirConditions = AirConditions(),
    val athlete: Athlete = Athlete(),
    val water: WaterConditions? = null,
    val feedSupport: Boolean = false
)
