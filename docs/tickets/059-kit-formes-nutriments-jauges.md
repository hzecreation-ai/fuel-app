# Ticket 059 — Kit J (2/3) : formes de nutriment, badges, jauges, pastille de produit (P3)

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue (développeur, 01/12/2026)
- **Taille** : M
- **Dépendances** : 056, 057
- **Réf.** : ticket 024 ; ADR 009 (R2, J2, J3) ; `docs/design/024-j-specs.md` §1.4 (tracés), §2 lignes `NutrientShape`, `NutrientBadge`, `ShapeGauge`, §3.7, §3.13 ; RAV-1, RAV-2
- **Parallélisme** : en même temps que 058, 060, 061 et 062.

## Objectif
Créer la grammaire propre à J, « la forme dit le nutriment, la couleur dit l'état » : les trois formes, les badges et la jauge qui se remplit. La pastille des produits prend la forme de leur nutriment principal.

## Périmètre
- `ui/components/NutrientShape.kt` : `Flower` (glucides), `Arch` (eau), `Gem` (sodium) ; fleur et gemme depuis les tracés du §1.4 (`PathParser`, mise à l'échelle dans `createOutline`) ; arche en `RoundedCornerShape(50, 50, 14, 14 %)`. Aucune dépendance nouvelle, pas de `MaterialShapes`.
- `NutrientBadge` : variantes `Tonal`, `Hero`, `State`, `OnAmber` ; tailles 36, 44, 56 (pictogramme), 92, 116 (chiffre + unité) ; au-delà de 130 % de police, repli en forme 36 + texte à côté.
- `ShapeGauge` : niveau = réalisé ÷ cible plafonné à 100 % (calcul dans une fonction pure testée en JVM) ; états `InTarget`, `Below`, `Above` (forme à 115 % derrière, liseré), `Empty` ; chiffre lisible sur la partie pleine et sur la partie vide (texte dessiné deux fois, découpé au niveau) ; badge d'état (icône) ; nom et phrase d'état dessous ; montée du niveau en 300 ms, sans animation si « Supprimer les animations » ; au-delà de 130 % : présentation en ligne. La **phrase d'état** est fournie par l'appelant (texte), le composant ne décide pas de la tolérance.
- `ProductIconBadge` (existant) : forme du nutriment principal du produit au lieu du disque ; nutriment principal calculé par une fonction pure testée (`ProductType` et valeurs par unité ; règle proposée : boisson et eau → arche, pastille de sel → gemme, sinon fleur ; tranchée par le PO le 01/12/2026 : voir « Décisions du PO »). Accent conservé (Q4). Signature et sémantique (`ShownProductIcon`, description) inchangées.
- Catalogue de captures (`KitCaptureTest` complété, ou fichier propre au ticket).

## Hors périmètre
Adoption dans les écrans ; vague à la surface des jauges (facultative dans les spécifications : non faite).

## Critères d'acceptation
- [ ] CA1 : les trois formes reproduisent les tracés du §1.4 (test : contour généré pour une taille donnée, points extrêmes attendus) et se mettent à l'échelle de 16 à 116 dp.
- [ ] CA2 : un badge et une jauge portent toujours le **mot** du nutriment à côté ou dessous ; un état est toujours couleur + icône + mot (tests Compose sur le texte et la description).
- [ ] CA3 : niveau de jauge : 0 → vide, réalisé = cible → plein, réalisé > cible → plein + état `Above` avec forme débordante ; cible nulle sans plantage (tests JVM).
- [ ] CA4 : le chiffre d'une jauge reste lisible (contraste AA) qu'il soit sur la partie pleine ou vide, dans chaque état, en clair et en sombre (test des paires de couleurs utilisées).
- [ ] CA5 : à 200 % de police : badges et jauges passent en présentation en ligne, aucune valeur tronquée (tests Compose `fontScale = 2`).
- [ ] CA6 : `ProductIconBadge` : tests existants (`ProductIconDisplayTest`, `ProductIconQaTest`, `ProductAccentColorTest`) verts ; forme attendue pour chaque `ProductType` (test JVM de la fonction pure).
- [ ] CA7 : catalogue en clair et en sombre, 100 % et 200 % → `docs/captures/059-kit-*.png`.

## Tests existants impactés
Tests de la pastille de produit : la sémantique ne change pas, ils doivent passer tels quels. `ThemeContrastTest` : pastille sur fond teinté à revoir si la teinte du fond change (paires à ajouter, pas à retirer).

## Décisions du PO (01/12/2026)
Décision déléguée par le porteur : **nutriment principal d'un produit** (forme de sa pastille). Fonction pure `mainNutrient(type, carbsG, sodiumMg)`, `sodiumMg` absent = 0. Règles appliquées **dans l'ordre** :

| # | Condition | Nutriment | Forme |
|---|---|---|---|
| 1 | `type == DRINK` (boissons sucrées, salées, mixtes et eau plate) | eau | arche |
| 2 | `type == SALT_TABLET` | sodium | gemme |
| 3 | autre type **et** `carbsG < 5` **et** `sodiumMg >= 100` (ex. capsule de sel saisie en « Autre ») | sodium | gemme |
| 4 | tous les autres cas (`GEL`, `HOMEMADE_GEL`, `BAR`, `FOOD`, `OTHER`), y compris un produit sans glucides ni sodium (comprimé de caféine) | glucides | fleur |

Justification métier :
- Une boisson est d'abord le **vecteur de l'eau** dans le plan (c'est elle qui remplit la jauge eau, bidon par bidon), même quand elle apporte 60 à 90 g de glucides par litre : forme arche ; ses glucides et son sodium restent lisibles dans les valeurs par unité (§3.13). Ne pas basculer une boisson en fleur selon sa concentration : la forme doit rester stable quand le sportif change de poudre.
- Gels, barres, compotes, aliments : le glucide est leur raison d'être en course (fleur), même salés.
- Seuils de la règle 3 = **choix du projet [INCERTAIN]** : 5 g de glucides (une pastille de sel « sucrée » en contient 0 à 2 g, un gel ≥ 20 g) et 100 mg de sodium (une pastille en contient en général 100 à 400 mg). Pas de 4e forme : le produit qui n'apporte rien des trois nutriments garde la fleur (cas rare, accepté).
- Bornes : `carbsG == 5` → fleur ; `sodiumMg == 100` et `carbsG == 4.9` → gemme.

Tests JVM attendus (complètent CA6) : un cas par `ProductType` (y compris `FOOD` et `HOMEMADE_GEL`, types hérités) ; boisson à 0 g, à 80 g et salée → arche ; pastille de sel sans sodium renseigné → gemme (règle 2) ; `OTHER` à 0 g / 200 mg → gemme ; `OTHER` à 0 g / 0 mg → fleur ; bornes 5 g et 100 mg ; `sodiumMg` nul.

## Captures et validation du porteur
- Catalogue montré au porteur avec 058 et 060.
- **Effet visible** : les pastilles de produit changent de forme sur tous les écrans (ravito, horaires, produits, séance en cours). Captures avant / après de la liste des produits et du ravito → `docs/captures/059-*.png` ; installation sur le S25 ; accord du porteur noté ici avant le merge.

## Réalisation (développeur, 01/12/2026)
Branche `feature/059-kit-formes-nutriments-jauges`. Fichiers neufs uniquement dans `ui/components` (plus `ProductIconBadge.kt`, prévu au périmètre) ; aucun écran, ni `FuelApp.kt`, ni thème, ni ViewModel, moteur ou données modifiés.

### Ce qui est fait
- `NutrientShape.kt` : `NutrientShape.Flower` / `Arch` / `Gem` et `NutrientShape.of(nutrient)`. Fleur et gemme depuis les tracés du §1.4 (`PathParser`, tracé analysé une fois, mis à l'échelle dans `createOutline`) ; arche en `RoundedCornerShape(50, 50, 14, 14 %)`. Nom (`labelRes`) et pictogramme (`iconRes`) de chaque nutriment. Le nutriment est l'énumération existante du moteur (`app.fuel.engine.composition.Nutrient`), lue seulement.
- `NutrientKitModel.kt` (logique pure, JVM) : `GaugeState` (`InTarget`, `Below`, `Above`, `Empty`), `NutrientKit.level` (réalisé ÷ cible plafonné à 100 %, cible nulle ou invalide sans plantage), `gaugeVisual` (débordement seulement à l'état `Above` choisi par l'appelant), `usesInlineLayout` (> 130 %), `mainNutrient` (règles du PO), `widenThousands` (BUG-101), couleurs choisies selon le sens : `gaugeColors`, `stateColor`, `badgeColors`.
- `NutrientBadge.kt` : variantes `Tonal`, `Hero` (citron en sombre ; encre et chiffre citron en clair, le citron n'étant jamais posé sur une surface claire), `State` (conteneur et couleur d'état + icône + mot), `OnAmber` (forme brune, contenu ambre, comme la carte de la prochaine prise du rendu) ; tailles 36, 44, 56 (pictogramme) et 92, 116 (chiffre + unité, chiffre réduit automatiquement jusqu'à `figureDay`, jamais tronqué). Mot du nutriment toujours dessous ; au-delà de 130 % : forme 36 + « Glucides — 75 g/h » à côté.
- `ShapeGauge.kt` : forme qui se remplit par le bas, piste, chiffre et « / cible » dessinés deux fois et découpés au niveau (la copie du dessous est hors de l'arbre d'accessibilité), pastille d'état en haut à droite (icône décrite par le mot de l'état), nom et phrase d'état (fournie par l'appelant) dessous ; forme à 115 % derrière à l'état `Above` ; niveau animé en 300 ms (`FuelMotion.duration` avec l'échelle d'animation du système : 0 ms si « Supprimer les animations »). Au-delà de 130 % : une ligne (jauge 56 sans texte, nom, « 1 000 / 1 500 mL », icône + phrase d'état).
- `ProductIconBadge` : fond teinté de l'accent dans la forme du nutriment principal au lieu du disque. Les surcharges `ProductEntity` / `ProductSnapshot` calculent la forme (`mainNutrient`) ; la surcharge de base reçoit un paramètre `nutrient` **ajouté en dernier avec une valeur par défaut** (glucides) : appels existants inchangés, sémantique (`ShownProductIcon`, description) inchangée.
- BUG-101 traité dans les chiffres du kit : U+202F remplacée par U+00A0 à l'affichage (badges et jauges). Les autres écrans ne changent pas.
- Ressources : `res/values/strings_nutrient_kit.xml` (noms, mots d'état, formats) ; pictogrammes `ic_nutrient_carbs` (éclair), `ic_nutrient_water` (goutte), `ic_nutrient_sodium` (grains), dessins originaux ; icônes d'état `ic_gauge_in_target`, `ic_gauge_below`, `ic_gauge_above` (Material, Apache 2.0).

### Tests
- `NutrientKitTest` (JVM) : CA3 (vide, plein, au-dessus, cible nulle/négative/NaN, `Empty`), bascule 130 %, BUG-101, CA6 + décision du PO (un cas par `ProductType` dont `FOOD` et `HOMEMADE_GEL`, boisson 0 g / 80 g / salée, pastille sans sodium, `OTHER` 0 g / 200 mg et 0 g / 0 mg, bornes 5 g et 100 mg, sodium nul, entité et instantané).
- `NutrientKitContrastTest` (JVM) : CA4, chiffre sur partie pleine et vide pour chaque état, icône d'état, phrase d'état sur carte et fond, contenu de chaque variante de badge, en clair et en sombre.
- `NutrientShapeTest` (Robolectric, graphisme natif) : CA1, bornes réelles (contour rasterisé) de la fleur et de la gemme, sommets et creux de chaque lobe, rayons de l'arche, mise à l'échelle 16 → 116.
- `NutrientKitComposeTest` (360 dp) : CA2 (mot du nutriment, chiffre une seule fois dans l'arbre, descriptions des icônes d'état, phrase d'état, mot d'état des badges) ; CA5 à `fontScale = 2` (présentation en ligne, aucun texte tronqué, débordant ou coupé).
- Tests existants de la pastille (`ProductIconDisplayTest`, `ProductIconQaTest`, `ProductAccentColorTest`, `ProductIconScreenTest`) et `ThemeContrastTest` verts sans modification.

### Captures (non versionnées, `docs/captures/`)
- Catalogue (CA7) : `059-kit-clair.png`, `059-kit-sombre.png`, `059-kit-clair-200.png`, `059-kit-sombre-200.png` (`NutrientKitCaptureTest`).
- Avant / après de la pastille : `059-produits-{clair,sombre}-{avant,apres}.png`, `059-ravito-{clair,sombre}-{avant,apres}.png` (`ProductShapeCaptureTest`).
- Commande : `FUEL_CAPTURES_DIR=<chemin>/docs/captures FUEL_CAPTURES_SUFFIX=apres ./gradlew :app:testDebugUnitTest --tests "app.fuel.ui.components.*CaptureTest"`.

### Hypothèses et points à trancher
- **Appels de la pastille qui ne passent que l'icône** (fleur par défaut tant qu'un ticket d'écran ne passe pas `nutrient = snapshot.mainNutrient`) : `PlanPreview.kt` (063), `ScheduleTimelineView.kt` ×3 (070), `ScheduleScreens.kt:725` (069), `LiveSessionScreen.kt` (067), `ProductIconPicker.kt` (074, grille d'icônes : la fleur y est acceptable). Une boisson y garde donc la fleur jusqu'à ces tickets. Les listes produits, ravito et le choix de la prise (`ScheduleScreens.kt:570`) ont déjà la bonne forme.
- `Hero` en clair : forme encre, chiffre citron (`primary` / `onPrimary`), faute de maquette claire du résultat.
- `OnAmber` : forme brune `onTertiary`, contenu ambre `tertiary` (rendu de la séance en cours).
- Phrase d'état : couleur de l'état sur la carte ou le fond (`Empty` : `onSurfaceVariant`), sans limite de lignes (aucune troncature).
- Le test automatique de « Supprimer les animations » se limite à `FuelMotion.duration` (057) ; la jauge lit `Settings.Global.ANIMATOR_DURATION_SCALE`.

### Comment tester
1. `./gradlew :app:testDebugUnitTest --tests "app.fuel.ui.components.*"`.
2. Générer les captures (commande ci-dessus) et comparer avant / après.
3. Sur le S25 : onglet Produits (boisson en arche, pastille de sel en gemme, gel en fleur) et Composer le ravito.

## Revue + QA (01/12/2026)
Verdict : **à corriger avant le merge** (un bug majeur, BUG-104) ; le reste est conforme. Détail des cas : `docs/tests.md` §51.

### Revue
- Conforme aux spécifications : tracés de la fleur et de la gemme identiques caractère par caractère au §1.4, arche `RoundedCornerShape(50, 50, 14, 14)`, sans `MaterialShapes` ni dépendance ; tailles 36 / 44 / 56 / 92 / 116 et jauge 100 avec liseré à 115 % (§1.5) ; couleurs choisies par le sens (R2), aucune couleur en dur hors du thème ; logique dans des fonctions pures (R3).
- Nutriment principal : règles du PO appliquées dans l'ordre, bornes 5 g / 100 mg justes ; un gel saisi sans glucides mais à ≥ 100 mg de sodium devient une gemme (règle 3 lue littéralement, « autre type ») : conforme au tableau.
- Jauge : niveau plafonné, débord seulement à l'état `Above` choisi par l'appelant (tolérance hors du composant, comme demandé) ; chiffre dessiné deux fois et découpé au niveau, copie du dessous hors de l'arbre ; animation `tween(300 ms × échelle système)` (0 ms si « Supprimer les animations »). L'échelle est lue une fois par contexte (`remember`) : un changement du réglage n'est pris qu'à la recréation de l'activité (acceptable).
- Hypothèses : paramètre `nutrient` en dernier avec fleur par défaut : sûr pour les appels existants (signature et sémantique inchangées, tests de la pastille verts sans modification) ; **effet visible** à faire valider par le porteur : une boisson reste une fleur sur l'accueil, la frise, la séance en cours et un appel des horaires jusqu'aux tickets 063, 067, 069, 070. `Hero` en clair (forme encre, chiffre citron) : cohérent avec « le citron n'est jamais posé sur une surface claire », à confirmer par le designer. `OnAmber` : contraste 10,1 (sombre) et 6,3 (clair). Noms `ic_gauge_*` / `ic_nutrient_*` : clairs.
- BUG-101 (U+202F → U+00A0) : sûr. Remplacement à l'affichage seulement, longueur du texte inchangée, idempotent ; les appelants continuent de formater en français. Conséquence pour les tickets d'écran : un test qui cherche le chiffre d'un badge ou d'une jauge doit chercher la version élargie (`NutrientKit.widenThousands(format(...))`), pas la sortie brute du format. La phrase d'état reste celle de l'appelant (non élargie) : l'appelant doit séparer nombre et unité par U+00A0 (sinon « Manque 500 / mL » à la ligne, visible dans la capture à 100 %).
- Mineur, non corrigé : `spotlessApply` remet les constantes d'espace en caractères littéraux invisibles ; leurs points de code sont désormais vérifiés par un test.

### QA
- CA1 à CA4, CA6, CA7 : OK. CA5 (200 %) : OK, y compris avec des valeurs d'ultra (« 12 500 / 18 000 mL »).
- **BUG-104** (majeure) : entre 100 et 130 % de police (jauge encore « dans la forme »), « / 1 500 mL » et « / 1 250 mg » sont rognés par la forme (« ml », « mç ») ; la pastille d'état touche le chiffre « 1 400 ». Tests `@Ignore("BUG-104 …")` dans `NutrientKitComposeQaTest`, capture `059-kit-clair-130.png`. Correctif à décider avec le designer (pas un défaut « sûr » à corriger en QA).
- Tests ajoutés : `NutrientKitQaTest` (8, JVM), `NutrientKitComposeQaTest` (7 dont 2 ignorés pour BUG-104), variante 130 % du catalogue (`NutrientKitCaptureTest`).
- Non vérifié : rendu et animation sur le S25, accord du porteur sur les captures avant / après.
- Build : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` vert (appli 1 145 tests dont 67 ignorés, données 158, moteur 439, 0 échec). Fusion avec develop (061) : aucun conflit de code ; conflit textuel attendu en fin de `docs/tests.md` (§50 de develop et §51 ici) : garder les deux sections dans l'ordre.

### Correction de BUG-104 (développeur, 01/12/2026)
Jauge en ligne dès 115 % de police, ou dès qu'une valeur ne tient pas dans la forme (mesure du chiffre à sa plus petite taille et de « / cible unité ») ; pastille d'état décalée hors du coin et contenu descendu : plus de recouvrement avec le chiffre. Tests `@Ignore` réactivés (attendus adaptés à la décision) et cas 100 / 110 / 115 % ajoutés. Détail dans `docs/tickets/BUG-104-jauge-cible-coupee-police-130.md`.
