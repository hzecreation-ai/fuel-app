# Ticket 056 — Thème J : une seule source de couleurs (P1)

- **Statut** : en revue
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
- [x] CA1 : plus aucune couleur Material 3 provisoire : `LightColors`, `DarkColors` et `PaletteMaterialTheme` n'existent plus ; toutes les couleurs de l'appli viennent de `FuelPalette` (ou de `LiveSessionPalette`).
- [x] CA2 : les valeurs de `FuelPalette` et du `ColorScheme` sont celles des §1.1 et §1.2 des spécifications, en clair et en sombre (test JVM qui compare les rôles listés aux valeurs attendues).
- [x] CA3 : `ThemeContrastTest` vérifie, en clair et en sombre, toutes les paires texte / fond du schéma et de la palette (≥ 4,5:1) et les pictogrammes (≥ 3:1), plus la séance en cours ; il passe. Les paires déclarées « décoratives » par les spécifications sont listées à part, sans seuil.
- [x] CA4 : la séance en cours reste sur fond noir pur dans les deux modes, icônes de la barre d'état claires.
- [x] CA5 : le citron n'est jamais utilisé comme couleur de texte ou de pictogramme sur une surface claire (test : en clair, `primary`, `accentText` et l'accent produit par défaut ne valent pas `#C8F03C`).
- [x] CA6 : l'appli suit le mode du téléphone (test Compose : `FuelTheme(darkTheme = true/false)` donne les bons fonds).
- [x] CA7 : aucun écran ne devient illisible : la suite de tests complète passe (dont `AccessibilityAuditTest` en clair et en sombre), sans modification de texte.

## Tests existants impactés
`ThemeContrastTest` (réécrit), `ProductAccentColorTest` (valeurs), éventuels tests qui lisaient `PaletteMaterialTheme`. Aucun test d'écran ne doit changer (R5 : aucun ne vérifie une couleur).

## Captures et validation du porteur
- Captures **avant** (sur `develop`) et **après**, en clair et en sombre : accueil, résultat, ravito, horaires, historique, produits, réglages, séance en cours → `docs/captures/056-*.png`.
- Build de la branche installée sur le S25 (mode du téléphone en clair puis en sombre) ; accord du porteur noté ici avant le merge. Le porteur est prévenu que la mise en page reste l'ancienne jusqu'aux tickets d'écran.

## Réalisation (développeur, 01/12/2026)

### Fait
- `ui/theme/Theme.kt` : `FuelPalette` porte les valeurs de J (§1.1, §1.2) en clair et en sombre, avec les rôles ajoutés (`surfaceContainerHigh`, `surfaceContainerHighest`, `accentText`, `onContainerAccent`, `onContainerVariant`, `inTargetContainer`, `tertiaryContainer` / `onTertiaryContainer`, `onError`, `errorContainer` / `onErrorContainer`, `gaugeFillText`, `gaugeTrack`, `overflowRim`, `inverseSurface` / `inverseOnSurface` / `inversePrimary`). Noms hérités conservés : `surface` = carte, `outline` = filet, `belowTarget` = `below`, `skeleton` = `surfaceContainerHigh`. `iconTeal`, `iconPlum`, `done` inchangés.
- `FuelPalette.toColorScheme(dark)` construit **tout** le `ColorScheme` Material 3 (48 rôles, y compris les rôles « fixes ») depuis la palette ; `FuelTheme` l'utilise. `LightColors`, `DarkColors` et `PaletteMaterialTheme` supprimés ; `HistoryTheme` (historique, ressenti, fiche) et l'enveloppe de « Mes données » retirés (simple déroulé du contenu, sans autre changement).
- `LiveSessionPalette` = palette sombre de J avec fond `#000000` : ses valeurs correspondent exactement à la dernière ligne du §1.2 (pause = `skeleton` `#1E2329`).
- `FuelApp.kt` : `Color.Black` → `LiveSessionPalette.background`. `LiveSessionScreen.kt` : `Color(0xFF7DD99A)` → `palette.inTarget` (`#5BE38A`).
- `ProductIconBadge.kt` : l'accent par défaut (`GREEN`) suit `accentText` (citron en sombre, olive `#4A6B00` en clair).
- Mode : `isSystemInDarkTheme()` comme avant, aucun réglage, pas de couleurs dynamiques.

