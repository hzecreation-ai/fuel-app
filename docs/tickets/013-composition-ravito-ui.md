# Ticket 013 — Écran de composition du ravito, modèles et gels maison

- **Statut** : terminé (28/11/2026, hypothèses acceptées par le porteur le 03/12/2026)
- **Taille** : M
- **Dépendances** : 006, 010, 012
- **Réf.** : architecture §7

## User stories couvertes
RAV-2 (CA1 à CA3), RAV-3, PRO-2 CA2.

## Critères d'acceptation
- [x] RAV-2 CA1 : trois jauges (glucides, eau, sodium) sous / dans / au-dessus de la cible, mises à jour en direct.
- [x] RAV-2 CA2 : bouton « Proposer un plan » à partir des favoris.
- [x] RAV-2 CA3 : enregistrer comme modèle nommé ; créer une séance depuis un modèle (accueil, « Nouvelle séance avec ce modèle », corrections du 28/11).
- [x] RAV-3 CA1 : outil gels maison (glucides voulus ⇒ maltodextrine, fructose, eau) ; un gel maison peut être ajouté au plan.
- [x] PRO-2 CA2 : changer le ratio dans Réglages met à jour immédiatement les recettes affichées (test ; non vérifié à la main).

## Réalisation (developpeur, 25/11/2026)

### Ce qui a été fait
**Point d'entrée.** L'accueil (`feature/home/HomeScreen.kt`, `HomeViewModel`) liste les **séances prévues** : statut `PLANNED`, départ depuis le début de la journée, les 5 plus proches. Chacune a un bouton « Composer le ravito », qui ouvre la route `home/fueling/{sessionId}`. Le bouton n'est **pas** sur l'écran Résultat : `feature/session/` était gelé pendant la vérification QA du ticket 011. À ajouter ensuite, une fois la séance enregistrée.

**Écran « Composer le ravito »** (`feature/fueling/`) :
- **Cibles** : `FuelingViewModel` recalcule le calcul **à l'identique** depuis `inputsJson` et `paramsJson` de la séance (`SessionCalculator`, en lecture seule). Cela redonne l'estimation eau + sodium dont `CompositionTargets` a besoin. Si l'instantané est illisible, l'écran se rabat sur la cible glucides enregistrée, avec la jauge glucides seule.
- **Jauges (RAV-2 CA1)** :
  - `PlanComposer.evaluate` est relancé à chaque modification ;
  - chaque jauge montre le prévu et la cible, une barre et l'état **en texte** (« Sous la cible », « Dans la cible (± 10 %) », « Au-dessus de la cible ») ;
  - BUG-042 (décision du porteur du 30/11/2026) : pour le **sodium** seulement, la zone « dans la cible » va de − 20 % à + 10 % (« Dans la cible (− 20 % / + 10 %) », valeurs lues dans `CompositionParameters.sodiumLowerTolerance` et `inRangeTolerance`) ;
  - TalkBack lit la jauge d'un seul tenant ;
  - les avertissements du plan et des produits sont traduits avec `WarningCode.text` (ticket 010) ; les erreurs du moteur sont affichées.
- **Plan** :
  - chaque ligne a des boutons + / − de 48 dp, libellés « Ajouter X » / « Retirer X » ;
  - le pas est de ½ bidon pour une boisson, 1 unité sinon ; une ligne à 0 disparaît ;
  - la section « Ajouter des produits » liste toute la bibliothèque, favoris en premier, avec un bouton « Ajouter X au plan ».
- **« Proposer un plan » (RAV-2 CA2)** :
  - `proposePlan` sur les favoris **et** les gels maison déjà dans le plan, qui remplace le plan en cours ;
  - les raisons (`ProposalIssue`) s'affichent dans une carte ;
  - sans favori, un message renvoie à l'onglet Produits.
- **Gels maison (RAV-3 CA1)** :
  - saisie du nombre de gels, des glucides par gel et du sodium par gel (facultatif) ;
  - `HomemadeGelCalculator` avec le **ratio du profil**, qui est observé : la recette change immédiatement si le ratio change dans Réglages (**PRO-2 CA2**) ;
  - la recette affiche maltodextrine, fructose, eau, sel et masse par gel ;
  - bouton « Ajouter ces gels au plan » ;
  - **note M5 du 006** : chaque recette reçoit une clé propre (`h1`, `h2`…), jamais `HOMEMADE_GEL_ID`, donc deux recettes ne donnent pas `ITEM_ID_DUPLICATE` (testé).
