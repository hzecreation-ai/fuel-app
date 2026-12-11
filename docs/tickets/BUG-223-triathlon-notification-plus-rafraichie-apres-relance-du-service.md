# BUG-223 — Triathlon en cours : après une relance du service par le système, la notification n'est plus rafraîchie toutes les 30 s

- **Statut** : Revue + QA verte, à fusionner (trouvé le 11/12/2026 en revue + QA de BUG-221 et BUG-222, lecture de code ; corrigé le 11/12/2026 sur la branche `fix/217-220-triathlon-petits-defauts`)
- **Gravité** : mineure (cas rare : processus tué puis service relancé par Android ; la notification se remet à jour au prochain rappel, appui ou réponse)
- **Tickets liés** : 085-e (rafraîchissement `segmentTick`), BUG-221, BUG-222

## Étapes
1. Triathlon M démarré, « Je pars à vélo » ; laisser partir un rappel du vélo sans répondre.
2. Pendant le vélo, Android tue le processus puis relance `LiveSessionService` seul (`START_STICKY`, sans alarme ni ouverture de l'appli).
3. Ne plus toucher au téléphone : laisser le vélo passer seul en T2 (+ 50 %), puis T2 passer seule à la course.

## Attendu
Comme dans un processus normal : la notification de séance en cours est refaite au plus 30 s après chaque passage automatique (titre « T2 · … », « Course · … » ; « Pris » / « Sauté » qui suivent la règle de BUG-221 et BUG-222).

## Obtenu (lecture de code, non reproduit sur appareil)
`LiveSessionService.onStartCommand` ne programme `segmentTick` que si `controller.live.value?.timeline != null`. À une relance `START_STICKY` dans un nouveau processus, `live.value` est encore `null` (la relecture `reschedule()` est lancée juste après, en coroutine) : `segmentTick` n'est jamais programmé. Ensuite, `reschedule()` publie, mais `startOrUpdate` voit `running = true` et ne fait qu'un `updateLive`, sans repasser par `onStartCommand`. Le rafraîchissement toutes les 30 s ne reprend donc pas dans ce processus.

Conséquence : jusqu'au prochain événement (rappel de la course, bouton, réponse, pause), la notification garde le titre du vélo et, après le passage automatique à la course, « Pris » / « Sauté » sur la prise du vélo laissée sans réponse (ce que BUG-221 corrige partout ailleurs). Un appui marquerait la prise du vélo (pas de prise de la course touchée, rien d'ajouté).

Les autres chemins sont corrects : démarrage de la séance, alarme ou démarrage du téléphone (`startForegroundService` avec un état déjà publié), appui sur le bouton du sport.

## Piste
Dans `onStartCommand`, programmer aussi `segmentTick` quand l'état n'est pas encore chargé (`snapshot == null`), et dans `segmentTick` : état encore `null` ⇒ se reprogrammer sans rien publier ; séance simple (`timeline == null`) ⇒ s'arrêter comme aujourd'hui. Test : service sous Robolectric, relance avec `live.value == null`, puis état publié ⇒ `updateLive` appelé après 30 s.

## Correction
- `LiveSessionService.onStartCommand` : `segmentTick` est aussi programmé quand l'état n'est pas encore relu (`snapshot == null`, relance `START_STICKY`), toujours après `removeCallbacks` : jamais deux fois.
- `segmentTick` : état encore `null` ⇒ se reprogramme dans 30 s sans rien publier, tant que le service tourne (`running`) ; service arrêté (aucune séance en cours, `reschedule` ⇒ `stop`) ⇒ s'arrête ; séance simple (`timeline == null`) ⇒ s'arrête comme avant ; triathlon ⇒ `updateLive` puis 30 s, comme avant.
- Aucun autre chemin modifié (démarrage, alarme, démarrage du téléphone, bouton du sport, `startOrUpdate`).

