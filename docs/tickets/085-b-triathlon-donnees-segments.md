# Ticket 085-b — Triathlon : données des segments et migration Room 9 → 10

- **Statut** : Revue + QA vertes, prêt pour PR
- **Taille** : M
- **Dépendances** : 085-a
- **Parent** : 085 (ADR 014 § 1)

## Objectif
Ajouter la table `session_segment`, la colonne `session.format` et les colonnes `segmentPosition` de `session_item` et `scheduled_intake`, avec migration Room 9 → 10, DAO et dépôt.

## Critères d'acceptation
- [x] Table `session_segment` conforme à l'ADR 014 § 1 : clé étrangère `ON DELETE CASCADE` indexée, `position` unique par séance, `kind` stocké par nom, `sport` nul en transition, durée, distance, dénivelé, intensité (mêmes conventions que `session`), `startedAt` ; **aucune colonne d'eau** (natation en eau libre imposée, sans température ni combinaison : décision du porteur du 09/12/2026, ADR 014 § 3).
- [x] Colonne `session.format` `NOT NULL DEFAULT 'SINGLE'` ; colonnes facultatives `session_item.segmentPosition` et `scheduled_intake.segmentPosition`.
- [x] `FuelDatabase` version 10, `AutoMigration(from = 9, to = 10)`, schéma `10.json` exporté ; test de migration sur `9.json` : séances, produits emportés et prises relus à l'identique, en `SINGLE`, sans segment ni `segmentPosition`.
- [x] DAO et dépôt : enregistrer une séance multisport et ses segments dans une même transaction ; relire les segments dans l'ordre de `position` ; suppression de la séance = suppression des segments (testé).
- [x] Une séance simple enregistrée après migration n'a aucune ligne de segment.
- [x] Aucun changement visible pour l'utilisateur.

