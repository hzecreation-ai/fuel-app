# BUG-084 — Glucides déjà dans la zone : la boisson sucrée salée est préférée à « eau + barre salée », sodium moins bon

- **Statut** : ouvert — constaté pendant la revue et QA de BUG-082 le 01/12/2026. Comportement antérieur à BUG-082 (même plan avec le moteur de develop, seuil mis à 0), rendu visible en sortie courte.
- **Gravité** : faible (aucun plafond dépassé, glucides et eau identiques ; seul le sodium est moins proche de sa cible).
- **Lié à** : BUG-042 (choix sur le sodium), BUG-082 (CA3 : « la boisson la plus adaptée »).

## Étapes
1. Favoris du constat de BUG-082 (EAU, ISO ta, ISO ta sodium, Gaume, Protein bar, Protein bar X).
2. Sortie de 45 min à la chaleur (38 °C, 80 %, gros transpireur, effort « course ») : cibles 19 g, 564 mL, 479 mg.
3. « Proposer un plan ».

## Attendu
EAU 500 mL + Protein bar X : 20 g, 500 mL, **200 mg** (sodium plus proche de 479 mg ; glucides et eau identiques, une barre de plus). C'est le plan que le porteur attend dans le constat de BUG-082 (eau seule quand une barre couvre les glucides).

## Obtenu
ISO ta sodium 500 mL seule : 20 g, 500 mL, **133 mg**. Test : `ProposalShortSessionQaTest` « BUG-084 hot 45 min… » (désactivé, `@Disabled("BUG-084")`) :

```
expected: <200.0> but was: <133.33333333333331>
```

Même chose à 55 min : EAU 500 mL + ISO ta sodium 500 mL (20 g, 1 000 mL, 133 mg) au lieu de EAU 1 000 mL + Protein bar X (20 g, 1 000 mL, 200 mg ; cible 850 mg).

## Cause
L'essai « glucides d'abord » de BUG-082 n'est lancé que si les glucides du plan habituel sont **hors** de la zone (`PlanComposer.kt:300`). Ici ISO ta 500 mL met déjà les glucides dans la zone ; les essais sodium de BUG-042 ne changent que la boisson (ISO ta → ISO ta sodium) ou départagent des solides comparables, jamais « eau plate + solide salé ».

## Piste (à trancher par le PO)
Lancer aussi l'essai « glucides d'abord » quand le sodium du plan habituel est hors de sa zone, avec les mêmes conditions d'acceptation (glucides dans la zone, eau pas plus loin, sodium meilleur, ≤ 2 solides par heure, stock). Le PO dit si « eau + barre salée » doit primer sur une boisson d'effort qui apporte les mêmes glucides.