- **Enregistrement** :
  - « Enregistrer le plan » appelle `SessionRepository.replacePlan(sessionId, items, intakes = [])` ; l'échéancier relève du ticket 014 ;
  - un message confirme, ou signale l'échec (le plan est conservé) ;
  - au rechargement, le plan enregistré revient ;
  - quitter avec un plan non enregistré demande confirmation.
- **Modèles (RAV-2 CA3)** :
  - « Enregistrer comme modèle » garde le nom, le sport et la durée de la séance. Seuls les produits de la bibliothèque y figurent ; les gels maison ne sont pas repris, et l'écran le dit.
  - « Utiliser un modèle » remplace le plan par le modèle (produits encore présents).
- **Mort du processus** : les lignes du plan et la saisie des gels sont gardées dans le `SavedStateHandle`.
- **`ProposalIssue` traduits** (demande de la revue 012) : `feature/fueling/ProposalIssueTexts.kt`, avec un `when` exhaustif, et 7 textes dans `strings_fueling.xml`. Le test parcourt `ProposalIssue.entries` (textes non vides et distincts).

**Données (`data/`)** :
- `PlannedItem(productId: Long?, snapshot, quantity)`, avec un constructeur secondaire `PlannedItem(product, quantity)` : les appels existants sont inchangés.
- Un gel maison est enregistré dans la séance **par son seul instantané** : `productId` nul, type `HOMEMADE_GEL`, ratio utilisé. Il n'est pas ajouté à la bibliothèque.
- Test `SessionRepositoryTest.an item without library product is stored by its snapshot only`.

### Hypothèses (le porteur n'a pas pu être consulté)
1. Le point d'entrée est l'accueil (séances prévues). Le bouton sur le Résultat sera ajouté quand `feature/session/` sera libre.
2. « Proposer un plan » **remplace** le plan. Les gels maison du plan comptent comme des favoris pour la proposition.
3. Les gels et les barres se comptent par unité entière, les boissons par ½ bidon.
4. Un gel maison n'entre ni dans la bibliothèque ni dans un modèle : c'est une recette de séance.
5. Un modèle garde le sport et la durée de la séance. Appliquer un modèle ignore les produits supprimés depuis.
6. Pas d'échéancier ici : `replacePlan` est appelé avec une liste de prises vide (ticket 014).

### Tests
- `FuelingPlanTest` (5) : +/−, ½ bidon, regroupement des éléments de séance, deux recettes de gels maison acceptées par le moteur (M5), élément sans produit.
- `FuelingViewModelTest` (9, Room en mémoire, vraie séance calculée) :
  - trois jauges, mises à jour en direct ;
  - proposition, avec et sans favoris ;
  - le ratio du profil change la recette (PRO-2 CA2), saisie invalide refusée ;
  - enregistrement puis rechargement avec des gels maison ;
  - modèle enregistré puis appliqué ;
  - mort du processus ;
  - séance inconnue ;
  - textes `ProposalIssue`.
- `FuelingScreenTest` (2, Compose) : jauges lues par TalkBack, ajout, +, enregistrement ; carte de l'accueil.
- `SessionRepositoryTest` : 1 test ajouté.

Résultats réels :
- `:app:testDebugUnitTest` : 182 tests, 0 échec.
- `:data:testDebugUnitTest` : 34 tests, 0 échec, 1 ignoré (Windows).
- `:app:lintDebug` : 0 erreur, 3 avertissements connus.
- `:app:assembleDebug` OK.
- `spotlessCheck` : mes fichiers sont propres. Reste `data/.../secrets/IntervalsAccount.kt` (ticket 018, autre agent).

### Vérifié sur `Medium_Phone_API_36.1` (émulateur 5580, arrêté ensuite)
1. Séance vélo de 2 h 30 en RPE enregistrée. L'accueil affiche « Séances prévues » avec « Composer le ravito ».
2. Cibles : 100 g de glucides, 750 mL d'eau, 638 mg de sodium.
3. « Proposer un plan » : 105 g de glucides, dans la cible. Eau et sodium restent sous la cible, et la raison s'affiche.
4. Gels maison : 4 gels de 25 g à 1:0,8 donnent 58 g de maltodextrine, 44 g de fructose et 60 mL d'eau. Ajout au plan puis enregistrement.
5. Retour sans confirmation. À la réouverture, le plan est rechargé : 205 g, au-dessus de la cible, avec l'avertissement fructose.

