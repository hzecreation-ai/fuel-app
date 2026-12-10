# ADR 012 — Fabrique unique des ViewModels et arrêt des coroutines de l'appli réelle dans les tests

- **Statut** : **acceptée (07/12/2026, porteur)** — proposée le 07/12/2026 par l'architecte dans son avis sur BUG-197 (piste 3, choisie par le porteur), mise en œuvre par la correction de BUG-197 (branche `fix/197-tests-appli-reelle`).
- **Origine** : BUG-197 (`OnboardingFlowTest` instable : « Dispatchers.Main is used concurrently with setting it »), même famille que BUG-036 et BUG-053 (coroutines qui survivent au test).
- **Liens** : [ADR 001](001-stack-android.md) (DI manuelle, `AppContainer`), [ADR 007](007-gestion-des-erreurs-en-arriere-plan.md) (seule portée de fond `appScope`), [ADR 011](011-coque-de-navigation-et-racine-de-composition.md) (coque `navigation/` et racine de composition), [BUG-036](../tickets/BUG-036-tests-instables-coroutines-apres-fermeture-base.md), [BUG-053](../tickets/BUG-053-tests-instables-profil-et-liste-intervals.md), [BUG-197](../tickets/BUG-197-onboarding-flow-test-dispatchers-main.md) (avis complet de l'architecte, §§ 1 à 8), `docs/architecture.md` §11.

## Contexte
Les tests Robolectric qui composent **l'appli réelle** (`MainScaffold()`, `FuelApp()`, `FuelRoot(…)`, ou un graphe de navigation réel) créent, par le conteneur de l'application, des ViewModels et des coroutines de fond qui peuvent **se terminer après la fin du test** et lire alors `Dispatchers.Main`. Si cette lecture croise le `Dispatchers.setMain` / `resetMain` d'un test (le même, ou le suivant dans la même JVM), `kotlinx-coroutines-test` lève « Dispatchers.Main is used concurrently with setting it » : c'est le test qui pose ou retire le faux `Main` qui échoue, pas forcément celui qui a laissé la coroutine. L'échec est rare, dépend de l'ordre des tests et de la charge de la machine, et peut faire échouer la CI sans lien avec le changement testé.

Trois sources de coroutines tardives dans un test « appli réelle » :
1. **ViewModels créés par la coque** (`StartSessionViewModel`, `AppViewModel`, `OnboardingViewModel`, et ceux des entrées du `NavController` : Accueil, Historique, Produits, Réglages, Nouvelle séance, ravito, séance en cours…). Leur `viewModelScope` est **annulé** à la destruction de l'activité ou au dépilement de l'entrée, mais **personne n'attend sa fin** : un travail parti sur Room, `Default` ou `IO` finit plus tard et reprend sur `Main.immediate`.
2. **Coroutines de `AppContainer.appScope`** (`poc-cleanup`, `start-session`, autoriseur Intervals.icu…), sur `Dispatchers.Default` (cas déjà vu au BUG-053).
3. **Coroutines de la composition** (`LaunchedEffect`, `rememberCoroutineScope`, `collectAsStateWithLifecycle`) : elles tournent sur le répartiteur de la composition et sont annulées sur le fil principal ; elles ne lisent pas `Dispatchers.Main` depuis un autre fil dans le code actuel. Hors champ (risque résiduel).

Seuls `AppViewModel` et `OnboardingViewModel` étaient suivis par `ViewModelTracker` (règle de BUG-036, pour les ViewModels créés à la main). Les ViewModels des entrées de navigation ne peuvent pas être relus à la fin du test : ils sont rangés dans des `ViewModelStore` détenus par une classe interne de Navigation, `ViewModelStore.keys()` est `@RestrictTo`, et une entrée **déjà dépilée** a disparu de toute liste alors que son travail tourne encore. Il faut donc **noter chaque ViewModel à sa création**.

## Options
1. **Lire le `ViewModelStore` de l'activité et du `NavController` à la fin du test.** Écartée : API restreintes ou internes, entrées dépilées perdues.
2. **Passer une portée parente à chaque ViewModel par le constructeur `ViewModel(viewModelScope)`.** Écartée : 18 classes et leurs tests à modifier pour un besoin de test seulement.
3. **Attendre que les exécuteurs de Room / `IO` soient au repos.** Écartée : aucun point d'attente fiable, et ne couvre pas `appScope`.
4. **Pistes locales à `OnboardingFlowTest`** (finir sur un contenu factice au lieu de `MainScaffold()`, ou vider l'écran avant la fin). Écartées : ne couvrent pas les 15 autres classes qui composent l'appli réelle sans faux `Main`, et dont les coroutines tardives tombent pendant le `setMain` du test suivant.
5. **Une fabrique unique observable côté production + une règle de test commune qui attend la fin des ViewModels notés et d'`appScope` avant de rendre `Dispatchers.Main`.** **Retenue.**

## Décision
### Production : une seule fabrique de ViewModels
- `app/src/main/kotlin/app/fuel/navigation/ScreenViewModels.kt` : `internal inline fun <reified VM : ViewModel> screenViewModelFactory(container: AppContainer, crossinline create: CreationExtras.() -> VM): ViewModelProvider.Factory`, qui enveloppe `viewModelFactory { initializer { … } }` et signale chaque instance créée à `container.onViewModelCreated(vm)`.
- `AppContainer` : `internal var onViewModelCreated: (ViewModel) -> Unit = {}`, remplaçable par les tests seulement (`@VisibleForTesting` sur l'écriture, voir « Mise en œuvre »). En production rien n'est installé : aucune référence gardée, aucune fuite, aucun coût.
- **Règle** : tout ViewModel de `app/src/main` est créé par `screenViewModelFactory` (les 19 fabriques actuelles y passent par remplacement mécanique : mêmes ViewModels, mêmes clés de `ViewModelStore`, qui dépendent de la classe du ViewModel et non de la fabrique). `viewModelFactory {`, `initializer {` et `ViewModelProvider.Factory` n'apparaissent que dans `navigation/ScreenViewModels.kt` ; chaque `viewModel(` / `by viewModels` reçoit une fabrique.
- Le fichier est dans `navigation/`, partie de la racine de composition (ADR 011), à côté des graphes qui créent les ViewModels.

### Tests : `RealAppRule`
- `app/src/test/kotlin/app/fuel/testing/RealAppRule.kt`, `class RealAppRule(mainDispatcher: TestDispatcher? = null) : TestRule`, posée en **`order = 0`**, la règle Compose en `order = 1`.
- **Avant le test** : `Dispatchers.setMain(mainDispatcher)` si un répartiteur est donné (la règle **remplace** `MainDispatcherRule` dans ces classes, l'ordre est garanti par construction) ; installe `onViewModelCreated` sur le conteneur de **ce** test (Robolectric recrée l'application à chaque test) ; enregistre des `ActivityLifecycleCallbacks` pour le contrôle d'ordre.
- **Pendant** : `realApp.track(vm)` pour les ViewModels créés à la main par le test (remplace `ViewModelTracker` dans ces classes : un seul point d'arrêt).
- **Après le test** (après le démontage de la règle Compose et la destruction de l'activité) :
  1. contrôle d'ordre : toute activité créée pendant le test est détruite, sinon échec explicite « `RealAppRule` doit englober la règle Compose » ;
  2. annule puis **attend la fin** de tous les ViewModels notés **et** des enfants de `container.appScope` ; attente par `Waits.kt` (looper principal de Robolectric tourné quand le test est sur ce fil), **aucun `Thread.sleep`, aucune heure réelle**, délai d'échec 5 s avec la liste des ViewModels ou `CoroutineName` encore actifs ;
  3. retire le crochet et les callbacks ;
  4. **en dernier** : `Dispatchers.resetMain()` si un répartiteur a été donné.
  Les erreurs du test et de l'arrêt sont toutes remontées (`MultipleFailureException`) ; `resetMain` est toujours appelé.
- Annuler `appScope` en fin de test est légitime : le conteneur meurt avec le test, et une annulation n'est pas une erreur de fond (`StrictFuelApplication` ne la signale pas, ADR 007).

### Champ et garde-fous
- **Champ** : tout fichier de `app/src/test` dont le code compose `MainScaffold(`, `FuelApp(`, `FuelRoot(` ou un graphe réel (`homeGraph(`, `historyGraph(`, `productsGraph(`, `settingsGraph(`, `sessionGraph(`, `fuelingGraph(`, `liveGraph(`) pose `RealAppRule` et ne contient ni `MainDispatcherRule(` ni `ViewModelTracker(`. Les autres tests gardent la règle de BUG-036 (`ViewModelTracker` pour les ViewModels créés à la main, `MainDispatcherRule` pour le faux `Main`).
- **Garde-fou de source** : `RealAppRuleGuardTest` (modèle de `TestClockGuardTest`, code sans commentaires ni chaînes) vérifie les deux règles ci-dessus et la fabrique unique de `app/src/main`, avec exemples fautifs et valides. La règle doit être **déclarée** `@get:Rule(order = 0) val … = RealAppRule(…)`, pas seulement construite : une règle non déclarée n'est jamais appliquée et son contrôle d'ordre ne tourne pas (BUG-199).
- **Garde-fou à l'exécution** : le contrôle d'ordre de la règle échoue dès le premier passage si elle est mal placée, avec un message qui dit quoi corriger.
- **Preuve** : `RealAppRuleTest` montre le mécanisme par des témoins déterministes (ViewModel et coroutine d'`appScope` bloqués jusqu'après la fin du corps du test : encore actifs après `resetMain` sans la règle, terminés avant `resetMain` avec), puis 10 passes complètes de `:app:testDebugUnitTest` dont 3 sous charge (détail dans BUG-197).

## Mise en œuvre (BUG-197, 07/12/2026)
Écarts de la réalisation par rapport à la décision ci-dessus, vérifiés en revue et QA (`docs/tests.md` §110) :
- **Annotation sur l'écriture seulement** : `@set:VisibleForTesting @Volatile internal var onViewModelCreated`. La fabrique de production **lit** le crochet ; avec `@VisibleForTesting` sur la propriété entière, lint signalerait cette lecture. Seuls les tests l'écrivent.
- **Contrôle d'ordre doublé** : les `ActivityLifecycleCallbacks` ne voient pas une activité créée **avant** l'entrée dans la règle (règle posée dans la règle Compose). La règle lit donc aussi le moniteur d'androidx.test (`ActivityLifecycleMonitorRegistry`) : activités pas encore `DESTROYED` **de l'application de ce test** (celles d'un test précédent sont ignorées). Message : « RealAppRule doit englober la règle Compose (order plus petit) ; activité(s) encore vivante(s) à l'arrêt : … ».
- **`realApp.closeAfterStop { … }`** : ressource du test (base Room en mémoire) fermée **après** l'arrêt des ViewModels qui la lisent. L'arrêt ayant lieu après `@After`, fermer la base dans `@After` rouvrirait le cas « already-closed » de BUG-036 (`ThemeColorsCaptureTest`).
- Garde-fou de source un peu plus large : tout `ViewModelProvider` (constructeur, `.create`, `.Factory`) est interdit hors de `ScreenViewModels.kt`.

Ordre effectif en fin de test : démontage Compose → contrôle d'ordre → annulation puis attente (ViewModels notés, collecteurs de test, enfants d'`appScope` relevés à cet instant) → `closeAfterStop` → crochet et rappels retirés → `resetMain`.

## Conséquences
- **+** Plus aucune coroutine de ViewModel ni d'`appScope` ne survit à un test « appli réelle » : le `setMain` / `resetMain` d'un test ne peut plus croiser une reprise tardive, quel que soit l'ordre des tests dans la JVM.
- **+** Un seul point de création des ViewModels : la règle se lit et se vérifie automatiquement ; un nouveau ViewModel ne peut pas échapper au suivi.
- **+** Une coroutine qui ne s'arrête pas en 5 s devient un échec explicite (avec son nom) au lieu d'une instabilité ailleurs ; elle se corrige en doublant la source, pas en allongeant le délai.
- **−** Un crochet de test (`onViewModelCreated`, `@VisibleForTesting`) entre dans la racine de composition de production (ADR 001, ADR 011) : sans effet en production, mais c'est une règle de structure de plus.
- **−** Une règle de plus à connaître : toute nouvelle fabrique de ViewModel passe par `screenViewModelFactory` ; tout nouveau test de bout en bout pose `RealAppRule` en `order = 0` (rappelé par le garde-fou).
- **−** Quelques millisecondes par test concerné ; des coroutines lentes de tests existants (bloc `NonCancellable + IO` de l'import / effacement des données, réseau mal remplacé) peuvent apparaître comme échecs : défauts réels des tests, à corriger.
- **Risques résiduels** : les coroutines de la composition ne sont pas suivies ; si une reprise tardive réapparaît malgré la règle, regarder d'abord un flux de dépôt collecté directement dans un composable. La pile exacte de l'échec du 04/12 n'a pas été gardée : si l'échec revient, conserver le rapport XML complet.
- Complète [ADR 007](007-gestion-des-erreurs-en-arriere-plan.md) côté tests : `appScope` reste la seule portée de fond autorisée en production, et les tests attendent désormais la fin de ses enfants.
