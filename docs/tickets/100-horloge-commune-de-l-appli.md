# Ticket 100 — Horloge commune de l'appli pour tous les écrans et services

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — issu de la revue + QA du 090 (03/12/2026), accord du porteur le 03/12/2026
- **Taille** : S
- **Priorité** : 3 (basse à moyenne)
- **Dépendances** : après 090 (aide d'attente commune, `TestClocks`, garde-fou `TestClockGuardTest`)

## Contexte
Le 090 a fixé l'horloge de tous les tests. Mais plusieurs composants de l'appli lisent encore l'heure du système au lieu de l'horloge commune `AppContainer.clock`. Les parcours de l'appli complète (`MainScaffold`) restent donc calés sur midi du jour réel (`TestClocks.noonToday()`, seule exception du garde-fou). Selon l'heure du passage, une séance « à midi » est passée ou future pour ces écrans.

Composants concernés (relevés par le développeur et la QA du 090, à revérifier) :
- `HistoryViewModel`
- `NewSessionViewModel` (construit dans `FuelApp`)
- `IntervalsPick`, `IntervalsSettings`
- `ReminderScheduler`
- `ReplanViewModel`, `SessionReplanner`
- `HomeScreen` (`today = LocalDate.now()` par défaut)
- `LiveSessionService` (`System.currentTimeMillis()`)

La plupart des constructeurs ont déjà un paramètre `clock` avec une valeur par défaut : il s'agit surtout de câblage depuis `AppContainer` / `FuelApp`.

## Critères d'acceptation
- [x] CA1 : tous ces composants reçoivent l'horloge de `AppContainer` ; plus aucune lecture de l'heure système dans le code de production hors de `AppContainer` (liste d'exceptions justifiée, par exemple l'horloge temps réel des alarmes si elle est nécessaire).
- [x] CA2 : un garde-fou signale une lecture de l'heure système dans le code de production (même principe que `TestClockGuardTest`).
- [x] CA3 : l'exception `TestClocks.noonToday()` disparaît ; les parcours `MainScaffold` passent à `TestClocks.fixed()`.
- [ ] CA4 : aucun changement de comportement visible ; rappels et séance en cours inchangés (vérifiés sur le S25).
- [ ] CA5 : si l'un des autres tests de durée à seuil absolu échoue en CI, la méthode du BUG-176 lui est appliquée (comparaison à une référence mesurée en alternance).

## Réalisation (developpeur, 03/12/2026)

Branche `feature/100-horloge-commune`, partie de `integration/vague3` (930c4b0 : develop + 091 + 092). Aucun fichier déplacé ni renommé (le 094 déplace des classes vers `app.fuel.domain`) : seuls des paramètres et du câblage changent.

### Liste revérifiée (CA1)
Relevé par recherche dans `app`, `data`, `network`, `engine` (`src/main`), puis par le garde-fou. En plus de la liste de la fiche : `FeedbackViewModel`, `HomeViewModel`, `SessionPrecalculator`, `IntervalsPlannedWorkoutSource`, `DataSettingsViewModel`, `LiveSessionRoute`, `UpcomingWorkoutsRepository`, `OpenMeteoClient` (décide « passé / futur » de la météo, cause du BUG-183), dépôts du module `:data` (`SessionRepository.history` filtre sur « maintenant »), `DataBackup`, et `startText` du bandeau Intervals.icu du résultat (`LocalDate.now(zone)`, trouvé par le garde-fou). `HomeScreen` : la route de l'accueil ne passait ni `today` ni `clock` (horloge système en production).

### Fait
- **`AppContainer.clock`** : seule lecture de l'heure système de la production (KDoc mise à jour). Il la passe à `DataModule` (`{ clock.millis() }`, lu à chaque appel), `LiveSessionController` (donc `ReminderScheduler`), `OpenMeteoClient`, `IntervalsPlannedWorkoutSource`, `UpcomingWorkoutsRepository`, `SessionPrecalculator`.
- **`DataModule(context, clock)`** : horloge passée à `SessionRepository`, `ProductRepository`, `PlanTemplateRepository`, `DataBackup`.
- **Valeur par défaut système retirée** (horloge obligatoire, le compilateur vérifie le câblage) : `HistoryViewModel`, `FeedbackViewModel`, `ReplanViewModel`, `HomeViewModel`, `IntervalsPlannedWorkoutSource`, `NewSessionViewModel`, `SessionPrecalculator`, `SessionReplanner`, `IntervalsSettingsViewModel`, `DataSettingsViewModel`, `ReminderScheduler.wallClock`, `LiveSessionRoute`, `HomeScreen.clock`.
- **Navigation** (`ui/navigation/`) : `HistoryGraph` (historique, ressenti), `HomeGraph` (accueil : `clock`), `LiveGraph`, `SessionGraph` (nouvelle séance et modification), `SettingsGraph` (Intervals.icu, Mes données) passent `container.clock`.
- **`HomeScreen`** : `today` devient facultatif (`null` = jour de `clock`, recalculé à chaque minute pleine comme l'ancien `LocalDate.now()` par défaut, donc passage de minuit inchangé) ; les tests peuvent toujours l'imposer.
- **Résultat Intervals.icu** : `ResultContent(today = …)` → `ResultSourceBanners` → `startText` ; la nouvelle séance passe `viewModel.today` (horloge commune). Sans `today` (aperçus), la date est écrite en entier.
- **`LiveSessionService`** : heure de la notification lue sur `container.clock`.
- **Exceptions justifiées** (listées dans le garde-fou) :
  - `AppContainer.kt` : `Clock.systemDefaultZone()`, l'horloge commune ;
  - `SystemClock.elapsedRealtime` dans `ReminderScheduler` / `LiveSessionController` (alarmes `ELAPSED_REALTIME_WAKEUP`, ADR 003, dérive RAP-1) et `elapsedRealtimeNanos` dans `CoarseLocationProvider` (âge de la position, même base que `Location`) : ce n'est pas une heure, rien ne change ;
  - valeurs par défaut gardées pour les tests de leur module : `LiveSessionController`, `UpcomingWorkoutsRepository`, `SessionRepository`, `ProductRepository`, `PlanTemplateRepository`, `DataBackup`, `OpenMeteoClient` (environ 200 constructions dans les tests, et `OfflineJourneyTest` partagé avec BUG-183). Le garde-fou n'accepte la lecture qu'en valeur par défaut d'un paramètre **et** vérifie que chaque construction de ces classes en production passe une horloge.
- Les fuseaux (`ZoneId.systemDefault()` pour l'affichage) ne sont pas une lecture de l'heure : inchangés, hors garde-fou.

### Garde-fou (CA2)
`app/src/test/kotlin/app/fuel/ProductionClockGuardTest.kt` : parcourt `app`, `data`, `network`, `engine` (`src/main`), commentaires et chaînes ignorés (`BackgroundScopeRules.codeOnly`). Refuse `System.currentTimeMillis` (appel ou référence), `Clock.systemDefaultZone/systemUTC`, `X.now()` / `X.now(zone)`, `SystemClock.elapsedRealtime*/uptimeMillis`, `Date()`, `Calendar.getInstance(` hors exceptions ; refuse aussi une construction en production d'une classe à défaut gardé sans argument contenant `clock`. Testé sur des exemples (11 lectures détectées, formes permises, défaut utilisé sans horloge, lecture hors valeur par défaut dans un fichier listé).

### Tests (CA3)
- `TestClocks.noonToday()` supprimée ; ajout de `TestClocks.noonOf(day)` (midi d'un jour donné, horloge fixe). `useClock()` ne remplace plus que `clock` (le conteneur la passe au pré-calcul) et vaut `TestClocks.fixed()` par défaut : tous les parcours `MainScaffold` (`AccessibilityAuditTest`, `CloseFlowNavTest`, `HomeStartFlowQaTest`, `LiveReadyQaTest`, `NavigationShellTest`, `NavigationShellCaptureTest`, `ThemeColorsCaptureTest`) passent sur l'horloge fixe, `HomeRecordNavQaTest`, `TabStackQaTest`, `OfflineJourneyTest` sur `TestClocks.fixed()`.
- `TestClockGuardTest` : exception `TestClocks.kt` retirée (l'exemple vérifie désormais qu'elle est refusée aussi là).
- `OfflineJourneyTest` déterministe : dépôt des séances, contrôleur, historique, séance en cours et Mes données sur l'horloge du test ; client météo et séances à venir avec **exactement les mêmes lignes que BUG-183** (eee464f) pour que l'intégration ne crée pas de conflit sur ce bloc.
- Horloge passée là où une valeur par défaut a disparu (aucun test retiré) : `FuelingScreenTest`, `HomeCaptureTest`, `HomeLiveCardQaTest`, `HomeRedesignCaptureTest`, `HomeStartButtonTest`, `HomeStartCaptureTest`, `HomeUpcomingScreenTest`, `PlannedStepsCaptureTest`, `UpcomingDoneCaptureTest`, `UpcomingTilesCaptureTest`, `SessionEditScreenTest`, `DataSettingsQaTest`, `IntervalsSettingsQaTest`, `IntervalsSettingsViewModelTest`, `SettingsJQaTest`, `ThemeJCaptureTest`, `ThemeJTextOverflowQaTest`. Ces écrans d'accueil lisaient l'heure réelle malgré un `today` fixé : ils sont maintenant à midi du jour affiché.
- `SessionEditScreenTest` CA7 : à l'heure fixe du test, la séance est à venir, donc présente dans le bloc héros **et** dans la liste (deux menus « ⋮ » identiques) ; `openMenu()` prend le premier. Avant, elle était passée selon la date réelle (test dépendant du jour).

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.ProductionClockGuardTest" --tests "app.fuel.testing.TestClockGuardTest" --tests "app.fuel.OfflineJourneyTest"` (le parcours hors ligne passe à toute heure).
- Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug`.
- CA4 sur le S25 (non fait ici, appareil requis) : accueil (jour, bloc héros, compte à rebours), nouvelle séance Intervals.icu (« Aujourd'hui / Demain »), historique, replanifier, séance en cours (chrono de la notification, rappels à l'heure), export (date du fichier).

### Hypothèses
- CA5 : aucun test de durée à seuil absolu n'a échoué sur cette branche ; rien appliqué.
- `docs/architecture.md` ne décrit pas l'horloge : une ligne « horloge commune `AppContainer.clock` » pourrait y être ajoutée par l'architecte.

## Revue + QA (03/12/2026)

**Verdict : favorable à l'intégration**, avec deux fiches mineures ouvertes (BUG-190, BUG-191) et CA4 à confirmer sur le S25. Détail : `docs/tests.md` §95.

- **CA1** : OK. Recherche dans les 4 modules : seule lecture de l'heure en production dans `AppContainer.clock` ; exceptions justifiées (`elapsedRealtime` des alarmes, âge d'une position, valeurs par défaut gardées pour les tests de module). Câblage relu écran par écran (`ui/navigation`, `DataModule`, `LiveSessionService`). `OpenMeteoClient` passe de `systemUTC` à l'horloge du conteneur : il n'en lit que l'instant, sans effet.
- **CA2** : OK après renforcement en QA. Mutations temporaires : `System.currentTimeMillis()` dans `feature/` et `LocalDate.now()` dans `:data` sont signalés. Mais 5 formes passaient : `Clock.system(zone)`, `Clock.tickMinutes(zone)`, `OffsetTime.now()` / `MonthDay.now()`, une **propriété** `: () -> Long = System::currentTimeMillis` dans un fichier listé (prise pour une valeur par défaut de constructeur), une construction **sous le nom complet** sans horloge. Garde-fou corrigé (petit défaut sûr, code de test) : les 7 mutations sont désormais signalées ; exemples ajoutés.
- **CA3** : OK. `noonToday()` n'existe plus ; parcours `MainScaffold` sur `TestClocks.fixed()`. **BUG-186 corrigé** : les 344 tests des parcours passent à UTC 14 h, Paris 15 h, Moscou 17 h, Dubaï 18 h, Calcutta 19 h 30, New York 9 h, alors que la base 930c4b0 échoue à Paris 15 h et Dubaï 18 h (mêmes échecs que la fiche). En Asie (Shanghai 22 h, Tokyo 23 h) restent 3 échecs, aussi sur la base et à toute heure : fuseau de Paris codé en dur dans deux tests, aucune lecture d'heure (**BUG-191**, faible, hors CI).
- **CA4** : sans appareil, OK par tests et lecture : accueil sans `today` = jour de l'horloge et passage de minuit (`CommonClockQaTest`, vérifié par mutation), « Aujourd'hui / Demain » du résultat (`CommonClockQaTest`), historique, replanification, rappels, séance en cours, date de l'export (même instant qu'avant). **Un changement** : l'horloge commune fige le fuseau au démarrage du processus ; après un changement de fuseau (voyage) avec l'appli en mémoire, « aujourd'hui » reste dans l'ancien fuseau alors que l'affichage suit le nouveau (**BUG-190**, mineure). S25 à faire.
- **CA5** : OK, rien à appliquer.
- Tests modifiés : aucun affaibli ; `SessionEditScreenTest` (`openMenu()` sur le premier des deux « ⋮ » de la même séance) justifié, le menu de ligne reste couvert par `HomeWeekListTest` et `HomeWeekRowMenuQaTest`.
- Intégration avec le 094 : il modifie aussi `HomeScreen.kt` et `IntervalsResult.kt`, et déplace `SessionCalculator.kt` vers `app.fuel.domain` (imports de `CommonClockQaTest` à adapter).
- Build : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; `:app` 2 031 tests, 0 échec (relancée aussi en UTC).