## Réalisation (développeur, 09/12/2026)
Branche `feature/085-b-triathlon-donnees` (depuis `docs/085-a-triathlon-adr` `e021433`, PR #162).

- **CA1** : `SessionSegmentEntity` (table `session_segment`) : `sessionId` (clé étrangère `ON DELETE CASCADE`), `position`, `kind` (`SegmentKind` : `SPORT` / `TRANSITION`), `sport?`, `durationMin`, `distanceKm?`, `elevationGainM?`, `intensityMode?`, `intensityValue1/2?`, `intensityLevel?`, `startedAt?` ; énumérations stockées par leur nom (convertisseur natif de Room, comme `session.sport`). Index **unique** (`sessionId`, `position`) : il garantit l'unicité et sert d'index à la clé étrangère (Room ne demande pas d'index séparé). Aucune colonne d'eau. `SessionSegmentEntity.POSITIONS = 0..4`. `intensityMode` **nullable** (décision de l'architecte du 09/12, ADR 014 § 1), colonne créée ainsi par la migration 9 → 10 (`10.json` régénéré, pas de 10 → 11) ; invariant `SessionSegmentEntity.isConsistent()` : `TRANSITION` ⇔ sport et toute l'intensité nuls, `SPORT` ⇒ sport et mode renseignés.
- **CA2** : `SessionEntity.format: SessionFormat = SINGLE` avec `@ColumnInfo(defaultValue = "'SINGLE'")` ⇒ `format TEXT NOT NULL DEFAULT 'SINGLE'` ; `SessionItemEntity.segmentPosition` et `ScheduledIntakeEntity.segmentPosition` (`Int?`, en fin d'entité : les constructeurs positionnels existants, dont celui de l'import, restent valables).
- **CA3** : `FuelDatabase.SCHEMA_VERSION = 10`, `AutoMigration(9, 10)` sans spécification, `data/schemas/…/10.json` exporté (diff avec `9.json` : la table `session_segment` et son index, les trois colonnes, l'empreinte). Test `MultisportMigrationTest`.
- **CA4** : `SessionDao.insertMultisportSessionWithPlan` (séance, plan et segments dans une transaction ; `id`/`sessionId` des segments ignorés), `getSegments` / `observeSegments` (`ORDER BY position`). `SessionRepository.createMultisport` (refuse, avant toute écriture, une séance non `MULTISPORT`, une liste vide, des positions en double ou hors 0–4, un segment incohérent : transition avec sport ou intensité, segment sportif sans sport ou sans mode), `segments`, `observeSegments` ; `PlannedItem.segmentPosition` (défaut `null`) recopié dans l'élément. Suppression en cascade testée (`delete`, `deleteIfNotActive`, `deletePlanned`). Test `MultisportSessionTest`.
- **CA5** : `create` inchangé ; une séance simple n'a aucune ligne de segment (base neuve et base migrée).
- **CA6** : aucun fichier de `:app` touché ; export (`BackupFormat`) inchangé, sauf l'en-tête `schemaVersion` qui suit la base (10).

### Fichiers
- `:data` : `db/entity/SessionSegmentEntity.kt` (nouveau), `db/entity/SessionEntity.kt`, `db/entity/SessionItemEntity.kt`, `db/entity/ScheduledIntakeEntity.kt`, `model/Enums.kt`, `db/FuelDatabase.kt`, `db/dao/SessionDao.kt`, `repository/SessionRepository.kt`, `schemas/app.fuel.data.db.FuelDatabase/10.json` (nouveau).
- Tests : `db/MultisportMigrationTest.kt` (nouveau, 4), `repository/MultisportSessionTest.kt` (nouveau, 9), `backup/WaterBackupTest.kt` (l'assertion « en-tête du schéma 9 » devient « schéma 10 »).
- Documentation : `docs/architecture.md` (historique 0.33), `docs/tests.md` (§ 135), cette fiche.

### Comment tester
- `./gradlew :data:testDebugUnitTest --tests '*MultisportMigrationTest' --tests '*MultisportSessionTest' --tests '*WaterBackupTest'` (22 tests), JDK 21 (`JAVA_HOME` = JBR d'Android Studio).
- Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` **verte** : app 2 543 (201 ignorés), data 217 (1 ignoré), engine 655, network 153, 0 échec ; `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` **vert**.
- Sur téléphone : rien à voir. Une mise à jour d'une installation existante doit ouvrir l'appli sans perte (migration 9 → 10) ; historique, séance en cours et export inchangés.

### Points d'attention pour la revue
1. **`intensityMode` non nul dans `session_segment`** (ADR 014 § 1 et architecture § 5.2 : « intensité comme `session` », seul `sport` y est marqué nullable). Une transition (T1, T2) devra donc porter un mode sans valeur ; les tests utilisent `RPE` sans `intensityValue1`. À confirmer par l'architecte avant le 085-d (le rendre nullable plus tard demanderait une migration 10 → 11).
   - **Décision de l'architecte (09/12/2026)** : `intensityMode` **nullable**, corrigé dans ce ticket (colonne de la migration 9 → 10 et schéma exporté régénéré). Invariant vérifié par `require` dans le dépôt à l'écriture des segments : `TRANSITION` ⇔ `sport`, `intensityMode`, `intensityValue1/2`, `intensityLevel` tous nuls ; `SPORT` ⇒ `sport` et `intensityMode` non nuls. Tests à adapter (transition sans mode) et test du refus. Voir ADR 014 § 1.
   - **Fait (développeur, 09/12/2026)** : entité et `10.json` régénérés (`intensityMode TEXT` nullable), `SessionSegmentEntity.isConsistent()` vérifié par `SessionRepository.createMultisport` ; transitions des tests sans mode ; test du refus (transition avec mode, valeur 1 ou 2, niveau ou sport ; segment sportif sans mode ou sans sport).
2. **Export (085-f)** : `format`, segments et `segmentPosition` ne sont ni exportés ni importés pour l'instant ; aucune séance multisport ne peut être créée avant le 085-d, donc aucune perte possible aujourd'hui. L'en-tête d'un export porte désormais `schemaVersion` 10 : une version installée du schéma 9 refusera ces fichiers (`FUTURE_VERSION`), comme prévu par l'ADR 014 § 5.
3. **`SessionDao.updateCalculation`** recopie le `format` de l'instantané fourni : le 085-d devra construire un instantané `MULTISPORT` pour un triathlon (et remplacer ses segments) ; rien à faire tant qu'aucun triathlon n'existe.
4. `SessionDetails` n'embarque pas les segments (lecture séparée par `getSegments`), pour ne pas toucher les lecteurs existants (historique, export) ; à revoir si le 085-e ou le 085-f en a besoin.
5. **Même règle à l'import (085-f)** : le 085-f appliquera l'invariant de `SessionSegmentEntity.isConsistent()` aux segments d'un fichier importé (fichier refusé sinon, ADR 014 § 1).

## Revue + QA (09/12/2026)
**Verdict : vert, prêt pour PR.** Aucun défaut bloquant ; trois remarques pour les tickets suivants (ci-dessous). Détail : `docs/tests.md` § 135.2 (Q-085b-10 à 13).

### Critères d'acceptation
| CA | Verdict | Preuve |
|---|---|---|
| CA1 `session_segment` | OK | diff `9.json` → `10.json` : clé étrangère `ON DELETE CASCADE`, index unique (`sessionId`, `position`) qui couvre la clé, `kind`/`sport` en `TEXT`, `sport` et `intensityMode` nullables, aucune colonne d'eau ; `MultisportSessionTest` |
| CA2 colonnes | OK | `format TEXT NOT NULL DEFAULT 'SINGLE'`, `segmentPosition INTEGER` nullables dans `session_item` et `scheduled_intake` (`10.json`) |
| CA3 migration | OK | `MultisportMigrationTest` (4) et `MultisportMigrationQaTest` (nouveau) : base v9 réaliste (séance en pause, 5 états de prise, natation eau libre, ressentis ancien et nouveau, modèle de plan, produit supprimé logiquement), chaque colonne de chaque ligne des 7 tables relue à l'identique ; `10.json` inchangé après régénération |
| CA4 DAO / dépôt | OK | transaction : contre-épreuve sans `@Transaction` ⇒ test de rollback rouge ; ordre de `position` ; cascade : contre-épreuve `NO_ACTION` ⇒ 6 tests rouges ; règle des transitions : contre-épreuve ⇒ test de refus rouge |
| CA5 séance simple | OK | `MultisportMigrationTest`, `MultisportSessionTest` : `SINGLE`, aucun segment, `segmentPosition` nuls |
| CA6 rien de visible | OK | aucun fichier `:app` modifié (`git diff --stat`) ; `WaterBackupTest` : seule l'assertion codée en dur du schéma (9 ⇒ 10) change, légitime (même mise à jour qu'au 084-d) ; une version v9 refusera un export v10 (`FUTURE_VERSION`), prévu par l'ADR 014 § 5 et documenté (point 2 ci-dessus, `tests.md` § 135.3) |

### Remarques (non bloquantes, à reprendre au 085-d / 085-f)
1. `createMultisport` vérifie positions et cohérence de chaque segment, mais pas l'**ordre fixe** de l'ADR (positions 1 et 3 = `TRANSITION`, 0/2/4 = `SPORT` natation / vélo / course), ni que `session.sport` = sport du segment vélo, ni que les `segmentPosition` des produits et prises désignent un segment sportif existant. Le formulaire (085-d) et l'import (085-f) devront le garantir ; un `require` dans le dépôt serait le filet le plus simple.
2. `SessionRepository.create` (séance simple) n'exige pas `format == SINGLE` : une entité `MULTISPORT` sans segment y passerait. Sans risque aujourd'hui (aucun appelant ne construit `MULTISPORT`).
3. `SessionDao.updateCalculation` recopie le `format` de l'instantané (point 3 ci-dessus) : un instantané reconstruit avec le défaut `SINGLE` ferait perdre le format d'un triathlon ; à traiter au 085-d.

### Gradle (JDK 21, `--rerun-tasks`)
`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` vert : app 2 543 (201 ignorés), data 217 (1 ignoré), engine 655, network 153, 0 échec ; puis `:data` avec le test QA : 218. `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` vert.

Non vérifié : CI (rien poussé), installation sur le S25 (mise à jour réelle d'une base v9).
