# BUG-021 — Météo : aucune prévision dans les fuseaux à décalage non entier (Inde, Népal, Terre-Neuve…)

- **Statut** : corrigé (25/11/2026, ticket 011)
- **Gravité** : importante hors Europe, sans effet en France métropolitaine (message « au-delà de 16 jours » faux)
- **Trouvé par** : relecteur/qa, ticket 011 (25/11/2026)
- **Environnement** : appels réels Open-Meteo du 25/11/2026 ~14 h 50 UTC ; test JVM `MockEngine`

## Étapes
1. `GET https://api.open-meteo.com/v1/forecast?latitude=28.61&longitude=77.21&hourly=temperature_2m,relative_humidity_2m&timezone=auto&timeformat=unixtime&past_hours=1&forecast_hours=3`
   (New Delhi, point public).
2. `OpenMeteoClient.forecastAt(28.61, 77.21, 15:00 UTC)` sur cette réponse.

## Attendu
La prévision du créneau le plus proche du départ.

## Obtenu
Avec `timezone=auto`, les créneaux sont des heures rondes **locales** : `utc_offset_seconds` 19800, `time` =
1795609800, 1795613400… soit 13 h 30, 14 h 30 UTC. Le client cherche `target.epochSecond` = heure ronde **UTC**
(`OpenMeteoClient.kt:73`, `hourly.time.indexOf(...)`) ⇒ jamais trouvé ⇒ `NoData` ⇒ « Pas de prévision pour cette
heure (au-delà de 16 jours) ». Même chose vérifiée à Katmandou (UTC+5:45, créneaux à :15) ; attendu aussi à Adélaïde
(+10:30) et Terre-Neuve (−3:30) (non appelés).

## Test
`network/src/test/.../weather/OpenMeteoClientQaTest.kt` : `half-hour timezone still gives a forecast`
(`@Ignore("BUG-021")`, réponse réelle de New Delhi en ligne).

## Piste (au choix)
- Demander `timezone=GMT` : vérifié le même jour, les créneaux redeviennent des heures rondes UTC (1795611600…) ; avec
  `timeformat=unixtime`, le fuseau local n'est pas utilisé par le client.
- Ou choisir le créneau dont `|time − startAt|` est minimal (et ≤ 30 min), au lieu d'une égalité stricte.
Mettre à jour le ticket 011 / ADR 005 (`timezone=auto` y est cité).

## Correction (25/11/2026)
Les deux pistes : `timezone=GMT` (créneaux aux heures rondes UTC, vérifié le 25/11/2026 à New Delhi et Katmandou) **et** créneau le plus proche du départ à ±30 min (robuste si le fuseau changeait). Fixtures réelles `forecast_delhi_gmt_6h.json`, `forecast_kathmandu_gmt_6h.json`, `forecast_kathmandu_auto_6h.json` (créneaux à :15 UTC) ; `OpenMeteoClientQaTest` réactivé. ADR 005 et architecture §8.2 mis à jour.
