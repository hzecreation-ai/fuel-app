# BUG-184 — Plantage si l'activité est recréée pendant le démarrage d'une séance (ticket 092)

- **Statut** : corrigé, revue + QA validées avec réserve (BUG-192, mineur) le 03/12/2026 — trouvé à la revue + QA du ticket 092 (03/12/2026), branche `feature/092-decouper-la-navigation` (29f5023)
- **Gravité** : majeure (plantage de l'appli ; cas rare : rotation, changement de thème ou pliage pendant le démarrage). Régression du 092 : avant, dans le même cas, la séance démarrait mais l'écran restait sur place (navigation perdue, sans plantage).
- **Lié à** : 092 (CA3), 015, 044, ADR 007

## Étapes
1. Une séance prévue avec ravito et horaires ; écran « Horaires », « Démarrer la séance ».
2. Tourner le téléphone (ou changer le thème) avant la fin du démarrage (écriture en base, rappels).

Reproduit par test sur la **vraie** coque : `app/src/test/kotlin/app/fuel/ui/navigation/Navigation092QaTest.kt`, « real shell - activity recreated while the session starts, the new shell opens the live session » (`@Ignore("BUG-184 …")`, retirer l'annotation pour le voir échouer ; 2 passages sur 2).

## Attendu
La nouvelle coque ouvre la séance en cours (accueil dessous), comme le promet le CA3.

## Obtenu
```
java.lang.IllegalStateException: You must call setGraph() before calling getGraph()
  at androidx.navigation.NavController.navigate(NavController.android.kt:1018)
  at app.fuel.ui.navigation.StartSessionKt$StartSessionEvents$1$1$1.emit(StartSession.kt:107)
  at kotlinx.coroutines.flow.ChannelAsFlow.collect(Channels.kt:130)
```
L'exception part d'un `LaunchedEffect` de la composition : elle n'est pas rattrapée par le gestionnaire de `appScope` et fait planter l'appli.

## Cause
Dans `MainScaffold` (`ui/FuelApp.kt`), `StartSessionEvents(startSession, navController)` est appelé **avant** le `Scaffold`. Le `NavHost` est dans le contenu du `Scaffold`, composé plus tard (sous-composition, à la mise en page). Après une recréation, l'événement attend déjà dans le canal : le `LaunchedEffect` le lit dès son lancement, avant que le `NavHost` ait donné son graphe au nouveau `NavController`. Le test du développeur (`StartSessionRecreationTest`) ne le voit pas : sa coque minimale n'a pas de `Scaffold`, le `NavHost` y est composé dans la même passe que l'effet.

## Piste (pour le développeur)
Appeler `StartSessionEvents(...)` **après** le `NavHost`, dans la même `Box` (essai fait en QA, modification retirée ensuite : le test ci-dessus, `StartSessionRecreationTest` et `StartSessionFailureTest` passent). Autre possibilité : attendre la première entrée de la pile (`navController.currentBackStackEntryFlow.first()`) avant de lire les événements.

À vérifier avec le correctif : un événement reçu du canal puis annulé avant d'être traité (coque détruite entre la reprise et l'exécution du collecteur) est perdu (`Channel` sans `onUndeliveredElement`). Fenêtre très courte, non reproduite ; la conséquence serait le comportement d'avant le 092 (séance démarrée, écran resté sur place).

## Réalisation (03/12/2026, branche `fix/BUG-184-demarrage-rotation`, partie de `integration/vague3` f628aad)

### Fait
- **Cause corrigée** (`ui/FuelApp.kt`) : `StartSessionEvents(startSession, navController)` est appelé **après** le `NavHost`, dans la même `Box` du contenu du `Scaffold` (même composition). Le `NavHost` donne son graphe au `NavController` pendant la composition, avant le lancement de l'effet : un événement déjà en attente après une recréation est lu avec un graphe en place. KDoc de `StartSessionEvents` mise à jour (« après son `NavHost`, dans la même composition »).
- **Risque secondaire traité** (`ui/navigation/StartSession.kt`) : le `Channel` est remplacé par une liste d'événements en attente (`StateFlow<List<StartSessionEvent>>`) **acquittée** par la coque (`consume(event)`) juste après son traitement, sans suspension entre les deux. Un événement lu puis abandonné (coque détruite entre la lecture et le traitement) reste en attente pour la coque suivante ; un événement acquitté n'est jamais relu (CA3 du 092 : pas de rejeu). La coque traite un événement à la fois (le premier de la liste) ; l'acquittement retire la première occurrence seulement, si bien que deux échecs successifs donnent bien deux messages. `onCleared` (fermeture du canal) n'a plus lieu d'être.
- Aucun texte ni écran changé ; navigation identique (`popUpTo(Routes.Home)`, message « autre séance en cours », message d'échec).

### Tests
- `Navigation092QaTest` « real shell - activity recreated while the session starts, the new shell opens the live session » : `@Ignore("BUG-184 …")` retiré, **vert**. Contre-épreuve : sans le déplacement de l'appel (acquittement seul), il échoue toujours avec `You must call setGraph() before calling getGraph()` (2 passages sur 2, `--rerun`) : il garde bien la cause.
- Nouveau `app/src/test/kotlin/app/fuel/ui/navigation/StartSessionViewModelTest.kt` (JVM pur, 4 tests) : événement lu mais non acquitté toujours en attente ; acquitté jamais relu ; ordre conservé et acquittement d'une seule occurrence ; démarrage sans navigation (ticket 040) sans événement.
- `StartSessionRecreationTest` (4) et `StartSessionFailureTest` (2) : verts, inchangés (leur coque minimale appelle `StartSessionEvents` avant le `NavHost` dans la même composition, ce qui reste correct).
- Vérification complète : `spotlessCheck`, `:app:lintDebug`, `:data`, `:engine`, `:network`, `:app:assembleDebug` verts. `:app:testDebugUnitTest` : 2064 tests, 3 échecs **déjà présents sur la base f628aad** (rejoués à l'identique sur un worktree de la base) et hors périmètre : `AccessibilityAuditTest` (thèmes clair et sombre, bouton « Voir le plan » introuvable pour Ravito et Horaires) et `CloseFlowNavTest` (CA2, attente dépassée). À signaler au chef de projet.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests 'app.fuel.ui.navigation.*' --tests 'app.fuel.ui.StartSessionFailureTest'`.
- Sur le téléphone : séance prévue avec ravito et horaires, « Démarrer la séance » puis tourner le téléphone (ou changer de thème) aussitôt : la séance en cours s'ouvre, accueil dessous, sans plantage ; nouvelle rotation sur la séance en cours : pas de réouverture.

### Hypothèses
- Fenêtre de perte de l'ancien canal non reproduite (comme en QA) : le correctif repose sur le raisonnement (lecture d'un état au lieu d'une réception destructive), couvert par les tests JVM de l'acquittement.
- Un événement dont le traitement lève une exception n'est pas acquitté ; l'exception fait de toute façon planter l'appli (comportement inchangé).

## Revue + QA (03/12/2026)
Commit revu : `7748717` (sur `integration/vague3` f628aad). Détail : `docs/tests.md` §96.

**Verdict : validé avec réserve.** Le plantage ne se reproduit plus sur la vraie coque ; la contre-épreuve (appel remis avant le `Scaffold`) le refait apparaître (`setGraph()`). L'acquittement fait ce qu'il promet : rien de perdu à la recréation, rien de rejoué après (deux échecs l'un après l'autre = deux messages, aucun après une rotation). Aucun changement visible (accueil, horaires, échec, autre séance en cours : tests verts). ADR 007 respectée ; suppression d'`onCleared` justifiée ; pas de fuite.

Réserve : **BUG-192** (mineur) — un événement **égal** au précédent, arrivé pendant son traitement (deux échecs quasi simultanés), reste en attente : un `StateFlow` ne réémet pas une liste égale à la dernière lue. Il est joué plus tard, hors contexte (après une rotation par exemple). Reproduit sur le vrai `StartSessionEvents` (`StartSessionBug184QaTest`, `@Ignore`). Correction simple proposée (identifiant unique par événement) ; non bloquant pour l'intégration, à décider.

Mort du processus ou retour qui ferme l'activité pendant le démarrage : l'événement disparaît avec le ViewModel, comme avant (canal) ; la séance est démarrée en base, l'accueil propose « Reprendre ».

Tests ajoutés : `app/src/test/kotlin/app/fuel/ui/navigation/StartSessionShellBug184QaTest.kt` (vraie coque : démarrage puis retour et recréation sans réouverture ; deux échecs = deux messages), `StartSessionBug184QaTest.kt` (événement différent pendant le traitement : traité ; événement égal : BUG-192).

Les 3 échecs signalés (`AccessibilityAuditTest` clair/sombre, `CloseFlowNavTest` CA2) échouent à l'identique sur la base f628aad (vérifié à 14 h 17 locale) : sans lien, relèvent de BUG-186 / ticket 100.

Suite complète : `spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : tout vert sauf ces 3 échecs de `:app` (14 h 22 locale : app 2 068 tests, 3 échecs, 154 ignorés dont BUG-192 ; data 174 ; engine 478 ; network 109).

À vérifier sur le téléphone : « Démarrer la séance » des horaires puis rotation ou changement de thème aussitôt ⇒ séance en cours, accueil dessous, sans plantage ; nouvelle rotation ⇒ pas de réouverture.