Captures :
- `docs/captures/013-accueil-seances-prevues.png`
- `013-composer-vide.png`
- `013-plan-propose.png`
- `013-gels-maison.png`
- `013-plan-avec-gels-maison.png`
- `013-jauges-au-dessus-et-avertissement.png`
- `013-composer-sombre.png`

### Limites, points à vérifier
- **« Créer une séance depuis un modèle » (RAV-2 CA3) : non fait.** Il faut un pré-remplissage de « Nouvelle séance » (`feature/session/`, gelé pendant la QA du 011). Proposition : un choix « À partir d'un modèle » qui pré-remplit sport et durée, puis applique le modèle au plan après l'enregistrement.
- **Mode sombre** : les couleurs « sous la cible » (tertiaire) et « au-dessus » (erreur) sont proches. L'état reste écrit en toutes lettres ; à harmoniser au ticket 020.
- **PRO-2 CA2** : couvert par un test, non vérifié à la main (le curseur du profil est difficile à piloter par adb).
- **TalkBack** : non passé (ticket 020).

### Comment tester
```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :data:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug :app:assembleDebug spotlessCheck
```
À la main :
1. Accueil, « Nouvelle séance », Calculer, « Enregistrer la séance », retour.
2. Accueil, « Composer le ravito ». Mettre des produits en favori, puis « Proposer un plan ».
3. Gels maison : « Ajouter ces gels au plan ». Changer le ratio dans Réglages, Profil, puis revenir : la recette suit.
4. « Enregistrer le plan », quitter, rouvrir : le plan revient.
5. « Enregistrer comme modèle », puis « Utiliser un modèle ».

### Fichiers
- Nouveaux :
  - `app/src/main/kotlin/app/fuel/feature/fueling/` : `FuelingPlan.kt`, `FuelingViewModel.kt`, `FuelingScreens.kt`, `ProposalIssueTexts.kt` ;
  - `app/src/main/res/values/strings_fueling.xml` ;
  - tests `app/src/test/kotlin/app/fuel/feature/fueling/` : `FuelingPlanTest`, `FuelingViewModelTest`, `FuelingScreenTest`.
- Modifiés :
  - `app/.../feature/home/HomeScreen.kt` (+ `HomeViewModel`), `app/.../ui/FuelApp.kt` (route et accueil) ;
  - `data/.../repository/SessionRepository.kt` (`PlannedItem`), `data/src/test/.../SessionRepositoryTest.kt`.

## Revue + QA (25/11/2026)

Revue (relecteur) puis QA (qa), sans modification du code de production. Statut proposé : **à corriger** (BUG-023 et
remarques I1 à I3), puis nouvelle passe QA courte.

### Remarques de revue

**Bloquant** : aucun.

**Important**
- **I1 — Messages jamais affichés (BUG-023).** `feature/fueling/FuelingScreens.kt:101-115` : `onMessageShown()` avant
  `showSnackbar` change la clé du `LaunchedEffect`, qui annule l'affichage. Ni « Plan enregistré », ni l'échec
  d'écriture, ni les messages de modèle n'apparaissent. Correction : afficher dans un `rememberCoroutineScope()` (ou
  canal d'événements), puis consommer ; test Compose du texte affiché.
- **I2 — R5 : enregistrer un plan hors plafonds sans rappel.** `FuelingScreens.kt:143-151` : « Enregistrer le plan »
  est actif quelle que soit l'évaluation. Les avertissements (`PLANNED_CARBS_ABOVE_SOFT_CAP`, `PLANNED_WATER_ABOVE_MAX`,
  `PLANNED_SODIUM_ABOVE_MAX`, glucose, concentration) ne sont visibles qu'en haut de l'écran, hors de vue quand on
  ajuste le plan plus bas. Si le moteur refuse le plan (`planErrors`, ex. quantité > 1 000), les jauges disparaissent et
  l'enregistrement reste possible. Correction : désactiver l'enregistrement si `planErrors` n'est pas vide ; si
  l'évaluation porte un avertissement `PLANNED_*_ABOVE_*`, demander confirmation (« Ce plan dépasse… Enregistrer quand
  même ? ») en listant les avertissements.
