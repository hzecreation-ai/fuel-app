# BUG-215 — Triathlon en cours : un double appui sur « Je pars à vélo » démarre aussi la course

- **Statut** : En revue (corrigé le 11/12/2026 sur la branche `feature/085-e-triathlon-seance-en-cours` ; trouvé en revue + QA, 2e passe du ticket 085-e)
- **Gravité** : majeure (perte silencieuse de tous les rappels du vélo, sans annulation possible)
- **Ticket lié** : 085-e (décisions du porteur du 11/12/2026 : un appui par sport)

## Étapes
1. Triathlon M avec ravito et horaires, « Démarrer la séance ».
2. En sortant de l'eau (36 min), toucher deux fois de suite, rapidement, le bouton « Je pars à vélo » (doigts mouillés, gants, rebond : cas courant en T1).

## Attendu
Le vélo démarre ; le second appui, involontaire, ne fait rien (ou le bouton « Je pars courir » n'est pas actionnable dans les premiers instants du vélo).

## Obtenu
Le premier appui démarre le vélo, le bouton devient aussitôt « Je pars courir » et le second appui (300 ms plus tard) démarre la course : vélo de durée nulle, **ses 3 rappels de prise retirés** (`SegmentTimeline.prescribed` / `LiveReminders.buildTriathlon`), course recalée 41 min en avance. Aucun message « Course démarrée · Annuler » (suite proposée par le PO, non faite) : l'athlète ne s'en rend compte qu'à l'écran.

Reproduction (test temporaire sur `TriathlonLiveQaSecondPassTest`, contrôleur réel, Room en mémoire) :
```
advance(36 * min); press(id); advance(300); press(id)
TMPOUT first=true second=true bike=-300 run=0 reminders=[51.0, 71.0]
```
(`bike`/`run` = `startedAt` − maintenant en ms ; seules restent les 2 prises de la course.)

## Cause
`LiveSessionController.startNextSegment` → `SegmentTimeline.next(elapsedMs)` rend le sport après le segment en cours ; juste après « Je pars à vélo », le segment en cours est le vélo, donc `next` = la course. Aucun anti-rebond côté écran (`FuelButton`) ni garde côté contrôleur.

## Piste (à trancher par le développeur / le PO)
Garde dans `next` ou `startNextSegment` : refuser le départ du sport suivant tant que le sport en cours, démarré au bouton, a moins d'une durée minimale (ex. 1 min de séance) ; ou anti-rebond du bouton côté écran. Ajouter le test « double appui ».

## Correction (11/12/2026, développeur)
Garde dans la logique **et** bouton désactivé (les deux) :
- `SegmentTimeline.MIN_SPORT_BEFORE_NEXT_MS` (1 min, constante unique, à côté de `SPORT_OVERRUN_LIMIT`) : durée minimale, en temps de séance, d'un sport démarré par l'athlète (`LiveSegment.held` : la natation par « Démarrer la séance », le vélo par « Je pars à vélo ») avant que le bouton puisse démarrer le sport suivant.
- `SegmentTimeline.startable(elapsedMs)` : `next(elapsedMs)` sauf pendant cette première minute. `next` (libellé du bouton) est inchangé.
- `LiveSessionController.startNextSegment` lit `startable` au lieu de `next` : un appui trop tôt rend `false` et ne touche ni la base ni les alarmes (vaut aussi pour un appui venu d'ailleurs que l'écran).
- Écran : `TriathlonLiveState.nextEnabled` (= `startable != null`) ; le bouton reste affiché avec son libellé (« Je pars courir »), simplement désactivé la première minute (le bloc est recomposé à chaque tic de l'horloge de l'écran, il redevient actif seul).
- Pas de délai pendant une transition ni pendant un vélo passé seul (aucun appui à protéger) ; en pause, le temps de séance est figé, le délai aussi.

## Tests
- `SegmentTimelineTest` « BUG-215 - the button starts nothing in the first minute… » : vélo appuyé à 36 min, `startable` nul à 36 min + 300 ms et 37 min − 1 ms, course à 37 min ; même délai en début de natation ; pas de délai en T1 passée seule ni sur un vélo passé seul ; rien pendant la course.
- `TriathlonLiveQaSecondPassTest` « BUG-215 - double press… » (contrôleur réel, Room en mémoire, `AlarmManager` Robolectric) : deux appuis à 300 ms d'écart → second refusé, vélo démarré, course sans `startedAt`, 3 rappels du vélo présents et alarmes cohérentes ; « Je pars courir » 1 min après le départ du vélo → accepté, course démarrée, seules les prises de la course recalées.
- `TriathlonLiveScreenTest` : « Je pars courir » affiché mais désactivé à 36 min + 300 ms (clic sans effet), actif et cliquable à 37 min.

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests '*SegmentTimelineTest' --tests '*TriathlonLiveQaSecondPassTest' --tests '*TriathlonLiveScreenTest' --tests '*TriathlonLiveControllerTest'`
- Sur le S25 : triathlon M démarré ; en natation, « Je pars à vélo » grisé la première minute puis actif ; après « Je pars à vélo », double appui rapide : le vélo démarre, « Je pars courir » grisé 1 min, prochaine prise du vélo toujours annoncée.

## Fichiers modifiés
- `app/src/main/kotlin/app/fuel/reminders/SegmentTimeline.kt`, `LiveSessionController.kt`
- `app/src/main/kotlin/app/fuel/feature/live/TriathlonLiveModel.kt`, `TriathlonLiveContent.kt`
- Tests : `app/src/test/kotlin/app/fuel/reminders/SegmentTimelineTest.kt`, `TriathlonLiveQaSecondPassTest.kt`, `app/src/test/kotlin/app/fuel/feature/live/TriathlonLiveScreenTest.kt`
