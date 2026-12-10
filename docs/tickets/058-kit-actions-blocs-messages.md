# Ticket 058 — Kit J (1/3) : boutons, paire d'actions, blocs connectés, messages (P3)

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : revue + QA favorable (01/12/2026), en attente de la décision de PR et des retours du porteur sur le catalogue
- **Taille** : M
- **Dépendances** : 056, 057
- **Réf.** : ticket 024 ; ADR 009 (R2, J3) ; `docs/design/024-j-specs.md` §2 (règle commune « 200 % »), lignes `FuelButton`, `ActionPair`, `SegmentedGroup`, `SectionHeader`, `InfoBlock`, `StatusPill`, `EmptyState` / `ErrorBanner` / `LoadingBlock` ; §1.6, §1.7
- **Parallélisme** : en même temps que 059, 060, 061 et 062 (nouveaux fichiers dans `ui/components`, aucun écran touché).

## Objectif
Créer les composants de structure et d'action communs à presque tous les écrans de J. Aucun écran ne les adopte encore : rendu de l'appli inchangé.

## Périmètre (nouveaux fichiers dans `ui/components/`, plus `SectionHeader.kt`)
- `FuelButton` : variantes `Primary`, `Tonal`, `Outline`, `Danger`, `Ravito`, `Text` ; hauteurs 48 / 56 / 68 ; icône et 2e ligne facultatives ; états appuyé (coins 10 → 16), désactivé, chargement (largeur conservée).
- `ActionPair` : secondaire tonal ≈ 1/3, principal ≈ 2/3, écart 4 ; principal `Primary`, `Ravito` ou `Danger` ; sans secondaire → pilule entière ; empilement vertical si un libellé dépasse 2 lignes.
- `FloatingBottomAction` : conteneur de l'action du bas d'un écran de détail (`FuelButton` géant ou `ActionPair`), au-dessus de l'encart système et du clavier, avec le dégradé de 32 dp et l'élévation du §1.6.
- `SegmentedGroup` / `SegmentedItem` : positions `First`, `Middle`, `Last`, `Single` ; variante héros (coins 36 / 10, dégradé en sombre) ; ligne cliquable, sélectionnée, désactivée ; pied d'action tonal ; élément de fin qui passe sous le titre faute de place.
- `SectionHeader` : style J + lien facultatif à droite (cible 48) ; garde la sémantique « titre ».
- `InfoBlock` : `Info`, `Warning`, `Safety`. `StatusPill` : `Ready`/`InTarget`, `Below`, `Above`, `ToCompose`, `NotStarted`, `Done`, `Neutral` (icône + mot, jamais tronquée).
- `EmptyState`, `ErrorBanner` (avec « Réessayer » facultatif), `LoadingBlock` (blocs fantômes).
- Icônes au trait 2 dp nécessaires à ces composants (`res/drawable/ic_*.xml`, dessins originaux).
- Test de capture « catalogue » (`KitCaptureTest`, ignoré sans `FUEL_CAPTURES_DIR`).

## Hors périmètre
Formes de nutriment et jauges (059), choix, compteur, champs, semaine (060), barre de navigation (062), adoption dans les écrans (063 et suivants).

## Critères d'acceptation
- [ ] CA1 : chaque composant est paramétré par son sens (variante, état, position), jamais par une couleur ; aucune couleur, taille de texte ni valeur système en dur (jetons 056 / 057).
- [ ] CA2 : toute cible fait ≥ 48 dp ; les boutons exposent le rôle « bouton », leur libellé et l'état désactivé ; une `StatusPill` est lue par son mot (tests Compose).
- [ ] CA3 : à 200 % de police sur 360 dp de large : aucun libellé de bouton ni de pastille tronqué ou en ellipse ; `ActionPair` passe en colonne, principal en bas (tests Compose avec `fontScale = 2`).
- [ ] CA4 : bouton en chargement : même largeur, non cliquable, indicateur annoncé.
- [ ] CA5 : `FloatingBottomAction` ne masque jamais le dernier élément du contenu ni le champ actif au-dessus du clavier (test Compose avec contenu défilant).
- [ ] CA6 : animations d'appui en 150 ms et désactivées si « Supprimer les animations » est actif (test ou vérification documentée de l'échelle d'animation système).
- [ ] CA7 : `SectionHeader` existant : « À propos » et « Comment c'est calculé » s'affichent toujours, tests existants verts.
- [ ] CA8 : catalogue de captures produit en clair et en sombre, à 100 % et à 200 % → `docs/captures/058-kit-*.png`.

## Tests existants impactés
Aucun attendu (composants nouveaux ; `SectionHeader` garde sa signature).

