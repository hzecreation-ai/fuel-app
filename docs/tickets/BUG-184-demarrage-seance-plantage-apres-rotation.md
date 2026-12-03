# BUG-184 — Plantage si l'activité est recréée pendant le démarrage d'une séance (ticket 092)

- **Statut** : ouvert — trouvé à la revue + QA du ticket 092 (03/12/2026), branche `feature/092-decouper-la-navigation` (29f5023)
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
