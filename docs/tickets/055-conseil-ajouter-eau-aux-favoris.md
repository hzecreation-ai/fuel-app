# 055 — Conseiller d'ajouter de l'eau aux favoris

- **Statut** : à faire (faible priorité). Demandé par le porteur le 01/12/2026, sur proposition du PO (recette de BUG-082 et BUG-084).
- **Dépendances** : BUG-082, BUG-084.

## Contexte
Sur une sortie courte sans favori d'eau, par exemple 55 min, « Proposer un plan » couvre l'eau avec la boisson sucrée : 250 mL, dans la cible. Les glucides passent alors au-dessus de leur zone (25 g pour 19) et le sodium en dessous (67 mg pour 234). Le PO juge ce plan acceptable et meilleur que l'ancien, qui donnait 0 mL d'eau. Mais l'utilisateur voit deux jauges hors zone sans savoir quoi faire.

## Objectif
Quand aucun favori d'eau plate n'existe et qu'une boisson sucrée couvre l'eau en faisant sortir les glucides ou le sodium de leur zone, afficher la raison suivante (tutoyée) :
« Ajoute de l'eau à tes favoris pour mieux ajuster les glucides et le sodium. »

## Critères d'acceptation
- [ ] CA1 : la raison s'affiche dans le cas décrit (55 min, favoris sans eau plate), et seulement quand une jauge glucides ou sodium est hors zone.
- [ ] CA2 : elle ne s'affiche pas quand un favori d'eau plate existe, même à 0 en stock (dans ce cas, la raison stock de 052 s'applique).
- [ ] CA3 : le plan proposé ne change pas : seule la raison est ajoutée.