## Captures et validation du porteur
Le catalogue (`docs/captures/058-kit-*.png`) est montré au porteur avec ceux de 059 et 060 : c'est la première vue « en vrai » des composants de J. Ses retours sont notés ici et corrigés avant l'adoption dans les écrans. Pas d'installation sur le S25 nécessaire (aucun écran modifié).

## Réalisation (développeur, 01/12/2026)

### Code (nouveaux fichiers dans `app/src/main/kotlin/app/fuel/ui/components/`, sauf `SectionHeader.kt` modifié)
- `FuelButton.kt` : `FuelButton` (variantes `Primary`, `Tonal`, `Outline`, `Danger`, `Ravito`, `Text` ; tailles `Medium` 48, `Large` 56, `Giant` 68 ; icône et 2e ligne facultatives ; désactivé à 38 % sans citron ; chargement : libellé gardé mais invisible, donc largeur conservée, indicateur par-dessus, bouton non cliquable, état « Chargement en cours »). Coins extérieurs = demi-hauteur nominale ; coins intérieurs 10 → 16 dp à l'appui (`animateDpAsState`). Règles pures dans `ButtonShapes`.
- `ActionPair.kt` : `ActionPair` (principal `Primary` / `Ravito` / `Danger`, secondaire `Tonal` ou `Danger` pour « Supprimer » + « Recalculer » des §3.3 et §3.13 ; poids 1 / 2, écart 4 ; sans secondaire : pilule entière ; `placement = HeroBase` : coins du haut intérieurs). Bascule en colonne (principal en bas, pleine largeur, ≥ 56 dp) si un libellé dépasse 2 lignes **ou si un de ses mots ne tient pas sur une ligne** (mesure par `TextMeasurer` ; règles pures dans `ActionPairLayout`).
- `FloatingBottomAction.kt` : `FloatingBottomAction(action, modifier) { contentPadding -> … }`. La zone du contenu s'arrête au-dessus de l'action (posée au-dessus de l'encart système et du clavier par `windowInsetsPadding(navigationBars ∪ ime)`) ; dégradé de 32 dp transparent → fond sur le bas du contenu, et marge de fin de 32 dp fournie au contenu ; boutons de l'action à l'élévation 6 dp (`LocalFloatingAction`). Clavier ouvert : pas de dégradé (le champ actif n'est jamais voilé).
- `SegmentedGroup.kt` : `SegmentedGroup`, `SegmentedItem` (positions `First`/`Middle`/`Last`/`Single`, `SegmentPosition.of(index, count)` ; héros coins 36 / 10 ; cliquable = rôle bouton ; sélectionnée = conteneur tonal + `selected` ; désactivée à 38 %), `SegmentedFooterAction` (pied tonal). Ligne maison (`Layout` à 3 emplacements) : l'élément de fin passe sous le titre s'il reste moins de 96 dp au texte. Ombre 1 dp en clair, aucune en sombre.
- `SectionHeader.kt` : signature `SectionHeader(@StringRes title, modifier)` gardée (« À propos », « Comment c'est calculé ») ; nouvelle surcharge `SectionHeader(title: String, …, actionLabel, actionDescription, onAction)` : lien à droite (cible 48 dp, `accentText`, 600), qui passe sous le titre faute de place (`FlowRow`). Sémantique « titre » gardée. Marges passées aux jetons (24 / 8 dp, inchangées).
- `InfoBlock.kt` (`Info`, `Warning`, `Safety` ; lien de suite en ligne connectée avec chevron), `StatusPill.kt` (`StatusPillState` : `Ready`, `InTarget`, `Below`, `Above`, `ToCompose`, `NotStarted`, `Done`, `Neutral` ; icône 16 + mot, 28 dp, coins 14 dp, passe sur 2 lignes), `StateMessages.kt` (`EmptyState`, `ErrorBanner` avec « Réessayer » facultatif, `LoadingBlock` en lignes fantômes annoncées « Chargement en cours »), `KitInternals.kt` (opacités Material 38 % / 12 %, écarts de la grille, `isDark()`, lecture de l'échelle d'animation du système).
- Ressources : `res/values/strings_kit.xml` (« Chargement en cours », « Réessayer ») ; 13 pictogrammes originaux au trait de 2 dp, blancs et teintables : `ic_kit_check`, `ic_kit_arrow_up`, `ic_kit_arrow_down`, `ic_kit_add_circle`, `ic_kit_hourglass`, `ic_kit_flag`, `ic_kit_dot`, `ic_kit_info`, `ic_kit_warning`, `ic_kit_safety`, `ic_kit_error`, `ic_kit_chevron_right`, `ic_kit_retry`.
- Aucune couleur, taille de texte ni valeur système en dur : palette (`LocalFuelPalette`), `MaterialTheme.typography`, `FuelDimens`, `FuelShapes`, `FuelMotion`. Aucun écran, ViewModel, moteur ni thème modifié ; aucune dépendance ajoutée.

### Tests (`app/src/test/kotlin/app/fuel/ui/components/`)
- `KitRulesTest` (JVM, 18) : rayons et tailles, animation d'appui (150 ms, immédiate à l'échelle 0), empilement et coins de la paire, positions et coins des groupes, place minimale du texte, contrastes AA de chaque variante de bouton, pastille et bloc en clair et en sombre, pas de citron désactivé, ambre réservé au ravito (CA1, CA6).
- `KitComposeTest` (Robolectric, 13) : toute cible du catalogue ≥ 48 dp en clair et en sombre ; rôle bouton, libellé, état désactivé ; chargement (même largeur, non cliquable, état et indicateur annoncés) ; paire 1/3 – 2/3, écart 4, 68 dp ; pastille lue par son mot, non cliquable ; lecture de `ANIMATOR_DURATION_SCALE` = 0 ; titres « titre » de `SectionHeader` ; lignes connectées (CA2, CA4, CA6, CA7).
- `KitFontScaleTest` (Robolectric natif, 360 dp, police 200 %, 4) : aucun texte du catalogue tronqué, en ellipse, débordant ou coupé dans un mot (clair et sombre) ; paire en colonne, principal en bas ; élément de fin sous le titre (CA3).
- `FloatingBottomActionTest` (4) : dernier élément d'une `LazyColumn` et d'une colonne défilante au-dessus du dégradé ; champ amené à l'écran au-dessus de l'action, clavier fermé ou ouvert (CA5).
- `KitCaptureTest` : captures, ignoré sans `FUEL_CAPTURES_DIR`. `KitCatalog` et `KitTestHost` : catalogue et aide d'affichage partagés.
- Tests existants de `SectionHeader` (« À propos », méthode) verts sans modification (CA7).
- Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` verte ; 1 143 tests `:app`, 0 échec (65 ignorés : captures sans `FUEL_CAPTURES_DIR`). Aucune remarque de lint sur le kit.

### Captures (dossier `docs/captures/`, ignoré par git)
`058-kit-{actions,blocs,messages}-{clair,sombre,clair-200,sombre-200}.png` (360 dp de large, recadrées à la hauteur du catalogue).
Commande : `FUEL_CAPTURES_DIR=<chemin absolu>/docs/captures ./gradlew :app:testDebugUnitTest --tests "*KitCaptureTest"` (chemin absolu : un chemin relatif part du dossier `app/`).

### Constats et hypothèses
- **CA6** : Compose applique déjà l'échelle d'animation du système à ses durées ; le kit lit en plus `ANIMATOR_DURATION_SCALE` et passe à une animation immédiate (`snap`) à l'échelle 0, sans multiplier l'échelle une seconde fois (vérifié par `KitRulesTest` et `KitComposeTest`).
- **Libellés de la paire** : principal en `titleMedium` (18 sp), secondaire en `titleSmall` (16 sp), marge intérieure 8 dp. Avec `titleLarge` ou 12 dp de marge, « Supprimer » ou « Voir le plan » ne tiennent pas dans le tiers à 100 % et la paire s'empilerait déjà. Un `FuelButton` géant seul garde `titleLarge` (§1.3).
- **Dégradé du bloc héros** (`#1F252A` → `#15191D`, §1.6) : pas de jeton ; approché par `surfaceContainerHigh` → `surfaceContainer`. Un jeton dédié serait à ajouter au thème (hors périmètre).
- **Contour** de `Outline` / `Danger` : 2 dp (épaisseur du trait du §1.5), comme les planches.
- **`EmptyState`** : forme tonale de 116 dp aux coins du bloc héros en attendant les formes de nutriment (059), branchables par le paramètre `illustration`.
- **Pastille `Done`** : drapeau d'arrivée ; **`Neutral`** : point. Couleurs : `ToCompose` et `NotStarted` en ambre (`tertiaryContainer` / `onTertiaryContainer`), `Above` en `errorContainer` / `onErrorContainer`.
- **Champ actif, clavier fermé** : un champ amené à l'écran peut finir dans les 32 dp du dégradé (jamais sous le bouton). Clavier ouvert, le dégradé disparaît.
- **Captures** : sous Robolectric, l'indicateur du bouton en chargement est figé au début de son animation (petit trait « , ») ; sur appareil, c'est l'anneau qui tourne.
- **Données** : entre un nombre et son unité, les écrans doivent mettre une espace insécable (§1.3) ; sinon « 3 h 00 » peut se couper entre « h » et « 00 » à 200 % (aucun mot coupé, mais un nombre séparé). Le catalogue les utilise.

