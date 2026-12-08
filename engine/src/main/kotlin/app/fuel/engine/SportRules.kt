package app.fuel.engine

import kotlinx.serialization.Serializable

// RÈGLE (ADR 013 § 1, ticket 111) : les valeurs par défaut du constructeur de [SportRules] sont les **règles
// communes du moteur v7** et ne changent JAMAIS. Un bloc `sportRules` absent (paramètres enregistrés avant le ticket
// 111) ou un sport absent du bloc se relisent avec ces valeurs : changer l'une d'elles changerait en silence le
// recalcul des séances passées (PRO-3 CA2). Une nouvelle règle passe par [SportRules.defaultFor] et une nouvelle
// `ENGINE_VERSION`.

/** Politique de prise pendant l'effort d'un sport. */
enum class DuringEffortPolicy {
    /** Prises pendant l'effort (vélo, course, trail). */
    ALWAYS,

    /** Jamais de prise pendant l'effort : tout est reporté avant / après. */
    NEVER,

    /**
     * Prises seulement si un ravitaillement est déclaré dans l'entrée. Le champ « ravitaillement » de `SessionInput`
     * arrive avec la natation (084) : d'ici là, aucune prise pendant (raison `NO_FEED_SUPPORT`).
     */
    WITH_FEED_SUPPORT
}

/** Source de la perte sudorale. */
enum class SweatSource {
    /** Table actuelle : température et humidité de l'air. */
    AIR,

    /** Température de l'eau et combinaison : **refusée** tant que la natation (084) n'apporte pas sa table. */
    WATER
}

/**
 * Règles d'un sport lues par le moteur pour calculer (ADR 013 § 1, ticket 111), enregistrées avec la séance dans
 * `EngineParameters.sportRules`. `SportRules()` = règles communes = exactement le calcul du moteur v7.
 *
 * @property duringEffort politique de prise pendant l'effort. Commun : [DuringEffortPolicy.ALWAYS].
 * @property minDurationForIntakesMinutes en dessous de cette durée retenue, aucune prise pendant. Commun : 0.
 * @property carbSoftCapGramsPerHour plafond des glucides propre au sport, **en plus** de celui de la méthode (le plus
 * bas des deux) ; `null` = pas de plafond propre. Commun : `null`.
 * @property trainedGutCarbSoftCapGramsPerHour même plafond quand l'intestin est entraîné ; `null` = celui de
 * [carbSoftCapGramsPerHour]. Commun : `null`.
 * @property intakeIntervalMinutes intervalle par défaut des prises ; `null` = `schedule.defaultIntervalMinutes`.
 * Commun : `null`.
 * @property noCarbFirstMinutes / [noCarbLastMinutes] fenêtres sans prise au début / à la fin ; `null` = valeurs de
 * `schedule`. Commun : `null`.
 * @property continuousHydration piste « boire en continu » (ticket 028) proposée. Commun : vrai. Lue par les
 * appelants (`rulesFor(sport)`) : `ScheduleParameters` n'a pas de champ pour elle (voir `scheduleFor`).
 * @property sweatSource source de la perte sudorale. Commun : [SweatSource.AIR] ; [SweatSource.WATER] refusée.
 * @property maxWaterMlPerHour plafond d'eau propre au sport, en plus des garde-fous existants (1 200 mL/h, 80 % de la
 * perte) ; `null` = aucun. Commun : `null`.
 */
@Serializable
data class SportRules(
    val duringEffort: DuringEffortPolicy = DuringEffortPolicy.ALWAYS,
    val minDurationForIntakesMinutes: Double = 0.0,
    val carbSoftCapGramsPerHour: Double? = null,
    val trainedGutCarbSoftCapGramsPerHour: Double? = null,
    val intakeIntervalMinutes: Double? = null,
    val noCarbFirstMinutes: Double? = null,
    val noCarbLastMinutes: Double? = null,
    val continuousHydration: Boolean = true,
    val sweatSource: SweatSource = SweatSource.AIR,
    val maxWaterMlPerHour: Double? = null
) {
    init {
        require(minDurationForIntakesMinutes.isFinite() && minDurationForIntakesMinutes >= 0.0) {
            "minDurationForIntakesMinutes must be finite and >= 0"
        }
        val positives = listOfNotNull(
            carbSoftCapGramsPerHour,
            trainedGutCarbSoftCapGramsPerHour,
            intakeIntervalMinutes,
            maxWaterMlPerHour
        )
        require(positives.all(::isPositiveFinite)) { "sport caps and interval must be finite and > 0" }
        require(listOfNotNull(noCarbFirstMinutes, noCarbLastMinutes).all { it.isFinite() && it >= 0.0 }) {
            "no-carb windows must be finite and >= 0"
        }
        if (carbSoftCapGramsPerHour != null && trainedGutCarbSoftCapGramsPerHour != null) {
            require(trainedGutCarbSoftCapGramsPerHour >= carbSoftCapGramsPerHour) {
                "trained gut carb cap must be >= the sport carb cap"
            }
        }
        // Ticket 111 : la table de sudation dans l'eau arrive avec la natation (084).
        require(sweatSource == SweatSource.AIR) { "sweatSource WATER needs the water sweat table (ticket 084)" }
    }

    /** Plafond des glucides propre au sport pour cet athlète, ou `null` s'il n'y en a pas. */
    fun carbSoftCapFor(trainedGut: Boolean): Double? =
        if (trainedGut) trainedGutCarbSoftCapGramsPerHour ?: carbSoftCapGramsPerHour else carbSoftCapGramsPerHour

    companion object {
        /** Règles communes (= `SportRules()`), repli de `EngineParameters.rulesFor`. */
        val COMMON: SportRules = SportRules()

        /**
         * Règles par défaut de [sport] pour la version actuelle du moteur. `when` exhaustif sans `else` (ADR 010) :
         * ajouter un sport oblige à choisir ses règles.
         */
        fun defaultFor(sport: Sport): SportRules = when (sport) {
            Sport.CYCLING -> SportRules()
            Sport.RUNNING -> SportRules()
            Sport.TRAIL -> SportRules()
        }
    }
}
