# Ticket 007 — Moteur : échéancier des prises

- **Statut** : terminé (D1 validé le 28/11/2026) — 25/11/2026
- **Taille** : S
- **Dépendances** : 006
- **Réf.** : architecture §6.5

## User stories couvertes
RAV-4 (logique), RAP-2 CA2 (libellés courts).

## Critères d'acceptation
- [x] RAV-4 CA1 : répartition des produits du plan sur la durée, intervalle réglable (défaut 20 min).
- [x] RAV-4 CA2 : aucune prise de glucides dans les 10 premières ni les 15 dernières minutes (paramétrable).
- [x] Prises simultanées (manger + boire) fusionnées en une seule prise.
- [x] RAP-2 CA2 : libellé ≤ 40 caractères pour chaque prise (test sur des noms de produits longs).
- [x] RAV-4 CA3 (support) : fonctions pures d'édition (déplacer, supprimer, ajouter) qui recalculent les totaux.

## Réalisation (developpeur, 25/11/2026)

### API (package `app.fuel.engine.schedule`)
- `IntakeScheduler(parameters).schedule(lines, durationMinutes, names = emptyMap(), intervalMinutes = null)` ⇒ `EngineResult<IntakeSchedule>`.
  - `lines` : `PlanEvaluation.lines` (ticket 006).
  - `names` : noms d'affichage par identifiant de produit, fournis par l'appli.
  - `intervalMinutes` : `null` ⇒ 20 min.
- `IntakeSchedule` contient :
  - `intakes` : liste de `ScheduledIntake(index, atMinutes, portions: List<PlanLine>, label, carbsGrams, waterMl, sodiumMg)` ;
  - `unplaced` (parts sans créneau autorisé), les totaux, `warnings`, `durationMinutes`, `intervalMinutes`, `names`, `engineVersion` et `parameters`.
- Éditions pures (RAV-4 CA3) : `move(schedule, index, newMinutes)`, `remove(schedule, index)`, `add(schedule, atMinutes, portions)`. Chacune recalcule la fusion, les numéros, les libellés, les totaux et les avertissements.
- `IntakeLabeler(maxLength).label(portions, names)` : libellé court.

### Règles
1. **Créneaux** : toutes les `intervalle` minutes depuis le départ (20, 40, 60…), strictement avant la fin ; intervalle réglable de 5 à 120 min.
2. **Glucides** (tout produit qui en contient, boissons comprises) : seulement entre 10 min et fin − 15 min (RAV-4 CA2, paramétrable).
   - Les solides (gels, barres) sont posés unité par unité sur le créneau le moins chargé en glucides. Entre créneaux à égalité, on prend le plus proche d'une répartition régulière produit par produit : la j-ème des k unités vise le créneau ⌊(j + ½) × m / k⌋.
   - Une quantité fractionnaire devient une dernière « unité » partielle.
   - Les boissons sucrées sont fractionnées à parts égales sur ces créneaux.
3. **Sans glucides** : l'eau plate est fractionnée à parts égales, et les pastilles réparties comme les solides (sur le sodium), sur tous les créneaux de la séance.
4. **Fusion** : manger et boire au même instant forment une seule prise, et les portions d'un même produit s'additionnent.
5. **Hors créneau** : ce qui n'a aucun créneau autorisé (séance trop courte) va dans `unplaced`, avec `ITEMS_NOT_SCHEDULED`. Rien n'est placé dans la fenêtre interdite.
6. **Éditions** : une prise de glucides déplacée à la main dans les minutes interdites est acceptée (« sauf modification manuelle ») mais signalée par `INTAKE_IN_NO_CARB_WINDOW`.
7. **Libellés** (RAP-2 CA2) : noms de l'utilisateur, plus « ×n » pour une quantité, « n mL » pour une boisson (arrondi au mL) et « + » entre produits. Le moteur ne contient aucun texte en français (ENF-6).
   - Si le libellé dépasse 40 caractères, les noms les plus longs sont raccourcis avec « … » ; en dernier recours, le libellé est tronqué.
   - La longueur maximale de 40 est garantie (testé sur des noms très longs).

### Cas de référence (calculés à la main, testés)
Produits de test :
- Gel : 25 g de glucides, 50 mg de sodium ;
- Barre : 40 g ;
- Bidon : 500 mL, 30 g, 250 mg ;
- Eau : 500 mL ;
- Sel : pastille de 200 mg.

