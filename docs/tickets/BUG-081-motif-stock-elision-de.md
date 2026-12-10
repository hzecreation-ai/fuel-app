# BUG-081 — Motif « stock insuffisant » : « pas assez de » sans élision devant une voyelle

- **Statut** : corrigé (ticket 050) — constaté pendant la revue et QA du ticket 050 le 01/12/2026, corrigé le même jour.
- **Gravité** : mineure (cosmétique, texte).
- **Lié à** : ticket 050.

## Étapes
1. Créer un produit favori « Isostar gel » (ou « Overstim's barre », « Énergie… »), stock 0.
2. « Proposer un plan ».

## Attendu
« … il ne te reste pas assez d'Isostar gel. »

## Obtenu
« … il ne te reste pas assez de Isostar gel. » — `proposal_issue_stock_insufficient_products` (`app/src/main/res/values/strings_fueling.xml:240`) colle « de » devant le premier nom, quel qu'il soit.

## Piste (à trancher par le PO)
Soit une formulation qui n'exige pas d'élision, par exemple « Stock insuffisant pour atteindre ta cible. Produits en cause : %1$s. La proposition n'utilise que ce que tu as en stock. », soit choisir « de » / « d' » selon la première lettre du premier nom (voyelle ou h muet : approximatif).

## Correction (developpeur, 01/12/2026, dans le ticket 050)
Formulation sans élision, qui ne dépend pas de la première lettre du nom : « Stock insuffisant pour atteindre ta cible (produits en cause : Isostar gel). La proposition n'utilise que ce que tu as en stock. » Les noms restent joints par « , » et « et ». Texte vérifié par `FuelingViewModelTest` ; à relire par le PO.
