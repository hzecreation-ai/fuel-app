# Ticket 085-d3 — Triathlon : écran Horaires à segments

- **Statut** : Revue + QA verte (10/12/2026), prêt pour la PR ; triathlon toujours invisible (085-d4)
- **Taille** : M
- **Dépendances** : 085-d2 (les horaires dépendent des produits)
- **Parent** : 085-d (découpage de l'architecte, `docs/revues/2026-12-10-085d-architecte.md` § 6 et § 8)
- **Sources** : maquette `docs/design/085-triathlon.md` § 4 ; revue du PO `docs/revues/2026-12-10-085d-po.md` (textes `schedule_tri_bike_bounds`, `schedule_tri_run_bounds` corrigés) ; revue de l'architecte § 6 (elles priment sur la maquette).

## Objectif
Afficher et caler les horaires d'un triathlon dans l'écran Horaires commun, découpé en sections par segment, chacune avec ses règles lues dans le résultat du segment.

## Critères d'acceptation
- [x] Écran Horaires : une section par segment avec sa règle (« rien pendant » ou « toutes les N min ») et ses bornes, lues dans les propriétés du sport du segment et dans les réglages d'échéancier du segment rendus par le moteur (`MultisportResult.<leg>.schedule` ; vélo : premiers glucides à 15 min, une prise reste possible jusqu'à la fin du vélo ; course : 10 / 15), jamais dans `scheduleFor(session.sport)` ni dans le nom du sport (CA 9 de la fiche 085-d). Test qui échoue si l'écran lit `scheduleFor(CYCLING)` pour le vélo.
- [x] Titres exacts « Natation · rien pendant », « T1 · rien pendant », « Vélo · toutes les N min », « T2 · rien pendant », « Course · toutes les N min », avec les heures d'horloge.
- [x] Prises de chaque segment calculées par `IntakeScheduler(segment.schedule)` sur sa durée, décalées du début du segment (`plannedOffsetSec` sur l'axe global), `segmentPosition` posé sur chaque prise.
- [x] Compteur d'intervalle par segment (défaut `intervalFor(leg.sport, préférence)`, bornes du segment) ; « Recalculer » d'une section ne change que ses prises.
- [x] Migration Room 10 → 11 automatique : `session_segment.intakeIntervalMin` et `hydrationRhythmMin` (`INTEGER NULL`), test de migration sur `10.json` (schéma 10 non modifié) ; `replaceSchedule` multisport dans une transaction (garde BUG-052) ; `session.intakeIntervalMin` / `hydrationRhythmMin` restent `null` pour un triathlon.
- [x] Frise à 5 bandes (étiquette seulement si ≥ 40 dp), vue Liste au-delà de 130 % ; nombre du titre = somme des prises des sections = badges de la frise.
- [x] Bidon sur le vélo, flasque sur la course (catalogue) ; aucune ligne de boisson en natation, T1, T2.
- [x] Ajout / déplacement hors des bornes du segment refusé (« Dans ce segment, choisis une heure entre … et … »), contour corail et icône.
- [x] Ni « Carte accompagnateur », ni « Démarrer » (jusqu'au 085-e).
- [x] « Horaires » proposé pour un triathlon enregistré avec des prises.
- [x] Parcours d'une séance simple inchangé (tests UI existants verts).

## Textes du PO à reprendre (revue des points du 085-d1, point 1 — `docs/revues/2026-12-10-085d1-po-points.md`)
- [x] `schedule_tri_nothing_drink` : « Pas de glucides : bois selon ta soif (repère : %1$s mL). » (eau du moteur pour le segment). « Rien à prendre : bois selon ta soif. » seulement si eau **et** sodium du segment valent 0.

## Réalisation (10/12/2026, développeur)
Branche `feature/085-d3-triathlon-horaires` (partie de `develop` à `a04fe07`). Moteur et corpus non touchés.

- **Base 11** (`:data`) : `SessionSegmentEntity.intakeIntervalMin` / `hydrationRhythmMin` (`INTEGER NULL`), `AutoMigration(10, 11)`, `schemas/…/11.json` exporté (10.json inchangé). `SessionDao.replaceMultisportSchedule` (transaction : refus si absente, non modifiable — BUG-052 — ou séance simple ; plan remplacé, réglages de la séance remis à `null`, réglages écrits par segment) ; `updateMultisportCalculation` garde les réglages des segments.
- **Modèle** `TriathlonScheduleModel` : place des segments, bornes lues dans `MultisportResult.<segment>.schedule` (vélo 15 / 0, course 10 / 15), conversion vers les prises enregistrées (décalées du début du segment, `segmentPosition`, produit du segment), frise de toute la séance, bandes (étiquette ≥ 40 dp), relecture par segment.
- **ViewModel** `ScheduleViewModel` : triathlon chargé par segment en recalculant depuis `inputsJson` + `paramsJson` (jamais `scheduleFor(session.sport)`) ; compteur, « Recalculer », rythme de boisson, déplacement / ajout / retrait par segment (hors bornes refusé) ; un seul enregistrement ; mort du processus par segment.
- **Écran** `TriathlonScheduleScreens` + `ScheduleTimelineView` (bandes hachurées « rien pendant ») : 5 sections, titres et heures, bornes, boisson « Boisson · bidon / flasque » sur vélo et course seulement, textes du PO pour un segment sans glucides, message « Dans ce segment… » sous le champ (contour corail + icône), bouton « Enregistrer les horaires » seul (ni Démarrer ni Carte accompagnateur).
- **Accès** : `SessionCapabilities.canSchedule` vrai pour un triathlon dont le ravito se compose ; accueil : étape « horaires » au lieu de « Démarrer » ; ravito : « Horaires des prises » dès qu'un segment a un plan enregistré.
- Fiche 085-f : déjà à jour (colonnes de la base 11 listées), rien à ajouter.

### Comment tester
- `./gradlew :data:testDebugUnitTest --tests '*SegmentScheduleMigrationTest' --tests '*MultisportScheduleTest'`
- `./gradlew :app:testDebugUnitTest --tests '*TriathlonSchedule*' --tests '*MultisportElsewhereTest' --tests '*TriathlonFuelingScreenTest'`
- Suite complète : voir `docs/tests.md` § 142.

### Points à trancher (porteur / PO / designer)
1. Pas de « Utiliser N min pour mes prochaines séances » ni de rythme par défaut du profil dans un triathlon (l'intervalle reste propre au segment).
2. Frise sans ligne de boisson : la boisson est dans chaque section. En vue Frise, les prises ne sont pas listées dans les sections (détail par la frise) ; en vue Liste, chaque prise porte « après N de vélo / course ».
3. Bornes appliquées à toute prise du segment (pas seulement aux glucides).
4. Accueil : un triathlon prêt reste sur l'étape « horaires » (pas de « Démarrer » inactif) ; « horaires périmés » jamais signalé pour un triathlon.
5. Textes dérivés à relire par le PO : « Rien à prendre : bois selon ta soif. », `schedule_tri_no_plan`, `schedule_tri_out_of_segment`, étiquettes de bande (« Nat. », « T1 »…). **Relus par le PO le 11/12/2026** (`docs/revues/2026-12-11-110-textes-po.md`) : `schedule_tri_no_plan`, `schedule_tri_out_of_segment` et « Nat. » (→ « Nage ») à changer, le reste OK.

## Revue + QA (10/12/2026)
**Verdict : vert**, prêt pour la PR.

### Revue de code
- Réglages d'un triathlon lus dans `MultisportResult.<segment>.schedule` après recalcul depuis `inputsJson` + `paramsJson` (`ScheduleViewModel.loadTriathlon`) ; `scheduleFor(session.sport)` n'est plus lu que dans la branche séance simple. Intervalle par défaut `intervalFor(sport du segment, préférence)`.
- Prises décalées du début du segment (`TriathlonScheduleModel.toPlanned` : `plannedOffsetSec + début du segment`), `segmentPosition` sur chaque prise et chaque produit ; bornes = début + `noCarbFirstMinutes` .. fin − `noCarbLastMinutes` du segment.
- Base 11 : `AutoMigration(10, 11)`, deux colonnes `INTEGER NULL`, `11.json` exporté, `10.json` intact (`git diff a04fe07 -- …/10.json` vide) ; tests `MigrationTestHelper` 10 → 11 et 1 → 11.
- `SessionDao.replaceMultisportSchedule` en `@Transaction` : refus si absente, pas `MULTISPORT` ou plus `DRAFT`/`PLANNED` (BUG-052) ; réglages de la séance remis à `null`. `updateMultisportCalculation` garde les réglages d'un segment de même position et même sport.
- Séance simple : chemin inchangé (tests existants verts). Triathlon toujours invisible : aucune entrée nouvelle (accès seulement depuis un triathlon déjà enregistré). `engine/` non touché.
- Cibles : boutons `FuelButton` / `heightIn(min = FuelDimens.minTouchTarget)`, libellés `contentDescription` sur Recalculer, Ajouter, Déplacer, Supprimer ; icônes décoratives à `null` avec texte voisin.
- Tests existants modifiés (085-d2 « pas d'Horaires », schéma 10 → 11) : inversions attendues par le ticket, non affaiblis (cas illisible et sans glucides ajoutés).

### Points à trancher (chef de projet)
1, 2, 3 et 4 validés tels quels ; 5 : textes du développeur gardés, **relecture PO à faire** (« Rien à prendre : bois selon ta soif. », `schedule_tri_no_plan`, `schedule_tri_out_of_segment`, étiquettes de bande).

### QA
| Vérification | Résultat |
|---|---|
| Suite complète JDK 21 `--rerun-tasks` : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` | vert : app 2 706 (201 ignorés), data 229 (1), engine 724, network 153, 0 échec |
| `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` | vert |
| CA 1 à 11 et textes du PO | couverts par `TriathlonScheduleModelTest`, `TriathlonScheduleViewModelTest`, `TriathlonScheduleScreenTest`, `SegmentScheduleMigrationTest`, `MultisportScheduleTest`, `MultisportElsewhereTest`, `TriathlonFuelingScreenTest` (tests.md § 142) |

Contre-épreuves (mutations temporaires, annulées, tests ciblés de nouveau verts) :

| Mutation | Échec constaté |
|---|---|
| Vélo / course lus dans `parameters.scheduleFor(sport)` au lieu de `segmentResult.schedule` | `TriathlonScheduleViewModelTest` « each segment reads its own engine settings… », « moving or adding outside the segment bounds… », `TriathlonScheduleScreenTest` « five sections… » |
| Décalage du début du segment retiré dans `toPlanned` | `TriathlonScheduleModelTest` « intakes are shifted from the segment start… », `TriathlonScheduleViewModelTest` « save writes intakes… » |
| Garde de statut retirée dans `replaceMultisportSchedule` | `MultisportScheduleTest` « a started triathlon keeps its intakes and settings (BUG-052) » |

Non vérifié : rien sur appareil (fonction invisible avant le 085-d4). Aucun bug ouvert.
