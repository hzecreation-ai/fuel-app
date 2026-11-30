# Ticket 044 — Filet de sécurité des traitements de fond

- **Statut** : en revue (30/11/2026 ; décisions du porteur P1 à P3 appliquées)
- **Taille** : S (1 fichier nouveau, 6 lancements dans 5 fichiers, 4 à 5 tests ; aucune dépendance ni permission nouvelle)
- **Branche** : `feature/044-filet-securite`
- **Réf.** : ADR 007, ADR 003 (rappels), ADR 001 (`AppContainer`), R4, ENF-3
- **Dépendances** :
  - BUG-053 mergé dans `develop` d'abord. Le ménage du PoC est encore lancé sans protection sur `develop` (`FuelApplication.kt:17`). Ce ticket le reprend en lui donnant un nom ; il ne refait pas la correction.
  - Ticket 040 (démarrage d'une séance, `rememberStartSession`) : si 040 est en cours, livrer 044 **après** lui et rebaser, car les deux touchent `FuelApp.kt:877-917`.
  - Aucune dépendance fonctionnelle à un autre ticket.

## Objectif
Aucune exception imprévue dans un traitement de fond (portée `appScope`, récepteurs, service) ne doit faire planter l'appli, **surtout pendant une séance**. Les erreurs restent visibles pour le développement (journal local, signal en debug, tests stricts), sans service externe de rapport de plantage.

## Constat (revue de BUG-053, 30/11/2026 ; code lu sur `develop` @ 337c657)
`appScope` = `CoroutineScope(SupervisorJob() + Dispatchers.Default)` **sans `CoroutineExceptionHandler`** (`AppContainer.kt:37`). Une exception non rattrapée dans un `appScope.launch` tue le processus.

### Inventaire
| # | Lieu | Traitement | Protection actuelle | Quand | Risque |
|---|---|---|---|---|---|
| 1 | `FuelApplication.kt:17` | `removePocLeftovers()` (fichiers) | aucune sur `develop` (corrigée par BUG-053) | **à chaque démarrage du processus**, y compris quand une alarme réveille l'appli pendant l'effort | **élevé**, critique si l'erreur se répète à chaque alarme |
| 2 | `MainActivity.kt:33` | `liveSession.reschedule()` (Room, AlarmManager, notifications, service) | aucune | chaque ouverture de l'appli, donc aussi en pleine séance | **critique** pendant une séance |
| 3 | `LiveSessionService.kt:32` | minuterie `controller.fireDue()` toutes les 15 s (mode dégradé, sans alarme exacte) | aucune | **pendant l'effort**, en boucle | **critique** : une erreur persistante relance le plantage toutes les 15 s, après chaque redémarrage `START_STICKY` |
| 4 | `LiveSessionService.kt:49` | `controller.reschedule()` après relance `START_STICKY` | aucune | **pendant l'effort** (nouveau processus) | **critique** |
| 5 | `ReminderReceivers.kt:16-28` (`runAsync`, `goAsync()` l. 17, `appScope.launch` l. 19) utilisé par `AlarmReceiver` l. 39, `NotificationActionReceiver` l. 60, 64, 66, `BootReceiver` l. 90 | `onAlarm`, `decide`, `pause`, `resume`, `reschedule` | `catch (RuntimeException)` + `finally { pending.finish() }` | **pendant l'effort** (rappels, « Pris », « Sauté », « Pause ») et au redémarrage | **faible** (résiduel) : une `Error` (`OutOfMemoryError`, `ExceptionInInitializerError`…) passe encore et fait planter ; le `catch` avale aussi la `CancellationException`. `finish()` est bien appelé dans tous les cas |
| 6 | `FuelApp.kt:885` (`rememberStartSession`) | `liveSession.start(id)` puis navigation sur `Dispatchers.Main` | aucune | au départ de la séance | **élevé** : plantage au moment de partir, ou rien ne se passe sans message. La navigation peut aussi viser un `NavController` d'une activité détruite entre-temps |
| 7 | `ReminderReceivers.kt:34` (`AlarmReceiver`, `ACTION_TEST`) | `showTest()` synchrone, hors coroutine | aucune | rappel de test « dans 1 min » | faible (hors séance) ; hors périmètre |

Recherches négatives :
- `GlobalScope` : aucune occurrence.
- `CoroutineScope(` dans `src/main` : uniquement `AppContainer.kt:37`. Les autres sont dans les tests : `ViewModelTracker.kt:26`, `ProfileRepositoryTest.kt:165`, `SecretStore*Test.kt`.
- Aucun `async` sur `appScope` ; aucun `CoroutineExceptionHandler` ni `setDefaultUncaughtExceptionHandler` dans le code.

Hors périmètre : les `viewModelScope.launch` (≈ 60, liées à l'écran) et les `rememberCoroutineScope` (UI). Ils ont la même faiblesse, mais l'erreur survient alors pendant une action de l'utilisateur à l'écran. **Cas particulier** : `LiveSessionViewModel.kt:75, 83, 91, 95, 100` (`decide`, `undo`, `pause`, `resume`, `stop`) s'exécutent pendant l'effort. Voir P2.

## Décision proposée (ADR 007)
1. `appScope` = `SupervisorJob() + Dispatchers.Default + CoroutineName("app") + BackgroundErrors.handler`. Le gestionnaire est hérité par chaque `appScope.launch` (doc Kotlin, supervision).
2. `BackgroundErrors` (nouveau, `app/src/main/kotlin/app/fuel/BackgroundErrors.kt`) :
   - il journalise `Log.e("FuelBackground", …)` avec le nom de la coroutine et la pile ;
   - il ne journalise aucune donnée personnelle ;
   - il ne lève jamais d'exception lui-même ;
   - son signalement est injectable pour les tests.
3. Comportement en release : journal seul. En debug : journal + toast court « Erreur en arrière-plan : <nom> » (texte de debug, non traduit, non affiché en release), **sans plantage** (P1).
4. `CoroutineName` explicite sur les 6 lancements : `poc-cleanup`, `open-reschedule`, `service-tick`, `service-restart`, `receiver-<action>`, `start-session`.
5. `runAsync` :
   - `goAsync()` reste uniquement ici ;
   - `finish()` est appelé dans un `finally`, une fois, quelle que soit l'issue ;
   - le `catch (RuntimeException)` est supprimé : l'erreur remonte au gestionnaire commun après `finish()` ;
   - pour être testable sans Android, le cœur reçoit une fonction `finish: () -> Unit`.
6. Démarrage d'une séance :
   - `try/catch (Exception)` ciblé autour de `liveSession.start()`, en relançant `CancellationException` ;
   - en cas d'échec : journal, puis toast `live_start_failed` (texte existant), sans navigation ni plantage ;
   - la navigation finale ne doit pas pouvoir faire planter l'appli. Si l'écran a été détruit, l'échec est journalisé par le gestionnaire.
7. Test d'architecture (garde-fou) sur `app/src/main` : il échoue s'il trouve `GlobalScope`, un `CoroutineScope(` hors `AppContainer.kt`, un `goAsync()` hors `runAsync`, ou un `appScope.launch` / `appScope.async` sans `CoroutineName`.
8. Paragraphe ajouté à `docs/architecture.md` §9 (rappels) ou §10, qui renvoie à l'ADR 007 et énonce la règle pour le code futur.
9. Pas de service externe de rapport de plantage (ENF-3), ni dépendance, permission ou envoi réseau nouveaux.

## Critères d'acceptation
- [x] **CA1 — Pas de plantage** : une exception (`RuntimeException` **et** `Error`, par exemple `IllegalStateException` et `AssertionError`) levée dans un `appScope.launch` est transmise au signalement, et le processus de test survit. `appScope` reste actif : un `launch` suivant s'exécute normalement (test unitaire sur un `appScope` construit avec un signalement enregistreur).
- [x] **CA2 — Annulation** : une `CancellationException` n'est **pas** signalée comme une erreur.
- [x] **CA3 — Journal** : le message journalisé contient le `CoroutineName` du traitement et la classe de l'exception. Aucune clé, coordonnée ou valeur nutritionnelle n'y figure (relecture et test sur le format du message).
- [x] **CA4 — Gestionnaire sûr** : si le signal de debug lui-même échoue (toast impossible), le gestionnaire ne lève rien (test).
- [x] **CA5 — Debug / release** : avec `debug = true`, le signal visible est déclenché ; avec `debug = false`, seul le journal l'est (test sur le signalement injecté).
- [x] **CA6 — Récepteurs** : `finish()` est appelé **exactement une fois** dans trois cas : traitement réussi, traitement qui lève une `RuntimeException`, traitement qui lève une `Error`. Dans les deux derniers cas, l'erreur arrive au signalement commun (test du cœur de `runAsync` avec un `finish` factice).
- [x] **CA7 — Minuterie du service** : si `fireDue()` lève une exception à un tick, le tick suivant s'exécute quand même et la séance continue (test avec un contrôleur dont la première exécution échoue, ou test du lancement nommé `service-tick`).
- [x] **CA8 — Démarrage d'une séance** : si `liveSession.start()` lève une exception, l'appli affiche le message `live_start_failed`, ne navigue pas, ne plante pas, et la séance reste « prévue » (test Robolectric, même style que `FuelAppTest`).
- [x] **CA9 — Garde-fou** : le test d'architecture passe sur le code livré et **échoue** sur un fichier d'exemple fautif (`GlobalScope.launch`, `appScope.launch {` sans nom, `goAsync()` hors `runAsync`).
- [x] **CA10 — Pas de masquage en CI** : les tests qui lancent du travail sur `appScope` (contrôleur, récepteurs, service, `FuelAppTest`) utilisent le signalement **strict**, qui fait échouer le test sur toute erreur de fond inattendue.
- [x] **CA11 — Vie privée** : aucune dépendance ni permission ajoutée (diff de `libs.versions.toml`, des `build.gradle.kts` et du manifeste), aucun envoi réseau. ENF-3 respectée.
- [x] **CA12 — Non-régression** : les tests existants des rappels (`LiveSessionController*Test`, `ReminderNotificationsQaTest`, `FuelAppTest`) restent verts. La suite `spotlessCheck lint test assembleDebug` est verte.
- [x] **CA13 — Doc** : `docs/architecture.md` a son paragraphe « Traitements de fond » qui renvoie à l'ADR 007. L'ADR passe à « accepté » avec les choix du porteur (P1 à P3).
- [ ] **CA14 — Vérification sur appareil** (QA, S25) : séance démarrée en mode dégradé (autorisation « Alarmes et rappels » retirée), rappels reçus, « Pris » depuis la notification, pause puis reprise. Pas de plantage, et `adb logcat -s FuelBackground` est vide.

## Points à faire trancher par le porteur
- **P1 — Debug** : en debug, faut-il un signal visible sans plantage (proposé, car les builds debug installés sur le S25 servent en vraies sorties) ou un plantage immédiat (« fail fast », plus strict mais risqué en sortie) ? En release, la journalisation seule est proposée.
- **P2 — Séance en cours à l'écran** : faut-il appliquer le même gestionnaire aux 5 actions de `LiveSessionViewModel` (Pris, Annuler, Pause, Reprendre, Terminer), qui s'exécutent pendant l'effort ? Proposé : **oui** (+ 1 test, la taille reste S). Les autres `viewModelScope` restent hors périmètre.
- **P3 — Journal local consultable** : plus tard (V2), un journal local des dernières erreurs, visible dans Réglages et jamais envoyé ? Proposé : **non** pour ce ticket. `adb logcat` suffit au développement.

## Notes pour le développeur
- Ne pas mettre de `withTimeout` dans `runAsync`. Couper un traitement sous le verrou du contrôleur est plus risqué que dépasser le délai de 10 s (ADR 007, conséquences).
- La reprogrammation qui échoue n'est pas retentée immédiatement. Les alarmes déjà programmées restent la source de vérité (ADR 003).
- Ne pas modifier le PoC ni la correction de BUG-053 au-delà du `CoroutineName`.

## Décisions du porteur (30/11/2026)
- **P1, version de développement** : une erreur de fond inattendue affiche un message court et l'appli continue, sans plantage. Les builds de développement servent en vraies sorties.
- **P2, boutons de la séance en cours** : le filet couvre aussi les 5 actions de la séance en cours (Pris, Annuler, Pause, Reprendre, Terminer).
- **P3, journal local des erreurs consultable dans Réglages** : reporté en V2, hors de ce ticket.

## Réalisation (développeur, 30/11/2026)
- **`BackgroundErrors.kt`** (nouveau, `app.fuel`) : `BackgroundErrorReporter` (signalement injectable) ; `BackgroundErrors.handler` (gestionnaire commun : ignore l'annulation, lit le `CoroutineName`, ne lève jamais) ; `message` (nom + classe de l'exception, **jamais** le message de l'exception ni une donnée personnelle) ; `log` (`Log.e`, étiquette `FuelBackground`, avec la pile) ; `reporter(debug, signal)` (journal toujours, message court en debug, chaque étape protégée) ; `launchUntilFinished` (cœur de `runAsync` : `finish()` exactement une fois, y compris si la coroutine est annulée avant de démarrer).
- **`AppContainer`** : reçoit le signalement ; `backgroundErrors` (gestionnaire partagé) ; `appScope = appScopeOf(...)` = `SupervisorJob + Dispatchers.Default + CoroutineName("app") + gestionnaire`.
- **`FuelApplication`** (désormais `open`) : `createBackgroundReporter()` = journal seul en release ; en debug, en plus, toast court « Erreur en arrière-plan : <nom> » posté sur le thread principal, sans plantage (P1). Ménage du PoC nommé `poc-cleanup` (correction BUG-053 inchangée).
- **Lancements nommés** : `open-reschedule` (`MainActivity`), `service-tick` et `service-restart` (`LiveSessionService`), `receiver-alarm`, `receiver-taken`, `receiver-skipped`, `receiver-pause`, `receiver-resume`, `receiver-boot` (récepteurs), `start-session` (`FuelApp`).
- **`runAsync`** : `goAsync()` seulement ici ; `catch (RuntimeException)` supprimé ; `finish()` en `finally` via `launchUntilFinished` ; l'erreur (même une `Error`) remonte au gestionnaire commun. Pas de `withTimeout`.
- **Démarrage d'une séance** (`rememberStartSession`, désormais `internal` avec `startSession` remplaçable pour les tests) : `startOrNull` rattrape `Exception` en relançant `CancellationException`, journalise, puis toast `live_start_failed` sans navigation. Une `Error` et un échec de la navigation finale vont au gestionnaire commun.
- **`LiveSessionViewModel`** (P2) : nouveau paramètre `backgroundErrors` ; les 5 actions lancées avec `CoroutineName` (`live-decide`, `live-undo`, `live-pause`, `live-resume`, `live-stop`) + gestionnaire commun.
- **Tests** :
  - `BackgroundErrorsTest` (JVM pur) : CA1 (exception et `Error` signalées, portée toujours active), CA2 (annulation non signalée), CA3 (format du message, aucune donnée de l'exception), CA4 (signalement, journal et toast en échec : rien ne remonte), CA5 (debug / release), CA6 (`finish()` une fois : succès, exception, `Error`, annulation, annulation avant démarrage ; `finish()` en échec signalé une fois).
  - `ServiceTickResilienceTest` (CA7) : premier tick `service-tick` en échec, les suivants s'exécutent.
  - `StartSessionFailureTest` (Robolectric, CA8) : exception ⇒ toast `live_start_failed`, pas de navigation, séance « prévue », aucune erreur de fond ; `Error` ⇒ signalée sous `start-session`, pas de navigation.
  - `LiveSessionViewModelTest` (règle BUG-036) : les 5 actions en échec signalées sous leur nom, pas de plantage, « Pris » suivant pris en compte.
  - `BackgroundScopeGuardTest` (CA9) : code livré conforme ; exemple fautif détecté (6 violations : `GlobalScope`, `CoroutineScope(`, `appScope.launch {`, `appScope.launch(Dispatchers.Main)`, `appScope.async`, `goAsync()` hors `runAsync`) ; formes autorisées et commentaires acceptés.
  - **CA10, signalement strict** : `src/test/resources/robolectric.properties` déclare `StrictFuelApplication` (sous-classe de l'appli) pour **tous** les tests Robolectric ; elle retient chaque erreur de fond et fait échouer le test à la fin (`TestLifecycleApplication.afterTest`, vérifié avec un test sonde volontairement fautif, retiré ensuite).
- **CA11** : aucune dépendance, permission, ni envoi réseau ajouté (`libs.versions.toml`, `build.gradle.kts`, manifeste inchangés).
- **CA12** : `spotlessCheck lint test assembleDebug` vert.
- Hors périmètre, signalé : le commentaire KDoc de `removePocLeftovers` (BUG-053) dit encore « `appScope` (sans gestionnaire d'exceptions) » ; laissé tel quel (consigne : ne pas toucher à BUG-053 au-delà du nom).

## Comment tester
1. Auto : `./gradlew :app:testDebugUnitTest --tests "app.fuel.BackgroundErrorsTest" --tests "app.fuel.BackgroundScopeGuardTest" --tests "*ServiceTickResilienceTest" --tests "*StartSessionFailureTest" --tests "*LiveSessionViewModelTest"`, puis la suite complète `spotlessCheck lint test assembleDebug`.
2. Garde-fou : ajoute temporairement `GlobalScope.launch {}` ou `container.appScope.launch { }` dans un fichier de `src/main` ⇒ `BackgroundScopeGuardTest` échoue.
3. CA14 (QA, S25) : retire l'autorisation « Alarmes et rappels », démarre une séance (mode dégradé), reçois les rappels, « Pris » depuis la notification, pause puis reprise. Aucun plantage et `adb logcat -s FuelBackground` reste vide.
4. Signal de debug (facultatif) : en build debug, une erreur de fond provoquée affiche « Erreur en arrière-plan : <nom> » sans fermer l'appli ; en release, seul le journal `FuelBackground` l'enregistre.

## Revue et QA (relecteur + QA, 30/11/2026, HEAD 38c0029 + `develop` intégré)

### Verdict
**Favorable avec réserve.** Le filet est correct et bien testé (CA1 à CA7, CA9 à CA13 vérifiés). Réserve : **BUG-065** (démarrage en échec partiel, CA8 non tenu dans ce cas), à corriger de préférence dans ce ticket. BUG-064 (test instable préexistant) et BUG-066 (pile journalisée avec le message de l'exception) ne bloquent pas.

### Revue de code
- **`BackgroundErrors`** : `handle` ignore `CancellationException`, lit `CoroutineName` (repli `sans-nom`), protège le signalement ; `reporter` protège journal et signal séparément (`runSafely` attrape `Throwable`). Ne lève jamais : OK. Ligne de message = nom + classe seulement : OK. **Mais** `Log.e(TAG, msg, error)` ajoute la pile, dont la 1re ligne est `classe: message` → le message de l'exception est journalisé (`BackgroundErrors.kt:47` et `:60`, `FuelApp.kt:954`) : **BUG-066** (mineure). Aucune valeur métier n'est construite dans les messages des traitements concernés (contrôleur, récepteurs, service) : risque latent seulement.
- **Toast debug** (`FuelApplication.kt:34-42`) : posté sur le thread principal via `Handler(Looper.getMainLooper())`, appel protégé deux fois (`runSafely` + `catch (RuntimeException)`). Release : `BuildConfig.DEBUG` faux ⇒ journal seul. OK. Remarque : une erreur persistante de `service-tick` affiche un toast toutes les 15 s en debug (accepté par P1).
- **`runAsync` / `launchUntilFinished`** : `finish()` dans `finally` + `invokeOnCompletion` derrière un `AtomicBoolean` ⇒ exactement une fois (succès, exception, `Error`, annulation en cours, annulation avant démarrage, `finish()` qui lève). L'erreur arrive au gestionnaire après `finish()`. `goAsync()` reste seul dans `runAsync`. OK. Remarque préexistante : `goAsync()` est appelé avant la lecture du conteneur (`ReminderReceivers.kt:20-21`) ; un échec du cast laisserait la diffusion sans `finish()` (théorique).
- **Démarrage de séance** (`FuelApp.kt:906-955`) : `startOrNull` relance `CancellationException`, rattrape `Exception`, journalise, toast `live_start_failed`, pas de navigation ; `Error` et navigation vont au gestionnaire. OK. **Mais** `LiveSessionController.start` n'est pas atomique : un échec après `sessions.update(RUNNING)` laisse une séance « en cours » sans service (ni alarmes selon l'endroit), avec un message d'échec ; le second appui renvoie `Started` sans reprogrammer : **BUG-065** (moyenne), reproduit par un test sonde.
- **`LiveSessionViewModel`** : 5 actions avec `CoroutineName` + gestionnaire ; `viewModelScope` est supervisé, l'écran reste utilisable (testé). OK.
- **Garde-fou** (`BackgroundScopeGuardTest`) : pas de faux positif sur le code livré ; détecte `appScope.launch {` réel (sonde dans `src/main` ⇒ `QaProbe.kt:7 : appScope.launch sans CoroutineName`). Limites (remarques, non bloquant) : l'expression des commentaires (`BackgroundScopeGuardTest.kt:76`) traite `//` et `/*` **dans une chaîne** comme un commentaire (`"fuel://…"` masque la fin de la ligne ; un futur `"image/*"` masquerait tout jusqu'au prochain `*/`) ⇒ faux négatifs possibles ; `MainScope()` et un alias (`val s = container.appScope; s.launch {}`) ne sont pas détectés.
- **`StrictFuelApplication` + `robolectric.properties`** : s'applique à tous les tests Robolectric de `:app` ; aucun test n'utilise `@Config(application = …)` ; `FuelApplication` est `open` et `createBackgroundReporter` `protected open`. Sonde volontairement fautive ⇒ le test échoue (`Erreur de fond inattendue dans « qa-probe »`). N'affaiblit pas les tests ; limite : une erreur de fond survenue **après** la fin d'un test (travail encore en vol) est retenue par l'ancienne appli et perdue sans échec.
- **Vie privée / dépendances** : `libs.versions.toml`, `build.gradle.kts`, manifeste inchangés ; aucun réseau. Aucune mention d'IA dans le diff ni les messages de commit.
- Commentaire périmé de `removePocLeftovers` (« sans gestionnaire d'exceptions ») mis à jour par la QA (commentaire seul).

### Critères d'acceptation
| CA | Résultat | Preuve |
|---|---|---|
| CA1 | OK | `BackgroundErrorsTest` CA1 ; QA : 200 échecs simultanés (exceptions et `StackOverflowError`) tous signalés, portée active (`BackgroundErrorsQaTest`) |
| CA2 | OK | `BackgroundErrorsTest` CA2 ; QA : portée annulée pendant un récepteur ⇒ rien de signalé |
| CA3 | OK pour la ligne de message ; pile avec message : BUG-066 | `BackgroundErrorsTest` CA3, relecture |
| CA4 | OK | `BackgroundErrorsTest` CA4 |
| CA5 | OK | `BackgroundErrorsTest` CA5, relecture de `createBackgroundReporter` |
| CA6 | OK | `BackgroundErrorsTest` (5 cas + `finish()` en échec) ; QA : annulation de la portée pendant l'attente ⇒ `finish()` une fois |
| CA7 | OK | `ServiceTickResilienceTest` |
| CA8 | OK si l'échec précède l'écriture ; **KO en échec partiel** (BUG-065) | `StartSessionFailureTest` ; sonde QA sur `LiveSessionController` |
| CA9 | OK | `BackgroundScopeGuardTest` ; sonde dans `src/main` détectée ; QA : formes multilignes, `start =`, `context =`, `launchUntilFinished` (`BackgroundErrorsQaTest`) |
| CA10 | OK | `robolectric.properties`, sonde Robolectric en échec comme attendu, `LiveSessionViewModelTest` strict |
| CA11 | OK | diff des fichiers de build et du manifeste vide |
| CA12 | OK, avec 1 échec instable préexistant (BUG-064) | `spotlessCheck lint test assembleDebug` vert (2 passes) ; `:app:testDebugUnitTest --rerun-tasks` : passe 1 = 802 tests, 1 échec `LiveReadyQaTest` (BUG-064, sans lien avec 044, classe seule verte 4 fois sur 4) ; passe 2 = 805 tests, 0 échec, 44 ignorés |
| CA13 | OK | `docs/architecture.md` §9 « Traitements de fond », ADR 007 « accepté » avec P1 à P3 |
| CA14 | **non vérifié** (appareil S25 non utilisé dans cette passe) | |

## Corrections après revue (développeur, 30/11/2026)
- **BUG-065 (corrigé)** : `LiveSessionController.start` défait un démarrage interrompu après l'écriture `RUNNING`, sous le même verrou (`undoStart`, hors annulation). La séance est remise telle qu'avant (`PLANNED`), le marqueur est effacé, les alarmes annulées, l'état publié vidé et le service arrêté, puis l'exception est relancée. Un second « Démarrer » démarre vraiment. Test : `LiveSessionControllerTest` (BUG-065). CA8 tenu aussi en échec partiel.
- **BUG-066 (corrigé)** : le journal ne contient plus ni le message de l'exception ni la pile brute. `BackgroundErrors.logText` = message + `cleanTrace` (classes et cadres pour l'exception, ses causes et ses exceptions supprimées, sans message, 40 cadres au plus, cycles coupés). L'exception n'est plus passée à `Log`. Tests : `BackgroundErrorsTest` CA3 (sortie complète), `BackgroundErrorsLogTest` (`ShadowLog`).
- **BUG-064 (corrigé)** : `LiveReadyQaTest.pressStart` attend la demande du service, c'est-à-dire la fin de `publish` / `syncService`.
- **Garde-fou** : lecture des chaînes. Un `//` ou un début de commentaire de bloc dans une chaîne ne masque plus le code, le contenu des chaînes est ignoré, le code des gabarits est gardé et les commentaires imbriqués sont gérés. `MainScope()` est interdit. 3 tests ajoutés.
- `develop` intégré (conflit `docs/tests.md` : section 046 gardée en §32, celle-ci renumérotée §33, puis §34 après le merge du 045).
- `spotlessCheck lint test assembleDebug` vert ; 2 passes `:app:testDebugUnitTest --rerun-tasks` vertes (824 tests, 0 échec, 45 ignorés).
