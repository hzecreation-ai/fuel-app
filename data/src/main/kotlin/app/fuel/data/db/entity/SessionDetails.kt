package app.fuel.data.db.entity

import androidx.room.Embedded
import androidx.room.Relation

/** Séance complète : éléments, prises et ressenti (fiche d'historique, HIS-3 CA2 ; export, HIS-5). */
data class SessionDetails(
    @Embedded val session: SessionEntity,
    @Relation(parentColumn = "id", entityColumn = "sessionId")
    val items: List<SessionItemEntity>,
    @Relation(parentColumn = "id", entityColumn = "sessionId")
    val intakes: List<ScheduledIntakeEntity>,
    @Relation(parentColumn = "id", entityColumn = "sessionId")
    val feedback: FeedbackEntity?
) {
    /** Prises dans l'ordre de l'échéancier (l'ordre de `@Relation` n'est pas garanti). */
    fun orderedIntakes(): List<ScheduledIntakeEntity> =
        intakes.sortedWith(compareBy({ it.plannedOffsetSec }, { it.id }))
}
