# BUG-082 — Sortie courte : aucune boisson proposée, alors que la jauge Eau affiche une cible « Sous la cible »

- **Statut** : en revue (01/12/2026) — signalé par le porteur sur le S25 (01/12/2026)
- **Gravité** : moyenne (incohérence visible, plan incomplet)
- **Lié à** : 028 (hydratation continue, règle « sortie courte »), BUG-042 et 050 (proposition), 016 et 015 (« À la soif »)

## Constat (porteur)
Sortie courte. Cibles : 19 g de glucides, 275 mL d'eau, 234 mg de sodium. Favoris : **EAU** (boisson, 0 g, 750 mL), ISO ta, ISO ta sodium, Gaume, Protein bar, Protein bar X.
- Plan proposé : **Protein bar X × 1**, soit 20 g, 0 mL, 200 mg.
- Jauge Eau : « 0 mL sur 275 mL — **Sous la cible** », alors que le texte affiche « Sortie courte : pas de plan de boisson imposé, bois selon la soif ».
- Attendu par le porteur : **ajouter la bouteille d'eau** (eau seule), puisque les glucides sont déjà couverts.

## Décision du porteur (01/12/2026)
**Proposer l'eau, même en sortie courte.** « Proposer un plan » ajoute une boisson pour approcher la cible d'eau. De préférence, ce sera l'**eau seule** (sans glucides) quand les glucides sont déjà couverts, pour ne pas les dépasser. Les boissons se comptent par 250 mL (028).

## Critères d'acceptation
- [x] CA1 : reproduire le cas dans un test du moteur avec les valeurs exactes. Attendu : Protein bar X × 1 et EAU 250 mL, soit environ 20 g, 250 mL et 200 mg, dans la cible pour les trois jauges.
- [x] CA2 : en sortie courte, l'étape eau est faite comme pour une sortie longue (pas de 250 mL, eau au plus près, plafonds et règles de BUG-042 et du 050). La règle « à la soif » du 028 ne s'applique plus à la proposition. Le texte « Sortie courte : pas de plan de boisson imposé… » est retiré ou remplacé, en cohérence avec la jauge.
- [x] CA3 : la boisson choisie est la plus adaptée. Si les glucides sont déjà dans la cible, on prend une boisson qui ne les fait pas sortir de la zone, en général l'eau seule. Sinon, une boisson sucrée peut compléter.
- [x] CA4 : les écrans « À la soif » des tickets 015 et 016 (séance en cours, historique) sont revus pour rester cohérents. Une séance courte avec une boisson au plan n'affiche plus « À la soif ».
- [x] CA5 : non-régression (BUG-030, BUG-042, 050 et 052, propriétés) ; mise à jour de `ENGINE_VERSION` si l'ADR 006 l'impose. Validation métier par le PO : seuil, volume minimal, risque de boire trop (R5).

## Réalisation (développeur, 01/12/2026)

### Cause
1. **Règle du 028 (CA5)** : sous `composition.minDrinkPlanMinutes` (60 min), `PlanComposer` sautait l'étape eau. La jauge Eau, elle, garde sa cible (275 mL) : d'où « 0 mL sur 275 mL — Sous la cible » à côté du texte « Sortie courte… ». La piste hydratation (`schedule.minHydrationPlanMinutes`, 60 min) faisait de même : séance en cours et historique affichaient « À la soif ».
2. **Ordre des étapes** : lever seulement le seuil ne suffisait pas. L'étape eau passe avant les glucides et prend la première boisson à 750 mL, ISO ta (250 mL = 10 g). Il reste 9 g à couvrir, et le seul solide qui s'en rapproche est Gaume (15 g). Le plan devenait ISO ta sodium 250 mL + Gaume : 25 g (au-dessus de la zone), 250 mL et 67 mg. L'eau seule n'était jamais essayée.

