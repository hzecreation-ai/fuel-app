# BUG-205 — Natation : « Hypothèses retenues » du détail inexactes pour une séance sans prise

- **Statut** : en revue (corrigé le 09/12/2026 avec le 084-j, branche `feature/084-j-natation-visible`) — ouvert le 09/12/2026 (revue + QA du 084-f)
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

## Réalisation (09/12/2026, développeur, avec le 084-j)
**Choix technique** : le tri est fait **par le moteur** (classement exhaustif, comme les étapes et les avertissements), mais **sans changer le résultat du calcul**. Retirer les hypothèses de `SessionResult` lui-même (piste de la fiche) aurait changé les sorties figées des 292 cas de natation sans prise du corpus `golden/engine-v8` (les hypothèses y sont comparées), donc imposé `ENGINE_VERSION = 9` et un corpus v9 (procédure de l'ADR 013 § 3, décision écrite de l'architecte), alors que l'ADR 014 réserve la v9 au multisport. Le tri est un choix de présentation des codes : il est fait par une fonction du moteur qui ne touche à aucune sortie figée.
- `:engine` — `session/NoIntakeScope.kt` : `noIntakeScope(AssumptionCode)` (troisième `when` exhaustif ; « cible pendant » = `PERCEIVED_EFFORT_ESTIMATE`, `DEFAULT_VARIABILITY_INDEX`, `MECHANICAL_WORK_AS_KCAL`, `PLANNED_WORK_USED`, `DEFAULT_SWEAT_SALTINESS` — la salinité ne sert qu'au sodium, nul sans prise —, `CARB_TYPE_UNKNOWN`) ; fonction publique `IntakesDuringEffort.shownAssumptions(list)` (toutes si les prises sont permises) et `SessionResult.shownAssumptions`. `SessionResult`, `SessionCarbs.assumptions` et `HydrationResult.assumptions` inchangés ; `ENGINE_VERSION` reste 8 ; corpus v7 et v8 intacts et verts.
- `:app` — `SessionCalculation.shownAssumptions` (lu par le détail du calcul et par `CalcDetailsSnapshot`, détail figé de l'historique) ; `SessionCalculation.assumptions` garde la liste complète (corpus).
- Textes (propositions du PO, relecture du 084-f, Q2 et Q3) : `AssumptionCode.text(resources, calculation)` choisit le texte (choix d'un texte, pas d'une règle) — `PERCEIVED_EFFORT_ESTIMATE` en natation : « La cible de glucides est une estimation à partir de la durée et de l'intensité ressentie. » (`when` exhaustif sur le sport, comme `cappedTextVariant`) ; `BODY_MASS_USED_IN_WATER` : variante avec prise (texte de `engine_assumption_body_mass_used_in_water` remplacé) et sans prise (`engine_assumption_body_mass_used_in_water_no_intake`). Vélo, course, trail : textes communs inchangés.
- Tests : `engine/.../NoIntakeAssumptionsTest` (piscine 60 min, eau libre sans ravitaillement et sans poids, eau libre avec ravitaillement, sports à terre inchangés, liste exacte des hypothèses retirées) ; `app/.../SwimmingAssumptionsTest` (détail d'une piscine 60 min sans « Sans capteur de puissance » ni « perte d'eau tolérée » ; variantes avec ravitaillement ; détail figé de l'historique ; vélo, course, trail : même liste et mêmes textes).

**Question à l'architecte (non bloquante)** : garder ce tri d'affichage, ou, au prochain changement de version du moteur (v9, multisport), retirer ces hypothèses du résultat lui-même dans `withoutIntakes` (le corpus v9 le figera) ? Recommandation du développeur : le faire avec la v9, sans version dédiée.

## Comment tester
- `./gradlew :engine:test --tests '*NoIntakeAssumptionsTest'` et `./gradlew :app:testDebugUnitTest --tests '*SwimmingAssumptionsTest' --tests '*GoldenCorpus*'`.
- Capture : `FUEL_CAPTURES_DIR=<dossier> ./gradlew :app:testDebugUnitTest --tests '*SwimmingResultCaptureTest' --rerun`, puis `084-f-piscine-detail-clair-haut.png` : « Hypothèses retenues » sans la cible ni la perte d'eau tolérée.

## Revue + QA (09/12/2026)
**Verdict : vert — corrigé.** Commit d72b68e.
- Attendu vérifié : capture `084-f-piscine-detail-clair-haut` (piscine 60 min) : « Hypothèses retenues » = estimation eau / sodium, température de l'eau par défaut, « Ton poids ne change pas l'estimation de ta sueur dans l'eau ; il sert seulement à la perte de poids attendue. » ; plus de « Sans capteur de puissance » ni de « perte d'eau tolérée ». Tests `NoIntakeAssumptionsTest` (5) et `SwimmingAssumptionsTest` (4) verts.
- Vélo, course, trail : liste identique (`Allowed` ⇒ toutes les hypothèses, déjà sans doublon) et textes communs (`when` exhaustif sur le sport) ; testés.
- Moteur : tri par une fonction du moteur (`when` exhaustif, sans `else`), `SessionResult` inchangé ⇒ `ENGINE_VERSION` 8 et corpus v7 / v8 intacts et verts : légitime.
- Contre-épreuve : `PERCEIVED_EFFORT_ESTIMATE` reclassée ⇒ 3 tests échouent ; annulée.
- Remarque (architecte, non bloquante) : `CalcDetailsSnapshot` enregistre la liste triée dans `calcDetailsJson` (archive / export) plutôt que celle du moteur.
- Question ouverte : suppression dans `withoutIntakes` à la v9 (architecte).
