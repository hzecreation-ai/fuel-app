# Ticket 082 — Accueil : séances en deux onglets, « Calendrier » et « Liste » filtrée par jour

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — demandé par le porteur (02/12/2026, après essai du 064 sur le S25) ; maquette v3 validée, développé le 02/12/2026
- **Taille** : M
- **Dépendances** : 064 (bande de la semaine, liste « Cette semaine », « Tout voir »), 063 (bloc héros, inchangé), 060 (`WeekStrip`), 026 (profil d'intensité)

## Constat (porteur)
- Un appui sur un jour de la bande de la semaine « ne marche pas » : le 064 fait défiler jusqu'aux séances du jour, ce qui ne se voit presque pas. Le porteur attend un **filtre**.
- Il veut une **vue d'ensemble** de ses séances sous forme de **calendrier**, en plus de la liste actuelle.

## Besoin (porteur, 02/12/2026)
« Mettre en place un calendrier avec mes séances, et aussi garder l'affichage actuel, en les organisant par onglets. La liste qu'on a actuellement doit être filtrée par la date sélectionnée ; s'il n'y a pas de séance sur la journée sélectionnée, on n'affiche aucune séance. On aura une vue d'ensemble sur le calendrier avec les séances, qui resteront cliquables depuis le nouveau calendrier ; et sur l'onglet Liste, on filtre par date sélectionnée. »

## Comportement attendu
- Sous le bloc héros (inchangé), une section « Mes séances » avec **deux onglets** : **Liste** et **Calendrier** (choix en groupe du kit, ≥ 48 dp). L'onglet choisi est mémorisé.
- **Onglet Liste** :
  - la bande de la semaine (L → D) reste en haut, avec navigation semaine précédente / suivante ;
  - **un appui sur un jour sélectionne ce jour et filtre la liste** : seules les séances de ce jour s'affichent (appli et Intervals.icu, mêmes lignes qu'au 064 : logo, pastilles d'état « Pas encore planifiée », « À composer »…, profil d'intensité) ;
  - jour sans séance : **aucune séance**, avec une phrase courte (« Rien de prévu ce jour-là. ») ;
  - par défaut, le jour sélectionné est **aujourd'hui** ;
  - un nouvel appui sur le jour sélectionné ne désélectionne pas (toujours un jour choisi) — à confirmer par le designer.
- **Onglet Calendrier** :
  - un **mois** complet (grille lundi → dimanche), navigation mois précédent / suivant, aujourd'hui repéré ;
  - chaque jour montre ses séances (pastille ou point par séance, couleur selon l'état, logo Intervals.icu si la place le permet ; « +N » au-delà) ;
  - **les séances restent cliquables** : un appui sur un jour montre ses séances (sous la grille ou en feuille), puis un appui sur une séance ouvre la même chose que depuis la liste (plan, ou calcul pour une séance Intervals.icu pas encore planifiée) ;
  - jours passés : séances terminées visibles (« Terminée »).
- « Tout voir » devient inutile si le calendrier couvre le besoin : à trancher par le designer et le PO (le retirer ou le garder).

## Inspiration donnée par le porteur (02/12/2026)
Le porteur aime le calendrier mensuel de Strava (capture partagée) : grille lundi → dimanche, chaque jour en **pastille ronde** ; un jour avec séance montre **l'icône du sport dans un disque plein** à la place du numéro ; un **petit point** signale une deuxième séance ; jours hors du mois estompés ; aujourd'hui repéré. À reprendre **dans l'esprit seulement**, en style J (formes, couleurs, typographie de l'appli) : ne copier ni la mise en page exacte, ni les couleurs, ni la colonne de série de Strava (règle du projet : rien de copié). Couleur du disque selon l'état de la séance (planifiée, à composer, terminée, pas encore planifiée), toujours doublée d'un mot ou d'une icône quand on ouvre le jour.

## Consulter une séance Intervals.icu en entier (porteur, 02/12/2026)
« Il faut garder le moyen de consulter les séances Intervals.icu en entier. » Le porteur laisse l'équipe proposer la forme.
- Depuis la liste ET depuis le calendrier, une séance Intervals.icu (planifiée ou non) doit pouvoir s'ouvrir en **détail complet** : nom, date et heure, sport, durée, description de la séance telle qu'écrite dans Intervals.icu, **toutes les étapes** (échauffement, intervalles, récupérations, répétitions, intensités et durées), et le **profil d'intensité en grand**.
- Ce détail ne doit pas obliger à calculer ni enregistrer la séance ; il propose ensuite l'action utile (« Calculer les besoins » si elle n'est pas planifiée, sinon « Voir le plan »).
- Aujourd'hui, une partie de ces informations n'est visible que dans « Tout voir » (profil) ou dans le choix d'une séance Intervals.icu (ticket 076). Le designer propose où vit ce détail (écran dédié ou feuille qui se tire) et l'architecte vérifie ce que l'import Intervals.icu récupère déjà (étapes, description) et ce qui manque.

