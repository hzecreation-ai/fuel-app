package app.fuel.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.fuel.data.model.ProductType

/**
 * Produit de la bibliothèque (RAV-1). Valeurs **par unité** (un gel, une barre, un bidon).
 *
 * Suppression logique (RAV-1 CA3) : [deletedAt] renseigné, la ligne reste (référencée par les modèles et
 * séances) mais disparaît des listes.
 *
 * @property builtInKey clé stable des produits génériques fournis (ex. `generic_gel_25g`), `null` pour un
 * produit de l'utilisateur.
 * @property deletedAt date de suppression (epoch ms) ou `null`.
 * @property fructoseRatio ratio glucose:fructose 1:x des glucides, `null` si inconnu (ticket 012, schéma v2).
 */
@Entity(tableName = "product", indices = [Index(value = ["builtInKey"], unique = true)])
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: ProductType,
    val carbsG: Double,
    val sodiumMg: Double? = null,
    val volumeMl: Double? = null,
    val caffeineMg: Double? = null,
    val isFavorite: Boolean = false,
    val isBuiltIn: Boolean = false,
    val builtInKey: String? = null,
    val deletedAt: Long? = null,
    val fructoseRatio: Double? = null
)
