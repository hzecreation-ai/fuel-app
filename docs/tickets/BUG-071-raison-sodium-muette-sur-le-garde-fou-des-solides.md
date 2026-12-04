# BUG-071 — Proposition : la raison sodium ne dit pas que l'eau salée est écartée par le garde-fou des 2 solides par heure

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue (correction le 01/12/2026) — ouvert par la QA le 30/11/2026, seconde passe de BUG-042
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

## Correction (développeur, 01/12/2026)

### Règle
Nouveau motif `ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS`. `PlanComposer` note chaque essai « boisson choisie sur le sodium » (`DrinkChoice.ON_SODIUM`, essais de BUG-042 et essais « glucides d'abord » de BUG-082 / BUG-084) qui :
- garde les glucides, l'eau et le stock ;
- améliore le sodium par rapport au plan de référence ;
- n'est écarté **que** par la règle des 2 solides par heure (décision D2).

Le motif remplace `SODIUM_TARGET_NOT_REACHED` si, sur le plan final, le sodium reste sous sa zone, que l'essai noté aurait fait mieux, et qu'il demandait plus de gels ou barres que le plan retenu. Les autres cas gardent la raison générique : pas de solide du tout (l'eau salée ferait perdre les glucides), échange retenu (barres de 40 g), sodium comblé par une pastille.

Le plan proposé ne change pas (décision du porteur) : seule la raison change.

### Texte (tutoyé, à valider par le PO)
« Sodium sous la cible : ta boisson salée, à la place de ta boisson sucrée, demanderait plus de 2 gels ou barres par heure. Une boisson sucrée et salée ou une pastille de sel conviendraient mieux. »

Le « 2 » est lu dans `composition.maxSolidsPerHourForDrinkSwap` (paramètres de la séance), jamais écrit en dur. « Ta boisson salée » plutôt que « ton eau salée » : la boisson choisie sur le sodium peut aussi contenir un peu de glucides.

### Stock (050, 052)
Le stock ne change pas la raison. Si le plan sans limite a le motif dédié et le plan limité la raison générique, le motif dédié est gardé : l'échange demande plus de 2 solides par heure avec ou sans stock, et le stock ne fait que l'empêcher davantage. Si le manque de sodium vient du stock seul, le motif est retiré comme les autres raisons sodium.

### Cas réel, avant / après (cas n° 1 de BUG-042 : 3 h, 20 °C, 50 %, profil et salinité moyens, 70 kg ; cibles 167 g, 900 mL, 765 mg ; favoris ISO ta, eau salée 300 mg / 500 mL, Protein bar 20 g)
| | Avant | Après |
|---|---|---|
| Plan | ISO ta 1 000 mL + Protein bar × 6 : 160 g, 1 000 mL, 0 mg | identique |
| Raisons | `WATER_ABOVE_TARGET`, `SODIUM_TARGET_NOT_REACHED` (« plus de sel t'éloignerait de la cible ou dépasserait un plafond ») | `WATER_ABOVE_TARGET`, **`SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS`** (« ta boisson salée, à la place de ta boisson sucrée, demanderait plus de 2 gels ou barres par heure… ») |

`ENGINE_VERSION` reste 6 : aucun plan, paramètre ni valeur par défaut ne change ; seule une raison affichée change (même cas que le ticket 052).

### Fichiers modifiés
- `engine/src/main/kotlin/app/fuel/engine/composition/CompositionModel.kt` : nouveau motif `SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS`, KDoc.
- `engine/src/main/kotlin/app/fuel/engine/composition/PlanComposer.kt` : suivi des essais écartés par la seule règle des solides (`BlockedSwap`), motif sur le plan final, cohérence avec le stock (`withoutStockReasons`).
- `app/src/main/kotlin/app/fuel/feature/fueling/ProposalIssueTexts.kt`, `app/src/main/res/values/strings_fueling.xml` : texte et valeur lue dans les paramètres.
- Tests moteur : `ProposalProductChoiceTest` (cas réel : nouvelle raison, même plan, même raison avec un stock qui ne change pas le plan ; cas sans motif dédié : sans solide, barres de 40 g, pastille). Propriétés mises à jour pour accepter le motif comme raison sodium : `PlanComposerQaTest` (Q-P05), `ProposalSodiumPropertiesTest` (P-042-3 : jamais sans favori salé), `ProposalStockQaTest` (Q-050-6), `ProposalStockTest` (P-050-3), `ProposalShortSessionQaTest` (Q-084-P1).
- Test appli : `FuelingViewModelTest` (texte exact tutoyé ; valeur lue dans les paramètres).

### Non modifié, à signaler
- `docs/tests.md` (QA) : la ligne Q-042-7 indique encore « échoue : BUG-071 ».

### Comment tester
- `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification`.
- Ciblé : `./gradlew :engine:test --tests "*ProposalProductChoiceTest*"`, puis `:app:testDebugUnitTest --tests "*FuelingViewModelTest*"`.
- Manuel (S25) : séance de 3 h, 20 °C, 50 %, profil et salinité moyens, 70 kg, favoris ISO ta, eau salée (0 g, 300 mg, 500 mL) et Protein bar (20 g), puis « Proposer un plan ». Attendu : même plan (ISO ta 1 000 mL + Protein bar × 6) et la nouvelle raison sodium.

## Revue et QA (qa, 01/12/2026)

**Verdict BUG-071 : changements demandés (mineur)** — la raison dédiée s'affiche aussi quand aucun favori boisson n'est salé, avec un texte faux (« ta boisson salée… ») : **BUG-090**. Le reste est conforme.

### Revue de code
- **Conditions** : un essai `ON_SODIUM` est noté dans `BlockedSwap` s'il garde glucides, eau et stock, améliore le sodium et n'est écarté **que** par la règle des solides (`PlanComposer.kt:353-355` pour les essais BUG-042, `PlanComposer.kt:516-519` pour les essais « glucides d'abord »). Le motif remplace la raison générique si le sodium final est sous la zone, que l'essai noté aurait fait mieux et qu'il demandait plus de solides que le plan retenu (`PlanComposer.kt:417-422`). Dans les deux boucles, « écarté par les solides » implique bien plus de 2 solides par heure : le « plus de 2 » du texte est vrai.
- **Défaut BUG-090** : l'essai `ON_SODIUM` choisit la boisson « à eau égale » qui rapproche le sodium de la cible. Avec une eau **plate**, il remplace la boisson sucrée par l'eau, et ce sont les barres salées qui améliorent le sodium. Rien ne vérifie qu'une boisson salée est en jeu. Cas : cas n° 1 de BUG-042 avec ISO ta, eau plate et barre salée 20 g / 100 mg ⇒ 600 mg (78 %) et « ta boisson salée, à la place de ta boisson sucrée… » sans aucune boisson salée.
- **Texte** (`strings_fueling.xml:113`) : tutoyé, clair. La valeur « 2 » est lue dans `composition.maxSolidsPerHourForDrinkSwap` (`ProposalIssueTexts.kt:38-40`), vérifiée avec 3 dans `FuelingViewModelTest`. Libellé à valider par le PO.
- **Stock (052)** (`PlanComposer.kt:138-145`) : si le plan sans limite a le motif dédié, il est gardé à la place de la raison générique ; si le manque vient du stock seul, il est retiré avec les autres raisons sodium. Propriété Q-071-P2 (1 500 tirages) : quand le stock ne change pas le plan, la raison sodium est identique. Point PO : eau salée à 0 en stock (Q-071-1), la raison dit encore « ta boisson salée… demanderait plus de 2 gels ou barres ». C'est vrai sans stock et conforme à 052 (pas de message de stock), mais l'utilisateur n'a pas cette boisson sous la main.
- Aucune mention d'IA dans les commits ni dans le diff.

### Critères d'acceptation (section « Attendu »)
| Critère | Résultat |
|---|---|
| Plan inchangé (ISO ta 1 000 mL + Protein bar × 6, 0 mg) | OK (`ProposalProductChoiceTest`) |
| La raison dit pourquoi l'eau salée n'est pas proposée | OK avec une eau salée en favori ; **KO sans boisson salée** (texte faux, BUG-090) |
| Valeur lue dans `maxSolidsPerHourForDrinkSwap` | OK (`FuelingViewModelTest`, valeur 3) |
| Libellé validé par le PO | Non vérifiable par la QA : en attente |

### Tests ajoutés (QA)
`engine/src/test/kotlin/app/fuel/engine/composition/ProposalBug084QaTest.kt` : Q-071-1 (eau salée à 0 en stock : même plan, même raison), Q-071-P1 (motif seulement avec un sodium sous la zone et au moins deux boissons, jamais avec la raison générique), Q-071-P2 (052), et deux tests `@Disabled("BUG-090")` qui échouent si réactivés.

### Exécution
Voir la fiche BUG-084 (même PR) : build complet vert, 0 échec.

### Non vérifié
- Aucun essai sur le S25 ; aucune capture de la nouvelle raison.

## Recette PO (01/12/2026)

- **BUG-084 : favorable.** Cas BUG-067 (3 h, de 600 à 725 mg) accepté : glucides et eau inchangés, sodium dans la zone (95 %), aucun risque R5. Cas de 45 et 55 min à la chaleur (EAU + Protein bar X) acceptés. Réserve non bloquante : le gain de sodium est faible sous 1 h, et une barre protéinée à 38 °C est moins bien tolérée qu'une boisson, mais l'appli prescrit à partir des favoris de l'utilisateur.
- **BUG-071 : favorable, avec le texte reformulé par le PO, validé par le porteur (01/12/2026)** : « Sodium sous la cible : remplacer ta boisson sucrée par ta boisson salée obligerait à prendre plus de %1$s gels ou barres par heure pour tes glucides. Ajoute à tes favoris une boisson sucrée et salée ou des pastilles de sel. »
- Point laissé ouvert par BUG-082 (55 min sans favori d'eau) : compromis accepté. Le message d'aide fait l'objet du ticket 055, demandé par le porteur.

## Suite de la recette (développeur, 01/12/2026)
- Texte remplacé par celui validé par le porteur (voir « Recette PO ») dans `strings_fueling.xml` ; test du texte exact adapté.
- BUG-090 corrigé : la raison dédiée n'apparaît que si l'essai écarté contient vraiment une boisson salée.
