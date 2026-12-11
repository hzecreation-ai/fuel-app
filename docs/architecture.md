# Architecture — appli Android de nutrition pour sportifs d'endurance

> **Statut : 📝 PROPOSITION v0.2 (25/11/2026) — à valider par le porteur.**
> Rédigé par l'agent `architecte` à partir de `docs/besoins.md` **v1.1** (validé ; seule intégration : Intervals.icu).
> Les choix importants sont détaillés dans `docs/decisions/` (ADR 001 à 013 ; ADR 008 : connexion OAuth Intervals.icu, ticket 054 ; ADR 012 : fabrique unique des ViewModels et tests de l'appli réelle, BUG-197 ; ADR 013, **acceptée le 08/12/2026** : règles par sport dans le moteur et porte d'entrée unique « séance → cibles », réalisée par les tickets 109 à 112, 113 différé ; § 4 et § 6 mis à jour par le ticket 112 ; ADR 014, **acceptée le 09/12/2026, amendée le 11/12/2026** (séance en cours : un appui par sport) : séance multisport à segments (triathlon), réalisée par les tickets 085-b à 085-f (085-g à venir), décrite aux § 5.2, 5.4, 6.6, 7 et 9). Le découpage en tickets est dans `docs/tickets/`.
> Légende : **[VÉRIFIÉ]** = lu dans la doc officielle (URL citée) ; **[INCERTAIN]** = à confirmer (test ou décision du porteur).

---

## 1. Résumé

