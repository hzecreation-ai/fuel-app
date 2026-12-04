# Ticket 101 — Dette du 094 : coque de navigation hors de `ui/`, source Intervals.icu dans `repository/`, `domain/` sans `R`

- **Statut** : à faire — issu des hypothèses et de la revue + QA du 094 (03/12/2026), décisions de l'architecte le 04/12/2026 (ADR 011)
- **Taille** : S (déplacements mécaniques, environ 45 fichiers touchés dont une vingtaine de tests déplacés ; une seule vraie modification : la traduction de `ReplanIssue`)
- **Priorité** : 4 (dette sans effet visible ; à faire quand aucune branche ouverte ne touche la navigation)
- **Dépendances** : après 094 et 100 (fusionnés, develop @ dc3e857). Conflits probables avec toute branche qui modifie `ui/FuelApp.kt`, `ui/navigation/` ou leurs tests : la lancer seule sur ces fichiers.

## Contexte
Le 094 a laissé trois écarts, acceptés pour ne pas gêner la fusion du 100 (voir `docs/tickets/094-package-domaine-de-l-appli.md`, « Hypothèses » et « Avis sur les hypothèses ») :
1. La **coque de navigation** (`ui/FuelApp.kt`, `ui/navigation/`) assemble tous les écrans mais vit dans `ui/`, le kit graphique : le garde-fou `PackageDependencyGuardTest` l'exempte par chemin (`COMPOSITION_ROOT`).
2. **`IntervalsPlannedWorkoutSource`**, implémentation de dépôt (coffre + réseau), est encore dans `feature/session/IntervalsPick.kt` alors que son interface `PlannedWorkoutSource` est dans `repository/`.
3. **`domain/` lit `R`** : `ReplanIssue` (`domain/SessionReplanner.kt`) porte des `@StringRes`.

Décisions (ADR 011, `docs/decisions/011-coque-de-navigation-et-racine-de-composition.md`) :
- la coque va dans un **package unique `app.fuel.navigation`** (`app/src/main/kotlin/app/fuel/navigation/`) ;
- la **racine de composition** = fichiers de la racine `app.fuel` (`AppContainer`, `FuelApplication`, `MainActivity`) + `navigation/` : seuls endroits qui importent `feature/*` ;
- `domain/` et `repository/` renvoient des codes, jamais des ressources ; la traduction se fait à l'écran.

