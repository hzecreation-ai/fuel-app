# BUG-002 — Moteur sans capteur : bornes de paramètres infinies acceptées ⇒ total infini

- **Statut** : corrigé (25/11/2026, developpeur, ticket 004)
- **Gravité** : mineure (les paramètres par défaut sont finis ; le risque apparaît si des paramètres personnalisés ou relus d'un JSON — PRO-3, ticket 017 import — contiennent une valeur infinie)
- **Composant** : `:engine`, `PerceivedEffortParameters.init`
- **Test qui le reproduit** (`@Disabled`, à réactiver avec la correction) : `PerceivedEffortCarbCalculatorQaTest` — `NonFinite.infinite parameter bounds are rejected` (C-I06)

## Constat

`PerceivedEffortParameters.init` vérifie `> 0` (ce qui rejette NaN) mais pas la finitude : `maxDurationMinutes`, `softCapGramsPerHour`, `elevationGainMetersPerEffortKm`, `maxCourseDistanceKm`, `maxElevationGainMeters` et `maxEffortSpeedKmPerHour` acceptent `+∞`. Une borne infinie désactive le garde-fou de saisie correspondant. À l'inverse, `RecoveryParameters` et `PiecewiseLinearTable` exigent déjà des valeurs finies (incohérence).

## Étapes pour reproduire

```kotlin
val calc = PerceivedEffortCarbCalculator(PerceivedEffortParameters(maxDurationMinutes = Double.POSITIVE_INFINITY))
calc.calculate(PerceivedEffortInput(EnduranceSport.RUNNING, PerceivedIntensity.Rpe(5), Double.POSITIVE_INFINITY))
// ⇒ Success : durée +∞, cible 75 g/h (borné à 6 h), total = +∞, seul avertissement DURATION_ABOVE_TABLE

PerceivedEffortParameters(elevationGainMetersPerEffortKm = Double.POSITIVE_INFINITY)
// ⇒ accepté : le D+ ne compte plus du tout dans l'estimation de durée
```

## Attendu

`IllegalArgumentException` à la construction pour toute valeur non finie (comme `RecoveryParameters`), afin qu'aucun résultat ne contienne `+∞`.

## Obtenu

Paramètres acceptés ; résultat `Success` avec un total infini.

## Piste (pour le développeur)

Ajouter `isFinite()` aux `require` de `PerceivedEffortParameters.init` (et vérifier le même point dans `CyclingParameters`).

## Correction (developpeur, 25/11/2026)
`isFinite()` exigé sur toutes les bornes de `PerceivedEffortParameters` **et** de `CyclingParameters` (aide `isPositiveFinite`, `EngineParameters.kt`). Test C-I06 réactivé ; test complémentaire `non finite cycling parameters are rejected` (`PerceivedEffortCarbCalculatorTest`). `:engine:check` vert.
