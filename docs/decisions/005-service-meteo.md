# ADR 005 — Service météo : Open-Meteo

- **Statut** : proposé (24/11/2026)
- **Besoins** : HYD-2, H5 (service gratuit sans clé utilisateur), ENF-3, R8.

## Contexte
Il faut la température et l'humidité prévues au lieu et à l'heure de départ (jusqu'à quelques jours à l'avance), gratuitement, sans clé à demander à l'utilisateur ni secret à cacher.

## Options
1. **Open-Meteo** — sans clé pour le non commercial, prévisions horaires 16 jours, CC BY 4.0.
2. OpenWeatherMap / WeatherAPI / Tomorrow.io — clé API obligatoire (secret dans l'APK ou serveur relais à créer), quotas gratuits variables.
3. Météo-France (API publique) — clé/compte nécessaire, couverture France surtout.

## Décision
**Open-Meteo** — vérifié le 24/11/2026 :
- Endpoint `https://api.open-meteo.com/v1/forecast` (https://open-meteo.com/en/docs). **Paramètres réellement utilisés** (ticket 011, revérifiés le 25/11/2026 par des appels réels) : `hourly=temperature_2m,relative_humidity_2m`, `timezone=GMT`, `timeformat=unixtime`, `past_hours=1`, `forecast_hours=N` (0 à 384 = 16 jours, comptés depuis l'heure courante). `apparent_temperature` et `dew_point_2m` ne sont pas demandés : le moteur n'utilise que température et humidité.
- `timezone=GMT` plutôt que `auto` (BUG-021) : avec `auto`, les créneaux suivent les heures rondes locales et tombent à :30 / :45 UTC (Inde, Népal…). Le client retient en plus le créneau le plus proche du départ à ±30 min.
- Gratuit **sans clé** pour un usage **non commercial** (appli sans abonnement ni publicité), < 10 000 appels/jour, 5 000/h, 600/min ; licence **CC BY 4.0** ⇒ attribution affichée (https://open-meteo.com/en/terms).
- Coordonnées arrondies à 2 décimales (~1 km), envoyées à Open-Meteo pour la seule prévision (avec l'adresse IP du téléphone, inhérente à tout appel), localisation approximative ponctuelle, non conservée.
- Client derrière une interface `WeatherProvider` (remplaçable). Saisie manuelle toujours possible (HYD-2 CA2).

## Conséquences
- + Aucun secret, aucun serveur, très faible volume d'appels.
- − Si l'appli devient payante ou affiche de la publicité (Q2), passer à un plan Open-Meteo payant ou changer de fournisseur (l'interface le permet).
- − Dépendance à un tiers gratuit sans SLA (R8) : erreurs gérées, valeurs modifiables.
