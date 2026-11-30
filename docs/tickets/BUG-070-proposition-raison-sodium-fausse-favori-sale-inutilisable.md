# BUG-070 — Proposition : raison sodium encore fausse quand le seul favori salé ne peut pas être proposé

- **Statut** : corrigé (BUG-042, developpeur, 30/11/2026) ; ouvert par la QA le 30/11/2026 (revue de BUG-042)
- **Gravité** : mineure (texte d'explication trompeur ; plan inchangé)
- **Lié à** : BUG-042 (constat 2 : diagnostic faux), 028 (CA5 : pas de boisson imposée sous 60 min)

## Constat
Depuis BUG-042, `SODIUM_TARGET_NOT_REACHED` s'affiche dès qu'un favori contient du sodium : « Sodium sous la cible : avec tes favoris, plus de sel t'éloignerait de la cible ou dépasserait un plafond. » Or certains favoris salés ne sont **jamais proposés** par le moteur, et ce n'est dû ni à la cible ni à un plafond :
- une boisson, pour une sortie de moins de 60 min : l'étape eau est sautée (028), et une boisson sans glucides n'entre pas dans l'étape glucides ;
- une barre ou un gel salé, quand la cible de glucides est de 0 g : l'étape glucides est sautée, et l'étape sodium ne prend que les pastilles.

Le message affirme alors une chose fausse : plus de sel rapprocherait de la cible, sous les plafonds.

## Étapes pour reproduire
1. Séance de 45 min, 20 °C, 50 %, profil et salinité moyens : cible de sodium d'environ 190 mg, glucides 40 g/h.
2. Favoris : gel 25 g sans sodium, boisson électrolytes 500 mL (0 g, 300 mg).
3. « Proposer un plan ».

## Attendu
Une raison vraie, par exemple : « Sodium sous la cible : sur une sortie courte, aucune boisson n'est proposée ; ajoute une pastille de sel en favori si besoin. » Ou bien pas de raison « plafond ». Libellé à valider par le PO.

## Obtenu
Le plan est un gel, avec 0 mg de sodium. La raison affichée est `SODIUM_TARGET_NOT_REACHED` (« plus de sel t'éloignerait de la cible ou dépasserait un plafond »), alors que 250 mL de la boisson (150 mg) rapprocheraient le sodium de la cible.

## Piste (developpeur)
Tester « un favori salé **utilisable** » plutôt que « un favori salé » : boisson seulement si l'étape eau a lieu, et solide salé seulement si l'étape glucides a lieu ou s'il s'agit d'une pastille. Sinon, émettre `NO_SODIUM_FAVORITE` ou une raison dédiée.

## Tests
`engine/.../composition/ProposalSodiumPropertiesTest.kt` : `BUG-070 observed - sodium reason is wrong when the salty favorite is not usable`. Comportement actuel, à inverser une fois corrigé.

## Correction (developpeur, 30/11/2026, dans BUG-042)
Un favori salé ne compte que s’il peut être proposé : pastille (toujours), boisson si l’étape eau a lieu, produit sucré salé (gel, barre, boisson sucrée) si la cible de glucides n’est pas nulle. Sinon, nouveau motif `SODIUM_FAVORITE_NOT_USABLE` : « Sodium sous la cible : tes favoris salés ne sont pas proposés pour cette séance (boisson sur une sortie courte, ou aliment salé sans cible de glucides). Ajoute en favori une pastille de sel si besoin. » (texte à relire par le PO). Test inversé : `BUG-070 sodium reason is true when the salty favorite is not usable`.
