# BUG-020 — Météo : la réponse écrase la température saisie pendant le chargement

- **Statut** : corrigé (25/11/2026, ticket 011)
- **Gravité** : mineure à importante (perte silencieuse d'une saisie ; R8 « valeurs modifiables »)
- **Trouvé par** : qa, ticket 011 (25/11/2026)
- **Environnement** : émulateur `Pixel_6` (API 34) ; la récupération y dure ~10 s (attente du fournisseur de position)

## Étapes
1. Nouvelle séance, « Récupérer la météo » (le bouton passe à « Récupération de la météo… »).
2. Pendant le chargement, saisir `25` dans « Température (°C) ».
3. Attendre la fin.

## Attendu
La saisie de l'utilisateur, plus récente, est gardée (réponse ignorée ou proposée), ou les champs sont en lecture
seule pendant le chargement.

## Obtenu
`25` est remplacé par `5,8` (et l'humidité par `93`), source `AUTO`. Idem si l'heure de départ est modifiée pendant
le chargement : la prévision de l'ancienne heure est appliquée (cumul avec BUG-019).

## Test
`WeatherFetchQaTest` : `a value typed while loading is not overwritten by the late answer` (`@Ignore("BUG-020")`).

## Piste
`NewSessionViewModel.fetchWeather()` (`NewSessionViewModel.kt:273-281`) applique `withWeather` sans vérifier que le
formulaire n'a pas changé. Retenir `form` (ou `startMillis` + textes météo) au lancement ; à la réponse, n'appliquer
que si température, humidité et départ sont inchangés, sinon ignorer (ou annuler le `Job` dès qu'on édite la météo
ou le départ).

## Correction (25/11/2026)
`fetchWeather()` retient `SessionForm.weatherFetchKey` (départ + textes météo + source) au lancement ; `applyForecast()` n'applique la réponse que si la clé est inchangée. Saisie météo pendant le chargement ⇒ réponse ignorée sans message ; départ modifié ⇒ réponse ignorée + « Départ modifié… ». Tests : `WeatherFetchQaTest` (réactivé), `WeatherFetchTest`.
