# Ticket 093 — Séances à venir : concurrence simplifiée, ViewModel de l'accueil à part

- **Statut** : en revue — issu de la revue de conception (02/12/2026)
- **Taille** : S
- **Priorité** : 2

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §3 « Concurrence » et recommandation 10.
`UpcomingWorkoutsRepository` (`feature/home/UpcomingWorkouts.kt`) mélange un `Mutex` (semaine) et `synchronized` (mois) ; `lastAttemptAt` n'est pas protégée et `clear()` l'écrit hors verrou. `HomeViewModel` est défini dans `HomeScreen.kt` avec un `@Volatile var visibleMonths`.

## Critères d'acceptation
- [x] CA1 : un seul mécanisme (un `Mutex` ou un état dans un `MutableStateFlow`) ; tout l'état du cache est protégé.
- [x] CA2 : le dépôt sort de `feature/home` (package de données de l'appli).
- [x] CA3 : `HomeViewModel` dans son propre fichier ; `visibleMonths` dans un `StateFlow`.
- [x] CA4 : test de concurrence (appels simultanés, `clear()` pendant un chargement) ; comportement visible inchangé.

## Réalisation (développeur, 03/12/2026)
Branche `feature/093-seances-a-venir-concurrence`.

**Fait**
- CA1 : `UpcomingWorkoutsRepository` n'a plus qu'**un `Mutex`** : semaine en cours (`weekInFlight`, remplace `tryLock`), `lastAttemptAt`, mois en cours, heures des demandes par mois, génération, et toutes les écritures de `state` et `months` passent sous lui. Il n'est jamais tenu pendant une requête réseau ; les nettoyages de fin de requête prennent le verrou en `NonCancellable` (requête annulée : rien ne reste « en cours »). `clear()` prend le même verrou (devenu `suspend`) et change de **génération** : la réponse d'une requête lancée avant est ignorée, et la connexion suivante recharge aussitôt sans attendre l'ancienne requête. `find()` lit les flux publiés sans verrou (instantanés).
- CA2 : dépôt, `UpcomingSnapshot`, `MonthSnapshot` et `UpcomingError` déplacés dans `app/src/main/kotlin/app/fuel/repository/UpcomingWorkoutsRepository.kt` (package `app.fuel.repository`). Restent dans `feature/home/UpcomingWorkouts.kt` les modèles d'écran (`ui()`, `savedIntervalsSessions`, `DayHeader`, `UpcomingTarget`…). `docs/architecture.md` §4 (v0.8).
- CA3 : `HomeViewModel` (et `PrecalcInput`) dans `feature/home/HomeViewModel.kt`. Le `@Volatile var visibleMonths` est remplacé par un seul `MutableStateFlow<VisibleRange?>` (jours affichés + mois, modifiés ensemble) ; `visibleDays` en dérive.
- CA4 : `app/src/test/kotlin/app/fuel/repository/UpcomingWorkoutsRepositoryConcurrencyTest.kt` (7 tests, vrais fils `Dispatchers.Default`) : 32 `refresh` simultanés ⇒ une requête ; mois simultanés ⇒ une requête par mois ; `clear()` pendant la semaine ⇒ réponse ignorée, rechargement immédiat ; `clear()` pendant un mois ⇒ mois oublié ; clé refusée sur un mois ⇒ semaine vidée ; rafale de 400 opérations mêlées ⇒ rien de bloqué « en cours ».

**Comment tester**
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.repository.*"` puis la suite complète (`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : vert, 1 968 tests appli).
- Sur téléphone : accueil (liste, calendrier, changement de mois), tirer pour rafraîchir, « Choisir une séance Intervals.icu », déconnexion/reconnexion Intervals.icu, « Supprimer toutes mes données » : comportement identique.

**Hypothèses / hors périmètre signalé**
- Package choisi : `app.fuel.repository` (la fiche dit « package de données de l'appli » ; `app.fuel.data` est l'espace du module `:data`, évité pour ne pas mélanger).
- `clear()` devient `suspend` (un `Mutex` ne se prend pas hors coroutine) : `AppDataManagement.clearCaches` (`feature/settings/DataSettings.kt`) passe de `() -> Unit` à `suspend () -> Unit` (une ligne, hors périmètre annoncé ; appelé déjà depuis `wipeAll`, `suspend`).
- Le dépôt dépend encore de `PlannedWorkoutSource` (`feature/session/IntervalsPick.kt`) : le déplacer aussi dans `app.fuel.repository` serait plus propre, mais ce fichier est hors périmètre (risque de conflit avec 083). À faire avec 094 ou un petit ticket.
- Changements d'effets de bord, invisibles en usage normal : après `clear()`, la réponse d'une requête en vol n'écrit plus rien (avant : elle remplissait de nouveau le cache du compte déconnecté) ; une reconnexion pendant une requête en vol recharge aussitôt (avant : ignorée tant que l'ancienne requête n'avait pas répondu) ; un `onVisibleDays` aux mêmes jours mais à d'autres mois met l'agenda à jour aussitôt.

**Tests modifiés** : imports seulement (`app.fuel.feature.home.*` → `app.fuel.repository.*`) dans 21 fichiers de test ; aucun test retiré ni assertion changée.
