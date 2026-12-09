# Ticket 084-h — Natation : import Intervals.icu (`Swim`, `OpenWaterSwim`)

- **Statut** : en revue (09/12/2026 ; branche `feature/084-h-natation`, depuis la branche du 084-g, PR #159 non fusionnée)
- **Taille** : S
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 084-e
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — CA17 ; décision D1

## Objectif
Pré-remplir une séance de natation depuis une séance planifiée Intervals.icu, avec la bonne variante.

## Vérification de l'API (architecte, 08/12/2026)
La documentation officielle de l'API (`https://intervals.icu/api/v1/docs`, schéma OpenAPI) liste les types `Swim` et `OpenWaterSwim` dans l'énumération des types d'activité. Leur présence dans le champ `type` d'un **événement planifié** (`/athlete/{id}/events`) est à constater sur une vraie séance planifiée du porteur au début du ticket (réponse notée ici), comme pour les autres types de l'ADR 004.

## Critères d'acceptation
- [x] CA1 — `IntervalsSportTypes.typesOf(SWIMMING) = { "Swim", "OpenWaterSwim" }` ; nouvelle correspondance unique type → variante (`when` exhaustif sur `WaterVenue` : `POOL` ↔ `Swim`, `OPEN_WATER` ↔ `OpenWaterSwim`), dans `:network`, sans comparaison de sport.
- [x] CA2 — `PlannedWorkoutMapper` : `Swim` ⇒ natation piscine ; `OpenWaterSwim` ⇒ natation eau libre **sans ravitaillement** (`feedSupport = false`) ; durée reprise ; aucune puissance ni FTP ; pas de température de l'eau (défaut du moteur). Le formulaire pré-rempli (084-e) montre la variante.
- [x] CA3 — Type inconnu : comportement actuel inchangé (champ « Sport » à compléter). Types des autres sports inchangés.
- [ ] CA4 — Masquage (D6) : aujourd'hui ces séances s'affichent déjà dans l'accueil comme un sport inconnu ; dès ce ticket, elles ouvriraient le formulaire de natation. Ce ticket est donc **fusionné après 084-g et juste avant 084-j**, sans version installée sur le S25 ni publiée entre les deux (noté dans la PR). (À faire par le tech lead : ordre de fusion et note de PR.)
- [x] CA5 — Tests `MockEngine` (`:network`) : un événement de chaque type, un type inconnu ; test de l'appli (pré-remplissage). ADR 004 : table des types complétée (ligne natation).
- [ ] CA6 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte. (Local vert le 09/12 ; CI à constater sur la PR.)

## Fichiers concernés
`network/.../intervals/IntervalsSportTypes.kt`, `PlannedWorkoutMapper.kt`, `app/.../domain/PlannedWorkoutRules.kt`, `feature/session/IntervalsSection.kt` ; tests `:network` et `:app` ; `docs/decisions/004-integration-intervals-icu.md` (table des types).

## Hors périmètre
Regroupement des séances d'un triathlon (085-g). Ravitaillement déduit d'Intervals.icu (aucun champ prévu).

## Notes reportées par la revue + QA du 084-e (08/12/2026)
- **Pré-remplissage du lieu** : `SessionPrefill` n'a pas de champ d'eau au 084-e. Pour que « le formulaire pré-rempli montre la variante » (CA2), ajouter le lieu (`waterVenue`) à `SessionPrefill` et l'appliquer dans `SessionForm.prefilled` **après** `withSport` (qui remet le lieu à sa valeur par défaut, piscine). Ravitaillement toujours à faux, température de l'eau vide (défaut du moteur).
- **Bandeau météo du résultat** (`ResultSource`) : voir la note reportée au 084-f ; à traiter avant que ces séances n'arrivent dans l'appli.
- `pickWorkout` appelle `weather.fetch()` : sans effet pour un sport d'eau (garde de `SessionWeatherController.startFetch`, test du 084-e « fetching the weather on a swimming session asks neither position nor forecast »).

## Réalisation (développeur, 09/12/2026)
Branche `feature/084-h-natation` (depuis la branche du 084-g, PR #159 ; à remettre sur `develop` après sa fusion). Aucune comparaison de sport : la variante est lue sur le type (`when` exhaustif sur `WaterVenue`) et le sport sur le catalogue (`Sport.waterVenues`) ; `SportCatalogGuardTest` vert.

### `:network`
- `IntervalsSportTypes` : `typeOf(WaterVenue)` (`POOL` ↔ `Swim`, `OPEN_WATER` ↔ `OpenWaterSwim`), seule correspondance type ↔ variante ; `typesOf(SWIMMING)` = types de `Sport.SWIMMING.waterVenues` ; `waterVenueOf(type)` (chemin inverse, casse exacte).
- `PlannedWorkoutMapper` : nouveau champ `PlannedWorkout.waterVenue` (variante gardée seulement si le sport reconnu la propose) ; `ftpWatts` à `null` pour un sport d'eau (`icu_ftp` ignoré). IF, travail prévu et puissance des blocs étaient déjà réservés à `supportsPower` ; la distance reste lue (non pré-remplie : `supportsCourseEstimate` faux). Vélo, course, trail, type inconnu : inchangés.

### `:app`
- `SessionPrefill.waterVenue` ; `PlannedWorkout.toPrefill` le transmet ; `SessionForm.prefilled` l'applique **après** `withSport` (qui remet la piscine) et seulement s'il est proposé par le sport (`withWaterVenue`). Ravitaillement à faux, eau vide (défaut du moteur), pas de météo de l'air. Liste (018), ouverture depuis l'accueil (022) et pré-calcul (025) passent par ce même chemin.
- **Bandeau météo de `ResultSource`** (note du 084-e / 084-f) : déjà traité au 084-f (`ResultScreenModel.showsAirConditions`) ; vérifié ici sur une séance d'eau libre ouverte depuis l'accueil (`SwimmingIntervalsFlowTest`).
- `IntervalsSection.kt` : rien à changer (FTP proposée seulement si `supportsPower`).

### Tests
- Nouveaux : `network/SwimmingEventsTest` (4, `MockEngine`, fixture construite `events_swim.json` : `Swim`, `OpenWaterSwim`, `NordicSki`) ; `app/SwimmingIntervalsPrefillTest` (7, JVM) ; `app/SwimmingIntervalsFlowTest` (3, ViewModel + Room) ; `app/SwimmingIntervalsCaptureTest` (captures).
- **Tests existants modifiés (natation seulement)** : trois tests `:network` affirmaient que `Swim` était un type inconnu (masquage D6 provisoire, levé par ce ticket) : `IntervalsSportTypesTest` (`Swim` → `swim` dans la liste des types inconnus, plus 4 tests natation), `SportMappingQaTest` (ligne `Swim` ⇒ natation ; ligne `NordicSki` ajoutée pour garder le cas inconnu), `IntervalsClientTest` (événement `Swim` de la fixture ⇒ natation, piscine, complète). Aucune ligne vélo, course ou trail touchée ; corpus `golden/engine-v7` et `engine-v8` intacts.

### Gradle (09/12/2026)
`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` **vert** : app 2 468 (189 ignorés, dont les captures), data 204 (1 ignoré), engine 620, network 151, 0 échec ; `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` **vert**. CI à constater sur la PR (CA6).

### Captures (relues)
`084-h-liste-natation.png` (liste avec « Natation · 12:15 · 45 min » et « Natation · 09:00 · 1 h 30 »), `084-h-eau-libre-preremplie-{clair,sombre}-{haut,bas}.png` (« Séance Intervals.icu : Traversée du lac », Natation, Eau libre, ravitaillement désactivé, 1 h 30, Tempo, eau par défaut).

### Textes
Aucun texte utilisateur nouveau (seuls des textes existants des 018, 084-e et 084-f s'affichent).

### Points ouverts
1. **Vérification de l'API** : le type d'un vrai événement planifié `Swim` / `OpenWaterSwim` reste à constater sur une séance du porteur (je n'ai accès à aucun compte) ; les tests reposent sur une fixture construite.
2. **CA4** : à noter dans la PR — fusion juste avant le 084-j, sans version installée ni publiée entre les deux. Dès ce ticket, ces séances s'affichent en « Natation » dans l'accueil et la liste et s'ouvrent en natation (tuile « Natation » ajoutée au choix du sport du formulaire par `sportChoices`, point 1 du 084-e).
3. Les étapes d'une séance de natation (`workout_doc`, détail de l'accueil) restent lues avec `icu_ftp` comme pour tout sport : sans cible en % de FTP (cas normal en natation), aucun watt n'apparaît. Non modifié.

### Comment tester
- `./gradlew :network:testDebugUnitTest --tests '*SwimmingEventsTest' --tests '*IntervalsSportTypesTest'` et `./gradlew :app:testDebugUnitTest --tests '*SwimmingIntervals*'`.
- Captures : `FUEL_CAPTURES_DIR=<dossier> ./gradlew :app:testDebugUnitTest --tests '*SwimmingIntervalsCaptureTest'`.
- Sur téléphone (après le 084-j seulement) : une séance `Swim` puis `OpenWaterSwim` planifiée dans Intervals.icu ⇒ accueil « Natation », résultat direct (piscine / eau libre sans ravitaillement), sans demande de position.
