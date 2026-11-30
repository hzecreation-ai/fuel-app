# BUG-078 — Éditeur de produit : « + N », +1 ou −1 écrase un décompte fait pendant que la fiche est ouverte

- **Statut** : corrigé (ticket 049), développeur, 30/11/2026 — constaté en revue / QA du ticket 049 le 30/11/2026.
- **Gravité** : mineure (fenêtre étroite : fiche du produit ouverte pendant qu'une prise passe à « Pris » ou est annulée ; écart d'une prise sur le stock, corrigeable à la main).
- **Lié à** : ticket 049 (CA2, CA4).

## Étapes
1. Produits → un gel suivi, stock 5. Ouvrir sa fiche (éditeur) et la laisser ouverte.
2. Pendant une séance en cours, marquer « Pris » une prise de ce gel depuis la notification (ou la montre) : le stock passe à 4 en base.
3. Revenir dans l'éditeur, « + N » → 10 (achat reçu ; le dialogue indique « Elle s'ajoute au stock actuel ») → Ajouter → Enregistrer.

## Attendu
Stock = 4 + 10 = **14** (le gel pris reste décompté).

## Obtenu
Stock = **15** : l'éditeur écrit en valeur absolue le stock lu à l'ouverture (5) + 10. Le gel pris est « rendu » ; si la prise est ensuite annulée, le stock monte à 16.

Même effet avec +1 et −1 (valeur absolue calculée sur la saisie), et après une mort du processus : la saisie restaurée (`KEY_FORM`) garde l'ancien stock alors que `savedForm` est relu en base, donc `form.stockText != savedForm.stockText` et l'ancien stock est réécrit même sans aucune action sur le stock.

Code : `ProductForm.withStockDelta` (`app/.../feature/products/ProductForm.kt:236-241`) modifie le texte saisi ; `ProductEditorViewModel.save` (`app/.../feature/products/ProductsViewModels.kt:264-265`) appelle `setStock(id, valeurAbsolue)` dès que le texte diffère de celui de l'ouverture ; `ProductsViewModels.kt:154` (restauration de la saisie). Par ailleurs `update` et `setStock` sont deux écritures séparées (pas une transaction).

## Piste
Mémoriser le delta des boutons (+1, −1, « + N ») et l'appliquer en base de façon relative (`UPDATE product SET stock = MAX(0, MIN(10000, COALESCE(stock, 0) + :delta))`) dans la même transaction que `updateEditable` ; ne réécrire en absolu que si l'utilisateur a tapé une valeur dans le champ. Ou relire le stock en base au moment d'enregistrer et refuser / signaler s'il a changé depuis l'ouverture.

## Test
`ProductStockEditorQaTest.a purchase added while an intake was taken meanwhile keeps the deduction` (`app/src/test/.../feature/products/`), `@Ignore("BUG-078 …")` : retirer l'annotation une fois corrigé. Sortie actuelle : `expected:<14.0> but was:<15.0>`.

## Correction (développeur, 30/11/2026, ticket 049)
- `ProductForm` distingue une **valeur tapée** (`stockTyped`, écrite telle quelle) des **boutons** −1, +1, « + N » (`stockDelta`, variation cumulée, réduite à la part réellement appliquée sous le plafond). `stockChange(saved)` dit ce qu'il faut écrire : rien, `StockChange.Set(valeur)` ou `StockChange.Add(variation)`.
- `ProductDao.updateWithStock` (`@Transaction`) enregistre les champs éditables **et** le stock dans **une seule transaction** ; une variation est ajoutée à la valeur lue en base à cet instant, bornée à 0..10 000 (`Stock.added`). `ProductRepository.update(product, stock)` l'appelle ; l'ancien enchaînement `update` puis `setStock` a disparu de l'éditeur.
- Mort du processus : la saisie restaurée est recalée sur la base relue (`ProductForm.rebasedOn`) : sauf valeur tapée, le stock affiché redevient la valeur en base plus la variation des boutons, et rien d'autre n'est écrit.
- Tests : `ProductStockEditorQaTest.a purchase added while an intake was taken meanwhile keeps the deduction` réactivé (14, puis 15 après « Annuler ») ; `ProductStockTest` (variation / valeur tapée, plafond, mort du processus sans action puis avec « + N ») ; `IntakeStockTest` (`update` avec `StockChange` : variation sur la valeur en base, bornes, valeur tapée, rien, générique refusé).
