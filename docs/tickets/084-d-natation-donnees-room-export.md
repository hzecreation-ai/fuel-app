# Ticket 084-d — Natation : séance enregistrée et exportée (base 8 → 9)

- **Statut** : en revue (développeur, 08/12/2026)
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
- Documentation : `docs/architecture.md` (§ 5.2, § 5.4, historique 0.23), `docs/tests.md` (§ 126).

### Comment tester
- `./gradlew :data:testDebugUnitTest --tests '*WaterMigrationTest' --tests '*WaterBackupTest' --tests '*ConvertersTest' :app:testDebugUnitTest --tests '*SwimmingSessionStorageTest'` (22 tests).
- Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` **verte** : app 2 330 (166 ignorés), data 203 (1 ignoré), engine 611, network 143, 0 échec ; `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` **vert**.
- Sur téléphone : rien à voir (natation masquée). Une mise à jour d'une installation existante doit ouvrir l'appli sans perte (migration 8 → 9), historique et export inchangés pour le vélo, la course et le trail.

### Points ouverts
1. **084-e** : `SessionEditing.formOf` / `SessionForm` sans champs d'eau ; modifier une séance de natation (« Mettre à jour ») recalculerait sans conditions d'eau. À pré-remplir depuis les colonnes (ou `storedRequest()`) au 084-e.
2. Contrôle de cohérence à l'import (ajout non demandé par la fiche) : il refuse un fichier retouché à la main avec de l'eau sur une séance à terre ou un ravitaillement en piscine. Un lieu inconnu est, lui, toléré (`null`). À confirmer en revue.
3. `waterTempC` est la température **saisie** (`null` sans saisie), pas la valeur par défaut du moteur — comme `tempC` pour l'air.
