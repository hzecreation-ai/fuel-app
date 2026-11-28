# Ticket 009 — Onboarding, avertissement santé, profil et réglages

- **Statut** : terminé (25/11/2026, après corrections de revue et QA)
- **Taille** : M
- **Dépendances** : 008
- **Réf.** : architecture §7 ; ENF-6, ENF-10, ENF-11

## User stories couvertes
INF-1, PRO-1, PRO-2 (réglage), PRO-4.

## Critères d'acceptation
- [x] INF-1 CA1 : au premier lancement, avertissement santé en texte original (estimations générales, pas d'avis médical ; pathologies, grossesse, mineurs) ; acceptation obligatoire pour continuer ; version acceptée enregistrée.
- [x] INF-1 CA2 : avertissement consultable dans « À propos ».
- [x] PRO-1 CA1 : le parcours demande au minimum le sport principal ; FTP facultative sauf pour le vélo avec puissance.
- [x] PRO-1 CA2 : FTP 50–600 W, poids 30–200 kg ; une valeur hors bornes affiche une erreur et n'est pas enregistrée.
- [x] PRO-1 CA3 : profil de transpiration léger / moyen / fort, « moyen » par défaut.
- [x] PRO-1 CA4 : tout est modifiable dans Réglages et persiste.
- [x] PRO-2 CA1 : ratio maltodextrine:fructose réglable (défaut 1:0,8 ; bornes 1:0 à 1:1).
- [x] PRO-4 CA1 : unités métriques partout.
- [~] Libellés TalkBack, cibles ≥ 48 dp, mode sombre.

## Réalisation (developpeur, 25/11/2026)

### Ce qui a été fait
- **DI** : `AppContainer.data = DataModule(appContext)` (lazy, une seule instance, créée par `FuelApplication`).
- **Aiguillage** (`ui/FuelApp.kt`) : `FuelApp()` lit le profil (`AppViewModel`, `AppGate` LOADING / ONBOARDING / READY). Accueil tant que l'avertissement de la version courante n'est pas accepté **ou** que le sport principal manque ; sinon `MainScaffold()` (les 4 onglets d'origine). Rien n'est affiché pendant la lecture du profil (pas de flash). `reschedule("APP_OPEN")` dans `MainActivity` et l'accès au PoC des rappels en DEBUG (Réglages) sont conservés.
- **Accueil** (`feature/onboarding/`) en 3 étapes : 1) avertissement santé, case à cocher obligatoire, puis « Accepter et continuer », qui enregistre `disclaimerAcceptedVersion = HealthDisclaimer.CURRENT_VERSION` ; 2) sport principal (obligatoire) et autres sports ; 3) FTP, poids (facultatifs) et transpiration (« Moyenne » par défaut). Le profil est enregistré en une fois à « Terminer ». Si seule une nouvelle version de l'avertissement est à accepter, seule l'étape 1 est montrée.
- **Avertissement** : texte original, 6 paragraphes (`strings_onboarding.xml`, `disclaimer_*`) qui couvrent R5 : estimations, pas un avis médical, pathologies (diabète, reins, cœur/tension), grossesse/allaitement, troubles alimentaires, adultes seulement, risque d'hyponatrémie, tester à l'entraînement. Il est aussi affiché dans Réglages > À propos (INF-1 CA2).
- **Réglages** (`feature/settings/`) : liste Profil sportif, Unités (information : métriques), À propos. L'écran **Profil sportif** reprend tous les champs de l'accueil, plus le ratio des gels maison (curseur de 1:0 à 1:1, pas de 0,05, défaut 1:0,80), avec un bouton « Enregistrer » et un message « Profil enregistré ».
- **Formulaire partagé** (`feature/profile/`) : `ProfileForm` (validation pure : FTP entier 50–600, poids 30–200 kg avec virgule ou point, arrondi à 0,1 ; champ vide = non renseigné ; une valeur hors bornes affiche l'erreur en direct et désactive « Terminer » / « Enregistrer » : rien n'est enregistré) et les composables `ProfileFormFields`.
- **Accessibilité** : chaque ligne radio / case fait au moins 56 dp, est cliquable en entier et porte le rôle `RadioButton` / `Checkbox` (TalkBack lit le libellé et l'état). Titres marqués `heading`. Boutons d'au moins 48 dp. Le curseur annonce « Ratio 1:0,80 ». Le bouton retour a un libellé. Thème clair/sombre existant.
- **Tests** (JUnit 4, Robolectric sdk 36) : `ProfileFormTest` (8), `OnboardingViewModelTest` (5), `ProfileViewModelTest` (2), `OnboardingScreenTest` (3, Compose) et `FuelAppTest` (3 : avertissement au premier lancement, onglets, Réglages > À propos > retour). DataStore en mémoire pour les tests (`testing/TestDoubles.kt`). Le test instrumenté `MainActivitySmokeTest` pré-remplit un profil complet avant le lancement.

### Résultats
- `:app:testDebugUnitTest` : 49 tests, 0 échec (dont les 28 du PoC des rappels, inchangés, et l'ancien test des onglets réécrit sur `MainScaffold`).
- `:data:testDebugUnitTest` : 30 tests, 0 échec, 1 ignoré (Windows).
- `:app:lintDebug` : 0 erreur, 3 avertissements attendus (`GradleDependency`, `OldTargetApi`, `PluralsCandidate` dans `strings_reminders.xml` du ticket 002).
- `spotlessCheck` propre ; `:app:assembleDebug` OK.
- `:app:connectedDebugAndroidTest` sur l'émulateur `Medium_Phone_API_36.1` : OK.
- **Parcours vérifié sur l'émulateur** (API 36) : avertissement → sport → précisions → erreur FTP 700 → correction → onglets ; Réglages > Profil en mode sombre, valeurs conservées. Captures dans `docs/captures/` : `009-onboarding-avertissement.png`, `009-onboarding-sport.png`, `009-onboarding-details.png`, `009-onboarding-erreur-ftp.png`, `009-profil-sombre.png`, `009-profil-sombre-ratio.png`.

### Hypothèses (le porteur n'a pas pu être consulté)
1. **FTP toujours facultative à l'accueil** : on ne sait pas encore si l'utilisateur roulera avec un capteur de puissance. Le ticket 010 devra la demander (ou renvoyer au profil) lors d'un calcul vélo « avec puissance » sans FTP.
2. **Pas d'étapes « autorisation des notifications » ni « guide rappels/batterie »** dans l'accueil (architecture §7) : hors critères du ticket 009. À faire au ticket 015, au moment où les rappels servent.
3. **L'intervalle des rappels** (`reminderIntervalMin`) n'est pas exposé ici : il appartient à RAV-4 / l'échéancier (ticket 014).
4. **Une nouvelle version de l'avertissement** (incrémenter `HealthDisclaimer.CURRENT_VERSION`) redemande seulement l'acceptation au lancement suivant.
5. **Écran Profil à enregistrement explicite** (bouton) plutôt qu'automatique : une valeur invalide n'est jamais écrite, même en cours de saisie.
6. Libellés « Légère / Moyenne / Forte » (transpiration, au féminin), avec une phrase d'aide pour se situer.
7. Package `feature/profile/` ajouté pour le formulaire partagé par l'accueil et les Réglages (l'architecture §4 ne prévoit que `onboarding` et `settings`).

### Limites, points à vérifier
- **TalkBack et contraste** : pensés dans le code (rôles, titres, libellés, 48 dp) mais **non vérifiés** avec TalkBack ni Accessibility Scanner (ticket 020, qa). Critère marqué [~].
- **Mort du processus pendant l'accueil** : l'étape et la saisie en cours ne sont pas sauvegardées (`SavedStateHandle` non utilisé) ; on reprend à l'étape 2 avec un formulaire vide si l'avertissement était déjà accepté. Acceptable au MVP.
- **Ticket 017** (« Supprimer toutes mes données ») : après l'effacement du profil, l'aiguillage revient à l'accueil, mais l'`OnboardingViewModel` de l'activité peut garder l'ancienne saisie. Recréer l'activité après la suppression.
- **Sur l'émulateur**, un premier appui sur « Terminer » juste après la fermeture du clavier n'a pas été pris en compte (le second, si). C'est probablement dû au timing de l'animation du clavier avec `adb input` : **à vérifier à la main par la qa**.
- Émulateur API 28 non testé.

### Comment tester
```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :app:testDebugUnitTest :data:testDebugUnitTest :app:lintDebug :app:assembleDebug spotlessCheck
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest   # émulateur seulement
```
À la main : `adb -s emulator-5554 shell pm clear app.fuel`, ouvrir l'appli. Vérifier : bouton grisé tant que la case n'est pas cochée ; sport obligatoire ; FTP 700 → erreur et « Terminer » grisé ; puis Réglages > Profil sportif (valeurs conservées après fermeture et réouverture) ; Réglages > À propos (avertissement) ; mode sombre (`adb shell cmd uimode night yes`).

### Fichiers
- `app/build.gradle.kts` : dépendances de test seulement.
- `AppContainer.kt`, `ui/FuelApp.kt` : modifiés.
- `feature/onboarding/` : `HealthDisclaimer.kt`, `OnboardingViewModel.kt`, `OnboardingScreen.kt`.
- `feature/settings/` : `ProfileViewModel.kt`, `SettingsScreens.kt`.
- `feature/profile/` : `ProfileForm.kt`, `ProfileFormFields.kt`.
- Ressources : `res/values/strings_onboarding.xml`, `res/values/strings_settings.xml`, `res/drawable/ic_arrow_back.xml`.
- Tests : `test/.../feature/**`, `test/.../testing/TestDoubles.kt`, `test/.../ui/FuelAppTest.kt`, `androidTest/.../MainActivitySmokeTest.kt`.
- Aucun changement dans `data/` ni `engine/`.

## QA (25/11/2026)

### Commandes (résultats réels)
| Commande | Résultat |
|---|---|
| `spotlessCheck` | 1er passage **KO** : `engine/src/test/.../HydrationCalculatorQaTest.kt:183` ligne > 120 (fichier de la QA du ticket 005 en cours, hors 009) ; 2e passage après sa correction : **OK** |
| `:app:lintDebug` | 0 erreur, 3 avertissements (`GradleDependency`, `OldTargetApi`, `PluralsCandidate`), comme annoncé |
| `:app:testDebugUnitTest` | 49/49 avant QA ; **59/59** avec les 10 tests QA ajoutés |
| `:data:testDebugUnitTest` | 30 tests, 0 échec, 1 ignoré (Windows) |
| `:app:assembleDebug` | OK |
| `:app:connectedDebugAndroidTest` | **1/1** sur `Medium_Phone_API_36.1` (API 36) et **1/1** sur `QA_API_28` (API 28) |

Tests ajoutés (pas de code de production) : `test/.../feature/profile/ProfileFormQaTest.kt` (7 : P-U01–P-U07) et
`test/.../feature/onboarding/OnboardingQaTest.kt` (3 : O-U01–O-U03). Détail : `docs/tests.md` § 6.

### Parcours manuel (adb, émulateurs uniquement)
API 36 (clair puis sombre) et API 28 (clair puis sombre), installation fraîche : voir `docs/tests.md` § 6.2 (A-M01 à
A-M11). Tous conformes sauf A-M07 (BUG-004) et A-M11 (BUG-005). Démarrage à froid avec profil : `TotalTime` 607 ms
(API 36). Captures : `docs/captures/qa-009-*.png` (avertissement API 36 / API 28 / sombre, FTP 700 / « abc » /
« 210,5 », détails valides, Terminer sous le clavier, profil poids invalide, profil enregistré, profil sombre après
relance API 36 et API 28).

### Point « premier appui sur Terminer ignoré »
Reproduit seulement quand l'appui est envoyé **pendant** la fermeture du clavier : l'appui atteint alors le clavier
(touche ⇥ « Suivant » à cet endroit), qui déplace le focus sur « Poids » et se rouvre. Clavier fermé et 1 s d'attente,
le premier appui fonctionne à chaque essai (API 36 ×2, API 28 ×1). **Conclusion : pas un défaut de l'appli** ; la
cause de fond est que la barre « Retour / Terminer » est sous le clavier → BUG-005.

### Critères d'acceptation
| Critère | Statut | Preuve |
|---|---|---|
| INF-1 CA1 avertissement, acceptation obligatoire, version enregistrée | ✅ | A-M01/A-M02, `OnboardingViewModelTest`, relance sans avertissement (A-M06, O-U02) ; texte couvre estimations, avis médical, pathologies, grossesse, mineurs |
| INF-1 CA2 consultable dans « À propos » | ✅ | A-M09, `FuelAppTest` |
| PRO-1 CA1 sport principal obligatoire, FTP facultative | ✅ | A-M03, P-U04 (FTP toujours facultative : hypothèse 1, à reprendre au ticket 010) |
| PRO-1 CA2 bornes, erreur, rien d'enregistré | ✅ | A-M04, A-M08, P-U01–P-U03, O-U01, O-U03 |
| PRO-1 CA3 léger / moyen / fort, moyen par défaut | ✅ | captures, P-U05 |
| PRO-1 CA4 modifiable dans Réglages et persistant | ✅ | A-M08 (après `force-stop`, API 36 et 28), O-U03 |
| PRO-2 CA1 ratio 1:0,8 par défaut, 1:0 à 1:1 | ✅ | A-M08 (curseur → 1:0,50 conservé), P-U05/P-U06 (CA2 : ticket 013) |
| PRO-4 CA1 unités métriques | ✅ | Réglages > Unités, libellés W / kg |
| TalkBack, cibles ≥ 48 dp, mode sombre | [~] | mode sombre ✅ (A-M10, API 36 et 28) ; rôles/libellés présents dans le code ; TalkBack et Accessibility Scanner **non vérifiés** (ticket 020) |

### Bugs
- `BUG-004-accueil-retour-systeme-quitte-l-appli.md` (mineur) : retour système à l'étape 3 quitte l'appli, saisie perdue.
- `BUG-005-accueil-terminer-cache-par-le-clavier.md` (mineur) : « Terminer » caché par le clavier, `ImeAction.Next` sur le dernier champ.

Remarques sans bug : « 210,5 » dans la FTP affiche « Saisissez un nombre. » (un message « nombre entier » serait plus
clair) ; quitter l'écran Profil sans « Enregistrer » abandonne les modifications sans prévenir (hypothèse 5).

**Avis QA** : critères du ticket satisfaits (accessibilité [~] renvoyée au ticket 020) ; deux bugs mineurs à corriger
de préférence avant la fin du MVP, non bloquants pour clore le 009.

## Corrections après revue et QA (developpeur, 25/11/2026)
1. **BUG-005** (corrigé) : la barre « Retour / Terminer » reste au-dessus du clavier (`WindowInsets.navigationBars.union(WindowInsets.ime)`). `NumberField` prend un paramètre `imeAction` : la FTP est en `Next`, le poids en `Done` avec `KeyboardActions(onDone = clearFocus)`.
2. **BUG-004** (corrigé) : `BackHandler` sur l'étape 3, qui ramène à l'étape 2. Écart volontaire : il est activé à `DETAILS` seulement, pas « ≠ DISCLAIMER », car à l'étape 2 il bloquerait le retour sans effet. Test Compose ajouté.
3. **Saisie** : FTP `^-?\d+$` avec le message « Saisissez un nombre entier. » (nouvelle chaîne `profile_error_integer`). Poids `^-?\d+([.,]\d+)?$`, donc « 1e2 » est refusé ; bornes vérifiées sur la valeur saisie, **avant** l'arrondi à 0,1 kg. Le signe moins est accepté par l'expression pour que « -70 » soit signalé « hors bornes » (cas QA). Une FTP trop longue pour un `Int` reste « pas un nombre » (cas QA P-U01).
4. **Bornes** dérivées du moteur : `EngineParameters.DEFAULT.cycling.min/maxFtpWatts` et `.hydration.min/maxBodyMassKg`. Un test d'égalité (50–600, 30–200) protège les textes d'aide qui citent ces valeurs.
5. **Compteur** « Étape x sur 3 » masqué quand seule une nouvelle version de l'avertissement est demandée (`OnboardingUiState.disclaimerOnly`).
6. **« Profil enregistré »** : l'événement est consommé (`onSavedMessageShown()`) avant d'afficher le message, donc pas de réaffichage après une rotation.
7. **Écran de démarrage** : `core-splashscreen` 1.2.0 ajouté au catalogue (compatible compileSdk 36 : `checkDebugAarMetadata` passe). `installSplashScreen().setKeepOnScreenCondition { gate == LOADING }` dans `MainActivity`, qui fournit maintenant l'`AppViewModel` à `FuelApp(appViewModel)`. Thème `Theme.Fuel.Starting` (fond couleur primaire, goutte blanche) sur `MainActivity`, puis `Theme.Fuel`. Aiguillage sans état extrait dans `FuelRoot(gate, onboarding)`.
8. **Changement de sport principal** : l'ancien principal passe dans les autres sports. Test ajouté.
9. **Profil** : `imePadding()` retiré de `SubScreen`. Vérifié sur l'émulateur : le champ poids reste visible au-dessus du clavier.
10. **Modifications non enregistrées** : j'ai choisi un **dialogue de confirmation** plutôt que l'enregistrement automatique, pour qu'une valeur invalide ne soit jamais écrite en douce. Il propose « Enregistrer » (seulement si le formulaire est valide), « Quitter sans enregistrer » et « Annuler », sur la flèche et sur le retour système (`ProfileUiState.hasUnsavedChanges`). **Limite** : changer d'onglet par la barre du bas ne le déclenche pas, et la saisie en cours est perdue dans ce cas.
11. **Tests** ajoutés :
    - `OnboardingFlowTest` (4) : retour système, parcours complet jusqu'aux onglets, état LOADING, compteur masqué.
    - `ProfileScreenTest` (2) : dialogue de confirmation.
    - `ProfileFormTest` : 3 tests de plus (bornes du moteur, formats de saisie, changement de sport).
    - `ProfileViewModelTest` : 1 test de plus (modifications en cours, message consommé).
    - `OnboardingViewModelTest` : vérification de `disclaimerOnly`.

**Tests QA modifiés pour suivre les décisions de la revue** (à valider par la qa) :
- `ProfileFormQaTest.P-U02` : « 29,95 » et « 200,04 » sont maintenant hors bornes, et « 1e2 » est refusé (points 3).
- `ProfileFormQaTest.P-U07` : l'ancien sport principal reste dans les autres sports (point 8).
- `OnboardingQaTest` est inchangé et vert.

**Résultats** :
- `:app:testDebugUnitTest` : 69 tests, 0 échec (dont les 28 du PoC des rappels et les 10 tests QA).
- `:app:lintDebug` : 0 erreur, 3 avertissements attendus.
- `spotlessCheck` propre ; `:app:assembleDebug` OK.
- Émulateur API 36 : retour système à l'étape 3 vers l'étape 2 (l'appli reste au premier plan) ; clavier ouvert avec « Terminer » visible, un seul appui pour arriver aux onglets.
