# Ticket 082 — Accueil : « Mes séances » en onglets Liste / Calendrier, détail Intervals.icu

> designer-ux, 02/12/2026. Maquette : `082-accueil-calendrier.svg` (v2 : sélection unique sans ambiguïté, disques « Pas encore planifiée » discrets, 5 écrans sombres, 360 × 780). À valider par le porteur avant code. Jetons et kit : `024-j-specs.md` (fait foi).

## Problème constaté
Un appui sur un jour de la bande ne fait que défiler (064) : rien ne change à l'écran, le porteur conclut que « ça ne marche pas ». Aucune vue du mois. Le détail d'une séance Intervals.icu est éclaté entre « Tout voir » (profil) et le choix d'une séance (076).

## Choix faits
- **Onglets** : sous le bloc héros (inchangé), titre de section « Mes séances » puis `ChoiceGroup` à 2 options connectées, 48 dp : « Liste » (icône liste) et « Calendrier » (icône calendrier) ; l'option choisie est tonale, libellé citron, coche à la place de l'icône. Choix mémorisé (préférence locale), Liste par défaut.
- **Jour choisi partagé** par les deux onglets : par défaut aujourd'hui ; remis à aujourd'hui au démarrage à froid et au passage de minuit. Un nouvel appui sur le jour choisi ne désélectionne pas (toujours un jour choisi : confirmé).
- **Liste** : navigation « ‹ 30 nov. – 6 déc. › » (deux boutons ronds 48 dp) au-dessus du `WeekStrip`. **Jour choisi = pilule citron pleine, seul jour à la fois** ; **aujourd'hui non choisi = lettre et numéro en citron**, sans contour (v2 : un contour se lisait comme une 2e sélection). Le contour 2 dp du kit n'est plus utilisé. Sous la bande, une ligne rappelle le filtre : « Aujourd'hui, mercredi 2 » ou « Samedi 5 décembre » ; à droite, lien « Aujourd'hui » (cible 48 dp) quand le jour choisi n'est pas aujourd'hui. Puis les séances du seul jour choisi, lignes du 064 inchangées (date à gauche, logo Intervals.icu seul, pastilles, profil, « ⋮ », triangle citron seul de BUG-139). Changer de semaine garde le même jour de la semaine (samedi → samedi).
- **Jour vide** : carte « Rien de prévu ce jour-là. » + bouton tonal « Planifier ce jour-là » (ouvre Nouvelle séance avec la date pré-remplie ; absent pour un jour passé). La suite de la page (« Partir d'un modèle ») ne bouge pas.
- **Calendrier** (`MonthCalendar`, nouveau) : « ‹ Décembre 2026 › », lettres L → D, grille de 5 ou 6 rangées. **Cases contiguës 48 × 52 dp** (7 × 48 = 336 dp, marge 12) : toute la case est la cible. Dans chaque case un disque de 34 dp :
  - sans séance : disque `surfaceContainer`, numéro `figureDay` ;
  - avec séance : **icône du sport (20 dp) à la place du numéro**, disque coloré selon l'état de la séance retenue : Prête = vert `inTarget`, À composer = ambre, Terminée = indigo `done` ; Pas encore planifiée (Intervals.icu) et Pas démarrée (passée) = **disque plein discret** `surfaceContainerHigh` `#1E2329`, icône `onSurfaceVariant`, **sans contour ni anneau** (v2 : nettement moins visible qu'une séance planifiée, ne se lit plus comme une sélection) ;
  - séance retenue pour le disque : la première non terminée de la journée (ordre de l'accueil, heure inconnue en dernier), sinon la dernière terminée ;
  - **point blanc** en haut à droite = au moins une autre séance. Pas de « +N » écrit : il faudrait un chiffre sous 14 sp ; le nombre exact est lisible dès l'ouverture du jour ;
  - **sélection d'un seul jour à la fois** : le jour choisi est le **seul élément encadré** de la grille (case tonale 46 × 50, contour `onSurface` 2 dp) ; aucun autre état n'a de cadre, d'anneau ni de contour ;
  - aujourd'hui : repère léger et distinct, **petit trait citron 14 × 3 dp sous le disque** (numéro en citron si le jour est sans séance) ; il reste visible dans le cadre quand aujourd'hui est choisi ;
  - jours hors du mois : numéro seul `#737A82` (clair `#676D75`), sans séance ni cible ;
  - légende fixe sous la grille (2 lignes), puis **les séances du jour choisi sous la grille** (pas de feuille : la grille reste visible pour toucher un autre jour). Après un appui, la page défile juste assez pour montrer le titre du jour et sa 1re séance (300 ms, rien si déjà visible).
  - Mois précédent / suivant : garde le même numéro de jour (borné au dernier jour du mois).
- **Accès aux séances** (Liste et Calendrier, même composant de ligne) : séance de l'appli → comme aujourd'hui (plan, composer, démarrer) ; séance Intervals.icu non planifiée → **détail complet** (écran 5), d'où « Calculer les besoins » ; séance de l'appli venue d'Intervals.icu → menu « ⋮ » (et celui du bloc héros) gagne « Voir la séance Intervals.icu ».
- **Détail Intervals.icu** : **écran dédié** (pas de feuille : contenu long, retour système naturel, réutilisable depuis le 076). Barre du haut « Séance prévue », nom en `headlineSmall` (passe à la ligne), sport + durée + logo, date (« heure non précisée » selon BUG-115), `StatusPill` d'état, profil en grand (56 dp de haut, repère 100 % en pointillé, axe en minutes), « Description » telle qu'écrite dans Intervals.icu (masquée si vide), « Étapes » en liste segmentée non cliquable (rangées 40 dp) : pastille de zone, nom, durée et intensité ; une répétition est un bloc avec un badge tonal « × 8 » et ses sous-étapes. Action flottante unique : « Calculer les besoins » (non planifiée) ou « Voir le plan » (déjà planifiée). Rien n'est calculé ni enregistré à l'ouverture. Pas de barre d'onglets (062).
- **« Tout voir » retiré** : le calendrier donne la vue d'ensemble, la liste filtrée le détail du jour, le profil est sur chaque ligne et en grand dans le détail. À confirmer par le PO.

## Composants
Réutilisés : `SectionHeader`, `ChoiceGroup`, `WeekStrip` (jour choisi = citron plein ; aujourd'hui = texte citron ; plus de contour), `SegmentedGroup`/ligne du 064, `StatusPill` (`ToCompose`, `Neutral` « Pas encore planifiée »), profil du 026 (paramètre de hauteur), `FuelButton` `Primary`/`Tonal`, `EmptyState` (variante compacte). À créer : `MonthCalendar` + `CalendarDayCell` (états : vide, séance × 4 états, plusieurs, aujourd'hui, choisi, hors mois), `CalendarLegend`, `WeekNavigator`/`MonthNavigator` (même composant), écran `IntervalsWorkoutDetail` + `WorkoutStepRow` / `WorkoutRepeatBlock`. Modèle pur testable (R3) : `CalendarMonthModel` (jours, disque retenu, point) à partir des séances de la plage.

## Cibles, contrastes, police 200 %
- Cibles : onglets 48 ; flèches 48 × 48 ; colonnes de la bande 48 × 52 (visuel 44, écart 4) ; cases du calendrier 48 × 52 contiguës ; lien « Aujourd'hui » 48 de haut ; triangle de démarrage 48 ; lignes ≥ 56.
- Contrastes sombre (fond `#0A0C0F`) : disque vert 11,9, ambre 11,5, indigo 11,1 ; icône encre sur vert 12,1, brun sur ambre 10,1, encre sur indigo 11,1 ; icône `#A0A8B0` sur disque discret `#1E2329` 6,6 ; trait citron d'aujourd'hui 14,9 (7,9 sur case tonale) ; lettre et numéro citron sur cellule tonale de la bande 7,9 ; cadre du jour choisi 18,2 ; numéro hors mois 4,5 ; pastille neutre 5,5 ; triangle citron sur carte 13,0 ; zone 2 du profil `#93B034` sur carte 7,0. Clair : vert `#1E6B3A`, ambre `#9A4A00`, indigo `#3A4A9F` avec icône blanche (≥ 6,3), disque discret `#E3E6E0` + icône `#4A5058` (6,4), trait d'aujourd'hui `#4A6B00` (5,7), cadre `#0E1113`.
- 200 % sur 360 dp : bande et grille plafonnées à 130 % (comme le `WeekStrip` du kit ; la liste du jour redit tout en clair) ; onglets : icône masquée au-delà de 130 %, puis empilement ; rappel du filtre sur 2 lignes, « Aujourd'hui » passe dessous ; légende : un élément par ligne ; détail : nom sur 4 à 6 lignes, étapes : valeur sous le nom ; bouton sur 2 lignes max. Aucun mot coupé.

## Critères d'acceptation complétés (ticket 082)
- CA1 : « Mes séances » + 2 onglets 48 dp sous le bloc héros ; onglet mémorisé après redémarrage ; le jour choisi est commun aux deux onglets.
- CA2 : Liste — sélection d'un seul jour à la fois : appui sur un jour = la pilule citron passe sur ce jour (aujourd'hui garde seulement sa lettre et son numéro citron, sans contour), la ligne de rappel affiche ce jour et seules ses séances restent ; jour vide : « Rien de prévu ce jour-là. » + « Planifier ce jour-là » (jour non passé) ; aujourd'hui choisi au lancement ; nouvel appui sans effet ; ‹ › changent de semaine en gardant le jour de la semaine ; lien « Aujourd'hui » visible seulement hors d'aujourd'hui.
- CA3 : Calendrier — mois entier L → D, ‹ › ; disque + icône du sport par jour avec séance, point si plusieurs ; séance pas encore planifiée en disque plein discret, sans contour ; **sélection d'un seul jour à la fois** : un appui sur un autre jour déplace le cadre, jamais deux cadres à l'écran, et seul le jour choisi a un cadre ; aujourd'hui marqué par un trait citron sous le disque, distinct du cadre ; jours hors mois estompés et inactifs ; légende visible.
- CA4 : appui sur un jour = ses séances sous la grille (même ligne que la Liste) ; appui sur une ligne = même action que dans la Liste.
- CA5 : règles du 064 / BUG-115 conservées (sans doublon ; heure inconnue affichée sans heure, en fin de journée) ; la couleur du disque correspond à la pastille ou à l'icône de la ligne correspondante.
- CA6 : cibles et contrastes ci-dessus ; 200 % sans mot coupé ni texte rogné.
- CA7 : aucune régression du bloc héros, du « + », du « ⋮ », du logo seul, du triangle seul (BUG-139).
- CA8 : toute séance Intervals.icu ouvre l'écran de détail (depuis la ligne non planifiée, ou le « ⋮ » d'une séance planifiée) : nom, date, sport, durée, description, toutes les étapes avec répétitions, profil en grand ; rien n'est calculé ni enregistré ; action « Calculer les besoins » ou « Voir le plan ».
- CA9 : « Tout voir » retiré (si le PO confirme) ; les tests qui le cherchent sont mis à jour.

