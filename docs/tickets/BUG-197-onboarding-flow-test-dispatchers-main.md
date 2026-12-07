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

## Avis de l'architecte (07/12/2026)
Piste 3, choisie par le porteur. Lu sur `fix/197-tests-appli-reelle` (depuis develop) : `FuelApp.kt`, graphes de `navigation/`, `StartSession.kt`, `AppContainer`, `FuelApplication`, `MainActivity`, `ViewModelTracker`, `MainDispatcherRule` (`TestDoubles.kt`), `Waits.kt`, `StrictFuelApplication`, `TestClockGuardTest`, BUG-036, BUG-053, ADR 011.

### 1. Ce que la règle doit attraper
Une coroutine de l'appli réelle qui **se termine après la fin du test** et lit alors `Dispatchers.Main` (reprise sur `Main.immediate` d'une coroutine de `viewModelScope` réveillée depuis Room, `Dispatchers.Default` ou `IO`). Il y a trois sources dans un test « appli réelle » :
1. **ViewModels créés par la coque** : `StartSessionViewModel` (magasin de l'activité, `MainScaffold`), `AppViewModel` / `OnboardingViewModel` (`FuelApp`), et ceux des entrées du `NavController` (Accueil, Historique, Produits, Réglages, Nouvelle séance, ravito, séance en cours…). Leur `viewModelScope` est **annulé** à la destruction de l'activité ou au dépilement de l'entrée, mais **personne n'attend sa fin** ; un travail parti sur un autre fil finit plus tard et reprend sur `Main`.
2. **Coroutines de `appScope`** du conteneur (`poc-cleanup` au démarrage, démarrage d'une séance par `StartSessionViewModel(container.appScope)`, autoriseur Intervals.icu…) : `Dispatchers.Default`, elles peuvent finir après le test (cas déjà vu au BUG-053).
3. **Coroutines de la composition** (`LaunchedEffect`, `rememberCoroutineScope`, `collectAsStateWithLifecycle`) : elles tournent sur le répartiteur de la composition (celui de la règle Compose v2), pas sur `Dispatchers.Main`, et sont annulées sur le fil principal à la suppression de la composition. Hors du champ de la règle (risque résiduel, § 6).

**Pourquoi on ne peut pas lire la liste à la fin du test** : les ViewModels des entrées sont rangés dans des `ViewModelStore` détenus par `NavControllerViewModel` (classe interne de Navigation), `ViewModelStore.keys()` est `@RestrictTo`, et surtout une entrée **déjà dépilée** (test qui finit par « retour ») a disparu de toute liste alors que son travail tourne encore. Il faut donc **noter chaque ViewModel à sa création**.

### 2. Conception retenue
**a) Production : une seule fabrique de ViewModels, observable (changement minimal, sans effet en production)**
- Nouveau fichier `app/src/main/kotlin/app/fuel/navigation/ScreenViewModels.kt` : `internal inline fun <reified VM : ViewModel> screenViewModelFactory(container: AppContainer, crossinline create: CreationExtras.() -> VM): ViewModelProvider.Factory`, qui enveloppe `viewModelFactory { initializer { … } }` et signale chaque instance créée à `container.onViewModelCreated(vm)`.
- `AppContainer` : `@VisibleForTesting internal var onViewModelCreated: (ViewModel) -> Unit = {}`. En production, rien n'est installé : aucune référence gardée, aucune fuite, aucun coût.
- Les **19 fabriques** actuelles passent par ce point unique : `appViewModelFactory`, `OnboardingViewModel` dans `FuelApp`, `startSessionViewModelFactory`, `homeViewModelFactory` et les `viewModelFactory { initializer { … } }` des graphes (`HomeGraph`, `HistoryGraph`, `ProductsGraph`, `SettingsGraph`, `SessionGraph`, `FuelingGraph`, `LiveGraph`). Remplacement mécanique, comportement inchangé (mêmes ViewModels, mêmes clés de `ViewModelStore` : la clé par défaut dépend de la classe du ViewModel, pas de la fabrique).
- Options écartées : lire le `ViewModelStore` de l'activité et du `NavController` à la fin (API restreintes, entrées dépilées perdues) ; passer une portée parente à chaque ViewModel par le constructeur `ViewModel(viewModelScope)` (18 classes et leurs tests à modifier) ; attendre que les exécuteurs de Room / `IO` soient au repos (aucun point d'attente fiable).

