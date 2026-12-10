# Ticket 085-d3 — Triathlon : écran Horaires à segments

- **Statut** : À faire
- **Taille** : M
- **Dépendances** : 085-d2 (les horaires dépendent des produits)
- **Parent** : 085-d (découpage de l'architecte, `docs/revues/2026-12-10-085d-architecte.md` § 6 et § 8)
- **Sources** : maquette `docs/design/085-triathlon.md` § 4 ; revue du PO `docs/revues/2026-12-10-085d-po.md` (textes `schedule_tri_bike_bounds`, `schedule_tri_run_bounds` corrigés) ; revue de l'architecte § 6 (elles priment sur la maquette).

## Objectif
Afficher et caler les horaires d'un triathlon dans l'écran Horaires commun, découpé en sections par segment, chacune avec ses règles lues dans le résultat du segment.

## Critères d'acceptation
- [ ] Écran Horaires : une section par segment avec sa règle (« rien pendant » ou « toutes les N min ») et ses bornes, lues dans les propriétés du sport du segment et dans les réglages d'échéancier du segment rendus par le moteur (`MultisportResult.<leg>.schedule` ; vélo : premiers glucides à 15 min, une prise reste possible jusqu'à la fin du vélo ; course : 10 / 15), jamais dans `scheduleFor(session.sport)` ni dans le nom du sport (CA 9 de la fiche 085-d). Test qui échoue si l'écran lit `scheduleFor(CYCLING)` pour le vélo.
- [ ] Titres exacts « Natation · rien pendant », « T1 · rien pendant », « Vélo · toutes les N min », « T2 · rien pendant », « Course · toutes les N min », avec les heures d'horloge.
- [ ] Prises de chaque segment calculées par `IntakeScheduler(segment.schedule)` sur sa durée, décalées du début du segment (`plannedOffsetSec` sur l'axe global), `segmentPosition` posé sur chaque prise.
- [ ] Compteur d'intervalle par segment (défaut `intervalFor(leg.sport, préférence)`, bornes du segment) ; « Recalculer » d'une section ne change que ses prises.
- [ ] Migration Room 10 → 11 automatique : `session_segment.intakeIntervalMin` et `hydrationRhythmMin` (`INTEGER NULL`), test de migration sur `10.json` (schéma 10 non modifié) ; `replaceSchedule` multisport dans une transaction (garde BUG-052) ; `session.intakeIntervalMin` / `hydrationRhythmMin` restent `null` pour un triathlon.
- [ ] Frise à 5 bandes (étiquette seulement si ≥ 40 dp), vue Liste au-delà de 130 % ; nombre du titre = somme des prises des sections = badges de la frise.
- [ ] Bidon sur le vélo, flasque sur la course (catalogue) ; aucune ligne de boisson en natation, T1, T2.
- [ ] Ajout / déplacement hors des bornes du segment refusé (« Dans ce segment, choisis une heure entre … et … »), contour corail et icône.
- [ ] Ni « Carte accompagnateur », ni « Démarrer » (jusqu'au 085-e).
- [ ] « Horaires » proposé pour un triathlon enregistré avec des prises.
- [ ] Parcours d'une séance simple inchangé (tests UI existants verts).

## Textes du PO à reprendre (revue des points du 085-d1, point 1 — `docs/revues/2026-12-10-085d1-po-points.md`)
- [ ] `schedule_tri_nothing_drink` : « Pas de glucides : bois selon ta soif (repère : %1$s mL). » (eau du moteur pour le segment). « Rien à prendre : bois selon ta soif. » seulement si eau **et** sodium du segment valent 0.
