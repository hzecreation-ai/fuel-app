# BUG-026 — Horaires des prises : un intervalle hors bornes devient le réglage global

- **Statut** : corrigé (28/11/2026, branche `feature/014-horaires-revue`)
- **Gravité** : moyenne (l'écran des séances suivantes s'ouvre sans horaires, sur l'erreur « intervalle hors bornes »,
  jusqu'à ce que l'utilisateur corrige l'intervalle à la main ; aucun écran Réglages ne permet de le remettre)
- **Trouvé par** : relecteur + qa, ticket 014 (28/11/2026)
- **Environnement** : test JVM (`ScheduleQaTest`), code relu (`ScheduleViewModel.kt:236-250`, `ScheduleScreens.kt:277-282`).

## Étapes
1. Horaires des prises d'une séance prévue.
2. Saisir `200` (ou `0`, `999`) dans « Intervalle entre deux prises (min) ».
3. Le bouton « Utiliser 200 min pour mes prochaines séances » apparaît : le toucher.
4. Ouvrir les horaires d'une autre séance.

## Attendu
L'intervalle n'est enregistré comme réglage global que s'il est dans les bornes du moteur (5 à 120 min) ; sinon,
erreur traduite (`INTERVAL_OUT_OF_RANGE`) et réglage inchangé. Le bouton ne s'affiche pas pour une valeur hors bornes.

## Obtenu
`saveIntervalAsDefault()` enregistre toute valeur numérique (`UserProfile.reminderIntervalMin = 200`, snackbar
« enregistré »). Les séances suivantes s'ouvrent avec 200 min : `generate` échoue, aucune prise, pas de bouton
« Enregistrer les horaires ». `ProfileRepository.normalized()` ne borne pas non plus la valeur.

## Piste de correction
Dans `saveIntervalAsDefault()` (et pour l'affichage du bouton), refuser une valeur hors
`parameters.schedule.minIntervalMinutes..maxIntervalMinutes` ; à la lecture du profil, retomber sur 20 min si la valeur
stockée est hors bornes.

## Tests
`app/src/test/kotlin/app/fuel/feature/fueling/ScheduleQaTest.kt` : test `@Ignore("BUG-026 …")` à réactiver.

## Correction (developpeur, 28/11/2026)
- `ScheduleViewModel.saveIntervalAsDefault()` refuse une valeur hors `ScheduleParameters` (5–120 min) et affiche
  `INTERVAL_OUT_OF_RANGE` ; le bouton « Utiliser N min… » n'apparaît que pour une valeur valide
  (`ScheduleUiState.canSaveDefaultInterval`).
- `ProfileRepository` : à l'écriture **et** à la lecture, un `reminderIntervalMin` hors bornes
  (`UserProfile.MIN/MAX_REMINDER_INTERVAL_MIN`) est ramené à 20 min.
- Tests : `ScheduleQaTest` (réactivé), `ScheduleViewModelTest.an out of range interval is never saved…`,
  `ProfileRepositoryTest.out of range intake interval falls back to 20 minutes`.
