# BUG-022 — Météo : départ déjà passé ⇒ message « au-delà de 16 jours »

- **Statut** : corrigé (25/11/2026, ticket 011)
- **Gravité** : mineure (message trompeur ; saisie manuelle possible)
- **Trouvé par** : qa, ticket 011 (25/11/2026)
- **Environnement** : émulateur `Pixel_6` (API 34), 21 h 25 heure de l'appareil

## Étapes
1. Nouvelle séance, « Aujourd'hui », Heure `08:00` (plus d'une heure dans le passé).
2. « Récupérer la météo ».

## Attendu
Un message qui correspond à la cause, par ex. « L'heure de départ est passée : saisissez la température. »
(et, idéalement, sans attendre la position).

## Obtenu
Après ~10 s (recherche de position), « Pas de prévision pour cette heure (au-delà de 16 jours) : saisissez la
température. ». Le même message sert aussi aux créneaux absents ou `null` en fin d'horizon et au cas BUG-021.

## Piste
`WeatherFailure.of` (`WeatherFetch.kt:21`) mappe tout `NetworkError.NoData` vers `OUT_OF_RANGE`. Soit vérifier
dans `NewSessionViewModel.fetchWeather()` l'intervalle [maintenant − 1 h ; maintenant + 16 j] **avant** de demander
la position (message dédié « départ passé » / « trop lointain »), soit neutraliser le texte (« Pas de prévision pour
cette heure : saisissez la température. »).

## Correction (25/11/2026)
`WeatherProvider.coverage(startAt)` (PAST / TOO_FAR / COVERED) est vérifié dans `fetchWeather()` **avant** la position (R7) : « Ce départ est déjà passé… » (`PAST_START`) ou « … au-delà de 16 jours » (`OUT_OF_RANGE`). Un `NoData` du service donne un message neutre (`NO_FORECAST`). Test : `WeatherFetchTest`.