| Cas | Calcul | Résultat |
|---|---|---|
| S-R01 : 1 h 30, 4 gels + 1 bidon | créneaux 20/40/60/80 ; glucides seulement à 20/40/60 ; bidon ⅓ par créneau (167 mL, 10 g) ; gels aux positions 0, 1, 1, 2 | 20 : « Bidon 167 mL + Gel » 35 g ; 40 : 35 g ; 60 : « Bidon 167 mL + Gel ×2 » 60 g ; total 130 g, 500 mL, 450 mg |
| S-R02 : 30 min, 2 gels + bidon + eau | seul créneau 20, hors fenêtre 10–15 min | « Eau 500 mL » à 20 ; bidon et gels non placés + `ITEMS_NOT_SCHEDULED` |
| S-R03 : 1 h 30, 2 pastilles + eau | 4 créneaux ; pastilles aux positions ⌊1⌋ et ⌊3⌋ | sel à 40 et 80 ; eau 125 mL à chaque créneau |
| S-R04 : 2,5 gels / 2 barres + 3 gels sur 2 h | unité partielle ; barres aux positions 1 et 3, gels 0, 2, 4 | 25 / 25 / 12,5 g (« Gel ×0.5 ») ; 25 / 40 / 25 / 40 / 25 g |
| Intervalle de 15 min sur 1 h | créneaux 15, 30, 45 (fenêtre 10–45) | un gel à chaque créneau |
| Éditions (3 gels + eau, 1 h 30) | déplacer la prise 1 à 40 ⇒ fusion (50 g, 250 mL) ; à 5 min ou à 80 min ⇒ alerte ; supprimer la prise 2 ⇒ 50 g ; ajouter une barre à 70 ⇒ 5 prises, 115 g ; ajouter un gel à 20 ⇒ « Eau 125 mL + Gel ×2 » | — |

Propriétés testées sur une grille (5 plans × 7 durées × 5 intervalles) :
- conservation des glucides et de l'eau (placés + non placés = plan) ;
- aucune prise de glucides hors de 10 min – (fin − 15 min) ;
- libellés ≤ 40 caractères ;
- prises triées et numérotées de 1 à n ;
- `ITEMS_NOT_SCHEDULED` présent si et seulement s'il reste quelque chose de non placé ;
- résultat déterministe et indépendant de l'ordre des lignes.

### Compatibilité avec le PoC des rappels (`app/…/reminders/ReminderPlan.kt`, non modifié)
Le PoC suppose `intakeCount` prises à intervalle fixe : la prise `i` est à `startWallMs + pausedTotalMs + i × intervalMs`. Correspondance à prévoir au ticket 015 :

