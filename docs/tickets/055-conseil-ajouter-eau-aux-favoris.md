# 055 — Conseiller d'ajouter de l'eau aux favoris

- **Statut** : en revue — développé le 01/12/2026, corrigé après revue, QA et recette PO le 01/12/2026 (branche `feature/055-conseil-favori-eau`). Demandé par le porteur le 01/12/2026, sur proposition du PO (recette de BUG-082 et BUG-084). Faible priorité.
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

> Première version. Le texte, la définition de l'« eau plate », l'eau fictive et le seuil de gain ont changé ensuite : voir « Corrections après revue et recette » en fin de fiche.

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
Mis à jour après les corrections (eau de **500 mL**, textes « eau plate », trois variantes).
1. Favoris, **sans eau plate** : ISO ta sodium (boisson, 30 g, 200 mg, 750 mL), Gel salé (gel, 10 g, 200 mg), Protein bar X (barre, 20 g, 200 mg).
2. Crée une course de 55 min à RPE 3, sans météo (~ 11 g de glucides, 275 mL, 234 mg), puis « Proposer un plan ».
3. Attendu : ISO ta sodium 250 mL, glucides dans leur zone, sodium en dessous. La dernière raison affichée est « Ajoute de l'eau plate à tes favoris pour mieux ajuster le sodium. » (seul le sodium gagne, CA4).
4. Ajoute une EAU de **500 mL** (boisson, 0 g, sodium vide) aux favoris, puis propose à nouveau : l'EAU et le Gel salé entrent dans le plan, le sodium rentre dans sa zone et le conseil disparaît (conseil tenu, BUG-093).
5. Garde l'EAU en favori avec un stock de 0 : le conseil ne s'affiche toujours pas (CA2).
6. Remplace l'EAU par une eau minérale saisie avec son sodium (boisson, 0 g, 5 mg, 500 mL) : pas de conseil (BUG-094 : jusqu'à 50 mg/L, c'est une eau plate).
7. Variantes « glucides et sodium » et « glucides » : favoris du constat (ISO ta, ISO ta sodium, Gaume, barre, Protein bar X) sur une sortie de 55 min à ~ 19 g donnent « … les glucides et le sodium. » ; ISO ta sodium, barre de 20 g et pastille de sel de 100 mg sur 45 min facile donnent « … les glucides. » (vérifiés par les tests moteur, les cibles exactes dépendant de la séance).
8. Sur une sortie où glucides et sodium sont dans leur zone, sur un effort très court (« bois selon ta soif »), ou quand une eau plate ne changerait presque rien (gain < 25 %) : pas de conseil.

### Non vérifié
- Parcours manuel sur le S25 et capture d'écran de la raison.
- Étape 7 : vérifiée par les tests moteur (`ProposalPlainWaterAdviceTest`), pas par un test appli.

## Revue et QA (qa, 01/12/2026)

**Verdict : non conforme en l'état, à corriger (BUG-093, gravité moyenne).** CA1, CA2 et CA3 sont vérifiés et le code est propre. Mais la condition 5 (« le conseil est vrai ») est vérifiée avec une eau fictive plus grande que toutes les boissons. Avec une vraie eau de 750 mL, comme celle de « Comment tester », le conseil n'est souvent pas tenu : le plan ne change pas (BUG-093). Défaut mineur : une eau minérale peu salée en favori n'empêche pas le conseil (BUG-094).

