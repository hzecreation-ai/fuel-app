# BUG-034 — Frise : la prise sélectionnée suit le numéro, pas la prise (détail d'une autre prise après une renumérotation)

- **Statut** : corrigé (ticket 030) — trouvé en QA du ticket 030 (29/11/2026), corrigé le 29/11/2026 sur `feature/030-frise-ravito`
- **Gravité** : mineure (affichage trompeur ; les actions du détail portent bien sur la prise affichée, rien n'est supprimé à tort)
- **Lié à** : 030 (frise, CA2/CA3), 014 (liste, renumérotation des prises)

## Étapes
1. Écran « Horaires des prises » d'une séance vélo de 3 h avec plusieurs prises (frise affichée par défaut).
2. Toucher la **3ᵉ** prise de la frise (ex. « 1:20 · 10:50 : Barre 40 g + boire ») : son détail s'ouvre.
3. Basculer sur « Liste », **supprimer la 1ʳᵉ prise**.
4. Revenir sur « Frise ».

## Attendu
Le détail ouvert est celui de la même prise (ex-3ᵉ, « 1:20 ») ou bien aucun détail n'est ouvert.

## Obtenu
Le détail de la prise suivante (ex-4ᵉ, renumérotée 3) s'ouvre : « 1:40 · 11:10 : Gel caféine + boire ».

Sortie du test (`ScheduleTimelineQaTest`, retirer `@Ignore`) :
```
Reason: Did not expect any node but found '1' node that satisfies:
(Text + InputText + EditableText contains '1:40 · 11:10 : Gel caféine + boire')
```

## Cause probable
`ScheduleContent` garde `selectedIntake` = **numéro** de la prise (`rememberSaveable`). Les prises sont renumérotées 1..n à chaque suppression / déplacement / ajout / recalcul. La frise remet la sélection à 0 sur ses propres « Déplacer » et « Supprimer », mais pas la liste (`IntakeRow.onRemove`, `MoveDialog` depuis la liste), ni « Ajouter une prise », ni « Recalculer les horaires ». Ces trois derniers chemins (non testés un par un) ont la même cause ; l'ajout et le recalcul sont accessibles sans quitter la frise.

## Piste
Remettre `selectedIntake` à 0 dès que l'échéancier change (ex. `LaunchedEffect(schedule)` ou clé `remember(schedule)`), ou retenir l'heure + le libellé de la prise plutôt que son numéro.

## Test
`app/src/test/kotlin/app/fuel/feature/fueling/ScheduleTimelineQaTest.kt` — `a selection made on the timeline does not jump to another intake after a removal in the list` (`@Ignore("BUG-034 …")`, à réactiver).

## Correction (développeur, 29/11/2026)
`ScheduleContent` remet `selectedIntake` à 0 dès que l'échéancier change (`LaunchedEffect(schedule)` comparé au dernier échéancier affiché, gardé par `remember` : une rotation conserve la prise touchée). Tous les chemins sont couverts : suppression et déplacement depuis la liste ou la frise, « Ajouter une prise », « Recalculer les horaires ».

Tests :
- `ScheduleTimelineQaTest` — `a selection made on the timeline does not jump to another intake after a removal in the list` : `@Ignore` retiré, vert ;
- `ScheduleTimelineScreenTest` — `the detail closes when the schedule changes` (suppression) et `adding, recalculating or moving from the list closes the detail` (ajout, recalcul toutes les 30 min, déplacement : changement d'échéancier simulé ; la saisie dans le dialogue « Déplacer » ne revient pas à l'idle sous Robolectric).
