# Ticket 085-d2 — Triathlon : ravito par segment

- **Statut** : En revue (10/12/2026) — réalisation du développeur, triathlon toujours invisible (085-d4)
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