### Tests
- `ThemeValuesTest` (nouveau) : CA2 (valeurs du schéma et de la palette, clair et sombre, et de la séance en cours), CA4 (fond `#000000`), CA5 (citron absent en clair : `primary`, `accentText`, `onContainerAccent`, accent produit par défaut), CA6 (`FuelTheme(darkTheme = true/false)` donne `#0A0C0F` / `#F4F5F0`).
- `ThemeContrastTest` réécrit : un seul schéma + palette + séance en cours, 227 paires (texte ≥ 4,5:1, pictogrammes ≥ 3:1), 0 sous le seuil ; paires décoratives (filets, piste, liseré, conteneur tonal sur carte) mesurées à part sans seuil.
- `ProductAccentColorTest` : accent par défaut = `accentText` ; teintes bleu canard / prune comparées à `inTarget` et `accentText` (le charbon de `primary` en clair n'a pas de teinte comparable).
- `HardcodedColorsGuardTest` : liste d'exceptions vidée (plus aucune couleur en dur hors du thème).
- Hors liste du ticket, à signaler : `PlannedStepButtonsTest` (valeur attendue de `inTarget` sombre : `#7DD99A` → `#5BE38A`) et `UpcomingDoneTest` (l'écart de teinte avec l'indigo « Terminée » n'est plus vérifié pour les couleurs presque neutres — texte et bouton charbon en clair —, qui n'ont pas de teinte ; l'égalité reste vérifiée ; `inTarget` ajouté aux couleurs comparées).
- `ThemeColorsCaptureTest` (nouveau, ignoré sans `FUEL_CAPTURES_DIR`) : captures des écrans représentatifs dans les deux modes.
- Aucun test d'écran modifié, aucun texte modifié. `AccessibilityAuditTest` passe en clair et en sombre.
- Vérification complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` → BUILD SUCCESSFUL (app : 1072 tests, 0 échec, 57 ignorés).

### Captures
`docs/captures/056-avant-<mode>-<écran>.png` (sur `develop`) et `056-apres-<mode>-<écran>.png`, modes `clair` / `sombre`, écrans : accueil, resultat, ravito, horaires, seance-en-cours, historique, produits, reglages (32 fichiers). Comme les autres captures du projet, `docs/captures/` est ignoré par git : elles sont dans le worktree local. Pour les régénérer : `FUEL_CAPTURES_DIR=<dossier> ./gradlew :app:testDebugUnitTest --tests "app.fuel.ui.theme.ThemeColorsCaptureTest"`.

### Comment tester
1. `./gradlew :app:testDebugUnitTest --tests "app.fuel.ui.theme.*" --tests "app.fuel.ui.components.ProductAccentColorTest"`.
2. Sur le S25 : installer le build de la branche, téléphone en mode clair puis sombre : fond `#F4F5F0` / `#0A0C0F`, cartes blanches / `#181C20`, actions charbon (clair) ou citron (sombre), ambre du ravito. La séance en cours reste noire dans les deux modes, icônes de barre d'état claires. Mise en page inchangée.

### Hypothèses et remarques
- Rôles Material 3 non donnés par J, dérivés des mêmes valeurs (ADR 009 J1) : `secondary*` = `primary*` ; `surfaceVariant` = `surfaceContainerHighest` ; `surfaceContainerLow` = carte ; `surfaceContainerLowest` = fond (sombre) ou blanc (clair) ; `surfaceBright` = `surfaceContainerHighest` (sombre) ou blanc ; `surfaceDim` = fond (sombre) ou `#E3E6E0` ; `scrim` noir ; rôles « fixes » (inutilisés) = conteneurs tonals ; `surfaceTint` = fond, donc **pas de teinte d'élévation** (§1.6 : la profondeur vient des surfaces tonales).
- Valeurs ajoutées non chiffrées par les spécifications : `onError` = `#0A0C0F` en sombre (7,7:1) et blanc en clair (6,5:1) ; `inversePrimary` = `#4A6B00` en sombre (sur `#F5F7F5`) et citron en clair (sur `#14171A`).
- Observé sur les captures, hors périmètre (écrans repris aux tickets 063 et suivants) : l'écran Ravito écrit « Sous la cible » avec `colorScheme.tertiary` (ambre), alors que J réserve l'ambre au ravito et donne `below` (jaune) à cet état.
- CA4, barre d'état : déjà gérée par `LiveSessionRoute` (icônes claires), non modifiée et non couverte par un test JVM ; à vérifier sur le S25.
- Validation du porteur sur le S25 à faire avant le merge.
