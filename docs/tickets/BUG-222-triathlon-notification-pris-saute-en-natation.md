# BUG-222 — Triathlon en cours : la notification garde « Pris » / « Sauté » pendant la natation et les transitions

- **Statut** : En revue (trouvé le 11/12/2026 en revue + QA de BUG-219 ; corrigé le 11/12/2026 sur la branche `fix/217-220-triathlon-petits-defauts`)
- **Gravité** : mineure (même risque d'appui involontaire que BUG-219, sur l'écran de verrouillage)
- **Tickets liés** : 085-e, BUG-219

## Étapes
1. Triathlon M avec ravito et horaires, « Démarrer la séance ».
2. Pendant la natation (ex. 12 min), regarder la notification de séance en cours (volet ou écran de verrouillage).

## Attendu
Comme sur l'écran depuis BUG-219 : pendant la natation, T1 et T2 (aucun rappel prévu), pas d'action « Pris » / « Sauté » pour une prise qui n'est pas encore due. Il reste « Pause ». Une prise **due** (rappel du vélo parti sans réponse, en T2) garde ses actions, comme sur l'écran.

## Obtenu
La notification propose « Pris », « Sauté » et « Pause ». « Pris » marquerait comme prise la première prise du vélo, une heure à l'avance, sans rien à l'écran pour le signaler.

Sondage (test temporaire retiré, jeu de données de `TriathlonLiveScreenTest` « persistent notification… ») :
```
ReminderNotifications.buildLive(context, snapshot, degraded = false, nowWallMs = t0 + 12 * min)
PROBE3 actions=[Pris, Sauté, Pause]
```

## Cause
`ReminderNotifications.buildLive` ajoute les actions dès que `snapshot.current` existe, sans tenir compte du segment en cours (`LiveSegment.remindersDuringEffort`). BUG-219 n'a corrigé que l'écran (`LiveSessionUi.quietSegment`).

## Piste
Même règle que `quietSegment` dans `buildLive` : pas d'actions de prise si le triathlon est dans un segment sans rappel et que la prise courante n'est pas due (`FIRED` ou heure atteinte). La notification est reconstruite au changement de segment (`publish` au bouton) ; vérifier qu'elle l'est aussi au passage automatique d'un segment, sinon les actions réapparaîtraient en retard. Test : actions de la notification en natation, en T1, sur le vélo et en T2 avec une prise due.

## Correction
- Règle commune à l'écran et à la notification : `SegmentTimeline.quiet(elapsedMs, current)` : vrai quand le segment en cours n'a pas de rappel (natation, T1, T2) et que la prise courante n'est pas due (ni `FIRED`, ni à son heure). `LiveSessionUi.quietSegment` (BUG-219) s'en sert désormais, sans changement de comportement.
- `LiveSnapshot.decisionAt(nowWallMs)` : prise visée par « Pris » / « Sauté », `null` dans un segment calme ; `ReminderNotifications.buildLive` n'ajoute ces actions que si elle existe. « Pause » / « Reprendre » restent toujours.
- Passage automatique d'un segment : la notification d'un triathlon est refaite toutes les 30 s (`LiveSessionService.segmentTick`, ticket 085-e) en plus du bouton, donc les actions apparaissent ou disparaissent au plus 30 s après le changement de segment.
- Séance simple inchangée (`decisionAt` = prise courante).

## Tests
- `TriathlonDecisionRulesTest` (Robolectric) : actions de la notification en natation (12 min) `[Pause]` ; en T1 après une natation à sa limite `[Pause]` ; sur le vélo `[Pris, Sauté, Pause]` (prise du vélo) ; en T2 avec une prise du vélo due `[Pris, Sauté, Pause]` ; en T2, prise du vélo répondue `[Pause]` ; en pause pendant la natation `[Reprendre]` ; règle pure `quiet`.
- Reproduction : sur le code d'avant, 4 tests rouges (natation, T1, T2 répondue, pause : `[Pris, Sauté, …]`) ; verts après.
- Non-régression séance simple : `[Pris, Sauté, Pause]` sur la plus ancienne prise notifiée.

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests '*TriathlonDecisionRulesTest'`
- Sur le S25 : triathlon M démarré ; pendant la natation, volet et écran de verrouillage : seulement « Pause » ; après « Je pars à vélo » : « Pris », « Sauté », « Pause » ; en T2 (vélo dépassé de 50 % sans appui, prises du vélo répondues) : seulement « Pause » ; en T2 avec un rappel du vélo laissé sans réponse : « Pris » / « Sauté » sur cette prise. Séance vélo simple inchangée.

## Fichiers modifiés
- `app/src/main/kotlin/app/fuel/reminders/SegmentTimeline.kt`, `LiveSessionController.kt` (`LiveSnapshot.decisionAt`), `ReminderNotifications.kt`
- `app/src/main/kotlin/app/fuel/feature/live/LiveSessionModel.kt` (`quietSegment` sur la règle commune)
- Tests : `TriathlonDecisionRulesTest.kt` (nouveau)

## Revue + QA (11/12/2026)
**Verdict : vert.**
- Revue : `SegmentTimeline.quiet` est la seule règle, utilisée par l'écran (`quietSegment`, comportement du BUG-219 inchangé : tests `TriathlonLiveScreenTest` verts) et la notification (`LiveSnapshot.decisionAt`). « Pause » / « Reprendre » sont ajoutés hors de ce bloc, donc toujours présents. Une prise due (`FIRED` ou heure atteinte) garde ses actions en T2. Séance simple : `decisionAt` = prise courante, actions `[Pris, Sauté, Pause]` inchangées (test « single session - … »).
- Passage automatique : la notification est refaite toutes les 30 s (`segmentTick`) et à chaque publication, donc les actions suivent le segment avec ≤ 30 s de retard. Exception : relance du service par Android ⇒ **BUG-223** (mineure, ouverte).
- Pause : en natation `[Reprendre]` (test du développeur) ; en T2 avec la prise du vélo due, `[Pris, Sauté, Reprendre]` sur la prise du vélo (test QA « QA BUG-222 - paused in T2… », vert).
- Suite complète : voir BUG-221 (verte).
- Non vérifié : sur le S25 (volet et écran de verrouillage).
