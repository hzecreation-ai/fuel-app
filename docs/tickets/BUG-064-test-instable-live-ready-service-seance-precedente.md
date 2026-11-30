# BUG-064 — Test instable `LiveReadyQaTest` : service lancé par le test précédent

- **Statut** : ouvert (30/11/2026, QA du ticket 044)
- **Gravité** : mineure (tests seulement, aucun effet dans l'appli) ; gêne la CI
- **Lié à** : ticket 040 (QA du mode « prête »), BUG-036 et BUG-053 (tests instables), ticket 044 (tests stricts)

## Étapes
1. Worktree de revue du ticket 044 (HEAD 38c0029, `develop` intégré).
2. `./gradlew :app:testDebugUnitTest --rerun-tasks` (suite complète, 802 tests).

## Attendu
Suite verte.

## Obtenu
1 échec sur 802 (1 fois sur 2 passes complètes) :
```
LiveReadyQaTest > rotation on the ready screen - still ready, nothing started, start still works FAILED
java.lang.AssertionError: service lancé avant « Démarrer » expected null, but was:<Intent { cmp=app.fuel/.reminders.LiveSessionService }>
    at app.fuel.feature.home.LiveReadyQaTest.assertNothingStarted(LiveReadyQaTest.kt:94)
    at app.fuel.feature.home.LiveReadyQaTest.rotation on the ready screen ...(LiveReadyQaTest.kt:129)
```
La classe seule passe 4 fois sur 4 (`--tests "app.fuel.feature.home.LiveReadyQaTest" --rerun-tasks`).

## Analyse
Ordre d'exécution : `ready screen…`, `process death…`, puis `rotation…`. Le test précédent se termine juste après `pressStart` (statut `RUNNING` lu en base). Or `LiveSessionController.start` écrit `RUNNING` **avant** `scheduleUpcoming` puis `publish` → `syncService`. Ce dernier appel, encore en cours dans l'`appScope` de l'ancienne appli, arrive après la remise à zéro de Robolectric et s'enregistre dans le test suivant (`peekNextStartedService` partagé). Course préexistante (040), révélée sous charge ; le code du ticket 044 n'est pas en cause.

## Correction proposée
Dans `LiveReadyQaTest`, attendre la fin du démarrage avant de terminer un test (`waitUntil { shadowOf(app).peekNextStartedService() != null }` ou attente du `live` du contrôleur non nul) ; ou vider `peekNextStartedService` / `getNextStartedService` en début de `assertNothingStarted`.
