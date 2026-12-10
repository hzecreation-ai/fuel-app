package app.fuel.engine.session

/**
 * Conseils rendus par le moteur avec une séance (ticket 084-c, décision D4 de l'architecte) : avant, après, et
 * avertissement propre à la séance. Seulement des **codes** et des quantités lues dans les règles du sport ; les textes,
 * tutoyés, sont dans l'appli (ENF-6). Règles communes (vélo, course, trail) : [NONE]. La récupération CAL-3 reste dans
 * `SessionCarbs.recovery`, rendue pour tous les sports (décision PO du 08/12/2026, Q9).
 *
 * @property before conseils « avant », dans l'ordre d'affichage.
 * @property snack collation glucidique dans l'heure avant, quand [BeforeAdvice.CARB_SNACK] est dans [before].
 * @property after conseils « après » (en plus de la récupération CAL-3), dans l'ordre d'affichage.
 * @property warnings avertissements propres à la séance (et non au calcul des cibles).
 */
data class SessionAdvice(
    val before: List<BeforeAdvice> = emptyList(),
    val snack: CarbSnackAdvice? = null,
    val after: List<AfterAdvice> = emptyList(),
    val warnings: List<AdviceWarning> = emptyList()
) {
    companion object {
        /** Aucun conseil (règles communes). */
        val NONE: SessionAdvice = SessionAdvice()
    }
}

/** Conseils « avant » la séance (natation, ticket 084-c ; décision PO du 08/12/2026, Q8). */
enum class BeforeAdvice {
    /** Repas ou collation riche en glucides 2 à 3 h avant. */
    CARB_MEAL,

    /** Grand verre d'eau au moins 2 h avant. */
    WATER_GLASS,

    /** Collation glucidique dans l'heure avant (quantités : [SessionAdvice.snack]). */
    CARB_SNACK
}

/** Conseils « après » la séance, en plus de la récupération CAL-3 (natation, ticket 084-c ; PO 08/12, Q9). */
enum class AfterAdvice {
    /** Boire selon sa soif (jamais un volume chiffré ni « bois beaucoup » : CA14 du 084). */
    DRINK_TO_THIRST,

    /** Puis le repas habituel. */
    USUAL_MEAL
}

/** Avertissements propres à une séance (ticket 084-c). */
enum class AdviceWarning {
    /**
     * Longue séance (au-delà du seuil de `SportRules.escortWithoutFeedSupportAfterMinutes`) dans une variante d'eau où
     * un ravitaillement est possible mais non déclaré (eau libre) : prévoir un accompagnateur (CA6 du 084).
     */
    ESCORT_WITHOUT_FEED_SUPPORT
}

/**
 * Collation prescrite avant la séance : de [minCarbGrams] à [maxCarbGrams] g de glucides dans les
 * [withinMinutesBefore] minutes qui précèdent (`SportRules.beforeCarbSnack`).
 *
 * @property latestMinutesBefore à prendre au plus tard ce nombre de minutes avant le départ (triathlon, ticket 085-c :
 * `MultisportParameters.snackLatestMinutesBefore`) ; `null` pour une séance simple (aucune limite).
 */
data class CarbSnackAdvice(
    val minCarbGrams: Double,
    val maxCarbGrams: Double,
    val withinMinutesBefore: Double,
    val latestMinutesBefore: Double? = null
)
