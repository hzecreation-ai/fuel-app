# Ticket 022 — Accueil : « Séances à venir » depuis Intervals.icu

- **Statut** : terminé (28/11/2026) — PR #2 mergée dans `develop`
- **Taille** : S
- **Dépendances** : 018 (client Intervals.icu, coffre, `SessionPrefill`), 010 (Nouvelle séance)
- **Réf.** : INT-1

## Besoin (porteur)
Voir directement sur l'accueil ses prochaines séances d'entraînement planifiées dans Intervals.icu, **sans calcul affiché**, pour lancer un calcul en un geste sans rien saisir.

## User story
En tant que sportif connecté à Intervals.icu, je veux voir sur l'accueil une section « Séances à venir » listant mes séances planifiées, afin d'ouvrir le calcul d'une séance d'un seul appui, déjà pré-rempli.

## Critères d'acceptation
- [x] CA1 : si une clé Intervals.icu est enregistrée, l'accueil affiche une section « Séances à venir (Intervals.icu) » avec les séances planifiées des 7 prochains jours (même source et mêmes règles que la liste du 018 : entraînements et courses A/B/C), triées par date.
- [x] CA2 : chaque ligne montre seulement les infos de la séance : jour et heure, nom, sport, durée, intensité (IF ou niveau) — **aucun résultat de calcul** (ni glucides, ni eau, ni sodium).
- [x] CA3 (précisé par le porteur, 28/11/2026) : un appui sur une séance **ouvre directement l'écran Résultat**, calculé automatiquement à partir des données Intervals.icu (sport, durée, IF ou niveau, travail prévu) + profil + météo (récupérée automatiquement si la position est déjà autorisée, sinon valeurs par défaut signalées) — **pas** de passage par le formulaire Nouvelle séance. L'écran affiche glucides, eau, sodium, avertissements, récupération et « Comment c'est calculé », comme au 010.
- [x] CA3b : depuis ce résultat, « Modifier les paramètres » ouvre le formulaire pré-rempli (même `SessionPrefill` que le 018 ; travail prévu effacé si l'utilisateur modifie durée/IF — BUG-024) ; « Enregistrer » crée la séance (origine `INTERVALS`, id externe) puis permet « Composer le ravito ».
- [x] CA3c : si une donnée indispensable manque (durée absente, sport non pris en charge, FTP nécessaire mais absente…), l'appui ouvre le formulaire pré-rempli avec les champs « À compléter » au lieu du résultat.
- [x] CA4 : une séance Intervals déjà enregistrée dans l'appli (même id externe) est signalée (« déjà enregistrée ») et ouvre la séance existante plutôt qu'un doublon.
- [x] CA5 : sans clé : la section n'apparaît pas (ou une ligne discrète « Connecter Intervals.icu » vers Réglages). Hors ligne / erreur / 401 : message court non bloquant, le reste de l'accueil fonctionne ; dernier résultat affiché depuis un cache mémoire de la session si disponible.
- [x] CA6 : chargement à l'ouverture de l'accueil et au retour au premier plan, au plus une requête par minute (pas d'appel à chaque recomposition) ; tirer pour rafraîchir ou bouton « Actualiser ».
- [x] CA7 : la clé n'apparaît nulle part (états, logs, SavedStateHandle) ; aucune donnée Intervals n'est stockée en base tant que l'utilisateur n'enregistre pas la séance.
- [x] Accessibilité (≥ 48 dp, une ligne lue d'un seul tenant par TalkBack), mode sombre, textes FR dans strings.xml ; tests ViewModel (MockEngine) et Compose.

- [x] CA8 (porteur, 28/11/2026) : sur l'accueil, chaque bloc de séance affiche son origine : **icône Intervals.icu** pour les séances venant d'Intervals.icu, rien (ou icône neutre) pour celles créées à la main ; TalkBack l'annonce. **Décision du porteur (28/11) : logo officiel Intervals.icu utilisé pour l'instant (usage personnel)** ; le développeur vérifie quand même les conditions d'utilisation et les note dans le ticket, sans changer cette décision ; à revoir avant publication (ticket 021). Voir `docs/design/022-accueil-seances-a-venir.md`.

## Hors périmètre
Calcul automatique affiché sur l'accueil (refusé par le porteur), notifications de nouvelles séances, synchronisation en arrière-plan.

## Réalisation (28/11/2026)

### Ce qui a été fait
- **Séances à venir** (`feature/home/UpcomingWorkouts.kt`, `UpcomingSection.kt`) :
  - `UpcomingWorkoutsRepository` (une seule instance, dans `AppContainer`) réutilise la source du 018 (`IntervalsPlannedWorkoutSource`), avec la même requête et les mêmes catégories.
  - La dernière liste est gardée **en mémoire seulement**, avec son heure.
  - Au plus une requête par minute pour les chargements automatiques. « Actualiser », « Réessayer » et tirer pour rafraîchir forcent la requête, mais jamais deux à la fois.
  - Sans clé : aucune requête. La déconnexion vide le cache, le 401 vide la liste. Hors ligne, la liste et l'heure de la dernière mise à jour restent affichées.
- **Accueil** (`HomeScreen.kt`) :
  - `HomeViewModel.upcoming` repère les séances « déjà enregistrées » (même `originExternalId`, tous statuts, depuis aujourd'hui) et celles « à compléter ».
  - Chargement à `ON_START` de l'entrée de navigation : ouverture de l'accueil et retour au premier plan.
  - Cartes groupées par jour, 5 visibles puis « Voir les N autres ».
  - Chaque carte est un seul nœud cliquable d'au moins 72 dp, lu d'un tenant par TalkBack.
  - Pastilles « Déjà enregistrée », « À compléter » et « Course A ».
  - Tous les états de la maquette, avec leurs textes exacts.
  - Accès rapides : « Mes produits », « Mon historique ».
- **CA3, calcul direct** :
  - La route `home/new-session?intervals=<id événement>` ne transmet que l'id ; la séance est lue dans le cache mémoire.
  - `NewSessionViewModel(intervalsWorkout)` applique le même `SessionPrefill` que le 018 (`applyWorkout`, mis en commun avec `pickWorkout`).
  - La météo est récupérée si la position est déjà autorisée, et le calcul attend la fin de cette récupération, réussie ou non.
  - Le parcours s'ouvre ensuite sur le **Résultat** (indicateur « Calcul en cours… » entre-temps). Le retour depuis ce résultat ramène à l'accueil.
- **Résultat Intervals** (`IntervalsResult.kt`) :
  - Bandeau « Depuis Intervals.icu · nom · jour heure ».
  - Bandeau météo : « Météo inconnue : calcul pour 20 °C et 50 % d'humidité. » ou « Météo prévue : … ».
  - Avertissements avant les chiffres.
  - Barre basse « Enregistrer la séance » / « Modifier les paramètres ».
  - Après l'enregistrement : snackbar « Séance enregistrée », et le bouton devient « Composer le ravito » (ambre).
  - Le résultat du 010 pour une séance manuelle est inchangé.
- **CA3b** : « Modifier les paramètres » ouvre le formulaire pré-rempli. BUG-024 s'applique : le travail prévu est effacé dès que la durée ou l'IF change. L'enregistrement donne l'origine `INTERVALS` et l'id externe, sans doublon.
- **CA3c** : `PlannedWorkout.needsInput(profile)` (`IntervalsPick.kt`) est vrai si un champ manque, ou si c'est du vélo avec IF et que le profil n'a pas de FTP. Le formulaire s'ouvre alors avec :
  - le bandeau « Il manque des informations… » ;
  - l'aide sur la FTP ou sur le sport non pris en charge ;
  - les erreurs affichées et le focus sur le premier champ.
- **CA4** : une carte « déjà enregistrée » ouvre la séance existante.
- **CA8** :
  - Logo officiel (`res/drawable/ic_intervals_icu.xml`), converti sans modification depuis https://intervals.icu/assets/icon-sfWokx_g.svg.
  - Il apparaît sur les cartes à venir, dans le bandeau du résultat et sur les séances enregistrées d'origine `INTERVALS` (avec leur nom).
  - TalkBack lit « Séance Intervals.icu » ou « Séance créée à la main ». Pas d'icône pour une séance manuelle.
- **Palette validée** : `FuelPalette` / `LocalFuelPalette` (clair et sombre, `principes.md`) est fournie par `FuelTheme`. Elle n'est appliquée qu'à l'accueil et au résultat Intervals ; le schéma M3 global est inchangé (ticket 024).

### Conditions d'utilisation du logo Intervals.icu (vérifiées le 28/11/2026)
- Les *Intervals.icu API Terms and Conditions* (en vigueur depuis le 23/10/2025, https://forum.intervals.icu/t/intervals-icu-api-terms-and-conditions/114087) autorisent l'usage de l'API, y compris commercial.
- Elles **ne contiennent aucune clause sur la marque ni sur le logo** : aucune licence de logo n'est accordée.
- La seule attribution exigée concerne les données d'origine Garmin ; elle ne s'applique pas aux séances planifiées.
- Aucune charte graphique publique n'a été trouvée. Le logo reste la propriété d'Intervals.icu.
- **Décision du porteur inchangée** : logo officiel pour l'usage personnel.
- **Avant publication (ticket 021)** : demander l'accord à support@intervals.icu, ou passer à un pictogramme original accompagné du texte « Intervals.icu ».

### Hypothèses
- CA4 « ouvrir la séance existante » : ouvre « Composer le ravito » de cette séance, faute d'écran Détail d'une séance enregistrée (ticket 023).
- Rafraîchissement manuel : pas limité à une requête par minute, mais jamais deux requêtes simultanées.
- Vélo avec IF mais sans FTP au profil : séance « à compléter » (CA3c), même si un niveau équivalent permettrait un calcul.
- Accès rapides : deux boutons seulement, car « Nouvelle séance » est déjà le bouton principal. « Historique » est renommé « Mon historique » pour ne pas se confondre avec l'onglet.
- Non faits : le bouton « Utiliser ma position » du bandeau météo et le nom de la ville. « Modifier les paramètres » donne accès au bouton météo du formulaire.
- Après la mort du processus, le formulaire et l'étape sont restaurés depuis le `SavedStateHandle` (ni la clé, ni la liste). Le bandeau « à compléter » n'est pas restauré.
- Section « Séance en cours » : ticket 015. Pour un sport non pris en charge, le type Intervals brut est affiché (ex. « Swim »).

### Fichiers
- **Nouveaux** :
  - `app/.../feature/home/UpcomingWorkouts.kt`, `UpcomingSection.kt` ;
  - `app/.../feature/session/IntervalsResult.kt` ;
  - `res/drawable/ic_intervals_icu.xml`, `ic_refresh.xml` ;
  - `res/values/strings_home_intervals.xml`.
- **Modifiés** :
  - `HomeScreen.kt`, `NewSessionViewModel.kt`, `NewSessionScreens.kt`, `IntervalsPick.kt`, `IntervalsSection.kt` ;
  - `ui/FuelApp.kt`, `AppContainer.kt`, `ui/theme/Theme.kt` ;
  - `app/build.gradle.kts` : `testImplementation(libs.ktor.client.mock)`, déjà présent au catalogue.
- **Tests** :
  - `feature/home/UpcomingWorkoutsTest.kt` (11) : dépôt et ViewModel sur MockEngine, règles pures ;
  - `feature/home/HomeUpcomingScreenTest.kt` (12) : Compose, tous les états, UI-1, UI-2, CA8 ;
  - `feature/session/IntervalsDirectResultTest.kt` (9) : CA3, CA3b, CA3c, CA7, restauration, Compose du résultat ;
  - `feature/home/HomeCaptureTest.kt` (captures) ;
  - `testing/IntervalsTestDoubles.kt`.

### Comment tester
- `gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :network:testDebugUnitTest :app:assembleDebug` : **vert**.
  - app : 289 tests, 0 échec, 3 ignorés (captures).
  - data : 46 tests, 0 échec, 1 ignoré (préexistant).
  - network : 42 tests, 0 échec.
  - lint : 0 erreur, 3 avertissements, aucun dans les fichiers du ticket.
- **Captures locales** (Robolectric, séances inventées, `docs/captures/` ignoré par git) : `022-accueil-clair.png`, `022-resultat-intervals.png`. Pour les régénérer : `FUEL_CAPTURES_DIR=<dossier> gradlew :app:testDebugUnitTest --tests '*HomeCaptureTest' --rerun`.
- **À la main** :
  1. Enregistrer une clé dans Réglages › Intervals.icu, puis revenir à l'accueil.
  2. Appuyer sur une séance complète : le Résultat s'affiche directement.
  3. « Enregistrer », puis retour : la carte affiche « Déjà enregistrée ».
  4. Mode avion, puis « Actualiser » : bandeau hors ligne, la liste reste affichée.
- **Non vérifié** :
  - aucun émulateur lancé (sobriété) ;
  - mode sombre et police à 200 % non capturés ;
  - pas de réponse réelle d'Intervals.icu (D5 toujours en attente, ticket 021).

## Revue + QA (28/11/2026)

Branche `feature/022-accueil-seances-intervals` (5b199b7), PR #2. Relecteur puis qa.

### Revue (diff `origin/develop...HEAD`)
**Bloquant** : aucun.

**Important**
1. `feature/home/UpcomingWorkouts.kt:85-88, 103-105` : une requête annulée (accueil détruit avant la réponse) laisse
   `loading = true` et consomme la minute ; le dépôt étant partagé, l'accueil suivant reste sur les squelettes sans
   requête. → **BUG-028**. Correction : `loading = false` dans le `finally`, `lastAttemptAt` remis si pas de réponse.

**Mineur**
2. `ui/FuelApp.kt:303-305` : si `upcomingWorkouts.find(id)` rend `null` (cache vidé entre l'appui et la navigation :
   401, déconnexion), le parcours s'ouvre sur un formulaire vierge, sans message. Correction : revenir à l'accueil
   ou afficher « Séance introuvable, actualisez ».
3. `feature/session/NewSessionScreens.kt:102-103` et `IntervalsResult.kt:52-57` : la présentation « résultat
   Intervals » (bandeaux, barre Enregistrer / Modifier, avertissements en tête) s'applique aussi au parcours 018
   (séance choisie dans le formulaire puis « Calculer »). Cohérent, mais à écrire dans « Ce qui a été fait » (seule
   la séance manuelle garde l'écran du 010).
4. `feature/session/NewSessionViewModel.kt:211` : si le moteur refuse une séance jugée complète par `needsInput`
   (valeur hors bornes), le formulaire s'ouvre avec les erreurs mais sans le bandeau « Il manque des informations ».
   Correction : `intervals.incomplete = true` quand le calcul direct échoue.
5. `feature/home/HomeScreen.kt:282` et `UpcomingSection.kt:362-367` : « Nouvelle séance » (bleu clair) et les accès
   rapides (lavande) gardent le schéma M3 provisoire au milieu de la palette validée (vert sapin) : rendu disparate
   en clair et en sombre. Accepté jusqu'au ticket 024, à mentionner.
6. `ui/FuelApp.kt:216` : condition `if (saved !=` / `null)` coupée par le formateur ; extraire
   `val route = item.savedSessionId?.let(::fuelingRoute) ?: intervalsSessionRoute(item.workout.id)`.
7. Écarts de maquette assumés en hypothèses : « Utiliser ma position » et nom de la ville absents du bandeau météo ;
   CA4 ouvre « Composer le ravito » (pas d'écran Détail avant 023) ; 2 accès rapides au lieu de 3.

**Vérifié conforme** :
- CA2 : aucun chiffre sur les cartes (test UI-1).
- CA3 : mêmes entrées que le formulaire (`applyWorkout` commun, confirmé par QA-I01/I02) ; météo attendue avant le
  calcul ; valeurs par défaut signalées (« Météo inconnue … ») ; BUG-024 respecté après « Modifier les paramètres ».
- CA3c : `needsInput` (champ manquant, ou vélo avec IF sans FTP).
- CA4 : id externe, tous statuts. CA5 : 401 vide la liste ; hors ligne, liste et heure gardées.
- CA6 : `ON_START` + limite 1/min, verrou anti-doublon, rotation sans nouvelle requête.
- CA7 : route = id d'événement seulement, clé lue dans le coffre à chaque appel, rien en base avant « Enregistrer »,
  aucun log.
- CA8 : logo + « Séance Intervals.icu » / « Séance créée à la main ».
- Palette fournie par `FuelTheme`, utilisée seulement par l'accueil et le résultat Intervals ; `ktor-client-mock` en
  `testImplementation` seulement.
- Mort du processus : formulaire, étape et `openedOnResult` restaurés depuis le `SavedStateHandle`, sans clé ni liste.

### QA
- `gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :network:testDebugUnitTest
  :app:assembleDebug` : **vert**.
  - app : 294 tests, 0 échec, 4 ignorés (3 captures + QA-I05 / BUG-028) ;
  - data : 46 tests, 0 échec, 1 ignoré ; network : 42 tests, 0 échec ;
  - lint : 0 erreur, 3 avertissements (préexistants).
- Ajout `app/src/test/kotlin/app/fuel/feature/home/UpcomingQaTest.kt` (QA-I01 à I05) : calcul direct identique au
  parcours 018 (vélo IF + travail prévu, course à niveau) ; échec météo ⇒ résultat avec défaut signalé ; prévision à
  l'heure prévue appliquée avant le calcul ; BUG-028 (`@Ignore`).
- Émulateur `Medium_Phone_API_36.1` (API 36), APK debug de 5b199b7, **sans vraie clé ni faux serveur** :
  - sans clé : ligne « Connecter Intervals.icu pour voir vos séances planifiées » (logo, un seul nœud TalkBack),
    ouvre Réglages › Intervals.icu ; séances manuelles lues « … Séance créée à la main », sans logo ;
  - clé factice, mode avion : « Hors ligne — impossible de charger les séances. » + « Réessayer » ; le reste de
    l'accueil (séances prévues, « Mes produits », « Mon historique ») reste utilisable ; « Réessayer » sans
    plantage ; clé absente de logcat ;
  - modes sombre et clair corrects ; police 200 % : aucun texte de la section tronqué, accès rapides sur deux lignes ;
    rotation : état conservé ;
  - « Déconnecter » : retour à la ligne « Connecter Intervals.icu » (cache vidé). Émulateur arrêté.
- Hors périmètre : à 200 %, les libellés de la barre de navigation se coupent (« Historiq/ue ») — préexistant, à
  traiter avec 020/024.
- **Non vérifié** : liste réelle, calcul direct et « Enregistrer » sur l'appareil (pas de réponse Intervals.icu sans
  vraie clé ni faux serveur ; couverts par les tests JVM/Compose) ; 401 et cache hors ligne sur l'appareil ;
  TalkBack réel (ticket 020).

### Critères
CA1 ✔ (tests) · CA2 ✔ · CA3 ✔ (tests ; appareil non vérifié) · CA3b ✔ · CA3c ✔ · CA4 ✔ (hypothèse « Composer le
ravito ») · CA5 ✔ (sans clé et hors ligne sur l'appareil ; 401 en test) · CA6 ✔ sauf BUG-028 (annulation) · CA7 ✔ ·
CA8 ✔ · accessibilité, sombre, 200 % ✔ sur l'accueil.

**Verdict** : prête pour le tech lead. BUG-028 (mineur) à corriger sur la branche ou ensuite en `fix/`, au choix du
tech lead.

## Corrections après revue + QA (28/11/2026)
- **BUG-028 corrigé** : une requête annulée ne laisse plus `loading = true` et ne consomme plus la minute (`finally`, restauration de `lastAttemptAt`) ; QA-I05 réactivé.
- **Séance introuvable dans le cache** (liste vidée, déconnexion) en ouvrant `home/new-session?intervals=…` : retour à l'accueil avec le message « Séance introuvable, actualisez. » (toast), sauf parcours restauré après la mort du processus (saisie présente dans le `SavedStateHandle`).
- **Calcul direct refusé par le moteur** (ex. durée hors bornes) : formulaire avec le bandeau « Il manque des informations » (`intervals.incomplete = true`), testé.
- `FuelApp.kt` : route de l'appui sur une séance extraite dans une variable.
- **Précisions** :
  - La présentation « résultat Intervals » (bandeaux source et météo, « Modifier les paramètres », snackbar, « Composer le ravito » ambre) s'applique à **toute séance d'origine `INTERVALS`**, donc aussi au parcours du 018 (choix dans la liste depuis Nouvelle séance).
  - Les couleurs non migrées de l'accueil (bouton « Nouvelle séance », boutons des accès rapides, thème M3 global) relèvent du **ticket 024**.

## PR #2 (tech lead, 28/11/2026)
- **Décision** : approuvée ; merge `--no-ff` de `feature/022-accueil-seances-intervals` dans `develop`, branche supprimée.
- **Forme** : un ticket, branche à jour avec `develop`, commits `type(022): …` conformes, aucun secret, aucune mention d'assistant IA, fichiers dans le périmètre (`feature/home`, `feature/session`, `FuelApp`, `AppContainer`, palette locale dans `Theme`, `ktor-client-mock` en `testImplementation` seulement, docs).
- **Fond** : CA1 à CA8 cochés ; revue + QA du 28/11 traitées : BUG-028 corrigé (`finally`, restauration de `lastAttemptAt`, QA-I05 réactivé), séance introuvable (retour à l'accueil avec message), calcul refusé (bandeau « Il manque des informations »), route extraite dans `FuelApp`, précisions documentées ; couleurs restantes renvoyées au ticket 024.
- **Vérifications** (JBR d'Android Studio) : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :network:testDebugUnitTest :app:assembleDebug` vert — app 295 tests, data 46, network 42, 0 échec ; lint 0 erreur ; APK debug produit.
- **CI GitHub** : `build` vert (9 min 25 s).
- **Suivi** : logo Intervals.icu à revoir avant publication (ticket 021) ; écran Détail de séance (ticket 023) ; palette globale (ticket 024).
