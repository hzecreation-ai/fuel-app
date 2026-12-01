# BUG-083 — Sortie de moins de 30 min : l'essai « glucides d'abord » est rejeté pour un seul solide, les glucides sortent de la zone

- **Statut** : corrigé (01/12/2026, dans la branche de BUG-082) — constaté pendant la revue et QA de BUG-082 le 01/12/2026.
- **Gravité** : moyenne (plan moins bon que celui disponible, sur le cas même de BUG-082, à la chaleur ; aucun plafond dépassé).
- **Lié à** : BUG-082 (essai « glucides d'abord »), BUG-042 (décision D2 : au plus 2 solides par heure).

## Étapes
1. Favoris du constat de BUG-082 : EAU (0 g, 750 mL), ISO ta (30 g / 750 mL), ISO ta sodium (30 g, 200 mg / 750 mL), Gaume (15 g), Protein bar (20 g), Protein bar X (20 g, 200 mg).
2. Sortie de **26 à 29 min**, à la chaleur (38 °C, 80 %, gros transpireur, effort « course ») : cibles 19 g, 130 à 145 mL, 110 à 123 mg. Plafond conseillé ≥ 250 mL.
3. « Proposer un plan ».

## Attendu
Protein bar X × 1 + EAU 250 mL : 20 g (dans la zone), 250 mL, 200 mg. C'est le plan obtenu à 30 min avec les mêmes favoris, et il ne compte qu'**un** solide, comme le plan retenu.

## Obtenu
ISO ta sodium 250 mL + Gaume : **25 g** (au-dessus de la zone, raison « glucides »), 250 mL, **67 mg** (sous la zone du sodium). Test : `ProposalShortSessionQaTest` « BUG-083 hot 28 min… » (désactivé, `@Disabled("BUG-083")`) :

```
expected: <{5=1.0, 6=0.3333333333333333}> but was: <{3=0.3333333333333333, 1=1.0}>
```

## Cause
`engine/src/main/kotlin/app/fuel/engine/composition/PlanComposer.kt:430` : l'essai n'est retenu que si `solidUnits / heures ≤ maxSolidsPerHourForDrinkSwap` (2). Un seul solide en 28 min fait 2,14 solides par heure : toute sortie de moins de 30 min qui demande un solide voit l'essai rejeté, même quand le plan de référence (eau d'abord) a autant de solides. La KDoc de `proposePlan` (`PlanComposer.kt:68-69`) annonce pourtant « sans dépasser 2 solides par heure (**sauf s'il n'en a pas plus que la référence**) » : cette exception n'est pas codée.

## Piste
Coder l'exception annoncée : accepter l'essai si `solidUnits(essai) ≤ solidUnits(référence)` ou si `≤ 2 par heure`. Puis réactiver le test.

## Correction (développeur, 01/12/2026)
Exception codée dans `PlanComposer.carbsFirst` : l'essai est accepté si `solidUnits(essai) ≤ solidUnits(référence)` **ou** s'il a au plus 2 solides par heure (`maxSolidsPerHourForDrinkSwap`, dont la KDoc est mise à jour). Le test `ProposalShortSessionQaTest` « BUG-083 hot 28 min… » est réactivé et passe : Protein bar X + EAU 250 mL. Les propriétés Q-042-4 et Q-082-P2 admettent la même exception (pas plus de solides qu'avant). Build complet vert.
