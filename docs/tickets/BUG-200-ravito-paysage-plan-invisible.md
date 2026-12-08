# BUG-200 — « Composer le ravito » en paysage (et sur petit écran) : la zone du plan a 0 dp de haut

- **Statut** : **en revue** (07/12/2026) — ouvert le 07/12/2026 par la QA (étude de BUG-198) ; **confirmé par le porteur sur son Galaxy S25** le 07/12/2026 (paysage : ni plan ni « Réinitialiser », pas de défilement) ; correction recommandée par l'architecte retenue par le porteur (rotation gardée)
- **Gravité** : majeure (confirmée sur appareil : écran de composition inutilisable en paysage).
- **Lié à** : BUG-198 (§ « Mesures du 07/12 », tests 4–12 de l'option B)

## Constat
L'écran « Composer le ravito » (`FuelingRoute`) garde fixes en haut la barre, le titre « Où en est le plan », la légende et les trois jauges, et en bas l'action flottante « Enregistrer ». Seul le milieu défile. Quand la hauteur disponible est faible, l'en-tête fixe et l'action flottante prennent toute la hauteur et la zone défilante tombe à **0 dp** : rien du plan n'est visible ni atteignable par défilement.

Géométrie relevée sous Robolectric (arbre sémantique, session course 1 h 30, un gel au plan) :

| Écran | Mode graphique | En-tête fixe | Action flottante | Zone défilante |
|---|---|---|---|---|
| Paysage 780 × 360 dp | `NATIVE` | 0–292 dp (jauges sur une rangée, 116–280) | 292–348 dp | 292–292 : **0 dp** |
| Paysage 780 × 360 dp | `LEGACY` | même résultat : 6 tests de `FuelingScreenTest` sur 8 échouent | | |
| Portrait 320 × 470 dp | `NATIVE` | 0–468 dp (jauges sur 2 rangées, 116–456) | hors écran | 468–468 : **0 dp** |
| Portrait 360 × 780 dp | `NATIVE` | — | — | utilisable (les 8 tests de `FuelingScreenTest` passent) |

Le défaut en paysage ne dépend donc pas du mode de rendu. L'appli ne verrouille pas l'orientation (aucun `screenOrientation` dans le manifeste) et la rotation est testée (`FuelingResetQaTest` « rotation keeps the reset button… »).

## Étapes (essai temporaire, non commité)
1. Dans `app/src/test/kotlin/app/fuel/feature/fueling/FuelingScreenTest.kt`, remplacer `@Config(sdk = [36])` par `@Config(sdk = [36], qualifiers = "w780dp-h360dp-land")`.
2. `./gradlew :app:testDebugUnitTest --tests "*.FuelingScreenTest"` (en `LEGACY` comme en `NATIVE`).
3. Sur appareil : ouvrir une séance planifiée → « Composer le ravito », tourner le téléphone en paysage.

## Attendu
En paysage sur un téléphone courant (≈ 360 dp de haut, barre d'état comprise), le plan et la liste des produits restent atteignables (par exemple en-tête qui défile avec le contenu, ou jauges compactes en paysage / faible hauteur).

## Obtenu
Sous Robolectric : zone défilante de 0 dp ; « is not displayed » sur les lignes du plan et les messages, délais dépassés sur les clics (« Proposer un plan », « Réinitialiser »). Sur appareil : **non vérifié** (pas d'appareil branché pendant l'étude).

## Piste
À trancher avec le designer UX : faire défiler l'en-tête des jauges avec le plan quand la hauteur est faible (seuil de hauteur disponible), ou jauges en version compacte en paysage. Ajouter un test en `w780dp-h360dp-land` qui vérifie qu'une ligne du plan et « Réinitialiser » sont atteignables.

## Avis de l'architecte (07/12/2026)

### 0. D'abord confirmer sur le S25
Préalable à toute réalisation : sur le S25 (réglages d'affichage habituels du porteur), ouvrir « Composer le ravito » d'une séance planifiée, passer en paysage, et noter si le plan et « Réinitialiser » sont atteignables ; idem à 200 % de police. Ordre de grandeur attendu : un S25 fait environ 384 dp de large en portrait, soit environ 384 dp de haut en paysage **avant** barre d'état et barre de navigation, donc 330 à 360 dp utiles : l'en-tête mesuré sous Robolectric (292 dp + 56 dp d'action) ne laisse rien. Le défaut est donc probable mais doit être vu. Capture jointe à la fiche. Si non reproduit, la gravité redevient mineure et le ticket peut attendre.

### 1. Direction de correction recommandée : étendre la règle d'épinglage existante à la hauteur
- L'écran a **déjà** le mécanisme : `FuelingGaugeModel.pinGauges(fontScale)` décide si les jauges sont épinglées (en-tête fixe de `SubScreen`) ou défilent avec le plan (cas des grandes polices, `FuelingScreens.kt` l. 235-247). La correction la plus simple et la plus cohérente est d'y ajouter la **hauteur de la fenêtre** : jauges épinglées seulement si la police le permet **et** si la hauteur est suffisante ; sinon elles défilent avec le plan, exactement comme à 200 %. Aucun nouveau composant, aucun nouveau rendu à inventer : en hauteur faible, l'écran ressemble à l'écran actuel en grande police, déjà validé.
- **Seuil** : 480 dp de hauteur de fenêtre, soit la limite de la classe de hauteur « compacte » de Material (`WindowHeightSizeClass.COMPACT` < 480 dp). Un téléphone en paysage est sous le seuil ; tout téléphone en portrait est au-dessus. La valeur est une constante nommée et testée dans `FuelingGaugeModel` (fonction pure `pinGauges(fontScale, windowHeightDp)`), modifiable si le designer UX préfère autre chose.
- **Source de la hauteur** : la hauteur de la fenêtre lue dans Compose (`LocalWindowInfo.current.containerSize` converti en dp, ou `LocalConfiguration.current.screenHeightDp`), **sans** ajouter la bibliothèque `material3-adaptive` / `WindowSizeClass` pour une seule comparaison. Si d'autres écrans ont un jour besoin de classes de taille, on introduira alors la bibliothèque par un ADR.
- L'action flottante « Enregistrer » reste en bas (56 dp) : en paysage il reste environ 200 à 250 dp de zone défilante, ce qui suffit pour lire et agir. À confirmer par le designer UX.
- **Option écartée pour l'instant** : jauges « compactes » propres au paysage. Elle demande une maquette, un nouveau rendu du kit nutriments et ses tests, pour un usage rare (composer son ravito téléphone couché). À reconsidérer seulement si le designer UX ou le porteur trouvent le rendu « jauges qui défilent » insuffisant.
- Hors champ : le verrouillage de l'orientation en portrait (rejeté : contournement, et la rotation est déjà prise en charge et testée ailleurs).

### 2. Validation
Le designer UX valide le rendu en paysage (capture clair / sombre, police 100 % et 200 %) et le porteur le confirme sur le S25 **avant** fusion. Pas d'ADR : décision locale à un écran, consignée ici et dans la fiche du designer.

### 3. Critères d'acceptation proposés — taille **S** (une demi-journée hors validation)
1. Fenêtre de hauteur < 480 dp (ex. `w780dp-h360dp-land`), police 100 % : les jauges ne sont plus épinglées ; une ligne du plan, « Proposer un plan », « Réinitialiser » et la liste des produits à ajouter sont atteignables par `performScrollTo()` et cliquables ; « Enregistrer » reste visible.
2. Portrait 360 × 780 dp à 100 % : comportement inchangé (jauges épinglées) ; à 200 % : inchangé (jauges en lignes, défilent).
3. Test unitaire de la fonction pure : épinglé seulement si police sous le seuil existant **et** hauteur ≥ 480 dp (bornes 479 / 480 testées).
4. Nouveau test Compose en paysage (classe dédiée, en rendu `NATIVE`, écran fixé explicitement) ; **contre-épreuve** : seuil de hauteur neutralisé ⇒ le test échoue (zone défilante à 0 dp), puis rétabli.
5. Rotation : l'état du plan non enregistré est conservé au passage portrait ↔ paysage (le test existant de `FuelingResetQaTest` reste vert, plus un cas « plan modifié puis rotation »).
6. Vérifié sur le S25 en paysage par le porteur (capture dans la fiche).
7. Signalé, non exigé : un tour rapide de la QA sur le S25 en paysage des autres écrans à éléments fixes (séance en cours, horaires) ; tout défaut trouvé fait l'objet d'une fiche séparée.

## Critères d'acceptation (avis de l'architecte, retenus par le porteur le 07/12/2026)
- [x] 1. Fenêtre < 480 dp de haut (`TestScreens.PHONE_LANDSCAPE`, 780 × 360 dp), police 100 % : jauges non épinglées ; une ligne du plan, « Proposer un plan », « Réinitialiser » et les produits à ajouter atteints par `performScrollTo()` et cliqués ; « Enregistrer » visible et entier.
- [x] 2. Portrait 360 × 780 dp : 100 % inchangé (jauges épinglées) ; 200 % inchangé (jauges en lignes, défilent).
- [x] 3. Fonction pure `pinGauges(fontScale, windowHeightDp)` testée (bornes 479 / 480).
- [x] 4. Test Compose paysage dédié (`FuelingLandscapeTest`, rendu `NATIVE`, écran nommé) ; contre-épreuve consignée (seuil neutralisé ⇒ rouge).
- [x] 5. Rotation : `FuelingResetQaTest` « rotation keeps the reset button… » vert ; cas « plan modifié puis rotation » ajouté (en paysage).
- [ ] 6. Vérifié sur le S25 en paysage par le porteur (capture dans la fiche) — **à faire** avant fusion, avec l'avis du designer UX sur les captures.
- [ ] 7. (signalé, non exigé) Tour de la QA sur le S25 en paysage des autres écrans à éléments fixes.

## Réalisation (07/12/2026, branche `fix/200-ravito-paysage`)

### Ce qui change
- `FuelingGaugeModel.pinGauges(fontScale, windowHeightDp)` : jauges épinglées seulement si la police les laisse trois de front (règle existante, < 115 %) **et** si la fenêtre fait au moins `PIN_MIN_WINDOW_HEIGHT_DP` = 480 dp de haut (limite de la hauteur « compacte » Material). Hauteur pas encore mesurée (0) : la police seule décide (pas de saut au premier affichage en portrait).
- `FuelingScreens.kt` : hauteur de la fenêtre lue par `LocalWindowInfo.current.containerSize` convertie en dp (pas de bibliothèque `material3-adaptive`, pas de `Configuration.screenHeightDp` que lint signale) ; `GaugesBlock(state, pinned)` : l'épinglage ne décide plus que de la marge haute ; la disposition (trois de front / en lignes) suit la seule police. En paysage à 100 %, les jauges gardent donc leur rendu habituel (trois de front) mais défilent avec le plan ; à 200 % rien ne change (en lignes, dans le défilement). Aucun nouveau rendu.
- À l'écran : en paysage, la barre du haut et « Enregistrer le plan » restent fixes ; tout le reste (cibles, « Où en est le plan », jauges, plan, « Réinitialiser », modèles, produits à ajouter) défile dans une zone d'environ 230 dp sous Robolectric (0 dp avant). Le petit écran portrait de 470 dp de haut (même défaut, relevé par la QA) est couvert par la même règle. En portrait ≥ 480 dp : rien ne change.
- Orientation non verrouillée. Accessibilité minimale inchangée (libellés, cibles ≥ 48 dp vérifiées en paysage pour « Réinitialiser » et l'ajout de produit).

### Tests
- `FuelingGaugeModelTest` : bornes 479 / 479,9 / 480, paysage 384 et 360 dp, police 200 % en fenêtre haute et basse, hauteur 0.
- `FuelingLandscapeTest` (nouveau, rendu `NATIVE`) : paysage 100 % (zone défilante ≥ 150 dp, plan / « + » d'une ligne / « Réinitialiser » / ajout d'un produit atteints et cliqués, « Enregistrer » entier dans l'écran) ; paysage 100 % jauges trois de front et non épinglées ; portrait 100 % jauges épinglées ; paysage 200 % ; plan modifié puis recréation (rotation émulée par `StateRestorationTester`, `RuntimeEnvironment.setQualifiers` recréant l'activité de test sans son contenu Compose).
- `TestScreens.PHONE_LANDSCAPE` = `w780dp-h360dp-land`.
- Contre-épreuves (mutations temporaires du code de l'appli, retirées) : voir `docs/tests.md` § 114.
- Vérification complète verte : app 2 266 tests (165 ignorés), data 190 (1), engine 494, network 143, 0 échec ; spotless, lint, assemblage debug.

### Captures (avis du designer UX)
`FuelingLandscapeCaptureTest` : `FUEL_CAPTURES_DIR=<worktree>/docs/captures ./gradlew :app:testDebugUnitTest --tests "*.FuelingLandscapeCaptureTest" --rerun` ⇒ `200-paysage-{100,200}-{haut,plan,produits}-{clair,sombre}.png` (780 × 360 dp, xxhdpi, sans barres système : sur le S25 la hauteur utile est un peu plus faible).

### Comment tester sur le S25
Séance planifiée → « Composer le ravito », tourner le téléphone : le contenu défile sous la barre, les jauges partent avec lui, « Proposer un plan » puis « Réinitialiser » et la liste des produits sont atteignables ; « Enregistrer le plan » reste en bas. Revenir en portrait : jauges de nouveau épinglées, plan non enregistré conservé. Refaire à 200 % de police.

### Autres écrans (CA7, lecture du code)
`SubScreen(header = …)` n'est utilisé que par cet écran : aucun autre écran n'a d'en-tête fixe en plus de la barre. Les autres sous-écrans à action flottante (horaires, ressenti, détail d'une séance Intervals.icu, produit, réglages, nouvelle séance, résultat, modification de séance) n'ont que la barre (56 dp) et l'action (≈ 56-80 dp) fixes : environ 220 dp défilent en paysage. La séance en cours défile entièrement. Pas de défaut du même type trouvé ; non vérifié sur appareil.

## Revue et QA (08/12/2026)
**Verdict : favorable**, sous réserve des CA6 (S25 du porteur) et de l'avis du designer UX sur les captures. Détail : `docs/tests.md` § 115.
- Code : règle juste et minimale ; portrait 100 % et 200 % strictement inchangés (même épinglage, même disposition) ; `LocalWindowInfo.containerSize` est la bonne source (taille de fenêtre, suit l'écran partagé, relue à chaque composition). Aucun test existant affaibli.
- Ajout QA : `FuelingLandscapeTest` « the pinning follows a window height change within the same composition » (780 → 360 → 780 dp sans recréation, plan conservé) ; c'est le seul test qui attrape une hauteur figée à la première composition.
- Contre-épreuves : ancienne règle (3 rouges, rejouée), seuil à 360 dp (3 + 1 rouges), largeur au lieu de hauteur (5 rouges), hauteur figée (1 rouge, test QA).
- Autres écrans (CA7, Robolectric en `w780dp-h360dp-land`, essai non commité) : horaires, ressenti, modification de séance, nouvelle séance, éditeur de produit, séance en cours, résultat : tout le contenu reste atteignable par défilement ; aucun défaut du type BUG-200, pas de nouvelle fiche. Sur le résultat, les blocs « visibles sans défiler » (exigence portrait) sont naturellement sous le pli en paysage.
- Suite complète verte (app 2 267, 165 ignorés, 0 échec sur 2 passes `--rerun`), lint, spotless, assemblage debug et release.

## Avis du designer UX (08/12/2026)
Rendu en paysage **acceptable** en clair et en sombre, à 100 % et 200 % (12 captures 780 × 360 dp) : environ 224 dp de zone défilante (deux lignes du plan avec « Réinitialiser »), hiérarchie conservée, marges de 16 dp, rien de coupé, contrastes AA et cibles ≥ 48 dp respectés. **Aucun défaut bloquant.**

À vérifier par le porteur sur le S25 : bouton « Enregistrer le plan » entier (barre de navigation), trou de la caméra dans les deux sens de rotation, une ligne du plan visible sans défiler, « Proposer un plan », « Réinitialiser » et ajout d'un produit atteignables, gêne éventuelle à ne plus voir les jauges pendant l'édition, retour en portrait sans perte, police au maximum et thème sombre.

Pour plus tard (non bloquant) : jauges invisibles pendant l'édition en paysage (piste : bande de jauges compactes, à maquetter si le porteur le juge gênant) ; teinte de la barre du haut au défilement (Material 3, comme en portrait) ; « Réinitialiser » en partie sous le dégradé ; captures avec un plan rempli et une ligne de produit.

## Essai du porteur sur le S25 (08/12/2026)
En paysage, police normale : « Enregistrer le plan » entier ; caméra sans gêne ; plan, « Proposer un plan », « Réinitialiser » et ajout d'un produit atteignables ; ne plus voir les jauges pendant l'édition ne gêne pas ; retour en portrait sans perte. **Remarque** : sans défiler, aucune ligne du plan n'est visible (il faut défiler pour la voir) — accepté en l'état, piste pour plus tard avec les jauges compactes en paysage. Police au maximum et thème sombre : non essayés (jugé non important par le porteur).
