# 055 — Conseiller d'ajouter de l'eau aux favoris

- **Statut** : en revue — développé le 01/12/2026 (branche `feature/055-conseil-favori-eau`). Demandé par le porteur le 01/12/2026, sur proposition du PO (recette de BUG-082 et BUG-084). Faible priorité.
- **Dépendances** : BUG-082, BUG-084.

## Contexte
Sur une sortie courte sans favori d'eau, par exemple 55 min, « Proposer un plan » couvre l'eau avec la boisson sucrée : 250 mL, dans la cible. Les glucides passent alors au-dessus de leur zone (25 g pour 19) et le sodium en dessous (67 mg pour 234). Le PO juge ce plan acceptable et meilleur que l'ancien, qui donnait 0 mL d'eau. Mais l'utilisateur voit deux jauges hors zone sans savoir quoi faire.

## Objectif
Quand aucun favori d'eau plate n'existe et qu'une boisson sucrée couvre l'eau en faisant sortir les glucides ou le sodium de leur zone, afficher la raison suivante (tutoyée) :
« Ajoute de l'eau à tes favoris pour mieux ajuster les glucides et le sodium. »

## Critères d'acceptation
- [x] CA1 : la raison s'affiche dans le cas décrit (55 min, favoris sans eau plate), et seulement quand une jauge glucides ou sodium est hors zone.
- [x] CA2 : elle ne s'affiche pas quand un favori d'eau plate existe, même à 0 en stock (dans ce cas, la raison stock de 052 s'applique).
- [x] CA3 : le plan proposé ne change pas : seule la raison est ajoutée.

## Réalisation (developpeur, 01/12/2026)

### Définition de l'« eau plate »
`FuelItem.isPlainWater` : une **boisson** (`waterMl > 0`) **sans glucides ni sodium** (`carbsGrams == 0` et `sodiumMg == 0`). Dans l'appli, c'est un produit de type Boisson avec 0 g de glucides et un sodium à 0 ou vide (un sodium vide compte pour 0, voir `ProductFuelMapping`). Une eau salée (sodium > 0) ou une boisson sucrée n'est pas une eau plate.

### Moteur (`:engine`)
- Nouveau motif `ProposalIssue.ADD_PLAIN_WATER_FAVORITE`. `PlanComposer.proposePlan` l'ajoute **en dernier** dans les raisons (`plainWaterAdvice`), une fois le plan calculé. Les lignes et l'évaluation sont calculées avant et ne changent pas (CA3).
- Le conseil n'est donné que si **toutes** ces conditions sont réunies :
  1. une cible d'eau est proposée : il y a une estimation hydratation et l'effort n'est pas trop court (pas de « bois selon ta soif ») ;
  2. **aucun favori n'est une eau plate**, quel que soit son stock (CA2) ;
  3. le plan contient une **boisson sucrée** (glucides > 0) ;
  4. la jauge **glucides** (± 10 %) ou la jauge **sodium** (− 20 % / + 10 %) est **hors de sa zone** (CA1) ;
  5. **le conseil est vrai**. Le moteur recompose le plan avec les favoris plus une eau plate fictive, jamais affichée, sous les mêmes limites de stock. Ce plan doit **contenir l'eau plate**. Ses glucides et son sodium doivent être au moins aussi proches de leur zone, et l'un des deux strictement plus proche. Son eau ne doit pas s'éloigner davantage de sa zone.
- Pourquoi la condition 5 : sans elle, le conseil s'afficherait aussi quand une eau plate n'aiderait pas, par exemple :
  - sodium trop bas mais aucun favori salé : la raison « Aucun de tes favoris ne contient de sodium » suffit ;
  - course facile de 55 min (~ 11 g de glucides) : ISO ta sodium 250 mL donne 10 g et 67 mg. Avec de l'eau plate, il faudrait une barre de 20 g, et les glucides passeraient au-dessus de leur zone. Ce n'est pas mieux, donc pas de conseil ;
  - cas n° 1 de BUG-042 / BUG-071 (3 h ; ISO ta, eau salée, barres de 20 g) : le plan recomposé était « meilleur », mais sans utiliser l'eau plate (la composition gloutonne avait pris un autre chemin). Le conseil aurait été faux, d'où l'exigence que l'eau plate figure dans ce plan.
- Stock : le plan avec eau plate respecte le stock du moment. Si le favori qui aurait aidé (gel ou barre salés) est à 0, le conseil ne s'affiche pas, car il ne servirait à rien tant que le stock n'est pas refait. Aucun texte de stock n'est ajouté (052).
- `ENGINE_VERSION` reste à 6 : aucun paramètre, aucune valeur par défaut, aucun plan ni aucune jauge ne change. Une ligne est ajoutée à l'historique de `EngineInfo.kt`.
- Coût : un seul calcul de plan en plus, et seulement quand les conditions 1 à 4 sont réunies.

### Appli
- Texte `proposal_issue_add_plain_water_favorite` : « Ajoute de l'eau à tes favoris pour mieux ajuster les glucides et le sodium. » (tutoyé, sans paramètre), relié à `ProposalIssue.textRes()`. Il s'affiche dans la liste des raisons existante. L'écran ne change pas autrement.

### Résultats sur les cas du ticket (moteur)
| Cas | Plan | Raisons |
|---|---|---|
| 55 min, favoris du constat sans EAU (19 g, 275 mL, 234 mg) | ISO ta sodium 250 mL + Gaume : 25 g, 250 mL, 67 mg (inchangé) | `CARB_TARGET_NOT_REACHED`, `SODIUM_TARGET_NOT_REACHED`, **`ADD_PLAIN_WATER_FAVORITE`** |
| Mêmes favoris + EAU | Protein bar X + EAU 250 mL (BUG-082) | pas de conseil |
| Mêmes favoris + EAU à 0 en stock | même plan que sans EAU | pas de conseil (CA2) |

### Tests existants ajustés (exceptions documentées, comportement inchangé)
- `ProposalStockTest` `P-050-3` : la règle « plan inchangé par le stock ⇒ mêmes raisons » ne compare plus le conseil, car il dépend du stock (voir plus haut).
- `ProposalShortSessionQaTest` `Q-084-P1` : la comparaison avec le moteur d'avant BUG-084 ne compare pas le conseil, qui n'existait pas encore.

## Tests
- Moteur : `engine/src/test/kotlin/app/fuel/engine/composition/ProposalPlainWaterAdviceTest.kt` (12 tests) :
  - définition de l'eau plate ;
  - CA1 : cas de 55 min avec plan, totaux et jauges exacts ; le conseil est la dernière raison ; déterminisme ;
  - CA1 : pas de conseil quand les jauges glucides et sodium sont dans leur zone ;
  - CA2 : pas de conseil avec une EAU en favori, même à 0 en stock ;
  - pas de conseil quand l'eau plate n'aiderait pas (course facile, aucun favori salé) ; dans le même cas, un gel salé en favori le déclenche ;
  - une eau salée n'est pas une eau plate ; cas sans estimation hydratation ; effort très court ;
  - collision entre l'identifiant d'un favori et celui de l'eau fictive ;
  - propriété `P-055` (1 500 tirages) : si le conseil s'affiche, les conditions 2 à 4 sont vraies ; le plan ne contient que des favoris ; le conseil disparaît quand on ajoute une eau plate ; résultat déterministe ; le conseil apparaît au moins une fois.
- Appli : `app/src/test/kotlin/app/fuel/feature/fueling/FuelingPlainWaterAdviceTest.kt` (Robolectric, Room en mémoire, vraie course facile de 55 min, RPE 3).
  - `Q-055-A1` : sans eau plate, ISO ta sodium apporte l'eau et une jauge est hors zone ; le conseil s'affiche avec le texte tutoyé exact.
  - `Q-055-A2` : avec une EAU en favori à stock 0, pas de conseil.
- `every proposal issue has a distinct French text` (`FuelingViewModelTest`) couvre aussi le nouveau texte : non vide, distinct des autres, sans reste de mise en forme.
- `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : vert. Moteur : 419 tests ; appli : 1 022 (53 ignorés, comme avant) ; données : 158 ; réseau : 70 ; 0 échec.

## Comment tester
1. Favoris, **sans eau plate** : ISO ta sodium (boisson, 30 g, 200 mg, 750 mL), Gel salé (gel, 10 g, 200 mg), Protein bar X (barre, 20 g, 200 mg).
2. Crée une course de 55 min à RPE 3, sans météo (~ 11 g de glucides, 275 mL, 234 mg), puis « Proposer un plan ».
3. Attendu : ISO ta sodium 250 mL, jauge sodium en dessous de sa zone. La dernière raison affichée est « Ajoute de l'eau à tes favoris pour mieux ajuster les glucides et le sodium. ».
4. Ajoute une EAU (boisson, 0 g, sodium vide, 750 mL) aux favoris, puis propose à nouveau : EAU 250 mL + Gel salé, et le conseil disparaît.
5. Garde l'EAU en favori avec un stock de 0 : le conseil ne s'affiche toujours pas.
6. Sur une sortie où glucides et sodium sont dans leur zone, ou sur un effort très court (« bois selon ta soif ») : pas de conseil.

### Non vérifié
- Parcours manuel sur le S25 et capture d'écran de la raison.
- Étape 4 de « Comment tester » : le plan « EAU 250 mL + Gel salé » vient du test moteur équivalent (`no advice when plain water would not give a better plan`), pas du test appli.
