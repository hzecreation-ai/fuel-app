# Ticket 084-g — Natation : plan d'eau libre, séance en cours sans rappel, carte accompagnateur

- **Statut** : à faire
- **Taille** : M
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 084-f ; maquettes 084-a (« carte accompagnateur », « séance en cours ») validées ; **réponses du PO** aux questions 1, 13 et 14
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — décisions D5, D8

## Objectif
Pour une séance d'eau libre avec ravitaillement : composer le plan, placer les prises au rythme de la natation, et le présenter en une carte lisible par l'accompagnateur, sans aucune notification. Pour une séance sans prise : aucun plan, aucun rappel.

## Critères d'acceptation
- [ ] CA1 — **Séance sans prise** (`intakesDuring = None`) : la carte de séance (accueil, historique) n'offre ni « Ravito » ni « Horaires » ; démarrer la séance ne programme aucune alarme.
- [ ] CA2 — **Intervalle** : selon la réponse du PO (Q1), l'intervalle par défaut d'une séance de natation vient de `scheduleFor(sport).defaultIntervalMinutes` (règle du sport) ou de la préférence du profil, et le compteur de l'écran des horaires est modifiable ou non. Lecture **sans comparaison de sport** (la règle se lit dans les paramètres enregistrés). La contre-épreuve 2 du 112 (`intakeIntervalMinutes = 30` sur un sport ⇒ horaires toutes les 30 min dans `ScheduleViewModel` et `LiveReminders`) est rejouée telle qu'écrite et doit rougir.
- [ ] CA3 — **Boissons en prises** : quand `rulesFor(sport).continuousHydration` est faux, pas de piste « boire en continu » ni de mots de contenant ; les boissons du plan sont placées aux prises par `IntakeScheduler`. Eau libre 3 h : prises toutes les 30 min (ou selon Q1), première entre 45 et 60 min, aucune dans la fenêtre de fin (Q2) (CA8, CA9 du 084).
- [ ] CA4 — **Composition** : `PlanComposer` avec `compositionTargets()` (cibles du moteur, plafond 60 / 90 g/h et 400 mL/h compris) ; préférence éventuelle pour les boissons et limite de gels selon Q13 : si le PO la demande, l'architecte précise ici, avant réalisation, le paramètre versionné du moteur qui la porte (jamais une règle dans l'écran) ; sinon la proposition actuelle s'applique telle quelle.
- [ ] CA5 — **Aucune notification** pendant une séance de natation (CA16 du 084) : `LiveReminders` / `ReminderScheduler` lisent `Sport.remindersDuringEffort` (premier lecteur) : aucune alarme exacte, aucune notification de prise ni de boisson ; le démarrage ne demande ni l'autorisation des alarmes exactes ni celle des notifications pour ce sport. Le service de premier plan n'est lancé que s'il a quelque chose à rappeler (à vérifier dans `LiveSessionService`). Vélo, course et trail : rappels identiques (tests existants verts sans changement de valeur attendue).
- [ ] CA6 — **Carte accompagnateur** (maquette 084-a) : heure de chaque prise (à partir de l'heure de départ prévue, ou réelle selon Q14) et quantité (produit, g de glucides, mL), mots « gel dans la combinaison » / « boisson tendue par l'accompagnateur » selon le type de produit ; lisible en plein soleil (contraste AA), cibles ≥ 48 dp, libellés sur les icônes. L'appli prescrit : pas de suivi de ce qui est pris par le nageur.
- [ ] CA7 — Tests : `ScheduleViewModel` et `LiveReminders` avec une séance d'eau libre (horaires, aucun rappel), une séance de piscine (aucun plan) ; composition eau libre 3 h ; capture de la carte accompagnateur ; garde-fous `SportCatalogGuardTest` et `ScheduleParametersGuardTest` verts.
- [ ] CA8 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte ; essai sur le S25 (aucune notification pendant une séance de natation démarrée).

## Fichiers concernés
`app/.../feature/fueling/ScheduleViewModel.kt`, `ScheduleScreens.kt`, `ScheduleTimelineView.kt`, `FuelingViewModel.kt`, `reminders/LiveReminders.kt`, `reminders/ReminderScheduler.kt`, `reminders/LiveSessionService.kt`, `feature/live/LiveSessionScreen.kt`, démarrage de séance (`navigation/` StartSession), cartes de séance de l'accueil et de l'historique ; éventuellement `:engine` `CompositionParameters` (Q13) ; tests.

## Hors périmètre
Import Intervals.icu (084-h) ; segments du triathlon (085-e).
