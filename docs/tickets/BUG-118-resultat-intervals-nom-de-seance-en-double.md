# BUG-118 — Résultat Intervals.icu : le nom de la séance est écrit deux fois

- **Statut** : ouvert, à trancher (designer / PO) — constaté en revue + QA du ticket 065 (PR #81)
- **Gravité** : mineure (cosmétique ; à 200 % le doublon coûte trois lignes et repousse le totem sous l'action)
- **Lié à** : ticket 065, ticket 022 (bandeau « Depuis Intervals.icu »), chaîne `result_from_intervals`

## Étapes
1. Branche 065, ouvrir le résultat d'une séance Intervals.icu nommée « Sortie longue des cols ».
2. Captures `065-resultat-intervals-clair-apres.png` et `065-resultat-intervals-clair-200-apres.png`.

## Attendu
Le nom n'apparaît qu'une fois : le 065 l'a mis en titre (`headlineSmall`), le bandeau de source n'a plus besoin de le répéter.

## Obtenu
Titre « Sortie longue des cols », puis bandeau « Depuis Intervals.icu · Sortie longue des cols · sam. 1 juin 9:30 ». À 200 % sur 360 dp, le titre (2 lignes) + le bandeau (3 lignes) font que seul le segment des glucides reste visible au-dessus de la paire d'actions.

## Piste
Bandeau de source sans le nom (« Depuis Intervals.icu · sam. 1 juin 9:30 ») : nouvelle chaîne dans `strings_result_j.xml`, `result_from_intervals` gardé pour les autres usages. Tests `IntervalsDirectResultTest` à adapter si le texte du bandeau y est vérifié.
