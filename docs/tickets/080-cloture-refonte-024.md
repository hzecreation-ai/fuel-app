# Ticket 080 — Clôture de la refonte 024 : nettoyage, contrôle d'ensemble, documentation

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue (développeur, 02/12/2026), PR #113 — clôture du 024 et dégel du backlog à prononcer par le porteur après le parcours sur le S25
- **Taille** : S
- **Dépendances** : 056 à 079
- **Réf.** : ticket 024 (critères d'acceptation) ; ADR 009 (J1, J5) ; ENF-10, ENF-11, ENF-12
- **Parallélisme** : aucun (dernier ticket du 024).

## Objectif
Finir proprement : plus de reste de l'ancien thème, garde-fou sans exception, captures complètes, documentation à jour, puis clôture du 024 et dégel du backlog.

## Périmètre
- `FuelPalette` : renommage ou retrait des champs hérités (`surface` → `surfaceContainer`, `outline` → `outlineVariant`, `belowTarget` → `below`, `skeleton`…), une fois qu'aucun écran ne les lit sous l'ancien nom.
- Relevé des composants Material appelés directement dans `feature/` (`Card`, `Button`, `OutlinedTextField`, `FilterChip`…) : chaque reste est soit remplacé par le kit, soit justifié ici.
- Garde-fou 061 : liste d'exceptions **vide**.
- Revue d'originalité (ENF-12) : rien de Bike Fuel, ni des couleurs, logos ou mises en page reconnaissables de Strava ou Garmin Connect ; conclusions notées ici.
- Documentation : `docs/architecture.md` §4 et §7 (thème, kit, barre flottante), `docs/design/principes.md` (renvoi vers les spécifications de J), `docs/tests.md` (tests retirés ou adaptés pendant le 024, avec la raison).
- Captures finales `docs/captures/024-*.png` de tous les écrans, clair et sombre (critère du 024).

## Critères d'acceptation
- [ ] CA1 : garde-fou 061 vert sans aucune exception.
- [ ] CA2 : plus aucun champ hérité dans `FuelPalette` ; `ThemeContrastTest` vert.
- [ ] CA3 : suite complète verte (`spotlessCheck lint test assembleDebug`), aucune régression des tests UI existants (critère du 024).
- [ ] CA4 : captures `docs/captures/024-*.png` de tous les écrans modifiés, en clair et en sombre.
- [ ] CA5 : revue d'originalité faite et notée.

## Captures et validation du porteur
Parcours complet sur le S25 (premier lancement, séance, ravito, horaires, séance en cours, ressenti, historique, produits, réglages), en clair et en sombre. Le porteur prononce la clôture du 024 et le dégel du backlog.

## Ajouts du chef de projet (02/12/2026)
Défauts mis de côté pendant le chantier, traités ici : BUG-109, BUG-146, BUG-147, BUG-152, BUG-157 ; chaînes inutilisées (lint `UnusedResources`) ; `DisclaimerText` dans « À propos » ; §65.1 de `docs/tests.md` et « Écart relevé » de BUG-112 devenus faux ; ordre des sections de `docs/tests.md`.

## Réalisation (développeur, 02/12/2026)

### Critères
- **CA1** : garde-fou 061 déjà sans exception (`VisualTokensGuardTest.exceptions` et `HardcodedColorsGuardTest.allowed` vides) ; vert.
- **CA2** : `FuelPalette` sans champ hérité : `surface` → `surfaceContainer`, `outline` → `outlineVariant`, `belowTarget` → `below`, `belowTargetContainer` → `belowContainer`, `skeleton` retiré (mêmes valeurs que `surfaceContainerHigh`, qui le remplace). Tous les lecteurs (40 fichiers, kit, écrans, tests) renommés ; valeurs inchangées ; `ThemeContrastTest` et `ThemeValuesTest` verts (libellés mis à jour).
- **CA3** : suite complète verte (voir « Comment tester »).
- **CA4** : `docs/captures/024-*.png` (64 fichiers, clair et sombre ; dossier ignoré par git) : accueil (liste, calendrier, détail Intervals.icu), nouvelle séance, modifier la séance, choisir une séance Intervals.icu, erreur de clé (BUG-146), résultat, détail du calcul, ravito, horaires, séance en cours, annuler la séance, ressenti, historique, fiche, produits (liste, choix du type, éditeur), réglages (menu, profil, Intervals.icu, rappels, montre), mes données, boîte d'import (100 et 200 %), à propos, méthode, premier lancement (3 étapes). Rendues par les tests de capture existants (`ThemeColorsCaptureTest` pour le parcours complet, captures des tickets 065 à 082) sur le code de cette branche.
- **CA5** : revue d'originalité ci-dessous.

### Relevé des composants Material dans `feature/`
Remplacés par le kit :
- `TextButton` des boîtes de dialogue (ravito, fiche, replanifier, modifier la séance, météo, horaires, produits, mes données, Intervals.icu…) → `DialogButtons` (BUG-152) ; `TextButton` de la liste des modèles (ravito) → `FuelButton` `Text`.
- `OutlinedTextField` du nom de modèle (ravito) → `FuelTextField`.
- `Card` / `CardDefaults` : `MessageCard` (`ResultScreens.kt`) n'était plus appelé nulle part : supprimé.

Gardés, avec leur raison :
- `AlertDialog`, `DatePickerDialog` + `DatePicker` (replanifier) : conteneurs de boîte et calendrier système ; le kit ne fournit que leurs boutons (`DialogButtons`). Le calendrier de la replanification reste celui de Material (le `MonthCalendar` du kit n'a pas de bornes de dates sélectionnables).
- `IconButton` (« ⋮ » du bloc héros, actualiser, tuiles), `DropdownMenu` / `DropdownMenuItem` (menu « ⋮ »), `IconToggleButton` (favori d'un produit), `PullToRefreshBox` (accueil), `Slider` (intensité ressentie), `LinearProgressIndicator` (export / import), `SnackbarHost` : pas d'équivalent dans le kit J (§2), rendus avec les couleurs du thème.
- `Surface` (blocs du ressenti, de l'historique, des données, fond du premier lancement, Intervals.icu) : simple fond tonal de la palette, sans style Material propre.
- `Checkbox` / `RadioButton` (`ProfileFormFields.kt`, `CheckRow` / `ChoiceRow`) : `CheckRow` sert au consentement santé, au profil et au rappel de stock (le kit n'a pas de case à cocher) ; `ChoiceRow` n'est plus appelé que par `SubScreenDismissKeyboardQaTest` (dette : à retirer avec ce cas de test quand le kit aura un choix multiple, déjà noté au §65.1 pour les symptômes).
- Séance en cours (`LiveSessionScreen.kt`) : `Scaffold`, `Button`, `OutlinedButton`, `TextButton` du bandeau « Vérifier », `CircularProgressIndicator` du maintien « Terminer » : palette fixe de la séance (`LiveSessionPalette`), hauteurs dédiées (`intakeAction`, prise due), retour haptique ; validés aux 067 / 068 et BUG-113, testés par leurs libellés.
- Boîte « Quitter avec des modifications » du profil (`SettingsScreens.kt`) : trois boutons texte du kit déjà en colonne (aucun recouvrement possible) ; non passée à `DialogButtons`, qui ne pose que deux boutons ; fichier du ticket 081 en cours.

### Revue d'originalité (ENF-12)
- **Bike Fuel** : aucun nom, texte, icône ni mise en page repris ; nom de l'appli encore provisoire (D4, ticket 021). Les écrans sont ceux de nos spécifications J (`024-j-specs.md`), pas des copies.
- **Strava** : pas d'orange (`#FC4C02` ni approchant) ; l'accent est un citron `#C8F03C` sur charbon, l'ambre est réservé au ravito ; ni logo, ni flux d'activités, ni cartes d'activité à la Strava.
- **Garmin Connect** : pas de bleu Garmin ni de tableau de bord à tuiles sombres façon Connect ; l'accueil est un titre en phrase + bloc héros + liste / calendrier.
- **Pictogrammes** : dessins originaux du kit (trait de 2 dp) ou Material Symbols (Apache 2.0, crédités dans « À propos ») ; les doublons repris de Material Icons dans le kit ont été supprimés (BUG-109). Le seul logo tiers est la marque Intervals.icu, sur ce qui vient de ce service (attribution, comme sur les autres applis partenaires).
- **Police** : Google Sans Flex, OFL 1.1, licence reproduite dans « À propos ».
Conclusion : rien de reconnaissable de Bike Fuel, Strava ou Garmin Connect.

### Défauts traités (détail dans chaque fiche)
- **BUG-109** : pictogrammes en double supprimés (`ic_choice_check`, `ic_gauge_*`, `ic_field_error`) au profit des `ic_kit_*` ; une seule opacité « désactivé », `DISABLED_CONTENT_ALPHA`.
- **BUG-146** : paramètre `actionIcon` de `ErrorBanner` ; « Vérifier la clé » porte l'engrenage des réglages.
- **BUG-147** : `IntervalsCaptureTest` réparé (looper pompé dans l'attente), les 3 captures 018 se régénèrent.
- **BUG-152** : `DialogButtons` dans le kit, appliqué à toutes les boîtes à deux boutons ; test `@Ignore` de la QA du 079 réactivé ; nouvelle variante `FuelButtonVariant.DangerText` (action destructrice en corail sans contour, jamais citron).
- **BUG-157** : `ProgressState.NOT_PLANNED`, ligne « Pas prévu » sans barre ni état.
- **Chaînes inutilisées** : 46 chaînes retirées (relevé `lintDebug`, aucune lue par le code ni par les tests) : `home_live_*`, `home_planned_title`, `home_plan_ready`, `home_plan_none`, `home_template_item`, `home_template_new_session`, anciennes chaînes de la liste et de la fiche (`history_empty*`, `history_item_carbs`, `record_*` du tableau prévu / réalisé…), `live_carbs` / `live_water` / `live_sodium`, `result_*` de l'ancien résultat, `result_from_intervals`, `result_edit_parameters`, `detail_hydration`, `session_delete_for`. Plus aucun `UnusedResources`.
- **`DisclaimerText`** (−12 dp sous le dernier paragraphe, signalé au 077) : vérifié dans « À propos » : le bloc suivant est un `SectionHeader` qui porte son propre écart de section, comme après chaque autre section de l'écran (aucune ne finit par une marge) : rien à corriger.
- **Docs devenues fausses** : `docs/tests.md` §65.1 (boîte des horaires « Quitter » en `Danger`, corrigé au 070) barré et annoté ; « Écart relevé » de BUG-112 barré et annoté ; §75 replacé avant §76 en fin de fichier.
- **Outillage** : `ThemeColorsCaptureTest` (captures du parcours complet) cassé depuis le 082 (deux « Démarrer » et format sans argument) : réparé, sans toucher aux assertions.

### Tests retirés ou adaptés pendant le 024 (pour `docs/tests.md`, section à créer par la QA)
- **062** : retirés `HomeAddButtonTest`, `HomeAddButtonVisibilityTest`, `HomeAddButtonVisibilityQaTest`, `HomeAddMenuCaptureTest`, `HomeAddButtonVisibilityCaptureTest`, audit du menu « Ajouter » (fonction remplacée par le « + » de la barre, décision du porteur Q10) ; boîte BUG-029 au changement d'onglet retirée (inatteignable) ; ≈ 25 tests adaptés (ouverture par le « + »).
- **063** : `home_title` remplacé par l'étiquette `HomeTestTags.HEADLINE` ; libellés de la carte de séance renommés, tests adaptés.
- **064** : retirés `CardButtonLayoutTest`, `PlannedStepButtonsTest`, `PlannedStepButtonsWrapQaTest`, `HomePlannedCardTest`, `HomePlannedCardQaTest` (composants supprimés ; comportements couverts par `PlannedSessionStepsTest`, `PlanPreviewTest`, `HomeWeekListTest`…).
- **072 / 075** (BUG-112) : tests qui quittaient un écran avec saisie passent par « Quitter » ; `CalculatingScreenTest` / `CalculatingQaTest` adaptés (calcul annulé puis boîte).
- **BUG-158** : test « shows a ghost line » remplacé (comportement retiré par le porteur).
- **080** : aucun test retiré. Adaptés : `LiveSessionModelTest` (« a zero rate is always OK » → « not planned », BUG-157), `ThemeValuesTest` / `ThemeContrastTest` (noms des rôles) ; réactivé : `SettingsDataTextJQaTest.dialog buttons never overlap at 200 percent` ; réparés : `IntervalsCaptureTest`, `ThemeColorsCaptureTest`.

### Fichiers hors du périmètre strict (signalés)
- Accueil (zone du ticket 081 en parallèle) : `UpcomingSection.kt` (BUG-146, bandeau d'erreur), `UpcomingTiles.kt`, `HomeSessionsSection.kt`, `IntervalsWorkoutDetail.kt` (renommage d'un champ de palette, une ligne chacun). `SettingsScreens.kt`, le DataStore et le bloc héros ne sont pas touchés. Conflits attendus avec le 081 : aucun ou triviaux (lignes isolées).
- `LiveSessionModel.kt` (modèle pur) : demandé par BUG-157.
- `ProfileFormFields.kt` (077) : constante d'opacité commune (BUG-109).

### Libellés
Aucun libellé cherché par les tests renommé. Nouveau : `live_not_planned` « Pas prévu » (`strings_closure.xml`).

### Comment tester
- `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug`.
- Ciblés : `--tests "app.fuel.ui.components.ClosureKitTest" --tests "app.fuel.feature.live.*" --tests "app.fuel.feature.settings.SettingsDataTextJQaTest" --tests "app.fuel.ui.theme.*"`.
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu> ./gradlew :app:testDebugUnitTest --tests "*Capture*"`.
- Sur le S25 : toutes les boîtes (supprimer un produit, une séance, importer, quitter sans enregistrer) en police 200 % : boutons empilés lisibles, action destructrice en corail ; Intervals.icu avec une clé refusée : « Vérifier la clé » avec l'engrenage ; séance courte (≤ 30 min) démarrée : « Glucides · Pas prévu » sans barre ; puis le parcours complet de la section « Captures et validation du porteur ».

### Hypothèses
- Dans les boîtes, toutes les actions deviennent des boutons texte (même « Valider » des horaires et « Recalculer », auparavant pleins) : une seule règle pour toutes les boîtes, demandée par le chef de projet. Les suppressions, remplacements et déconnexion sont en corail (`destructive`), les autres en encre d'accent.
- Le « Pas prévu » s'applique aussi avant le départ (cible de la séance) au lieu de « 0 g/h ».

## Revue + QA (02/12/2026)
Une seule passe (revue de code et QA), tête `263049f`, détail dans `docs/tests.md` §78.

**Verdict : favorable** (aucun défaut bloquant ; BUG-163 mineur, décision du PO, peut suivre après la fusion).

- **CA1** OK (garde-fous sans exception). **CA2** OK : renommages vérifiés bloc par bloc sur tout le diff, aucune couleur changée, `ThemeContrastTest` et `ThemeValuesTest` verts. **CA3** OK : suite complète verte (voir ci-dessous). **CA4** : 64 captures `024-*.png` présentes (clair et sombre) ; la capture « import 200 % » ne montre pas la boîte à 200 % (densité forcée), voir §78 « Remarques ». **CA5** OK (revue d'originalité notée, rien à redire).
- **BUG-152 / `DialogButtons`** : chaque boîte garde son action, ses textes et ses confirmations (ENF-4, BUG-112, suppressions) ; nouveau test `DialogButtonsAllDialogsQaTest` : les 25 paires réelles de l'appli à 200 % dans un vrai `AlertDialog`, clair et sombre, sans chevauchement, ≥ 48 dp, dans la boîte, aucun libellé coupé ; destructives en corail, autres en encre d'accent (pixels).
- **Hypothèse 1** (toutes les actions de boîte en boutons texte) : juste (règle Material 3 des boîtes, cohérente avec BUG-112). Écart avec la phrase « remplacements en corail » : « Annuler la séance » et les recalculs d'horaires restent en encre d'accent → **BUG-163** (mineur, PO).
- **Hypothèse 2 / BUG-157** (« Pas prévu » aussi avant le départ) : juste et conforme à « prescrire, pas contrôler ».
- **BUG-146, BUG-147, BUG-109** : vérifiés (captures 018 régénérées avec `FUEL_CAPTURES_DIR`).
- **46 chaînes** : aucune encore lue (recherche mot entier dans `app`, `data`, `engine`, compilation).
- **081 en parallèle** : fichiers communs `HomeSessionsSection.kt` et `UpcomingTiles.kt`, blocs disjoints ; le 081 ne lit aucun ancien nom de palette ni chaîne retirée : fusion attendue sans conflit, dans un ordre ou l'autre (recompiler après la seconde fusion).
- **Corrigé en QA** : imports devenus inutiles dans 9 fichiers (`TextButton`, `heightIn`, `FuelButton*`, `Card`, `CardDefaults`) ; `architecture.md` §7 précise l'exception de la boîte du profil.
- **Reste sur le S25** : boîtes en police 200 % (dont le calendrier de replanification), « Pas prévu » sur une séance courte, « Vérifier la clé », parcours complet clair / sombre, puis clôture du 024 par le porteur.
