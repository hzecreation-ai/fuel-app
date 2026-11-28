package app.fuel.engine

import kotlinx.serialization.Serializable

/**
 * Paramètres de l'échéancier des prises (RAV-4, RAP-2 CA2, architecture §6.5, ticket 007). **À valider (D1).**
 *
 * @property defaultIntervalMinutes intervalle entre deux prises. Défaut 20 min (RAV-4 CA1, hypothèse des besoins).
 * @property minIntervalMinutes / [maxIntervalMinutes] intervalles acceptés. Défaut 5–120 min (garde-fous).
 * @property noCarbFirstMinutes aucune prise de glucides avant. Défaut 10 min (RAV-4 CA2, hypothèse des besoins).
 * @property noCarbLastMinutes aucune prise de glucides dans les dernières minutes. Défaut 15 min (RAV-4 CA2).
 * @property maxLabelLength longueur maximale d'un libellé de prise. Défaut 40 caractères (RAP-2 CA2, relais montre).
 * @property minDurationMinutes / [maxDurationMinutes] durées acceptées. Défaut 1 min – 48 h.
 * @property maxQuantity quantité maximale d'une ligne (unités). Défaut 1 000, comme la composition (BUG-011).
 * @property maxIntakes nombre maximal de prises d'un échéancier. Défaut 600 : au-dessus des 575 créneaux possibles
 * (48 h toutes les 5 min), donc atteint seulement par des ajouts manuels (BUG-011). Les rappels n'en programment
 * que les prochaines (ticket 015, limite Android des alarmes).
 */
@Serializable
data class ScheduleParameters(
    val defaultIntervalMinutes: Double = 20.0,
    val minIntervalMinutes: Double = 5.0,
    val maxIntervalMinutes: Double = 120.0,
    val noCarbFirstMinutes: Double = 10.0,
    val noCarbLastMinutes: Double = 15.0,
    val maxLabelLength: Int = 40,
    val minDurationMinutes: Double = 1.0,
    val maxDurationMinutes: Double = 48.0 * 60.0,
    val maxQuantity: Double = 1_000.0,
    val maxIntakes: Int = 600
) {
    init {
        val positives =
            listOf(minIntervalMinutes, maxIntervalMinutes, minDurationMinutes, maxDurationMinutes, maxQuantity)
        require(maxIntakes > 0) { "maxIntakes must be > 0" }
        require(positives.all(::isPositiveFinite)) { "schedule parameters must be finite and > 0" }
        require(maxIntervalMinutes >= minIntervalMinutes) { "invalid interval range" }
        require(defaultIntervalMinutes in minIntervalMinutes..maxIntervalMinutes) { "default interval out of range" }
        require(noCarbFirstMinutes.isFinite() && noCarbFirstMinutes >= 0.0) { "noCarbFirstMinutes must be >= 0" }
        require(noCarbLastMinutes.isFinite() && noCarbLastMinutes >= 0.0) { "noCarbLastMinutes must be >= 0" }
        require(maxLabelLength >= MIN_LABEL_LENGTH) { "maxLabelLength must be >= $MIN_LABEL_LENGTH" }
        require(maxDurationMinutes > minDurationMinutes) { "invalid duration range" }
    }

    companion object {
        /** En dessous, un libellé lisible (« Gel… ») n'est plus possible. */
        const val MIN_LABEL_LENGTH: Int = 8
    }
}
