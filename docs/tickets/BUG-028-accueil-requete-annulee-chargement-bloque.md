# BUG-028 — Accueil : une requête « Séances à venir » annulée laisse la section en chargement

- **Statut** : corrigé (28/11/2026)
- **Gravité** : mineure (section bloquée sur les squelettes, ou indicateur de rafraîchissement qui tourne, jusqu'à
  « Actualiser » / tirer pour rafraîchir ; le reste de l'accueil fonctionne)
- **Trouvé par** : relecteur + qa, ticket 022 (28/11/2026)
- **Environnement** : test JVM (`UpcomingQaTest`, QA-I05) ; branche `feature/022-accueil-seances-intervals` (5b199b7).

## Étapes
1. Clé Intervals.icu enregistrée, réseau lent : ouvrir l'accueil (requête lancée par `HomeViewModel`).
2. Avant la réponse, quitter l'appli par le bouton retour (activité terminée, `viewModelScope` annulé ; le processus
   et `AppContainer` restent en vie).
3. Rouvrir l'appli dans la minute.

## Attendu
La requête annulée ne laisse aucune trace : `loading = false`, et le chargement automatique suivant part.

## Obtenu
`UpcomingWorkoutsRepository.refresh` (`app/src/main/kotlin/app/fuel/feature/home/UpcomingWorkouts.kt:85-88`) a déjà
écrit `lastAttemptAt` et `loading = true` ; l'annulation sort par le `finally` (qui ne libère que le verrou). Le
dépôt étant partagé (`AppContainer`), le nouvel accueil hérite de `loading = true`, et `init` / `ON_START` sont
ignorés par la limite d'une requête par minute : squelettes affichés sans requête en cours.

## Piste de correction
Dans `refresh`, remettre `loading = false` dans le `finally` (ou `catch (e: CancellationException)` puis relancer),
et remettre `lastAttemptAt` à sa valeur précédente si aucune réponse n'a été reçue.

## Tests
`app/src/test/kotlin/app/fuel/feature/home/UpcomingQaTest.kt` : test QA-I05 `@Ignore("BUG-028 …")` à réactiver.

## Correction (28/11/2026)
`UpcomingWorkoutsRepository.refresh` remet `loading = false` dans un `finally` et restaure `lastAttemptAt` à sa
valeur précédente si aucune réponse n'est arrivée (annulation). QA-I05 réactivé, vert.
