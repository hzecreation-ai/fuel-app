# Ticket 109 — Corpus figé de non-régression du calcul de séance (moteur v7)

- **Statut** : **revue + QA favorable** (08/12/2026) — précédent : en revue (développeur, 08/12/2026) — découpage de l'ADR 013 validé par le porteur (08/12/2026)
- **Taille** : S (passe à M si la partie composition / échéancier, CA4, se révèle longue : le signaler avant de la réduire)
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : aucune. **Doit être fusionné avant** 110, 111 et 112 (il les protège).

## Besoin
[ADR 013](../decisions/013-regles-par-sport-et-calcul-de-seance.md) § 3 « Garanties » : avant de déplacer l'aiguillage du calcul de séance dans `:engine` (110), d'y ajouter les règles par sport (111) et de brancher l'échéancier par sport (112), **figer le comportement actuel** (moteur `ENGINE_VERSION = 7`) sur quelques milliers de cas, pour prouver que ces trois tickets ne changent **aucun chiffre, aucun avertissement, aucune erreur, aucun horaire**.

Ce ticket **ne modifie aucun code de production** : il ajoute un générateur, un fichier de référence et un test de comparaison.

## Constitution du jeu de cas

### Surface exercée
Les appels **de l'appli**, dont la signature ne change pas pendant 110 à 112 :
- `SessionCalculator(parameters).calculate(SessionRequest)` → `SessionOutcome` (succès ou erreurs) ;
- `SessionTargets.of(SessionEntity)` → `CompositionTargets` et `TargetsSource` (séance construite comme à l'enregistrement : `SaveSessionCalculation` ou l'équivalent des fixtures existantes) ;
- `PlanComposer(parameters.composition).proposePlan(…)` sur un **catalogue de produits fixe** du test (gel, barre, boisson glucidique, boisson électrolytes, eau plate, pastille de sel ; valeurs écrites dans le générateur, pas lues de la base) ;
- `IntakeScheduler(parameters.schedule).schedule(…)`, `HydrationRhythm(parameters.schedule).plan(…)`, `ReminderPlanner(parameters.schedule).plan(…)` sur le plan proposé, avec les mêmes entrées que `ScheduleViewModel` et `reminders/LiveReminders.kt` (intervalle par défaut, puis préférence du profil 15 et 30 min ; rappels « gorgées » activés et désactivés).

