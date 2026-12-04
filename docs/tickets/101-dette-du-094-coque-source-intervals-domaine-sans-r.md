# Ticket 101 — Dette du 094 : coque de navigation hors de `ui/`, source Intervals.icu dans `repository/`, `domain/` sans `R`

- **Statut** : terminé (04/12/2026, PR #135, essais du porteur sur le S25 conformes) — statut précédent : en revue — issu des hypothèses et de la revue + QA du 094 (03/12/2026), décisions de l'architecte le 04/12/2026 (ADR 011)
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

## Réalisation (développeur, 04/12/2026)
Branche `feature/101-dette-du-094`, créée depuis `origin/docs/statuts-vague4` (develop + fiche 101 + ADR 011).

**Fait**
- CA1 : `git mv` de `ui/FuelApp.kt` et des 10 fichiers de `ui/navigation/` vers `app/src/main/kotlin/app/fuel/navigation/` ; ligne `package app.fuel.navigation`, imports `app.fuel.ui.navigation.*` devenus inutiles retirés (même package). Aucun symbole de `app.fuel.ui` n'était lu sans import. Seule KDoc modifiée : `FuelApp.kt` cite `navigation/` au lieu de `ui/navigation`. `MainActivity` importe `app.fuel.navigation.FuelApp` et `appViewModelFactory`. Dossiers `ui/navigation/` supprimés (main et test).
- CA2 : `IntervalsPlannedWorkoutSource` sorti à l'identique (KDoc et corps) vers `repository/IntervalsPlannedWorkoutSource.kt` ; `IntervalsPick.kt` ne garde que `IntervalsError`, `IntervalsUi`, `MissingField.labelRes()` (imports inutiles retirés) ; imports mis à jour dans `AppContainer`, `testing/IntervalsTestDoubles`, `feature/settings/IntervalsSettingsQaTest`.
- CA3 : `ReplanIssue` devient `enum class ReplanIssue { DATE_NEEDED, TIME_INVALID, PAST_START }` (mêmes constantes, même ordre, KDoc gardées) ; imports `R` et `StringRes` retirés de `SessionReplanner.kt`. `ReplanPanel.kt` : `private fun ReplanIssue.messageRes(): Int` en `when` exhaustif sans `else`, appelé à l'affichage de l'erreur. Nouveau test d'affichage `ReplanScreenTest` « each refused start shows its own message… » : pour chacune des trois valeurs, le message attendu (`replan_error_date` / `_time` / `_past`) est affiché et les deux autres absents ; le test vérifie aussi que la table couvre toutes les constantes.
- CA4 : `PackageDependencyRules` réécrit sans `COMPOSITION_ROOT` : packages contrôlés `feature/x`, `domain`, `repository`, `ui`, `reminders`, `location` ; références détectées : `app.fuel.feature`, `app.fuel.ui`, `app.fuel.navigation`, `app.fuel.R` (avec `\b` : `app.fuel.uikit` n'est pas visé ; import étoile `app.fuel.navigation.*` l'est) et Compose. `navigation/` et la racine `app.fuel` ne sont pas contrôlés.
- CA5 : nouveau test « composition root faults are caught without any path exemption » (`ui/FuelApp.kt` qui importe `feature/`, kit qui importe `navigation`, `feature/` qui importe `app.fuel.navigation.Routes` ou une référence qualifiée, `domain/` et `repository/` qui lisent `app.fuel.R` ou `ui/` ou Compose, `reminders/` et `location/` qui importent la coque). Test « … composition root and comments are accepted » : chemins `navigation/FuelApp.kt` et `navigation/HomeGraph.kt` (au lieu de `ui/…`), plus `domain/` qui importe `:engine`, `:data`, `repository/` et `ui/` qui lit `R`. QA : « domain may read engine, data and R… » devient « domain may read engine, data and repository but neither R nor anything from screens » (R refusé) ; l'exemple fautif qualifié cite `IntervalsListController`. Mutations vérifiées : `import app.fuel.R` remis dans `SessionReplanner.kt` → « domain/SessionReplanner.kt:3 : domain dépend de app.fuel.R » ; `import app.fuel.feature.home.HomeScreen` dans `ui/HeadlineVerb.kt` → « ui/HeadlineVerb.kt:3 : ui dépend de … » (modifications retirées ensuite).
- CA6 : diff filtré (sans lignes `package`/`import`) : `IntervalsPlannedWorkoutSource` identique (retiré/ajouté à l'identique), une ligne de KDoc dans `FuelApp.kt`, `ReplanIssue`, `ReplanPanel`, garde-fou et le test ajouté de `ReplanScreenTest`. Aucune chaîne, route, `@SerialName` ni clé de `SavedStateHandle` modifiée. Tests déplacés : `package` et imports seulement (`AccessibilityAuditTest` reçoit les imports `FuelApp` et `MainScaffold`, lus jusqu'ici sans import). Nombre d'annotations `@Test` dans `app/src/test` : 2096 avant, 2098 après (+1 CA3, +1 CA5).
- CA7 : `docs/architecture.md` v0.12 (arborescence §4, paragraphe « Dépôts de `:app` », règles de dépendance réécrites avec la racine de composition, lien vers l'ADR 011, en-tête « ADR 001 à 007, 009 à 011 », historique). L'ADR 011 reste « proposé » : elle passe à « accepté » à la fusion (revue + QA favorables), comme elle l'indique.

- CA8 : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : BUILD SUCCESSFUL ; `:app` 2098 tests, 0 échec (153 ignorés : les tests de capture d'écran `*CaptureTest`, sautés hors génération des captures, comme sur develop), aucun échec connu à citer.

**Hypothèses**
- Test CA3 : les textes attendus sont lus par leur identifiant (`R.string.replan_error_*`, donc le texte de `strings_replan.xml`), comme les autres tests de `ReplanScreenTest`, plutôt que recopiés en dur.
- `ui/` peut lire `app.fuel.R` (kit, `SportUi`) et `feature/` aussi : seuls `domain/` et `repository/` le refusent (CA4).
- `repository/` refuse désormais aussi Compose et `ui/` (CA4) ; aucun fichier actuel n'en importe.

**Comment tester**
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.PackageDependencyGuard*"`, puis `--tests "app.fuel.navigation.*"` et `--tests "app.fuel.feature.history.Replan*"`, puis la suite complète.
- Sur téléphone (aucun changement attendu) : démarrage et onglets, « + » (séance, produit), fermeture des parcours, démarrage d'une séance puis rotation, replanification avec les trois erreurs (sans date, heure illisible, heure passée), choix d'une séance Intervals.icu.

## Revue + QA (04/12/2026)
**Verdict : favorable.** Détail dans `docs/tests.md` §99.

- CA1 : OK. Coque dans `navigation/`, 11 fichiers identiques hors `package`/`import` (une ligne de KDoc) ; `ui/navigation/` absent (main et test) ; aucun fichier de `ui/` n'importe `feature/`.
- CA2 : OK. `IntervalsPlannedWorkoutSource` identique dans `repository/` ; `IntervalsPick.kt` réduit à `IntervalsError`, `IntervalsUi`, `labelRes`.
- CA3 : OK. `domain/` sans `R` ni `StringRes` ; `when` exhaustif, même table qu'avant. Test QA ajouté avec les textes français recopiés ; mutation (deux messages inversés) détectée.
- CA4 / CA5 : OK. `COMPOSITION_ROOT` supprimé ; 8 mutations refaites dans le code livré (ui ← feature, ui ← navigation, feature ← navigation, domain ← R, repository ← R / ui / Compose, reminders ← navigation) : toutes signalées. **Trou corrigé par la QA** (code de test seulement) : `import app.fuel.*` dans `domain/` donnait accès à `R` sans être signalé ; `REFERENCE` reconnaît maintenant `app.fuel.*` (refusé dans `domain/` et `repository/`, sans effet ailleurs) ; 2 tests QA ajoutés.
- CA6 : OK. 18 tests déplacés identiques et tous exécutés (82 tests) ; 7 tests restés : imports seulement ; `@Test` 2 096 → 2 098 (dev) → 2 101 (QA) ; aucune route, `@SerialName`, chaîne ni clé `SavedStateHandle` modifiée. Clé du `StartSessionViewModel` : sans effet (pas de `SavedStateHandle`, `ViewModelStore` en mémoire seulement, une mise à jour redémarre le processus).
- CA7 : OK. `architecture.md` v0.12 cohérent avec le code et l'ADR 011 ; ADR 011 passée à « accepté » (décision du chef de projet).
- CA8 : OK. Suite complète verte : `:app` 2 101 tests (153 ignorés : captures), `:data` 174, `:engine` 494, `:network` 109, 0 échec ; lint et `assembleDebug` OK.
- Hypothèses du développeur : acceptées (textes lus par identifiant complétés par le test QA en clair ; `ui/` et `feature/` peuvent lire `R` ; `repository/` sans Compose ni `ui/`).
- Bugs : aucun.
- Reste au téléphone (aucun changement attendu) : démarrage et onglets, « + », fermeture des parcours, démarrage puis rotation, replanification avec les trois erreurs, choix d'une séance Intervals.icu.
