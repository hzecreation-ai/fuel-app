# Ticket 085-e — Triathlon : séance en cours à segments

- **Statut** : Revue + QA 2e passe vert avec réserve BUG-215 (11/12/2026)
- **Taille** : M
- **Dépendances** : 085-d
- **Parent** : 085 (ADR 014 § 4), 015 (séance en cours), 084-g (séance sans rappel)

## Objectif
Suivre un triathlon en cours : échéancier global, passage de segment automatique et recalage manuel.

## Critères d'acceptation
- [x] Horaires des prises sur l'axe de temps global (`scheduled_intake.plannedOffsetSec`), chaque prise rattachée à son segment (`segmentPosition`).
- [x] `remindersDuringEffort` lu par segment : aucun rappel ni vibration pendant la natation, T1 et T2 ; premiers glucides 15 min après le début du vélo (eau possible dès le départ), rien de bloqué en fin de vélo ; course : rien les 10 premières ni les 15 dernières minutes ; réglages pris dans le résultat du segment, jamais `scheduleFor(session.sport)`.
- [x] Passage automatique : transitions toujours d'elles-mêmes ; un sport démarré par l'athlète (natation au départ, vélo et course au bouton) attend l'appui du sport suivant jusqu'à sa durée prévue + 50 % (`SegmentTimeline.SPORT_OVERRUN_LIMIT`), puis passe seul ; un sport passé seul passe au suivant à sa durée prévue (décision du porteur du 11/12/2026, point 2).
- [x] **Un appui par sport** (décision du porteur du 11/12/2026, point 1) : « Je pars à vélo » pendant la natation ou T1, « Je pars courir » pendant le vélo ou T2, aucun pendant la course ; il pose le `startedAt` du sport, termine le sport précédent et la transition, et décale les prises restantes de l'écart réel / prévu (horloge simulée : en avance, en retard, sans appui jusqu'à la limite, pause pendant l'attente) ; compatible avec la pause.
- [x] Pas de rappel du vélo pendant que l'athlète nage encore ; rappels du vélo jusqu'à l'appui « Je pars courir » ou la limite ; ceux d'un vélo écourté par l'appui s'arrêtent à l'appui (jamais reportés sur la course) ; ceux de la course s'arrêtent à sa dernière prise prévue si elle dure plus.
- [x] Triathlon sans glucides démarrable depuis l'accueil (« Démarrer » + « Voir les conseils ») : segments suivis, « Bois selon ta soif. » au vélo et en course (décision du porteur du 11/12/2026, point 3).
- [x] Reprise et fin d'un triathlon en une transaction (défaut D2) ; à la fin, « Non confirmé » seulement pour les prises encore prescrites du vélo et de la course (défaut D3, BUG-208) ; « Sauté » ne reporte jamais une prise ni ne l'ajoute à la suivante (test).
- [x] Notification persistante : segment courant et temps écoulé ; gorgées seulement sur les segments où l'on boit.
- [x] L'appli prescrit sans demander de confirmer les prises.
- [x] Séance simple en cours inchangée, natation seule comprise (pas de service ni de rappel, 084-g).

## Réalisation (11/12/2026, développeur)
Branche `feature/085-e-triathlon-seance-en-cours` (partie de `develop` à `bd6b5b8`). Ni moteur, ni schéma de base, ni format d'export touchés.

### Axe de temps (`reminders/SegmentTimeline.kt`, pur)
- Segments bout à bout d'après `session_segment.durationMin` (début prévu = somme des durées précédentes, transitions comprises).
- **Passage automatique** : un segment non confirmé commence à la fin effective du précédent ; segment en cours = dernier commencé.
- **Bouton** : confirme le **premier** segment non confirmé (jamais de saut après un passage automatique) ; son `startedAt` devient son début effectif ; l'écart effectif − prévu décale **à la lecture** les prises de ce segment et des suivants (`SegmentTimeline.effective`). Les `plannedOffsetSec` enregistrés ne changent pas : l'historique garde le plan, « Annuler la séance » (BUG-155) n'a rien à défaire hormis les `startedAt`.
- **Pause** (« même principe que `pausedTotalMs` ») : `startedAt` suit la convention des heures prévues des prises, `session.startedAt + pausedTotalMs + temps de séance`. Bouton en marche : heure réelle ; bouton en pause : début de la pause (temps de séance figé). À la reprise, les `startedAt` confirmés sont décalés de la durée de la pause (`shiftSegmentStarts`) : le temps de séance de chaque début ne bouge pas, une pause n'est jamais comptée comme du retard.
- Au démarrage, la natation (premier segment) est confirmée à l'heure de départ.

