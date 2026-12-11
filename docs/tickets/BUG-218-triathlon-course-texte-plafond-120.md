# BUG-218 — Triathlon : la raison « Glucides hors de la cible » cite 120 g/h sur la course

- **Statut** : En revue (corrigé le 11/12/2026 sur la branche `fix/217-220-triathlon-petits-defauts`)
- **Gravité** : mineure (texte inexact)
- **Tickets liés** : 085-c (plafond propre à la course du triathlon), 085-d2

## Constat (essai sur le S25, develop 74d553a)
« Composer le ravito » d'un triathlon, segment Course, « Proposer un plan » : « Glucides hors de la cible à ± 10 % : unités trop grosses, ou plafond atteint (120 g/h, eau, sodium). » Or la course d'un triathlon est plafonnée à 60 g/h (90 g/h avec l'intestin entraîné).

## Cause
`ProposalIssue.formatArgs` citait toujours `CompositionParameters.carbsSoftCapGramsPerHour` (120 g/h), plafond général de la composition, sans tenir compte du plafond du segment porté par ses cibles (`CompositionTargets.sessionCarbsSoftCapGramsPerHour`, étape « Plafond » du segment refait : `min(plafond du sport, plafond de la course)` dans `MultisportEngine`).

## Correction
- `FuelingUiState.issueCarbsCapGramsPerHour` : triathlon, `min(120 g/h, plafond du segment affiché)` (même règle que `PlanEvaluation.carbsSoftCapGramsPerHour`, BUG-172) ; `null` pour une séance simple.
- `ProposalIssue.formatArgs` / `text` : paramètre facultatif `carbsCapGramsPerHour`, utilisé par `CARB_TARGET_NOT_REACHED` seulement ; `null` ⇒ 120 g/h comme avant (séance simple inchangée). `CARB_TARGET_ABOVE_SOFT_CAP` cite toujours 120 g/h : c'est la valeur que le moteur compare.
- `FuelingScreens` : le bloc des raisons passe ce plafond. Aucun texte ni moteur modifié (`ENGINE_VERSION` inchangée).

## Tests
- `TriathlonFuelingDefectsTest` « BUG-218 - run of a triathlon… » : course d'un M, une barre de 100 g en seul favori ⇒ `CARB_TARGET_NOT_REACHED`, plafond cité = `multisport.runCarbCapGramsPerHour` (60), texte « … (60 g/h, eau, sodium). » ; vélo : son propre plafond, ≤ 120.
- `TriathlonFuelingDefectsTest` « BUG-218 - single session unchanged… » : séance simple ⇒ `null`, texte à 120 g/h ; `CARB_TARGET_ABOVE_SOFT_CAP` reste à 120.
- Non-régression : `ProposalIssueTextsTest`, `FuelingViewModelTest`, `NumberUnitSpaceGuardTest`.

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests '*TriathlonFuelingDefectsTest' --tests '*ProposalIssueTexts*'`
- Sur le S25 : triathlon M, segment Course, « Proposer un plan » avec des unités trop grosses ⇒ « … plafond atteint (60 g/h, eau, sodium). » (90 g/h si le profil indique l'intestin entraîné). Séance simple : toujours 120 g/h.

## Fichiers modifiés
- `app/src/main/kotlin/app/fuel/feature/fueling/ProposalIssueTexts.kt`, `FuelingViewModel.kt`, `FuelingScreens.kt`
- Tests : `app/src/test/kotlin/app/fuel/feature/fueling/TriathlonFuelingDefectsTest.kt`

## Revue + QA (11/12/2026)
**Verdict : vert.**
- Revue : un seul appelant de `ProposalIssue.text` dans l'appli (`PlanSection`), qui passe `issueCarbsCapGramsPerHour`. Les cibles lues sont celles du segment affiché (`FuelingUiState.targets`, recopiées par `showing`). Règle identique à `PlanComposer` (`min(120, sessionCarbsSoftCapGramsPerHour)`). `CARB_TARGET_ABOVE_SOFT_CAP` cite toujours 120 g/h. Séance simple : `null` ⇒ 120 g/h, inchangé (même si une séance simple porte un plafond de séance, BUG-172 : hors du périmètre, texte inchangé comme demandé).
- Remarque (sans bug) : la proposition borne les glucides à `min(cible + 10 %, 120 g/h × durée)`. Pour la course, la cible est déjà ramenée à 60 g/h (ou 90 g/h) par le moteur : le plafond cité est donc bien celui qui a réduit la cible.
- Test ajouté : `TriathlonFuelingDefectsTest` « QA BUG-218 - trained gut - the run reason quotes 90 g per h » (intestin entraîné ⇒ « … (90 g/h, eau, sodium). », vélo ≤ 120) : OK. Sans intestin entraîné (60 g/h) et séance simple (120 g/h) : tests du développeur, OK.
