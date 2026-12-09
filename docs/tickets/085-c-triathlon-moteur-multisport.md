# Ticket 085-c — Triathlon : moteur `MultisportEngine`, moteur v10

- **Statut** : En revue (développeur, 09/12/2026, branche `feature/085-c-triathlon-moteur`)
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
- [x] Course : pas de rattrapage du vélo, ses propres plafonds. T1 et T2 : aucune prise.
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
5. Documentation (ce commit).

### Ce qui a été fait
- **`:engine`** (package `multisport`) : `MultisportEngine(parameters).calculate(MultisportInput): EngineResult<MultisportResult>` ; `MultisportInput` vérifie le sport de chaque segment et la natation en eau libre sans ravitaillement. Par segment : `SessionEngine` avec `rulesFor(sport)` et la durée du segment, puis format court (total ≤ 75 ⇒ 0 ; segment ≤ 30 ⇒ 0 ; sinon 30–60 g/h), rattrapage sur le vélo (borné par le plafond du vélo, ou 60 g/h en format court), plafond total. `adjustments` (`CarbAdjustment`) dit quelles règles ont joué ; étapes `SOFT_CAP`, `TARGET_PER_HOUR`, `TOTAL` réécrites.
- **Résultat** : par segment `SessionResult`, `ScheduleParameters` (vélo `scheduleFor(CYCLING)` avec 15 / 0, course `scheduleFor(RUNNING)` 10 / 15), `compositionTargets()` (`StopLimits` nul) ; `CatchUp` (déficit, ajouté, abandonné), `TotalCarbsCap`, `MultisportTotals`, `MultisportWarning.CATCH_UP_SURPLUS_DROPPED` (surplus > 10 g), conseils de la natation sur la durée totale avec `CarbSnackAdvice.latestMinutesBefore = 15`, récupération CAL-3 sur la durée totale. Natation : glucides et eau à 0, conseils, avertissements, hypothèses et étapes d'hydratation retirés.
- **`SessionResult.theoreticalCarbs`** : besoin de glucides avant mise à zéro, rempli seulement quand les prises pendant sont refusées ; aucune autre sortie des séances simples ne change (corpus v9 vert, v10 = v9).
- **`EngineParameters.multisport`** (`MultisportParameters`, valeurs du PO du 09/12, contrôles dans `init`), dernier champ, valeur par défaut ; `ENGINE_VERSION = 10` ; `engine/SOURCES.md` section « Triathlon ».
- **`:app`** : `domain/MultisportRequest.kt` (`MultisportRequest` versionnée `formatVersion = 1`, `TriathlonPreset`, `MultisportConditions`, adaptateur `toInput()` sans règle : conditions communes recopiées, natation forcée en eau libre, température par défaut, sans combinaison, sans ravitaillement) ; `StoredCalculation.decodeStoredInputs(inputsJson, format: SessionFormat)` décodeur unique (`StoredInputs.Single` / `Multisport`, `when` exhaustif) et `SessionEntity.storedInputsOrNull()` qui lit `session.format` ; `storedRequestOrNull()` passe par lui (`null` pour un triathlon).
- **Corpus v10** (`app/src/test/resources/golden/engine-v10/`, README) : `cases.jsonl` 3 224 cas, SHA-256 `ef0fceb9419b9c521c63721a7bd93dd1d4e2da4b3f00b9608c369d407584a63a` (= v9 octet pour octet avec `engineVersion` 9 → 10) ; `multisport.jsonl` 210 cas (tri-presets 64, tri-free 60, tri-catch-up 30, tri-surplus 10, tri-short 27, tri-short-segments 8, tri-invalid 11 ; 112 avec composition et échéancier par segment), SHA-256 `df596a771c55b21cb8f10b28da6060f00ee7b4943469af1f4146b35af87ab1eb`. Corpus v7, v8, v9 (`cases.jsonl`) inchangés.

### Exemples chiffrés (FTP 230 W, natation et course « Course », 70 kg, air par défaut, intestin non entraîné)
| Format | Total | Vélo (g/h, segment seul → triathlon) | Course | Rattrapage | Glucides totaux |
|---|---|---|---|---|---|
| Sprint (18 / 3 / 40 / 2 / 27, IF 0,90) | 90 min, format court | 29,2 → 30 (plancher) | 27 min ≤ 30 ⇒ 0 | déficit 0 | 20 g |
| M (32 / 4 / 75 / 2 / 52, IF 0,85) | 165 min, non court | 50,8 → 51,9 | 24,7 g/h | + 1,4 g | 86,3 g |
| 70.3 (40 / 5 / 175 / 3 / 125, IF 0,78) | 348 min | 81,0 → 84,0 | 61,7 g/h | + 8,9 g | 373,5 g (plafond 90 g/h) |
| Ironman (80 / 8 / 375 / 5 / 285, IF 0,70) | 753 min | 82,6 → 90 (plafond) | 88,8 g/h | 46,3 g ajoutés, 7,0 g abandonnés (≤ 10 g : pas d'avertissement) | 984,1 g |

Ironman avec intestin entraîné : vélo 91,1 g/h, déficit de 53,3 g entièrement rattrapé. Conseils (tous formats ≥ 75 min) : repas, verre d'eau, collation 30–60 g dans l'heure avant, au plus tard 15 min avant ; après : boire selon sa soif, repas habituel.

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

### Points d'attention pour la revue et le PO
- **Plafond total** : ordre de réduction (rattrapage d'abord, puis vélo et course dans la même proportion) = choix du développeur [P], à valider par le PO ; inatteignable avec les paramètres livrés (testé avec un plafond abaissé). Aucun avertissement n'est émis quand il s'applique.
- **Segment ≤ 30 min sans glucide** : appliqué **seulement en format court** (lecture de la valeur 3b) ; hors format court, un vélo ou une course de 30 min garde sa cible (cas `tri-short-segments` 7 et 8).
- **Course d'un Ironman** à 88,8 g/h (tables lues sur la durée du segment, valeur 10 du PO) : à relire par le diététicien.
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