### Rappels (`LiveReminders.buildTriathlon`, `LiveSessionController`)
- Réglages de chaque segment = `MultisportResult.<segment>.schedule` après recalcul depuis `inputsJson` + `paramsJson` (`LiveReminders.triathlonSettings`, même chemin que l'écran Horaires) ; jamais `scheduleFor(session.sport)`.
- Rappels seulement pour les segments dont le sport a `remindersDuringEffort` (vélo, course), lus par segment ; une prise rangée par erreur en natation ou en transition n'a pas de rappel. Chaque segment : ses prises (en temps du segment), son intervalle et son rythme, sa piste « boire en continu » (produits du segment, contenant de son sport : bidon / flasque), puis replacé au début effectif du segment. Clés `i<id>` (prises) et `h<position>.<n>` (boisson seule) ; « prise n/N » numérotée sur toute la séance.
- Démarrage : intervalle et rythme effectifs de chaque segment figés dans `session_segment` (comme I1) ; ceux de la séance restent `null` (085-d3). Échec du démarrage (BUG-065) : segments remis comme avant.
- Bouton : `startNextSegment(sessionId)` sous le verrou du contrôleur ; alarmes de l'ancien plan annulées, nouvelles programmées, prises échues passées par la règle des 5 min.
- Garde des lecteurs « séance simple » : `LiveReminders.build(details…)` et `hydrationOf` ne rendent rien pour un triathlon.

### Écran, notification, accès
- `SessionCapabilities.canStart` : vrai pour un triathlon dont la saisie se relit (illisible : refusé comme avant).
- Écran « Séance en cours » : bloc segment sous le chrono (« Vélo · 0:23 sur 1 h 15 », « Puis T2 dans 0:52 », « Aucun rappel pendant la natation / la transition »), bouton tonal pleine largeur ≥ 48 dp « Je sors de l'eau » / « Je pars en vélo » / « Je pose le vélo » / « Je pars en course », sans boîte de confirmation ; fin prévue recalée sur les segments ; nom « Triathlon M », jamais « Vélo ». Pas de cumuls « réalisé / cible » ni de débits de séance (moyennes de toute la séance, fausses pendant la natation).
- Notification persistante : titre « Vélo · 0:23 » (segment, temps passé dedans ; « Séance en pause » en pause), texte « Prochaine à 09:12 : Gel + boire », chrono système = temps total ; rafraîchie toutes les 30 s par le service tant que la séance est un triathlon (passage automatique sans événement de rappel). Gorgées seulement sur les segments avec rappels et une boisson.
- Écran Horaires d'un triathlon : « Démarrer la séance » une fois les horaires enregistrés (comme une séance simple) ; accueil : étape « prête » avec « Démarrer ».

### Fichiers
- `data` : `SessionDao` (`setSegmentStartedAt`, `shiftSegmentStarts`, `clearSegmentStarts`, `freezeSegmentSchedules` ; `cancelStart` efface les débuts de segment), `SessionRepository` (mêmes opérations).
- `app` : `reminders/SegmentTimeline.kt` (nouveau), `LiveReminders.kt`, `LiveSessionController.kt`, `LiveSessionService.kt`, `ReminderNotifications.kt` ; `feature/live/TriathlonLiveModel.kt` et `TriathlonLiveContent.kt` (nouveaux), `LiveSessionModel.kt`, `LiveSessionViewModel.kt`, `LiveSessionScreen.kt`, `LiveSessionRoute.kt`, `NextIntakeCard.kt` ; `domain/MultisportSnapshot.kt` (`canStart`) ; `feature/fueling/TriathlonScheduleScreens.kt` (« Démarrer ») ; `feature/home/HeroBlock.kt`, `HomeScreen.kt` (commentaires) ; `res/values/strings_live_triathlon.xml` (nouveau).
- Tests : voir `docs/tests.md` § 147.

### Comment tester
- `./gradlew :data:testDebugUnitTest --tests '*MultisportLiveSegmentsTest'`
- `./gradlew :app:testDebugUnitTest --tests '*SegmentTimelineTest' --tests '*TriathlonRemindersTest' --tests '*TriathlonLiveControllerTest' --tests '*TriathlonLiveScreenTest' --tests '*MultisportElsewhereTest' --tests '*TriathlonScheduleScreenTest'`
- Suite complète JDK 21 verte : app 2 768 (201 ignorés), data 245 (1 ignoré), engine 744, network 153, 0 échec ; spotless, lint, `:engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts (détail : `docs/tests.md` § 147).
- Sur le téléphone : voir « À vérifier sur le S25 » ci-dessous.

### À vérifier sur le S25
1. Triathlon M avec ravito et horaires enregistrés : « Démarrer » depuis l'accueil et depuis Horaires ; écran noir, « Natation · 0:00 sur 32 min », bouton « Je sors de l'eau ».
2. Aucune vibration ni notification de prise pendant la natation et T1 (écran éteint) ; notification persistante « Natation · 0:xx » puis « T1 · 0:xx » au passage automatique (sous 30 s écran allumé).
3. « Je sors de l'eau » en avance / en retard puis « Je pars en vélo » : prochaine prise et fin prévue recalées ; premier rappel de glucides ≥ 15 min après l'appui « Je pars en vélo ».
4. Pause pendant le vélo, puis reprise : heures des prises décalées de la pause, segment inchangé.
5. « Annuler la séance » : le triathlon redevient prévu, horaires intacts ; nouveau « Démarrer » repart de la natation.
6. Séance simple (vélo) et natation seule : inchangées.

### Points pour le PO / le designer (à trancher)
1. **Pas de maquette** pour l'écran « Séance en cours » d'un triathlon : bloc segment ajouté sous le chrono avec les composants existants (texte, bouton tonal). À faire valider par le designer.
2. **Libellés du bouton** (textes du développeur, à relire) : « Je sors de l'eau » (démarre T1), « Je pars en vélo », « Je pose le vélo » (démarre T2), « Je pars en course », « Je pars nager » (natation non confirmée, cas de secours). Les transitions ont leur appui (règle « premier segment non confirmé » de l'ADR) ; un athlète qui ne touche son téléphone qu'en partant à vélo appuie deux fois en T1 (« Je sors de l'eau » puis « Je pars en vélo »). Autre option à trancher : un seul appui par sport qui confirmerait aussi la transition précédente.
3. **« Pris » / « Sauté »** gardés au vélo et à la course comme pour une séance simple (facultatifs, stock), et prises sans réponse marquées « Non confirmé » à la fin comme une séance de vélo. **Cumuls « réalisé / cible » retirés** pour un triathlon (et débits de séance du mode « prête ») : la cible linéaire sur toute la séance serait fausse pendant la natation.
4. **Réglages de rappel par segment** : intervalle et rythme du segment (écran Horaires), sinon défaut du sport / du profil, figés au démarrage ; option « gorgées » commune à la séance (profil), appliquée seulement là où l'on boit.
5. **Notification** : titre « Vélo · 0:23 » (temps dans le segment), chrono système = temps total ; pas de bouton de segment dans la notification.
6. Un triathlon **sans glucides** (format court ≤ 75 min) reste « consulté seulement » à l'accueil (pas de « Démarrer ») ; `canStart` l'autoriserait, l'entrée manque. À trancher si l'on veut le suivi des segments sans prise.

### Points pour l'architecte
- `session_segment.startedAt` suit la convention des heures prévues (`startedAt + pausedTotalMs + temps de séance`) : c'est l'heure réelle du début tant qu'aucune pause ne suit ; après une pause, elle est décalée de la pause (seul moyen, sans nouvelle colonne, de garder le temps de séance du début). L'export (085-f) écrit donc cette valeur. Une colonne « temps de séance au début » serait plus juste mais demanderait une migration 11 → 12.
- `docs/architecture.md` (§ rappels, « Triathlon … ticket 085-e — prévu ») est à passer en « livré » par l'architecte.

## Décisions du porteur (11/12/2026)
Elles **amendent l'ADR 014 § 4** (« le bouton confirme le premier segment non confirmé ; passage automatique à la durée prévue ») sur ces points ; l'ADR lui-même est à mettre à jour par l'architecte.
1. **Un seul appui par sport.** Pendant la natation ou T1, le bouton dit « Je pars à vélo » ; pendant le vélo ou T2, « Je pars courir ». Un appui confirme le départ du sport (et donc la fin de la transition qui le précède). Les transitions passent d'elles-mêmes, sans appui. Plus de « Je sors de l'eau » / « Je pose le vélo ».
2. **Segment plus long que prévu, avant la 1.1.0.** Le sport en cours ne passe plus automatiquement au suivant à sa durée prévue tant que l'athlète n'a pas appuyé, dans la limite d'environ + 50 % de la durée prévue du sport (au-delà, passage automatique). La natation compte comme démarrée par « Démarrer la séance ».
3. **Triathlon sans glucides démarrable** depuis l'accueil (et depuis les horaires) : on suit quand même les segments et l'eau.

Textes du PO appliqués (avis `docs/revues/2026-12-11-085e-po.md`) : `live_tri_start_bike` « Je pars à vélo », `live_tri_start_run` « Je pars courir », `live_tri_quiet_swim` « Rien à prendre pendant la natation. », `live_tri_quiet_transition` « Rien à prendre pendant la transition. » ; `live_tri_start_swim`, `live_tri_start_t1`, `live_tri_start_t2` retirées.

## Réalisation, 2e passe (11/12/2026, développeur)
### Axe de temps (`SegmentTimeline`)
- `LiveSegment` porte sa fin effective (`endMs`), sa fin à la durée prévue (`expectedEndMs`) et `held` (sport démarré par l'athlète : la natation dès que la séance a démarré, le vélo et la course quand leur `startedAt` est posé).
- Un sport `held` finit à l'appui du sport suivant, sinon à `début + durée × (1 + SPORT_OVERRUN_LIMIT)` (constante unique, 0,5, testée) ; un sport passé seul finit à sa durée prévue ; la course, dernier sport, n'a pas de marge. Les transitions suivent la fin du sport à leur durée prévue et sont closes par l'appui du sport suivant (durée nulle si l'appui tombe avant). L'heure posée sur une transition n'est plus lue.
- L'axe ne dépend pas de l'heure : sans appui, les prises du sport suivant sont **planifiées après la limite** (natation M de 32 min : vélo à 52 min au lieu de 36 ; vélo démarré au bouton sans « Je pars courir » : course après 75 × 1,5 min). L'appui recale tout. C'est ce qui empêche les rappels du vélo de sonner pendant la natation (remarque de la QA).
- `next(elapsedMs)` : premier sport après le segment en cours (vélo pendant natation/T1, course pendant vélo/T2, rien pendant la course ; après un passage seul au vélo, le bouton démarre la course).
- `projectedEndMs(elapsedMs)` : fin affichée (chrono, « fin dans ») sans la marge d'un sport en cours qui n'a pas dépassé sa durée prévue ; elle recule avec le dépassement.
- `prescribed(intakes)` : prises à leur heure effective sans les prises **en attente** tombées après la fin effective de leur segment (vélo écourté par « Je pars courir ») ; écran et contrôleur lisent ces prises.
### Rappels et contrôleur
- `LiveReminders.buildTriathlon` : rappels d'un segment gardés jusqu'à sa fin effective (`offset ≤ endMs`).
- `startNextSegment` : sport donné par `next` au temps de séance courant (pause comprise : temps figé).
- D2 : `SessionDao.resumeTriathlon` (séance + décalage des débuts) et `SessionDao.finishTriathlon` (décalage de la pause finale + prises « Non confirmé » + séance terminée), chacune `@Transaction`.
- D3 : à la fin, `markIntakesMissed` sur les seules prises prescrites des segments avec rappels pendant l'effort ; une prise en natation / transition ou retirée par « Je pars courir » reste « prévue » (comme BUG-208).
### Écran, notification, accueil
- Bloc segment : « Vélo · 23 min sur 1 h 15 », « Puis T2 dans 52 min » (format `SessionFormat.duration`, avis du PO § 4 : minutes passées à l'inférieur, restantes au supérieur) ; le compte à rebours disparaît quand un sport démarré par l'athlète dépasse sa durée prévue ; bouton « Je pars à vélo » / « Je pars courir » ; « Bois selon ta soif. » (`result_tri_drink_to_thirst`, texte déjà validé) sur un vélo ou une course sans prise.
- Notification : titre « Vélo · 23 min » (même format).
- Accueil : `SessionCapabilities.startsWithoutSchedule` (triathlon lisible sans glucides) ; étape `HeroStep.FOLLOW` : « Démarrer » + « Voir les conseils », icône « lecture » de la liste, disque « prête » du calendrier.
### Écarts / points ouverts
- « Démarrer » **depuis les horaires** pour un triathlon sans glucides : pas d'écran Horaires pour lui (`canSchedule` faux : aucun ravito, rien à placer) ; il démarre depuis l'accueil (bloc héros et icône « lecture » de la liste). Ouvrir l'écran Horaires sans ravito serait un autre ticket.
- « Suivre l'eau » d'un triathlon sans glucides = la phrase « Bois selon ta soif. » au vélo et en course, sans rappel (l'avis du PO : l'eau y est un repère sans rappel ; sans ravito, aucune boisson ni piste « boire en continu »).
- La marge ne s'applique qu'à un sport **démarré par l'athlète** (lecture de l'avis du PO : « quand le sport en cours a été démarré au bouton ») ; un vélo passé seul (natation sans appui jusqu'à sa limite) passe à T2 à sa durée prévue, sinon un athlète qui n'appuie jamais verrait la course reculer de deux marges.
- Conséquence assumée : un athlète qui appuie « Je pars à vélo » mais pas « Je pars courir » reçoit les rappels de course après la limite du vélo (+ 37,5 min en M). À relire par le PO.
- `session_segment.startedAt` de T1 / T2 n'est plus posé (aucun appui) : l'export (085-f) ne l'a pas ; la fin d'un sport = début du sport suivant. À noter pour l'architecte.
- Pas de message « Course démarrée · Annuler » après un appui (ticket de suite proposé par le PO, non fait).

### Comment tester (2e passe)
- `./gradlew :data:testDebugUnitTest --tests '*MultisportLiveSegmentsTest'`
- `./gradlew :app:testDebugUnitTest --tests '*SegmentTimelineTest' --tests '*TriathlonRemindersTest' --tests '*TriathlonLiveControllerTest' --tests '*TriathlonLiveScreenTest' --tests '*MultisportElsewhereTest' --tests '*HomeTriathlonNoCarbsTest'`
- Résultats de la suite complète : `docs/tests.md` § 147.5.

### À vérifier sur le S25 (2e passe, remplace la liste ci-dessus)
1. Triathlon M avec ravito et horaires : « Démarrer » depuis l'accueil et depuis Horaires ; « Natation · 0 min sur 32 min », « Puis T1 dans 32 min », « Rien à prendre pendant la natation. », bouton « Je pars à vélo » (≥ 48 dp, doigts mouillés).
2. Écran éteint, aucune vibration pendant la natation, même au-delà de 36 min (natation plus longue que prévu) ; à l'écran, la natation continue après 32 min sans compte à rebours ; notification « Natation · 40 min ».
3. « Je pars à vélo » en avance puis en retard (deux essais) : prochaine prise et fin prévue recalées ; premiers glucides ≥ 15 min après l'appui ; bouton devenu « Je pars courir ».
4. Sans appui : natation jusqu'à 48 min, puis « T1 » seul, puis « Vélo » (notification rafraîchie sous 30 s écran allumé).
5. Vélo plus long que prévu : rappels du vélo jusqu'au bout du plan, pas de passage à T2 avant l'appui ; « Je pars courir » : plus aucun rappel du vélo, la course recalée, aucun bouton.
6. Pause pendant la natation dépassée, puis reprise et « Je pars à vélo » : heures décalées de la pause seulement.
7. Arrêt : dans l'historique, prises du vélo et de la course sans réponse « Non confirmé » ; « Sauté » ne déplace ni n'alourdit la prise suivante.
8. Triathlon S sans glucides : « Démarrer » à l'accueil, « Bois selon ta soif. » au vélo et en course, aucune notification de prise.
9. « Annuler la séance », séance simple (vélo) et natation seule : inchangées.

## Revue + QA (11/12/2026)
**Verdict : vert** (un défaut corrigé dans la passe, commit `cb8219f` ; restes mineurs ci-dessous, aucun bloquant).

Branche relue : `git diff develop...HEAD` (83cdbbe). Suite complète JDK 21 relancée après correction : app 2 771 (201 ignorés), data 245 (1 ignoré), engine 744, network 153, **0 échec** ; spotless, `lintDebug`, `:engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` (`INTERVALS_CLIENT_ID=fake-xxx`) verts.

### Critères d'acceptation
| CA | Vérification | Résultat |
|---|---|---|
| Horaires sur l'axe global, prise rattachée à son segment | `SegmentTimelineTest` (débuts prévus, `segmentOf`, prise sans position), `TriathlonLiveControllerTest` « reminders only on the bike and the run… » | OK |
| `remindersDuringEffort` par segment : rien en natation / T1 / T2 ; vélo 15 / 0 (eau dès le départ) ; course 10 / 15 ; jamais `scheduleFor(session.sport)` | `TriathlonRemindersTest` (réglages du moteur + contre-épreuve séance simple, prise rangée en natation/transition sans rappel), `TriathlonLiveControllerTest` (rappels seulement à vélo et en course, premiers glucides ≥ 15 min de vélo, gorgées avant) | OK |
| Passage automatique à la durée prévue | `SegmentTimelineTest` « automatic passage… », `TriathlonLiveScreenTest` | OK |
| Bouton nommant le segment, premier non confirmé, `startedAt`, décalage en avance / en retard (horloge simulée), compatible pause | `TriathlonLiveControllerTest` « late… », « early… », « never skips… », « pause… », « an alarm in the bike fires… » ; `SegmentTimelineTest` (pause avant / pendant / après l'appui) ; `TriathlonLiveScreenTest` (libellés) | OK |
| Notification : segment et temps écoulé ; gorgées seulement là où l'on boit | `TriathlonLiveScreenTest` « persistent notification… » ; pas de boisson en course dans le test du contrôleur | OK (rafraîchissement 30 s du service : à voir sur le S25) |
| Prescrit sans demander de confirmer | Bouton sans boîte de confirmation (`TriathlonLiveScreenTest`) ; « Pris / Sauté » facultatifs conservés (point PO 3) | OK |
| Séance simple et natation seule inchangées (084-g) | `SwimmingRemindersTest` (aucune alarme ni service), `LiveSessionControllerTest`, `ScheduleSwimmingTest`, gardes `build` / `hydrationOf` | OK |

Tests ajoutés par la QA (`TriathlonLiveControllerTest`, +3) : échec du démarrage d'un triathlon (BUG-065, segments remis comme avant), processus tué puis relancé après un T1 en retard (décalage et alarmes conservés), arrêt pendant une pause (voir D1).

### Défauts
- **D1 (corrigé, `cb8219f`)** : séance arrêtée **en pause** : `finish` ajoutait la pause finale à `pausedTotalMs` sans décaler les débuts de segment confirmés ⇒ leur temps de séance reculait de la durée de cette pause (T1 lu à 27 min au lieu de 37). Corrigé : décalage de la pause finale comme à la reprise ; test « QA - stopped while paused… » rouge avant, vert après. Doc de `SessionSegmentEntity.startedAt` mise à jour (n'est plus « l'heure réelle » après une pause).
- **Lisibilité (corrigé, même commit)** : clé de boisson `h<position>.<n>` de `buildTriathlon` (mise en forme cassée par le formateur) réécrite en deux lignes.
- **D2 (mineur, ouvert)** : `resume` écrit la séance reprise puis décale les débuts de segment en deux écritures hors transaction ; un processus tué entre les deux laisse les débuts confirmés en avance de la pause (temps de séance). Suggestion : une méthode DAO `@Transaction` « reprise d'un triathlon ».
- **D3 (mineur, ouvert)** : `finish` marque « Non confirmé » toutes les prises `PENDING` selon `session.sport` (vélo pour un triathlon) ; une prise rangée en natation ou en transition (que l'écran Horaires ne produit pas aujourd'hui) le serait aussi, contrairement à BUG-208. À régler si les prises en transition arrivent.
- **Remarque PO (comportement voulu, à trancher)** : natation plus longue que prévu de plus que T1 ⇒ passage automatique au vélo pendant que l'athlète nage : les rappels de début de vélo (eau, gorgées) sonnent dans le sac de transition ; une prise notifiée dans cet intervalle n'est pas renotifiée après « Je sors de l'eau ». De même, après un passage automatique au vélo sans appui, le bouton affiche « Je sors de l'eau » et l'appui ramène l'écran sur T1 (règle « premier non confirmé » de l'ADR ; rejoint le point PO 2).

### Réponse au point du développeur (`startedAt` décalé par les pauses)
Cohérent partout où il est lu aujourd'hui : séance en cours (`SegmentTimeline.of` / `elapsedAt`), reprise et arrêt en pause (D1 corrigé), annulation et échec du démarrage (effacé / remis). La sauvegarde (`BackupSegment`) copie la valeur telle quelle avec `pausedTotalMs` de la séance : l'aller-retour export / import garde les mêmes temps de séance. Aucun écran d'historique ne la lit. Pour un futur lecteur qui voudrait l'heure murale réelle (export 085-f vers un service tiers, analyse), il faut passer par le temps de séance (`SegmentTimeline.elapsedAt`) ; à confirmer par l'architecte (ou colonne dédiée, migration 11 → 12).

### Non vérifié ici
Comportement sur téléphone (liste « À vérifier sur le S25 ») : notification rafraîchie toutes les 30 s, absence de vibration écran éteint, rendu du bloc segment. Pas de maquette du designer pour cet écran (point PO 1).

## Revue + QA (2e passe, 11/12/2026)
**Verdict : vert avec une réserve** : BUG-215 (majeure, non bloquante au sens de l'avis du PO sur l'« appui par erreur », mais à corriger avant la 1.1.0 ; correctif petit). Commit relu : `324f767`. Commit de la passe : tests ajoutés, commentaires périmés corrigés, BUG-215 ouvert.

Suite complète JDK 21 : app 2 790 (201 ignorés), data 247 (1 ignoré), engine 744, network 153, **0 échec** ; `spotlessCheck`, `lintDebug`, `:engine:check`, `assembleDebug` verts ; `INTERVALS_CLIENT_ID=fake-xxx` `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts.

### Points creusés
| Point | Vérification | Résultat |
|---|---|---|
| Natation dépassée : aucun rappel | `TriathlonLiveControllerTest` « swim longer than planned… » (aucune alarme avant 52 min, rien de montré à 46 min) | OK |
| Recalage après appui en avance / en retard | « late… 43 min », « early… 30 min » (prises, alarmes) ; `SegmentTimelineTest` | OK |
| Rappels du vélo retirés après « Je pars courir », jamais reportés | « Je pars courir early… » (3e prise retirée, course inchangée en grammes, gorgées ≤ appui) ; `TriathlonRemindersTest` ; filtres `prescribed` / `buildTriathlon` cohérents à la seconde près (relu) | OK |
| Pause pendant l'attente | « pause while the swim waits… » (contrôleur et axe) | OK |
| Relance du processus pendant une marge | **ajouté** `TriathlonLiveQaSecondPassTest` « process killed during the swim margin… » : natation conservée, alarmes identiques, appui ensuite recalé | OK |
| « Je pars à vélo » sans jamais « Je pars courir » | « the bike started by the athlete keeps its reminders… » ; **ajouté** « Je pars a velo without ever Je pars courir… » (`fireDue` minute par minute : prises de course seulement après 150,5 min, T2 entre la limite et la course) | OK (conséquence assumée, à relire par le PO) |
| Triathlon sans glucides : aucune notification de prise | `MultisportElsewhereTest`, `HomeTriathlonNoCarbsTest` ; **ajouté** « triathlon without carbs starts… » (gorgées activées : aucun rappel ni alarme, service publié, appuis et arrêt) | OK |
| Non-régression séance simple / natation seule / annulation | `LiveSessionControllerTest`, `SwimmingRemindersTest`, `ScheduleSwimmingTest`, « cancelling the triathlon… » ; `PlannedSessionStart` relu (règles 047 / 084-g inchangées hors triathlon sans glucides) | OK |
| D2 (`@Transaction` reprise / fin) | `SessionDao.resumeTriathlon` / `finishTriathlon` `open` + `@Transaction` ; `MultisportLiveSegmentsTest` (+2) | OK |
| D3 (« Non confirmé » vélo / course seulement) | « finish - only the intakes of the bike and the run… » (prise en natation et prise retirée restent prévues) | OK |
| Chaînes | `live_tri_start_swim/_t1/_t2` retirées et plus référencées ; tutoiement ; textes du PO appliqués ; pas d'autre langue | OK |
| Accessibilité minimale | bouton `FuelButtonSize.Large`, libellé = texte, ≥ 48 dp testé (`TriathlonLiveScreenTest`) ; « Démarrer » / « Voir les conseils » du héros avec `contentDescription` | OK |

### Défauts
- **Corrigé (commit de la passe)** : commentaires périmés après les décisions du porteur (« Je pars en vélo », « premier segment non confirmé », « un triathlon ne démarre pas ») dans `LiveSessionScreen.LiveScreenActions`, `LiveSessionViewModel.startNextSegment`, `LiveSessionController.start`.
- **BUG-215 (majeure, ouvert)** : double appui rapide sur « Je pars à vélo » (rebond, doigts mouillés) : le bouton devient aussitôt « Je pars courir » au même endroit, le 2e appui démarre la course ⇒ vélo de durée nulle, tous ses rappels retirés. Reproduit (300 ms). Piste : durée minimale du sport démarré au bouton avant d'accepter le suivant, ou anti-rebond. Voir `docs/tickets/BUG-215-triathlon-double-appui-saute-le-velo.md`.
- **Écart à valider par le porteur** : point 3 « démarrable depuis les horaires » non fait pour un triathlon sans glucides (pas d'écran Horaires sans ravito) ; démarrage depuis l'accueil seulement.
- **Remarque (comportement voulu, à relire par le PO)** : après la limite de la natation (48 min en M) le vélo passe seul à 52 min ; un athlète encore dans l'eau voit ensuite « Je pars courir » et ne peut plus recaler le départ du vélo.
- **Pour l'architecte** : `docs/architecture.md` § rappels (« premier segment non confirmé », « Je pars en vélo ») et ADR 014 § 4 à mettre à jour selon les décisions du 11/12.

### Non vérifié ici
Téléphone (liste « À vérifier sur le S25, 2e passe ») : rafraîchissement de la notification, vibrations écran éteint, rendu du bloc segment.
