# BUG-078 — Éditeur de produit : « + N », +1 ou −1 écrase un décompte fait pendant que la fiche est ouverte

- **Statut** : ouvert, constaté en revue / QA du ticket 049 le 30/11/2026 (branche `feature/049-stock-produits`).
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
