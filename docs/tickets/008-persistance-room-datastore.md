# Ticket 008 — Persistance : Room, DataStore, dépôts

- **Statut** : terminé (25/11/2026, après corrections de revue)
- **Taille** : M
- **Dépendances** : 001
- **Réf.** : ADR 002, architecture §5

## Objectif
Créer le schéma Room (Product, PlanTemplate + Item, Session, SessionItem, ScheduledIntake, Feedback ; `Session` porte `origin`, `originExternalId`, `originName` pour une séance créée depuis Intervals.icu), le DataStore du profil et les dépôts exposant des `Flow`.

## User stories couvertes
PRO-1 CA4, RAV-1 CA2–CA3 (données), HIS-1 CA2 (calcul du réalisé).

## Critères d'acceptation
- [x] Schéma exporté (`exportSchema = true`) et versionné dans le dépôt : `data/schemas/app.fuel.data.db.FuelDatabase/1.json` (test `SchemaTest`).
- [x] Produits génériques pré-remplis au premier lancement (« Gel 25 g », « Barre 40 g », « Bidon 500 mL boisson 60 g/L »), sans marque (test `ProductDaoTest`).
- [x] Suppression logique des produits ; une séance garde l'instantané produit lisible après suppression — test `SessionRepositoryTest`.
- [x] Profil conservé après redémarrage — test `ProfileRepositoryTest`.
- [x] Tests DAO sur base en mémoire ; le réalisé (glucides, eau, sodium) se calcule depuis les `ScheduledIntake` au statut `TAKEN` (test `realized totals sum only TAKEN intakes`).
- [~] Règles de sauvegarde Android : base + profil inclus ; coffre exclu. **Vérifié par lecture, rien à modifier** : `app/src/main/res/xml/data_extraction_rules.xml` et `backup_rules.xml` sauvegardent tout sauf les exclusions du PoC 002 ; `databases/fuel.db` et `files/datastore/profile.preferences_pb` sont donc inclus. L'exclusion du coffre reste au ticket 018 (commentaires déjà en place dans ces fichiers). Pas de test automatique.

## Réalisation (developpeur, 25/11/2026)

