package app.fuel.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.fuel.data.model.ProductSnapshot

/**
 * Produit emporté pour une séance, avec son **instantané** ([productSnapshotJson], cf. [ProductSnapshot]) :
 * c'est l'instantané, pas le produit courant, qui fait foi pour l'affichage de la séance (RAV-1 CA3).
 *
 * @property productId produit d'origine (encore présent après une suppression logique) ; `null` si la ligne
 * produit a disparu (import, purge).
 */
@Entity(
    tableName = "session_item",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("sessionId"), Index("productId")]
)
data class SessionItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val productId: Long?,
    val productSnapshotJson: String,
    val quantity: Double,
    // v10 (ticket 085-b, ADR 014) : position du segment où le produit est emporté (bidon vélo, flasque course) ;
    // `null` pour une séance simple.
    val segmentPosition: Int? = null
)
