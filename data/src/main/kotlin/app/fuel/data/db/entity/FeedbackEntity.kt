package app.fuel.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import app.fuel.data.model.Symptom

/**
 * Ressenti post-séance (HIS-2), au plus un par séance. [energy] et [digestiveComfort] de 1 à 5 (validés par
 * l'écran, ticket 016) ; [symptoms] encodés en texte par `Converters`. [createdAt] en epoch ms.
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
    val energy: Int,
    val digestiveComfort: Int,
    val symptoms: Set<Symptom> = emptySet(),
    val comment: String? = null,
    val createdAt: Long
)
