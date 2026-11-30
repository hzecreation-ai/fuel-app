# BUG-066 — Journal `FuelBackground` : la pile contient le message de l'exception

- **Statut** : ouvert (30/11/2026, revue du ticket 044) ; à trancher par l'architecte / le porteur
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
