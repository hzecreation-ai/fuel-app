# BUG-068 — Proposition : une boisson légèrement salée empêche la pastille de sel

- **Statut** : corrigé (BUG-042, developpeur, 30/11/2026) ; ouvert par la QA le 30/11/2026 (revue de BUG-042)
- **Gravité** : majeure (le sodium passe de « dans la cible » à 29 % de la cible ; régression de BUG-042)
- **Lié à** : BUG-042, BUG-067, BUG-007 (plafond sodium à cible + 10 % à l'étape pastilles)

## Constat
À l'étape eau, BUG-042 préfère une boisson un peu salée à l'eau plate (même eau, mêmes glucides). Ce sodium partiel suffit à faire dépasser la cible + 10 % par la pastille. Or ce plafond est appliqué à l'étape pastilles (BUG-007). La pastille est alors refusée et le sodium reste très bas. Avant la correction, l'eau plate laissait la place à une pastille entière, et le sodium était dans la cible.

## Étapes pour reproduire
1. Séance de 1 h, 20 °C, 50 %, profil et salinité moyens, 70 kg : cibles 30 g de glucides, 300 mL d'eau et 255 mg de sodium.
2. Favoris : eau plate 500 mL, boisson légère 500 mL (0 g, 150 mg), pastille 250 mg, gel 25 g.
3. « Proposer un plan ».

## Attendu
Au moins aussi bien qu'avant : eau plate 250 mL, une pastille et un gel, soit **250 mg** (98 %, dans la cible).

## Obtenu
Boisson légère 250 mL (75 mg) et un gel, **sans pastille** : 75 + 250 = 325 mg dépasserait le plafond de 280,5 mg. Total : **75 mg** (29 %). Message affiché : « Sodium sous la cible : avec tes favoris, plus de sel t'éloignerait de la cible ou dépasserait un plafond. » Il est vrai à la lettre, mais le plan d'avant était meilleur.

## Piste (developpeur)
Même correctif que BUG-067 : comparer le plan final avec celui de l'ordre habituel, et garder le plus proche de la cible de sodium à glucides et eau égaux (ou non dégradés).

## Tests
`engine/.../composition/ProposalSodiumPropertiesTest.kt` :
- `BUG-068 observed - a lightly salted drink blocks the salt capsule` : comportement actuel, à inverser une fois corrigé ;
- `P-042-5` : `@Disabled`, à réactiver.

## Correction (developpeur, 30/11/2026, dans BUG-042)
Même correctif que BUG-067 : le plan de l’ordre habituel sert de référence et n’est remplacé que par un plan meilleur en sodium. Cas de la fiche : eau plate, pastille et gel, 250 mg (98 %). Test inversé : `BUG-068 a lightly salted drink no longer blocks the salt capsule`.
