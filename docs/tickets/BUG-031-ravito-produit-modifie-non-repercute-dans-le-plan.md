# BUG-031 — Un produit modifié (ex. sodium) n'est pas répercuté dans un plan en cours de construction

- **Statut** : terminé (fusionné, PR #8, 28–29/11/2026) ; était en revue (branche `fix/BUG-031-produit-modifie`) — signalé par le porteur en test sur S25 (28/11/2026)
- **Gravité** : moyenne
- **Lié à** : 012 (produits), 013 (composition, instantané produit `ProductSnapshot`)

## Constat
Pendant la construction d'un plan, le porteur modifie un produit dans la bibliothèque (quantité de sodium) : le plan garde l'ancienne valeur.

## Attendu
- Séance **prévue** (DRAFT/PLANNED) : le plan reflète la version à jour du produit (relecture de la bibliothèque à l'ouverture et au retour sur l'écran ; plan non enregistré mis à jour aussi), jauges et avertissements recalculés ; si le plan était enregistré, proposer « Mettre à jour le plan avec les nouvelles valeurs ».
- Séance **démarrée/terminée** : l'instantané reste figé (historique exact).
- Tests : modification d'un produit ⇒ plan en cours et plan enregistré d'une séance prévue à jour ; séance terminée inchangée.

## Correction
- `FuelingPlanOps.withCurrentProducts` : les lignes rattachées à un produit non supprimé reprennent ses valeurs à jour ; gels maison et produits supprimés gardent leur instantané.
- `FuelingViewModel` : séance DRAFT/PLANNED ⇒ le plan en cours suit la bibliothèque (lecture à l'ouverture et à chaque modification de produit, y compris au retour sur l'écran), jauges et avertissements recalculés. Plan enregistré dépassé (`savedPlanOutdated`) ⇒ bandeau « Des produits de ce plan ont été modifiés… » et bouton « Mettre à jour le plan avec les nouvelles valeurs » (même enregistrement que « Enregistrer le plan », confirmation des horaires comprise). Séance démarrée/terminée : rien ne change.
- Éditeur produit (027) : la mention « Utilisé dans le plan de N séance(s) prévue(s) » précise que ces plans reprendront les nouvelles valeurs.
- Tests : `FuelingPlanTest` (lignes mises à jour, gels maison/orphelins inchangés), `FuelingViewModelTest` (séance prévue : plan et jauge à jour, mise à jour du plan enregistré ; séance terminée inchangée).
- Tester : enregistrer un plan avec un produit personnel, modifier son sodium dans Produits, revenir sur « Composer le ravito » ⇒ valeurs à jour + bandeau ; « Mettre à jour le plan… ».
