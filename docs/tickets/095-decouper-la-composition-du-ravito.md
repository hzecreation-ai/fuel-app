# Ticket 095 — Découper la composition automatique du ravito (PlanComposer.plan)

- **Statut** : en revue (03/12/2026, demande du porteur, vague 4)
- **Taille** : M
- **Priorité** : 5

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §2 point 4 et recommandation 12.
`PlanComposer.plan` (`engine/.../composition/PlanComposer.kt:253-579`) fait environ 325 lignes en une seule fonction. Bien testé, mais c'est le point le plus risqué à modifier.

## Critères d'acceptation
- [x] CA1 : la fonction est découpée en étapes nommées, chacune testable.
- [x] CA2 : aucun changement de comportement : tous les tests moteur et cas de référence passent sans modification ; seuil JaCoCo 90 % tenu.
- [ ] CA3 (facultatif) : detekt ajouté avec des règles de complexité, en signalement seulement (sans bloquer la CI). — non fait, choix du chef de projet : pas de changement de CI dans ce lot.

## Réalisation (developpeur, 03/12/2026)

Branche `feature/095-decouper-plan-composer` (depuis `origin/develop` 3a3ae15). Seul `engine/` est touché : `PlanComposer.kt` et un nouveau fichier de tests. Aucune valeur par défaut ni `ENGINE_VERSION` modifiée.

### Fait (CA1)
`PlanComposer.plan` (environ 285 lignes) devient une suite d'étapes nommées d'une vingtaine de lignes :
1. **`bounds(targets)`** → `PlanBounds` : cibles et plafonds de la séance (glucides, eau, sodium, `waterPlanned` du ticket 028, `drinkFits` de BUG-082). Fonction pure.
2. **`PlanRun`** (classe interne) : une composition (favoris, cibles, limites de stock) avec son état. Étapes `waterStep`, `carbStep`, `sodiumStep`, assemblées par `compose(choice)` (ordre habituel ou « glucides d'abord »).
3. Étapes d'essai, chacune partant du plan qu'on lui donne, rendant le plan retenu et laissant l'état sur ce plan :
   `carbsFirstWhenCarbsOut` (BUG-082), `sodiumTrials` (BUG-042/067/068/071/090), `carbsFirstWhenSodiumOut` (BUG-084) ; `carbsFirst` (ancienne extension de `ProposalState`) est déplacée dans `PlanRun`, `Goals` remplacée par `PlanBounds`.
4. Contrôles purs des essais : `keepsCarbsAndWater` (BUG-042) et `solidsPerHourAllowed` (D2).
5. **`proposalIssues(...)`** : raisons établies sur le plan final, dans le même ordre qu'avant (plafond de glucides, eau, glucides, sodium, limite d'unités), en sous-fonctions `waterIssue`, `carbIssue`, `sodiumIssue`. Fonction pure (totaux recalculés depuis les lignes, même calcul que l'état).

Les KDoc et commentaires de sources (BUG-0xx, tickets, décisions du porteur) suivent le code qu'ils décrivent. Pour les tests, `PlanRun`, `ProposalState`, `Choice`, `DrinkChoice`, `BlockedSwap` et `PlanBounds` passent de `private` à `internal` (visibles du seul module `:engine`).

### Aucun changement de comportement (CA2)
- Tests moteur existants **inchangés** (aucun fichier de test existant modifié ni retiré) : `:engine:check` vert, 494 tests (478 avant + 16 nouveaux).
- Couverture JaCoCo du module : 98,6 % d'instructions (98,5 % avant), seuil 90 % tenu.
- Vérification ponctuelle supplémentaire (non gardée dans le dépôt) : 6 000 cas tirés au hasard (graine fixe ; 0 à 6 favoris, durées de 5 min à 10 h, cibles 0 à 150 g/h, avec ou sans estimation hydratation, avec ou sans limites de stock), `proposePlan` exécuté avec l'ancien `PlanComposer` (origin/develop) et le nouveau : sorties `toString()` **identiques** octet pour octet. Les cas couvrent toutes les raisons (dont `SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS`, `UNIT_LIMIT_REACHED`, les trois conseils d'eau plate).

### Tests ajoutés
`engine/src/test/kotlin/app/fuel/engine/composition/PlanComposerStepsTest.kt` (16 tests) : bornes (sans / avec estimation, plafond 120 g/h, portion qui ne tient pas sur 5 min) ; `PlanRun` (ordre habituel, « glucides d'abord » qui change l'ordre des étapes, étapes d'essai qui gardent la référence et laissent l'état sur le plan rendu) ; raisons (ordre fixe, aucune raison dans les zones, favori salé inutilisable BUG-070, raison dédiée BUG-071) ; contrôles des essais (glucides et eau gardés, 2 solides par heure).

### Comment tester
- `./gradlew :engine:check` (tests + seuil de couverture).
- Ciblé : `./gradlew :engine:test --tests "app.fuel.engine.composition.*"`.
- Suite complète (verte) : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:check :network:testDebugUnitTest :app:assembleDebug`.

### Hypothèses
- CA3 (detekt) : non fait, choix du chef de projet (pas de changement de CI dans ce lot).
- Le test différentiel ancien / nouveau n'est pas gardé : une copie figée de 1 000 lignes serait à jeter au premier changement voulu de la proposition (le dépôt garde déjà des copies figées pour BUG-042, 082, 084, 055).
- `docs/architecture.md` (§6, `PlanComposer`) reste juste à ce niveau de détail : rien à changer.
