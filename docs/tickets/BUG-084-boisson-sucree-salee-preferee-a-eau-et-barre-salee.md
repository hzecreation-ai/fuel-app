# BUG-084 — Glucides déjà dans la zone : la boisson sucrée salée est préférée à « eau + barre salée », sodium moins bon

- **Statut** : en revue (correction le 01/12/2026) — constaté pendant la revue et QA de BUG-082 le 01/12/2026. Comportement antérieur à BUG-082 (même plan avec le moteur de develop, seuil mis à 0), rendu visible en sortie courte.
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

## Correction (développeur, 01/12/2026)

### Choix
Piste de la fiche, avec une précaution : l'essai « glucides d'abord » de BUG-082 est relancé **après** les essais sodium de BUG-042, et comparé au **plan retenu** (pas au plan habituel). Une première version le lançait avant, comparé au plan habituel : une propriété (Q-082-P2) a montré qu'il pouvait alors laisser plus de solides que le plan final d'avant (3 au lieu de 2,7 par heure sur 3 h). Comparé au plan retenu, il ne peut que faire mieux que l'ancien résultat.

### Règle (`PlanComposer.proposePlan`)
Si, après les essais BUG-042, les glucides sont **dans** leur zone mais le sodium **hors** de la sienne (avec un favori salé, une boisson en favori et l'étape eau prévue), les essais « glucides d'abord, puis eau » sont lancés. Un essai remplace le plan retenu seulement si :
- ses glucides restent dans la zone ;
- l'eau n'est pas plus loin de sa cible ;
- le sodium est **strictement meilleur** (zone de la jauge, puis écart à la cible) ; à sodium égal, le plan reste ;
- aucune limite de stock du 050 n'est atteinte si elle ne l'était pas ;
- au plus 2 solides par heure, ou pas plus de solides que le plan retenu (exception BUG-083).

Entre plusieurs essais retenus : le meilleur sodium, puis le moins d'unités, puis le premier essayé. Le résultat est déterministe (ordre fixe des essais et des favoris), vérifié aussi avec les favoris dans l'ordre inverse.

### Cas réels, avant / après (favoris du constat de BUG-082, chaleur : 38 °C, 80 %, gros transpireur, effort « course »)
| | Avant | Après |
|---|---|---|
| 45 min (cibles 19 g, 564 mL, 479 mg) | ISO ta sodium 500 mL : 20 g, 500 mL, **133 mg** | **EAU 500 mL + Protein bar X** : 20 g, 500 mL, **200 mg** |
| 55 min (cible sodium 850 mg) | EAU 500 mL + ISO ta sodium 500 mL : 20 g, 1 000 mL, 133 mg | **EAU 1 000 mL + Protein bar X** : 20 g, 1 000 mL, 200 mg |
| 45 min sans Protein bar X | ISO ta sodium 500 mL | inchangé (aucun solide salé) |
| 45 min, Protein bar X à 0 en stock | ISO ta sodium 500 mL | inchangé (stock du 050) |

Effet de bord sur un cas figé (BUG-067, 3 h ; cibles 180 g, 900 mL, 765 mg ; eau plate, eau salée 250 mg / 500 mL, barre salée 30 g / 100 mg) : avant, eau plate et 6 barres salées, 600 mg (78 %, sous la zone). Après : 6 barres salées, **250 mL d'eau salée** et le reste en eau plate, **725 mg (95 %, dans la zone)**, mêmes glucides et même eau. Ce n'est pas le défaut de BUG-067 (1 100 mg, 144 %) : le test `BUG-067 …` est mis à jour en conséquence.

### `ENGINE_VERSION` : reste 6
L'ADR 006 incrémente la version à chaque changement d'une **valeur par défaut** des paramètres. Ici, aucun paramètre ni valeur par défaut ne change ; seules les décisions de l'algorithme de proposition changent, et seulement vers un meilleur sodium. Cibles, jauges et calculs enregistrés sont identiques ; le plan d'une séance enregistrée est celui qui a été enregistré (il n'est pas recalculé). C'est le même choix que pour les tickets 050 et 052 et pour l'essai de BUG-082. De plus, la version 6 n'est pas encore publiée (`main` est en retard). Une ligne « (6, inchangée) » est ajoutée à l'historique de `EngineInfo.kt`.

### Fichiers modifiés
- `engine/src/main/kotlin/app/fuel/engine/composition/PlanComposer.kt` : essai BUG-084 après les essais BUG-042, paramètre `sodiumGainRequired` de `carbsFirst`, KDoc.
- `engine/src/main/kotlin/app/fuel/engine/EngineInfo.kt` : ligne d'historique (version inchangée).
- `engine/src/test/kotlin/app/fuel/engine/composition/ProposalShortSessionQaTest.kt` : test BUG-084 réactivé (45 min) et complété (plan exact, ordre inverse des favoris), cas 55 min, sans barre salée, sans stock ; propriété **Q-084-P1** (2 500 tirages, toutes durées, comparés au moteur d'avant : un plan changé avait ses glucides dans la zone et son sodium hors zone ; après, glucides dans la zone, eau pas plus loin, sodium strictement meilleur, stock et solides respectés ; à plan égal, seules les raisons sodium du diagnostic de stock (052) peuvent changer).
- `engine/src/test/kotlin/app/fuel/engine/composition/LegacyPlanComposerBug084.kt` (nouveau) : copie figée du moteur de develop (5b811fe), référence de Q-084-P1.
- `engine/src/test/kotlin/app/fuel/engine/composition/ProposalSodiumPropertiesTest.kt` : cas BUG-067 mis à jour (725 mg dans la zone).

### Non modifié, à signaler
- `docs/tests.md` (QA) : la ligne Q-082-8 indique encore « KO : BUG-084 ».

### Comment tester
- `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification`.
- Ciblé : `./gradlew :engine:test --tests "*ProposalShortSessionQaTest*" --tests "*ProposalSodiumPropertiesTest*"`.
- Manuel (S25) : sortie de 45 min, 38 °C, 80 %, gros transpireur, effort « course », avec les 6 favoris du constat de BUG-082, puis « Proposer un plan ». Attendu : EAU 500 mL + Protein bar X, 20 g, 500 mL, 200 mg.
