# BUG-092 — `AccessibilityAuditTest` échoue de façon aléatoire sur l'historique (« Failed to inject touch input »)

- **Statut** : corrigé dans les tests par la QA (01/12/2026, commit de revue et QA du ticket 020) — constaté pendant la revue et QA du ticket 020 (PR #60, avant merge).
- **Gravité** : majeure pour la CI (échec aléatoire d'un test du ticket, 1 passage complet sur 2 en local) ; aucun effet sur l'appli.
- **Lié à** : ticket 020 (audit d'accessibilité), `app/src/test/kotlin/app/fuel/ui/AccessibilityAuditTest.kt`.

## Étapes
1. `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` (suite complète, machine chargée).

## Attendu
Passage stable.

## Obtenu
1er passage complet de la QA :
```
AccessibilityAuditTest > every screen passes the minimal accessibility audit in light theme FAILED
    java.lang.AssertionError at AccessibilityAuditTest.kt:182
java.lang.AssertionError: Thème clair : 1 écart(s)
[Fiche de séance] navigation impossible : Failed to inject touch input.
```
Le test seul passe (5 sur 5) ; le 2e passage complet passe.

## Cause
Après `tab(R.string.tab_history)`, le test audite puis clique tout de suite sur la ligne « Ressenti à noter ». La liste vient de Room, hors de l'horloge de Compose : `waitForIdle()` ne l'attend pas. Sur une machine chargée, la ligne n'existe pas encore : le clic échoue, et l'audit « Historique » a porté sur un écran vide (faux « 0 écart »). Le message ne gardait que la 1re ligne de l'exception, qui cache la cause (« Reason: … » est sur la ligne suivante). Même risque pour « Ravito », audité sans attendre le chargement.

## Correction (QA, tests seulement)
- Attente explicite de la ligne de l'historique avant l'audit et le clic ; attente du titre de section « Où en est le plan » avant l'audit du Ravito.
- Les messages « navigation impossible » gardent les 2 premières lignes de l'exception (`reason(e)`).
- Vérifié : test seul 3 fois de suite, puis suite complète 2 fois : OK.
