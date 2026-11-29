# BUG-036 — Tests instables : coroutines de ViewModels encore actives après la fermeture de la base

- **Statut** : en revue (développeur, 29/11/2026), branche `fix/BUG-036-tests-instables` (partie de `develop`)
- **Gravité** : majeure pour l'équipe (CI rouge au hasard, relances, défauts réels masqués) ; aucun effet sur l'appli
- **Lié à** : 030 (signalé dans le ticket), 022, 031 ; `docs/tests.md` § 17.2

## Constat
Échecs intermittents de la suite `:app:testDebugUnitTest`, en CI comme en local, sur des tests qui passent seuls :
- `IntervalsDirectResultTest` / `IntervalsPickTest` : `kotlinx.coroutines.test.UncaughtExceptionsBeforeTest` (exception laissée par un test **précédent**) ;
- `UpcomingWorkoutsTest` : `IllegalStateException: Dispatchers.Main is used concurrently with setting it` ;
- `FuelingViewModelTest > a product changed after the plan was saved updates the plan of a planned session (BUG-031)` : `AssertionError at FuelingViewModelTest.kt:118` (CI du 29/11, ticket 030, run 46286060927, commit 7c4da2c).

## Reproduction
`./gradlew :app:testDebugUnitTest --rerun-tasks` plusieurs fois de suite : un échec d'un des tests ci-dessus de temps en temps, jamais le même ; chaque test relancé seul passe. Non reproduit à la demande (3 passes du lot ciblé et 1 passe complète vertes sur `develop` le 29/11) : dépend de l'ordonnancement des fils.

## Cause
Les tests de ViewModels tournent avec `MainDispatcherRule` (`UnconfinedTestDispatcher` à la place de `Dispatchers.Main`) : le code de `viewModelScope` reprend **sur le fil qui le réveille** (exécuteur de Room, Ktor, `Dispatchers.Default`), en parallèle du fil du test. Quatre défauts **des tests** en découlent (aucun dans l'appli : en production, `viewModelScope` est annulé à la destruction de l'écran, aucun scope n'échappe au cycle de vie, la base n'est jamais fermée) :

1. **ViewModels jamais arrêtés.** Seuls 5 fichiers de test (produits, icônes) utilisaient `ViewModelTracker` ; dans 25 autres, les ViewModels créés à la main (jamais « cleared ») gardaient leurs collecteurs Room / Intervals actifs après le test, au-delà de `db.close()` et du `resetMain`. Une reprise tardive lit `Dispatchers.Main` pendant le `setMain` du test suivant (« used concurrently », `UpcomingWorkoutsTest`) ou lève une exception non rattrapée, que `kotlinx-coroutines-test` reporte au `runTest` suivant (`UncaughtExceptionsBeforeTest`, tests Intervals).
2. **Base fermée en plein test.** `ProductsViewModelsTest > a failed write keeps the form…` fermait la base (`db.close()`) pour provoquer l'échec d'écriture alors que le collecteur des noms de la bibliothèque de `ProductEditorViewModel` (`ProductsViewModels.kt:163`) était actif : il relisait la base fermée (« attempt to re-open an already-closed object ») et l'exception fuyait dans un test suivant, même avec `stopAll()` en `@After` (trop tard).
3. **Collecteurs d'arrière-plan annulés sans attente.** `UpcomingWorkoutsTest`, `HomePlanViewModelQaTest`, `FuelingScreenTest` abonnaient l'accueil via `CoroutineScope(Dispatchers.Default).launch { … }` puis `cancel()` sans `join` : l'annulation se terminait sur `Dispatchers.Default` après le test (désabonnement du `stateIn`, reprise sur `Main`).
4. **Lecture d'un état intermédiaire** (`FuelingViewModelTest`, ligne 118). `FuelingViewModel.setLines` publie les lignes puis, dans un second `update`, les jauges (`evaluate()`). Le test attendait seulement les lignes à 300 mg puis lisait la jauge sodium : sur le fil de Room, la jauge pouvait ne pas encore être recalculée. En production les deux mises à jour ont lieu dans la même tâche du fil principal : aucun état intermédiaire affiché, pas de défaut appli. Même schéma trouvé pendant la correction dans `SessionEditViewModelTest > edits, step and pending confirmation survive process death` (`AssertionError` ligne 259 vue le 29/11 dans un autre worktree) : le test copiait le `SavedStateHandle` dès que `confirmScheduleReset` apparaissait dans l'état, avant que `persist()` (juste après, sur le fil de Room) l'y écrive ; puis il attendait le résultat recalculé mais pas l'étape restaurée (seconde mise à jour).