## Questions ouvertes
| # | Question | Pour |
|---|---|---|
| 1 | L'import lit aujourd'hui → +6 jours. Le calendrier demande le mois affiché (passé compris) : élargir la plage à la demande par mois, avec cache ? Coût réseau, hors ligne, séances passées non faites. | architecte |
| 2 | `description` n'est pas dans `fields` (ADR 004). L'ajouter ? Et le profil garde-t-il la structure (répétitions `reps`, étapes imbriquées, cibles en W, % ou allure) ou seulement des segments aplatis ? Le détail a besoin de la structure. | architecte |
| 3 | Séance planifiée depuis Intervals.icu : garde-t-on l'identifiant de l'événement pour rouvrir son détail (« ⋮ » → « Voir la séance Intervals.icu ») hors de la plage importée ? | architecte |
| 4 | Retirer « Tout voir » : d'accord ? | PO, porteur |
| 5 | Bouton « Planifier ce jour-là » sur un jour vide : utile ou superflu ? | PO |
| 6 | Couleurs d'état du disque (Prête en vert, et non citron, pour ne pas se confondre avec aujourd'hui / le jour choisi) : validées ? | porteur |
| 7 | Séance passée non faite (« Pas démarrée ») dans le calendrier : disque gris suffisant, ou ambre comme dans l'Historique ? | PO |
