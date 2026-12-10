# Ticket 085-c — Triathlon : moteur `MultisportEngine`, moteur v10

- **Statut** : Revue + QA **vert** (09/12/2026, BUG-211 corrigé et vérifié), branche `feature/085-c-triathlon-moteur`, prêt pour PR
- **Taille** : L (moteur, nouveau corpus figé, gel des paramètres v9)
- **Dépendances** : 085-a (ADR acceptée ; valeurs du PO du 09/12/2026)
- **Parent** : 085 (ADR 014 § 2 et § 3)

## Objectif
Calculer un triathlon dans `:engine` : `MultisportEngine` appelle `SessionEngine` une fois par segment sportif, puis agrège. L'appli n'a qu'un adaptateur sans règle (`MultisportRequest` → `MultisportInput`).

## Critères d'acceptation
- [x] `MultisportEngine(parameters).calculate(MultisportInput): EngineResult<MultisportResult>`, package `multisport`, fonction pure ; aucun appel direct aux calculateurs (garde-fou `EngineEntryGuardTest` vert).
- [x] `MultisportRequest` (`:app/domain`) versionnée : une `SessionRequest` par segment sportif, durées de T1 / T2, format prérempli choisi, conditions communes ; `SessionRequest` inchangée ; décodeur unique d'`inputsJson` selon `session.format`, testé sur les deux formats (raccordé à `SessionFormat` après la fusion du 085-b, `7f1fac8`).
- [x] Natation : l'adaptateur impose `WaterConditions(OPEN_WATER)` (température par défaut, sans combinaison) et `feedSupport = false` ; aucune prise ; conseils, avertissement accompagnateur, hypothèse de température de l'eau et détail de la sueur de la nage non repris.
- [x] `SessionEngine` expose le besoin théorique de glucides avant mise à zéro (« prises pendant » refusées) ; aucune sortie des séances simples ne change (corpus v9 vert).
- [x] Rattrapage : déficit de la natation réparti uniformément sur tout le vélo, glucides seulement, cible du vélo ≤ son plafond ; surplus abandonné, nouvel avertissement au-delà de 10 g ; eau et sodium jamais reportés.
- [x] Course : pas de rattrapage du vélo, ses propres plafonds, **et au plus 60 g/h (90 g/h si l'intestin est entraîné)** hors format court (décision du porteur du 09/12/2026 ; séances de course seule inchangées). T1 et T2 : aucune prise.
- [x] Plafond total : glucides totaux ≤ plafond (table selon la durée lue sur la durée totale, intestin entraîné compris ; 60 g/h en format court) × durée totale, transitions comprises ; eau plafonnée par segment (tests aux bornes).
- [x] Format court (durée totale ≤ 150 min, inclus, natation et transitions comprises) : 30–60 g/h sur vélo et course, 30 imposé au-delà de 75 min ; ≤ 75 min : aucun glucide pendant ; segment vélo ou course ≤ 30 min : aucun glucide sur ce segment (tests à 75, 76, 150, 151 min et 30, 31 min).
- [x] Fenêtres : réglages d'échéancier rendus par segment = `scheduleFor(sport)` avec, au vélo, 15 min au début et 0 à la fin, et à la course 10 / 15 ; `scheduleFor` inchangé.
- [x] Avant / après une seule fois pour la séance, sur la durée totale (conseils de la natation, collation au plus tard 15 min avant) ; récupération CAL-3 sur la durée totale.
- [x] Tables dépendant de la durée lues sur la durée du segment (sauf seuil du format court et plafond total).
- [x] Résultat : `SessionResult` et réglages d'échéancier par segment, totaux, rattrapage, avertissements, conseils ; `compositionTargets()` par segment (`StopLimits` nul).
- [x] `EngineParameters.multisport` (valeurs du 085-a, sources dans `engine/SOURCES.md`), valeur par défaut au constructeur.
- [x] `ENGINE_VERSION` 9 → 10 ; `parameters-v9.json` figé ; corpus v7, v8, v9 verts (v9 rejoué avec ses paramètres, seule exception `engineVersion`) ; nouveau corpus `golden/engine-v10` (cas v9 identiques + familles multisport : quatre formats préremplis, saisie libre, rattrapage borné, surplus, format court aux bornes, segments courts), généré une fois, commit noté.
- [x] Couverture de `:engine` ≥ 90 % ; règles multisport à 100 % des branches.

## Réalisation (développeur, 09/12/2026)
Commits (branche `feature/085-c-triathlon-moteur`, base `develop` `21db251`) :
1. `ce4f1d1` : `golden/engine-v9/parameters-v9.json` produit sur la base, **avant** toute modification du moteur (8 182 octets, SHA-256 `7f382c7e…fc5`) ; `GoldenCorpusV9Test` le rejoue (seule exception `engineVersion`).
2. `08335e7` : moteur v10 et adaptateur.
3. `59ea3e2` : fabrique du corpus du triathlon complétée (avant la génération).
4. `0e03fb2` : corpus v10 généré **une fois** sur `59ea3e2`.
5. `ca735d0`, `b8f515b` : documentation.
6. `73e0afa` : fusion de `develop` (085-b), décodeur raccordé à `session.format`.
7. `4e6bce1` : plafond de la course du triathlon (décision du porteur du 09/12/2026).
8. `b78e686` : `multisport.jsonl` régénéré une fois sur `4e6bce1`.
9. `48873ca` : documentation de la décision.
10. `ba09c2c`, `930fb03` : BUG-211 (glucides du segment cohérents avec sa cible, erreurs propres) ; `544eb4e` : `multisport.jsonl` régénéré une fois ; documentation (ce commit).

### Ce qui a été fait
- **`:engine`** (package `multisport`) : `MultisportEngine(parameters).calculate(MultisportInput): EngineResult<MultisportResult>` ; `MultisportInput` vérifie le sport de chaque segment et la natation en eau libre sans ravitaillement. Par segment : `SessionEngine` avec `rulesFor(sport)` et la durée du segment, puis format court (total ≤ 75 ⇒ 0 ; segment ≤ 30 ⇒ 0 ; sinon 30–60 g/h), rattrapage sur le vélo (borné par le plafond du vélo, ou 60 g/h en format court), plafond total. `adjustments` (`CarbAdjustment`) dit quelles règles ont joué ; étapes `SOFT_CAP`, `TARGET_PER_HOUR`, `TOTAL` réécrites.
- **Résultat** : par segment `SessionResult`, `ScheduleParameters` (vélo `scheduleFor(CYCLING)` avec 15 / 0, course `scheduleFor(RUNNING)` 10 / 15), `compositionTargets()` (`StopLimits` nul) ; `CatchUp` (déficit, ajouté, abandonné), `TotalCarbsCap`, `MultisportTotals`, `MultisportWarning.CATCH_UP_SURPLUS_DROPPED` (surplus > 10 g), conseils de la natation sur la durée totale avec `CarbSnackAdvice.latestMinutesBefore = 15`, récupération CAL-3 sur la durée totale. Natation : glucides et eau à 0, conseils, avertissements, hypothèses et étapes d'hydratation retirés.
- **`SessionResult.theoreticalCarbs`** : besoin de glucides avant mise à zéro, rempli seulement quand les prises pendant sont refusées ; aucune autre sortie des séances simples ne change (corpus v9 vert, v10 = v9).
- **`EngineParameters.multisport`** (`MultisportParameters`, valeurs du PO du 09/12, contrôles dans `init`), dernier champ, valeur par défaut ; `ENGINE_VERSION = 10` ; `engine/SOURCES.md` section « Triathlon ».
- **`:app`** : `domain/MultisportRequest.kt` (`MultisportRequest` versionnée `formatVersion = 1`, `TriathlonPreset`, `MultisportConditions`, adaptateur `toInput()` sans règle : conditions communes recopiées, natation forcée en eau libre, température par défaut, sans combinaison, sans ravitaillement) ; `StoredCalculation.decodeStoredInputs(inputsJson, format: SessionFormat)` décodeur unique (`StoredInputs.Single` / `Multisport`, `when` exhaustif) et `SessionEntity.storedInputsOrNull()` qui lit `session.format` ; `storedRequestOrNull()` passe par lui (`null` pour un triathlon).
- **Corpus v10** (`app/src/test/resources/golden/engine-v10/`, README) : `cases.jsonl` 3 224 cas, SHA-256 `ef0fceb9419b9c521c63721a7bd93dd1d4e2da4b3f00b9608c369d407584a63a` (= v9 octet pour octet avec `engineVersion` 9 → 10) ; `multisport.jsonl` **régénéré une fois** sur `4e6bce1` (décision du porteur, ci-dessous) : 250 cas (tri-presets 64, tri-free 60, tri-catch-up 30, tri-surplus 10, tri-short 27, tri-short-segments 8, tri-run-cap 40, tri-invalid 11 ; 120 avec composition et échéancier par segment), SHA-256 `65aed977dc479f893625b58274c3d15c8405d1909fabdcbb0311c4a78838165c` après BUG-211 (`544eb4e` ; avant : `8ce164c9…73a5dc` sur `4e6bce1`) (première génération `59ea3e2` : 210 cas, `df596a77…1eb`, remplacée avant tout push). Corpus v7, v8, v9 (`cases.jsonl`) inchangés.

### Exemples chiffrés (FTP 230 W, natation et course « Course », 70 kg, air par défaut, intestin non entraîné)
| Format | Total | Vélo (g/h, segment seul → triathlon) | Course | Rattrapage | Glucides totaux |
|---|---|---|---|---|---|
| Sprint (18 / 3 / 40 / 2 / 27, IF 0,90) | 90 min, format court | 29,2 → 30 (plancher) | 27 min ≤ 30 ⇒ 0 | déficit 0 | 20 g |
| M (32 / 4 / 75 / 2 / 52, IF 0,85) | 165 min, non court | 50,8 → 51,9 | 24,7 g/h | + 1,4 g | 86,3 g |
| 70.3 (40 / 5 / 175 / 3 / 125, IF 0,78) | 348 min | 81,0 → 84,0 | 61,7 → **60 g/h** (`RUN_CAP`) | + 8,9 g | **370,1 g** (plafond total 90 g/h) |
| Ironman (80 / 8 / 375 / 5 / 285, IF 0,70) | 753 min | 82,6 → 90 (plafond) | 88,8 → **60 g/h** (`RUN_CAP`) | 46,3 g ajoutés, 7,0 g abandonnés (≤ 10 g : pas d'avertissement) | **847,5 g** (≈ 67,5 g/h sur l'épreuve ; 984,1 g avant la décision) |

Avec intestin entraîné (plafond de la course 90 g/h, ne lie pas) : 70.3 course 61,7 g/h, total 373,5 g ; Ironman vélo 91,1 g/h, déficit de 53,3 g entièrement rattrapé, course 88,8 g/h, total 991,1 g. Conseils (tous formats ≥ 75 min) : repas, verre d'eau, collation 30–60 g dans l'heure avant, au plus tard 15 min avant ; après : boire selon sa soif, repas habituel.

### Comment tester
```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :engine:test --tests 'app.fuel.engine.multisport.*' --tests '*SessionEngineTheoreticalCarbsTest'
./gradlew :app:testDebugUnitTest --tests 'app.fuel.domain.golden.*' --tests '*MultisportRequestTest'
./gradlew :engine:check   # JaCoCo ≥ 90 %
```
- Tests du moteur : `MultisportEngineTest` (rattrapage, surplus, course, transitions, erreurs, fenêtres, conseils), `MultisportShortFormatTest` (75 / 76, 150 / 151, 30 / 31 min), `MultisportTotalCapTest` (plafond total aux bornes, ordre de réduction, eau par segment), `MultisportParametersTest`, `SessionEngineTheoreticalCarbsTest`.
- Corpus : `GoldenCorpusV10Test`, `GoldenMultisportCorpusV10Test` (empreinte, comparaison stricte, couverture des règles, règles revérifiées sur chaque cas).

### Contre-épreuves (cassé, vu rouge, annulé ; `git diff` vide ensuite)
| N° | Mutation | Rouge |
|---|---|---|
| 1 | rattrapage sans borne (`offered = deficit`) | 5 tests `:engine` ; corpus triathlon 1 372 écarts |
| 2 | plafond total neutralisé (`excess = 0`) | 2 tests `MultisportTotalCapTest` (corpus vert : plafond inatteignable avec les paramètres livrés, attendu) |
| 2 bis | rattrapage non retiré en premier | `MultisportTotalCapTest` (ordre de réduction) |
| 3 | format court au seuil strict (`< 150`) | 3 tests `MultisportShortFormatTest` ; corpus 195 écarts (`tri-short-0017` …) |
| 3 bis | règle des segments ≤ 30 min retirée | 3 tests ; corpus 427 écarts |
| 4 | plafond de la course retiré (`legCap` infini) | 2 tests `MultisportRunCapTest` ; corpus triathlon 2 524 écarts |

### Points d'attention pour la revue et le PO
- **Plafond total** : ordre de réduction (rattrapage d'abord, puis vélo et course dans la même proportion) = choix du développeur [P], à valider par le PO ; inatteignable avec les paramètres livrés (testé avec un plafond abaissé). Aucun avertissement n'est émis quand il s'applique.
- **Segment ≤ 30 min sans glucide** : appliqué **seulement en format court** (lecture de la valeur 3b) ; hors format court, un vélo ou une course de 30 min garde sa cible (cas `tri-short-segments` 7 et 8).
- **Course d'un Ironman** : 88,8 g/h → **60 g/h** sans intestin entraîné (décision du porteur, ci-dessous) ; 88,8 g/h avec intestin entraîné (plafond 90). L'étape `SOFT_CAP` de la course affiche toujours le plafond effectif (60 ou 90 g/h si plus bas que celui du sport), même quand il ne lie pas, comme le plafond du vélo en format court.
- **Décodeur** : raccordé à `session.format` après la fusion de `origin/develop` (085-b, `7f1fac8`) : `decodeStoredInputs(inputsJson, SessionFormat)` et `SessionEntity.storedInputsOrNull()` ; `storedRequestOrNull()` rend `null` pour un triathlon (`SavedSessionIntakes` et `SessionTargets` retombent alors sur `storedRequest()`, comme avant : à traiter au 085-d / 085-e).
- **Erreurs** : agrégées sans indiquer le segment ; transitions invalides en `DURATION_NOT_POSITIVE` (085-d).
- **Natation** : hydratation entièrement retirée (eau, sodium, étapes, avertissements, hypothèses), y compris les avertissements de chaleur de l'eau, conformément au CA3.
- **Garde-fou `SportCatalogGuardTest`** : les sports des segments sont comparés à `MultisportLeg.X.sport` (pas de `== Sport.X`) ; aucune exception ajoutée au garde-fou.
- Corpus du triathlon dans un **fichier séparé** `multisport.jsonl` (les outils et tests des séances simples restent inchangés).
- Hors périmètre touché : `GoldenSnapshot.kt` (fonctions rendues `internal`, `plan` paramétré par sport ; sorties v7 à v9 inchangées), épingles de version 9 → 10 dans `CyclingWithoutFtpLevelTest` et `MethodFactsTest`.

### Résultats Gradle (JDK 21, 09/12/2026)
`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` : vert — app 2 562 tests (201 ignorés), data 204 (1 ignoré), engine 699, network 153, 0 échec. `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` : vert. Détail : `docs/tests.md` § 136.

### Après la fusion du 085-b (09/12/2026)
`origin/develop` (`7f1fac8`) fusionné ; décodeur raccordé à `session.format` (`SessionFormat.SINGLE` / `MULTISPORT`), testé sur les deux formats (`MultisportRequestTest`). Corpus v10 inchangé (`cases.jsonl` `ef0fceb9…584a63a`, `multisport.jsonl` `df596a77…1eb`) ; v7, v8, v9 inchangés. Suite complète verte (JDK 21) : app 2 563 (201 ignorés), data 218 (1 ignoré), engine 699, network 153, 0 échec ; release + `checkReleaseApiKeyEntryAbsent` verts.

## Décision du porteur (09/12/2026) : plafond de la course du triathlon
Sur proposition du PO (recette `docs/revues/2026-12-09-085c-po.md`, point 3) : **course du triathlon plafonnée à 60 g/h si l'intestin n'est pas entraîné, 90 g/h s'il l'est** ([F] ordre de grandeur, Jeukendrup 2014 ; [P] application ; valeur 11 de la fiche 085-a, `engine/SOURCES.md`).
- Réalisation (`4e6bce1`) : `MultisportParameters.runCarbCapGramsPerHour = 60`, `trainedGutRunCarbCapGramsPerHour = 90` (contrôles : > 0, ≥ plafond du format court, non entraîné ≤ entraîné) ; hors format court, cible de la course ramenée au plafond avec l'ajustement `CarbAdjustment.RUN_CAP` ; l'étape `SOFT_CAP` de la course = plafond effectif. Le plafond total se calcule ensuite sur la course plafonnée. Séances de course seule inchangées (corpus v9 vert, `cases.jsonl` v10 identique).
- Condition du PO (point 1) : la réduction pour plafond total est **déjà tracée** (`TOTAL_CAP` dans `adjustments` du vélo et de la course, vérifiée par `MultisportTotalCapTest`) ; rien à ajouter.
- Tests : `MultisportRunCapTest` (70.3 et Ironman, entraîné / non entraîné, bornes « cible = plafond » / « plafond juste en dessous », vélo et format court non concernés, paramètres) ; famille `tri-run-cap` (40 cas) et règle « course ≤ 60 / 90 g/h » revérifiée sur chaque cas du corpus. Package `multisport` : 0 branche manquée sur 98.
- Corpus : `multisport.jsonl` régénéré une fois (`b78e686`, voir le README) ; 83 cas de la première génération changés, tous hors format court.
- Résultats Gradle après la décision (JDK 21) : app 2 563 (201 ignorés), data 218 (1 ignoré), engine 704, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug`, release + `checkReleaseApiKeyEntryAbsent` verts.

## Revue + QA (09/12/2026)
**Verdict : vert avec réserve** — aucun défaut bloquant ; une réserve mineure, [BUG-211](BUG-211-triathlon-segment-capped-et-avertissements-perimes.md) (`values.capped` et avertissements de glucides d'un segment gardés du segment seul), **à trancher avant la fusion** si la correction va dans le moteur (elle changerait `multisport.jsonl`) ; sinon contrat à écrire et à reprendre au 085-d. Passe unique sur `git diff origin/develop..HEAD` ; détail : `docs/tests.md` § 136.3.

### Critères d'acceptation
| CA | Verdict | Preuve |
|---|---|---|
| CA1 porte d'entrée | OK | `MultisportEngine` n'appelle que `SessionEngine` (et `session.advice`, rendue `internal`) ; `EngineEntryGuardTest` vert, inchangé. |
| CA2 `MultisportRequest`, décodeur | OK | `MultisportRequestTest`, `StoredCalculationTest` ; `SessionRequest` non modifiée ; `decodeStoredInputs` selon `SessionFormat`, `when` exhaustif. |
| CA3 natation | OK | Adaptateur : `OPEN_WATER`, température nulle, sans combinaison, `feedSupport = false` ; `MultisportInput` le vérifie ; conseils, avertissements, hypothèses et étapes d'hydratation retirés (vu dans le résultat du M et de l'Ironman). |
| CA4 `theoreticalCarbs` | OK | Rempli seulement si prises refusées ; `cases.jsonl` v10 = v9 à `engineVersion` près (script Node indépendant, 0 écart) ; `GoldenCorpusV9Test` vert avec `parameters-v9.json`. |
| CA5 rattrapage | OK | `offered = min(déficit, (plafond − cible) × heures du vélo)`, ajout uniforme sur tout le vélo ; eau du vélo inchangée ; avertissement strictement > 10 g ; contre-épreuve « sans borne » rouge. |
| CA6 course, T1 / T2 | OK | Pas de rattrapage, `RUN_CAP` 60 / 90 g/h selon l'intestin, hors format court ; transitions sans prise ; contre-épreuves « plafond retiré » et « fenêtres du vélo sur la course » rouges. |
| CA7 plafond total | OK | Table du vélo lue sur la durée totale (90 g/h ; 120 g/h intestin entraîné sur 12 h 33), 60 g/h en format court ; `TOTAL_CAP` tracé ; inatteignable avec les paramètres livrés (testé avec un plafond abaissé). |
| CA8 format court | OK | ≤ 150 inclus, ≤ 75 ⇒ rien, segment ≤ 30 ⇒ rien, plancher 30 / plafond 60 ; contre-épreuves `< 150`, `< 75`, `< 30` toutes rouges. |
| CA9 fenêtres | OK | Vélo 15 / 0, course `scheduleFor(RUNNING)` (10 / 15) ; `scheduleFor` inchangé ; contre-épreuve « fenêtre du vélo 15 → 10 » rouge. |
| CA10, CA11 avant / après, durées | OK | Conseils de la natation sur la durée totale, collation au plus tard 15 min ; récupération CAL-3 = conseil fixe (indépendant de la durée), rendu une fois. |
| CA12 résultat | OK (réserve) | Résultat par segment, totaux, rattrapage, `compositionTargets()` ; réserve BUG-211. |
| CA13 paramètres | OK | `MultisportParameters` = valeurs 1 à 11 du PO, contrôles `init`, défaut au constructeur, `SOURCES.md`. |
| CA14 version et corpus | OK | v7, v8, v9 identiques (SHA-256) ; `parameters-v9.json` = paramètres actuels sans le bloc `multisport`, octet pour octet, et produit par `ce4f1d1` qui ne touche pas `engine/` ; générateur relancé en dossier temporaire : `cases.jsonl` `ef0fceb9…` et `multisport.jsonl` `8ce164c9…` identiques. |
| CA15 couverture | OK | `multisport` : 0 branche manquée sur 98 ; `:engine` 98,6 % des instructions. |

### Calcul à la main (FTP 230 W, 70 kg, intestin non entraîné)
- **M** (32 / 4 / 75 / 2 / 52 = 165 min, non court) : natation 2,667 g/h × 32/60 = 1,422 g de déficit ; place sous le plafond du vélo (60 g/h sur 1 h 15) = (60 − 50,806) × 1,25 = 11,5 g ⇒ tout rattrapé : 50,806 + 1,422 / 1,25 = **51,943 g/h** ; course 24,667 g/h < 60 ⇒ inchangée ; total = 51,943 × 1,25 + 24,667 × 52/60 = 64,93 + 21,38 = **86,31 g** ; plafond total 90 × 2,75 = 247,5 g, ne lie pas. Moteur : 51,943 / 24,667 / 86,307 g. Identique.
- **Ironman** (80 / 8 / 375 / 5 / 285 = 753 min) : déficit 40 × 80/60 = 53,33 g ; place (90 − 82,593) × 6,25 = 46,29 g ⇒ ajouté 46,29, abandonné 7,04 (≤ 10 : pas d'avertissement) ; vélo **90 g/h** ; course 88,75 → **60 g/h** (`RUN_CAP`) ; total 90 × 6,25 + 60 × 4,75 = **847,5 g** ; plafond 90 × 12,55 = 1 129,5 g. Moteur : identique. Intestin entraîné : déficit entier (plafond du vélo 120), vélo 82,593 + 8,533 = 91,126 g/h, course 88,75 (< 90), total 569,54 + 421,56 = 991,10 g = moteur.

### Réponses aux points d'attention
- **Étape `SOFT_CAP` de la course = plafond effectif même quand il ne lie pas** : **acceptable**. C'est la convention existante de l'étape (« plafond retenu », ticket 111 : min du plafond de la méthode et de celui du sport, affiché même quand la cible est en dessous), et la même que le vélo en format court. Conséquence à reprendre au 085-d (BUG-211) : `carbCapOrigin` compare cette étape au plafond du sport (60 ≠ 90).
- **Tests existants modifiés** : légitimes, rien d'affaibli — épingles de version 9 → 10 (`EngineVersionTest`, `MethodFactsTest`, `CyclingWithoutFtpLevelTest` : cible vélo 15 g/h inchangée) ; `EngineParametersSerializationTest` (clé `multisport` ajoutée à la liste exigée ; « se termine par le bloc `sportRules` » devenu « suivi du bloc `multisport` », même force) ; `GoldenSnapshot` (fonctions `internal`, `plan` paramétré par sport et intervalle : sorties v7 à v9 identiques, prouvé par les corpus verts) ; `GoldenCorpusV9Test` (rejeu avec `parameters-v9.json`, seule exception `engineVersion`, empreinte du fichier épinglée) ; tests isolés du plafond de la course ajoutés (`MultisportRunCapTest`).
- **Robustesse (remarque, non bloquant)** : `plan()` suppose une étape `SOFT_CAP` (vélo et course avec prises permises) et `aggregate()` un `theoreticalCarbs` non nul (natation sans ravitaillement) : vrai avec les `SportRules` livrées, mais des règles personnalisées (course `NEVER`, natation `ALWAYS`) lèveraient `NoSuchElementException` / `NullPointerException` au lieu d'une erreur propre. Les règles ne sont pas modifiables par l'utilisateur : à noter seulement.
- Correction de doc faite par la QA : commentaire de `MultisportRunCapTest` (« format court » attribué au M, qui ne l'est pas) ; `tests.md` § 136.2 (points PO tranchés) et § 136.3.

### Gradle (JDK 21, `--rerun-tasks`)
spotless, `:app:lintDebug`, `:engine:check` (JaCoCo), `:app:assembleDebug` verts ; app 2 563 tests (201 ignorés), data 218 (1 ignoré), engine 704, network 153 : 0 échec. `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` vert. CI non lancée (rien poussé).

## BUG-211 corrigé dans le moteur (09/12/2026, développeur)
Décision du chef de projet : corriger avant la fusion (corpus v10 non publié). Détail : [BUG-211](BUG-211-triathlon-segment-capped-et-avertissements-perimes.md).
- CA12 (résultat) : la réserve est levée. `rawTargetGramsPerHour` = besoin avant tout plafond (vélo : plus tout le déficit de la natation), `capped` = 0 < cible < besoin, `CAPPED_AT_SOFT_CAP` si et seulement si `capped`, `SHORT_SESSION_NO_INTAKE` retiré si la cible est positive (contrat en KDoc de `MultisportSegmentResult.result`).
- CA1 (fonction pure) complété : saisie ou règles incohérentes ⇒ `EngineResult.Invalid([MULTISPORT_INCONSISTENT])`, jamais d'exception (remarque 8 de la QA).
- Corpus : `multisport.jsonl` régénéré une fois sur `930fb03` (`544eb4e`), SHA-256 `65aed977dc479f893625b58274c3d15c8405d1909fabdcbb0311c4a78838165c`, 178 cas changés (brut, `capped`, avertissement ; aucune cible) ; `cases.jsonl` v10, v7, v8, v9 inchangés.
- Contre-épreuve : `capped` du segment seul remis ⇒ 5 tests et le corpus triathlon (186 écarts) rouges ; annulée.
- Gradle (JDK 21) après BUG-211 : app 2 563 (201 ignorés), data 218 (1 ignoré), engine 711, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug`, release + `checkReleaseApiKeyEntryAbsent` verts.

## Revue + QA : contre-vérification de BUG-211 (09/12/2026)
**Verdict final : vert.** La réserve de la première passe est levée : [BUG-211](BUG-211-triathlon-segment-capped-et-avertissements-perimes.md) est corrigé dans le moteur (`ba09c2c`, `930fb03`), `multisport.jsonl` régénéré une fois (`544eb4e`, `65aed977…165c`, reproduit à l'identique en dossier temporaire), documentation `707f265`. Aucune cible ni aucun total ne change par rapport à `b78e686` (écart ≤ 2,8e-14 g ; seuls brut, `capped` et `CAPPED_AT_SOFT_CAP` changent) ; `cases.jsonl` v10, v7, v8, v9 inchangés. Nouveau code `MULTISPORT_INCONSISTENT` : erreur propre, testée, texte présent, inatteignable dans les corpus simples sans test affaibli. Contre-épreuve (`CAPPED_AT_SOFT_CAP` jamais ajouté) rouge puis annulée. Suite complète `--rerun-tasks` (JDK 21) verte : app 2 563 (201 ignorés), data 218 (1 ignoré), engine 711, network 153, 0 échec ; release + `checkReleaseApiKeyEntryAbsent` verts. Détail : fiche BUG-211, « Contre-vérification QA ».
