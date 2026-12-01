# Ticket 059 — Kit J (2/3) : formes de nutriment, badges, jauges, pastille de produit (P3)

- **Statut** : à faire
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
- `ProductIconBadge` (existant) : forme du nutriment principal du produit au lieu du disque ; nutriment principal calculé par une fonction pure testée (`ProductType` et valeurs par unité ; règle proposée : boisson et eau → arche, pastille de sel → gemme, sinon fleur ; à confirmer par le PO dans ce ticket). Accent conservé (Q4). Signature et sémantique (`ShownProductIcon`, description) inchangées.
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

## Captures et validation du porteur
- Catalogue montré au porteur avec 058 et 060.
- **Effet visible** : les pastilles de produit changent de forme sur tous les écrans (ravito, horaires, produits, séance en cours). Captures avant / après de la liste des produits et du ravito → `docs/captures/059-*.png` ; installation sur le S25 ; accord du porteur noté ici avant le merge.
