# BUG-094 — « Ajoute de l'eau à tes favoris » alors qu'une eau minérale est en favori

- **Statut** : corrigé (01/12/2026, branche `feature/055-conseil-favori-eau`) — constaté pendant la revue et QA du ticket 055 le 01/12/2026 (PR #61, avant merge).
- **Gravité** : mineure (texte de conseil contradictoire ; plan correct, sûr et inchangé).
- **Lié à** : ticket 055 (définition de l'eau plate, `FuelItem.isPlainWater`).

## Étapes
1. Favoris : ISO ta (30 g, 0 mg, 750 mL), ISO ta sodium (30 g, 200 mg, 750 mL), Gaume (15 g), barre (20 g), Protein bar X (20 g, 200 mg), et une **eau minérale** saisie avec son sodium réel : boisson, 0 g, **5 mg**, 500 mL (une eau peu minéralisée contient environ 5 à 20 mg de sodium par litre).
2. Séance de 45 min à 20 °C (course facile, profil moyen), 30 g/h.
3. « Proposer un plan ».

## Attendu
Pas de conseil « Ajoute de l'eau à tes favoris » : l'utilisateur en a déjà une. Une eau très peu salée compte comme une eau plate, ou bien le texte ne demande pas d'« ajouter de l'eau » à quelqu'un qui en a une.

## Obtenu
Plan : ISO ta sodium 250 mL + Gaume (25 g, 250 mL, 67 mg). Raisons : `WATER_ABOVE_TARGET`, `CARB_TARGET_NOT_REACHED`, `SODIUM_TARGET_NOT_REACHED`, **`ADD_PLAIN_WATER_FAVORITE`** (« Ajoute de l'eau à tes favoris pour mieux ajuster les glucides et le sodium. »).

Tests dans `engine/src/test/kotlin/app/fuel/engine/composition/ProposalPlainWaterAdviceQaTest.kt` :
- `BUG-094 no advice to add water when a low-sodium water is a favorite` : `@Disabled("BUG-094 …")`, échoue si réactivé ;
- `BUG-094 observed - advice with a low-sodium water favorite` : constat actuel, passe.

Lors d'un balayage exploratoire (3 000 tirages, non conservé dans les tests), une eau à 5 mg / 500 mL en favori a laissé le conseil s'afficher 128 fois.

## Cause
`FuelItem.isPlainWater` (`engine/src/main/kotlin/app/fuel/engine/composition/CompositionModel.kt:32`) exige un sodium **strictement nul**. Une eau minérale saisie avec son sodium n'est pas une eau plate : la condition 2 du conseil est vraie. L'eau fictive (plus grande, sans sodium, essayée en premier, voir BUG-093) donne alors un plan « meilleur ».

## Piste (developpeur, à trancher avec le PO)
- Compter comme eau plate une boisson sans glucides dont le sodium est faible (par exemple moins de 100 mg/L, ou en dessous du seuil d'une « eau salée » utile) ;
- ou ne pas donner le conseil dès qu'un favori est une boisson sans glucides.

## Correction (developpeur, 01/12/2026)
Choix du chef de projet : une « eau plate » est une boisson **sans glucides** dont le sodium ne dépasse pas **50 mg/L**.
- `FuelItem.isPlainWater` : `isDrink && carbsGrams == 0 && sodiumMg ≤ 50 × waterMl / 1 000`. La constante est `FuelItem.PLAIN_WATER_MAX_SODIUM_MG_PER_LITER`. Elle sert seulement au conseil du ticket 055 : plans, jauges et `ENGINE_VERSION` (6) ne changent pas.
- Constat (eau minérale de 5 mg pour 500 mL, soit 10 mg/L, en favori) : plus de conseil.
- Tests :
  - `ProposalPlainWaterAdviceQaTest`, `BUG-094 no advice to add water when a low-sodium water is a favorite`, réactivé : il vérifie aussi les limites (25 mg pour 500 mL est une eau plate, 30 mg ne l'est pas) ;
  - `ProposalPlainWaterAdviceTest`, `plain water is a drink without carbs and at most 50 mg of sodium per liter` ;
  - appli : `FuelingPlainWaterAdviceTest` Q-055-A5.
- Le test « observed » est supprimé.