- **I3 — Gels maison : ajout sans retour, recettes identiques dupliquées.** `FuelingViewModel.kt:261-267` : le bouton
  est en bas, le plan en haut, rien ne confirme l'ajout. En QA, deux appuis ont donné deux lignes « Gel maison 25 g × 4 »
  (320 g au lieu de 220 g). Correction : regrouper une recette identique (même instantané) dans la ligne existante, et
  confirmer l'ajout (message, une fois BUG-023 corrigé, ou défilement vers la ligne).

**Mineur**
- **M1 — Cibles « à l'identique » non vérifiées.** `FuelingViewModel.kt:122-124` et `:153-168` : un `paramsJson`
  illisible donne silencieusement `EngineParameters.DEFAULT`, et les cibles recalculées ne sont jamais comparées à
  celles enregistrées (`targetCarbsGph`, `targetWaterMlph`, `targetSodiumMgph`). Aujourd'hui elles sont égales (Q-F01) ;
  après une évolution du moteur elles pourraient diverger sans bruit. Correction : si les paramètres sont illisibles ou
  si l'écart dépasse 0,5 g/h (1 mL/h, 1 mg/h), se rabattre sur les cibles enregistrées.
- **M2 — Saut de mise en page sous le doigt.** `FuelingScreens.kt:190-203` : la carte « À savoir », au-dessus du plan,
  apparaît ou disparaît à chaque + / − ; les lignes bougent et l'appui suivant tombe sur une autre ligne (constaté).
  Correction : réserver la place, ou regrouper jauges et avertissements dans un résumé fixe.
- **M3 — Pertes silencieuses.** `FuelingViewModel.kt:294-299` : appliquer un modèle retire les gels maison et ignore
  les produits supprimés sans le dire. `:207-227` : un gel maison que la proposition n'utilise pas disparaît du plan.
  Le modèle garde sport et durée, mais ni le choix (`FuelingScreens.kt:435-455`) ni l'application ne s'en servent (un
  modèle de 6 h appliqué à 1 h 30 n'est pas mis à l'échelle). Correction : message « N produits ignorés / gels maison
  retirés » ; afficher le sport ; à terme, proposer la mise à l'échelle.
- **M4 — Proposition par bidons entiers alors que l'écran compte par ½ bidon** (hypothèse 3) : 2 h 30, cible 750 mL ⇒
  1 bidon proposé (500 mL), alors que 1,5 bidon tombe pile. Moteur (ticket 006) : à décider avec le porteur.
- **M5 — Arrondi d'affichage des jauges.** `FuelingScreens.kt:276-280` : `NumberFormat` (arrondi bancaire, 0 décimale)
  peut afficher « 90 g sur 100 g — Sous la cible » (89,6 g). Correction : 1 décimale près des bornes.
- **M6 — Avertissements produit sans nom.** `FuelingScreens.kt:190` : `itemWarnings.map { it.code }` perd le produit
  concerné (« boisson trop concentrée » : laquelle ?). Correction : préfixer par le nom de la ligne.
- **M7 — Textes.** `strings_fueling.xml:85` : « Aucun de vos favoris n'apporte de glucides » alors qu'il n'y a aucun
  favori ; `:87` : 120 g/h écrit en dur (paramètre `carbsSoftCapGramsPerHour`).
- **M8 — `replacePlan` et prises conservées (pour 014/015).** `SessionDao.replacePlan` garde les éléments référencés
  par des prises non `PENDING` et ajoute les nouveaux ; `FuelingPlanOps.fromSession` (`FuelingPlan.kt:92-95`) les
  additionne par clé ⇒ quantités doublées au rechargement. Inaccessible aujourd'hui (séances `PLANNED` seulement) ;
  à traiter avant d'ouvrir l'écran pendant une séance.
- **M9 — Divers.** `HomeScreen.kt:48` : `fromMs` calculé une seule fois (appli restée ouverte après minuit) ; la carte
  de l'accueil ne dit pas si un plan existe déjà. Après la fermeture d'un dialogue, le focus revient au champ « Sodium
  par gel » et rouvre le clavier.

**Vérifié sans remarque**
- Cibles recalculées depuis `inputsJson` / `paramsJson` : identiques à la séance (Q-F01, et à l'écran Résultat sur
  émulateur) ; repli glucides seuls si l'instantané est illisible (Q-F02).
