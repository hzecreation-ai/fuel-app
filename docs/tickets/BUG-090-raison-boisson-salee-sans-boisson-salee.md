# BUG-090 — Proposition : la raison « ta boisson salée… demanderait plus de 2 gels ou barres par heure » s'affiche sans aucune boisson salée en favori

- **Statut** : ouvert — constaté pendant la revue et QA de BUG-071 / BUG-084 le 01/12/2026 (PR #58, avant merge).
- **Gravité** : mineure (texte d'explication faux ; plan correct, sûr et inchangé).
- **Lié à** : BUG-071 (raison dédiée `SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS`), BUG-042 (décision D2 : au plus 2 solides par heure), BUG-070 (le diagnostic doit être vrai).

## Étapes
1. Séance de 3 h, 20 °C, 50 %, profil et salinité moyens (cas n° 1 de BUG-042) : cibles 167 g, 900 mL, 765 mg.
2. Favoris : ISO ta (30 g, 750 mL, **0 mg**), eau plate (0 g, 500 mL, **0 mg**), barre salée (20 g, 100 mg).
3. « Proposer un plan ».

## Attendu
Plan inchangé (ISO ta 1 000 mL + barre salée × 6 : 160 g, 1 000 mL, 600 mg, 78 %, sous la zone). La raison sodium ne parle pas d'une « boisson salée » que l'utilisateur n'a pas : raison générique `SODIUM_TARGET_NOT_REACHED`, ou un texte juste (par exemple « de l'eau à la place de ta boisson sucrée, avec plus de barres salées, demanderait plus de 2 gels ou barres par heure »). À trancher par le PO.

## Obtenu
Raisons : `WATER_ABOVE_TARGET`, **`SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS`** : « Sodium sous la cible : **ta boisson salée**, à la place de ta boisson sucrée, demanderait plus de 2 gels ou barres par heure. Une boisson sucrée et salée ou une pastille de sel conviendraient mieux. » Aucun favori boisson ne contient de sodium.

Tests (désactivés, `@Disabled("BUG-090")`, échouent si réactivés) dans `engine/src/test/kotlin/app/fuel/engine/composition/ProposalBug084QaTest.kt` :
- `BUG-090 no salty drink - the dedicated reason must not talk about a salty drink` :
  ```
  [WATER_ABOVE_TARGET, SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS] ==> expected: <false> but was: <true>
  ```
- `BUG-090 the dedicated reason only with a salty drink favorite` (1 500 tirages) : premier contre-exemple, 1 h, 60 g/h, favoris sans aucune boisson salée (boissons sucrées 49 g et 16 g / 500 mL, eau plate 500 mL, solides salés), raisons `[WATER_TARGET_NOT_REACHED, SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS]`.

## Cause
L'essai `DrinkChoice.ON_SODIUM` choisit la boisson « à eau égale » qui rapproche le sodium de la cible : avec une eau **plate**, il remplace la boisson sucrée par l'eau, et les glucides manquants viennent alors des barres **salées** ; le sodium s'améliore grâce aux barres, pas à la boisson. L'essai est écarté par la règle des 2 solides par heure et noté dans `BlockedSwap` sans vérifier que la boisson retenue par l'essai est salée (`PlanComposer.kt:353-355` pour les essais BUG-042, `PlanComposer.kt:516-519` pour les essais « glucides d'abord »). Le texte (`app/src/main/res/values/strings_fueling.xml:113`) suppose une boisson salée.

## Piste (developpeur)
Ne noter l'essai dans `BlockedSwap` que si une boisson salée figure dans le plan de l'essai (ou au moins dans les favoris), sinon garder la raison générique ; ou bien un texte qui couvre les deux cas, validé par le PO.
