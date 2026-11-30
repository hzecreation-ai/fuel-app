# BUG-053 — Tests instables : nettoyage du PoC au démarrage et liste Intervals.icu de Nouvelle séance

- **Statut** : en cours (branche `fix/BUG-053-tests-instables`)
- **Gravité** : majeure pour l'équipe (CI rouge au hasard, relances, défauts réels masqués) ; défaut appli mineur (voir cause 1)
- **Lié à** : BUG-036 (même famille), ticket 015 (nettoyage du PoC), ticket 036 (liste Intervals.icu de Nouvelle séance), PR #30 (`maxParallelForks`)

## Constat (30/11/2026)
Échecs ponctuels de `./gradlew :app:testDebugUnitTest`, chaque test relancé seul passe :
1. `ProfileScreenTest` : `kotlinx.coroutines.test.UncaughtExceptionsBeforeTest` ; l'exception d'origine est une `NullPointerException` levée dans `FuelApplication.removePocLeftovers`, lancée pendant un test **précédent**.
2. `IntervalsPickQaTest > badge appears as soon as the session is saved while the list is shown` (suite complète) : `performScrollTo` échoue, nœud « Sweet spot 3x15 » introuvable.

Depuis la PR #30, les tests `:app` tournent sur plusieurs JVM en parallèle : la machine est plus chargée, les fils d'arrière-plan plus lents, les entrelacements plus variés.

## Reproduction
`./gradlew :app:testDebugUnitTest --rerun-tasks` plusieurs fois de suite ; échec rare, non reproductible à la demande.

## Attendu
Suite verte à chaque passe, sans `@Ignore` ni relance automatique.

## Cause
_(à compléter)_

## Correction
_(à compléter)_

## Comment tester
_(à compléter)_
