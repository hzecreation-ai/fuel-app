# Ticket 085-d1 — Triathlon : saisie, résultat, enregistrement

- **Statut** : Revue + QA verte, contre-vérification verte (10/12/2026) : point 1 du PO appliqué, BUG-212 et BUG-213 corrigés ; prêt pour la PR (085-d4 bloqué par 085-d2, 085-d3, 085-f et 123)
- **Taille** : L−
- **Dépendances** : 085-c (moteur v10, fusionné) ; maquette `docs/design/085-triathlon.md` et décisions du porteur du 10/12/2026
- **Parent** : 085-d (découpage de l'architecte, `docs/revues/2026-12-10-085d-architecte.md` § 8)
- **Sources qui priment sur la maquette** : revue du PO `docs/revues/2026-12-10-085d-po.md` (intensités préremplies, bornes, 15 textes corrigés) et revue de l'architecte `docs/revues/2026-12-10-085d-architecte.md` (décisions techniques § 1 à § 7).

## Objectif
Saisir un triathlon à la main, le calculer avec `MultisportEngine`, afficher son résultat et son détail, l'enregistrer en `MULTISPORT` avec ses segments, le rouvrir et le modifier. **Invisible en production** : aucune tuile « Triathlon » dans le choix du sport (085-d4) ; les écrans ne sont atteignables que par les tests. Ni ravito (085-d2) ni horaires (085-d3).

## Critères d'acceptation

### Saisie (maquette § 1, PO § 1, § 2, § 4, porteur 10/12)
- [x] Aucune tuile « Triathlon » dans le groupe Sport ni dans le profil ; le formulaire triathlon n'est ouvert que par les tests (entrée du ViewModel, ou séance `MULTISPORT` enregistrée).
- [x] Format : aucun choix à l'ouverture (aide « Choisis un format… ») ; options **S, M, L, XXL, Libre** ; la section « Enchaînement » n'apparaît qu'après un choix ; résumé exact (« Sprint · 750 m · 20 km · 5 km · environ 1 h 30 », « Olympique · … · environ 2 h 45 », « Mi-distance · … · environ 5 h 50 », « Distance complète · 3,8 km · 180 km · 42,2 km · environ 12 h 30 ») avec « environ » calculé à partir des durées préremplies.
- [x] Préremplissage exact de la fiche 085-a (ex. M : 32 / 4 / 75 / 2 / 52 min ; 1,5 / 40 / 10 km) et intensités du PO : S et M « Type de séance · Compétition » (natation, course ; vélo sans FTP), vélo IF 0,90 (S) / 0,85 (M) ; L « Seuil », IF 0,78 ; XXL « Tempo », IF 0,70. Libre : T1 4 min, T2 2 min, durées sportives vides, modes par défaut du formulaire.
- [x] Changer de format remplace durées, distances, transitions **et intensités** ; si une de ces valeurs a été modifiée, dialogue « Remplacer par le format … ? » (texte du PO) avec « Remplacer » / « Annuler » ; « Libre » ne remplace rien. Passer de S à XXL sans rien modifier remplace l'intensité (vélo IF 0,70 ou Tempo sans FTP ; natation et course Tempo).
- [x] Segments dans l'ordre Natation, T1, Vélo, T2, Course à pied, sans aucun moyen de les déplacer.
- [x] Un seul segment sportif ouvert à la fois ; replier ne perd rien ; résumé replié « durée · distance · intensité » (« Durée à saisir » si vide).
- [x] Natation : Durée, Distance, Intensité (Effort ressenti / Type de séance) seulement ; aucun champ de lieu, d'eau, de combinaison ni de ravitaillement. Vélo : modes d'intensité identiques à une séance vélo (avec / sans FTP). Course : Effort ressenti / Type de séance.
- [x] T1 / T2 : compteur de 1 à 30 min, pas de 1, « − » désactivé à 1, « + » à 30, aide « De 1 à 30 min. » à la borne ; aucune autre saisie.
- [x] Total « … au total » = somme des 5 durées, mis à jour à chaque saisie.
- [x] Météo saisie une seule fois (« Météo · pour toute la séance ») ; ligne « Ton profil » (poids, sudation, intestin entraîné).
- [x] Distance facultative, bornée par l'appli (natation ≤ 10 km, vélo ≤ 400 km, course ≤ 100 km, > 0) ; jamais envoyée au moteur (aucune erreur « trail ») ; enregistrée dans `session_segment.distanceKm` et restituée à la réouverture. Durée de la natation ≤ 6 h (contrôle de l'appli) ; vélo et course : bornes du moteur.

