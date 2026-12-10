package app.fuel.testing

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.repository.ProductRepository
import kotlinx.coroutines.flow.first

/**
 * Ticket 029 : les génériques sont des modèles, ils ne s'ajoutent plus à un plan. Pour les tests de composition,
 * crée un produit **de l'utilisateur** de mêmes nom et valeurs pour chaque modèle ; renvoie ces produits par clé
 * du modèle (`BuiltInProducts.KEY_…`).
 */
suspend fun ProductRepository.ownCopiesOfModels(): Map<String, ProductEntity> =
    products.first().filter { it.isBuiltIn }.associate { model ->
        val id = add(model.copy(id = 0, isBuiltIn = false, builtInKey = null, isFavorite = false))
        model.builtInKey!! to get(id)!!
    }
