# Ticket 005 — Moteur : eau et sodium selon la météo

- **Statut** : terminé (D1 validé le 28/11/2026) — 25/11/2026
- **Taille** : M
- **Dépendances** : 001
- **Réf.** : ADR 006, architecture §6.4 ; R5, D1

## Objectif
Estimer l'eau (mL/h) et le sodium (mg/h) à partir de la durée, de l'intensité, du profil de transpiration, de la température, de l'humidité et du poids (facultatif).

## User stories couvertes
HYD-1 (CA1 à CA3).

## Critères d'acceptation
- [x] HYD-1 CA1 : le résultat varie avec chacun des paramètres d'entrée (tests un à un).
- [x] HYD-1 CA2 : garde-fous 300–1 200 mL/h et 200–1 500 mg/h jamais dépassés (tests de propriétés sur une grille d'entrées) ; l'eau conseillée ne dépasse jamais la perte sudorale estimée (prévention de l'hyponatrémie). — avec une réserve : le plancher de 300 mL/h cède devant la limite « ≤ 80 % de la perte » (hypothèse 3)
- [x] HYD-1 CA3 : `assumptions` contient température, humidité, profil (et poids s'il est utilisé). — codes dans `assumptions`, valeurs dans `conditions`
- [x] Sans météo : valeurs par défaut documentées (ex. 20 °C, 50 %) signalées comme hypothèses.
- [~] Sources des taux de sudation et des concentrations sodées citées ; valeurs validées par le porteur (D1). — sources citées ; **validation porteur (D1) en attente**

## Réalisation (developpeur, 25/11/2026)

### Méthode retenue (estimation prudente, R5)
1. **Perte sudorale** S = base(profil : léger 500 / moyen 800 / fort 1 200 mL/h à 20 °C, 50 %, Tempo, 70 kg) × f(température) × f(humidité) × f(intensité) × f(poids / 70 kg, borné 0,75–1,35).
2. **Déficit toléré** D = 2 % du poids (objectif ACSM 2007 ; 70 kg de référence sans poids) ; eau nécessaire = max(0, S × durée − D) / durée.
3. **Eau conseillée** = min(max(nécessaire, 300), min(1 200, **0,8 × S**)). On ne conseille **jamais plus que la perte estimée** (marge de 20 %) : le plancher de 300 mL/h cède devant cette limite (hyponatrémie, Hew-Butler 2015).
4. **Sodium** = eau conseillée × concentration sudorale (faible 500 / moyenne 850 / forte 1 300 mg/L, Baker 2016), borné 200–1 500 mg/h.
5. **Totaux**, perte de poids attendue, avertissements (chaleur ≥ 30 °C, plafonds, perte > 2 %) ; contrôle de plan pour le ticket 006.

### API pour le ticket 006 (composition)
- `HydrationCalculator(parameters).calculate(HydrationInput(durationMinutes, intensity, temperatureCelsius?, relativeHumidityPercent?, sweatProfile?, sweatSaltiness?, bodyMassKg?))` ⇒ `EngineResult<HydrationResult>`.
- `HydrationResult.values : HydrationValues(waterMlPerHour, waterTotalMl, sodiumMgPerHour, sodiumTotalMg, sweatRateMlPerHour, expectedBodyMassLossPercent)` ; `conditions : HydrationConditions(temperatureCelsius, relativeHumidityPercent, sweatProfile, sweatSaltiness, bodyMassKg, bodyMassEntered, durationHours)` ; `steps`, `warnings`, `assumptions`, `engineVersion`, `parameters`.
- `HydrationIntensity` : `Rpe(1..10)`, `Level(IntensityLevel)`, `IntensityFactor(IF)` (vélo avec puissance), même indice commun que CAL-2.
- `HydrationPlanChecker.check(target, plannedWaterMlPerHour, plannedSodiumMgPerHour)` ⇒ `EngineResult<List<WarningCode>>` : `PLANNED_WATER_ABOVE_SWEAT_LOSS`, `PLANNED_WATER_ABOVE_MAX`, `HIGH_WATER_LOW_SODIUM` (≥ 2 h, ≥ 600 mL/h, < 300 mg/L), `PLANNED_SODIUM_ABOVE_MAX` ; erreurs `PLANNED_WATER_INVALID`, `PLANNED_SODIUM_INVALID`.

### Ce qui a été fait
- `engine/src/main/kotlin/app/fuel/engine/`
  - `HydrationParameters.kt` (nouveau) : `SweatProfile`, `SweatSaltiness`, `HydrationParameters` (profils, concentrations, tables f(°C), f(%), f(indice), IF → indice, poids de référence et bornes, 2 %, 0,8, garde-fous, défauts météo 20 °C / 50 %, bornes −20…50 °C, seuil chaleur 30 °C, durée max 48 h, seuils du contrôle de plan). Chaque défaut sourcé en KDoc ; tout est fini et validé à la construction (tables > 0 et non décroissantes, profils et concentrations strictement croissants) ; `@Serializable`.
  - `EngineParameters.kt` : bloc `hydration`.
  - `CalcModel.kt` : unités (°C, %, kg, mL/h, mL, mg/L, mg/h, mg), 21 étapes, avertissements (`WATER_CAPPED_AT_MAX`, `WATER_LIMITED_BY_SWEAT_LOSS`, `EXPECTED_LOSS_ABOVE_TARGET`, `SODIUM_CAPPED_AT_MAX`, `HEAT_STRESS`, `TEMPERATURE_OUTSIDE_TABLE`, `BODY_MASS_FACTOR_BOUNDED` + 4 du contrôle de plan), hypothèses (`HYDRATION_ESTIMATE`, `DEFAULT_TEMPERATURE`, `DEFAULT_HUMIDITY`, `DEFAULT_SWEAT_PROFILE`, `DEFAULT_SWEAT_SALTINESS`, `REFERENCE_BODY_MASS`, `BODY_MASS_USED`), erreurs (`TEMPERATURE_OUT_OF_RANGE`, `HUMIDITY_OUT_OF_RANGE`, `BODY_MASS_OUT_OF_RANGE`, `PLANNED_WATER_INVALID`, `PLANNED_SODIUM_INVALID` ; réutilisées : `DURATION_*`, `RPE_OUT_OF_RANGE`, `INTENSITY_FACTOR_OUT_OF_RANGE`).
  - `hydration/HydrationInput.kt`, `hydration/HydrationCalculator.kt`, `hydration/HydrationPlanChecker.kt` (nouveaux).
- `engine/SOURCES.md` (section HYD-1, URL) ; ADR 006 : « Mise en œuvre (ticket 005) ».
- Tests : `hydration/HydrationCalculatorTest.kt` (20 tests : références, chaque entrée une à une, grille de 135 000 entrées pour les garde-fous, monotonie, validation, paramètres, contrôle de plan), `hydration/HydrationReferenceTablesReportTest.kt` (génère `engine/build/reports/reference-tables-hydration.md`), `EngineParametersSerializationTest` (clés `hydration`).
- `docs/tests.md` non touché (hors périmètre) : cas `H-…` à reprendre par la QA.

### Cas de référence (calculés à la main, testés)
| Cas | Calcul | Résultat |
|---|---|---|
| H-R01 : 2 h Tempo, 20 °C, 50 %, moyen, sans poids | S = 800 ; D = 1 400 ; (1 600 − 1 400) / 2 = 100 ⇒ plancher | **300 mL/h (600 mL), 255 mg/h (510 mg)**, perte 1,43 % |
| H-R02 : 4 h Tempo, 30 °C, 50 %, moyen, 70 kg | S = 800 × 1,3 = 1 040 ; (4 160 − 1 400) / 4 = 690 (plafond 832) | **690 mL/h (2 760 mL), 586,5 mg/h (2 346 mg)**, perte 2,0 %, `HEAT_STRESS` |
| H-R03 : 4 h Seuil, 35 °C, 80 %, fort, très salé, 80 kg | S = 1 200 × 1,45 × 1,09 × 1,2 × 80/70 = 2 601 ; eau plafonnée ; Na 1 200 × 1,3 = 1 560 | **1 200 mL/h, 1 500 mg/h**, perte 7,0 % + 4 avertissements |
| H-R04 : 1 h Facile, 10 °C, léger, peu salé | S = 500 × 0,75 × 0,75 = 281 ; 0,8 × S = 225 < 300 | **225 mL/h** (`WATER_LIMITED_BY_SWEAT_LOSS`), 200 mg/h |
| H-R05 : sans météo ni profil, 2 h Tempo | défauts 20 °C, 50 %, moyen, moyenne, 70 kg, tous signalés | = H-R01 |
| H-R06 : vélo IF 0,75, 2 h | indice 4 ⇒ facteur 0,875 ⇒ S = 700 | 300 mL/h |
| HYD-1 CA1 (base 4 h Tempo 25 °C, 70 kg ⇒ 570 mL/h) | +1 h ⇒ 640 ; Seuil ⇒ 754 ; fort ⇒ 1 030 ; 30 °C ⇒ 690 ; 80 % ⇒ 652,8 ; 80 kg ⇒ 651,4 ; très salé ⇒ Na 741 au lieu de 484,5 | chaque entrée change le résultat |

### Tables par défaut — à valider par le porteur (D1 hydratation/sodium) — générées par le moteur
Cellule : eau mL/h / sodium mg/h (perte sudorale estimée mL/h). Tempo, 50 % d'humidité, sueur moyennement salée.

#### 1 h, Tempo, 50 % d'humidité, sueur moyennement salée, 70 kg saisis — eau mL/h / sodium mg/h (moteur v1)

| Température | Léger | Moyen | Fort |
|---|---|---|---|
| 10 °C | 300 / 255 (sueur 375) | 300 / 255 (sueur 600) | 300 / 255 (sueur 900) |
| 20 °C | 300 / 255 (sueur 500) | 300 / 255 (sueur 800) | 300 / 255 (sueur 1200) |
| 25 °C | 300 / 255 (sueur 575) | 300 / 255 (sueur 920) | 300 / 255 (sueur 1380) |
| 30 °C | 300 / 255 (sueur 650) * | 300 / 255 (sueur 1040) * | 300 / 255 (sueur 1560) * |
| 35 °C | 300 / 255 (sueur 725) * | 300 / 255 (sueur 1160) * | 340 / 289 (sueur 1740) * |

#### 1 h, Tempo, 50 % d'humidité, sueur moyennement salée, sans poids (référence 70 kg) — eau mL/h / sodium mg/h (moteur v1)

| Température | Léger | Moyen | Fort |
|---|---|---|---|
| 10 °C | 300 / 255 (sueur 375) | 300 / 255 (sueur 600) | 300 / 255 (sueur 900) |
| 20 °C | 300 / 255 (sueur 500) | 300 / 255 (sueur 800) | 300 / 255 (sueur 1200) |
| 25 °C | 300 / 255 (sueur 575) | 300 / 255 (sueur 920) | 300 / 255 (sueur 1380) |
| 30 °C | 300 / 255 (sueur 650) * | 300 / 255 (sueur 1040) * | 300 / 255 (sueur 1560) * |
| 35 °C | 300 / 255 (sueur 725) * | 300 / 255 (sueur 1160) * | 340 / 289 (sueur 1740) * |

#### 4 h, Tempo, 50 % d'humidité, sueur moyennement salée, 70 kg saisis — eau mL/h / sodium mg/h (moteur v1)

| Température | Léger | Moyen | Fort |
|---|---|---|---|
| 10 °C | 300 / 255 (sueur 375) | 300 / 255 (sueur 600) | 550 / 468 (sueur 900) |
| 20 °C | 300 / 255 (sueur 500) | 450 / 382 (sueur 800) | 850 / 723 (sueur 1200) |
| 25 °C | 300 / 255 (sueur 575) | 570 / 484 (sueur 920) | 1030 / 876 (sueur 1380) |
| 30 °C | 300 / 255 (sueur 650) * | 690 / 587 (sueur 1040) * | 1200 / 1020 (sueur 1560) * |
| 35 °C | 375 / 319 (sueur 725) * | 810 / 689 (sueur 1160) * | 1200 / 1020 (sueur 1740) * |

#### 4 h, Tempo, 50 % d'humidité, sueur moyennement salée, sans poids (référence 70 kg) — eau mL/h / sodium mg/h (moteur v1)

| Température | Léger | Moyen | Fort |
|---|---|---|---|
| 10 °C | 300 / 255 (sueur 375) | 300 / 255 (sueur 600) | 550 / 468 (sueur 900) |
| 20 °C | 300 / 255 (sueur 500) | 450 / 382 (sueur 800) | 850 / 723 (sueur 1200) |
| 25 °C | 300 / 255 (sueur 575) | 570 / 484 (sueur 920) | 1030 / 876 (sueur 1380) |
| 30 °C | 300 / 255 (sueur 650) * | 690 / 587 (sueur 1040) * | 1200 / 1020 (sueur 1560) * |
| 35 °C | 375 / 319 (sueur 725) * | 810 / 689 (sueur 1160) * | 1200 / 1020 (sueur 1740) * |

`*` : au moins un avertissement (chaleur ≥ 30 °C, eau limitée par la perte, plafond…).

Lecture : avec 70 kg saisis ou sans poids (référence 70 kg), les valeurs sont identiques par construction ; seule l'hypothèse affichée change (`BODY_MASS_USED` / `REFERENCE_BODY_MASS`). Un autre poids modifie la perte et le déficit toléré (ex. 80 kg : 651 mL/h au lieu de 570 dans le cas de base).

#### Comparaison avec les repères usuels
- **ACSM 2007** (vérifié) : éviter un déficit > 2 % du poids, sans boire plus que ses pertes, et adapter à sa sudation (idéalement pesée avant/après). Notre eau vise exactement ce déficit, plafonnée à 80 % de la perte estimée. Repère souvent cité de 0,4–0,8 L/h [INCERTAIN] : nos valeurs à 4 h (300–810 mL/h pour les profils léger et moyen, jusqu'à 1 200 pour un profil fort au chaud) l'encadrent. À 1 h, on reste au plancher de 300 mL/h : le déficit de 2 % n'est pas atteint en une heure.
- **Sudation mesurée** (Barnes 2019, vérifié) : 1,28 ± 0,57 L/h en endurance. Nos pertes estimées vont de 375 à 1 740 mL/h selon le profil et la température, ce qui couvre cette distribution.
- **Sodium** : 255–1 020 mg/h, soit 850 mg par litre d'eau conseillée pour une sueur moyenne (Baker 2016 : ≈ 825 mg/L). C'est au-dessus des boissons de l'effort courantes (20–30 mEq/L ≈ 460–690 mg/L selon ACSM 2007 [INCERTAIN]). Le choix « remplacer l'eau bue à la concentration de la sueur » reste à valider.
- **Hyponatrémie** (Hew-Butler 2015, vérifié via des sources secondaires) : la surconsommation d'eau en est la cause principale. D'où la règle « eau ≤ 80 % de la perte » et l'avertissement de plan `PLANNED_WATER_ABOVE_SWEAT_LOSS` ; le sodium ne protège pas d'un excès d'eau.

### Hypothèses à faire valider par le porteur
1. Profils 500 / 800 / 1 200 mL/h et facteurs température (0,75 à 10 °C … 1,45 à 35 °C), humidité (0,9 à 0 %, 1,15 à 100 %) et intensité (0,5 à RPE 1 … 1,45 à RPE 10) : **calibration du projet** [INCERTAIN quant aux pentes].
2. Objectif de déficit de 2 % du poids et part maximale de **80 %** de la perte estimée (marge de sécurité).
3. **Le plancher de 300 mL/h cède** quand 80 % de la perte estimée est plus bas (ex. 225 mL/h pour un profil léger à 10 °C) : **écart assumé à la lettre de HYD-1 CA2** (« 300–1 200 jamais dépassés ») au profit de la sécurité (R5), signalé par `WATER_LIMITED_BY_SWEAT_LOSS`.
4. Sodium = eau conseillée × concentration de la sueur ; salinité saisie à part (faible / moyenne / forte, défaut moyenne) ; garde-fous 200–1 500 mg/h non sourcés précisément [INCERTAIN] ; **plancher effectif min(200, eau × 1 300 mg/L)** (jamais plus concentré que la sueur la plus salée, `SODIUM_RAISED_TO_MIN`).
5. Facteur poids = poids / 70 kg, **sans borne basse effective** (≈ 0,43 = 30 / 70) et borné en haut à 1,35 ; sans poids, on prend 70 kg (facteur neutre, signalé).
6. Défauts sans météo : 20 °C et 50 % ; températures acceptées de −20 à 50 °C ; table bornée à 0–40 °C (avertissement au-delà) ; avertissement chaleur dès 30 °C, **ou dès 27 °C si humidité ≥ 70 %** (choix du projet, à valider).
7. Pas d'altitude ni de vent (hors ticket) ; la température est supposée constante sur la séance (HYD-2 CA4 en V2).
8. Contrôle de plan : 600 mL/h, 300 mg/L, séance d'au moins 2 h (choix du projet).
9. `ENGINE_VERSION` reste à 1 (ajout seul).
10. Perte sudorale estimée plafonnée à **3 000 mL/h** (choix du projet [INCERTAIN], `SWEAT_LOSS_CAPPED`).
11. Durée minimale **1 min** (BUG-003).

### Codes à traduire dans `:app` (ticket 010)
Étapes, avertissements, hypothèses et erreurs ci-dessus ; libellés des profils et de la salinité ; formulations prudentes du type « estimation, à ajuster selon la soif et vos pesées ; ne buvez pas plus que vous ne transpirez ».

### Comment tester
```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :engine:test     # rapport : engine/build/reports/reference-tables-hydration.md
./gradlew :engine:check    # + couverture JaCoCo ≥ 90 %
```
Exécution réelle (`./gradlew :engine:check --rerun-tasks`) : **BUILD SUCCESSFUL, 176 tests, 0 échec, 0 ignoré** ; couverture 99,2 % des instructions (7 288 / 7 349), 96,4 % des branches (514 / 533), 100 % des lignes (857 / 857). Fichiers `engine/` modifiés conformes à Spotless.

## QA (25/11/2026)

### Exécution réelle
`./gradlew :engine:test :engine:check --rerun-tasks` (JBR d'Android Studio) : **BUILD SUCCESSFUL, 205 tests, 0 échec, 1 ignoré** (le test `@Disabled` de BUG-003). Avant ajout QA : 176 tests, 0 échec, 0 ignoré (résultat du développeur confirmé). Couverture JaCoCo : 99,3 % des instructions (7 300 / 7 349), 96,4 % des branches (514 / 533), 100 % des lignes (857 / 857) — seuil 90 % respecté. `spotlessKotlinCheck` vert. Code de production non modifié.

Tests ajoutés : `engine/src/test/kotlin/app/fuel/engine/hydration/HydrationCalculatorQaTest.kt` (29 tests, dont une grille de **340 200 entrées** : −20…50 °C, 0…100 %, poids absent / 30…200 kg, 3 profils × 3 salinités, RPE 1 et 10, 5 niveaux, IF 0,01 et 1,5, 10 min…48 h). Cas `H-…` dans `docs/tests.md` § 5.

### Critères d'acceptation
| Critère | Statut | Preuve |
|---|---|---|
| HYD-1 CA1 : varie avec chaque paramètre | **passe** | H-E01 (Dev) ; H-P06/H-L04 (température), H-L05 (poids) |
| HYD-1 CA2 : garde-fous 300–1 200 mL/h et 200–1 500 mg/h ; eau ≤ perte estimée | **passe avec réserve** | H-P01…H-P05 sur 340 200 entrées : eau ≤ 0,8 × perte et ≤ 1 200, sodium dans [200, 1 500], totaux = horaire × durée, aucune valeur non finie. Réserve 1 (documentée, hypothèse 3) : le plancher de 300 mL/h cède devant la perte (jusqu'à **81 mL/h** pour un profil léger à −20 °C, H-L07), toujours avec `WATER_LIMITED_BY_SWEAT_LOSS` (H-P02) — à valider par le porteur. Réserve 2 : **BUG-003** (durée infime ⇒ NaN), mineur |
| HYD-1 CA3 : hypothèses citées | **passe** | H-P07 (conditions saisies renvoyées, hypothèse poids), H-R05/H-P09 (5 défauts signalés). Le texte en clair est à faire dans `:app` (ticket 010) |
| Sans météo : défauts 20 °C / 50 % signalés | **passe** | H-R05 (Dev), H-P09 |
| Sources citées ; valeurs validées par le porteur (D1) | **attend le porteur** | sources dans `HydrationParameters` et `engine/SOURCES.md` ; validation D1 non testable |
| ENF-13 : cas de référence couverts | **passe** | H-R01…H-R06 (Dev), rejoués H-NR2 (QA) |
| Non-régression vélo CAL-1 CA2 | **passe** | H-NR1 : 35,06 g/h ; 49,67 g |
| Contrôle de plan (API 006) | **passe** | H-C01…H-C07 : 4 avertissements, seuils pile (eau = perte, 1 200, 1 500, 600 mL/h à 300 mg/L, 2 h pile), NaN/∞ refusés, seuils lus dans `target.parameters`, la cible conseillée ne déclenche jamais d'alerte |

### Bugs
- **BUG-003** (mineur, ouvert) : durée `Double.MIN_VALUE` min acceptée ⇒ heures = 0 ⇒ eau, sodium, totaux et perte = NaN (`Success`). Test H-I07 `@Disabled`. Voir `docs/tickets/BUG-003-moteur-hydratation-duree-infime-nan.md`.

### Remarques (non bloquantes)
- Paramètres : tous les scalaires refusent NaN / ±∞ (H-PA1) — pas de récidive de BUG-002.
- Sodium plancher de 200 mg/h même quand l'eau est limitée à 81 mL/h (≈ 2,5 g/L) : sans risque d'hyponatrémie, mais concentration élevée si le sodium est pris dans la boisson ; à garder en tête pour la composition (ticket 006).
- HYD-2 (météo) hors ticket : vérifié seulement côté moteur (entrées `null` ⇒ défauts signalés).

## Corrections après revue et QA (developpeur, 25/11/2026)

| # | Point | Correction |
|---|---|---|
| BUG-003 / I1 | Durée infime ⇒ 0 h ⇒ NaN | `minDurationMinutes = 1.0` (paramètre fini validé) ⇒ nouvelle erreur **`InputError.DURATION_TOO_SHORT`** ; `heures > 0` vérifié aussi. Test QA H-I07 réactivé (attend `DURATION_TOO_SHORT`) ; H-I06 adapté (0,001 min et moins ⇒ erreur, 1 min ⇒ résultat fini). BUG-003 « corrigé ». |
| I2 / M7 | Le facteur poids remontait chez les personnes légères | `minBodyMassFactor` = `minBodyMassKg / referenceBodyMassKg` (≈ 0,43), avec une validation qui interdit toute borne basse plus haute ; borne haute 1,35 conservée. `BODY_MASS_FACTOR_BOUNDED` n'est levé que si la borne haute agit. Tests : 30 kg ⇒ facteur 30/70 et eau ≤ 0,8 × S calculée avec le poids réel ; H-L05 et H-L07 (QA) recalculés. |
| I3 | Plan au-dessus du plafond conseillé | Nouvel avertissement **`PLANNED_WATER_ABOVE_RECOMMENDED_CEILING`** quand l'eau prévue dépasse l'étape `WATER_CEILING` (= min(1 200, 0,8 S)). `PLANNED_WATER_ABOVE_SWEAT_LOSS` (100 % de S) reste l'alerte forte. Ordre : plafond conseillé, perte, maximum, peu de sodium, sodium max. H-R02 : 900 mL/h ⇒ alerte ; 832 pile ⇒ rien. Le test QA H-C07 (la cible conseillée ne déclenche jamais d'alerte) reste vert. |
| M4 | Sodium plus concentré que la sueur | Plancher effectif = min(200, eau (L/h) × concentration sudorale maximale des paramètres), nouvelle étape **`SODIUM_FLOOR`**, avertissement **`SODIUM_RAISED_TO_MIN`**. Propriétés QA H-P03 renforcées : sodium entre le plancher effectif et 1 500, et jamais au-dessus de eau × 1 300 mg/L. H-R04 : 200 mg/h relevé et signalé. |
| M5 | Perte sudorale sans plafond | Plafond **3 000 mL/h** (`maxSweatRateMlPerHour`, choix du projet [INCERTAIN]) + **`SWEAT_LOSS_CAPPED`**. H-L08 (QA) : S = 3 000, perte attendue 43,2 % sur 48 h. |
| M6 | Chaleur humide | `HEAT_STRESS` aussi dès **27 °C si humidité ≥ 70 %** (`heatStressHumidTemperatureCelsius`, `heatStressHumidityPercent`) ; H-P06 (QA) adapté ; hypothèse 6 à valider. |
| M8 / M9 | Sérialisation, style | Aller-retour d'un bloc `hydration` modifié ; JSON `maxReplacementFractionOfSweat: 1.1` ⇒ `IllegalArgumentException`. `assertEquals` remplace `assertFalse(x != …)`. |
| M10 | Baker 2016 | 35,9 ± 10,4 mmol/L (18,2–70,8) **vérifié sur l'abstract** (Europe PMC) ; citation complète *J Sports Sci* 34(4):358-368. Hoffman & Stuempfle 2015, *Med Sci Sports Exerc* 47(9):1781-1787, également vérifié. |

Tableaux : **inchangés** (régénérés : aucune cellule ne relève des cas modifiés, poids 70 kg, humidité 50 %, sodium ≥ 255 mg/h).

Nouveaux codes à traduire dans `:app` : `DURATION_TOO_SHORT`, `SWEAT_LOSS_CAPPED`, `SODIUM_RAISED_TO_MIN`, `PLANNED_WATER_ABOVE_RECOMMENDED_CEILING`, étape `SODIUM_FLOOR`.

Exécution réelle : `./gradlew :engine:check --rerun-tasks` ⇒ **BUILD SUCCESSFUL, 210 tests (dont 29 QA hydratation), 0 échec, 0 ignoré**. Couverture : 99,1 % des instructions (7 578 / 7 650), 95,6 % des branches (540 / 565), 99,9 % des lignes (889 / 890). Fichiers `engine/` modifiés conformes à Spotless. `ENGINE_VERSION` toujours 1 (aucune séance enregistrée).

## Validation du porteur (28/11/2026)

Toutes les hypothèses et valeurs par défaut de ce ticket (D1) sont **validées telles quelles** par le porteur. Toute modification ultérieure des tables devra incrémenter `ENGINE_VERSION`.
