# BUG-102 — Garde-fou 061 : tailles et polices en dur qui passaient sans être signalées

- **Statut** : corrigé en revue + QA (01/12/2026, ticket 061, PR #72)
- **Gravité** : mineure (aucune occurrence actuelle dans `feature/` ; trou dans le contrôle, pas dans l'appli)
- **Lié à** : ticket 061, ADR 009 R1 / J5

## Étapes
1. Appeler `VisualTokenRules.violations("Q.kt", source)` avec l'une de ces lignes :
   - `val a = TextUnit(16f, TextUnitType.Sp)` (taille de texte sans `.sp`, sans importer `unit.sp`) ;
   - `val c = FontFamily.Monospace` (ou `Serif`, `SansSerif`, `Cursive`) ;
   - `val b = Color(0XFF112233)` (hexadécimal avec `X` majuscule, accepté par Kotlin).

## Attendu
Une violation par ligne (R1 renforcée : ni taille de texte, ni police, ni couleur écrite en dur dans `feature/`).

## Obtenu
Liste vide : les règles ne cherchaient que `nombre.sp`, l'importation `unit.sp`, `Color(0x` (minuscule) et `FontFamily(`.

## Correction (QA)
Trois motifs ajoutés à `VisualTokenRules` (`TextUnitType.Sp`, `FontFamily.Monospace|Serif|SansSerif|Cursive`, `Color(0[xX]`) ; cas dans `VisualTokensGuardQaTest` (`BUG-102 - …`). Aucun fichier de `feature/` concerné, liste d'exceptions inchangée.

## Limites connues (non traitées)
- `Color(red = …)`, `Color(0.2f, …)`, `Color.Red`… ne sont pas cherchés par ce garde-fou mais par `HardcodedColorsGuardTest` (ticket 020), qui couvre tout `app/` hors `ui/theme/`.
- L'importation joker `androidx.compose.ui.unit.*` (qui permettrait `taille.sp` sans importation repérée) est refusée par ktlint (`no-wildcard-imports`, `spotlessCheck`).
- `.em` (taille relative) et `FontFamily.Default` restent permis.