**b) Tests : `RealAppRule`** — `app/src/test/kotlin/app/fuel/testing/RealAppRule.kt`, `class RealAppRule(private val mainDispatcher: TestDispatcher? = null) : TestRule`.
- **Avant le test** (après la création de l'application par Robolectric, avant le lancement de l'activité par la règle Compose) :
  1. si `mainDispatcher` est donné : `Dispatchers.setMain(mainDispatcher)` (la règle **remplace** `MainDispatcherRule` dans ces classes, pour que l'ordre soit garanti par construction) ;
  2. installe `container.onViewModelCreated = tracker::track` sur le conteneur de **ce** test (`(RuntimeEnvironment.getApplication() as FuelApplication).container` : Robolectric recrée l'application à chaque test) ;
  3. enregistre des `ActivityLifecycleCallbacks` qui comptent les activités créées et détruites (contrôle d'ordre, ci-dessous).
- **Pendant** : `fun <T : ViewModel> track(vm: T): T` pour les ViewModels créés à la main par le test (ex. `AppViewModel` d'`OnboardingFlowTest`), au lieu d'un `ViewModelTracker` séparé : un seul point d'arrêt.
- **Après le test** (bloc `finally`, après `base.evaluate()`, donc **après** le démontage de la règle Compose et la destruction de l'activité) :
  1. **contrôle d'ordre** : toute activité créée pendant le test est détruite ; sinon échec explicite « `RealAppRule` doit englober la règle Compose (`order` plus petit) » ;
  2. **arrêt** : annule puis **attend la fin** de tous les ViewModels notés (déjà annulés par le framework pour la plupart ; `cancel` est sans effet de plus) **et** des enfants de `container.appScope` (`appScope.coroutineContext.job.children`) : on annule tout, puis on attend tout ; réutiliser `ViewModelTracker.stopAll()` (étendu d'une liste de `Job` à attendre) et donc `awaitCondition` de `Waits.kt`, qui fait tourner le looper principal de Robolectric quand le test est sur ce fil (cas sans faux `Main`). **Aucun `Thread.sleep`, aucune heure réelle** : délai d'échec 5 s comme `ViewModelTracker` ; en cas de dépassement, le message liste les classes de ViewModels (ou noms de coroutines `CoroutineName`) encore actifs ;
  3. remet `onViewModelCreated` à vide, retire les callbacks ;
  4. **en dernier** : `Dispatchers.resetMain()` si `mainDispatcher` a été donné.
  Les erreurs du test et celles de l'arrêt sont toutes remontées (`MultipleFailureException`) : un échec d'arrêt ne masque pas l'échec du test, et `resetMain` est toujours appelé.
- **Ordre JUnit** : `@get:Rule(order = 0) val realApp = RealAppRule(…)` puis `@get:Rule(order = 1) val composeRule = createAndroidComposeRule<ComponentActivity>()` (ou `createComposeRule()`). Séquence obtenue : `setMain` → hook → activité → `@Before` → test → `@After` → démontage Compose (activité détruite, ViewModels annulés) → **attente** → `resetMain`. Comme plus rien ne tourne quand le test se termine, le `setMain` du test suivant ne peut plus croiser une reprise tardive : les deux chemins du diagnostic sont couverts.
- Pourquoi annuler `appScope` : le conteneur meurt avec le test (application recréée au suivant) ; une annulation n'est pas une erreur de fond (`StrictFuelApplication` ne la signale pas). Une coroutine qui ne s'arrête pas dans le délai est un vrai constat à remonter, pas à masquer.

### 3. Tests à migrer (16 classes)
Classes qui composent `MainScaffold()`, `FuelApp()` ou `FuelRoot(…)` (vérifié par recherche dans `app/src/test/kotlin`) :
- `feature/onboarding/OnboardingFlowTest` — `MainDispatcherRule` + `ViewModelTracker` remplacés par `RealAppRule(UnconfinedTestDispatcher())` et `realApp.track(…)` ; `@After` supprimé ;
- `feature/home/HomeStartFlowQaTest`, `feature/home/LiveReadyQaTest` ;
- `navigation/CloseFlowNavTest`, `FeedbackDeleteNavQaTest`, `FuelAppTest`, `HomeRecordNavQaTest`, `Navigation092QaTest`, `NavigationShellTest`, `NavigationShellQaTest`, `NavigationShellCaptureTest`, `ProductDuplicateNavigationTest`, `StartSessionShellBug184QaTest`, `TabStackQaTest` ;
- `ui/AccessibilityAuditTest` ;
- `ui/theme/ThemeColorsCaptureTest` — son `ViewModelTracker` passe par `realApp.track(…)`.
Les 15 classes sans faux `Main` prennent `RealAppRule()` sans répartiteur (comportement de leurs tests inchangé). Les classes qui utilisent `StateRestorationTester` ou `activity.setContent { MainScaffold() }` (recréation) sont couvertes : les ViewModels sont notés à leur création, quelle que soit l'activité. Tout fichier de test qui compose un graphe réel (`homeGraph(…)`, etc.) relève aussi de la règle (aucun aujourd'hui).

### 4. Garde-fous
- **`RealAppRuleGuardTest`** (`app/src/test/kotlin/app/fuel/testing/`), sur le modèle de `TestClockGuardTest` (sources sans commentaires ni chaînes via `BackgroundScopeRules.codeOnly`, règles testées sur des exemples) :
  1. tout fichier de `app/src/test` dont le code appelle `MainScaffold(`, `FuelApp(`, `FuelRoot(` ou un graphe réel (`homeGraph(`, `historyGraph(`, `productsGraph(`, `settingsGraph(`, `sessionGraph(`, `fuelingGraph(`, `liveGraph(`) doit contenir `RealAppRule(` ;
  2. un tel fichier ne contient ni `MainDispatcherRule(` ni `ViewModelTracker(` (un seul arrêt, ordre garanti par la règle) ;
  3. dans `app/src/main`, `viewModelFactory {`, `initializer {` et `ViewModelProvider.Factory` n'apparaissent **que** dans `navigation/ScreenViewModels.kt`, et chaque `viewModel(` / `by viewModels` reçoit une fabrique (`factory =` ou bloc) : un nouveau ViewModel ne peut pas échapper au suivi ;
  4. exemples fautifs détectés (fichier `MainScaffold()` sans la règle, avec `MainDispatcherRule`, fabrique hors du fichier) et exemples valides acceptés (commentaire citant `MainScaffold()`).
- **Contrôle à l'exécution** dans la règle (§ 2, contrôle d'ordre) : une règle mal placée échoue dès le premier passage, avec un message qui dit quoi corriger.

### 5. Prouver la correction alors que l'échec est rare
L'échec dépend des fils : 10 passes vertes sont nécessaires mais ne prouvent rien seules (la QA a déjà eu 9/9 vertes **avant** correction). La preuve repose sur des **témoins déterministes** du mécanisme, puis sur les passes complètes.
- **`RealAppRuleTest`** (Robolectric ; la règle est exécutée à la main par `rule.apply(statement, description).evaluate()` dans un test ordinaire) avec un **ViewModel témoin** créé par `screenViewModelFactory` dans un `ViewModelStore` : il lance dans `viewModelScope` un `withContext(NonCancellable + Dispatchers.Default)` bloqué sur un verrou (`CountDownLatch` / `CompletableDeferred`), puis note « repris » après son retour sur `Main`. Le verrou est ouvert par un fil séparé qui attend que le corps du test soit fini (drapeau posé en dernière ligne du corps, lui-même après `store.clear()`) : la coroutine est donc **forcément encore active** quand le test se termine, sans aucune attente en temps réel.
  1. *Contre-épreuve (état actuel)* : même scénario avec `MainDispatcherRule` seule et un verrou ouvert par le test **après** le retour d'`evaluate()` ⇒ juste après `resetMain`, le témoin est encore actif (`job.isActive`) : la fuite est reproduite à chaque exécution. Puis ouverture du verrou et `join` pour nettoyer.
  2. *Avec `RealAppRule(UnconfinedTestDispatcher())`* ⇒ au retour d'`evaluate()` (donc après `resetMain`, appelé en dernier), le témoin est terminé et a noté « repris » : la reprise a eu lieu **avant** `resetMain`.
  3. Même paire de cas avec une coroutine témoin lancée dans `container.appScope` (bloquée puis `withContext(Dispatchers.Main)`).
  4. Même cas **sans** faux `Main` (`RealAppRule()`) : le témoin se termine (reprise sur le looper principal de Robolectric, que l'attente fait tourner) ⇒ pas de blocage.
  5. Contrôle d'ordre : règle placée **dans** la règle Compose (activité encore vivante à l'arrêt) ⇒ échec avec le message attendu.
  6. Délai : un témoin qui ne s'arrête jamais (verrou jamais ouvert) ⇒ échec en ≤ 5 s avec le nom de la classe du ViewModel, et `resetMain` quand même appelé.
  7. *Charge* : le cas 2 enchaîné **200 fois** dans la même JVM (chaque tour `setMain` / `resetMain`, verrou ouvert en fin de corps pour que la reprise tombe au plus près de la sortie) ⇒ 0 exception, 0 « used concurrently ».
- **Passes complètes** : 10 passes consécutives `./gradlew :app:testDebugUnitTest --rerun`, dont au moins 3 pendant une autre compilation lourde sur la machine (les échecs du 04/12 sont arrivés sous charge) ; après chaque passe, recherche de « concurrently », `UncaughtExceptionsBeforeTest`, « Exception in thread », « already-closed », `<failure`, `<error` dans `app/build/test-results/testDebugUnitTest/*.xml`.
- Mesure exploratoire facultative (pas un critère) : la boucle du cas 7 avec `MainDispatcherRule` seule ; si « used concurrently » y apparaît, le noter dans la fiche, c'est la reproduction directe du défaut.

### 6. Risques
- **Changement de production** (fabrique unique, crochet dans `AppContainer`) pour un besoin de test : faible (sans effet en production, remplacement mécanique), mais c'est une **règle de structure** nouvelle, tenue par un garde-fou ⇒ ADR proposée (§ 8).
- **Coroutines lentes révélées** : l'attente peut faire échouer un test dont une coroutine ne s'arrête pas en 5 s (bloc `NonCancellable + IO` de l'import / effacement des données dans `DataSettings`, réseau mal remplacé). C'est voulu : défaut réel des tests, à corriger dans ce ticket s'il apparaît (doubler la source, pas allonger le délai).
- **Coroutines de la composition** non suivies (§ 1.3) : elles ne lisent pas `Dispatchers.Main` depuis un autre fil dans le code actuel ; si une reprise tardive réapparaît malgré la règle, regarder d'abord un flux de dépôt collecté directement dans un composable.
- **Cause exacte non prouvée** : la pile de l'échec du 04/12 n'a pas été gardée ; les témoins prouvent le mécanisme (ViewModel ou `appScope` encore actif à la fin du test), pas l'événement précis. Si l'échec revient après correction, conserver le rapport XML complet.
- **Durée** : quelques millisecondes par test (jobs déjà terminés dans le cas normal).

### 7. Critères d'acceptation (développeur)
1. `navigation/ScreenViewModels.kt` : `screenViewModelFactory` est la seule fabrique de ViewModels de `app/src/main` ; les 19 fabriques actuelles y passent ; `AppContainer.onViewModelCreated` (no-op par défaut, `@VisibleForTesting`) est appelé pour chaque ViewModel créé ; aucun changement visible dans l'appli (suite existante verte sans modification de ses assertions).
2. `testing/RealAppRule.kt` conforme au § 2 : `setMain` optionnel, crochet installé sur le conteneur du test, contrôle d'ordre, annulation puis attente des ViewModels notés **et** des enfants d'`appScope`, `resetMain` en dernier, erreurs cumulées ; attente par `Waits.kt` uniquement (`TestClockGuardTest` vert, aucun `Thread.sleep`, aucune heure réelle).
3. Les 16 classes du § 3 utilisent `RealAppRule` en `order = 0` ; plus aucun `MainDispatcherRule` ni `ViewModelTracker` dans ces fichiers ; leurs assertions sont inchangées.
4. `RealAppRuleGuardTest` (§ 4) vert, avec ses exemples fautifs détectés et ses exemples valides acceptés.
5. `RealAppRuleTest` : les 7 cas du § 5 sont présents et verts ; la contre-épreuve (cas 1) montre le témoin **encore actif** après `resetMain` sans la règle.
6. 10 passes complètes consécutives `./gradlew :app:testDebugUnitTest --rerun` vertes, dont 3 sous charge, sans aucune des traces listées au § 5 ; résultats consignés dans la fiche (nombre de tests par passe, conditions).
7. `./gradlew spotlessCheck lint test assembleDebug` vert.
8. `docs/tests.md` : règle ajoutée à la stratégie de test (« tout test qui compose l'appli réelle pose `RealAppRule` en `order = 0` ; tout ViewModel de production passe par `screenViewModelFactory` ») — à faire par la QA à la clôture ; la règle de BUG-036 (`ViewModelTracker` pour les ViewModels créés à la main hors appli réelle) reste valable.
9. Aucun `@Ignore`, aucune relance automatique.

### 8. Taille et ADR
- **Taille : M** (environ une journée) : ~20 sites de fabrique modifiés mécaniquement, une règle (~120 lignes), un garde-fou, un test de la règle, 16 classes de test migrées (en-têtes seulement), 10 passes complètes (le plus long : temps machine).
- **ADR proposée (à écrire si le porteur la valide)** : **ADR 012 — « Fabrique unique des ViewModels et arrêt des coroutines de l'appli réelle dans les tests »**. Contexte : BUG-036, BUG-053, BUG-197 (coroutines qui survivent au test). Décision : tout ViewModel de production est créé par `screenViewModelFactory`, qui le signale au conteneur ; les tests de l'appli réelle posent `RealAppRule`, qui attend la fin des ViewModels et d'`appScope` avant de rendre `Dispatchers.Main` ; deux garde-fous (source et exécution). Conséquences : un crochet de test dans la racine de composition (ADR 001, ADR 011), une règle de plus pour toute nouvelle fabrique ou tout nouveau test de bout en bout. Elle complète ADR 007 (seule portée de fond autorisée) côté tests.
