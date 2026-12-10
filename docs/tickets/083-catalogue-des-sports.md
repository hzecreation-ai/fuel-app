# Ticket 083 — Catalogue des sports (préalable à tout nouveau sport)

- **Statut** : terminé — recette PO acceptée avec réserves (04/12/2026), essais du porteur sans remarque (07/12/2026) — statut précédent : fusionné dans develop (03/12/2026), recette à faire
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

## Revue + QA (02/12/2026)

Passe unique revue + QA le 03/12/2026 sur `d4a3bab`. Détail des cas : `docs/tests.md` §87.

**Verdict : favorable.** Aucun bug, aucun changement de comportement trouvé.

### Revue
- **Comportement** : chaque `== Sport.X` remplacé est équivalent pour les 3 sports et pour le sport `null` d'Intervals.icu (distance gardée pour tout sport sans puissance, y compris inconnu, comme avant). `ENGINE_VERSION` = 7, aucune ressource, aucun schéma Room, `SOURCES.md` inchangés. Les tests moteur ne changent que par le renommage `EnduranceSport` → `Sport` (vérifié ligne à ligne) : mêmes valeurs attendues.
- **Données** : Room stocke l'énumération par son nom (convertisseur intégré, pas de `TypeConverter` dédié), DataStore et export 017 aussi ; `inputsJson` (`SessionRequest`) sérialise `"sport":"NOM"` comme avant ; `calcDetailsJson` ne contient aucun sport. Ordinaux inchangés (tri des sports à l'export).
- **CA6** : `:network` → `:engine` seulement ; validité athleteId/clé déplacée sans changement de règle ; la modification d'`IntervalsSettings.kt` hors du périmètre annoncé se limite à cet appel, justifiée par CA6. Masquage de la clé toujours testé dans `SecretStoreTest` ; l'assertion retirée de `IntervalsClientQaTest` portait sur un objet du test, rien d'utile perdu.
- **Tests modifiés** : hors imports, seulement les cas listés ci-dessus, plus `ResultScreenModelTest` (nom complet du sport, mécanique). Aucun `@Test` retiré.
- Remarque mineure : `ui/SportUi.kt` dépend de `HeadlineVerb` (`feature/home`) — socle vers fonctionnalité, sans gravité.

### QA
- Garde-fou essayé sur le vrai code (`s == Sport.RUNNING` dans `:app`, `Sport.TRAIL != s` dans `:network`, `when` avec `else` dans `:engine`) : échec avec fichier et ligne, puis code remis.
- **Garde-fou renforcé en QA** (`SportCatalogGuardTest`, code de test seulement) : il ne voyait pas `sport.equals(Sport.X)`, une liste ou table de sports déclarée hors du catalogue (`val POWER = setOf(Sport.CYCLING)` puis `sport in POWER`, `mapOf(Sport.CYCLING to 1)[sport] ?: 0`), l'import des constantes (`import app.fuel.engine.Sport.CYCLING` puis `== CYCLING`) ni un `when (val s = f(x))`. Ces quatre cas sont maintenant détectés, sans faux positif sur le code actuel. Limites restantes : comparaison par le nom ou l'ordinal, parenthèses sur plus d'un niveau.
- Tests ajoutés : `app/.../SportCatalogQaTest.kt` (entrées enregistrées avant le 083 pour les 3 sports, choix de méthode sport × mode, parcours trail seulement, nouveaux cas du garde-fou), `data/.../SportStorageQaTest.kt` (colonne Room lue en SQL brut, filtre par sport, export des 3 sports), `network/.../SportMappingQaTest.kt` (champs gardés par type : Ride, VirtualRide, Run, TrailRun, Swim, `null`).
- Suite complète verte (app 1973 tests, data 174, network 105, engine 478 ; lint, spotless, APK debug).

