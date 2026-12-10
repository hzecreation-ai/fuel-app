# Ticket 091 — Découper le ViewModel « Nouvelle séance »

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — issu de la revue de conception (02/12/2026)
- **Taille** : M
- **Priorité** : 3
- **Dépendances** : 087 conseillé avant

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §2 points 3 et 4, recommandation 8.
`NewSessionViewModel` : 854 lignes, 12 paramètres de constructeur (dont 6 facultatifs nullables pour les tests), 4 responsabilités (formulaire, météo, liste Intervals.icu, enregistrement / modification / suppression). `save` (l. 546-598) contient un vrai cas d'usage (remise à zéro de l'échéancier, séance supprimée ou démarrée entre-temps, recréation).

## Critères d'acceptation
- [x] CA1 : météo et liste Intervals.icu extraites dans des contrôleurs dédiés, testés seuls.
- [x] CA2 : l'enregistrement devient un cas d'usage pur (par exemple `SaveSessionCalculation`), testé seul.
- [x] CA3 : plus de dépendances nullables « pour les tests » dans le constructeur.
- [x] CA4 : aucun changement visible ; tests existants verts sans changement de comportement.

## Réalisation (developpeur, 03/12/2026)

Branche `feature/091-decouper-nouvelle-seance`, partie de `origin/develop` (07a76f6).

### Chiffres de la revue revérifiés
Sur `origin/develop` (07a76f6), après 096, 097 et 083 : toujours **854 lignes** et **12 paramètres**. Les tickets 096 et 083 n'ont changé que des lignes (travail prévu des blocs, catalogue des sports), pas la taille ; `save` est toujours aux lignes 546-598. Nullables : 7 (`prefill`, `weatherProvider`, `locationProvider`, `upcomingWorkouts`, `intervalsWorkout`, `editSessionId`, `precalculator`). Seuls 4 sont des dépendances « pour les tests » (`weatherProvider`, `locationProvider`, `upcomingWorkouts`, `precalculator`) : l'appli les passe toujours, sauf la route de modification qui omettait la liste Intervals.icu et le pré-calcul. Les 3 autres sont le point d'entrée du parcours (modèle, séance de l'accueil, séance à modifier), lus depuis la navigation : ils restent nullables.