### État vérifié dans le code (develop @ dc3e857)
- Coque : `ui/FuelApp.kt` (`FuelApp`, `FuelRoot`, `MainScaffold`, `appViewModelFactory`) et 10 fichiers dans `ui/navigation/` (`Routes.kt`, `NavigationActions.kt`, `StartSession.kt`, `HomeGraph.kt`, `HistoryGraph.kt`, `ProductsGraph.kt`, `SettingsGraph.kt`, `SessionGraph.kt`, `FuelingGraph.kt`, `LiveGraph.kt`). Seul utilisateur en production : `MainActivity` (`FuelApp`, `appViewModelFactory`). Aucun `feature/`, `domain/`, `repository/`, `reminders/` ni `location/` n'importe la coque : pas de cycle après déplacement. Routes toutes en `@SerialName` (chemins indépendants du package) ; aucun lien profond, règle R8 ni filtre de CI ne cite le package.
- `IntervalsPlannedWorkoutSource` : utilisé en production par `AppContainer` seulement ; dans les tests par `testing/IntervalsTestDoubles.kt` et `feature/settings/IntervalsSettingsQaTest.kt` (imports). Pas de test dédié à déplacer. `IntervalsError`, `IntervalsUi` et `MissingField.labelRes()` (textes, état d'écran) restent dans `IntervalsPick.kt`.
- `ReplanIssue` : seule lecture de `R` dans `domain/` (`SessionReplanner.kt`, imports `app.fuel.R` et `androidx.annotation.StringRes`) ; `messageRes` lu en un seul endroit, `feature/history/ReplanPanel.kt:111`. Seul `PAST_START` a un test d'affichage (`ReplanScreenTest`).

### Étendue prévue
**Production**
- `git mv` de `ui/FuelApp.kt` et des 10 fichiers de `ui/navigation/` vers `navigation/` ; ligne `package app.fuel.navigation` ; imports (un symbole du package `app.fuel.ui` lu sans import depuis `FuelApp.kt`, s'il y en a, en reçoit un) ; KDoc qui cite `ui/navigation` mise à jour. Le dossier `ui/navigation/` disparaît.
- `MainActivity.kt` : imports `app.fuel.navigation.FuelApp` et `appViewModelFactory`.
- `IntervalsPlannedWorkoutSource` sorti à l'identique de `IntervalsPick.kt` vers `repository/IntervalsPlannedWorkoutSource.kt` ; `AppContainer.kt` : import ; imports devenus inutiles retirés de `IntervalsPick.kt`.
- `domain/SessionReplanner.kt` : `ReplanIssue` devient une énumération simple (mêmes constantes, même ordre, KDoc gardées) ; imports `R` et `StringRes` retirés.
- `feature/history/ReplanPanel.kt` : `private fun ReplanIssue.messageRes(): Int` en `when` exhaustif sans `else` (`DATE_NEEDED → replan_error_date`, `TIME_INVALID → replan_error_time`, `PAST_START → replan_error_past`), sur le modèle de `ReplanFailure.messageRes()` ; ligne 111 : `it.messageRes()`.

**Tests**
- Déplacés vers `app/src/test/kotlin/app/fuel/navigation/` (package `app.fuel.navigation`) : les 6 tests de `ui/navigation/` (`Navigation092QaTest`, `RoutesTest`, `StartSessionBug184QaTest`, `StartSessionRecreationTest`, `StartSessionShellBug184QaTest`, `StartSessionViewModelTest`) et les 12 tests de la coque dans `ui/` (`CloseFlowNavTest`, `CloseFlowPathsTest`, `CloseFlowTest`, `FuelAppTest`, `HomeRecordNavQaTest`, `NavigationShellCaptureTest`, `NavigationShellQaTest`, `NavigationShellTest`, `PopIfCurrentTest`, `ProductDuplicateNavigationTest`, `StartSessionFailureTest`, `TabStackQaTest`).
- Restent en place, imports seulement : `ui/AccessibilityAuditTest` (audit de toute l'appli), `ui/theme/ThemeColorsCaptureTest`, `feature/home/HomeStartFlowQaTest`, `feature/home/LiveReadyQaTest`, `feature/onboarding/OnboardingFlowTest`, `testing/IntervalsTestDoubles`, `feature/settings/IntervalsSettingsQaTest`. `ui/SportUiTest` et `ui/AccessibilityAuditExtraScreensTest` ne bougent pas.
- Garde-fou : `PackageDependencyGuardTest` et `PackageDependencyGuardQaTest` mis à jour (CA4, CA5). Dans le QA, l'exemple fautif qui cite `app.fuel.feature.session.IntervalsPlannedWorkoutSource` prend un autre symbole de `feature/` (ex. `IntervalsListController`) pour ne pas citer une classe qui n'y est plus.

## Critères d'acceptation
- [ ] CA1 : **coque déplacée** : `FuelApp.kt` et les 10 fichiers de `ui/navigation/` sont dans `app/src/main/kotlin/app/fuel/navigation/`, package `app.fuel.navigation` ; plus aucun fichier de `ui/` n'importe `feature/*` ; le dossier `ui/navigation/` n'existe plus (ni dans `src/main`, ni dans `src/test`).
- [ ] CA2 : **source Intervals.icu dans `repository/`** : `IntervalsPlannedWorkoutSource` est dans `repository/IntervalsPlannedWorkoutSource.kt`, corps identique ; `feature/session/IntervalsPick.kt` ne contient plus que l'état d'écran et les textes (`IntervalsError`, `IntervalsUi`, `labelRes`).
- [ ] CA3 : **`domain/` sans `R`** : aucun fichier de `domain/` n'importe `app.fuel.R` ni `androidx.annotation.StringRes` ; `ReplanIssue` n'a plus de paramètre ; le texte est choisi dans `ReplanPanel` par un `when` exhaustif. Un test d'affichage vérifie le message de **chacune** des trois valeurs (`DATE_NEEDED`, `TIME_INVALID`, `PAST_START`), avec le texte de `strings_replan.xml`.
- [ ] CA4 : **garde-fou renforcé, sans exemption par chemin** : `COMPOSITION_ROOT` disparaît de `PackageDependencyRules` ; règles vérifiées sur le code livré :
  - `ui/` n'importe ni `feature/` ni `navigation/` ;
  - `domain/` et `repository/` n'importent ni `feature/`, ni `navigation/`, ni `ui/`, ni Compose, ni `app.fuel.R` ;
  - `feature/x` n'importe pas `navigation/`, ni un autre `feature/y` hors `SHARED_DISPLAY` (liste inchangée) ;
  - `reminders/` et `location/` n'importent pas `navigation/` ;
  - `navigation/` et la racine `app.fuel` ne sont pas contrôlés (racine de composition).
- [ ] CA5 : **tests du garde-fou** : sont signalés `ui/FuelApp.kt` (ou tout fichier de `ui/`) qui importe un `feature/`, un `feature/` qui importe `app.fuel.navigation.Routes`, `domain/` qui importe `app.fuel.R`, `repository/` qui importe `app.fuel.R` ou `ui/` ; sont acceptés `navigation/HomeGraph.kt` qui importe `feature/home`, `AppContainer.kt` qui importe `feature/settings`, `domain/` qui importe `:engine`, `:data` et `repository/`. Le test QA « `domain may read engine, data and R` » est corrigé en conséquence (R refusé). Mutation : remettre `import app.fuel.R` dans `SessionReplanner.kt`, ou un import `feature/` dans un fichier de `ui/`, fait échouer le garde-fou.
- [ ] CA6 : **déplacement seul, aucun changement visible** : diff filtré (sans lignes `package` / `import`) limité à `ReplanIssue`, `ReplanPanel` et au garde-fou ; corps des déclarations déplacées identiques ; aucune chaîne, route, `@SerialName` ni clé de `SavedStateHandle` modifiée. Tests existants hors garde-fou (CA5) : `package` et imports seulement (aucune assertion changée ni retirée) ; nombre de tests de `:app` égal à celui d'avant + les tests ajoutés (CA3, CA5).
- [ ] CA7 : **`docs/architecture.md` mis à jour** (v0.12) : §4 arborescence (`navigation/` à la place de `ui/FuelApp.kt` et `ui/navigation/`, `IntervalsPlannedWorkoutSource` dans `repository/`), paragraphe « Dépôts de `:app` » (plus de « encore dans `feature/session` »), règles de dépendance réécrites selon CA4 (racine de composition nommée, plus de « il peut lire `R` »), lien vers l'ADR 011 ; historique des versions. L'ADR 011 passe à « accepté » à la clôture.
- [ ] CA8 : suite complète verte (`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug`), hors échecs connus et sans lien déjà constatés sur develop (à citer avec leur bug).

## Hors périmètre
- Modèle d'affichage des séances à venir partagé par l'accueil et « Choisir une séance Intervals.icu » (`UpcomingUi`, `UpcomingItem`, `ui()`, `target()`) : reste dans `SHARED_DISPLAY` (ADR 011, dernière conséquence).
- `IntervalsError` et `WeatherFailure` portent aussi des `@StringRes`, mais dans `feature/session` (écran) : conformes à la règle, inchangés.

## Comment tester (prévu)
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.PackageDependencyGuard*"`, puis `--tests "app.fuel.navigation.*"` et `--tests "app.fuel.feature.history.Replan*"`, puis la suite complète.
- Sur téléphone (contrôle rapide, aucun changement attendu) : démarrage et onglets, « + » (séance, produit), fermeture des parcours, démarrage d'une séance puis rotation, replanification avec les trois erreurs (sans date, heure illisible, heure passée), choix d'une séance Intervals.icu.
