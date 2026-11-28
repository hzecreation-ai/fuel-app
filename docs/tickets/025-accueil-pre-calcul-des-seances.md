# Ticket 025 — Pré-calcul des séances au chargement de l'accueil

- **Statut** : à faire — demandé par le porteur (28/11/2026)
- **Taille** : S/M
- **Dépendances** : 022 (séances Intervals sur l'accueil), 010 (calcul)
- **Réf.** : ENF-9 (performance)

## Besoin
À l'ouverture d'une séance, le calcul peut prendre du temps. Les besoins (glucides, eau, sodium) doivent être **calculés en arrière-plan au chargement de l'accueil**, **sans être affichés sur l'accueil** (décision du porteur du 28/11 : pas de chiffres sur l'accueil), pour que l'ouverture d'une séance soit immédiate.

## Critères d'acceptation
- [ ] CA1 : au chargement de l'accueil (et à l'actualisation), chaque séance à venir (Intervals.icu et séances prévues) est pré-calculée en arrière-plan (hors thread principal), y compris la météo si la position est déjà autorisée ; rien de nouveau n'est affiché sur les cartes.
- [ ] CA2 : l'appui sur une séance pré-calculée affiche le résultat sans attente perceptible (< 300 ms) ; si le pré-calcul n'est pas fini ou a échoué, calcul à la demande comme aujourd'hui avec indicateur de chargement.
- [ ] CA3 : le cache est invalidé si le profil, les paramètres moteur, la séance ou la météo changent ; il n'est pas persisté en base (mémoire de l'appli) et ne contient aucun secret.
- [ ] CA4 : mesurer et noter dans le ticket la cause de la lenteur actuelle (météo ? position ? réseau Intervals ? calcul ?) avant d'optimiser.
- [ ] Tests (ViewModel/cache, invalidation) ; pas de requête réseau supplémentaire au-delà des règles du 022 (au plus une requête auto par minute).
