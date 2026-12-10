# Ticket 092 — Découper la navigation (FuelApp.kt) et routes typées

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : à reprendre (revue + QA : BUG-184) — issu de la revue de conception (02/12/2026)
- **Taille** : M
- **Priorité** : 3

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §2 point 4, §3 « Concurrence », recommandation 9.
`FuelApp.kt` fait 1 155 lignes : `MainScaffold` (l. 170-797) contient tout le graphe, une vingtaine de fabriques de ViewModels et des routes en chaînes construites à la main (l. 898-1059). `rememberStartSession` (l. 1092-1125) navigue depuis `appScope` avec un `NavController` capturé : si l'activité est recréée entre-temps, la navigation vise un contrôleur détruit. `AppViewModel` est construit à deux endroits.

## Critères d'acceptation
- [ ] CA1 : un `NavGraphBuilder.xxxGraph()` par fonctionnalité ; `FuelApp.kt` ne garde que la coque.
- [ ] CA2 : routes typées (`@Serializable`, Navigation 2.9) à la place des chaînes construites à la main ; liens et retours inchangés.
- [ ] CA3 : la navigation après démarrage d'une séance passe par un événement ponctuel exposé par un ViewModel ; test de recréation d'activité.
- [ ] CA4 : `AppViewModel` construit à un seul endroit.
- [ ] CA5 : aucun changement visible ; tests de navigation verts.

