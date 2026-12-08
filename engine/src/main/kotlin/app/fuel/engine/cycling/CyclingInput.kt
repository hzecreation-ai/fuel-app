package app.fuel.engine.cycling

/** Intensité d'une sortie vélo, saisie de l'une des deux façons prévues par CAL-1. */
sealed interface CyclingIntensity {
    /**
     * IF saisi directement (IF = NP / FTP).
     *
     * @property variabilityIndex VI facultatif ; s'il est absent, la valeur par défaut des paramètres s'applique.
     */
    data class ByIntensityFactor(val intensityFactor: Double, val variabilityIndex: Double? = null) :
        CyclingIntensity

    /**
     * Puissance moyenne saisie, avec VI facultatif : NP = Pmoy × VI, IF = NP / FTP.
     *
     * @property variabilityIndex VI facultatif ; s'il est absent, la valeur par défaut des paramètres s'applique.
     */
    data class ByAveragePower(val averagePowerWatts: Double, val variabilityIndex: Double? = null) :
        CyclingIntensity
}

/**
 * Entrée du calcul glucidique vélo avec puissance (CAL-1).
 *
 * @property durationMinutes durée prévue, en minutes (> 0).
 * @property ftpWatts FTP du cycliste, en watts (dans la plage des paramètres, 50–600 W par défaut).
 * @property intensity intensité prévue (IF, ou puissance moyenne + VI).
 * @property plannedWorkJoules travail prévu en joules (champ `joules` d'une séance Intervals.icu, ticket 018).
 * S'il est fourni, il remplace l'étape « puissance moyenne → kJ/h » : kJ/h = joules / 1 000 / durée (h).
 * @property trainedGut réglage « intestin entraîné » du profil (ticket 097) : le plafond doux est lu dans
 * `CyclingParameters.trainedGutSoftCapByDurationHours` (par défaut 60 g/h jusqu'à 1 h 15 puis montée linéaire
 * jusqu'à 120 g/h à 2 h 30) au lieu de `softCapByDurationHours`. Faux par défaut.
 * @property sportSoftCapGramsPerHour plafond propre au sport (`SportRules`, ticket 111), en plus du plafond vélo (le
 * plus bas des deux) ; `null` = aucun.
 */
data class CyclingInput(
    val durationMinutes: Double,
    val ftpWatts: Double,
    val intensity: CyclingIntensity,
    val plannedWorkJoules: Double? = null,
    val trainedGut: Boolean = false,
    val sportSoftCapGramsPerHour: Double? = null
)
