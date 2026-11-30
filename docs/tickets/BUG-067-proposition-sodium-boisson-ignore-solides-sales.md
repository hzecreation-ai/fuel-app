# BUG-067 — Proposition : la boisson salée est choisie sans compter le sodium des solides, le sodium finit au-dessus de la cible

- **Statut** : corrigé (BUG-042, developpeur, 30/11/2026) ; ouvert par la QA le 30/11/2026 (revue de BUG-042)
- **Gravité** : majeure (cœur de l'appli : régression de la correction BUG-042 sur certains jeux de favoris, plafonds respectés)
- **Lié à** : BUG-042 (choix des produits selon le sodium), 006, BUG-030, BUG-068

## Constat
Depuis BUG-042, à chaque ajout, `PlanComposer.proposePlan` prend, parmi les produits comparables, celui qui rapproche **à cet instant** le sodium de la cible. L'étape eau passe en premier : elle remplit le sodium avec la boisson salée, sans savoir que les barres ou les gels, indispensables aux glucides, en apporteront ensuite. Ensuite, entre deux gels comparables, le gel salé peut encore être pris alors que d'autres gels suivront.

Le sodium finit alors **au-dessus de la cible**, parfois loin, et plus loin qu'avant la correction, à glucides et eau égaux. Aucune comparaison n'est faite avec le plan obtenu sans préférence sodium. Le second essai (« boisson choisie sur le sodium seul ») est comparé au premier, mais le premier n'est jamais comparé à l'ordre habituel.

## Étapes pour reproduire
1. Séance de 3 h, 20 °C, 50 %, profil et salinité moyens, 70 kg : cibles 180 g de glucides (60 g/h), 900 mL d'eau et 765 mg de sodium.
2. Favoris : eau plate 500 mL (0 g, 0 mg), eau salée 500 mL (0 g, 250 mg), barre salée 30 g et 100 mg.
3. « Proposer un plan ».

## Attendu
Un sodium au moins aussi proche de la cible qu'avant la correction, à glucides et eau égaux : ici 600 mg (eau plate 1 000 mL et 6 barres), soit 78 % de la cible.

## Obtenu
Eau salée 1 000 mL (500 mg) et 6 barres (600 mg), soit **1 100 mg (144 %, jauge « au-dessus »)**. Les glucides (180 g) et l'eau (1 000 mL) sont identiques.

Autres cas relevés :
- **Course de 1 h 30 à 31 °C** (gros transpireur) : favoris gel 22 g / 50 mg, gel électrolytes 22 g / 200 mg, flasque eau 500 mL, flasque électrolytes 500 mL / 400 mg, pastille 200 mg. La cible est de 1 325 mg. Les flasques électrolytes apportent 1 200 mg. Le premier gel est le gel électrolytes, plus proche à cet instant (1 400 mg contre 1 250 mg), puis 2 gels nature. Total : **1 500 mg (113 %)**, alors que 3 gels nature donnaient 1 350 mg (102 %).
- **Tirage aléatoire** (4 h, 120 g/h, cible de 2 400 mg) : eau salée sans glucides à l'étape eau (≈ 2 386 mg), puis 14 barres à 175 mg. Total : **4 836 mg (201 %)**, contre 2 450 mg avant. Glucides et eau identiques. Le sodium reste sous 1 500 mg/h.

## Mesure (tests de propriétés, 2 700 tirages avec estimation hydratation)
Le sodium est plus près de la cible qu'avant dans 259 tirages et plus loin dans 34. À glucides et eau égaux, il est plus loin dans 10 tirages sur 2 445 (dont ceux de BUG-068).

## Piste (developpeur)
Garder la règle de BUG-042, mais **comparer le plan final à celui de l'ordre habituel** (sans préférence sodium), comme pour le second essai. On ne retient la préférence sodium que si elle rapproche réellement le sodium de la cible, sans éloigner les glucides ni l'eau. Une autre piste : à l'étape eau, viser la cible de sodium moins le sodium que les solides apporteront.

## Tests
- `engine/.../composition/ProposalSodiumPropertiesTest.kt` :
  - `P-042-5` (`@Disabled`, à réactiver) ;
  - `BUG-067 observed…` (comportement actuel, à inverser une fois corrigé).
- `app/.../fueling/ProposalSodiumRealisticCasesTest.kt` :
  - `hot run 1 h 30 - sodium in range` (`@Ignore`, à réactiver) ;
  - `hot run 1 h 30 - observed sodium above the target (BUG-067)` (à inverser).

## Correction (developpeur, 30/11/2026, dans BUG-042)
Le plan de l’ordre habituel (sans préférence sodium, celui d’avant BUG-042) sert désormais de référence. Les essais avec préférence sodium (boisson seule, solides seuls, ou les deux) ne le remplacent que s’ils ne dégradent ni les glucides ni l’eau et que leur sodium est meilleur. Détail dans la fiche BUG-042, section « Reprise après revue, QA et recette ».
- Cas de la fiche : eau plate gardée, 600 mg (comme avant BUG-042).
- Course de 1 h 30 à 31 °C : flasque électrolytes et 3 gels nature, 1 350 mg (102 %).
- `P-042-5` réactivé et vert ; tests « observés » inversés.
