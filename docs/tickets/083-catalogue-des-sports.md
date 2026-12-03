# Ticket 083 — Catalogue des sports (préalable à tout nouveau sport)

- **Statut** : en revue — issu de la revue de conception (02/12/2026)
- **Taille** : M (2 à 3 jours)
- **Priorité** : 2 (après les correctifs rapides 086 à 089)
- **Dépendances** : 086 (profil de sudation unique), idéalement 087

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §1 et recommandation 1.
Le sport est une énumération `Sport { CYCLING, RUNNING, TRAIL }` rangée dans `:data` (l'architecture la plaçait dans le moteur), doublée d'`EnduranceSport` dans `:engine`. Les règles propres à chaque sport sont implicites : 26 tests `== Sport.X` dans 10 fichiers, dont une dizaine que le compilateur ne vérifie pas (un nouveau sport tomberait en silence dans la branche « par défaut » : « flasque » affiché pour un nageur, pas de mode puissance, absent de l'onboarding…). L'icône du sport est écrite en 3 copies.

## Objectif
Un seul endroit décrit ce que chaque sport permet. Aucun changement visible pour l'utilisateur.

## Critères d'acceptation
- [x] CA1 : `Sport` est déplacé dans `:engine` (ou un package de modèle du domaine) avec des caractéristiques déclaratives, au minimum : `supportsPower`, `supportsCourseEstimate` (distance + D+), `container` (bidon / flasque), `canFuelDuringEffort`.
- [x] CA2 : plus aucun test `== Sport.X` hors du catalogue ; chaque règle passe par une caractéristique ou un `when` exhaustif.
- [x] CA3 : un seul `SportUi.kt` porte libellé, icône, verbe du titre de l'accueil et nom du contenant ; les 3 copies d'`iconRes` et les 2 correspondances de libellés disparaissent ; la liste `SPORTS` de l'onboarding/profil vient de `Sport.entries`.
- [x] CA4 : `EnduranceSport` disparaît du moteur ou se réduit au choix de méthode ; la correspondance manuelle de `SessionCalculator.kt:233` disparaît.
- [x] CA5 : la table des types Intervals.icu → `Sport` est déclarée à un seul endroit.
- [x] CA6 : `:network` ne dépend plus de `:data` (identifiants Intervals.icu passés en paramètre).
- [x] CA7 : aucune migration Room ni changement du format d'export (le sport reste stocké par son nom) ; tous les tests existants passent sans changement de comportement.
- [x] CA8 : un test garde-fou échoue si un fichier hors du catalogue compare un `Sport` à une constante.

## Notes
- Mettre à jour `docs/architecture.md` (§4, emplacement du sport) ; ADR si l'architecte le juge utile.
- Ne pas ajouter de sport dans ce ticket (voir 084 et 085).

## Réalisation (développeur, 03/12/2026)

Branche `feature/083-catalogue-des-sports` (depuis `develop` @ c529a97). Remaniement sans changement visible, sans migration, sans changement du format d'export ni d'`ENGINE_VERSION`.

### Ce qui a été fait
- **CA1** — `engine/src/main/kotlin/app/fuel/engine/Sport.kt` (racine du moteur, comme `SweatProfile` et `IntensityLevel` depuis 086) : `enum class Sport(supportsPower, supportsCourseEstimate, container, canFuelDuringEffort)` et `enum class DrinkContainer { BOTTLE, FLASK }`. Vélo : puissance, bidon ; course : flasque ; trail : parcours, flasque ; les trois : `canFuelDuringEffort = true`. `Sport` retiré de `:data` (`Enums.kt`) ; tous les imports `app.fuel.data.model.Sport` → `app.fuel.engine.Sport` (main et tests des quatre modules, changement purement mécanique).
- **CA2** — les 26 comparaisons ont disparu : puissance (`SessionCalculator.usesPower`, `SessionForm` champs/modes/requête, aide « pas de FTP », `IntervalsPick`, `IntervalsSection`, `PlannedWorkoutMapper`) → `supportsPower` ; distance + D+ (`SessionForm`, `SessionFormLayout`, `NewSessionScreens`, `SessionCalculator`, `IntervalsPick`) → `supportsCourseEstimate` ; bidon/flasque (`ScheduleScreens`, `ScheduleTimelineView`, `ReminderTexts`) → `sport.ui.container` ; texte « plafonné » en course (`EngineTexts.cappedTextVariant`) → `when` exhaustif. Restent seulement les valeurs par défaut `Sport.CYCLING` de `SessionForm` (ce ne sont pas des règles).
- **CA3** — `app/src/main/kotlin/app/fuel/ui/SportUi.kt` : `Sport.ui` (libellé, icône, `HeadlineVerb`, `ContainerUi`) et `DrinkContainer.ui` (les 6 textes du contenant : rappel, échéancier, frise ×4), `Sport.labelRes()` et `Sport?.iconRes()` (icône générique si sport inconnu). Supprimés : `labelRes`/`tileIcon` de `ProfileFormFields`, `iconRes` de `HeroBlock` et de `HistoryScreens` ; `HeadlineVerb.of` lit `SportUi`. `SPORTS = Sport.entries`.
- **CA4** — `EnduranceSport` supprimé : `PerceivedEffortInput.sport` et `PerceivedEffortCarbResult.sport` sont des `Sport` ; le moteur teste `supportsCourseEstimate` (même erreur `COURSE_ESTIMATE_TRAIL_ONLY`). La correspondance manuelle de `SessionCalculator` a disparu (le sport passe tel quel).
- **CA5** — `network/.../intervals/IntervalsSportTypes.kt` : `typesOf(sport)` par `when` exhaustif (un nouveau sport ne compile pas sans ses types) et `sportOf(type)` ; `PlannedWorkoutMapper` n'a plus ses trois ensembles.
- **CA6** — `network/build.gradle.kts` ne dépend plus de `:data`. `IntervalsClient.plannedWorkouts` / `testConnection` prennent `athleteId` et `apiKey` ; les appelants (`AppContainer`, `IntervalsPlannedWorkoutSource`) passent ceux du coffre. Les règles de validité (`isValidAthleteId`, `isValidApiKey`) sont **déplacées** de `IntervalsCredentials` (`:data`) vers `IntervalsClient` (`:network`), pour n'en garder qu'une copie ; `IntervalsSettings` les lit là. `IntervalsCredentials` garde `DEFAULT_ATHLETE_ID` et le masquage de la clé.
- **CA7** — aucune migration, schéma Room inchangé (le sport reste stocké par son nom), `BackupFormat` inchangé (`Sport` sérialisé par son nom, même constantes).
- **CA8** — `app/src/test/kotlin/app/fuel/SportCatalogGuardTest.kt` : parcourt `src/main` de `app`, `data`, `network`, `engine` (commentaires et chaînes ignorés, `BackgroundScopeRules.codeOnly`) et échoue sur `== / != / === Sport.X` (dans les deux sens), `in setOf(…Sport.X…)` / `!in listOf(…)`, et un `when` à branches `Sport.X` qui a une branche `else`. Seule exception : `engine/Sport.kt`. Exemples fautifs et autorisés testés.
- `docs/architecture.md` §4 (v0.8) : emplacement du sport, catalogue, `SportUi`, `IntervalsSportTypes`, règle de dépendance `network → engine` seulement.

### Tests ajoutés
- `engine/.../SportTest.kt` : noms stockés inchangés, caractéristiques de chaque sport, parcours accepté exactement pour les sports qui le permettent.
- `network/.../IntervalsSportTypesTest.kt` : même table qu'avant (9 types), types inconnus/casse/`null` → `null`, un type n'appartient qu'à un sport.
- `network/.../IntervalsClientTest.kt` : `athlete id and key rules` (règles de validité déplacées de `:data`).
- `app/.../ui/SportUiTest.kt` : libellés, icônes, verbes, mots du contenant identiques à avant ; `SPORTS` = tout le catalogue dans l'ordre.
- `app/.../SportCatalogGuardTest.kt` (CA8).

### Tests modifiés (sans changement de comportement)
- Imports `Sport` dans ~170 fichiers de test (mécanique).
- Moteur (`PerceivedEffortCarbCalculator*Test`, `PerceivedReferenceTablesReportTest`) : `EnduranceSport.RUNNING/TRAIL` → `Sport.RUNNING/TRAIL`, `CYCLING_WITHOUT_POWER` → `Sport.CYCLING`.
- `network` (`IntervalsClientTest`, `IntervalsClientQaTest`, `WorkoutAveragePowerTest`) : identifiants passés en deux chaînes au lieu d'un `IntervalsCredentials`. Retiré de `IntervalsClientQaTest` : l'assertion `credentials.toString()` ne contient pas la clé — ce n'est plus un objet de `:network` ; le masquage reste testé dans `:data` (`SecretStoreTest.credentials never print the key`).
- `data/SecretStoreTest` : les 5 assertions de validité déplacées dans `IntervalsClientTest` (voir ci-dessus).

### Hypothèses
- `Sport` est à la racine `app.fuel.engine` (et non dans un sous-package `model/`, qui n'existe pas dans le code) : même endroit que `SweatProfile` et `IntensityLevel`.
- `canFuelDuringEffort` est déclaré (CA1) mais lu par aucune règle : vrai pour les trois sports, il servira à la natation (084/085).
- Distance Intervals.icu gardée pour tout sport sans puissance, y compris inconnu (`sport?.supportsPower != true`), exactement comme avant (`sport != CYCLING`) ; elle n'est ensuite utilisée que si `supportsCourseEstimate`.
- Texte « plafonné » de la course : `when` exhaustif dans `EngineTexts` (vélo → variantes A/B/C, course et trail → D) plutôt qu'une caractéristique de plus, cette règle étant un choix de texte.
- `HeadlineVerb` reste dans `feature/home` (utilisé par ses tests) ; `SportUi.kt` le référence.
- Pas d'ADR : décision locale documentée dans l'architecture §4 (à l'architecte de juger).

### Limites du garde-fou
- Détection textuelle : une comparaison par le nom (`sport.name == "CYCLING"`) ou un `when (val x = f(y))` à parenthèses imbriquées ne sont pas vus.

### Comment tester
- `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug`.
- Garde-fou : ajouter `if (sport == Sport.CYCLING) …` dans n'importe quel fichier de `src/main` ⇒ `SportCatalogGuardTest` échoue avec le fichier et la ligne.
- Sur téléphone (rien ne doit changer) : onboarding (3 tuiles vélo/course/trail avec icônes) ; nouvelle séance vélo avec FTP (modes IF, Pmoy + VI), course (pas de mode puissance), trail (champs distance + D+) ; échéancier et rappels « bidon » au vélo, « flasque » à pied ; titre de l'accueil « tu roules / tu cours » ; séances Intervals.icu (Ride, Run, TrailRun reconnues ; Swim « À compléter ») ; Réglages > Intervals.icu : identifiant `../x` ou clé courte refusés.
