# Ticket 085-e — Triathlon : séance en cours à segments

- **Statut** : En revue (11/12/2026)
- **Taille** : M
- **Dépendances** : 085-d
- **Parent** : 085 (ADR 014 § 4), 015 (séance en cours), 084-g (séance sans rappel)

## Objectif
Suivre un triathlon en cours : échéancier global, passage de segment automatique et recalage manuel.

## Critères d'acceptation
- [x] Horaires des prises sur l'axe de temps global (`scheduled_intake.plannedOffsetSec`), chaque prise rattachée à son segment (`segmentPosition`).
- [x] `remindersDuringEffort` lu par segment : aucun rappel ni vibration pendant la natation, T1 et T2 ; premiers glucides 15 min après le début du vélo (eau possible dès le départ), rien de bloqué en fin de vélo ; course : rien les 10 premières ni les 15 dernières minutes ; réglages pris dans le résultat du segment, jamais `scheduleFor(session.sport)`.
- [x] Passage automatique au segment suivant à la durée prévue.
- [x] Bouton qui nomme le segment qu'il démarre (« Je pars en vélo ») : confirme le premier segment non confirmé, pose son `startedAt` et décale les prises restantes de l'écart réel / prévu (testé avec une horloge simulée, en avance et en retard) ; compatible avec la pause.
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
