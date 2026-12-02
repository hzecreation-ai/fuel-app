# Ticket 096 — Énergie d'une séance Intervals.icu : puissance moyenne déduite des blocs

- **Statut** : à faire — décision du porteur (02/12/2026, P1)
- **Taille** : S à M
- **Dépendances** : 018 / 022 (séances Intervals.icu), `WorkoutProfile` (lecture du `workout_doc`)

## Contexte
Source : étude métier du PO, `docs/revues/2026-12-02-etude-calcul-glucides.md`, §2.1 et P1.
Sans travail prévu (`joules`) fourni par Intervals.icu, le moteur part de l'IF et de la puissance **normalisée** (VI par défaut 1,0), ce qui gonfle l'énergie des séances fractionnées (+10 % sur la séance « Endurance + Strides 60min » du porteur : 575 kJ au lieu de 522 kJ). L'énergie doit partir de la puissance **moyenne**.

## User story
En tant que cycliste qui importe une séance structurée d'Intervals.icu, je veux que l'énergie soit calculée sur la puissance moyenne réelle des blocs, afin que ma cible ne soit pas gonflée par les fractions intenses.

## Critères d'acceptation
- [ ] CA1 : séance dont les blocs ont une cible en % FTP ou en watts, sans `joules` ⇒ travail prévu = FTP × moyenne pondérée des % × durée (± 1 %) ; rampe = moyenne début/fin, plage = milieu. Passé au moteur par `plannedWorkJoules` (aucun changement du moteur ni de ses tables). Le détail du calcul affiche la puissance moyenne déduite (texte au tutoiement, designer) et l'hypothèse `PLANNED_WORK_USED`.
- [ ] CA2 : cas de référence du porteur (60 min, FTP 210 W, IF 0,76, blocs donnant 145 W) ⇒ 26 g/h (± 1).
- [ ] CA3 : moins de 90 % de la durée en cibles de puissance, bloc libre, écart de durée de plus de 5 % ou VI implicite hors [1,0 ; 1,3] ⇒ calcul actuel, sans message d'erreur.
- [ ] CA4 : `joules` fourni par Intervals.icu ⇒ il prime sur la déduction.
- [ ] CA5 : l'IF reste celui d'Intervals.icu (pas de NP recalculée depuis les blocs).
- [ ] CA6 : tests sur fixtures (rampe, plage, répétitions imbriquées, cible en watts, cible en zone/FC → repli).

## Notes
- Vérifier sur un vrai appel si Intervals.icu remplit `joules` pour une séance planifiée (vide pour la séance du porteur).
- Conditions de validité (90 %, ± 5 %, VI 1,0–1,3) : choix du projet, à confirmer par l'architecte.
- L'IF 0,76 et 1 h donnent désormais 26 g/h (contre 29) : écart assumé avec Bike Fuel (décision du porteur).
