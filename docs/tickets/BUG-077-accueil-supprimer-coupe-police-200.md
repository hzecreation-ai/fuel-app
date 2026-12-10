# BUG-077 — Carte de séance prévue : « Supprimer » coupé au milieu du mot à 200 % de police

- **Statut** : corrigé (ticket 047), le 30/11/2026. **Antérieur au ticket 047** (ligne « Modifier la séance / Supprimer » du ticket 023, inchangée par le 047), constaté sur les captures QA du 047 le 30/11/2026 (59d3267).
- **Gravité** : mineure (200 % est un réglage rare ; l'action reste utilisable), lisibilité.
- **Lié à** : ticket 023 (modifier / supprimer une séance prévue), BUG-050, BUG-076.

## Étapes
1. Téléphone de 360 dp de large, taille de police système à 200 %.
2. Accueil avec au moins une séance prévue.

## Attendu
« Supprimer » sur une seule ligne ou coupé entre deux mots, jamais au milieu du mot.

## Obtenu
« Supprime » / « r » sur deux lignes, sur chaque carte (`TextButton` en `weight(1f)`, `HomeScreen.kt`, ligne « Modifier la séance / Supprimer »). « Modifier la séance » passe correctement à la ligne entre les mots. À 130 %, rien n'est coupé.

Capture QA (scratchpad, non versionnée) : `047-qa-police-200.png`.

## Piste
Réduire la marge intérieure des `TextButton` ou passer les deux actions l'une sous l'autre quand le mot le plus large ne tient pas ; `LineBreak.Heading` pour interdire la coupure dans un mot.

## Test
Pas de test automatique dédié. Le contrôle `midWordBreaks` de `PlannedStepButtonsWrapQaTest` peut s'étendre au libellé `session_delete_confirm`.

## Correction (développeur, 30/11/2026, ticket 047)
- `PlannedSessionActions` (`feature/home/PlannedStepButtons.kt`, extrait de `HomeScreen.kt`) : « Modifier la séance » et « Supprimer » restent côte à côte si leur mot le plus large tient (`CardButtonLayout.actionsSideBySide`), sinon ils passent l'un sous l'autre en pleine largeur. `LineBreak.Heading`, cibles ≥ 48 dp.
- À 360 dp : côte à côte à 100 % et 130 %, l'un sous l'autre à 200 %.
- Tests : `PlannedStepButtonsWrapQaTest` contrôle aussi « Supprimer » (`midWordBreaks`) ; `CardButtonLayoutTest` (seuil).
