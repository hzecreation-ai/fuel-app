# Ticket 112 — Échéancier et rappels branchés sur les règles du sport (`scheduleFor`)

- **Statut** : **revue + QA vertes, prêt pour PR** (08/12/2026) — découpage de l'ADR 013 validé par le porteur (08/12/2026)
- **Taille** : S
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 111 (`SportRules`, `scheduleFor` fusionnés)

## Besoin
[ADR 013](../decisions/013-regles-par-sport-et-calcul-de-seance.md) § 2 « Ce qui reste appelé à part » : la composition, l'échéancier et les rappels restent appelés par l'appli (interactifs, liés aux produits), mais **avec les réglages effectifs du sport** (`parameters.scheduleFor(sport)`, `SessionResult.compositionTargets()`), sans aucune comparaison de sport dans l'appli. Pour le vélo, la course et le trail, `scheduleFor(sport) == schedule` : rien ne change.

## Critères d'acceptation
- [x] CA1 : `feature/fueling/ScheduleViewModel.kt` construit `IntakeScheduler`, `HydrationRhythm`, la déduction de l'intervalle (`ScheduleMapping.inferInterval`) et les bornes de l'intervalle avec `parameters.scheduleFor(sport)` (sport de la séance ouverte) ; plus aucune lecture de `parameters.schedule`.
- [x] CA2 : `reminders/LiveReminders.kt` (`HydrationRhythm`, `IntakeSchedule`, `ReminderPlanner`) utilise `scheduleFor(sport)` de la séance en cours ; recalcul après redémarrage toujours déterministe et identique.
- [x] CA3 : `feature/fueling/ScheduleScreens.kt` : `IntervalSteps.bounds` reçoit les `ScheduleParameters` effectifs (fournis par l'état du ViewModel) au lieu de lire `parameters.schedule`.
- [x] CA4 : `FuelingViewModel` obtient ses cibles par `SessionTargets.of` (qui passe par `compositionTargets()` depuis le 110) ; vérifier qu'il ne lit aucun réglage d'échéancier ; s'il en lit, le passer par `scheduleFor(sport)`.
- [x] CA5 : **garde-fou de source** : hors de `engine/src/main`, aucune lecture de `parameters.schedule` / `.schedule` d'un `EngineParameters` dans le code livré. **Une seule exception nommée et justifiée** dans le test : `feature/settings/MethodFacts.kt` (page « méthode », générale, sans sport : elle décrit les règles communes ; sa déclinaison par sport relève du 084). Exemples fautif et valide.
- [x] CA6 : **équivalence** : test qui vérifie `scheduleFor(sport) == schedule` pour chaque sport du catalogue avec `DEFAULT` et avec les jeux `parameters-v1.json` à `parameters-v7.json` du 109 (s'il n'est pas déjà couvert par le 111, CA6).
- [x] CA7 : **non-régression** — corpus figé du 109 **vert sans modification** du dossier `golden/engine-v7/` ni de son empreinte ; tests existants de l'échéancier, des rappels et de la composition (`ScheduleViewModelTest`, `ScheduleQaTest`, tests de `LiveReminders`, `FuelingViewModelTest`…) verts **sans changer leurs valeurs attendues**.
- [x] CA8 : **aucun changement visible pour l'utilisateur** : mêmes horaires de prises, mêmes repères de boisson, mêmes rappels et mêmes bornes du compteur d'intervalle (5–120 min) pour le vélo, la course et le trail ; aucun fichier de `app/src/main/res` modifié ; `ENGINE_VERSION` reste 7 ; schémas Room et format d'export inchangés.
- [x] CA9 : `docs/architecture.md` § 4 (package `session` de `:engine`, `SportRules`) et § 6 (porte d'entrée `SessionEngine`, bloc `sportRules`, `scheduleFor`, règle de partage catalogue / `SportRules`) à jour, avec une ligne d'historique ; l'en-tête cite l'ADR 013 comme **acceptée**.
- [x] CA10 : `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte.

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

## Réalisation (développeur, 08/12/2026)
Branche `refactor/112-echeancier-par-sport` (depuis `develop` `4fbf58f`). Détail des tests : [tests.md § 123](../tests.md).

### Ce qui a été fait, par critère
- **CA1** : `ScheduleViewModel` calcule `parameters.scheduleFor(session.sport)` au chargement et s'en sert pour `IntakeScheduler`, `HydrationRhythm`, `ScheduleMapping.inferInterval`, `ScheduleMapping.fromSaved` et les bornes de l'intervalle (`inIntervalRange` prend désormais un `ScheduleParameters`). Nouveau champ `ScheduleUiState.scheduleParameters` (réglages effectifs ; avant chargement : `ScheduleParameters()`, les réglages communs). Aucune comparaison de sport.
- **CA2** : `LiveReminders.hydrationOf` et `build(details, …)` passent par `scheduleOf(details)` = `storedParameters().scheduleFor(session.sport)` (même source à chaque recalcul) ; le cœur `build(rows, …)` reçoit `scheduleParameters: ScheduleParameters` au lieu d'un `EngineParameters` (seul appel de test adapté : `LiveRemindersTest`, mêmes valeurs attendues).
- **CA3** : `IntervalSteps.bounds(ScheduleParameters)` reçoit `state.scheduleParameters` ; `ScheduleIntervalStepsTest` adapté (mêmes valeurs, vérifié pour chaque sport).
- **CA4** : vérifié par lecture : `FuelingViewModel` lit `parameters.composition` (`PlanComposer`) et ses cibles par `SessionTargets.of` → `compositionTargets()` ; **aucun réglage d'échéancier** : rien à changer.
- **CA5** : `app/src/test/kotlin/app/fuel/ScheduleParametersGuardTest.kt` (modules `app`, `data`, `network`, `src/main`) : signale `receveur.schedule` / `?.schedule` (receveur `p`, `DEFAULT` ou nom contenant « param », appel compris : `storedParameters().schedule`) et `EngineParameters::schedule` ; n'interdit ni `scheduleFor`, ni `rulesFor`, ni `state.schedule`, `scheduler.schedule(…)`, `facts.schedule`. **Une seule exception**, `feature/settings/MethodFacts.kt`, nommée et justifiée ; un test vérifie qu'elle est unique et réelle (le fichier lit bien `parameters.schedule`). Exemples fautif (8 formes) et valide. Limite documentée : un `EngineParameters` rangé sous un autre nom (`it.schedule`, `with(p) { schedule }`) échappe au contrôle textuel.
- **CA6** : déjà couvert par le 111 — `SportRulesCompatibilityTest` (`:app`, jeux `parameters-v1.json` à `v7.json` : `scheduleFor(…) == schedule` pour chaque sport) et `SportRulesTest` (`:engine`, `DEFAULT`) ; non dupliqué. `ScheduleBySportTest` ajoute l'égalité côté ViewModel pour chaque sport du catalogue.
- **CA7** : corpus figé vert, `golden/engine-v7/` intact (`git diff 4fbf58f -- app/src/test/resources/golden` vide) ; tests existants verts, aucune valeur attendue changée (seules les expressions d'appel de `LiveRemindersTest` et `ScheduleIntervalStepsTest` changent).
- **CA8** : `ScheduleBySportTest` (Robolectric, Room en mémoire) : pour vélo, course et trail, mêmes horaires (20, 40, 80, 100 min), bornes 5–120, réglages effectifs = bloc `schedule` ; et, avec des paramètres enregistrés construits dans le test (`sportRules[TRAIL] = SportRules(noCarbFirstMinutes = 30.0)`), le trail suit sa règle (première prise ≥ 30 min) pendant que le vélo garde les règles communes. Aucun fichier de `app/src/main/res`, `ENGINE_VERSION` (7), Room ni export modifiés.
- **CA9** : `docs/architecture.md` § 4 (`SportRules` à la racine de `:engine`, contenu de `session/`, règle de partage catalogue / `SportRules`, retrait de `canFuelDuringEffort` reporté), § 6.0 (appelants sur `scheduleFor`, garde-fou), § 6.5, ligne d'historique 0.19 ; l'en-tête citait déjà l'ADR 013 comme acceptée.
- **CA10** : suite locale verte (voir plus bas) ; CI à constater sur la PR.

### Écart à la fiche (signalé)
- **`feature/session/EngineTexts.kt` modifié** (fichier hors de la liste de la fiche) : `InputError.formatArgs` / `text` lisaient `p.schedule` (bornes de l'intervalle, nombre maximal de prises, rythmes de la piste) pour les textes des erreurs de l'échéancier. Sans changement, le garde-fou aurait demandé une **seconde** exception. Ces fonctions reçoivent maintenant un paramètre `schedule: ScheduleParameters` (défaut `ScheduleParameters()`, les réglages communs) ; l'écran des horaires, seul endroit où ces erreurs surviennent (`IntakeScheduler`, `HydrationRhythm`, `ScheduleViewModel`), passe `state.scheduleParameters`. Textes identiques (ces champs ne sont pas surchargés par `scheduleFor`). Au passage, la branche `HYDRATION_RHYTHM_OUT_OF_RANGE` en double (inaccessible) du `when` a été supprimée.
- `ScheduleViewModel` garde `IntakeScheduler()` / `HydrationRhythm()` comme valeurs initiales (réglages par défaut du moteur) : remplacées au chargement avant tout usage (toutes les actions exigent une séance chargée).

### Contre-épreuves (mutations temporaires, retirées ; `git diff` vérifié vide sur le code de production)
| # | Mutation | Résultat |
|---|---|---|
| 1 | `scheduler = IntakeScheduler(parameters.schedule)` dans `ScheduleViewModel.kt` | `ScheduleParametersGuardTest` rouge : « Lecture de `parameters.schedule` hors de `:engine` (ticket 112, ADR 013) : passer par `parameters.scheduleFor(sport)` expected:<[]> but was:<[app/ScheduleViewModel.kt:193 : parameters.schedule]> » |
| 2 | `defaultFor(TRAIL)` = `SportRules(intakeIntervalMinutes = 30.0)` | `ScheduleBySportTest` rouge sur le trail : « TRAIL expected:<ScheduleParameters(defaultIntervalMinutes=20.0, …)> but was:<ScheduleParameters(defaultIntervalMinutes=30.0, …)> » ; corpus rouge en même temps : « {grid-trail=125, durations=21, weather=62, profiles=48, invalid=11, random=349} : 3800 écart(s) ; grid-trail-0001 : expected.plan.intakes[0].intervalMinutes : attendu 20.0, obtenu 30.0 … » (cas trail seulement). **Les horaires du ViewModel restent toutes les 20 min** : l'intervalle de l'écran vient de la séance ou du **profil** (20 min par défaut), pas de `defaultIntervalMinutes` ; la préférence du profil face à une règle de sport est hors périmètre (PO, 084). Les prises « toutes les 30 min » attendues par la fiche ne peuvent donc pas apparaître avant le 084. |
| 2 bis | `defaultFor(TRAIL)` = `SportRules(noCarbFirstMinutes = 30.0)` (champ de `scheduleFor` que l'écran applique) | `ScheduleBySportTest` rouge, horaires du trail déplacés : « TRAIL expected:<[20.0, 40.0, 80.0, 100.0]> but was:<[40.0, 60.0, 80.0, 100.0]> » — preuve que l'appelant lit le sport ; corpus rouge (3 460 écarts, familles trail seulement : « grid-trail-0001 : expected.plan.intakes[0].intakes[0][0] : attendu 40.0, obtenu 60.0 … ») |
| 3 | `EXCEPTIONS = emptyList()` (retrait de `MethodFacts.kt`) | `ScheduleParametersGuardTest` rouge (2) : « une seule exception (ticket 112, CA5) expected:<1> but was:<0> » et « … but was:<[app/MethodFacts.kt:146 : parameters.schedule]> » |

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests 'app.fuel.ScheduleParametersGuardTest' --tests 'app.fuel.feature.fueling.ScheduleBySportTest' --tests 'app.fuel.feature.fueling.*' --tests 'app.fuel.reminders.*' --tests 'app.fuel.domain.golden.*' --tests 'app.fuel.domain.SportRulesCompatibilityTest'`.
- Suite complète : `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` — **verte** (app 2 302 tests dont 166 ignorés, data 190 (1), engine 550, network 143 ; 0 échec).
- À l'écran : rien ne change (horaires, repères de boisson, rappels, compteur 5–120 min, textes d'erreur).

## Revue + QA (08/12/2026)
**Verdict : prêt pour PR.** Aucun défaut bloquant ; un manque de test comblé en revue. Détail : [tests.md § 123.3](../tests.md).

### Revue
- **ADR 013 § 2 respectée** : `ScheduleViewModel` (`IntakeScheduler`, `HydrationRhythm`, `inferInterval`, `fromSaved`, bornes) et `LiveReminders` (`HydrationRhythm`, `IntakeSchedule`, `ReminderPlanner`) lisent `storedParameters().scheduleFor(session.sport)` ; aucune comparaison de sport. L'échéancier relu de l'état sauvegardé (`fromStored`) garde les réglages enregistrés avec lui (déjà effectifs).
- **`LiveReminders`** : `scheduleOf(details)` ne dépend que de la séance enregistrée (paramètres sérialisés + sport) : recalcul déterministe après redémarrage, bon sport. Aucun champ lu par `HydrationRhythm` / `ReminderPlanner` n'est surchargé par `scheduleFor` aujourd'hui : pas de test observable par sport possible avant le 084 (revue de code seulement).
- **`EngineTexts.kt` (hors liste)** : écart accepté. Les trois erreurs concernées ne sont produites que par `IntakeScheduler` / `HydrationRhythm` (et `ScheduleViewModel.saveIntervalAsDefault`), donc seulement sur l'écran des horaires, qui passe `state.scheduleParameters` (`Problems`, `EditErrors`). Les autres appelants (`FuelingScreens`, `NewSessionScreens`) affichent des erreurs de composition ou de calcul qui ne lisent pas `schedule` : le défaut `ScheduleParameters()` y est sans effet. Textes identiques : `scheduleFor` ne surcharge ni les bornes de l'intervalle, ni `maxIntakes`, ni les rythmes. La branche `HYDRATION_RHYTHM_OUT_OF_RANGE` supprimée était un doublon exact de la précédente dans le même `when` : inaccessible (Kotlin prend la première branche).
- **Garde-fou `ScheduleParametersGuardTest`** : recherche large faite (`\.schedule` dans `app/src/main`, `app/src/debug` (ressources seules), `data`, `network`) : seule lecture d'un `EngineParameters` = `MethodFacts.kt:146` (exception) ; aucun `with(parameters) { schedule }`, `it.schedule` sur un `EngineParameters`, ni `run`/`apply` sur des paramètres. Le garde-fou n'a donc pas d'angle mort dans le code actuel ; sa limite (nom de receveur) est documentée.
- **Contre-épreuve 2** : acceptable. L'intervalle de l'écran et des rappels vient de la séance, sinon du profil (20 min) ; l'arbitrage profil / règle du sport est explicitement hors périmètre (PO, 084). La variante 2 bis (`noCarbFirstMinutes`) prouve que l'appelant lit le sport. **À reprendre au 084** : brancher `scheduleFor(sport).defaultIntervalMinutes` selon la décision du PO, et rejouer alors la contre-épreuve 2 telle qu'écrite.

### Corrigé en revue
- Pas de test du nouveau paramètre `schedule` de `InputError.formatArgs` / `text` : ajout de `EngineStringsTest.schedule error texts quote the effective schedule parameters` (bornes 7,5–60, 42 prises, rythmes 10, 30 ; défaut 5–120).

### QA — critères
| CA | Vérification | Résultat |
|---|---|---|
| CA1 | lecture de `ScheduleViewModel` ; `ScheduleBySportTest` ; contre-épreuve 1 rejouée (« … but was:<[app/ScheduleViewModel.kt:193 : parameters.schedule]> ») | OK |
| CA2 | lecture de `LiveReminders` ; `LiveRemindersTest`, `HistoryQaTest` verts, valeurs inchangées | OK (par revue, voir ci-dessus) |
| CA3 | `IntervalSteps.bounds(state.scheduleParameters)` ; `ScheduleIntervalStepsTest` | OK |
| CA4 | `FuelingViewModel` : `parameters.composition` et `SessionTargets.of` seulement | OK |
| CA5 | garde-fou + recherche large ; exception unique et réelle | OK |
| CA6 | couvert par `SportRulesTest`, `SportRulesCompatibilityTest` (111) | OK |
| CA7 | `git diff 4fbf58f -- app/src/test/resources` vide ; seuls tests existants modifiés : `LiveRemindersTest`, `ScheduleIntervalStepsTest` (expressions d'appel, mêmes valeurs) ; `EngineStringsTest` : ajout seul | OK |
| CA8 | `git diff 4fbf58f -- app/src/main/res engine data network` vide ; `ENGINE_VERSION = 7` | OK |
| CA9 | `docs/architecture.md` § 4, § 6, historique 0.19 | OK |
| CA10 | suite locale verte (ci-dessous) ; CI à constater sur la PR | OK en local |

Contre-épreuves rejouées : 1 (garde-fou rouge), 2 (`intakeIntervalMinutes = 30` sur le trail : `ScheduleBySportTest` rouge sur l'égalité des réglages, horaires restés à 20 min ; corpus rouge, 3 800 écarts, « grid-trail-0001 : expected.plan.intakes[0].intervalMinutes : attendu 20.0, obtenu 30.0 »), 2 bis (`noCarbFirstMinutes = 30` : « TRAIL expected:<[20.0, 40.0, 80.0, 100.0]> but was:<[40.0, 60.0, 80.0, 100.0]> »). Mutations retirées, `git status` propre.

Suite `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` : **verte** (app 2 303 tests dont 166 ignorés, data 190 (1 ignoré), engine 550, network 143 ; 0 échec).
