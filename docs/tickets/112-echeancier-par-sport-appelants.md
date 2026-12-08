# Ticket 112 — Échéancier et rappels branchés sur les règles du sport (`scheduleFor`)

- **Statut** : à faire — découpage de l'ADR 013 validé par le porteur (08/12/2026)
- **Taille** : S
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 111 (`SportRules`, `scheduleFor` fusionnés)

## Besoin
[ADR 013](../decisions/013-regles-par-sport-et-calcul-de-seance.md) § 2 « Ce qui reste appelé à part » : la composition, l'échéancier et les rappels restent appelés par l'appli (interactifs, liés aux produits), mais **avec les réglages effectifs du sport** (`parameters.scheduleFor(sport)`, `SessionResult.compositionTargets()`), sans aucune comparaison de sport dans l'appli. Pour le vélo, la course et le trail, `scheduleFor(sport) == schedule` : rien ne change.

## Critères d'acceptation
- [ ] CA1 : `feature/fueling/ScheduleViewModel.kt` construit `IntakeScheduler`, `HydrationRhythm`, la déduction de l'intervalle (`ScheduleMapping.inferInterval`) et les bornes de l'intervalle avec `parameters.scheduleFor(sport)` (sport de la séance ouverte) ; plus aucune lecture de `parameters.schedule`.
- [ ] CA2 : `reminders/LiveReminders.kt` (`HydrationRhythm`, `IntakeSchedule`, `ReminderPlanner`) utilise `scheduleFor(sport)` de la séance en cours ; recalcul après redémarrage toujours déterministe et identique.
- [ ] CA3 : `feature/fueling/ScheduleScreens.kt` : `IntervalSteps.bounds` reçoit les `ScheduleParameters` effectifs (fournis par l'état du ViewModel) au lieu de lire `parameters.schedule`.
- [ ] CA4 : `FuelingViewModel` obtient ses cibles par `SessionTargets.of` (qui passe par `compositionTargets()` depuis le 110) ; vérifier qu'il ne lit aucun réglage d'échéancier ; s'il en lit, le passer par `scheduleFor(sport)`.
- [ ] CA5 : **garde-fou de source** : hors de `engine/src/main`, aucune lecture de `parameters.schedule` / `.schedule` d'un `EngineParameters` dans le code livré. **Une seule exception nommée et justifiée** dans le test : `feature/settings/MethodFacts.kt` (page « méthode », générale, sans sport : elle décrit les règles communes ; sa déclinaison par sport relève du 084). Exemples fautif et valide.
- [ ] CA6 : **équivalence** : test qui vérifie `scheduleFor(sport) == schedule` pour chaque sport du catalogue avec `DEFAULT` et avec les jeux `parameters-v1.json` à `parameters-v7.json` du 109 (s'il n'est pas déjà couvert par le 111, CA6).
- [ ] CA7 : **non-régression** — corpus figé du 109 **vert sans modification** du dossier `golden/engine-v7/` ni de son empreinte ; tests existants de l'échéancier, des rappels et de la composition (`ScheduleViewModelTest`, `ScheduleQaTest`, tests de `LiveReminders`, `FuelingViewModelTest`…) verts **sans changer leurs valeurs attendues**.
- [ ] CA8 : **aucun changement visible pour l'utilisateur** : mêmes horaires de prises, mêmes repères de boisson, mêmes rappels et mêmes bornes du compteur d'intervalle (5–120 min) pour le vélo, la course et le trail ; aucun fichier de `app/src/main/res` modifié ; `ENGINE_VERSION` reste 7 ; schémas Room et format d'export inchangés.
- [ ] CA9 : `docs/architecture.md` § 4 (package `session` de `:engine`, `SportRules`) et § 6 (porte d'entrée `SessionEngine`, bloc `sportRules`, `scheduleFor`, règle de partage catalogue / `SportRules`) à jour, avec une ligne d'historique ; l'en-tête cite l'ADR 013 comme **acceptée**.
- [ ] CA10 : `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte.

## Contre-épreuves attendues
1. Remettre `parameters.schedule` dans `ScheduleViewModel.kt` ⇒ garde-fou CA5 rouge.
2. Mutation temporaire de `defaultFor(TRAIL)` avec `intakeIntervalMinutes = 30` ⇒ un test de `ScheduleViewModel` (ou de `LiveReminders`) **qui ouvre une séance de trail** constate des prises toutes les 30 min — preuve que le sport est bien lu par l'appelant ; corpus 109 rouge en même temps. Retirer la mutation.
3. Retirer `MethodFacts.kt` de la liste d'exceptions ⇒ garde-fou rouge (l'exception est réelle et unique).
Consigner chaque message d'échec, puis retirer la mutation.

## Fichiers concernés
- Modifiés : `app/.../feature/fueling/ScheduleViewModel.kt`, `app/.../feature/fueling/ScheduleScreens.kt`, `app/.../reminders/LiveReminders.kt`, éventuellement `app/.../feature/fueling/FuelingViewModel.kt` (CA4).
- Nouveau : garde-fou `app/src/test/kotlin/app/fuel/ScheduleParametersGuardTest.kt` (nom indicatif).
- Documentation : `docs/architecture.md` § 4 et § 6, historique.

## Hors périmètre
- Toute règle non commune (natation, 084) et la caractéristique `remindersDuringEffort` (084).
- La préférence d'intervalle du profil face à une règle de sport (PO, 084).
- La page « méthode » par sport (084).
- La salinité de la sueur (fiche 113 différée).

## Note de la revue + QA du 109 (08/12/2026)
`GoldenSnapshot` (tests du 109) calcule `schedule` et l'échéancier avec `parameters.schedule`. Tant que l'adaptateur du test n'utilise pas `parameters.scheduleFor(case.request.sport)`, une régression de l'échéancier **par sport** laisserait le corpus vert. Le 111 doit donc faire ce changement dans `GoldenSnapshot` (sans toucher au dossier `golden/` ni à son empreinte), et ses contre-épreuves « corpus rouge sur `schedule` » doivent être rejouées après ce changement. Le 112 s'appuie dessus.

## Note de la revue + QA du 111 (08/12/2026)
- **Prêt côté moteur** : `EngineParameters.scheduleFor(sport)` existe et renvoie un objet **égal** à `schedule` pour les règles communes (bloc `sportRules` vide des séances d'avant le 111, ou bloc `DEFAULT` complet) ; le corpus figé calcule déjà `schedule` et l'échéancier avec `scheduleFor(case.request.sport)` (D3 du 111). CA6 du 112 : l'équivalence `scheduleFor(sport) == schedule` sur `DEFAULT` et les jeux `parameters-v1.json` à `v7.json` est **déjà couverte** par `SportRulesCompatibilityTest` et `SportRulesTest` (111) : la citer plutôt que la dupliquer.
- **Piste « boire en continu »** : elle n'est **pas** dans `ScheduleParameters` (écart accepté du 111 : un champ de plus changerait le bloc `schedule` figé par le corpus v7). Elle se lit dans `parameters.rulesFor(sport).continuousHydration` (vrai pour les trois sports) ; le 112 n'a rien à brancher pour elle (aucun lecteur avant le 084), mais le garde-fou du CA5 ne doit pas interdire `rulesFor`.
- **Contre-épreuve 2 du 112** : rejouée au 111 sur la course (`defaultFor(RUNNING)` à 30 min) ; corpus rouge sur `expected.schedule.defaultIntervalMinutes` et `expected.plan.intakes[…].intervalMinutes` des seuls cas course. Pour le 112, le test rouge attendu est en plus celui d'un ViewModel / de `LiveReminders` qui ouvre une séance du sport muté.
- **Paramètres illisibles** : `storedParameters()` retombe sur `EngineParameters.DEFAULT` quand le JSON enregistré est illisible (par exemple une clé de sport inconnue, voir la limite du 111). L'échéancier d'une telle séance utilisera alors `DEFAULT.scheduleFor(sport)` : sans effet tant que les trois sports ont les règles communes, à garder en tête pour le 084.
