package app.fuel.data.model

/**
 * Profil et réglages de l'utilisateur (architecture §5.1), stockés dans le DataStore `profile`.
 *
 * Les bornes (FTP 50–600 W, poids 30–200 kg, ratio 0–1) sont validées par l'écran de saisie (ticket 009,
 * PRO-1 CA2) avant l'enregistrement ; le dépôt stocke ce qu'on lui donne.
 *
 * @property mainSport `null` tant que l'accueil (PRO-1 CA1) n'a pas été fait.
 * @property gelRatioFructose x du ratio maltodextrine:fructose 1:x (PRO-2).
 * @property intervalsAthleteId identifiant d'athlète Intervals.icu (`0` = athlète de la clé). La clé elle-même
 * est dans le coffre à secrets (ticket 018), jamais ici.
 */
data class UserProfile(
    val mainSport: Sport? = null,
    val sports: Set<Sport> = emptySet(),
    val ftpW: Int? = null,
    val weightKg: Double? = null,
    val sweatProfile: SweatProfile = SweatProfile.MEDIUM,
    val gelRatioFructose: Double = DEFAULT_GEL_RATIO_FRUCTOSE,
    val reminderIntervalMin: Int = DEFAULT_REMINDER_INTERVAL_MIN,
    val disclaimerAcceptedVersion: Int? = null,
    val intervalsAthleteId: String? = null,
    val units: Units = Units.METRIC
) {
    companion object {
        const val DEFAULT_GEL_RATIO_FRUCTOSE: Double = 0.8
        const val DEFAULT_REMINDER_INTERVAL_MIN: Int = 20

        /** Bornes de l'intervalle des prises, alignées sur `ScheduleParameters` du moteur (5–120 min, BUG-026). */
        const val MIN_REMINDER_INTERVAL_MIN: Int = 5
        const val MAX_REMINDER_INTERVAL_MIN: Int = 120
    }
}
