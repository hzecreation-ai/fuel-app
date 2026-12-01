# BUG-108 — `SectionHeader` : à 200 %, le lien passé sous le titre est décalé de 12 dp vers la droite

- **Statut** : corrigé (développeur, 01/12/2026) — constaté en revue + QA du ticket 058 (PR #75)
- **Gravité** : mineure (cosmétique : le lien reste lisible, cliquable, cible ≥ 48 dp ; aucun écran ne l'utilise encore)
- **Lié à** : ticket 058, `docs/design/024-j-specs.md` §2 `SectionHeader` (« le lien passe sous le titre »), capture `058-kit-blocs-*-200.png`

## Étapes
1. Branche 058, police du système à 200 %, écran de 360 dp.
2. `SectionHeader("Prochaine séance", actionLabel = "Tout voir", onAction = {})` (catalogue, page « blocs »), ou capture `058-kit-blocs-sombre-200.png`.

## Attendu
Faute de place, « Tout voir » passe sous le titre, **aligné sur lui** (bord gauche commun), comme l'élément de fin d'une `SegmentedItem` qui passe sous le titre.

## Obtenu
« Tout voir » est sous le titre mais commence 12 dp plus à droite : c'est la marge intérieure par défaut du `TextButton` Material (`ButtonDefaults.TextButtonContentPadding`), invisible quand le lien est à droite du titre, visible dès qu'il passe dessous.

## Piste
Dans `SectionHeader.kt`, quand le lien passe à la ligne, compenser la marge (décalage négatif du lien ou marge intérieure réduite côté début, en gardant la cible ≥ 48 dp), ou mesurer la ligne comme `SegmentRow` (élément de fin placé sur le bord du texte). À valider avec les captures 200 % du kit.

## Correction (développeur, 01/12/2026)
- `ui/components/SectionHeader.kt` : le lien n'est plus un `TextButton` mais une zone cliquable (`clickable`, rôle bouton) **sans marge intérieure latérale**, de 48 × 48 dp au moins, texte calé à gauche dans la zone. Sous le titre, le texte du lien commence sur le bord du titre ; à droite du titre, il est collé à la marge de l'écran (comme sur la planche P1). Libellé, description facultative, rôle bouton et cible ≥ 48 dp inchangés.
- Test : `KitFontScaleTest` « BUG-108 the link under the title starts on the title edge… » (360 dp, police 200 %) : bord gauche du texte du lien = bord gauche du titre (±0,5 dp), lien sous le titre, cible ≥ 48 × 48 dp, rôle bouton. Échoue sans la correction (écart mesuré : 12 dp). `KitFontScaleQaTest` reste vert.
