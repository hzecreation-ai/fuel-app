# Ticket 012 — Bibliothèque de produits

- **Statut** : terminé (25/11/2026, après corrections de revue et QA)
- **Taille** : S
- **Dépendances** : 008
- **Réf.** : architecture §7

## User stories couvertes
RAV-1 (CA1 à CA3).

## Critères d'acceptation
- [x] RAV-1 CA1 : création/modification avec nom, type, glucides par unité (obligatoires) ; sodium, volume, caféine (facultatifs) ; valeurs ≥ 0 validées.
- [x] RAV-1 CA2 : génériques présents, sans marque.
- [x] RAV-1 CA3 : suppression avec confirmation ; les séances passées restent lisibles.
- [x] Gestion des favoris (utilisés par « Proposer un plan »).
- [~] Accessibilité et mode sombre : rôles, libellés, cibles ≥ 48 dp et mode sombre vérifiés (captures) ; TalkBack non passé (ticket 020).

## Réalisation (developpeur, 25/11/2026)

### Ce qui a été fait
**Données (`data/`)**, seul écart au périmètre `app/` :
- `ProductEntity` reçoit `fructoseRatio: Double?` (ratio glucose:fructose 1:x, `null` = inconnu). Le moteur l'attend dans `FuelItem` (ticket 006) et la brief du ticket le demandait.
- **Schéma v2** (`FuelDatabase`, `AutoMigration(1 → 2)`), `data/schemas/…/2.json` à versionner. Il s'agit d'une vraie migration, et non d'une réécriture de la v1, car des bases v1 existent sur les émulateurs. Elle a été vérifiée sur `Medium_Phone_API_36.1` : l'appli s'ouvre avec la base existante.
- `ProductDao.updateEditable` et `ProductRepository.update` modifient aussi le ratio. `BuiltInProducts.insertInto` écrit la colonne.
- `ProductSnapshot.fructoseRatio` est facultatif, avec la valeur `null` par défaut. Les JSON écrits avant ce ticket se relisent, et `formatVersion` reste 1.
- Tests :
  - `SchemaTest` crée une base v1, la migre et la valide contre `2.json`, puis Room l'ouvre ; les données sont conservées et le ratio vaut `null`.
  - `ProductDaoTest` : 2 tests ajoutés (ratio enregistré et modifié, copié dans l'instantané ; ancien JSON relu).

**Appli (`app/feature/products/`)** :
- `ProductForm.kt` : saisie brute et validation, avec `ProductLimits` (bornes ci-dessous). La virgule et le point sont acceptés, ainsi que « 25, » et « ,5 ». Les valeurs sont arrondies à 2 décimales. Le ratio se saisit `x` ou `1:x`. Fonctions `toEntity()` et `from()`.
- `ProductFuelMapping.kt` fournit `ProductEntity.toFuelItem()` et `ProductSnapshot.toFuelItem(id)`, **pour le ticket 013** :
  - pour une boisson (`DRINK`), `waterMl` vaut le volume ; pour tous les autres types, il vaut 0 ;
  - un sodium absent compte pour 0 ;
  - un ratio inconnu donne `null` ;
  - l'`id` du moteur est l'id Room.
- `ProductsViewModels.kt` :
  - `ProductListViewModel` (StateFlow, groupes Favoris / Mes produits / Génériques, bascule du favori) ;
  - `ProductEditorViewModel` (création, modification, copie d'un générique, suppression logique). Il garantit aussi qu'un générique n'est jamais modifié ni supprimé, même si l'écran le demandait.
- `ProductsScreens.kt` :
  - **Liste** dans l'onglet Produits : bouton « Ajouter un produit », étoile favori de 48 dp (« Ajouter X aux favoris » / « Retirer X des favoris » + état), ligne entière cliquable avec un libellé d'action.
  - **Éditeur** en sous-écran (`SubScreen`) : nom, type (boutons radio), glucides, volume, sodium, caféine, ratio, case Favori.
  - Erreurs affichées par champ, bouton « Enregistrer » grisé tant que la saisie n'est pas valide.
  - « Supprimer le produit » ouvre un dialogue de confirmation qui précise que les séances passées restent lisibles.
  - Quitter avec des modifications demande confirmation (« Abandonner les modifications ? »).
- Navigation (`ui/FuelApp.kt`) : l'onglet Produits affiche la liste. La route `products/edit?id=…&from=…` ouvre l'éditeur et garde l'onglet sélectionné.
- Textes : `res/values/strings_products.xml` ; icônes `ic_star.xml`, `ic_star_border.xml`.

**Codes moteur à traduire (demande du chef de projet)** :
- Les codes cités (`PLANNED_WATER_ABOVE_MAX_WITHOUT_ESTIMATE`, `ITEMS_NOT_SCHEDULED`, `INTAKE_IN_NO_CARB_WINDOW`, `INTERVAL_OUT_OF_RANGE`, `INTAKE_INDEX_OUT_OF_RANGE`, `INTAKE_TIME_OUT_OF_RANGE`) étaient **déjà traduits**.
- La compilation a ensuite signalé 2 nouveaux codes, `TOO_MANY_INTAKES` et `ITEM_ID_CONFLICT`. Je les ai traduits dans `EngineStrings.kt` et `strings_engine.xml`.
- `CARB_TARGET_ABOVE_SOFT_CAP` est un `ProposalIssue`, qui n'avait pas encore de correspondance dans l'appli. J'avais ajouté `ProposalIssue.textRes()` (7 textes) et un test.
- **Pendant la fin de mon ticket, un autre agent a restructuré `EngineStrings.kt` / `strings_engine.xml`** (référence à un futur `EngineTexts.kt`). Ma correspondance `ProposalIssue` et ses 7 textes ont disparu, mes deux traductions ont été conservées (reformulées), et mon test `ProposalIssue` a été retiré pour ne pas dépendre de ce fichier. **À reprendre au ticket 013** : traduire les `ProposalIssue` (textes proposés : voir l'historique de ce ticket ou les reformuler).

### Bornes de saisie (par unité, documentées dans `ProductLimits`)
| Champ | Bornes | Source |
|---|---|---|
| Nom | 1–40 caractères | libellé d'une prise ≤ 40 car. (RAP-2 CA2) |
| Glucides | 0–500 g, obligatoire (0 permis : pastille d'électrolytes) | `CompositionParameters.maxItemCarbsGrams` |
| Sodium | 0–5 000 mg | `maxItemSodiumMg` |
| Volume | 0–3 000 mL ; **> 0 obligatoire pour une boisson** | `maxItemWaterMl` |
| Caféine | 0–500 mg | choix du projet (au-delà de 400 mg/j jugés sûrs par l'EFSA : erreur de saisie probable) |
| Ratio glucose:fructose 1:x | x de 0 à 2 | `maxItemFructoseRatio` |

Un produit accepté ici est donc toujours accepté par le moteur de composition. Les textes d'erreur citent ces bornes, et `ProductFormTest` vérifie qu'elles sont égales à celles de `ProductLimits`.

### Hypothèses (le porteur n'a pas pu être consulté)
1. **Produits génériques** : ni modifiables ni supprimables. Les toucher ouvre l'éditeur sur une **copie** pré-remplie, avec un message explicatif ; enregistrer crée un produit de l'utilisateur. Ils peuvent être mis en favori. Pas de « masquer » : un générique non favori ne gêne pas la proposition automatique.
2. **Eau** : seul le type Boisson apporte de l'eau. Le volume d'un gel ou d'une barre est informatif. Une boisson doit avoir un volume.
3. **Gel maison** : le ratio n'est pas pris automatiquement dans le profil (PRO-2). Le ticket 013 pourra utiliser `gelRatioFructose` du profil quand le ratio d'un `HOMEMADE_GEL` est `null`.
4. **Copie d'un générique** : elle n'est pas favorite par défaut. Le nom est repris tel quel (« Gel 25 g ») ; la liste distingue l'original par la mention « Générique ».
5. **Affichage** : favoris en tête (tous types), puis mes produits, puis les génériques non favoris.
6. **Quitter l'éditeur** : la confirmation n'est demandée que si quelque chose a été modifié. La simple consultation d'un générique ne demande rien.

### Tests
- `ProductFormTest` (10, JVM) : champs obligatoires, virgule, nombre invalide, bornes, ratio `x` / `1:x`, boisson sans volume, nom de 40 caractères, aller-retour avec l'entité, formulaire invalide refusé.
- `ProductFuelMappingTest` (5) : boisson, gel avec volume, sodium et ratio absents, boisson sans volume, instantané.
- `ProductsViewModelsTest` (8, Robolectric + Room en mémoire) :
  - groupes et favoris ;
  - création, refus d'une saisie invalide, modification ;
  - générique copié et jamais modifié ni supprimé ;
  - copie non favorite ;
  - suppression, avec une séance passée dont l'instantané reste lisible ;
  - produit introuvable.
- `ProductsScreenTest` (4, Compose) : liste des génériques et favori par l'étoile, création avec virgule et erreurs, suppression confirmée ou annulée, générique ouvert en copie sans bouton Supprimer.

Résultats réels :
- `:data:testDebugUnitTest` : 32 tests, 0 échec, 1 ignoré (Windows, ticket 008).
- `:app:testDebugUnitTest` : 134 tests, 0 échec, 1 ignoré. Ce total compte le test `ProposalIssue`, retiré ensuite (voir plus haut) ; voir aussi la dernière vérification.
- `:app:lintDebug` : 0 erreur, 3 avertissements déjà présents (`GradleDependency`, `OldTargetApi`, `PluralsCandidate`).
- `:app:assembleDebug` OK.
- `spotlessCheck` : mes fichiers sont propres. Restent `engine/src/test/.../IntakeSchedulerTest.kt` (développeur du moteur) et `app/.../session/SessionForm.kt:20` (ligne > 120 caractères, ticket 010), que je n'ai pas touchés.

**Dernière vérification (fin du ticket)** : le build de `:app` échoue maintenant, mais pas à cause de ce ticket. D'autres agents modifiaient des fichiers en même temps :
- `strings_session.xml` (`session_elevation_needs_distance`) et `strings_settings.xml` (`session_weather_help`) contiennent des séquences unicode invalides ;
- `:network:checkDebugAarMetadata` échoue ;
- `EngineStrings.kt` / `EngineTexts.kt` sont en cours de restructuration.

Mes résultats verts ci-dessus datent d'avant ces modifications. **À relancer par la revue quand ces travaux seront terminés.**

### Vérifié sur l'émulateur `Medium_Phone_API_36.1` (lancé sur le port 5580 ; `QA_API_28` en 5554 était utilisé par la qa, non touché)
- Ouverture de l'appli avec une base v1 existante : la migration fonctionne.
- Génériques sans marque.
- Gel 25 g mis en favori.
- Création de « Boisson iso maison » :
  - « 500abc » refusé avec l'erreur affichée ;
  - avec 40 g, 500 mL, 350,5 mg et 1:0,8 en favori, le produit est enregistré et le résumé s'affiche.
- Dialogue de suppression, copie d'un générique, retour sans confirmation inutile, mode sombre.
- Étoile : 126 px, soit 48 dp.

Captures :
- `docs/captures/012-liste-produits.png`
- `docs/captures/012-liste-produits-sombre.png`
- `docs/captures/012-editeur-boisson.png`
- `docs/captures/012-editeur-erreur-saisie.png`
- `docs/captures/012-suppression-confirmation.png`
- `docs/captures/012-copie-generique.png`

### Comment tester
```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :data:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug :app:assembleDebug spotlessCheck
```
À la main :
1. Onglet Produits : vérifier les 3 génériques ; mettre l'un d'eux en favori avec l'étoile.
2. « Ajouter un produit » : saisir une boisson sans volume, le bouton reste grisé ; saisir « abc » dans le sodium, une erreur s'affiche ; corriger, enregistrer.
3. Toucher le produit, « Supprimer le produit », Annuler, puis Supprimer.
4. Toucher un générique : copie, sans bouton Supprimer.
5. Recommencer en mode sombre.

### Fichiers
- Nouveaux :
  - `app/src/main/kotlin/app/fuel/feature/products/` : `ProductForm.kt`, `ProductFuelMapping.kt`, `ProductsViewModels.kt`, `ProductsScreens.kt` ;
  - `app/src/main/res/values/strings_products.xml`, `res/drawable/ic_star.xml`, `ic_star_border.xml` ;
  - les 4 classes de test dans `app/src/test/kotlin/app/fuel/feature/products/` ;
  - `data/schemas/app.fuel.data.db.FuelDatabase/2.json`.
- Modifiés :
  - `app/.../ui/FuelApp.kt`, `app/.../feature/session/EngineStrings.kt` et `res/values/strings_engine.xml` (codes moteur) ;
  - `data/.../ProductEntity.kt`, `ProductDao.kt`, `ProductRepository.kt`, `BuiltInProducts.kt`, `ProductSnapshot.kt`, `FuelDatabase.kt` ;
  - tests `SchemaTest.kt`, `ProductDaoTest.kt`.

### À reporter dans architecture §5.2
- `Product` : + `fructoseRatio?` (Double, ratio glucose:fructose 1:x) ; schéma Room **v2** (migration automatique 1 → 2).

## Revue + QA (relecteur puis qa, 25/11/2026)

**Verdict : rien de bloquant.** Migration sûre, conversion vers le moteur exacte, critères RAV-1 CA1 à CA3 et favoris
vérifiés sur API 36 et API 28. Deux bugs mineurs (BUG-017, BUG-018) et quelques remarques ci-dessous.

### Revue

**Vérifié sans remarque**
- Migration : `AutoMigration(1 → 2)` générée = `ALTER TABLE product ADD COLUMN fructoseRatio REAL DEFAULT NULL`
  (aucune recréation de table, donc aucune cascade ni perte) ; `1.json` → `2.json` ne diffère que par la colonne
  nullable et l'empreinte. `SchemaTest` part réellement de `1.json` (`MigrationTestHelper`) et valide contre `2.json`.
- `toFuelItem()` : eau = volume pour `DRINK` seulement, sodium absent = 0, ratio inconnu = `null`, id Room ; cohérent
  avec `FuelItem.isDrink` (`waterMl > 0`). `ProductLimits` reprend `maxItemCarbsGrams` / `maxItemSodiumMg` /
  `maxItemWaterMl` / `maxItemFructoseRatio` : un produit valide n'est jamais refusé par le moteur (QA-P01).
- Génériques protégés deux fois dans le ViewModel (copie à l'ouverture, `delete()` relit `isBuiltIn`) ; suppression
  logique qui retire aussi des favoris ; instantané `ProductSnapshot` rétrocompatible (`fructoseRatio` par défaut).
- Textes FR, bornes citées dans les erreurs, cibles ≥ 48 dp, rôles (radio, case, bouton), titres `heading()`.

**Important**
1. `ProductsViewModels.kt:90-121` — l'éditeur n'utilise pas de `SavedStateHandle` : une modification en cours est
   perdue si le système tue le processus (constaté, QA-PM09), alors que `NewSessionViewModel` le fait déjà (R4).
   Correction : passer `createSavedStateHandle()` depuis `FuelApp.kt:236` et y garder le `ProductForm` (texte brut).

**Mineur**
2. `ProductsScreens.kt:323` et `:422` — boisson sans volume / nouveau produit vide : « Corrigez les champs signalés »
   sans aucun champ signalé, libellé « Volume — facultatif » pour une boisson. → **BUG-017**.
3. `ui/components/SubScreen.kt:42-65` — pas de marge clavier : sur API 28 le champ saisi reste sous le clavier.
   → **BUG-018** (`imePadding()` sur la colonne défilante).
4. `ProductForm.kt:144` / `:161` — `1:` seul (préfixe sans valeur) est accepté comme « ratio inconnu » sans erreur.
   Correction : n'enlever le préfixe que s'il est suivi d'au moins un caractère, sinon `NOT_A_NUMBER`. Par ailleurs le
   clavier `KeyboardType.Decimal` (`ProductsScreens.kt:493`) n'a pas de `:` : la forme `1:x` ne se tape pas, seul `x`
   (l'aide le dit déjà) ; la notation d'étiquette `2:1` est refusée — on pourrait l'accepter (`a:b` → `b/a`).
5. `ProductDao.kt` `updateEditable` (`WHERE id = :id`) — la protection des génériques et des produits supprimés
   n'existe que dans le ViewModel ; `ProductRepository.update` modifie un générique ou un produit supprimé si on
   l'appelle directement (ticket 017, import). Correction : `WHERE id = :id AND isBuiltIn = 0 AND deletedAt IS NULL`
   (adapter le test `update edits user fields only…` si besoin).
6. `ProductsViewModels.kt:132-138` — `save()` sans `try/finally` : une exception Room laisse `saving = true` (bouton
   grisé définitivement) ou fait planter. Correction : `runCatching`, remettre `saving = false`, afficher une erreur.
7. `ProductsScreens.kt:177-195` — l'étoile change à la fois de libellé (« Ajouter… » / « Retirer… ») et d'état
   (case cochée + « Favori ») : TalkBack annonce deux fois l'état. Correction : libellé fixe « Favori : %s » + état.
8. `ProductsScreens.kt:120-131` — si tous les produits de l'utilisateur sont favoris, le titre « Mes produits »
   s'affiche seul, sans ligne ni texte (capture `qa-012-liste-apres-migration-v1.png`). Masquer le titre dans ce cas
   ou afficher « Tous vos produits sont dans les favoris. ».
9. `ui/FuelApp.kt:118-127` — toucher l'onglet Produits depuis l'éditeur ne ramène pas à la liste (pas de retour à la
   racine de l'onglet). Acceptable, à harmoniser au ticket 020.
10. `ProductsScreens.kt:171-173` — mise en forme cassée par le formateur (`"$typeLabel · ${stringResource(` sur trois
    lignes) : extraire `val badge = stringResource(R.string.products_builtin_badge)`.

**Moteur : `ProposalIssue` non traduits (confirmé).** Aucune référence à `ProposalIssue` dans `app/` ; les 7 codes
(`NO_CARB_FAVORITE`, `CARB_TARGET_NOT_REACHED`, `CARB_TARGET_ABOVE_SOFT_CAP`, `NO_DRINK_FAVORITE`,
`WATER_TARGET_NOT_REACHED`, `SODIUM_TARGET_NOT_REACHED`, `UNIT_LIMIT_REACHED`) sont à traduire au **ticket 013**, avec
un test qui parcourt `ProposalIssue.entries` (comme `EngineStringsTest`).

### QA

Tests ajoutés (pas de code de production modifié) :
- `app/src/test/kotlin/app/fuel/feature/products/ProductQaTest.kt` (6 cas : produits extrêmes acceptés par
  `PlanComposer`, arrondi aux bornes, boisson de volume arrondi à 0, notations du ratio, nom de 40 caractères,
  aller-retour sans dérive) ;
- `data/src/test/kotlin/app/fuel/data/db/MigrationQaTest.kt` (base v1 complète : produit supprimé référencé par séance,
  prises, ressenti et modèle ; tout est conservé après 1 → 2).

Résultats réels (après la fin des travaux concurrents du ticket 011, qui empêchaient un temps la compilation) :
- `spotlessCheck` : OK ;
- `:data:testDebugUnitTest` : 33 tests, 0 échec, 1 ignoré (Windows, ticket 008) ;
- `:app:testDebugUnitTest` (relancé avec `--rerun`) : 153 tests, 0 échec, 0 ignoré ;
- `:app:lintDebug` : 0 erreur, 3 avertissements connus (`OldTargetApi`, `GradleDependency`, `PluralsCandidate`) ;
- `:app:assembleDebug` : OK.

Émulateurs (`Medium_Phone_API_36.1` en 5602, `QA_API_28` en 5600 ; arrêtés à la fin) : voir `docs/tests.md` §10.2.
Migration sur appareil : base v1 construite depuis `1.json` puis ouverte par l'APK 012 → `user_version` 2, empreinte
v2, toutes les lignes gardées (l'APK d'avant le 012 a aussi été mis à jour par-dessus, mais il ne créait pas encore de
base).

| Critère | Statut |
|---|---|
| RAV-1 CA1 (champs, obligatoires, bornes ≥ 0) | **OK** (BUG-017 : champ manquant mal signalé pour une boisson) |
| RAV-1 CA2 (génériques sans marque) | **OK** |
| RAV-1 CA3 (suppression confirmée, séances lisibles) | **OK** (suppression logique sur appareil ; lisibilité des séances par les tests, écran Historique au 016) |
| Favoris | **OK** (liste, éditeur, retrait à la suppression) |
| Accessibilité / mode sombre | **partiel** : rôles, libellés, 48 dp, sombre et clair OK ; TalkBack non passé (020) ; BUG-018 |
| Migration Room 1 → 2 | **OK** (test réel depuis `1.json` + base v1 sur appareil) |

Captures QA : `docs/captures/qa-012-liste-apres-migration-v1.png`, `qa-012-boisson-sans-volume.png`,
`qa-012-api28-champ-sous-clavier.png`, `qa-012-abandon-paysage.png`, `qa-012-erreurs-bornes-clair.png`.

Bugs : **BUG-017** (mineur), **BUG-018** (mineur). Statut proposé : terminé après correction de la remarque 1 (ou son
report explicite) ; BUG-017/018 et remarques 4 à 10 peuvent suivre au ticket 013 ou 020.

## Corrections après revue et QA (developpeur, 25/11/2026)

| Point | Correction |
|---|---|
| 1. `SavedStateHandle` | `ProductEditorViewModel(…, savedState)` : `ProductForm` (`@Serializable`, texte brut) et l'état « erreurs affichées » en JSON `PersistenceJson`. `FuelApp.kt` passe `createSavedStateHandle()`. Après restauration, le produit est relu en base puis la saisie remplace le formulaire. Les modifications restent détectées. Test `the form in progress survives process death`. |
| 2. BUG-017 | Corrigé, voir le bug. « Enregistrer » est toujours actif ; il signale les champs en cause. |
| 3. BUG-018 | Corrigé dans `SubScreen` : `consumeWindowInsets(padding).imePadding()`. Vérifié sur API 36 (produit et nouvelle séance du 010, sans double marge). **API 28 non vérifiée par moi** : le lancement de `QA_API_28` m'a été refusé. |
| 4. Ratio | « 1: » seul, « :1 » et « 1:0,8:1 » sont refusés (`NOT_A_NUMBER`). « 0:1 » est hors bornes. « a:b » est ramené à 1:(b/a) : « 2:1 » donne 0,5 (la division est faite avant les bornes). Choix pour le clavier : je garde le pavé décimal (sans « : »). Le champ se saisit « x », et l'aide dit « Fructose pour 1 g de glucose : saisissez x pour un ratio 1:x, de 0 à 2 (ex. 0,8). Une étiquette « 2:1 » donne 0,5. ». La forme « a:b » reste acceptée si elle est collée ou tapée sur un clavier physique. **Le test QA `QA-P04` a été mis à jour** : il figeait l'ancien comportement demandé en correction. |
| 5. `updateEditable` | `WHERE id = :id AND isBuiltIn = 0 AND deletedAt IS NULL`. Le test `ProductDaoTest.update edits user products only, never built-in nor deleted ones` est réécrit. `MigrationQaTest` reste vert : il modifie un produit utilisateur. |
| 6. `save()` | `try/finally` (de même pour `delete()`), `CancellationException` relancée. En cas d'échec : `saving = false`, message « L'enregistrement a échoué. Vos saisies sont conservées : réessayez. ». Une modification qui ne touche aucune ligne compte comme un échec. Test `a failed write keeps the form and lets the user retry` (base fermée). |
| 7. Étoile | Libellé fixe « Favori : %s ». L'état vient de la bascule (coché / non coché), l'ancien `stateDescription` est retiré. Test avec `assertIsOff` / `assertIsOn`. |
| 8. « Mes produits » | Le titre est masqué quand tous les produits de l'utilisateur sont favoris (`hasOwnProducts`). Test `my products title is hidden when all of them are favorites`. |
| 9. Onglet Produits depuis l'éditeur | `MainScaffold` incrémente un compteur au lieu de naviguer. L'éditeur (`leaveRequests`) ramène à la liste, avec la confirmation s'il y a des modifications. Test Compose. Changer vers un **autre** onglet ne demande toujours rien (limite acceptée, ticket 020). |
| 10. Mise en forme | `val badge = stringResource(…)` extrait. |

Lint : la valeur par défaut `SavedStateHandle()` déclenchait `VisibleForTests`. Le paramètre est donc obligatoire, comme pour `NewSessionViewModel`.

Résultats réels :
- `:data:testDebugUnitTest` : 33 tests, 0 échec, 1 ignoré (Windows).
- `:app:testDebugUnitTest` : 162 tests, 0 échec, 2 ignorés. Les tests ignorés ne sont pas les miens ; ce sont des tests de la qa sur la météo.
- `:app:lintDebug` : 0 erreur, 3 avertissements connus.
- `:app:assembleDebug` OK.
- `spotlessCheck` : mes fichiers sont propres. Restent les fichiers de la qa 011 : `WeatherFetchQaTest.kt` et `OpenMeteoClientQaTest.kt`.

Captures ajoutées : `012-boisson-sans-volume-signalee.png`, `012-api36-ratio-au-dessus-clavier.png`, `012-api36-seance-clavier-sans-double-marge.png`.
