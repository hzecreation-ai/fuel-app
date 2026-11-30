# BUG-053 — Tests instables : nettoyage du PoC au démarrage et liste Intervals.icu de Nouvelle séance

- **Statut** : en revue (branche `fix/BUG-053-tests-instables`, commits 0e2f113 et 7972252)
- **Gravité** : majeure pour l'équipe (CI rouge au hasard, relances, défauts réels masqués) ; défaut appli mineur (voir cause 1)
- **Lié à** : BUG-036 (même famille), ticket 015 (nettoyage du PoC), ticket 036 (liste Intervals.icu de Nouvelle séance), PR #30 (`maxParallelForks`)

## Constat (30/11/2026)
Échecs ponctuels de `./gradlew :app:testDebugUnitTest`, chaque test relancé seul passe :
1. `ProfileScreenTest` : `kotlinx.coroutines.test.UncaughtExceptionsBeforeTest` ; l'exception d'origine est une `NullPointerException` levée dans `FuelApplication.removePocLeftovers`, lancée pendant un test **précédent**.
2. `IntervalsPickQaTest > badge appears as soon as the session is saved while the list is shown` (suite complète) : `performScrollTo` échoue, nœud « Sweet spot 3x15 » introuvable.

Depuis la PR #30, les tests `:app` tournent sur plusieurs JVM en parallèle : la machine est plus chargée, les fils d'arrière-plan plus lents, les entrelacements plus variés.

## Reproduction
`./gradlew :app:testDebugUnitTest --rerun-tasks` plusieurs fois de suite ; échec rare, non reproductible à la demande.

## Attendu
Suite verte à chaque passe, sans `@Ignore` ni relance automatique.

## Cause
Deux causes indépendantes, aucune n'est un état partagé entre classes de test (le dépôt `UpcomingWorkoutsRepository`, son `Mutex` et son horloge sont créés pour chaque test ; le cache de 1 min est neutralisé par `minIntervalMillis = 0`).

1. **`removePocLeftovers` pouvait lever (défaut appli).** Sous Robolectric, chaque test crée une `FuelApplication` dont `onCreate` lance le ménage du PoC (ticket 015) dans `appScope` (`Dispatchers.Default`, sans gestionnaire d'exceptions). Quand le test est court, le ménage s'exécute **après** le démontage de l'appli : le contexte n'est plus utilisable, `deleteSharedPreferences` / `filesDir` lèvent une `NullPointerException` non rattrapée, que `kotlinx-coroutines-test` reporte au `runTest` suivant (`UncaughtExceptionsBeforeTest`, tombé sur `ProfileScreenTest`). En production, le même schéma ferait planter l'appli au démarrage pour un simple ménage raté (fichier verrouillé, stockage indisponible…).
2. **Lecture de la liste Intervals.icu avant son premier calcul (défaut des tests).** `NewSessionViewModel.upcoming` combine (`combine`) le cache Intervals.icu avec les séances déjà enregistrées, lues dans **Room**. Tant que Room n'a pas émis — sur son propre fil d'exécution, que Compose ne sait pas attendre (`waitForIdle` ne le voit pas) — la liste reste à sa valeur initiale : ni vignettes, ni chargement, ni erreur. Les tests cliquaient « Choisir une séance Intervals.icu » puis cherchaient aussitôt la vignette « Sweet spot 3x15 » (`performScrollTo`) : sur une machine chargée (plusieurs JVM de test depuis la PR #30), la première lecture de Room arrivait parfois trop tard. D'où un échec en suite complète, jamais seul. Le même risque existait dans `IntervalsPickTest` (titres de jour, vignettes, chargement, erreurs lus juste après l'ouverture) et `IntervalsCaptureTest` (capture possible d'une liste vide). En production, la liste reste vide quelques millisecondes à l'ouverture : invisible, pas de défaut appli.

## Correction
- `app/src/main/kotlin/app/fuel/FuelApplication.kt` : `removePocLeftovers(context)` sortie de la classe (fonction `internal`), ne lève **jamais** (`try/catch`, avertissement journalisé, renvoie `false`) ; les restes seront supprimés au démarrage suivant.
- `app/src/test/kotlin/app/fuel/PocLeftoversTest.kt` (nouveau) : suppression des préférences et du dossier du PoC, cas « rien à supprimer », contexte inutilisable (`ContextWrapper(null)`, même `NullPointerException` qu'une appli démontée) sans exception.
- `app/src/test/kotlin/app/fuel/testing/IntervalsListWaits.kt` (nouveau) : `ComposeTestRule.openIntervalsList(vm)` clique « Choisir une séance Intervals.icu » puis attend (`waitUntil`, 5 s) la première valeur combinée (`vm.upcoming.value.available`, jamais vrai dans la valeur initiale).
- `IntervalsPickQaTest`, `IntervalsPickTest`, `IntervalsCaptureTest` : ouverture de la liste par `openIntervalsList` (11 tests).
- Aucun `@Ignore`, aucune relance automatique, aucune modification de `ViewModelTracker` (les ViewModels de ces tests étaient déjà suivis et arrêtés, BUG-036).

## Comment tester
- `./gradlew :app:testDebugUnitTest --rerun-tasks` plusieurs fois : vert à chaque passe ; aucun `UncaughtExceptionsBeforeTest` ni « Exception in thread » dans `app/build/test-results/testDebugUnitTest/*.xml`.
- `./gradlew :app:testDebugUnitTest --rerun-tasks --tests "app.fuel.feature.session.IntervalsPickQaTest"` en boucle : vert.
- `./gradlew spotlessCheck lint test assembleDebug` vert.
- Règle pour les prochains tests : un écran qui affiche un flux lu dans Room se lit après un `waitUntil` sur l'état du ViewModel, pas seulement après `waitForIdle`.

## Hors périmètre (signalé)
- Les autres lancements dans `appScope` (`MainActivity`, `LiveSessionService`, `ReminderReceivers`, démarrage d'une séance dans `FuelApp`) n'ont pas non plus de gestionnaire d'exceptions ; ils ne sont pas lancés par les tests actuels hors `FuelAppTest`. À examiner par l'architecte (gestionnaire commun sur `appScope` ?).
- `docs/tests.md` (§ 17.2) à mettre à jour par la QA.

## Résultats (développeur, 30/11/2026)
- `IntervalsPickQaTest` seule, `--rerun-tasks`, **10 passes consécutives** : vertes (5 tests chacune).
- **3 passes complètes** `./gradlew :app:testDebugUnitTest --rerun-tasks` consécutives (plusieurs JVM) : **vertes** (722 tests chacune, 0 échec, 0 erreur) ; aucune trace `UncaughtExceptionsBeforeTest`, « Exception in thread », « already-closed » ni « used concurrently » dans les rapports XML.
- `./gradlew spotlessCheck lint test assembleDebug` : vert.
- Limite : les deux échecs du 30/11 n'étaient pas reproductibles à la demande ; la stabilité est montrée par les passes ci-dessus et les causes par l'analyse du code (cause 1 reproduite par `PocLeftoversTest` avec un contexte inutilisable).
