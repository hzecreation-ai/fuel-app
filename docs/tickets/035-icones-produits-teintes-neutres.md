# Ticket 035 — Icônes des produits : couleurs d'accent sans signification d'état

- **Statut** : terminé — fusionné dans develop (PR #26, 30/11/2026)
- **Taille** : S
- **Dépendances** : 032 (icône produit)

## Besoin
Au 032, les couleurs d'accent « ocre » et « rouge » des icônes de produits reprennent les couleurs d'état « sous la cible » et « erreur ». Une pastille rouge dans les horaires ou sur l'accueil peut donc se lire comme une alerte. Le porteur a choisi de les remplacer par **deux teintes neutres propres aux icônes**, par exemple bleu canard et prune, qui n'ont aucun sens d'état.

## Critères d'acceptation
- [x] CA1 : deux nouvelles teintes dédiées aux icônes dans la palette (`docs/design/principes.md`), en clair et en sombre. Contraste ≥ 3:1 pour le pictogramme et ≥ 4,5:1 sur la pastille teintée. Elles doivent rester distinctes des couleurs d'état et de l'ambre « ravito ».
- [x] CA2 : les valeurs `OCHRE` et `RED` déjà enregistrées restent lisibles et s'affichent avec les nouvelles teintes, sans migration destructive. Renommer l'enum est possible, en gardant la lecture des anciens noms (base, instantanés JSON, export 017).
- [x] CA3 : la grille de l'éditeur de produit montre les nouvelles teintes, avec des libellés à jour.
- [x] CA4 : tests (lecture des anciens noms, contrastes) ; captures `docs/captures/035-*.png`.

## Réalisation (developpeur)
- **Choix des noms (CA2)** : l'enum est **renommée** `OCHRE` → `TEAL` (bleu canard) et `RED` → `PLUM` (prune), avec un **alias de lecture** (`ProductAccent.LEGACY_NAMES`) dans `ProductAccent.fromName`, le point de lecture unique des convertisseurs Room, de `ProductSnapshot.accent` et de l'import 017. Pourquoi : garder `RED` pour une teinte prune laisserait dans le code un nom trompeur (risque de le réutiliser comme couleur d'alerte) ; l'alias coûte une ligne, sans migration ni changement de schéma (la base reste en v6). Les anciennes valeurs restent telles quelles en base et dans les instantanés JSON (aucune réécriture) et s'affichent avec les nouvelles teintes ; les nouveaux enregistrements, instantanés et exports écrivent `TEAL` / `PLUM`. Limite assumée : un export récent relu par une version antérieure au 035 montrerait ces deux accents en vert (lecture tolérante du 032), sans erreur.
- **Palette (CA1)** : `FuelPalette.iconTeal` / `iconPlum` (`ui/theme/Theme.kt`) : clair `#00677F` / `#7B3A6E`, sombre `#6FCFEA` / `#DDA6E0`. Contrastes calculés et documentés dans `docs/design/principes.md` (section « Couleurs d'accent des icônes de produits ») : pictogramme ≥ 6,1:1 sur carte et fond, ≥ 4,9:1 sur la pastille teintée (14 %) ; plus de 30° de teinte du vert, de l'ambre « ravito », de « sous la cible » et de « erreur ».
- **Éditeur (CA3)** : `ProductIconBadge.kt` (`labelRes`, `color`) et libellés « Bleu canard » / « Prune » (`strings_products.xml`, `product_accent_teal` / `product_accent_plum` remplacent ochre / red).
- **Tests (CA4)** : `data/…/db/ProductAccentLegacyTest` (alias, convertisseurs, lignes `OCHRE` / `RED` en base, instantané ancien relu sans réécriture, export 017 avec anciens noms importé) ; `app/…/ui/components/ProductAccentColorTest` (contrastes 3:1 et 4,5:1 sur carte et fond, clair et sombre ; écart de teinte ≥ 30° avec les couleurs d'état et l'ambre ; quatre couleurs distinctes). Tests existants passés aux nouveaux noms.
- **Captures** : `ProductIconCaptureTest` produit `docs/captures/035-teintes-clair.png` et `035-teintes-sombre.png` (non versionnées) ; le texte des captures suit désormais la couleur du thème (titres illisibles en sombre dans les captures 032, artefact du banc de capture seulement).
- Hors périmètre non modifié : `HomeRedesignCaptureTest` passe encore les chaînes `"RED"` / `"OCHRE"`, lues via l'alias.

## Comment tester
- `./gradlew spotlessCheck lint test assembleDebug` (JBR d'Android Studio).
- Captures : `FUEL_CAPTURES_DIR=<repo>/docs/captures ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.products.ProductIconCaptureTest"`.
- Sur appareil : un produit enregistré en « Ocre » / « Rouge » avant mise à jour s'affiche en bleu canard / prune (liste, horaires, accueil) ; l'éditeur propose Vert, Bleu canard, Prune, Ardoise.
