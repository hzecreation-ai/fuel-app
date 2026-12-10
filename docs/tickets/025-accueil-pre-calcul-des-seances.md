# Ticket 025 — Pré-calcul des séances au chargement de l'accueil

- **Statut** : terminé (fusionné, PR #11, 28–29/11/2026) ; était en revue — demandé par le porteur (28/11/2026), branche `feature/025-pre-calcul`
- **Taille** : S/M
- **Dépendances** : 022 (séances Intervals sur l'accueil), 010 (calcul)
- **Réf.** : ENF-9 (performance)

## Besoin
À l'ouverture d'une séance, le calcul peut prendre du temps. Les besoins (glucides, eau, sodium) doivent être **calculés en arrière-plan au chargement de l'accueil**, **sans être affichés sur l'accueil** (décision du porteur du 28/11 : pas de chiffres sur l'accueil), pour que l'ouverture d'une séance soit immédiate.

## Critères d'acceptation
- [x] CA1 : au chargement de l'accueil (et à l'actualisation), chaque séance à venir (Intervals.icu et séances prévues) est pré-calculée en arrière-plan (hors thread principal), y compris la météo si la position est déjà autorisée ; rien de nouveau n'est affiché sur les cartes.
- [x] CA2 : l'appui sur une séance pré-calculée affiche le résultat sans attente perceptible (< 300 ms) ; si le pré-calcul n'est pas fini ou a échoué, calcul à la demande comme aujourd'hui avec indicateur de chargement.
- [x] CA3 : le cache est invalidé si le profil, les paramètres moteur, la séance ou la météo changent ; il n'est pas persisté en base (mémoire de l'appli) et ne contient aucun secret.
- [x] CA4 : mesurer et noter dans le ticket la cause de la lenteur actuelle (météo ? position ? réseau Intervals ? calcul ?) avant d'optimiser.
- [x] Tests (ViewModel/cache, invalidation) ; pas de requête réseau supplémentaire au-delà des règles du 022 (au plus une requête auto par minute).

## Mesure (CA4)
Cause : l'attente de la **position** (`AndroidCoarseLocationProvider.current()`, jusqu'à 10 s de délai) puis de la **prévision Open-Meteo** (réseau) avant le calcul ; le calcul lui-même est négligeable (≈ 0,011 ms par séance, mesuré sur JVM, 1 000 appels de `SessionCalculator`) et la séance Intervals.icu vient déjà du cache mémoire du 022 (aucune requête à l'ouverture).

## Réalisation
- `SessionPrecalculator` (`feature/session`) : même chemin que le calcul direct du 022 (`toPrefill`, météo si la position est déjà autorisée, `SessionCalculator`), sur `Dispatchers.Default` ; une seule position par passe ; séances à compléter ignorées. Cache mémoire (instance unique dans `AppContainer`), sans clé ni coordonnées.
- Invalidation : séance (contenu), profil, paramètres moteur (`SessionCalculator.parameters`, désormais public), permission de localisation, âge > 30 min (prévision) ; échec de position/météo jamais mis en cache ; séances sorties de la liste oubliées, cache vidé à la déconnexion.
- `HomeViewModel` : pré-calcul à chaque liste reçue (ouverture, actualisation) ou profil modifié, pour les séances Intervals non encore enregistrées ; aucun changement d'affichage.
- `NewSessionViewModel.openFromHome` : pré-calcul valable ⇒ résultat affiché aussitôt ; sinon calcul à la demande inchangé (indicateur de chargement).
- Séances prévues (enregistrées) : leurs besoins sont déjà calculés et stockés en base, leur ouverture (Ravito) n'appelle ni position, ni météo, ni moteur : rien à pré-calculer.
- Réseau : aucune requête Intervals.icu ajoutée (liste du cache du 022) ; au plus une position et une prévision par séance non encore en cache, renouvelées au plus toutes les 30 min.

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests "*SessionPrecalculatorTest"` (cache, invalidation, échec météo non mis en cache, ouverture immédiate sans position, repli sur le calcul à la demande).
- Sur appareil (position autorisée) : ouvrir l'accueil, attendre quelques secondes, toucher une séance Intervals.icu à venir : le résultat s'affiche sans barre de chargement.
