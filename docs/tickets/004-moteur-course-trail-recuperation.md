# Ticket 004 — Moteur : glucides sans capteur (course, trail, vélo) + récupération

- **Statut** : terminé (D1 validé le 28/11/2026) — 25/11/2026
- **Taille** : M
- **Dépendances** : 003
- **Réf.** : ADR 006, architecture §6.2–6.3 ; R6, Q5, D1

## Objectif
Calcul simplifié par durée × intensité (RPE 1–10 ou 5 niveaux nommés), estimation de durée en trail, conseil de récupération.

## User stories couvertes
CAL-2 (CA1 à CA4), CAL-3.

## Critères d'acceptation
- [x] CAL-2 CA1 : deux modes d'intensité (RPE 1–10, 5 niveaux) convertis en un indice commun, testé.
- [x] CAL-2 CA2 : trail — si la durée manque, estimation depuis distance + D+ (formule paramétrable et sourcée) ; une durée saisie prime.
- [x] CAL-2 CA3 : matrice durée × intensité dans `EngineParameters`, chaque valeur sourcée (ex. Jeukendrup 2014) et validée par le porteur (D1). — matrice sourcée en place ; validée telle quelle par le porteur le 28/11/2026 (point 1 h 30–2 h conservé en l'état)
- [x] CAL-2 CA4 : test qui documente l'écart entre vélo sans capteur et CAL-1 pour un effort équivalent.
- [x] CAL-3 CA1 : recommandation de récupération paramétrable (24–30 g dans les 15 min) renvoyée avec le résultat.
- [x] Plafond et étapes détaillées comme au ticket 003 ; couverture ≥ 90 %.

## Réalisation (developpeur, 25/11/2026)

### Méthode retenue (estimation, R6 / Q5)
1. **Intensité** : RPE 1–10 saisi, ou 5 niveaux nommés convertis en un **indice commun = équivalent RPE** (Très facile 2, Facile 3, Tempo 5, Seuil 7, Course 8 ; échelle CR10 de Borg / CR10 modifiée de Foster).
2. **Durée** : saisie ; en trail, à défaut, **km-effort ITRA** = km + D+ / 100, durée = km-effort / vitesse (8 km-effort/h par défaut, personnalisable). La durée saisie prime.
3. **Cible** = matrice **durée × indice → g/h** (même matrice pour course, trail, vélo sans capteur), interpolation bilinéaire, bornée hors domaine avec avertissement ; forme par durée tirée de Jeukendrup 2014 / ACSM 2016, abaissée à faible intensité.
4. **Plafond doux 90 g/h** (`capped` + avertissement) ; total = cible × durée.
5. **Récupération** (CAL-3) : 24–30 g dans les 15 min, paramétrable, renvoyée avec **tous** les résultats (vélo compris).

### Ce qui a été fait
- `engine/src/main/kotlin/app/fuel/engine/`
  - `IntensityDurationMatrix.kt` (nouveau) : `MatrixRow`, `MatrixLookup`, matrice bilinéaire réutilisant `PiecewiseLinearTable` ; contrôles : lignes triées, paliers de durée communs, valeurs ≥ 0, non décroissantes en durée et en intensité.
  - `PerceivedEffortParameters.kt` (nouveau) : `IntensityLevel`, `PerceivedEffortParameters` (niveau → indice, matrice par défaut, plafond 90 g/h, durée max 48 h, 100 m D+ par km-effort, vitesse défaut 8 km-effort/h et bornes 1–25, distance ≤ 500 km, D+ ≤ 30 000 m) et `RecoveryParameters` (24 g, 30 g, 15 min) ; chaque défaut sourcé en KDoc ; `@Serializable`.
  - `EngineParameters.kt` : blocs `perceivedEffort` et `recovery` (un JSON sans eux se relit avec les défauts).
  - `CalcModel.kt` : unités `KILOMETERS`, `METERS`, `KILOMETERS_PER_HOUR`, `RPE` ; étapes `COURSE_DISTANCE`, `COURSE_ELEVATION_GAIN`, `EFFORT_DISTANCE`, `EFFORT_SPEED`, `ESTIMATED_DURATION`, `INTENSITY_INDEX`, `MATRIX_TARGET_PER_HOUR` ; hypothèses `PERCEIVED_EFFORT_ESTIMATE`, `DURATION_ESTIMATED_FROM_COURSE`, `DEFAULT_EFFORT_SPEED`, `ENTERED_DURATION_TAKES_PRECEDENCE` ; erreurs `RPE_OUT_OF_RANGE`, `DURATION_MISSING`, `COURSE_ESTIMATE_TRAIL_ONLY`, `DISTANCE_OUT_OF_RANGE`, `ELEVATION_GAIN_OUT_OF_RANGE`, `EFFORT_SPEED_OUT_OF_RANGE`. Avertissements réutilisés : `INTENSITY_BELOW/ABOVE_TABLE`, `DURATION_ABOVE_TABLE`, `CAPPED_AT_SOFT_CAP`.
  - `perceived/PerceivedEffortInput.kt`, `perceived/PerceivedEffortCarbCalculator.kt` (nouveaux) : `EnduranceSport`, `PerceivedIntensity.Rpe/Level`, `TrailCourse`, `PerceivedEffortInput`, `PerceivedEffortCarbResult` ; toutes les erreurs renvoyées ensemble ; NaN/±∞ rejetés.
  - `recovery/RecoveryAdvisor.kt` (nouveau) : `RecoveryAdvice(minCarbGrams, maxCarbGrams, withinMinutes)`.
  - `cycling/CyclingCarbCalculator.kt` : `CarbResult.recovery` ajouté, paramètre `recoveryParameters` (valeurs vélo inchangées).
  - `EngineInfo.kt` : historique ; `ENGINE_VERSION` reste **1** (ajouts seuls, aucune séance enregistrée).
- `engine/SOURCES.md` : sections CAL-2 et CAL-3 avec URL ; ADR 006 : « Mise en œuvre (ticket 004) ».
- Tests : `IntensityDurationMatrixTest`, `perceived/PerceivedEffortCarbCalculatorTest` (références, conversion, trail, validation, plafond, propriétés, CA4, récupération), `perceived/PerceivedReferenceTablesReportTest` (génère `engine/build/reports/reference-tables-perceived.md`), `EngineParametersSerializationTest` (+3 tests).
- Non touché (hors périmètre) : `docs/tests.md`, à compléter par la QA (identifiants `C-…` proposés dans les KDoc des tests).

### Cas de référence (calculés à la main, testés)
| Cas | Calcul | Résultat |
|---|---|---|
| C-R01 course 1 h 30 Tempo | matrice(1,5 h ; 5) | **35 g/h, 52,5 g** |
| C-R02 course 2 h 30 RPE 6 | milieu de Tempo 50 et Seuil 60 à 2,5 h | **55 g/h, 137,5 g** |
| C-R03 course 1 h 25 RPE 4 | Facile 15 + 0,833 × 10 = 23,33 ; Tempo 20 + 0,833 × 15 = 32,5 ; milieu | **27,92 g/h** |
| C-R04 45 min Seuil | colonne 0,75 h | **15 g/h, 11,25 g** |
| C-R05 30 min Course | colonne 0,5 h | **0 g/h** |
| C-R06 7 h Course | borné à 6 h, `DURATION_ABOVE_TABLE` | **90 g/h, 630 g** |
| C-T01 trail 22 km / 2 000 m D+, Facile | 22 + 20 = 42 km-effort / 8 = 5,25 h ; 55 + 0,25 × 5 | **56,25 g/h, 295,3 g** |
| C-T02 idem à 7 km-effort/h | 6 h ⇒ 60 | **60 g/h, 360 g** |
| C-T04 idem + durée 4 h saisie | la durée prime | **50 g/h, 200 g** |
| Plafond (matrice perso 150 g/h, 2 h) | min(150, 90) | **90 g/h `capped`, 180 g** |

### CAL-2 CA4 — vélo sans capteur vs CAL-1 (FTP 210 W)
| Effort | CAL-1 (puissance) | Sans capteur | Écart |
|---|---|---|---|
| 85 min, IF 0,70 ≈ Facile | 35,06 g/h | 23,33 g/h | −33 % |
| 2 h, IF 0,75 ≈ RPE 4 | 55,28 g/h | 40,0 g/h | −28 % |
| 4 h, IF 0,65 ≈ Facile | 57,43 g/h | 50,0 g/h | −13 % |

Lecture : sans puissance, la méthode ignore la puissance absolue ; elle est plus prudente sur les sorties courtes et rejoint CAL-1 sur les longues. Correspondance IF → niveau = hypothèse (zone endurance ≈ Facile). Depuis le ticket 098 (03/12/2026), une séance vélo importée d'Intervals.icu sans FTP au profil suit les seuils < 0,60 / 0,75 / 0,85 / 0,95 ; l'écart restant est documenté dans `engine/SOURCES.md` (CAL-2, « Vélo sans capteur importé d'Intervals.icu »).

### Tables par défaut — validées telles quelles par le porteur le 28/11/2026 (D1 course) — générées par le moteur
#### Course à pied — cible g/h par niveau × durée (moteur v1)

| Niveau \ durée | 1,0 h | 1,5 h | 2,0 h | 2,5 h | 3,0 h | 4,0 h | 5,0 h | 6,0 h |
|---|---|---|---|---|---|---|---|---|
| Très facile (2) | 5,0 | 15,0 | 20,0 | 25,0 | 30,0 | 35,0 | 40,0 | 45,0 |
| Facile (3) | 15,0 | 25,0 | 35,0 | 40,0 | 45,0 | 50,0 | 55,0 | 60,0 |
| Tempo (5) | 20,0 | 35,0 | 45,0 | 50,0 | 55,0 | 65,0 | 70,0 | 75,0 |
| Seuil (7) | 30,0 | 40,0 | 50,0 | 60,0 | 70,0 | 75,0 | 80,0 | 85,0 |
| Course (8) | 30,0 | 45,0 | 60,0 | 70,0 | 80,0 | 85,0 | 90,0 | 90,0 |

#### Trail (durée saisie) — cible g/h par niveau × durée (moteur v1)

| Niveau \ durée | 1,0 h | 1,5 h | 2,0 h | 2,5 h | 3,0 h | 4,0 h | 5,0 h | 6,0 h |
|---|---|---|---|---|---|---|---|---|
| Très facile (2) | 5,0 | 15,0 | 20,0 | 25,0 | 30,0 | 35,0 | 40,0 | 45,0 |
| Facile (3) | 15,0 | 25,0 | 35,0 | 40,0 | 45,0 | 50,0 | 55,0 | 60,0 |
| Tempo (5) | 20,0 | 35,0 | 45,0 | 50,0 | 55,0 | 65,0 | 70,0 | 75,0 |
| Seuil (7) | 30,0 | 40,0 | 50,0 | 60,0 | 70,0 | 75,0 | 80,0 | 85,0 |
| Course (8) | 30,0 | 45,0 | 60,0 | 70,0 | 80,0 | 85,0 | 90,0 | 90,0 |

#### RPE 1–10 × durée — cible g/h (tous sports)

| RPE \ durée | 1,0 h | 1,5 h | 2,0 h | 2,5 h | 3,0 h | 4,0 h | 5,0 h | 6,0 h |
|---|---|---|---|---|---|---|---|---|
| 1 | 5,0 | 15,0 | 20,0 | 25,0 | 30,0 | 35,0 | 40,0 | 45,0 |
| 2 | 5,0 | 15,0 | 20,0 | 25,0 | 30,0 | 35,0 | 40,0 | 45,0 |
| 3 | 15,0 | 25,0 | 35,0 | 40,0 | 45,0 | 50,0 | 55,0 | 60,0 |
| 4 | 17,5 | 30,0 | 40,0 | 45,0 | 50,0 | 57,5 | 62,5 | 67,5 |
| 5 | 20,0 | 35,0 | 45,0 | 50,0 | 55,0 | 65,0 | 70,0 | 75,0 |
| 6 | 25,0 | 37,5 | 47,5 | 55,0 | 62,5 | 70,0 | 75,0 | 80,0 |
| 7 | 30,0 | 40,0 | 50,0 | 60,0 | 70,0 | 75,0 | 80,0 | 85,0 |
| 8 | 30,0 | 45,0 | 60,0 | 70,0 | 80,0 | 85,0 | 90,0 | 90,0 |
| 9 | 30,0 | 45,0 | 60,0 | 70,0 | 80,0 | 85,0 | 90,0 | 90,0 |
| 10 | 30,0 | 45,0 | 60,0 | 70,0 | 80,0 | 85,0 | 90,0 | 90,0 |

#### Trail — durée estimée (8 km-effort/h par défaut) et cible g/h

| Parcours | km-effort | Durée estimée | Facile g/h (total) | Tempo g/h (total) |
|---|---|---|---|---|
| 15 km / 600 m D+ | 21 | 2,63 h | 41,3 (108 g) | 51,3 (135 g) |
| 22 km / 2000 m D+ | 42 | 5,25 h | 56,3 (295 g) | 71,3 (374 g) |
| 30 km / 1500 m D+ | 45 | 5,63 h | 58,1 (327 g) | 73,1 (411 g) |
| 42 km / 2500 m D+ | 67 | 8,38 h | 60,0 (503 g) | 75,0 (628 g) |
| 60 km / 3500 m D+ | 95 | 11,88 h | 60,0 (713 g) | 75,0 (891 g) |

#### Comparaison avec les repères usuels (30–60 g/h jusqu'à 2–2,5 h, jusqu'à 90 g/h au-delà)
- **1 h** : 5–30 g/h, sous la fourchette ; cohérent avec Jeukendrup 2014 (vers 1 h, de petites quantités suffisent).
- **1,5–2,5 h** : Tempo, Seuil, Course = 35–70 g/h, **dans** 30–60 g/h (Course à 2,5 h : 70, un peu au-dessus, là où les repères passent à « jusqu'à 90 ») ; Très facile / Facile = 15–40 g/h, **sous** la fourchette (choix délibéré : faible intensité, plus de lipides).
- **3–6 h** : 30–90 g/h ; seule la ligne Course atteint **90 g/h**, à partir de 5 h ; Tempo monte à 75, Facile à 60. Plus prudent que le vélo avec puissance (jusqu'à 108 g/h dans les tables 003) : choix de prudence du projet (Pfeiffer 2012, étude multi-épreuves, ne fixe pas de seuil propre à la course à pied).
- **Trail** : même matrice que la course (par conception) ; seule différence, l'estimation de durée. Au-delà de 6 h (ultras), la cible reste celle de 6 h (avertissement).

### Hypothèses à faire valider par le porteur
1. Matrice par défaut (ci-dessus), notamment Très facile / Facile sous 30 g/h jusqu'à 1,5 h, et plafond 90 g/h (contre 120 g/h au vélo avec puissance). **Écart de sources** : entre 1,5 et 2 h, Tempo et au-delà (35–60 g/h) dépassent le repère de Jeukendrup 2014 (≤ ≈ 30 g/h pour 1–2 h) et ne s'appuient que sur ACSM 2016 [INCERTAIN] — valeurs inchangées, à trancher.
2. Une seule matrice pour course, trail et vélo sans capteur (pas de coefficient par sport).
3. Correspondance niveau → RPE : 2 / 3 / 5 / 7 / 8 ; RPE 1 et 9–10 bornés aux lignes extrêmes, avec avertissement.
4. Trail : km-effort ITRA (100 m D+ = 1 km ; l'ITRA ne s'en sert pas pour prédire un temps), vitesse par défaut **8 km-effort/h** ; D- ignoré.
5. Parcours fourni hors trail ⇒ erreur `COURSE_ESTIMATE_TRAIL_ONLY` ; champs du parcours vérifiés même quand la durée saisie prime.
6. Durée max 48 h (contre 24 h au vélo) pour les ultras.
7. Récupération : 24–30 g / 15 min, conseil fixe quelle que soit la séance (la littérature recommande plus, rapporté au poids, quand une récupération rapide est nécessaire : Kerksick 2017).
8. `ENGINE_VERSION` inchangé (1) ; à incrémenter si les tables changent après la première séance enregistrée.

### Sources [INCERTAIN]
- Thomas, Erdman & Burke 2016 : fourchettes g/h et 1,0–1,2 g/kg/h relues via des sources secondaires (texte intégral non lu).
- Page ITRA (refusée au robot, 403) : définition du km-effort confirmée par des sources secondaires.

### Codes à traduire dans `:app` (ticket 010)
Étapes, hypothèses et erreurs listées ci-dessus ; libellés des 5 niveaux ; texte original du conseil de récupération.

### Comment tester
```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :engine:test     # rapport : engine/build/reports/reference-tables-perceived.md
./gradlew :engine:check    # + couverture JaCoCo ≥ 90 %
```
Exécution réelle (`./gradlew :engine:check --rerun-tasks`) : **BUILD SUCCESSFUL, 117 tests, 0 échec, 0 ignoré** ; couverture 99,4 % des instructions (4 327 / 4 355), 97,0 % des branches (328 / 338), 100 % des lignes (480 / 480). Fichiers `engine/` modifiés conformes à Spotless (`spotlessApply -PspotlessIdeHook=<fichier>`).

## QA (25/11/2026)

### Exécution réelle
`./gradlew :engine:test :engine:check --rerun-tasks` (JBR d'Android Studio) : **BUILD SUCCESSFUL, 153 tests, 0 échec, 1 ignoré** (le test `@Disabled` de BUG-002). Avant ajout QA : 117 tests, 0 échec, 0 ignoré (résultat du développeur confirmé). Couverture JaCoCo : 99,4 % des instructions (4 328 / 4 355), 97,3 % des branches (329 / 338), 100 % des lignes (480 / 480) — seuil 90 % respecté.

Ajout : `engine/src/test/kotlin/app/fuel/engine/perceived/PerceivedEffortCarbCalculatorQaTest.kt` (36 tests) ; cas décrits dans `docs/tests.md` § 3 (C-R…, C-T…, C-L…, C-I…, C-S…, C-P…, C-M…, C-C…, C-V…, C-NR1, C-RP…). Aucun code de production modifié.

### Critères d'acceptation
| Critère | Statut | Preuve |
|---|---|---|
| CAL-2 CA1 — RPE 1–10 et 5 niveaux ⇒ indice commun | **passe** | C-R07 (Dev), C-L06…C-L10 ; RPE 1 / 10 bornés avec avertissement, 0 / 11 refusés. RPE non entier impossible en saisie (type `Int`) ; indice non entier possible via niveaux personnalisés (C-L09) |
| CAL-2 CA2 — trail : estimation distance + D+ si durée absente ; durée saisie prime | **passe** | C-T01…C-T13 ; D+ = 0, D+ maximal, 48 h pile / dépassée, durée saisie + parcours (même avec une estimation > 48 h) |
| CAL-2 CA3 — matrice paramétrable et sourcée | **passe** pour la partie technique (matrice dans `EngineParameters.perceivedEffort`, sources en KDoc et `engine/SOURCES.md`, deux sources [INCERTAIN] signalées) ; validée telle quelle par le porteur le 28/11/2026 (D1 course, point 1 h 30–2 h conservé en l'état) | Dev + C-P01, C-M01, C-M02 |
| CAL-2 CA4 — écart vélo sans capteur vs CAL-1 documenté | **passe** | C-V01…C-V03 (−33 %, −28 %, −13 %) ; C-S01 vélo sans capteur = même matrice |
| CAL-3 CA1 — récupération 24–30 g / 15 min paramétrable, avec le résultat | **passe** (moteur) ; texte original affiché : ticket 010 ; valeurs **à valider par le porteur** | C-C01 (tous les sports, vélo avec puissance compris, y compris séance à 0 g/h), C-C02, C-C03 |
| Plafond, étapes détaillées, couverture ≥ 90 % | **passe** | C-P01…C-P03 ; étapes (Dev) ; couverture 99,4 % ; non-régression vélo 35,06 g/h (C-NR1) |

### Bugs
- **BUG-002** (mineure) — `PerceivedEffortParameters` accepte des bornes `+∞` (durée max, plafond, D+ par km-effort, distance / D+ / vitesse max) ⇒ garde-fou désactivé, total infini possible. Test `NonFinite.infinite parameter bounds are rejected` laissé `@Disabled` (vérifié en échec une fois réactivé). Les entrées utilisateur, elles, rejettent bien NaN et ±∞ sur tous les champs (C-I01…C-I05).

### Remarques (non bloquantes)
- Une durée saisie avec un parcours invalide donne quand même une erreur de parcours (C-T13) : comportement voulu (hypothèse 5), à confirmer côté UX (ticket 010).
- Une séance très courte (≤ 30 min) donne 0 g/h sans avertissement ni hypothèse dédiée : à expliquer dans le détail du calcul (ticket 010).

## Corrections après revue et QA (developpeur, 25/11/2026)

| # | Point | Correction |
|---|---|---|
| I1 | Écart Jeukendrup / ACSM entre 1,5 et 2 h | Écrit explicitement dans le KDoc de `DEFAULT_MATRIX`, dans `engine/SOURCES.md` (« Écart entre sources ») et dans l'hypothèse 1 ci-dessus. Pour Tempo et au-delà entre 1,5 et 2 h, les 35–60 g/h ne reposent que sur ACSM 2016 [INCERTAIN]. **Valeurs inchangées**, c'est au porteur de trancher. |
| I2 | `encodeDefaults` | KDoc d'`EngineParameters` et ADR 006 : toute persistance utilise un `Json` avec `encodeDefaults = true` (`PersistenceJson` de `:data`). Test ajouté : `persistence JSON of default parameters contains every block` (`"carbsByDurationAndIntensity"`, `"rpeByLevel"`, `"recovery"`). |
| BUG-002 / M3 | Paramètres non finis | `isFinite()` sur toutes les bornes de `PerceivedEffortParameters` et de `CyclingParameters` (aide `isPositiveFinite`). Test QA C-I06 réactivé ; test ajouté `non finite cycling parameters are rejected`. BUG-002 passé à « corrigé ». |
| M1 | Pfeiffer 2012 | Reformulé dans le KDoc, `SOURCES.md` et ce ticket : c'est une étude de terrain multi-épreuves, sans seuil propre à la course à pied. La prudence à 90 g/h est un choix du projet. |
| M2 | Début de la matrice | `IntensityDurationMatrix.init` exige un premier palier de durée à 0 h. Testé. |
| QA | Séance courte à 0 g/h | Nouvel avertissement **`WarningCode.SHORT_SESSION_NO_INTAKE`**, levé quand la matrice donne 0 g/h (≤ 30 min par défaut, ou 45 min en Très facile). Testé (C-R05). Code à traduire dans `:app` (ticket 010). |

Exécution réelle : `./gradlew :engine:check --rerun-tasks` ⇒ **BUILD SUCCESSFUL, 155 tests (dont 36 QA), 0 échec, 0 ignoré**. Couverture : 99,4 % des instructions (4 366 / 4 394), 96,8 % des branches (333 / 344), 100 % des lignes (491 / 491). Fichiers `engine/` modifiés conformes à Spotless. Valeurs par défaut inchangées, `ENGINE_VERSION` toujours 1.

## Validation du porteur (28/11/2026)

Toutes les hypothèses et valeurs par défaut de ce ticket (D1) sont **validées telles quelles** par le porteur. Toute modification ultérieure des tables devra incrémenter `ENGINE_VERSION`.
