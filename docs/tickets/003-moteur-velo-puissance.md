# Ticket 003 — Moteur : glucides vélo avec puissance (méthode Pulford étendue)

- **Statut** : terminé (25/11/2026) — tables vélo validées par le porteur (D1 vélo, 25/11/2026) ; BUG-001 corrigé
- **Taille** : M
- **Dépendances** : 001
- **Réf.** : ADR 006, architecture §6.1 ; ENF-13, R7, décisions D1 (tables à valider) et D2 (FTP de référence = 210 W, tranchée)

## Objectif
Implémenter dans `:engine` le calcul glucidique vélo à partir de la durée, de l'IF (ou puissance moyenne + VI) et de la FTP, avec détail des étapes.

## User stories couvertes
CAL-1 (CA1 à CA5).

## Périmètre
- `CyclingInput`, `CarbResult(values, steps, warnings, assumptions)`, `EngineParameters` (part glucidique = f(IF), facteur = f(durée), plafond 120 g/h), `ENGINE_VERSION`.
- Si l'entrée fournit un travail prévu en joules (séance Intervals.icu, ticket 018), `kJ/h = joules / 1000 / durée(h)` remplace l'étape 2 (et apparaît dans `steps`).
- Valeurs par défaut sourcées (KDoc + `engine/SOURCES.md` listant les références) ; aucun texte repris de Bike Fuel.

## Cas de référence CAL-1 CA2 — calcul attendu (FTP = 210 W, FTP du porteur)
Entrée : durée 85 min (1,417 h), IF 0,70, FTP 210 W, pas de VI saisi (VI = 1,0 par défaut).

| Étape | Calcul | Valeur attendue |
|---|---|---|
| 1. NP | IF × FTP = 0,70 × 210 | **147 W** |
| 2. Puissance moyenne | NP / VI = 147 / 1,0 | **147 W** |
| 3. Travail horaire | 147 W × 3 600 s / 1 000 | **529,2 kJ/h** |
| 4. Dépense | ≈ kJ mécaniques (rendement ≈ 24 % × 4,184 kJ/kcal ≈ 1) | **≈ 529 kcal/h** |
| 5. Glucides oxydés | 529,2 × part(0,70) / 4 | 132,3 × part(0,70) g/h |
| 6. Cible | oxydés × facteur(85 min), plafond 120 g/h non atteint | **35 ± 2 g/h** |
| 7. Total | cible × 85 / 60 | **≈ 49,6 g → 50 ± 3 g** |

Contrainte de calibration qui en découle : 35 g/h = 140 kcal/h de glucides à apporter, soit **part(0,70) × facteur(85 min) = 140 / 529,2 ≈ 0,265** (plage tolérée 33–37 g/h ⇒ 0,249–0,280). Exemple de couple cohérent, à sourcer et faire valider (D1) : part(0,70) = 0,60 ⇒ 79,4 g/h oxydés ; facteur(85 min) = 0,44 ⇒ 34,9 g/h et 49,5 g au total.

