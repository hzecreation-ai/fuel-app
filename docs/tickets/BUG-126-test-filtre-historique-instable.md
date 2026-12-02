# BUG-126 — Test instable : QA-NS04 « filtre de l'Historique gardé » échoue parfois dans la suite complète

- **Statut** : ouvert — constaté en revue + QA du ticket 073 (PR #80), 02/12/2026
- **Gravité** : mineure (test, pas l'appli a priori ; mais un rouge aléatoire en CI bloque les PR)
- **Lié à** : ticket 062 (QA-NS04, `docs/tests.md` §54) ; sans lien avec le 073 (l'échec est avant tout passage par Produits)

## Étapes
1. Tête `feature/073-produits-liste` + tests QA du 073.
2. `./gradlew :app:testDebugUnitTest` (suite complète), deux fois.

## Attendu
`NavigationShellQaTest.history filter is kept when leaving for another tab and coming back` vert à chaque fois.

## Obtenu
1er passage : 1 269 tests, **1 échec** ; 2e passage : 0 échec. La classe seule : verte deux fois sur deux.

```
java.lang.AssertionError: Failed: assertExists.
Reason: Expected exactly '1' node but could not find any node that satisfies:
((ContentDescription = 'Période : 1 an' (ignoreCase: false)) && (Selected = 'true'))
	at app.fuel.ui.NavigationShellQaTest.history filter is kept when leaving for another tab and coming back(NavigationShellQaTest.kt:161)
```

La ligne 161 est l'assertion juste après l'appui sur « 1 an », **avant** le changement d'onglet : le choix n'est pas (encore) sélectionné. Hypothèse : l'historique finit de se charger (Room, asynchrone) après l'appui et l'état du filtre est réinitialisé ou recomposé plus tard ; à vérifier aussi dans l'appli (un appui très tôt sur un filtre perdu ?).

## Piste
Attendre la fin du chargement de l'Historique (`waitUntil` sur un contenu chargé) avant l'appui ; si le filtre choisi pendant le chargement est réellement perdu, c'est un bug de l'écran (ticket à part).
