# BUG-199 — Garde-fou `RealAppRuleGuardTest` : une `RealAppRule` qui n'est pas une règle JUnit passe

- **Statut** : ouvert (07/12/2026, revue et QA de la vague 6) — non corrigé
- **Gravité** : mineure (tests seulement). Gêne : un test de l'appli réelle peut perdre la protection de BUG-197 sans que le garde-fou ni le contrôle d'ordre ne le voient.
- **Lié à** : BUG-197, [ADR 012](../decisions/012-fabrique-viewmodels-et-tests-appli-reelle.md), `docs/tests.md` § 110 (Q-197-7)

## Étapes (essai temporaire, non commité)
1. Créer `app/src/test/kotlin/app/fuel/navigation/QaProbeGuardTest.kt` : classe Robolectric avec `private val realApp = RealAppRule()` **sans** `@get:Rule`, `@get:Rule val composeRule = createComposeRule()`, et un test `composeRule.setContent { MainScaffold() }`.
2. `./gradlew :app:testDebugUnitTest --tests "*.QaProbeGuardTest" --tests "*.RealAppRuleGuardTest"`.

## Attendu
`RealAppRuleGuardTest` échoue en nommant le fichier : la règle doit être déclarée `@get:Rule(order = 0)`.

## Obtenu
Les deux classes sont vertes (5/5). Le garde-fou cherche seulement le texte `RealAppRule(` ; la règle n'étant pas appliquée, le contrôle d'ordre à l'exécution ne tourne pas non plus.

## Piste
Dans `RealAppRules.testViolations`, exiger `@get:Rule(order = 0)` suivi de `val … = RealAppRule(` (expression régulière sur le code sans commentaires ni chaînes) et ajouter l'exemple fautif ci-dessus aux exemples de `faulty samples are caught`. Taille : XS.
