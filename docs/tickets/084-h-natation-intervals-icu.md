# Ticket 084-h — Natation : import Intervals.icu (`Swim`, `OpenWaterSwim`)

- **Statut** : revue + QA verte (09/12/2026) ; en attente de fusion **juste avant le 084-j** (CA4) ; branche `feature/084-h-natation`, depuis la branche du 084-g, PR #159 non fusionnée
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

## Revue + QA (09/12/2026)
**Verdict : vert**, sous la condition de fusion du CA4 (ordre de fusion, pas de garde dans le code). Aucun bug ouvert (pas de BUG-209).

### Revue de code
- **Une seule correspondance type ↔ variante** : `IntervalsSportTypes.typeOf(WaterVenue)` (`when` exhaustif) ; `typesOf(SWIMMING)` dérive de `Sport.waterVenues`, `VENUE_BY_TYPE` de `typeOf`. Les seuls littéraux `"Swim"` / `"OpenWaterSwim"` du code de production sont dans ce `when` ; aucune comparaison de sport (`SportCatalogGuardTest` vert, 3 tests).
- **`ftpWatts`** : `null` dès que `waterVenue` est non nul, c.-à-d. pour `Swim` / `OpenWaterSwim` reconnus comme sport d'eau ; vélo, course, trail et type inconnu lisent `icu_ftp` comme avant (tests `land sports carry no water venue`, `an unknown type keeps…`). Le critère « variante d'eau présente » équivaut aujourd'hui à « sport d'eau » ; correct. Effet pratique nul de toute façon (`IntervalsSection` et `useIntervalsFtp` ne proposent la FTP qu'à un sport `supportsPower`), mais cohérent avec « ni FTP » du CA2.
- **Étapes lues avec `icu_ftp`** : correct et sans effet visible. `icu_ftp` ne sert dans `WorkoutSteps` qu'à convertir une cible **en watts** en % du seuil ; une séance de natation Intervals.icu porte des cibles d'allure (`%pace`) ou de FC, lues telles quelles (`TargetKind.PACE`). Test ajouté (étapes en distance à `%pace`, répétitions gardées, aucune puissance).
- **Pré-remplissage** : `SessionPrefill.waterVenue` appliqué après `withSport` et seulement si le sport le propose ; ravitaillement jamais pré-rempli. Le pré-calcul de l'accueil (`SessionPrecalculator`) passe par `prefilled` : vérifié par un test ajouté (eau libre gardée, sans ravitaillement, sans météo).
- **Tests existants modifiés (point 1)** : strictement limités à la natation et légitimes. `IntervalsSportTypesTest` : `Swim` → `swim` (casse différente, toujours inconnu) ; `SportMappingQaTest` : ligne `Swim` ⇒ natation + ligne `NordicSki` ajoutée (le cas inconnu reste couvert, comme `null`) ; `IntervalsClientTest` : l'événement `Swim` de la fixture ⇒ natation complète. Aucune ligne vélo, course ou trail touchée (diff relu). Le cas « type inconnu » reste couvert dans `IntervalsSportTypesTest`, `SportMappingQaTest`, `SwimmingEventsTest` (`NordicSki` via `MockEngine`) et `IntervalsQaTest`.
- **Tests de l'appli qui utilisaient encore `Swim` comme type inconnu** (corrigés par la QA, voir ci-dessous) : `CyclingWithoutFtpLevelQaTest` (le cas « type inconnu : seuils de la course » passait encore, mais par la natation et non plus par un type inconnu) et `IntervalsQaTest` (libellé `Swim` avec `sport = null`, état devenu impossible). `IntervalsCaptureTest` (captures du 018) garde une séance `Swim` sans sport : jeu de données figé d'une capture historique, laissé tel quel.

### Masquage D6 : ce que verrait un utilisateur si cette PR était fusionnée seule
Avec une séance `Swim` / `OpenWaterSwim` dans Intervals.icu (et le 084-g fusionné avant) :
- Accueil et liste « Séances planifiées » : la séance s'affiche « Natation » avec l'icône provisoire `ic_sport_other` (haltère, capture `084-h-liste-natation`) au lieu du libellé brut du type. Ouverture : formulaire ou résultat de natation complets (084-e à 084-g), tuile « Natation » ajoutée au choix du sport (`sportChoices`) ; si l'utilisateur passe à un autre sport, la tuile disparaît (retour impossible sans rouvrir la séance).
- Historique : la séance enregistrée apparaît sous « Tous », mais le filtre n'a pas de puce « Natation ».
- Page « Comment c'est calculé » sans la natation (084-i), et les points listés « à régler avant de rendre la natation visible » dans la fiche du 084-j (BUG-205 ouvert, aide « intestin entraîné », prise hors fenêtre, grosse prise, écran « Plan de la séance »…) deviennent visibles.
- **Pas de plantage attendu** : tous les chemins (accueil, liste, pré-calcul, résultat, plan, séance en cours, historique, export) gèrent déjà la natation ; suites vertes, dont les tests de l'accueil qui chargent la semaine de test contenant une séance `Swim` (désormais natation).

**Recommandation** : appli cohérente et sans plantage, mais elle montrerait un sport **incomplet**, ce que D6 interdit. **Pas de garde dans le code** : un filtre « ignorer `Swim` tant que la natation est masquée » ne peut pas vivre dans `:network` (il ne connaît pas `SportUi.offered`) ; dans `:app`, il ajouterait un lecteur de `offered` à retirer au 084-j et rendrait le chemin réel du 084-h intestable jusque-là. **Imposer l'ordre de fusion** (CA4) : PR laissée ouverte (brouillon ou étiquette « fusion juste avant 084-j »), remise sur `develop` après la fusion du 084-g, fusionnée **dans la même séance que le 084-j**, sans installation sur le S25 ni branche `release/*` coupée de `develop` entre les deux (le tech lead le note dans la PR). Si le 084-j devait glisser de plusieurs jours, ne pas fusionner le 084-h plutôt que d'ajouter une garde.

### Vérification des CA
| CA | Résultat | Preuve |
|---|---|---|
| CA1 | OK | `IntervalsSportTypesTest` (types, aller-retour, types = ceux des variantes, casse) ; `typeOf` seul endroit (grep) ; `SportCatalogGuardTest` vert |
| CA2 | OK | `SwimmingEventsTest` (`MockEngine` : piscine / eau libre, durée, ni IF, ni FTP, ni travail, ni puissance des blocs) ; `SwimmingIntervalsPrefillTest`, `SwimmingIntervalsFlowTest` (formulaire, résultat direct, pré-calcul : `feedSupport` faux, eau `null`, ni position ni prévision) ; captures |
| CA3 | OK | `NordicSki` ⇒ sport à compléter, sans variante, FTP lue ; sports à terre sans variante, FTP lue ; lignes vélo, course, trail inchangées |
| CA4 | Non vérifiable ici | ordre de fusion et note de PR : tech lead (recommandation ci-dessus) |
| CA5 | OK | `SwimmingEventsTest` (un `Swim`, un `OpenWaterSwim`, un inconnu), tests de l'appli ; ADR 004 : ligne natation de la table |
| CA6 | Local vert, CI non constatée | voir Gradle ci-dessous |

**Contre-épreuves** (annulées, `git diff` vide ensuite) : sans l'application du lieu dans `SessionForm.prefilled` et sans le garde FTP du mappeur, 6 tests échouent (`SwimmingEventsTest` × 2 sur `ftpWatts`, `SwimmingIntervalsPrefillTest` × 2, `SwimmingIntervalsFlowTest` × 2 sur le lieu eau libre).

### Captures relues
`084-h-liste-natation.png` (Natation · 12:15 · 45 min ; Vélo ; Natation · 09:00 · 1 h 30, logo Intervals.icu, « Pas encore planifiée ») ; `084-h-eau-libre-preremplie-{clair,sombre}-{haut,bas}.png` (bandeau « Séance Intervals.icu : Traversée du lac », Natation cochée, Eau libre cochée, ravitaillement désactivé et son aide, 1 h 30, Type de séance · Tempo, « Eau de 18 à 24 °C, sans combinaison · Valeur par défaut », « Pas de météo de l'air en natation »). Conformes ; icône provisoire (haltère) attendue jusqu'au 084-j.

### Tests ajoutés ou corrigés par la QA
- `network/SwimmingEventsTest` (+2) : `Swim` sans durée ni intensité ⇒ piscine, `DURATION` et `INTENSITY` à compléter, sans FTP ; étapes de natation en distance à cible `%pace` (répétitions gardées), sans puissance.
- `app/SwimmingIntervalsFlowTest` (+1) : pré-calcul de l'accueil d'un `OpenWaterSwim` ⇒ eau libre, sans ravitaillement, eau `null`, sans FTP, météo `NONE`, ni position ni prévision.
- `app/CyclingWithoutFtpLevelQaTest` : le cas « type inconnu » repasse par `NordicSki` ; ligne `Swim` (natation, seuils de la course) ajoutée.
- `app/IntervalsQaTest` : séance de type inconnu `NordicSki` (au lieu de `Swim`) ; commentaires de `IntervalsTestDoubles.WEEK_JSON` et `UpcomingWorkoutsTest` (la séance `Swim` de la semaine de test est à compléter faute d'intensité, plus faute de sport).

### Gradle (09/12/2026, relancé par la QA avec `--rerun` sur les tâches de test)
`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` **vert** : app 2 468 (189 ignorés), data 204 (1 ignoré), engine 620, network 151, 0 échec. `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` **vert**. Après ajout des tests QA : `spotlessCheck`, `SwimmingEventsTest` (6), `SwimmingIntervals*`, `CyclingWithoutFtpLevelQaTest`, `IntervalsQaTest`, `UpcomingWorkoutsTest`, `SportCatalogGuardTest` verts.

### Non vérifié
- Type réel d'un événement planifié `Swim` / `OpenWaterSwim` sur le compte du porteur (fixture construite).
- CI de la PR ; essai sur le S25 (après le 084-j).
