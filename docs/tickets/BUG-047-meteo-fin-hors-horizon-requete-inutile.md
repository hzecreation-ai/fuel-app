# BUG-047 — Météo : séance qui finit au-delà des 16 jours, requête inutile et message générique

- **Statut** : ouvert. Trouvé en revue + QA de BUG-033 le 30/11/2026, sur `fix/BUG-033-meteo-depart` (1129217).
- **Gravité** : mineure (cas rare : départ dans les dernières heures de l'horizon ; une requête et une position pour rien, message « Pas de prévision disponible » au lieu du message d'horizon).
- **Lié à** : BUG-033 (CA4 « pas de requête inutile »), BUG-022.

## Étapes
1. Maintenant : 01/12 08:10 UTC. Séance le 17/12 à 07:00 UTC (383 h après l'heure courante, dernier créneau de l'horizon), durée 6 h.
2. « Récupérer la météo ».

## Attendu
L'horizon est jugé sur le départ (BUG-022) **et** l'appli sait d'avance qu'au plus 30 min sur 6 h seront couvertes, sous le seuil de 50 % : aucune position ni requête ; message d'horizon (« au-delà de 16 jours » ou une variante « la fin de la séance dépasse l'horizon de prévision »).

## Obtenu
`OpenMeteoClient.forecastFor` (`network/src/main/kotlin/app/fuel/network/weather/OpenMeteoClient.kt:70-73`) ne vérifie que le départ, demande la position puis envoie la requête avec `forecast_hours` plafonné à 384 ; `WeatherWindow.of` renvoie ensuite `NoData` ⇒ « Pas de prévision disponible ». Le plafond à 384 évite bien une erreur 400 (vérifié).

## Piste
Dans `coverage` / `forecastFor` (ou dans le ViewModel avant la position) : si la part de la fenêtre avant `MAX_FORECAST_HOURS` est sous `MIN_COVERED_SHARE`, renvoyer `TOO_FAR` sans requête.

## Test
`network/src/test/kotlin/app/fuel/network/weather/WeatherWindowQaTest.kt` › `departure in 15 days 23 h - a request known to be useless should not be sent` (`@Ignore("BUG-047")`), à réactiver.