### Comment tester
1. `./gradlew :app:testDebugUnitTest --tests "app.fuel.ui.components.*"`.
2. Captures : commande ci-dessus, puis ouvrir `docs/captures/058-kit-*.png` (clair, sombre, 200 %).
3. Rendu de l'appli inchangé : aucun écran n'utilise encore le kit (hors `SectionHeader`, au rendu identique).

## Revue + QA (01/12/2026)

**Verdict : favorable à la fusion.** Les 8 critères d'acceptation sont vérifiés ; deux défauts mineurs en fiche, aucun bloquant. Détail des cas : `docs/tests.md` §53.

### Revue
- **Specs §1 / §2, ADR 009** : composants paramétrés par le sens (R2), jetons partout (R1 : aucune couleur, taille de texte ni valeur système en dur ; seules `Color.Transparent` et les opacités Material 38 / 12 % nommées), règles pures testées en JVM (R3). Pas de `ViewModel`, pas de texte en dur hors catalogue de test (R4, R5).
- **Hypothèses de la fiche, acceptées** :
  - libellés de la paire en `titleMedium` / `titleSmall` avec 8 dp de marge : justifié par la largeur du tiers ; le bouton géant seul garde `titleLarge` ;
  - règle d'empilement « > 2 lignes **ou** mot plus large que la place » : plus stricte que la spec, cohérente avec « aucun mot coupé ». La 2ᵉ ligne d'un bouton n'est pas comptée : à 200 %, « Voir le / plan / 6 prises » tient sur 3 lignes dans le tiers sans empiler (capture `058-kit-actions-clair-200.png`) ; conforme à la spec, à montrer au porteur ;
  - `Danger` en second (« Supprimer » + « Recalculer ») : conforme aux §3.3 et §3.13 ;
  - dégradé du héros approché par `surfaceContainerHigh` → `surface` (#1E2329 → #181C20 au lieu de #1F252A → #15191D) : écart à peine visible, jeton à ajouter si le porteur le demande ;
  - contours `Outline` / `Danger` à 2 dp, état vide provisoire (forme tonale 116 dp, remplaçable par `illustration` au 059) : OK ;
  - action du bas : la zone du contenu s'arrête au-dessus de l'action (le contenu ne passe pas *sous* le bouton, seulement sous le dégradé), dégradé retiré clavier ouvert : plus sûr que la spec pour CA5, accepté ;
  - animations : Compose applique déjà l'échelle système ; le `snap` à l'échelle 0 est redondant mais sans effet de bord.
- **Doublons avec 059 / 060** : pas de collision de noms Kotlin (vérifié sur les trois branches). `SegmentedItem(selected = true)` et `ChoiceGroup` (060) ne font pas le même travail (ligne de liste vs choix unique à sémantique radio) : pas de doublon de composant, mais un écran de choix vertical devra passer par `ChoiceGroup` (ou ajouter la sémantique `selectable`), pas par `SegmentedItem`. Pictogrammes (coche, flèches, erreur) et opacité 38 % en double → **BUG-109**.
- **Garde-fou 061** : fusion d'essai avec `develop` sans commit, compile, `VisualTokensGuardTest` / `VisualTokensGuardQaTest` et tests du kit verts. Le garde-fou ne lit que `feature/` : il ne couvre pas `ui/components` (relu à la main, propre).
- **Captures** regardées (12) : rendu conforme aux planches ; lien de `SectionHeader` décalé une fois passé sous le titre → **BUG-108**.
- Remarques non bloquantes : `SegmentRow` et `ActionPair` supposent une largeur bornée (pas d'usage dans une rangée défilante horizontale) ; contour d'un bouton `Outline` / `Danger` désactivé en `outline` (filet décoratif, presque invisible en clair : admis pour un élément désactivé).

### QA
- Tests existants : verts. Ajoutés : `KitQaTest` (9, 100 %, graphisme natif) et `KitFontScaleQaTest` (3, 200 %) : appui sans changement de largeur, chargement dans une paire, paire sans secondaire (seule et en base de héros), paire moyenne empilée à 56 dp, lien de section à 200 %, textes de 160 caractères, libellés vides, 0 / 1 / 7 lignes fantômes, éléments désactivés, bandeau sans action, action du bas avec paire empilée en sombre.
- Cibles ≥ 48 dp, contrastes AA, 200 % sur 360 dp : OK. Tutoiement OK, aucune mention d'IA.
- Suite complète `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` : verte ; appli 1 155 tests (65 ignorés), données 158 (1), moteur 439, 0 échec ; lint : 5 avertissements préexistants, aucun dans le kit.
- Non vérifié : animation et anneau de chargement sur appareil, « Supprimer les animations » sur le S25, clavier réel.

### Bugs
- **BUG-108** (mineure) : `SectionHeader`, lien décalé de 12 dp quand il passe sous le titre.
- **BUG-109** (mineure) : pictogrammes et opacité « désactivé » en double entre 058, 059 et 060.
