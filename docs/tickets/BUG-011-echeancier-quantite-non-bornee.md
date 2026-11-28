# BUG-011 — Échéancier : quantité non bornée ⇒ calcul très lent puis OutOfMemoryError

- **Statut** : corrigé (25/11/2026, developpeur, ticket 007)
- **Gravité** : moyenne. Aucune saisie réaliste ne la produit. Mais une valeur relue d'un JSON (import, ticket 017) ou mal convertie peut figer puis planter l'appli. C'est contraire au principe des erreurs typées (ADR 006) et à ENF-9.
- **Composant** : `:engine`, `IntakeScheduler.validateLines` (l. 240-251) et `placeUnits` (l. 159-163)
- **Test qui le reproduit** (`@Disabled`) : `IntakeSchedulerQaTest` — `Bugs.BUG-011 huge quantities are rejected`

## Constat

- `validateLines` accepte toute quantité finie et ≥ 0.
- `PlanComposer.evaluate`, lui, borne la quantité à `CompositionParameters.maxQuantity` (1 000 unités).
- `placeUnits` crée une `PlanLine` par unité (`List(whole) { … }`), puis parcourt tous les créneaux pour chacune. Le temps et la mémoire sont proportionnels à la quantité, multipliée par le nombre de créneaux.
- Mesures (JBR 21, 48 h, intervalle 5 min) :

| Pastilles | Temps |
|---|---|
| 1 001 | `Success` (refusé par `PlanComposer`) |
| 10 000 | 162 ms |
| 100 000 | 462 ms |
| 300 000 | 1,4 s |

- Au-delà de `Int.MAX_VALUE`, `floor(q).toInt()` sature et `List(Int.MAX_VALUE)` lève `OutOfMemoryError`. C'est le cas par exemple de q = 1e12. Ce n'est pas une erreur typée.

## Étapes pour reproduire

```kotlin
IntakeScheduler().schedule(listOf(PlanLine(FuelItem("caps", 0.0, 200.0), 1e12)), 2_880.0, emptyMap(), 5.0)
// ⇒ OutOfMemoryError (non exécuté dans la suite pour ne pas tuer la JVM de test)
```

## Attendu

`EngineResult.Invalid(listOf(InputError.QUANTITY_OUT_OF_RANGE))` au-delà de la même borne que la composition (1 000 unités par produit), pour `schedule` comme pour `add`.

## Obtenu

`Success` jusqu'à des centaines de milliers d'unités (plusieurs secondes de calcul), puis `OutOfMemoryError`.

## Piste (pour le développeur)

- Ajouter `maxQuantity` à `ScheduleParameters`, ou réutiliser `CompositionParameters.maxQuantity`, et le contrôler dans `validateLines`.
- Pour le placement, on peut aussi calculer directement le nombre d'unités par créneau au lieu de matérialiser chaque unité.

## Correction (developpeur, 25/11/2026)
`ScheduleParameters.maxQuantity` = 1 000 (comme la composition) ⇒ `QUANTITY_OUT_OF_RANGE` dans `schedule` et `add` ; `maxIntakes` = 600 ⇒ `TOO_MANY_INTAKES`. Test QA réactivé. `:engine:check` vert (312 tests, 0 ignoré).
