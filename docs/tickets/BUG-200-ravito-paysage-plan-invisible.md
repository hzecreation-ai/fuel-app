# BUG-200 — « Composer le ravito » en paysage (et sur petit écran) : la zone du plan a 0 dp de haut

- **Statut** : ouvert (07/12/2026, trouvé par la QA pendant l'étude de BUG-198) — non corrigé, **à confirmer sur appareil**
- **Gravité** : majeure si confirmée sur téléphone en paysage (écran de composition inutilisable : plan, « Réinitialiser », produits à ajouter inaccessibles), mineure sinon (écrans de 470 dp de haut ou moins, rares).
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
