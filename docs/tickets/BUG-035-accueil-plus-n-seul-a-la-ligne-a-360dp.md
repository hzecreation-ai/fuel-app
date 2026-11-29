# BUG-035 — Accueil : la pastille « +N » passe seule sur une seconde ligne sur un écran de 360 dp

- **Statut** : corrigé (ticket 031, 29/11/2026) — trouvé en QA du ticket 031 (29/11/2026), branche `feature/031-accueil` (286bf13)
- **Gravité** : mineure (cosmétique : aucune information perdue, la carte s'allonge d'une ligne)
- **Lié à** : 031 (CA1, rangée d'icônes du plan)

## Étapes
1. Téléphone de largeur 360 dp (largeur courante des Galaxy S en zoom d'affichage par défaut, à confirmer sur le S25 du porteur).
2. Séance prévue avec un plan d'au moins **6 produits** différents.
3. Ouvrir l'accueil.

## Attendu
Les 5 icônes et la pastille « +N » tiennent sur une seule ligne (rangée d'icônes, CA1).

## Obtenu
Les 5 icônes occupent la ligne, la pastille « +1 » passe **seule** à la ligne suivante, sous la 1ʳᵉ icône (capture QA en 360 dp, clair). À 411 dp (captures `031-*.png` du développeur) tout tient sur une ligne, d'où le défaut non vu.

Calcul : largeur utile de la carte à 360 dp = 360 − 2 × 16 (marges) − 2 × 16 (padding de la carte) = **296 dp** ; 6 pastilles de 40 dp + 5 espaces de 12 dp = **300 dp** (davantage avec un badge large comme « 1 500 mL », qui élargit sa colonne).

Sortie du test (`HomePlannedCardQaTest`, retirer `@Ignore`, `qualifiers = "w360dp-h740dp"`) :
```
HomePlannedCardQaTest > on a 360 dp screen plus N stays on the line of the icons FAILED
    java.lang.AssertionError at HomePlannedCardQaTest.kt:218
```
(« +1 » : top 274 dp ; icônes : 188–228 dp.)

## Piste
Calculer le nombre d'icônes affichées selon la largeur disponible (`BoxWithConstraints`, « +N » réservant sa place), ou réduire l'espacement (8 dp) / la taille des pastilles sur écran étroit, ou `Row` sans retour à la ligne avec un `MAX_ICONS` adapté. Revoir aussi l'espacement irrégulier dû aux badges larges (« 1 500 mL »).

## Test
`app/src/test/kotlin/app/fuel/feature/home/HomePlannedCardQaTest.kt` — `on a 360 dp screen plus N stays on the line of the icons` (`@Ignore("BUG-035 …")`, à réactiver).

## Correction (développeur, 29/11/2026)
- `PlanIconsRow` (`feature/home/PlanPreview.kt`) n'utilise plus de `FlowRow` : la rangée tient **toujours sur une ligne**. Le nombre d'icônes affichées est calculé selon la largeur disponible (`BoxWithConstraints`) par `PlanPreviews.fittingCount` (pur) : largeur de chaque icône badge compris (texte du badge mesuré avec `TextMeasurer`, sans être composé), espaces, et place de la pastille « +N » réservée dès qu'un produit reste caché. Au plus 5 icônes, au moins une.
- Espacement entre icônes ramené de 12 à 8 dp : à 360 dp, 5 icônes + « +1 » = 280 dp ≤ 296 dp ; avec des badges larges (« 1 500 mL »), une icône de moins et « +N » augmenté d'autant.
- Tests : `HomePlannedCardQaTest` « on a 360 dp screen plus N stays on the line of the icons » réactivé (vert) ; `PlanPreviewTest` « BUG-035 … » (cas limites de `fittingCount`). Capture : `docs/captures/031-accueil-360dp.png` (4 icônes + « +2 » sur une ligne).
