# Ticket 089 — Ménage du code mort

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : revue + QA vertes (02/12/2026) — issu de la revue de conception (02/12/2026)
- **Taille** : S
- **Priorité** : 1

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §4 et recommandations 6 et 13. La liste détaillée (fichier:ligne) est dans la revue.

## Critères d'acceptation
- [x] CA1 : supprimés (aucun usage) : `SectionTitle`, `IntensityLevel.shortLabelRes()`, `Attributions.MATERIAL_ICONS_LICENSE`.
- [x] CA2 : supprimés avec leurs tests (utilisés seulement par les tests) : `SessionItemEntity.productSnapshot()`, `object EngineInfo` (garder `ENGINE_VERSION`), `ProposalIssue.isPlainWaterAdvice`, `PlanPreviews.preview`, `HomeWeekModel.firstRowOf`, `ChoiceRow`, `FeedbackViewModel.currentForm` (tests lisant `ui` à la place) ; chaînes `upcoming_title` et `result_carbs`.
- [x] CA3 : « réalisé » : une seule source. `SessionRepository.realizedTotals` / `SessionDao.observeTakenTotals` / `IntakeTotals` supprimés si l'historique couvre HIS-1 CA2 (à confirmer en revue) ; `addManualIntake` supprimé (aucun écran ne l'utilise).
- [x] CA4 : `FuelDatabase.createInMemory` déplacé vers `testFixtures` du module `:data`.
- [x] CA5 : dépendances `compose-ui-tooling-preview` et `androidx-test-espresso-core` (androidTest) retirées si le build et les tests passent sans.
- [x] CA6 : conservés (vérifié non mort) : convertisseurs Room, `ProductType.FOOD`/`HOMEMADE_GEL`, `ProductAccent.LEGACY_NAMES`, `Units.METRIC`, `digestiveComfortLegacy`, `IntakeKind`, jetons `FuelDimens.intakeActionMin` et `FuelMotion.STATE_CHANGE_MS` (documentation de la spec J).
- [x] CA7 : suite complète verte, aucun test utile perdu (chaque test retiré justifié dans la fiche).

## Réalisation (developpeur, 02/12/2026)

Chaque élément a été revérifié par grep sur `origin/develop` (e9d477b) avant suppression : la liste de la revue était encore exacte.

### Fait
- **CA1** : supprimés `SectionTitle` (`ProfileFormFields.kt`), `IntensityLevel.shortLabelRes()` (`IntervalsPick.kt`, import `IntensityLevel` devenu inutile), `Attributions.MATERIAL_ICONS_LICENSE` (`MATERIAL_ICONS_URL` reste, il est affiché par « À propos »).
- **CA2** :
  - `ChoiceRow` supprimé ; `LabelColumn` (privé, partagé avec `CheckRow`) perd son paramètre `enabled`, qui ne servait qu'à `ChoiceRow` (rendu de `CheckRow` identique). Imports devenus inutiles retirés.
  - `SessionItemEntity.productSnapshot()` supprimé : les deux tests lisent `ProductSnapshot.fromJson(item.productSnapshotJson)`.
  - `object EngineInfo` supprimé, `ENGINE_VERSION` gardé ; `EngineInfoTest` renommé `EngineVersionTest` et lit `ENGINE_VERSION`.
  - `ProposalIssue.isPlainWaterAdvice` retiré du moteur et **déplacé dans le code de test** (même nom, même règle) : `engine/src/test/.../composition/PlainWaterAdviceTestSupport.kt` pour les tests du moteur, extension privée dans `FuelingPlainWaterAdviceTest` pour `:app`. Les tests du conseil « eau plate » sont tous conservés.
  - `PlanPreviews.preview` supprimé, ainsi que la classe `PlanPreview` qu'il était seul à construire (morte avec lui). L'écran utilise `fittingCount` (BUG-035), déjà testé.
  - `HomeWeekModel.firstRowOf` supprimé avec son test.
  - `FeedbackViewModel.currentForm` supprimé : les tests lisent `state.value.form` (le ViewModel expose `state`, pas `ui`). Là où personne n'était abonné à `state` (`stateIn(WhileSubscribed)`), un abonné est lancé (`viewModels.launchInBackground { first.state.collect {} }`) ; après un `setComment`, l'assertion devient une attente (`waitFor`), la mise à jour de `state` étant asynchrone.
  - Chaînes `upcoming_title` et `result_carbs` supprimées. Les deux tests du calcul cherchaient « Glucides » via `result_carbs` : ils visent maintenant `nutrient_name_carbs`, la chaîne réellement affichée par le badge du résultat (même texte).
