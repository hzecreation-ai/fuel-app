# Ticket 085-d2 — Triathlon : ravito par segment

- **Statut** : Revue + QA verte (10/12/2026), prêt pour la PR ; triathlon toujours invisible (085-d4)
- **Taille** : M
- **Dépendances** : 085-d1
- **Parent** : 085-d (découpage de l'architecte, `docs/revues/2026-12-10-085d-architecte.md` § 5 et § 8)
- **Sources** : maquette `docs/design/085-triathlon.md` § 3 (décision du porteur n° 4 : un écran à sélecteur) ; revue du PO `docs/revues/2026-12-10-085d-po.md` ; revue de l'architecte § 5 (elles priment sur la maquette).

## Objectif
Composer le ravito d'un triathlon dans un seul écran « Composer le ravito » à sélecteur Vélo · bidon / Course · flasque, avec les cibles de chaque segment et un seul enregistrement.

## Critères d'acceptation
- [x] Ravitaillement proposé par segment avec son contenant (`session_item.segmentPosition`) (CA 8 de la fiche 085-d).
- [x] Sélecteur Vélo / Course seulement, « bidon » / « flasque » lus dans le catalogue des sports (aucun texte en dur selon le nom du sport) ; options ≥ 64 dp ; état de chaque segment (« Dans la cible », « À composer », « Rien à prendre ») = couleur + icône + mot.
- [x] Cibles par segment : `SegmentTargets.of(session, segments)` (recalcul de `MultisportEngine` depuis `inputsJson` + `paramsJson`, `segment.compositionTargets()`) ; cibles enregistrées du `MultisportDetailsSnapshot` prioritaires si le recalcul diffère (tolérances de `SavedSessionIntakes`).
- [x] `FuelingViewModel` : segment sélectionné, lignes, cibles et évaluation par segment ; `PlanComposer` inchangé, appelé avec les cibles du segment affiché ; changer de segment ne perd pas la saisie de l'autre.
- [x] « Proposer un plan » ne touche que le segment affiché ; pour la course, il déduit du stock suivi (ticket 050) les quantités déjà prévues pour le vélo (test).
- [x] « Enregistrer le plan » enregistre les deux segments (`replacePlan`, chaque produit avec son `segmentPosition`) ; actif même si un seul segment est composé ; quitter avec des changements non enregistrés : dialogue existant.
- [x] Rouvert, chaque produit revient dans son segment.
- [x] Modèles (ticket 029) : appliquer / enregistrer un modèle agit sur le segment affiché.
- [x] Segment sans prise (course d'un S) : `EmptyState` « Rien à emporter pour la course : bois selon ta soif. » et pastille « Rien à prendre ».
- [x] Ouverture sur le premier segment « À composer » (sinon Vélo).
- [x] « Composer le ravito » proposé pour un triathlon enregistré avec des prises (résultat, accueil).
- [x] Parcours d'une séance simple inchangé (tests UI existants verts).

## Textes du PO à reprendre (revue des points du 085-d1, point 1 — `docs/revues/2026-12-10-085d1-po-points.md`)
- [x] `fueling_tri_run_nothing` : « Pas de glucides pour la course. Eau : environ %1$s mL, selon ta soif. » (eau du moteur pour la course). « Rien à emporter pour la course : bois selon ta soif. » seulement si eau **et** sodium de la course valent 0.
- [x] Même règle pour un vélo sans glucides d'un triathlon court : l'eau et le sodium du segment restent chiffrés, comme sur la carte du résultat (085-d1).

## Réalisation (développeur, 10/12/2026)

### Ce qui a été fait
- **Cibles par segment** (`feature/fueling/SessionTargets.kt`) : `SegmentTargets.of(session, segments)` → `Map<MultisportLeg, SessionTargets>` (vélo, course). Recalcul `MultisportCalculator` depuis `inputsJson` + `paramsJson`, `segment.compositionTargets()` ; comparé aux cibles enregistrées du segment (`MultisportDetailsSnapshot`, décodé par le nouveau `SessionEntity.storedMultisportDetailsOrNull()`) aux tolérances de `SavedSessionIntakes` → `RECALCULATED` / `SAVED` ; calcul refusé → `SAVED_CARBS_ONLY` sur la durée de `session_segment` ; saisie illisible → aucune cible (écran « introuvable », lecture seule). Un plafond `SOFT_CAP` nul (segment sans glucides) n'est jamais transmis. `SessionTargets.of` inchangé (séance simple, `require`).
- **`FuelingViewModel`** : `loadSingle` inchangé ; `loadTriathlon` : `FuelingUiState.selectedLeg` + `segments: List<SegmentFueling>` (cibles, lignes, lignes enregistrées, évaluation, erreurs, raisons, `status`). Les champs du plan (`targets`, `lines`, `evaluation`…) restent ceux du segment affiché : l'écran et `PlanComposer` sont inchangés. `selectLeg` garde la saisie de l'autre segment ; `propose()` ne touche que le segment affiché, stock suivi diminué des lignes de l'autre segment (`FuelingPlanOps.stockLimits(products, reserved)`) ; `savePlan()` : un seul `replacePlan`, chaque produit avec `segmentPosition` (vélo 2, course 4) ; réouverture par `FuelingPlanOps.fromSessionByLeg` ; modèles sur le segment affiché (sport et durée du segment) ; mort du processus : segment affiché et deux plans restaurés. `hasUnsavedChanges`, `canSave`, `savedPlanOutdated` et les dépassements (`excessDetails`, préfixés « Vélo : » / « Course : » dans le dialogue) couvrent les deux segments. Ouverture : `openingLeg` (premier « À composer », sinon vélo).
- **Écran** (`FuelingSegments.kt`, `FuelingScreens.kt`) : sélecteur à choix unique (sémantique radio) Vélo / Course, options ≥ 64 dp, icône du sport, nom du contenant lu dans `Sport.container` (`ContainerUi.name` ajouté : « bidon », « flasque »), coche sur l'option choisie, `StatusPill` (couleur + icône + mot) ; épinglé sous la barre avec les jauges (dans le défilement quand les jauges le sont). Phrase « Ce que tu emportes sur le vélo · 1 h 15 ». Segment sans glucides : `EmptyState` avec le texte du PO (eau chiffrée) ou « Rien à emporter… » si eau et sodium valent 0, ni jauges ni « Proposer un plan ». Pas d'« Horaires des prises » pour un triathlon (`SessionCapabilities.canSchedule`, 085-d3).
- **Entrées** : `SessionCapabilities.canComposeFueling` vrai pour un triathlon avec des glucides et une saisie lisible ; résultat d'un triathlon enregistré : « Composer le ravito » (`TriathlonResultModel.primaryAction` / `canCompose`), sinon « Modifier » seul ; accueil : étape « Composer le ravito » (pastille « À composer ») tant qu'aucun plan n'est enregistré, puis « Voir les conseils » (`PlannedSession.consultOnly`) ; jamais de besoins par heure ni de pastilles d'étapes pour un triathlon.
- Textes (`strings_triathlon.xml`, tutoiement) : `fueling_tri_*` de la maquette et du PO ; `container_bottle_name` / `container_flask_name` (`strings_fueling.xml`).
- Moteur, corpus et `:data` non modifiés.

### Comment tester
- Tests : `SegmentTargetsTest`, `TriathlonPlanOpsTest`, `TriathlonFuelingViewModelTest` (Robolectric, base en mémoire), `TriathlonFuelingScreenTest` (Compose), `TriathlonResultModelTest` / `TriathlonScreensTest` (« Composer le ravito » du résultat), `MultisportElsewhereTest` (capacités, accueil, écran ravito), `SportUiTest`. Parcours d'une séance simple : suite existante verte.
- Sur appareil : rien de visible (pas de tuile, 085-d4).
- Gradle (JDK 21) : suite complète verte — app 2 667 (201 ignorés), data 222 (1), engine 711, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` (`docs/tests.md` § 140).

### Points à trancher
1. **Segment sans glucides mais avec de l'eau** (course d'un S) : traité comme « rien à composer » (texte du PO avec l'eau, pas de jauges) ; pastille **« Pas de glucides »** (comme la carte du résultat, point 1 du PO) et non « Rien à prendre », réservée à eau et sodium nuls. À confirmer par le PO.
2. **Textes du vélo inventés** sur le modèle du PO : `fueling_tri_bike_nothing` « Pas de glucides pour le vélo. Eau : environ %1$s mL, selon ta soif. » et `fueling_tri_bike_nothing_at_all` « Rien à emporter pour le vélo : bois selon ta soif. » (non atteints avec les paramètres livrés : le vélo d'un triathlon court ≤ 1 h 15 seulement). À valider par le PO.
3. **« Avec des prises »** interprété comme « des glucides à prendre » (`targetCarbsTotalG > 0`) : un triathlon ≤ 1 h 15 (eau seule) n'offre pas « Composer le ravito » ; son eau est chiffrée sur les cartes du résultat.
4. **Stock réservé dans les deux sens** : le vélo déduit aussi ce qui est prévu pour la course (le CA ne parle que de la course) ; sans effet si l'on compose le vélo d'abord.
5. **Accueil d'un triathlon avec plan** : « Voir les conseils » + « Modifier » (pas d'étape Horaires avant le 085-d3) ; le plan se rouvre depuis le résultat.

### Décisions du chef de projet sur les points à trancher (10/12/2026)
1. Pastille « Pas de glucides » pour un segment sans glucides avec de l'eau : **validé** (cohérent avec le point 1 du PO).
2. Textes du vélo (`fueling_tri_bike_nothing`, `fueling_tri_bike_nothing_at_all`) écrits par le développeur : **gardés**, **à relire par le PO plus tard** (non atteints avec les paramètres livrés).
3. « Avec des prises » = des glucides à prendre : **validé**.
4. Stock réservé dans les deux sens : **validé**.
5. Accueil d'un triathlon avec plan (« Voir les conseils » + « Modifier ») : **validé**.

## Revue + QA (10/12/2026)

**Verdict : vert, aucun bug bloquant, aucun ticket BUG ouvert.** Commit relu : `e76a248` (branche `feature/085-d2-triathlon-ravito`, partie de `develop` `481ece7`).

### Revue de code
- **Un seul `replacePlan`** : `savePlan()` construit les éléments des deux segments, chacun avec `segmentPosition = leg.position` (vélo 2, course 4), un seul appel ; la séance simple garde son chemin d'origine (`selectedLeg == null`).
- **Restauration après mort du processus** : clé du segment affiché (`fueling_leg`) et une clé de plan par segment (`fueling_lines_BIKE` / `_RUN`) ; la clé de la séance simple (`fueling_lines`) est inchangée.
- **Stock déduit** : `FuelingPlanOps.stockLimits(products, reserved)`, jamais sous 0, réservé dans les deux sens.
- **Cibles enregistrées vs recalculées** : `SegmentTargets.of` reprend la règle de `SessionTargets.of` (tolérances de `SavedSessionIntakes`, `SAVED` si paramètres illisibles, `SAVED_CARBS_ONLY` sur la durée de `session_segment` si le moteur refuse) ; un plafond nul n'est pas transmis ; `SessionTargets.of` (séance simple, `require`) non modifiée.
- **Séance simple inchangée** : `loadSingle` = l'ancien chargement ; `excessDetails` sans préfixe de segment pour une séance simple ; suite existante verte.
- **Triathlon invisible** : aucune tuile ni entrée nouvelle ; « Composer le ravito » n'apparaît que depuis un résultat ou un accueil de triathlon déjà enregistré.
- **Textes du PO mot pour mot** : `fueling_tri_run_nothing` = « Pas de glucides pour la course. Eau : environ %1$s mL, selon ta soif. » ; « Rien à emporter pour la course : bois selon ta soif. » seulement si eau et sodium valent 0 ; pastilles « Dans la cible », « À composer », « Pas de glucides », « Rien à prendre ».
- Moteur, corpus et `:data` non modifiés.
- Remarques mineures, non bloquantes : `selectedSegment` refait `synced()` à chaque lecture (coût négligeable) ; un segment devenu « sans glucides » garde ses produits enregistrés et permet de les retirer (comportement voulu, commenté).

### Critères d'acceptation
Les 12 CA et les 2 CA de textes du PO sont vérifiés dans le code et couverts par les tests (`SegmentTargetsTest`, `TriathlonPlanOpsTest`, `TriathlonFuelingViewModelTest`, `TriathlonFuelingScreenTest`, `TriathlonResultModelTest`, `TriathlonScreensTest`, `MultisportElsewhereTest`, `SportUiTest`). CA « Rien à prendre » pour la course d'un S : remplacé par « Pas de glucides » (décision 1 ci-dessus).

### Contre-épreuves (rouges puis annulées, `git checkout` du fichier)
1. `segmentPosition` retiré dans `savePlan()` → 2 échecs (`save writes both segments…`, `save with only the bike composed`).
2. Stock non réservé (`stockLimits(favorites)`) → 1 échec (`propose touches only the displayed segment…`).
3. Segment affiché non restauré → 1 échec (`the displayed segment and both plans survive process death`).

### Suite complète (JDK 21, `--rerun-tasks`)
`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` : **BUILD SUCCESSFUL** — app 2 667 (201 ignorés), data 222 (1), engine 711, network 153, 0 échec. `:app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` (`INTERVALS_CLIENT_ID=fake-xxx`) : **BUILD SUCCESSFUL**.

### Non vérifié
- Rien sur appareil (fonction invisible avant le 085-d4).
- Textes du vélo sans glucides : non atteints avec les paramètres livrés, relecture PO à faire. **Relus par le PO le 11/12/2026** (`docs/revues/2026-12-11-110-textes-po.md`) : `fueling_tri_bike_nothing` et `fueling_tri_bike_nothing_at_all` OK tels quels.