### Ce qui a été fait (uniquement `data/`, `gradle/libs.versions.toml` en ajouts, ce ticket)
- **Build** (`data/build.gradle.kts`) : plugins KSP + Room + kotlinx.serialization ; `room { schemaDirectory("$projectDir/schemas") }` ; schémas ajoutés aux assets de test (pour `MigrationTestHelper`). Compatible avec le cache de configuration.
- **Versions ajoutées au catalogue** : Room 2.8.5, KSP 2.3.14 (KSP2, découplé de la version de Kotlin, fonctionne avec Kotlin 2.4.21 et le Kotlin intégré d'AGP 9), DataStore 1.3.0, kotlinx-coroutines-test 1.11.0, Turbine 1.2.1, androidx.test:core 1.7.0. Toutes compilent avec compileSdk 36.
- **Entités** (`db/entity/`) : `ProductEntity` (+ `builtInKey` unique, `deletedAt`), `PlanTemplateEntity`, `PlanTemplateItemEntity` (+ `PlanTemplateWithItems`), `SessionEntity` (dont `origin`/`originExternalId`/`originName` et l'instantané moteur), `SessionItemEntity` (`productSnapshotJson`), `ScheduledIntakeEntity` (+ `IntakeTotals`), `FeedbackEntity`, `SessionDetails` (séance + éléments + prises + ressenti).
- **DAO** (`db/dao/`) : `ProductDao`, `PlanTemplateDao` (`save` transactionnel), `SessionDao` (historique filtré sport/période, détails, création atomique séance + éléments + échéancier, `replacePlan`, `markFired` (une seule fois), statut Pris/Sauté, `observeTakenTotals`, séance active, ressenti en upsert, export `getAllDetails`).
- **Base** : `FuelDatabase` (v1, fichier `fuel.db`, `create` / `createInMemory`), `Converters` (ensemble de symptômes), `BuiltInProducts` (pré-remplissage dans `Callback.onCreate`, noms dans `data/src/main/res/values/strings.xml`).
- **Modèle** (`model/`) : énumérations persistées, `ProductSnapshot` (JSON versionné), `UserProfile`.
- **DataStore** (`prefs/ProfilePreferences.kt`) : `Context.profileDataStore` (nom `profile`), correspondance profil ↔ préférences tolérante aux valeurs inconnues.
- **Dépôts** (`repository/`), tous exposant des `Flow` : `ProfileRepository`, `ProductRepository`, `PlanTemplateRepository`, `SessionRepository`.
- **Conteneur** `DataModule(context)` : base ouverte paresseusement, les 4 dépôts.
- **Tests** (Robolectric + JUnit 4, et JVM pur pour le DataStore) : 30 tests, 7 classes (voir « Corrections après revue »).

### Hypothèses (le porteur n'a pas pu être consulté)
1. **Énumérations dans `:data`** (`Sport`, `SweatProfile`…) : le moteur n'expose pas encore ces types (ticket 004 en cours). Si `:engine` en fournit, faire correspondre les deux ou remplacer ceux de `:data` sans renommer les constantes (Room stocke les noms).
2. **Dates en epoch ms (`Long`)**, UTC, partout.
3. **Quantités en `Double`** (une demi-barre possible), dans les modèles comme dans les séances.
4. **Prise ajoutée à la main** = ligne `ScheduledIntake` au statut `TAKEN` sans `sessionItemId` (`SessionRepository.addManualIntake`) : le réalisé reste « somme des `TAKEN` ».
5. **Symptômes** (HIS-2 CA1) : `NAUSEA, BLOATING, CRAMPS, BONK, URGENCY`, stockés en texte (`"BLOATING,URGENCY"`). Le ticket 016 peut en ajouter sans migration.
6. **Produits génériques** : noms figés en français à la création de la base ; boisson = 30 g de glucides et 500 mL par bidon ; sodium non renseigné. Clé `builtInKey` pour ne jamais créer de doublon.
7. **Suppression logique** : retire aussi le produit des favoris. Les modèles référencent les produits avec `RESTRICT` (la ligne n'est jamais supprimée physiquement) ; dans `session_item`, `SET_NULL`.
8. **Cibles de la séance non nulles** (comme dans l'architecture §5.2) : une séance `DRAFT` doit déjà avoir son calcul. À rendre nullable (migration v2) si le ticket 010 enregistre des brouillons sans calcul.
9. **Validation des bornes** (FTP, poids, ratio, notes 1–5) laissée aux écrans (tickets 009, 016) ; `ProfileRepository.update` garantit seulement `sports ⊇ mainSport`.

### Reste à brancher dans `app/` (non fait, hors périmètre)
- `AppContainer` : `val data = DataModule(applicationContext)`, créé **une seule fois** (dans `FuelApplication`) ; les ViewModels reçoivent `data.profileRepository`, `data.productRepository`, `data.planTemplateRepository`, `data.sessionRepository`. Ne jamais créer un second DataStore `profile` (utiliser `Context.profileDataStore` ou le dépôt).
- Ticket 015 : remplacer les SharedPreferences `reminder_poc` (`app/.../reminders/SessionStore.kt`) par `SessionRepository` (`create`, `intakes`, `markIntakeFired`, `setIntakeStatus`, `activeSession` pour `BootReceiver`). Les DAO sont `suspend` : dans les récepteurs d'alarme, utiliser `goAsync()` plutôt que le `commit` synchrone actuel.
- Ticket 017 (« Supprimer toutes mes données ») : `database.clearAllTables()` ne relance pas le pré-remplissage ; rappeler `BuiltInProducts.insertInto(database.openHelper.writableDatabase, BuiltInProducts.all(context))` si on veut retrouver les produits génériques, et `ProfileRepository.clear()`.
- Ticket 018 : ajouter les exclusions du coffre dans les règles de sauvegarde (rien à faire pour la base et le profil).

### Écarts / points d'attention
- **Test du DataStore sur Windows** : le stockage `File` de DataStore échoue à la 2ᵉ écriture d'une même instance sur un poste Windows (renommage vers un fichier existant refusé). Ça ne concerne que l'hôte (ni Android, ni la CI Linux). Le test utilise donc `OkioStorage` ; le code de production garde le `preferencesDataStore` standard.
- **`SchemaTest`** : `MigrationTestHelper` dans sa forme par pilote (`AndroidSQLiteDriver`, fichier absolu). La forme « nom de base » échoue sous Robolectric avec Room 2.8. Modèle à suivre pour le premier test de migration (v1 → v2).
- **Lint** : 0 erreur, 1 avertissement attendu (`GradleDependency` : compileSdk 37 existe, cf. ticket 001).
- `room-ktx` retiré après revue (M8).

### Comment tester
```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :data:testDebugUnitTest   # 30 tests, 0 échec, 1 ignoré sous Windows
./gradlew :data:lintDebug           # 0 erreur, 1 avertissement (GradleDependency)
./gradlew spotlessCheck             # propre
```
Après une modification d'entité, le build régénère `data/schemas/.../N.json` : le versionner avec la migration et son test.

## Corrections après revue (developpeur, 25/11/2026)
Toutes faites dans la **v1** du schéma (aucune base livrée, donc pas de migration) ; `data/schemas/.../1.json` régénéré.

- **I1** — `model/PersistenceJson.kt` : `Json { encodeDefaults = true; ignoreUnknownKeys = true }`, partagé pour **toute** sérialisation persistée. `ProductSnapshot` l'utilise ; `:app` doit l'utiliser pour `paramsJson`, `inputsJson`, `calcDetailsJson` (et `EngineParameters`). Test : `"formatVersion":1` présent dans le JSON.
- **I2** — DataStore : `profileCorruptionHandler` (`ReplaceFileCorruptionHandler { emptyPreferences() }`) branché sur `Context.profileDataStore`. Dans `ProfileRepository.profile`, le `catch` est remplacé par un `retryWhen` : une `IOException` passagère est retentée sans fin (délai de 100 ms qui double, plafonné à 5 s). Le flux ne se termine jamais en silence et n'émet pas de faux profil vide ; les autres erreurs remontent. Test : un fichier illisible donne le profil par défaut, puis l'écriture remarche.
- **I3** — `SessionDao.replacePlan` ne supprime que les prises `PENDING` et les éléments qu'aucune prise restante ne référence. Les prises `FIRED`/`TAKEN`/`SKIPPED`/`MISSED` et les ajouts manuels sont conservés, donc on peut recomposer en direct (RAV-4 CA3). Test dédié (le réalisé est inchangé). L'appelant fournit uniquement ce qui reste à prendre.
- **I4** — `SessionEntity.pausedAt: Long?` (début de la pause en cours).
- **I5** — `intensityLevel: IntensityLevel?` (énumération de `:engine`, stockée par nom) ; `intensityValue1` devient `Double?` (nul en mode `LEVEL`) ; `distanceKm: Double?` ; `elevationGainM: Double?`. `:data` expose maintenant `:engine` en `api`.
- **I6** — `SessionEntity.inputsJson: String` (entrée moteur complète, versionnée) : la séance est recalculable à l'identique.
- **M1** — `markMissed(sessionId)` (`PENDING`/`FIRED` → `MISSED`). `updateIntakeStatus` est idempotent (`AND status != :status`, renvoie un `Boolean` côté dépôt). `markFired` reste limité à `PENDING`.
- **M2** — `ProductRepository.update` passe par `ProductDao.updateEditable` : ne touche jamais `deletedAt`, `isBuiltIn` ni `builtInKey`.
- **M3** — `PlanTemplateDao.save` conserve le `createdAt` d'origine à la modification.
- **M4** — Lectures pour l'export : `ProductRepository.allForExport()` (y compris supprimés), `PlanTemplateRepository.allForExport()`, `SessionRepository.allForExport()` (tous en `suspend`).
- **M6** — `ProfileDataStoreRobolectricTest` : le vrai `profileDataStore` sous Robolectric, ignoré sous Windows (`Assume.assumeFalse`), exécuté en CI Linux. **Non exécuté en local** (poste Windows).
- **M7** — Tests ajoutés : `replacePlan`, `SET_NULL` (produit purgé → `productId` nul avec instantané intact ; élément purgé → `sessionItemId` nul), cascade de la suppression d'une séance (éléments, prises, ressenti), `markFired` sur une prise `TAKEN` refusé, `RESTRICT` produit ↔ modèle.
- **M8** — `room-ktx` retiré du build et du catalogue (utilisé nulle part ailleurs).
- **M5 / M9** — reportés dans les sections « Notes héritées du ticket 008 » des tickets 015 et 010. Je n'avais pas l'intitulé exact de ces deux points : les notes reprennent les points d'attention de ce ticket (récepteurs en `goAsync`, cibles non nulles, `PersistenceJson`), à vérifier par le chef de projet.

Résultats : `:data:testDebugUnitTest` → 30 tests, 0 échec, 1 ignoré (M6 sous Windows) ; `:data:lintDebug` → 0 erreur, 1 avertissement (`GradleDependency`) ; `spotlessCheck` propre.

### À reporter dans architecture §5.2 (par l'architecte / le chef de projet)
- `Session` : + `distanceKm?` (Double), `elevationGainM?` passe en **Double**, `intensityValue1` devient **nullable**, + `intensityLevel?` (`IntensityLevel` du moteur, par nom), + `pausedAt?`, + `inputsJson` (entrée moteur versionnée).
- `Product` : + `builtInKey?` (unique, clé stable des produits génériques).
- `PlanTemplateItem` : clé primaire (`templateId`, `productId`), `quantity` en Double ; FK produit `RESTRICT`.
- `SessionItem.productId` : FK `SET_NULL` ; `ScheduledIntake.sessionItemId` : FK `SET_NULL` ; `SessionItem`/`ScheduledIntake`/`Feedback` : `CASCADE` sur la séance.
- Tout JSON persisté passe par `PersistenceJson` (`encodeDefaults = true`).
