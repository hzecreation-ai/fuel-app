# BUG-104 — Jauge : « / cible unité » coupée par la forme entre 100 et 130 % de police

- **Statut** : corrigé (développeur, 01/12/2026, branche 059) — constaté en revue + QA du ticket 059 (PR #73), 01/12/2026
- **Gravité** : majeure (une valeur affichée est amputée : « mL » lu « ml », « mg » coupé ; avec une cible à 5 chiffres, c'est le nombre lui-même qui peut être coupé). Contraire à la règle commune du §2 de `docs/design/024-j-specs.md` (« aucune ellipse sur un nombre ») ; CA5 ne teste que 200 %, d'où le trou.
- **Lié à** : ticket 059 (`ShapeGauge`), §2 ligne `ShapeGauge`, §3.7 CA5 ; adoption au ticket de l'écran ravito

## Étapes
1. Branche 059. Police du téléphone à 130 % (réglage Android courant : « Grande »), écran de 360 dp.
2. Afficher `ShapeGauge(WATER, 1000.0, 1500.0, Below, "1 000", "1 500", "mL", …)` et `ShapeGauge(SODIUM, 1400.0, 1250.0, Above, "1 400", "1 250", "mg", …)`.
   Reproductible : `FUEL_CAPTURES_DIR=<dossier> ./gradlew :app:testDebugUnitTest --tests "app.fuel.ui.components.NutrientKitCaptureTest"` → `059-kit-clair-130.png` (variante ajoutée par la QA), section « Jauges ».
3. Tests automatiques (en `@Ignore("BUG-104 …")`, à réactiver après correction) : `NutrientKitComposeQaTest` → `at 130 percent ordinary gauge targets are not cut`, `at 130 percent gauges keep figures inside the shape without overflow`.

## Attendu
Le chiffre et « / 1 500 mL » restent entiers dans la forme tant que l'échelle de police est ≤ 130 % (au-delà, la présentation en ligne prend le relais), comme à 100 %.

## Obtenu
- Capture à 130 % : « / 1 500 ml » (le « L » est rogné par le bord de l'arche, se lit « ml ») ; « / 1 250 mç » (le « g » est coupé par le bord de la gemme). Même défaut sur la jauge vide (« / 1 500 ml »).
- Tests : `« / 1 500 mL » : déborde en hauteur`, `« / 1 250 mg » : déborde en hauteur` ; avec des cibles d'ultra (« / 18 000 mL », « / 12 000 mg ») idem.
- Constat voisin, même cause : à 130 %, la pastille d'état (28 dp, en haut à droite) recouvre le haut du dernier chiffre de « 1 400 » (lisible mais touché).

## Cause probable
Dans `ShapeGauge.GaugeFigures`, la ligne « / cible unité » est en `bodySmall` sur une ligne (`maxLines = 1`, `softWrap = false`), sans réduction automatique : à 130 % (14 sp → 18,2), « / 1 500 mL » dépasse la largeur utile (100 dp − 2 × 8) puis est découpée par `clip(shape)`. Le chiffre, lui, se réduit (`FitFigure`).

## Pistes (à trancher par le designer, pas un correctif « sûr »)
- Abaisser la bascule en ligne de la **jauge** (ex. > 115 %) ; ou
- autoriser « / cible » sur deux lignes (« / 1 500 » puis « mL ») ; ou
- réduire la ligne « / cible » sous 14 sp effectifs à partir de 115 % (contraire au plancher de 14 sp du §1.3) ; ou
- mettre la cible hors de la forme (sous le nom).
Dans tous les cas : réactiver les deux tests `@Ignore` et ajouter 115 % aux cas testés.

## Décision et correction (01/12/2026)
**Décision** (chef de projet, par délégation du porteur) : la jauge passe en présentation « en ligne » **dès 115 %** de police (au lieu de 130 % ; les badges gardent 130 %) ; à toute taille, la ligne de cible doit tenir dans la forme sans rognage, sinon la jauge passe en ligne ; la pastille d'état ne doit pas toucher le chiffre.

**Correction** (`ShapeGauge.kt`, `NutrientKitModel.kt`) :
- `NutrientKit.GAUGE_INLINE_FONT_SCALE = 1.15f` et `usesGaugeInlineLayout(fontScale)` (≥ 115 %, testé en JVM) ;
- avant de dessiner dans la forme, la jauge mesure le chiffre à sa plus petite taille (`figureDay`) et « / cible unité » (taille fixe, plancher de 14 sp du §1.3) : si l'un dépasse la largeur utile (100 − 2 × 8 dp), présentation en ligne (ex. cible à 6 chiffres à 100 %) ;
- pastille d'état décalée de 8 dp vers l'extérieur du coin (à cheval, comme le rendu J) et contenu descendu de 8 dp : aucun recouvrement entre la pastille et le chiffre à 100 et 110 % (testé sur les boîtes).

**Tests** (`NutrientKitComposeQaTest`) : les deux `@Ignore` sont retirés. Leurs assertions « encore dans la forme à 130 % » sont remplacées par l'attendu de la décision (présentation en ligne à 130 %, valeurs entières) ; ajoutés : bascule à 115 %, cible entière et pastille dégagée à 100 et 110 %, cible trop large → en ligne. Captures régénérées : `059-kit-{clair,sombre}.png`, `059-kit-clair-130.png`, `059-kit-{clair,sombre}-200.png`.