## Réalisation (développeur, 03/12/2026)
Branche `feature/092-decouper-la-navigation`. Navigation **2.9.8** déjà au catalogue : routes typées disponibles (types nullables et énumérations compris, vérifié dans l'AAR), **aucune montée de version**.

**Fait**
- CA1 : `ui/FuelApp.kt` passe de 1 155 à 160 lignes et ne garde que la coque : `FuelApp`, `FuelRoot`, `MainScaffold` (Scaffold, `NavHost`, barre flottante et « + »). Nouveau package `app.fuel.ui.navigation` : un `NavGraphBuilder.xxxGraph()` par fonctionnalité — `homeGraph` (accueil, détail Intervals.icu), `sessionGraph` (nouvelle séance, modification), `fuelingGraph` (ravito, horaires), `liveGraph` (séance en cours), `historyGraph` (historique, fiches, ressentis, fin de séance), `productsGraph` (liste, éditeur), `settingsGraph` (réglages et sous-écrans). Fabriques de ViewModels déplacées avec leur écran, sans changement (celle de `NewSessionViewModel` recopiée à l'identique pour 091). `NavigationActions.kt` : `openTab`, `closeFlow`, `popIfCurrent`, `backToHome`, `appContainer()`, `RootScreen`.
- CA2 : `Routes.kt` : une classe `@Serializable` par écran (`Routes.Home`, `Routes.Fueling(sessionId, templateId?)`, `Routes.NewSession(...)`…), `TopLevelDestination.route` typé. Plus aucune route construite à la main ni `navArgument` ; arguments lus par `toRoute<T>()`. Les `@SerialName` reprennent les anciens chemins et les anciens noms d'arguments (`home/fueling/{sessionId}?template={template}`, `products/edit?id=…&from=…&type=…`) : les clés lues par les `SavedStateHandle` ne changent pas. Facultatifs en `null` au lieu des valeurs « absentes » (-1, `Long.MIN_VALUE`). Seuls chemins changés (un argument ne peut plus être au milieu du chemin) : `home/session/{id}/done` → `home/session/done/{id}`, `…/{id}/edit` → `home/session/edit/{id}`, `…/{id}/feedback` → `history/session/feedback/{id}` et `home/record/feedback/{id}`. Aucun lien profond n'existe dans l'appli (les notifications ouvrent l'activité sans route) : rien d'autre ne dépend de ces chemins.
- CA3 : `StartSession.kt` : `StartSessionViewModel` (portée de l'**activité**, créé une fois dans `MainScaffold`) lance le démarrage dans `appScope` (`CoroutineName("start-session")`, I2 et ADR 007 inchangés) et dépose son issue dans un canal (`StartSessionEvent.OpenLive` / `Failed`) ; `StartSessionEvents` (dans la coque) le lit avec le `NavController` **affiché** et montre les messages. Plus de `NavController` ni de `Context` capturé par un traitement de fond. `rememberStartSession(viewModel, openOnStarted)` garde la demande d'autorisation des notifications.
- CA4 : une seule fabrique `appViewModelFactory(container)` (`FuelApp.kt`), utilisée par `MainActivity` (`by viewModels`) et par la valeur par défaut de `FuelApp` : même instance (magasin de l'activité), une seule construction.
- CA5 : aucun texte, écran, comportement de retour ni d'onglet modifié.

**Comment tester**
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.ui.*"` (dont `ui.navigation.StartSessionRecreationTest` et `RoutesTest`), puis la suite complète.
- Suite complète (`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug`) : tout vert sauf `OfflineJourneyTest` (1 échec sur 2 000 tests), **qui échoue à l'identique sur `origin/develop` (07a76f6)** sans ce ticket (attente de « weather_error_network » après « Récupérer la météo », écran appelé directement, sans navigation) : à ouvrir en bug, hors périmètre.
- Sur téléphone : les 4 onglets et leurs piles, « + » (séance, produit), parcours séance → ravito → horaires → « Démarrer » → séance en cours (**tourner le téléphone pendant le démarrage** : la séance en cours s'ouvre), croix « Fermer » depuis Historique/Réglages, fiche depuis l'historique et depuis une vignette Intervals.icu terminée, ressenti en fin de séance, éditeur de produit, réglages : comportement identique.

**Tests ajoutés**
- `ui/navigation/StartSessionRecreationTest` (4) : activité recréée pendant le démarrage ⇒ la **nouvelle** coque ouvre la séance en cours (accueil dessous) ; issue arrivée quand aucune coque n'est affichée ⇒ elle attend la nouvelle ; autre séance en cours ⇒ message puis ouverture ; événement consommé une seule fois.
- `ui/navigation/RoutesTest` (4) : aller-retour des arguments (facultatifs absents, sport, type de produit, id Intervals.icu avec `/`, espace, `?`, `&`, accent), chemins identiques aux anciens, correspondance issue du démarrage → événement.

**Tests modifiés (sans retrait ni assertion changée)**
- `CloseFlowTest`, `CloseFlowPathsTest` : écrans racines déclarés en routes typées (`composable<Routes.Home>`…) ; `CloseFlowPathsTest` appelle désormais le vrai `openTab` (devenu `internal`) au lieu de sa copie.
- `StartSessionFailureTest` : passe par `StartSessionViewModel` + `StartSessionEvents` (nouvelle API de `rememberStartSession`).
- `PopIfCurrentTest` : import.

**Hypothèses / à signaler**
- Graphes, routes et démarrage dans `app.fuel.ui.navigation` (pas dans `feature/`) : la navigation entre fonctionnalités reste dans la coque, aucun écran ni ViewModel de `feature/` touché.
- `docs/architecture.md` (arbre §2, ligne `ui/FuelApp.kt`) à compléter par l'architecte : `ui/navigation/` (routes typées, un graphe par fonctionnalité, démarrage de séance par événement).
- Conflit attendu avec 091 dans `FuelApp.kt` : la fabrique de `NewSessionViewModel` vit maintenant dans `ui/navigation/SessionGraph.kt` (bloc identique) ; reporter la modification de 091 à cet endroit.
- `TopLevelDestination.titleRes` n'est lu nulle part (déjà le cas avant) : laissé tel quel.

## Revue + QA (03/12/2026)
Détail : `docs/tests.md` §92 (Q-092-1 à 12). Tests ajoutés : `ui/navigation/Navigation092QaTest` (mort du processus par `Parcel`, démarrage sur la vraie coque, CA4).

- CA1 : OK (un graphe par fonctionnalité, coque de 160 lignes). Graphes dans `ui/navigation` : d'accord (la navigation entre fonctionnalités reste dans la coque) ; `docs/architecture.md` §4 complété.
- CA2 : OK. `@SerialName` = anciens chemins et noms d'arguments ; aucune clé des `SavedStateHandle` touchée ; les 4 chemins changés n'ont aucun effet (aucun lien profond, notifications sans route). Pile restaurée à l'identique après passage par un `Parcel` (mort du processus).
- CA3 : **KO — BUG-184**. Plus aucun `NavController` ni `Context` capturé, événement non rejoué ; mais sur la vraie coque, une recréation de l'activité pendant le démarrage fait **planter** l'appli (`You must call setGraph() before calling getGraph()`) : `StartSessionEvents` est lu avant que le `NavHost`, composé dans le `Scaffold`, ait son graphe. Le test du développeur ne le voit pas (coque sans `Scaffold`). Correctif probable d'une ligne (appeler `StartSessionEvents` après le `NavHost`, essayé en QA puis retiré) ; retirer ensuite le `@Ignore` du test.
- CA4 : OK (même instance vérifiée par test).
- CA5 : OK hors BUG-184 (aucun texte ni écran changé, tests de navigation verts).

**Verdict : à reprendre** (BUG-184 seul, majeur : plantage introduit par le ticket). Le reste peut partir tel quel.

À vérifier sur le téléphone après correction : rotation pendant « Démarrer la séance », parcours complets, notification qui rouvre l'appli, mort du processus réelle sur la nouvelle séance et l'éditeur de produit.
