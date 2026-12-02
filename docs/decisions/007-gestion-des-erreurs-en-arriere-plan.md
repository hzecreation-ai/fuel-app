# ADR 007 — Gestion des erreurs des traitements de fond

- **Statut** : **accepté** (30/11/2026, choix du porteur sur les points P1 à P3 du ticket 044, voir « Choix du porteur » ci-dessous)
- **Besoins** : R4 (rappels fiables pendant l'effort), ENF-3 (aucun crash reporting tiers), ADR 001 (DI manuelle, `AppContainer`), ADR 003 (rappels).
- **Ticket** : 044 (filet de sécurité des traitements de fond). Constat à l'origine : revue de BUG-053.

## Contexte
`AppContainer.appScope` (`AppContainer.kt:37`) est `CoroutineScope(SupervisorJob() + Dispatchers.Default)`, **sans `CoroutineExceptionHandler`**. Il porte les traitements qui ne dépendent pas d'un écran : ménage au démarrage du processus, reprogrammation des rappels, minuterie du service « Séance en cours », récepteurs d'alarmes et d'actions de notification (`goAsync`), démarrage d'une séance.

Une exception non rattrapée dans un `launch` racine part vers le gestionnaire d'exceptions non rattrapées du thread. Sur Android, ce gestionnaire **tue le processus** : l'appli plante. Le `SupervisorJob` évite seulement d'annuler les coroutines sœurs. Le processus disparaît quand même.

Une même exception imprévue peut avoir plusieurs causes : `SQLiteException` (disque plein, base verrouillée), limite de 500 alarmes, `SecurityException` d'un service système, bug de régression. Pendant une séance, elle tue le service de premier plan et la notification « Séance en cours ». Les alarmes déjà programmées survivent, mais l'état publié et la minuterie du mode dégradé sont perdus jusqu'à la prochaine ouverture. **Un plantage pendant l'effort est critique (R4).**

Documentation vérifiée le 30/11/2026 :
- Kotlin, *Coroutine exceptions handling* (kotlinlang.org/docs/exception-handling.html) :
  - le `CoroutineExceptionHandler` n'est appelé que pour les exceptions **non rattrapées** des coroutines racines ;
  - en supervision, les enfants directs utilisent le gestionnaire présent dans leur contexte, comme des racines. Un gestionnaire placé dans le contexte de `appScope` est hérité par chaque `appScope.launch` ;
  - `async` ignore le gestionnaire (l'erreur reste dans le `Deferred`) ;
  - les `CancellationException` sont ignorées par tous les gestionnaires ;
  - on ne peut pas « reprendre » dans le gestionnaire : la coroutine est déjà terminée.
- Android, `BroadcastReceiver.goAsync()` (developer.android.com) : `PendingResult.finish()` **doit** être appelé une fois le traitement terminé. Le délai de 10 s avant ANR (plus long pour une diffusion qui n'est pas au premier plan) court jusqu'à `finish()`.

## Options
1. **Statu quo** (try/catch au cas par cas) : seul `runAsync` des récepteurs est protégé, et seulement contre `RuntimeException`. Rejeté : chaque nouveau `appScope.launch` est un plantage potentiel, et rien n'oblige à y penser.
2. **`runCatching` autour de chaque traitement** : verbeux. Mal utilisé dans du code `suspend`, il avale la `CancellationException`. Il ne protège pas les lancements oubliés. Rejeté comme règle générale, gardé pour les cas où l'erreur appelle une réponse précise à l'utilisateur.
3. **Gestionnaire commun dans le contexte de `appScope`**, avec journalisation locale, nom de coroutine obligatoire et quelques `try/catch` ciblés là où l'utilisateur attend un retour. **Retenu.**
4. Service externe de rapport de plantage (Crashlytics, Sentry…). Rejeté : ENF-3 et vie privée. À rediscuter seulement à la demande du porteur.
5. `Thread.setDefaultUncaughtExceptionHandler` global qui avale tout. Rejeté : masquerait aussi les bugs du thread principal (UI) et laisserait l'appli dans un état incohérent.

## Décision
1. **Un seul point d'entrée pour le fond** : `appScope`, construit avec `SupervisorJob() + Dispatchers.Default + CoroutineName("app") + gestionnaire commun`. Interdits dans `src/main` : `GlobalScope`, tout autre `CoroutineScope(...)` hors `AppContainer`, `async` sur `appScope` (l'erreur échapperait au gestionnaire).
2. **Gestionnaire commun** (`BackgroundErrors`, package `app.fuel`) :
   - il journalise en local avec `Log.e` (tag `FuelBackground`) le nom de la coroutine (`CoroutineName`), la classe de l'exception et la pile **nettoyée** : classes et cadres, sans aucun message d'exception (BUG-066) ;
   - il ne journalise jamais de données personnelles : pas de clé, pas de coordonnées, pas de contenu de séance. Un identifiant technique (id de séance) est toléré ;
   - il **ne lève jamais d'exception lui-même** : tout son corps est protégé, sinon il ferait planter l'appli à son tour ;
   - le signalement est injectable (`reporter`). Les tests unitaires utilisent un signalement **strict** qui fait échouer le test sur toute erreur de fond inattendue, pour qu'aucun bug ne soit masqué en CI.
3. **Debug et release** (P1, retenu par le porteur) :
   - release : journalisation seule, l'appli continue ;
   - debug : journalisation **et** signal visible non bloquant (toast court « Erreur en arrière-plan : <nom> », posté sur le thread principal), **sans plantage**, car le porteur utilise les builds debug installés sur son téléphone pendant de vraies sorties.
4. **Chaque `appScope.launch` porte un `CoroutineName`** explicite (`poc-cleanup`, `open-reschedule`, `service-tick`, `service-restart`, `receiver-alarm`, `receiver-action`, `receiver-boot`, `start-session`).
5. **Récepteurs (`goAsync`)** : `goAsync()` n'est appelé **que** dans `runAsync` (`ReminderReceivers.kt`). `PendingResult.finish()` y est appelé dans un `finally`, une seule fois, pour **toute** issue : succès, exception, `Error`, annulation. Pas de `catch (RuntimeException)` local, qui avale aussi la `CancellationException` : l'erreur remonte au gestionnaire commun **après** `finish()`. Le travail dans un récepteur reste court (pas de réseau).
6. **`try/catch` ciblé** seulement quand l'utilisateur attend une réponse. C'est le cas du démarrage d'une séance : en cas d'échec, l'appli affiche le message existant `live_start_failed`, sans plantage ni navigation. Dans du code `suspend`, on rattrape `Exception` en **relançant** `CancellationException`, jamais avec un `runCatching` nu.
7. **Garde-fou automatique** : un test « d'architecture » parcourt `app/src/main` et échoue s'il trouve `GlobalScope`, un `CoroutineScope(` hors `AppContainer.kt`, un `goAsync()` hors `runAsync`, ou un `appScope.launch` sans `CoroutineName`.
8. Hors du périmètre : `viewModelScope`, liées à l'écran (≈ 60 lancements), et `rememberCoroutineScope` (UI). Exception retenue (P2) : les 5 actions de la séance en cours (`LiveSessionViewModel` : Pris / Sauté, Annuler, Pause, Reprendre, Terminer) reçoivent le même gestionnaire (`AppContainer.backgroundErrors`), car elles s'exécutent pendant l'effort.

## Conséquences
- \+ Une erreur imprévue dans le fond ne tue plus le processus, donc plus de perte du service « Séance en cours » ni de la minuterie du mode dégradé.
- \+ Une règle simple et vérifiée automatiquement pour le code futur, et des journaux nommés pour diagnostiquer avec `adb logcat` sans aucun service externe.
- \+ Les bugs restent visibles en debug (toast) et cassent la CI (signalement strict dans les tests).
- − Un traitement en échec est abandonné : par exemple, une reprogrammation ratée n'est retentée qu'à la prochaine occasion (alarme suivante, ouverture de l'appli, redémarrage). L'effet est acceptable : les alarmes déjà programmées restent la source de vérité (ADR 003).
- − En release, une erreur silencieuse n'est connue que si quelqu'un lit `logcat`. Un journal local consultable dans l'appli est reporté en V2 (P3), sans envoi.
- − Le délai de 10 s des récepteurs n'est pas borné par un `withTimeout` : couper un traitement en cours sous le verrou du contrôleur serait plus risqué que le dépasser. Ce point reste un risque connu, à revoir si un ANR est observé.

## Choix du porteur (30/11/2026)
- **P1, version de développement** : une erreur de fond inattendue affiche un message court et l'appli continue, sans plantage (les builds de développement servent en vraies sorties). Release : journal local seul.
- **P2, boutons de la séance en cours** : le filet couvre aussi les 5 actions de `LiveSessionViewModel` (Pris, Annuler, Pause, Reprendre, Terminer).
- **P3, journal local consultable dans Réglages** : reporté en V2, hors du ticket 044.

## Mise en œuvre (ticket 044)
- `app/src/main/kotlin/app/fuel/BackgroundErrors.kt` : `BackgroundErrorReporter`, `BackgroundErrors` (gestionnaire, message du journal, signalement debug/release), `launchUntilFinished` (cœur de `runAsync`).
- `AppContainer.appScopeOf(...)` construit la portée ; `AppContainer.backgroundErrors` est partagé avec `LiveSessionViewModel`.
- Noms des récepteurs, plus fins que `receiver-action` : `receiver-alarm`, `receiver-taken`, `receiver-skipped`, `receiver-pause`, `receiver-resume`, `receiver-boot`. Actions de la séance en cours : `live-decide`, `live-undo`, `live-pause`, `live-resume`, `live-stop`. Un lancement sans nom hérite du nom `app` de la portée.
- Tests : `StrictFuelApplication` (appli de tous les tests Robolectric, via `src/test/resources/robolectric.properties`) retient chaque erreur de fond et fait échouer le test en fin d'exécution (`TestLifecycleApplication.afterTest`). Garde-fou : `BackgroundScopeGuardTest`.
- Corrections après revue (30/11/2026) :
  - BUG-066 : pile journalisée sans message (`BackgroundErrors.cleanTrace`), et l'exception n'est plus passée à `Log` ;
  - BUG-065 : `LiveSessionController.start` défait un démarrage interrompu sous son verrou ;
  - garde-fou : il lit les chaînes (un `//` ou un début de commentaire de bloc n'y masque plus le code) et interdit `MainScope()`.

## Complément (ticket 088, 02/12/2026)
- Décision 6 outillée : `runSuspendCatching` (`app/src/main/kotlin/app/fuel/SuspendCatching.kt`) remplace `runCatching` autour d'un appel `suspend` (il relance `CancellationException` et ne rattrape que les `Exception`).
- Garde-fou étendu (`BackgroundScopeGuardTest`, `SuspendCatchingRules`) : échec si un bloc `runCatching { … }` de `app/src/main` appelle une fonction déclarée `suspend` dans `:app`, `:data` ou `:network`, ou une fonction courante de kotlinx.coroutines (`first`, `delay`, `withContext`…), de Compose ou de Room (`bringIntoView`, défilement, `withTransaction`), avec parenthèses ou lambda finale (ajout de la revue QA). Détection textuelle par nom : un homonyme non `suspend` est signalé aussi ; l'appel d'un paramètre lambda `suspend` ou d'une fonction `suspend` d'une autre bibliothèque n'est pas vu.
- Les erreurs de base attendues sont traduites par le dépôt : `SessionRepository.saveFeedback` renvoie `SessionUpdateResult.NOT_FOUND` quand la séance a été supprimée entre-temps (clé étrangère), au lieu de laisser `SQLiteConstraintException` remonter au ViewModel.
