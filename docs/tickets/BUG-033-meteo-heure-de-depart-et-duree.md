# BUG-033 — Météo : revoir la récupération et tenir compte de l'heure de départ (et de la durée)

- **Statut** : en revue (30/11/2026) — signalé par le porteur en test sur S25 (29/11/2026) ; choix de CA2 à valider par le PO et le porteur
- **Gravité** : majeure (les besoins en eau/sodium dépendent de la météo)
- **Lié à** : 011 (Open-Meteo), 018/022 (séances Intervals : `start_date_local`), 025 (pré-calcul), 023 (modification du départ)

## Constat
Le porteur demande de revoir la récupération de la météo et de prendre en compte l'heure de départ de l'activité.

## À vérifier / corriger
- [x] CA1 : la prévision utilisée correspond **au jour et à l'heure de départ de la séance** dans tous les parcours : saisie manuelle (jour + heure), séance Intervals.icu (date/heure planifiée de l'événement, fuseau local), pré-calcul de l'accueil (025), modification d'une séance (023) — et jamais à « maintenant ». Si l'événement Intervals n'a pas d'heure (journée entière), utiliser une heure par défaut documentée (ex. 09:00) et l'afficher.
- [x] CA2 (choix à valider) : tenir compte de la **durée** : température et humidité **sur toute la fenêtre départ → fin** (ex. moyenne et maximum horaires), et non une seule heure ; les besoins utilisent une valeur représentative (proposition : moyenne pondérée, avertissement chaleur sur le maximum) — à faire valider par le PO/porteur.
- [x] CA3 : l'écran affiche clairement « Météo prévue de 10:00 à 12:30 : 18–24 °C, 60 % » et la source (auto/manuel) ; changer le départ ou la durée relance la récupération (BUG-019 conservé).
- [x] CA4 : départ au-delà de l'horizon (16 jours) ou passé : messages existants (BUG-022) ; pas de requête inutile.
- [x] Tests : fuseau, heure Intervals, journée entière, fenêtre multi-heures, changement de départ/durée.

## Correction (développeur, 30/11/2026)

### CA1 — jour et heure de départ, dans tous les parcours
- Saisie manuelle, Intervals.icu (liste du 018 et ouverture directe du 022), pré-calcul de l'accueil (025) et modification (023) passent tous par `SessionForm.startAtMillis` (jour + heure saisis, fuseau de l'appareil) : jamais « maintenant ».
- Intervals.icu : `start_date_local` est une heure **locale** ; elle est convertie dans le fuseau de l'appareil (test : 07:00 à New York ⇒ 12:00 UTC).
- **Événement sans heure** (date seule `2026-11-27`, ou minuit `T00:00:00` tel qu'Intervals.icu enregistre une journée entière) : départ à **09:00** heure locale (`PlannedWorkoutMapper.DEFAULT_START_TIME`), drapeau `PlannedWorkout.startTimeDefaulted`. Sous le champ Heure : « Heure non précisée dans Intervals.icu : départ à 09:00 par défaut, modifiable. » (disparaît dès que l'heure est changée). Auparavant, la date seule n'était pas lue du tout (départ inconnu). Limite : une séance réellement planifiée à minuit est traitée comme « sans heure ».

