# Ticket 036 — Nouvelle séance : liste Intervals.icu présentée comme sur l'accueil

- **Statut** : en revue — demande du porteur (30/11/2026), développé le 30/11/2026 (branche `feature/036-liste-intervals-nouvelle-seance`)
- **Taille** : S/M
- **Dépendances** : 022 et 026 (séances Intervals.icu sur l'accueil, vignettes), 018 (Intervals.icu)

## Besoin (porteur)
Quand on appuie sur « Nouvelle séance » puis qu'on choisit « depuis Intervals.icu », une liste de séances s'affiche. Cette liste doit reprendre **la même présentation que l'accueil** : vignettes ou cartes du 026, avec le sport, la durée et le profil d'intensité. Elle doit aussi porter le badge **« Enregistrée »** sur les séances déjà enregistrées dans l'appli.

## Critères d'acceptation
- [x] CA1 : la liste de choix Intervals.icu réutilise les composants de l'accueil (026), sans les dupliquer, avec le même ordre et le même regroupement par jour.
- [x] CA2 : badge « Enregistrée » sur une séance déjà présente dans l'appli, identique à celui de l'accueil. Toucher une séance enregistrée ouvre la séance existante au lieu d'en créer un doublon.
- [x] CA3 : états chargement, erreur, hors ligne et « non connecté » identiques à ceux de l'accueil.
- [x] CA4 : mode sombre, cibles ≥ 48 dp, tests, captures `docs/captures/036-*.png`.

## Réalisation
- **Données partagées** (`feature/home/UpcomingWorkouts.kt`) : le calcul de l'état affiché est sorti de `HomeViewModel` et partagé. `UpcomingWorkoutsRepository.ui(saved, profile)` produit l'`UpcomingUi` avec les pastilles. `SessionRepository.savedIntervalsSessions(clock)` donne la correspondance id Intervals.icu → séance enregistrée. L'accueil et Nouvelle séance les utilisent tous les deux.
- **Même cache que l'accueil** : `NewSessionViewModel` reçoit `upcomingWorkouts` (l'instance unique d'`AppContainer`) à la place de `plannedWorkouts`. Ouvrir la liste affiche aussitôt la semaine déjà reçue. Une requête ne part que si la précédente a plus d'une minute (règle CA6 du 022). « Réessayer » force la requête. `IntervalsUi` perd `loading`, `workouts` et `error`, et `loadIntervals` est remplacé par `refreshIntervals`.
- **Présentation** (`IntervalsListContent`) : on garde le titre « Séances planifiées » et le texte d'aide. Viennent ensuite les états de l'accueil, puis les séances groupées par jour comme dans la semaine de « Tout voir » : aujourd'hui → J+6, « Aucune séance » pour un jour vide, puis les séances sans date. Les séances sont affichées en vignettes `WorkoutTile` (sport, durée, mini-graphique, pastilles « Course A », « Déjà enregistrée », « À compléter »), dans l'ordre reçu. Composants extraits pour être partagés, sans copie :
  - `UpcomingDays` (tiré de `UpcomingWeekScreen`) ;
  - `UpcomingStates` : bandeau d'erreur (hors ligne avec ou sans cache, clé refusée + « Vérifier la clé », service + « Réessayer »), vignettes fantômes au premier chargement, texte « aucune séance » ;
  - `ConnectRow`, rendu `internal`.
- **Appui** : une séance déjà enregistrée ouvre la séance existante (Ravito, `fuelingRoute`, comme sur l'accueil), sans doublon ni pré-remplissage. Le retour ramène à la liste. Les autres séances pré-remplissent le formulaire, comme avant (018). `NewSessionRoute` gagne `onOpenSaved` et `onConnect` (Réglages › Intervals.icu), branchés dans `FuelApp`.
- Heure par défaut 09:00 (BUG-033, R3) : les vignettes n'affichent pas l'heure. La mention « heure par défaut » reste dans leur description, comme sur l'accueil.

## Points à valider par le porteur
- **Le nom de la séance n'est plus affiché à l'écran.** La vignette de l'accueil ne le montre pas : il est seulement dans sa description. L'heure n'est plus affichée non plus. Le nom réapparaît dans l'encart « Séance Intervals.icu : … » une fois la séance choisie.
- **Les jours sans séance sont affichés** (« Aucune séance »), comme dans la semaine de l'accueil.
- La description des vignettes dit « Appuyer pour calculer. » alors qu'ici l'appui pré-remplit le formulaire. Ce texte vient du composant partagé ; il n'est pas modifié (accessibilité minimale).
- Le fond de l'écran reste celui de `SubScreen` (fond Material par défaut, légèrement rosé en clair), comme les autres sous-écrans. Il n'est pas aligné sur le fond de l'accueil (hors périmètre).
- Le message « Vous pouvez saisir la séance à la main. » et le bouton « Saisir à la main » du 018 disparaissent en cas d'erreur, pour que l'état soit identique à l'accueil. La flèche retour ramène au formulaire.

## Hors périmètre, signalé
- Le paquet `feature/session` dépend maintenant de composants de `feature/home`. Ces deux paquets dépendaient déjà l'un de l'autre et sont dans le même module. Si la liste doit être partagée encore ailleurs, on pourra déplacer ces composants dans un paquet commun.
- Plusieurs chaînes du 018 ne servent plus : `intervals_loading`, `intervals_empty`, `intervals_retry`, `intervals_manual`, `intervals_manual_possible`, `intervals_if`, `intervals_no_intensity`. Elles sont laissées en place.

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests "*IntervalsPickTest"` (11 tests) : pré-remplissage, erreurs (règles de l'accueil), cache partagé (pas de requête en moins d'une minute, « Réessayer » forcé), regroupement par jour, vignettes et cibles ≥ 48 dp, séance enregistrée qui s'ouvre sans doublon, chargement, hors ligne + « Réessayer », clé refusée, liste vide, déconnexion → « Connecter Intervals.icu ».
- Non-régression de l'accueil : `--tests "*HomeUpcomingScreenTest" --tests "*UpcomingQaTest"`.
- Captures (non versionnées) : `FUEL_CAPTURES_DIR=docs/captures ./gradlew :app:testDebugUnitTest --tests "*IntervalsPickCaptureTest"` produit `036-liste-clair.png`, `036-liste-sombre.png`, `036-hors-ligne-clair.png` et `036-non-connecte-sombre.png`.
- Sur appareil (Intervals.icu connecté) : enregistrer une séance depuis l'accueil, puis faire Nouvelle séance › « Choisir une séance Intervals.icu ». Les vignettes sont groupées par jour et celle qui est enregistrée porte « Déjà enregistrée ». La toucher ouvre son ravito ; le retour ramène à la liste. Toucher une autre séance pré-remplit le formulaire. En mode avion : « Hors ligne — … » + « Réessayer ».

## Revue et QA (30/11/2026, une seule passe)

**Verdict : favorable, aucun bug.** `./gradlew spotlessCheck lint test assembleDebug` : BUILD SUCCESSFUL. `IntervalsPickTest` 11/11, `HomeUpcomingScreenTest` et `UpcomingQaTest` verts (accueil sans régression), `IntervalsPickQaTest` (ajouté) 5/5. Captures `036-*.png` regénérées et relues (clair, sombre, hors ligne, non connecté) : conformes.

### Revue de code
- **Extraction** : `UpcomingStates` reprend à l'identique le `when` de `UpcomingSection` (bandeau d'erreur, vignettes fantômes, « aucune séance ») ; `UpcomingDays` reprend à l'identique le regroupement de `UpcomingWeekScreen` ; `ErrorBanner` reçoit deux lambdas au lieu de `HomeActions`. Aucune copie de composant. `HomeViewModel.upcoming` et `NewSessionViewModel.upcoming` passent par le même `UpcomingWorkoutsRepository.ui(...)` : même calcul des pastilles. Recompositions : rien de nouveau (lambda `content` stable, `today` lu une fois par composition).
- **Cache partagé** : une seule instance (`AppContainer.upcomingWorkouts`). Ouverture ⇒ `refresh(force = false)` (fraîcheur 1 min, règle CA6 du 022) ; « Réessayer » ⇒ `refresh(force = true)`. Concurrence accueil / Nouvelle séance : `Mutex.tryLock` (`UpcomingWorkouts.kt:87`), jamais deux requêtes ; un « Réessayer » touché pendant une requête de l'accueil est ignoré, mais la réponse en cours s'affiche (acceptable). Clé changée : `AppContainer.kt:75` vide le cache ; déconnexion : `refresh` vide le cache et la liste affiche « Connecter Intervals.icu ». Requête annulée en quittant l'écran : BUG-028 déjà traité dans le dépôt.
- **Séance enregistrée** : correspondance par id d'événement Intervals (`originExternalId`), base observée (`savedIntervalsSessions`) ⇒ la pastille apparaît / disparaît en direct (enregistrement, suppression). Appui ⇒ `fuelingRoute(id)`, même route que l'accueil (`FuelApp.kt:733`) ; pas de `popUpTo`, donc le retour ramène à la liste encore ouverte (état dans le ViewModel). Liste absente en mode modification (`NewSessionScreens.kt:244`) : pas de conflit avec une séance en cours d'édition.
- **Aucune mention d'IA** dans le diff ni dans les messages de commit.

### Défauts mineurs (non bloquants, pas de fiche BUG)
- **R1 — chaînes orphelines** (`app/src/main/res/values/strings_intervals.xml:37-41, 47, 49`) : `intervals_loading`, `intervals_empty`, `intervals_retry`, `intervals_manual`, `intervals_manual_possible`, `intervals_no_intensity`, `intervals_if` n'ont plus aucune référence (code ni tests ; lint ne le signale pas). **À supprimer** dans ce ticket : pas de dossier de traduction, aucun risque.
- **R2 — description des vignettes** (`UpcomingTiles.kt:199`) : « Appuyer pour calculer. » alors qu'ici l'appui pré-remplit le formulaire. Déjà signalé dans « Points à valider » ; à trancher par le porteur.
- **R3 — pas d'indicateur d'actualisation** quand une requête part alors que des séances sont déjà affichées (l'accueil a l'indicateur de « tirer pour rafraîchir »). Effet : « Réessayer » hors ligne avec cache ne montre rien pendant la requête. Cosmétique.
- **R4 — 429** : l'ancien écran du 018 donnait « réessayez dans N min » ; l'accueil (et donc la liste) affiche « Intervals.icu ne répond pas. ». Conforme au CA3 (états identiques à l'accueil) ; perte d'information signalée.

### Cas ajoutés par la QA (`app/src/test/kotlin/app/fuel/feature/session/IntervalsPickQaTest.kt`)
- séance enregistrée puis supprimée de l'appli, puis rechoisie : plus de pastille, pré-remplissage, aucune séance créée ni ouverte ;
- séance enregistrée pendant que la liste est affichée : la pastille « Déjà enregistrée » apparaît ;
- heure par défaut 09:00 (BUG-033) : « (heure par défaut) » dans la description de la vignette (pas pour une heure réelle), formulaire pré-rempli à 09:00 ;
- rotation (`StateRestorationTester`) : liste toujours ouverte, vignettes affichées, aucune nouvelle requête ;
- hors ligne avec cache puis retour en ligne : bandeau « Hors ligne — … dernière mise à jour », vignettes gardées ; « Réessayer » en ligne ⇒ bandeau retiré, liste mise à jour.

### Critères d'acceptation
- CA1 : vérifié (composants partagés, regroupement par jour, ordre reçu).
- CA2 : vérifié (pastille identique, ouverture sans doublon, y compris après suppression).
- CA3 : vérifié (chargement, hors ligne avec et sans cache, clé refusée, service, aucune séance, non connecté).
- CA4 : vérifié en tests et captures (sombre, cibles ≥ 48 dp). Non vérifié : essai sur appareil (S25).
