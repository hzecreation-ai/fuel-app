# Ticket 094 — Rassembler les services d'application dans un package « domaine »

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — issu de la revue de conception (02/12/2026)
- **Taille** : M
- **Priorité** : 4
- **Dépendances** : après 087, 091 et 092 (pour éviter les conflits)

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §2 point 6 et recommandation 11.
`SessionCalculator`, `SessionReplanner`, `SessionPrecalculator`, `SessionEditing` et `FuelingPlanOps` sont des services purs rangés dans des packages d'écran (`feature/session`, `feature/fueling`) ; les autres fonctionnalités vont les y chercher.

## Critères d'acceptation
- [x] CA1 : ces services sont dans `app.fuel.domain` (ou `usecase`) ; aucun package `feature/*` n'importe un autre package `feature/*` pour de la logique métier.
- [x] CA2 : un test d'architecture vérifie cette règle.
- [x] CA3 : déplacement seul, aucun changement de comportement ; `docs/architecture.md` mis à jour.
- [x] CA4 (ajout QA 093, 03/12/2026) : `PlannedWorkoutSource` sort de `feature/session/IntervalsPick.kt` ; le package `app.fuel.repository` (ticket 093) n'importe plus aucun package `feature/*`, et le test du CA2 le vérifie aussi.
- [x] CA5 (ajout QA 083, 03/12/2026) : `HeadlineVerb` sort de `feature/home` (aujourd'hui `ui/SportUi.kt` en dépend) ; `ui/` n'importe aucun package `feature/*`.

## Réalisation (développeur, 03/12/2026)
Branche `feature/094-package-domaine`, partie de `integration/vague3` (develop + 091 + 092).

**Fait** (déplacements seuls : `git mv` + ligne `package` + imports ; quelques déclarations sorties d'un fichier mixte vers un nouveau fichier, texte inchangé)
- CA1 : nouveau package `app.fuel.domain` (`app/src/main/kotlin/app/fuel/domain/`) :
  - fichiers entiers venus de `feature/session` : `SessionCalculator.kt`, `SessionForm.kt` (dépendance de `SessionPrecalculator` et `SessionEditing`), `StoredCalculation.kt`, `SessionSnapshot.kt`, `SessionReplanner.kt`, `SessionPrecalculator.kt`, `SessionEditing.kt`, `SaveSessionCalculation.kt` (cas d'usage d'enregistrement du 091 : sans état d'écran, il relève du domaine) ;
  - `FuelingPlan.kt` (`FuelingPlanOps`, `PlanItem`, venu de `feature/fueling`) + `hasSavedSchedule` (sorti de `ScheduleViewModel.kt`, lu par l'accueil) ;
  - `ProductFuelMapping.kt` (`toFuelItem`, venu de `feature/products`, utilisé par `FuelingPlan`) ;
  - `ProfileForm.kt` (formulaire et validation du profil, venu de `feature/profile`, partagé par l'onboarding et les Réglages) ;
  - nouveaux fichiers : `SavedSessionRecord.kt` (`SavedSessionRecord`, `EditUnavailable`, sortis de `NewSessionUiState.kt` : utilisés par `SessionEditing`, `SessionReplanner`, `SaveSessionCalculation`), `PlannedWorkoutRules.kt` (`needsInput`, `ftpNeeded`, `blocksAveragePowerWatts`, `toPrefill`, sortis de `IntervalsPick.kt`, lus par l'accueil et `SessionPrecalculator`), `SavedIntervalsSessions.kt` (`SavedIntervalsSession`, `savedIntervalsSessions`, sortis de `feature/home/UpcomingWorkouts.kt`, lus par Nouvelle séance).
  - Restent dans `feature/session` : les contrôleurs du 091 (`SessionWeatherController`, `IntervalsListController` : état d'écran de Nouvelle séance), `WeatherFetch.kt` (seulement Nouvelle séance) et le résumé affiché de la fenêtre météo (`ForecastWindowSummary`, `ForecastWindow.summary`, sortis de `SessionForm.kt` vers `feature/session/ForecastWindowSummary.kt` car ils formatent avec `SessionFormat`). La navigation du 092 (`ui/navigation/`) ne contient aucune logique métier : rien n'en sort.
- CA2 : `app/src/test/kotlin/app/fuel/PackageDependencyGuardTest.kt` parcourt le code livré de `:app` (commentaires et chaînes ignorés) : `domain/` n'importe ni `feature/`, ni `ui/`, ni Compose ; `repository/` et `ui/` n'importent aucun `feature/` ; un `feature/x` n'importe d'un autre `feature/y` que des éléments d'affichage listés un par un (`SHARED_DISPLAY` : `SessionFormat`, textes des codes du moteur, champs du profil, composables et modèle d'affichage des séances à venir…). Un test vérifie que chaque entrée de la liste sert encore ; deux autres, que des exemples fautifs sont pris et que les cas permis passent.
- CA3 : aucun changement de comportement (corps des déclarations identiques). Les classes `@Serializable` déplacées (`SessionRequest`, `SessionForm`, `PlanItem`, instantanés, `SavedSessionRecord`) sont des classes simples, sans polymorphisme : le JSON stocké (calculs enregistrés, état sauvegardé) ne contient pas le nom du package, il est inchangé. `docs/architecture.md` §4 (v0.11).
- CA4 : `PlannedWorkoutSource` dans `app/src/main/kotlin/app/fuel/repository/PlannedWorkoutSource.kt` ; `repository/` n'importe plus aucun `feature/` (vérifié par le garde-fou).
- CA5 : `HeadlineVerb` dans `app/src/main/kotlin/app/fuel/ui/HeadlineVerb.kt` ; `ui/` n'importe plus aucun `feature/`, hors coque (voir hypothèses).

**Comment tester**
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.PackageDependencyGuardTest"`, puis la suite complète (`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug`).
- Sur téléphone, aucun changement attendu : calcul d'une séance (manuel et Intervals.icu), modification, replanification, accueil (pré-calcul, titre), composition, profil.

**Hypothèses**
- `ui/FuelApp.kt` et `ui/navigation/` (coque, déplacée là par le 092) assemblent les écrans : ils restent autorisés à importer `feature/`, comme `AppContainer` et `MainActivity` (racine de composition). Sinon il faudrait sortir la coque de `ui/` (`app.fuel.navigation`), ce qui touche les fichiers modifiés par le 100 : à trancher par l'architecte si la règle doit être stricte.
- « Logique métier » = ce qui n'est pas de l'affichage : les imports entre `feature/` restants sont des composables, formats et textes, plus le modèle d'affichage des séances à venir (`UpcomingUi`, `UpcomingItem`, `ui()`, `UpcomingTarget`, `target()`) commun à l'accueil et à « Choisir une séance Intervals.icu ». Le sortir dans un package d'affichage partagé est possible plus tard, mais `UpcomingUi` et `UpcomingItem` sont dans `HomeScreen.kt` (modifié par le 100).
- `IntervalsPlannedWorkoutSource` (implémentation) reste dans `feature/session/IntervalsPick.kt`, que le 100 modifie (horloge) : à rapprocher de `repository/` après la fusion du 100.
- `domain/` lit `R` (messages `@StringRes` de `ReplanIssue`) : laissé tel quel (déplacement seul).
- Les tests unitaires des classes déplacées restent dans leurs packages (`feature/session`…), avec les imports mis à jour : pas de déplacement de tests pour garder la fusion avec le 100 simple.

**Tests modifiés** : imports seulement (aucune assertion changée, aucun test retiré). Ajout : `PackageDependencyGuardTest` (4 tests).

**Résultat de la vérification (03/12/2026, vers 13 h 30)** : `spotlessCheck`, `:app:lintDebug`, `:data`, `:engine`, `:network`, `:app:assembleDebug` verts ; `:app:testDebugUnitTest` : 2 029 tests, 1 échec, `OfflineJourneyTest` (attente du message « météo indisponible », ligne 210), qui échoue **aussi sur `integration/vague3` sans ce ticket** (rejoué dans un worktree séparé) : antérieur au 094, probablement lié à l'heure réelle (champ du 100 / BUG-126-175).

## Revue + QA (03/12/2026)
**Verdict : validé**, avec un petit correctif QA (imports inutilisés) et des suites à décider (non bloquantes). Détail : `docs/tests.md` §94.

| CA | Vérification | Résultat |
|---|---|---|
| CA1 | Services dans `app.fuel.domain` ; imports entre `feature/*` restants relus un par un (27 entrées de `SHARED_DISPLAY`) : affichage seulement | OK |
| CA2 | `PackageDependencyGuardTest` : mutation (4 imports interdits ajoutés dans le code livré, tous signalés), 7 cas limites ajoutés (`PackageDependencyGuardQaTest` : étoile, alias, nom proche, package voisin, CRLF, référence qualifiée) | OK |
| CA3 | Diff filtré (sans `package` / `import`) : corps identiques, déclarations sorties à l'identique ; tests : imports seulement. JSON stocké inchangé : aucune classe polymorphe, JSON d'avant relu et réécrit au caractère près (`domain/DomainStorageQaTest`) ; export 017 sans classe de `:app`. `architecture.md` v0.11 cohérent avec le code | OK |
| CA4 | `PlannedWorkoutSource` dans `repository/` ; `repository/` sans import `feature/` (garde-fou) | OK |
| CA5 | `HeadlineVerb` dans `ui/` ; `ui/` sans import `feature/` hors coque (`ui/FuelApp.kt`, `ui/navigation/`, exemption nommée) | OK, écart documenté |

**Correctif QA** : 17 imports laissés inutilisés par le déplacement retirés (`UpcomingWorkouts.kt`, `IntervalsPick.kt`, `HomeHeadlineModel.kt`, `ScheduleViewModel.kt`, `NewSessionUiState.kt`) ; ktlint ne les signale pas dans notre configuration.

**Avis sur les hypothèses** (toutes acceptables pour ce ticket ; suites à décider après la fusion du 100, qui modifie les mêmes fichiers) :
- coque dans `ui/` : racine de composition, exemption étroite ; à terme `app.fuel.navigation` pour que `ui/` reste le kit graphique (architecte) ;
- `UpcomingUi` / `ui()` / `target()` partagés : présentation commune à deux écrans, règles déjà dans `domain/` ; à terme un package d'affichage commun ;
- `IntervalsPlannedWorkoutSource` : implémentation de dépôt, à déplacer dans `repository/` (seul `AppContainer` l'utilise) ;
- `R` dans `domain/` (`ReplanIssue`) : tolérable ; mieux, traduire dans `ReplanPanel` comme `ReplanFailure.messageRes()` déjà.

**Intégration** : `git merge-tree` avec le 100 (4c27d03) suit les renommages (`SessionPrecalculator`, `SessionReplanner`) ; un conflit d'imports dans `app/src/test/kotlin/app/fuel/testing/TestClocks.kt`.

**Build** : `spotlessCheck`, `:app:lintDebug`, `:data`, `:engine`, `:network`, `:app:assembleDebug` verts ; `:app:testDebugUnitTest` 2 039 tests, 4 échecs (`OfflineJourneyTest`, `AccessibilityAuditTest` ×2, `CloseFlowNavTest`) identiques sur 930c4b0 sans le 094 : BUG-183 / BUG-186 (heure réelle), hors ticket. Aucun bug ouvert.

**Reste sur téléphone** : contrôle rapide sans changement attendu (calcul manuel et Intervals.icu, modification, replanification, accueil, composition, profil, séance enregistrée avant la mise à jour).
