# BUG-065 — Démarrage d'une séance en échec partiel : séance « en cours » sans service ni rappels, message « échec »

- **Statut** : corrigé (ticket 044, 30/11/2026), branche `feature/044-filet-securite`
- **Gravité** : moyenne (rare : il faut une exception après l'écriture en base ; mais touche R4 pendant l'effort)
- **Lié à** : ticket 044 (CA8, ADR 007 §6), ticket 015 (`LiveSessionController.start`), ADR 003

## Étapes (reproduites par un test sonde, retiré ensuite)
1. `LiveSessionController` avec des `LiveEffects` dont le premier `syncService` lève `IllegalStateException` (exemple réel : démarrage du service de premier plan refusé, `SecurityException` d'`AlarmManager` dans `scheduleUpcoming`).
2. `controller.start(id)` sur une séance « prévue » : l'exception remonte.
3. Lire le statut de la séance, puis rappeler `controller.start(id)` (deuxième appui sur « Démarrer »).

## Attendu
CA8 du ticket 044 : après un échec, la séance **reste « prévue »** et un nouvel appui relance un démarrage complet. Ou, si l'écriture a eu lieu, l'appli termine le démarrage (rappels et service).

## Obtenu
```
QA statut après échec = RUNNING
QA second start = Started ; service publié = false ; appels syncService = 1
java.lang.AssertionError: expected:<PLANNED> but was:<RUNNING>
```
- `start` écrit `RUNNING` (`LiveSessionController.kt:155`) puis appelle `device.mark`, `scheduleUpcoming`, `publish` (l. 156-159), sans compensation.
- Avec le ticket 044, `startOrNull` (`FuelApp.kt:949`) affiche « live_start_failed » : l'utilisateur croit que rien n'a démarré alors que la séance est « en cours » en base.
- Au deuxième appui, `start` voit la séance active et renvoie `Started` (l. 142) **sans** reprogrammer : l'appli ouvre l'écran « Séance en cours », mais ni service ni notification ; selon l'endroit de l'échec, aucune alarme. Rien ne se rattrape avant une prochaine ouverture « à froid » (`MainActivity`, `open-reschedule`).
- Avant 044, l'exception tuait le processus, et la réouverture reprogrammait la séance : le filet de sécurité rend ce cas silencieux.

## Correction proposée (au choix du développeur / de l'architecte)
- Dans `LiveSessionController.start`, en cas d'échec après `sessions.update`, remettre la séance à `PLANNED` (et `device.clear()`, annuler les alarmes posées) avant de relancer ; ou
- dans le chemin d'échec de `rememberStartSession`, lancer `liveSession.reschedule()` (nommé), et/ou faire reprogrammer par `start` quand la séance active est la même (`active.id == sessionId`).
- Ajouter le test ci-dessus (contrôleur dont `syncService` ou `scheduleUpcoming` échoue une fois) aux tests du contrôleur.

## Correction (ticket 044, 30/11/2026)
Première option retenue. `LiveSessionController.start` défait un démarrage interrompu **sous le même verrou** (`undoStart`) : toute exception après l'écriture `RUNNING` (`device.mark`, `load`, `scheduleUpcoming`, `publish` / `syncService`), annulation comprise, entraîne les étapes suivantes :
- la séance est remise telle qu'avant (statut `PLANNED`, sans `startedAt` ni réglages figés) ;
- le marqueur `live_session` est effacé ;
- les alarmes sont annulées (clés du plan chargé et une par prise) ;
- l'état publié est vidé et le service est arrêté (`syncService(null)`).

Ensuite, l'exception est relancée. `startOrNull` affiche alors « live_start_failed », et cette fois c'est exact : rien n'a démarré. Chaque étape est tentée même si une autre échoue (échecs rattachés en `suppressed`), hors annulation (`NonCancellable`). Le cas « plan introuvable » après l'écriture (`load` nul) est défait de la même façon et renvoie `NotStartable`.

Test : `LiveSessionControllerTest` › « BUG-065 - a start failing after RUNNING is undone, the next start really starts ». Le premier `syncService` lève ; ensuite la séance est `PLANNED` et `startedAt` est inchangé, sans marqueur, sans alarme, sans état publié et avec le service arrêté. Le second `start` renvoie `Started` : séance `RUNNING`, marqueur posé, service publié, 3 alarmes programmées.
