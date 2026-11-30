package app.fuel.data.repository

import app.fuel.data.db.dao.ProductDao
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.Stock
import kotlinx.coroutines.flow.Flow

/** Bibliothèque de produits (RAV-1). [clock] renvoie l'heure en epoch ms (injectable pour les tests). */
class ProductRepository(private val dao: ProductDao, private val clock: () -> Long = System::currentTimeMillis) {
    /** Produits non supprimés, favoris d'abord puis par nom. */
    val products: Flow<List<ProductEntity>> = dao.observeActive()

    /** Favoris non supprimés, hors génériques (proposition automatique, RAV-2 CA2 ; ticket 029). */
    val favorites: Flow<List<ProductEntity>> = dao.observeFavorites()

    /** Produit par identifiant, y compris supprimé logiquement. */
    fun product(id: Long): Flow<ProductEntity?> = dao.observeById(id)

    suspend fun get(id: Long): ProductEntity? = dao.getById(id)

    /**
     * Crée un produit de l'utilisateur, avec son stock et son seuil éventuels (ticket 049 ; jamais pour une boisson,
     * décision du porteur) ; retourne son identifiant.
     */
    suspend fun add(product: ProductEntity): Long = dao.insert(
        product.copy(
            id = 0,
            isBuiltIn = false,
            builtInKey = null,
            deletedAt = null,
            stock = product.stock?.takeIf { Stock.tracks(product.type) }?.let(Stock::normalize),
            stockAlertThreshold = product.stockAlertThreshold?.takeIf { Stock.tracks(product.type) }
                ?.let(Stock::normalize)
        )
    )

    /**
     * Modifie les champs éditables d'un produit (nom, type, valeurs, favori, icône et accent, ticket 032 ; seuil
     * d'alerte, ticket 049). Le **stock** n'est pas écrit ici (voir [setStock]). `isBuiltIn`, `builtInKey` et
     * `deletedAt` de [product] sont ignorés : modifier ne restaure pas un produit supprimé. Les séances passées gardent
     * leur instantané. Retourne `false` (rien modifié) si le produit n'existe pas, est un produit générique ou a été
     * supprimé.
     */
    suspend fun update(product: ProductEntity): Boolean = dao.updateEditable(
        id = product.id,
        name = product.name,
        type = product.type,
        carbsG = product.carbsG,
        sodiumMg = product.sodiumMg,
        volumeMl = product.volumeMl,
        caffeineMg = product.caffeineMg,
        fructoseRatio = product.fructoseRatio,
        isFavorite = product.isFavorite,
        icon = product.icon,
        accent = product.accent,
        stockAlertThreshold = product.stockAlertThreshold?.let(Stock::normalize)
    ) > 0

    /**
     * Stock corrigé à la main (ticket 049) : [stock] `null` = plus suivi ; jamais négatif. `false` pour un générique
     * ou un produit supprimé.
     */
    suspend fun setStock(id: Long, stock: Double?): Boolean = dao.setStock(id, stock?.let(Stock::normalize)) > 0

    /** Tous les produits, y compris supprimés logiquement (export, ticket 017). */
    suspend fun allForExport(): List<ProductEntity> = dao.getAll()

    /** Sans effet sur un générique : c'est un modèle de création, pas un produit du plan (ticket 029, CA1). */
    suspend fun setFavorite(id: Long, favorite: Boolean) = dao.setFavorite(id, favorite)

    /** Suppression logique (RAV-1 CA3) : les modèles et séances qui l'utilisent restent lisibles. */
    suspend fun delete(id: Long) = dao.softDelete(id, clock())

    /** Nombre de séances prévues dont le plan utilise ce produit (ticket 027, CA4). */
    suspend fun plannedSessionsUsing(id: Long): Int = dao.countPlannedSessionsUsing(id)
}
