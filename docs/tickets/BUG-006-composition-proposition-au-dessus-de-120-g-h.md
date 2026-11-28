# BUG-006 — Composition : la proposition automatique dépasse 120 g/h de glucides

- **Statut** : corrigé (25/11/2026, developpeur, ticket 006)
- **Gravité** : majeure (R5, troubles digestifs). Le plan proposé par l'appli déclenche son propre avertissement `PLANNED_CARBS_ABOVE_SOFT_CAP`, et cela sur un cas courant : une cible vélo plafonnée à 120 g/h.
- **Composant** : `:engine`, `PlanComposer.proposePlan` (étape glucides, `ProposalState.fill`)
- **Tests qui le reproduisent** (`@Disabled`, à réactiver avec la correction) : `PlanComposerQaTest` — `ProposalProperties.Q-P08 proposals never exceed 120 g per hour` (grille) et `BugReproductions.BUG-006 120 g per h target with 25 g gels gives 125 g per h`

## Constat

La borne haute de l'étape glucides vaut `cible × 1,10`. Elle ignore `carbsSoftCapGramsPerHour` (120 g/h).

De plus, quand aucune unité ne « tient » sous la borne, le « dernier ajout » est accepté s'il rapproche de la cible. Le plan peut alors monter jusqu'à presque 2 × la cible.

## Étapes pour reproduire

```kotlin
val gel = FuelItem("gel", 25.0, 50.0, fructoseRatio = 0.8)
PlanComposer().proposePlan(listOf(gel), CompositionTargets(1.0, 120.0))
// ⇒ 5 gels = 125 g/h ; evaluation.warnings contient PLANNED_CARBS_ABOVE_SOFT_CAP

PlanComposer().proposePlan(listOf(FuelItem("rice", 150.0)), CompositionTargets(1.0, 100.0))
// ⇒ 1 × 150 g = 150 g/h (|100 − 150| < |100 − 0|)
```

D'autres cas de la grille QA (Q-P08) échouent aussi, par exemple le jeu « ors » sur 1,5 h à 120 g/h.

## Attendu

- Une proposition ne dépasse jamais `carbsSoftCapGramsPerHour × durée`, et ne déclenche donc jamais `PLANNED_CARBS_ABOVE_SOFT_CAP`.
- Si la cible ne peut pas être atteinte sous ce plafond, la proposition renvoie `CARB_TARGET_NOT_REACHED`.

## Obtenu

- 125 g/h avec les gels, 150 g/h avec le gros produit.
- Le plan proposé porte l'avertissement « plafond doux dépassé ».

## Piste (pour le développeur)

- Calculer `carbsUpper = min(cible × (1 + tol), carbsSoftCapGramsPerHour × heures)`.
- Appliquer ce même plafond au « dernier ajout » (`allowOvershoot`).
- L'étape eau utilise déjà `carbsUpper` pour les boissons sucrées : elle profitera de la correction.

## Correction (developpeur, 25/11/2026)
Étape glucides : borne `min(cible × 1,1, 120 g/h × durée)` appliquée aussi au « dernier ajout » ; cible > 120 g/h ⇒ `CARB_TARGET_ABOVE_SOFT_CAP` ; cible > 150 g/h ⇒ `TARGET_CARBS_OUT_OF_RANGE`. Tests Q-P08 et BUG-006 réactivés. `:engine:check` vert (268 tests, 0 ignoré).
