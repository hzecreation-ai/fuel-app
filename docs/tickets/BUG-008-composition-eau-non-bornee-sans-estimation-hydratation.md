# BUG-008 — Composition : sans estimation hydratation, l'eau proposée n'est ni bornée ni contrôlée

- **Statut** : corrigé (25/11/2026, developpeur, ticket 006)
- **Gravité** : majeure (R5, hyponatrémie). Le moteur peut proposer plus de 1 200 mL/h sans aucun avertissement. Le risque réel dépend de l'usage de `CompositionTargets(hydration = null)` par `:app`.
- **Composant** : `:engine`, `PlanComposer.proposePlan` (étape glucides, `waterUpper = +∞`) et `evaluate` (aucun contrôle d'eau sans `hydration`)
- **Tests qui le reproduisent** (`@Disabled`) : `PlanComposerQaTest` — `ProposalProperties.Q-P10 without hydration estimate water stays under 1200 mL per h` et `BugReproductions.BUG-008 drinks only without hydration estimate`

## Constat

- Sans estimation hydratation, `waterUpper` vaut `+∞`.
- Si les seuls favoris glucidiques sont des boissons, l'étape glucides en ajoute jusqu'à la cible glucides, quel que soit le volume d'eau.
- `evaluate` ne lance pas `HydrationPlanChecker`, faute de cible : aucun avertissement n'est levé.

## Étapes pour reproduire

```kotlin
val bottle = FuelItem("bottle", 30.0, 250.0, 500.0, 0.5) // 60 g/L, produit générique RAV-1 CA2
PlanComposer().proposePlan(listOf(bottle), CompositionTargets(4.0, 90.0))
// ⇒ 11 bidons = 5,5 L en 4 h = 1 375 mL/h ; warnings = [] ; issues = []
```

Q-P10 échoue aussi sur le jeu « drinks » (bidon de 750 mL), sur 0,5 h à 60 g/h.

## Attendu

- Même sans estimation, l'eau d'une proposition ne dépasse pas le garde-fou absolu `HydrationParameters.maxWaterMlPerHour` (1 200 mL/h).
- `evaluate` signale `PLANNED_WATER_ABOVE_MAX` au-delà de ce garde-fou.
- À défaut, documenter que `hydration` est obligatoire dès qu'un favori est une boisson, et le faire respecter par `:app`.

## Obtenu

1 375 mL/h proposés, sans aucun avertissement ni aucune raison d'échec.

## Piste (pour le développeur)

- Quand `hydration == null`, prendre `waterUpper = EngineParameters.DEFAULT.hydration.maxWaterMlPerHour × heures`, ou un paramètre de `CompositionParameters`.
- Ajouter un contrôle équivalent dans `evaluateValid`.

## Correction (developpeur, 25/11/2026)
Sans estimation hydratation : eau bornée à 1 200 mL/h × durée et sodium à 1 500 mg/h × durée dans la proposition ; `evaluate` lève `PLANNED_WATER_ABOVE_MAX_WITHOUT_ESTIMATE` (et `PLANNED_SODIUM_ABOVE_MAX`) au-delà. Tests Q-P10 et BUG-008 réactivés. `:engine:check` vert (268 tests, 0 ignoré).
