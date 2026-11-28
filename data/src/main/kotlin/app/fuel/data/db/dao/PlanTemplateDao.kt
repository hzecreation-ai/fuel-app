package app.fuel.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import app.fuel.data.db.entity.PlanTemplateEntity
import app.fuel.data.db.entity.PlanTemplateItemEntity
import app.fuel.data.db.entity.PlanTemplateWithItems
import kotlinx.coroutines.flow.Flow

/** Accès aux modèles de ravito (RAV-2 CA3). */
@Dao
abstract class PlanTemplateDao {
    @Transaction
    @Query("SELECT * FROM plan_template ORDER BY name COLLATE NOCASE, id")
    abstract fun observeAll(): Flow<List<PlanTemplateWithItems>>

    @Transaction
    @Query("SELECT * FROM plan_template WHERE id = :id")
    abstract fun observeById(id: Long): Flow<PlanTemplateWithItems?>

    /** Tous les modèles avec leurs lignes (export, ticket 017). */
    @Transaction
    @Query("SELECT * FROM plan_template ORDER BY id")
    abstract suspend fun getAll(): List<PlanTemplateWithItems>

    @Query("SELECT createdAt FROM plan_template WHERE id = :id")
    protected abstract suspend fun getCreatedAt(id: Long): Long?

    @Insert
    protected abstract suspend fun insertTemplate(template: PlanTemplateEntity): Long

    @Update
    protected abstract suspend fun updateTemplate(template: PlanTemplateEntity)

    @Insert
    protected abstract suspend fun insertItems(items: List<PlanTemplateItemEntity>)

    @Query("DELETE FROM plan_template_item WHERE templateId = :templateId")
    protected abstract suspend fun deleteItemsOf(templateId: Long)

    @Query("DELETE FROM plan_template WHERE id = :id")
    abstract suspend fun delete(id: Long)

    /**
     * Crée ([PlanTemplateEntity.id] = 0) ou remplace un modèle et toutes ses lignes, atomiquement.
     * Le `templateId` des lignes fournies est ignoré ; à la modification, la date de création d'origine est
     * conservée. Retourne l'identifiant du modèle.
     */
    @Transaction
    open suspend fun save(template: PlanTemplateEntity, items: List<PlanTemplateItemEntity>): Long {
        val createdAt = if (template.id == 0L) null else getCreatedAt(template.id)
        val id = if (createdAt == null) {
            insertTemplate(template)
        } else {
            updateTemplate(template.copy(createdAt = createdAt))
            deleteItemsOf(template.id)
            template.id
        }
        insertItems(items.map { it.copy(templateId = id) })
        return id
    }
}