- **CA3** : l'historique couvre bien HIS-1 CA2. `HistoryModel.recordOf` calcule le réalisé à partir des prises `TAKEN` (plus l'estimation de boisson), et c'est lui qu'affichent la fiche, la liste et le résumé de fin de séance ; `realizedTotals` n'avait aucun appelant hors tests. Supprimés : `SessionRepository.realizedTotals`, `SessionDao.observeTakenTotals`, `IntakeTotals`, `SessionRepository.addManualIntake`. Il ne reste qu'une source, `HistoryModel.recordOf` (testée par `HistoryModelTest`). La règle de la base (une prise sans élément est admise et conservée par `replacePlan`) ne change pas ; ses tests insèrent maintenant une telle prise directement par le DAO (`insertIntakes`).
- **CA4** : `createInMemory` vit dans `data/src/testFixtures/kotlin/app/fuel/data/db/InMemoryFuelDatabase.kt`, en extension `FuelDatabase.Companion.createInMemory(context)`, donc les appels restent `FuelDatabase.createInMemory(...)`. `testFixtures { enable = true }` et `testFixturesImplementation(room-runtime)` dans `data/build.gradle.kts`, `testImplementation(testFixtures(project(":data")))` dans `app/build.gradle.kts`. Pour pré-remplir exactement comme la vraie base, `FuelDatabase.seedCallback` passe de privé à public. Les 85 fichiers de test hors du paquet `app.fuel.data.db` reçoivent l'import `app.fuel.data.db.createInMemory` (seul changement dans ces fichiers).
- **CA5** : `compose-ui-tooling-preview` (aucun `@Preview`) et `androidx-test-espresso-core` (aucun import, déjà apporté par `compose-ui-test-junit4`) retirés de `app/build.gradle.kts` et de `gradle/libs.versions.toml` (avec la version `espresso`). `debugImplementation(compose.ui.tooling)` reste. Les tests instrumentés compilent (`:app:compileDebugAndroidTestKotlin`).
- **CA6** : rien touché dans la liste « à conserver ». Vérifié présent : convertisseurs `@TypeConverter`, `ProductType.FOOD` / `HOMEMADE_GEL`, `ProductAccent.LEGACY_NAMES`, `Units.METRIC`, `digestiveComfortLegacy`, `IntakeKind`, `FuelDimens.intakeActionMin`, `FuelMotion.STATE_CHANGE_MS`.

