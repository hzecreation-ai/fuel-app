# Ticket 070 — Horaires des prises J (2/2) : frise des prises

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 058, 059, 060
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §2 (`IntakeTimeline`), §3.8 ; planche 2 écran 2 ; tickets 028 (boisson continue), 030 (frise)
- **Parallélisme** : en même temps que 069 (ce ticket possède `ScheduleTimelineView.kt` et `ScheduleTimeline.kt`, y compris le choix « Frise / Liste » et la carte de la prise choisie dans la vue Frise ; voir 069). Aussi en parallèle avec les autres écrans.

## Objectif
La frise de J : badges ambre des prises au-dessus de l'axe du temps, ligne de boisson dessous avec un repère en arche par bidon fini et une phrase, prise choisie en ambre plein et détaillée dessous.

## Périmètre
- `ScheduleTimelineView.kt` : `IntakeTimeline` (dans `feature/fueling/`), 120 dp de haut ; badges de prise (forme du nutriment principal, conteneur ambre, sélectionnée en ambre plein) avec cible ≥ 48 dp ; graduations ; ligne de boisson (repères en arche, phrase « Eau : 2 bidons, le premier fini vers 1:15 ») ; `ChoiceGroup` « Frise / Liste » (+ « Ajouter » sur la même rangée) ; carte de la prise choisie (bloc connecté : heure de course, heure d'horloge, contenu, paire « Déplacer » + « Supprimer »).
- Au-delà de 130 % de police : bascule automatique en vue Liste.
- `ScheduleTimeline.kt` (modèle pur) : inchangé, sauf ajout pur et testé si la maquette demande une information nouvelle.
- Garde-fou 061 : retrait de l'exception `ScheduleTimelineView.kt`.

## Critères d'acceptation
- [ ] CA1 : chaque prise de la frise est une cible ≥ 48 dp avec une description (« Prise de 1:00, gel 25 g ») ; deux prises proches restent séparables (règle d'écartement du 030 conservée).
- [ ] CA2 : prise choisie repérable sans la couleur (ambre plein + taille) ; ses actions sont les mêmes qu'en vue Liste.
- [ ] CA3 : la ligne de boisson donne en texte le nombre de bidons et l'heure du premier fini.
- [ ] CA4 : à plus de 130 % de police, la vue Liste s'affiche à la place de la frise (test `fontScale = 1.5`).
- [ ] CA5 : aucune couleur ni taille de texte en dur (garde-fou sans exception pour ce fichier).

## Tests existants impactés
`ScheduleTimelineScreenTest`, `ScheduleTimelineQaTest`, `ScheduleTimelineLayoutQaTest`, `ScheduleTimelineTest`, `ScheduleTimelineCaptureTest` : textes et descriptions conservés ; les seuils de mise en page (écartement, non-chevauchement) restent ceux du 030.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 150 % (bascule) : frise 6 prises, prise choisie, boisson continue → `docs/captures/070-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.
