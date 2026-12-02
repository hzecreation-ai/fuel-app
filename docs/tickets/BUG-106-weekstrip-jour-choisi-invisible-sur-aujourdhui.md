# BUG-106 — Bande de la semaine : le contour du jour choisi ne se voit pas sur la pilule d'aujourd'hui

- **Statut** : en revue (corrigé au ticket 064, 02/12/2026)
- **Gravité** : mineure (le jour reste lu « sélectionné » par l'accessibilité et aujourd'hui reste repérable ; seul le retour visuel de l'appui sur aujourd'hui manque)
- **Lié à** : ticket 060 (`WeekStrip`), ticket 064 (décision du porteur : un appui sur un jour fait défiler jusqu'à ses séances), `docs/design/024-j-specs.md` §2 `WeekStrip` (« jour sélectionné (contour 2 dp) »)

## Étapes
1. `WeekStrip(days, today = 1er décembre, selected = 1er décembre, onDayClick = { … })` (aujourd'hui a une séance, l'utilisateur vient d'appuyer dessus).
2. Regarder la cellule d'aujourd'hui, en clair puis en sombre.

## Attendu
Le jour choisi est entouré d'un contour visible (≥ 3:1 contre ce qu'il borde), quel que soit le jour, y compris aujourd'hui.

## Obtenu
Le contour (`palette.onSurface`, 2 dp) est dessiné **à l'intérieur** de la pilule d'aujourd'hui (`palette.primary`) :
- clair : contour `#0E1113` sur pilule `#14171A` ≈ 1,05:1 → invisible, la cellule ne change pas ;
- sombre : contour `#F5F7F5` sur pilule citron `#C8F03C` ≈ 1,2:1 ; seul le liseré contre le fond noir se devine.

Les autres jours sont corrects (contour sur `primaryContainer` et `surface` ≥ 3:1, `KitInputsContrastQaTest`).

## Pistes (designer / développeur)
- Contour **extérieur** séparé de la pilule par un petit écart (anneau `onSurface` autour d'un liseré de la couleur du fond), comme un indicateur de focus ;
- ou, sur aujourd'hui seulement, contour de la couleur `onPrimary` (citron en clair, encre en sombre), qui contraste avec la pilule.
- Ajouter le cas « aujourd'hui choisi » au catalogue `KitInputsCatalog` et vérifier la capture.

## Correction (développeur, ticket 064, 02/12/2026)
Piste 2 retenue : sur la pilule d'aujourd'hui, le contour du jour choisi prend `onPrimary` (citron en clair, encre en sombre), ≥ 13:1 contre la pilule ; les autres jours gardent `onSurface`. Paire ajoutée à `KitInputsContrastQaTest`, cas « aujourd'hui choisi » ajouté à `KitInputsCatalog` (captures du kit). Fichier : `ui/components/WeekStrip.kt`.
