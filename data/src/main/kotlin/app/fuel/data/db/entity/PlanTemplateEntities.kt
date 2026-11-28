package app.fuel.data.db.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import app.fuel.data.model.Sport

/** Modèle de ravito réutilisable (RAV-2 CA3), ex. « Sortie longue 3 h ». [createdAt] en epoch ms. */
@Entity(tableName = "plan_template")
data class PlanTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sport: Sport,
    val durationMin: Int,
    val createdAt: Long
)

/**
 * Ligne d'un modèle : un produit et sa quantité (en unités, fractions possibles : une demi-barre).
 * Supprimer le modèle supprime ses lignes ; un produit référencé n'est supprimé que logiquement.
 */
@Entity(
    tableName = "plan_template_item",
    primaryKeys = ["templateId", "productId"],
    foreignKeys = [
        ForeignKey(
            entity = PlanTemplateEntity::class,
            parentColumns = ["id"],
            childColumns = ["templateId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("productId")]
)
data class PlanTemplateItemEntity(val templateId: Long, val productId: Long, val quantity: Double)

/** Modèle avec ses lignes. */
data class PlanTemplateWithItems(
    @Embedded val template: PlanTemplateEntity,
    @Relation(parentColumn = "id", entityColumn = "templateId")
    val items: List<PlanTemplateItemEntity>
)