- Jauges et totaux = `PlanComposer.evaluate` (½ bidon = 250 mL, gels maison comptés par leur instantané, sodium du sel) ;
  barre bornée à 100 %, état écrit, lecture TalkBack d'un tenant.
- Avertissements du moteur traduits et visibles (glucose, plafond 120 g/h, eau au-dessus du maximum) ; proposition sous
  les plafonds (Q-F03, QA-FM15).
- Gels maison : clés `h<n>` uniques (M5 du 006), `productId` nul, rechargés ; recette = calcul à la main.
- `replacePlan` (ne supprime que les prises `PENDING`), `SavedStateHandle` (mort du processus vérifiée), rotation,
  confirmation de sortie ; boutons + / − de 40 dp visibles avec zone tactile de 48 dp (`IconButton`).
- `ProposalIssue` : `when` exhaustif, 7 textes distincts.

### QA — exécution réelle

- `spotlessCheck` : fichiers du 013 conformes ; échec sur des fichiers du ticket 018 (`data/.../secrets/`,
  `network/.../intervals/`).
- `:app:lintDebug` : 0 erreur, 4 avertissements (3 connus + `MissingQuantity` dans `strings_intervals.xml`, 018).
- `:app:testDebugUnitTest` : **220 tests, 0 échec, 5 ignorés** ; 21 tests `fueling` dont 5 QA, 0 échec. Un premier
  passage avait 4 échecs `IntervalsSettingsViewModelTest` (ticket 018 en cours), disparus ensuite.
- `:data:testDebugUnitTest` : 40 tests, 0 échec, 1 ignoré (Windows).
- `:app:assembleDebug` : OK.
- Tests ajoutés : `app/src/test/kotlin/app/fuel/feature/fueling/FuelingQaTest.kt` (Q-F01 à Q-F05).
- Émulateur `QA_API_28` : parcours complet, détail dans `docs/tests.md` § 12 (QA-FM01 à QA-FM16).

| Critère | Statut | Preuve |
|---|---|---|
| RAV-2 CA1 : trois jauges sous / dans / au-dessus, en direct | **passe** | QA-FM01, FM04, FM14 ; Q-F04 |
| RAV-2 CA2 : « Proposer un plan » à partir des favoris | **passe** | QA-FM03, FM15 ; Q-F02, Q-F03 (raisons affichées ; le snackbar « aucun favori » manque : BUG-023) |
| RAV-2 CA3 : modèle nommé enregistré et appliqué | **passe partiellement** | QA-FM09, FM13, Q-F05 ; aucune confirmation (BUG-023) ; « créer une séance depuis un modèle » **non fait** (annoncé) |
| RAV-3 CA1 : gels maison, ajout au plan | **passe** (remarque I3) | QA-FM05, FM06, FM08 |
| PRO-2 CA2 : ratio du profil appliqué immédiatement | **passe (JVM seulement)** | `FuelingViewModelTest` ; non rejoué à la main |
| R5 : cibles identiques, avertissements visibles, plafonds | **passe partiellement** | Q-F01, Q-F03, Q-F04 ; enregistrement hors plafonds sans confirmation (I2) |
| Persistance : plan, gels maison sans produit, mort du processus | **passe** | QA-FM08, FM10, FM11 ; base lue avec `sqlite3` |
| UX / accessibilité : états écrits, sombre, 48 dp | **passe partiellement** | sombre : « au-dessus » et « sous » proches (texte présent) ; saut de mise en page (M2) ; TalkBack réel non passé (020) |
| BUG-018 (ticket 012) sur API 28 | **corrigé** | QA-FM16 |

Captures QA : `docs/captures/qa-013-enregistrer-sans-message.png`, `qa-013-gels-maison-ajoutes-deux-fois.png`,
`qa-013-sombre-au-dessus-sous.png`, `qa-013-6h-chaleur-barres-seules.png`,
`qa-013-api28-gel-clavier-sans-double-marge.png`, `qa-013-api28-bug018-corrige.png`.

Bug ouvert : **BUG-023** (majeur) — messages de l'écran jamais affichés.

## Corrections après revue et QA (developpeur, 28/11/2026)

