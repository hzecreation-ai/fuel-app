# BUG-211 — Triathlon : `values.capped` et avertissements de glucides d'un segment non mis à jour après les règles du triathlon

- **Statut** : **corrigé et vérifié** (09/12/2026 ; correction du développeur dans le moteur avant la fusion du 085-c, décision du chef de projet ; contre-vérification QA verte)
- **Gravité** : mineure — aucun chiffre prescrit faux (cible, total, étapes `SOFT_CAP` / `TARGET_PER_HOUR` / `TOTAL` justes) ; **latente** tant qu'aucun écran n'affiche un triathlon (085-d). À trancher **avant la fusion du 085-c** si la correction va dans le moteur, car elle change `multisport.jsonl` (corpus v10 pas encore poussé).
- **Lié à** : 085-c (`MultisportEngine.withCarbs`), 085-d (résultat du triathlon), BUG-172 (texte de `CAPPED_AT_SOFT_CAP`), `ResultScreenModel.cappedCaption` / `carbCapOrigin`

## Constat
`MultisportEngine.withCarbs` réécrit la cible, le total et les étapes `SOFT_CAP`, `TARGET_PER_HOUR`, `TOTAL` du segment, mais garde tels quels `CarbValues.capped`, `rawTargetGramsPerHour` et `carbs.warnings` calculés pour le segment **seul**. Le `SessionResult` du segment se contredit donc quand une règle du triathlon change la cible :
- `RUN_CAP` (course d'un Ironman, intestin non entraîné) : cible 60 g/h, étape `SOFT_CAP` 60, brut 88,75 g/h, mais `capped = false` et pas de `CAPPED_AT_SOFT_CAP` ;
- `SHORT_FORMAT_CAP` (vélo au-dessus de 60 g/h en format court) : même cas (cible ramenée à 60, `capped = false`) ;
- inverse possible : un segment dont la cible seule était plafonnée (`capped = true`, `CAPPED_AT_SOFT_CAP`) puis mis à 0 par `SHORT_SEGMENT_NO_CARBS` / `SHORT_FORMAT_NO_CARBS` garderait l'avertissement « cible ramenée au plafond » sur une cible nulle.

## Étapes
Test isolé (`MultisportFixtures`, paramètres par défaut) :
```kotlin
val r = MultisportFixtures.success(MultisportFixtures.preset(MultisportFixtures.FULL, Athlete(bodyMassKg = 70.0)))
r.run.result.carbs.values   // targetGramsPerHour = 60.0, rawTargetGramsPerHour = 88.75, capped = false
r.run.result.carbs.warnings // []
r.run.adjustments           // [RUN_CAP]
```

## Attendu
Un `SessionResult` de segment cohérent avec sa cible : soit `capped` (et l'avertissement de plafond) suit la cible retenue par le triathlon, soit le contrat de `MultisportSegmentResult.result` dit explicitement que `capped` / `warnings` des glucides sont ceux du segment seul et que l'écran doit lire `adjustments`.

## Obtenu
`capped = false` et aucun avertissement alors que la cible a été ramenée au plafond de la course (60 g/h) ; aucune documentation de ce choix.

## Impact
Le 085-d réutilisera vraisemblablement les composants du résultat d'une séance simple : `ResultScreenModel.cappedCaption` lit `values.capped` (mention « plafonné à N g/h » absente pour la course d'un Ironman), `carbCapOrigin` compare l'étape `SOFT_CAP` au plafond du sport (60 ≠ 90 : origine inconnue), et le texte de `CAPPED_AT_SOFT_CAP` lit l'étape `SOFT_CAP`.

## Pistes
1. Moteur (avant la fusion, régénération de `multisport.jsonl` à décider et noter) : dans `withCarbs`, `capped = rate < raw && rate == softCap` (ou selon `adjustments`), et retirer `CAPPED_AT_SOFT_CAP` / `SHORT_SESSION_NO_INTAKE` incohérents.
2. Ou contrat écrit (KDoc de `MultisportSegmentResult.result` et fiche 085-d) : `capped` et `warnings` des glucides = segment seul ; le 085-d affiche les règles du triathlon depuis `adjustments`. Aucun changement de corpus.

## Correction (09/12/2026, développeur)
Piste 1 retenue (décision du chef de projet : corriger dans le moteur avant la fusion, comme BUG-209 au 119 ; corpus v10 non publié).
- Commits : `ba09c2c` (correction et robustesse), `930fb03` (total gardé quand la cible ne change pas), `544eb4e` (`multisport.jsonl` régénéré une fois sur `930fb03`).
- **Contrat** (KDoc de `MultisportSegmentResult.result`, appliqué par `MultisportEngine.withCarbs`) :
  - `rawTargetGramsPerHour` = besoin du segment **avant tout plafond** : cible brute du segment seul (méthode du sport, avant le plafond du sport) et, pour le vélo, la part horaire de **tout** le déficit de la natation. Pourquoi : c'est ce que le triathlon demande au segment avant que les plafonds (sport, course du triathlon, format court, total) ne le limitent ; ainsi `capped` garde le sens de la séance simple (cible < brut) et le rattrapage limité par le plafond du vélo se lit « plafonné ». Les étapes de la méthode (`RAW_TARGET_PER_HOUR`, `MATRIX_TARGET_PER_HOUR`) restent celles du segment seul ; le détail du rattrapage est dans `MultisportResult.catchUp`.
  - `capped` = 0 < cible < brut (à 1e-9 près) ; faux pour une cible mise à 0 par `SHORT_FORMAT_NO_CARBS` / `SHORT_SEGMENT_NO_CARBS` (pas un plafond) et quand seul le plancher du format court a joué.
  - `CAPPED_AT_SOFT_CAP` présent si et seulement si `capped` (gardé à sa place, sinon ajouté à la fin) ; `SHORT_SESSION_NO_INTAKE` retiré si la cible finale est positive ; autres avertissements gardés.
  - Cible inchangée : total du segment seul gardé tel quel (segment identique à la séance simple).
- **Robustesse** (remarque 8 de la QA) : plus de `!!` ni d'étape `SOFT_CAP` supposée. Contrat de `MultisportInput` (sports, natation en eau libre sans ravitaillement) vérifié par le moteur au lieu d'un `require` ; règles des sports inadaptées (natation avec prises pendant, vélo ou course sans prises pendant) : `EngineResult.Invalid([InputError.MULTISPORT_INCONSISTENT])`, nouveau code (texte dans `strings_engine.xml` : « Ce triathlon ne peut pas être calculé : vérifie ses segments. » ; inatteignable dans les corpus des séances simples).
- Tests : `MultisportSegmentConsistencyTest` (Ironman course non entraîné : 60 g/h, brut 88,75, `capped`, `CAPPED_AT_SOFT_CAP` ; vélo de l'Ironman non entraîné plafonné ; 70.3 et Ironman entraînés : rien de plafonné ; 70.3 non entraîné : course plafonnée, vélo non ; tous les formats : `capped` ⇔ avertissement ⇔ 0 < cible < brut ; plafond du format court ; règle « 0 » ; plancher ; plafond total ; règles inadaptées) ; contrat d'entrée en erreur propre (`MultisportEngineTest`) ; règle « `capped` cohérent » revérifiée sur chaque cas du corpus triathlon. Package `multisport` : 0 branche manquée sur 111.
- Corpus : `multisport.jsonl` `65aed977…165c` ; 178 cas changés (seulement brut, `capped`, `CAPPED_AT_SOFT_CAP` 41 → 134 segments ; 9 totaux à 1,4e-14 g près) ; `cases.jsonl` v10, v7, v8, v9 inchangés (SHA-256).
- Contre-épreuve : `capped` remis à la valeur du segment seul ⇒ 5 tests de `MultisportSegmentConsistencyTest` et le corpus triathlon (186 écarts) rouges ; annulée.
- Reste pour le 085-d : `carbCapOrigin` compare l'étape `SOFT_CAP` au plafond du sport (course : 60 ≠ 90) ; avec le plafond total (inatteignable avec les paramètres livrés), le texte de `CAPPED_AT_SOFT_CAP` cite l'étape `SOFT_CAP` alors que la cible est plus basse.
- Gradle (JDK 21) après BUG-211 : app 2 563 (201 ignorés), data 218 (1 ignoré), engine 711, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug`, release + `checkReleaseApiKeyEntryAbsent` verts.

## Contre-vérification QA (09/12/2026)
**Verdict : vert, bug clos.** Commits relus : `ba09c2c`, `930fb03`, `544eb4e`, `707f265`.
1. **Contrat** cohérent et documenté (KDoc de `MultisportSegmentResult.result` et de `withCarbs`) : `capped` ⇔ 0 < cible < brut ⇔ `CAPPED_AT_SOFT_CAP` ; `SHORT_SESSION_NO_INTAKE` retiré si la cible est positive ; segment non changé identique à la séance simple. Le corpus revérifie la règle « `capped` cohérent » sur chaque succès.
2. **Corpus** : script Node indépendant, `multisport.jsonl` de `b78e686` comparé à celui de `544eb4e`, champ par champ. Seuls changent `carbs.rawTargetGramsPerHour` (167 segments), `carbs.capped` (93) et `carbs.warnings` (93 segments, uniquement `+CAPPED_AT_SOFT_CAP` : 60 courses, 33 vélos). Cibles, totaux, étapes, `catchUp`, plafond total, composition et plan : écart maximal 2,8e-14 g (≤ 1e-12). `cases.jsonl` v10 et corpus v7, v8, v9 inchangés. Générateur relancé vers un dossier temporaire : `multisport.jsonl` `65aed977…165c` et `cases.jsonl` `ef0fceb9…` identiques.
3. **`MULTISPORT_INCONSISTENT`** : erreur propre (`EngineResult.Invalid`, plus de `require`, `!!` ni `first`), testée (`MultisportEngineTest` pour le contrat d'entrée, `MultisportSegmentConsistencyTest` pour les règles inadaptées) ; texte présent (`EngineStringsTest` parcourt toutes les `InputError`) ; déclarée inatteignable dans `UNREACHABLE_ERRORS`, et `uncovered` exige toujours son **absence** des corpus des séances simples : rien d'affaibli. `MultisportRequest` garde son `require` côté appli (désérialisation, `runCatching`).
4. **Contre-épreuve** : `CAPPED_AT_SOFT_CAP` jamais ajouté ⇒ 3 tests de `MultisportSegmentConsistencyTest` et `GoldenMultisportCorpusV10Test` rouges ; annulée, `git diff` vide.
5. **Gradle** (JDK 21, `--rerun-tasks`) : spotless, lint, `engine:check`, `assembleDebug` verts ; app 2 563 (201 ignorés), data 218 (1 ignoré), engine 711, network 153, 0 échec ; `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts.
6. Reste pour le 085-d, connu et noté : `carbCapOrigin` (étape `SOFT_CAP` de la course 60 ≠ plafond du sport 90) ; texte de `CAPPED_AT_SOFT_CAP` sous le plafond total (inatteignable avec les paramètres livrés).
