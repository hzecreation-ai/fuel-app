package app.fuel.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import app.fuel.data.model.Symptom

/**
 * Ressenti post-séance (HIS-2), au plus un par séance ; échelles du ticket 034 (décision du porteur du 30/11/2026).
 *
 * - [effort] : effort perçu de la séance, de 1 (très facile) à 5 (très difficile) ; `null` = non noté (ressentis
 *   saisis avant le ticket 034, aucune valeur inventée).
 * - [form] : forme à la fin, de 1 (très faible) à 5 (très forte). Les anciens ressentis y portent leur note
 *   d'énergie 1–5, copiée valeur pour valeur par la migration v6 → v7 (même sens, même échelle).
 * - [digestion] : de 1 (rien à signaler) à 4 (j'ai dû ralentir ou m'arrêter) ; `null` pour un ancien ressenti.
 * - [digestiveComfortLegacy] : ancien confort digestif 1–5 (ticket 016), **lecture seule**, jamais converti vers
 *   [digestion] (l'ancienne échelle n'avait pas de repère « impact sur l'effort »). Effacé dès qu'une réponse à
 *   [digestion] le remplace.
 *
 * Bornes vérifiées par l'écran et par l'import (ticket 017) ; [symptoms] encodés en texte par `Converters` ;
 * [createdAt] en epoch ms.
 */
@Entity(
    tableName = "feedback",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class FeedbackEntity(
    @PrimaryKey val sessionId: Long,
    val effort: Int? = null,
    val form: Int? = null,
    val digestion: Int? = null,
    val digestiveComfortLegacy: Int? = null,
    val symptoms: Set<Symptom> = emptySet(),
    val comment: String? = null,
    val createdAt: Long
) {
    /** Toutes les notes présentes sont dans leurs bornes (contrôle de l'import, ticket 017). */
    val isWithinScales: Boolean
        get() = (effort == null || effort in EFFORT_RANGE) &&
            (form == null || form in FORM_RANGE) &&
            (digestion == null || digestion in DIGESTION_RANGE) &&
            (digestiveComfortLegacy == null || digestiveComfortLegacy in LEGACY_COMFORT_RANGE)

    /**
     * Au moins une information : une note, un symptôme ou une note libre non vide (l'appli n'enregistre jamais de
     * ressenti vide ; depuis le ticket 099, un ressenti partiel peut n'avoir que des symptômes ou une note libre ;
     * contrôle de l'import, BUG-174).
     */
    val hasAnyInformation: Boolean
        get() = effort != null || form != null || digestion != null || digestiveComfortLegacy != null ||
            symptoms.isNotEmpty() || !comment.isNullOrBlank()

    companion object {
        /** Effort perçu : très facile, facile, modéré, difficile, très difficile. */
        val EFFORT_RANGE: IntRange = 1..5

        /** Forme à la fin : très faible, faible, normale, forte, très forte. */
        val FORM_RANGE: IntRange = 1..5

        /** Digestion : rien à signaler, gêne légère, gêne marquée, j'ai dû ralentir ou m'arrêter. */
        val DIGESTION_RANGE: IntRange = 1..4

        /** Ancien confort digestif (ticket 016) : très mauvais à parfait. */
        val LEGACY_COMFORT_RANGE: IntRange = 1..5
    }
}
