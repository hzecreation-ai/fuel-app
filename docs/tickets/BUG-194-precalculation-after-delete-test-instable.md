# BUG-194 — `PrecalculationAfterDeleteTest` échoue de façon aléatoire en CI

- **Statut** : en revue
- **Gravité** : mineure (test seulement), mais bloque des PR au hasard
- **Constaté** : CI de la PR #135 (ticket 101) : échec une fois, vert à la relance sans changement ; déjà vu plus tôt selon le chef de projet.

## Constat
`app/src/test/kotlin/app/fuel/feature/home/PrecalculationAfterDeleteTest.kt` échoue parfois en CI (GitHub Actions) et jamais, à ce jour, en local.

## Attendu
- Trouver la cause (journaux des exécutions CI de la PR #135 via `gh run list` / `gh run view --log-failed`, ordre ou parallélisme des tests, attente sur coroutine ou Flow non déterministe, horloge, Room en mémoire, dispatcher). 
- La corriger dans le test (ou dans le code si c'est un vrai bug de production : le dire).
- Prouver la stabilité : lancer le test au moins 30 fois de suite (et la classe voisine si partage d'état) sans échec ; noter la commande.
- Aucune attente locale ni heure réelle (`TestClockGuardTest`).

## Réalisation (développeur, 04/12/2026)
Branche `fix/194-test-precalculation-instable` (depuis `integration/021-kerozen` @ 1743377). **Test seulement : aucun code de production modifié.**

### Échecs CI retrouvés
| Exécution | Branche | Test | Ligne |
|---|---|---|---|
| 47322031560 (04/12) | `develop` | `an outdated precomputation is redone in the background as soon as the session is deleted` | 305 : `assertEquals(forecasts + 2, weather.calls.get())` |
| 47326799268, essai 1 (04/12, PR #135) | `feature/101-dette-du-094` | `QA profile changed while the session exists, then deleted, …` | 352 : `assertNull(precalculator.get(workout(), updated, …))` |

Le fichier de test n'a pas changé entre ces deux exécutions et 1743377 (numéros de ligne fiables).

### Cause
Le test avançait dès que la **vignette** ([HomeViewModel.upcoming]) montrait le changement, alors que les **passes de pré-calcul** de l'accueil tournent ailleurs :
1. l'accueil lit les séances enregistrées par **deux abonnements Room distincts** (`savedByExternalId` est un `Flow` froid, collecté une fois par `upcoming` et une fois par l'entrée des passes) : voir la vignette changer ne dit pas que la passe a vu le changement ;
2. la passe tourne sur `Dispatchers.Default` ; la première écrit la séance 92000003 puis continue avec 92000001. `awaitCondition { precomputed() != null }` rendait la main alors qu'elle n'était pas finie ;
3. les faux position/météo ne suspendent jamais : une passe annulée par `collectLatest` va quand même au bout et écrit son résultat.

Sur un runner chargé (CI : `lint test assembleDebug` en parallèle, 2 forks de test), la passe en retard tombait après `nowMillis += 31 min` ou après la modification du profil :
- ligne 305 : la prévision de 92000001 était demandée avant la photo des compteurs, mais son résultat était écrit après `nowMillis +=`, donc daté de la nouvelle heure ; la passe déclenchée par la suppression ne le refaisait pas : **+1 prévision au lieu de +2** ;
- ligne 352 : l'entrée des passes avait encore l'ancienne liste de séances enregistrées (sans 92000003) quand le nouveau profil est arrivé ; la passe calculait 92000003 pour le nouveau profil.

**Reproduit en local** en retardant de 300 ms la fausse météo pour 92000001 (modification temporaire, non commitée) : même échec que la CI, `expected:<4> but was:<3>` à l'assertion de la ligne 305 (et le test 025 voisin échouait aussi).

**Pas un bug de production** : en production, position et météo suspendent vraiment (réseau), donc une passe annulée s'arrête. Le décalage entre les deux abonnements Room peut, au pire, faire calculer une fois une séance qu'on vient d'enregistrer (une prévision de plus). Ce résultat reste valable (clé : séance, profil, paramètres) et, par BUG-075, il est de toute façon gardé.

### Correction (test seulement)
- `PassDispatcher` : répartiteur des passes injecté dans `SessionPrecalculator` (paramètre `dispatcher` déjà existant). Il délègue à `Dispatchers.Default`, comme en production, et compte les tâches lancées et finies. Chaque passe commence par un `withContext` sur ce répartiteur.
- `afterPrecalcPass { action }` : exécute l'action (création, suppression, import, profil, actualisation), puis attend qu'une passe **lancée après l'action** soit finie et qu'aucune autre ne tourne (attente commune `awaitCondition`, aucun `sleep`, aucune heure réelle).
- `openedHome()` : attend la fin de la **première passe** (deux séances pré-calculées, rien en cours) ; `saveLinked()` et `deleteFromRecord()` attendent la passe de l'écriture.
- Les `awaitCondition { pré-calcul != null }` qui suivaient une suppression deviennent des assertions : la passe est finie, le résultat doit déjà être là. Ces assertions sont plus strictes qu'avant.
- Aucun test retiré ; les 8 scénarios et leurs assertions sont gardés.

### Preuve de stabilité
- Avec les retards temporaires (300 ms sur la météo de 92000001, puis 120 ms sur chaque prévision et 150 ms sur chaque position) : 8/8 verts, alors que l'ancien test échouait avec le premier retard.
- `./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.home.PrecalculationAfterDeleteTest' --rerun` × 30 de suite : **30/30 verts**.
- Conditions proches de la CI : `./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.home.*' --rerun` × 30, avec le paquet entier (classes voisines dans les mêmes forks, ordre variable) et 24 boucles actives qui saturent le processeur : **30/30 verts** (296 tests par exécution, 0 échec).
- `./gradlew spotlessApply` puis `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : BUILD SUCCESSFUL (app 2190, data 188, engine 494, network 143 tests, 0 échec).

### Hypothèses et points à trancher
- `savedByExternalId` collecté deux fois, donc deux requêtes Room par écriture. Un `shareIn` supprimerait le décalage et une requête par écriture, mais c'est une modification de production. Je ne l'ai pas faite, faute de défaut visible ; c'est à l'architecte de décider.
- Autre test instable vu dans les mêmes journaux, **hors périmètre** : `ProposalPlainWaterAdviceQaTest > Q-055-14 worst case of the advice stays under 100 ms` (`:engine:test`, ligne 306). Il a échoué 3 fois le 02/12 (exécutions 46956829431, 46959119845, 46959495487) : c'est une mesure de durée réelle, sensible à la charge du runner. Je propose une fiche à part.

### Comment tester
`./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.home.PrecalculationAfterDeleteTest'` (relancer avec `--rerun`).
