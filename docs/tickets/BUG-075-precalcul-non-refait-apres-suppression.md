# BUG-075 — Après la suppression d'une séance terminée, l'écran « Calcul en cours » revient sur la vignette Intervals.icu

- **Statut** : ouvert — signalé par le porteur sur le S25 (30/11/2026)
- **Gravité** : moyenne (lenteur, écran noir que le ticket 025 devait supprimer)
- **Lié à** : 025 (pré-calcul des séances Intervals.icu), 022 (calcul direct depuis la vignette), 045 (vignette « Terminée »), 016 (suppression depuis l'historique)

## Constat (porteur)
1. Une séance Intervals.icu est enregistrée puis **terminée** ; sa vignette affiche « Terminée ».
2. Je supprime cette séance terminée.
3. Je touche à nouveau la même vignette Intervals.icu pour créer une 2ᵉ séance : **l'écran noir « Calcul en cours… » réapparaît**, comme avant le ticket 025.

## Rappel du ticket 025 (porteur)
L'ouverture d'une séance Intervals.icu était lente, à cause du calcul fait au moment de l'appui. Le 025 fait ce calcul à l'avance, pour que l'appui affiche aussitôt le résultat, sans l'écran noir « Calcul en cours ».

## Attendu
Après la suppression d'une séance liée à un événement Intervals.icu (terminée, interrompue ou prévue), le pré-calcul de cet événement est **refait ou réutilisé**. L'appui suivant sur la vignette ouvre le résultat **immédiatement**, comme pour une vignette jamais enregistrée.

## Critères d'acceptation
- [ ] CA1 : reproduire le problème dans un test (séance liée → terminée → supprimée → appui sur la vignette ⇒ résultat pré-calculé disponible, aucun calcul à la demande).
- [ ] CA2 : cause identifiée et documentée (pré-calcul jamais fait pour un événement déjà enregistré ? cache invalidé à la suppression sans recalcul ? clé de cache ?).
- [ ] CA3 : correction couvrant tous les chemins de suppression : fiche de l'historique (016), fiche ouverte depuis l'accueil (045), suppression d'une séance prévue (023), suppression totale (017, sans objet), et l'import (017).
- [ ] CA4 : aucune régression du 025 (pré-calcul limité, pas de requête météo inutile, horizon de 16 jours) ni du 045 (statut « Terminée »).
