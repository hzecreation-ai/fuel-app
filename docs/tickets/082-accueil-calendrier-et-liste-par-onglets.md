# Ticket 082 — Accueil : séances en deux onglets, « Calendrier » et « Liste » filtrée par jour

- **Statut** : à faire — demandé par le porteur (02/12/2026, après essai du 064 sur le S25) ; maquette du designer à valider avant code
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