### Fait
Tous les fichiers sont dans `app/src/main/kotlin/app/fuel/feature/session/` (le package `domain` est l'affaire du 094).
- **`NewSessionUiState.kt`** (nouveau) : `SessionStep`, `SavedSessionRecord`, `SaveStatus`, `EditUnavailable`, `SessionEditUi`, `NewSessionUiState` déplacés tels quels (même package, aucun import à changer ailleurs). Seule la KDoc de `weatherAvailable` change (voir hypothèses).
- **CA1 — `SessionWeatherController.kt`** (nouveau) : toute la météo du parcours (récupération, horizon avant position, prévision appliquée seulement si rien n'a changé, relance après une pause de saisie, une tentative par fenêtre, rien sur le résultat). Code repris à l'identique ; il agit sur l'état du parcours (`MutableStateFlow<NewSessionUiState>`) pour garder les mises à jour atomiques (formulaire + météo dans la même mise à jour, BUG-020), dans la portée du ViewModel. Méthodes : `fetch` (bouton), `startFetch` (aussi pendant « Calculer »), `awaitIdle`, `refreshOutdated`, `cancelRefresh`, `needsRefresh`, `onPermissionDenied`, `dismissMessage`, `hasPermission`, `attributionUrl`.
- **CA1 — `IntervalsListController.kt`** (nouveau) : la liste « Choisir une séance Intervals.icu » (`upcoming` calculé comme sur l'accueil, disponibilité selon la connexion, ouvrir / réessayer / fermer). Le choix d'une séance (pré-remplissage, puis météo) reste au ViewModel qui l'orchestre. En modification d'une séance enregistrée, le ViewModel ne crée pas ce contrôleur : pas de liste, comme avant.
- **CA2 — `SaveSessionCalculation.kt`** (nouveau) : cas d'usage `suspend operator fun invoke(calculation, startAtMillis, weatherSource, origin, existing, editing, resetConfirmed): Outcome`, sans état d'écran. Résultats : `Saved(record, scheduleReset)`, `ScheduleResetToConfirm`, `Unavailable(reason)`. Mêmes règles qu'avant (création, mise à jour sur la même ligne, confirmation avant d'effacer les horaires, supprimée entre-temps : recréée dans « Nouvelle séance » ou signalée en modification, démarrée entre-temps : lecture seule). Le ViewModel traduit le résultat en état, puis sauvegarde l'état comme avant.
- **CA3 — `NewSessionViewModel.kt`** : 854 → 592 lignes, 12 → 11 paramètres. `weatherProvider`, `locationProvider`, `upcomingWorkouts` et `precalculator` sont **obligatoires et non nullables**. `calculator` n'est plus un paramètre (personne ne le passait) : instance interne, comme `SaveSessionCalculation`. `clock` garde sa valeur par défaut : son câblage depuis `AppContainer` est l'objet du ticket 100. Formulaire, calcul, retour, suppression et restauration après la mort du processus ne changent pas.
- **`FuelApp.kt`** : 2 lignes ajoutées à la fabrique de la route de modification (`upcomingWorkouts`, `precalculator`), désormais obligatoires. Rien d'autre (le 092 réorganise ce fichier).

### Tests
- Nouveaux :
  - `SessionWeatherControllerTest` (10 tests, JVM pur, temps virtuel) : prévision sur toute la fenêtre, permission refusée sans lecture de position, heure de départ manquante, horizon vérifié avant la position, échecs (position, réseau), pas de récupération pendant le calcul mais démarrage possible par le calcul, départ ou durée modifiés pendant la récupération, prévision arrivée sur le résultat, relance après 1,5 s une seule fois par fenêtre, relance annulée, météo manuelle jamais écrasée.
  - `IntervalsListControllerTest` (5 tests, JVM pur) : disponibilité selon la connexion, ouverture avec au plus une requête par minute et « Réessayer » forcé, fermeture qui garde le reste, rien pendant le calcul, liste avec les séances déjà enregistrées.
  - `SaveSessionCalculationTest` (8 tests, Room en mémoire) : création, mise à jour sans doublon, départ seul déplacé (horaires gardés), besoins changés avec horaires (confirmation sans rien écrire, puis effacement des horaires et plan gardé), besoins changés sans horaires, supprimée entre-temps (recréée / signalée en modification), démarrée entre-temps (lecture seule, rien écrit).
- Aide commune `app/src/test/kotlin/app/fuel/testing/NewSessionTestDoubles.kt` : `newSessionViewModel(...)` (mêmes noms de paramètres que le constructeur) avec des doubles par défaut pour ce qu'un test ne fournit pas : `UnusedWeatherProvider`, `NoLocationPermission` (position jamais autorisée : la météo ne part jamais seule), `DisconnectedIntervals` (aucun compte : liste non proposée), pré-calcul vide. Comportement identique à l'ancien « dépendance absente ».

### Tests modifiés ou retirés (CA4)
- 28 fichiers de test qui construisaient `NewSessionViewModel(...)` appellent `newSessionViewModel(...)` (mêmes arguments, un import en plus). Aucune assertion changée.
- `CalculatingQaTest`, `UpcomingQaTest`, `IntervalsDirectResultTest` : leurs aides passaient `null` pour « sans météo » / « sans position » ; elles passent maintenant `UnusedWeatherProvider` / `NoLocationPermission` (même comportement : pas de permission, donc pas de météo).
- `WeatherFetchTest` « without providers the weather button is not offered » : **retiré**. Il testait un ViewModel construit sans fournisseur météo ni localisation, cas qui n'existe pas dans l'appli (les deux routes les passent toujours) et que CA3 rend impossible. La présence du bouton reste couverte par les autres tests de `WeatherFetchTest`.

### Hypothèses
- `weatherAvailable` reste dans `NewSessionUiState` : le ViewModel le met toujours à `true` (c'était déjà le cas dans l'appli). Valeur par défaut `false` gardée pour les tests d'écran qui construisent l'état à la main (`SessionFormCaptureTest`, `SessionFormJScreenTest`…). Le retirer toucherait l'écran et ces tests, hors périmètre.
- `weatherAttributionUrl` passe de `String?` à `String` (le fournisseur est toujours là) ; l'écran acceptait déjà `String?`.
- Route de modification : `container.upcomingWorkouts` et `container.sessionPrecalculator` sont maintenant demandés au conteneur (instances paresseuses déjà créées par l'accueil), mais non utilisés en modification.
- Les contrôleurs partagent l'état du parcours plutôt que d'avoir chacun le leur, pour garder les mises à jour atomiques dont dépendent BUG-020, BUG-046 et BUG-054.

### Build (03/12/2026)
`spotlessCheck`, `:app:lintDebug`, `:data`, `:engine`, `:network` et `:app:assembleDebug` verts. `:app:testDebugUnitTest` : 2014 tests, **1 échec sans lien avec le ticket** : `OfflineJourneyTest` (`waitForText(upcoming_offline_empty)`, l. 210). Il passait sur cette branche à 12:57, échoue à chaque essai depuis 13:05, et **échoue de la même façon sur `develop` (07a76f6) sans ce ticket**. Le test utilise `TestClocks.noonToday()` (midi du jour réel) avec un `UpcomingWorkoutsRepository` à l'heure système : piste probable, une dépendance à l'heure réelle (après 13:00), à rattacher au ticket 100 (horloge commune) ou à une fiche de bug. Non corrigé ici (hors périmètre).

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.session.*" --tests "app.fuel.feature.home.*" --tests "app.fuel.OfflineJourneyTest"` (nouveaux tests : `SessionWeatherControllerTest`, `IntervalsListControllerTest`, `SaveSessionCalculationTest`).
- Sur le téléphone, aucun changement attendu. Contrôle rapide : nouvelle séance avec « Récupérer la météo », changement d'heure puis attente (la météo se met à jour), « Calculer », « Enregistrer », modifier la durée d'une séance qui a des horaires (confirmation), « Choisir une séance Intervals.icu », séance de l'accueil ouverte sur le résultat, « Modifier la séance » puis « Supprimer la séance ».

## Revue + QA (03/12/2026)

**Verdict : accepté.** Aucun bug ouvert.

- CA1 : contrôleurs météo et liste Intervals.icu testés seuls (10 + 5 tests). Code météo identique à l'ancien, aux gardes `null` près.
- CA2 : `SaveSessionCalculation` sans état d'écran, 8 tests (Room en mémoire) ; traduction en état identique à l'ancien code dans tous les chemins (création, mise à jour, confirmation, supprimée ou démarrée entre-temps, remise à zéro de l'échéancier).
- CA3 : `weatherProvider`, `locationProvider`, `upcomingWorkouts`, `precalculator` obligatoires ; `calculator` interne. Les 3 nullables restants sont le point d'entrée du parcours : d'accord.
- CA4 : aucun changement visible dans l'appli. Seule différence de comportement, invisible : en modification, la liste Intervals.icu n'est plus créée même si une source est passée (l'appli ne la passait pas avant) ; couvert par un test.
- État partagé entre ViewModel et contrôleurs : bon choix (atomicité BUG-020 / BUG-054, écritures par `update` sur le fil principal). Voir `docs/tests.md` §90.1.
- Test retiré de `WeatherFetchTest` : justification juste ; remplacé par un test du câblage réel (`NewSessionSplitQaTest`).
- `weatherAvailable` gardé : acceptable, nettoyage possible plus tard.
- `NewSessionTestDoubles` : doubles équivalents à l'ancien « dépendance absente ».

Ajout QA : `NewSessionSplitQaTest` (3 tests, dont un vérifié par mutation). Détail : `docs/tests.md` §90.

Build : `spotlessCheck`, `:app:lintDebug`, `:data`, `:engine`, `:network`, `:app:assembleDebug` verts ; `:app:testDebugUnitTest` 2 017 tests, 1 échec `OfflineJourneyTest` (connu, dépend de l'heure réelle l'après-midi, confié par ailleurs, sans lien avec ce ticket).

À vérifier sur le téléphone : le contrôle rapide de « Comment tester ».