### Erreurs (architecte § 1, maquette § 1.7)
- [x] Format non choisi et « Calculer » : erreur sous le groupe Format.
- [x] Erreur du moteur située sur son segment (`TriathlonErrors.locate`, relance de `SessionEngine` par segment seulement si `Invalid`) : segment ouvert, erreur sous le champ, « À corriger » sur les autres segments en erreur ; erreur d'un segment sans champ : bloc « À corriger » préfixé (« Vélo : … ») ; erreur commune à plusieurs segments : une seule fois ; `MULTISPORT_INCONSISTENT` : bloc, texte seul. La saisie n'est jamais effacée.
- [x] Test d'équivalence : pour les 11 cas `tri-invalid` de `multisport.jsonl` et des saisies fabriquées, l'union des erreurs localisées = les erreurs de `MultisportEngine`.

### Résultat et détail (maquette § 2, PO § 3, architecte § 2)
- [x] En-tête « Triathlon · M · 2 h 45 », bloc « Sur tout le triathlon » (totaux sans valeur par heure), « Rien à prendre pendant la natation, T1 et T2. ».
- [x] Une carte par segment dans l'ordre ; natation, T1, T2 « Rien pendant » sans valeur ; vélo et course : besoin par heure et total, « Dont N g reportés de la natation… » si rattrapage, fenêtres lues dans `segment.schedule`, plafond de la course (`TRI_RUN` / `TRI_RUN_TRAINED`), format court ; segment sans glucides : « Rien à prendre » + « Bois selon ta soif. » (S : course).
- [x] Revue PO des points (point 1, `docs/revues/2026-12-10-085d1-po-points.md`) : S (exemple 085-c), la carte de la course montre l'eau et le sodium du moteur (par heure et total), la pastille « Pas de glucides » et le texte `result_tri_short_segment_run` ; la somme des totaux d'eau des cartes = l'eau de « Sur tout le triathlon » (à l'arrondi près). « Rien à prendre » seulement si eau **et** sodium valent 0. Triathlon ≤ 1 h 15 avec de l'eau (les 8 cas `tri-short` concernés de `multisport.jsonl` en ont tous : 300 à 305 mL) : « Pas de glucides » en tête, `result_tri_short_total` du PO, et le total reste montré.
- [x] Triathlon ≤ 75 min : « Rien à prendre » en tête avec le texte corrigé du PO.
- [x] Rattrapage limité au-delà de 10 g : bloc « Report de la natation limité » avec les chiffres du moteur ; avertissements de chaleur une seule fois ; **jamais** `CAPPED_AT_SOFT_CAP` en bloc ; aucun texte ni carte accompagnateur.
- [x] Avant / Après une seule fois ; collation « Entre 1 h et 15 min avant le départ ».
- [x] Détail : une section par segment sportif (étapes du segment) puis « Tout le triathlon » (report de la natation, plafond total « non atteint ici » / « Appliqué : vélo et course réduits », besoin de la nage) ; origine du plafond par `TriathlonResultModel.capOrigin` (`TRI_SHORT_FORMAT`, `TRI_RUN`, `TRI_RUN_TRAINED`, sinon celle d'une séance simple ; jamais `METHOD` pour une course plafonnée par `RUN_CAP`) ; avec `TOTAL_CAP`, pas de mention « plafonné à N g/h » (test à paramètres abaissés).

### Enregistrement, réouverture, modification (architecte § 4, § 6, § 7)
- [x] « Enregistrer la séance » : `session.format = MULTISPORT`, `session.sport` = vélo, durée et cibles = totaux, `session.distanceKm = null`, 5 segments (transitions sans sport ni intensité), `inputsJson` = `MultisportRequest`, `calcDetailsJson` = `MultisportDetailsSnapshot` (`formatVersion = 1`) ; nom par défaut « Triathlon M » (Libre : « Triathlon »).
- [x] Rouverte (modification, « Voir les conseils ») : même saisie (distances comprises) et même résultat, **recalculé** depuis `inputsJson` + `paramsJson`.
- [x] Modification : `updateMultisportCalculation` (une transaction : instantané et 5 segments remplacés, plan gardé, prises `PENDING` supprimées si les besoins changent, refus si la séance n'est plus modifiable) ; on ne passe jamais d'un triathlon à une séance simple ni l'inverse.

### Une séance `MULTISPORT` ailleurs dans l'appli (architecte § 7, risque 2)
- [x] « Composer le ravito » et « Horaires » non proposés pour un triathlon (085-d2, 085-d3) ; jamais « Carte accompagnateur ».
- [x] `SessionCapabilities.canStart(session) = session.format == SINGLE`, lu par l'accueil, l'écran Horaires et la liste ; garde à l'entrée de la séance en cours qui refuse une séance `MULTISPORT`.
- [x] Écrans qui lisent la séance comme simple (ravito, horaires, séance en cours, carte accompagnateur, replanification) : refus propre d'une séance `MULTISPORT` (test qui les ouvre avec un triathlon enregistré) ; `SessionTargets.of` refuse un triathlon (`require`).
- [x] Icône `ic_sport_triathlon` (tracés de la maquette, « icône originale du projet ») et ligne « Triathlon · M · 2 h 45 » dans l'historique, l'accueil (« à venir ») et la fiche ; jamais l'icône ni le mot « Vélo » pour un triathlon.

### Transverses
- [x] Aucun `strings*.xml` ne contient « Ironman » ni « 70.3 » (test, insensible à la casse).
- [x] Tutoiement ; cibles ≥ 48 dp (options de format 48, lignes de segment ≥ 64, boutons du compteur 48 × 48) ; libellés sur icônes et boutons ; contrastes AA (rôles existants).
- [x] Moteur et corpus inchangés (SHA-256 de `cases.jsonl` et `multisport.jsonl` v10) ; parcours d'une séance simple inchangé (tests UI existants verts).

## Hors périmètre
Tuile « Triathlon » et parcours complet (085-d4) ; ravito par segment (085-d2) ; Horaires à segments et migration 10 → 11 (085-d3) ; export / import et filtre « Triathlon » de l'historique (085-f) ; séance en cours (085-e).

## Réalisation (développeur, 10/12/2026)

### Ce qui a été fait
- **Domaine** (`app/.../domain/`) : `TriathlonForm` (table unique des formats S/M/L/XXL avec les intensités du PO, Libre, remplacement avec confirmation, un seul segment ouvert, transitions 1 à 30, contrôles de l'appli : distance, natation ≤ 6 h, durée vide ; `toRequest` n'envoie jamais la distance) ; `MultisportCalculator` et `TriathlonErrors.locate` (méthode de l'architecte § 1 : relance de `SessionEngine` par segment seulement si `Invalid`) ; `MultisportDetailsSnapshot` (`formatVersion = 1`), `toSessionEntity` / `toSegments`, `SessionCapabilities` (`canStart`, `canComposeFueling`, `canSchedule`, `canShowCompanionCard`, `readsAsSingle` = `format == SINGLE`) ; `SaveMultisportCalculation` (création `createMultisport`, modification `updateMultisportCalculation`, confirmation si prises `PENDING` et besoins changés).
- **Données** (`:data`) : `SessionDao.updateMultisportCalculation` (une transaction : instantané, suppression puis réécriture des 5 segments, prises `PENDING` supprimées si demandé, refus `NOT_FOUND` / `NOT_EDITABLE`) ; `updateCalculation` refuse désormais un changement de `format` (`require`). Contrôles des segments partagés avec `createMultisport`.
- **Écrans** (`feature/session/`) : `TriathlonController` (état du triathlon dans le `NewSessionViewModel`, `SavedStateHandle`), `TriathlonFormSections` (format, enchaînement, lignes ≥ 64 dp, compteurs T1/T2 48 × 48, profil, dialogue de remplacement), `TriathlonFormLayout` (erreurs par champ, bandeau préfixé « Vélo : … »), `TriathlonResultModel` (affichage par segment, `capOrigin`, avertissements sans `CAPPED_AT_SOFT_CAP` ni « séance courte », rattrapage, surplus, plafond total), `TriathlonResultScreens` (résultat et détail ; jamais ravito, horaires ni carte accompagnateur). `FormFields` découpé : `SportSection` et `SingleSessionFields` inchangés pour une séance simple. Textes dans `strings_triathlon.xml` (textes corrigés du PO), icône `ic_sport_triathlon.xml` (tracés de la maquette).
- **Ailleurs dans l'appli** : libellé « Triathlon · M » et icône triathlon (historique, accueil, « à venir ») ; accueil : étape `CONSULT` (« Voir les conseils », « Modifier ») pour un triathlon, aucune ligne de besoins ; gardes : `SessionTargets.of` (`require`), ravito, horaires, séance en cours (« introuvable »), carte accompagnateur (vide), `SessionReplanner` (`NotFound`), `LiveSessionController.start` (`NotStartable`), `PlannedSessionStart.canStart`, `PlannedSessionSteps.scheduleEnabled`.
- Moteur et corpus non modifiés (SHA-256 vérifiés).

### Comment tester
- Tests : `TriathlonFormTest`, `TriathlonErrorsTest` (11 cas `tri-invalid` + saisies fabriquées), `TriathlonResultModelTest`, `TriathlonSessionViewModelTest`, `TriathlonScreensTest` (Robolectric), `MultisportElsewhereTest` (écrans ouverts avec un triathlon enregistré), `StringsBrandNamesTest`, `:data` `MultisportUpdateTest`.
- Sur appareil : rien de visible (pas de tuile, 085-d4) ; le parcours d'une séance simple est inchangé.

### Points à trancher
1. ~~Course du S~~ : tranché par le PO (point 1) et appliqué : eau et sodium chiffrés sur la carte.
2. **« require » dans les écrans** : interprété comme un refus propre (« introuvable » / carte vide), pas un plantage ; seul `SessionTargets.of` lève une exception.
3. **Nom par défaut** : calculé à l'affichage (« Triathlon M », « Triathlon » en Libre) ; `originName` reste nul.
4. **Avertissements de chaleur** du résultat rendus avec les valeurs du vélo (une seule fois).
5. Une séance simple ne peut pas devenir un triathlon en modification ; un triathlon **non enregistré** peut revenir à une séance simple (choix d'un sport).

## Revue + QA (10/12/2026, qa) — verdict : **vert**

Commits relus : `74c5f1b` (docs) et `66fc902` (implémentation), branche `feature/085-d-triathlon-saisie` (non poussée). Détail : `docs/tests.md` § 139.2.

**Suite complète (JDK 21, `--rerun-tasks`)** : `spotlessCheck`, `:app:lintDebug`, `:app:testDebugUnitTest` 2 636 (201 ignorés), `:data` 222 (1 ignoré), `:engine:test` 711 + `:engine:check`, `:network` 153, `:app:assembleDebug` : **0 échec**. `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` : vert.

**Moteur et corpus** : `git diff develop...HEAD -- engine/` vide ; `multisport.jsonl` `65aed977…38165c`, `cases.jsonl` v10 `ef0fceb9…584a63a` (identiques au 085-c).

### Critères d'acceptation
| Bloc | Résultat | Preuve |
|---|---|---|
| Saisie (11 CA) | OK | `TriathlonForm` : table unique S/M/L/XXL (085-a + intensités du PO : RACE/RACE/THRESHOLD/TEMPO, IF 0,90/0,85/0,78/0,70), « environ » calculé (90 → 1 h 30, 165 → 2 h 45, 348 → 5 h 50, 753 → 12 h 30) ; `withFormat` remplace aussi les intensités ; confirmation si `legs != pristine` ; « Libre » ne remplace rien ; transitions `coerceIn(1, 30)` ; distance bornée 10/400/100 km, natation ≤ 6 h ; `toRequest` force `distanceKm = null` ; `TriathlonFormTest`, `TriathlonScreensTest` (48 dp, 64 dp, 48 × 48, bornes, natation sans champ d'eau, vélo avec FTP) |
| Erreurs (3 CA) | OK | `TriathlonErrors.locate` relance `SessionEngine` par segment seulement si `Invalid` ; LEG_FIELDS sur chaque segment, commun une fois, non situé texte seul ; `TriathlonFormLayout.bannerErrors` préfixe ; test d'équivalence sur les 11 `tri-invalid` + saisies fabriquées |
| Résultat et détail (6 CA) | OK | `TriathlonResultModel` (affichage par segment, `capOrigin` TRI_SHORT_FORMAT / TRI_RUN / TRI_RUN_TRAINED sinon séance simple, `cappedCaption` muet avec `TOTAL_CAP`, `CAPPED_AT_SOFT_CAP` et `SHORT_SESSION_NO_INTAKE` jamais en bloc, avertissements `distinct()`) ; écran sans carte accompagnateur ni « Composer le ravito » (`onCompose = {}`, « Modifier » seul une fois enregistré) |
| Enregistrement, réouverture, modification (3 CA) | OK | `toSessionEntity` / `toSegments` ; `SessionDao.updateMultisportCalculation` `@Transaction` (update + suppression + réécriture des segments ; `require` de forme dans `updateCalculation` lève dans la transaction, donc rien n'est écrit) ; `MultisportUpdateTest`, `TriathlonSessionViewModelTest` (réouverture recalculée, distances restituées, lecture seule si démarré, jamais triathlon ↔ simple) |
| Ailleurs dans l'appli (4 CA) | OK, avec BUG-212 et BUG-213 | gardes : ravito, Horaires, séance en cours, carte accompagnateur, `SessionReplanner`, `LiveSessionController.start`, accueil (`CONSULT`) ; `MultisportElsewhereTest` |
| Transverses (3 CA) | OK | `StringsBrandNamesTest` ; aucun « Ironman », « 70.3 », « Half » affiché (seulement l'identifiant `HALF`) ; tutoiement ; libellés « Raccourcir/Allonger T1 d'une minute », état replié/déplié ; tests UI d'une séance simple verts |

**Les 15 textes du PO** (`2026-12-10-085d-po.md` § 3) : comparés un à un à `strings_triathlon.xml` : identiques (les deux textes d'Horaires relèvent du 085-d3).

### Recherche des lecteurs d'une séance `MULTISPORT` (risque 2 de l'architecte)
- `SessionTargets.of` (`require`) : **un seul appelant** en production, `FuelingViewModel.load`, gardé juste avant par `readsAsSingle` ; le `require` n'est donc **pas atteignable** depuis l'appli (contre-épreuve : retirer la garde fait rougir `fueling screen refuses a triathlon`).
- `scheduleFor(session.sport)` : `ScheduleViewModel` (gardé), `LiveReminders` (atteint seulement par une séance démarrée, `LiveSessionController.start` refuse un triathlon), `ResultScreenModel` / `EngineTexts` (calculs en mémoire d'une séance simple).
- `storedRequest()` / `SessionEditing.formOf` : `SessionReplanner` (gardé), `NewSessionViewModel` (branche triathlon avant), `TriathlonController.formsOf` (départ et météo seulement, saisie relue dans `inputsJson`).
- `SavedSessionIntakes.outlook` (accueil, historique) : `storedRequestOrNull()` nul pour un triathlon → repli « cibles enregistrées nulles », sans plantage.
- `SessionPrecalculator` : séances Intervals.icu seulement.
- Restent deux lecteurs de `session.sport` visibles : **BUG-212** (phrase d'accueil « tu roules », icône vélo du calendrier) et **BUG-213** (historique : « Replanifier » proposé puis « Cette séance n'existe plus. »). Latents (aucune entrée en production), mineurs, à corriger avant le 085-d4.

### Contre-épreuves (mutations, toutes rouges puis annulées par `git checkout`)
1. Distance envoyée au moteur (`toRequest`) : 3 rouges (`TriathlonFormTest`, 2 × `TriathlonSessionViewModelTest`).
2. `require` retiré de `SessionTargets.of` : rouge `SessionTargets of refuses a triathlon`.
3. `CAPPED_AT_SOFT_CAP` affiché en bloc : rouge `XXL untrained … never METHOD`.
4. XXL prérempli en « Compétition » au lieu de « Tempo » : 2 rouges (intensités du PO, S → XXL).
5. Erreurs communes rangées « non situées » : 3 rouges `TriathlonErrorsTest`.
6. Garde du ravito retirée : rouge `fueling screen refuses a triathlon`.
7. `deleteSegmentsOf` retiré de `updateMultisportCalculation` : 2 rouges `MultisportUpdateTest`.

### Remarques (non bloquantes)
- Transitions : la pastille des lignes T1 / T2 (saisie et résultat) porte l'icône du triathlon (`MultisportLeg.iconRes()` retombe sur `ic_sport_triathlon`), la maquette § 1.4 prévoyait une icône « transition » (deux flèches opposées). À reprendre avec la relecture des textes du 085-d4.
- Point 4 du développeur : un avertissement de chaleur émis par la course seule est rendu avec les valeurs du vélo (`code.text(resources, bike)`). Sans effet aujourd'hui : hors plafonds par prise (natation à arrêts, absente du triathlon), `WarningCode.text` ne lit que les paramètres, identiques pour les deux segments ; à revoir si un texte cite un jour une valeur propre au segment.
- Points à trancher 1 (eau de la course du S non chiffrée sur la carte) et 4 : au PO. 2, 3, 5 : conformes à la revue de l'architecte, rien à redire.

### Contre-vérification (10/12/2026, qa) — verdict final : **vert**
Commits relus : `bedb94c`, `3d11fbe`, `02685af`, `ce6e0fc` (fusion de `develop`), `a116ea2`.
- **Point 1 du PO** (`docs/revues/2026-12-10-085d1-po-points.md`) : les 4 textes sont repris mot pour mot (`result_tri_short_segment_run` / `_bike`, `result_tri_short_total`, pastille « Pas de glucides »). `display()` ne rend `NOTHING` que si l'eau **et** le sodium valent 0 ; sinon c'est `NO_CARBS`, avec l'eau et le sodium chiffrés et la raison de la règle. Les variantes « rien à prendre » (`_nothing`) sont gardées pour le cas à 0. Pour un triathlon de 1 h 15 ou moins avec de l'eau, « Pas de glucides » s'affiche en tête et le total reste montré. Le test « eau des cartes = eau du total » couvre S, M, L, XXL et ≤ 1 h 15. **Contre-épreuve** (retour de l'ancienne règle `SHORT_SEGMENT_NO_CARBS` → `NOTHING`) : 4 rouges (3 dans `TriathlonResultModelTest`, 1 dans `TriathlonScreensTest`), puis annulée.
- **BUG-212** et **BUG-213** : corrigés et testés (voir leurs fiches).
- **Fusion de `develop`** : `origin/develop` (`c1b0078`) est ancêtre de la branche ; aucune différence avec `develop` sur `site/`, `.github/`, `scripts/`, `CHANGELOG.md`, ni sur les fiches 121 et 122 ; aucune ligne de `tests.md` retirée ; § 137 (121) et § 138 (122) sont intacts, le 085-d1 est en § 139. Les identifiants Q-085d1-11 à 15 du § 139.3 doublaient ceux du § 139.2 : je les ai renumérotés Q-085d1-19 à 23.
- **Fiche 123** : cohérente avec le point 4 du PO (perte cumulée dans le moteur, v11, corpus régénéré, avertissement une fois au niveau du triathlon) ; elle est bien listée comme bloquante dans la fiche 085-d4.
- **Suite complète** (JDK 21, `--rerun-tasks`) : app 2 641 (201 ignorés), data 222 (1 ignoré), engine 711, network 153 ; 0 échec ; spotless, lint, `engine:check` et `assembleDebug` passent. Release + `checkReleaseApiKeyEntryAbsent` (`--rerun-tasks`) : vert.
