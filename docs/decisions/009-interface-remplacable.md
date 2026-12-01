# ADR 009 — Préparer une refonte d'interface sans tout réécrire

- **Statut** : **accepté (01/12/2026)**, avec la direction J « Expressif » validée par le porteur le même jour (section « Application à la direction J » en fin de document)
- **Demande** : porteur, 01/12/2026. Le ticket 024 (amélioration de l'interface) était d'abord reporté. Le porteur voulait pouvoir changer l'interface plus tard sans tout reprendre : nouvelle identité visuelle, refonte d'écrans, voire autre framework d'affichage. Le soir même, il a relancé le 024 (tout le reste du backlog est gelé jusqu'à sa fin) et retenu la direction J.
- **Liens** : ADR 001 (stack : Compose + Material 3, DI manuelle), ADR 006 (moteur isolé), `docs/design/principes.md` (palette, typographie, espacements validés le 28/11/2026), ticket 024, `docs/design/024-direction-j-expressif.md`, `docs/design/024-j-specs.md` (jetons, kit, règles par écran : ce document fait foi pour les valeurs).
- **Numérotation** : le numéro 008 est réservé à l'OAuth Intervals.icu (ticket 054).

## Contexte : état du code au 01/12/2026

Mesures faites sur `app/src/main/kotlin` (relevés par recherche dans le code, ordres de grandeur).

### Ce qui est déjà bien découplé
- **Moteur `:engine`** : Kotlin pur, sans Android, ne renvoie que des valeurs et des codes, aucun texte (ADR 006). Il ne bouge pas quelle que soit l'interface.
- **Données `:data` et réseau `:network`** : Room, DataStore, coffre à secrets, Ktor. Aucun lien avec l'affichage.
- **ViewModels** : ils exposent des `StateFlow` d'état immuable (`LiveSessionUi`, etc.) et des actions. Ils n'utilisent ni `Context` ni ressources Android (une seule importation Android : `SQLiteConstraintException` dans `HistoryViewModels.kt`). Les règles d'écran sont souvent dans des objets purs testés en JVM (`LiveSessionModel`, `ScheduleModel`, `HistoryModel`, `CardButtonLayout`…).
- **Textes** : presque tous dans `strings.xml` (environ 600 appels à `stringResource`). Les codes du moteur sont traduits dans `:app` (`EngineTexts`). On ne trouve que 3 textes composés en dur, et ce ne sont que de la ponctuation (« • », « « » »).
- **Couleurs** : presque toutes centralisées dans `ui/theme/Theme.kt` (`FuelPalette` + `LocalFuelPalette`). Il n'y a que 2 couleurs en dur hors du thème (voir plus bas).
- **Tests d'interface** : ils cherchent les éléments par texte ou par description (environ 950 recherches) et rarement par étiquette de test (36). Aucun ne vérifie une couleur ou une position. Ils survivront donc à une refonte visuelle tant que les libellés ne changent pas.

