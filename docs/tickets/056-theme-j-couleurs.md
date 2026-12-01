# Ticket 056 — Thème J : une seule source de couleurs (P1)

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 024 (direction J validée le 01/12/2026). Aucun ticket préalable.
- **Réf.** : ticket 024 ; ADR 009 (R1, J1) ; `docs/design/024-j-specs.md` §1.1, §1.2, §4 ; ENF-10, ENF-11
- **Parallélisme** : peut se faire en même temps que 057 (fichiers distincts ; seul l'appel `MaterialTheme(…)` de `FuelTheme` est commun : celui qui merge en second rebase).

## Objectif
Donner à toute l'appli les couleurs de J (charbon, citron, ambre) en clair et en sombre, depuis **une seule** palette. Les écrans gardent leur mise en page actuelle : seules les couleurs changent.

## Périmètre
- `ui/theme/Theme.kt` (ou un nouveau `Color.kt` à côté) :
  - `FuelPalette` : valeurs de J (§1.1 et §1.2) pour les champs existants ; ajout des rôles de J absents (`surfaceContainerHigh`, `surfaceContainerHighest`, `accentText`, `onContainerAccent`, `onContainerVariant`, `inTargetContainer`, `tertiaryContainer` / `onTertiaryContainer`, `errorContainer` / `onErrorContainer`, `gaugeFillText`, `gaugeTrack`, `overflowRim`). Les noms actuels restent (transition, ADR 009 J1) : `surface` = carte (`surfaceContainer` de J), `outline` = filet (`outlineVariant` de J), `belowTarget` = `below`, `skeleton` = `surfaceContainerHigh`.
  - `FuelTheme` construit **tout** le `ColorScheme` depuis la palette ; suppression de `LightColors`, `DarkColors` et `PaletteMaterialTheme` (et de ses 2 appels : historique, mes données).
  - `LiveSessionPalette` : valeurs fixes de la séance en cours (§1.2, dernière ligne).
  - Mode : suit le téléphone (`isSystemInDarkTheme()`), sans réglage dans l'appli ; pas de couleurs dynamiques.
- `ui/FuelApp.kt` : `Color.Black` → `LiveSessionPalette.background` (seule modification de ce fichier).
- `feature/live/LiveSessionScreen.kt` : `Color(0xFF7DD99A)` → couleur d'état de la palette (seule modification de ce fichier).
- `ui/components/ProductIconBadge.kt` : accent par défaut (`GREEN`) → `accentText` (citron en sombre, olive en clair, Q4).
- Tests : `ThemeContrastTest` réécrit (un seul schéma + palette + séance en cours) ; `ProductAccentColorTest` mis à jour.

## Hors périmètre
Typographie et police (057), composants (058 à 060), mise en page des écrans (063 et suivants), renommage des champs hérités de la palette (080).

## Critères d'acceptation
- [ ] CA1 : plus aucune couleur Material 3 provisoire : `LightColors`, `DarkColors` et `PaletteMaterialTheme` n'existent plus ; toutes les couleurs de l'appli viennent de `FuelPalette` (ou de `LiveSessionPalette`).
- [ ] CA2 : les valeurs de `FuelPalette` et du `ColorScheme` sont celles des §1.1 et §1.2 des spécifications, en clair et en sombre (test JVM qui compare les rôles listés aux valeurs attendues).
- [ ] CA3 : `ThemeContrastTest` vérifie, en clair et en sombre, toutes les paires texte / fond du schéma et de la palette (≥ 4,5:1) et les pictogrammes (≥ 3:1), plus la séance en cours ; il passe. Les paires déclarées « décoratives » par les spécifications sont listées à part, sans seuil.
- [ ] CA4 : la séance en cours reste sur fond noir pur dans les deux modes, icônes de la barre d'état claires.
- [ ] CA5 : le citron n'est jamais utilisé comme couleur de texte ou de pictogramme sur une surface claire (test : en clair, `primary`, `accentText` et l'accent produit par défaut ne valent pas `#C8F03C`).
- [ ] CA6 : l'appli suit le mode du téléphone (test Compose : `FuelTheme(darkTheme = true/false)` donne les bons fonds).
- [ ] CA7 : aucun écran ne devient illisible : la suite de tests complète passe (dont `AccessibilityAuditTest` en clair et en sombre), sans modification de texte.

## Tests existants impactés
`ThemeContrastTest` (réécrit), `ProductAccentColorTest` (valeurs), éventuels tests qui lisaient `PaletteMaterialTheme`. Aucun test d'écran ne doit changer (R5 : aucun ne vérifie une couleur).

## Captures et validation du porteur
- Captures **avant** (sur `develop`) et **après**, en clair et en sombre : accueil, résultat, ravito, horaires, historique, produits, réglages, séance en cours → `docs/captures/056-*.png`.
- Build de la branche installée sur le S25 (mode du téléphone en clair puis en sombre) ; accord du porteur noté ici avant le merge. Le porteur est prévenu que la mise en page reste l'ancienne jusqu'aux tickets d'écran.
