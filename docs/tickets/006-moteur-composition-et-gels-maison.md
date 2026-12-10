# Ticket 006 — Moteur : composition du ravito et gels maison

- **Statut** : terminé (D1 validé le 28/11/2026) — 25/11/2026
- **Taille** : M
- **Dépendances** : 003, 005
- **Réf.** : ADR 006, architecture §6.5 ; ENF-9

## User stories couvertes
RAV-2 (CA1, CA2 — logique), RAV-3, PRO-2 (calcul).

## Critères d'acceptation
- [x] RAV-2 CA1 : pour une liste (produit, quantité) et des cibles, état par nutriment `BELOW / IN_RANGE / ABOVE` avec seuil ±10 % paramétrable.
- [x] RAV-2 CA2 : `proposePlan(favoris, cibles)` déterministe (mêmes entrées ⇒ même plan), atteint la cible glucides à ±10 % quand c'est possible, sinon explique pourquoi (ex. aucun favori glucidique).
- [x] RAV-3 CA1 / PRO-2 : `HomemadeGelCalculator(glucides, ratio 1:x)` ⇒ g de maltodextrine, g de fructose, eau suggérée ; ratio borné à [0 ; 1].
- [x] Recalcul des jauges < 100 ms pour 30 produits (test de performance JVM indicatif).

## Réalisation (developpeur, 25/11/2026)

### API (package `app.fuel.engine.composition`, sans dépendance à `:data`)
- **Produit** : `FuelItem(id, carbsGrams, sodiumMg = 0, waterMl = 0, fructoseRatio: Double? = null)`. L'appli convertit son `ProductSnapshot` : boisson ⇒ `waterMl = volumeMl`, gel ou barre ⇒ 0. Un ratio inconnu (`null`) est compté comme glucose. Les `id` doivent être uniques.
- **Plan** : `PlanLine(item, quantity)` (les fractions sont acceptées) ; **cibles** : `CompositionTargets(durationHours, carbsGramsPerHour, hydration: HydrationResult? = null)`, avec la cible glucides des tickets 003/004 et l'eau et le sodium du ticket 005.
- `PlanComposer.evaluate(lines, targets)` ⇒ `EngineResult<PlanEvaluation>` :
  - `totals` et `perHour` (`PlanTotals` : glucides, eau, sodium, fructose, glucose, glucides de type inconnu) ;
  - `gauges` (`NutrientGauge(nutrient, plannedTotal, targetTotal, ratio, status BELOW/IN_RANGE/ABOVE)`) : glucides toujours, eau et sodium si `hydration` est fournie ;
  - `warnings`, `itemWarnings(itemId, code)`, `assumptions`.
- `PlanComposer.proposePlan(favorites, targets)` ⇒ `EngineResult<PlanProposal(lines, evaluation, issues)>`. Algorithme glouton déterministe :
  1. eau : boissons, sans jamais dépasser le plafond conseillé du ticket 005 ;
  2. glucides : solides d'abord, et produits avec fructose en premier au-delà de 60 g/h ;
  3. sodium : pastilles.
  - Les raisons d'échec sont dans `ProposalIssue` : `NO_CARB_FAVORITE`, `CARB_TARGET_NOT_REACHED`, `NO_DRINK_FAVORITE`, `WATER_TARGET_NOT_REACHED`, `SODIUM_TARGET_NOT_REACHED`, `UNIT_LIMIT_REACHED`.
- `HomemadeGelCalculator.calculate(HomemadeGelInput(gelCount, carbsPerGelGrams, fructoseRatio? = 1:0,8, sodiumPerGelMg = 0))` ⇒ `HomemadeGelResult(recipe, steps, assumptions…)`.
  - `recipe` : g de poudre de maltodextrine et de fructose, eau (mL), sel (g), masse d'un gel ;
  - `recipe.gel` : le `FuelItem` du gel, réutilisable directement dans le plan.
