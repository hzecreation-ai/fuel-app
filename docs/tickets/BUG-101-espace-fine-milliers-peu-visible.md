# BUG-101 — Google Sans Flex : l'espace fine des milliers (U+202F) se voit à peine (« 1 500 mL » lu « 1500 mL »)

- **Statut** : ouvert, à décider par le designer — constaté au ticket 057 (PR #70), confirmé en revue + QA le 01/12/2026
- **Gravité** : mineure (aucune erreur de lecture du nombre : le séparateur décimal est la virgule ; c'est un défaut de lisibilité et de conformité au §1.3)
- **Lié à** : `docs/design/024-j-specs.md` §1.3 (« Milliers : espace fine insécable »), tickets 058 à 060 (composant de chiffre), 063 (accueil)

## Étapes
1. Branche 057, accueil avec une séance planifiée et une boisson de 500 mL × 3.
2. Regarder le badge « 1 500 mL » (capture `057-accueil-clair-200-apres.png`, aussi à 100 %).

## Attendu
Les milliers séparés visiblement (§1.3).

## Obtenu
Le format français (`NumberFormat`) produit U+202F. Dans Google Sans Flex, ce caractère fait 225 / 2000 em (environ la moitié de Roboto) : « 1 500 mL » se lit presque « 1500 mL », surtout en graisse 800.

## Pourquoi pas corrigé au 057
Le fichier de police ne doit pas être modifié (ADR 009 J2) et le caractère vient du format de la langue, partagé par tous les écrans. Remplacer U+202F partout serait un changement transversal sans maquette.

## Pistes (designer)
- Dans le composant de chiffre du kit (058 à 060) : remplacer U+202F par U+00A0 (espace insécable normale, plus large) à l'affichage, ou ajouter un `letterSpacing` local autour du séparateur.
- Ou accepter le dessin de la police (ne rien faire) et retirer la phrase du §1.3.

## Suite (développeur, ticket 059, 01/12/2026)
Première piste appliquée dans les chiffres du kit de 059 (`NutrientBadge`, `ShapeGauge`) : U+202F remplacée par U+00A0 à l'affichage (`NutrientKit.widenThousands`, testé). Les écrans qui adoptent ces composants en profitent ; les autres textes ne changent pas. Statut du bug à décider par le designer après la revue de 059.
