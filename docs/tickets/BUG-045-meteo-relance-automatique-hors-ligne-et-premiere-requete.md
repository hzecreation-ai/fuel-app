# BUG-045 — Météo : relance automatique à chaque saisie hors ligne, absente si la fenêtre change pendant la 1re récupération

- **Statut** : ouvert. Trouvé en revue + QA de BUG-033 le 30/11/2026, sur `fix/BUG-033-meteo-depart` (1129217).
- **Gravité** : mineure (requêtes et positions demandées en trop hors ligne, message d'échec qui réapparaît sans action de l'utilisateur ; dans le 2e cas, contournement : toucher « Récupérer la météo »).
- **Lié à** : BUG-033 (CA3), BUG-019, BUG-020.

Les deux défauts viennent de la condition de `NewSessionViewModel.refreshOutdatedForecast` (`NewSessionViewModel.kt:676-687`), appelée après **chaque** `edit` (`:379`) et déclenchée seulement si `form.forecastOutdated` (`:679`).

## Cas A — hors ligne, une requête par saisie
### Étapes
1. Départ 10:00, 2 h 30, « Récupérer la météo » (succès).
2. Couper le réseau. Changer le départ en 11:00 ⇒ 1,5 s après, relance, échec « pas de connexion » : normal.
3. Changer ensuite l'intensité, le niveau, les glucides… (champs sans lien avec la fenêtre), en marquant une pause entre chaque.

### Attendu
Une seule relance automatique par changement de fenêtre (départ / durée). Les autres saisies ne relancent rien ; l'utilisateur peut toujours toucher « Récupérer la météo ».

### Obtenu
Chaque saisie relance, 1,5 s après, une demande de position + une requête Open-Meteo, et le message d'échec réapparaît (test : 4 requêtes au lieu de 2 pour 2 saisies d'intensité). Tant que la prévision reste périmée (échec, horizon), toute saisie relance.

## Cas B — durée changée pendant la toute première récupération
### Étapes
1. Départ 10:00, 2 h 30, aucune météo encore. « Récupérer la météo ».
2. Pendant le chargement, changer la durée en 4 h.

### Attendu (CA3)
La réponse 2 h 30 est ignorée (BUG-020) et la récupération est relancée pour 10:00 → 14:00, comme quand une prévision existait déjà.

### Obtenu
Réponse ignorée, message « Départ modifié : récupérez à nouveau la météo… », **aucune relance** : `forecastOutdated` est faux tant qu'aucune prévision n'a été appliquée, donc aucun job n'est programmé. (Le même changement pendant une relance automatique, lui, est bien suivi d'une nouvelle requête.)

## Piste
Mémoriser la fenêtre pour laquelle la relance a été tentée (ne relancer que si `weatherWindowKey` a changé depuis), et programmer aussi la relance quand une récupération est en cours pour une autre fenêtre (`WeatherFetch.Loading` + clé lancée ≠ clé actuelle).

## Tests
`app/src/test/kotlin/app/fuel/feature/session/WeatherWindowQaTest.kt` › `offline - one automatic retry per window change, not one per unrelated edit` et `duration changed during the very first request - the new window is fetched too` (`@Ignore("BUG-045")`), à réactiver.
