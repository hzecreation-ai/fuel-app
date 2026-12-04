# BUG-186 — Parcours de l'appli complète (`MainScaffold`) rouges en fin de journée : heure réelle encore lue par l'appli

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : ouvert — constaté en revue + QA de BUG-126 / BUG-175 / BUG-183 (03/12/2026)
- **Gravité** : mineure pour l'appli (aucun effet visible : sur le téléphone, tout lit la même heure réelle) ; **bloquante pour la CI en fin de journée**, comme BUG-183 (rouge chaque jour à partir d'environ 15 h, heure du fuseau de la machine ; en CI, 15 h UTC = 16 h à Paris)
- **Lié à** : ticket 100 (horloge commune de l'appli, à faire), `docs/tests.md` §88.2 (reste annoncé par la QA du 090) et §93, BUG-183 (même famille, corrigé dans le test)

## Étapes
1. Worktree sur `develop` (07a76f6) ou sur `fix/BUG-126-175-tests-instables` (eee464f) : même résultat, ces tests ne sont pas touchés par la branche.
2. Simuler une heure locale de l'après-midi en changeant le fuseau du JVM de test (l'heure réelle ne change pas, seule l'heure locale change ; `TestClocks.noonToday()` suit ce fuseau) :
   `JAVA_TOOL_OPTIONS="-Duser.timezone=Africa/Cairo" ./gradlew :app:testDebugUnitTest --tests 'app.fuel.ui.CloseFlowNavTest' --rerun`
3. Comparer avec un fuseau où il est le matin (`America/New_York`) ou midi-14 h (`Europe/Paris`).

## Attendu
Résultat indépendant de l'heure du passage (objectif du 090 : horloges fixes dans tous les tests).

## Obtenu (03/12/2026, entre 13 h 37 et 13 h 43 UTC)
| Fuseau (heure locale simulée) | Classes `CloseFlowNavTest`, `HomeWeekListTest`, `HomeWeekRowMenuQaTest`, `AccessibilityAuditTest`, `NavigationShellTest` |
|---|---|
| `America/New_York` (8 h 37) | 0 échec |
| `Europe/Paris` (14 h 37) | 0 échec |
| `Africa/Cairo` (15 h 41) | `CloseFlowNavTest` rouge (aussi sur `develop`) |
| `Europe/Moscow` (16 h 41), `Asia/Kabul` (18 h 11) | `CloseFlowNavTest` rouge |
| `Asia/Dubai` (17 h 37), `Asia/Kolkata` (19 h 07) | 5 échecs |
| `Asia/Tokyo` (22 h 37) | 8 échecs (suite `:app` complète : 1 994 tests, 8 échecs, tous dans ces 5 classes) |

Échecs : `ComposeTimeoutException` (délai de 10 s) dans `waitFor`, par exemple
- `CloseFlowNavTest` « home, plan, schedule then close… (CA2) », ligne 69 : le bouton « Horaires des prises » n'apparaît pas après « Voir le plan » ;
- `NavigationShellTest` lignes 172 et 236 : la séance terminée n'apparaît pas dans l'Historique (« sans ressenti ») ;
- `HomeWeekListTest` ligne 155, `HomeWeekRowMenuQaTest` lignes 407 à 432 (menu de la ligne), `AccessibilityAuditTest` lignes 225 à 233.

Seuil de `CloseFlowNavTest` entre 14 h 37 et 15 h 41 : cohérent avec sa séance « midi + 1 h, 2 h » (`LiveFixtures.plannedEntity()`), **terminée à 15 h** pour l'heure réelle alors que l'appli complète du test est à midi.

## Cause (piste, non prouvée ligne à ligne)
Les parcours `MainScaffold` fixent l'horloge de l'`AppContainer` à midi du jour (`useClock()`), mais plusieurs composants lisent encore l'heure réelle : ceux listés dans le ticket 100, et aussi des **valeurs par défaut absentes de cette liste** : `SessionRepository(clock = System::currentTimeMillis)` (construit par `DataModule` ; sert par exemple à `history(nowMs = clock())`, dont la requête range une séance prévue **terminée** dans l'historique : `plannedStartAt + durationMin * 60000 <= :nowMs`), `LiveSessionController` / `ReminderScheduler` (`System::currentTimeMillis`), `ProductRepository`, `PlanTemplateRepository`, `DataBackup`, `DataSettings`, `LiveSessionRoute`, `UpcomingWorkoutsRepository`. Selon l'heure du passage, une séance de « midi + 1 h » est donc future pour une partie de l'appli et passée pour l'autre.

## Proposition
- Remonter la priorité du **ticket 100** (la CI sera rouge chaque fin d'après-midi, heure UTC) et compléter sa liste avec les dépôts de `:data` et les composants ci-dessus.
- En attendant, si une CI rouge l'après-midi gêne : pas de contournement simple dans les tests (l'heure réelle est lue par le code de production) ; relancer la CI le matin.