### ADR
Avis QA : une **ADR courte est utile mais non bloquante**. La décision dépasse le ticket : elle change une règle de dépendance entre modules (`:network` ne dépend plus de `:data`, contraire à l'ancienne règle `network → data → engine`), fixe l'emplacement du modèle de domaine dans `:engine` et impose une règle de code durable vérifiée par un garde-fou (comme l'ADR 007 pour les erreurs) ; 084 et 085 s'appuieront dessus. L'architecture §4 v0.8 la décrit bien, mais une ADR (ex. 010 « Catalogue des sports ») garderait le pourquoi et les options écartées (caractéristique `perceivedProfile` de la revue non retenue, `Sport` dans un package de modèle à part). À l'architecte de trancher.

*Architecte (03/12/2026)* : ADR utile, rédigée : `docs/decisions/010-catalogue-des-sports.md` (options écartées : `Sport` dans `:data`, package ou module de modèle séparé, `perceivedProfile`). Architecture §4 relue et validée (v0.10 : arborescence du moteur alignée sur le code, placement des dépôts `app.fuel.repository`).

### À vérifier sur le téléphone
Parcours « Comment tester » ci-dessus, et une mise à jour par-dessus la version installée (séances, modèles et profil existants relus à l'identique).

## Recette PO (04/12/2026)

Recette sur dossier (sans téléphone) : fiche, ADR 010, `engine/.../Sport.kt`, `app/.../ui/SportUi.kt`, `network/.../IntervalsSportTypes.kt`, `EngineTexts.kt`, `strings_engine.xml`, `docs/tests.md` §87.

**Verdict : accepté avec réserves** (réserves non bloquantes pour le 083, à reprendre dans 084 et dans une petite fiche de texte).

### Constats (justesse pour l'athlète)
- **Aucune valeur métier changée** : `ENGINE_VERSION` reste 7, `SOURCES.md` et tables inchangés, tests moteur modifiés par le seul renommage (§87, Q-083-4). Glucides, hydratation et sodium restent calculés de la même façon pour vélo, course et trail (même matrice d'effort perçu, architecture §6.2) : rien de faux introduit pour l'athlète.
- **Caractéristiques des trois sports justes** : puissance au vélo seulement (CAL-1) ; estimation par distance + D+ au trail seulement (CAL-2 CA2, km-effort ITRA) ; bidon au vélo, flasque à pied ; on peut manger et boire pendant l'effort dans les trois cas. Conforme à `docs/besoins.md` (personas cycliste et traileuse).
- **Types Intervals.icu** : même table qu'avant (9 types). `EBikeRide` rangé en vélo : acceptable (avec capteur, c'est la puissance du cycliste qui compte ; sans capteur, l'effort perçu reste le bon repère). Un type non reconnu (`Swim`, `Hike`…) donne « Sport à compléter » : bon repli, l'appli n'invente pas de sport.
- **ADR 010** : elle permet bien d'ajouter un sport proprement (une constante, puis ce que le compilateur réclame ; `when` exhaustifs dans `SportUi`, `IntervalsSportTypes`, texte « plafonné »). Les règles « une caractéristique n'entre que si une règle la lit » et « ne jamais renommer une constante » sont saines. Je la valide sur le fond métier.

### Réserves
1. **Préparation du 084 (natation) — le catalogue ne suffit pas encore** (pas un défaut du 083, à écrire dans le 084) :
   - `container` est obligatoire (`BOTTLE` ou `FLASK`) : un nageur n'a aucun contenant pendant l'effort. Il faudra une valeur « aucun » (ou un contenant facultatif) plutôt qu'un bidon par défaut.
   - `canFuelDuringEffort = false` doit couper **l'eau et le sodium** pendant l'effort, pas seulement les glucides, et basculer vers une prescription avant / après (repas et boisson avant, réhydratation après). Risque R5 si l'échéancier prescrivait de l'eau « pendant » une séance de natation.
   - Sudation en eau : plus faible et mal estimée par les tables actuelles (choix du projet [INCERTAIN], à sourcer dans le 084). Ne pas réutiliser telle quelle la table de sudation terrestre.
   - Ces trois points sont annoncés dans l'ADR (§ Conséquences, « − ») : je demande qu'ils deviennent des critères d'acceptation du 084.
2. **Texte « plafonné » à pied (préexistant, hors 083)** : « Ta cible est ramenée à %1$s g/h, le plafond conseillé en course : en courant, ton intestin tolère moins bien de forts apports. »
   - « en course » est ambigu pour un traileur (course = compétition ?) ; « à pied » est plus clair.
   - Le chiffre affiché est le plafond général de la méthode sans capteur (90 g/h, `PerceivedEffortParameters`, dont le KDoc dit lui-même qu'aucun seuil propre à la course à pied n'est établi). La justification (tolérance digestive moindre en courant : Pfeiffer et al., *Med Sci Sports Exerc* 2012, 44:344-351 — consensus qualitatif) est juste, mais « le plafond conseillé en course » laisse croire à un seuil spécifique.
   - **Proposition de fiche (texte, taille XS)** : « Ta cible est ramenée à %1$s g/h, le plafond conseillé : à pied, ton intestin tolère moins bien de forts apports. » À faire valider par le porteur.
3. Garde-fou textuel : limites connues et documentées (nom, ordinal) ; acceptable, la revue de code reste nécessaire.

### Reste au porteur (S25)
- Parcours « Comment tester » : rien ne doit avoir changé (3 tuiles d'onboarding, modes puissance au vélo seulement, distance + D+ au trail, « bidon » / « flasque », titre « tu roules / tu cours », Ride / Run / TrailRun reconnues, Swim « à compléter »).
- Mise à jour par-dessus la version installée : séances, modèles et profil relus à l'identique.
- Entériner l'ADR 010 et décider de la fiche de texte (réserve 2).
