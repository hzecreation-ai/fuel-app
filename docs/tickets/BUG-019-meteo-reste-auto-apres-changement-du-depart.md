# BUG-019 — Météo : la prévision reste « AUTO » après un changement de l'heure ou du jour de départ

- **Statut** : corrigé (25/11/2026, ticket 011)
- **Gravité** : importante (valeurs fausses présentées comme la prévision du départ ; R8, HYD-2 CA1)
- **Trouvé par** : qa, ticket 011 (25/11/2026)
- **Environnement** : émulateur `Pixel_6` (API 34), position Paris (`geo fix 2.35 48.85`)

## Étapes
1. Nouvelle séance, départ « Aujourd'hui » 15:00, « Récupérer la météo » ⇒ 5,6 °C / 91 %, « Prévision pour l'heure
   de départ, modifiable. » et « Données météo : Open-Meteo.com ».
2. Toucher « Demain » (ou changer l'heure, par ex. 07:00).

## Attendu
Les valeurs ne sont plus présentées comme la prévision du départ : soit la source repasse en `MANUAL` (et la mention
disparaît), soit l'appli propose de mettre à jour la météo pour le nouveau départ.

## Obtenu
5,6 °C / 91 % (prévision d'aujourd'hui 15 h) restent affichés avec « Prévision pour l'heure de départ » et
l'attribution ; la séance est enregistrée avec la source `AUTO`. Une nouvelle récupération donne 5,1 °C / 68 % pour
demain 15 h : l'écart montre que les valeurs affichées étaient fausses pour le départ choisi.

## Test
`app/src/test/.../feature/session/WeatherFetchQaTest.kt` :
`changing the departure after a fetch no longer claims a forecast for the departure time` (`@Ignore("BUG-019")`,
échoue sans correction).

## Piste
`SessionForm.weatherFromForecast` n'est remis à `false` que par l'édition des champs température/humidité
(`NewSessionScreens.kt:273,281`). Mémoriser l'instant de départ de la prévision (`forecastStartAtMillis`) dans
`SessionForm` et considérer la source `AUTO` seulement s'il est égal à `startAtMillis(...)` ; sinon `MANUAL` (ou
message « Départ modifié : mettre à jour la météo ? »).

## Correction (25/11/2026)
`SessionForm.forecastDeparture` mémorise le départ (jour + heure lue, insensible à « 7h » / « 07:00 ») de la prévision. `weatherSource` n'est `AUTO` que si ce départ est inchangé (`forecastOutdated` sinon) : valeurs gardées, source `MANUAL`, libellé « Départ modifié : récupérez à nouveau la météo, ou vérifiez les valeurs. » à la place de « Prévision pour l'heure de départ ». Revenir au même départ rend `AUTO`. Tests : `WeatherFetchQaTest` (réactivé), `WeatherFetchTest` (2 tests).