### Correction
- **Paramètres (ADR 006)** : `composition.minDrinkPlanMinutes` et `schedule.minHydrationPlanMinutes` passent de 60 à **0 min** par défaut. **`ENGINE_VERSION` = 6** (ligne d'historique dans `EngineInfo.kt`). Une séance enregistrée en version 5 garde ses paramètres (60 min), donc l'ancienne règle (reproductibilité, testée).
- **Proposition (`PlanComposer`)** : nouvel essai « **glucides d'abord, puis eau** » (CA3). Il ne se lance que si les glucides du plan habituel (eau d'abord) sont hors de leur zone. Les glucides sont composés d'abord (solides, puis boissons sucrées si besoin), puis l'eau. À l'étape eau, une boisson ne peut pas faire dépasser la cible de glucides de plus de 10 % : c'est donc en général l'eau seule. Les mêmes variantes de choix sodium que pour BUG-042 sont essayées (boisson et solides départagés par le sodium). Un essai remplace le plan habituel seulement si toutes ces conditions sont réunies :
  - ses glucides sont **dans** la zone ;
  - l'eau n'est pas plus loin de sa cible ;
  - le sodium n'est pas moins bon (zone de la jauge, puis écart à la cible) ;
  - aucune limite de stock du 050 n'est atteinte si elle ne l'était pas avant ;
  - au plus **2 solides par heure** (décision D2 de BUG-042).

  Entre plusieurs essais retenus : le meilleur sodium, puis le moins d'unités. Les essais sodium de BUG-042 sont ensuite comparés à ce plan, comme avant.
- **Inchangé** : pas de 250 mL, plafonds de sécurité (eau ≤ plafond conseillé, glucides 120 g/h, sodium 1 500 mg/h), limites de stock, raisons du 052. Sans estimation hydratation, rien ne change (l'étape eau n'existe pas).

### Cas réel, avant / après
| | Avant (v5) | Après (v6) |
|---|---|---|
| Plan | Protein bar X × 1 | **Protein bar X × 1 + EAU 250 mL** |
| Glucides | 20 g / 19 (dans la cible) | 20 g (dans la cible) |
| Eau | 0 mL / 275 — **sous la cible** | 250 mL (91 %, dans la cible) |
| Sodium | 200 mg / 234 (dans la cible) | 200 mg (dans la cible) |
| Raisons | aucune | aucune |
| Texte « Sortie courte… » | affiché | absent |

Cibles reproduites dans le test : 55 min, facile, 20 °C, 50 %, profil moyen, sueur moyenne. Cela donne 300 mL/h et 255 mg/h, soit 275 mL et 233,75 mg ; glucides 19 g.

### Affichages « À la soif » et sortie courte (CA2, CA4) — à valider par le PO
Règle unique : **c'est la boisson au plan qui décide, plus la durée.**
- **Composition** : le texte « Sortie courte : pas de plan de boisson imposé… » s'affiche seulement si les paramètres de la séance ont un seuil supérieur à 0, donc pour une séance enregistrée en version 5 ou avant. Dans ce cas, la proposition ne propose pas d'eau non plus. Le texte n'apparaît plus pour une séance récente. Sans boisson en favori, la raison « aucune boisson en favori » s'affiche désormais aussi en sortie courte.
- **Horaires** : une sortie courte avec boisson a sa section Hydratation (débit, « Boire ~X mL toutes les N min », repère « Bidon 1 (250 mL) fini vers… »). Les rappels « + boire » et « bidon à finir » s'appliquent comme pour une sortie longue. Sans boisson au plan : « Aucune boisson dans le plan : bois selon la soif » (inchangé).
- **Séance en cours (015) et historique (016)** : « À la soif » n'apparaît plus que **sans boisson au plan**, quelle que soit la durée. Une séance courte avec une boisson au plan affiche la cible, le réalisé estimé et l'état de l'eau (et du sodium). Aucun code d'écran modifié : ces écrans suivent `HydrationTrack.planned`, qui est désormais vrai dès qu'une boisson est au plan.
- **Séances déjà enregistrées** (version 5) : elles gardent l'ancienne règle, conformément à l'ADR 006. Pour appliquer la nouvelle sur la séance du constat, il faut la **modifier puis l'enregistrer** (« Modifier », ticket 023 : le calcul et les paramètres sont réenregistrés) ou la recréer.