| Échéancier (moteur) | PoC rappels |
|---|---|
| `IntakeSchedule.intakes.size` | `PocSession.intakeCount` |
| `ScheduledIntake.index` (1..n) | index de prise |
| `ScheduledIntake.atMinutes × 60 000` | `ReminderPlan.sessionTimeMs(index)` (aujourd'hui `index × intervalMs`) |
| `startWallMs + pausedTotalMs + atMinutes × 60 000` | `ReminderPlan.plannedWallMs(session, index)` |
| `ScheduledIntake.label` (≤ 40, déjà conforme) | texte de notification ; `fitNotificationText` reste un filet de sécurité idempotent |

Les deux modèles ne coïncident que si les prises tombent toutes sur la grille régulière et qu'aucun créneau n'est vide. Ce n'est plus vrai dès que les 15 dernières minutes sont sans glucides, qu'un créneau est vide ou qu'une prise a été modifiée à la main. Au ticket 015, `PocSession` devra donc stocker la **liste des décalages** (`atMinutes` de chaque prise), et non `intervalMs × index`. Pause et reprise restent inchangées : `pausedTotalMs` décale toutes les prises restantes.

### Ce qui a été fait
- `engine/src/main/kotlin/app/fuel/engine/`
  - `ScheduleParameters.kt` (nouveau) : intervalle 20 min (5–120), 10 / 15 min sans glucides, libellé ≤ 40 caractères, durée de 1 min à 48 h ; paramètres validés et finis.
  - `EngineParameters.kt` : nouveau bloc `schedule`.
  - `CalcModel.kt` : avertissements `ITEMS_NOT_SCHEDULED`, `INTAKE_IN_NO_CARB_WINDOW` ; erreurs `INTERVAL_OUT_OF_RANGE`, `INTAKE_INDEX_OUT_OF_RANGE`, `INTAKE_TIME_OUT_OF_RANGE` (réutilisées : `DURATION_*`, `ITEM_*`, `QUANTITY_OUT_OF_RANGE`).
  - `schedule/IntakeScheduler.kt` et `schedule/IntakeLabeler.kt` (nouveaux).
- `engine/SOURCES.md` (section RAV-4) ; ADR 006 : « Mise en œuvre (ticket 007) ».
- Tests : `schedule/IntakeSchedulerTest.kt` (14 tests) ; clé `schedule` dans `EngineParametersSerializationTest`.

### Hypothèses à faire valider par le porteur
1. Premier créneau à `intervalle` minutes (20 min), aucun au départ ; dernier créneau strictement avant la fin.
2. Les boissons sucrées suivent la fenêtre glucides (10 min – fin − 15 min) ; l'eau plate et le sel peuvent être pris jusqu'au dernier créneau.
3. En cas d'égalité de charge, le créneau le plus proche d'une répartition régulière l'emporte, puis le plus tôt. Exemple : 4 gels sur 3 créneaux ⇒ 2 gels au dernier créneau.
4. Les boissons sont fractionnées à parts égales, au mL près à l'affichage (pas de gorgées arrondies à 50 mL).
5. Libellés : fractions à 2 chiffres significatifs avec un point décimal (« ×0.5 », « ×0.04 ») ; l'appli peut reformater (les portions sont fournies).
6. Ce qui ne trouve aucun créneau n'est pas placé de force : c'est signalé et l'utilisateur peut l'ajouter à la main.
7. `ENGINE_VERSION` reste à 1.

### Codes à traduire dans `:app` (tickets 010, 014)
`ITEMS_NOT_SCHEDULED`, `INTAKE_IN_NO_CARB_WINDOW`, `INTERVAL_OUT_OF_RANGE`, `INTAKE_INDEX_OUT_OF_RANGE`, `INTAKE_TIME_OUT_OF_RANGE`.

### Comment tester
```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :engine:check
```
Exécution réelle (`./gradlew :engine:check --rerun-tasks`) : **BUILD SUCCESSFUL, 282 tests (14 nouveaux), 0 échec, 0 ignoré**. Couverture : 98,8 % des instructions (13 139 / 13 296), 95,8 % des branches (978 / 1 021), 99,8 % des lignes. Fichiers `engine/` conformes à Spotless.

## Revue + QA (25/11/2026)

### Revue (relecteur) — rien de bloquant

**Important**
1. `schedule/IntakeScheduler.kt:240-251` : la quantité n'est pas bornée. `PlanComposer` limite à `maxQuantity` (1 000), mais `placeUnits` (l. 159-163) matérialise une ligne par unité et parcourt tous les créneaux pour chacune : 300 000 unités ⇒ 1,4 s, 1e12 ⇒ `OutOfMemoryError`.
   - Correction : contrôler `quantity <= maxQuantity` dans `validateLines` (`schedule` et `add`) ⇒ `QUANTITY_OUT_OF_RANGE`. → **BUG-011**.
2. `schedule/IntakeScheduler.kt:197-200` (fusion par `item.id`, `same.first().item`) et `:139-145` (`add` ne contrôle les doublons qu'à l'intérieur des portions ajoutées) : ajouter un `FuelItem` de même `id` mais aux valeurs différentes sur un créneau existant compte les anciennes valeurs. Exemple : 100 g au lieu de 115 g, sans aucun signal.
   - Correction : refuser le conflit dans `add`, ou regrouper par `item`. → **BUG-012**.
3. `schedule/IntakeScheduler.kt:139-145` et `:181-182` : `add` ne retire rien de `unplaced`. Si l'utilisateur ajoute à la main le produit non placé (hypothèse 6), `ITEMS_NOT_SCHEDULED` reste affiché, et « placé + non placé » compte ce produit deux fois.
   - Correction : retirer de `unplaced` les quantités ajoutées de même produit (au plus la quantité non placée), ou documenter que l'écran 014 ignore `unplaced` après édition. À trancher au ticket 014.
4. Ticket 015 (compatibilité rappels) : la liste `atMinutes` convient : instants croissants, dans la séance, convertibles en ms, une alarme par prise. En revanche, 48 h à 5 min donnent 575 prises, et `add` n'a pas de limite. C'est au-delà de la limite usuelle de 500 alarmes simultanées par appli sous Android.
   - Correction (ticket 015) : programmer de proche en proche, par exemple les 50 prochaines prises, et reprogrammer à chaque déclenchement ou reprise. À ajouter au ticket 015.

**Mineur**
5. `schedule/IntakeLabeler.kt:38-47` : `%.1f` affiche 0,04 « ×0 » et 0,96 « ×1 ». Cas réel : 2,04 gels donnent une prise « Gel ×0 ».
   - Correction : 2 chiffres significatifs, jamais « ×0 », ou pas d'unité partielle sous 0,05. → **BUG-010**.
6. `schedule/IntakeLabeler.kt:31-35` : `dropLast(1)` et `take(maxLength - 1)` coupent les paires de substitution (emoji dans un nom).
   - Correction : couper par point de code ou graphème (`BreakIterator`). → **BUG-010**.
7. `schedule/IntakeScheduler.kt:181-182` et `:230` : les éditions utilisent les paramètres de l'instance, pas `schedule.parameters`. Un échéancier enregistré, puis édité après un changement de réglages, change en silence de fenêtre, de longueur de libellé et de `parameters`.
   - Correction : `build` avec `schedule.parameters`, ou refuser si les paramètres diffèrent.
8. `schedule/IntakeScheduler.kt:84` : les créneaux sont cumulés par additions successives. Ce n'est pas faux (Q-E25 : exact à 1e-9 près pour 7,3 min), mais `(1..n).map { it * interval }` avec n = ⌈durée / intervalle⌉ − 1 est exact et rend la borne du nombre de créneaux explicite.
9. `schedule/IntakeScheduler.kt:194` : la fusion parcourt toutes les clés (O(n²)). C'est négligeable pour n ≤ 600 ; `floorKey` / `ceilingKey` du `TreeMap` suffiraient.
10. `schedule/IntakeScheduler.kt:118-126` : la mise en forme de `if (it.index ==\n index)` (Spotless) est peu lisible. Correction : `val at = if (it.index == index) newMinutes else it.atMinutes`.
11. `schedule/IntakeScheduler.kt:106-108` : les pastilles sont réparties sur leur seul sodium, sans tenir compte du sodium déjà apporté par les gels et les bidons. Ce choix est acceptable mais à mentionner dans les hypothèses (D1).

**Vérifié sans remarque**
- Créneaux 20/40/…, strictement avant la fin.
- Fenêtre [10 ; fin − 15], bornes incluses et paramétrables.
- Fractionnement des boissons (sucrées sur la fenêtre, eau partout).
- Fusion.
- Totaux = plan − `unplaced`.
- Entrées NaN / ±∞ (durée, intervalle, produits, quantités, instants d'édition) ⇒ erreurs typées.
- Durée < intervalle ⇒ tout non placé, signalé.
- Durée 48 h ⇒ au plus 575 créneaux.
- Déterminisme.
- Aucun texte en français dans le moteur (ENF-6).
- Pas de dépendance Android.
- `ENGINE_VERSION` inchangé.

**Corrections du ticket 006** (`composition/PlanComposer.kt:66-95`) : la règle de sécurité est respectée. Les plafonds `caps(...)` s'appliquent à chaque étape (eau, glucides, sodium), y compris au « dernier ajout » : `closer` est choisi parmi `allowed`, l. 180-185.
- Glucides : ≤ min(cible + 10 %, 120 g/h × durée) à l'étape eau, ≤ 120 g/h × durée ensuite.
- Sodium : ≤ 1 500 mg/h × durée (`maxSodiumMgPerHour` de l'hydratation, ou le repli).
- Eau : ≤ min(cible + 10 %, plafond conseillé × durée) avec estimation, ≤ 1 200 mL/h × durée sans estimation.

Les tests Q-P08, Q-P09 et Q-P10 de `PlanComposerQaTest` (grille avec et sans estimation) sont réactivés et passent. Le contrôle croisé Q-E40 (proposition puis échéancier) passe aussi.

### QA

Commande : `JAVA_HOME="C:\Program Files\Android\Android Studio\jbr" ./gradlew :engine:check --rerun-tasks`.

Résultat réel : **BUILD SUCCESSFUL, 309 tests, 0 échec, 4 ignorés** (les 4 tests `@Disabled` des bugs ci-dessous). Les 27 tests de `IntakeSchedulerQaTest` sont nouveaux.
- Couverture : 98,95 % des instructions (13 157 / 13 296), 96,5 % des branches (985 / 1 021).
- Spotless : `IntakeSchedulerQaTest.kt` conforme. `spotlessKotlinCheck` signale seulement `app/…/ProductsScreens.kt`, hors périmètre (autre agent).

Plan détaillé : `docs/tests.md` § 8 « Échéancier (007) ».

| Critère | Statut | Preuve |
|---|---|---|
| RAV-4 CA1 : répartition, intervalle réglable (défaut 20) | ✅ | Q-E03, Q-E06 (répartition régulière), Q-E01 (conservation) ; intervalles 5–120 dont 7,5 / 33,3 |
| RAV-4 CA2 : pas de glucides avant 10 min ni dans les 15 dernières (paramétrable) | ✅ | Q-E02 (grille de 882 échéanciers), Q-E22 (bornes, fenêtres 0/0 et 30/30) |
| Fusion manger + boire | ✅ | Q-E04, Q-E13 |
| RAP-2 CA2 : libellé ≤ 40 caractères | ✅ (longueur), réserve sur le contenu | Q-E30 (63 combinaisons × 3 jeux de noms) ; BUG-010 (« ×0 », emoji coupé) |
| RAV-4 CA3 : éditions qui recalculent les totaux | ✅ avec réserves | Q-E10 à Q-E14 (dont 300 éditions aléatoires) ; BUG-012 (conflit d'identifiant), remarque 3 (`unplaced`) |

Bugs ouverts :
- **BUG-010** (mineur) : libellé « ×0 » / « ×1 » et emoji coupé.
- **BUG-011** (moyen) : quantité non bornée, lenteur puis OOM.
- **BUG-012** (moyen) : `add` d'un produit au même `id` ⇒ totaux faux.

Non vérifié : notifications et relais sur la montre (ticket 015, appareil) ; calibration des fenêtres (D1).

## Corrections après revue et QA (developpeur, 25/11/2026)

| # | Point | Correction |
|---|---|---|
| BUG-011 | Quantité non bornée (lenteur, OutOfMemoryError) | Nouveau paramètre `ScheduleParameters.maxQuantity = 1 000` (même borne que la composition) ⇒ `QUANTITY_OUT_OF_RANGE` dans `schedule` et `add`. Nombre de prises borné par `maxIntakes = 600`, au-dessus des 575 créneaux possibles en 48 h toutes les 5 min ; au-delà, erreur **`TOO_MANY_INTAKES`**. |
| BUG-012 | `add` d'un identifiant existant avec d'autres valeurs | Refus **`ITEM_ID_CONFLICT`**. La fusion regroupe maintenant par produit complet, et non plus par identifiant seul. |
| Remarque 3 | `add` et produits non placés | La quantité ajoutée est déduite de `unplaced` jusqu'à épuisement ; `ITEMS_NOT_SCHEDULED` disparaît quand plus rien ne reste à placer. |
| BUG-010 | « ×0 » / faux « ×1 », emoji coupé | Les fractions s'affichent avec 2 chiffres significatifs, davantage si l'arrondi tomberait sur un entier (« ×0.04 », « ×0.96 », « ×2.96 »). Le raccourcissement et la troncature se font par graphème (`BreakIterator`). |
| M7 | Éditions et paramètres | `move`, `remove` et `add` utilisent `schedule.parameters` (fenêtre sans glucides, longueur des libellés, bornes). |
| M8 | Calcul des créneaux | Créneaux `(1..n).map { it × intervalle }`, sans accumulation d'erreurs d'arrondi. |
| M10 | Lisibilité | `move`, `validateTime`, `validateIndex` et `inCarbWindow` réécrits. |
| M11 | Hypothèse | Ajoutée ci-dessous, hypothèse 8. |
| Remarque 4 | Limite Android des alarmes | Note ajoutée dans le ticket 015 : ne programmer que les ≈ 50 prochaines alarmes et reprogrammer à chaque déclenchement. |

Les 4 tests QA `@Disabled` sont réactivés. Celui de BUG-012 attend maintenant `ITEM_ID_CONFLICT`. Nouveaux tests du développeur :
- fractions et emoji dans les libellés ;
- ajout déduit de `unplaced` ;
- conflit d'identifiant ;
- quantité et nombre de prises bornés.

Hypothèses supplémentaires à valider (D1) :
- 8. Les pastilles sont réparties sans tenir compte du sodium déjà apporté par les gels et les bidons (équilibrage sur leur seul sodium).
- 9. Au plus 600 prises par échéancier ; quantité ≤ 1 000 unités par ligne.

Nouveaux codes à traduire dans `:app` (ticket 014) : `InputError.TOO_MANY_INTAKES`, `InputError.ITEM_ID_CONFLICT`.

Exécution réelle : `./gradlew :engine:check --rerun-tasks` ⇒ **BUILD SUCCESSFUL, 312 tests (dont 27 QA échéancier), 0 échec, 0 ignoré**. Couverture : 98,8 % des instructions (13 490 / 13 654), 96,2 % des branches (1 017 / 1 057). Fichiers `engine/` conformes à Spotless.

## Validation du porteur (28/11/2026)

Toutes les hypothèses et valeurs par défaut de ce ticket (D1) sont **validées telles quelles** par le porteur. Toute modification ultérieure des tables devra incrémenter `ENGINE_VERSION`.
