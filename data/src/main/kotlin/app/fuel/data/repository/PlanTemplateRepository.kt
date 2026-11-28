package app.fuel.data.repository

import app.fuel.data.db.dao.PlanTemplateDao
import app.fuel.data.db.entity.PlanTemplateEntity
import app.fuel.data.db.entity.PlanTemplateItemEntity
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.data.model.Sport
import kotlinx.coroutines.flow.Flow

/** Modèles de ravito réutilisables (RAV-2 CA3). */
class PlanTemplateRepository(
    private val dao: PlanTemplateDao,
    private val clock: () -> Long = System::currentTimeMillis
) {
    val templates: Flow<List<PlanTemplateWithItems>> = dao.observeAll()

    fun template(id: Long): Flow<PlanTemplateWithItems?> = dao.observeById(id)

    /**
     * Crée un modèle ([id] = 0) ou remplace un modèle existant ; [quantities] associe l'identifiant d'un produit
     * à sa quantité (en unités). Retourne l'identifiant du modèle.
     */
    suspend fun save(name: String, sport: Sport, durationMin: Int, quantities: Map<Long, Double>, id: Long = 0): Long {
        val template = PlanTemplateEntity(
            id = id,
            name = name,
            sport = sport,
            durationMin = durationMin,
            createdAt = clock()
        )
        val items = quantities.map { (productId, quantity) ->
            PlanTemplateItemEntity(templateId = id, productId = productId, quantity = quantity)
        }
        return dao.save(template, items)
    }

    suspend fun delete(id: Long) = dao.delete(id)

    /** Tous les modèles avec leurs lignes (export, ticket 017). */
    suspend fun allForExport(): List<PlanTemplateWithItems> = dao.getAll()
}
