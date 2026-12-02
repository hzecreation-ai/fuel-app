# BUG-131 — Frise des horaires : « Eau : 2 bidons… » alors que le bidon contient une boisson sucrée

- **Statut** : ouvert — à trancher par le PO (constaté en revue + QA du ticket 070, PR #88, 02/12/2026)
- **Gravité** : mineure (libellé ; pas de risque de calcul, mais risque de compréhension)
- **Lié à** : ticket 070 (CA3, hypothèse « Phrase de boisson » du développeur), 028 (boisson continue), `docs/design/024-j-specs.md` §2 `IntakeTimeline`

## Étapes
1. Plan de ravito avec une boisson d'effort (ex. fixture `TimelineFixtures.drink` : 1 000 mL portant 60 g de glucides et 500 mg de sodium), sortie vélo de 2 h 30.
2. « Caler les horaires », vue Frise.

## Attendu
Une phrase qui ne laisse pas croire que le bidon ne contient que de l'eau, par exemple « Boisson : 2 bidons, le premier fini vers 1:15. » ou le nom du produit (« Isotonique : 2 bidons… »).

## Obtenu
Sous la frise : « Eau : 2 bidons, le premier fini vers 1:15. Bois ~67 mL toutes les 10 min, en continu. », alors que la ligne « dont boisson en continu : 1 000 mL · 60 g de glucides · 500 mg de sodium » est affichée juste au-dessus (capture `070-frise-100-clair.png`). Un sportif peut croire qu'il faut remplir ses bidons d'eau plate et perdre 60 g de glucides du plan ; à l'inverse, avec de l'eau plate, « Eau : » est juste.

## Analyse
Le développeur a suivi la maquette (« Eau : … ») : la ligne est celle de l'hydratation (forme en arche = nutriment eau). Le texte vient de `R.plurals.timeline_drink_bottles` / `timeline_drink_flasks` (`res/values/strings_timeline_j.xml`), le repère du bidon prend déjà l'icône et l'accent du produit (`ContainerMarker`).

## Question au PO
- « Boisson : » dans tous les cas, ou nom du produit quand un seul produit remplit les bidons, ou « Eau : » seulement si la boisson n'a ni glucides ni sodium ?
Correctif attendu ensuite : simple changement de ressource (et du test `ScheduleTimelineJTest` CA3, `ScheduleTimelineQaTest` qui cherche « Eau : »).