## Tests
`LiveSessionServiceRestartTest` (nouveau, Robolectric, application du test = processus neuf, séance démarrée par un autre contrôleur sur la même base) :
- triathlon en cours, relance avec intent nul et `live.value == null` ⇒ après relecture, notification refaite à 30 s puis à 60 s : **rouge avant** (« notification refaite dans les 30 s »), vert après ;
- triathlon, plusieurs `onStartCommand` ⇒ un seul rafraîchissement en attente (rien à + 29 s du précédent décalé, refait à + 30 s) : vert avant et après (non-régression) ;
- séance simple relancée ⇒ aucun rafraîchissement périodique (30 s, 120 s) : vert ;
- aucune séance en cours ⇒ service arrêté (`running` faux, `stopService`), rien de refait, plus aucune tâche programmée sur le fil principal : vert.

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests '*LiveSessionServiceRestartTest'`
- Sur le S25 (build debug, `com.hze.kerozen.debug`) : triathlon M démarré, « Je pars à vélo », appli en arrière-plan (écran d'accueil du téléphone). Tuer le processus sans arrêter la séance : `adb shell am crash com.hze.kerozen.debug`, ou `adb shell run-as com.hze.kerozen.debug kill -9 <pid>` (pid : `adb shell pidof com.hze.kerozen.debug`). Pas `am kill` (sans effet sur un processus avec service de premier plan) ni `am force-stop` (empêche la relance). Android relance le service après quelques secondes (`adb logcat | grep -i "restart of crashed service"`, nouveau pid ; `adb shell dumpsys activity services com.hze.kerozen.debug` montre `LiveSessionService`). Sans rouvrir l'appli : la notification « Séance en cours » doit continuer d'avancer (temps du segment refait au plus toutes les 30 s ; au passage automatique en T2 puis en course, titre « T2 · … » puis « Course · … » au plus 30 s après, « Pris » / « Sauté » sur la prise de la course). Séance vélo simple : même manipulation, la notification revient et ne change qu'aux rappels ; sans séance en cours, aucune notification ne reste.

## Fichiers modifiés
- `app/src/main/kotlin/app/fuel/reminders/LiveSessionService.kt`
- Tests : `app/src/test/kotlin/app/fuel/reminders/LiveSessionServiceRestartTest.kt` (nouveau)

Suite complète JDK 21 + release : verte (app 2 841 tests, 201 ignorés ; data 247, 1 ignoré ; engine 744 ; network 153 ; 0 échec ; spotless, lint, `:engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent`).
- `docs/tests.md` § 149.4

## Revue + QA (11/12/2026)
**Verdict : vert.** Correctif minimal et juste ; aucun défaut bloquant ni majeur.

Points vérifiés (lecture de code + tests) :
- **Jamais deux `segmentTick` en attente** : `removeCallbacks` avant chaque `postDelayed` dans `onStartCommand` ; dans `run()`, un seul repost par passage. Couvert par T-223-2 et Q-223-3.
- **Arrêt propre** : séance terminée ou annulée ⇒ `finish` publie `null` puis `syncService(null)` ⇒ `LiveSessionService.stop` met `running` à faux avant `stopService` ⇒ le passage suivant ne se reprogramme pas, même si `onDestroy` tarde ; `onDestroy` retire `tick` et `segmentTick`. Natation relue ⇒ `needed` faux ⇒ même chemin. Q-223-1, Q-223-2.
- **Séance simple** : inchangée (s'arrête au premier passage une fois l'état relu) ; chemins normaux (état déjà publié) strictement identiques.
- **Course `reschedule()` / tick** : tout sur le fil principal côté service ; `publish` écrit l'état puis appelle `syncService` : un passage entre les deux rafraîchit au pire une fois de plus (sans effet). Si la relecture dépasse 30 s, premier rafraîchissement à 60 s : acceptable.

Remarque (non bloquante, pas de changement) :
- R1 : si la relecture ne publie rien sans arrêter le service (`load(session)` nul ⇒ `return` dans `reschedule`, ou exception dans la coroutine), `live.value` reste `null` avec `running` vrai : `segmentTick` se reprogramme toutes les 30 s indéfiniment sans rien publier. Coût négligeable (un `Handler` sur `uptimeMillis`, sans wakelock : ne réveille pas le processeur), et le service resterait de toute façon au premier plan dans ce cas (comportement préexistant). Le borner casserait la reprise si la séance est relue plus tard (`startOrUpdate` ne repasse pas par `onStartCommand`). Q-223-3 fige ce comportement.

Tests ajoutés (QA) dans `LiveSessionServiceRestartTest` :
- Q-223-1 : triathlon relancé puis séance arrêtée ⇒ plus aucun rafraîchissement ni tâche sur le fil principal (sans `onDestroy`).
- Q-223-2 : triathlon relancé puis service détruit, séance toujours en cours ⇒ aucune tâche en attente.
- Q-223-3 : état ramené à `null` service en marche ⇒ rien publié sur 120 s, prochain passage toujours à ≤ 30 s.
- Mutations vérifiées : sans la garde `if (running)` ⇒ T-223-4 et Q-223-1 rouges ; sans `removeCallbacks(segmentTick)` dans `onDestroy` ⇒ Q-223-2 rouge.

Non vérifié : relance réelle sur le S25 (téléphone occupé) — à faire selon « Comment tester ».

Suite complète JDK 21 `--rerun-tasks` (185 tâches exécutées) : **verte** — app 2 844 tests (201 ignorés), data 247 (1 ignoré), engine 744, network 153, 0 échec ; `spotlessCheck`, `lintDebug`, `:engine:check`, `assembleDebug`. `INTERVALS_CLIENT_ID=fake-xxx ./gradlew :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` : vert.