### Tests retirés ou modifiés (CA7)
- `SessionRepositoryTest` « realized totals sum only TAKEN intakes » : **retiré**. Il testait la requête `observeTakenTotals` supprimée ; la règle du réalisé est testée là où l'appli la calcule (`HistoryModelTest`).
- `SessionRepositoryTest` « replacePlan… » : la prise ajoutée à la main est insérée par le DAO ; le réalisé inchangé se vérifie en sommant les prises `TAKEN`.
- `SessionHistoryTest` (correction d'une prise manquée, « tout marquer Pris ») : mêmes valeurs attendues, lues en sommant les prises `TAKEN` (aide `taken(id)`).
- `IntakeStockTest` « a generic product and an intake without portions… » : prise sans élément insérée par le DAO.
- `PlanPreviewTest` « at most five icons, then plus N » : **retiré** (il testait `preview`, jamais appelé par l'écran). Le plafond de 5 icônes et le « +N » de l'écran sont couverts par « BUG-035 the row keeps plus N on the line… » (`fittingCount`).
- `PlanPreviewQaTest` : les trois tests de bornes 5 / 6 / 12 de `preview` sont **remplacés** par un seul, « every product is kept, in order, whatever the count », qui garde leur partie encore utile (`itemsOf` garde tous les produits, dans l'ordre). L'assertion `preview(items).hidden == 0` du test de regroupement est retirée (`items.size == 5` reste).
- `HomeWeekModelTest` « the first row of a day is the scroll target » : **retiré** avec `firstRowOf`, que l'écran n'utilise pas.
- `HomeUpcomingScreenTest` « without key a discreet line leads to the settings » : l'assertion d'absence de `upcoming_title` est retirée. Elle vérifiait l'absence d'une chaîne qu'aucun écran n'affiche.
- `SubScreenDismissKeyboardQaTest` : la « ligne de choix » testée est maintenant un `ChoiceGroup` du kit (sémantique radio identique) à la place de `ChoiceRow`. Le test garde son but : un appui sur un choix ne ferme pas le clavier.
- `EngineInfoTest` → `EngineVersionTest` (même assertion sur `ENGINE_VERSION`).
- Tests du ressenti (`FeedbackJQaTest`, `FeedbackJScreenTest`, `FeedbackScalesQaTest`, `HistoryQaTest`, `HistoryViewModelTest`) : `currentForm.value` → `state.value.form` (voir CA2).

### Libellés
Aucun texte visible modifié. Chaînes supprimées : `upcoming_title`, `result_carbs`, qu'aucun écran n'affichait.

### Comment tester
- `./gradlew :data:testDebugUnitTest :engine:test` puis `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.history.*" --tests "app.fuel.feature.home.PlanPreview*" --tests "app.fuel.feature.home.HomeWeekModelTest" --tests "app.fuel.feature.session.Calculating*" --tests "app.fuel.ui.components.SubScreenDismissKeyboardQaTest" --tests "app.fuel.feature.fueling.FuelingPlainWaterAdviceTest"`.
- Vérifier qu'aucun symbole supprimé ne reste : `grep -rn "realizedTotals\|IntakeTotals\|addManualIntake\|EngineInfo\b\|ChoiceRow\|SectionTitle\|currentForm\|firstRowOf" --include=*.kt .` (seuls des commentaires de test citant le ticket 089).
- Sur le téléphone, aucun changement attendu. Contrôle rapide : profil (cases « Autres sports »), historique (fiche, ressenti), résultat d'un calcul.

### Hypothèses
- `FuelDatabase.seedCallback` devient public : c'est le prix d'une base de test pré-remplie exactement comme la vraie, sans dupliquer le pré-remplissage. Autre solution possible : dupliquer les deux lignes dans les `testFixtures`.
- Les commentaires du modèle qui parlent d'une « prise ajoutée à la main » (`ScheduledIntakeEntity`, `SessionDao.replacePlan`, `SessionRepository.replacePlan`) sont conservés : la base admet toujours ces lignes (anciens exports), seule la fonction d'ajout disparaît.
- Fichiers partagés avec la vague : dans `SessionRepository` / `SessionDao`, seules les fonctions de ce ticket sont touchées (rien autour de `SQLiteConstraintException`) ; `ProfileFormFields.kt` (086) : seuls `SectionTitle`, `ChoiceRow` et `LabelColumn` sont touchés, pas la partie sudation.

### Build
`./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : vert. `:app:compileDebugAndroidTestKotlin` : vert.

## Revue + QA (02/12/2026)

**Verdict : vert, prêt à fusionner** (une petite correction faite en QA). Détail des cas : `docs/tests.md` §81.

### Revue
- Chaque suppression revérifiée par grep sur tout le dépôt (Kotlin, XML, Gradle, ProGuard) : aucun usage restant hors commentaires du ticket. Pas de réflexion ni de code généré concerné (`IntakeTotals` n'était que le résultat de la requête supprimée avec lui ; rien de `@Serializable`). Liste « à conserver » (CA6) : aucun de ces fichiers touché.
- Aucun affichage modifié : « Glucides » du résultat vient de `nutrient_name_carbs` (même texte), `result_carbs` et `upcoming_title` n'étaient lues par aucun écran ; `CheckRow` rendu à l'identique (sans `enabled`, couleurs opaques, alpha 1 avant comme après).
- Tests retirés ou fusionnés : justifications exactes. Plafond de 5 pastilles et « +N » couverts par `fittingCount` (`PlanPreviewTest`, BUG-035) et à l'écran (`PlanProductsSettingTest`) ; conversion des produits toujours testée ; réalisé testé par `HistoryModelTest`.
- Prédicat `isPlainWaterAdvice` dupliqué dans deux sources de test (`:engine` et `:app`) : acceptable, l'appli traduit chaque variante par un `when` exhaustif ; une 4ᵉ variante obligerait seulement à mettre à jour ces deux aides.
- **Corrigé en QA** : `FuelDatabase.seedCallback` repassé de `public` à `internal`. Les `testFixtures` de `:data` sont compilées avec le module principal et voient l'`internal` ; `:app` n'en a pas besoin (il appelle `createInMemory`). KDoc mis à jour.

### QA
- Ajouté : `RealizedSingleSourceQaTest` (`:app`) — seules les prises « Pris » comptent quels que soient les autres statuts (en attente, déclenchée, sautée, manquée), séance terminée, interrompue, en cours ou en pause ; une prise « Pris » sans élément du plan compte ; rien de pris → zéro. Le test supprimé côté `:data` couvrait en partie ces cas.
- Suite complète verte : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug :app:compileDebugAndroidTestKotlin` (app 1875 tests, 0 échec, 146 ignorés = captures ; data 163 ; engine 439 ; network 82).
- Aucun bug ouvert.

### À vérifier sur le S25
Aucun changement attendu. Contrôle rapide : profil (cases « Autres sports »), historique (fiche, ressenti), résultat d'un calcul (« Glucides »).
