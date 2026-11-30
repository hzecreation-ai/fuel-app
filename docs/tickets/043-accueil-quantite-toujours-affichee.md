# Ticket 043 — Accueil : quantité de chaque produit du plan toujours affichée, même « ×1 »

- **Statut** : en revue — demande du porteur (30/11/2026)
- **Taille** : XS
- **Dépendances** : 031 (rangée d'icônes des produits du plan)

## Besoin (porteur)
Sur la carte d'une séance prévue avec son ravito, **la quantité de chaque produit doit apparaître, même quand elle vaut 1**. Le 031 n'affichait aucun badge pour une seule unité.

## Critères d'acceptation
- [x] CA1 : chaque icône de la rangée porte son badge de quantité : « ×1 », « ×3 », « ×0,5 »… Une boisson garde son volume en mL (règle du 028).
- [x] CA2 : la disposition adaptative à la largeur (BUG-035) tient compte du badge « ×1 » : la rangée reste sur une ligne et « +N » reste juste.
- [x] CA3 : le texte lu par l'accessibilité donne aussi la quantité 1.
- [x] CA4 : tests mis à jour (la règle « pas de badge pour 1 » du 031 est remplacée) ; capture `docs/captures/043-*.png`.

## Réalisation (développeur)
- `PlanPreview.kt` : `PlanPreviewItem.badge` renvoie toujours une quantité — `Units(1.0)` pour une seule unité (« ×1 »), `Millilitres` pour une boisson (inchangé, ticket 028). `PlanQuantity.None` est supprimé : chaque icône porte son badge, le texte d'accessibilité donne la quantité de chaque produit (« Gel citron ×1 »).
- Disposition (BUG-035) : `fittingCount` est inchangé ; la largeur du badge « ×1 » est désormais mesurée comme les autres (elle reste sous les 40 dp de l'icône), la rangée reste sur une ligne et « +N » compte les produits restants.
- Tests : `PlanPreviewTest` (« 043 badge always tells the quantity… »), `PlanPreviewQaTest` (boisson sans volume utilisable, 1 unité → « ×1 »), `HomePlannedCardTest` (description « … Pastille sel ×1 »), `HomePlannedCardQaTest` (« ×1 » présent, descriptions avec « ×1 », nouveau test 360 dp : 7 produits à ×1, un badge par icône, « +N » juste et sur la ligne).
- Captures : `HomeRedesignCaptureTest` → `docs/captures/043-accueil-clair.png`, `043-accueil-sombre.png`, `043-accueil-360dp.png` (« Gel caféine ×1 » ; à 360 dp, 4 icônes + « +2 » sur une ligne).
- `spotlessCheck lint test assembleDebug` : vert.

## Comment tester
1. Compose un ravito avec un produit à 1 unité (ex. 1 gel), un à 3 et une boisson à 1 contenant ; enregistre.
2. Accueil : badges « ×1 », « ×3 » et « 500 mL » sous les icônes.
3. Avec 6 produits ou plus sur un écran de 360 dp : rangée sur une ligne, « +N » juste.
4. Auto : `./gradlew test --tests "app.fuel.feature.home.*"` ; captures : `FUEL_CAPTURES_DIR=<dossier> ./gradlew :app:testDebugUnitTest --tests "*HomeRedesignCaptureTest"`.
