# BUG-080 — Motif « stock insuffisant » absent, et raison sodium fausse, quand le plan sans limite dépasse la cible sodium

- **Statut** : corrigé (ticket 050) — constaté pendant la revue et QA du ticket 050 le 01/12/2026, corrigé le même jour.
- **Gravité** : moyenne (le plan respecte bien le stock, mais l'explication affichée est fausse ; CA3 du ticket 050 « motif vrai » non tenu dans ce cas).
- **Lié à** : ticket 050 (proposition limitée au stock), BUG-042 / BUG-070 (raisons vraies).

## Étapes
Moteur, séance de 3 h à 60 g/h, hydratation 20 °C (cible sodium 765 mg). Favoris : gel 25 g, barre 40 g, barre salée 20 g / 200 mg, pastille 300 mg.
1. Stock : pastille 0, barre salée 2 (gel et barre non suivis). « Proposer un plan ».
2. Variante : les 4 favoris à 0.

Reproduit par `ProposalStockQaTest` > `Q-050-1b` (`@Disabled("BUG-080")`).

## Attendu
Le sodium est manqué à cause du stock (sans limite, le plan aurait du sodium) : motif `STOCK_INSUFFICIENT` en tête, la pastille (et la barre salée) citées, et pas de « Sodium sous la cible : avec tes favoris, plus de sel t'éloignerait de la cible ou dépasserait un plafond. ».

## Obtenu
1. Plan gel × 1 + barre × 4, **0 mg** de sodium ; raisons `[NO_DRINK_FAVORITE, SODIUM_TARGET_NOT_REACHED]`, **aucun motif stock**, `stockShortItemIds` vide. Le texte affiché dit que plus de sel éloignerait de la cible : faux (une pastille de 300 mg rapprocherait de 765 mg).
2. Plan vide ; `[STOCK_INSUFFICIENT, NO_DRINK_FAVORITE, SODIUM_TARGET_NOT_REACHED]`, produits cités gel, barre, barre salée : la pastille n'est pas citée et la raison sodium fausse reste.

## Cause
`PlanComposer.withStockDiagnosis` (`engine/.../composition/PlanComposer.kt:336`) ne compte un nutriment comme manqué à cause du stock que si le plan sans limite est **plus proche** de la cible. Ici le plan sans limite prend 9 barres salées (1 800 mg, au-dessus de la zone) : |765 − 1 800| > |765 − 0|, donc rien n'est attribué au stock, alors que le plan sans limite n'est pas sous la zone.

## Piste (essayée localement par la QA, puis retirée)
Compter aussi le nutriment comme manqué quand le plan sans limite n'est **pas sous la zone** :

```kotlin
if (target > 0.0 && mine < bottom - EPSILON &&
    (theirs >= bottom - EPSILON || abs(target - theirs) < abs(target - mine) - EPSILON)
) {
```

Avec ce changement, `Q-050-1b` passe et toute la suite `:engine:test` reste verte (dont `ProposalStockTest`, P-050-1 à 3, et les tests de non-régression BUG-042).

## Correction (developpeur, 01/12/2026, dans le ticket 050)
La piste de la QA est appliquée dans `PlanComposer.withStockDiagnosis` : un nutriment sous sa zone est manqué à cause du stock si le plan sans limite **n'est pas sous la zone** (même au-dessus de la cible) **ou** s'il est plus proche de la cible. Dans le premier cas, la raison habituelle du nutriment est retirée.
- Cas 1 : motif `STOCK_INSUFFICIENT` en tête, plus de raison sodium fausse, pastille et barre salée citées.
- Cas 2 (tout à 0) : même chose, la pastille est citée.
- `Q-050-1b` est réactivé et passe ; toute la suite `:engine` reste verte (`ProposalStockTest`, P-050-1 à 3, non-régression BUG-042).
