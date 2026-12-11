# BUG-221 — Triathlon en cours : une prise du vélo restée sans réponse reste « À prendre » pendant toute la course

- **Statut** : En revue (trouvé le 11/12/2026 en revue + QA de BUG-217 à BUG-220, point de recette du PO sur BUG-219 ; corrigé le 11/12/2026 sur la branche `fix/217-220-triathlon-petits-defauts`)
- **Gravité** : mineure (aucune quantité ajoutée ni déplacée, mais la prise du vélo est encore prescrite en course et masque la première prise de la course)
- **Tickets liés** : 085-e (séance en cours d'un triathlon), BUG-219 ; avis PO `docs/revues/2026-12-11-bug217-219-po.md` § 2

## Étapes
1. Triathlon M avec ravito et horaires, « Démarrer la séance », « Je pars à vélo » à l'heure (36 min).
2. Laisser partir le rappel d'une prise du vélo (56 min) sans répondre ni « Pris » ni « Sauté ».
3. Passer en T2, puis toucher « Je pars courir » (ici à 100 min, la course était prévue à 113 min).
4. Regarder l'écran pendant la course, avant puis après l'heure de la première prise de la course.

## Attendu (avis PO du 11/12/2026)
La prise du vélo encore due en T2 peut être prise en T2 (carte « À prendre », d'accord PO). Après « Je pars courir », elle n'est **ni reportée sur la course ni cumulée** avec la première prise de la course : après le vélo, l'intestin tolère moins bien les gros apports (d'où le plafond de la course), même logique que « n'essaie pas de les compenser en course ».

## Obtenu
- Pas de déplacement ni de fusion : la prise du vélo garde son heure (56 min) et la prise de la course la sienne (115 min, avancée seulement de l'écart du départ) ; le nombre de prises ne change pas (verrouillé par `TriathlonLiveScreenTest` « QA BUG-219 - bike intake still due after Je pars courir - neither moved nor merged into the run »).
- **Mais** la prise du vélo reste `FIRED` et reste la prise courante (`ReminderPlan.current` : la plus ancienne notifiée sans réponse) pendant toute la course. La carte « À prendre » et « Pris » / « Sauté » la proposent toujours. Une fois l'heure de la prise de la course passée, la carte montre encore celle du vélo : la prise de la course n'apparaît qu'après une réponse à celle du vélo, puis elle est aussitôt due. Si l'athlète répond « Pris », il prend donc deux prises à la suite au début de la course.

Sondage (test temporaire retiré, même jeu de données que `TriathlonLiveScreenTest`) :
```
PROBE pos=4                                   (segment en cours : la course)
PROBE current=1 status=FIRED card=DUE         (101 min : prise du vélo toujours « À prendre »)
PROBE intakes=[(1, 56, FIRED), (2, 115, PENDING)]
PROBE later current=1 card=DUE unanswered=0   (125 min : la prise de la course, due depuis 10 min, reste masquée)
PROBE taken=1                                 (bouton « Pris » affiché, pour la prise du vélo)
```

## Cause
`SegmentTimeline.prescribed` ne retire, après « Je pars courir », que les prises **en attente** (`PENDING`) du vélo tombées après l'appui. Une prise déjà notifiée (`FIRED`) « reste affichée » (choix du 085-e, `docs/tests.md` § 147.5). Rien ne la clôt au départ de la course, et `ReminderPlan.current` la fait passer avant toute prise de la course.

## Piste (à trancher par le PO / le développeur)
Au départ de la course (bouton ou passage automatique), clore les prises du vélo encore `FIRED` comme non confirmées (`MISSED`, comme une prise manquée : « ne rattrape pas ») ou les sortir de la prise courante. Rien en natation ni en transition (D3). Ajouter un test contrôleur (Room en mémoire) : rappel du vélo parti sans réponse, « Je pars courir », la carte montre la prise de la course à son heure.

## Règle retenue (chef de projet, 11/12/2026, dans la ligne du PO : « on ne compense pas en course »)
Une prise d'un sport restée sans réponse cesse d'être la prise « À prendre » dès qu'un sport placé après le sien a commencé : après « Je pars courir » ou le passage automatique à la course, l'écran et la notification montrent la prise de la course, jamais une prise du vélo. En T2, la prise du vélo due reste répondable (choix du BUG-219). La prise du vélo n'est **ni reportée, ni fusionnée, ni marquée** : elle garde son heure et son statut (`FIRED`), et passe « Non confirmé » à la fin de la séance par la règle existante (D3). Séance simple inchangée (`ReminderPlan.current` garde son comportement).

## Correction
- `SegmentTimeline.isPassed(intake, elapsedMs)` : prise d'un segment dépassé (un sport placé après son segment a commencé : bouton ou passage automatique). `SegmentTimeline.currentIntake(intakes, elapsedMs)` : `ReminderPlan.current` sans ces prises.
- Écran : `LiveSessionUi.currentAt(nowMs)` et `unansweredAt(nowMs)` (pas de « +1 en attente » pour la prise du vélo pendant la course) ; `cardState`, `quietSegment`, la carte, les boutons et la frise s'en servent. Séance simple : identiques à `current` / `unanswered`.
- « Pris » / « Sauté » de l'écran : le ViewModel prend la prise courante à l'heure de l'appui (`currentAt(clock())`, horloge de l'appli passée par `LiveGraph`).
- Notification : `LiveSnapshot.currentAt(nowWallMs)` ; « Prochaine à … » (`nextReminder`) saute aussi les prises d'un sport dépassé. La notification d'un triathlon est refaite au bouton et toutes les 30 s (`LiveSessionService.segmentTick`), donc aussi au passage automatique.
- Aucun changement en base : statuts, heures et nombre de prises inchangés.
- Non traité (hors périmètre, à décider si besoin) : la notification « Prises » du rappel du vélo, si elle est encore dans le volet, garde ses propres actions « Pris » / « Sauté » pour cette prise (réponse toujours possible, comme avant).

## Tests
- `TriathlonDecisionRulesTest` (Robolectric) : après « Je pars courir », carte « Prochaine prise » sur la prise de la course, aucune trace de la prise du vélo ; à 125 min, carte « À prendre » de la course, sans « +1 en attente » ; passage automatique à la course : idem ; T2 : la prise du vélo due garde sa carte et « Pris » ; notification en course : « Prochaine à … · Gel course », « Pris » vise la prise de la course ; en T2, « Pris » vise la prise du vélo ; règles pures `isPassed`, `currentAt`, `unansweredAt`, état enregistré inchangé.
- `TriathlonLiveControllerTest` « BUG-221 - bike reminder left unanswered then Je pars courir… » (Room en mémoire) : rappel du vélo parti sans réponse, « Je pars courir » à 60 min, « Pris » de la notification vise la prise de la course (avancée de 53 min), prise du vélo inchangée (heure, statut, nombre de prises) ; à l'heure de la course, la prise de la course est notifiée et visée ; à l'arrêt, la prise du vélo passe « Non confirmé » (D3).
- `LiveSessionViewModelTest` « BUG-221 - Pris during the run… » : « Pris » de l'écran pendant la course vise la prise de la course.
- Reproduction : sur le code d'avant, 5 tests BUG-221 rouges (écran × 3, notification, contrôleur) ; verts après.
- Non-régression séance simple : `currentAt` / `unansweredAt` = `current` / `unanswered`, carte « À prendre » de la plus ancienne et « +1 en attente » ; tests existants (`LiveSessionModelTest`, `LiveSessionViewModelTest`, `LiveDueCardScreenTest`…).

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests '*TriathlonDecisionRulesTest' --tests '*TriathlonLiveControllerTest' --tests '*LiveSessionViewModelTest'`
- Sur le S25 : triathlon M démarré, « Je pars à vélo » ; laisser partir le premier rappel du vélo sans répondre ; « Je pars courir » : la carte annonce la prise de la course (« Prochaine prise dans … »), plus la prise du vélo ; la notification aussi (« Prochaine à … », « Pris » sans effet sur la prise du vélo) ; à l'heure de la prise de la course, « À prendre » sur celle-ci. En T2 (avant « Je pars courir »), la prise du vélo due reste « À prendre ». À la fin, la prise du vélo apparaît « Non confirmé » dans l'historique.

## Fichiers modifiés
- `app/src/main/kotlin/app/fuel/reminders/SegmentTimeline.kt`, `LiveSessionController.kt` (`LiveSnapshot`), `ReminderNotifications.kt`
- `app/src/main/kotlin/app/fuel/feature/live/LiveSessionModel.kt`, `LiveSessionScreen.kt`, `NextIntakeCard.kt`, `WavyTimelineModel.kt`, `LiveSessionViewModel.kt`
- `app/src/main/kotlin/app/fuel/navigation/LiveGraph.kt` (horloge passée au ViewModel)
- Tests : `TriathlonDecisionRulesTest.kt` (nouveau), `TriathlonLiveControllerTest.kt`, `LiveSessionViewModelTest.kt`, commentaire de `TriathlonLiveScreenTest.kt` ; horloge désormais obligatoire du ViewModel (garde-fou de l’horloge commune, ticket 100) passée dans `OfflineJourneyTest.kt` et `MultisportElsewhereTest.kt`

## Revue + QA (11/12/2026)
**Verdict : vert.** Règle conforme à l'avis PO (§ 2) et à la règle du chef de projet ; aucun changement en base ; séance simple inchangée.
- Revue : `SegmentTimeline.isPassed` (un sport placé après le segment de la prise a commencé : bouton ou passage automatique ; faux en T2) et `currentIntake` (`ReminderPlan.current` sans ces prises) sont purs et partagés par l'écran (`currentAt`, `unansweredAt`, `cardState`, `quietSegment`, carte, frise) et la notification (`currentAt`, `decisionAt`, `nextReminder`). `ReminderPlan.current`, `LiveSessionUi.current` / `unanswered` et `LiveSnapshot.current` sont inchangés ; pour une séance simple, `currentAt` / `unansweredAt` / `decisionAt` rendent `current` / `unanswered`, et `WavyTimelineModel.of` garde `ReminderPlan.current` par défaut. Statuts : rien n'est écrit ; à l'arrêt, la prise du vélo `FIRED` passe « Non confirmé » par `triathlonIntakesToClose` (D3).
- Horloge du ViewModel : paramètre `clock` obligatoire, sans valeur par défaut ; les 8 points de construction le passent (`LiveGraph.kt` : `container.clock::millis`, la même horloge que l'écran ; tests : `OfflineJourneyTest`, `MultisportElsewhereTest`, 5 dans `LiveSessionViewModelTest`). Aucune horloge système ajoutée (garde-fou `ProductionClockGuardTest` vert).
- Cible de « Pris » / « Sauté » : écran = `currentAt(clock())` à l'appui ; notification = identifiant de la prise porté par l'intent (`EXTRA_INTAKE_ID`), calculé par `decisionAt` à la construction. Course ⇒ prise de la course ; T2 ⇒ prise du vélo due.
- Notification au passage automatique : refaite toutes les 30 s par `segmentTick` (et à chaque publication). **Sauf** après une relance du service par Android (`START_STICKY`, état pas encore chargé) : `segmentTick` n'est jamais reprogrammé dans ce processus ⇒ **BUG-223** (mineure, défaut du 085-e, non corrigé ici : cycle de vie du service sans test existant).
- Point ouvert du développeur (notification « Prises » du rappel du vélo encore dans le volet pendant la course, avec ses propres « Pris » / « Sauté ») : **pas gênant, à garder tel quel**. L'appui ne vise que la prise du vélo (identifiant dans l'intent), ne touche à aucune prise de la course, n'ajoute rien à prendre et ne change pas la carte : il enregistre un fait (gel pris en retard), ce qui rend l'historique plus juste que « Non confirmé ». C'est conforme à « prescrire, pas contrôler ». Cette notification disparaît au premier rappel de la course (`showReminder` retire les précédentes). Retirer ses actions, ou la notification au départ de la course, ferait perdre cette réponse sans rien gagner sur la sécurité.
- Frise (constat, pas un défaut au sens des règles actuelles) : pendant la course, la perle de la prise du vélo `FIRED` garde l'aspect « en cours » (ambre), comme toute prise notifiée sans réponse (règle du 068, identique en séance simple). La prochaine prise de la frise (`nextOffsetSec`) est bien celle de la course. Si le porteur veut une perle grise pour une prise d'un sport dépassé, il faudra un choix de design (`PearlKind.PASSED` existe déjà).
- Tests ajoutés par la QA : `TriathlonLiveControllerTest` « QA BUG-221 - process killed and restarted in the run… » (Room en mémoire : nouveau contrôleur + `reschedule` en course ⇒ « Pris » sur la prise de la course, prise du vélo `FIRED` à son heure ; en pause, idem) ; `TriathlonDecisionRulesTest` « QA BUG-221 - paused in the run… » (`[Pris, Sauté, Reprendre]`, « Pris » sur la course, aucun « en attente ») et « QA BUG-221 - timeline in the run… » (frise). Verts.
- Suite complète JDK 21 `--rerun-tasks` (185 tâches exécutées) : app 2 837 tests (201 ignorés), data 247 (1 ignoré), engine 744, network 153, 0 échec ; `spotlessCheck`, `lintDebug`, `:engine:check`, `assembleDebug` verts ; `assembleRelease` + `checkReleaseApiKeyEntryAbsent` (`INTERVALS_CLIENT_ID=fake-xxx`) verts.
- Non vérifié : sur le S25 (voir « Comment tester »).
