package app.fuel.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductType
import app.fuel.data.model.Stock
import app.fuel.data.model.StockChange
import kotlinx.coroutines.flow.Flow

/** Accès aux produits (RAV-1). Les listes n'incluent jamais les produits supprimés logiquement. */
@Dao
interface ProductDao {
    @Query("SELECT * FROM product WHERE deletedAt IS NULL ORDER BY isFavorite DESC, name COLLATE NOCASE, id")
    fun observeActive(): Flow<List<ProductEntity>>

    /** Favoris de l'utilisateur ; un générique (modèle, ticket 029) n'en fait jamais partie. */
    @Query(
        """
        SELECT * FROM product WHERE deletedAt IS NULL AND isFavorite = 1 AND isBuiltIn = 0
        ORDER BY name COLLATE NOCASE, id
        """
    )
    fun observeFavorites(): Flow<List<ProductEntity>>

    /** Produit par identifiant, **y compris** supprimé logiquement (lecture d'un modèle ou d'une séance). */
    @Query("SELECT * FROM product WHERE id = :id")
    fun observeById(id: Long): Flow<ProductEntity?>

    @Query("SELECT * FROM product WHERE id = :id")
    suspend fun getById(id: Long): ProductEntity?

    @Insert
    suspend fun insert(product: ProductEntity): Long

    /** Tous les produits, **y compris** supprimés logiquement (export, ticket 017). */
    @Query("SELECT * FROM product ORDER BY id")
    suspend fun getAll(): List<ProductEntity>

    /**
     * Modifie les champs éditables par l'utilisateur ; ne touche jamais à `isBuiltIn`, `builtInKey` ni
     * `deletedAt`. Seuls les produits **de l'utilisateur, non supprimés** sont modifiés (revue 012) : un générique
     * ou un produit supprimé reste tel quel. Retourne le nombre de lignes modifiées.
     *
     * Le stock n'est pas modifié ici (ticket 049) : il est décompté par les prises pendant que l'éditeur est ouvert,
     * et ne s'écrit que s'il a été changé à la main ([setStock]). Le seuil d'alerte, lui, n'est jamais décompté.
     * Une boisson n'a ni stock ni seuil (décision du porteur, ticket 049) : passer en boisson les efface.
     */
    @Query(
        """
        UPDATE product SET name = :name, type = :type, carbsG = :carbsG, sodiumMg = :sodiumMg,
            volumeMl = :volumeMl, caffeineMg = :caffeineMg, fructoseRatio = :fructoseRatio, isFavorite = :isFavorite,
            icon = :icon, accent = :accent,
            stock = CASE WHEN :type = 'DRINK' THEN NULL ELSE stock END,
            stockAlertThreshold = CASE WHEN :type = 'DRINK' THEN NULL ELSE :stockAlertThreshold END
        WHERE id = :id AND isBuiltIn = 0 AND deletedAt IS NULL
        """
    )
    suspend fun updateEditable(
        id: Long,
        name: String,
        type: ProductType,
        carbsG: Double,
        sodiumMg: Double?,
        volumeMl: Double?,
        caffeineMg: Double?,
        fructoseRatio: Double?,
        isFavorite: Boolean,
        icon: ProductIcon?,
        accent: ProductAccent?,
        stockAlertThreshold: Double?
    ): Int

    /**
     * Stock corrigé à la main (ticket 049, CA1–CA2) : `null` = non suivi. Seulement pour un produit de l'utilisateur
     * non supprimé, jamais pour une boisson ; retourne le nombre de lignes modifiées.
     */
    @Query(
        "UPDATE product SET stock = :stock WHERE id = :id AND isBuiltIn = 0 AND deletedAt IS NULL AND type != 'DRINK'"
    )
    suspend fun setStock(id: Long, stock: Double?): Int

    /**
     * Enregistrement de l'éditeur (ticket 049, BUG-078), en **une seule transaction** : champs éditables
     * ([updateEditable]) puis stock selon [change] — rien, valeur tapée, ou variation des boutons ajoutée à la valeur
     * lue **en base** à cet instant (un décompte fait pendant que la fiche était ouverte est donc gardé). Retourne
     * `false` (rien d'écrit) si le produit n'est pas modifiable. Le stock d'une boisson n'est jamais écrit.
     */
    @Transaction
    suspend fun updateWithStock(product: ProductEntity, stockAlertThreshold: Double?, change: StockChange): Boolean {
        val updated = updateEditable(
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
            stockAlertThreshold = stockAlertThreshold
        ) > 0
        if (!updated || !Stock.tracks(product.type)) return updated
        when (change) {
            StockChange.None -> Unit
            is StockChange.Set -> setStock(product.id, change.stock?.let(Stock::normalize))
            is StockChange.Add -> setStock(product.id, Stock.added(getById(product.id)?.stock, change.delta))
        }
        return true
    }

    /** Favori d'un produit de l'utilisateur ; sans effet sur un générique (modèle, ticket 029 CA1). */
    @Query("UPDATE product SET isFavorite = :favorite WHERE id = :id AND isBuiltIn = 0")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    /** Suppression logique (RAV-1 CA3) ; retire aussi le produit des favoris (proposition auto, RAV-2 CA2). */
    @Query("UPDATE product SET deletedAt = :deletedAt, isFavorite = 0 WHERE id = :id AND deletedAt IS NULL")
    suspend fun softDelete(id: Long, deletedAt: Long)

    /** Séances encore prévues (brouillon ou planifiée) dont le plan contient ce produit (ticket 027, CA4). */
    @Query(
        """
        SELECT COUNT(DISTINCT s.id) FROM session_item i JOIN session s ON s.id = i.sessionId
        WHERE i.productId = :id AND s.status IN ('DRAFT', 'PLANNED')
        """
    )
    suspend fun countPlannedSessionsUsing(id: Long): Int
}
