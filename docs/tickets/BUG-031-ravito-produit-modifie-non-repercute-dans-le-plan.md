# BUG-031 — Un produit modifié (ex. sodium) n'est pas répercuté dans un plan en cours de construction

- **Statut** : ouvert — signalé par le porteur en test sur S25 (28/11/2026)
- **Gravité** : moyenne
- **Lié à** : 012 (produits), 013 (composition, instantané produit `ProductSnapshot`)

## Constat
Pendant la construction d'un plan, le porteur modifie un produit dans la bibliothèque (quantité de sodium) : le plan garde l'ancienne valeur.

## Attendu
- Séance **prévue** (DRAFT/PLANNED) : le plan reflète la version à jour du produit (relecture de la bibliothèque à l'ouverture et au retour sur l'écran ; plan non enregistré mis à jour aussi), jauges et avertissements recalculés ; si le plan était enregistré, proposer « Mettre à jour le plan avec les nouvelles valeurs ».
- Séance **démarrée/terminée** : l'instantané reste figé (historique exact).
- Tests : modification d'un produit ⇒ plan en cours et plan enregistré d'une séance prévue à jour ; séance terminée inchangée.
