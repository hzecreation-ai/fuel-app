# Ticket 084-d — Natation : séance enregistrée et exportée (base 8 → 9)

- **Statut** : revue + QA vert avec réserves (08/12/2026) — BUG-203 corrigé (08/12/2026)
- **Taille** : S
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 084-c
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — décision D7 ; note technique (a), point 2

## Objectif
Enregistrer, relire, exporter et importer une séance de natation avec sa variante et ses conditions d'eau, pour que l'historique et la modification d'une séance n'aient pas à décoder `inputsJson`.

## Critères d'acceptation
- [x] CA1 — `SessionEntity` gagne `waterVenue: WaterVenue?` (stocké par son nom ; convertisseur tolérant : nom inconnu ⇒ `null`, comme `ProductIcon`), `waterTempC: Double?`, `wetsuit: Boolean?`, `feedSupport: Boolean?` (`null` pour toute séance à terre). Base **8 → 9** par migration automatique ; schéma `9.json` exporté ; test de migration sur le schéma 8 : les séances existantes sont relues à l'identique, colonnes nouvelles à `null`.
- [x] CA2 — `SessionCalculation.toSessionEntity(...)` (`SessionSnapshot.kt`) remplit ces colonnes depuis `SessionRequest` ; une séance de natation enregistrée puis relue (`SessionRepository`, `SessionTargets.of`) donne la même variante, les mêmes conditions d'eau et la même décision « prises pendant » (`RECALCULATED`).
- [x] CA3 — **Export / import** : `BackupSession` gagne les quatre champs, **facultatifs** (absents = `null`) ; `BACKUP_FORMAT_VERSION` reste 2 (précédents 049 et 097) ; l'en-tête porte `schemaVersion = 9`. Tests : aller-retour d'une séance de piscine et d'une séance d'eau libre avec ravitaillement ; import d'un fichier du schéma 8 (sans les champs) ; profil dont `sports` contient `SWIMMING` exporté puis réimporté.
- [x] CA4 — **Limite documentée** (note technique (a)) : test qui vérifie qu'un fichier de `schemaVersion` 9 présenté à un décodeur configuré pour le schéma 8 est refusé en `FUTURE_VERSION` avant la lecture des séances ; `docs/architecture.md` § 5.4 décrit la limite (versions antérieures : export plus récent refusé en bloc, « version plus récente »).
- [x] CA5 — Aucun changement visible : la natation reste masquée (D6) ; vélo, course et trail : enregistrement, export et import identiques (tests existants verts sans changement de valeur attendue).
- [x] CA6 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte.

## Fichiers concernés
- `:data` : `db/entity/SessionEntity.kt`, `db/FuelDatabase.kt` (version 9, migration automatique 8 → 9), `db/Converters.kt`, `schemas/` (9.json), `backup/BackupFormat.kt`, tests de migration et d'export.
- `:app` : `domain/SessionSnapshot.kt` (remplissage des colonnes), éventuellement `domain/SessionEditing.kt` (relecture des champs pour la modification, 023).
- Documentation : `docs/architecture.md` § 5.2 (colonnes) et § 5.4 (limite), ligne d'historique.

## Hors périmètre
Formulaire (084-e) ; affichage (084-f, 084-j). Segments du triathlon (085-b, base 9 → 10).

## Réalisation (développeur, 08/12/2026)
Branche `feature/084-d-natation-donnees` (depuis `develop` `0d4835c`).

