package app.fuel.feature.products

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.engine.composition.FuelItem

// Conversion produit → valeurs neutres du moteur de composition (utilisée par « Composer le ravito », ticket 013).
//
// Règles :
// - glucides par unité tels quels ;
// - sodium non renseigné → 0 mg ;
// - eau : seul un produit de type DRINK apporte de l'eau (waterMl = son volume) ; le volume d'un gel, d'une
//   barre ou d'un aliment est informatif et compte pour 0 mL ;
// - ratio glucose:fructose inconnu → null (le moteur le compte prudemment comme du glucose).

/** Produit de la bibliothèque → `FuelItem` ; l'identifiant moteur est l'identifiant Room. */
fun ProductEntity.toFuelItem(): FuelItem = fuelItem(id.toString(), type, carbsG, sodiumMg, volumeMl, fructoseRatio)

/** Instantané d'un produit (élément de séance) → `FuelItem` ; [id] doit être unique dans le plan. */
fun ProductSnapshot.toFuelItem(id: String): FuelItem = fuelItem(id, type, carbsG, sodiumMg, volumeMl, fructoseRatio)

private fun fuelItem(
    id: String,
    type: ProductType,
    carbsG: Double,
    sodiumMg: Double?,
    volumeMl: Double?,
    fructoseRatio: Double?
): FuelItem = FuelItem(
    id = id,
    carbsGrams = carbsG,
    sodiumMg = sodiumMg ?: 0.0,
    waterMl = if (type == ProductType.DRINK) volumeMl ?: 0.0 else 0.0,
    fructoseRatio = fructoseRatio
)
