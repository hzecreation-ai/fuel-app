# Ticket 085-d1 — Triathlon : saisie, résultat, enregistrement

- **Statut** : À faire
- **Taille** : L−
- **Dépendances** : 085-c (moteur v10, fusionné) ; maquette `docs/design/085-triathlon.md` et décisions du porteur du 10/12/2026
- **Parent** : 085-d (découpage de l'architecte, `docs/revues/2026-12-10-085d-architecte.md` § 8)
- **Sources qui priment sur la maquette** : revue du PO `docs/revues/2026-12-10-085d-po.md` (intensités préremplies, bornes, 15 textes corrigés) et revue de l'architecte `docs/revues/2026-12-10-085d-architecte.md` (décisions techniques § 1 à § 7).

## Objectif
Saisir un triathlon à la main, le calculer avec `MultisportEngine`, afficher son résultat et son détail, l'enregistrer en `MULTISPORT` avec ses segments, le rouvrir et le modifier. **Invisible en production** : aucune tuile « Triathlon » dans le choix du sport (085-d4) ; les écrans ne sont atteignables que par les tests. Ni ravito (085-d2) ni horaires (085-d3).

## Critères d'acceptation

### Saisie (maquette § 1, PO § 1, § 2, § 4, porteur 10/12)
- [ ] Aucune tuile « Triathlon » dans le groupe Sport ni dans le profil ; le formulaire triathlon n'est ouvert que par les tests (entrée du ViewModel, ou séance `MULTISPORT` enregistrée).
- [ ] Format : aucun choix à l'ouverture (aide « Choisis un format… ») ; options **S, M, L, XXL, Libre** ; la section « Enchaînement » n'apparaît qu'après un choix ; résumé exact (« Sprint · 750 m · 20 km · 5 km · environ 1 h 30 », « Olympique · … · environ 2 h 45 », « Mi-distance · … · environ 5 h 50 », « Distance complète · 3,8 km · 180 km · 42,2 km · environ 12 h 30 ») avec « environ » calculé à partir des durées préremplies.
- [ ] Préremplissage exact de la fiche 085-a (ex. M : 32 / 4 / 75 / 2 / 52 min ; 1,5 / 40 / 10 km) et intensités du PO : S et M « Type de séance · Compétition » (natation, course ; vélo sans FTP), vélo IF 0,90 (S) / 0,85 (M) ; L « Seuil », IF 0,78 ; XXL « Tempo », IF 0,70. Libre : T1 4 min, T2 2 min, durées sportives vides, modes par défaut du formulaire.
- [ ] Changer de format remplace durées, distances, transitions **et intensités** ; si une de ces valeurs a été modifiée, dialogue « Remplacer par le format … ? » (texte du PO) avec « Remplacer » / « Annuler » ; « Libre » ne remplace rien. Passer de S à XXL sans rien modifier remplace l'intensité (vélo IF 0,70 ou Tempo sans FTP ; natation et course Tempo).
- [ ] Segments dans l'ordre Natation, T1, Vélo, T2, Course à pied, sans aucun moyen de les déplacer.
- [ ] Un seul segment sportif ouvert à la fois ; replier ne perd rien ; résumé replié « durée · distance · intensité » (« Durée à saisir » si vide).
- [ ] Natation : Durée, Distance, Intensité (Effort ressenti / Type de séance) seulement ; aucun champ de lieu, d'eau, de combinaison ni de ravitaillement. Vélo : modes d'intensité identiques à une séance vélo (avec / sans FTP). Course : Effort ressenti / Type de séance.
- [ ] T1 / T2 : compteur de 1 à 30 min, pas de 1, « − » désactivé à 1, « + » à 30, aide « De 1 à 30 min. » à la borne ; aucune autre saisie.
- [ ] Total « … au total » = somme des 5 durées, mis à jour à chaque saisie.
- [ ] Météo saisie une seule fois (« Météo · pour toute la séance ») ; ligne « Ton profil » (poids, sudation, intestin entraîné).
- [ ] Distance facultative, bornée par l'appli (natation ≤ 10 km, vélo ≤ 400 km, course ≤ 100 km, > 0) ; jamais envoyée au moteur (aucune erreur « trail ») ; enregistrée dans `session_segment.distanceKm` et restituée à la réouverture. Durée de la natation ≤ 6 h (contrôle de l'appli) ; vélo et course : bornes du moteur.

### Erreurs (architecte § 1, maquette § 1.7)
- [ ] Format non choisi et « Calculer » : erreur sous le groupe Format.
- [ ] Erreur du moteur située sur son segment (`TriathlonErrors.locate`, relance de `SessionEngine` par segment seulement si `Invalid`) : segment ouvert, erreur sous le champ, « À corriger » sur les autres segments en erreur ; erreur d'un segment sans champ : bloc « À corriger » préfixé (« Vélo : … ») ; erreur commune à plusieurs segments : une seule fois ; `MULTISPORT_INCONSISTENT` : bloc, texte seul. La saisie n'est jamais effacée.
- [ ] Test d'équivalence : pour les 11 cas `tri-invalid` de `multisport.jsonl` et des saisies fabriquées, l'union des erreurs localisées = les erreurs de `MultisportEngine`.

