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
