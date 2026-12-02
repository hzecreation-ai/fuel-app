# BUG-119 — Ravito à 200 % : le « + » du compteur d'une boisson est écrasé à 16 dp de large

- **Statut** : corrigé (02/12/2026)
- **Gravité** : majeure (bouton principal de l'écran presque inutilisable en grande police, cible < 48 dp ; pas de risque santé)
- **Lié à** : 066 (CA4, CA5), kit 060 (`QuantityStepper`), `SegmentedGroup.kt` (`SegmentRow`)
- **Trouvé par** : revue + QA du 066 (02/12/2026), test `FuelingJQaTest` QA-066-02b (ignoré en attendant le correctif)

## Étapes
1. Téléphone de 360 dp de large, police du système à 200 %.
2. Composer le ravito d'une sortie vélo de 2 h ; ajouter plusieurs fois un bidon de 500 mL (compteur « 2 250 mL » ou plus).
3. Regarder la ligne du bidon dans « Ton plan ».

## Attendu
« − » et « + » font 48 × 48 dp, séparés par le compteur (CA4) ; le compteur reste entier (CA5).

## Obtenu
Le compteur passe bien sous le nom, mais la rangée « − 2 250 mL + » est plus large que la place disponible : `QuantityStepper` mesure ses enfants dans l'ordre (« − » 48 dp, compteur en `figureXSmall` 48 sp, puis « + » avec ce qui reste), si bien que le « + » ne reçoit que **16 dp de large** (mesuré : `Ajouter Bidon 500 mL boisson 60 g/L 48 x 144` px en xxhdpi). Visible sur la capture QA (pastille « + » réduite à un trait). À 100 %, 110 % et 130 % : rien à signaler.

## Piste (à trancher par le développeur / l'architecte, kit 060)
- Mesurer les deux boutons avant le compteur (ex. `Modifier.weight(1f, fill = false)` sur le texte) pour garantir 48 dp ;
- et, pour que le compteur ne soit pas coupé (« 2 250 m|L »), réduire sa taille de police quand la place manque (comme le chrono de la séance en cours), ou l'écrire en deux lignes nombre / unité.
- Réactiver `FuelingJQaTest` « every clickable target is at least 48 dp at 200 percent » et « every text stays whole … at 200 percent ».

## Correction (développeur, 02/12/2026)
Dans le kit (`ui/components/QuantityStepper.kt`) : le compteur porte un poids (`weight(1f, fill = false)`), donc il est mesuré **après** les deux boutons, qui gardent toujours 48 × 48 dp. S'il manque de place, le compteur passe sur deux lignes au plus (« 4 500 / mL ») puis rétrécit (`TextAutoSize`, jusqu'à 14 sp, plancher du §1.3) ; jamais coupé ni tronqué.
Tests : `QuantityStepperNarrowTest` (kit, 2 : « 2 250 mL » sur 200 dp et « 12 250 mL » sur 150 dp à 200 %) ; `FuelingJQaTest` QA-066-02b réactivé. Capture : `docs/captures/066-apres-compteur-sombre-200.png`.
