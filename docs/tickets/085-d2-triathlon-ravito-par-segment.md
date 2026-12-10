# Ticket 085-d2 — Triathlon : ravito par segment

- **Statut** : À faire
- **Taille** : M
- **Dépendances** : 085-d1
- **Parent** : 085-d (découpage de l'architecte, `docs/revues/2026-12-10-085d-architecte.md` § 5 et § 8)
- **Sources** : maquette `docs/design/085-triathlon.md` § 3 (décision du porteur n° 4 : un écran à sélecteur) ; revue du PO `docs/revues/2026-12-10-085d-po.md` ; revue de l'architecte § 5 (elles priment sur la maquette).

## Objectif
Composer le ravito d'un triathlon dans un seul écran « Composer le ravito » à sélecteur Vélo · bidon / Course · flasque, avec les cibles de chaque segment et un seul enregistrement.

## Critères d'acceptation
- [ ] Ravitaillement proposé par segment avec son contenant (`session_item.segmentPosition`) (CA 8 de la fiche 085-d).
- [ ] Sélecteur Vélo / Course seulement, « bidon » / « flasque » lus dans le catalogue des sports (aucun texte en dur selon le nom du sport) ; options ≥ 64 dp ; état de chaque segment (« Dans la cible », « À composer », « Rien à prendre ») = couleur + icône + mot.
- [ ] Cibles par segment : `SegmentTargets.of(session, segments)` (recalcul de `MultisportEngine` depuis `inputsJson` + `paramsJson`, `segment.compositionTargets()`) ; cibles enregistrées du `MultisportDetailsSnapshot` prioritaires si le recalcul diffère (tolérances de `SavedSessionIntakes`).
- [ ] `FuelingViewModel` : segment sélectionné, lignes, cibles et évaluation par segment ; `PlanComposer` inchangé, appelé avec les cibles du segment affiché ; changer de segment ne perd pas la saisie de l'autre.
- [ ] « Proposer un plan » ne touche que le segment affiché ; pour la course, il déduit du stock suivi (ticket 050) les quantités déjà prévues pour le vélo (test).
- [ ] « Enregistrer le plan » enregistre les deux segments (`replacePlan`, chaque produit avec son `segmentPosition`) ; actif même si un seul segment est composé ; quitter avec des changements non enregistrés : dialogue existant.
- [ ] Rouvert, chaque produit revient dans son segment.
- [ ] Modèles (ticket 029) : appliquer / enregistrer un modèle agit sur le segment affiché.
- [ ] Segment sans prise (course d'un S) : `EmptyState` « Rien à emporter pour la course : bois selon ta soif. » et pastille « Rien à prendre ».
- [ ] Ouverture sur le premier segment « À composer » (sinon Vélo).
- [ ] « Composer le ravito » proposé pour un triathlon enregistré avec des prises (résultat, accueil).
- [ ] Parcours d'une séance simple inchangé (tests UI existants verts).

## Textes du PO à reprendre (revue des points du 085-d1, point 1 — `docs/revues/2026-12-10-085d1-po-points.md`)
- [ ] `fueling_tri_run_nothing` : « Pas de glucides pour la course. Eau : environ %1$s mL, selon ta soif. » (eau du moteur pour la course). « Rien à emporter pour la course : bois selon ta soif. » seulement si eau **et** sodium de la course valent 0.
- [ ] Même règle pour un vélo sans glucides d'un triathlon court : l'eau et le sodium du segment restent chiffrés, comme sur la carte du résultat (085-d1).
