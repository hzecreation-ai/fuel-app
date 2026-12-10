# BUG-069 — Proposition : un produit « comparable » choisi pour le sodium fait sortir les glucides de la cible

- **Statut** : corrigé (BUG-042, developpeur, 30/11/2026) ; ouvert par la QA le 30/11/2026 (revue de BUG-042)
- **Gravité** : mineure (rare ; glucides 5 à 10 % plus bas ; plafonds respectés)
- **Lié à** : BUG-042 (décision D1 : « comparable » = glucides et eau à ± 10 % par pas)

## Constat
Avec D1, deux produits dont les glucides diffèrent de 10 % au plus sont interchangeables, et le plus proche du sodium cible l'emporte. Quand le plan est juste au bord de la zone des glucides, prendre le produit le moins riche fait **sortir les glucides de la cible**. Les glucides sont pourtant le premier critère du « meilleur choix » (analyse PO de BUG-042). Avant la correction, les glucides étaient dans la cible.

## Étapes pour reproduire
1. Séance de 30 min, 20 °C, 50 %, profil moyen, sueur peu salée : cibles 37,5 g de glucides (75 g/h) et 100 mg de sodium.
2. Favoris : gel A 34 g, 175 mg de sodium, fructose 1:0,8 ; gel B 32 g, 50 mg de sodium.
3. « Proposer un plan ».

## Attendu
Les glucides restent dans la cible : gel A, soit 34 g (91 %). Le sodium ne départage que des produits qui gardent les glucides dans la cible.

## Obtenu
Gel B : **32 g (85 %, « sous la cible »)**, avec la raison `CARB_TARGET_NOT_REACHED`. Le sodium passe à 50 mg pour une cible de 100 mg, au lieu de 175 mg.

Autre cas (1 h, cible de 130 g/h plafonnée à 120 g/h) : gels de 60 g / 75 mg et de 54 g / 175 mg. Le plan donne **114 g (88 %, sous la cible)** au lieu de 120 g (92 %) ; le sodium passe de 150 à 250 mg.

Sur 2 700 tirages aléatoires, les glucides sortent de la cible dans 6 tirages. Ils sont aussi un peu plus loin de la cible, tout en y restant, dans environ 120 tirages : c'est l'effet voulu par D1, à confirmer par le PO.

## Piste (developpeur)
Dans `ProposalState.fill`, n'accepter un produit comparable **que si le total après ajout reste dans la même zone** que celui du produit de référence. Autre option : garder la préférence sodium et refuser le plan final si les glucides sortent de la cible alors que le plan sans préférence les y gardait.

## Tests
`engine/.../composition/ProposalSodiumPropertiesTest.kt` : `BUG-069 observed - a comparable product moves carbs out of range`. Comportement actuel, à inverser une fois corrigé.

## Correction (developpeur, 30/11/2026, dans BUG-042)
Dans `ProposalState.fill`, un produit comparable ne remplace le choix habituel que s’il laisse le total dans la même zone (sous, dans ou au-dessus de la cible) ; sinon le choix habituel est gardé. En plus, un plan avec préférence sodium est refusé s’il fait sortir les glucides de la cible alors que le plan de l’ordre habituel les y gardait. Cas de la fiche : gel de 34 g, dans la cible. Test inversé : `BUG-069 a comparable product never moves carbs out of range`.
