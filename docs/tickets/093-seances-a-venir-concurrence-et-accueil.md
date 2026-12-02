# Ticket 093 — Séances à venir : concurrence simplifiée, ViewModel de l'accueil à part

- **Statut** : à faire — issu de la revue de conception (02/12/2026)
- **Taille** : S
- **Priorité** : 2

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §3 « Concurrence » et recommandation 10.
`UpcomingWorkoutsRepository` (`feature/home/UpcomingWorkouts.kt`) mélange un `Mutex` (semaine) et `synchronized` (mois) ; `lastAttemptAt` n'est pas protégée et `clear()` l'écrit hors verrou. `HomeViewModel` est défini dans `HomeScreen.kt` avec un `@Volatile var visibleMonths`.

## Critères d'acceptation
- [ ] CA1 : un seul mécanisme (un `Mutex` ou un état dans un `MutableStateFlow`) ; tout l'état du cache est protégé.
- [ ] CA2 : le dépôt sort de `feature/home` (package de données de l'appli).
- [ ] CA3 : `HomeViewModel` dans son propre fichier ; `visibleMonths` dans un `StateFlow`.
- [ ] CA4 : test de concurrence (appels simultanés, `clear()` pendant un chargement) ; comportement visible inchangé.