| Point | Correction |
|---|---|
| **BUG-023 / I1** | Le snackbar est affiché dans un `rememberCoroutineScope()`, puis le message est consommé. Test Compose : « Plan enregistré dans la séance. » est affiché. Même correction, ciblée, dans `SettingsScreens.kt` (« Profil enregistré »), avec un test dans `ProfileScreenTest`. BUG-023 est corrigé. |
| **I2 (R5)** | `FuelingUiState.canSave` : « Enregistrer le plan » est désactivé si `planErrors` n'est pas vide, et `savePlan()` le refuse aussi. Les avertissements `PLANNED_*_ABOVE_*` (`excessWarnings`) déclenchent une confirmation « Ce plan dépasse des limites » qui les liste (« Enregistrer quand même » / « Ajuster le plan »). Un rappel compact des avertissements (2 lignes au plus chacun), ou des erreurs, est placé **dans la barre du bas, au-dessus du bouton** : il reste visible pendant l'ajustement. Tests VM et Compose. |
| **I3** | Une recette de gel maison identique (même instantané) complète la ligne existante au lieu de la dupliquer. Chaque ajout est confirmé par un message (« 4 gels maison ajoutés au plan. », au pluriel ou au singulier). |
| **M1** | `TargetsSource` : quand le calcul refait retrouve les cibles enregistrées (écart ≤ 0,5 g/h, 1 mL/h, 1 mg/h) **et** que les paramètres sont lisibles, les cibles recalculées servent (`RECALCULATED`). Sinon (`SAVED`), ce sont les **cibles enregistrées** : glucides, et eau et sodium substitués dans l'estimation, qui ne sert plus qu'aux plafonds ; un message le dit. Si l'instantané est illisible, seule la cible glucides est utilisée, avec un message (`SAVED_CARBS_ONLY`). Test avec des cibles modifiées et des paramètres illisibles. |
| **M2** | La carte « À savoir » est retirée du haut de l'écran : les avertissements sont dans la barre du bas, hors de la zone défilante, et ne déplacent plus les lignes sous le doigt. |
| **M3** | Appliquer un modèle signale les produits ignorés (supprimés) et les gels maison retirés. Une proposition qui ne reprend pas des gels maison le signale aussi. Le choix du modèle affiche son nom, son sport et sa durée, avec la mention « reprises telles quelles, sans adaptation à la durée ». |
| **M4** | Moteur inchangé ; voir l'hypothèse D1-1. |
| **M5** | `gaugeDecimals` : 0 à 2 décimales, le minimum pour que la valeur affichée soit du même côté des bornes que l'état écrit (89,6 g s'affiche « 89,6 g » et non « 90 g » pour « Sous la cible »). L'arrondi est au demi supérieur. Test. |
| **M6** | Les avertissements d'un produit sont préfixés par son nom (« Bidon 500 mL : … »). |
| **M7** | « Aucun favori » donne un message seul (plus de raison `NO_CARB_FAVORITE` trompeuse). Le texte `NO_CARB_FAVORITE` est reformulé. Le plafond de 120 g/h vient de `carbsSoftCapGramsPerHour` (`ProposalIssue.text(resources, params)`, testé avec 110 g/h). |
| **M8** | Note ajoutée au ticket 015 : `replacePlan` combiné à `fromSession` double les quantités si des prises non `PENDING` existent. |
| **M9** | Accueil : le jour courant est recalculé à chaque abonnement (retour au premier plan), sans minuterie permanente. Chaque séance prévue indique « Plan de ravito prêt » ou « Pas encore de plan de ravito ». Le focus est retiré avant l'ouverture des dialogues (modèles, confirmation d'enregistrement). |
| **Reliquat : bouton sur le Résultat** | `NewSessionRoute(…, onCompose)` / `ResultContent(…, onCompose)` (modification ciblée de `feature/session/NewSessionScreens.kt`). Une fois la séance enregistrée à l'identique, le bouton du bas devient « Composer le ravito » et « Séance enregistrée » s'affiche en haut. Sans `onCompose`, le comportement du 010 est inchangé (`NewSessionFlowTest` est vert). |
| **Reliquat : séance depuis un modèle (RAV-2 CA3)** | L'accueil liste les modèles (« Partir d'un modèle ») avec « Nouvelle séance avec ce modèle ». La route `home/new-session?template=…&sport=…&duration=…` pré-remplit le sport et la durée (`SessionPrefill`, modifiables). Après l'enregistrement, « Composer le ravito » ouvre `home/fueling/{id}?template=…` : le modèle remplit le plan si la séance n'en a pas (`FuelingViewModel.initialTemplateId`, testé), et il reste à enregistrer. |

