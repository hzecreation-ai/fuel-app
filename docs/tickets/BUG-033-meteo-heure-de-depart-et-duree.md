# BUG-033 — Météo : revoir la récupération et tenir compte de l'heure de départ (et de la durée)

- **Statut** : ouvert — signalé par le porteur en test sur S25 (29/11/2026) — **non prioritaire** (porteur, 29/11) : à traiter après le 015
- **Gravité** : majeure (les besoins en eau/sodium dépendent de la météo)
- **Lié à** : 011 (Open-Meteo), 018/022 (séances Intervals : `start_date_local`), 025 (pré-calcul), 023 (modification du départ)

## Constat
Le porteur demande de revoir la récupération de la météo et de prendre en compte l'heure de départ de l'activité.

## À vérifier / corriger
- [ ] CA1 : la prévision utilisée correspond **au jour et à l'heure de départ de la séance** dans tous les parcours : saisie manuelle (jour + heure), séance Intervals.icu (date/heure planifiée de l'événement, fuseau local), pré-calcul de l'accueil (025), modification d'une séance (023) — et jamais à « maintenant ». Si l'événement Intervals n'a pas d'heure (journée entière), utiliser une heure par défaut documentée (ex. 09:00) et l'afficher.
- [ ] CA2 : tenir compte de la **durée** : température et humidité **sur toute la fenêtre départ → fin** (ex. moyenne et maximum horaires), et non une seule heure ; les besoins utilisent une valeur représentative (proposition : moyenne pondérée, avertissement chaleur sur le maximum) — à faire valider par le PO/porteur.
- [ ] CA3 : l'écran affiche clairement « Météo prévue de 10:00 à 12:30 : 18–24 °C, 60 % » et la source (auto/manuel) ; changer le départ ou la durée relance la récupération (BUG-019 conservé).
- [ ] CA4 : départ au-delà de l'horizon (16 jours) ou passé : messages existants (BUG-022) ; pas de requête inutile.
- [ ] Tests : fuseau, heure Intervals, journée entière, fenêtre multi-heures, changement de départ/durée.
