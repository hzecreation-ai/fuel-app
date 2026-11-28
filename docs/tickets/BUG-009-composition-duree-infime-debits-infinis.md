# BUG-009 — Composition : durée infime acceptée sans estimation hydratation ⇒ débits infinis

- **Statut** : corrigé (25/11/2026, developpeur, ticket 006)
- **Gravité** : mineure. Aucune saisie réaliste ne la produit. Même famille que BUG-003 : le risque vient d'une valeur calculée ou relue d'un JSON.
- **Composant** : `:engine`, `PlanComposer.validateTargets`
- **Test qui le reproduit** (`@Disabled`) : `PlanComposerQaTest` — `BugReproductions.BUG-009 tiny duration gives infinite rates`

## Constat

- `validateTargets` accepte toute durée `> 0`, sans minimum.
- L'estimation hydratation impose 1 min depuis BUG-003, mais rien ne protège un calcul fait sans elle.
- Sans estimation hydratation, une durée de 1e-320 h donne des débits `Infinity` dans un `Success`.
- Aucun NaN constaté : une cible ramenée à 0 par sous-dépassement passe par la branche « cible 0 ».

## Étapes pour reproduire

```kotlin
PlanComposer().evaluate(listOf(PlanLine(FuelItem("bar", 40.0, 100.0), 1.0)), CompositionTargets(1e-320, 60.0))
// ⇒ Success : perHour.carbsGrams = Infinity, sodiumMg = Infinity, glucoseGrams = Infinity ; ratio de jauge infini
```

## Attendu

Sous une durée minimale (1 min, paramètre fini et validé), une erreur typée `DURATION_TOO_SHORT`, comme pour l'hydratation. À défaut, un résultat fini.

## Obtenu

`Success` avec des débits infinis.

## Piste (pour le développeur)

Ajouter `minDurationHours` (défaut 1/60 h) à `CompositionParameters` et le contrôler dans `validateTargets`.

## Correction (developpeur, 25/11/2026)
`CompositionParameters.minDurationHours = 1/60` ⇒ `DURATION_TOO_SHORT` en dessous. Test BUG-009 réactivé. `:engine:check` vert (268 tests, 0 ignoré).
