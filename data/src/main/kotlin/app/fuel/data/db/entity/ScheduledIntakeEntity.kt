package app.fuel.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakeStatus

/**
 * Prise planifiée de l'échéancier (RAP-1) ; remplacera la persistance provisoire du PoC des rappels
 * (SharedPreferences `reminder_poc`, ticket 015).
 *
 * Une prise ajoutée à la main pendant ou après la séance est une ligne au statut `TAKEN` sans [sessionItemId]
 * (hypothèse ticket 008) : le réalisé (HIS-1 CA2) reste la somme des prises `TAKEN`.
 *
 * @property plannedOffsetSec décalage depuis le départ de la séance, hors pauses (s).
 * @property label texte du rappel, au plus [LABEL_MAX_LENGTH] caractères (RAP-2 CA2) ; non tronqué ici.
 * @property firedAtElapsed horloge `elapsedRealtime` au déclenchement (ms), pour mesurer la dérive (RAP-1 CA2).
 * @property firedAtWall heure murale au déclenchement (epoch ms).
 * @property actedAt heure de l'action « Pris » / « Sauté » (epoch ms).
 * @property portionsJson part de chaque produit dans la prise et ce qui en a été retiré du stock (liste
 * `IntakePortion`, ticket 049, schéma v8) ; `null` = prise sans produit connu (ajout manuel, prise enregistrée avant la
 * v8), jamais décomptée.
 */
@Entity(
    tableName = "scheduled_intake",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = SessionItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionItemId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["sessionId", "plannedOffsetSec"]), Index("sessionItemId")]
)
data class ScheduledIntakeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val sessionItemId: Long? = null,
    val plannedOffsetSec: Int,
    val kind: IntakeKind,
    val label: String,
    val carbsG: Double,
    val waterMl: Double,
    val sodiumMg: Double,
    val status: IntakeStatus = IntakeStatus.PENDING,
    val firedAtElapsed: Long? = null,
    val firedAtWall: Long? = null,
    val actedAt: Long? = null,
    val portionsJson: String? = null,
    // v10 (ticket 085-b, ADR 014) : position du segment de la prise ; `null` pour une séance simple. [plannedOffsetSec]
    // reste sur l'axe de temps global de la séance.
    val segmentPosition: Int? = null
) {
    companion object {
        /** Longueur maximale d'un libellé relayé sur la montre / le compteur (RAP-2 CA2). */
        const val LABEL_MAX_LENGTH: Int = 40
    }
}
