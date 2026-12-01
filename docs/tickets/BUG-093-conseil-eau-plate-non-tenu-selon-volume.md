# BUG-093 — Conseil « ajoute de l'eau à tes favoris » : après l'ajout d'une eau de 750 mL, le plan ne change pas

- **Statut** : corrigé (01/12/2026, branche `feature/055-conseil-favori-eau`) — constaté pendant la revue et QA du ticket 055 le 01/12/2026 (PR #61, avant merge).
- **Gravité** : moyenne. Le conseil est trompeur : l'utilisateur ajoute de l'eau pour rien, et la raison disparaît sans que le plan s'améliore. Le plan reste correct et sûr.
- **Lié à** : ticket 055 (condition 5 « le conseil est vrai »), BUG-082 (étape eau), BUG-071 (raison « trop de solides »).

## Étapes
1. Favoris du ticket 055, **sans eau plate** : ISO ta (30 g, 0 mg, 750 mL), ISO ta sodium (30 g, 200 mg, 750 mL), Gaume (15 g), barre (20 g), Protein bar X (20 g, 200 mg).
2. Séance de **2 h à la chaleur** (course, 38 °C, 80 %, sueur abondante, salinité moyenne), 60 g/h. Cibles : 120 g, 2 400 mL, 2 040 mg.
3. « Proposer un plan ».
4. Suivre le conseil : ajouter aux favoris une **EAU de 750 mL** (0 g, sodium vide), celle de « Comment tester » du ticket 055, puis proposer à nouveau.

## Attendu
Le conseil n'est donné que si une eau plate ajoutée aux favoris donne vraiment un meilleur plan. Ici : soit le plan avec l'EAU est meilleur (glucides ou sodium plus proches de leur zone), soit le conseil n'apparaît pas à l'étape 3.

## Obtenu
- Étape 3 : ISO ta sodium 2 250 mL (× 3) + Gaume × 2 : 120 g, 2 250 mL, 600 mg (sodium sous la zone). Raisons : `SODIUM_TARGET_NOT_REACHED`, **`ADD_PLAIN_WATER_FAVORITE`**.
- Étape 4 : **même plan**, mêmes totaux. Raisons : `SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS`. Le conseil a disparu, rien ne s'est amélioré.
- Même constat sur 10 h à la chaleur, 80 g/h (ISO ta sodium 11 L + Gaume × 19) et, lors d'un balayage exploratoire de 45 min à 4 h (20 et 38 °C, 30 à 80 g/h), dans 15 des 30 cas où le conseil est donné avec ces favoris.

Mesure (`BUG-093 measure - how often following the advice changes nothing`, 3 000 tirages, 370 conseils) :

| Eau plate ajoutée | Plan inchangé après le conseil |
|---|---|
| 500 mL | 152 fois sur 370 (41 %) |
| 750 mL | 83 fois sur 370 (22 %) |
| 1 000 mL | 0 |

Tests dans `engine/src/test/kotlin/app/fuel/engine/composition/ProposalPlainWaterAdviceQaTest.kt` :
- `BUG-093 adding a 750 mL plain water must change the plan after the advice` : `@Disabled("BUG-093 …")`, échoue si réactivé (« même plan après avoir suivi le conseil »).
- `BUG-093 observed - same plan after following the advice` : constat actuel, passe.

## Cause
`PlanComposer.plainWaterProbe` (`PlanComposer.kt:163-169`) donne à l'eau fictive un volume **plus grand que toutes les boissons en favori** (`max + drinkStepMl`, ligne 167), « pour être essayée en premier à l'étape eau ». L'étape eau trie les boissons par volume décroissant, puis par identifiant (`PlanComposer.kt:289`). Une vraie eau de 500 ou 750 mL, ajoutée après coup (identifiant Room plus grand), passe **après** la boisson sucrée de 750 mL : le plan obtenu est celui d'avant. La condition 5 vérifie donc un plan que l'utilisateur n'obtiendra pas avec une eau ordinaire.

## Piste (developpeur, à trancher avec le PO)
- Sonder avec une eau fictive **défavorisée** dans l'ordre (petit volume, identifiant trié en dernier), pour que le conseil reste vrai quel que soit le volume de l'eau ajoutée ;
- ou, dans l'étape eau, préférer l'eau plate à volume égal (changement d'algorithme, donc de plans : `ENGINE_VERSION` et ADR 006) ;
- ou préciser le texte (« un bidon d'eau plus grand que ta boisson sucrée »), ce qui paraît peu naturel.

## Correction (developpeur, 01/12/2026)
Choix du chef de projet : l'eau fictive fait **500 mL** et se range comme une vraie eau de 500 mL.
- `PlanComposer.plainWaterProbe` : eau plate de 500 mL (`PLAIN_WATER_PROBE_ML`), dont l'identifiant commence par `￿`. Elle passe donc **après** les boissons de même volume, comme une eau ajoutée après coup. Le conseil n'est donné que si le plan obtenu avec elle contient l'eau et rapproche nettement les jauges citées de leur zone (gain qui compte, ticket 055). Il est donc tenu avec une vraie eau plate de 500 mL.
- Constat : 2 h à la chaleur, 60 g/h, favoris du ticket 055. L'eau plate ne change pas le plan, donc **plus de conseil**. Il en va de même sur 10 h à la chaleur, 80 g/h (Q-055-5).
- Mesure (`BUG-093 measure - following the advice with a 500 mL water always changes the plan`, 3 000 tirages, 148 conseils) : le plan reste inchangé 0 fois sur 148 avec une eau de 500, de 750 ou de 1 000 mL. Avant la correction, c'était 152, 83 et 0 fois sur 370. Le test vérifie le cas de 500 mL.
- Tests réactivés dans `ProposalPlainWaterAdviceQaTest` :
  - `BUG-093 no advice when a real plain water would not change the plan` : le constat ;
  - `BUG-093 the advice is kept with a real 500 mL plain water` : 55 min, le conseil est suivi d'un meilleur plan.
- Le test « observed » est supprimé. Côté appli, `FuelingPlainWaterAdviceTest` Q-055-A3 vérifie le conseil suivi avec une EAU de 500 mL.
- « Comment tester » du ticket 055 utilise une eau de 500 mL.
