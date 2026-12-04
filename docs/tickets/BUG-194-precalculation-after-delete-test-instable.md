# BUG-194 — `PrecalculationAfterDeleteTest` échoue de façon aléatoire en CI

- **Statut** : à faire
- **Gravité** : mineure (test seulement), mais bloque des PR au hasard
- **Constaté** : CI de la PR #135 (ticket 101) : échec une fois, vert à la relance sans changement ; déjà vu plus tôt selon le chef de projet.

## Constat
`app/src/test/kotlin/app/fuel/feature/home/PrecalculationAfterDeleteTest.kt` échoue parfois en CI (GitHub Actions) et jamais, à ce jour, en local.

## Attendu
- Trouver la cause (journaux des exécutions CI de la PR #135 via `gh run list` / `gh run view --log-failed`, ordre ou parallélisme des tests, attente sur coroutine ou Flow non déterministe, horloge, Room en mémoire, dispatcher). 
- La corriger dans le test (ou dans le code si c'est un vrai bug de production : le dire).
- Prouver la stabilité : lancer le test au moins 30 fois de suite (et la classe voisine si partage d'état) sans échec ; noter la commande.
- Aucune attente locale ni heure réelle (`TestClockGuardTest`).
