# BUG-210 — Carte accompagnateur : « 250 mL » se coupe en « 250 m / L » dans la colonne des produits

- **Statut** : **corrigé** (09/12/2026, développeur, dans la branche du 119)
- **Gravité** : mineure — lisibilité de la carte envoyée à l'accompagnateur (aucun chiffre faux) ; **latente** tant que la natation est masquée
- **Lié à** : 084-g (carte accompagnateur, `CompanionCardScreen.StopRow`), BUG-206 (même écran), 119 / BUG-209 (captures `119-carte-accompagnateur-2h10-seuil-*`)

## Constat
Capture `119-carte-accompagnateur-2h10-seuil-clair.png` (`IntakeCapCaptureTest`, eau libre 2 h 10 Seuil, produits intégrés : 1 bidon + 2 barres de 40 g + 2 pastilles, police 100 %) : chaque arrêt affiche « 250 m » puis « L » à la ligne. En 200 %, la disposition empilée s'applique et « 250 mL » tient sur une ligne.

## Cause (analyse QA)
Ce n'est **pas** un problème d'espace : `companion_drink_ml` est déjà `%1$s mL` (espace insécable). En disposition en ligne (`stacked` faux), la colonne du milieu (`Column(Modifier.weight(1f))`) est prise entre l'heure (36 sp, « 09:00 ») et le bloc des glucides ; avec l'icône de la bouteille et l'écart `targetGap`, il reste moins que la largeur de « 250 mL » en `titleLarge`. Le mot insécable ne peut pas passer à la ligne entier : Compose le coupe au caractère. Une espace insécable ou un `softWrap` ne corrigent donc rien.

`stacked` ne passe à vrai qu'à grande police (`NutrientKit.usesInlineLayout`) ou avec des glucides décimaux (`CompanionPlanModel.hasDecimalCarbs`, BUG-206) : la carte à glucides entiers garde la disposition en ligne, trop étroite.

## Étapes
1. `FUEL_CAPTURES_DIR=<dossier> ./gradlew :app:testDebugUnitTest --tests app.fuel.feature.session.IntakeCapCaptureTest --rerun`.
2. Ouvrir `119-carte-accompagnateur-2h10-seuil-clair.png` (ou `-sombre`).

## Attendu
« 250 mL » (et toute quantité « nombre + unité ») jamais coupé à l'intérieur d'un mot, à 100 % comme à 200 %.

## Obtenu
« 250 m » / « L » sur deux lignes, à chaque arrêt ; « 1 Barre / 40 g » et « 1 Pastille / de sel / 200 mg » sur 2 à 3 lignes.

## Pistes (pour le développeur, avis du designer si la carte change d'allure)
1. Passer en disposition empilée dès qu'un arrêt contient une boisson (ou toujours en eau libre) : même règle que le cas décimal, aucun texte changé.
2. Ou mesurer la ligne (`BoxWithConstraints` / `TextMeasurer`) et empiler quand la quantité la plus longue ne tient pas dans la colonne.
Test : un test d'écran Robolectric qui vérifie que le texte « 250 mL » tient sur une ligne (`TextLayoutResult.lineCount == 1`) à 100 % sur la largeur de référence des captures.

## Correction (09/12/2026, développeur)
Piste 1 : `CompanionCardContent` empile toutes les lignes dès qu'un arrêt tend une boisson (`CompanionPlanModel.hasDrink(stops)` : boisson affichée > 0 mL), comme pour les glucides décimaux (BUG-206) et la grande police. Aucun texte ni aucune autre règle changés ; la carte sans boisson garde la disposition en ligne.
- Test d'écran `CompanionCardDrinkLineTest` (Robolectric, 360 dp, arrêts de la 2 h 10 Seuil : ½ bidon, barre, pastille) : les deux « 250 mL » ont `lineCount == 1` à 100 % et à 200 %. Contre-épreuve : sans `hasDrink`, le test à 100 % est rouge (`CompanionCardDrinkLineTest.kt:101`), celui à 200 % reste vert (déjà empilé).
- `CompanionPlanModelTest` : `hasDrink` vrai avec 250 mL, faux sans boisson ou sous 0,5 mL affiché.
- Captures refaites et relues (`IntakeCapCaptureTest`) : `119-carte-accompagnateur-2h10-seuil-clair.png`, `-sombre.png` (thème clair forcé par l'écran, voulu), `-clair-200.png` : « 250 mL » sur une ligne, « 1 Pastille de sel 200 mg » sur une ligne à 100 %.
