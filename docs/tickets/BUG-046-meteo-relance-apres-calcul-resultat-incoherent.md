# BUG-046 — Météo : la relance arrive après « Calculer » et rend le formulaire incohérent avec le résultat (enregistré « AUTO » à tort)

- **Statut** : corrigé (BUG-033), 30/11/2026. Trouvé en revue + QA de BUG-033 le 30/11/2026, sur `fix/BUG-033-meteo-depart` (1129217).
- **Gravité** : moyenne. Parcours naturel : changer l'heure puis toucher « Calculer » tout de suite. Le résultat affiché reste juste pour les valeurs calculées, mais la séance est enregistrée avec la source « AUTO » sur des valeurs qui ne sont pas la prévision de sa fenêtre (contraire à BUG-019 / R8), et le formulaire change en arrière-plan.
- **Lié à** : BUG-033 (CA3, relance après 1,5 s), BUG-019, 023.

## Étapes
1. Nouvelle séance, départ 10:00, 2 h 30, « Récupérer la météo » (21,2 °C).
2. Changer le départ en 14:00 et toucher **aussitôt** « Calculer » (moins de 1,5 s).
3. Rester sur le résultat 2 s, puis « Enregistrer » (ou « Modifier les paramètres »).

## Attendu
Le résultat et la séance enregistrée décrivent la même météo et la même source : soit la relance est annulée / ignorée une fois le calcul lancé (valeurs 21,2 °C, source `MANUAL`, message BUG-019), soit le calcul est refait avec la nouvelle prévision.

## Obtenu
Le calcul est fait avec 21,2 °C (source `MANUAL`). 1,5 s plus tard, le job de relance (`NewSessionViewModel.kt:676-687`) récupère la prévision de 14:00 (26 °C) et l'applique au formulaire (`applyForecast`, `:710`) alors que l'écran affiche le résultat : formulaire 26 °C `AUTO`, résultat 21,2 °C. « Enregistrer » écrit `tempC` = 21,2 (calcul) avec `weatherSource` = `AUTO` (formulaire, `save`), et à la réouverture la séance prétend que 21,2 °C est la prévision de 14:00. Le bouton d'enregistrement passe aussi à « modifié » sans action de l'utilisateur.

Test : assertion « résultat calculé à 21.2 °C, formulaire passé à 26 °C (AUTO) en arrière-plan ».

## Piste
Annuler `weatherRefresh` dans `calculate()` (et ne pas relancer hors de l'étape `FORM`), ou faire vérifier par `applyForecast` qu'aucun calcul n'a été fait depuis le lancement.

## Test
`app/src/test/kotlin/app/fuel/feature/session/WeatherWindowQaTest.kt` › `calculation done before the automatic refresh stays consistent with the form` (`@Ignore("BUG-046")`), à réactiver.

## Correction (30/11/2026, branche BUG-033)
`calculate()` annule la relance en attente dès qu'un calcul réussit. La relance ne part qu'à l'étape `FORM`. `applyForecast` ignore toute réponse arrivée hors du formulaire. Résultat et séance enregistrée gardent donc les valeurs calculées, avec la source `MANUAL` (message BUG-019). « Modifier les paramètres » (retour au formulaire) relance la récupération pour la fenêtre modifiée. Test réactivé.