## Critères d'acceptation (à préciser avec la maquette)
- [ ] CA8 : toute séance Intervals.icu s'ouvre en détail complet (description, toutes les étapes, profil en grand) depuis la Liste et le Calendrier, sans calcul préalable ; action suivante proposée.
- [ ] CA1 : deux onglets Liste / Calendrier sous le bloc héros ; choix mémorisé.
- [ ] CA2 : Liste — appui sur un jour = filtre ; jour vide = aucune séance + phrase ; aujourd'hui sélectionné par défaut ; semaines précédente / suivante.
- [ ] CA3 : Calendrier — grille du mois, séances visibles par jour, mois précédent / suivant, aujourd'hui repéré.
- [ ] CA4 : Calendrier — appui sur une séance = même action que dans la liste.
- [ ] CA5 : séances de l'appli et d'Intervals.icu, sans doublon ; règles du 064 et de BUG-115 conservées (heure inconnue, minuit).
- [ ] CA6 : cibles ≥ 48 dp (cases du calendrier comprises : au besoin, appui sur le jour puis choix de la séance), contrastes AA, police 200 % sur 360 dp sans mot coupé.
- [ ] CA7 : aucune régression du bloc héros, du « + », du menu « ⋮ » des lignes, du logo Intervals.icu.

## Notes
- Remplace le comportement « appui = défilement » du 064 (décision du porteur du 01/12 mise à jour le 02/12).
- Données déjà disponibles côté accueil (`HomeWeekModel`) ; le calendrier mensuel demande une plage plus large que 7 jours (séances Intervals.icu du mois : vérifier ce que l'import récupère).
- Ordre : maquette du designer (Liste filtrée, Calendrier mois, état vide, 200 %) → validation du porteur → développement → revue + QA.

## Validation du porteur (02/12/2026)
Maquette v3 validée (`docs/design/082-accueil-calendrier.svg`, `.md`, rendu `rendus/082-accueil-calendrier.png`). Séances à planifier en **cyan** (rôle de couleur dédié « à planifier »), avec bouton « Planifier » ; le cyan est repris partout où une séance « Pas encore planifiée » apparaît (accueil, bloc héros, choix d'une séance Intervals.icu, détail). « Tout voir » retiré. Sélection d'un seul jour à la fois. Boisson en continu comptée au fil du temps (sans rapport, noté le même jour).

## Réalisation (développeur, 02/12/2026)

### Fait
- **« Mes séances » en deux onglets** (`HomeSessionsSection.kt`) sous le bloc héros, `ChoiceGroup` 48 dp « Liste » / « Calendrier » ; onglet mémorisé dans une préférence locale (`HomeTabPreference`, SharedPreferences `home_ui`, hors profil et hors export), Liste par défaut. Jour choisi **commun** aux deux onglets, aujourd'hui au lancement et de nouveau au passage de minuit ; un seul jour choisi à la fois, nouvel appui sans effet.
- **Liste** : « ‹ 30 nov. – 6 déc. › » (`PeriodNavigator`, nouveau composant du kit, boutons ronds 48 dp, la semaine change en gardant le jour de la semaine), `WeekStrip` (tout jour se choisit), rappel du filtre (« Aujourd'hui, mercredi 2 » en citron ou « Samedi 5 décembre ») et lien « Aujourd'hui » hors d'aujourd'hui, puis les seules séances du jour. Jour vide : carte « Rien de prévu ce jour-là. » + « Planifier ce jour-là » (absent pour un jour passé), qui ouvre Nouvelle séance avec ce jour pré-rempli et l'heure à saisir (BUG-159).
- **Calendrier** (`MonthCalendar` + `MonthCalendarModel`, nouveaux dans le kit) : « ‹ Décembre 2026 › » (même numéro de jour, borné au dernier jour du mois), lettres L → D, cases contiguës 48 × 52 dp (la grille déborde de 4 dp dans les marges : 12 dp au lieu de 16, comme la maquette), disque 34 dp avec l'icône du sport coloré selon l'état de la séance retenue (Prête vert, À composer ambre, Terminée indigo, Pas encore planifiée cyan, Pas démarrée discret), point si plusieurs séances, cadre tonal 2 dp sur le seul jour choisi, trait citron sous le disque d'aujourd'hui, jours hors du mois estompés et sans cible, légende (`CalendarLegend`), puis les séances du jour choisi sous la grille ; un appui sur un jour fait défiler juste assez pour les montrer (`BringIntoViewRequester`).
- **Lignes** : celles du 064 (logo seul, pastilles, profil, « ⋮ », triangle seul). Une séance Intervals.icu pas encore planifiée porte la pastille **cyan** « Pas encore planifiée » (« À compléter » aussi en cyan, c'est le même état) et le bouton cyan plein **« + Planifier »** (48 dp) qui lance le calcul comme avant ; le reste de la ligne ouvre le **détail**. Jours passés : séance de l'appli terminée/interrompue (`WeekRow.Done`, pastille « Terminée »/« Interrompue », ouvre sa fiche), séance prévue non démarrée (« Pas démarrée »), séance Intervals.icu jamais planifiée (« Non planifiée », sans « Planifier »). Le « ⋮ » d'une séance de l'appli venue d'Intervals.icu (ligne et bloc héros) gagne « Voir la séance Intervals.icu ».
- **Détail d'une séance Intervals.icu** (`IntervalsWorkoutDetail.kt`, écran dédié « Séance prévue », route `home/intervals/{eventId}?date=`) : nom, sport, durée, logo, date (« heure non précisée » selon BUG-115), pastille d'état, profil en grand (56 dp, repère 100 % en pointillé, axe en minutes), description, toutes les étapes avec répétitions (badge « × 8 » et sous-étapes, pastille de zone, durée et cible telles qu'écrites : % FTP, W, zones, FC, allure). Action flottante : « Calculer les besoins » (ou « Compléter la séance »), « Voir le plan » si planifiée, « Voir la fiche » si terminée, rien pour une séance passée jamais planifiée. Rien n'est calculé ni enregistré à l'ouverture.
- **Cyan « à planifier »** : rôles `FuelPalette.toPlan`, `onToPlan`, `toPlanContainer`, `onToPlanContainer` (valeurs de la fiche design), `StatusPillState.ToPlan` (cercle ouvert `ic_kit_to_plan`), `FuelButtonVariant.ToPlan`. Repris partout où « Pas encore planifiée » apparaît : lignes de l'accueil, bloc héros, liste « Choisir une séance Intervals.icu » (076, même composant de ligne), détail. `ThemeContrastTest` complété.
- **`WeekStrip`** : jour choisi = pilule citron pleine (seul jour ainsi marqué), aujourd'hui non choisi = lettre et numéro citron, plus aucun contour ; tout jour d'une bande interactive est un bouton. Sans jour choisi (bande non interactive), aujourd'hui reste en pilule comme avant.
- **« Tout voir » retiré** (CA9) : lien, route `home/week` et écran `UpcomingWeekScreen` supprimés.

### Questions ouvertes de la maquette (réponses)
1. **Plage du calendrier** : `PlannedWorkoutSource.range(oldest, newest)` (même client, mêmes catégories et champs) et `UpcomingWorkoutsRepository.loadMonth(mois)` : chargement **à la demande par mois** (premier → dernier jour, passé compris), cache mémoire de la session (`months`), un mois déjà demandé n'est redemandé qu'après 15 min ou par « Actualiser » / tirer pour rafraîchir. Hors ligne : les séances déjà reçues restent et un bandeau (textes du 022) s'affiche sous les onglets si un mois affiché n'a pas pu être chargé (le bandeau de la semaine reste sous le titre). Clé refusée : tout est vidé. La semaine (aujourd'hui → J+6, rechargée à chaque ouverture) fait foi sur ses jours ; les mois complètent les autres, sans doublon (`HomeAgendaModel.mergeWorkouts`). `find(id)` cherche aussi dans les mois (« Planifier » et détail d'une séance hors de la semaine). Aucun secret dans les tests (clé inventée, `MockEngine`).
2. **Description et étapes** : `description` ajouté aux `fields` (ADR 004) et à `EventDto` ; `workout_doc` est désormais lu **avec sa structure** (`WorkoutSteps` : `text`, `warmup`, `cooldown`, `reps` et sous-étapes, cibles d'origine) en plus des segments à plat du mini-graphique. Rien n'est stocké (pas de Room) : tout vient de l'événement lu à la demande. Tests de désérialisation : `WorkoutStepsTest` (`:network`).
3. **Identifiant de l'événement** : oui, une séance planifiée garde `originExternalId` ; « Voir la séance Intervals.icu » est dans le « ⋮ » (ligne et bloc héros). Si l'événement n'est pas en mémoire, le détail charge le mois de la séance ; s'il a été supprimé ou déplacé hors de ce mois dans Intervals.icu, l'écran dit « Séance introuvable… ».
Aucune migration Room.

### Hors périmètre touché (signalé)
- `HomeViewModel` (fiche : besoin d'une plage plus large que les 5 prochaines séances) : nouveau flux `agenda` (séances de l'appli des jours affichés, tous statuts montrés, et séances Intervals.icu reliées), `onVisibleDays(du, au, mois)`, `refresh()` recharge aussi les mois affichés. `planned` (bloc héros) inchangé.
- `FuelApp.kt` : routes (détail, « Planifier ce jour-là » via l'argument `day` de Nouvelle séance), préférence d'onglet, suppression de `home/week`.
- `:network` (`IntervalsClient.FIELDS`, `EventDto`, `StepDto`, `PlannedWorkout.description/steps`) et `PlannedWorkoutSource.range` (`IntervalsPick.kt`) : questions 1 et 2.

### Hypothèses (à confirmer en revue / par le PO)
- La séance du bloc héros **figure aussi** dans la liste du jour (maquette écran 1 et 3 ; sinon un jour dont la seule séance est au héros dirait « Rien de prévu »). Les tests qui comptaient un seul « Démarrer » / un seul logo en tiennent compte.
- « Mes séances » est toujours affiché (même sans aucune séance) : le calendrier sert à naviguer ; un jour vide dit « Rien de prévu ce jour-là. » sous l'état vide du héros.
- Disque : « Horaires à caler / à recalculer » compté comme « À composer » (ambre, il reste une étape) ; séance retenue = la première qui reste à faire, sinon la dernière terminée. Légende avec « Pas démarrée » en plus des 5 entrées de la maquette.
- Onglets sans icône (le `ChoiceGroup` du kit empile l'icône au-dessus du libellé, 56 dp) : libellé et coche seuls, 48 dp.
- « Planifier » est lu « Planifier » (le nom de la séance est lu par la ligne juste au-dessus).

### Libellés renommés / retirés
- Titre de section « Cette semaine » → « Mes séances » (`home_sessions_title` ; `home_week_title` n'est plus affiché). Tests mis à jour : `FuelingScreenTest`, `HomeHeroQaTest`, `HomeUpcomingScreenTest`, `HomeWeekListTest`, `HomeWeekQaTest`.
- « Tout voir » et l'écran « Semaine » retirés : les tests qui passaient par `UpcomingWeekScreen` pour vérifier les lignes groupées par jour passent par `UpcomingDaysHost` (même liste `UpcomingDays`, toujours utilisée par le 076) ; les assertions sur le titre « Semaine », sa flèche retour et le lien « Tout voir » sont retirées (écran supprimé), remplacées par « Tout voir » absent. Aucun autre test retiré.
- Lecture d'une ligne Intervals.icu non planifiée sur l'accueil : « Appuie pour calculer. » → « Appuie pour voir la séance en entier. » (le calcul passe par « Planifier »).

### Tests
- JVM : `HomeAgendaModelTest` (lignes sans doublon, heure inconnue en fin de jour, filtre par jour, disques, séance à planifier, jours de la bande, mois visibles, fusion semaine/mois), `MonthCalendarModelTest`, `IntervalsStepFormatTest`, `WeekStripModelTest`, `WorkoutStepsTest` (`:network`).
- Dépôt et ViewModel (`MockEngine`) : `HomeMonthLoadingTest` (plage du mois, cache, forcé, hors ligne, clé refusée, `find`, agenda avec séance terminée sans doublon).
- Compose 360 dp : `HomeSessionsTest` (CA1 à CA5, CA7 « ⋮ », CA8 détail et ses actions, CA9, CA10), `HomeSessionsQaTest` (CA6 : Liste et Calendrier à 100 % et 200 %, clair et sombre, détail à 100 % et 200 % : aucun mot coupé, rien de rogné, cibles ≥ 48 dp, audit d'accessibilité minimal), `ThemeContrastTest` et `KitRulesTest` (cyan, disques, citron sur tonal).
- Tests existants adaptés au filtre par jour (`selectHomeDay`, `HomeDaySelection.kt`) et à la séance du héros répétée dans la liste.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.home.HomeSessions*" --tests "app.fuel.feature.home.HomeAgendaModelTest" --tests "app.fuel.feature.home.HomeMonthLoadingTest"` et `:network:testDebugUnitTest`.
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu> ./gradlew :app:testDebugUnitTest --tests "*HomeSessionsCaptureTest"` → `082-apres-{liste,liste-vide,calendrier,calendrier-vendredi,detail}-{clair,sombre,200}.png` ; « avant » : `082-avant-*` (accueil du 064 sur develop).
- Sur le S25 : appui sur chaque jour de la bande et de la grille (gants), passage d'un mois à l'autre avec Intervals.icu connecté (séances passées du mois), mode avion (bandeau, séances déjà reçues), « Planifier », détail depuis la liste, le calendrier et le « ⋮ », police 200 %.

## Revue + QA (02/12/2026)

**Verdict : favorable, avec deux bugs mineurs à trier (aucun bloquant).** Détail : `docs/tests.md` §76.

- **CA1 à CA10** vérifiés (tests du développeur relus et relancés, plus les tests QA) ; un seul jour choisi, aujourd'hui par défaut et après minuit, jour vide, détail sans calcul, « Voir la séance Intervals.icu » (ligne et bloc héros), cyan repris partout, « Tout voir » retiré sans perte (lignes par jour toujours testées pour le 076). Règles BUG-115, BUG-127, BUG-137, BUG-139, logo seul et « Pas encore planifiée » conservées.
- **`:network`** : désérialisation robuste (`WorkoutStepsQaTest` : absents, nuls, types inattendus, bornes, imbrication, 5 000 étapes), clé jamais dans l'URL ni les données, cache 15 min, pas de rafale (`HomeAgendaQaTest` : une requête par mois en naviguant).
- **`HomeViewModel.agenda`** : passé et futur, sans doublon, mis à jour à l'enregistrement et à la suppression (`HomeAgendaQaTest`) ; flux arrêtés hors écran (`WhileSubscribed`), pas de fuite relevée.
- **Hypothèses du développeur** : d'accord sur toutes ; onglets sans icône à confirmer par le designer.
- **Corrigé en QA** : titre de semaine « 30 nov. – 6 déc. » en espaces insécables (à 200 %, « 6 » et « déc. » se séparaient sur deux lignes ; capture `082-apres-liste-vide-200`).
- **Bugs** : BUG-159 (« Planifier ce jour-là » pré-remplit 09:00 : départ déjà passé pour aujourd'hui ; heure inventée sinon, décision PO), BUG-160 (détail hors ligne d'un mois non chargé : « Séance introuvable » au lieu de « hors ligne », sans « Réessayer »). Corrigés le 02/12/2026 (voir leurs fiches).
- **Tests QA ajoutés** : `HomeSessionsMoreQaTest`, `HomeAgendaQaTest` (`:app`), `WorkoutStepsQaTest` (`:network`).
- **À vérifier sur le S25** : voir §76.2.

## Retouches du porteur (02/12/2026, après les captures)
- **Bouton « Planifier » retiré des lignes « Pas encore planifiée »** (liste du jour et séances sous la grille du calendrier ; rien dans le bloc héros, qui garde « Calculer les besoins », ni dans le choix d'une séance du 076). La pastille cyan reste ; l'appui sur la ligne ouvre toujours le détail, où l'action « Calculer les besoins » reste. Retirés : paramètre `onPlan` de `IntervalsRow`, variante `FuelButtonVariant.ToPlan` (plus utilisée), `HomeAgendaModel.toPlan` et son test (règle devenue sans objet ; « Non planifiée » pour un jour passé reste couverte par `HomeSessionsTest`). Les rôles `FuelPalette.toPlan…` restent (pastille, disque du calendrier).
- **Jour vide : « Planifier ce jour-là » → « Planifier »** (`home_sessions_plan`, même action : jour pré-rempli, heure vide, BUG-159). Chaîne `home_sessions_plan_day` supprimée.
- Tests mis à jour : `HomeSessionsTest` (CA10 : pastille cyan, pas de bouton, appui = détail ; jour vide « Planifier »), `HomeUpcomingScreenTest`, `HomeAgendaModelTest`. Fiche de design complétée (section « Retouches du porteur »).
- Captures `082-apres-*` régénérées.