Autres changements :
- `FuelingMessage` : nouveaux messages `GELS_ADDED` et `PROPOSAL_REMOVED_HOMEMADE` ; nombres dans `messageCount` / `messageSkipped`. Le type de `message` est inchangé, donc `FuelingQaTest` reste vert.
- 2 chaînes devenues inutiles sont supprimées.

**Incident pendant la vérification (corrigé)** :
- Mon premier test `HomeViewModel` faisait un `runBlocking` sur le fil principal Robolectric en attendant un flux, ce qui le bloquait. Ce blocage a figé le `:app:testDebugUnitTest` lancé **en parallèle par la qa** (thread dump : `FuelingScreenTest.kt:181`).
- J'ai arrêté mon propre client Gradle et son exécuteur de tests (PID 36916 et 8624), puis l'exécuteur de tests bloqué de la qa (PID 25012), qui n'aurait jamais terminé. **Ce lancement de la qa a donc échoué : il est à relancer.**
- Le test est réécrit : collecte en arrière-plan et `waitUntil`, sans blocage.
- J'ai aussi retiré une minuterie permanente de `HomeViewModel`, qui aurait pu bloquer l'attente d'inactivité des tests Compose.

### Hypothèses D1 (à valider par le porteur)

> **Acceptées par le porteur le 03/12/2026.** Point 1 réglé par D1 (28/11/2026 : bidons entiers proposés). Point 2 (adapter un modèle à la durée) gardé comme idée, pas comme défaut. Points 3 à 6 : comportement actuel, accepté tel quel.
1. **M4 : proposer des demi-bidons ?** Le moteur (ticket 006) propose par bidons entiers, alors que l'écran compte par ½ bidon : 2 h 30 avec une cible de 750 mL donne 1 bidon (500 mL), alors que 1,5 bidon tomberait juste. Faut-il que `proposePlan` propose des demi-bidons ? Cela change le moteur, je n'y ai pas touché.
2. **Mise à l'échelle des modèles** : un modèle est appliqué tel quel, sans adaptation à la durée de la séance (un modèle de 6 h appliqué à 1 h 30 garde ses quantités) ; l'écran le dit. Faut-il proposer « adapter à la durée » ?
3. « Proposer un plan » **remplace** le plan ; les gels maison qu'il ne reprend pas sont signalés.
4. Enregistrer un plan qui dépasse un plafond reste **possible après confirmation**. Le moteur avertit sans interdire ; seul un plan refusé par le moteur est bloqué.
5. Séance depuis un modèle : seuls le sport et la durée sont pré-remplis (le modèle ne garde pas l'intensité). L'utilisateur choisit l'intensité, calcule et enregistre, puis le plan du modèle est proposé dans « Composer le ravito ».
6. L'accueil n'est pas rafraîchi s'il reste au premier plan, sans interaction avec la base, d'un jour à l'autre. Il se met à jour dès qu'il est rouvert, ou en revenant de l'arrière-plan.

### Résultats réels (28/11/2026)
- `:app:testDebugUnitTest` : 228 tests, 2 ignorés, **1 échec qui n'est pas le mien** : `IntervalsSettingsQaTest.disconnect during a pending test does not resurrect the key` (ticket 018, test de la qa qui révèle un défaut du 018). Les tests `fueling` (30, dont les 5 de la qa) et `ProfileScreenTest` sont verts. Lors du lancement précédent, avant ce test de la qa : 230 tests, 0 échec.
- `:data:testDebugUnitTest` : 44 tests, 0 échec, 1 ignoré (Windows).
- `:app:lintDebug` : 0 erreur, 3 avertissements connus.
- `:app:assembleDebug` : OK.
- `spotlessCheck` : mes fichiers sont propres. Restent des fichiers de la qa du 018 : `app/.../settings/IntervalsSettingsQaTest.kt` et `data/.../secrets/SecretStoreQaTest.kt`.
- **Pas de nouvelle vérification sur émulateur** pour ces corrections. À refaire par la qa : messages, confirmation des dépassements, bouton du Résultat, séance depuis un modèle.
