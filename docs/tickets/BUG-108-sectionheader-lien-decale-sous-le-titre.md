# BUG-108 — `SectionHeader` : à 200 %, le lien passé sous le titre est décalé de 12 dp vers la droite

- **Statut** : ouvert — constaté en revue + QA du ticket 058 (PR #75), 01/12/2026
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
