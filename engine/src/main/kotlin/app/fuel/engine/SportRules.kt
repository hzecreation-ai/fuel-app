package app.fuel.engine

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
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
     * Prises seulement si un ravitaillement est déclaré dans l'entrée (`SessionInput.feedSupport`, ticket 084-b), et
     * alors selon la durée minimale ; sans ravitaillement, aucune prise pendant (raison `NO_FEED_SUPPORT`).
     */
    WITH_FEED_SUPPORT
}

/** Source de la perte sudorale. */
enum class SweatSource {
    /** Table actuelle : température et humidité de l'air. */
    AIR,

    /** Température de l'eau et combinaison : table `HydrationParameters.waterSweat` (ticket 084-b). */
    WATER
}

/**
 * Collation glucidique prescrite **avant** une séance (ticket 084-c, décision D4 ; décision PO du 08/12/2026, Q8) :
 * de [minCarbGrams] à [maxCarbGrams] g de glucides dans les [withinMinutesBefore] minutes qui précèdent, pour une
 * séance d'au moins [fromMinutes] minutes (seuil **inclus** : « à partir de »).
 */
@Serializable
data class CarbSnackRule(
    val fromMinutes: Double,
    val minCarbGrams: Double,
    val maxCarbGrams: Double,
    val withinMinutesBefore: Double
) {
    init {
        require(fromMinutes.isFinite() && fromMinutes >= 0.0) { "snack threshold must be finite and >= 0" }
        require(isPositiveFinite(minCarbGrams) && isPositiveFinite(maxCarbGrams) && maxCarbGrams >= minCarbGrams) {
            "invalid snack carb range"
        }
        require(isPositiveFinite(withinMinutesBefore)) { "snack window must be finite and > 0" }
    }
}

