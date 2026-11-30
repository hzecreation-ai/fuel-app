# BUG-079 — Test `TabStackQaTest` (fiche 045 depuis l'Accueil) en échec selon l'heure

- **Statut** : ouvert, constaté pendant la QA du ticket 049 le 30/11/2026 vers 23 h UTC. **Indépendant du ticket 049** (aucun fichier de l'Accueil ni des onglets modifié).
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