### Points à valider (PO)
- **Seuil** : il n'y en a plus (0 min). L'eau est proposée quelle que soit la durée.
- **Volume minimal et R5** : le premier pas est de 250 mL. Il n'est proposé que s'il tient sous le **plafond conseillé** de la séance (≤ 0,8 × perte estimée, ≤ 1 200 mL/h), qui reste inchangé. Exemples au calme (20 °C, effort facile) :
  - profil moyen (plafond 480 mL/h) : 250 mL possibles dès environ 31 min ;
  - petit transpireur (plafond 300 mL/h) : dès 50 min seulement.

  En dessous, aucune boisson n'est proposée et la raison « Eau sous la cible… » s'affiche. Entre ce seuil et environ 45 min, 250 mL dépasse la cible d'eau (plus proche que 0 mL) : la raison « Eau un peu au-dessus de la cible… » s'affiche. Le risque de boire trop reste borné par le plafond.
- **Boissons sucrées** : si aucune boisson n'est possible sans faire sortir les glucides de la zone (seulement ISO ta en favori, par exemple), la boisson sucrée complète comme avant (CA3, « sinon »).
- **Sur une sortie longue**, l'essai « glucides d'abord » peut aussi changer un plan dont les glucides étaient hors zone. Exemple aléatoire des tests : 1 h 15 à 20 g/h, eau et boisson à 23 g / 250 mL. Avant : 500 mL d'eau, 0 g. Après : 250 mL d'eau + 250 mL de boisson, 23 g dans la zone. Ce changement n'a lieu que s'il met les glucides dans la zone sans rien dégrader.

### Fichiers modifiés
- `engine/src/main/kotlin/app/fuel/engine/composition/PlanComposer.kt` : essai « glucides d'abord, puis eau », KDoc.
- `engine/src/main/kotlin/app/fuel/engine/CompositionParameters.kt`, `ScheduleParameters.kt` : défauts 60 → 0 min, KDoc.
- `engine/src/main/kotlin/app/fuel/engine/EngineInfo.kt` : `ENGINE_VERSION` = 6, historique.
- `app/src/main/kotlin/app/fuel/feature/fueling/FuelingPlan.kt`, `FuelingScreens.kt` : commentaires seulement (comportement porté par les paramètres).
- Tests moteur : `ProposalShortSessionTest` (nouveau : cas réel, eau plutôt que boisson sucrée, boisson sucrée seule, pas de boisson en favori, sorties de 10 à 55 min sous le plafond, paramètres v5). Tests mis à jour : `HydrationRhythmTest` (règle v5 sur paramètres explicites, et nouvelles règles v6 : piste, rappels, proposition), `PlanComposerQaTest` (Q-P05 : les raisons eau valent aussi sous 60 min), `ProposalSodiumPropertiesTest` (BUG-070 en v5, et v6), `ProposalSodiumQaPropertiesTest` (Q-042-2 : seul l'essai BUG-082 peut changer le plan, et toujours en mieux).
- Tests appli : `DrinkMlTest` (seuil v5 / v6), `ScheduleViewModelTest` (séance v5 sans plan de boisson ; séance v6 avec piste), `LiveSessionModelTest` et `HistoryModelTest` (sortie courte avec boisson : plus « À la soif »).

### Comment tester
- `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : vert le 01/12/2026 (moteur 373 tests, appli 971, données 158, réseau 70 ; 0 échec).
- Tests ciblés : `ProposalShortSessionTest`, `HydrationRhythmTest`, `ProposalSodium*`, `PlanComposerQaTest` (`:engine:test`), puis `DrinkMlTest`, `ScheduleViewModelTest`, `LiveSessionModelTest`, `HistoryModelTest` (`:app:testDebugUnitTest`).
- Manuel (S25) :
  1. Créer une sortie de 55 min (facile, 20 °C), avec les 6 favoris du constat, puis « Proposer un plan ». Attendu : Protein bar X × 1 et EAU 250 mL, trois jauges dans la cible, plus de texte « Sortie courte… ».
  2. Horaires : section Hydratation avec « Bidon 1 (250 mL) fini vers 0:55 ».
  3. Démarrer la séance : l'eau affiche une cible et un état, pas « À la soif ». Retirer l'eau du plan d'une autre sortie courte : « À la soif » revient.
  4. La séance du constat (enregistrée en version 5) garde l'ancien comportement tant qu'elle n'est pas modifiée puis réenregistrée.