- Pour le ticket 007 (échéancier) : partir de `PlanEvaluation.lines` (produit et quantité) et de `CompositionTargets.durationHours`.

### Contrôles d'un plan
- Jauges ± 10 %, bornes incluses (`inRangeTolerance`, RAV-2 CA1).
- Eau et sodium par heure contrôlés par `HydrationPlanChecker` (ticket 005) : plafond conseillé, perte sudorale, maximum, « beaucoup d'eau, peu de sodium », sodium max.
- `GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT` : glucose (glucides hors fructose, type inconnu compris) > 60 g/h, donc fructose nécessaire mais absent ou insuffisant.
- `PLANNED_CARBS_ABOVE_SOFT_CAP` : plus de 120 g/h.
- Par produit : `DRINK_CARB_CONCENTRATION_HIGH` (plus de 80 g/L, indicateur simplifié de l'osmolalité) et `DRINK_SODIUM_CONCENTRATION_HIGH` (plus de 1 500 mg/L).

### Ce qui a été fait
- `engine/src/main/kotlin/app/fuel/engine/`
  - `CompositionParameters.kt` (nouveau) : `CompositionParameters` et `HomemadeGelParameters`, sourcés, finis et validés.
  - `EngineParameters.kt` : nouveaux blocs `composition` et `homemadeGel`.
  - `CalcModel.kt` : étapes des gels maison (`GEL_*`, `MALTODEXTRIN_*`, `FRUCTOSE_*`), 4 avertissements, 3 hypothèses (`CARB_TYPE_UNKNOWN`, `DEFAULT_FRUCTOSE_RATIO`, `POWDER_CARB_CONTENT_ASSUMED`), 12 erreurs (`ITEM_*`, `FRUCTOSE_RATIO_OUT_OF_RANGE`, `QUANTITY_OUT_OF_RANGE`, `TARGET_CARBS_OUT_OF_RANGE`, `TARGET_DURATION_MISMATCH`, `GEL_COUNT_OUT_OF_RANGE`, `CARBS_PER_GEL_OUT_OF_RANGE`, `SODIUM_PER_GEL_OUT_OF_RANGE`).
  - `composition/CompositionModel.kt`, `composition/PlanComposer.kt`, `composition/HomemadeGelCalculator.kt` (nouveaux).
- `engine/SOURCES.md` (section RAV-2 / RAV-3) ; ADR 006 : « Mise en œuvre (ticket 006) ».
- Tests :
  - `composition/PlanComposerTest.kt` : évaluation, jauges, transporteurs, plafond, boissons, hydratation, performance, propositions, grille « plafond d'eau jamais dépassé », validation ;
  - `composition/HomemadeGelCalculatorTest.kt` ;
  - `EngineParametersSerializationTest.kt` : clés des nouveaux blocs.

### Cas de référence (calculés à la main, testés)
Produits de test :
- gel 25 g de glucides, 50 mg de sodium, ratio 1:0,8 ;
- barre 40 g, 100 mg, ratio inconnu ;
- bidon 500 mL, 30 g (60 g/L), 250 mg, ratio 1:0,5 ;
- eau 500 mL ;
- pastille 200 mg de sodium.

| Cas | Calcul | Résultat |
|---|---|---|
| C-E01 : 2 h à 60 g/h ; 2 gels + 1 barre + 1 bidon | 50 + 40 + 30 = 120 g ; fructose 50 × 0,8 / 1,8 + 30 × 0,5 / 1,5 = 32,2 g | IN_RANGE (1,00), glucose 43,9 g/h, `CARB_TYPE_UNKNOWN` |
| C-E02 : jauge à 100 g de cible | 89 / 90 / 110 / 111 g | BELOW / IN_RANGE / IN_RANGE / ABOVE |
| C-E03 : 3 h, 7 barres / 11 gels | 93,3 g/h de glucose / 275 ÷ 1,8 ÷ 3 = 50,9 g/h | alerte transporteurs / aucune |
| C-E04 : 1 h, 5 barres | 200 g/h | glucose + plafond 120 g/h |
| C-E05 : boissons 100 g/L ; 2 000 mg/L ; 80 g/L et 1 500 mg/L pile | — | 2 alertes par produit ; pile ⇒ rien |
| C-E06 : H-R02 (4 h, eau 690 mL/h, plafond 832, sodium 586,5 mg/h) | 6 bidons + 2 gels : 750 mL/h, 400 mg/h (533 mg/L) ; 7 bidons : 875 mL/h ; 6 eaux + 9 gels : 150 mg/L | eau IN_RANGE, sodium BELOW, aucune alerte / plafond conseillé / beaucoup d'eau, peu de sodium |
| C-P01 : proposition 4 h à 60 g/h + H-R02 | eau : 5 bidons (2 500 ≥ 2 484) ; glucides 150 + 2 barres = 230 (≥ 216) ; sodium 1 450 + 4 pastilles = 2 250 (≥ 2 111) | 2 barres, 5 bidons, 4 pastilles ; 3 jauges IN_RANGE ; aucune alerte ; déterministe |
| C-P03 : 1 h à 30 g/h, barres de 40 g seulement | aucune unité ne tient sous 33 g ; 1 barre rapproche | 1 barre + `CARB_TARGET_NOT_REACHED` |
| C-P04 : 3 h à 90 g/h, barre + gel | fructose prioritaire au-delà de 60 g/h | 10 gels (250 g), aucune alerte ; à 50 g/h : 4 barres |
| C-P05 : gels seuls + H-R02 | 9 gels = 225 g ; sodium 450 < 2 111 | `NO_DRINK_FAVORITE`, `SODIUM_TARGET_NOT_REACHED` |
| G-R01 : 10 gels de 25 g, 1:0,8 | 250 g ; maltodextrine 138,9 g de glucides ⇒ 146,2 g de poudre ; fructose 111,1 g ; eau 150 mL | gel ≈ 40,7 g |
| G-R02 : 4 gels de 30 g, 1:0,5, 100 mg de Na | 80 / 0,95 = 84,2 g ; 40 g ; 72 mL ; sel 400 / 393,4 = 1,017 g | — |

Performance (indicative) : `evaluate` sur 30 produits prend bien moins de 100 ms en moyenne sur 100 exécutions après mise en route (testé).

### Hypothèses à faire valider par le porteur
1. Seuil « transporteurs multiples » de 60 g/h de glucose ; les glucides de ratio inconnu sont comptés comme glucose, ce qui peut déclencher l'alerte pour des produits qui contiennent en fait du fructose.
2. Concentration des boissons : alerte au-delà de **80 g/L** (6–8 %), comme indicateur simplifié de l'osmolalité, et au-delà de **1 500 mg/L** de sodium.
3. ~~Gels maison : ratio par défaut 1:0,8 (borné à 0–1) ; poudres à 95 % (maltodextrine) et 100 % (fructose) de glucides ; eau 0,6 mL par g de glucides ; l'eau du gel ne compte pas comme boisson.~~ **Retiré au ticket 029** (décision du porteur, 28/11/2026) : plus d'outil « gels maison » ni de réglage de ratio dans le profil ; un gel fait maison se déclare comme un produit ordinaire (type Gel, glucides, ratio glucose:fructose facultatif). `HomemadeGelCalculator` et le bloc de paramètres `homemadeGel` sont supprimés (moteur version 2) ; les paramètres des séances enregistrées en version 1 restent lisibles.
4. Proposition :
   - unités entières ;
   - l'eau ne dépasse jamais la borne haute ni le plafond conseillé, quitte à rester sous la cible (`WATER_TARGET_NOT_REACHED`) ;
   - pour les glucides, un dernier ajout est permis au-dessus de la borne s'il rapproche de la cible ;
   - le sodium n'est complété que par des produits sodés sans glucides ni eau (pastilles) ;
   - au plus 200 unités.
5. Un même produit ne peut pas figurer deux fois (`ITEM_ID_DUPLICATE`) : l'appli additionne les quantités.
6. Caféine : non suivie par le moteur (hors ticket).
7. `ENGINE_VERSION` reste à 1 (ajout seul) ; passée à 2 au ticket 029 (retrait du bloc `homemadeGel`, aucune valeur de calcul modifiée).

### Codes à traduire dans `:app` (ticket 010)
Avertissements, hypothèses, erreurs et `ProposalIssue` ci-dessus ; étapes `GEL_*`.

### Comment tester
```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :engine:check
```
Exécution réelle (`./gradlew :engine:check --rerun-tasks`) : **BUILD SUCCESSFUL, 232 tests (22 nouveaux), 0 échec, 0 ignoré**. Couverture : 98,8 % des instructions (10 609 / 10 734), 95,0 % des branches (765 / 805), 99,9 % des lignes. Fichiers `engine/` conformes à Spotless.

## Revue + QA (25/11/2026)

Revue (relecteur) puis QA (qa), sans modification du code de production. Statut proposé : **à corriger**
(BUG-006 à BUG-008, R5), puis nouvelle passe QA.

### Remarques de revue

**Bloquant**
- **B1 — Sodium proposé au-dessus de 1 500 mg/h (BUG-007).** `composition/PlanComposer.kt:73-74` (étape eau : le sodium des boissons n'est pas borné) et `:119-123` (étape sodium : `allowOvershoot = true` sans borne). Le plan proposé par le moteur viole le garde-fou HYD-1 CA2 et déclenche son propre `PLANNED_SODIUM_ABOVE_MAX`. Correction : `sodiumUpper = min(cible × 1,1, maxSodiumMgPerHour × h)`, contrôlé dans `extraOk` de l'étape eau et dans l'étape sodium.
- **B2 — Eau non bornée sans estimation hydratation (BUG-008).** `PlanComposer.kt:58` (`waterUpper = +∞`) et `:190` (aucun contrôle si `hydration == null`). Des boissons seules donnent 1 375 mL/h sans aucun avertissement (risque d'hyponatrémie, R5). Correction : borner l'eau à `maxWaterMlPerHour × h` quand `hydration` vaut `null` et contrôler dans `evaluateValid`, ou rendre `hydration` obligatoire dès qu'un favori est une boisson.

**Important**
- **I1 — Glucides proposés au-dessus de 120 g/h (BUG-006).** `PlanComposer.kt:55` (`carbsUpper = cible × 1,1`) et `:102` (« dernier ajout » jusqu'à presque 2 × la cible). Une cible vélo de 120 g/h avec des gels de 25 g donne 125 g/h et `PLANNED_CARBS_ABOVE_SOFT_CAP`. Correction : `carbsUpper = min(cible × 1,1, carbsSoftCapGramsPerHour × h)`, appliqué aussi au dernier ajout.
- **I2 — Cible glucides sans borne haute.** `PlanComposer.kt:277` : `TARGET_CARBS_OUT_OF_RANGE` ne contrôle que `≥ 0` et fini. Une cible de 300 g/h est acceptée et la proposition la suit. Correction : borne haute paramétrée (par ex. 2 × le plafond doux), ou plafonnement de la proposition (I1).
- **I3 — Durée sans minimum (BUG-009).** `PlanComposer.kt:271` : sans hydratation, une durée de 1e-320 h donne des débits infinis dans un `Success`. Correction : `minDurationHours = 1/60` et erreur `DURATION_TOO_SHORT`, comme pour BUG-003.

**Mineur**
- **M1 — Cast non vérifié.** `PlanComposer.kt:195` : `check as EngineResult.Success` est sûr aujourd'hui (Q-L05 : produit maximal sur 1 min), mais fragile si `HydrationPlanChecker` ajoute une validation. Correction : `when` avec `error("…")` explicite.
- **M2 — Glucides des boissons ignorés.** `PlanComposer.kt:90` : dès qu'un solide existe, les boissons ne servent plus aux glucides, même si les solides ne permettent pas d'atteindre la cible (`CARB_TARGET_NOT_REACHED` alors qu'un bidon conviendrait). À documenter ou à revoir (repli sur les boissons sous `waterUpper`).
- **M3 — Mise en forme dégradée par ktlint.** `PlanComposer.kt:76-78`, `:213-219` et `:292-299` (`issues +=` / `errors +=` coupés, `if (x >\n 0.0\n)`) : lisibilité. Correction : `if (…) issues += X` sur une ligne et `val assumptions = listOfNotNull(…takeIf { totals.unknownTypeCarbsGrams > 0.0 })`.
- **M4 — Source O'Brien & Rowlands 2011.** `engine/SOURCES.md:187` et `CompositionParameters.kt:73` : la revue de l'article (PMID 21071509) est, à ma connaissance, *Am J Physiol Gastrointest Liver Physiol* 2011, 300(1):G181-G189, pas *Endocrinol Metab*. À corriger après vérification sur PubMed. O'Brien et al. 2013 (*MSSE* 45(9):1814-1824), Jeukendrup 2014, Kerksick 2017 et Baker 2016 sont cités correctement ; l'honnêteté des marqueurs [INCERTAIN] / « choix du projet » est bonne.
- **M5 — Identifiant fixe du gel maison.** `HomemadeGelCalculator.kt:117` : `HOMEMADE_GEL_ID` fixe. Deux recettes dans un même plan ⇒ `ITEM_ID_DUPLICATE`. Documenté (« à remplacer ») ; rappel pour le ticket 013.
- **M6 — Bornes de ratio non reliées.** `CompositionParameters.kt:96` : `HomemadeGelParameters.maxFructoseRatio` n'est pas relié à `CompositionParameters.maxItemFructoseRatio` (2,0). Un réglage > 2 produirait un gel refusé par `PlanComposer`. Mineur : contrôle croisé dans `EngineParameters.init`.

**Vérifié sans remarque** :
- calculs des totaux, débits, fructose / glucose, jauges ± 10 % (bornes incluses, cible 0) ;
- concentrations g/L et mg/L (division sûre : boisson ⇔ eau > 0) ;
- gels maison (poudres, eau, sel à 393,4 mg/g, masse) ;
- terminaison (chaque tour ajoute une unité ou sort, borne 200, < 2 s même avec des produits de 1e-6) ;
- déterminisme (tri par id, indépendant de l'ordre des favoris) ;
- NaN / ∞ / négatifs / doublons refusés ;
- paramètres finis validés, `encodeDefaults` ;
- `HydrationPlanChecker` bien appelé (plafond conseillé lu dans l'étape `WATER_CEILING`) ;
- aucune dépendance à `:data`, aucun texte utilisateur dans le moteur.

### QA — exécution réelle

`JAVA_HOME="C:\Program Files\Android\Android Studio\jbr" ./gradlew :engine:check --rerun-tasks` ⇒ **BUILD SUCCESSFUL, 265 tests, 0 échec, 7 ignorés** (les 7 tests `@Disabled` des bugs).

- 33 nouveaux tests dans `composition/PlanComposerQaTest.kt`, dont 26 actifs et verts.
- Couverture : 98,9 % des instructions (10 621 / 10 734), 95,9 % des branches (772 / 805).
- Les 7 tests désactivés ont été réactivés temporairement : ils **échouent tous** (7 / 7), ce qui confirme les bugs.
- `PlanComposerQaTest.kt` est conforme à Spotless. `spotlessKotlinCheck` global échoue sur deux fichiers de `app/` en cours de modification par le développeur, hors de ce ticket.

Détail des cas : `docs/tests.md` § 7.

| Critère | Statut | Preuve |
|---|---|---|
| RAV-2 CA1 : jauges BELOW / IN_RANGE / ABOVE ± 10 % paramétrable | **passe** | C-E02, Q-P04 (≈ 16 000 propositions), Q-S01 (tolérance modifiée sérialisée) |
| RAV-2 CA2 : `proposePlan` déterministe | **passe** | C-P01, Q-P06 (y compris l'ordre des favoris inversé) |
| RAV-2 CA2 : cible ± 10 % atteinte quand c'est possible, sinon explication | **passe** | Q-P07, Q-P05, C-P03…C-P05, Q-L01 |
| RAV-2 CA2 / R5 : la proposition respecte les garde-fous | **échoue** | eau conseillée : passe (Q-P01) ; 120 g/h : BUG-006 ; sodium max : BUG-007 ; eau sans estimation : BUG-008 |
| RAV-3 CA1 / PRO-2 : maltodextrine, fructose, eau ; ratio borné à [0 ; 1] | **passe** | G-R01, G-R02, Q-G01…Q-G05 |
| Recalcul des jauges < 100 ms pour 30 produits | **passe** (JVM, indicatif) | test dev « 30 products… » ; non mesuré sur téléphone |
| Non-régression vélo 35,06 g/h | **passe** | Q-NR1, tests existants |

### Bugs ouverts
- **BUG-006** (majeur) : proposition au-dessus de 120 g/h (`BUG-006-composition-proposition-au-dessus-de-120-g-h.md`).
- **BUG-007** (majeur) : proposition au-dessus de 1 500 mg/h de sodium (`BUG-007-composition-proposition-au-dessus-du-sodium-max.md`).
- **BUG-008** (majeur) : sans estimation hydratation, eau non bornée et non contrôlée (`BUG-008-composition-eau-non-bornee-sans-estimation-hydratation.md`).
- **BUG-009** (mineur) : durée infime ⇒ débits infinis (`BUG-009-composition-duree-infime-debits-infinis.md`).

Pour corriger : retirer `@Disabled` de Q-P08, Q-P09, Q-P10 et des 4 tests `BugReproductions.BUG-00N`. Adapter le test « observed behaviour documented in the bug tickets », qui fige le comportement actuel.

## Corrections après revue et QA (developpeur, 25/11/2026)

**Règle de principe** : la proposition ne dépasse jamais un plafond de sécurité, ni par le « dernier ajout », ni à l'étape eau, ni sans estimation hydratation.

| # | Point | Correction |
|---|---|---|
| B1 / BUG-007 | Sodium proposé > 1 500 mg/h | `sodiumUpper = min(cible × 1,1, maxSodiumMgPerHour × h)`, contrôlé aux étapes eau et sodium (dernier ajout compris). À l'étape glucides, le sodium des gels et barres est borné à 1 500 mg/h × h. |
| B2 / BUG-008 | Eau non bornée sans estimation | Sans `hydration`, l'eau est bornée à `fallbackMaxWaterMlPerHour × h` (1 200 mL/h) et le sodium à 1 500 mg/h. Dans `evaluate`, un plan saisi qui dépasse lève **`PLANNED_WATER_ABOVE_MAX_WITHOUT_ESTIMATE`** (eau) ou `PLANNED_SODIUM_ABOVE_MAX` (sodium). |
| I1 / BUG-006 | Glucides proposés > 120 g/h | `carbsUpper = min(cible × 1,1, 120 g/h × h)` ; le dernier ajout est borné à 120 g/h × h. Si la cible ne peut pas être approchée sans dépasser, la proposition renvoie `CARB_TARGET_NOT_REACHED`. |
| I2 | Cible glucides sans borne | **Erreur typée** `TARGET_CARBS_OUT_OF_RANGE` au-delà de `maxTargetCarbsGramsPerHour` = 150 g/h. Entre 120 et 150 g/h, la proposition est plafonnée à 120 g/h et la nouvelle issue **`CARB_TARGET_ABOVE_SOFT_CAP`** l'explique. |
| I3 / BUG-009 | Durée infime | `minDurationHours = 1/60` ⇒ `DURATION_TOO_SHORT`. |
| M1 | Cast non vérifié | `when` sur `EngineResult`, avec `error(…)` explicite si le contrôle était refusé. |
| M2 | Boissons ignorées pour les glucides | Ordre de remplissage des glucides : d'abord les solides sans dépassement, puis les boissons sans dépassement, puis un dernier ajout plus proche de la cible, toujours sous les plafonds. Ex. barre de 40 g trop grosse pour 30 g/h ⇒ 1 bidon de 30 g. |
| M3 | Lignes coupées | Réécriture des contrôles (`validateItems`, `evaluateValid`, `assumptions` en `listOfNotNull`). |
| M4 | Source 2011 | Corrigé : O'Brien & Rowlands, *Am J Physiol Gastrointest Liver Physiol* 2011, 300(1):G181-G189, titre et auteurs vérifiés via Europe PMC. Co-auteurs de 2013 vérifiés (Stannard, Clarke). |
| M5 | Identifiant fixe du gel maison | KDoc de `HOMEMADE_GEL_ID` : le **ticket 013** doit utiliser l'identifiant du produit enregistré (deux recettes dans un plan ⇒ `ITEM_ID_DUPLICATE`). |
| M6 | Bornes de ratio | `EngineParameters.init` exige `homemadeGel.maxFructoseRatio ≤ composition.maxItemFructoseRatio`. |

Tests :
- QA : les 7 `@Disabled` sont réactivés (Q-P08, Q-P09, Q-P10 et 4 BugReproductions). Le test `observed behaviour documented in the bug tickets` figeait l'ancien comportement ; il est réécrit pour le nouveau : 4 gels (100 g/h) + `CARB_TARGET_NOT_REACHED`, 9 bidons sans estimation (≤ 1 200 mL/h), durée infime ⇒ `DURATION_TOO_SHORT`.
- Dev : C-E04 utilise maintenant une cible de 100 g/h (200 g/h dépasse la borne de 150). Nouveaux tests : cible au-dessus du plafond doux, boissons qui complètent les glucides, eau bornée sans estimation, durée minimale, nouveaux paramètres, contrôle croisé du ratio.
- Les cas C-P01, C-P03, C-P04 et C-P05 sont inchangés.

Hypothèses supplémentaires à valider (D1) :
- 8. Cible glucides maximale de 150 g/h (erreur au-delà) ; entre 120 et 150 g/h, la proposition est plafonnée à 120 g/h.
- 9. Garde-fous sans estimation hydratation : 1 200 mL/h d'eau et 1 500 mg/h de sodium.

Nouveaux codes à traduire dans `:app` : `PLANNED_WATER_ABOVE_MAX_WITHOUT_ESTIMATE`, `ProposalIssue.CARB_TARGET_ABOVE_SOFT_CAP`, `DURATION_TOO_SHORT` (composition).

Exécution réelle : `./gradlew :engine:check --rerun-tasks` ⇒ **BUILD SUCCESSFUL, 268 tests (dont 33 QA composition), 0 échec, 0 ignoré**. Couverture : 98,9 % des instructions (10 916 / 11 040), 95,9 % des branches (791 / 825). Fichiers `engine/` conformes à Spotless.

## Validation du porteur (28/11/2026)

Toutes les hypothèses et valeurs par défaut de ce ticket (D1) sont **validées telles quelles** par le porteur. Toute modification ultérieure des tables devra incrémenter `ENGINE_VERSION`.

### Hypothèses D1 révisées — BUG-030 (validées par le porteur le 28/11/2026)
- « Proposer un plan » propose les boissons **par ½ bidon** (remplace l'hypothèse « bidons entiers »).
- Étape eau : le dernier ajout peut dépasser la cible + 10 % s'il s'en rapproche, **jamais** le plafond conseillé.
- Étape glucides : chaque solide est essayé en premier (fructose d'abord au-delà de 60 g/h) ; le plan le plus proche de la cible est gardé, puis le plus court.
- Plafonds de sécurité inchangés ; tables inchangées, donc `ENGINE_VERSION` inchangé.
