# Ticket 090 — Tests : attente commune et horloge fixe

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : revue + QA favorables — issu de la revue de conception (02/12/2026)
- **Taille** : S à M
- **Priorité** : 2

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §3 « Tests » et recommandation 7.
32 fichiers de test ont leur propre `waitFor` / `awaitUntil`, dont au moins 10 en boucle avec `Thread.sleep(10)` (délai max ~5 s) : lenteur et instabilité en CI. 14 fichiers lisent l'horloge réelle (`System.currentTimeMillis`, `LocalDate.now()`, `Instant.now()`) alors que l'appli injecte une `Clock` : risque d'échec vers minuit ou au changement d'heure (cf. BUG-079).

## Critères d'acceptation
- [x] CA1 : une aide de test commune (ou des exécuteurs Room synchrones avec le dispatcher de test) ; plus aucune copie locale de `waitFor`.
- [x] CA2 : plus de `Thread.sleep` pour attendre un état dans les tests unitaires.
- [x] CA3 : les 14 tests utilisent une horloge fixe ; un garde-fou signale `now()` sans horloge dans les tests (liste d'exceptions justifiée).
- [x] CA4 : durée de la suite complète mesurée avant / après dans la fiche ; aucun test retiré.

## Réalisation (03/12/2026, branche `feature/090-tests-stables`)

### Chiffres revérifiés (develop au 03/12, après la vague 1)
La revue comptait 32 fichiers à attente locale (≥ 10 avec `Thread.sleep`) et 14 lisant l'heure réelle. Sur `origin/develop` (`c529a97`) :
- **50 fichiers** de test définissaient leur propre attente (`waitFor`, `await`, `waitUntil`, `waitForText`, `waitForNoText`, `awaitOnMainLooper`), avec des délais de 5 ou 10 s ; **24 fichiers** contenaient un `Thread.sleep` (boucles de 2 à 20 ms, et quatre `Thread.sleep(100)` « pour voir si rien ne se passe ») ;
- **112 appels** `composeRule.waitUntil(5_000 | 10_000)` avec un délai écrit à la main ;
- **16 fichiers** lisaient l'heure réelle : 12 pour des dates (`System.currentTimeMillis()`, `LocalDate.now()`, `LocalDateTime.now()`, `Clock.systemDefaultZone()`), 4 seulement pour des délais d'attente (`DataSettingsQaTest`, `DataSettingsViewModelTest`, `ProductDuplicateNavigationTest`, `StartSessionFailureTest`).

### Fait
- **Aide d'attente commune** `app/src/test/kotlin/app/fuel/testing/Waits.kt` (choix : aide commune plutôt qu'exécuteurs Room synchrones, qui changeraient le fil de toutes les requêtes de ~1 900 tests et ne couvrent pas `Dispatchers.Default` ni le fil principal) :
  - `awaitValue { … }` / `awaitCondition("quoi") { … }` : bloc `suspend` (lecture d'un dépôt possible), délai commun `WAIT_TIMEOUT_MS` = 10 s, message d'échec nommé ; fait tourner le fil principal de Robolectric entre deux essais (`between`, remplaçable : par ex. une image de Compose) ;
  - `assertHoldsFor("quoi", ms) { … }` : remplace les `Thread.sleep(100)` suivis d'une assertion ; la condition est vérifiée pendant toute la fenêtre ;
  - `ComposeTestRule.waitFor`, `waitForText(value, substring)`, `waitForNoText`, `awaitOnMainLooper` ;
  - la scrutation reste nécessaire (l'état vient d'autres fils sans point d'accroche commun) mais elle est **en un seul endroit**, au pas de 1 ms (au lieu de 10 à 20 ms) ;
  - `ViewModelTracker` passe par la même aide ; `waitForHome` et `openIntervalsList` prennent le délai commun.
- **Plus aucune copie locale** : 50 fichiers convertis ; les 112 `waitUntil(5_000 | 10_000)` deviennent `composeRule.waitFor { … }`. `UpcomingQaTest.refreshInBackground` attend la fin du travail par `job.join()` (plus de scrutation).
- **Horloges fixes** : `app/src/test/kotlin/app/fuel/testing/TestClocks.kt`
  - `TestClocks.fixed()` (25/11/2026 midi, Paris) pour les tests de ViewModel (`FuelingScreenTest`, `SessionEditScreenTest`) ;
  - `TestClocks.noonToday()` (midi du jour réel) + `AppContainer.useClock()` (horloge de l'accueil et du pré-calcul) pour les parcours de l'appli complète (`MainScaffold`) : `AccessibilityAuditTest`, `CloseFlowNavTest`, `HomeRecordNavQaTest`, `HomeStartFlowQaTest`, `LiveReadyQaTest`, `NavigationShellTest`, `NavigationShellCaptureTest`, `ThemeColorsCaptureTest`, `TabStackQaTest`, `OfflineJourneyTest`. Les 4 fichiers à délai d'attente passent par l'aide commune.
  - `AppContainer.replaceLazy` (réflexion, auparavant recopiée dans deux fichiers) est commun.
- **Garde-fou** `app/src/test/kotlin/app/fuel/testing/TestClockGuardTest.kt` (sources de test des 4 modules + `androidTest`, commentaires et chaînes ignorés) : refuse `System.currentTimeMillis()`, `Clock.systemDefaultZone()/systemUTC()`, `X.now()` / `X.now(zone)` (seul `X.now(horloge)` passe), `Thread.sleep`, et toute aide d'attente locale (`fun waitFor(` / `await(` / `awaitUntil(` / `waitUntil(`). **Exception justifiée unique** : `TestClocks.noonToday()` lit la date du jour, parce que plusieurs écrans de l'appli lisent encore l'horloge système (voir hypothèses) et doivent voir le même jour. `System.nanoTime()` reste permis (mesure de durée).
- **BUG-176** (fiche créée) : `Q-055-14` comparé au moteur d'avant le 055 en mesures alternées (partout), seuil absolu de 100 ms vérifié hors CI (`CI` ≠ `true`).
- **BUG-175** : voir la fiche (délais de 5 s remplacés par le délai commun ; cause non prouvée).

### Durée de la suite (CA4)
`--rerun` de `:app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest`, compilation faite avant ; même poste, autres worktrees actifs (bruit). « Somme » = somme des temps des classes de `:app` (rapports JUnit).

| Mesure | Mur (4 modules) | Somme `:app` | dont les 77 classes modifiées |
|---|---|---|---|
| Avant 1 (`develop`) | 70 s / 80 s | 179,7 s / 203,5 s | — / 93,0 s |
| Avant 2 (`develop`, poste chargé : moteur 96 s au lieu de 65) | 107 s | 308,9 s | 137,8 s |
| Après (3 passages) | 82 s / 79 s / 74 s | 208,9 s / 194,7 s / 190,2 s | — / 86,8 s / 84,8 s |

Lecture : gain faible mais réel sur les classes modifiées (≈ 93 s → ≈ 86 s, −7 %, pas de 1 ms au lieu de 10 à 20 ms) ; à l'échelle de la suite, il est dans le bruit du poste. L'intérêt principal est la stabilité (délai commun de 10 s, plus de dépendance à l'heure). **Aucun test retiré** : 1 961 → 1 964 (+3 du garde-fou).

### Hypothèses / limites
- Pas de code de production modifié. Des composants de l'appli lisent encore l'horloge système par défaut (`HistoryViewModel`, `NewSessionViewModel` construit dans `FuelApp`, `IntervalsPick`, `IntervalsSettings`, `ReminderScheduler`) : les parcours `MainScaffold` restent donc ancrés au jour réel (midi). Les rendre injectables depuis `AppContainer.clock` permettrait une date entièrement fixe : à proposer en ticket séparé.
- Deux attentes changent légèrement de forme : `ProductDuplicateNavigationTest` (les 10 images + 50 ms deviennent « 50 ms image par image, une seule copie » vérifiées en continu) ; `HomePlanViewModelQaTest` (« laisse le flux s'établir » 200 ms devient « la liste reste vide pendant 200 ms »). Les boucles `repeat(200)` qui continuaient en silence (`IntervalsPick*`, `NewSessionViewModelTest`) échouent maintenant avec un message si l'état n'arrive pas.
- Fichiers de test communs avec 083 / 093 (`UpcomingQaTest`, `UpcomingWorkoutsTest`, `HomeAgendaQaTest`, `HomeMonthLoadingTest`, `HomePlanViewModelQaTest`, tests de formulaire de séance) : seules l'attente et l'horloge y changent ; conflits de fusion possibles mais mécaniques.

### Comment tester
- `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` (vert le 03/12).
- Garde-fou : `./gradlew :app:testDebugUnitTest --tests '*TestClockGuardTest*'` ; ajouter un `Thread.sleep(1)` ou `LocalDate.now()` dans un test le fait échouer avec le fichier et la ligne.
- BUG-176 : voir sa fiche (`CI=true` pour simuler la CI).

## Revue + QA (03/12/2026)

Tête relue : `4c01541`. Détail : `docs/tests.md` §88.

- **CA1** : OK. Une seule aide (`testing/Waits.kt`), plus aucune copie locale ; `ViewModelTracker`, `waitForHome`, `openIntervalsList` au délai commun.
- **CA2** : OK **après correction en QA**. Trois attentes en temps réel restaient sous la forme `runBlocking { delay(100 | 200) }` puis assertion (`ScheduleQaTest`, `LiveSessionViewModelTest`, `ProductStockReminderQaTest`), invisibles pour le garde-fou ; passées à `assertHoldsFor`.
- **CA3** : OK. Horloges fixes en place ; garde-fou vérifié par mutation (sleep, `currentTimeMillis`, `now()` détectés avec fichier et ligne). Complété en QA : `runBlocking { delay(`, `TimeUnit.X.sleep(` et copies d'attente en fonction d'extension (`fun ComposeTestRule.waitForText(`) sont refusés hors de `Waits.kt`. Exception `noonToday()` justifiée et limitée à `TestClocks.kt`.
- **CA4** : OK. Aucun test retiré (`@Test` 2 705 → 2 708, assertions 10 902 → 10 914) ; les remplacements de `Thread.sleep(100)` par `assertHoldsFor` sont plus stricts (condition vérifiée sur toute la fenêtre, fil principal avancé). Durées : suite `:app` en 58 s de mur ici.
- **BUG-176** : OK. Rapport au moteur d'avant le 055 stable (0,44 à 0,47, y compris sous charge CPU, `CI=true`) ; seuil de 100 ms bien vérifié en local et sauté avec `CI=true` (vérifié par mutation des deux seuils). Marge ≈ 2,2 : détecte une régression d'algorithme, pas un ralentissement de 30 %.
- Ménage QA : imports devenus inutiles retirés (fichiers non partagés avec 083 / 093).
- Stabilité : suite `:app` 4 fois verte (`--rerun`, dont une après midi), `FeedbackJScreenTest` 10 fois vert, parcours `MainScaffold` 19 fois verts entre 11 h 55 et 12 h 02. Non essayé après 13 h ni vers minuit (voir l'avis ci-dessous).

**Avis sur le ticket séparé proposé** (horloge d'`AppContainer` pour `HistoryViewModel`, `NewSessionViewModel`, `IntervalsPick`, `IntervalsSettings`, `ReminderScheduler`) : **favorable**, priorité basse à moyenne. Il touche du code de production (paramètre `clock` par défaut déjà présent dans la plupart des constructeurs : câblage depuis `AppContainer`/`FuelApp`, faible risque), et ferait disparaître l'exception `noonToday()` : les parcours `MainScaffold` passeraient à `TestClocks.fixed()` sans dépendre de l'heure réelle (aujourd'hui une séance « à midi » est passée ou future pour ces écrans selon l'heure du passage). Y ajouter `ReplanViewModel`, `SessionReplanner`, le `today = LocalDate.now()` par défaut de `HomeScreen` et `LiveSessionService` (`System.currentTimeMillis()`), qui lisent aussi l'heure système ; et prévoir la même chose pour les autres tests de durée à seuil absolu (BUG-176) si l'un échoue en CI.

**Verdict : favorable à la fusion** (avec les corrections de QA). Aucun bug ouvert.