- **CA1** : `SessionEntity` gagne `waterVenue`, `waterTempC`, `wetsuit`, `feedSupport` (nullables, en fin d'entité). `Converters.waterVenueToString` / `stringToWaterVenue` (par le nom ; inconnu ⇒ `null`, fonction partagée `waterVenueOf`). `FuelDatabase.SCHEMA_VERSION = 9`, `AutoMigration(8, 9)`, schéma `data/schemas/…/9.json` exporté (seule différence avec `8.json` : les quatre colonnes nullables de `session` et l'empreinte). Test `WaterMigrationTest`.
- **CA2** : `toSessionEntity` recopie lieu, température de l'eau saisie, combinaison et ravitaillement **seulement si la saisie a un lieu de nage** ; tout `null` à terre. Test `SwimmingSessionStorageTest` (enregistrement par `SessionRepository`, relecture, `SessionTargets.of` ⇒ `RECALCULATED`, même `intakesDuring`).
- **CA3** : `BackupSession` gagne les quatre champs, facultatifs, avec `@EncodeDefault(NEVER)` : jamais écrits pour une séance à terre (son export reste celui du schéma 8). `waterVenue` est écrit par son nom (`String?`, inconnu = aucun, comme l'icône d'un produit). `BACKUP_FORMAT_VERSION` reste 2 ; l'en-tête porte `schemaVersion = 9` (constante de la base). Ajout : à l'import, des colonnes d'eau incohérentes avec le sport (eau sur une séance à terre, ravitaillement en piscine) font refuser le fichier comme abîmé (`isPlausible`, même esprit que BUG-040). Test `WaterBackupTest`.
- **CA4** : `WaterBackupTest` — fichier du schéma 9 refusé `FUTURE_VERSION` par un décodeur du schéma 8, y compris avec une séance illisible (preuve que l'en-tête est lu avant les séances) ; § 5.4 décrit la limite.
- **CA5** : rien de visible (natation masquée, aucun écran ne lit les colonnes) ; aucun test existant modifié, corpus `golden/engine-v7` et `engine-v8` intacts.
- **CA6** : suite complète verte (voir ci-dessous). CI à constater sur la PR.
- `SessionEditing.kt` **non modifié** : `SessionForm` n'a pas encore de champs d'eau (084-e) ; à reprendre au 084-e (voir points ouverts).

### Fichiers
- `:data` : `db/entity/SessionEntity.kt`, `db/FuelDatabase.kt`, `db/Converters.kt`, `schemas/app.fuel.data.db.FuelDatabase/9.json` (nouveau), `backup/BackupFormat.kt` ; tests `db/WaterMigrationTest.kt` (nouveau), `db/ConvertersTest.kt`, `backup/WaterBackupTest.kt` (nouveau).
- `:app` : `domain/SessionSnapshot.kt` ; test `domain/SwimmingSessionStorageTest.kt` (nouveau).
- Documentation : `docs/architecture.md` (§ 5.2, § 5.4, historique 0.23), `docs/tests.md` (§ 127).

### Comment tester
- `./gradlew :data:testDebugUnitTest --tests '*WaterMigrationTest' --tests '*WaterBackupTest' --tests '*ConvertersTest' :app:testDebugUnitTest --tests '*SwimmingSessionStorageTest'` (22 tests).
- Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` **verte** : app 2 330 (166 ignorés), data 203 (1 ignoré), engine 611, network 143, 0 échec ; `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` **vert**.
- Sur téléphone : rien à voir (natation masquée). Une mise à jour d'une installation existante doit ouvrir l'appli sans perte (migration 8 → 9), historique et export inchangés pour le vélo, la course et le trail.

### Points ouverts
1. **084-e** : `SessionEditing.formOf` / `SessionForm` sans champs d'eau ; modifier une séance de natation (« Mettre à jour ») recalculerait sans conditions d'eau. À pré-remplir depuis les colonnes (ou `storedRequest()`) au 084-e.
2. Contrôle de cohérence à l'import (ajout non demandé par la fiche) : il refuse un fichier retouché à la main avec de l'eau sur une séance à terre ou un ravitaillement en piscine. Un lieu inconnu est, lui, toléré (`null`). À confirmer en revue.
3. `waterTempC` est la température **saisie** (`null` sans saisie), pas la valeur par défaut du moteur — comme `tempC` pour l'air.

## Revue + QA (08/12/2026)
Tête relue : `dde79b5` (sur `develop` `0d4835c`), diff `0d4835c..dde79b5`. **Verdict : vert avec réserves** (BUG-203, mineur et latent ; CI à constater sur la PR).

### Revue du code
- **Migration** : `9.json` diffère de `8.json` par la seule table `session` (quatre colonnes nullables `waterVenue TEXT`, `waterTempC REAL`, `wetsuit INTEGER`, `feedSupport INTEGER` en fin de table, cohérentes avec l'entité) et l'empreinte ; aucune colonne existante touchée. `AutoMigration(8, 9)` sans spécification suffit (ajout de colonnes nullables). `SCHEMA_VERSION = 9` sert aussi d'en-tête d'export.
- **Convertisseur** : `waterVenueOf` par le nom, tolérant (inconnu ⇒ `null`) ; utilisé par Room et par l'import. Prouvé par contre-épreuve (ci-dessous).
- **`toSessionEntity`** : colonnes d'eau recopiées seulement si la saisie a un lieu ; une séance à terre garde tout à `null`. Un sport à terre avec un lieu est refusé par le moteur (`WATER_CONDITIONS_NOT_ALLOWED`) : l'appli ne peut donc pas enregistrer — ni exporter — une séance que son propre import refuserait.
- **Format d'export** : champs facultatifs, `@EncodeDefault(NEVER)` ⇒ export d'une séance à terre identique au schéma 8 ; compatibilité ascendante (fichier du schéma 8 importé) testée ; descendante : refus en bloc `FUTURE_VERSION` par une version du schéma 8, documenté (§ 5.4) et testé.
- **Défaut** : BUG-203 — le contrôle de cohérence de l'import refuse tout le fichier quand un lieu **inconnu** (toléré en `null`) porte un ravitaillement ; la tolérance du CA1 ne vaut donc que sans ravitaillement. Correction d'une ligne proposée dans le bug ; non corrigé par la QA (code applicatif).
- Lisibilité : bonne. Détail sans suite : `@OptIn(ExperimentalSerializationApi::class)` répété sur les quatre champs (pourrait être posé une fois sur la classe).

### Critères d'acceptation
| CA | Preuve | Résultat |
|---|---|---|
| CA1 | `WaterMigrationTest` (v8 → v9 validée contre `9.json`, séances relues égales, colonnes `null` ; écriture / relecture SQL ; lieu inconnu relu `null` ; v1 → v9), `ConvertersTest`, diff `8.json` / `9.json` | OK |
| CA2 | `SwimmingSessionStorageTest` (piscine, eau libre avec ravitaillement, sans température ; `SessionRepository`, `storedRequest`, `SessionTargets.of` ⇒ `RECALCULATED`, même `intakesDuring`) ; vélo : colonnes `null` | OK |
| CA3 | `WaterBackupTest` (en-tête 9 / format 2, aller-retour piscine + eau libre, fichier du schéma 8, profil avec `SWIMMING`) | OK (réserve BUG-203) |
| CA4 | `WaterBackupTest` (décodeur du schéma 8 ⇒ `FUTURE_VERSION`, même avec une séance illisible) ; `architecture.md` § 5.4 | OK |
| CA5 | Natation masquée, aucun écran ne lit les colonnes ; aucun test existant modifié (`git diff --stat` : tests nouveaux + `ConvertersTest` étendu) ; séance à terre exportée sans clé d'eau | OK |
| CA6 | Suite complète et release vertes (ci-dessous) | OK en local ; CI à constater sur la PR |

### Contre-épreuves (annulées, `git diff` vide ensuite)
1. `@EncodeDefault(NEVER)` retiré de `wetsuit` ⇒ `WaterBackupTest` rouge (2 échecs : « a land session is exported without any water key » ligne 111, « a schema 8 file… » ligne 122).
2. `waterVenueOf` remplacé par `WaterVenue.valueOf` ⇒ 3 échecs `IllegalArgumentException` (`ConvertersTest`, `WaterBackupTest` lieu inconnu, `WaterMigrationTest` lieu inconnu).
3. Sonde temporaire (BUG-203) : lieu inconnu + ravitaillement ⇒ `Invalid(INVALID)` ; lieu absent + ravitaillement ⇒ `Invalid(INVALID)`.

### Points douteux du développeur
1. **Contrôle de cohérence à l'import** : à **garder**. L'appli ne peut pas produire elle-même une séance incohérente (le moteur refuse eau à terre et ravitaillement en piscine), donc aucun de ses exports n'est refusé ; une version plus récente qui ajouterait un sport à eau aurait de toute façon une constante `Sport` inconnue, déjà refusée. Seul défaut : le cas « lieu inconnu + ravitaillement » (BUG-203), à assouplir.
2. **`SessionEditing` non modifié** : accepté ; la perte des conditions d'eau à la modification est bien couverte par le **CA5 du 084-e** (« champs d'eau relus depuis les colonnes (084-d) et conservés », modification 023 et replanification 053). Inatteignable tant que la natation est masquée.
3. **`waterTempC` = saisie** (et non la valeur par défaut du moteur) : correct, cohérent avec `tempC` ; la valeur par défaut reste signalée par l'hypothèse `DEFAULT_WATER_TEMPERATURE` du détail de calcul, et `storedRequest()` redonne la même saisie.
4. **`local.properties`** : ignoré par Git (`.gitignore` ligne 8, `git check-ignore` le confirme), absent des commits.

### Gradle (QA, tête `dde79b5` + documentation)
- `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` : **BUILD SUCCESSFUL** — app 2 330 tests (166 ignorés), data 203 (1 ignoré), engine 611, network 143, 0 échec.
- `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` : **BUILD SUCCESSFUL**.

### Documentation
Section de `docs/tests.md` renumérotée **§ 127** (le § 126 est pris par la PR du site, #154).
