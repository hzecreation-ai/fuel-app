# Ticket 026 — Accueil : séances Intervals.icu en bandeau horizontal compact avec mini-graphique

- **Statut** : terminé (fusionné, PR #12, 28–29/11/2026) ; était en revue — branche `feature/026-vignettes-intervals` ; codé **sans maquette préalable** à la demande du chef de projet (29/11/2026), d’après `docs/design/principes.md` : rendu à valider par le porteur sur les captures (CA5)
- **Taille** : M
- **Dépendances** : 022 (section « Séances à venir »), 025 (pré-calcul), 018 (client Intervals)
- **Réf.** : ENF-10, ENF-12 (originalité)

## Constat
La section Intervals.icu de l'accueil prend beaucoup de place (une carte par séance en liste verticale).

## Besoin (porteur)
- Une **liste horizontale** qui n'affiche que **3 séances** sous forme de **vignettes compactes**, plus une **4ᵉ vignette « Tout voir »**.
- Chaque vignette montre seulement : l'**icône du type de séance** (vélo, course…), la **durée**, et un **mini-graphique des étapes** de la séance (blocs d'intensité dans le temps, comme le profil d'entraînement d'Intervals.icu — référence fournie par le porteur). **Pas de logo Intervals.icu dans la vignette** (décision du porteur, 28/11/2026) : la section entière est identifiée Intervals.icu par son titre/en-tête ; le logo reste réservé aux blocs des séances enregistrées (section « Séances prévues », 022 CA8).
- « Tout voir » ouvre une vue **planning de la semaine** (7 jours) avec toutes les séances Intervals.icu à venir, même présentation compacte, groupées par jour.
- En dessous reste la section « Séances prévues » (séances enregistrées dans l'appli).

## Critères d'acceptation
- [ ] CA1 : bandeau horizontal défilable de 3 vignettes max + vignette « Tout voir » (icône), hauteur réduite par rapport à la liste actuelle ; un appui sur une vignette garde le comportement du 022 (résultat calculé direct, 025 pour l'instantanéité).
- [ ] CA2 : mini-graphique dessiné à partir des étapes de la séance (`workout_doc` / étapes de l'événement Intervals.icu : durée, intensité % FTP ou zone, répétitions) — vérifier les champs exacts dans la doc OpenAPI officielle ; couleur par zone d'intensité (palette du design system), barres proportionnelles à la durée ; séance sans étapes ⇒ graphique neutre (barre unie) sans erreur.
- [ ] CA3 : « Tout voir » ⇒ écran « Semaine » : jours en en-tête (aujourd'hui → J+6), séances du jour en vignettes, jour sans séance indiqué ; même règles réseau/cache que le 022 (pas de requête supplémentaire non nécessaire).
- [ ] CA4 : accessibilité : chaque vignette lue d'un seul tenant (« Vélo, 1 h, endurance avec accélérations » ; l'origine Intervals.icu est annoncée une fois par l'en-tête de la section) ; le graphique a une description textuelle ; cibles ≥ 48 dp ; mode sombre.
- [ ] CA5 : style **original** (pas de copie visuelle d'Intervals.icu : formes, couleurs et mise en page propres à l'appli, ENF-12) ; maquette `docs/design/026-*.md/.svg` validée par le porteur avant code.
- [ ] Tests : conversion étapes → segments du graphique (répétitions, rampes, absence d'étapes), Compose (bandeau, « Tout voir », semaine).

## Réalisation
- **Données** (`:network`) : `workout_doc` ajouté aux `fields` demandés. La doc OpenAPI officielle (https://intervals.icu/api/v1/docs, lue le 29/11/2026) le déclare comme **objet libre sans schéma** ; les champs utilisés sont ceux décrits sur le forum officiel (« API access to Intervals.icu ») : `steps[]`, `duration` (s) ou `distance` (m), `reps` + `steps` imbriquées, `ramp`, `freeride`, cibles `power` / `hr` / `pace` (`value` ou `start`/`end`, `units` : `%ftp`, `w`, `power_zone`, `%lthr`, `%hr`, `hr_zone`, `%pace`, `pace_zone` ; sans unité : `%ftp`). `workout_doc` est lu à part (`JsonElement`) : un document inattendu donne un profil vide sans écarter la séance.
- `WorkoutProfile` (pur, testé) : étapes → `WorkoutSegment` (durée, intensité en % du seuil au début/à la fin) ; répétitions dépliées (bornées à 50, 4 niveaux, 300 segments), rampes gardées, plage sans rampe = milieu, watts → % FTP de l'événement, zones → milieu de zone, FC → zone FC → milieu de zone, étape en distance → durée via la vitesse moyenne de la séance (3 m/s par défaut) ; étape libre/sans cible ⇒ segment neutre. Zones 1-7 (bornes 55/75/90/105/120/150 % FTP), zone dominante (temps) et zone max. `PlannedWorkout.segments` (défaut vide).
- **Accueil** (`UpcomingTiles.kt`) : bandeau horizontal défilable de 3 vignettes max (120 dp de large, 88 dp de haut sans pastille) + « Tout voir » ; vignette = icône du sport, durée, mini-graphique (pas de logo Intervals.icu). Graphique original : barres à coins arrondis séparées d'1 dp, largeur ∝ durée, hauteur ∝ intensité (plafond 150 %), rampes en trapèze, couleurs de la palette validée (zones 1-2 vert clair, 3 vert sapin, 4 ocre « sous la cible », 5+ rouge ; ambre non utilisé, réservé au ravito) ; sans étapes : barre unie neutre. La hauteur double la couleur (règle couleur des principes).
- **Semaine** (`UpcomingWeekScreen`, route `home/week`) : aujourd'hui → J+6, séances du jour en vignettes, « Aucune séance » sinon ; même `HomeViewModel` que l'accueil (entrée de pile de l'accueil) ⇒ même cache, **aucune requête de plus** ; tant que rien n'est reçu, « Chargement… » ou l'erreur au lieu d'une semaine vide.
- Appui sur une vignette (accueil ou semaine) : inchangé (séance enregistrée ⇒ Ravito, sinon résultat direct 022 / pré-calcul 025), logique factorisée dans `FuelApp.upcomingRoute`.
- Accessibilité minimale : vignette = un seul nœud bouton lu d'un tenant (« Vélo, 1 h 30, Sweet spot 3 × 15, profil zone 3, jusqu'à zone 4. Aujourd'hui 18 h 00. Appuyer pour calculer. »), origine annoncée par l'en-tête de section seulement ; graphique décrit (« profil zone 2, jusqu'à zone 5 » / « profil non détaillé ») ; cibles ≥ 48 dp ; mode sombre via la palette.
- Retirés (remplacés par le bandeau) : liste de cartes de l'accueil, repli « Voir les N autres » (l'état reste aussi dit dans la description de la vignette).
- **Pastilles visibles** (ajout demandé) : « Course A/B/C », puis « Déjà enregistrée » (prioritaire) ou « À compléter », 10 sp, une ligne sous l'en-tête ; les vignettes du bandeau gardent une même hauteur (`IntrinsicSize.Max`). Lecture de `workout_doc` bornée aussi en étapes visitées (5 000) contre les répétitions imbriquées vides.

## Points à valider par le porteur
- Rendu visuel (captures `docs/captures/026-bandeau.png`, `026-semaine.png`) faute de maquette préalable.
- La vignette ne montre ni jour ni heure (conforme au besoin) : le jour n'est visible que dans la semaine.
- L'inclusion de `workout_doc` dans la réponse filtrée par `fields` n'a pas pu être vérifiée sans clé : sans lui, les vignettes affichent la barre unie (pas d'erreur).

## Comment tester
- `./gradlew :network:testDebugUnitTest --tests "*WorkoutProfileTest"` (répétitions, rampes, plages, unités, absence d'étapes, document illisible, bornes).
- `./gradlew :app:testDebugUnitTest --tests "*HomeUpcomingScreenTest"` (bandeau 3 max + « Tout voir », description, cibles, semaine J → J+6 avec jours vides, retour).
- Captures : `FUEL_CAPTURES_DIR=docs/captures ./gradlew :app:testDebugUnitTest --tests "*UpcomingTilesCaptureTest"`.
- Sur appareil : accueil connecté à Intervals.icu ⇒ bandeau ; « Tout voir » ⇒ semaine ; appui ⇒ résultat direct.
