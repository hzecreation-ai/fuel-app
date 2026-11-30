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

## Correction (30/11/2026, branche BUG-033)
Première piste retenue : l'heure la plus chaude **suit les valeurs de la prévision**, et non la fraîcheur de la fenêtre. `SessionForm.toRequest` garde `peak…` tant que la météo n'est pas vide. Seule une saisie manuelle de la température ou de l'humidité l'efface (`withManualTemperature` / `withManualHumidity`, utilisés par l'écran). En modification, `SessionEditing.formOf` relit toujours le pic de l'entrée enregistrée. Résultat : un départ seul décalé donne la même entrée moteur, donc `START_ONLY`, et l'avertissement chaleur est conservé (même moyenne, même pic). À confirmer par le PO : l'avertissement survit à un départ décalé sans nouvelle prévision, comme la température moyenne. Test réactivé ; `SessionEditingTest` (+1).
