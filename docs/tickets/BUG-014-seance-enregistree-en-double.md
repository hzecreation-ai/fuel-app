# BUG-014 — Nouvelle séance : la même séance peut être enregistrée plusieurs fois

- **Statut** : corrigé (25/11/2026, corrections après revue du ticket 010)
- **Gravité** : mineure (doublons dans l'historique, ticket 016)
- **Trouvé par** : qa, ticket 010 (25/11/2026)
- **Environnement** : émulateur `Medium_Phone_API_36.1` (API 36)

## Étapes
1. Nouvelle séance, Vélo FTP 210 W, 1 h 25, IF 0,70, « Calculer », « Enregistrer la séance » (bouton → « Séance
   enregistrée »).
2. Flèche retour (saisie inchangée), « Calculer » à nouveau.
3. « Enregistrer la séance ».

## Attendu
Le bouton indique que cette séance est déjà enregistrée (saisie identique), ou l'enregistrement met à jour la séance
existante.

## Obtenu
Une deuxième ligne `session` `PLANNED` identique est créée (vérifié dans `fuel.db` : ids 2 et 3, mêmes cibles,
même départ). Le bouton redevient « Enregistrer la séance » à chaque nouveau calcul.

## Analyse / piste
`NewSessionViewModel.calculate()` remet `savedSessionId = null` à chaque succès
(`NewSessionViewModel.kt:88`). Proposition : garder `savedSessionId` et la `SessionRequest` enregistrée ; si la
nouvelle requête (et le départ) est égale, conserver l'état « enregistrée » ; sinon proposer « Mettre à jour la
séance » (`SessionRepository.update`) plutôt qu'une création. Ajouter un test du ViewModel.

## Correction (developpeur, 25/11/2026)
Corrigé avec la revue du ticket 010 : voir la section « Corrections après revue et QA » du ticket 010 (point BUG-014).