### Ce qui couple trop l'interface
1. **Deux systèmes de couleurs en parallèle.** `FuelTheme` donne à Material 3 une palette **provisoire bleu/orange** (`LightColors` / `DarkColors`). La palette **validée** vert sapin + ambre (`FuelPalette`) n'est lue que par certains écrans (environ 66 usages dans 19 fichiers). D'autres écrans lisent encore `MaterialTheme.colorScheme` (environ 57 usages dans 15 fichiers : Ravito, Horaires, Produits, Nouvelle séance, Réglages…). `PaletteMaterialTheme` fait le pont pour 2 écrans seulement (historique, mes données). Résultat : l'appli affiche deux identités à la fois, et pour changer de couleurs il faudrait modifier deux endroits.
2. **Couleurs en dur dans les écrans.** Il y en a 2 : `Color(0xFF7DD99A)` (état « OK » dans `LiveSessionScreen.kt`, au lieu de `palette.inTarget`) et `Color.Black` dans `FuelApp.kt` (fond de la séance en cours, au lieu de `LiveSessionPalette.background`). Il y a aussi quelques transparences calculées sur place (`.copy(alpha = …)`, 7 cas).
3. **Typographie non tokenisée.** La typographie Material 3 par défaut est utilisée (environ 210 usages de `MaterialTheme.typography`, ce qui est bien), mais il y a **43 tailles en `sp` en dur** dans 4 fichiers, dont 33 dans la séance en cours. Les styles « chiffre géant » et « chiffre clé » de `principes.md` n'existent pas dans le thème.
4. **Tailles et formes en dur.** On compte environ **460 valeurs `dp`** dans 28 fichiers et **25 `RoundedCornerShape`** dans 12 fichiers. Beaucoup sont de la mise en page locale et c'est acceptable. Mais les valeurs du système (marge d'écran 16, écart entre cartes 12, rayon de carte 16, cible 48, Pris/Sauté 72) sont recopiées partout au lieu d'être des jetons.
5. **Peu de composants maison.** `ui/components` ne contient que `SubScreen`, `ProductIconBadge` et `DismissKeyboard`. Les écrans appellent directement les composants Material (`Card`, `Button`, `OutlinedTextField`, `FilterChip`, `AlertDialog`…) environ 185 fois dans 23 fichiers, avec des réglages répétés (couleurs de bouton, formes, marges). Pour changer le style des cartes ou des boutons, il faudrait toucher chaque écran.
6. **États d'écran liés aux entités Room.** Une vingtaine de fichiers de `feature/` importent `app.fuel.data.db.entity` (exemple : `LiveSessionUi.session: SessionEntity`). Ce n'est pas gênant pour une refonte visuelle. Ça l'est pour un changement de framework ou de plateforme.
7. **Un peu de calcul dans les composables.** Exemple : `ProgressSection` appelle `LiveSessionModel.progress(…)` pendant l'affichage. Le calcul reste pur et testé (et il dépend de l'heure, donc c'est acceptable), mais le principe doit rester l'exception.

## Questions et réponses

### Une refonte visuelle peut-elle se limiter aux jetons et à quelques composants maison ?
- **Nouvelle identité** (couleurs, polices, arrondis, espacements) : **oui**, à condition de faire d'abord la préparation P1 à P3 ci-dessous. Ensuite, on change les valeurs dans `ui/theme` et le style de 5 ou 6 composants maison, puis on vérifie les captures. Taille estimée **S à M**. Sans préparation, c'est faisable aussi : les couleurs sont déjà presque toutes centralisées. Mais il faut repasser écran par écran (**M à L**).
- **Refonte d'écrans** (autre disposition, nouveaux visuels comme la frise ou les tuiles) : ça reste du travail **écran par écran** (environ S à M par écran principal). En revanche, ce travail ne touche **ni le moteur, ni les données, ni les ViewModels, ni la plupart des tests**, puisque l'état d'écran et les actions restent les mêmes.

