package app.fuel.data.model

import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile

/**
 * Profil et réglages de l'utilisateur (architecture §5.1), stockés dans le DataStore `profile`.
 *
 * Les bornes (FTP 50–600 W, poids 30–200 kg) sont validées par l'écran de saisie (ticket 009,
 * PRO-1 CA2) avant l'enregistrement ; le dépôt stocke ce qu'on lui donne.
 *
 * @property mainSport `null` tant que l'accueil (PRO-1 CA1) n'a pas été fait.
 * @property intervalsAthleteId identifiant d'athlète Intervals.icu (`0` = athlète de la clé). La clé elle-même
 * est dans le coffre à secrets (ticket 018), jamais ici.
 * @property hydrationRhythmMin rythme de la piste hydratation par défaut des séances (ticket 028).
 * @property sipRemindersEnabled option « gorgées » des rappels (toutes les N min), désactivée par défaut (ticket 028).
 * @property showPlanProducts réglage d'affichage (ticket 081) : produits du plan de ravito montrés sur les séances
 *   planifiées de l'accueil ; désactivé par défaut (liste épurée de la direction J).
 * @property trainedGut réglage « intestin entraîné » (ticket 097) : le plafond des glucides vélo avec puissance monte à
 *   120 g/h à partir de 2 h 30 (au lieu de 90 g/h) ; désactivé par défaut.
 * @property departureReminderEnabled réglage « Rappel de départ » (ticket 126, ADR 015) : notification à l'heure
 *   prévue d'une séance prête, avec « Démarrer » ; **actif par défaut** (installation neuve et mise à jour).
 */
data class UserProfile(
    val mainSport: Sport? = null,
    val sports: Set<Sport> = emptySet(),
    val ftpW: Int? = null,
    val weightKg: Double? = null,
    val sweatProfile: SweatProfile = SweatProfile.MEDIUM,
    val reminderIntervalMin: Int = DEFAULT_REMINDER_INTERVAL_MIN,
    val disclaimerAcceptedVersion: Int? = null,
    val intervalsAthleteId: String? = null,
    val units: Units = Units.METRIC,
    val hydrationRhythmMin: Int = DEFAULT_HYDRATION_RHYTHM_MIN,
    val sipRemindersEnabled: Boolean = false,
    val showPlanProducts: Boolean = false,
    val trainedGut: Boolean = false,
    val departureReminderEnabled: Boolean = true
) {
    companion object {
        const val DEFAULT_REMINDER_INTERVAL_MIN: Int = 20

        /** Bornes de l'intervalle des prises, alignées sur `ScheduleParameters` du moteur (5–120 min, BUG-026). */
        const val MIN_REMINDER_INTERVAL_MIN: Int = 5
        const val MAX_REMINDER_INTERVAL_MIN: Int = 120

        /** Rythme pour boire en continu (ticket 028) : 10, 15 ou 20 min, 10 par défaut (`ScheduleParameters`). */
        const val DEFAULT_HYDRATION_RHYTHM_MIN: Int = 10
        val HYDRATION_RHYTHM_CHOICES_MIN: List<Int> = listOf(10, 15, 20)
    }
}