Le test vit dans `app/src/test/kotlin/app/fuel/domain/golden/` en **JUnit pur** (pas de Robolectric, pas d'Android) : il doit tourner en quelques secondes.

### Couverture exigée (familles de cas)
Chaque cas porte un identifiant stable et une **famille** (champ `family`) parmi :

| Famille | Contenu minimal |
|---|---|
| `grid-cycling-power` | vélo, modes `IF` (0,50 / 0,70 / 0,85 / 1,00 / bornes de la table) et `POWER_VI` (Pmoy + VI absent / 1,00 / 1,05 / 1,15), FTP 150 / 210 / 320 W, avec et sans travail prévu (`plannedWorkJoules`), intestin entraîné oui / non |
| `grid-cycling-perceived` | vélo sans capteur : `RPE` 1 à 10 et les 5 niveaux |
| `grid-running` | course : `RPE` 1 à 10 et les 5 niveaux ; un cas `IF` sur la course (doit partir en ressenti, `usesPower` faux) |
| `grid-trail` | trail : `RPE` et niveaux ; avec parcours (distance + D+, D+ absent) **sans durée** (durée estimée) et avec durée ; parcours très court / très long |
| `durations` | pour chaque sport et une intensité moyenne : 1, 30, 45, 75, 90, 150 min, 6 h, 24 h, 48 h, plus les bornes exactes des tables (paliers du plafond vélo selon la durée, sortie < 60 min de `HydrationRhythm`) |
| `weather` | température et humidité absentes (défaut moteur), froid (−5 °C, 5 °C), tempéré, chaud (30 °C / 70 %), très chaud (38 °C / 40 %) ; **pic** de température / humidité (BUG-033) présent / absent, pic plus chaud que la moyenne |
| `profiles` | 3 profils de sudation × poids absent / léger (50 kg) / lourd (95 kg) × intestin entraîné ; salinité jamais fournie (comportement actuel) |
| `reference` | cas de référence nommés : CAL-1 CA2 (FTP 210 W, 1 h 25, IF 0,70 ⇒ 35 g/h), cas des BUG-001, 003, 013, 033, 172 et de `TrainedGutTest` (relever les entrées dans leurs tests et y renvoyer dans `note`) |
| `invalid` | saisies erronées, **une famille entière** : IF 0 / négatif / au-delà du maximum, Pmoy 0, VI < 1, FTP absent en mode puissance, durée absente hors trail, durée 0 / négative / au-delà du maximum, `RPE` 0 et 11, `RPE` absent en mode `RPE`, humidité > 100 %, température hors bornes, poids 0 / négatif, trail sans durée ni parcours, distance sans D+, erreurs **cumulées** glucides + eau/sodium (BUG-013), mode `POWER_VI` invalide (intensité neutre de `fallbackIntensity`) |
| `params-v1`…`params-v7` | une sélection de 20 à 50 cas de la grille recalculés avec les **paramètres enregistrés des versions 1 à 7** (voir « Paramètres anciens ») |
| `random` | tirage pseudo-aléatoire à **graine fixe** (écrite dans le générateur) dans les domaines valides et aux bords, pour atteindre au total **2 000 à 5 000 cas** |

Pour chaque cas valide, les parties composition et échéancier (CA4) sont calculées sur **un sous-ensemble** (au moins 300 cas, dont tous les `reference`, toutes les durées de `durations` et au moins 50 `random`), pour garder le test rapide.

### Paramètres anciens
Jeux `EngineParameters` **tels qu'enregistrés** par les versions 1 à 7 du moteur, pris dans l'historique Git (sérialisation de `EngineParameters.DEFAULT` au commit qui a fixé chaque `ENGINE_VERSION`, avec `PersistenceJson`), copiés une fois dans `app/src/test/resources/golden/engine-v7/parameters-vN.json`. Les commits sources sont notés dans la « Réalisation ». Ceux que les tests de sérialisation reconstruisent déjà (v1 avec `homemadeGel`, v6 sans tables de plafond) sont repris de l'historique, pas reconstruits.

### Format
- Fichiers dans `app/src/test/resources/golden/engine-v7/` : `cases.jsonl` (une ligne JSON par cas, lisible en diff), `parameters-v1.json` … `parameters-v7.json`, `README.md` (origine, commit de génération, règle « jamais régénéré »).
- Une ligne = `{ "id", "family", "note", "parameters": "DEFAULT" | "v1"…"v7", "request": <SessionRequest sérialisée par PersistenceJson>, "expected": { … } }`.
- `expected` est un instantané **propre au test** (classes `Golden…` du test, pas les classes de production), pour que le format du fichier ne bouge pas quand le code est réorganisé :
  - `outcome` : `SUCCESS` ou `INVALID` ;
  - si `INVALID` : liste **ordonnée** des codes `InputError` ;
  - si `SUCCESS` : `durationMinutes` ; glucides (`targetGramsPerHour`, `totalGrams` et autres champs de `CarbValues`), étapes (liste ordonnée `id` + `value`), avertissements, hypothèses (listes ordonnées de codes), récupération ; eau et sodium (toutes les valeurs de `HydrationResult.values`, avertissements, hypothèses) ; `engineVersion` ;
  - `targets` : `CompositionTargets` de `SessionTargets.of` et `TargetsSource` ;
  - `schedule` : `ScheduleParameters` effectifs (aujourd'hui `parameters.schedule`, sérialisés) ;
  - pour le sous-ensemble : `proposal` (lignes du plan proposé : produit, quantité ; totaux ; état des jauges), `intakes` (minute et portions de chaque prise), `hydration` (piste continue, repères, contenants « finis vers… »), `reminders` (minute, type).
- Nombres écrits avec `Double.toString` (aller-retour exact).

### Comparaison
- Codes (erreurs, avertissements, hypothèses, étapes, types de rappel) : **égalité exacte des listes, ordre compris**.
- Nombres : `|a − b| ≤ 1e-9 × max(1, |b|)`.
- Le nombre de cas lus est égal au nombre attendu (constante du test) ; aucun cas ignoré en silence.
- Le message d'échec donne l'`id` du cas, le champ et les deux valeurs, et **liste tous les écarts** (pas seulement le premier), plafonnés à 50 lignes avec le total.

### Génération
- Générateur = test **désactivé par défaut** (`@Ignore` ou propriété système `fuel.golden.generate=true`), dans le même package, qui écrit les fichiers. Lancé **une seule fois** sur `develop` non modifié ; le commit est noté dans la « Réalisation » et le `README.md`.
- Le fichier n'est **jamais régénéré** pour faire passer un test. Une régénération exige une décision écrite (fiche de ticket + ADR si le calcul change volontairement, par exemple `ENGINE_VERSION = 8`).
- Garde : le test de comparaison vérifie l'empreinte SHA-256 de `cases.jsonl` contre une constante du test ; changer le fichier oblige donc à changer aussi cette constante, ce qui se voit en revue.

## Critères d'acceptation
- [x] CA1 : le générateur, le fichier `cases.jsonl`, les 7 jeux de paramètres et le test de comparaison existent au format décrit ci-dessus ; le `README.md` du dossier donne le commit de `develop` utilisé et la règle « jamais régénéré ».
- [x] CA2 : **couverture** — le test vérifie (et échoue sinon) que le fichier contient au moins un cas de chaque famille, chaque sport du catalogue × chaque mode d'intensité applicable, **chaque valeur** de `InputError`, `WarningCode`, `AssumptionCode` et `StepId` que les calculs de séance peuvent produire (liste d'exceptions **nommées et justifiées** dans le test pour les codes impossibles par cette surface), chaque `TargetsSource` atteignable, et au moins un cas de chaque famille `params-v1` à `params-v7`. Le total est entre 2 000 et 5 000 cas.
- [x] CA3 : **saisies erronées** — au moins 40 cas `invalid`, dont au moins 5 où erreurs glucides et eau/sodium sont cumulées (BUG-013) ; la liste ordonnée des erreurs est figée.
- [x] CA4 : **composition et échéancier** — pour le sous-ensemble défini plus haut (≥ 300 cas), `proposal`, `intakes`, `hydration` et `reminders` sont figés, avec l'intervalle par défaut et les préférences 15 et 30 min, rappels « gorgées » activés et désactivés ; au moins un cas < 60 min (pas de plan de boisson imposé).
- [x] CA5 : `ScheduleParameters` effectifs figés pour chaque cas (ils serviront à prouver `scheduleFor(sport) == schedule` au 112).
- [x] CA6 : le test de comparaison est **vert** sur le code actuel, en JUnit pur, et dure **moins de 30 s** sur le poste de développement (durée relevée dans la fiche).
- [x] CA7 : **contre-épreuves** (voir ci-dessous) faites, consignées dans la fiche avec le message d'échec obtenu, puis mutations retirées.
- [x] CA8 : **aucun changement visible pour l'utilisateur** : aucun fichier de `app/src/main`, `engine/src/main`, `data/src/main`, `network/src/main` modifié ; `ENGINE_VERSION` reste 7 ; `SessionRequest.FORMAT_VERSION` reste 1 ; schémas Room inchangés.
- [x] CA9 : `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; taille du dossier `golden/engine-v7/` relevée dans la fiche (attendu : quelques centaines de Ko à quelques Mo).

## Contre-épreuves attendues (le corpus doit détecter un écart)
Chaque mutation est **temporaire** (jamais commitée) ; pour chacune, le test de comparaison doit être **rouge** et nommer au moins un cas de la famille visée :
1. Plafond du ressenti `PerceivedEffortParameters` 90 → 89 g/h ⇒ cas course / trail / vélo sans capteur.
2. Une valeur de la table de sudation (`HydrationParameters`) +1 % ⇒ cas `weather` / `profiles`.
3. `SessionCalculator` : ne plus fusionner les erreurs eau/sodium dans le cas `Invalid` (BUG-013) ⇒ cas `invalid` cumulés.
4. `fallbackIntensity` : `NEUTRAL_RPE` 5 → 11 ⇒ au moins un cas `invalid` (erreur d'intensité inventée).
5. Hydratation en mode `POWER_VI` : prendre `request.intensityFactor` au lieu de l'étape `INTENSITY_FACTOR` ⇒ cas `grid-cycling-power`.
6. Durée estimée du trail : un coefficient du parcours modifié ⇒ cas `grid-trail` sans durée.
7. `trainedGut` ignoré (toujours faux) ⇒ cas avec intestin entraîné.
8. Pic de température ignoré ⇒ cas `weather` avec pic (avertissement chaleur).
9. `ScheduleParameters.defaultIntervalMinutes` 20 → 25 ⇒ `schedule` et `intakes`.
10. `CompositionParameters.inRangeTolerance` modifiée ⇒ `proposal`.
11. Dans le test, utiliser `EngineParameters.DEFAULT` à la place de `parameters-v6.json` ⇒ cas `params-v6` (le bloc v6 n'a pas de plafond selon la durée : les cas vélo avec puissance choisis pour cela doivent différer). Si aucun cas ne rougit, la sélection `params-v6` est insuffisante : la compléter.
12. **Tolérance** : ajouter `1e-6` à `targetGramsPerHour` dans l'adaptateur du test ⇒ rouge ; ajouter `1e-13` ⇒ vert (la tolérance est bien relative et très serrée).
13. **Intégrité** : supprimer une ligne de `cases.jsonl` ⇒ rouge (empreinte et nombre de cas) ; modifier une valeur attendue sans changer l'empreinte ⇒ rouge.

## Fichiers concernés
- Nouveaux : `app/src/test/kotlin/app/fuel/domain/golden/` (générateur, instantanés `Golden…`, test de comparaison, catalogue de produits fixe) ; `app/src/test/resources/golden/engine-v7/` (`cases.jsonl`, `parameters-v1.json` … `parameters-v7.json`, `README.md`).
- Lus seulement : `domain/SessionCalculator.kt`, `feature/fueling/SessionTargets.kt`, `engine/…/composition/PlanComposer.kt`, `engine/…/schedule/*`, tests existants des cas de référence.
- `docs/tests.md` : un paragraphe « Corpus figé v7 » (règle « jamais régénéré », comment lire un échec), rédigé avec la QA.

## Hors périmètre
- Toute modification du code de production (c'est le rôle de 110 à 112).
- Les sports à venir (natation, triathlon) : leur ajout changera le calcul et passera par un nouveau corpus ou une extension décidée par écrit.
- L'exposition de la salinité (`sweatSaltiness`) : différée (fiche 113 non ouverte) ; le corpus fige le comportement actuel, salinité jamais fournie.
- Les écrans : pas de test d'interface ni de capture.

## Réalisation (développeur, 08/12/2026)
Branche locale `test/109-corpus-fige` (commit `34f21ec` = `develop` `92defd7` + ADR 013 et fiches, aucun code modifié). **Aucun fichier de production modifié** (CA8) : seulement `app/src/test/…` et la documentation.

### Fichiers
- `app/src/test/kotlin/app/fuel/domain/golden/` :
  - `GoldenCorpus.kt` : familles, variantes d'enregistrement (`GoldenStorage`), jeux de paramètres (`DEFAULT`, `v1`…`v7`), lecture des ressources, (dé)codage d'une ligne, empreinte SHA-256 ;
  - `GoldenSnapshot.kt` : instantané propre au test (codes par leur nom, étapes `[id, valeur]`), calculé par la surface de l'appli : `SessionCalculator.calculate`, `toSessionEntity` puis `SessionTargets.of`, et pour le sous-ensemble `PlanComposer.proposePlan` (catalogue fixe), `IntakeScheduler` (solides et pastilles, comme `ScheduleViewModel`), `HydrationRhythm`, `ReminderPlanner` ;
  - `GoldenProducts.kt` : catalogue fixe (gel, barre, boisson glucidique, électrolytes, eau plate, pastille de sel) ;
  - `GoldenCaseFactory.kt` : grilles, références, saisies erronées, sélection `params-vN`, tirage à graine fixe `20261208` ;
  - `GoldenDiff.kt` (+ `GoldenDiffTest`) : comparaison (codes exacts dans l'ordre, nombres `|a − b| ≤ 1e-9 × max(1, |b|)`), message de tous les écarts plafonné à 50 lignes avec le total, précédé du nombre de cas en écart par famille ;
  - `GoldenCorpusTest.kt` : empreinte et nombre de cas, comparaison de chaque cas (et du format de `request`), couverture (CA2), famille `invalid` (CA3), sous-ensemble composition (CA4) ;
  - `GoldenCorpusGenerator.kt` : générateur **hors suite** (ignoré sans la variable d'environnement `FUEL_GOLDEN_OUT`, même mécanisme que `FUEL_CAPTURES_DIR`), refuse d'écraser un `cases.jsonl` existant.
- `app/src/test/resources/golden/engine-v7/` : `cases.jsonl`, `parameters-v1.json` … `parameters-v7.json`, `README.md` (origine, commits, règle « jamais régénéré », format).

### Corpus
- **2 553 cas** (108 `INVALID`), empreinte SHA-256 `4417008fb9e595e15866b744bcb4a9f924486a31ca33592c09849e175c2a14e6` (constantes `CASE_COUNT` et `SHA256` de `GoldenCorpusTest`). Généré une fois le 08/12/2026 sur `34f21ec`.
- Par famille : `grid-cycling-power` 432, `grid-cycling-perceived` 120, `grid-running` 123 (dont 3 modes puissance sur la course), `grid-trail` 125, `durations` 84 (4 sports/méthodes × 21 durées : 1, 29, 30, 31, 45, 59, 60, 61, 75, 90, 120, 150, 180, 240, 300, 360, 361 min, 24 h, 24 h 01, 47 h 59, 48 h), `weather` 186, `profiles` 144, `reference` 30 (dont 4 variantes d'enregistrement), `invalid` 64, `params-v1` à `params-v7` 35 chacune (245), `random` 1 000.
- Composition et échéancier (CA4) : 352 cas sélectionnés, **340 avec plan figé** (les 12 autres sont `INVALID`) : tous les `reference` et `durations` valides, 57 `random`, 5 par `params-vN`, un cas sur huit des grilles ; intervalle par défaut des paramètres puis 15 et 30 min, rappels sans et avec gorgées ; 6 cas sans plan de boisson imposé (< 60 min avec les paramètres v3 à v5).
- `TargetsSource` : `RECALCULATED` partout, sauf les variantes `PARAMS_UNREADABLE` et `TARGETS_DIFFER` (`SAVED`) et `INPUT_UNREADABLE` (`SAVED_CARBS_ONLY`) ; `ENGINE_VERSION_6` fige l'absence de plafond de séance (BUG-172). Les cas `params-vN` sont relus avec le texte exact de `parameters-vN.json` et `engineVersion = N`.
- Codes déclarés impossibles par cette surface (liste nommée et justifiée dans le test, qui échoue aussi si l'un d'eux apparaît) : erreurs, avertissements et hypothèse propres à la composition, à l'échéancier et au contrôle de plan ; `COURSE_ESTIMATE_TRAIL_ONLY` (parcours transmis seulement au trail) ; `EFFORT_SPEED_OUT_OF_RANGE` (pas de vitesse dans `SessionRequest`) ; `SODIUM_CAPPED_AT_MAX` (salinité jamais fournie : 1 200 mL/h × 850 mg/L = 1 020 < 1 500 mg/h). Tous les autres codes `InputError`, `WarningCode`, `AssumptionCode` et **toutes** les `StepId` sont présents.

### Paramètres anciens (commits sources)
Premier commit portant `ENGINE_VERSION = N` (`git log -S`) : v1 `40e8bf5`, v2 `049881b`, v3 `10de5c9`, v4 `42deacc`, v5 `44bf0fe`, v6 `cdbe1f2`, v7 `e502b85`. Pour chacun : `git archive` dans un dossier temporaire, module `:engine` seul, test ajouté hors dépôt qui sérialise `EngineParameters.DEFAULT` avec la configuration de `PersistenceJson` (vérifiée identique aux sept commits). v1 contient bien `homemadeGel` ; v6 n'a pas les tables de plafond selon la durée ; v3 à v5 ont `minDrinkPlanMinutes` = 60.

### Durée (CA6)
`GoldenCorpusTest` (JUnit pur, poste de développement) : comparaison des 2 553 cas en ≈ 1,3 s lancée seule, 2,4 s dans la suite complète ; classe entière ≤ 2,9 s.

### Contre-épreuves (CA7)
Mutations temporaires (script hors dépôt), retirées après chaque passe (`git checkout` des fichiers de production, copie de sauvegarde pour les fichiers de test) ; passe sans mutation verte.

| # | Mutation | Résultat |
|---|---|---|
| 1 | `PerceivedEffortParameters.softCapGramsPerHour` 90 → 89 | rouge ; cas en écart : `grid-cycling-perceived` 120, `grid-running` 121, `grid-trail` 125, `durations` 63, `weather` 124, `profiles` 96, `reference` 8, `random` 793… « grid-cycling-perceived-0001 : expected.carbs.steps[3][1] : attendu 90.0, obtenu 89.0 » |
| 2 | Sudation de base `MEDIUM` 800 → 808 mL/h (+ 1 %) | rouge ; `weather` 186, `profiles` 72, toutes les grilles… « expected.hydration.sweatRateMlPerHour : attendu 480.0, obtenu 484.79999999999995 » |
| 3 | `SessionCalculator` : erreurs eau/sodium non fusionnées | rouge ; `invalid` 10, `reference` 1 : « invalid-0055 : expected.errors : attendu 2 éléments ["INTENSITY_FACTOR_OUT_OF_RANGE","TEMPERATURE_OUT_OF_RANGE"], obtenu 1 éléments ["INTENSITY_FACTOR_OUT_OF_RANGE"] » |
| 4 | `NEUTRAL_RPE` 5 → 11 | rouge ; `invalid` 16 (+ `reference` 1, 1 cas par `params-vN`) : « invalid-0001 : expected.errors : attendu 1 éléments ["INTENSITY_FACTOR_OUT_OF_RANGE"], obtenu 2 éléments [… "RPE_OUT_OF_RANGE"] » |
| 5 | Hydratation : `request.intensityFactor ?: 0.0` au lieu de l'étape `INTENSITY_FACTOR` | rouge ; `grid-cycling-power` 144 (tous les `POWER_VI`), `random` 90 : « grid-cycling-power-0097 : expected.outcome : attendu "SUCCESS", obtenu "INVALID" » |
| 6 | Trail : 100 → 110 m de D+ par km-effort | rouge ; `grid-trail` 30 (sans durée), `random` 115 : « grid-trail-0001 : expected.durationMinutes : attendu 277.5, obtenu 269.3181818181818 » |
| 7 | `trainedGut = false` dans `SessionCalculator` | rouge ; `grid-cycling-power` 144, `profiles` 24, `params-v7` 3, `reference` 1 : « grid-cycling-power-0008 : expected.carbs.steps[11][1] : attendu 120.0, obtenu 90.0 » |
| 8 | Pic de température ignoré | rouge ; `weather` 63 : « weather-0004 : expected.hydration.warnings : attendu 1 éléments ["HEAT_STRESS"], obtenu 0 éléments [] » |
| 9 | `ScheduleParameters.defaultIntervalMinutes` 20 → 25 | rouge ; tous les cas `DEFAULT` : « expected.schedule.defaultIntervalMinutes : attendu 20.0, obtenu 25.0 », « expected.plan.intakes[0].intervalMinutes : attendu 20.0, obtenu 25.0 » |
| 10 | `CompositionParameters.inRangeTolerance` 0,10 → 0,12 | rouge ; 99 cas avec plan : « grid-cycling-power-0009 : expected.plan.gauges[1][4] : attendu "ABOVE", obtenu "IN_RANGE" » |
| 11 | Test : `EngineParameters.DEFAULT` à la place de `parameters-v6.json` | rouge ; `params-v6` 13, `reference` 1 : « reference-0026 : expected.carbs.targetGramsPerHour : attendu 101.57399999999998, obtenu 90.0 » (sélection suffisante) |
| 12 | Test : `targetGramsPerHour + 1e-6` / `+ 1e-13` | rouge (« attendu 6.48, obtenu 6.480001000000001 ») / **vert** |
| 13 | `cases.jsonl` : ligne 100 supprimée ; puis une valeur attendue modifiée (6.48 → 6.49) sans changer l'empreinte | rouge (« nombre de cas lus expected:<2553> but was:<2552> » et empreinte) ; rouge (empreinte, et « grid-cycling-power-0001 : expected.carbs.targetGramsPerHour : attendu 6.49, obtenu 6.48 ») |

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.domain.golden.*"` (le générateur y est ignoré).
- Vérification complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : **verte** (app 2 277 tests dont 166 ignorés — le générateur en fait partie —, data 190 (1), engine 494, network 143, 0 échec).

### Écarts à la fiche et points pour la revue
- **Taille** (CA9) : `cases.jsonl` fait **10,3 Mo** (≈ 590 Ko compressé, ordre de grandeur de ce que Git stocke), au-dessus des « quelques Mo » attendus ; dossier `golden/engine-v7/` : 10,3 Mo. Répartition : calcul de séance ≈ 6,1 Mo (≈ 2,4 Ko par cas : étapes glucides et eau/sodium, valeurs, conditions, cibles), `request` 1,2 Mo, `schedule` 1,0 Mo, `plan` 1,9 Mo. Réductions possibles, **non faites** (elles s'écartent du format de la fiche) : `random` 1 000 → 500 cas (≈ − 2 Mo, total 2 053) ; `schedule` par clé de paramètres (`"DEFAULT"`, `"v6"`…) dans un fichier à part au lieu de l'objet complet par cas (≈ − 1 Mo) ; `targets.hydration` remplacé par « identique au calcul » quand il l'est (≈ − 0,5 Mo) ; `request` sans les champs `null` (≈ − 0,6 Mo). À trancher avant fusion ; toute réduction = nouvelle génération (avant fusion, donc sans décision de régénération).
- Format : deux champs en plus dans une ligne, `storage` (variante de relecture, pour atteindre chaque `TargetsSource`) et `composition` (sous-ensemble CA4) ; documentés dans le README. Les instantanés sont construits en JSON par `GoldenSnapshot` (et non par des classes `Golden…` sérialisables) pour un format compact (`[id, valeur]`), indépendant des classes de production.
- Générateur : variable d'environnement `FUEL_GOLDEN_OUT` plutôt qu'une propriété système (pas de modification du `build.gradle.kts` pour transmettre la propriété au test).
- **v7 enregistrée ≠ `DEFAULT`** : au commit `e502b85`, la courbe « intestin entraîné » avait un point 2 h → 80 g/h, retiré ensuite **sans changer `ENGINE_VERSION`** (`f0b699a`, BUG-172). Le corpus fige donc deux v7 (`params-v7` et `DEFAULT`). Sans conséquence ici, mais une séance enregistrée entre ces deux commits (développement seulement) se recalcule avec l'ancienne courbe.
- « distance sans D+ » est rangé dans `invalid` mais **accepté** (D+ = 0 m) ; idem « niveau absent » (Facile par défaut) : comportement actuel figé.
- Saisies non finies (NaN, infini) absentes : `PersistenceJson` ne sait pas les écrire dans `inputsJson` ; elles ne peuvent pas venir du formulaire.

## Décision du chef de projet (08/12/2026)
Taille du corpus acceptée telle quelle (10,3 Mo brut, ≈ 590 Ko compressé dans Git) : les réductions proposées affaibliraient la détection pour un gain négligeable (avis de la revue + QA).

## Revue + QA (08/12/2026)
**Verdict : favorable** — détail et messages d'échec dans [`docs/tests.md` § 117](../tests.md).
- CA1 à CA9 vérifiés. Aucun fichier de production modifié ; `ENGINE_VERSION` 7, `FORMAT_VERSION` 1.
- Déterminisme : générateur relancé deux fois hors dépôt (dont une fois en locale turque et fuseau UTC+14) : fichier identique octet pour octet (SHA-256 inchangé) ; refus d'écraser vérifié.
- Contre-épreuves : 4 de la fiche rejouées (1, 3, 9, 13), toutes rouges ; 9 de plus ciblées sur 110 à 112 (ordre des erreurs, `POWER_VI` envoyé au ressenti, `noCarbLastMinutes`, `reminderMergeWindowMinutes`, fenêtre de fin et fenêtre de fusion mal appliquées sans changer les paramètres, grille du ressenti modifiée pour la course seule, erreur d'humidité supprimée, tolérance de `SessionTargets`) : toutes rouges, avec l'`id`, le chemin et les deux valeurs.
- Trou trouvé et comblé (test seulement, sans régénération) : aucun cas n'avait de parcours hors du trail, alors que le filtre `supportsCourseEstimate` de `SessionCalculator` part dans le moteur au 110 (mutation « parcours transmis à tous les sports » verte). Test ajouté dans `GoldenCorpusTest` : chaque cas hors trail rejoué avec un parcours garde son résultat figé ; la même mutation le rend rouge. `GoldenDiffTest` : nombres non finis et grands négatifs.
- Hors corpus, couverts par les tests existants : `IntervalSteps.bounds` (`ScheduleIntervalStepsTest` rouge sur mutation), `MethodFacts`, câblage des ViewModels et de `LiveReminders`.
- **À reporter dans la fiche 111** : `GoldenSnapshot` fige `schedule` et l'échéancier avec `parameters.schedule` ; les contre-épreuves 111 n° 2 et 112 n° 2 (« corpus rouge sur `schedule` ») resteront vertes tant que l'adaptateur du test n'appelle pas `parameters.scheduleFor(case.request.sport)`. Le 111 doit faire ce changement dans `GoldenSnapshot` (pas dans le dossier figé).
- Taille (10,3 Mo, 590 Ko compressé, + ≈ 4 % des paquets Git) : avis **garder tel quel** ; aucune des réductions proposées ne vaut une régénération (raisons au § 117.5).
- Points du développeur : v7 enregistrée ≠ `DEFAULT` (figer les deux est correct et utile pour le 111) ; `SODIUM_CAPPED_AT_MAX` inatteignable (vérifié : 1 200 mL/h × 850 mg/L = 1 020 < 1 500 dans les 7 jeux de paramètres) ; liste des codes impossibles justifiée ; deux cas `invalid` acceptés (distance sans D+, niveau absent) : comportement actuel, bien nommés dans `note`, à garder.
- Suite complète : **verte** (app 2 279 tests dont 166 ignorés — générateur compris —, data 190 (1 ignoré), engine 494, network 143 ; 0 échec).
