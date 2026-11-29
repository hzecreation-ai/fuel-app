# BUG-038 — Historique : la durée réelle d'une séance interrompue court jusqu'à la restauration

- **Statut** : corrigé (ticket 016, 29/11/2026). Trouvé en QA du ticket 016 le 29/11/2026, sur `feature/016-historique-ressenti` (18144a3).
- **Gravité** : mineure. Le cas est rare : il faut restaurer une sauvegarde sur un autre appareil pendant une séance. Aucune donnée n'est perdue, mais la fiche affiche des chiffres faux.
- **Lié à** : 016 (HIS-3 CA2 prévu/réalisé, boisson estimée), 015 (séance restaurée ⇒ `ABANDONED`).

## Étapes
1. Démarrer une séance de 2 h avec 2 bidons prévus (piste hydratation) sur l'appareil A.
2. Sauvegarder, puis restaurer les données sur l'appareil B **2 jours plus tard**. Au lancement, `LiveSessionController.reschedule` constate que l'appareil ne possède pas la séance et la passe `ABANDONED` via `finish`, avec `endedAt = maintenant`.
3. Ouvrir Historique puis la séance « Interrompue ».

## Attendu
La vraie fin de l'activité n'est pas connue. Il ne faut pas annoncer des jours de mouvement. On attend une durée inconnue ou bornée (par exemple la durée prévue, ou la dernière action connue), une boisson estimée qui ne soit pas gonflée à 100 % par défaut, et des g/h cohérents.

## Obtenu
`HistoryModel.actualMinutes` = `endedAt − startedAt − pauses` = **2 880 min**. La fiche affiche « Durée : 48 h 00 (prévue 2 h 00) ». La boisson estimée est bornée à 100 % du plan (« dont ~1 000 mL estimé »). Les « Glucides réalisés » tombent à environ 1 g/h, ce qui est dérisoire. La liste affiche aussi « 48 h 00 ».

Test de reproduction (passe tant que le bug existe) : `HistoryQaTest` › `BUG-038 reproduction - interrupted two days later reports two days of activity` (`actualMinutes == 2880`).

## Piste
Pour une séance `ABANDONED`, ne pas prendre `endedAt` comme fin de l'activité. Prendre plutôt la dernière action connue (`max(actedAt, firedAtWall)` des prises), sinon la durée prévue, et borner `actualMinutes` à la durée prévue. Autre solution : à l'abandon (`LiveSessionController.finish(…, ABANDONED)`), enregistrer `endedAt` = dernière activité connue plutôt que l'heure de restauration. Afficher « durée inconnue » si rien n'est fiable.

## Test
`app/src/test/kotlin/app/fuel/feature/history/HistoryQaTest.kt` : `an interrupted session restored days later does not claim days of activity` (`@Ignore` BUG-038) est à réactiver. Il faut alors supprimer le test « reproduction » voisin.

## Correction (développeur, ticket 016, 29/11/2026)
- Pour une séance `ABANDONED`, `HistoryModel.actualMinutes` est bornée à la durée prévue (`durationMin`). La boisson estimée ne dépasse donc jamais 100 % du plan.
- `SessionRecord.realizedCarbsPerHour` vaut `null` pour une séance interrompue, puisque sa fin réelle est inconnue : la fiche n'affiche plus de g/h.
- Tests : le test QA `an interrupted session restored days later does not claim days of activity` est réactivé (il vérifie aussi l'absence de g/h) et le test de reproduction est retiré. `HistoryModelTest` couvre le plafond, et vérifie qu'une séance `DONE` plus longue que prévu garde sa vraie durée.