## Correction
- `app/src/test/.../testing/ViewModelTracker.kt` : `stopAll()` annule les ViewModels suivis **et attend leur fin** (fait tourner le looper principal de Robolectric quand le test est sur ce fil, cas des tests de capture sans `MainDispatcherRule`, au lieu de le bloquer) ; nouveau `launchInBackground { … }` pour les abonnés d'arrière-plan, arrêtés et attendus par `stopAll()` avant les ViewModels.
- Tous les tests qui créent un ViewModel le suivent (`viewModels.track(…)`) et appellent `viewModels.stopAll()` en `@After`, **avant** `db.close()` (donc avant le `resetMain`, qui passe après `@After`) : fueling, accueil, onboarding, séance, réglages (25 fichiers de plus, en plus des 5 qui le faisaient déjà).
- `ProductsViewModelsTest > a failed write…` : l'échec d'écriture vient d'un DAO qui refuse `insert` (délégation au vrai DAO), la base reste ouverte ; le test vérifie en plus le nouvel essai (« lets the user retry ») : le produit est bien enregistré.
- `FuelingViewModelTest` (BUG-031) : attente de l'état complet (lignes à 300 mg **et** jauge sodium à 600 mg).
- `SessionEditViewModelTest` (mort du processus) : attente de la demande de confirmation **dans le `SavedStateHandle`**, puis du résultat **et** de l'étape restaurés.
- Même risque relevé par relecture, corrigé de la même façon : `NewSessionViewModelTest` (`awaitSaved(handle)` attend la séance enregistrée dans le handle avant la « mort du processus », tests R4 et BUG-029) et `ScheduleQaTest > process death after saving…` (attente de `schedule_dirty = false` dans le handle).
- Aucun `@Ignore`, aucune relance automatique ; code de production inchangé.

## Comment tester
- `./gradlew :app:testDebugUnitTest --rerun-tasks` plusieurs fois : vert à chaque passe ; aucun « already-closed », « used concurrently » ni `UncaughtExceptionsBeforeTest` dans `app/build/test-results/testDebugUnitTest/*.xml`.
- `./gradlew spotlessCheck lint test assembleDebug` vert.
- Règle pour les prochains tests : tout ViewModel créé dans un test passe par `ViewModelTracker.track`, tout abonné d'arrière-plan par `launchInBackground`, et `stopAll()` précède `db.close()` en `@After`.

## Résultats (développeur, 29/11/2026)
- 4 passes complètes `./gradlew :app:testDebugUnitTest --rerun-tasks` consécutives : **vertes** (462 tests chacune, 0 échec), aucune trace « already-closed », « used concurrently », `UncaughtExceptionsBeforeTest` ni « Exception in thread » dans les rapports XML. Machine chargée en parallèle par d'autres builds (autres worktrees), ce qui accentue les entrelacements de fils.
- `./gradlew spotlessCheck lint test assembleDebug` : vert.
- Une première version du `ViewModelTracker` interrogeait `Looper` sans condition et faisait échouer les tests JVM purs (onboarding, réglages : « Method myLooper not mocked ») : corrigé (le looper n'est consulté que si une coroutine reste active, et sans Robolectric on attend simplement).
- Hors périmètre, non modifié : `docs/tests.md` § 17.2 (ligne « `IntervalsDirectResultTest` … non reproduit ») est à mettre à jour par la QA.
