# BUG-205 — Natation : « Hypothèses retenues » du détail inexactes pour une séance sans prise

- **Statut** : ouvert (09/12/2026, revue + QA du 084-f) — à corriger **avant le 084-j** (natation visible)
- **Gravité** : mineure **latente** — textes faux ou contradictoires dans « Comment c'est calculé », aucun chiffre faux ; inatteignable aujourd'hui (natation masquée, D6)
- **Lié à** : 084-b (note technique (b), séance sans prise : étapes de cible retirées, `ALLOWED_FLUID_DEFICIT` retiré), 084-c (`BODY_MASS_USED_IN_WATER`), 084-f (CA5 : détail d'une séance sans prise = durée, perte de sueur estimée, perte de poids attendue)

## Constat
Le moteur classe les étapes et les avertissements d'une séance sans prise (`engine/.../session/NoIntakeScope.kt`), mais **pas les hypothèses** (`calculation.assumptions`). L'écran du détail les affiche toutes, si bien qu'une séance de piscine (aucune cible) montre :
- « Sans capteur de puissance, la cible est une estimation à partir de la durée et de l'intensité ressentie. » (`engine_assumption_perceived_effort_estimate`) — il n'y a **aucune cible** ;
- « Ton poids est utilisé pour la perte d'eau tolérée et la perte de poids attendue. » (`engine_assumption_body_mass_used_in_water`) — la perte d'eau tolérée n'est **plus calculée** sans prise (note du 084-b).

Sur la même page, la méthode dit « Rien à prendre pendant cette séance : aucune cible de glucides, d'eau ni de sodium n'est calculée ». Les deux textes se contredisent.

## Étapes
1. Captures du 084-f : `FUEL_CAPTURES_DIR=<dossier> ./gradlew :app:testDebugUnitTest --tests '*SwimmingResultCaptureTest' --rerun`.
2. Ouvrir `084-f-piscine-detail-clair-haut.png` (piscine 60 min, détail).

## Attendu
Pour une séance sans prise pendant, « Hypothèses retenues » ne cite que ce qui sert encore (estimation de la sueur d'après l'eau, eau par défaut, salinité si elle sert, poids pour la perte de poids attendue seulement) : rien sur une « cible » ni sur la « perte d'eau tolérée ».

## Obtenu
Les deux puces ci-dessus sont affichées (capture `084-f-piscine-detail-clair-haut.png`, revue + QA du 084-f).

## Piste (à trancher par l'architecte)
Classer aussi les hypothèses dans le moteur (`NoIntakeScope`, comme les étapes et les avertissements) et retirer `PERCEIVED_EFFORT_ESTIMATE` d'une séance sans prise ; pour le poids, une variante « sans prise » de `BODY_MASS_USED_IN_WATER` (« Ton poids sert seulement à la perte de poids attendue. »), texte à faire relire par le PO. Corpus `golden/engine-v8` : vérifier l'effet sur les cas de natation sans prise. Test : détail d'une piscine 60 min sans ces deux textes ; vélo, course, trail inchangés.

## Propositions du PO (relecture des textes du 084-f, 09/12/2026, [`docs/revues/2026-12-09-084f-textes-po.md`](../revues/2026-12-09-084f-textes-po.md) § 3, Q2 et Q3)
- **« Sans capteur de puissance… »** (`engine_assumption_perceived_effort_estimate`) :
  - séance sans prise : **à masquer**, tri par le moteur (hypothèse classée « cible pendant », retirée quand `intakesDuring` est `None`), pas par l'écran ; si le corpus `engine-v8` change, arbitrage de l'architecte ;
  - natation avec ravitaillement : **variante** « La cible de glucides est une estimation à partir de la durée et de l'intensité ressentie. » (texte commun inchangé pour la course, le trail et le vélo sans capteur).
- **`engine_assumption_body_mass_used_in_water`** : deux variantes choisies d'après `intakesDuring` (choix d'un texte, pas d'une règle) :
  - avec prise : « Ton poids ne change pas l'estimation de ta sueur dans l'eau ; il sert à la perte d'eau tolérée et à la perte de poids attendue. »
  - sans prise : « Ton poids ne change pas l'estimation de ta sueur dans l'eau ; il sert seulement à la perte de poids attendue. »
