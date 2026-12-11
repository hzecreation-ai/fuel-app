package app.fuel.data.db.entity

import androidx.room.Embedded
import androidx.room.Relation

/**
 * Séance complète : éléments, prises et ressenti (fiche d'historique, HIS-3 CA2 ; export, HIS-5).
 *
 * [segments] (BUG-216) : segments d'un triathlon (vides pour une séance simple), lus par le bilan de la fiche pour
 * la boisson de chaque segment ; ordre non garanti (trier par `position`).
 */
data class SessionDetails(
    @Embedded val session: SessionEntity,
    @Relation(parentColumn = "id", entityColumn = "sessionId")
    val items: List<SessionItemEntity>,
    @Relation(parentColumn = "id", entityColumn = "sessionId")
    val intakes: List<ScheduledIntakeEntity>,
    @Relation(parentColumn = "id", entityColumn = "sessionId")
    val feedback: FeedbackEntity?,
    @Relation(parentColumn = "id", entityColumn = "sessionId")
    val segments: List<SessionSegmentEntity> = emptyList()
) {
    /** Prises dans l'ordre de l'échéancier (l'ordre de `@Relation` n'est pas garanti). */
    fun orderedIntakes(): List<ScheduledIntakeEntity> =
        intakes.sortedWith(compareBy({ it.plannedOffsetSec }, { it.id }))
}