| Sujet | Choix | ADR |
|---|---|---|
| Langage / UI | Kotlin, Jetpack Compose (Material 3), une seule Activity | 001 |
| SDK | `minSdk 28` (Android 9), `targetSdk`/`compileSdk` = niveau exigé par le Play Store au moment du ticket 001 (36 attendu) | 001 |
| Architecture | Multi-modules Gradle légers ; MVVM (ViewModel + `StateFlow`) ; injection de dépendances **manuelle** (conteneur `AppContainer`) | 001 |
| Moteur de calcul | Module **Kotlin/JVM pur** `:engine`, sans dépendance Android, paramètres versionnés, 100 % testé | 006 |
| Sports | Catalogue `Sport` dans `:engine` (caractéristiques déclaratives), aucune comparaison à une constante ailleurs (garde-fou) ; vélo, course à pied, trail, natation (piscine / eau libre), tous proposés depuis le 084-j | 010 |
| Stockage | Room (données métier) + DataStore (profil/réglages) + coffre à secrets (Android Keystore + Tink) ; export/import JSON | 002 |
| Rappels | Alarmes exactes (`AlarmManager`) + service de premier plan « Séance en cours » ; **validé par une preuve de concept** (ticket 002) avant industrialisation | 003 |
| Réseau | Ktor Client (moteur OkHttp) + kotlinx.serialization | 001 |
| Intégration | **Intervals.icu uniquement** : connexion OAuth (code d'autorisation + PKCE, client public, portée `CALENDAR:READ` ; clé API personnelle gardée en debug seulement), lecture des séances planifiées pour pré-remplir le calcul | 004, 008 |
| Météo | Open-Meteo (gratuit, sans clé, usage non commercial, CC BY 4.0) | 005 |
| CI / publication | GitHub Actions (build, tests, lint) ; AAB signé ; piste **test fermé** Play Console | 001, ticket 021 |

**Aucun serveur** : l'appli ne parle qu'à Intervals.icu (avec le jeton de l'utilisateur) et à Open-Meteo, directement depuis le téléphone.

---

## 2. Contraintes structurantes (rappel des besoins)

- Appli utile **seule et hors-ligne** (ENF-2) : calcul, composition, échéancier, rappels, historique, export.
- **Aucune donnée personnelle sur un serveur** de l'appli (ENF-3, Q1).
- Rappels fiables écran verrouillé, dérive ≤ 1 min sur 6 h (RAP-1 CA2), sur **Samsung Galaxy S25 Ultra (One UI)** en priorité, relayés sur **Forerunner 265S** et **Edge 1030** par les notifications du téléphone, sans intégration Garmin (RAP-2).
- Une seule intégration : **Intervals.icu**, pour un seul usage — choisir une séance planifiée au moment du calcul (INT-1). Strava et l'API Garmin sont hors périmètre (INT-2, INT-3 = Won't, besoins v1.1).
- Public : porteur + quelques testeurs, test fermé Play Store.

---

## 3. Stack technique (justification courte — détail ADR 001)

| Brique | Choix | Pourquoi | Alternatives écartées |
|---|---|---|---|
| Langage | Kotlin (dernière version stable, K2) | Standard Android, coroutines, moteur partageable en JVM pur | Java (verbeux), Flutter/KMP (2ᵉ écosystème inutile : Android seul) |
| UI | Jetpack Compose + Material 3, Navigation Compose | Standard actuel, mode sombre et accessibilité natifs, moins de code | Vues XML |
| Async | Coroutines + Flow | Natif Room/DataStore/Ktor | RxJava |
| DI | Manuelle (`AppContainer` créé dans `Application`) | Appli petite (≈ 15 écrans), aucune génération de code, démarrage rapide (ENF-9), lisible par des agents sans mémoire | Hilt (à reconsidérer si le graphe grossit), Koin |
| Base de données | Room (KSP) | Requêtes typées, migrations, Flow | SQLDelight |
| Préférences | DataStore (Preferences) | Remplace SharedPreferences, asynchrone | — |
| Secrets | Android Keystore + Tink (AEAD AES-GCM) dans un DataStore dédié | `androidx.security:security-crypto` (EncryptedSharedPreferences) est **déprécié** ; Tink est maintenu par Google | EncryptedSharedPreferences |
| Réseau | Ktor Client 3 (engine OkHttp) + kotlinx.serialization | Un seul format de sérialisation (aussi pour l'export), `MockEngine` pour les tests | Retrofit + Moshi |
| Rappels | `AlarmManager` + `ForegroundService` + notifications | Seule combinaison qui tient l'heure exacte en Doze (cf. §9) | WorkManager (minimum 15 min, non exact) |
| Localisation | Position ponctuelle, permission **approximative** seulement | Juste pour la météo (HYD-2 CA3) | Localisation précise / en arrière-plan |
| Tests | JUnit 5 (JVM), Turbine, Robolectric, Compose UI test, Ktor MockEngine | Cf. §11 | — |
| Qualité | Android Lint, ktlint (via Spotless) ; detekt optionnel | Barrière CI simple | — |

Versions exactes : figées dans `gradle/libs.versions.toml` au ticket 001. `targetSdk` : **[INCERTAIN]** vérifier au ticket 001 l'exigence Play en vigueur (API 35 exigée depuis août 2025 ; API 36 probablement depuis août 2026).

---

## 4. Modules et packages

```
fuel/                                 (package provisoire : app.fuel — à remplacer quand le nom sera choisi)
├── engine/            :engine        Kotlin/JVM pur — AUCUNE dépendance Android
│   ├── (racine app.fuel.engine)       Types partagés du domaine : Sport (catalogue des sports, ADR 010), DrinkContainer,
│   │                                  IntensityLevel, SweatProfile ; paramètres versionnés (EngineParameters,
│   │                                  HydrationParameters, PerceivedEffortParameters…, valeurs par défaut sourcées) ;
│   │                                  SportRules (règles de calcul par sport, bloc EngineParameters.sportRules, rulesFor,
│   │                                  scheduleFor ; ADR 013, tickets 111 et 112)
│   ├── cycling/                       CyclingCarbCalculator (CAL-1, avec puissance)
│   ├── perceived/                     PerceivedEffortCarbCalculator (CAL-2, sans capteur)
│   ├── recovery/                      RecoveryAdvisor (CAL-3)
│   ├── hydration/                     HydrationCalculator, HydrationPlanChecker (eau + sodium + garde-fous)
│   ├── composition/                   PlanComposer (jauges, proposition auto)
│   ├── schedule/                      IntakeScheduler, ReminderPlanner (échéancier)
│   └── session/                       SessionEngine : porte d'entrée unique « séance → cibles » (SessionInput, SessionResult,
│                                      compositionTargets(), CarbMethod, décision « prises pendant » ; ADR 013,
│                                      tickets 110 et 111)
├── data/              :data          Android library
│   ├── db/                            Room : entités, DAO, migrations
│   ├── prefs/                         DataStore profil/réglages
│   ├── secrets/                       SecretStore (Keystore + Tink)
│   ├── backup/                        Export/Import JSON versionné
│   └── repository/                    ProfileRepository, ProductRepository, SessionRepository…
├── network/           :network       Android library (Ktor) — 2 clients HTTP seulement
│   ├── intervals/                     IntervalsClient + PlannedWorkoutMapper (événement → entrée moteur),
│   │                                  IntervalsSportTypes (seule table types Intervals.icu → Sport)
│   ├── weather/                       OpenMeteoClient
│   └── common/                        HttpClientFactory, erreurs typées (NoNetwork, Unauthorized, RateLimited…)
└── app/               :app           Application Android (Compose)
    ├── AppContainer.kt                DI manuelle (avec FuelApplication et MainActivity : racine de composition, ADR 011)
    ├── navigation/                    Coque, package app.fuel.navigation (ticket 101, ADR 011) : FuelApp.kt (NavHost, barre
    │                                  d'onglets flottante et « + », ticket 092), routes typées (@Serializable, Routes.kt),
    │                                  un graphe par fonctionnalité, démarrage de séance par événement (StartSessionViewModel)
    ├── ui/theme/                     Thème J : FuelPalette (seule source de couleurs), FuelTextStyles, FuelDimens, FuelShapes, FuelMotion
    ├── ui/components/                Kit J : FuelButton, ActionPair, DialogButtons, blocs connectés, messages, formes de nutriment,
    │                                  jauges, choix, compteur, champs, semaine, calendrier, barre flottante, SubScreen
    ├── ui/SportUi.kt                  Seule correspondance sport → libellé, icône, verbe du titre (HeadlineVerb), mots du contenant
    ├── domain/                        Package app.fuel.domain (ticket 094) : services d'application sans écran, pont entre
    │                                  l'appli et le moteur : SessionCalculator (adaptateur SessionRequest → SessionInput du
    │                                  moteur, ticket 110), SessionForm, SessionReplanner, SessionPrecalculator,
    │                                  SessionEditing, SaveSessionCalculation, calculs enregistrés, FuelingPlanOps, ProfileForm…
    ├── repository/                    Package app.fuel.repository (≠ app.fuel.data.repository) : dépôts qui ont besoin
    │                                  de :network, donc impossibles dans :data. UpcomingWorkoutsRepository (cache
    │                                  mémoire des séances Intervals.icu, un seul verrou pour tout l'état, ticket 093),
    │                                  PlannedWorkoutSource et son implémentation IntervalsPlannedWorkoutSource (ticket 101)
    ├── feature/onboarding/            INF-1, PRO-1
    ├── feature/session/               Saisie séance (dont « Choisir une séance Intervals.icu »), résultat, détail du calcul
    ├── feature/fueling/               Composition, échéancier
    ├── feature/live/                  Écran « Séance en cours »
    ├── feature/history/               Liste, fiche, ressenti
    ├── feature/products/              Bibliothèque
    ├── feature/settings/              Réglages, connexion Intervals.icu, rappels/batterie, export, à propos, méthode
    └── reminders/                     ReminderScheduler, AlarmReceiver, LiveSessionService,
                                       NotificationActionReceiver, BootReceiver, BatteryGuide
```

Règles de dépendance : `app → network → engine`, `app → data → engine`, `app → engine`. **`engine` ne dépend de rien** (hors stdlib Kotlin + kotlinx.serialization pour les paramètres). **`network` ne dépend pas de `data`** (ticket 083) : les identifiants Intervals.icu lui sont passés en paramètres par l'appli, qui les lit dans le coffre ; leurs règles de validité sont dans `IntervalsClient`. Aucun module ne dépend de `app`. Le module `:network` reste séparé (et non fusionné dans `:data`) pour isoler Ktor et tester les mappings sans base de données ; il est petit.

**Dépôts de `:app` (ticket 093).** Un dépôt qui manipule des types de `:network` (ici : cache en mémoire des séances Intervals.icu et de leurs erreurs) va dans `app.fuel.repository` : `:data` ne peut pas l'accueillir, puisqu'il ne dépend pas de `:network`. Un dépôt qui ne lit que la base, DataStore ou le coffre reste dans `:data` (`app.fuel.data.repository`). Ces dépôts ne contiennent ni écran ni ViewModel. L'interface `PlannedWorkoutSource` (ticket 094) et son implémentation Intervals.icu `IntervalsPlannedWorkoutSource` (coffre + réseau, ticket 101) sont dans `repository/` ; `AppContainer` les branche. Les textes d'erreur Intervals.icu (`IntervalsError`, `MissingField.labelRes()`) restent à l'écran, dans `feature/session/IntervalsPick.kt`.

**Package domaine et dépendances entre packages de `:app` (tickets 094 et 101, [ADR 011](decisions/011-coque-de-navigation-et-racine-de-composition.md)).** Un service sans écran utilisé par plusieurs fonctionnalités (calcul d'une séance et son formulaire, calculs enregistrés, replanification, pré-calcul de l'accueil, modification et enregistrement d'une séance, plan de ravito, conversion produit → moteur, formulaire du profil, règles des séances planifiées Intervals.icu) va dans `app.fuel.domain`, pas dans le package d'un écran. La **racine de composition** de `:app` est formée des fichiers de la racine `app.fuel` (`AppContainer`, `FuelApplication`, `MainActivity`) et de la coque `navigation/` : ce sont les seuls endroits qui importent `feature/*`. Règles, vérifiées par `PackageDependencyGuardTest` (code livré de `:app`, **sans aucune exemption par chemin**) :
- `ui/` (kit graphique, thème, `SportUi`, `HeadlineVerb`) n'importe ni `feature/` ni `navigation/` ;
- `domain/` et `repository/` n'importent ni `feature/`, ni `navigation/`, ni `ui/`, ni Compose, ni `app.fuel.R` : ils renvoient des valeurs et des codes (énumérations), jamais un identifiant de ressource ; le texte est choisi à l'écran (ex. `ReplanIssue`, traduit dans `ReplanPanel`), comme pour le moteur (ADR 006) ;
- un `feature/x` n'importe pas `navigation/`, ni d'un autre `feature/y` autre chose que des éléments d'**affichage** partagés (formats `SessionFormat`, textes des codes du moteur, champs du profil, composables et modèle d'affichage des séances à venir communs à l'accueil et à Nouvelle séance…), listés un par un dans le test ; toute logique métier partagée passe par `domain/` ;
- `reminders/` et `location/` n'importent pas `navigation/` ;
- `navigation/` et la racine `app.fuel` ne sont pas contrôlés (racine de composition).

**Catalogue des sports (ticket 083, ADR 010).** `Sport` (`:engine`, `app.fuel.engine.Sport`) est le seul endroit qui dit ce que chaque sport permet, par des caractéristiques déclaratives : `supportsPower` (méthode avec puissance CAL-1 ; vélo), `supportsCourseEstimate` (durée estimée d'un parcours distance + D+ ; trail), `container` (bidon ou flasque). (`canFuelDuringEffort` a été retirée au ticket 111 : remplacée par `SportRules.duringEffort`, ADR 013.) **Règle de partage catalogue / `SportRules`** (ADR 013 § 1) : ce que le moteur lit pour **calculer** est un paramètre versionné, enregistré avec la séance, dans `EngineParameters.sportRules` (`SportRules`, lu par `rulesFor(sport)` / `scheduleFor(sport)`) ; ce que **seule l'appli** lit (libellé, icône, champs du formulaire, contenant affiché, notifications) reste une caractéristique du catalogue `Sport`, non versionnée. Le moteur sans capteur reçoit le sport tel quel (plus d'`EnduranceSport`). Hors du catalogue, aucun sport n'est comparé à une constante : une règle passe par une caractéristique ou un `when` exhaustif (vérifié par le compilateur), ce que contrôle le test garde-fou `SportCatalogGuardTest` (`:app`, parcourt le code des quatre modules). Côté interface, `ui/SportUi.kt` porte libellé, icône, verbe du titre de l'accueil et mots du contenant ; côté Intervals.icu, `IntervalsSportTypes` porte la table des types. Room, DataStore et l'export stockent le sport par son **nom** : déplacer l'énumération n'a demandé ni migration ni changement de format ; ne jamais renommer une constante. Ajouter un sport = une constante dans `Sport`, puis ce que le compilateur réclame (`SportUi`, `IntervalsSportTypes`, textes exhaustifs), chaînes et icône.

**Natation au catalogue (ticket 084-c, décisions D1, D5, D6 de la fiche 084).** `Sport.SWIMMING` est la dernière constante (l'ordre sert au tri de l'export) : `supportsPower = false`, `supportsCourseEstimate = false`, `container = null` (le contenant devient facultatif : `SportUi.container` et `ReminderWording.containerToFinish` sont nullables, les lecteurs de la piste « boire en continu » — `ScheduleScreens`, `ScheduleTimelineView`, `ReminderTexts` — n'affichent rien sans contenant), `waterVenues = { POOL, OPEN_WATER }` (vide pour les sports à terre ; `WaterVenue.feedSupportPossible` : vrai en eau libre seulement), `remindersDuringEffort = false` (vrai à terre ; premier lecteur au 084-g). **Masquage provisoire levé au 084-j** : `SportUi.offered` et `OFFERED_SPORTS` sont supprimés, les listes de choix (onboarding, profil, formulaire, filtre de l'historique) lisent `SPORTS = Sport.entries`. Libellé « Natation », icône originale `ic_sport_swimming` (084-a § 6), verbe « tu nages » (`HeadlineVerb.SWIM`) ; séance affichée « Natation · Piscine » / « Natation · Eau libre » (`ui/SessionSportLabel.kt`, accueil et historique).

**Import Intervals.icu de la natation (ticket 084-h, CA17 du 084).** `IntervalsSportTypes.typeOf(WaterVenue)` (`when` exhaustif : `POOL` ↔ `Swim`, `OPEN_WATER` ↔ `OpenWaterSwim`) est la seule correspondance type ↔ variante ; `typesOf` d'un sport d'eau est l'ensemble des types de ses `waterVenues`, `waterVenueOf(type)` le chemin inverse. `PlannedWorkoutMapper` remplit `PlannedWorkout.waterVenue` (variante gardée seulement si le sport reconnu la propose) et ne reprend pas `icu_ftp` pour un sport d'eau (IF, travail prévu et puissance des blocs sont déjà réservés à `supportsPower`). `toPrefill` transmet le lieu dans `SessionPrefill.waterVenue`, que `SessionForm.prefilled` applique **après** `withSport` (qui remet la piscine) et seulement s'il est proposé par le sport ; ravitaillement à faux, eau vide (défaut du moteur), pas de météo de l'air (ni position ni prévision, ni dans le pré-calcul de l'accueil, ni à l'ouverture). Ces séances apparaissent en natation dans l'accueil et la liste (masquage D6 levé au 084-j).

**Saisie d'un sport d'eau (ticket 084-e, décisions D1, D2, D6 de la fiche 084).** `SessionForm` porte `waterVenue`, `waterTemperatureText`, `wetsuit`, `feedSupport` ; tout se lit sur le catalogue : `usesAirWeather` (`Sport.waterVenues` vide), `venue` (lieu choisi s'il est proposé, sinon le premier de `WaterVenue` présent dans `waterVenues` : piscine), `feedSupportOffered` (`WaterVenue.feedSupportPossible`). `toRequest()` n'envoie l'eau que pour un sport d'eau, le ravitaillement que là où il est possible, et la météo de l'air que pour un sport à terre ; `withSport` vers un **autre** sport remet lieu, eau, combinaison et ravitaillement à zéro (le moteur les refuse à terre) et un sport d'eau vide la météo de l'air. Champ `SessionField.WATER_TEMPERATURE` (erreur `WATER_TEMPERATURE_OUT_OF_RANGE` écrite sous le champ). Écran (`feature/session/WaterSection.kt`) : « Lieu », ligne « Ravitaillement prévu » (eau libre), « Conditions de l'eau » replié par défaut (forcé déplié en cas d'erreur) à la place du bloc Météo ; ni position ni prévision pour un sport d'eau (`SessionWeatherController`, `SessionPrecalculator`, `SessionReplanner`). Modification et replanification relisent les champs d'eau (`SessionEditing.formOf` ; `storedRequest()` les reprend aussi des colonnes du 084-d à défaut d'`inputsJson`). Depuis le 084-j, le choix du sport lit tout le catalogue en tuiles (`ChoiceGroupLayout.Tiles` : 4 sur une rangée, 2 × 2 quand un libellé ne tient pas) ; `SessionFormLayout.sportChoices` est supprimé.


**Hypothèses d'une séance sans prise (BUG-205, arbitrage de l'architecte du 09/12/2026, `docs/revues/2026-12-09-084j-architecte.md`).** Asymétrie voulue et définitive : `withoutIntakes` retire du résultat les étapes et les avertissements « cible pendant », mais garde toutes les hypothèses dans `SessionResult.assumptions` (sorties figées des corpus v7 et v8 intactes) ; leur tri pour l'affichage est une règle du moteur, `shownAssumptions` (`session/NoIntakeScope.kt`, `when` exhaustif sur `AssumptionCode`), que l'appli applique au détail et à l'instantané (`SessionCalculation.shownAssumptions`). Ne pas déplacer ce tri dans `withoutIntakes` à une version future : ce serait un changement de code qui modifierait les sorties figées de toutes les versions.
---

## 5. Modèle de données

### 5.1 Profil et réglages (DataStore — une seule instance)

| Champ | Type | Contraintes / défaut |
|---|---|---|
| `mainSport` | enum `CYCLING, RUNNING, TRAIL, SWIMMING` (natation depuis le 084-j ; + `TRIATHLON` en V2) | obligatoire (PRO-1 CA1) |
| `sports` | set | ⊇ `mainSport` |
| `ftpW` | Int? | 50–600 (PRO-1 CA2) |
| `weightKg` | Double? | 30–200 |
| `sweatProfile` | enum `LIGHT, MEDIUM, HEAVY` | `MEDIUM` (PRO-1 CA3) |
| `reminderIntervalMin` | Int | défaut 20 (RAV-4 CA1) |
| `disclaimerAcceptedVersion` | Int? | INF-1 |
| `intervalsAthleteId` | String? | INT-1 (`0` = athlète de la clé ; la clé, elle, est dans le coffre) |
| `units` | enum `METRIC` | seul choix au MVP (PRO-4) |

### 5.2 Tables Room

```
Product(id PK, name, type[GEL|BAR|DRINK|FOOD|HOMEMADE_GEL|OTHER], carbsG, sodiumMg?, volumeMl?,
        caffeineMg?, isFavorite, isBuiltIn, deletedAt?,            -- suppression logique (RAV-1 CA3)
        icon?, accent?,                                            -- 032 : null = icône du type, vert de la palette
        stock?, stockAlertThreshold?)                              -- 049 : unités, null = non suivi ; jamais pour une boisson

PlanTemplate(id PK, name, sport, durationMin, createdAt)          -- modèle réutilisable (RAV-2 CA3)
PlanTemplateItem(templateId FK, productId FK, quantity)

Session(id PK, sport, plannedStartAt, durationMin, elevationGainM?,
        intensityMode[IF|POWER_VI|RPE|LEVEL], intensityValue1, intensityValue2?,
        tempC?, humidityPct?, weatherSource[AUTO|MANUAL|NONE],
        status[DRAFT|PLANNED|RUNNING|PAUSED|DONE|ABANDONED],
        startedAt?, endedAt?, pausedTotalMs,
        origin[MANUAL|INTERVALS], originExternalId?, originName?,   -- séance Intervals.icu choisie (INT-1)
        -- instantané des résultats, pour reproductibilité (PRO-3 CA2, ENF-13) :
        engineVersion, paramsJson, targetCarbsGph, targetCarbsTotalG, targetWaterMlph, targetSodiumMgph,
        calcDetailsJson,
        waterVenue?[POOL|OPEN_WATER], waterTempC?, wetsuit?, feedSupport?)
        -- 084-d (base v9, D7) : variante et conditions d'eau recopiées de la saisie (inputsJson reste la référence du
        --   calcul) ; toutes null pour une séance à terre ou antérieure à la v9 ; waterVenue stocké par son nom,
        --   convertisseur tolérant (nom inconnu ⇒ null, comme l'icône d'un produit). Migration automatique 8 → 9.
        -- 085-b (base v10, ADR 014) : + format[SINGLE|MULTISPORT] NOT NULL DEFAULT 'SINGLE'. Triathlon : sport = sport du
        --   segment vélo (fixe), durationMin et cibles = totaux, inputsJson = MultisportRequest (décodeur unique selon
        --   format) ; colonnes d'eau nulles (natation du triathlon : eau libre imposée, sans saisie de l'eau).

SessionSegment(id PK, sessionId FK ON DELETE CASCADE (index), position 0–4 (unique par séance),
        kind[SPORT|TRANSITION] (par nom), sport? (nul en transition), durationMin, distanceKm?, elevationGainM?,
        intensityMode?, intensityValue1?, intensityValue2?, intensityLevel?, startedAt?,
        intakeIntervalMin?, hydrationRhythmMin?)
        -- 085-b (architecte, 09/12) : transition ⇔ sport et intensité tous nuls ; segment sportif ⇒ sport et mode renseignés
        --   (SessionSegmentEntity.isConsistent, vérifié à l'écriture par le dépôt et à l'import au 085-f).
        -- 085-b (base v10, ADR 014) : ordre fixe natation, T1, vélo, T2, course ; aucune ligne pour une séance simple ;
        --   aucune colonne d'eau. Migration automatique 9 → 10 (nouvelle table et colonnes facultatives, sans recopie).
        -- 085-d3 (base v11, migration automatique 10 → 11) : intervalle et rythme du segment (écran Horaires), figés au
        --   démarrage (085-e) ; null en transition et en natation.
        -- 085-e (ADR 014, amendement du 11/12) : startedAt = début d'un SPORT confirmé (natation : départ de la séance ;
        --   vélo, course : leur bouton) ; jamais posé sur T1 / T2 (et non lu s'il l'est). Convention des heures prévues :
        --   session.startedAt + pausedTotalMs + temps de séance du début, décalé de chaque pause suivante (reprise, arrêt
        --   en pause). Ce n'est PAS une heure murale après une pause : lire via SegmentTimeline.elapsedAt (temps de
        --   séance). Pas de colonne d'heure murale (pas de migration 11 → 12, ADR 014 amendement § E).

SessionItem(id PK, sessionId FK, productId?, productSnapshotJson, quantity, segmentPosition?)
        -- instantané du produit : la séance reste lisible si le produit est supprimé
        -- 085-b : segmentPosition = segment du produit emporté (bidon vélo, flasque course) ; null pour une séance simple

ScheduledIntake(id PK, sessionId FK, sessionItemId?, segmentPosition?, plannedOffsetSec, kind[EAT|DRINK|BOTH],
        label (≤ 40 car.), carbsG, waterMl, sodiumMg,
        status[PENDING|FIRED|TAKEN|SKIPPED|MISSED], firedAtElapsed?, firedAtWall?, actedAt?,
        portionsJson?)                                             -- 049 : [{productId, quantity, deducted?}], parts de chaque produit
        -- firedAt sert à mesurer la dérive (RAP-1 CA2)
        -- 085-b : segmentPosition = segment de la prise (null pour une séance simple) ; plannedOffsetSec reste sur l'axe
        --   global de la séance, jamais réécrit : recalé à la lecture par segment (SegmentTimeline, § 9)
        -- 049 (base v8) : le stock suit les transitions de statut dans la transaction du DAO (SessionDao.syncStock) :
        --   vers TAKEN, chaque produit au stock suivi perd sa part sans descendre sous 0 (retrait noté dans `deducted`) ;
        --   depuis TAKEN, il récupère exactement `deducted`. Idempotent ; prise sans parts (manuelle, avant v8) ignorée.

Feedback(sessionId PK/FK, effort? 1–5, form? 1–5, digestion? 1–4, digestiveComfortLegacy? 1–5 (lecture seule), symptoms (set encodé), comment?, createdAt)
  -- ticket 034 (base v7) : energy → form, digestiveComfort → digestiveComfortLegacy (migration automatique)
```

Les séances planifiées Intervals.icu **ne sont pas stockées** : elles sont lues à la demande ; seule la séance de l'appli créée à partir de l'une d'elles garde `originExternalId` et `originName`.

Valeurs « réalisées » (HIS-1 CA2) : glucides / eau / sodium consommés = somme des `ScheduledIntake` au statut `TAKEN` (+ ajouts manuels), **calculées**, pas stockées en double.

`SessionDetails` (relation Room de lecture : séance, produits, prises, ressenti) porte aussi `segments` (BUG-216 ; vide pour une séance simple, ordre non garanti, trier par `position`) : la liste, la fiche et l'écran de fin d'un triathlon lisent les débuts de segment sans requête par séance.

### 5.3 Secrets (coffre chiffré, jamais exportés, jamais journalisés)

Connexion Intervals.icu (ADR 008, ticket 054) : `intervals_auth_mode` (`OAUTH` ou `API_KEY`), `intervals_access_token` (jeton OAuth), `intervals_athlete_id`, `intervals_athlete_name`, `intervals_scope`, `intervals_oauth_pending` (tentative en cours : `state`, vérificateur PKCE, heure ; consommée au retour, 10 min au plus) et, en debug seulement, `intervals_api_key` (purgée au démarrage d'un build release). Écriture groupée (`SecretStore.putAll`, un seul `edit` du DataStore). Aucun `client_id` ni secret d'application dans l'appli : l'identifiant client public est injecté au build (`local.properties` ou variable `INTERVALS_CLIENT_ID`).

### 5.4 Export / import (HIS-5)

Fichier JSON unique, indenté et lisible, `kerozen-export-AAAAMMJJ.json` (ticket 017 ; `fuel-export-…` avant le nom D4, contenu identique) : `{ format: "app.fuel.backup", formatVersion, schemaVersion, exportedAt, profile, products, templates, sessions[…avec items, intakes, feedback] }`. `formatVersion` est la version du format d'export, `schemaVersion` la version de la base Room au moment de l'export. Un fichier dont l'une des deux versions est plus récente que celles de l'appli est refusé (« version plus récente »). Les produits incluent les génériques et les produits supprimés logiquement. Les identifiants sont conservés. Les colonnes JSON des séances et les instantanés produit sont imbriqués. Format 2 (ticket 034) : ressenti `effort`, `form`, `digestion`, `digestiveComfortLegacy` ; un fichier au format 1 (`energy`, `digestiveComfort`) reste importable avec la même correspondance que la migration de la base. Ticket 049 (même format, champs facultatifs) : `stock` et `stockAlertThreshold` des produits, `portions` des prises ; un fichier sans eux s'importe sans stock suivi ; un stock sur une boisson est ignoré (pas de stock pour les boissons, décision du porteur) ; stock et seuil sont bornés à 10 000. Ticket 084-d (même format 2, champs facultatifs, **schéma 9**) : `waterVenue` (par son nom ; inconnu = aucun), `waterTempC`, `wetsuit` et `feedSupport` des séances de natation, jamais écrits pour une séance à terre (export d'une séance de vélo, course ou trail identique à celui du schéma 8) ; un fichier du schéma 8 (sans eux) s'importe avec ces colonnes vides ; des colonnes d'eau incohérentes avec le sport (eau sur une séance à terre, ravitaillement en piscine) font refuser le fichier comme abîmé. Ticket 085-f (ADR 014 § 5, décision du porteur du 09/12/2026 ; **même format 2**, champs facultatifs, **schéma 10**) : `format` et `segments` de la séance, `segmentPosition` des produits emportés et des prises, jamais écrits pour une séance simple (export identique à celui du schéma 9) ; absents = `SINGLE`, aucun segment. Pas de format 3 : une version antérieure refuse déjà un export du schéma 10 par son en-tête (voir ci-dessous), elle ne peut donc pas importer un triathlon en perdant ses segments. Livré (085-f, schéma 11) avec `intakeIntervalMin` et `hydrationRhythmMin` des segments. Le `startedAt` d'un segment est copié tel quel avec `pausedTotalMs` de la séance : l'aller-retour garde les temps de séance (convention du § 5.2) ; le fichier ne contient pas d'heure murale fiable du début d'un segment après une pause, et aucun lecteur n'en a besoin (ADR 014, amendement § E).

**Limite des versions antérieures (note technique (a) du 084)** : l'en-tête (format, `schemaVersion`) est lu **avant** toute séance ; une version de l'appli construite avant le 084-d (schéma 8) refuse donc en bloc, avec le message « version plus récente », tout export du schéma 9 ou plus — même s'il ne contient aucune séance de natation. Pas d'import partiel ni de refus « fichier abîmé » sur la constante `SWIMMING` inconnue de son énumération `Sport`. Test : `WaterBackupTest` (décodeur configuré pour le schéma 8).

**Exclus** : la connexion Intervals.icu (jeton ou clé, coffre), l'identifiant d'athlète Intervals.icu, l'acceptation de l'avertissement santé (propre à la personne qui utilise le téléphone) et la localisation. Le fichier est écrit et lu via le *Storage Access Framework* (aucune permission de stockage).

**Import = remplacement complet après confirmation, sans fusion** (décision du porteur, 30/11/2026). Le fichier est entièrement vérifié avant toute écriture (versions, références, valeurs plausibles), puis la base est remplacée en une seule transaction et le profil mis à jour. Le coffre n'est pas touché. L'import est refusé pendant une séance en cours. Une séance en cours dans le fichier est importée « Interrompue ».

Sauvegarde Android automatique (R10) : **activée** pour la base Room et le DataStore profil, **exclue** pour le coffre à secrets (`dataExtractionRules` / `fullBackupContent`).

---

## 6. Moteur de calcul (`:engine`) — détail ADR 006

Principes : fonctions pures `entrée → résultat + détail des étapes`, aucun accès réseau/disque/horloge, tous les seuils dans `EngineParameters` (versionnés : `engineVersion`), chaque valeur par défaut documentée avec sa source dans le KDoc et sur la page « Comment c'est calculé » (INF-2).

### 6.0 Porte d'entrée « séance → cibles » (`session/SessionEngine`, ADR 013 § 2, ticket 110)
- `SessionEngine(parameters).calculate(SessionInput): EngineResult<SessionResult>` est le **seul** chemin de calcul d'une séance : `SessionInput` décrit un segment d'un seul sport (sport, durée facultative si parcours, intensité `Power` — IF ou Pmoy + VI, FTP, travail prévu — ou `Perceived` — RPE ou niveau —, parcours, air, athlète). Le moteur choisit la méthode (§ 6.1 si `Sport.supportsPower` et intensité puissance, sinon § 6.2, parcours seulement si `supportsCourseEstimate`), retient la durée (saisie, estimée du parcours, sinon `DURATION_MISSING`), calcule eau et sodium (§ 6.4) avec l'IF calculé par le vélo, le RPE ou le niveau, et fusionne les erreurs glucides puis eau/sodium sans doublon (BUG-013, intensité neutre RPE 5 si l'intensité saisie est inutilisable).
- `SessionResult` : durée retenue, glucides (`SessionCarbs` : valeurs, étapes, avertissements, hypothèses, récupération), eau/sodium, `engineVersion`, `parameters` ; `SessionResult.compositionTargets()` donne les cibles de la composition (§ 6.5), plafond de la séance compris (étape `SOFT_CAP`, BUG-172).
- Dans l'appli, `domain/SessionCalculator` n'est qu'un adaptateur sans règle (`SessionRequest` → `SessionInput`, résultat → `SessionCalculation`) ; `SessionTargets.of` utilise `compositionTargets()` ; la page « méthode » (`MethodFacts`) calcule son exemple par `SessionEngine`. Garde-fou `EngineEntryGuardTest` (seconde barrière depuis le 111, les calculateurs étant `internal`) : hors de `:engine`, aucun appel direct à `CyclingCarbCalculator`, `PerceivedEffortCarbCalculator` ou `HydrationCalculator`.
- **Ce qui reste appelé à part, avec les réglages du sport** (ADR 013 § 2, ticket 112) : la composition (`PlanComposer`, cibles par `SessionTargets.of` → `compositionTargets()`), l'échéancier et la piste hydratation (`IntakeScheduler`, `HydrationRhythm`, `ScheduleMapping.inferInterval`), les rappels (`ReminderPlanner`) sont interactifs ou liés aux produits : l'appli les appelle elle-même, avec `parameters.scheduleFor(sport)` du sport de la séance (paramètres enregistrés avec la séance), **sans aucune comparaison de sport**. `ScheduleViewModel` expose ces réglages effectifs dans `ScheduleUiState.scheduleParameters` (bornes du compteur d'intervalle `IntervalSteps.bounds`, textes des erreurs de l'échéancier dans `EngineTexts`) ; `LiveReminders` les relit à chaque recalcul (même source, donc rappels identiques après redémarrage) ; `FuelingViewModel` ne lit aucun réglage d'échéancier. La piste « boire en continu » se lit dans `rulesFor(sport).continuousHydration` (aucun lecteur avant le 084). Garde-fou `ScheduleParametersGuardTest` : hors de `engine/src/main`, aucune lecture du bloc `schedule` d'un `EngineParameters` (`parameters.schedule`, `EngineParameters::schedule`…), **une seule exception** nommée : `feature/settings/MethodFacts.kt` (page « méthode », dont les sections générales décrivent les règles communes ; sa section « Natation », ticket 084-i, lit `rulesFor(SWIMMING)` et `scheduleFor(SWIMMING)`, jamais le bloc commun).
- **Règles par sport** (ADR 013 § 1, ticket 111) : `EngineParameters.sportRules: Map<Sport, SportRules>` (bloc sérialisé avec la séance ; vide au constructeur, donc pour les paramètres enregistrés avant le 111 ; une entrée par sport dans `DEFAULT` par `SportRules.defaultFor`, `when` exhaustif). `rulesFor(sport)` = entrée du bloc, sinon les règles communes ; les valeurs du constructeur de `SportRules` sont les règles communes v7 et ne changent jamais (une nouvelle règle passe par `defaultFor` et une nouvelle `ENGINE_VERSION`). Champs : `duringEffort` (`ALWAYS | NEVER | WITH_FEED_SUPPORT`), `minDurationForIntakesMinutes`, `carbSoftCapGramsPerHour` / `trainedGutCarbSoftCapGramsPerHour`, `intakeIntervalMinutes`, `noCarbFirstMinutes` / `noCarbLastMinutes`, `continuousHydration`, `sweatSource` (`AIR` | `WATER`, la seconde acceptée depuis le 084-b, § 6.4), `maxWaterMlPerHour`. `SessionEngine` applique le plafond glucides du sport en plus de celui de la méthode (étape `SOFT_CAP` = plafond retenu), le plafond d'eau du sport en plus des garde-fous, et la décision « prises pendant » (`SessionResult.intakesDuring` : `Allowed` ou `None(SPORT | DURATION | NO_FEED_SUPPORT)`, cibles pendant à 0, perte sudorale gardée). `SessionResult` porte aussi `rules` et `carbMethod` (`POWER | PERCEIVED`, seule source de la méthode, lue par l'appli dans `SessionCalculation.carbMethod`). `scheduleFor(sport)` = `schedule` avec l'intervalle et les fenêtres du sport (égal à `schedule` pour les règles communes) ; `continuousHydration` se lit dans `rulesFor(sport)`. Les trois calculateurs sont `internal` à `:engine`. Aucun chiffre changé pour le vélo, la course et le trail (`ENGINE_VERSION` 7, corpus figé v7 vert). Garde-fou `SportRulesGuardTest` : aucune construction `SportRules(` hors de `SportRules.kt`.
- **Préparation de la natation** (ticket 084-b, note technique et décision D2 de la fiche 084) — sans sport nouveau ni chiffre changé (`ENGINE_VERSION` 7, corpus figé v7 vert et intact) :
  - **Relecture tolérante de `sportRules`** : sérialiseur dédié `SportRulesMapSerializer` (`:engine`, `kotlinx-serialization-core` seul). Écriture : JSON identique octet pour octet à celui des tickets 111–112 (clés = noms des sports, ordre de la map). Lecture : une entrée dont la **clé** n'est pas un sport connu (sport d'une version ultérieure) est ignorée, ordre du texte conservé ; une **valeur** inconnue dans l'entrée d'un sport connu reste une erreur (`SessionTargets.of` retombe sur les cibles enregistrées). Comme pour tout champ inconnu, le saut de l'entrée repose sur `ignoreUnknownKeys` (`PersistenceJson`). Limite documentée : les versions construites avant le 084-b (111 à 112) ne relisent pas une clé inconnue (fiche 084, décision (a)).
  - **Entrées d'eau** : `enum class WaterVenue { POOL, OPEN_WATER }` (racine de `:engine`) ; `SessionInput.water: WaterConditions?` (`venue`, `temperatureCelsius?`, `wetsuit = false`) et `SessionInput.feedSupport = false` (défauts = comportement v7 ; l'adaptateur `SessionCalculator` ne les renseigne pas avant le 084-d). Erreur `WATER_TEMPERATURE_OUT_OF_RANGE` (bornes de `hydration.waterSweat`, 0–40 °C), contrôlée dès que la température de l'eau est fournie, fusionnée dans l'ordre et sans doublon (BUG-013). Contrôles liés au catalogue (variante, ravitaillement en piscine, eau pour un sport à terre) : 084-c.
  - **Décision « prises pendant »** : `WITH_FEED_SUPPORT` + `feedSupport` ⇒ selon la durée minimale, prises seulement si la durée retenue est **strictement** supérieure à `minDurationForIntakesMinutes` (décision PO Q3 : 90 min pile, aucune prise ; sans effet pour les règles communes, seuil 0) ; sans ravitaillement ⇒ `None(NO_FEED_SUPPORT)` (la politique prime sur la durée).
  - **Séance sans prise cohérente** (`SessionEngine.withoutIntakes`, classement `session/NoIntakeScope.kt`, deux `when` exhaustifs sur `StepId` et `WarningCode`) : cibles, totaux et cible brute à 0, `capped = false` ; glucides : avertissements retirés, étapes gardées seulement pour la durée (durée, parcours et durée estimée du trail) ; eau et sodium : étapes et avertissements « cible pendant » retirés (dont `ALLOWED_FLUID_DEFICIT`, `WATER_NEEDED_PER_HOUR`, `WATER_FLOOR`, `WATER_CEILING`, cibles, totaux et tout le sodium ; `WATER_CAPPED_AT_MAX`, `WATER_LIMITED_BY_SWEAT_LOSS`, `SODIUM_CAPPED_AT_MAX`, `SODIUM_RAISED_TO_MIN`), estimation de la perte gardée (conditions, facteurs, `SWEAT_RATE`, `HEAT_STRESS`, `TEMPERATURE_OUTSIDE_TABLE`, `BODY_MASS_FACTOR_BOUNDED`, `SWEAT_LOSS_CAPPED`, `INTENSITY_*_TABLE` de l'indice de transpiration), `EXPECTED_BODY_MASS_LOSS` et `EXPECTED_LOSS_ABOVE_TARGET` recalculés sans eau bue. Sans étape `SOFT_CAP`, `compositionTargets()` n'a plus de plafond de séance. L'appli lit `intakesDuring` et n'ouvre ni composition ni horaires d'une séance sans prise (écrans : 084-f, 084-g).
- **Règles de la natation, `ENGINE_VERSION = 8`** (ticket 084-c, décisions D2, D4, D9 de la fiche 084 et réponses du PO du 08/12/2026) — vélo, course et trail gardent les règles communes, aucun chiffre changé :
  - **Nouveaux champs de `SportRules`**, tous à valeur commune `null` (donc sans effet à terre, JSON des règles communes complété de ces clés à `null`) : `trainedGutCarbSoftCapAfterMinutes` (plafond « intestin entraîné » seulement **au-delà** de cette durée, `carbSoftCapFor(trainedGut, durée)`), `minIntakeIntervalMinutes` / `maxIntakeIntervalMinutes` (bornes de l'intervalle du sport, comprises dans celles du bloc `schedule`, contrôlées par `EngineParameters`), `beforeMealAndWaterFromMinutes`, `beforeCarbSnack` (`CarbSnackRule` : à partir de, grammes min / max, fenêtre), `afterThirstAndMealFromMinutes`, `escortWithoutFeedSupportAfterMinutes`.
  - **`SportRules.defaultFor(SWIMMING)`** : `WITH_FEED_SUPPORT`, prises au-delà de 90 min, plafonds 60 / 90 g/h (90 seulement au-delà de 150 min), intervalle 30 min (bornes 20–45), aucune prise de glucides avant 45 min, `noCarbLastMinutes = null` (15 min communes), `continuousHydration = false`, `sweatSource = WATER`, eau ≤ 400 mL/h, conseils avant dès 0 min (repas, verre d'eau), collation 30–60 g dans l'heure avant dès 75 min **incluses**, conseils après dès 0 min, accompagnateur **strictement** au-delà de 120 min. Pas de plancher de 30 g/h (matrice du ressenti telle quelle, plafonnée). Valeurs et statuts : `engine/SOURCES.md`.
  - **Intervalle** : `scheduleFor(sport)` reprend aussi les bornes du sport et pose `ScheduleParameters.windowsApplyToAllIntakes` quand le sport ne boit pas en continu (l'eau plate et le sel de `IntakeScheduler` suivent alors la fenêtre des glucides ; champ jamais écrit à `false`, JSON du bloc `schedule` inchangé à terre). `EngineParameters.intervalFor(sport, préférence)` : l'intervalle du sport prime sur la préférence du profil (Q1), sinon la préférence, sinon le défaut (premier lecteur de l'appli : 084-g).
  - **Conseils** : `SessionResult.advice` (`SessionAdvice` : `before` — `CARB_MEAL`, `WATER_GLASS`, `CARB_SNACK` —, `snack` en grammes et minutes, `after` — `DRINK_TO_THIRST`, `USUAL_MEAL` —, `warnings` — `ESCORT_WITHOUT_FEED_SUPPORT`, en eau libre sans ravitaillement seulement) ; `SessionAdvice.NONE` à terre. CAL-3 reste rendue (Q9). Textes tutoyés dans `EngineStrings` / `EngineTexts` (chiffres lus dans le résultat et les règles), affichés au 084-f.
  - **Contrôles du catalogue** (après les erreurs glucides puis eau / sodium, sans doublon) : `WATER_CONDITIONS_NOT_ALLOWED` (conditions d'eau pour un sport sans variante d'eau ; elles ne sont alors jamais lues), `WATER_VENUE_INVALID` (sport d'eau sans variante, ou variante hors de `waterVenues`), `FEED_SUPPORT_NOT_ALLOWED` (ravitaillement hors d'une variante qui le permet : piscine, sport à terre).
  - **Eau** : avertissement `WARM_WATER` (eau **strictement** au-delà de `hydration.waterSweat.warmWaterAboveCelsius` = 28 °C, ou de `wetsuitWarmWaterAboveCelsius` = 24 °C avec la combinaison ; jamais sans température saisie ; distinct de `HEAT_STRESS` ; classé « estimation de la perte », gardé sans prise) ; hypothèse `BODY_MASS_USED_IN_WATER` à la place de `BODY_MASS_USED` dans l'eau (le poids n'y sert qu'au déficit toléré et à la perte attendue).
  - **Appli** : `SessionRequest` gagne `waterVenue`, `waterTemperatureCelsius`, `wetsuit`, `feedSupport` (`@EncodeDefault(NEVER)` : jamais écrits à leur valeur par défaut, `inputsJson` d'une séance à terre identique octet pour octet ; `FORMAT_VERSION` reste 1) ; `toInput()` les recopie (`water` seulement si une variante est saisie) ; `SessionCalculation.advice`. Room et export inchangés (084-d).
  - **Non-régression** : corpus figé v7 (`golden/engine-v7`) intact et vert, avec **une seule** exception nommée dans `GoldenCorpusTest` (clés `engineVersion` attendues à 7 comparées à `ENGINE_VERSION`) ; corpus figé v8 (`golden/engine-v8`, 3 073 cas : les cas v7 à l'identique puis 520 cas de natation), sa propre empreinte, son test `GoldenCorpusV8Test` sans exception. Une séance à terre écrite en v8 (paramètres avec la clé `SWIMMING`) est relue à l'identique par le code du 084-b (CA11).

### 6.1 Vélo avec puissance (CAL-1) — méthode Pulford « étendue »
1. Intensité : soit IF saisi, soit puissance moyenne + VI ⇒ `NP = Pmoy × VI`, `IF = NP / FTP`.
2. Puissance moyenne `Pmoy = NP / VI` (VI = 1,0 par défaut si IF saisi seul) ⇒ `kJ/h = Pmoy × 3,6`. Si une séance Intervals.icu fournit le travail prévu (`joules`), `kJ/h = joules / 1000 / durée(h)` peut être utilisé directement (affiché dans le détail). Sans `joules`, l'appli (`:network` `WorkoutAveragePower`, ticket 096) déduit Pmoy des blocs du `workout_doc` (fraction de FTP × FTP du profil) et passe `Pmoy × durée` au moteur par le même champ `plannedWorkJoules` (moteur inchangé ; conditions de validité et replis : ADR 004, ligne `joules`).
3. Dépense ≈ kJ mécaniques ≈ kcal métaboliques (rendement ≈ 24 % compensé par 4,184 kJ/kcal — approximation classique, à citer).
4. Part glucidique de la dépense = f(IF) (table paramétrable par paliers, interpolation linéaire).
5. Glucides oxydés g/h = kcal/h × part / 4.
6. Facteur de remplacement / absorption = f(durée) (table paramétrable).
7. Cible = min(oxydés × facteur, plafond doux) ; drapeau `capped` si plafonné (CAL-1 CA3). Plafond doux (moteur v7, ticket 097) = min(120 g/h, plafond selon la durée : 60 g/h jusqu'à 1 h 15, 80 g/h à 2 h, 90 g/h dès 2 h 30 — ou, si le profil indique un intestin entraîné (champ `trainedGut` du profil, exporté), 60 g/h jusqu'à 1 h 15 puis montée linéaire directe jusqu'à 120 g/h à 2 h 30 (72 g/h à 1 h 30, 96 g/h à 2 h), 120 g/h au-delà, courbe toujours au moins égale à la courbe par défaut et non décroissante (suite du 097)). Ce plafond de la séance règle aussi l'alerte du ravito `PLANNED_CARBS_ABOVE_SOFT_CAP` (BUG-172).
8. Total = cible × durée.

**Cas de référence CAL-1 CA2** (85 min, IF 0,70 → ≈ 35 g/h, ≈ 50 g) : il dépend aussi de la FTP (le g/h n'est pas indépendant de la puissance absolue). **FTP de référence = 210 W** (FTP du porteur, décision D2 tranchée le 25/11/2026) ⇒ NP = 147 W, Pmoy = 147 W (VI = 1,0), 529 kJ/h ≈ 529 kcal/h ; 35 g/h correspond à 140 kcal/h, soit **part glucidique(0,70) × facteur(85 min) ≈ 0,265**. Le ticket 003 calibre les tables sur cette contrainte (calcul détaillé dans le ticket) ; d'autres cas de référence (2 h et 4 h) évitent le sur-ajustement. Valeurs sourcées (Pulford/CTS, revues sur l'oxydation des substrats) et relues par le porteur (D1).

### 6.2 Course, trail, vélo sans capteur (CAL-2) — méthode simplifiée
- Entrée : durée (ou, en trail, distance + D+ → durée estimée, la durée saisie primant — CAL-2 CA2), intensité en **RPE 1–10** ou **5 niveaux nommés** (Très facile, Facile, Tempo, Seuil, Course), convertis en un indice commun.
- Matrice paramétrable **durée × intensité → g/h** inspirée des recommandations publiées (ex. Jeukendrup 2014 : < 45 min rien ; 1–2 h ≈ 30 g/h ; 2–3 h ≈ 60 g/h ; > 2,5 h jusqu'à 90 g/h avec glucides multi-transporteurs), modulée par l'intensité. **[INCERTAIN]** valeurs à valider par le porteur (Q5 : estimation assumée).
- Vélo sans capteur : même matrice ; un test documente l'écart avec CAL-1 pour un effort équivalent (CAL-2 CA4).

### 6.3 Récupération (CAL-3)
Recommandation fixe paramétrable (24–30 g de glucides dans les 15 min) + texte original.

### 6.4 Eau et sodium (HYD-1)
1. Taux de sudation de base selon le profil (léger / moyen / fort), en L/h.
2. Ajustement par température (et humidité via un indice de chaleur ou la température ressentie), par intensité, et par le poids s'il est renseigné.
3. Eau conseillée = fraction des pertes (on ne cherche **pas** à tout compenser — prévention de l'hyponatrémie, R5) ; garde-fous **300–1 200 mL/h** (HYD-1 CA2, à sourcer).
4. Sodium = concentration sudorale selon le profil × eau conseillée ; garde-fous **200–1 500 mg/h**.
5. Le résultat porte ses hypothèses en clair (« 25 °C, 60 % d'humidité, profil moyen ») (HYD-1 CA3).
6. **Sudation dans l'eau** (natation, ticket 084-b, décisions D3 de l'architecte, Q6 et Q12 du PO) : lue **seulement** si la règle du sport est `sweatSource = WATER`. Table par paliers `hydration.waterSweat` (`WaterSweatParameters`, ajoutée sans changer de version ; un bloc `hydration` enregistré avant se relit avec la table par défaut, jamais lue pour un sport `AIR`) : eau < 18 °C → 0,2 L/h ; 18 à 24 °C inclus → 0,3 ; > 24 à 28 °C inclus → 0,5 ; > 28 °C → 0,8. Combinaison en eau ≥ 22 °C ⇒ au moins 0,5 L/h (donc 0,5 de 22 à 28 °C, 0,8 au-delà) ; sous 22 °C, sans effet. Sans température saisie : 0,3 L/h, combinaison sans effet, hypothèse `DEFAULT_WATER_TEMPERATURE`. Températures acceptées 0 à 40 °C. La perte remplace base × facteurs : **ni** température ni humidité de l'air (ni contrôlées ni lues, pas d'avertissement chaleur de l'air), **ni** profil de sudation, intensité ou poids. Étapes `WATER_TEMPERATURE` (si saisie), `WATER_SWEAT_RATE`, `WETSUIT_SWEAT_FLOOR` (si la combinaison agit), puis `BODY_MASS` et `SWEAT_RATE` ; conditions : `HydrationConditions.water` (`WaterSweatConditions`), l'air et le profil y gardent les défauts des paramètres. Le reste de la chaîne est inchangé (déficit toléré selon le poids, plafond de 80 % de la perte, plafond d'eau du sport, sodium selon la salinité et son plancher effectif). Valeurs [CHOIX PROJET], sources dans `engine/SOURCES.md`.

### 6.5 Composition, échéancier
- `PlanComposer` : totaux vs cibles, état par nutriment `BELOW | IN_RANGE (±10 %) | ABOVE` (RAV-2 CA1) ; proposition automatique gloutonne à partir des favoris, déterministe donc testable (RAV-2 CA2). Recalcul < 100 ms (ENF-9).
- Gels maison : outil retiré au ticket 029 (décision du porteur) ; un gel fait maison se déclare comme un produit ordinaire.
- Échéancier, piste et rappels sont construits avec `parameters.scheduleFor(sport)` (§ 6.0, ticket 112) ; pour le vélo, la course et le trail, égal au bloc `schedule` (règles communes).
- `IntakeScheduler` : prises toutes les N min (20 par défaut), aucune prise de glucides avant 10 min ni dans les 15 dernières (RAV-4 CA2), fusion manger + boire au même instant, libellé court ≤ 40 caractères (RAP-2 CA2). Depuis le ticket 028, l'appli ne lui confie plus que les solides et pastilles : les boissons ont leur propre piste.
- `HydrationRhythm` (ticket 028) : boissons bues en continu — débit = volume ÷ durée, repère toutes les 10 / 15 / 20 min (10 par défaut), contenants « finis vers… » ; sortie < 60 min : pas de plan de boisson imposé. `ReminderPlanner` : rappels « prise + boire », « contenant à finir », option « gorgées » (désactivée par défaut), fusion à ± 3 min ; textes (≤ 40 caractères) côté appli (`ReminderTexts`), envoi au ticket 015. Boissons ajoutées / retirées par 250 mL (composition et proposition).
- **Plafond par prise de la natation, `ENGINE_VERSION = 9`** (ticket 119, décisions D1 à D4 de la fiche, avis du PO et décision du porteur du 09/12/2026) — vélo, course et trail inchangés :
  - `SportRules.maxCarbsPerIntakeGrams` / `maxWaterPerIntakeMl` (communs `null`, écrits seulement s'ils sont définis : JSON des sports à terre identique à la v8 ; natation 60 g / 300 mL [P] ; défini ⇒ `intakeIntervalMinutes` défini). `SessionEngine` compte les arrêts `n` = `IntakeScheduler(scheduleFor(sport)).carbSlots(durée, intervalFor(sport, null)).size` et ramène la cible pendant à min(cible, plafond × n ÷ durée) ; l'eau passe par `HydrationInput.intakeWaterCap` (sodium et perte attendue suivent). Étapes `INTAKE_STOPS` (unité `COUNT`), `MAX_CARBS_PER_INTAKE`, `CARBS_INTAKE_CAP_PER_HOUR`, `MAX_WATER_PER_INTAKE`, `WATER_INTAKE_CAP_PER_HOUR` ; avertissements `CARBS_LIMITED_BY_INTAKE_SIZE`, `WATER_LIMITED_BY_INTAKE_SIZE` (seulement s'il limite) ; tous `DURING_TARGET`.
  - Échéancier : seuils d'alerte `ScheduleParameters.largeIntakeCarbsGrams` / `largeIntakeWaterMl` = plafond × (1 + `composition.inRangeTolerance`) (66 g / 330 mL), remplis par `scheduleFor(sport)` ; `LARGE_INTAKE` levé par `build()` (donc après `move` / `add` / `remove`) ; prédicats publics `IntakeSchedule.largeIntake` / `largeCarbsIntake` / `largeWaterIntake` lus par l'écran Horaires (repère, variante du texte). L'intervalle choisi sur l'écran Horaires reste hors du calcul.
  - Composition (BUG-209, décision du PO du 09/12/2026) : **limite par arrêt** = plafond strict du sport (60 g / 300 mL, sans tolérance). `SessionResult.compositionTargets()` remplit `CompositionTargets.stopLimits` (arrêts = étape `INTAKE_STOPS`) ; `null` partout ailleurs (vélo, course, trail, natation sans prise, séances v8), aucun contrôle. Le prédicat `caps()` de `PlanComposer` refuse tout ajout dont le plan, posé par **la même répartition que l'échéancier** (`composition/StopLoads` : pose des solides partagée avec `IntakeScheduler`, boissons ÷ arrêts), aurait un arrêt au-delà ; faute d'ajout, la proposition s'arrête en dessous (`CARB_TARGET_NOT_REACHED`). `SportRules.init` exige `continuousHydration` faux avec un plafond par prise (eau plate sur les mêmes arrêts). Le chemin `SAVED` de `SessionTargets` reprend la limite du calcul refait.
  - Non-régression : corpus v7 intact et vert ; corpus v8 rejoué avec `golden/engine-v8/parameters-v8.json` (paramètres du moteur v8) ; corpus v9 (`golden/engine-v9`, 3 224 cas : les 3 073 du v8 puis `swim-intake-cap`), test `GoldenCorpusV9Test` (186 cas du v8 changent, tous de natation avec ravitaillement et prises). Corpus v9 régénéré une fois au correctif de BUG-209 (41 cas de natation avec ravitaillement changent de plan).
- Sport sans piste « boire en continu » (`SportRules.continuousHydration` faux, natation, ticket 084-g) : les boissons du plan sont des prises de `IntakeScheduler` (eau plate et sel compris dans la fenêtre des glucides, `windowsApplyToAllIntakes`) ; ni `HydrationRhythm` ni rappel de boisson. Intervalle par défaut : `EngineParameters.intervalFor(sport, préférence du profil)` (celui du sport prime, Q1), bornes de `scheduleFor(sport)` (20 à 45 min en natation). `IntakeScheduler.carbSlots(durée, intervalle)` rend les créneaux de la fenêtre des glucides (bloc « À l'arrêt » du résultat, même source que l'échéancier).
- Séance sans prise (BUG-201, ticket 084-g) : sans étape `WATER_CEILING`, `HydrationResult.waterCeilingMlPerHour()` vaut 0 (garde-fou neutre, `NO_INTAKE_WATER_CEILING_ML_PER_HOUR`) ; `PlanComposer.evaluate` / `proposePlan` et `HydrationPlanChecker` ne plantent plus : plan vide ⇒ jauges neutres, proposition vide, boisson ajoutée ⇒ `PLANNED_WATER_ABOVE_RECOMMENDED_CEILING`. Aucun nouveau code d'erreur (couverture du corpus inchangée).

### 6.6 Triathlon : `MultisportEngine`, `ENGINE_VERSION = 10` (ADR 014, ticket 085-c — réalisé)
- **Porte d'entrée** : `MultisportEngine(parameters).calculate(MultisportInput): EngineResult<MultisportResult>` (package `multisport`, fonction pure) appelle `SessionEngine` **une fois par segment sportif** (§ 6.0), avec `rulesFor(sport)` et la **durée du segment**, puis agrège. L'appli n'a qu'un adaptateur sans règle (`MultisportRequest` → `MultisportInput`) ; aucun calculateur ni aucune règle de triathlon dans `:app`.
- **Natation** : l'adaptateur impose `WaterConditions(OPEN_WATER)` (température par défaut, sans combinaison) et `feedSupport = false` ⇒ `None(NO_FEED_SUPPORT)`. Conseils, avertissement accompagnateur, hypothèse de température de l'eau et détail de la sueur de la nage ne sont pas repris. `SessionEngine` expose le besoin théorique de glucides avant mise à zéro (base du rattrapage), sans changer les sorties des séances simples.
- **Agrégation** (bloc `EngineParameters.multisport`, valeurs du PO du 09/12/2026, fiche 085-a ; valeur par défaut au constructeur, lu seulement pour une séance `MULTISPORT`) :
  - rattrapage du déficit de la natation **réparti uniformément sur tout le vélo**, glucides seulement, cible du vélo ≤ son plafond ; surplus abandonné, avertissement au-delà de 10 g ; **eau et sodium jamais reportés** ;
  - course sans rattrapage, plafonnée à **60 g/h** (90 g/h si l'intestin est entraîné ; décision du porteur du 09/12/2026, `multisport.runCarbCapGramsPerHour` / `trainedGutRunCarbCapGramsPerHour`, ajustement `RUN_CAP`), séances de course seule inchangées ; T1 et T2 sans prise ;
  - plafond total : glucides totaux ≤ plafond (table selon la durée du vélo, ou de l'intestin entraîné, **lue sur la durée totale** ; 60 g/h en format court) × durée totale, transitions comprises ; eau plafonnée par segment ;
  - **format court** = durée totale ≤ 150 min (incluse, natation et transitions comprises) : 30–60 g/h sur vélo et course (30 imposé au-delà de 75 min) ; ≤ 75 min : aucun glucide pendant ; segment vélo ou course ≤ 30 min : aucun glucide sur ce segment ;
  - avant / après une fois pour la séance, sur la durée totale (conseils de la natation, collation au plus tard 15 min avant le départ ; CAL-3 sur la durée totale).
- **Fenêtres par segment** : `scheduleFor(CYCLING)` et `scheduleFor(RUNNING)` gardent 10 / 15 min (séances simples inchangées). `MultisportResult` rend, **pour chaque segment**, ses `ScheduleParameters` effectifs = `scheduleFor(sport)` dont seules les fenêtres sans glucides sont remplacées : vélo **15 min au début, 0 à la fin** (`multisport.bikeNoCarbFirstMinutes`, `bikeNoCarbLastMinutes`) ; course 10 / 15 (valeurs communes). L'eau du vélo reste possible dès le départ (piste « boire en continu »). Échéancier, horaires et rappels d'un triathlon lisent ces réglages, **jamais** `scheduleFor(session.sport)`.
- **Résultat** : par segment, `SessionResult` (cibles après rattrapage et plafonds), réglages d'échéancier et `compositionTargets()` (`PlanComposer` appelé par segment, logique inchangée, `StopLimits` nul) ; totaux, rattrapage, avertissements et conseils de la séance.
- **Non-régression** : séances simples identiques à la v9 ; `parameters-v9.json` figé, corpus v9 rejoué avec ses paramètres (seule exception `engineVersion`, comme le v8) ; corpus v7 et v8 inchangés ; nouveau corpus `golden/engine-v10` (cas v9 à l'identique + familles multisport).
- **Réalisation (ticket 085-c)** :
  - `:engine` : `multisport/MultisportModel.kt` (`MultisportLeg`, `MultisportInput`, `MultisportResult`, `MultisportSegmentResult`, `CatchUp`, `TotalCarbsCap`, `MultisportTotals`, `CarbAdjustment`, `MultisportWarning.CATCH_UP_SURPLUS_DROPPED`) et `multisport/MultisportEngine.kt` ; `MultisportParameters` (`EngineParameters.multisport`, dernier champ, sérialisé après `sportRules`) ; `SessionResult.theoreticalCarbs` (rempli seulement quand les prises pendant sont refusées) ; `CarbSnackAdvice.latestMinutesBefore` (nul hors triathlon) ; `SessionEngine.advice` passé `internal` pour les conseils sur la durée totale.
  - Ordre des règles par segment (vélo, course) : cible du segment (`SessionEngine`), puis en format court : total ≤ 75 min ⇒ 0, segment ≤ 30 min ⇒ 0, sinon plancher 30 / plafond 60 ; puis rattrapage (vélo, borné par le plafond du vélo, ou par 60 g/h en format court) ; puis plafond total : le rattrapage est retiré d'abord, puis vélo et course réduits dans la même proportion (choix du projet, inatteignable avec les paramètres livrés). Les étapes `SOFT_CAP`, `TARGET_PER_HOUR` et `TOTAL` du segment sont réécrites ; `adjustments` dit quelles règles ont joué.
  - Erreurs d'entrée : celles de chaque segment, dans l'ordre natation, T1, vélo, T2, course, sans doublon (non attribuées à leur segment ; à faire au 085-d si l'écran en a besoin) ; transition négative ou non finie : `DURATION_NOT_POSITIVE`, 0 accepté.
  - `:app` : `domain/MultisportRequest.kt` (`MultisportRequest`, `formatVersion = 1`, `TriathlonPreset`, `MultisportConditions`, adaptateur `toInput()`) ; `StoredCalculation.decodeStoredInputs(inputsJson, format: SessionFormat)` (`StoredInputs.Single` / `Multisport`) et `SessionEntity.storedInputsOrNull()`, qui lit `session.format` (085-b) ; `storedRequestOrNull()` rend `null` pour un triathlon.
  - Non-régression : `golden/engine-v9/parameters-v9.json` (figé avant le moteur, `ce4f1d1`) ; corpus v10 généré une fois sur `59ea3e2` : `cases.jsonl` (3 224 cas v9, seule différence `engineVersion`) ; `multisport.jsonl` régénéré une fois sur `4e6bce1` après la décision du porteur sur le plafond de la course (250 cas de triathlon).

---

## 7. Écrans et navigation

Navigation Compose, une Activity, barre du bas à 4 onglets : **Accueil · Historique · Produits · Réglages**.

**Refonte 024, direction J (ADR 009, section « Application à la direction J »)** : thème Material 3 maison (`FuelPalette`, `FuelTextStyles`, `FuelDimens`, `FuelShapes`, police Google Sans Flex embarquée), mode qui suit le téléphone, séance en cours toujours noire ; composants communs dans `ui/components` ; barre d'onglets **flottante**, dessinée par-dessus le contenu et **affichée seulement sur les 4 écrans racines** (masquée sur les écrans de détail), avec un bouton « + » accolé (Nouvelle séance, ou nouveau produit dans l'onglet Produits). Tickets 056 à 080.

État à la clôture (ticket 080) :
- **Couleurs** : `FuelPalette` est la seule source (clair, sombre, `LiveSessionPalette` fixe de la séance en cours) ; ses rôles portent les noms de J (`surfaceContainer`, `outlineVariant`, `below`…), sans champ hérité. Garde-fous : `HardcodedColorsGuardTest` et `VisualTokensGuardTest` (aucune couleur, taille de texte ni police en dur dans `feature/`, **liste d'exceptions vide**) ; `ThemeContrastTest` (AA).
- **Composants** : les écrans de `feature/` passent par le kit `ui/components` ; toutes les boîtes de dialogue à deux boutons posent leurs boutons avec `DialogButtons` (deux boutons texte côte à côte, empilés si un libellé ne tient pas, action destructrice en corail) ; seule exception : « Quitter avec des modifications » du profil (trois boutons texte déjà en colonne). Restes Material assumés (fiche 080, « Relevé des composants Material ») : `AlertDialog`, `DatePickerDialog`, `Slider`, `PullToRefreshBox`, `DropdownMenu`, `IconButton`, `Snackbar`, `Surface`, `Checkbox` / `RadioButton` du profil, boutons de la séance en cours.
- **Barre flottante** : `FloatingNavBar` + `FloatingBottomAction` ; visible sur les 4 écrans racines seulement ; les écrans de détail protègent la saisie au retour (BUG-112).

| Écran | Contenu | Stories |
|---|---|---|
| Onboarding (1ᵉʳ lancement) | Avertissement santé (acceptation obligatoire) → sport principal → FTP/poids/transpiration (facultatifs) → autorisation notifications → guide rappels/batterie | INF-1, PRO-1 |
| Accueil | Titre en phrase, bloc héros de la prochaine séance (ou séance en cours), « Mes séances » en onglets Liste / Calendrier (séances de l'appli et d'Intervals.icu), « + » de la barre pour une nouvelle séance (tickets 063, 064, 082) | — |
| Nouvelle séance | Bouton **« Choisir une séance Intervals.icu »** (si connecté) → liste des séances planifiées des 7 prochains jours → la sélection pré-remplit sport, date/heure, durée, intensité ; sinon saisie manuelle : sport, heure de départ, durée (ou distance + D+ en trail), intensité, météo auto/manuelle. Tous les champs pré-remplis restent modifiables. | INT-1, CAL-1, CAL-2, HYD-2 |
| Résultat | g/h + total, eau mL/h, sodium mg/h, hypothèses, récupération, lien « Détail du calcul » | CAL-1..3, HYD-1 |
| Modifier la séance (ticket 023) | Formulaire « Nouvelle séance » pré-rempli depuis une séance `DRAFT`/`PLANNED` (accueil ou résultat), mise à jour du calcul sur la même séance (plan conservé ; horaires conservés si seul le départ change, sinon à recalculer après confirmation), « Supprimer la séance » | CAL-1/2, HYD-1, RAV-2/4 |
| Détail du calcul | Étapes intermédiaires (kJ/h, NP, IF, % glucides, facteur, plafond…) | CAL-1 CA4 |
| Composer le ravito | 3 jauges, ajout/retrait produits, « Proposer un plan », « Enregistrer comme modèle » | RAV-2 |
| Échéancier | Liste des prises, déplacer/supprimer/ajouter, intervalle | RAV-4 |
| Séance en cours | Chrono, prochaine prise (compte à rebours), boutons Pris/Sauté/Pause/Arrêt ≥ 48 dp, mode sombre | RAP-1 |
| Ressenti (fin de séance, ignorable) | Effort perçu, forme à la fin, digestion (émoticônes + libellés, ticket 034), symptômes, commentaire, ≤ 30 s | HIS-2 |
| Historique / Fiche séance | Liste filtrable (sport, période) ; prévu vs réalisé, ressenti, origine (manuelle / nom de la séance Intervals.icu) | HIS-1, HIS-3 |
| Produits | Mes produits (favoris), **Modèles** (génériques fournis, seulement pour créer un produit, ticket 029), création par type | RAV-1 |
| Réglages | Profil, intervalle des rappels, **Rappels & batterie** (diagnostic + guide Samsung), **Intervals.icu** (« Se connecter à Intervals.icu » par OAuth dans le navigateur, nom de l'athlète, test, déconnexion avec révocation ; saisie de clé repliée en debug seulement ; entrée masquée si l'intégration est désactivée au build), Export/Import, Supprimer toutes mes données, À propos, Comment c'est calculé, Aide « rappels sur ma montre / mon compteur » | PRO-*, INT-1, HIS-5, ENF-4, INF-*, RAP-2 CA3 |

**Résultat d'une séance sans prise, sport d'eau (ticket 084-f, D4 et note technique (b) du 084).** L'écran ne porte aucune règle de sport : `ResultScreenModel` lit `intakesDuring` (`None` ⇒ bloc « Rien à prendre » et sa raison, ni jauges, ni totem, ni « Composer le ravito » ; « Modifier » seul une fois enregistrée), `advice.before` / `advice.after` (listes « Avant » / « Après », récupération CAL-3 placée avant le repas habituel), les avertissements du moteur (eau chaude, accompagnateur), l'étape `SOFT_CAP` et `SportRules.carbSoftCapFor` (origine du plafond : sport, « intestin entraîné », méthode), `conditions.water` (eau retenue ; l'air n'est jamais affiché quand la sudation vient de l'eau, y compris dans le bandeau d'une séance venue d'Intervals.icu). Détail : étapes de la sudation dans l'eau regroupées dans « Perte de sueur estimée », pas de section des glucides sans prise. Séance enregistrée : `domain/SavedSessionIntakes.nothingDuring` (calcul refait s'il retrouve les cibles enregistrées, sinon cibles enregistrées toutes nulles) pour la carte de l'accueil et la fiche de l'historique, dans `domain/` car `feature/home` et `feature/history` n'importent pas `feature/fueling` (ADR 011) ; `SessionTargets.nothingDuring` (« Composer le ravito ») applique la même règle.

**Plan d'eau libre, séance sans rappel, carte accompagnateur (ticket 084-g, D5, D8 du 084).** Toujours sans règle de sport dans les écrans : `Sport.remindersDuringEffort` (aucun rappel : séance en cours « silencieuse », carte accompagnateur, historique sans « Marquer pris » ni jauges réalisé / prévu, `SessionRecord.tracksIntakes`), `Sport.waterVenues` (aide « Au ravitaillement… » sur la composition et les horaires, bloc « À l'arrêt » du résultat), `SportRules.continuousHydration` et `intakeIntervalMinutes` (horaires). `feature/live/CompanionPlanModel` (pur) lit les arrêts dans les prises enregistrées (boisson, gels, autres produits par leur nom), leurs heures d'horloge (départ prévu, ou réel + pauses) et l'état de chaque arrêt (« Maintenant » 5 min, puis l'arrêt suivant, « heure passée », jamais « pris ») ; route `Routes.CompanionCard` (thème clair forcé, écran maintenu allumé par `ui/components/KeepScreenOn`), ouverte depuis les horaires et le menu de la séance en cours. Accueil d'une séance sans prise : `HeroStep.NOTHING_DURING` (ni ravito, ni horaires, ni « Démarrer »), conseils « avant » à l'heure d'horloge (`HomeAdviceModel`, codes lus par `SavedSessionIntakes.outlook`), « Voir les conseils » ouvre le résultat (`Routes.EditSession(showResult = true)`).

**Triathlon (ADR 014, tickets 085-d et 085-e — livré).** Nouvelle séance : choix « Triathlon », format prérempli S, M, L ou XXL (identifiants `TriathlonPreset` neutres ; « Ironman » et « 70.3 » jamais affichés ; distances et durées types de la fiche 085-a, dans l'appli, jamais lues par le calcul) ou saisie libre, tout modifiable ; segments en ordre fixe natation, T1, vélo, T2, course ; natation : durée, distance, intensité seulement (ni lieu, ni eau, ni combinaison, ni ravitaillement) ; conditions communes saisies une fois. « Triathlon » n'est pas un sport principal du profil (plus tard). Résultat : cibles par segment et total, rattrapage visible sur le vélo, ravito par segment avec son contenant. **Écran Horaires commun** (décision du porteur du 09/12/2026) à sections par segment (« Natation · rien pendant », « T1 », « Vélo · toutes les N min », « T2 », « Course · toutes les N min »), réglages de chaque section lus dans le résultat du segment et dans les propriétés de son sport, jamais dans son nom. Pas de carte accompagnateur. Maquette `designer-ux` validée avant le code.
**Séance en cours d'un triathlon (085-e)** : `feature/live/TriathlonLiveModel` (pur) et `TriathlonLiveContent` ; bloc segment sous le chrono (« Vélo · 23 min sur 1 h 15 », « Puis T2 dans 52 min », compte à rebours masqué quand un sport démarré par l'athlète dépasse sa durée prévue ; « Rien à prendre pendant la natation / la transition. » ; « Bois selon ta soif. » sur un vélo ou une course sans prise) ; bouton tonal pleine largeur `FuelButtonSize.Large` « Je pars à vélo » / « Je pars courir », sans confirmation, grisé la première minute d'un sport démarré par l'athlète (BUG-215) ; pas de cumuls « réalisé / cible » ni de débits de séance (faux pendant la natation) ; « Pris » / « Sauté » facultatifs gardés. Accès : « Démarrer » depuis Horaires et l'accueil ; triathlon sans glucides (`SessionCapabilities.startsWithoutSchedule`) démarrable depuis l'accueil seulement (étape `HeroStep.FOLLOW` : « Démarrer » + « Voir les conseils »). Pas de maquette du designer pour ce bloc (à valider). Bilan (fin de séance, fiche, liste) : `HistoryModel.triathlonRecordOf`, boissons comptées par segment (§ 9, BUG-216).

---

## 8. Services externes

### 8.1 Intervals.icu (INT-1) — **[VÉRIFIÉ]** — détail ADR 004
Sources : spécification OpenAPI officielle https://intervals.icu/api/v1/docs (lue le 25/11/2026) et https://forum.intervals.icu/t/api-access-to-intervals-icu/609.
- Auth (ADR 008, ticket 054) : **OAuth 2.0 code d'autorisation + PKCE S256**, client public sans secret, portée `CALENDAR:READ`. Autorisation dans le navigateur (Auth Tab, sinon Custom Tab, sinon navigateur ; jamais de WebView), retour par l'adresse privée `${applicationId}:/oauth/intervals` (`IntervalsRedirectActivity`), échange `POST /api/oauth/token`, appels en `Authorization: Bearer` avec l'athlète `0`, révocation `DELETE /api/v1/disconnect-app` (déconnexion, « Supprimer toutes mes données »). Jeton refusé (401/403) ⇒ « connexion expirée », plus d'appel automatique jusqu'à la reconnexion. Pas de renouvellement de jeton. Code : `:network` `intervals/Pkce`, `IntervalsOAuthClient`, `IntervalsAuth` ; `:app` `repository/IntervalsAuthorizer`. En debug seulement : HTTP Basic `API_KEY` + clé personnelle. Build release sans identifiant client : échec, sauf `intervals.disabled=true` (intégration masquée).
- Endpoint : `GET https://intervals.icu/api/v1/athlete/{id}/events?oldest=AAAA-MM-JJ&newest=AAAA-MM-JJ&category=WORKOUT,RACE_A,RACE_B,RACE_C` (dates locales ; par défaut aujourd'hui → +6 jours) ; paramètre `fields` pour ne récupérer que les champs utiles.
- Champs utilisés : `id`, `name`, `category`, `type` (sport), `start_date_local`, `moving_time` (durée prévue, s), `icu_intensity` (intensité prévue), `icu_ftp`, `joules` (travail prévu), `icu_training_load`, `distance` ; `carbs_per_hour` affiché pour information seulement.
- Limites : 5 000 requêtes/jour et 2 500 / 15 min par clé ; HTTP 429 + `Retry-After`.
- Pas de serveur : appels directs téléphone → Intervals.icu avec le jeton de l'utilisateur.

### 8.2 Météo — Open-Meteo (HYD-2) — **[VÉRIFIÉ]**
Sources : https://open-meteo.com/en/docs · https://open-meteo.com/en/terms
- `GET https://api.open-meteo.com/v1/forecast?latitude=…&longitude=…&hourly=temperature_2m,relative_humidity_2m&timezone=GMT&timeformat=unixtime&past_hours=1&forecast_hours=N` (N ≤ 384 = 16 jours depuis l'heure courante). **Sans clé** pour l'usage non commercial. Créneaux en secondes UTC aux heures rondes ; créneau retenu = le plus proche du départ à ±30 min (`timezone=auto` décalait les créneaux dans les fuseaux non entiers, BUG-021). Départ passé de plus d'1 h ou au-delà de 16 jours : refusé sans appel (`WeatherProvider.coverage`). Implémentation : ticket 011.
- Usage gratuit réservé au **non commercial** (appli sans abonnement ni publicité : notre cas, H2) ; < 10 000 appels/jour, 5 000/h, 600/min ; licence **CC BY 4.0 ⇒ attribution « Données météo : Open-Meteo.com »**. Si l'appli devient payante/publicitaire ⇒ plan payant ou autre fournisseur (ADR 005).
- Coordonnées arrondies à 2 décimales (~1 km) avant envoi à Open-Meteo, jamais conservées ni journalisées (HYD-2 CA3) ; seules température, humidité et source sont stockées dans la séance.

### 8.3 Relais des rappels sur la montre / le compteur (RAP-2) — sans intégration
Aucun développement ni API Garmin : l'appli mobile du fabricant, déjà installée pour coupler la montre / le compteur, relaie d'elle-même les notifications Android (« notifications intelligentes »). Contraintes côté appli :
- Canal de notification **« Prises »** haute importance (son + vibration) ; texte court ≤ 40 caractères (« Gel 25 g · 1:20 ») ; actions « Pris » / « Sauté ».
- Notification persistante du service « Séance en cours » sur un **canal séparé, silencieux**, pour ne pas encombrer la montre.
- **[INCERTAIN]** à tester au ticket 002 : relais effectif sur Forerunner 265S et Edge 1030 *pendant une activité*, affichage des actions, latence, rendu du texte.

---

## 9. Rappels fiables (R4) — détail ADR 003

Constats **[VÉRIFIÉ]** (https://developer.android.com/about/versions/14/changes/schedule-exact-alarms, https://developer.android.com/develop/background-work/services/fgs/service-types, https://support.google.com/googleplay/android-developer/answer/13392821) :
- `SCHEDULE_EXACT_ALARM` **refusée par défaut** depuis Android 14 pour les nouvelles installations : l'utilisateur doit l'accorder (Réglages > Applis > Accès spécial > Alarmes et rappels). Elle est requise pour `setExact`, `setExactAndAllowWhileIdle` et `setAlarmClock`.
- `USE_EXACT_ALARM` (accordée d'office) est **réservée par la politique Play aux applis réveil/minuteur/agenda** dont c'est la fonction principale ⇒ **non retenue au MVP**.
- Service de premier plan (Android 14+) : type obligatoire + déclaration dans la Play Console avec vidéo. Type envisagé : `specialUse` ; alternative `health` (exige `ACTIVITY_RECOGNITION`). **[INCERTAIN]** choix final après le PoC.
- Samsung One UI : mise en veille des applis, optimisation adaptative ; remède côté utilisateur (https://dontkillmyapp.com/samsung) : batterie « Non restreinte » + « Applis jamais en veille ».

Conception :
1. Au démarrage de la séance, calcul de l'heure absolue de chaque prise (horloge `ELAPSED_REALTIME_WAKEUP`) et **une alarme exacte par prise** (`setExactAndAllowWhileIdle`, ou `setAlarmClock` si le PoC montre des retards en Doze profond). État persisté dans Room (`ScheduledIntake`).
2. Un **service de premier plan** « Séance en cours » maintient le processus, affiche le chrono et la prochaine prise ; les alarmes restent la source de vérité.
3. `AlarmReceiver` ⇒ notification « Prises » avec actions ; `NotificationActionReceiver` ⇒ met à jour Room (`TAKEN/SKIPPED`) ; prise non traitée ⇒ `MISSED` à la fin.
4. Pause : annule les alarmes, cumule `pausedTotalMs` ; reprise : reprogramme décalé (RAP-1 CA3).
5. Redémarrage / mise à jour : `BootReceiver` (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`) reprogramme les alarmes d'une séance `RUNNING`.
6. **Dégradation** si l'utilisateur refuse les alarmes exactes : FGS + minuterie interne + `setWindow` en filet ; écran « Rappels & batterie » affiche « fiabilité réduite ».
7. Écran **« Rappels & batterie »** : état des autorisations, liens vers les écrans système (`ACTION_REQUEST_SCHEDULE_EXACT_ALARM`, `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` — on évite `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, encadrée par Play), guide Samsung, bouton **« Tester un rappel dans 1 min »**.
8. Mesure : chaque notification enregistre son heure réelle ⇒ dérive calculable (base du test RAP-1 CA2).

Le **ticket 002 (PoC)** valide ce design sur S25 Ultra + émulateurs API 29/33/dernière, sur 6 h écran éteint, avant l'écran définitif (ticket 015).

Sport sans rappel pendant l'effort (`Sport.remindersDuringEffort` faux, natation, ticket 084-g) : `LiveReminders.build` rend une liste vide (aucune alarme exacte, aucune notification de prise ni de boisson), le démarrage ne demande pas l'autorisation des notifications (`rememberStartSession(remindersDuringEffort)`) et `AndroidLiveEffects` ne lance pas le service de premier plan (`LiveSessionService.needed`) ; la séance garde son chrono, ses pauses et sa fin dans Room. Vélo, course, trail : inchangés.

**Triathlon (ADR 014 § 4 amendé le 11/12/2026, ticket 085-e, BUG-215, BUG-216 — livré).**
- **Axe de temps** `reminders/SegmentTimeline` (pur, testé en JVM), construit par `SegmentTimeline.of(session, segments)` ; tout en **temps de séance** (hors pauses), comme `plannedOffsetSec`. Début prévu d'un segment = somme des durées prévues des précédents.
- **Un appui par sport** (décision du porteur du 11/12) : `next(elapsedMs)` donne le sport que nomme le bouton (« Je pars à vélo » pendant la natation ou T1, « Je pars courir » pendant le vélo ou T2, rien pendant la course). L'appui pose le `startedAt` de ce sport, ce qui termine le sport précédent et la transition entre les deux. Transitions **toujours automatiques**, sans `startedAt`.
- **Marge d'un sport démarré par l'athlète** (`LiveSegment.held` : natation par « Démarrer la séance », vélo et course par leur bouton) : pas de passage seul avant `durée × (1 + SPORT_OVERRUN_LIMIT)` (0,5). Un sport passé seul change à sa durée prévue ; la course n'a pas de marge. Sans appui, le sport suivant est planifié après la limite : aucun rappel du vélo pendant une natation plus longue que prévu.
- **Anti double appui (BUG-215)** : `startable(elapsedMs)` = `next` sauf dans les `MIN_SPORT_BEFORE_NEXT_MS` (1 min de séance) qui suivent le début d'un sport `held` ; `LiveSessionController.startNextSegment` lit `startable` (appui trop tôt : `false`, rien d'écrit) et l'écran grise le bouton.
- **Décalage à la lecture** : `effective` décale les prises d'un segment de l'écart début effectif − début prévu ; `prescribed` retire les prises en attente tombées après la fin effective de leur segment (vélo écourté par « Je pars courir », jamais reportées sur la course). `plannedOffsetSec` n'est jamais réécrit.
- **Convention de `startedAt`** (§ 5.2) : `SegmentTimeline.startedAtFor` écrit `session.startedAt + pausedTotalMs + temps de séance` ; les débuts posés sont décalés de chaque pause (reprise, arrêt en pause). **Aucun lecteur ne l'interprète comme une heure murale** : passer par `SegmentTimeline.elapsedAt`.
- **Écritures atomiques (D2)** : reprise `SessionDao.resumeTriathlon`, fin `SessionDao.finishTriathlon` (`@Transaction`) ; à la fin, « Non confirmé » seulement pour les prises encore prescrites du vélo et de la course (D3, comme BUG-208). Démarrage : `freezeSegmentSchedules` (intervalle et rythme figés par segment, ceux de la séance restent `null`) puis `startedAt` de la natation ; échec (BUG-065) ou annulation : `clearSegmentStarts`.
- **Rappels** : `LiveReminders.buildTriathlon` seulement pour les segments dont le sport a `remindersDuringEffort` (vélo, course), lu **par segment** ; réglages de chaque segment = `LiveReminders.triathlonSettings` (résultat du moteur, jamais `scheduleFor(session.sport)`) ; rappels d'un segment gardés jusqu'à sa fin effective ; clés `i<id>` et `h<position>.<n>`. Piste « boire en continu » par segment : `LiveReminders.triathlonHydrationOf`, **source unique** des rappels et du bilan (BUG-216 : `HistoryModel.triathlonRecordOf`, boisson de chaque segment dans le prévu et, dans le réalisé, estimée au rythme du segment sur le temps passé dedans d'après l'axe). Les lecteurs « séance simple » (`build(details…)`, `hydrationOf`) ne rendent rien pour un triathlon ; les lecteurs de `session.sport.remindersDuringEffort` restent justes (sport de la séance = vélo).
- **Notification persistante** : titre « Vélo · 23 min » (segment, temps dans le segment ; « Séance en pause »), prochaine prise, chrono système = temps total ; rafraîchie toutes les 30 s par le service tant que la séance est un triathlon (passage automatique sans événement d'alarme) ; pas de bouton de segment dans la notification. Pas de détection par capteur.

### Traitements de fond — détail ADR 007 (ticket 044)
Une exception imprévue dans un traitement de fond ne doit jamais faire planter l'appli, surtout pendant une séance. Règles pour tout code nouveau :
- **Une seule portée de fond** : `AppContainer.appScope` (`SupervisorJob` + `Dispatchers.Default` + `CoroutineName("app")` + gestionnaire commun `BackgroundErrors`). Interdits dans `src/main` : `GlobalScope`, tout autre `CoroutineScope(...)` hors `AppContainer.kt`, `appScope.async` (l'erreur échapperait au gestionnaire).
- **Chaque `appScope.launch` porte un `CoroutineName`** (`poc-cleanup`, `open-reschedule`, `service-tick`, `service-restart`, `receiver-*`, `start-session`) : c'est le nom visible dans `adb logcat -s FuelBackground`.
- **Gestionnaire commun** : journal local (nom du traitement, classe de l'exception, pile ; jamais de donnée personnelle), message court « Erreur en arrière-plan : <nom> » en debug sans plantage (décision P1), signalement **strict** dans les tests Robolectric (`StrictFuelApplication`, déclarée dans `src/test/resources/robolectric.properties`) qui fait échouer le test. Aucun service externe (ENF-3).
- **Récepteurs** : `goAsync()` seulement dans `runAsync` ; `finish()` une fois quelle que soit l'issue, l'erreur remonte ensuite au gestionnaire commun. Pas de `withTimeout`.
- **`try/catch` ciblé** seulement quand l'utilisateur attend une réponse (démarrage d'une séance : message `live_start_failed`) ; dans du code `suspend`, rattraper `Exception` en relançant `CancellationException`, jamais de `runCatching` nu.
- Les `viewModelScope` restent hors de cette règle, sauf les 5 actions de la séance en cours (`LiveSessionViewModel`, décision P2) qui reçoivent `AppContainer.backgroundErrors`.
- Garde-fou automatique : `BackgroundScopeGuardTest` (tests unitaires de `:app`).

---

## 10. Sécurité et vie privée

- Secret : le jeton Intervals.icu (ou la clé, en debug) dans le coffre Keystore + Tink ; jamais dans les logs (intercepteur Ktor qui masque `Authorization`), jamais exportée, exclue des sauvegardes (ENF-5).
- Réseau : HTTPS uniquement. Pas de `network_security_config` : avec targetSdk ≥ 28 (36 ici), le trafic en clair est refusé par défaut et les clients n'utilisent que des URL `https://` (ticket 011). À ajouter seulement si un besoin particulier apparaît (épinglage de certificat, autorité de test).
- Permissions : `INTERNET`, `POST_NOTIFICATIONS` (13+), `SCHEDULE_EXACT_ALARM`, `FOREGROUND_SERVICE` + type, `RECEIVE_BOOT_COMPLETED`, `VIBRATE`, `ACCESS_COARSE_LOCATION` (facultative, au moment de la météo). Pas de localisation précise ni en arrière-plan, pas de stockage.
- Aucune analytics ni crash reporting tiers au MVP (ENF-3).
- « Supprimer toutes mes données » : vide Room, DataStore, coffre ; annule les alarmes (ENF-4).
- Politique de confidentialité (ticket 021) : données locales ; seuls appels sortants : Open-Meteo (position arrondie) et Intervals.icu (avec le jeton de l'utilisateur, révoqué à la déconnexion) ; suppression.

---

## 11. Stratégie de test

| Niveau | Outil | Portée | Seuil |
|---|---|---|---|
| Unitaire moteur | JUnit 5 (JVM pur) | Formules, cas de référence (CAL-1 CA2…), bornes, garde-fous, échéancier, composition ; tests paramétrés | ≥ 90 % de lignes sur `:engine` ; cas de référence obligatoires (ENF-13) |
| Unitaire données | Robolectric / Room in-memory, Turbine | DAO, migrations, export → import = identité | Chaque migration testée |
| Réseau | Ktor `MockEngine` + fixtures JSON anonymisées | Mapping séance Intervals.icu → entrée moteur, Open-Meteo, erreurs 401/429/hors réseau | — |
| UI | Compose UI tests | Onboarding, séance (dont sélection Intervals.icu) → résultat → ravito → échéancier ; libellés TalkBack | — |
| Rappels | Tests instrumentés + **protocole manuel** dans `docs/tests.md` (agent qa) | Dérive sur 6 h écran éteint, pause/reprise, redémarrage, autorisation refusée ; S25 Ultra + émulateurs API 29, 33, dernière ; relais Forerunner 265S / Edge 1030 | Dérive ≤ 1 min (RAP-1 CA2) |
| Batterie / perf | Profiler, `dumpsys batterystats` | Séance de 6 h ≤ 5 % (ENF-8), démarrage à froid ≤ 2 s (ENF-9) | — |
| Accessibilité | Accessibility Scanner | 48 dp, contraste AA, libellés | — |

**ViewModels et tests de l'appli réelle — détail [ADR 012](decisions/012-fabrique-viewmodels-et-tests-appli-reelle.md) (BUG-197).** Tout ViewModel de production est créé par `screenViewModelFactory` (`navigation/ScreenViewModels.kt`), qui le signale au conteneur ; tout test qui compose l'appli réelle (`MainScaffold`, `FuelApp`, `FuelRoot` ou un graphe réel) pose `RealAppRule` en `order = 0`, qui attend la fin des ViewModels et des coroutines d'`appScope` avant de rendre `Dispatchers.Main` (garde-fou `RealAppRuleGuardTest`).

---

## 12. Build, CI et publication

- Gradle Kotlin DSL, *version catalog* ; **aucun secret dans le dépôt** (l'appli n'a besoin d'aucune clé de build hormis la clé de signature, gérée par le porteur).
- GitHub Actions (`.github/workflows/ci.yml`) sur chaque push/PR : `./gradlew spotlessCheck lint test assembleDebug` ; cache Gradle ; artefact APK debug.
- Workflow `release.yml` (manuel) : AAB signé avec la clé d'upload fournie par le porteur via secrets GitHub ; dépôt sur la piste **test fermé** — manuel dans la Play Console au début, automatisable ensuite **avec l'accord du porteur**. Play App Signing.
- Play Console (porteur) : compte développeur personnel récent ⇒ test fermé **≥ 12 testeurs pendant 14 jours** avant de pouvoir demander l'accès production (https://support.google.com/googleplay/android-developer/answer/14151465) ; déclaration des types de services de premier plan (+ vidéo) ; « Sécurité des données » ; politique de confidentialité publique ; classification du contenu.

---

## 13. Points incertains et décisions demandées au porteur

| # | Sujet | Proposition par défaut | Qui |
|---|---|---|---|
| D1 | Valeurs par défaut des tables du moteur (part glucidique, facteur durée, matrice course, sudation, sodium) | Calibrées sur CAL-1 CA2 + publications citées ; relues par le porteur. **Vélo : ✅ validé par le porteur le 25/11/2026** (tables part glucidique / facteur durée du ticket 003, y compris valeurs prudentes sur les sorties courtes et dépassement des repères Jeukendrup à haute intensité). **Course/trail (004), eau/sodium (005), composition (006) et échéancier (007) : ✅ validés tels quels par le porteur le 28/11/2026** (hypothèses listées dans chaque ticket, dont : matrice course et plafond 90 g/h ; eau ≤ 0,8 × perte et plancher 300 mL/h qui cède ; chaleur ≥ 30 °C ou ≥ 27 °C à ≥ 70 % HR ; 120 g/h max proposé, cible ≤ 150 g/h ; alertes 60 g/h glucose, 80 g/L, 1 500 mg/L ; gels 1:0,8 ; bidons entiers proposés ; prises toutes les 20 min, sans glucides 10 premières / 15 dernières minutes). | Porteur |
| D2 | FTP du cas de référence CAL-1 CA2 | ✅ **Tranchée le 25/11/2026 : 210 W** (FTP du porteur) | Porteur |
| D3 | Type de service de premier plan (`specialUse` vs `health`) et `setExactAndAllowWhileIdle` vs `setAlarmClock` | Tranché par mesures au PoC (ticket 002) | Architecte après PoC |
| D4 | Nom de l'appli / identifiant de package (définitif dès la 1ʳᵉ publication Play) | ✅ **Tranché par le porteur le 04/12/2026 : « Kerozen », `applicationId` `com.hze.kerozen`** (étude `docs/design/nom-de-l-appli.md`). Le package du code reste `app.fuel` (invisible). | Porteur |
| D5 | Unité de `icu_intensity` (pourcentage ou fraction) et sport sans FTP dans Intervals.icu | Vérifié sur une vraie réponse au ticket 018 (fixture) | Développeur, ticket 018 |
| D6 | ~~Usage de la clé API personnelle Intervals.icu par plusieurs testeurs~~ | **Remplacée par l'ADR 008 (04/12/2026)** : connexion OAuth (PKCE, client public) dans la version publiée, clé API gardée en debug seulement ; ce qui reste à vérifier sur le vrai serveur est listé dans le « lot 0 » de l'ADR 008 et du ticket 054 | Porteur (lot 0) |

---

## Historique

| Version | Date | Auteur | Changement |
|---|---|---|---|
| 0.1 | 24/11/2026 | architecte | Première proposition. |
| 0.2 | 25/11/2026 | architecte | Alignement sur besoins v1.1 : seule intégration Intervals.icu (sélection d'une séance planifiée au calcul) ; retrait des autres intégrations et du relais serveur (aucun serveur) ; module `:integrations` réduit et renommé `:network` (Intervals.icu + Open-Meteo) ; tables de liens/cache d'activités supprimées ; décisions renumérotées (D1–D6) ; tickets renumérotés 001–021. FTP de référence du cas CAL-1 CA2 = 210 W (D2 tranchée). |
| 0.3 | 30/11/2026 | développeur (ticket 017) | §5.4 : en-tête `format` / `formatVersion` / `schemaVersion`, exclusions (identifiant d'athlète, acceptation santé), import en remplacement complet (décision du porteur du 30/11). |
| 0.4 | 30/11/2026 | développeur (ticket 044) | §9 : paragraphe « Traitements de fond » (ADR 007 accepté) : portée unique `appScope` avec gestionnaire commun, lancements nommés, récepteurs, garde-fou. |
| 0.5 | 30/11/2026 | développeur (ticket 049) | §5.2 / §5.4 : stock et seuil d'alerte des produits, parts des prises (`portionsJson`), décompte transactionnel lié aux statuts ; base v8 ; export sans changement de format. |
| 0.6 | 01/12/2026 | architecte (ticket 024) | §7 : refonte J (ADR 009 acceptée) : thème maison, kit `ui/components`, barre d'onglets flottante visible seulement sur les 4 écrans racines. |
| 0.7 | 02/12/2026 | développeur (ticket 080) | §4 et §7 : état du thème, du kit et de la coque à la clôture de la refonte 024 (palette sans champ hérité, garde-fous sans exception, `DialogButtons`, restes Material assumés) ; ligne « Accueil » à jour. |
| 0.8 | 03/12/2026 | développeur (ticket 083) | §4 : catalogue des sports (`Sport` dans `:engine` avec ses caractéristiques, `SportUi.kt`, `IntervalsSportTypes`, garde-fou) ; `:network` ne dépend plus de `:data`. |
| 0.9 | 03/12/2026 | développeur (ticket 093) | §4 : package `repository/` de `:app` (dépôt des séances Intervals.icu à venir sorti de `feature/home`). |
| 0.10 | 03/12/2026 | architecte | ADR 010 (catalogue des sports) ; §1 : ligne « Sports » ; §4 : arborescence de `:engine` alignée sur le code (`cycling/`, `perceived/`, `recovery/`, `composition/`, paramètres à la racine), règle de placement des dépôts de `:app` (`app.fuel.repository`) vs `:data`. |
| 0.11 | 03/12/2026 | développeur (ticket 094) | §4 : package `domain/` (services d'application sortis de `feature/session`, `feature/fueling`, `feature/products`, `feature/profile`, `feature/home`), `PlannedWorkoutSource` dans `repository/`, `HeadlineVerb` dans `ui/`, règles de dépendance entre packages de `:app` et garde-fou `PackageDependencyGuardTest`. |
| 0.12 | 04/12/2026 | développeur (ticket 101) | ADR 011 ; §4 : coque déplacée de `ui/FuelApp.kt` et `ui/navigation/` vers `navigation/` (package `app.fuel.navigation`), `IntervalsPlannedWorkoutSource` dans `repository/`, racine de composition nommée (racine `app.fuel` + `navigation/`), règles de dépendance réécrites sans exemption par chemin (`domain/` et `repository/` sans `R`, `ui/` sans `navigation/`, `feature/`, `reminders/` et `location/` sans `navigation/`). |
| 0.13 | 04/12/2026 | développeur (ticket 054) | ADR 008 (OAuth Intervals.icu) : en-tête, §1 (intégration), §5.3 (contenu du coffre, écriture groupée), §5.4 (exclusions), §7 (Réglages › Intervals.icu), §8.1 (authentification OAuth, révocation, expiration, build sans identifiant client), §10 (secret, politique) ; D6 remplacée. |
| 0.14 | 07/12/2026 | architecte | ADR 012 (acceptée par le porteur le 07/12, BUG-197) : en-tête et §11 : fabrique unique des ViewModels (`screenViewModelFactory`) et règle `RealAppRule` pour les tests de l'appli réelle. |
| 0.15 | 08/12/2026 | architecte | ADR 013 **proposée** (règles par sport `SportRules` dans `EngineParameters`, porte d'entrée `SessionEngine` dans `:engine`, corpus figé de non-régression v7, tickets 109 à 113) : en-tête seulement ; §4 et §6 seront mis à jour à l'acceptation (ticket 112). L'ADR multisport de la branche des sports deviendra l'ADR 014. |
| 0.16 | 08/12/2026 | architecte | ADR 013 **acceptée** par le porteur (08/12) avec le découpage 109 (corpus figé v7), 110 (`SessionEngine`), 111 (`SportRules`), 112 (`scheduleFor`, appelants, § 4 et § 6) ; 113 (salinité) différé. En-tête seulement. L'ADR multisport (future 014) visera `ENGINE_VERSION = 9`. |
| 0.17 | 08/12/2026 | développeur (ticket 110) | §4 : package `session/` de `:engine` (`SessionEngine`), `SessionCalculator` réduit à un adaptateur ; §6.0 : porte d'entrée « séance → cibles », `compositionTargets()`, garde-fou `EngineEntryGuardTest`. Aucun chiffre changé (corpus figé v7 du 109 vert), `ENGINE_VERSION` reste 7. |
| 0.18 | 08/12/2026 | développeur (ticket 111) | §6.0 : règles par sport (`SportRules`, bloc `EngineParameters.sportRules`, `rulesFor`, `scheduleFor`), application dans `SessionEngine` (plafonds du sport, décision « prises pendant »), `carbMethod`, calculateurs `internal`. Aucun chiffre changé (`ENGINE_VERSION` 7, corpus figé v7 vert). |
| 0.19 | 08/12/2026 | développeur (ticket 112) | ADR 013 (acceptée) réalisée : §4 : `SportRules` à la racine de `:engine`, contenu du package `session/`, règle de partage catalogue `Sport` / `SportRules`, retrait de `canFuelDuringEffort` reporté ; §6.0 : composition, échéancier, piste et rappels appelés à part avec `scheduleFor(sport)` (`ScheduleViewModel`, `ScheduleScreens`, `LiveReminders`, textes des erreurs de l'échéancier), garde-fou `ScheduleParametersGuardTest` (exception unique `MethodFacts.kt`) ; §6.5 : rappel `scheduleFor`. Aucun changement visible (`ENGINE_VERSION` 7, corpus figé v7 vert). |
| 0.20 | 08/12/2026 | architecte | Natation (fiche 084, **proposé, à valider par le porteur**) : note technique tranchée — relecture tolérante des clés de sport inconnues de `sportRules` (084-b) et limite documentée pour les versions antérieures ; séance sans prise pendant rendue cohérente par le moteur (avertissements et étapes de cible retirés). Décisions D1 à D9 : un seul `Sport.SWIMMING` avec variantes `WaterVenue` (`POOL`, `OPEN_WATER`) au catalogue, `SessionInput.water` / `feedSupport`, table de sudation dans l'eau (bloc `hydration`), conseils avant / après rendus en codes par le moteur, `remindersDuringEffort` et `container` facultatif au catalogue, masquage provisoire `SportUi.offered`, base Room 8 → 9 (colonnes d'eau ; le triathlon prendra 9 → 10), `ENGINE_VERSION = 8` et corpus `engine-v8` (v7 intact). Découpage 084-a à 084-j ; § 4, § 5 et § 6 mis à jour par ces tickets. ADR 014 : note de révision en tête. |
| 0.21 | 08/12/2026 | développeur (ticket 084-b) | §6.0 : préparation de la natation — relecture tolérante de `sportRules` (`SportRulesMapSerializer`, JSON écrit inchangé), entrées d'eau (`WaterVenue`, `SessionInput.water` / `feedSupport`, erreur `WATER_TEMPERATURE_OUT_OF_RANGE`), durée minimale des prises comparée strictement, séance sans prise cohérente (`NoIntakeScope`, étapes et avertissements de cible retirés, perte attendue recalculée, plus de plafond de séance) ; §6.4 : point 6, sudation dans l'eau (`hydration.waterSweat`, lue seulement si `sweatSource = WATER`, refus de `WATER` retiré). Aucun sport ajouté, aucun chiffre changé (`ENGINE_VERSION` 7, corpus figé v7 vert et intact). |
| 0.22 | 08/12/2026 | développeur (ticket 084-c) | §4 : `Sport.SWIMMING` au catalogue (`waterVenues`, `remindersDuringEffort`, `container` facultatif), masqué (`SportUi.offered`, `OFFERED_SPORTS`), sans type Intervals.icu ; §6.0 : règles de la natation (`SportRules.defaultFor(SWIMMING)`, nouveaux champs à valeur commune `null`), `intervalFor`, `windowsApplyToAllIntakes`, conseils `SessionAdvice`, contrôles du catalogue, `WARM_WATER`, `BODY_MASS_USED_IN_WATER`, champs d'eau de `SessionRequest` ; **`ENGINE_VERSION = 8`**, corpus figé v8 (`golden/engine-v8`, 3 073 cas), corpus v7 intact et vert (seule exception : `engineVersion`). Vélo, course, trail : aucun chiffre changé. |
| 0.23 | 08/12/2026 | développeur (ticket 084-d) | §5.2 : base Room **v9** (migration automatique 8 → 9) : colonnes `session.waterVenue`, `waterTempC`, `wetsuit`, `feedSupport` (nullables, convertisseur tolérant du lieu), remplies par `toSessionEntity` depuis `SessionRequest` ; §5.4 : champs facultatifs de `BackupSession` (format 2 inchangé, `schemaVersion` 9), cohérence avec le sport vérifiée à l'import, limite des versions antérieures (export du schéma 9 refusé en bloc, « version plus récente »). Natation toujours masquée ; vélo, course, trail inchangés. |
| 0.24 | 08/12/2026 | développeur (ticket 084-e) | §4 : saisie d'un sport d'eau — champs d'eau de `SessionForm` lus sur le catalogue (`waterVenues`, `feedSupportPossible`), remise à zéro au changement de sport, « Conditions de l'eau » à la place de la météo (ni position ni prévision), `SessionField.WATER_TEMPERATURE` ; modification et replanification relisent l'eau (`formOf`, `storedRequest()` depuis les colonnes). Natation toujours masquée ; vélo, course, trail inchangés. |
| 0.25 | 09/12/2026 | développeur (ticket 084-f) | §7 : résultat d'une séance sans prise et d'un sport d'eau, tout lu dans le résultat du moteur (`intakesDuring`, `advice`, étapes, `conditions.water`, `SportRules`) par `ResultScreenModel` ; `domain/SavedSessionIntakes` (« rien pendant » d'une séance enregistrée : accueil, historique ; même règle que `SessionTargets`) ; « intestin entraîné » transmis par `SessionForm` à tout sport dont les règles ont ce plafond. Natation toujours masquée ; vélo, course, trail inchangés. |
| 0.26 | 09/12/2026 | développeur (ticket 084-g, BUG-201) | §6.5 : boissons en prises pour un sport sans piste continue, intervalle du sport, `IntakeScheduler.carbSlots` ; plafond d'eau neutre (0) d'une séance sans prise, `PlanComposer` ne plante plus (BUG-201). §7 : séance en cours sans rappel, carte accompagnateur (`CompanionPlanModel`, `Routes.CompanionCard`), accueil et historique d'une séance sans prise / sans suivi des prises. §9 : aucun rappel, ni autorisation de notifications, ni service de premier plan pour un sport sans rappel pendant l'effort. |
| 0.27 | 09/12/2026 | développeur (ticket 084-h) | §4 : import Intervals.icu de la natation — `IntervalsSportTypes.typeOf(WaterVenue)` (`Swim` ↔ piscine, `OpenWaterSwim` ↔ eau libre), `PlannedWorkout.waterVenue`, `SessionPrefill.waterVenue` appliqué après le sport ; ravitaillement à faux, ni FTP ni puissance, eau par défaut du moteur. ADR 004 : ligne natation de la table des types. Vélo, course, trail inchangés. |
| 0.28 | 09/12/2026 | développeur (ticket 084-i) | §6.0 : page « méthode », section « Natation » lue dans `rulesFor(SWIMMING)`, `scheduleFor(SWIMMING)` et la table `hydration.waterSweat` (`MethodFacts.Swimming`) ; l'exception unique du garde-fou `ScheduleParametersGuardTest` reste `MethodFacts.kt` (sections communes). Section cachée tant que la natation est masquée (`SportUi.offered`, D6). Aucun chiffre du moteur changé. |
| 0.29 | 09/12/2026 | développeur (ticket 084-j, BUG-205) | §1, §4, §5.1 : natation proposée partout, `SportUi.offered` / `OFFERED_SPORTS` / `sportChoices` / `showSwimming` supprimés (fin de D6), icône `ic_sport_swimming`, « Natation · Piscine » (`sportWithVenue`), tuiles `ChoiceGroupLayout.Tiles`. §4 (`:engine`) : `IntakeSchedule.outsideIntakeWindow` — règle unique de la prise hors fenêtre (toute prise quand `windowsApplyToAllIntakes`), lue par l'écran (`ScheduleMapping.inNoCarbWindow`) ; `shownAssumptions` (`NoIntakeScope`) trie les hypothèses d'une séance sans prise à l'affichage (BUG-205) sans changer le résultat du moteur. `ENGINE_VERSION` 8 et corpus v7 / v8 inchangés. Vélo, course, trail inchangés. |
| 0.30 | 09/12/2026 | développeur (ticket 119) | §6 : moteur v9, plafond par prise de la natation (`SportRules.maxCarbsPerIntakeGrams` / `maxWaterPerIntakeMl`, 60 g / 300 mL [P]), cible pendant ramenée aux arrêts de la fenêtre, seuils d'alerte de l'échéancier (`ScheduleParameters.largeIntake*`, + 10 %, `LARGE_INTAKE`), nouvelles étapes et codes (§6 ; §4 ne liste pas les codes un par un). Corpus v8 rejoué avec `parameters-v8.json`, corpus v9. Vélo, course, trail inchangés. ADR 013 § 1 et note en tête de l'ADR 014. |
| 0.31 | 09/12/2026 | développeur (ticket 119, BUG-209) | §6.5 : limite par arrêt de la composition en natation (`CompositionTargets.stopLimits`, plafond strict 60 g / 300 mL, décision du PO), répartition partagée composition / échéancier (`StopLoads`), corpus v9 régénéré (pas de v10). |
| 0.32 | 09/12/2026 | architecte (ticket 085-a) | Triathlon, ADR 014 **acceptée par le porteur le 09/12/2026** (prévu, tickets 085-b à 085-g) : §5.2 : base **v10** (migration automatique 9 → 10), `session.format`, table `SessionSegment` (sans colonne d'eau), `segmentPosition` de `SessionItem` et `ScheduledIntake` ; §5.4 : export **format 2 inchangé**, champs facultatifs `format`, `segments`, `segmentPosition`, schéma 10 ; §6.6 : `MultisportEngine` (`SessionEngine` par segment), bloc `EngineParameters.multisport` (valeurs du PO), rattrapage de la natation sur tout le vélo (glucides seulement), format court ≤ 150 min, fenêtres sans glucides par segment (vélo 15 / 0, course 10 / 15) sans toucher `scheduleFor`, **`ENGINE_VERSION = 10`**, corpus `engine-v10`, `parameters-v9.json` figé ; §7 : formulaire triathlon (formats préremplis, natation en eau libre imposée sans saisie de l'eau), écran Horaires à segments ; §9 : rappels par segment, bouton de passage de segment. |
| 0.33 | 09/12/2026 | développeur (ticket 085-b) | §5.2 réalisé : base **v10** (`FuelDatabase.SCHEMA_VERSION = 10`, `AutoMigration(9, 10)`, schéma `10.json`), entité `SessionSegmentEntity` (table `session_segment`, index unique (`sessionId`, `position`) qui sert aussi d'index à la clé étrangère), énumérations `SessionFormat` et `SegmentKind` (`:data/model`), `session.format` (`DEFAULT 'SINGLE'`), `segmentPosition` de `session_item` et `scheduled_intake` ; `SessionDao.insertMultisportSessionWithPlan` / `getSegments` / `observeSegments`, `SessionRepository.createMultisport` / `segments` / `observeSegments`. Export inchangé (085-f). |
| 0.34 | 09/12/2026 | développeur (ticket 085-c) | §6.6 réalisé : `MultisportEngine` et `MultisportParameters` dans `:engine`, `SessionResult.theoreticalCarbs`, `CarbSnackAdvice.latestMinutesBefore`, **`ENGINE_VERSION = 10`** ; `MultisportRequest` et décodeur `decodeStoredInputs` dans `:app` ; `parameters-v9.json` figé, corpus `engine-v10` (`cases.jsonl` + `multisport.jsonl`) ; plafond de la course du triathlon (60 / 90 g/h, décision du porteur), `multisport.jsonl` régénéré une fois. |
| 0.35 | 11/12/2026 | architecte (085-e, BUG-215, BUG-216) | ADR 014 **amendée** (décisions du porteur du 11/12) et doc alignée sur `develop` (`71d95e7`) : en-tête ; §5.2 : base **v11** (085-d3 : `intakeIntervalMin`, `hydrationRhythmMin` du segment, rattrapage de la doc), convention de `session_segment.startedAt` (temps de séance encodé, décalé par les pauses, jamais sur T1 / T2, lu par `SegmentTimeline.elapsedAt`), `plannedOffsetSec` recalé à la lecture, `SessionDetails.segments` ; §5.4 : export 085-f livré (schéma 11), `startedAt` copié avec `pausedTotalMs` ; **pas de colonne d'heure murale ni de migration 11 → 12** (amendement § E) ; §7 : formats S / M / L / XXL, écran « Séance en cours » d'un triathlon, démarrage sans glucides depuis l'accueil, bilan par segment ; §9 : triathlon livré — un appui par sport, transitions automatiques, marge `SPORT_OVERRUN_LIMIT` (+ 50 %), `MIN_SPORT_BEFORE_NEXT_MS` (BUG-215), transactions de reprise / fin (D2), D3, `triathlonHydrationOf` source unique des rappels et du bilan (BUG-216), notification rafraîchie toutes les 30 s. |
