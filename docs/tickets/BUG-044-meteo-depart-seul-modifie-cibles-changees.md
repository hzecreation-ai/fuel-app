# BUG-044 — Modification d'une séance : décaler seulement le départ efface les horaires de prises (pic météo retiré)

- **Statut** : corrigé (BUG-033), 30/11/2026. Trouvé en revue + QA de BUG-033 le 30/11/2026, sur `fix/BUG-033-meteo-depart` (1129217).
- **Gravité** : moyenne. Régression du ticket 023 CA3 (« départ seul modifié ⇒ plan et horaires conservés ») introduite par BUG-033. Les cibles affichées sont identiques, mais l'appli annonce que les besoins ont changé et propose d'effacer les horaires enregistrés. L'avertissement chaleur venu de l'heure la plus chaude disparaît aussi sans signal.
- **Lié à** : BUG-033 (CA2, champs `peak…`), 023 (CA3), BUG-019.

## Étapes
1. Nouvelle séance, départ 10:00, 2 h 30, « Récupérer la météo » (prévision avec une heure la plus chaude, par ex. 31 °C à 12 h).
2. Calculer, enregistrer, créer l'échéancier (prises `PENDING`).
3. Rouvrir la séance (« Modifier »), changer **seulement** l'heure : 11:00. Pas de nouvelle prévision (hors ligne, ou « Calculer » avant la relance de 1,5 s).
4. Calculer, « Mettre à jour la séance ».

## Attendu
`SessionChange.START_ONLY` : température et humidité sont inchangées, les cibles aussi ; horaires conservés, aucune confirmation (023 CA3, même comportement qu'avant BUG-033).

## Obtenu
`SessionChange.TARGETS` ⇒ confirmation « horaires effacés » si des prises sont en attente.

Cause : le départ modifié rend la prévision périmée (`forecastOutdated`, BUG-019), donc `weatherSource` passe à `MANUAL` et `SessionForm.toRequest` retire les champs de pic :

```kotlin
// app/src/main/kotlin/app/fuel/feature/session/SessionForm.kt:283-284
peakTemperatureCelsius = forecastPeakTemperature.takeIf { weatherSource == WeatherSource.AUTO },
peakRelativeHumidityPercent = forecastPeakHumidity.takeIf { weatherSource == WeatherSource.AUTO }
```

L'entrée moteur enregistrée contenait `peakTemperatureCelsius = 31.0` ; la nouvelle a `null`. `SessionEditing.changeOf` compare les entrées complètes (`SessionEditing.kt:36`, `request != record.request`) ⇒ `TARGETS`.

## Piste (au développeur et au PO de trancher)
- Garder le pic tant que les valeurs de température / humidité sont celles de la prévision (`weatherFromForecast`, même périmée), ou
- l'exclure de la comparaison de `changeOf` quand température et humidité sont inchangées.
Le PO doit dire si l'avertissement chaleur doit survivre à un départ décalé sans nouvelle prévision.

## Test
`app/src/test/kotlin/app/fuel/feature/session/WeatherWindowQaTest.kt` › `moving only the start of a saved session with a forecast is still a start-only change` (`@Ignore("BUG-044")`), à réactiver.

## Correction (30/11/2026, branche BUG-033) — décision du porteur
Le porteur a tranché le 30/11 : **un départ seul décalé relance la météo (prévision du nouveau créneau) et recalcule**. Le pic n'est pas gardé avec une prévision périmée.
- `SessionForm.toRequest` ne transmet `peak…` que si la source est `AUTO` (prévision de la fenêtre saisie).
- `NewSessionViewModel.calculate()` : si la fenêtre a changé depuis la dernière récupération (position déjà autorisée, météo venue de la prévision), la prévision du nouveau créneau est récupérée **avant** le calcul. Une récupération en cours est attendue. Hors ligne, il n'y a qu'une tentative par fenêtre (BUG-045), puis le calcul se fait avec les valeurs gardées, en source `MANUAL`, sans pic.
- Conséquence pour une séance enregistrée : même prévision ⇒ même entrée moteur ⇒ `START_ONLY`, horaires conservés. Prévision différente ou absente ⇒ `TARGETS` ⇒ proposition de réinitialiser les horaires : c'est le comportement normal du 023, accepté par le porteur.

Tests : `WeatherWindowQaTest` › `moving only the start of a saved session fetches the new slot, start-only when the forecast is the same` (remplace le test `@Ignore`) et `moved start without a new forecast drops the hottest hour (owner decision)` ; `SessionEditingTest` (pic retiré quand le départ bouge sans nouvelle prévision).
