# BUG-001 — Moteur vélo : travail prévu (joules) incohérent et valeurs infinies acceptés sans signal

- **Statut** : corrigé (25/11/2026, developpeur — ticket 003)
- **Gravité** : mineure (aucun impact au MVP tant que la saisie UI borne les champs ; devient **majeure** avec l'import Intervals.icu, ticket 018, où les joules arrivent sans contrôle humain)
- **Composant** : `:engine`, `CyclingCarbCalculator.validate` / chemin `plannedWorkJoules`
- **Tests qui le reproduisent** (`@Disabled`, à réactiver avec la correction) : `CyclingCarbCalculatorQaTest` — `PlannedWorkConsistency.incoherent joules are flagged` (V-J06), `PlannedWorkConsistency.infinite joules are rejected` (V-J07), `Invalid.infinite VI is rejected` (V-I07)

## Constat

1. **Joules incohérents avec la durée et l'intensité.** Quand `plannedWorkJoules` est fourni, kJ/h = joules / 1 000 / durée(h) remplace Pmoy, mais la part glucidique reste lue à partir de l'IF saisi. Rien ne vérifie que les deux sont compatibles : la puissance moyenne implicite (joules / durée(s)) peut dépasser la NP (VI implicite < 1, physiquement impossible) ou en être très éloignée.
2. **Valeurs non finies acceptées** : `plannedWorkJoules = +∞` passe la validation (`+∞ > 0`) ; `variabilityIndex = +∞` en saisie IF passe (`+∞ ≥ 1`). Les autres champs (durée, FTP, IF, Pmoy) rejettent déjà ±∞ et NaN.

## Étapes pour reproduire

```kotlin
val calc = CyclingCarbCalculator()
// (a) 85 min, IF 0,70, FTP 210 W (NP 147 W) avec 10 MJ ⇒ Pmoy implicite 1 961 W
calc.calculate(CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70), plannedWorkJoules = 10.0e6))
// (b) même séance avec 50 kJ ⇒ Pmoy implicite 9,8 W (VI implicite 15)
calc.calculate(CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70), plannedWorkJoules = 50_000.0))
// (c) joules infinis
calc.calculate(CyclingInput(60.0, 210.0, CyclingIntensity.ByIntensityFactor(0.7), plannedWorkJoules = Double.POSITIVE_INFINITY))
// (d) VI infini
calc.calculate(CyclingInput(60.0, 210.0, CyclingIntensity.ByIntensityFactor(0.7, Double.POSITIVE_INFINITY)))
```

## Attendu

- (a), (b) : erreur typée (ex. `PLANNED_WORK_INCONSISTENT`) ou avertissement dédié (ex. `PLANNED_WORK_INCONSISTENT_WITH_INTENSITY`) quand la Pmoy implicite sort d'une plage plausible par rapport à la NP — au minimum Pmoy implicite > NP (VI implicite < 1). Le seuil bas (ex. VI implicite > 2) est à décider par l'architecte / le porteur.
- (c), (d) : erreur typée (`PLANNED_WORK_NOT_POSITIVE` ou un code « non fini », `VARIABILITY_INDEX_BELOW_ONE` ou un code « VI hors plage »).

## Obtenu

- (a) `Success` : 7 058,8 kJ/h, cible brute ≈ 468 g/h, plafonnée à 120 g/h ; seul avertissement `CAPPED_AT_SOFT_CAP` — l'incohérence est masquée par le plafond.
- (b) `Success` : 35,3 kJ/h ⇒ ≈ 2,3 g/h, aucun avertissement.
- (c) `Success` : kJ/h = +∞, cible 120 g/h plafonnée.
- (d) `Success` : Pmoy = 0 W, 0 kJ/h, 0 g/h, aucun avertissement.

## Piste (pour le développeur, non appliquée par la QA)

Dans `validate` : exiger `isFinite()` sur `plannedWorkJoules` et `variabilityIndex` ; envisager une borne haute de VI (paramètre). Dans `calculate` (ou `validate`) : comparer la Pmoy implicite à NP et émettre un avertissement ou une erreur selon la décision retenue ; ajouter le code dans `CalcModel.kt` et sa traduction dans `:app`.

## Correction (developpeur, 25/11/2026)
- (c) joules non finis ⇒ `InputError.PLANNED_WORK_OUT_OF_RANGE` ; NaN / ≤ 0 ⇒ `PLANNED_WORK_NOT_POSITIVE`.
- (a) Pmoy implicite (joules / durée en s) > `maxIntensityFactor` × FTP (1,5 × FTP) ⇒ `PLANNED_WORK_OUT_OF_RANGE` (10 MJ / 85 min ⇒ 1 961 W : rejeté).
- (a)/(b) Pmoy implicite > NP × 1,05 ou < NP / `maxVariabilityIndex` × 0,95 ⇒ avertissement `WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY` (50 kJ / 85 min ⇒ 9,8 W : signalé). Seuils dans `CyclingParameters` (`plannedWorkTolerance` = 0,05, `maxVariabilityIndex` = 2,0).
- (d) VI NaN, infini ou > 2,0 ⇒ `InputError.VARIABILITY_INDEX_OUT_OF_RANGE`.
- Tests V-J06, V-J07, V-I07 réactivés (V-J06 renforcé avec les codes exacts) ; `:engine:check` : 78 tests, 0 échec, 0 ignoré.