/**
 * Règles d'un sport lues par le moteur pour calculer (ADR 013 § 1, ticket 111), enregistrées avec la séance dans
 * `EngineParameters.sportRules`. `SportRules()` = règles communes = exactement le calcul du moteur v7.
 *
 * @property duringEffort politique de prise pendant l'effort. Commun : [DuringEffortPolicy.ALWAYS].
 * @property minDurationForIntakesMinutes prises pendant seulement si la durée retenue est **strictement** supérieure
 * (décision PO du 08/12/2026, Q3 : à 90 min pile, aucune prise). Commun : 0 (toute séance acceptée, durée ≥ 1 min).
 * @property carbSoftCapGramsPerHour plafond des glucides propre au sport, **en plus** de celui de la méthode (le plus
 * bas des deux) ; `null` = pas de plafond propre. Commun : `null`.
 * @property trainedGutCarbSoftCapGramsPerHour même plafond quand l'intestin est entraîné ; `null` = celui de
 * [carbSoftCapGramsPerHour]. Commun : `null`.
 * @property intakeIntervalMinutes intervalle par défaut des prises ; `null` = `schedule.defaultIntervalMinutes`.
 * Défini, il **prime sur la préférence d'intervalle du profil** (décision PO du 08/12/2026, Q1 ;
 * `EngineParameters.intervalFor`). Commun : `null`.
 * @property noCarbFirstMinutes / [noCarbLastMinutes] fenêtres sans prise au début / à la fin ; `null` = valeurs de
 * `schedule`. Commun : `null`.
 * @property continuousHydration piste « boire en continu » (ticket 028) proposée. Commun : vrai. Faux : l'eau plate et
 * le sel de l'échéancier suivent la même fenêtre que les glucides (`ScheduleParameters.windowsApplyToAllIntakes`,
 * ticket 084-c, décision PO du 08/12/2026 liée à Q2).
 * @property sweatSource source de la perte sudorale. Commun : [SweatSource.AIR].
 * @property maxWaterMlPerHour plafond d'eau propre au sport, en plus des garde-fous existants (1 200 mL/h, 80 % de la
 * perte) ; `null` = aucun. Commun : `null`.
 * @property trainedGutCarbSoftCapAfterMinutes le plafond « intestin entraîné » ne s'applique que si la durée retenue est
 * **strictement** supérieure (ticket 084-c ; décision PO du 08/12/2026, Q4 : à 150 min pile, plafond du sport) ;
 * `null` = quelle que soit la durée. Commun : `null`.
 * @property minIntakeIntervalMinutes / [maxIntakeIntervalMinutes] bornes de l'intervalle modifiable des prises
 * (ticket 084-c, CA3 ter, validé par le porteur le 08/12/2026) ; `null` = bornes de `schedule`. Commun : `null`.
 * @property beforeMealAndWaterFromMinutes conseils « avant » (repas ou collation riche en glucides 2 à 3 h avant ; grand
 * verre d'eau au moins 2 h avant) pour une séance d'au moins cette durée (ticket 084-c, D4 ; PO 08/12, Q8) ; `null` =
 * aucun. Commun : `null`.
 * @property beforeCarbSnack collation glucidique dans l'heure avant ([CarbSnackRule]) ; `null` = aucune. Commun : `null`.
 * @property afterThirstAndMealFromMinutes conseils « après » (boire selon sa soif ; repas habituel) pour une séance
 * d'au moins cette durée, en plus de la récupération CAL-3 (PO 08/12, Q9) ; `null` = aucun. Commun : `null`.
 * @property escortWithoutFeedSupportAfterMinutes message « prévois un accompagnateur » pour une séance qui dure
 * **strictement** plus que cette durée, dans une variante d'eau où un ravitaillement est possible mais non déclaré
 * (eau libre ; jamais en piscine : PO 08/12, Q3 et Q8) ; `null` = jamais. Commun : `null`.
 * @property maxCarbsPerIntakeGrams glucides au plus **par arrêt** (ticket 119, moteur v9 ; chaque prise s'avale d'un coup,
 * à l'arrêt) : la cible pendant est ramenée à ce plafond × arrêts de la fenêtre à l'intervalle du sport ÷ durée
 * (`SessionEngine`), et l'échéancier avertit au-delà de la tolérance des jauges (`ScheduleParameters.largeIntakeCarbsGrams`,
 * `EngineParameters.scheduleFor`). Défini, il exige [intakeIntervalMinutes] (le plafond ne dépend pas de la préférence
 * du profil). `null` = aucun. Commun : `null`.
 * @property maxWaterPerIntakeMl eau au plus par arrêt (ticket 119), même règle que [maxCarbsPerIntakeGrams] pour l'eau
 * conseillée ; le sodium et la perte de poids attendue suivent l'eau retenue. `null` = aucun. Commun : `null`.
 * Ces deux champs ne sont jamais écrits quand ils sont nuls ([EncodeDefault.Mode.NEVER], précédent
 * `ScheduleParameters.windowsApplyToAllIntakes`) : les règles communes gardent exactement leur JSON du moteur v8 ; relus
 * absents, ils valent `null` (valeur commune, jamais modifiée).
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
    val maxWaterMlPerHour: Double? = null,
    val trainedGutCarbSoftCapAfterMinutes: Double? = null,
    val minIntakeIntervalMinutes: Double? = null,
    val maxIntakeIntervalMinutes: Double? = null,
    val beforeMealAndWaterFromMinutes: Double? = null,
    val beforeCarbSnack: CarbSnackRule? = null,
    val afterThirstAndMealFromMinutes: Double? = null,
    val escortWithoutFeedSupportAfterMinutes: Double? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val maxCarbsPerIntakeGrams: Double? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val maxWaterPerIntakeMl: Double? = null
) {
    init {
        require(minDurationForIntakesMinutes.isFinite() && minDurationForIntakesMinutes >= 0.0) {
            "minDurationForIntakesMinutes must be finite and >= 0"
        }
        val positives = listOfNotNull(
            carbSoftCapGramsPerHour,
            trainedGutCarbSoftCapGramsPerHour,
            intakeIntervalMinutes,
            maxWaterMlPerHour,
            minIntakeIntervalMinutes,
            maxIntakeIntervalMinutes,
            maxCarbsPerIntakeGrams,
            maxWaterPerIntakeMl
        )
        require(positives.all(::isPositiveFinite)) { "sport caps and interval must be finite and > 0" }
        require(listOfNotNull(noCarbFirstMinutes, noCarbLastMinutes).all { it.isFinite() && it >= 0.0 }) {
            "no-carb windows must be finite and >= 0"
        }
        val thresholds = listOfNotNull(
            trainedGutCarbSoftCapAfterMinutes,
            beforeMealAndWaterFromMinutes,
            afterThirstAndMealFromMinutes,
            escortWithoutFeedSupportAfterMinutes
        )
        require(thresholds.all { it.isFinite() && it >= 0.0 }) { "duration thresholds must be finite and >= 0" }
        if (carbSoftCapGramsPerHour != null && trainedGutCarbSoftCapGramsPerHour != null) {
            require(trainedGutCarbSoftCapGramsPerHour >= carbSoftCapGramsPerHour) {
                "trained gut carb cap must be >= the sport carb cap"
            }
        }
        if (minIntakeIntervalMinutes != null && maxIntakeIntervalMinutes != null) {
            require(maxIntakeIntervalMinutes >= minIntakeIntervalMinutes) { "invalid sport interval range" }
        }
        // Ticket 119 : le nombre d'arrêts se compte à l'intervalle du sport, jamais à la préférence du profil.
        if (maxCarbsPerIntakeGrams != null || maxWaterPerIntakeMl != null) {
            require(intakeIntervalMinutes != null) { "a per-intake cap needs the sport intake interval" }
            // BUG-209 : la limite par arrêt de la composition (`StopLimits`) suppose l'eau plate sur les mêmes arrêts que
            // les glucides (`ScheduleParameters.windowsApplyToAllIntakes`, vrai sans piste « boire en continu »).
            require(!continuousHydration) { "a per-intake cap needs intakes at stops only (no continuous hydration)" }
        }
    }

    /**
     * Plafond des glucides propre au sport pour cet athlète, ou `null` s'il n'y en a pas. Le plafond « intestin
     * entraîné » ne vaut que si la séance dure strictement plus que [trainedGutCarbSoftCapAfterMinutes] (quand il est
     * défini) ; [durationMinutes] inconnue (durée estimée d'un parcours) : plafond du sport.
     */
    fun carbSoftCapFor(trainedGut: Boolean, durationMinutes: Double? = null): Double? {
        val after = trainedGutCarbSoftCapAfterMinutes
        val longEnough = after == null || (durationMinutes != null && durationMinutes > after)
        return if (trainedGut && longEnough) {
            trainedGutCarbSoftCapGramsPerHour ?: carbSoftCapGramsPerHour
        } else {
            carbSoftCapGramsPerHour
        }
    }

    companion object {
        /** Règles communes (= `SportRules()`), repli de `EngineParameters.rulesFor`. */
        val COMMON: SportRules = SportRules()

        /**
         * Règles de la natation (ticket 084-c ; réponses du PO du 08/12/2026, décisions du porteur des 07 et 08/12/2026 ;
         * valeurs et statuts dans `engine/SOURCES.md`, section « Natation ») :
         * - prises pendant seulement avec un ravitaillement déclaré (eau libre), et au-delà de 90 min (Q3) ;
         * - glucides : matrice du ressenti sans plancher (Q5), plafonnée à 60 g/h, 90 g/h « intestin entraîné »
         *   seulement au-delà de 150 min (Q4) ;
         * - prises toutes les 30 min (prime sur la préférence du profil, Q1), modifiable de 20 à 45 min (porteur,
         *   08/12), rien avant 45 min, fin commune de 15 min (Q2) ; eau plate et sel dans la même fenêtre ;
         * - sudation d'après l'eau (084-b), eau pendant ≤ 400 mL/h ;
         * - conseils avant (repas, verre d'eau : toutes les séances ; collation 30–60 g dans l'heure avant à partir de
         *   75 min, Q8), après (soif, repas habituel, Q9) ; message « accompagnateur » au-delà de 120 min (Q3) ;
         * - moteur v9 (ticket 119 ; recette PO du 084-j, décision du porteur du 09/12/2026) : au plus 60 g de glucides et
         *   300 mL d'eau par arrêt [P] ; la cible pendant est réduite d'autant quand la séance a peu d'arrêts.
         */
        private val SWIMMING_RULES: SportRules = SportRules(
            duringEffort = DuringEffortPolicy.WITH_FEED_SUPPORT,
            minDurationForIntakesMinutes = 90.0,
            carbSoftCapGramsPerHour = 60.0,
            trainedGutCarbSoftCapGramsPerHour = 90.0,
            intakeIntervalMinutes = 30.0,
            noCarbFirstMinutes = 45.0,
            noCarbLastMinutes = null,
            continuousHydration = false,
            sweatSource = SweatSource.WATER,
            maxWaterMlPerHour = 400.0,
            trainedGutCarbSoftCapAfterMinutes = 150.0,
            minIntakeIntervalMinutes = 20.0,
            maxIntakeIntervalMinutes = 45.0,
            beforeMealAndWaterFromMinutes = 0.0,
            beforeCarbSnack = CarbSnackRule(
                fromMinutes = 75.0,
                minCarbGrams = 30.0,
                maxCarbGrams = 60.0,
                withinMinutesBefore = 60.0
            ),
            afterThirstAndMealFromMinutes = 0.0,
            escortWithoutFeedSupportAfterMinutes = 120.0,
            maxCarbsPerIntakeGrams = 60.0,
            maxWaterPerIntakeMl = 300.0
        )

        /**
         * Règles par défaut de [sport] pour la version actuelle du moteur. `when` exhaustif sans `else` (ADR 010) :
         * ajouter un sport oblige à choisir ses règles.
         */
        fun defaultFor(sport: Sport): SportRules = when (sport) {
            Sport.CYCLING -> SportRules()
            Sport.RUNNING -> SportRules()
            Sport.TRAIL -> SportRules()
            Sport.SWIMMING -> SWIMMING_RULES
        }
    }
}
