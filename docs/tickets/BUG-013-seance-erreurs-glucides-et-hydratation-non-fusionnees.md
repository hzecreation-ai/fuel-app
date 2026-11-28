# BUG-013 — Nouvelle séance : les erreurs glucides et eau/sodium ne sont pas affichées ensemble

- **Statut** : corrigé (25/11/2026, corrections après revue du ticket 010)
- **Gravité** : mineure (ergonomie ; aucune valeur fausse affichée)
- **Trouvé par** : qa + relecteur, ticket 010 (25/11/2026)
- **Environnement** : JVM (`SessionQaTest.QA-E02`, `@Ignore("BUG-013")`)

## Étapes
1. Nouvelle séance, Vélo (FTP 210 W), 1 h 25, IF `2`, température `60`.
2. « Calculer ».

## Attendu
La carte « À corriger » liste les deux problèmes (IF hors bornes **et** température hors bornes), comme l'annonce le
ticket 010 (« Erreurs des deux calculs fusionnées, sans doublon »).

## Obtenu
Seule l'erreur d'IF est affichée. Une fois l'IF corrigé, un second « Calculer » fait apparaître l'erreur de
température.

## Analyse / piste
`SessionCalculator.calculate` (`app/src/main/kotlin/app/fuel/feature/session/SessionCalculator.kt:127-129`) renvoie
`SessionOutcome.Invalid` dès que le calcul glucides échoue, sans lancer l'hydratation. Correction proposée : en cas
d'échec glucides, valider aussi l'entrée hydratation (avec la durée saisie, ou ignorer si la durée manque) et
renvoyer `(carbErrors + hydrationErrors).distinct()`. Réactiver `QA-E02`.

## Correction (developpeur, 25/11/2026)
Corrigé avec la revue du ticket 010 : voir la section « Corrections après revue et QA » du ticket 010 (point BUG-013).