### Un changement de framework est-il réaliste ?
- **Compose Multiplatform (JetBrains)** : c'est le même Compose. Le code d'écran se reprend en grande partie. Les bibliothèques nécessaires existent en multiplateforme (Lifecycle/ViewModel, DataStore, Room via sa configuration KMP, Ktor ; source : documentation Android « Kotlin Multiplatform », https://developer.android.com/kotlin/multiplatform). **Mais pour une appli Android seule, ce changement n'apporte rien** : il n'a d'intérêt que si une version iOS devient un objectif. Coût estimé si iOS devenait un objectif :
  - `:engine` passé en module KMP : **S** (Kotlin pur) ;
  - `:network` : **S** (Ktor est déjà multiplateforme ; seul le moteur HTTP OkHttp est propre à Android) ;
  - `:data` : **M à L** (Room KMP, DataStore KMP, coffre à secrets Tink/Keystore à réécrire par plateforme) ;
  - écrans : **M à L** (environ 600 `stringResource` et les `R.drawable` à basculer vers les ressources Compose Multiplatform, navigation, sélecteurs de date/fichier) ;
  - rappels pendant l'effort (alarmes exactes, service de premier plan, notifications) : **L**, réécriture complète côté iOS, sous des contraintes d'arrière-plan différentes (ADR 003) ;
  - ensemble : **XL** (plusieurs semaines), plus la publication iOS (compte Apple, Mac).
- **Autre framework** (vues XML, Flutter, React Native) : réécriture complète de l'interface, et des données pour Flutter et React Native. **Non réaliste et sans bénéfice.**
- **Autre bibliothèque de composants dans Compose** (quitter Material 3 pour un design 100 % maison) : réaliste **si** les écrans passent par des composants maison (P3). Le coût se concentre alors dans `ui/components` et `ui/theme`.

## Options
1. **Ne rien faire** avant 024 : la dette grandit à chaque ticket (nouvelles couleurs, nouvelles tailles, Material appelé directement).
2. **Refaire tout de suite la couche d'interface** (thème complet, migration de tous les écrans vers des composants maison) : coûteux, en conflit avec les développements en cours, et ça revient à anticiper 024 sans maquettes validées.
3. **Règles légères pour tout nouveau code + petite préparation ciblée, migration « au fil de l'eau »** : on ne refait rien d'office. On crée le socle (un seul thème, des jetons, un petit kit de composants), et chaque ticket qui touche un écran l'aligne sur ce socle, uniquement dans son périmètre.

## Décision
**Option 3** (acceptée le 01/12/2026). La préparation P1 à P4 est réalisée au début du ticket 024, avec les valeurs de la direction J (voir la dernière section).

### Règles applicables aux nouveaux tickets (dès validation)
- **R1 — Aucune valeur visuelle en dur dans `feature/`.** Les couleurs passent par la palette du thème : jamais de `Color(0x…)` ni de `Color.Black`/`White` hors de `ui/theme`. Les tailles de texte passent par les styles du thème : pas de `.sp` dans `feature/`. Les valeurs du système (marges, écarts, rayons, cibles) passent par les jetons dès qu'ils existent (P2). Les `dp` de pure mise en page locale restent tolérés.
- **R2 — Un élément visuel présent sur 2 écrans ou plus devient un composant maison** dans `ui/components`. Ce composant est paramétré par son **sens** (`variant = Primary / Secondary / Danger`, `state = InTarget / Below / Above`) et non par des couleurs. Avant d'utiliser directement `Card`, `Button` ou `OutlinedTextField`, on regarde s'il existe déjà un équivalent maison.
- **R3 — Écran « sans logique ».** Le composable d'écran reçoit un état immuable et des fonctions d'action (`Screen(state, onX…)`), sans ViewModel ni dépôt passé en paramètre. Les décisions (calculs, formats, choix d'état ou de message) se prennent dans le ViewModel ou dans un objet `…Model` pur testé en JVM. Le composable ne décide que de l'apparence.
- **R4 — Pas de code Android dans les ViewModels ni dans les états d'écran.** Donc ni `android.*`, ni `Context`, ni `R`. Le moteur reste pur (ADR 006). Les **nouveaux** états d'écran exposent de préférence des modèles d'affichage plutôt que des entités Room.
- **R5 — Textes et tests indépendants du style.** Tout texte va dans `strings.xml` (règle déjà respectée). Les tests d'interface cherchent par texte, description ou étiquette de test, jamais par couleur, taille ou position.

Application : le relecteur vérifie R1 à R5 **sur le code ajouté ou modifié par le ticket**. Un écran existant n'est aligné que s'il est déjà touché par le ticket (« au fil de l'eau »), et sans refonte visuelle.

### Préparation (version initiale ; tickets créés le 01/12/2026, voir la correspondance dans la dernière section)
| Id | Chantier | Taille | Effet visible |
|---|---|---|---|
| P1 | **Un seul thème de couleurs** : `FuelTheme` construit le schéma Material 3 à partir de `FuelPalette`, avec les mêmes correspondances que `PaletteMaterialTheme`. On supprime `LightColors`/`DarkColors` provisoires et `PaletteMaterialTheme`. On remplace `Color(0xFF7DD99A)` par `palette.inTarget` et `Color.Black` par `LiveSessionPalette.background`. | **S** | **Oui** : les écrans encore en bleu provisoire passent au vert sapin validé. Captures avant/après à faire valider par le porteur. Contrastes AA à revérifier (les valeurs viennent de `principes.md`, déjà vérifiées). |
| P2 | **Jetons de typographie et de dimensions** : `Typography` du thème calée sur `principes.md`, styles `display` (chiffre géant) et `keyFigure` (chiffre clé) en chiffres tabulaires, objet `FuelDimens` (marge d'écran 16, écart entre cartes 12, rayon 16, cible 48, Pris/Sauté 72) et formes du thème. Aucune migration forcée des écrans. | **S** | Non (valeurs identiques). |
| P3 | **Petit kit de composants maison** : `FuelCard`, `FuelButton` (variantes), `FuelNumberField`, `StatusPill` (pastille d'état toujours doublée d'un mot), `SectionHeader`, construits sur Material 3 et sur les jetons de P2. On les adopte au fil des tickets. | **S à M** | Non (même rendu qu'aujourd'hui). |
| P4 | *(Optionnel)* **Garde-fou automatique** : un test JVM qui parcourt `feature/` et échoue s'il y trouve `Color(0x` ou `.sp`. Les exceptions éventuelles sont listées dans le test. | **XS** | Non. |
| P5 | *(Non recommandé maintenant)* Remplacer les entités Room dans les états d'écran existants par des modèles d'affichage. Seulement utile si iOS ou Compose Multiplatform devient un objectif. | **M** | Non. |

Ordre conseillé : P1, puis P2, puis P3 (P4 avec P2). Le ticket 024 démarrera ensuite par le choix de la nouvelle identité, en jouant sur les jetons et le kit.

*Mise à jour du 01/12/2026 :* l'identité étant choisie avant la préparation, P1 et P2 ne sont plus « à rendu identique » : ils posent directement les valeurs de J (effet visible, captures avant/après). P3 s'étend au kit de J. P5 reste non recommandé.

## Conséquences
- **+** Une future identité visuelle se résume pour l'essentiel à modifier `ui/theme` et `ui/components`. Une refonte d'écran ne touche ni le moteur, ni les données, ni les ViewModels.
- **+** Les règles ne coûtent presque rien aux tickets en cours et n'imposent aucune reprise de l'existant hors périmètre.
- **+** Les portes vers Compose Multiplatform restent ouvertes (moteur pur, ViewModels sans Android), sans payer ce coût tant qu'aucune version iOS n'est décidée.
- **−** P1 change l'apparence de plusieurs écrans : il faut la validation visuelle du porteur, comme prévu par 024.
- **−** Pendant la transition, les composants Material directs et les composants maison coexistent. La migration complète n'est garantie qu'à la refonte 024.
- **−** Un changement de framework pour une autre plateforme resterait un projet **XL**, surtout à cause des rappels pendant l'effort.

## Application à la direction J « Expressif » (architecte, 01/12/2026)

Contexte : le porteur a validé J (planches 1 et 2, `docs/design/024-j-specs.md`) et répondu aux questions ouvertes : mode qui **suit le réglage du téléphone** (Q8), barre d'onglets **masquée sur les écrans de détail** (Q2), **Google Sans Flex embarquée** (Q1), propositions du designer retenues par défaut pour Q3 (titre en phrase), Q4 (citron par défaut pour les produits), Q6 (trois boutons à la séance en cours) et Q10 (« + » contextuel). Q5 va au PO. Q7 est tranchée ci-dessous. Q9 suit le ticket 021.

### J1 — Un thème Material 3 « maison », une seule source de couleurs (P1)
- `FuelTheme` construit **tout** le `ColorScheme` Material 3 à partir de `FuelPalette` (rôles du §1.1 des spécifications). Les rôles que les spécifications ne donnent pas (`secondary`, `inversePrimary`, `surfaceVariant`, `surfaceContainerLow/Lowest`, `surfaceDim/Bright`, `scrim`…) sont dérivés des mêmes valeurs et vérifiés par le test de contrastes. `LightColors`, `DarkColors` et `PaletteMaterialTheme` disparaissent.
- `FuelPalette` porte en plus les rôles maison du §1.2 (`accentText`, `onContainerAccent`, `onContainerVariant`, conteneurs d'état, `gaugeFillText`, `gaugeTrack`, `overflowRim`, `done`). **Transition** : les noms de champs actuels lus par les écrans (`belowTarget`, `surface`, `outline`, `skeleton`…) sont conservés et reçoivent les valeurs de J ; ils sont renommés ou retirés au ticket de clôture, une fois tous les écrans repris. Cela évite de toucher 19 fichiers d'écran dans le ticket de thème.
- **Pas de couleurs dynamiques** (Material You) : l'identité doit être la même sur tous les téléphones. **Pas de `MaterialExpressiveTheme`** : il n'existe qu'en Material 3 1.5 (voir J7) et rien dans J ne l'exige.
- **Mode** : `FuelTheme(darkTheme = isSystemInDarkTheme())`, comme aujourd'hui. Aucun réglage dans l'appli (non demandé). La **séance en cours** garde sa palette fixe, toujours noire (`LiveSessionPalette`, valeurs du §1.2), avec les icônes de la barre d'état claires (déjà fait dans `LiveSessionRoute`).
- Accent des produits (Q4) : l'accent « vert » par défaut (`ProductAccent.GREEN`, inchangé en base) s'affiche en citron en sombre et en olive `accentText` en clair (le citron n'est jamais posé sur une surface claire). Bleu canard, prune et ardoise restent.

### J2 — Typographie, police embarquée, dimensions, formes, mouvement (P2)
- **Police** : Google Sans Flex, **un fichier variable** dans `res/font/` (nom en minuscules), **non modifié** (pas de découpage du fichier tant que les conditions de la licence OFL 1.1 sur les versions modifiées n'ont pas été vérifiées). Licence vérifiée par le designer le 01/12/2026 (OFL 1.1) ; texte de la licence livré avec l'appli et mention dans « À propos » (`Attributions`).
  - Pourquoi embarquée et pas téléchargée : la documentation Android indique que les polices variables **ne sont pas prises en charge** par les polices téléchargeables (https://developer.android.com/develop/ui/compose/text/fonts, lu le 01/12/2026) ; le téléchargement dépendrait en plus des services Google Play et du réseau, alors que l'appli doit marcher hors ligne.
  - Mise en œuvre : `FontFamily` de plusieurs `Font(R.font…, weight, variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.Setting("ROND", r)))`, une entrée par couple graisse / arrondi utilisé (une famille « texte » à `ROND` 0, une famille « chiffres et titres » à `ROND` 100). Les polices variables demandent Android 8 (API 26) : minSdk 28, aucun repli de version à prévoir. Les axes (`wght`, `ROND` de 0 à 100) sont à **confirmer dans le fichier** au ticket de typographie (sources secondaires concordantes, dépôt officiel non lu).
  - Chiffres tabulaires : `fontFeatureSettings = "tnum"` dans les styles de chiffres.
  - Coût : poids du fichier à mesurer et noter dans le ticket ; démarrage à froid (ENF-9, ≤ 2 s) à revérifier sur le S25.
- **Styles** : la `Typography` Material 3 reçoit les styles du §1.3 (`displaySmall` à `labelSmall`). Les styles propres à l'appli (`displayChrono`, `displayCountdown`, `figureHero` … `figureDay`) sont exposés par un objet `FuelTextStyles` fourni par le thème (`LocalFuelTextStyles`, accès `FuelTheme.textStyles`, sur le modèle de `MaterialTheme`).
- **Dimensions** : objet `FuelDimens` (§1.5 : marges, écarts, cibles, hauteurs de bouton, barre flottante, marge de fin de liste…). Valeurs fixes, pas de `CompositionLocal` (aucune variante prévue).
- **Formes** : objet `FuelShapes` (rayons du §1.4) et `Shapes` Material 3 alignées. Les trois formes de nutriment (`NutrientShape`) sont des `Shape` maison construites depuis les tracés du §1.4 (`PathParser`), sans dépendance nouvelle ; l'arche est un `RoundedCornerShape`. `MaterialShapes` (expérimentale) et `androidx.graphics:graphics-shapes` ne sont **pas** utilisées.
- **Mouvement** : durées 150 / 200 / 300 ms dans `FuelMotion`, courbes standard, aucune animation continue (ENF-8), réglage système « Supprimer les animations » respecté (à vérifier par un test au kit).

### J3 — Kit de composants (P3)
- Les composants **utilisés par 2 écrans ou plus** vont dans `ui/components` (R2) : `FuelButton`, `ActionPair`, `FloatingBottomAction`, `SegmentedGroup` / `SegmentedItem`, `SectionHeader`, `InfoBlock`, `StatusPill`, `EmptyState` / `ErrorBanner` / `LoadingBlock`, `NutrientShape`, `NutrientBadge`, `ShapeGauge`, `ChoiceGroup`, `QuantityStepper`, `FuelTextField` / `FuelNumberField`, `WeekStrip`, `FloatingNavBar`, et la pastille de produit (`ProductIconBadge`, qui prend la forme du nutriment principal).
- Les composants **propres à un seul écran** restent dans le paquet de l'écran (`feature/…`) et sont faits avec lui : `HomeHeadline` (+ `HomeHeadlineModel` pur), `HeroBlock`, `WavyTimeline`, `NextIntakeCard`, `IntakeTimeline`, `FeelingScale`. Ils remontent dans `ui/components` seulement si un second écran en a besoin.
- Tous sont paramétrés par leur **sens** (variante, état), jamais par une couleur ; ils exposent les mêmes informations d'accessibilité qu'aujourd'hui (rôle, état sélectionné ou coché, libellé), ce qui garde les tests existants valables.
- Base technique : Material 3 **1.4.x** (BOM actuel) : `Button`, `Surface`, `RoundedCornerShape` à coins inégaux, `Text(autoSize)` (apparu en Material 3 1.4.0), `Canvas`. Aucune dépendance nouvelle.

### J4 — Navigation : barre flottante masquée sur les détails
- `FloatingNavBar` (4 onglets + bouton « + » accolé) est **dessinée par-dessus le contenu** dans `MainScaffold`, et **affichée seulement sur les 4 écrans racines** (Accueil, Historique, Produits, Réglages). Tous les autres écrans (sous-écrans, formulaires, séance en cours) n'ont pas de barre : on en sort par le retour système ou la flèche de la barre du haut.
- Le contenu défile sous la barre. `MainScaffold` fournit la hauteur à réserver en fin de liste (`LocalBottomBarClearance` : 96 dp + encart système sur un écran racine, 0 ailleurs) ; chaque écran racine l'ajoute à la marge de fin de sa liste.
- Le « + » ouvre « Nouvelle séance » partout, sauf dans l'onglet Produits où il ouvre le choix du type de produit (Q10). Il **remplace** le bouton « Nouvelle séance » et le « + » contextuel de l'accueil (tickets 033 et 038).
- Conséquence : on ne peut plus changer d'onglet depuis un sous-écran. La confirmation « modifications non enregistrées » au changement d'onglet (BUG-029) devient inutile ; la protection au **retour** de chaque formulaire reste et doit être vérifiée.

### J5 — Règles complémentaires pour les tickets du 024
- **R1 renforcée** : dans `feature/`, ni `Color(0x…)`, ni `Color.Black` / `Color.White`, ni `.sp`, ni `FontFamily(` ; les valeurs système (marges, écarts, rayons, cibles, hauteurs de bouton) passent par `FuelDimens` / `FuelShapes`. Un garde-fou automatique (P4) le vérifie, avec une liste d'exceptions qui **se vide** au fil des tickets d'écran et doit être vide à la clôture.
- **Comportement inchangé** : un ticket d'écran ne modifie ni le moteur, ni les données, ni les ViewModels, ni les `…Model` existants, sauf ajout d'un modèle d'affichage pur (testé en JVM) quand la maquette demande une décision nouvelle (titre en phrase, phrase d'état d'une jauge…).
- **Textes** : les libellés cherchés par les tests sont conservés (spécifications §4). Un libellé que J renomme est listé dans le ticket, avec la mise à jour des tests dans la même PR. Les nouveaux textes vont dans un fichier de ressources propre au ticket (`res/values/strings_<écran>.xml`, comme `strings_replan.xml`) pour éviter les conflits entre PR parallèles.
- **Tests** (R5) : recherche par texte, description ou rôle ; une étiquette de test (`testTag`) est permise pour un repère de structure dont le texte dépend des données (ex. le titre en phrase de l'accueil). Un test n'est retiré que si la fonction qu'il couvre disparaît par décision du porteur, avec la raison écrite dans le ticket et dans `docs/tests.md`.
- **Captures** : chaque ticket visible produit des captures avant (sur `develop`) et après (sur la branche), en clair et en sombre, et à 200 % pour les écrans touchés (`docs/captures/0NN-*.png`, tests de capture Robolectric existants, variable `FUEL_CAPTURES_DIR`). Le porteur valide sur son S25 avant le merge.

### J6 — Correspondance avec les tickets
| Chantier | Ticket(s) |
|---|---|
| P1 thème de couleurs J | 056 |
| P2 typographie, police, dimensions, formes, mouvement | 057 |
| P3 kit | 058 (actions, blocs, messages), 059 (formes de nutriment, badges, jauges), 060 (choix, compteur, champs, semaine), 062 (`FloatingNavBar`, coque de navigation) |
| P4 garde-fou | 061 |
| Écrans | 063 à 079 ; clôture 080 |

### J7 — Question 7 : monter vers Material 3 1.5 et compileSdk 37 ? **Plus tard, pas dans le 024.**
Faits vérifiés le 01/12/2026 (notes de version `androidx.compose.material3`, https://developer.android.com/jetpack/androidx/releases/compose-material3) : Material 3 **1.5.0 est stable depuis le 18/11/2026** ; `ButtonGroup`, `FloatingToolbar`, les indicateurs ondulés et le `ListItem` segmenté y sont stables ; `MaterialShapes`, `LoadingIndicator` et `AppBarWithSearch` y restent **expérimentaux**. Les notes de la 1.5.0-alpha23 indiquent le retrait de l'exigence compileSdk 37 pour Material 3 lui-même, mais la vérification des AAR du 25/11/2026 (en-tête de `gradle/libs.versions.toml`) montre que Compose 1.12, que la 1.5 tire, ainsi que core 1.19, lifecycle 2.11 et navigation 2.10 exigent compileSdk 37.

Décision : **rester sur le BOM actuel (Material 3 1.4.x, compileSdk 36) pendant tout le 024.**
- J ne demande rien que la 1.4 n'ait pas : tout se fait avec `Button`, `Surface`, des formes maison, `Text(autoSize)` et `Canvas`. Les formes de nutriment resteraient maison même en 1.5 (`MaterialShapes` y est expérimentale).
- Mélanger une montée d'outillage (compileSdk 37, AndroidX, OkHttp aujourd'hui bloqué à 5.4.0) avec une refonte visuelle rendrait toute régression difficile à attribuer.
- Le kit (J3) isole les composants : passer plus tard `ActionPair` à `ButtonGroup`, `SegmentedGroup` au `ListItem` segmenté ou `FloatingNavBar` à un composant standard ne touchera que `ui/components`.
- **Suite** : un ticket devops « Passage à compileSdk 37 et montée AndroidX / Compose » sera créé **après** la clôture du 024 (backlog gelé d'ici là), à faire en tout cas avant l'échéance Play qui imposera un targetSdk plus récent (date à vérifier par le devops). Le remplacement éventuel de composants maison par les composants 1.5 sera un ticket séparé, optionnel, sans effet visible attendu.

### Conséquences propres à J
- **+** L'identité tient dans `ui/theme` et `ui/components` ; les écrans se reprennent un par un, en PR courtes, sans toucher au moteur, aux données ni aux ViewModels.
- **+** Aucune dépendance nouvelle, aucune montée de version pendant la refonte.
- **−** Le ticket de thème (056) et celui de la typographie (057) changent l'apparence de **tous** les écrans d'un coup, avant leur reprise : entre ces tickets et ceux des écrans, l'appli mélange ancienne mise en page et nouvelles couleurs. Elle doit rester utilisable et conforme AA à chaque merge.
- **−** La barre masquée sur les détails change un comportement validé (changement d'onglet depuis un sous-écran, BUG-029) et retire le « + » contextuel (038) : tests à adapter dans le ticket 062.
- **−** Le rendu de la police variable par Robolectric (captures) n'est pas garanti : à vérifier au ticket 057 ; à défaut, captures sur émulateur ou sur le S25.
