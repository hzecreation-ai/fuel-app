# BUG-120 — Liste segmentée à 200 % : nom de produit coupé au milieu d'un mot à côté du bouton « Ajouter »

- **Statut** : corrigé (02/12/2026)
- **Gravité** : mineure (lisibilité en grande police, aucune perte de fonction)
- **Lié à** : 066 (CA5 ; bibliothèque « Ajouter des produits »), kit (`SegmentedGroup.kt` : `SegmentLayout.MinTextWidth`, `SegmentRow`), probablement 073 (liste des produits) et tout écran qui pose un élément de fin large à côté d'un titre
- **Trouvé par** : revue + QA du 066 (02/12/2026), test `FuelingJQaTest` QA-066-01b (ignoré en attendant le correctif)

## Étapes
1. Téléphone de 360 dp de large, police du système à 200 %.
2. Composer le ravito ; descendre à « Ajouter des produits » (bibliothèque), avec un produit au nom long (« Barre énergétique amande abricot sans gluten format XXL ») ou simplement « Bidon 500 mL boisson 60 g/L ».

## Attendu
Aucun mot coupé à 200 % (règle de la consigne J, CA5 du 066).

## Obtenu
Le bouton tonal « Ajouter » reste à droite du nom tant qu'il laisse **96 dp** au texte (`SegmentLayout.MinTextWidth`, fixe). À 200 % (`titleSmall` à 32 sp), 96 dp ne contiennent que 4 à 5 lettres : les mots sont coupés par le moteur de texte :
```
200 % : « Barre énergétique amande abricot sans gluten format XXL » : coupé « Barre énergé|tique … »
200 % : « Barre énergétique amande abricot sans gluten format XXL » : coupé « … amand|e abricot … »
200 % : « Bidon 500 mL boisson 60 g/L » : coupé « Bidon 500 mL boisso|n 60 g/L »
```
Les lignes du plan (compteur) ne sont pas touchées : leur compteur passe déjà sous le nom.

## Piste
Faire grandir la largeur minimale du texte avec la police (ex. `MinTextWidth × fontScale` au point d'appel de `trailingBelow`, ou un seuil propre à la grande police), pour que l'élément de fin passe sous le titre. Changement du kit : vérifier les autres écrans qui utilisent `SegmentedItem` avec un élément de fin (065, 073…). Réactiver ensuite QA-066-01b.

## Correction (développeur, 02/12/2026)
Même cause que celle corrigée par la QA du 065 dans `SegmentRow` (le texte garde au moins la largeur de son mot le plus long, sinon l'élément de fin passe dessous) : correction récupérée en fusionnant `origin/feature/065-resultat-et-detail-du-calcul` (commit 74d7451), sans réécriture. `FuelingJQaTest` QA-066-01b réactivé et vert. Capture : `docs/captures/066-apres-bibliotheque-sombre-200.png` (« Ajouter » passe sous le nom).
