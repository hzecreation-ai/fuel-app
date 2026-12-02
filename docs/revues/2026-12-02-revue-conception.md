# Revue de conception du code (develop @ 1ff5dc6, 02/12/2026)

Auteur : tech lead, à la demande du porteur. Périmètre : modules `:engine`, `:data`, `:network` et `:app` (logique métier, services, socle technique ; le style des écrans n'est pas examiné). Référentiel d'intention : `docs/architecture.md` (v0.7) et ADR 001 à 009. Revue en lecture seule : rien n'a été modifié. Les vérifications Gradle n'ont pas été relancées (pas de PR à juger).

## Synthèse : la conception tient-elle ?

1. **Oui, le socle tient.** Le moteur `:engine` est du Kotlin/JVM pur : fonctions pures, résultats sous forme de codes, paramètres versionnés, seuil de couverture JaCoCo à 90 %. Les données passent par Room avec 8 migrations testées et un schéma exporté. Le réseau renvoie des erreurs typées sans jamais lever d'exception. Les tâches de fond sont encadrées (ADR 007) et protégées par des tests garde-fous. C'est solide et au-dessus de la moyenne d'une appli de cette taille.
2. **Point faible principal : la notion de sport.** Le type `Sport` est rangé dans `:data` et non dans le moteur comme prévu. Les règles propres à chaque sport sont éparpillées dans 26 tests `== Sport.X` répartis dans 10 fichiers. Ajouter un sport « simple » (natation, ski de fond) est faisable, mais rien ne garantit qu'on n'oubliera pas un endroit. Le triathlon, lui, demande une évolution du modèle de données.
3. **La logique métier de l'appli vit dans `:app/feature/*`.** Elle est bien isolée dans des objets purs et testés (`SessionCalculator`, `ScheduleModel`, `FuelingPlanOps`…). En revanche, certains ViewModels orchestrent eux-mêmes des règles métier, et quelques classes sont devenues très grosses : `NewSessionViewModel` (854 lignes, 12 paramètres), `FuelApp.kt` (1 155 lignes), `PlanComposer.plan` (environ 325 lignes en une seule fonction).
4. **Peu de code mort.** Une quinzaine de déclarations utilisées seulement par les tests ou plus du tout, 2 chaînes et 1 à 2 dépendances. Le ménage de la refonte 024 a été bien fait.
5. **Dette à traiter avant d'ajouter des fonctions :** un catalogue des sports, la lecture des instantanés de séance (JSON) en un seul endroit, le découpage de `NewSessionViewModel` et de la navigation, et une aide d'attente commune aux tests (32 copies aujourd'hui).

---

## 1. Extensibilité aux sports

### État actuel

- **Deux énumérations, à deux niveaux :**
  - `Sport { CYCLING, RUNNING, TRAIL }` est dans `:data` : `data/src/main/kotlin/app/fuel/data/model/Enums.kt:7`. L'architecture (§4) la plaçait dans `engine/model/`.
  - `EnduranceSport { RUNNING, TRAIL, CYCLING_WITHOUT_POWER }` est dans le moteur : `engine/src/main/kotlin/app/fuel/engine/perceived/PerceivedEffortInput.kt:6`. Elle mélange sport et méthode de calcul.
  - La correspondance entre les deux est faite à la main dans `app/.../feature/session/SessionCalculator.kt:233-237`.
- **Conséquence sur les dépendances :** `:network` dépend de `:data` presque uniquement pour `Sport` (et `IntervalsCredentials`) : `network/.../intervals/PlannedWorkoutMapper.kt:3`.
- **Le moteur est presque indépendant du sport, et c'est une force :**
  - La matrice durée × intensité est la même pour les trois sports (`PerceivedEffortCarbCalculator.kt:51`).
  - Le sport ne sert qu'à valider le parcours trail (`PerceivedEffortCarbCalculator.kt:155,165`).
  - L'hydratation, la composition et l'échéancier ignorent le sport.
  - Revers : aucune règle propre à un sport ne peut s'y exprimer (par exemple, on ne boit pas en nageant).

### Endroits à toucher pour un nouveau sport

**Vérifiés par le compilateur** (`when` exhaustifs : un oubli ne compile pas) :

| Fichier:ligne | Rôle |
|---|---|
| `app/.../feature/session/SessionCalculator.kt:233` | Sport de l'appli → `EnduranceSport` du moteur |
| `app/.../feature/profile/ProfileFormFields.kt:53` | Libellé (`labelRes`) |
| `app/.../feature/profile/ProfileFormFields.kt:61` | Icône de tuile (`tileIcon`) |
| `app/.../feature/home/HeroBlock.kt:511` | Icône (`iconRes`), 2ᵉ copie |
| `app/.../feature/history/HistoryScreens.kt:823` | Icône (`iconRes`), 3ᵉ copie |
| `app/.../feature/home/HomeHeadlineModel.kt:26` | Verbe du titre (« tu roules / cours… ») |

**Non vérifiés par le compilateur** (le nouveau sport tombe en silence dans la branche par défaut) :

| Fichier:ligne | Règle implicite | Risque pour la natation ou le ski |
|---|---|---|
| `ProfileFormFields.kt:50` | Liste `SPORTS` écrite à la main | Sport absent de l'onboarding et du profil |
| `SessionCalculator.kt:69` (`usesPower`), `SessionForm.kt:261-267, 293, 344-351` | Puissance = vélo seulement | Pas de mode puissance (ski-erg, course avec capteur) |
| `SessionForm.kt:241, 258, 270, 305-306`, `SessionFormLayout.kt:22`, `NewSessionScreens.kt:428`, `SessionCalculator.kt:242` | Distance + D+ = trail seulement | Acceptable |
| `NewSessionScreens.kt:543` | Aide « pas de FTP » pour le vélo | Acceptable |
| `ScheduleScreens.kt:512`, `ScheduleTimelineView.kt:179`, `reminders/ReminderTexts.kt:22` | Vélo = bidon, sinon flasque | « Flasque » affiché pour la natation |
| `IntervalsPick.kt:114, 118, 131`, `IntervalsSection.kt:109` | IF et FTP Intervals.icu utilisables pour le vélo seulement | Acceptable |
| `network/.../PlannedWorkoutMapper.kt:79-81, 97-102` | Types Intervals.icu → sport | `Swim`, `NordicSki`… donnent `null`, d'où le statut « À compléter » (repli propre) |
| `PlannedWorkoutMapper.kt:148-152` | IF et travail pour le vélo, distance hors vélo | À revoir pour chaque sport |

**Ressources :**
- Chaînes : `sport_*`, `home_headline_*` (4 variantes par verbe : `_`, `_no_duration`, `_since`…), `method_*` (page « Comment c'est calculé »), et éventuellement `timeline_*`/`reminder_text_*` pour le contenant.
- Icône : un nouveau `ic_sport_*.xml`.

**Données :**
- Room stocke l'énumération par son nom : ajouter une constante ne demande aucune migration. La colonne `sport` est indexée (`SessionEntity.kt:42`).
- DataStore lit le sport avec `enumOrNull` (`ProfilePreferences.kt:60-61`), ce qui est tolérant.
- L'export (`BackupFormat.kt:102, 217, 229`) sérialise `Sport` : un fichier contenant un nouveau sport sera refusé par une version plus ancienne. Sans conséquence, le format est déjà versionné.
- Les filtres de l'historique (`HistoryScreens.kt:216`, `Sport.entries`) et les routes (`FuelApp.kt:409, 940`, passage par le nom) suivent automatiquement.

**Autre écart :** `SweatProfile` existe en double, dans `:data` (`Enums.kt:110`) et dans `:engine` (`HydrationParameters.kt:6`). La conversion se fait par `valueOf(it.name)` (`SessionCalculator.kt:178`) : si les deux listes divergent un jour, l'appli plante à l'exécution.

### Estimation de l'effort

- **Natation ou ski de fond traités comme un sport « à effort perçu » :**
  - Code : **S** (1 à 2 jours). Une constante, les 6 `when`, la liste `SPORTS`, environ 8 chaînes, une icône, les types Intervals.icu, les tests.
  - Métier : **M**, à faire trancher par le PO. En natation, on ne mange ni ne boit dans l'eau, ce qui change l'échéancier, les rappels et l'hydratation. La sudation en eau froide est différente. Le moteur n'a aujourd'hui aucun moyen d'exprimer ces différences.
- **Triathlon (plusieurs sports dans une séance) : L.**
  - Une séance porte aujourd'hui un seul sport, une seule durée et une seule intensité (`SessionEntity.kt:45-55`, `SessionRequest`).
  - Il faudrait des segments (table `session_segment` et migration), un calcul par segment puis un cumul, un échéancier tenant compte des transitions et de la natation, un formulaire multi-segments, la correspondance avec les séances multi-sports d'Intervals.icu, et une nouvelle version du format d'export.

### Ce qui rendrait l'ajout simple

1. **Déplacer `Sport` dans `:engine`** (ou un petit package de modèle du domaine) et le doter de **caractéristiques déclaratives**, au lieu des tests `== CYCLING` dispersés : `supportsPower`, `supportsCourseEstimate`, `container` (BIDON ou FLASQUE), `canFuelDuringEffort`, `perceivedProfile`. `EnduranceSport` disparaît (ou se réduit au choix de méthode) et `:network` ne dépend plus de `:data`.
2. **Une seule correspondance pour l'interface :** un fichier `SportUi.kt` (libellé, icône, verbe du titre, nom du contenant), au lieu de trois `iconRes` et de deux mappings de libellés.
3. **Une table des types Intervals.icu → `Sport`**, déclarée à côté du sport ou dans `:network`.
4. **Une seule `SweatProfile`**, celle du moteur, réutilisée par `:data`.
5. **Plus tard, si les méthodes divergent par sport :** une stratégie de calcul par sport (`CarbMethod` choisi par un registre), à la place du `if (usesPower) … else …` de `SessionCalculator.kt:128`.

---

## 2. Patrons de conception

### Ceux qui sont utilisés, et leur évaluation

| Patron | Où | Évaluation |
|---|---|---|
| Modèle pur et fonction pure (noyau fonctionnel, coquille impérative) | `:engine` en entier ; objets `*Model` de `:app` (`ScheduleModel`, `HistoryModel`, `LiveSessionModel`, `HomeAgendaModel`, `RecordComparisonModel`…) | **Excellent.** C'est ce qui rend le projet testable en JVM (439 tests moteur, environ 1 900 tests appli). |
| Objet résultat et erreur typée | `EngineResult`, `NetworkResult` / `NetworkError`, `SessionOutcome`, `SessionUpdateResult` | Bien appliqué : aucune exception pour les cas attendus. |
| Codes plutôt que textes | `StepId`, `WarningCode`, `AssumptionCode`, `InputError`, traduits dans `EngineStrings` / `EngineTexts` | Bien appliqué (ADR 006). |
| Paramètres versionnés et instantané (proche du memento) | `EngineParameters` sérialisés avec la séance (`paramsJson`, `inputsJson`), `ENGINE_VERSION` | Très bon pour la reproductibilité. La lecture est en revanche dupliquée (voir plus bas). |
| Dépôt (repository) | `ProfileRepository`, `ProductRepository`, `SessionRepository`, `PlanTemplateRepository` ; `UpcomingWorkoutsRepository` (cache) | Correct. Façades fines sur les DAO, sans interface, tests sur Room en mémoire : choix pragmatique. |
| MVVM et flux unidirectionnel | 17 ViewModels exposant un `StateFlow` d'état immuable, `SavedStateHandle` | Bien appliqué dans l'ensemble. |
| Observateur (flux) | Flux Room et DataStore jusqu'à `stateIn`, `combine`, `flatMapLatest` | Approprié. |
| Fabrique | `HttpClientFactory`, `FuelDatabase.create`, `viewModelFactory { initializer { … } }` | Approprié. |
| Conteneur de DI manuel (un peu de localisateur de services) | `AppContainer`, `DataModule` (`by lazy`) ; accès via `LocalContext` (`FuelApp.kt:131`) | Adapté à la taille (ADR 001). Localisateur limité à la coque. |
| Interfaces de substitution pour les tests | `PlannedWorkoutSource`, `WeatherProvider`, `CoarseLocationProvider`, `SecretStore`, `DataManagement` | Bon choix : seuls les effets externes sont abstraits. |
| État (machine d'état) | `SessionStatus`, `IntakeStatus` et transitions dans `SessionDao` ; `WeatherFetch` en interface scellée | Correct, transitions transactionnelles. |
| Couche anticorruption | `PlannedWorkoutMapper` (Intervals.icu → `PlannedWorkout`), `ProductFuelMapping` (`ProductSnapshot` → `FuelItem`) | Bien appliqué : le moteur ne connaît ni Room ni Intervals.icu. |

Aucun patron superflu relevé : pas d'abstraction prématurée, pas d'interface à implémentation unique sans raison de test.

### Où il en manque un, ou où il est mal appliqué

1. **Stratégie ou registre par sport :** voir la section 1 (26 tests `== Sport.X` dans 10 fichiers, 3 copies de `iconRes`).
2. **Lecture des instantanés de séance dupliquée.** La même lecture tolérante de `paramsJson`, avec repli sur `EngineParameters.DEFAULT`, est écrite 4 fois (`FuelingViewModel.kt:169`, `ScheduleViewModel.kt:188`, `RecordComparisonModel.kt:142`, `reminders/LiveReminders.kt:157`) ; celle de `inputsJson` 2 fois (`FuelingViewModel.kt:215`, `SessionEditing.kt:43`). Il manque un accès unique (`SessionEntity.storedParameters()` / `storedRequest()` ou un `StoredCalculation`).
3. **Règles métier dans les ViewModels :**
   - `FuelingViewModel.targetsOf` (`FuelingViewModel.kt:210-246`) recalcule la séance et compare aux cibles enregistrées avec des tolérances : règle de reproductibilité qui devrait être un service pur (`SessionTargets.of(session)`) partagé avec l'historique.
   - `NewSessionViewModel.save` (`NewSessionViewModel.kt:546-598`) décide de la remise à zéro de l'échéancier, gère « supprimée entre-temps » et « démarrée entre-temps », et peut recréer la séance : c'est un cas d'usage (`SaveSessionCalculation`).
4. **Classes et fonctions trop grosses :**
   - `NewSessionViewModel` : 12 paramètres de constructeur (dont 6 facultatifs nullables pour les tests), 4 responsabilités (formulaire, météo, liste Intervals.icu, enregistrement/modification/suppression). À découper (`WeatherController`, `IntervalsPicker`, cas d'usage d'enregistrement).
   - `FuelApp.kt` : `MainScaffold` (lignes 170 à 797) contient tout le graphe de navigation, une vingtaine de fabriques de ViewModels et des routes en chaînes construites à la main (`FuelApp.kt:898-1059`). Routes typées (`@Serializable`, Navigation 2.9) et un `NavGraphBuilder.xxxGraph()` par fonctionnalité.
   - `PlanComposer.plan` (`engine/.../composition/PlanComposer.kt:253-579`) : environ 325 lignes en une fonction. Bien testé, mais le point le plus risqué à modifier.
   - `HomeViewModel` est défini dans `HomeScreen.kt:137`, contrairement aux autres fonctionnalités.
5. **Règle métier dans le DAO :** le décompte du stock (`SessionDao.kt:232`, `syncStock`) est dans la persistance. Justifié par la transaction (ticket 049), calculs délégués à `Stock` (pur). Acceptable, à ne pas généraliser.
6. **Le pont entre l'appli et le moteur est dans un package d'écran.** `SessionCalculator`, `SessionReplanner`, `SessionPrecalculator`, `SessionEditing` et `FuelingPlanOps` sont des services d'application rangés dans `feature/session` ou `feature/fueling`, que les autres fonctionnalités vont chercher là. Un package `app.fuel.domain` (ou `usecase`) clarifierait les dépendances.

---

## 3. Socle technique

### Modules et dépendances
- Graphe respecté : `app → network → data → engine`, aucun module ne dépend de `:app`. `:engine` est en `kotlin-jvm` sans dépendance Android.
- Écart : `:network` dépend de `:data` seulement pour `Sport` et `IntervalsCredentials`. Une fois `Sport` déplacé et les identifiants passés en paramètre, `:network` ne dépendrait plus que de `:engine`.
- Les états d'écran référencent des entités Room (`FuelingUiState.session: SessionEntity`…). Couplage accepté par l'ADR 009 ; il gêne un changement de plateforme, pas une refonte d'écran.

### Injection des dépendances
- `AppContainer` (~12 entrées) et `DataModule` (8) : lisibles, loin du seuil de réévaluation de Hilt (~30, ADR 001).
- `AppViewModel` est construit à deux endroits (`MainActivity.kt:19-22` et `FuelApp.kt:163-165`).
- `FuelDatabase.createInMemory` (`FuelDatabase.kt:84`) est une aide de test dans le code de production : sa place est `testFixtures`.

### Gestion des erreurs
- Le réseau ne lève jamais d'exception vers l'appelant ; le moteur renvoie toutes les erreurs ensemble ; les tâches de fond passent par `BackgroundErrors` avec garde-fou (`BackgroundScopeGuardTest`). Très bon.
- **Écart à l'ADR 007 :** `ScheduleViewModel.kt:193`, `runCatching { profileRepository.current() }` autour d'un appel `suspend`, avale `CancellationException`.
- Les `viewModelScope.launch` qui écrivent en base n'ont pas de filet (`NewSessionViewModel.save`, `FuelingViewModel.savePlan`) : une erreur SQLite (disque plein) ferait planter l'appli. Exclu par l'ADR 007 (décision assumée), mais reste un risque.
- `HistoryViewModels.kt:3, 221` capture `SQLiteConstraintException` dans un ViewModel : le dépôt devrait la traduire (par exemple en `SessionUpdateResult.NOT_FOUND`).

### Concurrence
- `LiveSessionController` sérialise les transitions avec un `Mutex` et utilise `NonCancellable` pour les nettoyages. Correct.
- `UpcomingWorkoutsRepository` (`feature/home/UpcomingWorkouts.kt:97, 165-222`) mélange `Mutex` (semaine) et `synchronized` (mois) ; `lastAttemptAt` est une `var` non protégée écrite hors verrou par `clear()`. Risque faible (cache) mais fragile ; un seul verrou ou un `MutableStateFlow` serait plus simple. Dépôt rangé dans un package d'écran.
- `HomeScreen.kt:193` : `@Volatile var visibleMonths` dans le ViewModel, état partagé hors flux, à ramener dans un `StateFlow`.
- `FuelApp.kt:1092-1125` (`rememberStartSession`) lance un traitement dans `appScope` qui capture le `NavController` et le `Context`, puis navigue : si l'activité est recréée entre-temps, la navigation vise un contrôleur détruit. Un événement ponctuel exposé par un ViewModel serait plus sûr.
- Accès Room par les exécuteurs de Room ; `Dispatchers.IO` limité à `DataSettings.kt`. Correct.

### Persistance
- Room : schémas exportés (1 à 8), `AutoMigration` avec `spec` pour la v7, tests dédiés (`SchemaTest`, `MigrationQaTest`, `FeedbackMigrationTest`, `StockMigrationTest`, `LiveSessionMigrationQaTest`). Très bon.
- Convertisseurs tolérants pour `ProductIcon`/`ProductAccent` ; les autres énumérations passent par le convertisseur natif, qui lève sur un nom inconnu. Sans risque tant qu'on ajoute des constantes, à garder en tête en cas de retour à une version antérieure.
- La séance stocke colonnes à plat et `inputsJson` : deux sources qui peuvent diverger. `toSessionEntity` (`SessionSnapshot.kt:95`) doit rester la seule fonction de construction.
- DataStore : lecture tolérante par `enumOrNull`. Coffre (Tink + Keystore) isolé derrière `SecretStore`.

### Réseau
- Un seul client Ktor, délais explicites, `expectSuccess = false`, JSON tolérant, aucun journal des requêtes ; tests `MockEngine` (82).
- Dette documentée : OkHttp forcé en 5.4.0 alors que Ktor est compilé contre la 5.5.1 (risque de `NoSuchMethodError`). À surveiller à chaque montée de version.

### Tests
- **Volume :** 439 tests moteur (seuil 90 %), 164 données, 82 réseau, environ 1 900 appli (Robolectric et Compose).
- **Fragilités :**
  - 32 fichiers de test définissent leur propre attente (`waitFor` / `awaitUntil`), au moins 10 avec `Thread.sleep(10)` en boucle (ex. `HistoryViewModelTest.kt:65-71`, `HomeStartFlowQaTest.kt:76`), délai max ~5 s : lenteur et instabilité possibles en CI. Une aide commune, ou des exécuteurs Room de test synchrones, supprimerait le polling.
  - 14 fichiers de test lisent l'horloge réelle alors que l'appli injecte une `Clock` : risque d'échec autour de minuit ou d'un changement d'heure (cf. BUG-079).
  - Un seul test instrumenté (`MainActivitySmokeTest.kt`), cohérent avec la stratégie Robolectric ; les rappels (alarmes, service) reposent sur le protocole manuel.

### Points de risque pour la suite (dette)
1. Règles propres à chaque sport implicites (section 1).
2. `NewSessionViewModel` et `FuelApp.kt` grossissent à chaque ticket.
3. `PlanComposer.plan` monolithique.
4. Instantanés JSON relus à plusieurs endroits.
5. Tests qui attendent par polling.
6. Version d'OkHttp forcée.

---

## 4. Code mort

Méthode : recherche par script de toutes les déclarations de `src/main` non référencées ailleurs dans `src/main` ni dans les XML, puis vérification à la main par grep.

### À supprimer (aucun usage, ni en production ni en test)
| Élément | Fichier:ligne |
|---|---|
| `SectionTitle` (ancien style, plus utilisé après la refonte 024) | `app/.../feature/profile/ProfileFormFields.kt:68` |
| `IntensityLevel.shortLabelRes()` | `app/.../feature/session/IntervalsPick.kt:144` |
| `Attributions.MATERIAL_ICONS_LICENSE` | `app/.../feature/settings/Attributions.kt:34` |

### Utilisés seulement par les tests (à supprimer avec leurs tests, ou à justifier)
| Élément | Fichier:ligne | Remarque |
|---|---|---|
| `SessionRepository.realizedTotals`, `SessionDao.observeTakenTotals`, `IntakeTotals` | `SessionRepository.kt:57`, `SessionDao.kt`, `ScheduledIntakeEntity.kt:67` | Le réalisé est calculé ailleurs (historique) : deux sources pour la même règle (HIS-1 CA2), en garder une. |
| `SessionRepository.addManualIntake` | `SessionRepository.kt:169` | Aucun écran n'ajoute une prise à la main. Supprimer, ou ticket si voulu. |
| `SessionItemEntity.productSnapshot()` | `SessionItemEntity.kt:42` | |
| `object EngineInfo` | `engine/.../EngineInfo.kt:52` | Point d'accès historique du ticket 001, doublon de `ENGINE_VERSION`. |
| `ProposalIssue.isPlainWaterAdvice` | `engine/.../composition/CompositionModel.kt:213` | |
| `PlanPreviews.preview` | `app/.../feature/home/PlanPreview.kt:68` | |
| `HomeWeekModel.firstRowOf` | `app/.../feature/home/HomeWeekModel.kt:93` | |
| `ChoiceRow` | `app/.../feature/profile/ProfileFormFields.kt:188` | Remplacé par le kit `ui/components`. |
| `FeedbackViewModel.currentForm` | `app/.../feature/history/HistoryViewModels.kt:182` | « Pour les tests » : lire `ui` à la place. |
| `FuelDimens.intakeActionMin`, `FuelMotion.STATE_CHANGE_MS` | `ui/theme/FuelDimens.kt:52`, `ui/theme/FuelMotion.kt:12` | Jetons de la spec J lus par les garde-fous ; inutiles à l'exécution, gardables comme documentation. |
| `FuelDatabase.createInMemory` | `data/.../db/FuelDatabase.kt:84` | Légitime, mais à placer dans `testFixtures`. |

### Ressources
| Ressource | Fichier:ligne | Statut |
|---|---|---|
| `string/upcoming_title` | `app/src/main/res/values/strings_home_intervals.xml:4` | Tests seulement |
| `string/result_carbs` | `app/src/main/res/values/strings_session.xml:55` | Tests seulement |

Tous les drawables, polices, ressources `raw`/`xml`, couleurs et autres chaînes sont référencés.

### Dépendances Gradle
- `compose-ui-tooling-preview` (`app/build.gradle.kts:64`) : aucun `@Preview` dans le code. À retirer, ou à garder si des aperçus sont prévus. `debugImplementation(compose.ui.tooling)` reste utile.
- `androidx-test-espresso-core` (androidTest) : aucun import direct, déjà apporté par `compose-ui-test-junit4`.
- Toutes les autres entrées de `gradle/libs.versions.toml` sont utilisées.

### Vérifié, non mort (à ne pas supprimer)
- Les `@TypeConverter` de `Converters.kt` (appelés par le code généré par Room).
- `ProductType.FOOD`/`HOMEMADE_GEL`, `ProductAccent.LEGACY_NAMES`, `Units.METRIC`, `digestiveComfortLegacy` : nécessaires pour relire les anciennes données ou exports.
- `IntakeKind` (utilisé par `ScheduleModel` et l'export).

---

## Recommandations priorisées

| # | Recommandation | Effort | Pourquoi maintenant |
|---|---|---|---|
| 1 | **Catalogue des sports** : `Sport` dans `:engine` avec ses caractéristiques (`supportsPower`, `supportsCourseEstimate`, `container`, `canFuelDuringEffort`), remplacer les 26 tests `== Sport.X`, un seul `SportUi.kt` (libellé, icône, verbe), retirer `:network → :data`. | M | Préalable à tout nouveau sport ; évite les oublis silencieux. |
| 2 | Avant la natation ou le triathlon : faire trancher par le PO les règles propres à chaque sport (pas de prise dans l'eau, sudation, contenants), puis les exprimer dans le moteur. Le triathlon demande un modèle à segments, à concevoir par l'architecte (ADR). | M / L | Décision métier avant le code. |
| 3 | Fusionner `SweatProfile` (`:data` et `:engine`) et supprimer le `valueOf(name)` de `SessionCalculator.kt:178`. | S | Plantage latent. |
| 4 | Lire les instantanés en un seul endroit (`storedParameters()` / `storedRequest()`) et extraire `FuelingViewModel.targetsOf` dans un service pur partagé. | S | 6 copies d'une règle de reproductibilité (ENF-13). |
| 5 | Corriger `ScheduleViewModel.kt:193` (`runCatching` sur un appel `suspend`, ADR 007) ; faire traduire `SQLiteConstraintException` par le dépôt (`HistoryViewModels.kt:221`). | S | Conformité à l'ADR. |
| 6 | Supprimer le code mort de la section 4 ; garder une seule source du « réalisé ». | S | Ménage simple. |
| 7 | Aide de test commune pour l'attente (ou exécuteurs Room synchrones) à la place des 32 `waitFor` et des `Thread.sleep` ; horloge fixe dans les 14 tests qui lisent l'heure réelle. | S à M | Vitesse et stabilité de la CI. |
| 8 | Découper `NewSessionViewModel` (météo, liste Intervals.icu, cas d'usage d'enregistrement). | M | Le point qui grossit le plus vite. |
| 9 | Découper `FuelApp.kt` : un graphe par fonctionnalité, routes typées ; navigation après démarrage d'une séance par un événement de ViewModel. | M | Lisibilité, cas limite de cycle de vie. |
| 10 | Simplifier la concurrence de `UpcomingWorkoutsRepository` et le sortir de `feature/home` ; `HomeViewModel` dans son propre fichier, sans `@Volatile`. | S | Robustesse. |
| 11 | Rassembler les services d'application dans un package `domain`/`usecase` de `:app`. | M | Clarifier les dépendances entre fonctionnalités. |
| 12 | Découper `PlanComposer.plan` en étapes nommées, sans changer de comportement ; éventuellement detekt (complexité, sans bloquer). | M | Seulement si la proposition automatique doit encore évoluer. |
| 13 | Déplacer `FuelDatabase.createInMemory` vers `testFixtures`. | S | Hygiène. |

Effort : S = moins d'une journée, M = 1 à 3 jours, L = plus d'une semaine.

## Suite donnée (02/12/2026)

Le porteur a demandé de transformer les recommandations en tickets :

| Recommandation | Ticket | Priorité |
|---|---|---|
| 3 | 086 — Un seul profil de sudation | 1 |
| 4 | 087 — Lecture unique des calculs enregistrés | 1 |
| 5 | 088 — Gestion des erreurs conforme à l'ADR 007 | 1 |
| 6, 13 | 089 — Ménage du code mort | 1 |
| 1 | 083 — Catalogue des sports | 2 |
| 7 | 090 — Tests : attente commune et horloge fixe | 2 |
| 10 | 093 — Séances à venir et ViewModel de l'accueil | 2 |
| 8 | 091 — Découper « Nouvelle séance » | 3 |
| 9 | 092 — Découper la navigation | 3 |
| 11 | 094 — Package « domaine » | 4 |
| 12 | 095 — Découper la composition du ravito (plus tard) | 5 |
| 2 | 084 — Règles par sport, natation (étude PO, plus tard) ; 085 — Triathlon (étude architecte, plus tard) | — |
