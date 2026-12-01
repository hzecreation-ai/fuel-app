# ADR 009 — Préparer une refonte d'interface sans tout réécrire

- **Statut** : proposé (01/12/2026)
- **Demande** : porteur, 01/12/2026. Le ticket 024 (amélioration de l'interface) est reporté. En attendant, le porteur veut pouvoir changer l'interface plus tard sans tout reprendre : nouvelle identité visuelle, refonte d'écrans, voire autre framework d'affichage.
- **Liens** : ADR 001 (stack : Compose + Material 3, DI manuelle), ADR 006 (moteur isolé), `docs/design/principes.md` (palette, typographie, espacements validés le 28/11/2026), ticket 024.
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

## Décision (proposée)
**Option 3.**

### Règles applicables aux nouveaux tickets (dès validation)
- **R1 — Aucune valeur visuelle en dur dans `feature/`.** Les couleurs passent par la palette du thème : jamais de `Color(0x…)` ni de `Color.Black`/`White` hors de `ui/theme`. Les tailles de texte passent par les styles du thème : pas de `.sp` dans `feature/`. Les valeurs du système (marges, écarts, rayons, cibles) passent par les jetons dès qu'ils existent (P2). Les `dp` de pure mise en page locale restent tolérés.
- **R2 — Un élément visuel présent sur 2 écrans ou plus devient un composant maison** dans `ui/components`. Ce composant est paramétré par son **sens** (`variant = Primary / Secondary / Danger`, `state = InTarget / Below / Above`) et non par des couleurs. Avant d'utiliser directement `Card`, `Button` ou `OutlinedTextField`, on regarde s'il existe déjà un équivalent maison.
- **R3 — Écran « sans logique ».** Le composable d'écran reçoit un état immuable et des fonctions d'action (`Screen(state, onX…)`), sans ViewModel ni dépôt passé en paramètre. Les décisions (calculs, formats, choix d'état ou de message) se prennent dans le ViewModel ou dans un objet `…Model` pur testé en JVM. Le composable ne décide que de l'apparence.
- **R4 — Pas de code Android dans les ViewModels ni dans les états d'écran.** Donc ni `android.*`, ni `Context`, ni `R`. Le moteur reste pur (ADR 006). Les **nouveaux** états d'écran exposent de préférence des modèles d'affichage plutôt que des entités Room.
- **R5 — Textes et tests indépendants du style.** Tout texte va dans `strings.xml` (règle déjà respectée). Les tests d'interface cherchent par texte, description ou étiquette de test, jamais par couleur, taille ou position.

Application : le relecteur vérifie R1 à R5 **sur le code ajouté ou modifié par le ticket**. Un écran existant n'est aligné que s'il est déjà touché par le ticket (« au fil de l'eau »), et sans refonte visuelle.

### Préparation proposée (tickets à créer si le porteur valide, avant ou pendant 024)
| Id | Chantier | Taille | Effet visible |
|---|---|---|---|
| P1 | **Un seul thème de couleurs** : `FuelTheme` construit le schéma Material 3 à partir de `FuelPalette`, avec les mêmes correspondances que `PaletteMaterialTheme`. On supprime `LightColors`/`DarkColors` provisoires et `PaletteMaterialTheme`. On remplace `Color(0xFF7DD99A)` par `palette.inTarget` et `Color.Black` par `LiveSessionPalette.background`. | **S** | **Oui** : les écrans encore en bleu provisoire passent au vert sapin validé. Captures avant/après à faire valider par le porteur. Contrastes AA à revérifier (les valeurs viennent de `principes.md`, déjà vérifiées). |
| P2 | **Jetons de typographie et de dimensions** : `Typography` du thème calée sur `principes.md`, styles `display` (chiffre géant) et `keyFigure` (chiffre clé) en chiffres tabulaires, objet `FuelDimens` (marge d'écran 16, écart entre cartes 12, rayon 16, cible 48, Pris/Sauté 72) et formes du thème. Aucune migration forcée des écrans. | **S** | Non (valeurs identiques). |
| P3 | **Petit kit de composants maison** : `FuelCard`, `FuelButton` (variantes), `FuelNumberField`, `StatusPill` (pastille d'état toujours doublée d'un mot), `SectionHeader`, construits sur Material 3 et sur les jetons de P2. On les adopte au fil des tickets. | **S à M** | Non (même rendu qu'aujourd'hui). |
| P4 | *(Optionnel)* **Garde-fou automatique** : un test JVM qui parcourt `feature/` et échoue s'il y trouve `Color(0x` ou `.sp`. Les exceptions éventuelles sont listées dans le test. | **XS** | Non. |
| P5 | *(Non recommandé maintenant)* Remplacer les entités Room dans les états d'écran existants par des modèles d'affichage. Seulement utile si iOS ou Compose Multiplatform devient un objectif. | **M** | Non. |

Ordre conseillé : P1, puis P2, puis P3 (P4 avec P2). Le ticket 024 démarrera ensuite par le choix de la nouvelle identité, en jouant sur les jetons et le kit.

## Conséquences
- **+** Une future identité visuelle se résume pour l'essentiel à modifier `ui/theme` et `ui/components`. Une refonte d'écran ne touche ni le moteur, ni les données, ni les ViewModels.
- **+** Les règles ne coûtent presque rien aux tickets en cours et n'imposent aucune reprise de l'existant hors périmètre.
- **+** Les portes vers Compose Multiplatform restent ouvertes (moteur pur, ViewModels sans Android), sans payer ce coût tant qu'aucune version iOS n'est décidée.
- **−** P1 change l'apparence de plusieurs écrans : il faut la validation visuelle du porteur, comme prévu par 024.
- **−** Pendant la transition, les composants Material directs et les composants maison coexistent. La migration complète n'est garantie qu'à la refonte 024.
- **−** Un changement de framework pour une autre plateforme resterait un projet **XL**, surtout à cause des rappels pendant l'effort.
