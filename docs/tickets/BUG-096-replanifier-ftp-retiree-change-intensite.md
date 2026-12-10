# BUG-096 — Replanifier : FTP retirée du profil ⇒ l'intensité passe en silence de l'IF au « niveau » par défaut

- **Statut** : fermé, comportement conservé — décision du porteur (01/12/2026) ; constaté en revue + QA du ticket 053, PR #62
- **Gravité** : mineure (cas rare : FTP retirée du profil après l'enregistrement d'une séance vélo en IF ou puissance)
- **Lié à** : ticket 053, ticket 023 (`SessionEditing.formOf` : « un mode puissance n'est gardé que si le profil a encore une FTP »)

## Étapes
1. Profil avec FTP 210 W ; enregistrer une séance vélo de 2 h en IF 0,70 (sans horaires de prises).
2. La laisser passer (« Pas démarrée »).
3. Profil : effacer la FTP.
4. Historique › la séance › « Replanifier » › Demain 07:00 › Valider.

## Attendu (à trancher)
Ne pas changer l'intensité de la séance sans le dire : soit refuser (« Cette séance ne peut pas être recalculée avec ton profil actuel… », comme `ReplanResult.Invalid`), soit prévenir dans le message final.

## Obtenu
« Séance replanifiée : … » sans autre mention. La séance est recalculée en mode **niveau** (valeur par défaut du formulaire) au lieu de l'IF 0,70 : glucides et autres cibles changent. Avec des horaires enregistrés, seule la confirmation « Recalculer les horaires ? » apparaît.

Test (constat, passe) : `SessionReplannerTest` › `Q-053-R6 BUG-096 observed - FTP removed from the profile silently changes the intensity mode`.

## Cause
`SessionReplanner.replan` reprend `SessionEditing.formOf(session, hasFtp = profile.ftpW != null, …)`. Sans FTP, `withSport` remplace le mode puissance par `defaultMode` (LEVEL). Au 023, l'utilisateur voit le formulaire et le résultat ; la replanification, elle, n'a pas de formulaire.

## Piste
Dans `SessionReplanner`, si `form.intensityMode != storedRequest(session).intensityMode`, renvoyer `ReplanResult.Invalid` (message existant). Changement limité, mais c'est un choix produit : laissé au chef de projet / PO.

## Décision du porteur (01/12/2026)
On laisse le comportement actuel : la replanification reste possible même si le mode d'intensité passe de % de FTP à « niveau ». Aucune correction. Le test R6 (`SessionReplannerTest`) garde la trace de ce comportement.
