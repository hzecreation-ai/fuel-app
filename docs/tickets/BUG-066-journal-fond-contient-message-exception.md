# BUG-066 — Journal `FuelBackground` : la pile contient le message de l'exception

- **Statut** : corrigé (ticket 044, 30/11/2026), branche `feature/044-filet-securite`
- **Gravité** : mineure (journal local seulement, aucun envoi ; aucune donnée personnelle connue dans les messages actuels)
- **Lié à** : ticket 044 (CA3), ADR 007 §2, ENF-3

## Étapes
1. Provoquer une erreur de fond dont le message contient une donnée (ex. `IllegalArgumentException("clé abc123, 48.85,2.35")`).
2. `adb logcat -s FuelBackground`.

## Attendu
Ticket 044 (« Réalisation ») et KDoc de `BackgroundErrors.message` : le journal contient le nom du traitement et la classe de l'exception, **jamais son message** ni une donnée de l'utilisateur.

## Obtenu
`BackgroundErrors.log` (`BackgroundErrors.kt:59-61`) appelle `Log.e(TAG, message(name, error), error)`. Android ajoute `Log.getStackTraceString(error)`, dont la première ligne est `error.toString()` = classe **+ message**, et de même pour chaque `Caused by:`. Le message de l'exception est donc journalisé. Idem pour `Log.e(TAG, "Signalement impossible pour $name", failure)` (l. 47) et `startOrNull` (`FuelApp.kt:954`, via `log`). Le test CA3 ne vérifie que la ligne de message, pas la pile.

Les exceptions actuelles des traitements de fond viennent de Room, SQLite, `AlarmManager` ou du service ; aucune ne porte de clé ni de coordonnées dans le code lu. Le risque vient d'une exception future (ex. message construit avec une valeur métier).

## Correction proposée
Soit journaliser une pile « nettoyée » : pour chaque exception de la chaîne, classe + cadres (`stackTrace`), sans `message` ; soit assumer la pile complète et corriger la formulation (ticket, KDoc, ADR « jamais son message ») pour dire « la pile, message compris, reste locale ».

## Correction (ticket 044, 30/11/2026)
Première option retenue : la pile est nettoyée.
- `BackgroundErrors.log` journalise `logText(name, error)`, c'est-à-dire le message (nom du traitement et classe), puis `cleanTrace(error)`. `Log.e` ne reçoit **plus l'exception**, il n'ajoute donc plus `toString()`.
- `cleanTrace` reprend, pour l'exception, ses causes (`Caused by:`) et ses exceptions supprimées (`Suppressed:`), la classe puis les cadres `at …`, **sans aucun message**. Elle garde au plus 40 cadres par exception et coupe les cycles de causes.
- Même traitement pour « Signalement impossible » (`BackgroundErrors.handle`) et pour l'échec du toast de debug (`FuelApplication`). `startOrNull` passe par `log`.

Tests :
- `BackgroundErrorsTest` CA3 vérifie la **sortie complète** (`logText`) : nom, classes, `Caused by:`, `Suppressed:`, cadres présents ; aucun fragment des messages de l'exception, de sa cause ni de l'exception supprimée.
- `BackgroundErrorsTest` vérifie aussi la coupure des cycles et le plafond de cadres.
- `BackgroundErrorsLogTest` (Robolectric, `ShadowLog`) : l'entrée `FuelBackground` n'a pas d'exception jointe et son texte est exactement `logText`, y compris pour « Signalement impossible ».
