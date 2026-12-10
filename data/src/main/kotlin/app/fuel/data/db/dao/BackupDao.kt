package app.fuel.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.PlanTemplateEntity
import app.fuel.data.db.entity.PlanTemplateItemEntity
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.db.entity.SessionSegmentEntity

/**
 * Contenu complet de la base, table par table, **identifiants compris** (export / import, ticket 017) : les
 * références entre tables (produit d'une ligne de modèle, élément d'une prise…) restent valables à l'import.
 */
data class DatabaseContent(
    val products: List<ProductEntity> = emptyList(),
    val templates: List<PlanTemplateEntity> = emptyList(),
    val templateItems: List<PlanTemplateItemEntity> = emptyList(),
    val sessions: List<SessionEntity> = emptyList(),
    val sessionItems: List<SessionItemEntity> = emptyList(),
    val intakes: List<ScheduledIntakeEntity> = emptyList(),
    val feedbacks: List<FeedbackEntity> = emptyList(),
    /** Segments des triathlons (ticket 085-f), par séance puis position ; leur `id` n'est pas gardé à l'import. */
    val segments: List<SessionSegmentEntity> = emptyList()
)

/**
 * Lecture et remplacement de **toute** la base, atomiquement (ticket 017, HIS-5 et ENF-4).
 *
 * [replaceAll] et [wipe] sont transactionnels : une erreur (contrainte violée par un fichier incohérent…) annule
 * tout et laisse la base telle qu'elle était.
 */
@Dao
abstract class BackupDao {
    @Query("SELECT * FROM product ORDER BY id")
    protected abstract suspend fun products(): List<ProductEntity>

    @Query("SELECT * FROM plan_template ORDER BY id")
    protected abstract suspend fun templates(): List<PlanTemplateEntity>

    @Query("SELECT * FROM plan_template_item ORDER BY templateId, productId")
    protected abstract suspend fun templateItems(): List<PlanTemplateItemEntity>

    @Query("SELECT * FROM session ORDER BY id")
    protected abstract suspend fun sessions(): List<SessionEntity>

    @Query("SELECT * FROM session_item ORDER BY id")
    protected abstract suspend fun sessionItems(): List<SessionItemEntity>

    @Query("SELECT * FROM scheduled_intake ORDER BY id")
    protected abstract suspend fun intakes(): List<ScheduledIntakeEntity>

    @Query("SELECT * FROM feedback ORDER BY sessionId")
    protected abstract suspend fun feedbacks(): List<FeedbackEntity>

    @Query("SELECT * FROM session_segment ORDER BY sessionId, position")
    protected abstract suspend fun segments(): List<SessionSegmentEntity>

    /** Instantané cohérent de toute la base (une seule transaction de lecture). */
    @Transaction
    open suspend fun readAll(): DatabaseContent = DatabaseContent(
        products = products(),
        templates = templates(),
        templateItems = templateItems(),
        sessions = sessions(),
        sessionItems = sessionItems(),
        intakes = intakes(),
        feedbacks = feedbacks(),
        segments = segments()
    )

    @Query("DELETE FROM feedback")
    protected abstract suspend fun deleteFeedbacks()

    @Query("DELETE FROM scheduled_intake")
    protected abstract suspend fun deleteIntakes()

    @Query("DELETE FROM session_item")
    protected abstract suspend fun deleteSessionItems()

    @Query("DELETE FROM session_segment")
    protected abstract suspend fun deleteSegments()

    @Query("DELETE FROM session")
    protected abstract suspend fun deleteSessions()

    @Query("DELETE FROM plan_template_item")
    protected abstract suspend fun deleteTemplateItems()

    @Query("DELETE FROM plan_template")
    protected abstract suspend fun deleteTemplates()

    @Query("DELETE FROM product")
    protected abstract suspend fun deleteProducts()

    @Insert
    protected abstract suspend fun insertProducts(products: List<ProductEntity>)

    /** Produits génériques absents (clé `builtInKey` unique : un générique déjà présent est laissé tel quel). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertProductsIfAbsent(products: List<ProductEntity>)

    @Insert
    protected abstract suspend fun insertTemplates(templates: List<PlanTemplateEntity>)

    @Insert
    protected abstract suspend fun insertTemplateItems(items: List<PlanTemplateItemEntity>)

    @Insert
    protected abstract suspend fun insertSessions(sessions: List<SessionEntity>)

    @Insert
    protected abstract suspend fun insertSessionItems(items: List<SessionItemEntity>)

    @Insert
    protected abstract suspend fun insertIntakes(intakes: List<ScheduledIntakeEntity>)

    @Insert
    protected abstract suspend fun insertSegments(segments: List<SessionSegmentEntity>)

    @Insert
    protected abstract suspend fun insertFeedbacks(feedbacks: List<FeedbackEntity>)

    /** Vide toutes les tables, enfants d'abord (clés étrangères). */
    private suspend fun deleteAll() {
        deleteFeedbacks()
        deleteIntakes()
        deleteSessionItems()
        deleteSegments()
        deleteSessions()
        deleteTemplateItems()
        deleteTemplates()
        deleteProducts()
    }

    /**
     * Import (ticket 017) : remplace toute la base par [content], avec ses identifiants, puis ajoute les génériques
     * [builtIns] qui manqueraient (fichier d'une version qui ne les avait pas). Tout ou rien.
     */
    @Transaction
    open suspend fun replaceAll(content: DatabaseContent, builtIns: List<ProductEntity>) {
        deleteAll()
        insertProducts(content.products)
        insertProductsIfAbsent(builtIns.map { it.copy(id = 0) })
        insertTemplates(content.templates)
        insertTemplateItems(content.templateItems)
        insertSessions(content.sessions)
        insertSegments(content.segments.map { it.copy(id = 0) })
        insertSessionItems(content.sessionItems)
        insertIntakes(content.intakes)
        insertFeedbacks(content.feedbacks)
    }

    /** « Supprimer toutes mes données » (ENF-4) : base vide, avec les seuls génériques, comme au premier lancement. */
    @Transaction
    open suspend fun wipe(builtIns: List<ProductEntity>) {
        deleteAll()
        insertProductsIfAbsent(builtIns.map { it.copy(id = 0) })
    }
}