Variante à tester aussi : même séance saisie en puissance moyenne 140 W + VI 1,05 ⇒ NP = 147 W, IF = 0,70, Pmoy = 140 W ⇒ 504 kJ/h ⇒ cible ≈ 33,4 g/h avec le même couple (l'écart avec le cas IF seul est attendu et documenté : la puissance moyenne, pas la NP, porte la dépense).

## Critères d'acceptation
- [x] CAL-1 CA2 : 85 min, IF 0,70, FTP 210 W ⇒ étapes intermédiaires conformes au tableau ci-dessus (NP 147 W, 529,2 kJ/h) et résultat 35 ± 2 g/h, 50 ± 3 g au total.
- [x] Au moins 2 autres cas de référence (ex. 2 h à IF 0,75 ; 4 h à IF 0,65, FTP 210 W) documentés avec leur calcul et testés.
- [x] CAL-1 CA3 : la cible n'excède jamais le plafond ; drapeau `capped` + avertissement si le calcul brut le dépasse.
- [x] CAL-1 CA4 : étapes kJ/h, NP, IF, % glucides, facteur, plafond présentes dans `steps`.
- [x] CAL-1 CA5 : aucun accès réseau (garanti par le module JVM pur).
- [x] Entrées invalides (durée ≤ 0, FTP hors 50–600, VI < 1) ⇒ erreur typée.
- [x] Tests de propriétés : monotonie avec IF et durée (jusqu'au plafond).
- [x] Couverture du package ≥ 90 % (99,8 % des instructions, 97,1 % des branches) ; tables relues et **validées par le porteur (D1 vélo, 25/11/2026)**.

## Réalisation (developpeur, 25/11/2026)

### Ce qui a été fait
- `engine/src/main/kotlin/app/fuel/engine/`
  - `EngineInfo.kt` : `ENGINE_VERSION = 1` (et `EngineInfo.VERSION` qui y renvoie).
  - `PiecewiseLinearTable.kt` : table par paliers, interpolation linéaire, bornée aux extrémités avec signalement (`TableRange.BELOW/ABOVE`).
  - `EngineParameters.kt` : `EngineParameters(cycling)` et `CyclingParameters` (table part glucidique = f(IF), table facteur = f(durée), plafond 120 g/h, 1 kcal/kJ, 4 kcal/g, VI par défaut 1,0, garde-fous FTP 50–600 W, IF ≤ 1,5, durée ≤ 24 h) ; **chaque défaut sourcé dans le KDoc** ; `@Serializable`.
  - `CalcModel.kt` : `CalcStep(id, value, unit)`, `StepId`, `StepUnit`, `WarningCode`, `AssumptionCode`, `InputError`, `EngineResult<T>` (`Success` / `Invalid(errors)`) — uniquement des codes (ENF-6).
- `engine/src/main/kotlin/app/fuel/engine/cycling/`
  - `CyclingInput.kt` : durée (min), FTP, intensité `ByIntensityFactor(IF, VI?)` ou `ByAveragePower(Pmoy, VI?)`, travail prévu `plannedWorkJoules?`.
  - `CyclingCarbCalculator.kt` : méthode de Pulford (CTS) réimplémentée et citée ; renvoie `CarbResult(values, steps, warnings, assumptions, engineVersion, parameters)`. Si `plannedWorkJoules` est fourni, l'étape `WORK_PER_HOUR_FROM_PLANNED_WORK` remplace `AVERAGE_POWER` + `WORK_PER_HOUR`. Toutes les erreurs de saisie sont renvoyées ensemble.
- `engine/SOURCES.md` : références (Pulford/CTS, Ettema & Lorås 2009, FAO 2003, Brooks & Mercier 1994, Romijn 1993, van Loon 2001, Jeukendrup 2014, Thomas/Erdman/Burke 2016, Viribay 2020, Podlogar & Wallis 2022).
- `engine/build.gradle.kts` : plugin `kotlin.plugin.serialization`, `kotlinx-serialization-core` 1.13.0, JaCoCo (rapport HTML/XML, `jacocoTestCoverageVerification` ≥ 90 % branché sur `check`).
- `gradle/libs.versions.toml` : ajouts `kotlinx-serialization`, `kotlinx-serialization-core`, plugin `kotlin-serialization` (version Kotlin).
- ADR 006 : section « Mise en œuvre » ajoutée.
- Tests : `CyclingCarbCalculatorTest` (cas de référence, étapes, bornes, propriétés, validation), `PiecewiseLinearTableTest`, `ReferenceTablesReportTest` (génère `engine/build/reports/reference-tables.md`, tableaux ci-dessous).

### Cas de référence testés (FTP 210 W sauf mention, VI 1,0)
| Cas | Calcul | Résultat moteur |
|---|---|---|
| CA2 : 85 min, IF 0,70 | 147 W ⇒ 529,2 kJ/h × 0,60 / 4 = 79,38 g/h × facteur 0,4417 | **35,06 g/h, 49,67 g** |
| Variante Pmoy 140 W + VI 1,05 | NP 147 W, IF 0,70 ⇒ 504 kJ/h × 0,60 / 4 = 75,6 × 0,4417 | **33,39 g/h** |
| 2 h, IF 0,75 | 157,5 W ⇒ 567 kJ/h × 0,65 / 4 = 92,14 × 0,60 | **55,28 g/h, 110,6 g** |
| 4 h, IF 0,65 | 136,5 W ⇒ 491,4 kJ/h × 0,55 / 4 = 67,57 × 0,85 | **57,43 g/h, 229,7 g** |
| Plafond : 5 h, IF 0,85, FTP 300 W | 255 W ⇒ 918 kJ/h × 0,75 / 4 = 172,1 × 0,90 = 154,9 brut | **120 g/h (`capped`), 600 g** |
| Travail prévu 749 700 J, 85 min | 529,2 kJ/h (remplace Pmoy) | 35,06 g/h |

Bornes : IF < 0,50 ⇒ part 0,40 + `INTENSITY_BELOW_TABLE` ; IF > 1,05 ⇒ 0,88 + `INTENSITY_ABOVE_TABLE` ; durée > 6 h ⇒ facteur 0,95 + `DURATION_ABOVE_TABLE`. Erreurs typées : `DURATION_NOT_POSITIVE`, `DURATION_TOO_LONG` (> 24 h), `FTP_OUT_OF_RANGE` (hors 50–600 W), `INTENSITY_FACTOR_OUT_OF_RANGE` (≤ 0 ou > 1,5, y compris IF déduit de Pmoy × VI), `AVERAGE_POWER_NOT_POSITIVE`, `VARIABILITY_INDEX_BELOW_ONE`, `PLANNED_WORK_NOT_POSITIVE`.

### Tables par défaut — validées par le porteur (D1 vélo, 25/11/2026) — générées par le moteur
#### Part glucidique de la dépense selon l'IF (table par défaut)

| IF | Part glucidique |
|---|---|
| 0,50 | 40,0 % |
| 0,55 | 45,0 % |
| 0,60 | 50,0 % |
| 0,65 | 55,0 % |
| 0,70 | 60,0 % |
| 0,75 | 65,0 % |
| 0,80 | 70,0 % |
| 0,85 | 75,0 % |
| 0,90 | 78,3 % |
| 0,95 | 81,7 % |
| 1,00 | 85,0 % |
| 1,05 | 88,0 % |

#### Facteur de remplacement selon la durée (table par défaut)

| Durée (h) | Facteur |
|---|---|
| 0,5 | 0,150 |
| 1,0 | 0,300 |
| 1,5 | 0,470 |
| 2,0 | 0,600 |
| 2,5 | 0,675 |
| 3,0 | 0,750 |
| 3,5 | 0,800 |
| 4,0 | 0,850 |
| 4,5 | 0,875 |
| 5,0 | 0,900 |
| 5,5 | 0,925 |
| 6,0 | 0,950 |

#### Cible g/h — FTP 210 W, VI 1,0 (moteur v1)

| IF \ durée | 1,0 h | 1,5 h | 2,0 h | 3,0 h | 4,0 h | 5,0 h |
|---|---|---|---|---|---|---|
| 0,55 | 14,0 | 22,0 | 28,1 | 35,1 | 39,8 | 42,1 |
| 0,65 | 20,3 | 31,8 | 40,5 | 50,7 | 57,4 | 60,8 |
| 0,70 | 23,8 | 37,3 | 47,6 | 59,5 | 67,5 | 71,4 |
| 0,75 | 27,6 | 43,3 | 55,3 | 69,1 | 78,3 | 82,9 |
| 0,85 | 36,1 | 56,6 | 72,3 | 90,4 | 102,4 | 108,4 |

Lecture : la cible dépend de la puissance absolue (une FTP plus haute donne plus de g/h au même IF) ; aucune case n'atteint le plafond de 120 g/h à FTP 210 W.

### Points d'attention
- **Tables = calibration du projet** : ordres de grandeur sourcés (oxydation des substrats, recommandations par durée), mais les paliers exacts sont calés sur le cas CA2 ; les pourcentages exacts de Pulford n'ont pas été vérifiés **[INCERTAIN]** (pas repris). Validation porteur requise (D1) ; tout changement de défaut ⇒ incrémenter `ENGINE_VERSION`.
- Part glucidique à IF 1,0 = 85 % (littérature : ≈ 75–85 % vers 75 % de Wmax) : choix plutôt haut, à discuter.
- Les valeurs renvoyées ne sont pas arrondies ; l'arrondi d'affichage est du ressort de `:app` (ticket 010).
- `spotlessCheck` global échoue actuellement sur des fichiers de `app/` (ticket 002, en cours) ; les fichiers de `engine/` sont propres (formatés via `spotlessApply -PspotlessIdeHook=<fichier>`).

### Comment tester
```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :engine:test     # 78 tests (dont 35 QA), rapport tables : engine/build/reports/reference-tables.md
./gradlew :engine:check    # + vérification de couverture JaCoCo ≥ 90 % (actuel : 99,8 % instructions, 97,1 % branches)
```

## QA (25/11/2026)

Plan de test : `docs/tests.md` § 2 « Moteur vélo (003) ». Tests ajoutés : `engine/src/test/kotlin/app/fuel/engine/cycling/CyclingCarbCalculatorQaTest.kt` (35 tests : limites, plafond, monotonie, cohérence joules / puissance, invalides, reproductibilité). Code de production non modifié.

### Exécution réelle
- `./gradlew :engine:test` : **BUILD SUCCESSFUL** — 68 tests (33 existants + 35 QA), 0 échec, 0 erreur, **3 ignorés** (`@Disabled`, reproduisent BUG-001).
- `./gradlew :engine:check` : **BUILD SUCCESSFUL** — couverture JaCoCo : 99,7 % des instructions (1 718 / 1 723), 100 % des lignes (214 / 214), 97,5 % des branches (118 / 121). Seuil ≥ 90 % respecté.

### Critères d'acceptation
| Critère | Statut | Preuve |
|---|---|---|
| CAL-1 CA2 (85 min, IF 0,70, FTP 210 W : NP 147 W, 529,2 kJ/h, 35 ± 2 g/h, 50 ± 3 g) | **Passe** | 35,06 g/h, 49,67 g ; toutes les étapes du tableau vérifiées (V-R01) |
| ≥ 2 autres cas de référence documentés et testés | **Passe** | 2 h IF 0,75 (55,28 g/h), 4 h IF 0,65 (57,43 g/h), variante Pmoy + VI, plafond FTP 300 W ; recalculés à la main par la QA, conformes |
| CAL-1 CA3 : cible ≤ plafond, `capped` + avertissement | **Passe** | grilles Dev + QA, FTP 600 W, chemin joules, égalité stricte au plafond (V-P01 à V-P03) |
| CAL-1 CA4 : kJ/h, NP, IF, % glucides, facteur, plafond dans `steps` | **Passe** | ordre complet vérifié ; étape joules à la bonne place (V-J03). L'affichage « Détail du calcul » relève du ticket 010 |
| CAL-1 CA5 : sans réseau | **Passe (par revue)** | `:engine` Kotlin/JVM pur, seule dépendance `kotlinx-serialization-core` ; non testable par un test unitaire |
| Entrées invalides (durée ≤ 0, FTP hors 50–600, VI < 1) ⇒ erreur typée | **Passe, avec réserve** | tous les cas demandés + NaN/±∞ sur durée, FTP, IF, Pmoy ; **réserve BUG-001** : VI = +∞ et joules = +∞ acceptés |
| Propriétés : monotonie avec IF et durée (jusqu'au plafond) | **Passe** | + monotonie minute par minute sur 24 h, avec la FTP, la Pmoy, et décroissance avec le VI à NP fixée |
| Couverture ≥ 90 % | **Passe** | 99,7 % instructions / 100 % lignes |
| Tables relues et validées par le porteur (D1) | **Non vérifiable** par la QA | en attente du porteur |

Exigence ENF-13 (calculs de référence couverts par des tests automatiques) : **passe**.

### Cas limites demandés
10 min (3,97 g/h), 12 h (53,87 g/h, avertissement durée), IF 0,3 (part bornée, avertissement), VI 1,3 (IF et Pmoy), FTP 50 W (11,34 g/h) et 600 W (plafonné), 24 h pile, IF 1,5 pile, IF dérivé 1,5 pile : **tous conformes**.

### Bugs
- **BUG-001** (mineure, majeure avec le ticket 018) : `docs/tickets/BUG-001-moteur-velo-joules-incoherents-et-valeurs-infinies.md` — joules incohérents avec la durée / l'intensité acceptés sans signal (Pmoy implicite > NP masquée par le plafond) ; `plannedWorkJoules` et `variabilityIndex` infinis acceptés.

### Remarques (non bloquantes)
- La règle JaCoCo porte sur les **instructions** alors que l'architecture §11 parle de **lignes** : les deux sont au-dessus de 90 % ; à aligner.
- Le facteur de remplacement tend vers 0 pour les sorties très courtes (10 min ⇒ 0,05) : cohérent avec la table, sans avertissement (la table commence à 0 h).

**Verdict QA** : ticket conforme sur tous les critères vérifiables ; clôture possible après validation des tables par le porteur (D1). BUG-001 peut être traité à part (avant le ticket 018).

## Corrections après revue et QA (developpeur, 25/11/2026)

Décision porteur : **tables vélo validées (D1 vélo, 25/11/2026)** — valeurs inchangées, `ENGINE_VERSION` reste 1 (aucune séance encore enregistrée).

| # | Point | Correction |
|---|---|---|
| 1 | BUG-001 + revue important 1 : travail prévu | `plannedWorkJoules` NaN/≤ 0 ⇒ `PLANNED_WORK_NOT_POSITIVE` ; non fini ou Pmoy implicite (J / durée s) > `maxIntensityFactor` × FTP ⇒ **`PLANNED_WORK_OUT_OF_RANGE`** ; Pmoy implicite > NP × 1,05 ou < NP / VI max × 0,95 ⇒ avertissement **`PLANNED_WORK_INCONSISTENT_WITH_INTENSITY`** (tolérance `plannedWorkTolerance` = 5 %). Les 3 tests `@Disabled` de la QA sont réactivés (V-J06 renforcé : erreur à 10 MJ, avertissement à 50 kJ ; V-J07 attend `PLANNED_WORK_OUT_OF_RANGE` ; V-I07 attend `VARIABILITY_INDEX_OUT_OF_RANGE`). |
| 2 | VI borne haute | `maxVariabilityIndex` = 2,0 (borne de plausibilité du projet, KDoc) ; VI NaN, infini ou > 2 ⇒ **`VARIABILITY_INDEX_OUT_OF_RANGE`** (VI < 1 reste `VARIABILITY_INDEX_BELOW_ONE`). |
| 3 | KDoc facteur durée + `SOURCES.md` | Jeukendrup 2014 / ACSM 2016 présentés comme **repères de comparaison**, pas comme règle suivie ; explication de la dépendance à la puissance absolue (peut dépasser ces repères à haute intensité / haute FTP). |
| 4 | Tables validées | `CyclingParameters` exige y ∈ [0, 1] et non décroissant pour les deux tables (+ `maxVariabilityIndex ≥ VI par défaut`, tolérance ∈ [0, 1]). Le décodage JSON repasse par ces contrôles. |
| 5 | VI seulement s'il sert | Étape `VARIABILITY_INDEX` et hypothèse `DEFAULT_VARIABILITY_INDEX` absentes en saisie IF + travail prévu (le VI n'intervient pas) ; présentes en saisie Pmoy ou sans travail prévu. |
| 6 | Sérialisation | `api(libs.kotlinx.serialization.core)` ; `kotlinx-serialization-json` 1.13.0 en `testImplementation` (catalogue) ; `EngineParametersSerializationTest` (aller-retour de `DEFAULT`, valeurs explicites, validation au décodage). |
| 7 | Paraphrase Pulford | Guillemets retirés (`EngineParameters.kt`, KDoc de `kcalPerMechanicalKj`). |
| 8 | Tests manquants | IF 0,70 + VI 1,05 ⇒ Pmoy 140 W, 504 kJ/h, 33,39 g/h ; monotonie en saisie Pmoy (VI défaut et 1,1) ; NaN/±∞ pour FTP, Pmoy, travail prévu ; seuils de tolérance du travail prévu. |
| 9 | `assert` | `PiecewiseLinearTableTest` : `assertTrue`. |
| 10 | API JDK > 17 | `-Xjdk-release=17` (Kotlin) + `options.release = 17` (Java) dans `engine/build.gradle.kts` ; build OK avec le JBR 21 (pas de toolchain 17 à télécharger). |

Test QA adapté (sans l'affaiblir) : V-J04 utilise 0,9 MJ au lieu de 1,8 MJ (1,8 MJ en 1 h = 500 W > 1,5 × FTP, désormais rejeté à juste titre) ; V-J03 vérifie l'absence d'étape VI et place l'étape joules après l'IF ; V-I04 attend `VARIABILITY_INDEX_OUT_OF_RANGE` pour un VI NaN.

Nouveaux codes à traduire dans `:app` (ticket 010) : `WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY`, `InputError.VARIABILITY_INDEX_OUT_OF_RANGE`, `InputError.PLANNED_WORK_OUT_OF_RANGE`.

Exécution réelle : `./gradlew :engine:check --rerun-tasks` ⇒ **78 tests, 0 échec, 0 ignoré** ; couverture 99,8 % instructions (2 010/2 015), 97,1 % branches (170/175) ; fichiers `engine/` conformes à Spotless.
