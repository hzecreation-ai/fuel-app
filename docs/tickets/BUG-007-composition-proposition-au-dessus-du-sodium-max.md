# BUG-007 — Composition : la proposition automatique dépasse le sodium maximal (1 500 mg/h)

- **Statut** : corrigé (25/11/2026, developpeur, ticket 006)
- **Gravité** : majeure (R5, HYD-1 CA2). Le plan proposé ne respecte pas le garde-fou de 200–1 500 mg/h et déclenche son propre avertissement `PLANNED_SODIUM_ABOVE_MAX`.
- **Composant** : `:engine`, `PlanComposer.proposePlan` (étapes eau et sodium)
- **Tests qui le reproduisent** (`@Disabled`) : `PlanComposerQaTest` — `ProposalProperties.Q-P09 proposals never exceed the sodium maximum` (grille) et `BugReproductions.BUG-007 salty drink or big capsule exceeds 1500 mg per h`

## Constat

Deux étapes de la proposition laissent passer trop de sodium :

1. **Étape eau.** Les boissons sont choisies sur leur volume seul : leur sodium n'est pas borné. Prenons une boisson de type solution de réhydratation à 1 500 mg/L. Elle est pile au seuil, donc aucune alerte n'est levée pour ce produit. Pourtant, dès que l'eau conseillée dépasse 1 L/h (gros transpireur, chaleur), le plan dépasse 1 500 mg/h.
2. **Étape sodium.** Le « dernier ajout » d'une pastille est accepté s'il rapproche de la cible, sans aucune borne. Avec une cible de 1 500 mg/h sur 1 h, une pastille de 2 500 mg est ajoutée.

## Étapes pour reproduire

```kotlin
val h = HydrationCalculator().calculate(
    HydrationInput(240.0, HydrationIntensity.Rpe(8), 30.0, 50.0, SweatProfile.HEAVY, SweatSaltiness.HIGH, 70.0)
) // Success
val ors = FuelItem("ors", 10.0, 750.0, 500.0, 0.0)
val gel = FuelItem("gel", 25.0, 50.0, fructoseRatio = 0.8)
PlanComposer().proposePlan(listOf(ors, gel), CompositionTargets(4.0, 60.0, h))
// ⇒ 9 boissons + 6 gels : eau 1 125 mL/h, sodium 1 762,5 mg/h, PLANNED_SODIUM_ABOVE_MAX

// 1 h, HEAVY / HIGH, 40 °C, 90 %, pastille de 2 500 mg, cible glucides 0
// ⇒ 1 pastille = 2 500 mg/h
```

Sur la grille (Q-P09), l'échec apparaît même avec une sueur peu salée (`LOW`) : le sodium vient de la boisson, pas de la cible.

## Attendu

- Le sodium d'une proposition ne dépasse jamais `hydration.parameters.maxSodiumMgPerHour × durée`, et idéalement pas non plus la borne haute de la jauge.
- Si une boisson ferait dépasser ce plafond, elle n'est pas ajoutée et la raison est donnée : `WATER_TARGET_NOT_REACHED`, voire un nouveau `ProposalIssue` « sodium au-dessus de la cible ».

## Obtenu

- 1 762,5 mg/h avec la boisson, 2 500 mg/h avec la pastille.
- Le plan proposé porte l'avertissement `PLANNED_SODIUM_ABOVE_MAX`.

## Piste (pour le développeur)

- Calculer `sodiumUpper = min(cibleSodium × (1 + tol), maxSodiumMgPerHour × heures)`.
- Dans l'étape eau, `extraOk` vérifie aussi `sodium + item.sodiumMg ≤ sodiumUpper`.
- Dans l'étape sodium, borner `allowOvershoot` par `sodiumUpper`, ou le passer à `false`.

## Correction (developpeur, 25/11/2026)
Sodium borné à `min(cible × 1,1, 1 500 mg/h × durée)` aux étapes eau et sodium (dernier ajout compris), et à 1 500 mg/h × durée à l'étape glucides. Tests Q-P09 et BUG-007 réactivés. `:engine:check` vert (268 tests, 0 ignoré).
