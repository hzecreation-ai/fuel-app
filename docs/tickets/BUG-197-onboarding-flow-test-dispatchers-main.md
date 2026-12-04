# BUG-197 — `OnboardingFlowTest` instable : « Dispatchers.Main is used concurrently with setting it »

- **Statut** : ouvert (04/12/2026, revue et QA de la vague 5) — **non corrigé** (correction non triviale, voir « Pistes »)
- **Gravité** : mineure, rare (test seulement ; aucun effet sur l'appli). Gêne : un passage complet de `:app:testDebugUnitTest` (et donc la CI) peut échouer sans lien avec le changement testé.
- **Lié à** : BUG-036 (même famille), BUG-053, `MainDispatcherRule`, `ViewModelTracker`

## Constat
Pendant le ticket 106, deux échecs de `OnboardingFlowTest` lors d'un passage complet de `:app:testDebugUnitTest` (`IllegalStateException: Dispatchers.Main is used concurrently with setting it`), puis vert seul et au passage complet suivant. Le rapport d'échec n'a pas été gardé (méthode du test et pile inconnues).

## Reproduction (QA, 04/12/2026)
`./gradlew :app:testDebugUnitTest --rerun` × 9 passes complètes de suite (2227 tests chacune, 4 JVM) sur `integration/vague5` : **non reproduit** (9/9 vertes, aucune trace « concurrently » ni `UncaughtExceptionsBeforeTest`). Puis 8 exécutions ciblées (`OnboardingFlowTest`, `OnboardingScreenTest` et six classes qui affichent `MainScaffold()`) : 8/8 vertes. Recherche de « concurrently », `<failure`, `<error` dans `app/build/test-results/testDebugUnitTest/*.xml` après chaque passe. Échec rare, dépendant de l'ordre des tests dans une même JVM et de la charge de la machine (autres builds en parallèle lors des échecs du développeur).

## Diagnostic
- Le message vient de `kotlinx-coroutines-test` (`TestMainDispatcher`) : il est levé **par `Dispatchers.setMain` ou `resetMain`** quand un autre fil lit `Dispatchers.Main` au même moment (reprise d'une coroutine qui doit revenir sur le fil principal). C'est donc le test qui pose ou retire le faux `Main` qui échoue, pas forcément celui qui a laissé la coroutine.
- `OnboardingFlowTest` pose `MainDispatcherRule` (`setMain` au début, `resetMain` à la fin) et son test « complete onboarding through the UI ends on the tabs » finit sur `MainScaffold()` : l'appli réelle crée alors, par le conteneur de l'application, `StartSessionViewModel`, `HomeViewModel` (avec son abonnement permanent au pré-calcul) et les flux Room de l'accueil. Ces ViewModels ne sont **pas** suivis par `ViewModelTracker` (seuls `AppViewModel` et `OnboardingViewModel` le sont) : ils sont annulés à la destruction de l'activité, mais une requête Room ou un calcul déjà parti sur un fil d'arrière-plan peut se terminer et reprendre sur `Dispatchers.Main` pendant le `resetMain` qui suit.
- Deuxième chemin, symétrique : 15 classes de test affichent `MainScaffold()` **sans** `MainDispatcherRule` (`HomeRecordNavQaTest`, `FuelAppTest`, `TabStackQaTest`, `NavigationShell*Test`, `FeedbackDeleteNavQaTest`…). Leurs coroutines tardives peuvent tomber pendant le `setMain` du test suivant de la même JVM ; si c'est `OnboardingFlowTest` (ou toute autre classe à `MainDispatcherRule`), c'est lui qui échoue.

## Pistes (non faites : plus qu'une correction simple)
1. Dans `OnboardingFlowTest`, ne pas finir sur l'appli réelle : remplacer `MainScaffold()` par un contenu factice pour l'état `READY` (le test vérifie seulement qu'on arrive sur les onglets) — demande d'injecter le contenu de `READY` dans `FuelRoot`, ou de vérifier l'accueil autrement.
2. Ou, avant la fin du test, retirer le contenu (`setContent {}` impossible deux fois : passer par un état observable qui vide l'écran) et attendre que le conteneur n'ait plus de travail en cours (pas de point d'attente aujourd'hui).
3. Plus général : une règle commune aux tests « appli réelle » qui attend la fin des ViewModels du `NavController` avant la fin du test (équivalent de `ViewModelTracker.stopAll()` pour les ViewModels créés par la navigation).

## Attendu
Aucun échec « used concurrently » ni `UncaughtExceptionsBeforeTest` sur 10 passes complètes de suite.