### Revue de code
- **CA3, le plan ne change jamais** (`PlanComposer.kt:108-112`) : les lignes et l'évaluation viennent de `result`, calculé avant ; `plainWaterAdvice` ne renvoie qu'une liste de raisons, ajoutée en dernier. `plan()` repart d'un nouvel état (`ProposalState`) à chaque appel, donc le calcul de l'eau fictive ne modifie rien. Vérifié par différentiel avec une copie figée de develop (Q-055-1, 3 000 tirages) : lignes, totaux, jauges et autres raisons identiques. **Conforme.**
- **Définition de l'eau plate** (`CompositionModel.kt:32`) : boisson à 0 g et 0 mg. C'est cohérent avec l'appli (sodium vide compté 0, `ProductFuelMapping.kt`). Elle est trop stricte pour une eau minérale saisie avec son sodium (5 mg) : le conseil « ajoute de l'eau » s'affiche alors qu'il y en a une (**BUG-094**, mineure).
- **Condition 5** (`PlanComposer.kt:147-155`, `plainWaterProbe` `PlanComposer.kt:163-169`) :
  - *Justesse* : le principe (ne conseiller que si l'eau aide vraiment et figure dans le plan recomposé) est bon. Il écarte bien les cas « aucun favori salé » et « course facile ». En revanche, le volume de l'eau fictive (`max des boissons + 250 mL`, ligne 167) la fait passer en premier à l'étape eau (tri par volume décroissant puis par identifiant, `PlanComposer.kt:289`). Une vraie eau de 500 ou 750 mL passe après une boisson sucrée de 750 mL. Résultat : après avoir suivi le conseil, le plan reste le même dans 41 % des cas avec 500 mL, 22 % avec 750 mL et 0 % avec 1 000 mL (Q-055-16). Exemple : favoris du ticket, 2 h à la chaleur, 60 g/h → **BUG-093** (moyenne).
  - *Déterminisme* : identifiant et volume fixes, ordre par identifiant dans `plan()`. Même résultat à chaque appel et dans tous les tirages (`P-055`, Q-055-1). **Conforme.**
  - *Conflit d'identifiant* : la boucle `while (id in ids) id += "_"` garantit un identifiant libre ; testé par le développeur. Dans l'appli, les identifiants sont numériques (`id.toString()`), donc pas de collision possible. **Conforme.**
  - *Performance* : un `plan()` de plus, seulement si les conditions 1 à 4 sont réunies (sinon `return` avant). Pire cas mesuré (40 favoris, stock renseigné, donc 3 plans, 8 h à la chaleur) : médiane **55 ms** contre **32 ms** avant le ticket, soit + 70 %. C'est sous le seuil de 100 ms du ticket 020 (JVM), mais la marge n'est plus que de × 1,8. Le cas du ticket 020 (`GaugeRecalculationPerformanceTest`, 5-7 ms) est inchangé. Sur téléphone (facteur 10 à 30 selon la fiche 020), ce pire cas dépasserait déjà 100 ms avant 055. À mesurer sur le S25 ; non bloquant pour ce ticket.
  - *Eau fictive et `UNIT_LIMIT_REACHED`* : l'eau fictive compte dans le plafond d'unités du plan recomposé. Sans effet sur le plan affiché ; acceptable.
- **Stock à 0 sur le favori qui aiderait** : l'eau fictive est composée avec les mêmes limites. Un gel salé à 0 fait donc disparaître le conseil ; il revient avec 1 gel en stock, à plan identique (Q-055-10). C'est cohérent avec 052, puisqu'aucun texte de stock n'est ajouté, et documenté dans la fiche. Conséquence : le stock peut changer les raisons sans changer le plan (voir P-050-3).
- **Tests existants modifiés** :
  - `ProposalStockTest` P-050-3 (`ProposalStockTest.kt:234-239`) : **légitime**. Le conseil dépend du stock par choix documenté (point précédent). L'exception est étroite : seul `ADD_PLAIN_WATER_FAVORITE` est retiré des deux côtés, toutes les autres raisons restent comparées.
  - `ProposalShortSessionQaTest` Q-084-P1 (`ProposalShortSessionQaTest.kt:396-398`) : **légitime**. Le moteur de référence date d'avant le ticket et n'a pas ce motif. L'exception est étroite, et Q-055-1 vérifie à part que le conseil est la **seule** différence.
- **Texte** (`strings_fueling.xml:118`) : « Ajoute de l'eau à tes favoris pour mieux ajuster les glucides et le sodium. » Il est tutoyé, l'apostrophe est échappée, il ne prend pas de paramètre et c'est le texte de la fiche. Remarque : il cite glucides **et** sodium même quand une seule jauge sort de sa zone. C'est le texte validé, donc aucun changement demandé.
- **`ENGINE_VERSION` reste 6** : les plans sont inchangés (Q-055-1), donc c'est conforme à l'ADR 006.
- Aucune mention d'IA dans le diff ni dans le commit.

### Critères d'acceptation
| Critère | Résultat |
|---|---|
| CA1 : la raison s'affiche dans le cas décrit (55 min, sans eau plate), et seulement avec une jauge glucides ou sodium hors zone | OK : tests du développeur (moteur et appli) ; Q-055-1 vérifie la condition « hors zone » sur 3 000 tirages |
| CA2 : pas de raison avec un favori d'eau plate, même à 0 en stock | OK (tests du développeur, Q-055-8, Q-055-1). Réserve : une eau minérale peu salée ne compte pas (BUG-094) |
| CA3 : le plan proposé ne change pas | OK (Q-055-1, différentiel sur 3 000 tirages ; Q-055-5) |
| Objectif implicite : le conseil est vrai (l'eau ajoutée améliore le plan) | **KO : BUG-093** |

### Tests ajoutés (QA)
- `engine/src/test/kotlin/app/fuel/engine/composition/ProposalPlainWaterAdviceQaTest.kt` (19 tests, dont 2 `@Disabled` BUG-093 / BUG-094, vérifiés en échec une fois réactivés) : différentiel CA3, chaleur (1 h, 1 h 30), sortie longue (6 h) et très longue à la chaleur (10 h), plusieurs boissons sucrées, eau plate seule en stock ou en favori, gel utile à 0 en stock, boissons sucrées à 0 en stock, aucun favori, pas de cible de glucides, pire cas de performance, mesures de BUG-093.
- `engine/src/test/kotlin/app/fuel/engine/composition/LegacyPlanComposerTicket055.kt` : copie figée de `PlanComposer` de develop (d917390), référence de CA3.
- Détail : `docs/tests.md` § 46.

### Exécution
`./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : **BUILD SUCCESSFUL**. Moteur 438 tests (2 ignorés : BUG-093, BUG-094), appli 1 022 (53 ignorés, comme avant), data 158 (1 ignoré), réseau 70 ; 0 échec ; lint 0 erreur ; couverture moteur 98,5 % (16 720 / 16 978 instructions).

### Non vérifié
- Parcours manuel sur le S25 et capture de la raison.
- Temps de « Proposer un plan » sur téléphone dans le pire cas (voir Performance).
- Justesse métier de quand donner le conseil : recette PO.

## Recette PO (01/12/2026)

**Verdict : règle validée (le conseil doit être vrai), texte à corriger.**
- Les trois exclusions sont justes : aucun favori salé ; 55 min facile, où une barre de 20 g serait un excès ; cas BUG-071. La clause « l'eau ne s'éloigne pas de sa zone » est indispensable (R5). Pas de conseil si le produit qui aiderait est à 0 en stock : c'est cohérent avec 052 et avec « prescrire, pas contrôler ».
- Le texte n'est pas toujours vrai. Avec un gel salé en favori, seul le sodium s'améliore. Il faut aussi écrire « eau plate », car un utilisateur qui a déjà une eau salée en favori ne comprendrait pas « ajoute de l'eau ».
- C'est un conseil d'usage de l'appli, pas une recommandation santé : il n'a pas besoin de la relecture Q12.

**Décisions du porteur (01/12/2026)**
1. **Trois variantes**, choisies selon ce que le plan avec eau plate rapproche de sa zone :
   - « Ajoute de l'eau plate à tes favoris pour mieux ajuster les glucides et le sodium. »
   - « Ajoute de l'eau plate à tes favoris pour mieux ajuster les glucides. »
   - « Ajoute de l'eau plate à tes favoris pour mieux ajuster le sodium. »
2. **Gain qui compte** : une jauge n'est citée, et le conseil n'est donné, que si elle rentre dans sa zone ou si son écart à la zone baisse d'au moins 25 %.

**Critères ajoutés**
- [x] CA4 : le texte ne nomme que les jauges rapprochées de leur zone (gain qui compte). Un test par variante, dont le cas « gel salé » qui doit donner le sodium seul.
- [x] CA5 : les textes disent « eau plate ».

**Choix du chef de projet pour BUG-093 et BUG-094 (01/12/2026)**
- BUG-093 : l'eau plate fictive prend **500 mL**, le volume de bouteille le plus courant, et se range à l'étape eau comme une vraie eau de 500 mL, sans passer en premier. Le conseil n'est donné que s'il est tenu avec une vraie eau plate de 500 mL. La section « Comment tester » utilise une eau de 500 mL.
- BUG-094 : une « eau plate » est une boisson sans glucides dont le sodium ne dépasse pas **50 mg/L**, ce qui couvre les eaux minérales peu salées.

## Corrections après revue et recette (developpeur, 01/12/2026)

### Trois variantes du texte (décision 1 du porteur, CA4, CA5)
- `ProposalIssue.ADD_PLAIN_WATER_FAVORITE` est remplacé par trois motifs : `ADD_PLAIN_WATER_FOR_CARBS_AND_SODIUM`, `ADD_PLAIN_WATER_FOR_CARBS`, `ADD_PLAIN_WATER_FOR_SODIUM`. La propriété `ProposalIssue.isPlainWaterAdvice` les regroupe. Une seule variante au plus, toujours en dernière raison.
- Textes (`strings_fueling.xml`), tous tutoyés et avec « eau plate » :
  - « Ajoute de l'eau plate à tes favoris pour mieux ajuster les glucides et le sodium. »
  - « Ajoute de l'eau plate à tes favoris pour mieux ajuster les glucides. »
  - « Ajoute de l'eau plate à tes favoris pour mieux ajuster le sodium. »

### Gain qui compte (décision 2 du porteur)
- Une jauge (glucides ou sodium) n'est citée, et le conseil n'est donné, que si, dans le plan avec eau plate, elle **rentre dans sa zone** ou si son **écart à la zone baisse d'au moins 25 %** (`MIN_ADVICE_GAIN`). L'écart à la zone est maintenant la distance au **bord** de la zone le plus proche (et non plus à la cible), au sens littéral de la décision.
- Les garde-fous de la première version restent : le plan avec eau plate doit contenir l'eau, et aucune jauge glucides, sodium ou eau ne doit s'y éloigner de sa zone.
- Exemple : 1 h à la chaleur, 30 g/h (Q-055-2). L'eau plate ferait passer le sodium de 200 à 267 mg pour une zone qui commence à 816 mg, soit un écart réduit de 11 % seulement. Il n'y a donc plus de conseil.

### BUG-093 : eau fictive de 500 mL, rangée comme une vraie eau
- L'eau fictive fait **500 mL** (`PLAIN_WATER_PROBE_ML`) et n'est plus « plus grande que toutes les boissons ». Son identifiant commence par le plus grand caractère possible (`￿`). Elle passe ainsi **après** les boissons de même volume, comme une eau que l'utilisateur ajoute après coup. Le conseil n'est donc donné que s'il est tenu avec une vraie eau plate de 500 mL.
- Mesure de la QA, adaptée : sur 3 000 tirages, 148 conseils. Après l'ajout d'une vraie eau plate de 500, 750 ou 1 000 mL, le plan reste inchangé **0 fois** sur 148, avec chacun des trois volumes. Avant la correction, c'était 152, 83 et 0 fois sur 370. Le test vérifie 0 pour 500 mL ; 750 et 1 000 mL sont seulement affichés.
- Les cas 2 h et 10 h à la chaleur (constat de BUG-093, Q-055-5) ne donnent plus de conseil : une eau plate n'y change pas le plan.

### BUG-094 : définition de l'eau plate
- `FuelItem.isPlainWater` : boisson à **0 g de glucides** et au plus **50 mg de sodium par litre** (`FuelItem.PLAIN_WATER_MAX_SODIUM_MG_PER_LITER`). Les eaux minérales peu salées comptent donc comme eau plate. Ce n'est pas un paramètre de calcul : il ne sert qu'au conseil et ne change ni plan ni jauge (`ENGINE_VERSION` reste 6).

### Performance
- `ProposalState.totals()` garde ses totaux en mémoire jusqu'au prochain changement du plan en cours. Les plafonds relisaient ces totaux pour chaque candidat, en recalculant toutes les lignes. Le résultat est identique : le différentiel Q-055-1 avec le moteur d'avant le ticket (3 000 tirages) passe.
- Pire cas Q-055-14 (40 favoris, stock, conseil évalué, JVM) : médiane **17 ms**, contre 55 ms en revue et 33 ms avant le ticket 055. Toutes les propositions en profitent : la proposition à 40 favoris d'ENF-9 est à 2,2 ms.

### Tests
- Moteur, `ProposalPlainWaterAdviceTest` :
  - une variante par cas : « glucides et sodium » (CA1, 55 min), « sodium » (cas du gel salé, et ISO ta sur 1 h 30) et « glucides » (45 min, ISO ta sodium, barre et pastille) ;
  - conseil tenu avec une vraie eau de 500 mL ;
  - définition de l'eau plate (50 mg/L : 37,5 mg pour 750 mL compte, 38 mg ne compte pas).
- Moteur, `ProposalPlainWaterAdviceQaTest` :
  - tests BUG-093 et BUG-094 réactivés : « pas de conseil quand une vraie eau ne changerait pas le plan » (2 h à la chaleur), « conseil tenu avec une EAU de 500 mL » (55 min), « eau minérale peu salée en favori » ;
  - tests « observed » supprimés, mesure BUG-093 adaptée ;
  - Q-055-2 et Q-055-5 mis à jour (plus de conseil, voir plus haut).
- Appli, `FuelingPlainWaterAdviceTest` :
  - Q-055-A1 : variante « sodium », texte exact ;
  - Q-055-A2 : EAU de 500 mL à stock 0 ;
  - Q-055-A3 (nouveau) : conseil suivi avec une EAU de 500 mL, l'eau entre au plan et le sodium rentre dans sa zone ;
  - Q-055-A4 (nouveau) : les trois textes ;
  - Q-055-A5 (nouveau) : eau minérale à 5 mg pour 500 mL.
- `ProposalStockTest` P-050-3 et `ProposalShortSessionQaTest` Q-084-P1 ignorent toutes les variantes du conseil (`isPlainWaterAdvice`).
- `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : vert. Moteur 439 tests (0 ignoré), appli 1 025 (53 ignorés, comme avant), données 158 (1 ignoré), réseau 70 ; 0 échec.
