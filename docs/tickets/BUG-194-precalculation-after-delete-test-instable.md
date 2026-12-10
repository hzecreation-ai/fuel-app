# BUG-194 — `PrecalculationAfterDeleteTest` échoue de façon aléatoire en CI

- **Statut** : corrigé — fusionné dans develop (PR #136, 04/12/2026) — statut précédent : revue + QA favorables (04/12/2026)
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
| 47322031560 (04/12) | `develop` | `an outdated precomputation is redone in the background as soon as the session is deleted` | 305 : `assertEquals(positions + 1, location.calls.get())` (corrigé en revue : la fiche citait la ligne 306, `forecasts + 2`) |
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
- Autre test instable vu dans les mêmes journaux, **traité ici, voir « Autre test instable (Q-055-14) »** : `ProposalPlainWaterAdviceQaTest > Q-055-14 worst case of the advice stays under 100 ms` (`:engine:test`, ligne 306). Il a échoué 3 fois le 02/12 (exécutions 46956829431, 46959119845, 46959495487) : c'est une mesure de durée réelle, sensible à la charge du runner.

### Comment tester
`./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.home.PrecalculationAfterDeleteTest'` (relancer avec `--rerun`).

## Autre test instable (Q-055-14)
Ajouté au périmètre par le chef de projet (04/12/2026), traité en revue et QA.

**Test** : `engine/src/test/kotlin/app/fuel/engine/composition/ProposalPlainWaterAdviceQaTest.kt`, `Q-055-14 worst case of the advice stays under 100 ms` (`:engine:test`).

**Échecs CI** (lus avec `gh run view <id> --repo hzecreation-ai/fuel-app --log-failed`, sans relance) :

| Exécution | Date | Branche | Ligne |
|---|---|---|---|
| 46956829431 | 02/12 19:51 | `feature/086-profil-sudation-unique` (da215f8) | 306 |
| 46959119845 | 02/12 20:04 | `feature/097-plafond-glucides-duree` (e502b85) | 306 |
| 46959495487 | 02/12 20:06 | `feature/089-menage-code-mort` (533b23c) | 306 |

**Analyse** : dans ces trois commits, la ligne 306 est l'ancienne assertion **absolue** `médiane ≤ 100 ms`, vérifiée aussi en CI. C'est exactement BUG-176, corrigé le 03/12 (4c01541, ticket 090) : sur la CI, seul le **rapport** au moteur d'avant le 055 est vérifié (≤ 1,0 ; mesuré ≈ 0,47), le seuil absolu d'ENF-9 reste vérifié en local. Depuis 4c01541 : 16 exécutions CI, 2 échecs, tous deux sur `PrecalculationAfterDeleteTest` (47322031560 et 47326799268 essai 1), **aucun** sur Q-055-14. Les trois échecs signalés étaient donc déjà corrigés.

**Ce qui restait fragile** : le rapport était calculé entre deux médianes prises chacune sur toute la série (30 mesures alternées). Une rafale de charge qui touche plus de mesures d'une série que de l'autre décale les deux médianes différemment.

**Choix** : garder une mesure de durée réelle (l'intention du test : le conseil « eau plate » ne doit pas rendre la proposition plus lente que le moteur d'avant, et ≤ 100 ms en local) mais vérifier sur la CI la **médiane des rapports de chaque paire** mesurée coup sur coup (`interleavedTimings`). Les deux mesures d'une paire subissent la même charge. Seuil inchangé (1,0) : marge d'un facteur 2 environ. Écartés :
- borne absolue beaucoup plus large : dépend toujours de la machine (mesuré jusqu'à 105 ms sous charge en local, alors que le code n'a pas changé) ;
- compter les opérations : il faudrait instrumenter le moteur (code de production) pour une garantie qu'ENF-9 ne demande pas ;
- test de performance non bloquant : perdrait la seule garde automatique contre une régression de durée du 055.

**Preuve** : `CI=true ./gradlew :engine:test --tests 'app.fuel.engine.composition.ProposalPlainWaterAdviceQaTest' --rerun` × 30 de suite avec 24 boucles actives qui saturent les 24 cœurs : **30/30 verts**. Rapport médian par paires de 0,50 à 0,59 (rapport des médianes, ancienne mesure, de 0,48 à 0,57 sur les mêmes exécutions) ; médiane absolue de 42 à 105 ms (une fois > 100 ms : le seuil absolu, local seulement, aurait échoué sous cette charge).

## Revue et QA (04/12/2026)
**Verdict : favorable.** Commit de revue sur la branche ; aucun code de production modifié.

### Revue de `PrecalculationAfterDeleteTest`
- **Synchronisation correcte** : `PassDispatcher` délègue à `Dispatchers.Default` (comme en production) et compte les tâches. Avec les faux qui ne suspendent pas, une passe est une seule tâche ; `finished` n'augmente qu'après la fin du bloc, donc après l'écriture du cache (`ConcurrentHashMap`) et des compteurs. `idle` lit `finished` puis `started` : la lecture ne peut pas donner « au repos » à tort (`finished ≤ started`, compteurs croissants).
- **Pas d'attente cachée** : uniquement `awaitCondition` (délai maximal commun, message explicite) ; ni `sleep`, ni heure réelle (`TestClockGuardTest` vert). Si une action ne lance aucune passe, le test échoue en fin de délai avec « passe de pré-calcul lancée par l'action, puis terminée » : pas de blocage silencieux.
- **Couverture** : les 8 scénarios et toutes les assertions sont gardés ; trois `awaitCondition` sur le résultat deviennent des assertions immédiates une fois la passe finie, et `openedHome()` exige maintenant les **deux** séances pré-calculées : plus strict qu'avant.
- **Diagnostic « pas un bug de production »** : convaincant. Reproduit indépendamment : en ajoutant 200 ms d'attente bloquante à chaque position et chaque prévision des faux (modification temporaire, non commitée), l'**ancien** test échoue (lignes 306 `forecasts + 2` et 332 `positions + 1`) et le **nouveau** passe 8/8. En production, position et météo suspendent vraiment : une passe annulée par `collectLatest` s'arrête ; le double abonnement Room peut au pire coûter une prévision de trop.
- **Correction de la fiche** : l'échec 47322031560 est à la ligne 305, `assertEquals(positions + 1, location.calls.get())` (compte des **positions**), et non `forecasts + 2` (306). Même mécanisme, vraisemblablement : une passe en retard (par exemple celle de l'enregistrement, qui refait 92000001 tant que la première passe n'a pas écrit son résultat) demande sa position après la photo des compteurs.

### Réserves (non bloquantes)
- `started` compte les **tâches**, pas les passes. Une passe suspendue (`location.hang`) puis annulée reprend sur ce répartiteur et compterait comme « une passe lancée après l'action ». Aucun scénario actuel n'enchaîne `afterPrecalcPass` derrière une passe bloquée (avec `hang`, toutes les passes trouvent le cache valable et ne demandent pas de position), donc sans effet aujourd'hui ; à garder en tête si on ajoute un tel scénario.
- Le double abonnement Room (`savedByExternalId` collecté deux fois) reste en production ; un `shareIn` est une décision d'architecte (point du développeur, confirmé).
- Q-055-14 en local : le seuil absolu de 100 ms peut échouer sur un poste saturé (105 ms mesuré avec 24 boucles actives). Il ne tourne pas en CI. Pas de changement : c'est l'exigence ENF-9.

### Preuves
- `./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.home.PrecalculationAfterDeleteTest' --rerun` × 30 de suite, avec 24 boucles actives (24 cœurs saturés) : **30/30 verts** (8 tests par exécution).
- Retards injectés (200 ms par position et par prévision, temporaire) : nouveau test 8/8, ancien test 2 échecs.
- Q-055-14 : voir la section ci-dessus (30/30 sous charge, `CI=true`).
- `./gradlew spotlessApply` puis `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : BUILD SUCCESSFUL (app 2190, data 188, engine 494, network 143 tests, 0 échec ; tests `:app` relancés hors cache avec `--rerun` : 0 échec). Détail : `docs/tests.md` §104.
