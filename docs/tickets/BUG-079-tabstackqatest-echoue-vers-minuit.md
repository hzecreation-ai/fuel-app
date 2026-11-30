# BUG-079 — Test `TabStackQaTest` (fiche 045 depuis l'Accueil) en échec selon l'heure

- **Statut** : corrigé, développeur, 30/11/2026 — constaté pendant la QA du ticket 049 le 30/11/2026 vers 23 h UTC. **Indépendant du ticket 049**.
- **Gravité** : mineure (test seulement ; rend la CI rouge à certaines heures).
- **Lié à** : ticket 045 (fiche depuis l'Accueil), BUG-055 (pile des onglets).

## Étapes
1. Lancer `./gradlew :app:testDebugUnitTest --tests '*TabStackQaTest'` vers 23 h (machine en UTC).

## Attendu
Test vert, quelle que soit l'heure.

## Obtenu
`TabStackQaTest > home record (045) left for history - home tab shows the home root, not the record FAILED` :
`ComposeTimeoutException: Condition still not satisfied after 10000 ms` à `TabStackQaTest.kt:160` (la vignette « faite » de la séance n'apparaît pas sur l'Accueil). Échec 4 fois de suite à 23 h 0x UTC ; le même test passait au premier passage de la suite, quelques minutes avant.

## Cause probable (non confirmée)
Données dépendantes de l'horloge : séance Intervals.icu à `LocalDateTime.now()` (90 min, finit après minuit) et séance faite à `currentTimeMillis() - 3 h` (`TabStackQaTest.kt:55`, `:76`) ; près de minuit, la séance à venir et la séance faite ne tombent plus le même jour pour l'Accueil.

## Piste
Horloge fixe injectée (ou heures relatives à midi du jour) dans le test.

## Cause (confirmée)
L'accueil (`HomeViewModel`) cherche les séances Intervals.icu enregistrées **depuis le début du jour courant** (`savedIntervalsSessions(clock)`). La séance faite était créée à « maintenant − 3 h » : entre minuit et 3 h (heure locale ; 23 h UTC = minuit à Paris), elle tombait la veille et la vignette « Terminée » n'apparaissait pas.

## Correction (développeur, 30/11/2026)
- `AppContainer.clock` (horloge système par défaut, `by lazy`) est passé à `HomeViewModel` par la fabrique de l'accueil (`FuelApp.kt`) : remplaçable dans les tests, aucun changement de comportement dans l'appli.
- `TabStackQaTest` fige l'horloge à midi du jour (`Clock.fixed`) et l'utilise pour la séance Intervals.icu, la séance faite (midi − 3 h), l'accueil (`container.clock`) et le pré-calcul (`SessionPrecalculator(clock = …)`) : le test ne dépend plus de l'heure.