### Résultat et détail (maquette § 2, PO § 3, architecte § 2)
- [ ] En-tête « Triathlon · M · 2 h 45 », bloc « Sur tout le triathlon » (totaux sans valeur par heure), « Rien à prendre pendant la natation, T1 et T2. ».
- [ ] Une carte par segment dans l'ordre ; natation, T1, T2 « Rien pendant » sans valeur ; vélo et course : besoin par heure et total, « Dont N g reportés de la natation… » si rattrapage, fenêtres lues dans `segment.schedule`, plafond de la course (`TRI_RUN` / `TRI_RUN_TRAINED`), format court ; segment sans glucides : « Rien à prendre » + « Bois selon ta soif. » (S : course).
- [ ] Triathlon ≤ 75 min : « Rien à prendre » en tête avec le texte corrigé du PO.
- [ ] Rattrapage limité au-delà de 10 g : bloc « Report de la natation limité » avec les chiffres du moteur ; avertissements de chaleur une seule fois ; **jamais** `CAPPED_AT_SOFT_CAP` en bloc ; aucun texte ni carte accompagnateur.
- [ ] Avant / Après une seule fois ; collation « Entre 1 h et 15 min avant le départ ».
- [ ] Détail : une section par segment sportif (étapes du segment) puis « Tout le triathlon » (report de la natation, plafond total « non atteint ici » / « Appliqué : vélo et course réduits », besoin de la nage) ; origine du plafond par `TriathlonResultModel.capOrigin` (`TRI_SHORT_FORMAT`, `TRI_RUN`, `TRI_RUN_TRAINED`, sinon celle d'une séance simple ; jamais `METHOD` pour une course plafonnée par `RUN_CAP`) ; avec `TOTAL_CAP`, pas de mention « plafonné à N g/h » (test à paramètres abaissés).

### Enregistrement, réouverture, modification (architecte § 4, § 6, § 7)
- [ ] « Enregistrer la séance » : `session.format = MULTISPORT`, `session.sport` = vélo, durée et cibles = totaux, `session.distanceKm = null`, 5 segments (transitions sans sport ni intensité), `inputsJson` = `MultisportRequest`, `calcDetailsJson` = `MultisportDetailsSnapshot` (`formatVersion = 1`) ; nom par défaut « Triathlon M » (Libre : « Triathlon »).
- [ ] Rouverte (modification, « Voir les conseils ») : même saisie (distances comprises) et même résultat, **recalculé** depuis `inputsJson` + `paramsJson`.
- [ ] Modification : `updateMultisportCalculation` (une transaction : instantané et 5 segments remplacés, plan gardé, prises `PENDING` supprimées si les besoins changent, refus si la séance n'est plus modifiable) ; on ne passe jamais d'un triathlon à une séance simple ni l'inverse.

### Une séance `MULTISPORT` ailleurs dans l'appli (architecte § 7, risque 2)
- [ ] « Composer le ravito » et « Horaires » non proposés pour un triathlon (085-d2, 085-d3) ; jamais « Carte accompagnateur ».
- [ ] `SessionCapabilities.canStart(session) = session.format == SINGLE`, lu par l'accueil, l'écran Horaires et la liste ; garde à l'entrée de la séance en cours qui refuse une séance `MULTISPORT`.
- [ ] Écrans qui lisent la séance comme simple (ravito, horaires, séance en cours, carte accompagnateur, replanification) : refus propre d'une séance `MULTISPORT` (test qui les ouvre avec un triathlon enregistré) ; `SessionTargets.of` refuse un triathlon (`require`).
- [ ] Icône `ic_sport_triathlon` (tracés de la maquette, « icône originale du projet ») et ligne « Triathlon · M · 2 h 45 » dans l'historique, l'accueil (« à venir ») et la fiche ; jamais l'icône ni le mot « Vélo » pour un triathlon.

### Transverses
- [ ] Aucun `strings*.xml` ne contient « Ironman » ni « 70.3 » (test, insensible à la casse).
- [ ] Tutoiement ; cibles ≥ 48 dp (options de format 48, lignes de segment ≥ 64, boutons du compteur 48 × 48) ; libellés sur icônes et boutons ; contrastes AA (rôles existants).
- [ ] Moteur et corpus inchangés (SHA-256 de `cases.jsonl` et `multisport.jsonl` v10) ; parcours d'une séance simple inchangé (tests UI existants verts).

## Hors périmètre
Tuile « Triathlon » et parcours complet (085-d4) ; ravito par segment (085-d2) ; Horaires à segments et migration 10 → 11 (085-d3) ; export / import et filtre « Triathlon » de l'historique (085-f) ; séance en cours (085-e).