### CA2 — fenêtre départ → fin (choix proposé, **à valider PO / porteur**)
- Requête Open-Meteo jusqu'à l'heure de fin (`forecast_hours` couvre la fin), une seule requête.
- Chaque valeur horaire vaut pour l'heure centrée sur son créneau (t − 30 min ; t + 30 min) ; son **poids** = durée de cette heure comprise dans la séance. Ex. 10:00 → 12:30 : 10 h pèse 30 min, 11 h et 12 h 60 min chacune.
- **Besoins** : température et humidité = **moyennes pondérées** (champs du formulaire, modifiables).
- **Avertissement chaleur** : évalué aussi sur **l'heure la plus chaude** de la fenêtre (température et humidité de ce créneau), mêmes seuils qu'avant (≥ 30 °C, ou ≥ 27 °C et ≥ 70 %). La sudation n'est pas calculée sur le maximum. Nouveaux champs facultatifs `HydrationInput.peakTemperatureCelsius / peakRelativeHumidityPercent` (moteur) et `SessionRequest.peak…` (gardés dans l'entrée moteur enregistrée, donc relus en modification) ; ignorés dès que la météo est saisie à la main ou périmée.
- Créneaux manquants ou `null` (fin d'horizon) : ignorés si au moins la moitié de la fenêtre reste couverte, sinon « Pas de prévision disponible » (une moyenne sur une petite partie de la séance serait trompeuse).
- Sans durée (trail estimé sur la distance) : heure de départ seule, comme avant.

### CA3 — affichage et relance
- Sous les champs : « Météo prévue de 10:00 à 12:30 : 18–24 °C, 58 %. Moyennes utilisées pour le calcul, modifiables. » + attribution Open-Meteo. Météo saisie : « Météo saisie à la main. » Capture : `docs/captures/BUG-033-meteo-fenetre.png` (dossier ignoré par git, régénérable : `FUEL_CAPTURES_DIR=… gradlew :app:testDebugUnitTest --tests "*WeatherWindowCaptureTest"`).
- La prévision est liée au départ **et à la durée** (`SessionForm.weatherWindowKey`). Les changer : passage immédiat en `MANUAL` avec « Départ modifié… » (BUG-019 conservé), puis **nouvelle récupération automatique** après 1,5 s sans saisie, si la position est déjà autorisée (aucune boîte de dialogue) ; sinon le message reste. Revenir à la fenêtre d'origine annule la relance. Une seule requête pour une heure tapée chiffre par chiffre.

### CA4
Inchangé : horizon jugé sur le **départ** avant toute position ni requête (messages BUG-022) ; testé avec la nouvelle API.

### Fichiers
- `network/.../weather/WeatherProvider.kt` : `WeatherForecast` (min, pic, humidité au pic ; valeurs par défaut compatibles), `forecastFor(lat, lon, départ, durée)` (par défaut : `forecastAt`).
- `network/.../weather/OpenMeteoClient.kt` : `forecastFor`, `forecast_hours` jusqu'à la fin.
- `network/.../weather/WeatherWindow.kt` (nouveau) : calcul pondéré, pur.
- `network/.../intervals/PlannedWorkoutMapper.kt` : date seule / minuit ⇒ 09:00, `startTimeDefaulted`.
- `engine/.../hydration/HydrationInput.kt`, `HydrationCalculator.kt` : pic pour l'avertissement chaleur.
- `app/.../session/SessionCalculator.kt` (`SessionRequest.peak…`), `SessionForm.kt` (`ForecastWindow`, `withForecast`, `endAtMillis`, `weatherWindowKey`, `defaultedStartTimeText`, `summary`), `IntervalsPick.kt`, `SessionEditing.kt`, `SessionPrecalculator.kt`, `NewSessionViewModel.kt` (fenêtre, relance), `NewSessionScreens.kt`, `WeatherSection.kt`, `res/values/strings_session.xml`.
- Tests : `network/.../weather/WeatherWindowTest.kt` (6), `network/.../intervals/StartTimeDefaultTest.kt` (3), `engine/.../HydrationCalculatorTest.kt` (+1), `app/.../session/WeatherWindowFetchTest.kt` (8 : fenêtre, moyenne/pic, changement de durée, de départ, sans permission, fuseau, journée entière, pré-calcul), `app/.../session/WeatherWindowCaptureTest.kt` (capture).
- Hors périmètre strict, signalé : `network/.../intervals/IntervalsClientQaTest.kt` (QA) attendait un départ `null` pour une date seule ; assertion mise à jour (09:00, signalé).

### Comment tester
- `gradlew spotlessCheck lint test assembleDebug` (vert).
- Sur appareil : Nouvelle séance, 10:00, 2 h 30, « Récupérer la météo » ⇒ « Météo prévue de 10:00 à 12:30 : … ». Changer la durée en 4 h ⇒ « Départ modifié… » puis, 1,5 s après, « … de 10:00 à 14:00 ». Séance Intervals.icu sans heure ⇒ 09:00 et le message sous l'heure.
