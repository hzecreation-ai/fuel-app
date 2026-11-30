# BUG-071 — Proposition : la raison sodium ne dit pas que l'eau salée est écartée par le garde-fou des 2 solides par heure

- **Statut** : ouvert (QA, 30/11/2026, seconde passe de BUG-042)
- **Gravité** : mineure (texte d'explication incomplet ; plan correct et sûr, conforme à la décision du porteur)
- **Lié à** : BUG-042 (décision du porteur du 30/11/2026 : ≤ 2 solides/h pour l'échange boisson → eau salée), BUG-070 (diagnostic vrai)

## Constat
Quand le seul moyen d'apporter du sodium est d'échanger la boisson sucrée contre une eau salée, et que cet échange est refusé par le garde-fou `maxSolidsPerHourForDrinkSwap` (2 solides par heure), le plan reste à 0 mg de sodium. La raison affichée est `SODIUM_TARGET_NOT_REACHED` : « Sodium sous la cible : avec tes favoris, plus de sel t'éloignerait de la cible ou dépasserait un plafond. »

Cette raison est vraie à la lettre : 250 mL d'eau salée en plus dépasseraient le plafond d'eau. Mais elle ne dit pas l'essentiel : l'eau salée *à la place* de la boisson sucrée rapprocherait le sodium de la cible. Elle est écartée parce qu'il faudrait alors trop de gels ou de barres par heure. L'utilisateur voit 0 mg avec un favori salé et ne sait pas quoi changer : par exemple, une barre plus riche, ou une boisson sucrée et salée.

## Étapes pour reproduire
1. Séance de 3 h, 20 °C, 50 %, profil et salinité moyens, 70 kg : cibles 167 g, 900 mL, 765 mg (cas n° 1 de BUG-042).
2. Favoris : ISO ta (30 g, 750 mL, 0 mg), eau salée (0 g, 500 mL, 300 mg), Protein bar (20 g, 0 mg).
3. « Proposer un plan ».

Test existant qui fige ce comportement : `ProposalProductChoiceTest.a salty drink without carbs is refused above 2 solids per hour` (`engine/src/test/kotlin/app/fuel/engine/composition/ProposalProductChoiceTest.kt:177`).

## Attendu
Le plan reste le même (décision du porteur). La raison dit pourquoi l'eau salée n'est pas proposée. Par exemple : « Sodium sous la cible : ton eau salée demanderait plus de 2 gels ou barres par heure à la place de ta boisson sucrée. Une boisson sucrée et salée ou une pastille de sel conviendraient mieux. » Libellé à valider par le PO.

## Obtenu
ISO ta 1 000 mL et Protein bar × 6 : 160 g, 1 000 mL, **0 mg (0 %)**. Raisons : `WATER_ABOVE_TARGET` et `SODIUM_TARGET_NOT_REACHED` (« plus de sel t'éloignerait de la cible ou dépasserait un plafond »).

## Piste (developpeur)
Dans `PlanComposer.proposePlan`, retenir si un essai `ON_SODIUM` a été écarté **seulement** par `solidsKept` (`PlanComposer.kt:233`) et aurait amélioré le sodium. Si le sodium du plan final est sous la zone, émettre alors un motif dédié (par exemple `SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS`), avec la valeur lue dans `maxSolidsPerHourForDrinkSwap`.
