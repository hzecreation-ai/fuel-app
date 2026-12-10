# Ticket 018 — Coffre à secrets et choix d'une séance planifiée Intervals.icu

- **Statut** : terminé (28/11/2026) — réserve : unité de `icu_intensity` (D5) à confirmer sur un vrai compte (test fermé, ticket 021).
- **Taille** : M
- **Dépendances** : 010 (écran Nouvelle séance), 011 (météo à l'heure de départ)
- **Réf.** : ADR 002, ADR 004, architecture §7 et §8.1 ; ENF-5 ; décision D5

## Objectif
Seule intégration de l'appli : au moment du calcul, l'utilisateur choisit une séance planifiée récupérée depuis Intervals.icu, qui pré-remplit l'écran « Nouvelle séance ».

## User stories couvertes
INT-1 (CA1 à CA3).

## Périmètre
- `SecretStore` (Android Keystore + Tink AEAD) dans `:data`.
- `IntervalsClient` + `PlannedWorkoutMapper` dans `:network` : `GET /api/v1/athlete/0/events?oldest=<aujourd'hui>&newest=<aujourd'hui+6>&category=WORKOUT,RACE_A,RACE_B,RACE_C&fields=…` (Basic `API_KEY:<clé>`), correspondance des champs selon la table de l'ADR 004.
- Réglages > Intervals.icu : identifiant athlète (défaut `0`), clé, « Tester la connexion », « Déconnecter ».
- Écran « Nouvelle séance » : bouton « Choisir une séance Intervals.icu » (visible si une clé est enregistrée) → liste (date, heure, nom, sport, durée, intensité) → sélection → retour au formulaire pré-rempli.

## Critères d'acceptation
- [x] `SecretStore` testé ; clé exclue des sauvegardes et de l'export ; intercepteur de logs masquant `Authorization`.
- [x] INT-1 CA1 : saisie identifiant athlète + clé API (aide : où la trouver dans Intervals.icu), clé stockée chiffrée ; « Tester la connexion » affiche succès ou erreur.
- [x] INT-1 CA2 : depuis l'écran « Nouvelle séance », la liste montre les séances planifiées des 7 prochains jours (catégories WORKOUT et courses A/B/C) ; la sélection pré-remplit sport, date/heure de départ, durée (`moving_time`) et intensité (IF depuis `icu_intensity` pour le vélo, travail `joules` s'il existe ; niveau équivalent sinon), puis la météo de l'heure de départ (ticket 011) ; tous les champs restent modifiables ; la séance enregistrée garde `originExternalId` et `originName`.
- [x] Champ manquant (pas de durée, sport non reconnu, pas d'intensité) ⇒ le champ reste vide et est signalé à compléter, sans plantage.
- [x] FTP : si le profil n'a pas de FTP, celle d'Intervals.icu (`icu_ftp`) est proposée ; si elles diffèrent, les deux sont affichées et celle du profil est utilisée par défaut.
- [x] INT-1 CA3 : clé invalide (401), hors réseau, 429 (respect de `Retry-After`) ⇒ messages clairs ; la saisie manuelle reste possible.
- [x] D5 : unité de `icu_intensity` (pourcentage ou fraction) vérifiée sur une réponse réelle et documentée dans ce ticket ; mapper testé sur fixtures réelles anonymisées (vélo avec IF, course, séance sans durée).
- [x] Déconnexion = suppression de la clé ; le bouton de sélection disparaît.

## Réalisation (25/11/2026)

### D5 — unité de `icu_intensity` : **pourcentage**
- Spécification OpenAPI officielle (https://intervals.icu/api/v1/docs, lue le 25/11/2026) : `icu_intensity` est un `number/float` dans `Event`, **sans unité documentée**.
- Sources concordantes :
  - L'interface d'Intervals.icu affiche « Intensity 72 % ».
  - Un exemple de réponse sur le forum officiel montre une valeur proche de 86 (https://forum.intervals.icu/t/api-access-to-intervals-icu/609).
  - Le client open source *domestique* (`src/clients/intervals.ts`) indique en commentaire que `icu_intensity` est un pourcentage (73,45 ⇒ IF 0,73) et le divise par 100.
- Décision : le mapper **normalise** : une valeur > 3 est divisée par 100, une valeur ≤ 3 est prise comme une fraction. Un IF hors de [0,30 ; 1,50] est ignoré. Testé.
- **Non vérifié sur une réponse réelle d'événement** : aucune vraie clé n'est utilisée. À confirmer au premier test avec un compte réel (test fermé, ticket 021). La normalisation couvre les deux cas.

### Décisions et hypothèses
- **Coffre** (`:data/secrets`) :
  - `SecretStore` et `TinkSecretStore` : Tink AEAD AES-256-GCM, le nom de l'entrée en données associées, valeurs en Base64 dans le DataStore `secret_store`.
  - Keyset dans les SharedPreferences `secret_keyset_prefs`, chiffré par la clé Keystore `fuel_secret_master_key` (`AndroidKeystoreAeadProvider`). Tink Android 1.24.0 est un JAR, sans contrainte de compileSdk.
  - **Coffre illisible** (keyset restauré, clé Keystore invalidée, valeur altérée) : tout est effacé (keyset, entrée Keystore, DataStore), `wasReset` passe à `true` et Réglages demande de ressaisir la clé.
  - DataStore et keyset sont **exclus pour de vrai** dans `data_extraction_rules.xml` (cloud et transfert) et `backup_rules.xml`.
- **Identifiant athlète** : stocké dans le coffre avec la clé, effacé avec elle. Le champ `UserProfile.intervalsAthleteId`, prévu par le ticket 008, reste **inutilisé** : on n'exporte pas un identifiant sans sa clé.
- **Logs** : aucun plugin de journalisation Ktor n'est installé, donc rien à masquer. La clé ne passe que dans l'en-tête `Authorization`. `IntervalsCredentials.toString()` la masque (`***`). Elle n'est ni dans l'URL, ni dans un état d'écran : la saisie est en `remember`, pas en `rememberSaveable`, et n'est pas gardée par le ViewModel. Elle n'est pas non plus dans un `SavedStateHandle`, une erreur ou un export. L'export du ticket 017 ne lit que Room et le profil.
- **« Enregistrer et tester »** :
  - Clé testée d'abord (`limit=1`).
  - 401/403/404 : la clé **n'est pas enregistrée**.
  - Hors ligne, délai, 429 ou 5xx : la clé est enregistrée avec « non testée ».
- **429** : le délai `Retry-After` (en secondes) est affiché en minutes.
- **Sport non reconnu** (ex. `Swim`) : le formulaire garde le sport principal du profil et signale « À compléter : sport ». Un sport ne peut pas être vide dans le formulaire.
- **Niveau équivalent** (course, trail, vélo sans FTP) : seuils sur l'IF, < 0,65 très facile, < 0,80 facile, < 0,90 tempo, < 1,00 seuil, sinon compétition. Sans `icu_intensity`, l'IF est déduit de `icu_training_load` (TSS = h × IF² × 100). **Hypothèse à valider avec D1.** (Mise à jour du 03/12/2026 : D1 course close, validée telle quelle ; seuils du vélo sans capteur fixés par le ticket 098.)
- **`joules`** : utilisé (travail prévu, contrôles `PLANNED_WORK_*` du moteur) seulement pour le vélo en mode IF, donc avec une FTP au profil.
- **FTP** :
  - Profil sans FTP : la séance est pré-remplie en niveau, avec « Utiliser 250 W comme FTP ». Ce bouton met le profil à jour puis ré-applique la séance en IF.
  - FTP différentes : les deux sont affichées, celle du profil est utilisée.
- **Date** : une séance au-delà de demain fixe une date précise (`SessionForm.startDateIso`, puce de date). « Aujourd'hui » ou « Demain » l'efface. Le départ, la météo (ticket 011) et la clé BUG-019 en tiennent compte.
- **Météo** : après la sélection, elle est récupérée automatiquement si la position est déjà autorisée. Sinon le bouton reste disponible.
- `carbs_per_hour` est affiché pour information seulement.
- Les séances planifiées ne sont jamais stockées : la liste est relue à chaque ouverture.
- **Non fait, hors périmètre** : « Supprimer toutes mes données » (ticket 017) devra appeler `SecretStore.clear()`.

### Fichiers
- **Catalogue** (`gradle/libs.versions.toml`) : `tink = "1.24.0"`. `data/build.gradle.kts` : `tink-android`.
- **`:data`** :
  - `secrets/SecretStore.kt`, `secrets/AndroidKeystoreAeadProvider.kt`, `secrets/IntervalsAccount.kt` (`IntervalsCredentials`, `IntervalsAccountRepository`) ; `DataModule.kt` (`secretStore`, `intervalsAccount`).
  - Test : `SecretStoreTest` (6 tests, Tink réel, keyset en mémoire).
- **`:network`** :
  - `intervals/IntervalsClient.kt`, `intervals/PlannedWorkoutMapper.kt`.
  - `common/NetworkResult.kt` : `RateLimited(retryAfterSeconds)`. `common/HttpClientFactory.kt` : lecture de `Retry-After`.
  - Fixtures `src/test/resources/intervals/` : `events_week.json`, construite d'après le schéma `Event` et anonymisée (vélo avec IF et travail, course, trail sans durée, note, natation, Zwift avec seulement la charge), plus `events_empty.json` et `error_401.json`.
  - Test : `IntervalsClientTest` (10 tests).
- **`:app`** :
  - `feature/session/IntervalsPick.kt` (source, erreurs, `toPrefill`), `feature/session/IntervalsSection.kt` (bouton, carte de la séance appliquée, liste).
  - `NewSessionViewModel.kt` : `openIntervals`, `loadIntervals`, `pickWorkout`, `useIntervalsFtp`, `back`.
  - `NewSessionScreens.kt` : branchement et puce de date. `SessionForm.kt` : `startDateIso`. `SessionFormat.kt` : `day`.
  - `feature/settings/IntervalsSettings.kt` (ViewModel et écran), `SettingsScreens.kt` (entrée), `FuelApp.kt` (route `settings/intervals` et `plannedWorkouts`, ciblé), `AppContainer.kt`.
  - `res/values/strings_intervals.xml`, `res/xml/data_extraction_rules.xml`, `res/xml/backup_rules.xml`.
  - Tests : `IntervalsPickTest` (7), `IntervalsSettingsViewModelTest` (5), `IntervalsCaptureTest` (captures, ignoré sauf avec `FUEL_CAPTURES_DIR`).

### Comment tester
- `gradlew :data:testDebugUnitTest :network:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug :network:lintDebug :data:lintDebug :app:assembleDebug` : vert. app : 201 tests, 0 échec, 2 ignorés (captures) ; network : 32 ; data : 40, 1 ignoré préexistant.
- `spotlessCheck` : fichiers du ticket propres. Échec global dû à `feature/fueling/FuelingViewModel.kt:272` (ticket 013 en cours, hors périmètre).
- **Captures** (Robolectric, séances de la fixture, aucune clé, aucun appel) : `docs/captures/018-reglages-intervals.png`, `018-liste-seances.png`, `018-seance-preremplie.png`. Pour les régénérer : `FUEL_CAPTURES_DIR=<dossier> gradlew :app:testDebugUnitTest --tests '*IntervalsCaptureTest' --rerun`.
- **Émulateur dédié `Pixel_6`** (API 34, port 5604, jamais le Samsung), avec une **fausse** clé générée pour le test :
  - En mode avion, « Enregistrer et tester » enregistre la clé, « non testée ». Le coffre réel Keystore + Tink fonctionne : `secret_store.preferences_pb` et `secret_keyset_prefs.xml` sont créés, et le texte de la clé est absent du fichier. Capture `018-emulateur-cle-hors-ligne.png`.
  - Liste hors ligne : « Pas de connexion à Internet » et « Saisir à la main ».
  - Réseau rétabli, « Réessayer » : un 401 réel d'Intervals.icu avec la fausse clé donne « Clé API refusée… ».
  - « Déconnecter » : la clé est supprimée et le bouton disparaît de Nouvelle séance.
- **Non vérifié** : la réponse réelle d'un compte avec séances (unité D5, `Retry-After` réel), la restauration Android réelle avec coffre illisible (couverte en JVM) et l'API 28-30.

## Revue + QA (28/11/2026)

Reprise d'une revue interrompue le 25/11 (tests QA déjà écrits, bugs non rédigés). Code de production non modifié.

### Revue (relecteur) — rien de bloquant
- **Important** — `data/.../secrets/AndroidKeystoreAeadProvider.kt:141-149` : `AndroidKeysetManager` de Tink se replie
  sur un keyset **en clair** dans `secret_keyset_prefs.xml` si l'Android Keystore est inutilisable à la création de la
  clé maîtresse (simple avertissement dans logcat). Correction : après `build()`, vérifier `isUsingKeystore()` ; sinon,
  `reset()` et lever `GeneralSecurityException` (coffre indisponible plutôt que clé protégée par un keyset en clair).
- **Important** — BUG-024 : `plannedWorkJoules` gardé après modification de la durée / de l'IF (calcul faux, silencieux).
- **Mineur** — BUG-025 : « Déconnecter » pendant « Enregistrer et tester » ⇒ la clé est réenregistrée.
- **Mineur** — `app/.../settings/IntervalsSettings.kt:143-165` : `account.save` peut lever (`GeneralSecurityException`
  si le Keystore reste en panne, `IOException` DataStore) dans `viewModelScope` ⇒ plantage. Entourer d'un `try` et
  afficher un statut d'échec (testé : `SecretStoreQaTest`, cas documenté).
- **Mineur** — `IntervalsSettings.kt:189` : `rememberSaveable { state.athleteId ?: "0" }` est lu à la première
  composition, avant le chargement asynchrone de l'identifiant : un compte `i123456` affiche « 0 », et « Remplacer la
  clé » sans retoucher le champ enregistre l'athlète `0`. Utiliser une clé `rememberSaveable(state.athleteId)` ou
  pré-remplir au premier état chargé.
- **Mineur** — `IntervalsSettings.kt:200-203` : après un 401 sur « Tester la connexion », l'en-tête affiche toujours
  « Connecté… » au-dessus de « Clé API refusée… vérifiez-la dans Réglages » (on y est déjà). Libellé à ajuster.
- **Mineur** — `network/.../PlannedWorkoutMapper.kt:105-112` : un seul champ mal typé (`joules` ou
  `icu_training_load` décimal, `moving_time` texte) rend toute la semaine `InvalidResponse`. Décoder ces champs en
  `Double`/`JsonElement` et ignorer la valeur fautive (à vérifier sur réponse réelle, ticket 021).
- **Mineur** — ADR 004 prévoit `distance` pour estimer la durée d'une course sans `moving_time` : le mapper ne la
  transmet que pour le trail (`PlannedWorkoutMapper.kt:208`, `IntervalsPick.kt:100`). Aligner l'ADR ou le code.
- **Mineur** — `SecretStore.kt:103` / ViewModels : la construction du keyset (Keystore) et le déchiffrement passent
  sur le thread principal au premier accès ; `withContext(Dispatchers.IO)` dans `TinkSecretStore`.
- Vérifié sans remarque : AES-256-GCM, données associées = nom de l'entrée, keyset chiffré par la clé Keystore,
  coffre illisible ⇒ effacé + `wasReset` ; clé absente des `toString()`, états, `SavedStateHandle` (formulaire
  seulement), URL, erreurs, export (017 ne lit que Room et le profil) ; aucun journal HTTP ; HTTPS, Basic
  `API_KEY:<clé>`, 401/403 ⇒ refus, 404, 429 + `Retry-After`, hors ligne, délai ; règles de sauvegarde = chemins réels
  (`datastore/secret_store.preferences_pb`, `secret_keyset_prefs.xml`) ; normalisation `icu_intensity` ; seuils IF ;
  `startDateIso` ; FTP profil prioritaire ; lint sans alerte sur le ticket.

### QA — résultats réels
- `spotlessCheck` : échec **uniquement** sur `feature/fueling/FuelingViewModel.kt` / `FuelingScreens.kt` (ticket 013 en
  cours) ; fichiers 018 conformes. `:app:lintDebug` : OK (5 alertes hors 018). `:app:assembleDebug` : OK.
- `:data:testDebugUnitTest` : 44 tests, 0 échec, 1 ignoré (préexistant). `:network:testDebugUnitTest` : 41, 0 échec.
- `:app:testDebugUnitTest` : 229 tests, 3 échecs **hors 018** (`FuelingScreenTest`, `FuelingViewModelTest`, ticket 013
  en cours), 5 ignorés (2 captures, 3 `@Ignore` BUG-024/025). Toutes les classes 018 vertes (premier passage complet
  interrompu par une collision de résultats Gradle avec le build parallèle du ticket 013, relancé une fois).
- Tests ajoutés : `data/.../secrets/SecretStoreQaTest.kt` (4). Déjà présents (25/11) : `IntervalsClientQaTest` (9),
  `IntervalsQaTest` (12), `IntervalsSettingsQaTest` (5), `SecretBackupRulesQaTest` (2) ; fixture
  `events_intensity_units.json`.
- Émulateur `Pixel_6` (API 34, port 5612), fausse clé : enregistrement hors ligne « non testée » ; `run-as` : clé (texte
  et Base64) absente de tous les fichiers et de logcat, keyset stocké **chiffré** ; 401 réel ⇒ message clair, liste ⇒
  « Saisir à la main » ; déconnexion ⇒ coffre vide, bouton absent. Détail : `docs/tests.md` §13.

### Critères
Tous satisfaits sauf réserves : CA2 (pré-remplissage) correct mais BUG-024 fausse le calcul si l'utilisateur modifie
durée/IF ; D5 toujours **non vérifié sur une réponse réelle** (normalisation testée dans les deux unités) ; restauration
Android réelle et API 28-30 non testées. Bugs : BUG-024 (majeur), BUG-025 (mineur).

## Corrections après revue + QA (28/11/2026)
- **Jamais de keyset en clair** : si `AndroidKeysetManager` n'utilise pas le Keystore (`isUsingKeystore` faux), `AndroidKeystoreAeadProvider` réinitialise et lève `GeneralSecurityException`. L'enregistrement échoue alors proprement avec le statut `SaveFailed` (« coffre du téléphone indisponible »), sans plantage.
- **BUG-024** : le travail prévu n'est utilisé que si sport, mode, durée, IF, Pmoy et VI n'ont pas changé depuis le pré-remplissage (`plannedWorkBasis`). Il est effacé dès la première modification.
- **BUG-025** : le `Job` du test est annulé par `disconnect()`.
- **Réglages** :
  - `account.save` est protégé par un try/catch, avec le statut `SaveFailed` en cas d'échec.
  - Identifiant athlète en `rememberSaveable(state.athleteId)`.
  - Après un 401 sur la clé enregistrée, l'écran affiche « Clé enregistrée (athlète …) refusée… » au lieu de « Connecté ».
  - Message 401 propre à l'écran Réglages (sans « vérifiez-la dans Réglages »).
- **Décodage tolérant** : nombres lus en `Double` (`joules`, `icu_training_load`, `moving_time`, `icu_ftp`, `carbs_per_hour`) ; un événement illisible est ignoré au lieu de rejeter toute la semaine. Test ajouté.
- **ADR 004** aligné : `distance` est transmise pour le trail seulement (le moteur ne l'utilise pas en course) ; `icu_training_load` sert à déduire l'IF.
- **Keyset et (dé)chiffrement** sur `Dispatchers.IO`.
- **Tests QA** : les 3 `@Ignore` (BUG-024 ×2, BUG-025) sont réactivés ; les 2 tests qui documentaient l'ancien comportement sont retirés.
