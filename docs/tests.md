# Plan de test

Tenu par l'agent `qa`. Références : `docs/besoins.md` (exigences, ENF-13), `docs/architecture.md` §11 (stratégie de test), tickets `docs/tickets/`.

Historique : création le 25/11/2026 (QA ticket 003) ; § 3 moteur course/trail ajouté le 25/11/2026 (QA ticket 004) ; § 4 rappels ajouté le 25/11/2026 (QA tickets 001/002) ; § 5 hydratation/sodium ajouté le 25/11/2026 (QA ticket 005) ; § 6 écrans accueil/profil ajouté le 25/11/2026 (QA ticket 009) ; § 19 séance en cours ajouté le 29/11/2026 (QA ticket 015) ; § 22 accueil sans accès rapides ajouté le 30/11/2026 (QA ticket 038).

---

## 1. Stratégie

### 1.1 Niveaux de test

| Niveau | Outil | Portée | Seuil / règle |
|---|---|---|---|
| Unitaire moteur (`:engine`) | JUnit 5, JVM pur | Formules, cas de référence, bornes, garde-fous, propriétés (monotonie, plafond), reproductibilité | ≥ 90 % de couverture (JaCoCo, vérifiée par `:engine:check`) ; cas de référence obligatoires (ENF-13) |
| Unitaire données | Robolectric / Room in-memory, Turbine | DAO, migrations, export → import = identité | Chaque migration testée |
| Réseau | Ktor `MockEngine` + fixtures JSON anonymisées | Intervals.icu → entrée moteur, Open-Meteo, erreurs 401/429/hors réseau | — |
| UI | Compose UI tests | Parcours saisie → résultat → ravito → échéancier ; libellés TalkBack | — |
| Rappels | Tests instrumentés + protocole manuel (§ 4) | Dérive sur 6 h écran éteint, pause/reprise, redémarrage, autorisation refusée | Dérive ≤ 1 min (RAP-1 CA2) |
| Batterie / perf | Profiler, `dumpsys batterystats` | 6 h ≤ 5 % (ENF-8), démarrage ≤ 2 s (ENF-9) | — |
| Accessibilité | Accessibility Scanner | 48 dp, contraste AA, libellés | — |

### 1.2 Règles

- **Le moteur est la référence** : toute valeur affichée à l'utilisateur vient de `:engine` ; chaque formule a au moins un cas calculé à la main dans le ticket et rejoué en test (ENF-13).
- **Familles de cas par fonctionnalité** : nominal, référence, limites (valeurs minimales / maximales acceptées, très courtes et très longues sorties, chaleur extrême…), invalides (zéro, négatif, NaN, infini, hors plage ⇒ erreur typée), propriétés (plafond, monotonie), cohérence entre deux chemins de calcul équivalents, reproductibilité.
- **Un bug ⇒ un test** qui le reproduit, laissé `@Disabled("BUG-NNN : …")` tant que le code n'est pas corrigé (le build reste vert pour l'équipe), et un ticket `docs/tickets/BUG-NNN-titre.md`. Le développeur réactive le test avec la correction.
- **Pas de réseau en test unitaire** ; fixtures anonymisées uniquement.
- **Coroutines arrêtées avant la fin du test** (BUG-036, BUG-197, [ADR 012](decisions/012-fabrique-viewmodels-et-tests-appli-reelle.md)) :
  - tout test qui compose **l'appli réelle** (`MainScaffold()`, `FuelApp()`, `FuelRoot(…)` ou un graphe de `navigation/`) pose `@get:Rule(order = 0) val realApp = RealAppRule(…)` (avec le répartiteur de test s'il faut un faux `Main`), la règle Compose en `order = 1`, et n'utilise ni `MainDispatcherRule` ni `ViewModelTracker` : `realApp.track(…)` pour un ViewModel créé à la main, `realApp.closeAfterStop { … }` pour une base en mémoire ;
  - tout ViewModel de production passe par `screenViewModelFactory` (`navigation/ScreenViewModels.kt`) ;
  - hors appli réelle, la règle de BUG-036 reste valable : ViewModel créé à la main ⇒ `ViewModelTracker.track`, `stopAll()` avant de fermer la base ;
  - garde-fous : `RealAppRuleGuardTest` (sources) et contrôle d'ordre de la règle (exécution).
- **Rendu et écran des tests Compose** (ticket 107, BUG-198, § 112) :
  - la suite de l'app tourne en rendu `NATIVE` (vraies mesures de texte) sur un écran de **360 × 780 dp** par défaut (`app/src/test/resources/robolectric.properties`) ; ne jamais annoter `GraphicsMode.Mode.LEGACY` (le texte y est mesuré presque sans largeur et les tests de disposition ne peuvent plus échouer) ; garde-fous : `NoLegacyGraphicsGuardTest` (sources) et `RenderingDefaultsTest` (témoin à l'exécution). Les annotations `@GraphicsMode(NATIVE)` existantes sont redondantes et inoffensives ; on peut les retirer au fil des modifications ;
  - tout autre écran (petit, paysage, tablette, fenêtre haute pour mesurer sans défiler) est un cas **voulu et nommé**, fixé par `@Config(qualifiers = …)` sur la classe ou la méthode ;
  - **défilement** : `performScrollTo()` avant tout clic ou `assertIsDisplayed()` sur un élément d'un contenu défilant, quelle que soit la taille de l'écran ;
  - **positions** : pour « dans l'écran », « au-dessus de », « aligné à droite », « dans sa rangée », utiliser des bornes **non rognées** (`positionInRoot` + `size`, `getUnclippedBoundsInRoot()`, l'aide `layout()` de `ResultScreenTest`), jamais `getBoundsInRoot()` / `boundsInRoot` / `touchBoundsInRoot` seuls : rognés à la racine et par le défilement, ils rendent la vérification vide (« ≤ largeur de l'écran » toujours vrai) ou fausse (rectangle vide pour un élément sous le pli). `assertIsDisplayed()` ne prouve qu'une partie visible : « entier dans l'écran » se vérifie sur les bornes non rognées (`FuelingJScreenTest` CA5) ;
  - **zones de toucher** : `touchBoundsInRoot` est rognée par la zone visible ; amener d'abord l'élément dans la zone visible (`performScrollTo()`, `HistoryQaScreensTest`). Elle est aussi **élargie à 48 dp par Compose** pour tout élément cliquable (taille minimale de toucher de `ViewConfiguration`) : une contre-épreuve d'un contrôle « ≥ 48 dp » doit réduire l'élément **et** neutraliser cet élargissement (§ 113) ;
  - **contre-épreuve** : tout test de disposition « texte entier / une ligne / empilé / dans l'écran » est accompagné, dans la fiche QA, d'une mutation temporaire **du code de l'appli** (ou du banc s'il est en cause) qui le fait échouer, consignée avec le message d'échec, puis retirée (pratique des § 111 à 113) ;
  - **piège Robolectric** (§ 59.1, 66.1, revérifié en `NATIVE` au § 113) : un dialogue contenant un champ de texte ne se met jamais « au repos » sur 360 dp de large ou plus (vérifié à 360 et 411 dp), même avec un `AlertDialog` Material 3 nu ; à 320 dp il passe, et un dialogue sans champ passe à 360 dp. Les **seules** méthodes qui ouvrent un tel dialogue fixent `@Config(qualifiers = TestScreens.DIALOG_WITH_FIELD)` (320 × 780 dp), avec le commentaire « piège du dialogue à champ (BUG-198) » ; ce n'est pas un écran de disposition : une vérification de mise en page « sur 360 dp » ne peut pas s'y faire.
  Les bascules par seuil de police (`stacks(fontScale)`…) ne dépendent pas des mesures de texte.
- Identifiants de cas : `V-xNN` pour le moteur vélo (x = R référence, N nominal, L limites, I invalides, P plafond, M monotonie, J joules, D détail, RP reproductibilité) et `C-xNN` pour le moteur course/trail (§ 3), `H-xNN` pour l'hydratation (§ 5) ; repris dans le KDoc du test.

### 1.3 Commandes

```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :engine:test     # tests du moteur (+ rapport JaCoCo, + engine/build/reports/reference-tables.md)
./gradlew :engine:check    # + vérification de couverture ≥ 90 %
```

Ne pas lancer `gradlew clean` quand plusieurs personnes travaillent en parallèle dans le dépôt.

---

## 2. Moteur vélo (003) — CAL-1, méthode Pulford étendue

Classes : `CyclingCarbCalculator`, `CyclingInput`, `CyclingParameters`. Fichiers de test :
`engine/src/test/kotlin/app/fuel/engine/cycling/CyclingCarbCalculatorTest.kt` (développeur, noté « Dev ») et
`CyclingCarbCalculatorQaTest.kt` (QA). Sauf mention : FTP 210 W, VI 1,0 (par défaut), tables par défaut (D1 vélo validé le 25/11/2026).

### 2.1 Référence et nominal

| Id | Cas | Attendu | Test |
|---|---|---|---|
| V-R01 | CAL-1 CA2 : 85 min, IF 0,70 | NP 147 W, Pmoy 147 W, 529,2 kJ/h, part 0,60, 79,38 g/h oxydés, facteur 0,4417, **35 ± 2 g/h (35,06)**, **50 ± 3 g (49,67)**, pas d'avertissement, hypothèses VI par défaut + 1 kJ ≈ 1 kcal | Dev `CA2 - 85 min…` |
| V-R02 | Variante Pmoy 140 W + VI 1,05, 85 min | NP 147 W, IF 0,70, 504 kJ/h, ≈ 33,4 g/h | Dev `CA2 variant…` |
| V-R03 | 2 h, IF 0,75 | 567 kJ/h, part 0,65, facteur 0,60 ⇒ 55,28 g/h ; 110,6 g | Dev |
| V-R04 | 4 h, IF 0,65 | 491,4 kJ/h, part 0,55, facteur 0,85 ⇒ 57,43 g/h ; 229,7 g | Dev |
| V-R05 | Travail prévu 749 700 J, 85 min | 529,2 kJ/h via `WORK_PER_HOUR_FROM_PLANNED_WORK`, 35,06 g/h | Dev |
| V-D01 | CAL-1 CA4 : étapes | DURATION, NP, IF, VI, Pmoy, kJ/h, kcal/h, part, oxydés, facteur, brut, plafond, cible, total — dans cet ordre | Dev `steps contain all CA4 items…` |

### 2.2 Limites

| Id | Cas | Attendu | Test |
|---|---|---|---|
| V-L01 | Très courte : 10 min, IF 0,70 | facteur interpolé 0,05 ⇒ 3,969 g/h ; 0,66 g ; pas d'avertissement | QA |
| V-L02 | Très longue : 12 h, IF 0,60 | facteur borné 0,95 + `DURATION_ABOVE_TABLE` ⇒ 53,865 g/h ; 646,4 g | QA |
| V-L03 | 24 h pile | accepté | QA |
| V-L04 | IF très bas 0,30, 60 min | part bornée 0,40 + `INTENSITY_BELOW_TABLE` ⇒ 6,804 g/h | QA |
| V-L05 | IF 1,5 pile | accepté, part 0,88 + `INTENSITY_ABOVE_TABLE` | QA |
| V-L06 | VI élevé 1,3 avec IF 0,70, 85 min | NP 147 W, Pmoy 113,1 W, 407,1 kJ/h ⇒ 26,97 g/h | QA |
| V-L07 | VI 1,3 avec Pmoy 113 W | NP 146,9 W, IF 0,6995, 406,8 kJ/h, pas d'avertissement | QA |
| V-L08 | VI = 1,0 pile (IF et Pmoy) | accepté | QA |
| V-L09 | FTP mini 50 W, 2 h, IF 0,70 | 35 W ⇒ 11,34 g/h ; 22,68 g | QA |
| V-L10 | FTP maxi 600 W, 2 h, IF 0,70 | 420 W ⇒ 136,08 g/h brut ⇒ 120 g/h `capped` ; 240 g | QA |
| V-L11 | FTP 600 W, IF 1,5, 24 h | 120 g/h ; 2 880 g ; 3 avertissements (IF, durée, plafond) | QA |
| V-L12 | Durée infime 0,1 min | résultat fini, ≈ 0 | QA |
| — | IF < 0,50 / > 1,05 / durée > 6 h | valeurs bornées + avertissement | Dev `Bounds` |
| — | FTP 50 et 600 W acceptées, 49,9 et 600,1 refusées | — | Dev |

### 2.3 Invalides (erreur typée `EngineResult.Invalid`)

| Id | Cas | Attendu | Test |
|---|---|---|---|
| V-I00 | Durée 0, −10, NaN ; > 24 h ; FTP 49,9 / 600,1 ; VI 0,99 ; IF 0 / 1,51 ; IF dérivé > 1,5 ; Pmoy 0 ; joules 0 ; toutes erreurs ensemble | codes `DURATION_NOT_POSITIVE`, `DURATION_TOO_LONG`, `FTP_OUT_OF_RANGE`, `VARIABILITY_INDEX_BELOW_ONE`, `INTENSITY_FACTOR_OUT_OF_RANGE`, `AVERAGE_POWER_NOT_POSITIVE`, `PLANNED_WORK_NOT_POSITIVE` | Dev `Validation` |
| V-I01 | IF −0,5 / NaN / +∞ | `INTENSITY_FACTOR_OUT_OF_RANGE` | QA |
| V-I02 | FTP NaN / +∞ / 0 / −210 | `FTP_OUT_OF_RANGE` | QA |
| V-I03 | Durée +∞, 24 h + 1 s, −∞ | `DURATION_TOO_LONG` / `DURATION_NOT_POSITIVE` | QA |
| V-I04 | VI NaN ; Pmoy −100 / NaN | `VARIABILITY_INDEX_BELOW_ONE` ; `AVERAGE_POWER_NOT_POSITIVE` | QA |
| V-I05 | IF dérivé = 1,5 pile (315 W) / 1,502 (315,5 W) | accepté / refusé | QA |
| V-I06 | FTP 10 W + Pmoy 2 000 W | seule `FTP_OUT_OF_RANGE` | QA |
| V-I07 | VI = +∞ en saisie IF | **attendu** : erreur ; **obtenu** : accepté, 0 g/h sans avertissement — **BUG-001** | QA `@Disabled` |

### 2.4 Plafond (CAL-1 CA3)

| Id | Cas | Attendu | Test |
|---|---|---|---|
| V-P00 | 5 h, IF 0,85, FTP 300 W | brut 154,9 ⇒ 120 g/h, `capped`, `CAPPED_AT_SOFT_CAP` ; 600 g | Dev |
| V-P00b | Grille 5 FTP × 5 IF × 5 durées | cible ≤ plafond ; `capped` ⇔ brut > 120 ⇔ avertissement | Dev |
| V-P00c | Plafond personnalisé 30 g/h | respecté et tracé dans `parameters` | Dev |
| V-P01 | Brut exactement égal au plafond | non plafonné (comparaison stricte) | QA |
| V-P02 | Chemin joules (4 h, 4 MJ) | brut 127,5 ⇒ 120 g/h `capped` | QA |
| V-P03 | Total = cible × durée, plafonné ou non | égalité à 1e-9 ; étapes `TARGET_PER_HOUR` et `TOTAL` = valeurs | QA |

### 2.5 Monotonie (propriétés)

| Id | Propriété | Test |
|---|---|---|
| V-M00 | Cible non décroissante avec l'IF (0,30 → 1,50 par 0,01), 4 durées | Dev |
| V-M00b | Cible et total non décroissants avec la durée (5 → 600 min par 5), FTP 400 W | Dev |
| V-M01 | Cible et total non décroissants avec la durée, **minute par minute de 1 à 1 440**, FTP 50 / 210 / 600, IF 0,3 / 0,7 / 1,2 (traverse paliers et plafond) | QA |
| V-M02 | Cible non décroissante avec la FTP (50 → 600 W) | QA |
| V-M03 | À NP fixée, cible non croissante avec le VI (1,00 → 1,50) | QA |
| V-M04 | Cible non décroissante avec la Pmoy saisie (10 → 300 W, VI 1,05) | QA |

### 2.6 Cohérence joules / puissance (ticket 018)

| Id | Cas | Attendu | Test |
|---|---|---|---|
| V-J01 | Joules = Pmoy × durée(s), 6 cas (10 min à 12 h, VI 1,0 et 1,2) | mêmes kJ/h, cible et total que le chemin puissance | QA |
| V-J02 | Variante CA2 : 714 000 J, Pmoy 140 W + VI 1,05 | 504 kJ/h, 33,4 g/h | QA |
| V-J03 | Ordre et unité de l'étape joules | après VI, avant kcal/h ; kJ/h | QA |
| V-J04 | 1,8 MJ sur 1 h / 2 h / 10 h | 1 800 / 900 / 180 kJ/h | QA |
| V-J05 | Joules NaN / −1 / −1 MJ | `PLANNED_WORK_NOT_POSITIVE` | QA |
| V-J06 | Joules incohérents : 10 MJ ou 50 kJ sur 85 min à NP 147 W (Pmoy implicite 1 961 W ou 9,8 W) | **attendu** : erreur ou avertissement ; **obtenu** : accepté sans signal — **BUG-001** | QA `@Disabled` |
| V-J07 | Joules = +∞ | **attendu** : erreur ; **obtenu** : accepté (kJ/h infini, 120 g/h plafonné) — **BUG-001** | QA `@Disabled` |

### 2.7 Reproductibilité et sans réseau (ENF-13, CAL-1 CA5)

| Id | Cas | Attendu | Test |
|---|---|---|---|
| V-RP1 | Même entrée, deux instances | résultats égaux ; `parameters` = défaut ; `engineVersion` = `ENGINE_VERSION` | QA + Dev |
| V-RP2 | Grille FTP × IF × durée × VI | toutes les étapes finies et ≥ 0 | QA |
| V-RP3 | Sans réseau | garanti par construction : `:engine` est un module Kotlin/JVM pur, seule dépendance `kotlinx-serialization-core` (vérifié dans `engine/build.gradle.kts`) | revue |

### 2.8 Hors périmètre du ticket 003

- CAL-3 (récupération) : ticket 004 — voir § 3.7.
- Affichage / arrondi des valeurs et textes des avertissements : `:app` (ticket 010).
- Validation des tables par défaut par le porteur (D1) : non testable automatiquement.

---

## 3. Moteur course/trail (004) — CAL-2, CAL-3, méthode sans capteur

Classes : `PerceivedEffortCarbCalculator`, `PerceivedEffortInput`, `PerceivedEffortParameters`, `IntensityDurationMatrix`,
`RecoveryAdvisor`. Fichiers de test (`engine/src/test/kotlin/app/fuel/engine/`) : `perceived/PerceivedEffortCarbCalculatorTest.kt`
et `IntensityDurationMatrixTest.kt` (développeur, « Dev »), `perceived/PerceivedEffortCarbCalculatorQaTest.kt` (QA).
Matrice et paramètres par défaut (D1 course : validés tels quels par le porteur le 28/11/2026, point 1 h 30–2 h conservé en l'état) ; course à pied sauf mention.

Identifiants : `C-Rnn` référence course, `C-Tnn` trail, `C-Lnn` limites, `C-Inn` invalides, `C-Snn` sports,
`C-Pnn` plafond, `C-Mnn` monotonie, `C-Cnn` récupération (CAL-3), `C-Vnn` vélo sans capteur vs CAL-1, `C-NRn`
non-régression, `C-RPn` reproductibilité.

### 3.1 Référence (calculés à la main dans le ticket 004)

| Id | Cas | Attendu | Test |
|---|---|---|---|
| C-R01 | 1 h 30, Tempo (indice 5) | 35 g/h ; 52,5 g ; aucune alerte ; hypothèse `PERCEIVED_EFFORT_ESTIMATE` | Dev |
| C-R02 | 2 h 30, RPE 6 | milieu Tempo 50 / Seuil 60 ⇒ 55 g/h ; 137,5 g | Dev |
| C-R03 | 1 h 25, RPE 4 | bilinéaire ⇒ 27,92 g/h | Dev |
| C-R04 | 45 min, Seuil | 15 g/h ; 11,25 g | Dev |
| C-R05 | 30 min, Course | 0 g/h | Dev |
| C-R06 | 7 h, Course | borné à 6 h + `DURATION_ABOVE_TABLE` ⇒ 90 g/h ; 630 g | Dev |
| C-R07 | CAL-2 CA1 : 5 niveaux ⇒ indices 2 / 3 / 5 / 7 / 8 ; correspondance personnalisable | — | Dev |
| C-T01 | Trail 22 km / 2 000 m D+, Facile, sans durée | 42 km-effort / 8 = 5,25 h ⇒ 56,25 g/h ; 295,3 g ; hypothèses durée estimée + vitesse par défaut | Dev |
| C-T02 | Idem à 7 km-effort/h | 6 h ⇒ 60 g/h ; 360 g | Dev |
| C-T03 | Le D+ allonge la durée estimée | durée croissante avec le D+ | Dev |
| C-T04 | Idem C-T01 + durée 4 h saisie | la durée prime ⇒ 50 g/h ; 200 g | Dev |

### 3.2 Limites

| Id | Cas | Attendu | Test |
|---|---|---|---|
| C-L01 | 10 min, RPE 1 à 10 | 0 g/h ; 0 g ; pas de `DURATION_ABOVE_TABLE` | QA |
| C-L02 | 48 h pile, Course | accepté ; borné à 6 h ⇒ 90 g/h ; 4 320 g ; `DURATION_ABOVE_TABLE` seul ; non `capped` | QA |
| C-L03 | 48 h + ε (`nextUp(2880)`) et 48 h + 1 s | `DURATION_TOO_LONG` | QA |
| C-L04 | 0,001 min, RPE 10 | résultat fini, 0 g | QA |
| C-L05 | 0, −0,0, −1 min | `DURATION_NOT_POSITIVE` | QA |
| C-L06 | RPE 1, 2 h | ligne indice 2 ⇒ 20 g/h + `INTENSITY_BELOW_TABLE` | QA |
| C-L07 | RPE 10, 2 h | ligne indice 8 ⇒ 60 g/h ; 120 g + `INTENSITY_ABOVE_TABLE` | QA |
| C-L08 | RPE 0, 11, −1, `Int.MAX/MIN` refusés ; RPE 2 et 8 sans alerte | `RPE_OUT_OF_RANGE` | QA |
| C-L09 | RPE non entier : impossible en saisie (`Rpe(Int)`) ; indice 4,5 via niveau personnalisé, 2 h | 35 + 0,75 × 10 = 42,5 g/h | QA |
| C-L10 | Correspondance niveau → RPE à NaN, +∞, 0,5, 10,5 | `IllegalArgumentException` | QA |
| C-T05 | D+ = 0 : 16 km, Tempo | 16 km-effort ⇒ 2 h ⇒ 45 g/h ; 90 g | QA |
| C-T06 | D+ 30 000 m (max) : 100 km à 10 km-effort/h | 400 km-effort ⇒ 40 h accepté ; 30 000,1 m ⇒ `ELEVATION_GAIN_OUT_OF_RANGE` | QA |
| C-T07 | D+ 30 000 m, 100 km, vitesse par défaut | 50 h estimées ⇒ `DURATION_TOO_LONG` | QA |
| C-T08 | Estimation à 48 h pile (384 km, D+ 0) / 384,01 km | accepté / `DURATION_TOO_LONG` | QA |
| C-T09 | Distance 0, −0,0, −5 km (avec D+) | `DISTANCE_OUT_OF_RANGE` | QA |
| C-T10 | Distance 500 km, vitesses 1 et 25 km-effort/h acceptées ; 500,001 km, 0,999 et 25,001 km-effort/h refusés | erreurs typées | QA |
| C-T11 | Trail durée saisie 4 h **et** parcours 22 km / 2 000 m | durée prime ; pas d'étape d'estimation ; `ENTERED_DURATION_TAKES_PRECEDENCE` seul ; mêmes valeurs que la course | QA |
| C-T12 | Durée saisie 10 h + parcours dont l'estimation dépasserait 48 h | accepté (la durée prime) | QA |
| C-T13 | Durée saisie + distance 0 | `DISTANCE_OUT_OF_RANGE` (champs du parcours toujours vérifiés, hypothèse 5) | QA |

### 3.3 Invalides et valeurs non finies

| Id | Cas | Attendu | Test |
|---|---|---|---|
| C-I01 | Durée NaN / +∞ / −∞, pour les 3 sports | `DURATION_NOT_POSITIVE` / `DURATION_TOO_LONG` / `DURATION_NOT_POSITIVE` | QA |
| C-I02 | Distance NaN / ±∞ (avec et sans durée) | `DISTANCE_OUT_OF_RANGE` | QA |
| C-I03 | D+ NaN / ±∞ | `ELEVATION_GAIN_OUT_OF_RANGE` | QA |
| C-I04 | Vitesse km-effort NaN / ±∞ | `EFFORT_SPEED_OUT_OF_RANGE` | QA |
| C-I05 | Tous les champs NaN à la fois | les 4 erreurs ensemble | QA |
| C-I06 | Paramètres : bornes à +∞ (`maxDurationMinutes`, `softCapGramsPerHour`, …) | **attendu** : refus à la construction ; **obtenu** : accepté, durée +∞ ⇒ total +∞ — **BUG-002** | QA `@Disabled` |
| C-I07 | Durée manquante hors trail ; trail sans durée ni parcours ; parcours hors trail ; erreurs groupées | `DURATION_MISSING`, `COURSE_ESTIMATE_TRAIL_ONLY`, toutes renvoyées ensemble | Dev + QA (C-S02) |
| C-I08 | Paramètres / matrice invalides (lignes non triées, valeurs décroissantes, < 0…) | `IllegalArgumentException` | Dev |

### 3.4 Sports

| Id | Cas | Attendu | Test |
|---|---|---|---|
| C-S01 | Vélo sans capteur 2 h 30, RPE 6 | 55 g/h, mêmes valeurs que la course ; parcours ⇒ `COURSE_ESTIMATE_TRAIL_ONLY` ; sans durée ⇒ `DURATION_MISSING` | QA |
| C-S02 | Course + parcours, sans durée | `COURSE_ESTIMATE_TRAIL_ONLY` + `DURATION_MISSING` | QA |

### 3.5 Plafond

| Id | Cas | Attendu | Test |
|---|---|---|---|
| C-P01 | Matrice par défaut, RPE 1–10 × 1 h / 5 h / 6 h / 48 h | ≤ 90 g/h, jamais `capped` (90 = plafond non signalé) | QA |
| C-P02 | Plafond abaissé à 50 g/h, 5 h Course | brut 90, cible 50 `capped` + `CAPPED_AT_SOFT_CAP` ; 250 g | QA |
| C-P03 | Matrice personnalisée 150 g/h, 2 h | 90 g/h `capped` ; 180 g | Dev |

### 3.6 Monotonie (propriétés)

| Id | Cas | Attendu | Test |
|---|---|---|---|
| C-M01 | Durée fixe (1 min à 48 h, pas 7 min) | cible non décroissante de RPE 1 à 10 et entre les 5 niveaux | QA |
| C-M02 | Intensité fixe (RPE 1–10) | cible et total non décroissants avec la durée ; totaux finis ≥ 0 | QA |
| C-M03 | Trail estimé | total non décroissant avec la distance et le D+, non croissant avec la vitesse | QA |

### 3.7 Récupération (CAL-3)

| Id | Cas | Attendu | Test |
|---|---|---|---|
| C-C01 | Course, trail (saisi et estimé), vélo sans capteur, séance à 0 g/h, vélo avec puissance | conseil 24–30 g / 15 min dans chaque résultat, identique | QA + Dev |
| C-C02 | Paramètres de récupération personnalisés (40–60 g / 30 min) | renvoyés tels quels (course et vélo) | Dev |
| C-C03 | Paramètres invalides : min 0, min > max, max +∞, NaN | `IllegalArgumentException` | QA |

### 3.8 Vélo sans capteur vs CAL-1 (CAL-2 CA4), non-régression, reproductibilité

| Id | Cas | Attendu | Test |
|---|---|---|---|
| C-V01 | 85 min IF 0,70 vs Facile | 35,06 vs 23,33 g/h ⇒ −33 % | Dev |
| C-V02 | 2 h IF 0,75 vs RPE 4 | 55,28 vs 40,0 g/h ⇒ −28 % | Dev |
| C-V03 | 4 h IF 0,65 vs Facile | 57,43 vs 50,0 g/h ⇒ −13 % | Dev |
| C-NR1 | V-R01 inchangé après ajout de `recovery` à `CarbResult` | 35,06 g/h ; 49,67 g ; pas d'alerte ; paramètres vélo par défaut | QA |
| C-RP1 | Trail estimé, deux instances | résultats égaux | QA + Dev |
| C-RP2 | Sérialisation `EngineParameters` avec `perceivedEffort` / `recovery` (JSON ancien sans ces blocs relu avec les défauts) | aller-retour identique | Dev |

### 3.9 Hors périmètre du ticket 004

- Validation de la matrice, de la correspondance niveaux → RPE, de la vitesse 8 km-effort/h et du conseil de récupération par le porteur (D1 course) : non testable automatiquement ; validée telle quelle par le porteur le 28/11/2026 (point 1 h 30–2 h conservé en l'état).
- Textes affichés (niveaux, conseil de récupération, avertissements) : `:app` (ticket 010).

---

## 4. Rappels (002) — RAP-1, RAP-2, ENF-7, ENF-8, R4

Code : `app/src/main/kotlin/app/fuel/reminders/` (PoC, repris par le ticket 015). Décision : ADR 003 (variante A
`setExactAndAllowWhileIdle` + FGS `specialUse`, **provisoire**). QA du 25/11/2026 : voir ticket 002 § « QA ».

Identifiants : `R-Unn` unitaires JVM, `R-Inn` instrumentés / émulateur, `E1`–`E6` essais manuels sur appareil réel.

### 4.1 Cas automatiques (JVM, `./gradlew :app:testDebugUnitTest`)

| Id | Classe de test | Ce qui est couvert | Nb |
|---|---|---|---|
| R-U01 | `ReminderPlanTest` | heure prévue de chaque prise (heure murale), prises échues, pause/reprise décalée, format `h:mm`, troncature ≤ 40 caractères | 8 |
| R-U02 | `ReminderLogCsvTest` | format CSV (colonnes, `elapsed_ms`, heures locales avec décalage UTC), synthèse dérive max/moy., manquées, pris/sautés | 6 |
| R-U03 | `ReminderControllerTest` (Robolectric) | type d'alarme par variante ; repli `setWindow` sans autorisation puis passage à l'exacte à l'octroi ; dérive journalisée ; anti-doublon (double `reschedule`) ; pause/reprise ; rattrapage après redémarrage (≤ 5 min ⇒ notifiée, au-delà ⇒ `MISSED`) ; redémarrage en pause ; arrêt ⇒ manquées ; « Démarrer » sur séance active relance le FGS ; actions Pris/Sauté (séance périmée, index invalide) ; `fireDue(TIMER)` ; titre ≤ 40 car. pour 200 prises | 14 |
| R-U04 | `FuelAppTest` | navigation des 4 onglets (libellés `R.string`) | 1 |

### 4.2 Cas instrumentés / émulateur

| Id | Cas | Commande / méthode | Attendu |
|---|---|---|---|
| R-I01 | Smoke test : démarrage, 4 onglets | `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest` (**toujours cibler l'émulateur**) | 1/1 vert sur API 28 et API 36 |
| R-I02 | Essai court du PoC en Doze forcé | voir 4.3 | 3 × `FIRED`, `notif_ok=true`, `device_idle=true`, dérive < 1 s, FGS arrêté en fin de test |
| R-I03 | Mode sombre suivi | `adb shell cmd uimode night yes` + capture | thème sombre |

### 4.3 Procédure de l'essai court (R-I02, ~4 min)

```sh
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 shell pm grant app.fuel android.permission.POST_NOTIFICATIONS        # API 33+
adb -s emulator-5554 shell appops set app.fuel SCHEDULE_EXACT_ALARM allow                # API 31+
# API 28 uniquement : adb shell dumpsys deviceidle enable deep (Doze désactivé par défaut sur l'AVD)
# Appli : Réglages > Test des rappels (PoC) > N = 3, intervalle = 60, A, specialUse > Démarrer
adb -s emulator-5554 shell dumpsys battery unplug
adb -s emulator-5554 shell input keyevent KEYCODE_SLEEP
adb -s emulator-5554 shell dumpsys deviceidle force-idle      # doit afficher IDLE
# ≈ 3 min 10 plus tard :
adb -s emulator-5554 shell run-as app.fuel cat files/reminders/reminder_poc_log.csv
# Remise à l'état normal (obligatoire) :
adb -s emulator-5554 shell dumpsys deviceidle unforce
adb -s emulator-5554 shell dumpsys battery reset
```

Pièges : `connectedDebugAndroidTest` **désinstalle** l'appli à la fin (réinstaller avant l'essai) ; sous Git Bash,
préfixer `MSYS_NO_PATHCONV=1` pour les chemins `/sdcard/...` ; sur l'AVD API 28, `uiautomator dump` renvoie un arbre
Compose **périmé** (valeurs de champs et état non rafraîchis) : se fier à une capture `screencap`.

Résultats du 25/11/2026 :

| AVD | FIRED | Dérive | `device_idle` | `notif_ok` |
|---|---|---|---|---|
| `Medium_Phone_API_36.1` (API 36) | 3/3 | 15 – 20 ms | true | true |
| `QA_API_28` (API 28, `google_apis` x86_64) | 3/3 | 6 – 13 ms | true | true |

Limite : l'émulateur ne suspend jamais réellement le processeur et n'a pas les mécanismes One UI ; ces essais valident
les chemins de code, pas la fiabilité sur le S25 Ultra. À surveiller sur appareil réel : en Doze, Android limite les
alarmes `…AllowWhileIdle` d'une appli (quota, historiquement ~1 toutes les 9 min sur API 28–30) ; l'émulateur en forçage
ne l'a pas montré, les essais réels (E1, E2) doivent le confirmer ou l'infirmer.

### 4.4 Protocole manuel sur appareils réels (E1–E6) — **reporté** (avant le ticket 021)

Protocole complet et grille de résultats : ticket `002-poc-rappels-fiables.md`, § « Protocole de test manuel »
(préparation §0, couplage Garmin, réglages batterie « guidés » One UI, mesure batterie `dumpsys batterystats`).

| Essai | Variante | FGS | Batterie Samsung | Conditions | Objectif |
|---|---|---|---|---|---|
| E1 | A | specialUse | par défaut | immobile, 6 h, N 18 × 1200 s | dérive ≤ 1 min, 0 manquée |
| E2 | A | aucun | par défaut | immobile, 6 h | idem (le FGS est-il utile ?) |
| E3 | B | aucun | par défaut | immobile, 6 h | idem |
| E4 | A | specialUse | guidés | en mouvement, activité Garmin, 6 h | dérive ≤ 1 min, 0 manquée, ≤ 5 % batterie, relais 265S / Edge |
| E5 | B | specialUse | guidés | en mouvement (si E4 échoue) | idem |
| E6 | A | specialUse | guidés | **sans** « Alarmes et rappels », 2 h, N 6 | dégradation mesurée et documentée |

Plus les essais fonctionnels courts (pause/reprise, redémarrage, actions Pris/Sauté sur téléphone et montre, retrait
d'autorisation en cours de séance) du même protocole. Statut : **non exécuté** (décision du porteur) ⇒ risque R4 ouvert.

### 4.5 À ajouter au ticket 015 (séance en cours)

- Migration SharedPreferences → Room (`ScheduledIntake`) : test de reprise d'une séance en cours après mise à jour.
- Changement manuel d'heure en cours de séance (plan en heure murale) ; changement de fuseau.
- Regroupement automatique des notifications à partir de 4 (`AUTOGROUP_SUMMARY`) et effet sur le relais Garmin.
- Retrait de l'autorisation de notifications en cours de séance (`notif_ok=false`).

---

## 5. Moteur hydratation/sodium (005) — HYD-1, R5

Classes : `HydrationCalculator`, `HydrationInput`, `HydrationPlanChecker`, `HydrationParameters`. Fichiers de test
(`engine/src/test/kotlin/app/fuel/engine/hydration/`) : `HydrationCalculatorTest.kt` et
`HydrationReferenceTablesReportTest.kt` (développeur, « Dev »), `HydrationCalculatorQaTest.kt` (QA). Tables par défaut
(D1 hydratation/sodium validé le 28/11/2026).

Identifiants : `H-Rnn` référence, `H-Enn` chaque entrée (CA1), `H-Pnn` propriétés de sécurité, `H-Inn` invalides et
non finis, `H-Lnn` limites exactes, `H-Cnn` contrôle de plan, `H-PAn` paramètres, `H-NRn` non-régression.

### 5.1 Référence (calculés à la main dans le ticket 005)

| Id | Cas | Attendu | Test |
|---|---|---|---|
| H-R01 | 2 h Tempo, 20 °C, 50 %, moyen, sans poids | S 800 ; plancher ⇒ **300 mL/h (600 mL), 255 mg/h (510 mg)** ; perte 1,43 % ; pas d'avertissement | Dev + QA (H-NR2) |
| H-R02 | 4 h Tempo, 30 °C, 50 %, moyen, 70 kg | S 1 040 ⇒ **690 mL/h, 586,5 mg/h** ; perte 2,0 % pile sans `EXPECTED_LOSS_ABOVE_TARGET` ; `HEAT_STRESS` | Dev + QA (H-NR2) |
| H-R03 | 4 h Seuil, 35 °C, 80 %, fort, très salé, 80 kg | S 2 601 ⇒ 1 200 mL/h, 1 500 mg/h ; perte 7,0 % ; 4 avertissements | Dev |
| H-R04 | 1 h Facile, 10 °C, léger, peu salé | 0,8 × S = 225 < 300 ⇒ **225 mL/h** + `WATER_LIMITED_BY_SWEAT_LOSS` ; 200 mg/h | Dev + QA (H-NR2) |
| H-R05 | Sans météo ni profil, 2 h Tempo | = H-R01 ; 5 hypothèses par défaut signalées | Dev |
| H-R06 | Vélo IF 0,75, 2 h | indice 4 ⇒ facteur 0,875 ⇒ S 700 ; 300 mL/h ; IF 0,4 / 1,3 ⇒ `INTENSITY_BELOW/ABOVE_TABLE` | Dev |
| H-E01 | HYD-1 CA1 : base 4 h Tempo 25 °C 70 kg (570 mL/h) ; durée, intensité, profil, °C, %, poids, salinité changés un à un | chaque entrée change le résultat (640 / 754 / 1 030 / 690 / 652,8 / 651,4 mL/h ; Na 741) | Dev |

### 5.2 Propriétés de sécurité (grille de 340 200 entrées)

Grille : −20…50 °C (pas 5) × 0…100 % (pas 25) × poids {absent, 30, 52,5, 70, 94,5, 120, 200 kg} × 3 profils ×
3 salinités × intensités {RPE 1, RPE 10, 5 niveaux, IF 0,01, IF 1,5} × durées {10 min, 30 min, 1 h, 2 h, 4 h, 8 h,
24 h, 48 h}.

| Id | Propriété | Test |
|---|---|---|
| H-P01 | eau ≤ 0,8 × perte estimée (hyponatrémie, R5), ≤ 1 200 mL/h, > 0 | QA |
| H-P02 | eau ≥ min(300, 0,8 × perte) ; sous 300 ⇒ `WATER_LIMITED_BY_SWEAT_LOSS` présent | QA |
| H-P03 | sodium ∈ [200, 1 500] mg/h et = eau × concentration, bornée | QA |
| H-P04 | totaux eau et sodium = horaire × durée ; `durationHours` = min / 60 | QA |
| H-P05 | aucune sortie ni étape NaN / infinie ; perte attendue ≥ 0 et = (S − eau) × h / poids ; `EXPECTED_LOSS_ABOVE_TARGET` ⇔ perte > 2 % | QA |
| H-P06 | `HEAT_STRESS` ⇔ T ≥ 30 °C ; `TEMPERATURE_OUTSIDE_TABLE` ⇔ T ∉ [0, 40] | QA |
| H-P07 | HYD-1 CA3 : conditions saisies renvoyées dans `conditions` ; hypothèses = `HYDRATION_ESTIMATE` + `BODY_MASS_USED` / `REFERENCE_BODY_MASS` | QA |
| H-P08 | pas d'avertissement en double | QA |
| H-P09 | sans donnée facultative (9 intensités × 8 durées) : mêmes garde-fous, 5 défauts signalés | QA |
| H-P10 | part maximale personnalisée à 1,0 : eau ≤ perte estimée | QA |
| H-P11 | grille du développeur (135 000 entrées) et monotonie (°C, %, intensité) | Dev |

### 5.3 Invalides et valeurs non finies

| Id | Cas | Attendu | Test |
|---|---|---|---|
| H-I01 | Durée NaN / +∞ / −∞ | `DURATION_NOT_POSITIVE` / `DURATION_TOO_LONG` / `DURATION_NOT_POSITIVE` | QA |
| H-I02 | Température, humidité, poids à NaN / ±∞ | `TEMPERATURE_` / `HUMIDITY_` / `BODY_MASS_OUT_OF_RANGE` | QA |
| H-I03 | IF NaN, ±∞, 0, −0,0, −0,5 ; RPE `Int.MIN`, −1, 0, 11, `Int.MAX` | `INTENSITY_FACTOR_OUT_OF_RANGE` ; `RPE_OUT_OF_RANGE` | QA |
| H-I04 | Tous les champs NaN à la fois | les 5 erreurs ensemble, dans l'ordre | QA |
| H-I05 | Hors plage simples (−20,1 °C, 100,1 %, 29,9 kg…) et erreurs groupées | erreurs typées | Dev |
| H-I06 | Durées 0,001 / 1e-12 / 1e-300 min, RPE 10, 50 °C, fort | résultat fini, eau ≤ 0,8 × S | QA |
| H-I07 | Durée `Double.MIN_VALUE` min (> 0, acceptée) | **attendu** : erreur typée ou résultat fini ; **obtenu** : heures = 0 ⇒ eau, sodium, totaux, perte = NaN — **BUG-003** | QA `@Disabled` |

### 5.4 Limites exactes

| Id | Cas | Attendu | Test |
|---|---|---|---|
| H-L01 | 48 h pile acceptée ; `nextUp(2880)` ⇒ `DURATION_TOO_LONG` ; −0,0 ⇒ `DURATION_NOT_POSITIVE` | — | QA |
| H-L02 | −20 / 50 °C, 0 / −0,0 / 100 %, 30 / 200 kg acceptés ; `nextDown` / `nextUp` refusés | erreurs typées | QA |
| H-L03 | IF 1,5 accepté, `nextUp(1,5)` refusé ; IF `MIN_VALUE` ⇒ indice 2 + `INTENSITY_BELOW_TABLE` ; IF 0,5 et 1,2 sans alerte ; RPE 1 / 10 ⇒ facteur 0,5 / 1,45 | — | QA |
| H-L04 | `HEAT_STRESS` à 30 °C pile, pas à `nextDown(30)` ; table à 0 et 40 °C pile sans alerte, au-delà ⇒ `TEMPERATURE_OUTSIDE_TABLE` | — | QA |
| H-L05 | 52,5 kg ⇒ facteur 0,75 sans alerte ; 52,4 / 95 kg ⇒ 0,75 / 1,35 + `BODY_MASS_FACTOR_BOUNDED` | — | QA |
| H-L06 | Léger, 10 °C, Tempo, 1 h ⇒ S 375, 0,8 × S = 300 pile | 300 mL/h, aucun avertissement | QA |
| H-L07 | Sueur minimale : léger, −20 °C, 0 %, RPE 1, 30 kg | S 101,25 ⇒ **81 mL/h** + `WATER_LIMITED_BY_SWEAT_LOSS` ; 200 mg/h | QA |
| H-L08 | Sueur maximale : fort, 50 °C, 100 %, RPE 10, 200 kg, 48 h | S 4 322,16 ; 1 200 mL/h (57,6 L) ; 1 500 mg/h (72 g) ; 6 avertissements | QA |
| H-L09 | Concentration personnalisée 1 250 mg/L × 1 200 mL/h = 1 500 pile | pas de `SODIUM_CAPPED_AT_MAX` | QA |

### 5.5 Contrôle de plan (`HydrationPlanChecker`, API du ticket 006)

| Id | Cas (cible H-R02 : S 1 040, 4 h) | Attendu | Test |
|---|---|---|---|
| H-C01 | 6 000 mL/h, 1 501 mg/h | les 4 avertissements, dans l'ordre | QA |
| H-C02 | Seuils pile : eau = S, 1 200 mL/h, sodium 1 500, 600 mL/h à 300 mg/L ⇒ aucune alerte ; `nextUp` / `nextDown` ⇒ l'alerte correspondante | — | QA |
| H-C03 | « Beaucoup d'eau, peu de sodium » : séance de 2 h pile signalée, `nextDown(120)` min non | — | QA |
| H-C04 | Plan 0 / −0,0 | accepté, aucune alerte | QA |
| H-C05 | Eau ou sodium NaN, ±∞, −1e-9 | `PLANNED_WATER_INVALID` / `PLANNED_SODIUM_INVALID` | QA + Dev |
| H-C06 | Seuils personnalisés (400 mL/h, 1 h) | lus dans `target.parameters` | QA |
| H-C07 | La cible conseillée elle-même (864 cas) | ne déclenche jamais le contrôle | QA |
| H-C08 | Plan conforme, eau / sodium en excès, eau sans sodium | cf. ticket 005 | Dev |

### 5.6 Paramètres, non-régression, reproductibilité

| Id | Cas | Attendu | Test |
|---|---|---|---|
| H-PA1 | Chacun des 21 paramètres scalaires à NaN / +∞ / −∞ ; profils et concentrations NaN / +∞ / 0 / −1 | `IllegalArgumentException` | QA |
| H-PA2 | Tables non croissantes, plages inversées, part > 1, défauts hors plage… | `IllegalArgumentException` | Dev |
| H-PA3 | `HydrationParameters()` = `EngineParameters.DEFAULT.hydration` ; sérialisation (clé `hydration`) | — | QA + Dev |
| H-NR1 | V-R01 vélo 85 min IF 0,70 FTP 210 W | **35,06 g/h ; 49,67 g** ; pas d'alerte | QA |
| H-NR2 | H-R01, H-R02, H-R04 rejoués | inchangés | QA |
| H-RP1 | Même entrée, deux instances | résultats égaux | Dev |

### 5.7 Hors périmètre / non vérifiable automatiquement

- Validation des tables (profils, facteurs, concentrations, garde-fous) par le porteur (D1 hydratation/sodium).
- HYD-2 (météo Open-Meteo, saisie manuelle hors ligne) : ticket 011 ; le moteur reçoit seulement la température et
  l'humidité (ou `null` ⇒ défauts signalés, testé).
- Affichage des hypothèses en clair (« 25 °C, 60 % d'humidité, profil moyen ») et formulations prudentes : `:app`
  (ticket 010).

---

## 6. Écrans accueil/profil (009) — INF-1, PRO-1, PRO-2, PRO-4, ENF-10, ENF-11

Code : `app/src/main/kotlin/app/fuel/feature/{onboarding,profile,settings}/`, `ui/FuelApp.kt`. QA du 25/11/2026 :
voir ticket 009 § « QA ». Identifiants : `P-Unn` formulaire de profil, `O-Unn` accueil / Réglages (JVM),
`A-Mnn` parcours manuels à l'émulateur.

### 6.1 Cas automatiques (JVM, `./gradlew :app:testDebugUnitTest`)

| Id | Classe de test | Ce qui est couvert | Nb |
|---|---|---|---|
| — | `ProfileFormTest` (dev) | bornes FTP 50–600 / poids 30–200, virgule ou point, arrondi 0,1 kg, sport principal obligatoire, rien n'est appliqué hors bornes, aller-retour, ratio au pas de 0,05, champs vidés | 8 |
| — | `OnboardingViewModelTest` (dev) | aiguillage `AppGate`, case obligatoire puis version enregistrée, profil enregistré une seule fois à la fin, retour étape 3 → 2, nouvelle version de l'avertissement | 5 |
| — | `ProfileViewModelTest` (dev) | chargement, modification, enregistrement ; valeur hors bornes non enregistrée | 2 |
| — | `OnboardingScreenTest` (dev, Compose/Robolectric) | bouton désactivé sans la case, erreur FTP qui bloque « Terminer », « Étape n sur 3 » | 3 |
| — | `FuelAppTest` (dev) | avertissement au premier lancement, onglets, Réglages > À propos > retour | 3 |
| P-U01 | `ProfileFormQaTest` | FTP « abc », « 210,5 », « 210.5 », « 2 10 », 700, −250, 0, 99999999999 ⇒ erreur ; « 0250 » accepté | 1 |
| P-U02 | `ProfileFormQaTest` | poids : bornes contrôlées après l'arrondi (29,94 refusé, 29,95 → 30 ; 200,04 → 200 ; 200,05 refusé), négatif, « 70,5,2 », NaN, Infinity | 1 |
| P-U03 | `ProfileFormQaTest` | un seul champ invalide ⇒ formulaire invalide | 1 |
| P-U04 | `ProfileFormQaTest` | vélo sans FTP valide (PRO-1 CA1, hypothèse 1) et efface la FTP stockée | 1 |
| P-U05 | `ProfileFormQaTest` | profil neuf : transpiration moyenne, ratio 1:0,80, 3 niveaux (PRO-1 CA3, PRO-2 CA1) | 1 |
| P-U06 | `ProfileFormQaTest` | ratio borné à [0 ; 1] (y compris valeur stockée hors bornes), pas de 0,05, affichage « 0,00 » / « 1,00 » | 1 |
| P-U07 | `ProfileFormQaTest` | changer de sport principal le retire des « autres sports » | 1 |
| O-U01 | `OnboardingQaTest` | « Terminer » sur formulaire invalide ⇒ `false`, rien d'écrit ; puis valide ⇒ `true` | 1 |
| O-U02 | `OnboardingQaTest` | relance après acceptation : pas d'avertissement, reprise à l'étape 2, saisie perdue (BUG-004) | 1 |
| O-U03 | `OnboardingQaTest` | accueil → écran Profil (relecture), modification invalide refusée, valide enregistrée, relue par un nouvel écran (PRO-1 CA4) | 1 |

Remarque : le poids accepte la notation scientifique (« 1e2 » = 100 kg), sans conséquence (borne vérifiée).

### 6.2 Cas instrumentés / émulateur

| Id | Cas | Méthode | Attendu |
|---|---|---|---|
| R-I01 | Smoke test (profil pré-rempli) | `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest`, puis `emulator-5556` | 1/1 vert API 36 et API 28 |
| A-M01 | Premier lancement | `adb uninstall app.fuel` puis installation, ouverture | « Étape 1 sur 3 », avertissement complet (6 paragraphes), « Accepter et continuer » désactivé, appui sans effet |
| A-M02 | Case cochée + rotation | cocher, `settings put system user_rotation 1` puis 0 | case toujours cochée, bouton actif |
| A-M03 | Sport obligatoire | étape 2 sans choix | « Continuer » désactivé ; après choix, « Autres sports » apparaît |
| A-M04 | FTP invalide | « 700 », « abc », « 210,5 » | message d'erreur en direct (« doit être comprise entre 50 et 600 W » / « Saisissez un nombre. »), « Terminer » désactivé |
| A-M05 | Fin de l'accueil | valeurs valides, fermer le clavier, attendre 1 s, **un** appui sur « Terminer » | onglets affichés au premier appui |
| A-M06 | Relance | `am force-stop` puis ouverture | onglets directement, pas d'accueil |
| A-M07 | Retour système à l'étape 3 | `KEYCODE_BACK` | attendu : étape 2 ; obtenu : l'appli quitte (BUG-004) |
| A-M08 | Profil : modification et persistance | Réglages > Profil sportif : FTP, poids invalide puis valide, transpiration, ratio ; Enregistrer ; `force-stop` ; réouverture | « Enregistrer » désactivé + message tant qu'un champ est invalide ; « Profil enregistré » ; valeurs relues après relance |
| A-M09 | À propos | Réglages > À propos | version + avertissement complet ; retour vers Réglages |
| A-M10 | Mode sombre | `adb shell cmd uimode night yes` | accueil et profil en thème sombre, lisibles |
| A-M11 | Clavier ouvert à l'étape 3 | saisie FTP | attendu : « Terminer » visible ; obtenu : caché par le clavier (BUG-005) |

Pièges : sous Git Bash, `adb install` demande un chemin Windows (`'C:\DEV\…\app-debug.apk'`) ; un `input tap`
envoyé pendant la fermeture du clavier atteint encore le clavier (attendre ~1 s) ; sur l'AVD API 28, se fier aux
captures plutôt qu'à `uiautomator dump`.

### 6.3 Non vérifié / à faire

- TalkBack réel et Accessibility Scanner (contraste AA, 48 dp) : ticket 020. Les rôles et libellés sont dans le
  code (lignes ≥ 56 dp, `Role.RadioButton` / `Role.Checkbox`, titres `heading`).
- Mort du processus pendant l'accueil (`SavedStateHandle` absent) : limite connue du ticket 009.
- Nouvelle version de l'avertissement sur un profil complet : testée en JVM seulement.

---

## 7. Composition (006) — RAV-2, RAV-3, PRO-2, R5

Code : `engine/src/main/kotlin/app/fuel/engine/composition/`, `CompositionParameters.kt`. QA du 25/11/2026 : voir ticket 006
§ « Revue + QA ». Tests : `composition/PlanComposerTest.kt`, `HomemadeGelCalculatorTest.kt` (dev, cas C-E…, C-P…, G-R…
du ticket) et `composition/PlanComposerQaTest.kt` (QA, identifiants `Q-…`). Commande : `./gradlew :engine:check`.

### 7.1 Propriétés de la proposition (grille)

Grille : 576 estimations hydratation (4 durées 30 min–10 h × RPE 3/8 × 4 températures 5–40 °C × humidité 50/90 % ×
3 profils × 3 salinités, 70 kg) + 4 durées sans estimation, × 5 cibles (0, 30, 60, 90, 120 g/h) × 7 jeux de
favoris (référence, gels seuls, boissons seules, gros produits, très petits produits, boisson à 1 500 mg/L, aucun)
⇒ ≈ 16 000 propositions.

| Id | Propriété | Statut |
|---|---|---|
| Q-P01 | eau ≤ plafond conseillé (`WATER_CEILING`) et ≤ 1 200 mL/h ; jamais `PLANNED_WATER_ABOVE_*` | passe |
| Q-P02 | totaux = somme des lignes (glucides, eau, sodium, fructose, glucose) ; débits = totaux / durée ; évaluation = `evaluate(lignes)` | passe |
| Q-P03 | aucune sortie NaN ni infinie ; quantités entières > 0 ; ≤ 200 unités | passe |
| Q-P04 | statut de jauge cohérent avec prévu / cible ± 10 % (bornes incluses, cible 0) ; 1 ou 3 jauges | passe |
| Q-P05 | toute cible glucides / eau / sodium non atteinte est expliquée (`ProposalIssue`) ; jamais `CARB_TARGET_NOT_REACHED` si la jauge est dans la cible ; raisons vraies : eau sous / au-dessus selon la jauge, `NO_SODIUM_FAVORITE` seulement sans favori salé (BUG-042) | passe |
| Q-P06 | déterministe ; mêmes quantités si l'ordre des favoris est inversé ; lignes dans l'ordre des favoris | passe |
| Q-P07 | cible atteignable (produit de 1 g) ⇒ jauge glucides dans la cible, aucun échec | passe |
| Q-P08 | glucides proposés ≤ 120 g/h | **échoue — BUG-006** (`@Disabled`) |
| Q-P09 | sodium proposé ≤ 1 500 mg/h | **échoue — BUG-007** (`@Disabled`) |
| Q-P10 | sans estimation hydratation, eau proposée ≤ 1 200 mL/h | **échoue — BUG-008** (`@Disabled`) |

### 7.2 Cas limites et invalides

| Id | Cas | Attendu |
|---|---|---|
| Q-L01 | aucun favori, avec hydratation | `NO_DRINK_FAVORITE`, `NO_CARB_FAVORITE`, `NO_SODIUM_FAVORITE` (BUG-042) |
| Q-L02 | favoris : id vide, NaN, sodium négatif, eau ∞, ratio NaN, id en double ; durée −1, cible −∞ | les 8 erreurs ensemble, sans doublon |
| Q-L03 | durée NaN / ∞ / −∞, cible ∞ / −0,1, quantité ±∞ / −0,0001 ; bornes pile (1 000 unités, 48 h, produit 500 g / 5 000 mg / 3 000 mL / ratio 2) | erreurs typées ; bornes acceptées |
| Q-L04 | durée des cibles ≠ durée de l'estimation hydratation | 1e-7 h toléré ; 1e-5 h ⇒ `TARGET_DURATION_MISMATCH` |
| Q-L05 | 1 000 × produit maximal sur 1 min | résultat fini, alertes eau max, sodium max, plafond 120 g/h (pas d'exception du `HydrationPlanChecker`) |
| Q-L06 | produits de 1e-6 g / mL / mg, 48 h, 120 g/h | 200 unités exactement, `UNIT_LIMIT_REACHED`, < 2 s |
| Q-L07 | cible glucides 0 + hydratation, bidon sucré et eau | 5 eaux, 0 g de glucides (le bidon est refusé) |
| Q-L08 | quantités fractionnaires et lignes à 0 | lignes à 0 retirées, totaux exacts |
| Q-L09 | boisson à 80 g/L + 2·10⁻⁶ et 1 500 mg/L + 2·10⁻⁶ | 2 alertes par produit |
| Q-L10 | `CompositionParameters` : NaN, négatifs, ∞, 0, unités ≤ 0 | `IllegalArgumentException` (12 cas) |
| BUG-009 | durée 1e-320 h sans hydratation | attendu : erreur ou débits finis ; obtenu : débits infinis (**BUG-009**, `@Disabled`) |

### 7.3 Gels maison (RAV-3 CA1, PRO-2)

| Id | Cas | Attendu |
|---|---|---|
| Q-G01 | grille 1/7/100 gels × 0,5/25/100 g × ratio 0–1 × sodium 0–1 000 mg | 0,95 × maltodextrine + fructose = total ; fructose / glucides malto = ratio ; eau = 0,6 × total ; sel = Na / 393,4 ; masse = somme / N ; `FuelItem` du gel exact |
| Q-G02 | ratio 0 et 1 | 0 g de fructose ; moitié-moitié en glucides |
| Q-G03 | 0, −3, 101 gels ; glucides 0 / −1 / 100,0001 / ∞ ; ratio −0,01 / 1,0001 / NaN ; sodium NaN / 1 000,01 | erreurs typées, toutes ensemble |
| Q-G04 | `HomemadeGelParameters` invalides (12 cas) | `IllegalArgumentException` |
| Q-G05 | 10 gels maison (ratio par défaut) dans un plan | fructose 111,1 g, aucune alerte ni hypothèse |

### 7.4 Paramètres et non-régression

| Id | Cas | Attendu |
|---|---|---|
| Q-S01 | aller-retour JSON (`encodeDefaults = true`) des blocs `composition` / `homemadeGel` modifiés ; défauts écrits ; `inRangeTolerance = 1,5` au décodage | égalité ; clés présentes ; `IllegalArgumentException` |
| Q-NR1 | vélo CAL-1 CA2 (85 min, IF 0,70, FTP 210 W) | 35,06 g/h ; 49,67 g |
| Q-NR2 | proposition de référence C-P01 | 2 barres, 5 bidons, 4 pastilles |

### 7.5 Non vérifié / hors périmètre

- Calibration des seuils (60 g/h, 80 g/L, 1 500 mg/L, 0,6 mL/g, poudres à 95 %) : validation du porteur (D1).
- Performance sur téléphone réel : seul le test JVM indicatif (< 100 ms pour 30 produits) existe ; à refaire dans `:app` (ticket 013).
- Affichage des codes et formulations prudentes : `:app` (tickets 010, 013).

## 8. Échéancier (007) — RAV-4, RAP-2 CA2, compatibilité RAP-1

Tests : `engine/src/test/kotlin/app/fuel/engine/schedule/IntakeSchedulerTest.kt` (développeur, 14 tests) et `IntakeSchedulerQaTest.kt` (qa, 27 tests dont 4 `@Disabled`). Commande : `./gradlew :engine:check`.

### 8.1 Propriétés (grille : 7 plans × 14 durées de 1 min à 48 h × 9 intervalles de 5 à 120 min, dont 7,5 et 33,3)

| Id | Propriété | Résultat |
|---|---|---|
| Q-E01 | quantités conservées produit par produit ; totaux glucides / eau / sodium = plan − `unplaced` ; totaux d'une prise = somme de ses portions | passe |
| Q-E02 | aucune prise de glucides hors de [10 ; fin − 15] ; aucun `INTAKE_IN_NO_CARB_WINDOW` sans édition | passe |
| Q-E03 | instants strictement croissants, sur la grille k × intervalle, dans ]0 ; durée[ ; numéros 1..n ; nombre de prises ≤ ⌈durée / intervalle⌉ | passe |
| Q-E04 | libellés non vides, ≤ 40 caractères ; une seule portion par produit et par prise (fusion) | passe |
| Q-E05 | `ITEMS_NOT_SCHEDULED` ⇔ `unplaced` non vide ; un produit n'est non placé que s'il n'existe aucun créneau autorisé | passe |
| Q-E06 | répartition régulière : écart de charge glucides entre créneaux ≤ la plus grosse unité solide | passe |
| Q-E07 | déterministe ; indépendant de l'ordre des lignes (inversé, mélangé) ; les noms ne changent que les libellés | passe |

### 8.2 Éditions (RAV-4 CA3)

| Id | Cas | Résultat |
|---|---|---|
| Q-E10 | chaque prise déplacée de 0 à 180 min par pas de 2,5 min | totaux et quantités inchangés ; invariants conservés : numéros, tri, libellés, alerte ⇔ glucides hors fenêtre — passe |
| Q-E11 | supprimer chaque prise ; ajouter barre + ½ eau à 0 / 5 / 20 / 33 / 165 / 170 / 180 min ; ajouter une prise vide | totaux − la prise / + l'ajout exactement ; ajout vide sans effet — passe |
| Q-E12 | 300 éditions aléatoires (graine fixe), puis tout supprimer | invariants à chaque pas ; échéancier vide à 0 g — passe |
| Q-E13 | déplacer sur une autre prise ; glucides à 170 min sur 180 ; eau seule à 2 min ; temps −0,0 | fusion ; alerte ; pas d'alerte pour l'eau ; accepté — passe |
| Q-E14 | index MIN/−1/0/n+1/MAX ; temps NaN / ±∞ / −1e-9 / durée + 1e-6 ; produit NaN/∞/−1 ; doublon dans l'ajout ; échéancier vide | erreurs typées — passe |
| BUG-012 | `add` d'un `FuelItem` de même `id` mais 40 g au lieu de 25 g, sur un créneau existant | attendu : refus ou 115 g ; obtenu : 100 g (**BUG-012**, `@Disabled`) |

### 8.3 Cas limites

| Id | Cas | Résultat |
|---|---|---|
| Q-E20 | durée NaN / −∞ / −5 / 0 / −0,0 / 0,999 / ∞ / MAX / 2 880,001 ; intervalle NaN / ±∞ / 0 / −20 / 4,999 / 120,001 ; erreurs cumulées ; bornes exactes (1 min / 5 min, 48 h / 120 min) | erreurs typées ; bornes acceptées — passe |
| Q-E21 | durée 1 / 19 / 20 min (≤ intervalle) ; 21 min | aucune prise, tout non placé, eau comprise ; à 21 min, eau à 20 et gel non placé — passe |
| Q-E22 | bornes inclusives de la fenêtre (25 min / 5 ⇒ 10 ; 75 min / 15 ⇒ 60) ; fenêtre paramétrée 0/0 et 30/30 | passe |
| Q-E23 | 48 h, intervalle 5 min, 1 000 gels + 1 000 pâtes + 100 bidons + 100 eaux + 1 000 pastilles | 575 prises (borné) ; ≈ 90 ms sur JVM (seuil du test : 1 s) — passe |
| Q-E24 | lignes à 0 / −0,0 ; produit sans nutriment (caféine) | ignorées ; caféine posée sur la grille — passe |
| Q-E25 | intervalle 7,3 min sur 2 h, puis déplacement sur un créneau recalculé | instants à 1e-9 près ; fusion — passe |
| Q-E26 | `ScheduleParameters` NaN / ∞ / négatifs / plage vide / libellé 0 ; aller-retour JSON ; défauts = `EngineParameters.DEFAULT.schedule` ; paramètres personnalisés appliqués | passe |
| BUG-011 | quantité 1 001 puis 1e12 | attendu : `QUANTITY_OUT_OF_RANGE` ; obtenu : `Success` (300 000 unités ⇒ 1,4 s), `OutOfMemoryError` à 1e12 (**BUG-011**, `@Disabled`) |

### 8.4 Libellés (RAP-2 CA2)

| Id | Cas | Résultat |
|---|---|---|
| Q-E30 | toutes les combinaisons de 1 à 6 produits (63) × 3 jeux de noms (très longs, 500 caractères, « B », blanc, aucun) ; longueur minimale 8 | ≤ 40 (≤ 8), non vides ; nom blanc ⇒ identifiant ; nom long ⇒ « … ×3 » — passe |
| Q-E31 | « Gel », « Gel ×3 », « ×0.5 », « ×1.5 », « Bidon 167 mL », « Bidon 1000 mL + Gel » | passe |
| BUG-010 | 0,04 gel ⇒ « ×0 », 0,96 ⇒ « ×1 », 2,04 gels sur 1 h 30 ⇒ une prise « Gel ×0 » ; noms en emoji ⇒ demi-paire de substitution | **BUG-010**, 2 tests `@Disabled` |

### 8.5 Intégration et rappels

| Id | Cas | Résultat |
|---|---|---|
| Q-E40 | `PlanComposer.proposePlan` (6 durées × 4 cibles) puis échéancier | totaux du plan = placés + non placés ; rien de non placé dès 1 h — passe |
| Q-E41 | 6 h : décalages en ms (`atMinutes × 60 000`) | croissants, dans la séance — passe |

### 8.6 Non vérifié / à reprendre

- Ticket 015 :
  - `PocSession` doit stocker la liste des `atMinutes`.
  - Jusqu'à 575 prises sur 48 h à 5 min, au-delà de la limite usuelle de 500 alarmes par appli sous Android : programmer les alarmes de proche en proche.
  - Vérifier sur appareil la notification et le relais sur la montre avec des libellés de 40 caractères.
- `ITEMS_NOT_SCHEDULED` reste affiché après un ajout manuel du produit non placé : `add` ne retire rien de `unplaced`. À trancher au ticket 014.
- Calibration de l'intervalle et des fenêtres sans glucides : validation du porteur (D1).

---

## 9. Séance / résultat (010) — CAL-1 (UI), CAL-2 (UI), CAL-3, HYD-1, HYD-2 CA2, ENF-2, ENF-13

Tests JVM : `SessionCalculatorTest`, `SessionFormTest`, `EngineStringsTest`, `NewSessionFlowTest` (développeur) et
`SessionQaTest` (qa, 15 cas dont 1 `@Ignore("BUG-013")`), dans `app/src/test/kotlin/app/fuel/feature/session/`.

### 9.1 Cas automatiques (JVM, `./gradlew :app:testDebugUnitTest`)

| Id | Cas | Attendu | Statut |
|---|---|---|---|
| QA-S01 | course, niveau Tempo, 2 h | méthode sans capteur, ≤ 90 g/h, total = g/h × 2 | passe |
| QA-S02 | trail 22 km / 2 000 m D+, sans durée | 42 km-effort / 8 km/h ⇒ 5 h 15 (315 min) ; eau, sodium, glucides sur la durée estimée ; instantané recalculable | passe |
| QA-S03 | trail avec durée 3 h + parcours | durée saisie prime (`ENTERED_DURATION_TAKES_PRECEDENCE`) | passe |
| QA-S04 | vélo IF 0,70, 33 °C / 80 % | `HEAT_STRESS` ; eau 300–1 200 mL/h ; sodium 200–1 500 mg/h | passe |
| QA-S05 | vélo sans FTP | mode « Type de séance » par défaut, `CYCLING_WITHOUT_POWER` | passe |
| QA-G01 | grille ≈ 20 000 calculs (vélo IF/Pmoy, RPE 1–10 × 3 sports, 5 niveaux × 6 durées × 7 températures × 4 humidités × 3 profils) | valeurs finies ≥ 0 ; g/h ≤ 120 (puissance) / 90 (sans capteur) ; eau ≤ 1 200 et ≥ 300 sauf `WATER_LIMITED_BY_SWEAT_LOSS` ; sodium ≤ 1 500 ; `capped` ⇔ `CAPPED_AT_SOFT_CAP` ; ≥ 30 °C ⇒ `HEAT_STRESS` | passe |
| QA-E01 | erreur hydratation seule (humidité 150 %) | `HUMIDITY_OUT_OF_RANGE` | passe |
| QA-E02 | IF 2 + 60 °C | les deux erreurs ensemble | **échoue — BUG-013** (`@Ignore`) |
| QA-F01 | heures `7:30`, `07H30`, `7.30` acceptées ; `7h`, `24:00`, `7:5` refusées | — | passe (`7h` refusé : limite connue) |
| QA-F02 | `NaN`, `Infinity`, `1e3`, `-0,7`, `0.`, `,7`, `0,7 W` ; durée `1,5` ; humidité `-5` | refusés au format, jamais transmis au moteur ; température `-5` acceptée | passe |
| QA-F03 | 0 h 0 min ; 9 999 h | erreur moteur sur le champ Durée | passe |
| QA-F04 | trail : D+ sans distance | D+ ignoré, durée obligatoire | passe |
| QA-F05 | vélo RPE 7 (curseur) | RPE entier, `intensityValue1 = 7`, pas de FTP transmise | passe |
| QA-D01 | arrondis d'affichage | 35,06 → « 35 », 49,67 → « 50 », séparateur français | passe |
| QA-P01 | instantané | `encodeDefaults` (champs nuls écrits), paramètres complets relus = `DEFAULT`, `tempC` nul si non saisie | passe |

### 9.2 Cas émulateur (API 36 `Medium_Phone_API_36.1`, API 28 `QA_API_28`)

| Id | Cas | Résultat |
|---|---|---|
| QA-M01 | vélo FTP 210 W, 1 h 25, IF 0,70 | 35 g/h, 50 g, eau 300 mL/h (425 mL), sodium 255 mg/h ; détail : NP 147 W, 529 kJ/h, part 0,6, facteur 0,44 — API 36 et API 28 |
| QA-M02 | course, Tempo, 2 h | 45 g/h, 90 g, eau 300 mL/h, sodium 255 mg/h |
| QA-M03 | trail 22 km / 2 000 m, sans durée | durée estimée 5 h 15 ; 71 g/h, 374 g ; hypothèses « durée estimée », « vitesse par défaut » |
| QA-M04 | même trail, 33 °C / 80 % | carte « À savoir » : « Forte chaleur… » ; eau 945 mL/h, sodium 804 mg/h ; enregistré `MANUAL`, `tempC` 33, `humidityPct` 80 |
| QA-M05 | température 60 | champ en rouge + carte « À corriger » « entre −20 et 50 °C » ; aucun résultat |
| QA-M06 | heure `25:00`, bouton appuyé en bas du formulaire | message correct en haut, **rien de visible près du bouton — BUG-016** |
| QA-M07 | enregistrement | ligne `session` `PLANNED`, `engineVersion` 1, `inputsJson` complet, 4 cibles ; **recalcul sans modification ⇒ doublon — BUG-014** |
| QA-M08 | mode avion (API 36 `cmd connectivity airplane-mode enable` ; API 28 `airplane_mode_on=1`) | calcul et enregistrement OK (CAL-1 CA5, ENF-2) |
| QA-M09 | rotation sur saisie, résultat, détail | saisie, résultat et étape conservés |
| QA-M10 | mort du processus (`run-as app.fuel kill`) | retour sur « Nouvelle séance », **saisie perdue** (limite connue, `SavedStateHandle` proposé) |
| QA-M11 | API 28, clavier ouvert | **« Calculer » sous le clavier — BUG-015** |

### 9.3 Non vérifié / à faire

- TalkBack réel (ticket 020) ; contraste de la carte d'avertissement en mode sombre.
- Météo automatique (ticket 011) et pré-remplissage Intervals.icu jusqu'à la route (ticket 018).
- Après correction de BUG-013 à BUG-016 : réactiver `QA-E02`, rejouer QA-M06, QA-M07, QA-M11.

---

## 10. Produits (012) — RAV-1 CA1 à CA3, favoris, migration Room 1 → 2

Tests JVM : `ProductFormTest`, `ProductFuelMappingTest`, `ProductsViewModelsTest`, `ProductsScreenTest` (développeur)
et `ProductQaTest` (qa, 6 cas) dans `app/src/test/kotlin/app/fuel/feature/products/` ; `SchemaTest`, `ProductDaoTest`
(développeur) et `MigrationQaTest` (qa) dans `data/src/test/kotlin/app/fuel/data/db/`.

### 10.1 Cas automatiques

| Id | Cas | Attendu | Statut |
|---|---|---|---|
| QA-P01 | produits extrêmes valides (boisson 500 g / 3 000 mL / 5 000 mg / ratio 2 ; boisson 0 g / 0,01 mL ; gel 499,999 g / ratio `1:1,999` ; gel maison 0,001 g) → `toFuelItem()` → `PlanComposer.evaluate` | aucun `InputError` : tout produit accepté par l'éditeur l'est par le moteur | passe |
| QA-P02 | arrondi aux bornes : `499,999` → 500 ; `500,001`, `-0,001`, ratio `2,001` refusés ; `-0` → 0 | l'arrondi ne fait jamais dépasser une borne | passe |
| QA-P03 | boisson de volume `0,004` (arrondi à 0) | `DRINK_VOLUME_REQUIRED` ; valide si le type devient Gel | passe |
| QA-P04 | ratio `1 : 0,8`, ` 1:0.8 ` → 0,8 ; `2:1`, `1:0,8:1` refusés ; `1:` seul | `1:` seul est lu « inconnu » sans erreur (limite, revue 012) | passe |
| QA-P05 | nom de 40 caractères entouré d'espaces ; 41 caractères | gardé sans espaces ; `TOO_LONG` | passe |
| QA-P06 | aller-retour formulaire → entité → formulaire (`350,5`, `1:0,8`) | aucune dérive, affichage `0,8` | passe |
| QA-MIG1 | base v1 « réaliste » (3 génériques, produit supprimé référencé par une séance, ses prises, son ressenti et un modèle ; boisson favorite) migrée par `MigrationTestHelper` puis ouverte par Room | toutes les lignes conservées, rien supprimé en cascade, génériques non dupliqués, `fructoseRatio` nul, instantané v1 relu, ratio modifiable après migration | passe |

Résultats (25/11/2026) : `:data:testDebugUnitTest` 33 tests, 0 échec, 1 ignoré (Windows, ticket 008) ;
`:app:testDebugUnitTest` 153 tests, 0 échec ; `:app:lintDebug` 0 erreur, 3 avertissements déjà connus ;
`:app:assembleDebug` OK ; `spotlessCheck` OK.

### 10.2 Cas émulateur (API 36 `Medium_Phone_API_36.1`, API 28 `QA_API_28`)

| Id | Cas | Résultat |
|---|---|---|
| QA-PM01 | **migration sur appareil** : base v1 construite depuis `1.json` (`user_version` 1, empreinte v1, produits dont un supprimé) copiée dans `databases/fuel.db`, puis lancement de l'APK 012 | `user_version` 2, empreinte v2, colonne `fructoseRatio` nulle, toutes les lignes gardées ; liste correcte (capture `qa-012-liste-apres-migration-v1.png`). L'APK release d'avant le 012 (re-signé debug) a été installé puis mis à jour par l'APK 012 sans erreur, mais il ne créait pas encore la base (pas d'écran l'utilisant) : d'où la base construite à la main |
| QA-PM02 | création d'une boisson : volume vide, sodium `abc`, puis 40 g / 500 mL / `350,5` / `1:0,8` / favori | « Enregistrer » grisé ; erreur « Saisissez un nombre » ; produit enregistré en favori, résumé « … glucose:fructose 1:0,8 » ; **boisson sans volume : aucun champ signalé — BUG-017** |
| QA-PM03 | bornes : glucides `600`, volume `-5` (mode clair) | « Entre 0 et 500 g. », « Entre 0 et 3 000 mL. » en rouge |
| QA-PM04 | modification du nom, retour système | dialogue « Abandonner les modifications ? » ; conservé en paysage ; Annuler garde la saisie ; enregistrement OK |
| QA-PM05 | suppression : Annuler puis Supprimer | ligne gardée en base avec `deletedAt`, `isFavorite` remis à 0, disparue de la liste |
| QA-PM06 | générique « Barre 40 g » | message « Produit générique… », pas de bouton Supprimer, retour sans confirmation ; enregistrer crée « Barre 40 g perso » (non favori), le générique est intact |
| QA-PM07 | étoile d'un générique | « Ajouter Barre 40 g aux favoris » → coché, 126 px = 48 dp ; le produit passe dans Favoris |
| QA-PM08 | changement d'onglet pendant une modification | la saisie est retrouvée en revenant sur Produits ; toucher à nouveau Produits ne ramène pas à la liste |
| QA-PM09 | mort du processus (`run-as app.fuel kill`) pendant une modification | retour à l'Accueil, **saisie perdue** (pas de `SavedStateHandle`, revue 012) |
| QA-PM10 | API 28, clavier ouvert sur « Glucides » | **le champ reste sous le clavier — BUG-018** (API 36 : champ du bas à moitié visible) |
| QA-PM11 | mode sombre / clair | lisible dans les deux (captures du développeur et `qa-012-erreurs-bornes-clair.png`) |

### 10.3 Non vérifié / à faire

- TalkBack réel (ticket 020) : ordre de lecture d'une ligne et annonce de l'étoile (libellé qui change avec l'état).
- Lecture d'une séance passée utilisant un produit supprimé : couverte par les tests (instantané), l'écran Historique
  n'existe pas encore (ticket 016).
- Traduction des `ProposalIssue` du moteur (7 codes) : absente de l'appli, à faire au ticket 013.
- Après correction de BUG-017 et BUG-018 : rejouer QA-PM02 et QA-PM10.

## 11. Météo (011) — HYD-2 CA1 à CA3, R8, ENF-2, ENF-3

Stratégie : client `OpenMeteoClient` en JVM avec `MockEngine` et réponses réelles enregistrées ; ViewModel avec faux
fournisseurs (Robolectric) ; parcours réel sur émulateur (`geo fix`, permission, mode avion). Coordonnées : jamais
dans l'état, le `SavedStateHandle`, la base ni les journaux.

### 11.1 Cas automatiques

| Id | Cas | Attendu | Statut |
|---|---|---|---|
| QA-W01 | 15 tests `OpenMeteoClientTest` (développeur) : créneau, arrondi 2 décimales, heure ronde la plus proche, fin d'horizon `null`, > 16 j / passé sans appel, coordonnées invalides, 4xx/5xx/429, JSON invalide, humidité absente, hors réseau, délai | erreurs typées, aucune exception | passe |
| QA-W02 | départ à +383 h (dernier créneau) puis +384 h | `forecast_hours=384` ; puis `NoData` sans appel | passe (`OpenMeteoClientQaTest`) |
| QA-W03 | annulation de l'appelant pendant la requête | la coroutine est annulée (pas de `Failure` renvoyé) | passe |
| QA-W04 | fuseau UTC+5:30 (réponse réelle New Delhi, créneaux à la demi-heure UTC) | une prévision | OK — BUG-021 corrigé (`timezone=GMT` + créneau ±30 min ; `@Ignore` retiré) |
| QA-W05 | 7 tests `WeatherFetchTest` (développeur) : succès `AUTO` + heure UTC, coordonnées absentes de l'état sauvegardé, édition ⇒ `MANUAL`, 5 erreurs ⇒ message + calcul possible, refus / position absente / heure manquante ⇒ aucun appel, Compose | conforme | passe |
| QA-W06 | départ « Demain » 07:00 (Paris) | instant envoyé = 26/11 06:00 UTC | passe (`WeatherFetchQaTest`) |
| QA-W07 | 2ᵉ appui pendant le chargement | une seule requête | passe |
| QA-W08 | saisie de la température pendant le chargement | saisie gardée | OK — BUG-020 corrigé (`@Ignore` retiré) |
| QA-W09 | changement du jour de départ après récupération | source ≠ `AUTO` | OK — BUG-019 corrigé (`@Ignore` retiré) |

Résultats (25/11/2026) : `spotlessCheck` OK ; `:network:testDebugUnitTest` 18 tests, 0 échec, 1 ignoré ;
`:app:testDebugUnitTest` 162 tests, 0 échec, 2 ignorés ; `:app:lintDebug` 0 erreur, 3 avertissements connus
(targetSdk, compileSdk 37, pluriel) ; `:app:assembleDebug` OK ; OkHttp résolu en 5.4.0 (`5.5.1 -> 5.4.0`).

### 11.2 Cas émulateur (`Pixel_6`, API 34, `adb emu geo fix 2.35 48.85`)

| Id | Cas | Résultat |
|---|---|---|
| QA-WM01 | 1ᵉʳ appui « Récupérer la météo » | explication « Position approximative » avant la boîte système ; la boîte ne propose que la position approximative |
| QA-WM02 | « Only this time », départ aujourd'hui 15:00 | 5,6 °C / 91 % (= appel direct Open-Meteo, créneau 15 h UTC), « Prévision pour l'heure de départ, modifiable. », attribution avec lien |
| QA-WM03 | refus une fois | « Position non autorisée… » + « Autoriser dans les réglages » + « Fermer » ; nouvel appui ⇒ explication puis boîte système |
| QA-WM04 | refus une 2ᵉ fois (définitif, `USER_FIXED`) | appui ⇒ explication, « Continuer » ⇒ message immédiat (pas de boîte) ; « Autoriser dans les réglages » ouvre la fiche de l'appli |
| QA-WM05 | mode avion (`cmd connectivity airplane-mode enable`) | « Pas de connexion : saisissez la température à la main. », valeurs conservées ; « Calculer » OK hors ligne (« Calculé pour 5,8 °C, 93 % ») ; séance enregistrée |
| QA-WM06 | localisation désactivée | « Position indisponible (localisation désactivée ?)… » |
| QA-WM07 | rotation pendant la récupération (réseau `gprs`/`gsm`) | chargement poursuivi, résultat appliqué après rotation, pas de plantage |
| QA-WM08 | départ « Demain » 15:00 | 5,1 °C / 68 % (= créneau +26 h de l'appel direct) |
| QA-WM09 | « Demain » après une récupération pour aujourd'hui | rejoué le 25/11 (dev) : valeurs gardées, « Départ modifié : récupérez à nouveau la météo… » — BUG-019 corrigé |
| QA-WM10 | saisie `25` pendant la récupération | BUG-020 corrigé (couvert en JVM : `WeatherFetchQaTest`, `WeatherFetchTest`) |
| QA-WM11 | départ aujourd'hui 08:00 (passé) | rejoué le 25/11 (dev) : « Ce départ est déjà passé… », immédiat (sans recherche de position) — BUG-022 corrigé |
| QA-WM12 | journaux (`logcat --pid`) et fichiers de l'appli (`run-as`) après récupération et enregistrement | aucune coordonnée ; base : seule la source `AUTO`/`MANUAL` + température/humidité |

### 11.3 Non vérifié / à faire

- Départ à 3 jours ou plus : impossible à saisir (l'écran ne propose qu'« Aujourd'hui » / « Demain ») ; couvert par
  les tests JVM (QA-W01, QA-W02). À rejouer avec le pré-remplissage Intervals.icu (ticket 018).
- Fournisseurs fused/réseau et dernière position connue ancienne : appareil réel (sur l'émulateur, seul le GPS
  répond ; chaque récupération y attend ~10 s).
- API 28-30 (GPS refusé sans permission précise) ; TalkBack sur la carte d'échec (ticket 020).
- Après correction de BUG-019 à BUG-022 : retirer les `@Ignore` et rejouer QA-WM09 à QA-WM11.

## 12. Composition UI (013) — RAV-2 CA1 à CA3, RAV-3 CA1, PRO-2 CA2, R5

Tests JVM : `FuelingPlanTest`, `FuelingViewModelTest`, `FuelingScreenTest` (développeur) et `FuelingQaTest` (qa, 5 cas)
dans `app/src/test/kotlin/app/fuel/feature/fueling/` ; `SessionRepositoryTest` (élément sans produit).

### 12.1 Cas automatiques

| Id | Cas | Attendu | Statut |
|---|---|---|---|
| Q-F01 | 4 séances (vélo RPE 2 h 30 ; vélo 6 h à 35 °C ; vélo IF 0,70 85 min ; course −5 °C) enregistrées puis ouvertes dans l'écran | cibles glucides g/h et total, eau mL/h, sodium mg/h **identiques** à celles enregistrées (R5) | passe |
| Q-F02 | 6 h, cible 100 g/h, instantané illisible (`inputsJson = {}`), barres de 40 g seules en favori | repli sur la cible glucides seule (pas de jauge eau) ; 14 barres (560 g, glouton arrêté à la borne basse 540 g) ; `GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT` | passe |
| Q-F03 | vélo 6 h à 35 °C / 70 %, barres seules | proposition ≤ 120 g/h et ≤ 1 500 mg/h ; `NO_DRINK_FAVORITE` ; jauge eau « sous » | passe |
| Q-F04 | plan saisi : 7 barres + 7 bidons sur 2 h | `PLANNED_CARBS_ABOVE_SOFT_CAP`, `PLANNED_WATER_ABOVE_MAX`, `GLUCOSE_…` ; jauges glucides et eau « au-dessus » ; 3 500 mL | passe |
| Q-F05 | modèle (sport, durée, 2 produits) puis produit supprimé, modèle appliqué | sport et durée enregistrés ; le produit supprimé est ignoré sans erreur | passe (comportement documenté, aucun message) |

Résultats (25/11/2026) : `:app:testDebugUnitTest` 220 tests, 0 échec, 5 ignorés (dont les 21 tests `fueling`, 0 échec) ;
`:data:testDebugUnitTest` 40 tests, 0 échec, 1 ignoré ; `:app:lintDebug` 0 erreur, 4 avertissements (3 connus +
`MissingQuantity` dans `strings_intervals.xml`, ticket 018) ; `:app:assembleDebug` OK ; `spotlessCheck` : fichiers du
013 conformes, échecs restants dans des fichiers du ticket 018 (`secrets/`, `network/intervals/`). Un premier passage
complet avait 4 échecs `IntervalsSettingsViewModelTest` (ticket 018 en cours), disparus au passage suivant.

### 12.2 Cas émulateur (`QA_API_28`, API 28)

| Id | Cas | Résultat |
|---|---|---|
| QA-FM01 | vélo 2 h 30, RPE 5, enregistré ; Accueil > « Composer le ravito » | cibles 125 g / 750 mL / 638 mg = écran Résultat ; trois jauges « Sous la cible » |
| QA-FM02 | « Proposer » sans favori | carte « Aucun de vos favoris n'apporte de glucides… » ; **aucun snackbar — BUG-023** |
| QA-FM03 | gel + bidon en favori (onglet Produits, puis retour : écran conservé), « Proposer » | 4 gels + 1 bidon = 130 g dans la cible ; eau 500/750 et sodium 0 sous la cible, raisons affichées |
| QA-FM04 | + sur le bidon, − sur un gel | × 1,5 (750 mL, dans la cible), 145 g « au-dessus », puis 120 g dans la cible ; TalkBack : « Glucides, 120 g sur 125 g, Dans la cible (± 10 %) » |
| QA-FM05 | gels maison 4 × 25 g, 100 mg de sodium, 1:0,8 | 58 g maltodextrine, 44 g fructose, 60 mL, sel 1 g, ≈ 41 g/gel (= calcul à la main) ; clavier ouvert : champ au-dessus du clavier, « Enregistrer le plan » collé au clavier, sans double marge |
| QA-FM06 | « Ajouter ces gels au plan » | aucun retour visible (bouton en bas, plan en haut) : appuyé deux fois ⇒ deux lignes identiques « Gel maison 25 g × 4 », 320 g, alerte plafond 120 g/h et glucose (capture `qa-013-gels-maison-ajoutes-deux-fois.png`) |
| QA-FM07 | appuis successifs sur − alors qu'un avertissement disparaît | la carte « À savoir » rétrécit au-dessus de la liste : les lignes remontent sous le doigt, l'appui suivant tombe sur une autre ligne |
| QA-FM08 | « Enregistrer le plan » | écrit en base (`session_item` : bidon 1,5 ; gel 3 ; gel maison 4, `productId` nul, instantané HOMEMADE_GEL avec sodium 100) ; **aucun message — BUG-023** |
| QA-FM09 | « Enregistrer comme modèle » « Sortie 2h30 QA » | note « gels maison non repris » ; `plan_template` CYCLING 150 min, 2 lignes |
| QA-FM10 | mort du processus (`am kill` en arrière-plan) avec un plan modifié non enregistré | écran rouvert, plan modifié retrouvé (195 g) |
| QA-FM11 | retour système avec modifications | « Quitter sans enregistrer le plan ? » ; Annuler garde le plan ; Quitter puis rouvrir ⇒ plan enregistré (220 g, sodium 400) |
| QA-FM12 | onglet Accueil touché depuis l'écran | l'écran reste affiché (aucune perte) |
| QA-FM13 | « Utiliser un modèle » | plan remplacé (gel × 3, bidon × 1,5) ; gel maison retiré sans avertissement ; pas de message (BUG-023) |
| QA-FM14 | rotation paysage, puis mode sombre (`cmd uimode night yes`) | plan et saisie conservés ; sombre lisible, mais « Au-dessus » (saumon) et « Sous » (rose) très proches ; l'état reste écrit (capture `qa-013-sombre-au-dessus-sous.png`) |
| QA-FM15 | vélo 6 h, IF 0,85, 35 °C / 60 % (114 g/h, 1 051 mL/h, 894 mg/h), barres seules en favori | 16 barres = 640 g (107 g/h) dans la cible ; alerte glucose ; « Aucun favori boisson » et « Sodium sous la cible » (capture `qa-013-6h-chaleur-barres-seules.png`) |
| QA-FM16 | BUG-018 (ticket 012) sur API 28 : Produits > Ajouter, « Glucides » `25,25` | champ entièrement au-dessus du clavier, sans espace en trop : **corrigé** (capture `qa-013-api28-bug018-corrige.png`) |

### 12.3 Non vérifié / à faire

- PRO-2 CA2 à la main (changer le ratio dans Profil, revenir) : couvert par `FuelingViewModelTest` seulement.
- TalkBack réel et contraste mesuré du mode sombre (ticket 020) ; API 36 non rejouée par la qa (développeur).
- Échec d'écriture réel (base pleine) : non provoqué ; son message serait de toute façon masqué (BUG-023).
- `replacePlan` sur une séance qui a des prises déjà notifiées / prises : impossible depuis l'écran (séances
  `PLANNED` seulement) ; à couvrir au ticket 014/015 (éléments conservés + nouveaux ⇒ quantités additionnées au
  rechargement, voir revue 013).
- Après correction de BUG-023 : rejouer QA-FM02, FM08, FM09, FM13.

## 13. Intervals.icu (018) — INT-1 CA1 à CA3, ENF-3, ENF-5, ADR 002/004, D5

Revue + QA du 25/11 (interrompue) puis du 28/11/2026. Aucune vraie clé : fausse clé générée pour le test.

### 13.1 Cas automatiques

| Id | Test | Cas |
|---|---|---|
| QA-I01 | `SecretStoreTest` (6), `SecretStoreQaTest` (4, data) | chiffré sur disque, données associées = nom, coffre restauré/altéré ⇒ effacé + `wasReset`, Base64 invalide, chiffré tronqué, nonce aléatoire ; Keystore durablement en panne ⇒ `put` lève (documenté) |
| QA-I02 | `SecretBackupRulesQaTest` (app) | fichiers réels du coffre (noms tirés des constantes) exclus du cloud, du transfert et de `full-backup-content` ; manifeste pointe vers les deux règles |
| QA-I03 | `IntervalsClientTest` (10), `IntervalsClientQaTest` (9, network) | Basic `API_KEY:<clé>` (clé avec `:`), HTTPS, clé absente de l'URL et du résultat (corps d'erreur qui l'écho) ; 401/403/404/429 (`Retry-After` en secondes ou date ⇒ `null`)/5xx ; redirection http non suivie ; D5 : `icu_intensity` 72,4 et 0,724 ⇒ même IF et niveau ; bornes 0,30–1,50 ; IF 1,00 ⇒ « compétition » ; sport inconnu, date sans heure, valeurs absurdes ; un champ mal typé ⇒ toute la liste refusée (documenté) |
| QA-I04 | `IntervalsSettingsQaTest` (app) | clé absente de tout état/statut/`toString()` sur 7 issues réseau + déconnexion ; source sans clé ⇒ `Unauthorized` sans appel ; déconnexion pendant un test **BUG-025** (`@Ignore` + test documentant) |
| QA-I05 | `IntervalsQaTest` (app) | séance → formulaire → moteur : joules cohérents utilisés, joules incohérents (trop hauts / trop bas) ⇒ `PLANNED_WORK_INCONSISTENT_WITH_INTENSITY`, absurdes ⇒ `PLANNED_WORK_OUT_OF_RANGE` ; sans FTP ⇒ niveau, joules ignorés ; FTP différentes ⇒ avertissement ; IF en fraction ; date J+3 / aujourd'hui / demain ; sport inconnu ; durée ou IF modifiés après sélection **BUG-024** |

### 13.2 Cas émulateur (`Pixel_6`, API 34, port 5612, APK debug du 25/11/2026 21:54)

| Id | Cas | Résultat |
|---|---|---|
| QA-IE01 | installation neuve, mode avion (`svc wifi/data disable`), Réglages > Intervals.icu, fausse clé, « Enregistrer et tester » | « Connecté (athlète 0) » + « Clé enregistrée, mais la connexion n'a pas pu être testée : Pas de connexion à Internet. » |
| QA-IE02 | `run-as app.fuel grep -r` de la clé (texte et Base64) dans tous les fichiers ; `logcat -d` | absente partout ; `secret_keyset_prefs.xml` = keyset **chiffré** (`EncryptedKeyset`, octet de tête 0x12, pas de keyset en clair) |
| QA-IE03 | réseau rétabli, « Tester la connexion » | 401 réel d'Intervals.icu : « Clé API refusée par Intervals.icu : vérifiez-la dans Réglages. » (l'en-tête affiche toujours « Connecté », mineur) |
| QA-IE04 | Nouvelle séance > « Choisir une séance Intervals.icu » avec la clé refusée | message 401, « Réessayer », « Saisir à la main » (retour au formulaire) |
| QA-IE05 | « Déconnecter » + confirmation | « Déconnecté : la clé a été supprimée. » ; `secret_store.preferences_pb` vide (0 octet) ; bouton absent de Nouvelle séance |

### 13.3 Non vérifié / à faire

- Réponse réelle d'un compte avec séances (unité D5, `Retry-After` réel, types des champs `joules`, `icu_training_load`) : test fermé (ticket 021).
- Restauration Android réelle (`bmgr`) : exclusion vérifiée par les règles XML (QA-I02), pas par une sauvegarde réelle.
- API 28-30 (`backup_rules.xml`) sur appareil ; repli Tink en keyset **non chiffré** si le Keystore est indisponible (non provoquable sur émulateur, voir revue).
- « Supprimer toutes mes données » doit appeler `SecretStore.clear()` (ticket 017).
- Après correction de BUG-024 / BUG-025 : réactiver les tests `@Ignore` correspondants.

## 14. Horaires UI (014) — RAV-4 CA1 à CA3, RAP-1 (préparation 015), RAP-2 CA2

Revue + QA du 28/11/2026, branche `feature/014-horaires-revue`.

### 14.1 Cas automatiques

| Id | Test | Cas |
|---|---|---|
| QA-H01 | `ScheduleModelTest` (6, dev) | heure relative / réelle, saisie « 1:20 », « 1h20 », « 80 » et refus, aller-retour `StoredSchedule`, prises à enregistrer (secondes, `PENDING`, libellé ≤ 40, type, produit principal), relecture, intervalle retrouvé |
| QA-H02 | `ScheduleViewModelTest` (8, dev) | 20 min par défaut, intervalle séance/global/hors bornes, move/remove/add, enregistrement puis réouverture, pas de doublement, mort du processus, `ITEMS_NOT_SCHEDULED` (25 min), lecture seule |
| QA-H03 | `ScheduleScreenTest` (3, dev) | lecture TalkBack d'un tenant, dialogue Déplacer, avertissement, « Démarrer la séance » inactif, bouton de la composition |
| QA-H04 | `ScheduleQaTest` — relu puis réédité | horaires relus, deux prises fusionnées + gel ajouté, réenregistrés : 5 lignes `PENDING` avec `sessionItemId`, 185 g / 1 000 mL, prise fusionnée `BOTH`, plan toujours 4 gels + 2 bidons |
| QA-H05 | `ScheduleQaTest` — intervalle 30 min | décalages 1 800 / 3 600 / 5 400 s ; 30 min retrouvé à la réouverture |
| QA-H06 | `ScheduleQaTest` — mort du processus après enregistrement | non modifié, prêt à démarrer, enregistrement inactif |
| QA-H07 | `ScheduleQaTest` — bornes CA2 | 10 min et fin − 15 min autorisés ; fin − 14 min signalé (moteur et ligne) |
| QA-H08 | `ScheduleQaTest` — hypothèse 3 | plan réenregistré ⇒ prises effacées, horaires régénérés à 20 min, à enregistrer |
| QA-H09 | `ScheduleQaTest` — **BUG-027** | prises à 5, 60, 80, 90, 100 min ⇒ intervalle 20 — **corrigé** (28/11, test réactivé) |
| QA-H10 | `ScheduleQaTest` — **BUG-026** | « 200 » refusé comme réglage global (profil à 20) — **corrigé** (28/11, test réactivé) |

### 14.2 Cas émulateur (`Medium_Phone_API_36.1`, API 36, port 5580, APK debug de `develop` 40e8bf5)

| Id | Cas | Résultat |
|---|---|---|
| QA-HE01 | séance vélo 2 h (demain 15:00) → « Proposer un plan » → « Enregistrer le plan » | bouton du bas devenu « Horaires des prises » |
| QA-HE02 | « Horaires des prises » | 5 prises toutes les 20 min, « 0:20 · 15:20 », libellés « Boisson v1 120 mL + Gel 25 g », total 65 g = plan |
| QA-HE03 | prise 1 déplacée à « 0:05 » | « À savoir » + « Glucides dans les premières ou dernières minutes : modification manuelle » (lu aussi par TalkBack) |
| QA-HE04 | suppression de 0:40 | total 57 g, écart signalé avec le plan |
| QA-HE05 | ajout « Gel 25 g » à « 1h30 » | prise 1:30 · 16:30 ; total 82 g > 65 g mais message « n'apportent pas tout le plan » (remarque 5) |
| QA-HE06 | rotation paysage puis portrait | modifications conservées |
| QA-HE07 | « Enregistrer les horaires » | « Démarrer la séance » inactif + « Le mode Séance en cours n'est pas encore disponible » ; retour sans confirmation |
| QA-HE08 | arrêt forcé, réouverture depuis l'accueil | prises identiques (0:05, 1:00, 1:20, 1:30, 1:40), mention « Horaires enregistrés » ; intervalle **10 min** (BUG-027) |

### 14.3 Non vérifié / à faire

- Contenu SQL de `scheduled_intake` sur l'appareil (pas de `sqlite3` sur l'image API 36) : couvert par les tests Room.
- TalkBack réel (ticket 020) ; API 28.
- BUG-026 / BUG-027 corrigés (28/11/2026) : tests de `ScheduleQaTest` réactivés ; intervalle de la séance stocké (`session.intakeIntervalMin`, base v3).

## 15. Accueil Intervals (022) — INT-1 « Séances à venir », CA1 à CA8

Revue + QA du 28/11/2026, branche `feature/022-accueil-seances-intervals` (5b199b7).

### 15.1 Cas automatiques

| Id | Test | Cas |
|---|---|---|
| QA-I00 | `UpcomingWorkoutsTest` (11, dev) | 7 jours triés, catégories, clé seulement dans l'en-tête, 1 requête/min (forcée sinon), sans clé, hors ligne avec heure, 401, `find`/`clear`, ViewModel (déjà enregistrée, à compléter, `onStart`), déconnexion |
| QA-I00b | `HomeUpcomingScreenTest` (12, dev), `IntervalsDirectResultTest` (9, dev) | états Compose aux textes exacts, UI-1, UI-2, CA8 ; CA3, CA3b (BUG-024), CA3c, CA7, mort du processus, résultat Compose |
| QA-I01 | `UpcomingQaTest` | calcul direct = parcours 018 (formulaire, requête, résultat) pour un vélo IF + travail prévu |
| QA-I02 | `UpcomingQaTest` | idem pour une course à niveau ; origine `INTERVALS` + id externe |
| QA-I03 | `UpcomingQaTest` | position autorisée mais météo en échec ⇒ résultat, météo `NONE` (défaut signalé) |
| QA-I04 | `UpcomingQaTest` | prévision demandée à l'heure prévue (9:30 Paris = 8:30 UTC), appliquée avant le calcul |
| QA-I05 | `UpcomingQaTest` — **BUG-028** | requête annulée ⇒ ni `loading` bloqué, ni minute consommée — `@Ignore`, à réactiver |

### 15.2 Cas émulateur (`Medium_Phone_API_36.1`, API 36, sans vraie clé ni faux serveur)

| Id | Cas | Résultat |
|---|---|---|
| QA-IE01 | sans clé | ligne « Connecter Intervals.icu pour voir vos séances planifiées » → Réglages › Intervals.icu ; séances manuelles « Séance créée à la main », sans logo |
| QA-IE02 | clé factice, mode avion | « Hors ligne — impossible de charger les séances. » + « Réessayer » ; reste de l'accueil utilisable ; clé absente de logcat |
| QA-IE03 | sombre / clair, police 200 % | section lisible, rien de tronqué (accès rapides sur 2 lignes ; section retirée par le ticket 038) ; barre de navigation coupée (préexistant) |
| QA-IE04 | rotation | état conservé, pas de plantage |
| QA-IE05 | « Déconnecter » | retour à la ligne « Connecter Intervals.icu » |

### 15.3 Non vérifié / à faire

- Liste réelle, calcul direct et enregistrement sur l'appareil, état 401 et cache hors ligne : il faut une vraie clé ou un faux serveur (D5, ticket 021).
- TalkBack réel (ticket 020).
- Après correction de BUG-028 : réactiver QA-I05.

## 16. Icône des produits (032) — CA1 à CA5

QA du 29/11/2026, branche `feature/032-icone-produit` (1b283d3). CA3 vérifié pour la liste des produits, la composition et les horaires seulement (frise 030, accueil 031, séance en cours 015 : dans leurs tickets).

### 16.1 Cas automatiques

| Id | Test | Cas |
|---|---|---|
| QA-IC00 | `ProductIconTest` (data, dev), `ProductFormIconTest`, `ProductIconScreenTest`, `ProductIconDisplayTest` (app, dev) | migration 4 → 5 + instantané v4, stockage/effacement, JSON par nom, noms inconnus (convertisseurs), défaut par type ; formulaire (type, réouverture, état sauvegardé) ; éditeur (présélection, choix enregistré, cases ≥ 48 dp) ; liste, composition (+ instantané enregistré), horaires |
| QA-IC01 | `data/…/ProductIconQaTest` | base v4 réaliste (génériques, produit supprimé, séance avec prises + ressenti + intervalle, rythme d'hydratation, modèle de plan) → v5 : rien perdu, génériques non dupliqués, icône du type partout ; générique et produit supprimé non modifiables (icône comprise) |
| QA-IC02 | `data/…/ProductIconQaTest` | chaîne complète v1 → v5 validée contre les schémas exportés |
| QA-IC03 | `data/…/ProductIconQaTest` | noms inconnus écrits **en base** (`ROCKET`, `PINK`, chaîne vide, minuscules) relus par la liste observée et par id : `null`, icône du type, pas de plantage ; un nouveau choix les remplace |
| QA-IC04 | `app/…/products/ProductIconQaTest` | éditeur : sans choix, la case sélectionnée suit le type (gel → boisson → pastille) ; après un choix, elle ne suit plus ; une seule case sélectionnée |
| QA-IC05 | `app/…/products/ProductIconQaTest` | produit existant sans icône : icône du type présélectionnée sans « modification non enregistrée » ; changer seulement icône + couleur ⇒ modification détectée, enregistrée, autres champs intacts |
| QA-IC06 | `app/…/products/ProductIconQaTest` | création à partir d'un modèle générique : icône du type, aucune icône enregistrée |
| QA-IC07 | `app/…/products/ProductIconQaTest` | prise de 4 produits dans les horaires : 3 pastilles au plus |

### 16.2 Non vérifié / à faire

- Émulateur non lancé (vérifs automatiques Robolectric seulement) ; captures `ProductIconCaptureTest` relues : en sombre, titres et aides sont noirs sur fond sombre **dans la capture seulement** (le banc pose un `background`, pas de `Surface`, donc pas de couleur de contenu) — à ne pas prendre pour l'écran réel lors de la relecture designer.
- Rouge d'accent = couleur d'erreur (rose clair en sombre) : choix à valider par le PO/designer.
- Frise (030), accueil (031), séance en cours (015), export/import (017) : à vérifier dans leurs tickets.
- Icône modifiée d'un produit déjà présent dans un plan non enregistré : non répercutée (même cause que BUG-031, comportement préexistant).

## 17. Frise du plan de ravito (030) — CA1 à CA4

QA du 29/11/2026, branche `feature/030-frise-ravito` (7c4da2c). Tests du développeur : `ScheduleTimelineTest` (14, JVM), `ScheduleTimelineScreenTest` (5, Compose), captures `ScheduleTimelineCaptureTest`.

### 17.1 Cas automatiques

| Id | Test | Cas |
|---|---|---|
| QA-FR00 | `ScheduleTimelineTest`, `ScheduleTimelineScreenTest` (dev) | 3 h défilante, séance courte, prises à 0:00 / fin / hors séance, décalage puis regroupement, 48 h comprimée, graduations ; frise par défaut + bascule, détail au toucher, fermeture, icône principale, prise relue |
| QA-FR01 | `ScheduleTimelineLayoutQaTest` | 6 h 30, prises toutes les 20 min + 4 pastilles à 1–3 min d'une prise : 3,2 dp/min, frise > 1 200 dp, pastilles sur la 2ᵉ rangée, aucun regroupement ni chevauchement, arrivée 6:30 graduée |
| QA-FR02 | `ScheduleTimelineLayoutQaTest` | 10 h, une prise toutes les 5 min : regroupements, aucune prise perdue ni en double, points dans l'ordre du temps |
| QA-FR03 | `ScheduleTimelineLayoutQaTest` | prises à 0:00, 0:01, 2:59 et 3:00 : points entiers dans la frise (bords), 0:00 et arrivée graduées |
| QA-FR04 | `ScheduleTimelineLayoutQaTest` | départ 23:30 (Europe/Paris) : 23:30, 00:10, 02:30, 05:30 |
| QA-FR05 | `ScheduleTimelineLayoutQaTest` | aucune prise ; prise NaN : frise vide valide, graduations présentes |
| QA-FR06 | `ScheduleTimelineQaTest` | écran, 6 h 40 avec trois prises à 1 min d'écart : un point regroupé (« Prises regroupées (2) »), détail des deux prises ; dernière prise atteinte par défilement horizontal ; « 6:40 » gradué |
| QA-FR07 | — | départ inconnu : **retiré** (revue 030, point 6 : `startAtMs` non nul, le départ prévu d'une séance est toujours connu ; branche supprimée) |
| QA-FR08 | `ScheduleTimelineQaTest` | écran, départ 23:30 : graduations 23:30 … 02:30, détail d'une prise après minuit |
| QA-FR09 | `ScheduleTimelineQaTest` | suppression de la prise sélectionnée depuis le détail : détail refermé, aucun autre détail ouvert, un point de moins |
| QA-FR10 | `ScheduleTimelineQaTest` (`@Ignore` BUG-034) | détail ouvert sur la frise, suppression d'une prise antérieure dans la liste, retour frise : le détail d'une **autre** prise s'ouvre |
| QA-FR11 | `ScheduleTimelineQaTest` | séance sans boisson : pas de légende ni de repère « Bidon », points et détail sans « + boire » ni gorgées |
| QA-FR12 | `ScheduleTimelineQaTest` | bascule Frise → Liste → Frise avec suppressions dans chaque vue : chaque vue reflète toutes les modifications |

### 17.2 Non vérifié / à faire

- Bande d'hydratation : dessinée sur `Canvas`, son absence n'est vérifiable qu'indirectement (légende et repères absents, QA-FR11) et sur capture.
- Départ inconnu : inatteignable dans l'appli (`plannedStartAt` toujours renseigné) ; le composant afficherait alors « 0:40 · 0:40 » (temps répété) dans le libellé du point et le titre du détail — cosmétique, sans ticket.
- BUG-034 : mêmes effets présumés après « Ajouter une prise », « Recalculer les horaires » et « Déplacer » depuis la liste (même cause, non testés un par un).
- Captures `030-*.png` relues (clair / sombre, détail ouvert) ; validation par le porteur à faire (CA4).
- Émulateur / appareil réel : non lancés (défilement au doigt, gants).
- `IntervalsDirectResultTest` (échec intermittent `UncaughtExceptionsBeforeTest` signalé par le dev) : non reproduit en 3 exécutions complètes ; causes traitées par BUG-036 (ViewModels non arrêtés, corrigé PR #22).
- BUG-053 (30/11/2026, revue + QA) : deux nouvelles causes d'instabilité depuis les tests sur plusieurs JVM (PR #30). (1) `UncaughtExceptionsBeforeTest` dans `ProfileScreenTest`, venu de `FuelApplication.removePocLeftovers` exécuté après le démontage de l'appli d'un test précédent : le ménage ne lève plus (`try/catch`, journalisé), couvert par `PocLeftoversTest` (3 cas, dont contexte inutilisable `ContextWrapper(null)`). (2) Vignette « Sweet spot 3x15 » introuvable dans `IntervalsPickQaTest` : la liste était lue avant la première émission de Room ; les 11 ouvertures de la liste (`IntervalsPickQaTest`, `IntervalsPickTest`, `IntervalsCaptureTest`) passent par `openIntervalsList(vm)` (`waitUntil` 5 s sur `upcoming.available`), aucune assertion retirée. Vérifié : `spotlessCheck lint test assembleDebug` vert, 2 passes complètes `--rerun-tasks` vertes (722 tests, 0 échec, 34 ignorés préexistants), aucune trace `UncaughtExceptionsBeforeTest`, « Exception in thread », « already-closed » ni « used concurrently » dans les rapports XML. Échecs d'origine non reproductibles à la demande : stabilité constatée, pas prouvée.
- Règle (BUG-053) : un écran qui affiche un flux lu dans Room se lit après un `waitUntil` sur l'état du ViewModel, pas seulement après `waitForIdle`.
- Hors périmètre BUG-053 : les autres lancements dans `appScope` (`MainActivity`, `LiveSessionService`, `ReminderReceivers`, `FuelApp`) n'ont pas de gestionnaire d'exceptions (à examiner par l'architecte).

## 18. Accueil revu (031) — CA1 à CA3

QA du 29/11/2026, branche `feature/031-accueil` (286bf13). Tests du développeur : `PlanPreviewTest` (4, JVM), `HomePlannedCardTest` (5, Compose), captures `HomeRedesignCaptureTest` (411 dp).

### 18.1 Cas automatiques

| Id | Test | Cas |
|---|---|---|
| QA-AC00 | `PlanPreviewTest`, `HomePlannedCardTest` (dev) | regroupement, ordre d'ajout, orphelins, illisibles ; badges unités / mL / rien ; 7 produits ⇒ 5 icônes + « +2 » ; invitation sans plan ; repli « Plan de ravito prêt » ; ordre Intervals → prévues → accès rapides (« Nouvelle séance » seul depuis le ticket 038, § 22) |
| QA-AC01 | `PlanPreviewQaTest`, `HomePlannedCardQaTest` | exactement **5** produits : 5 icônes, aucun « +N » |
| QA-AC02 | `PlanPreviewQaTest`, `HomePlannedCardQaTest` | **6** produits : 5 premières icônes + « +1 » |
| QA-AC03 | `PlanPreviewQaTest`, `HomePlannedCardQaTest` | **12** produits : 5 icônes + « +7 », les 12 noms lus dans la description d'un tenant |
| QA-AC04 | `PlanPreviewQaTest`, `HomePlanViewModelQaTest` | même produit sur plusieurs lignes (base Room) : une icône, quantités additionnées (2 + 1 gels ⇒ « ×3 ») ; 6 lignes / 5 produits ⇒ pas de « +N » |
| QA-AC05 | `PlanPreviewQaTest`, `HomePlanViewModelQaTest`, `HomePlannedCardQaTest` | boisson : mL même pour un contenant (« 500 mL »), lignes additionnées (1 + 0,5 ⇒ « 750 mL », 1 + 1,5 ⇒ 1 250 mL) ; volume 0 / NaN ⇒ unités ; volume sur un non-boisson ignoré |
| QA-AC06 | `PlanPreviewQaTest`, `HomePlanViewModelQaTest` | produit **supprimé** (suppression logique) après création du plan : icône choisie, nom et quantité conservés (instantané) ; icône inconnue ⇒ icône du type |
| QA-AC07 | `PlanPreviewQaTest`, `HomePlanViewModelQaTest`, `HomePlannedCardQaTest` | plan vide / vidé (`replacePlan` vide) : `hasPlan = false`, invitation « Composer le ravito », ni « Modifier le ravito » ni « Horaires » ; nouveau plan ⇒ icônes mises à jour |
| QA-AC08 | `HomePlanViewModelQaTest`, `HomePlannedCardQaTest` | aucune séance prévue (séance terminée seulement) : liste vide, pas de section « Séances prévues », « Nouvelle séance » / produits / historique atteignables, ≥ 48 dp (produits / historique retirés de l'accueil par le ticket 038) |
| QA-AC09 | `HomePlanViewModelQaTest` | séance prévue **passée** : ce matin (08:00, il est 15:00) listée avec son plan ; hier exclue |
| QA-AC10 | `HomePlannedCardQaTest` | navigation : 3 cartes, « Modifier le ravito » de la 2ᵉ ⇒ `onCompose(8)`, « Horaires des prises » de la 1ʳᵉ ⇒ `onSchedule(3)`, « Composer le ravito » de la 3ᵉ ⇒ `onCompose(9)` (câblage `FuelApp` → `fuelingRoute` / `scheduleRoute` inchangé, relu) |
| QA-AC11 | `HomePlannedCardQaTest` | 360 dp : « Modifier le ravito » / « Horaires des prises » ≥ 48 dp, même hauteur, même ligne ; « Modifier la séance » / « Supprimer » ≥ 48 dp ; icônes et « +N » dans l'écran |
| QA-AC12 | `HomePlannedCardQaTest` (`@Ignore` BUG-035) | 360 dp, 6 produits : « +1 » passe **seul** sur une 2ᵉ ligne |
| QA-AC13 | `HomePlannedCardQaTest` | mode sombre : icônes (bouteille + gels), badge « 750 mL », « +2 », invitation et boutons ≥ 48 dp |

### 18.2 Vérifications visuelles

- Captures `031-accueil-clair.png` / `-sombre.png` régénérées (411 dp) et relues : ordre des sections, bouton ambre, badges lisibles, « +1 » sur la même ligne.
- Capture QA à 360 dp (non versionnée) : « +1 » seul sur une 2ᵉ ligne (BUG-035) ; « Modifier le ravito » / « Horaires des prises » sur deux lignes, même hauteur ; espacement des icônes irrégulier quand un badge est large (« 1 500 mL »).
- Contrastes (palette validée, couleurs du code) : badge `onPrimary`/`primary` et « +N » `onPrimaryContainer`/`primaryContainer` > 4,5:1 en clair et en sombre.

### 18.3 Non vérifié / à faire

- Séance en cours en tête : non codée (ticket 015), CA2 ne peut être vérifié que pour l'emplacement réservé.
- Navigation de bout en bout (`MainScaffold` → écran ravito / horaires) : vérifiée au niveau des rappels de `HomeScreen` et par relecture du câblage, pas par un test d'intégration.
- Appareil réel / émulateur (S25 du porteur, largeur réelle) : non lancés.
- Validation des captures par le porteur (CA3).

## 19. Séance en cours et rappels (015) — RAP-1 CA1 à CA5, RAP-2 CA1 à CA3, ENF-7, ENF-8, ENF-10

QA du 29/11/2026, `feature/015-seance-en-cours` (4de34d9, après corrections de revue). Remplace les cas R-U02 / R-U03 du PoC (§ 4.1, classes retirées). Tests du développeur : `ReminderPlanTest`, `LiveRemindersTest`, `ReminderTextsTest`, `LiveSessionControllerTest`, `LiveSessionModelTest`, `LiveSessionScreenTest`, `LiveSessionBackgroundTest`, `HomeLiveCardTest`, `RemindersSettingsTest`, `FuelingDuringSessionTest`, `SchemaTest` (5 → 6). Tests QA : `LiveSessionControllerQaTest`, `ReminderNotificationsQaTest` (`reminders/`), `LiveSessionUndoQaTest` (`feature/live/`), `HomeLiveCardQaTest` (`feature/home/`), `LiveSessionMigrationQaTest` (`:data`). Robolectric API 36, Room en mémoire, **vrai `AlarmManager`** (`ShadowAlarmManager`), horloges murale et `elapsedRealtime` simulées ; une alarme livrée est retirée de la file à la main, comme le ferait le système.

Décision du porteur (29/11/2026) : l'appli prescrit, elle ne vérifie pas la consommation ; cible linéaire, boisson estimée au rythme prévu. **Aucun cas de confirmation de boisson.**

### 19.1 Cas automatiques

| Id | Test | Cas | Statut |
|---|---|---|---|
| Q-LS01 | `LiveSessionControllerQaTest` | prises irrégulières (0:07, 0:25, 0:26, 0:58, 1:59) : une alarme exacte `ELAPSED_REALTIME_WAKEUP` + `AllowWhileIdle` à chaque heure ; notification « Gel » / « 25 g glucides · prise 1/5 » | passe |
| Q-LS02 | `LiveSessionControllerQaTest` | **600 prises** toutes les 5 min (50 h) : 50 alarmes au démarrage ; 120 livraisons successives, jamais plus de 50 en attente, fenêtre = prises 121 à 170 ; redémarrage au milieu : 50 alarmes, aux bonnes heures | passe |
| Q-LS03 | `LiveSessionControllerQaTest` | pause 10 min (avec plan de boisson) : plus aucune alarme, alarme en vol ignorée ; reprise : mêmes rappels décalés de **10 min exactement** ; 2ᵉ pause 3 min ⇒ 13 min cumulées ; reprise répétée sans effet | passe |
| Q-LS04 | `LiveSessionControllerQaTest` | arrêt : aucune alarme restante (prises et rappels de boisson `h<n>`), `TAKEN` / `SKIPPED` gardés, `FIRED` / `PENDING` ⇒ `MISSED`, `DONE`, service arrêté ; alarme ou action tardive ignorée | passe |
| Q-LS05 | `LiveSessionControllerQaTest` | Pris, Sauté, Pris, Pris, Sauté, Pris sur la même prise : statut final `TAKEN`, `actedAt` de la dernière action, une seule ligne, 25 g réalisés ; autres prises intactes | passe |
| Q-LS05 bis | `LiveSessionControllerQaTest` | 40 actions Pris / Sauté **concurrentes** (montre + téléphone) : une seule ligne, statut final `TAKEN` ou `SKIPPED`, état publié = base (mutex) | passe |
| Q-LS06 | `LiveSessionControllerQaTest` | « Annuler » : prise notifiée ⇒ `FIRED` (sans `actedAt`) ; jamais vers un statut final ; prise sautée en avance ⇒ alarme reprogrammée à la même heure | passe |
| Q-LS06 bis | `LiveSessionControllerQaTest` (`@Ignore` BUG-037) | « Sauté » à 0:19:58 sur la prise de 0:20, « Annuler » à 0:20:02 : la prise devrait être notifiée | **échoue — BUG-037** |
| Q-LS07 | `LiveSessionControllerQaTest` | redémarrage pendant une pause : aucune alarme ; reprise : alarmes décalées, converties sur la nouvelle horloge `elapsedRealtime` | passe |
| Q-LS07 bis | `LiveSessionControllerQaTest` | `BootReceiver` reçoit `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` (manifeste) | passe |
| Q-LS08 | `LiveSessionControllerQaTest` | séance **en pause** restaurée sans marqueur d'appareil : `ABANDONED`, prises `MISSED`, aucune alarme, nouvelle séance démarrable | passe |
| Q-LS09 | `LiveSessionControllerQaTest` | alarme exacte refusée : `setWindow` (mode dégradé) ; retard de 15 min pile ⇒ notifiée, 15 min + 1 s ⇒ `MISSED` | passe |
| Q-LS10 | `LiveSessionControllerQaTest` | 600 prises au libellé de 58 caractères avec émojis, 1 234 g, plan de boisson + gorgées : tous les titres et textes ≤ 40 caractères, aucune demi-paire de substitution ; « 1234 g glucides · prise 600/600 » | passe |
| Q-LS11 | `LiveSessionControllerQaTest` | règle des 5 min : 5 min pile ⇒ notifiée, 5 min + 1 s ⇒ `MISSED`, à l'alarme comme à la reprogrammation | passe |
| Q-LS12 | `LiveSessionControllerQaTest` | **profil modifié pendant la séance** (intervalle 20 → 10, rythme 15 → 10, gorgées activées) : après une alarme, une pause / reprise et une reprogrammation complète, plan et heures des alarmes inchangés ; valeurs figées dans la séance | passe |
| Q-LS13 | `ReminderNotificationsQaTest` | notification réellement publiée : titre et texte non tronqués en amont coupés à 40 (« … »), actions Pris / Sauté, canal « Prises », une seule notification de prise à la fois ; rappel de boisson seul sans action | passe |
| Q-LS14 | `ReminderNotificationsQaTest` | notification du service : « Fiabilité réduite » en mode dégradé seulement ; `FLAG_LOCAL_ONLY` (non relayée) | passe |
| Q-LS15 | `LiveSessionUndoQaTest` | message « Prise notée — Annuler » : « Annuler » à 4,5 s ⇒ `onUndo` ; « Prise sautée » disparaît après 5 s sans annulation | passe |
| Q-LS16 | `HomeLiveCardQaTest` | 360 dp : carte « Séance en cours » (en pause, nom long) et bouton « + » (033) affichés, ≥ 48 dp, sans chevauchement ; chacun déclenche son action | passe |
| Q-LS17 | `LiveSessionMigrationQaTest` | **v5 → v6** : séance en cours (prises `TAKEN` / `FIRED` / `PENDING` avec horodatages), séance terminée avec ressenti, séance prévue : tout conservé, `sipRemindersEnabled` nul, séance active retrouvée ; chaîne v1 → v6 | passe |

« Composer » hors `PLANNED` : couvert par `FuelingDuringSessionTest` (dev : `RUNNING`, `PAUSED`, `DONE`, total inchangé après une prise `TAKEN`) ; `ABANDONED` exclu par construction (`EDITABLE_SESSION_STATUSES = {DRAFT, PLANNED}`, même garde dans `SessionDao.updateCalculation` / `deleteIfEditable`). L'accueil n'ouvre « Composer » que pour les séances `PLANNED` ; la carte « Séance en cours » ne le propose pas.

### 19.2 Non vérifié / à faire

- Essais sur appareil réel (protocole porteur du ticket 015 : dérive 6 h, mode avion, relais Forerunner 265S / Edge 1030, batterie ENF-8, redémarrage réel) : non exécutés ⇒ RAP-1 CA2, CA5, RAP-2 CA1, ENF-8 non cochés, risque R4 ouvert.
- Chemin `PendingIntent` → `NotificationActionReceiver` / `AlarmReceiver` (`goAsync` + `appScope`) non exécuté de bout en bout en test (logique vérifiée au niveau du contrôleur, câblage relu).
- Changement manuel d'heure / de fuseau pendant la séance (plan en heure murale) : limite connue, non testée.
- Mise à jour de l'appli **pendant** une séance démarrée avec une base v5 : `sipRemindersEnabled` nul ⇒ repli sur le profil courant (cas réservé aux versions de développement, aucune version publiée).

## 20. Historique et ressenti (016) — HIS-1 CA1 à CA3, HIS-2 CA1 et CA2, HIS-3 CA1 et CA2

QA du 29/11/2026, sur `feature/016-historique-ressenti` (18144a3).

Tests écrits par le développeur :
- `SessionHistoryTest` (`:data`) ;
- `HistoryModelTest`, `HistoryViewModelTest`, `HistoryScreensTest` et `HistoryCaptureTest` (`feature/history/`).

Tests ajoutés par la QA (`app/src/test/kotlin/app/fuel/feature/history/`) :
- `HistoryQaTest` : Room en mémoire et **vrai `LiveSessionController`**, avec un `AlarmManager` Robolectric et des horloges simulées ;
- `HistoryQaScreensTest` : écrans en mode sombre, cibles, contrastes, retour système dans un `NavHost`.

Les tests de ViewModel suivent la règle BUG-036 : `viewModels.track` et `stopAll()` avant `db.close()`.

Décision du porteur (29/11/2026) : l'appli prescrit, elle ne contrôle pas. Le réalisé vaut prises « Pris » déclarées + boisson **estimée** au rythme prévu, au prorata de la durée réelle et borné à 100 %. **Aucun cas de confirmation de boisson.**

### 20.1 Cas automatiques

| Id | Test | Cas | Statut |
|---|---|---|---|
| Q-HI01 | `HistoryQaTest` | séance déroulée par le contrôleur : gel « Pris », prise **mixte** (manger + boire, 30 g / 150 mL / 200 mg) « Pris », pause de 30 min, arrêt après 50 min de mouvement. Elle apparaît dans l'historique, `DONE`, avec 50 min de durée réelle, la 3ᵉ prise `MISSED` et aucun ressenti. Réalisé : 55 g / 150 mL / 200 mg + boisson estimée = piste × 50/120 (pause exclue) | passe |
| Q-HI02 | `HistoryQaTest` | **produits supprimés** après la séance (gel supprimé logiquement, boisson effacée ⇒ `productId` nul) : prévu, réalisé, boisson prévue et libellés inchangés (instantanés) | passe |
| Q-HI03 | `HistoryQaTest` | prises `MISSED` à l'arrêt. Prise mixte ⇒ « Pris » (glucides, eau et sodium comptés), puis « Pas pris » (`SKIPPED`, retirée), puis « Tout marquer « Pris » » ⇒ 3/3. Durée réelle = durée prévue ⇒ réalisé = prévu | passe |
| Q-HI04 | `HistoryQaTest` | séance sans boisson emportée (gels seuls) : eau et sodium « À la soif », aucune estimation, glucides 25 / 50 g | passe |
| Q-HI05 | `HistoryQaTest` | séance restaurée sur un autre appareil ⇒ « Interrompue » dans l'historique, corrigeable (« Tout marquer « Pris » ») | passe |
| Q-HI05 bis | `HistoryQaTest` (réactivé) | interrompue restaurée **2 jours plus tard** : la durée réelle vaut 2 880 min et la boisson est estimée à 100 % | **passe — BUG-038 corrigé (016)** : durée bornée à la durée prévue, pas de g/h |
| Q-HI06 | `HistoryQaTest` | séance prévue : présente dans l'historique (« Pas démarrée ») quand sa **fin prévue = maintenant**, absente 1 ms avant | passe |
| Q-HI07 | `HistoryQaTest` | « Pas démarrée » : aucun réalisé ; corrections refusées (prises restées `PENDING`). « Enregistrer comme faite » ⇒ `DONE`, 120 min, départ = prévu, prises `MISSED`, liste mise à jour. Ensuite mixte « Pris », puis tout « Pris » ⇒ 80 g. Un 2ᵉ enregistrement est refusé | passe |
| Q-HI08 | `HistoryQaTest` | filtre 7 jours (29/11, Paris) : séance à **minuit pile** le 23/11 incluse, à 23:59:59,999 le 22/11 exclue. Croisé sport × période : Vélo + 7 j ⇒ 1, Trail + 7 j ⇒ vide, Tout ⇒ 3 | passe |
| Q-HI09 | `HistoryQaTest` | **fuseau** du téléphone (Tokyo) : la semaine commence à minuit heure de Tokyo. Une séance dans la semaine à Paris mais pas à Tokyo est exclue | passe |
| Q-HI10 | `HistoryQaTest` | semaine à cheval sur un **changement d'heure** (29/03 et 25/10/2026) : début = minuit local (23:00Z ou 22:00Z selon la date) | passe |
| Q-HI11 | `HistoryQaTest` | séance **en cours** puis **en pause** : « Marquer pris », « Tout marquer « Pris » » et « Enregistrer comme faite » sont refusés (statuts `FIRED` / `PENDING`, `RUNNING` conservés). Après l'arrêt, la correction est acceptée | passe |
| Q-HI11 bis | `HistoryQaTest` (réactivé) | fiche ouverte quand la séance était « Pas démarrée », séance démarrée ensuite : la fiche affiche toujours « Pas démarrée » et **la suppression efface la séance en cours** | **passe — BUG-039 corrigé (016)** : fiche « en cours », suppression refusée en base |
| Q-HI12 | `HistoryQaTest` | suppression depuis la fiche : séance, prises et ressenti supprimés (0 ligne `feedback`), la liste ouverte se met à jour, l'autre séance reste | passe |
| Q-HI13 | `HistoryQaTest` | « Plus tard » : rien n'est enregistré (une note choisie mais pas enregistrée), séance `DONE`, liste « Ressenti à noter » | passe |
| Q-HI14 | `HistoryQaTest` | **process death** en fin de séance (énergie + symptôme saisis) : saisie restaurée, puis un appui (confort) + Enregistrer ⇒ ressenti complet en base | passe |
| Q-HI15 | `HistoryQaTest` | note collée de 2 000 caractères : coupée à 500, enregistrée | passe |
| Q-HI16 | `HistoryQaTest` | séance supprimée pendant la saisie du ressenti : « introuvable », Enregistrer sans effet, sans plantage | passe |
| Q-HI17 | `HistoryQaScreensTest` | **retour système** sur le formulaire de fin de séance (2 notes choisies) : retour à l'écran précédent, aucun ressenti enregistré, séance `DONE` | passe |
| Q-HI18 | `HistoryQaScreensTest` | **mode sombre**, fiche (ressenti, 3 prises, « Tout marquer », « Supprimer »), liste (avec « Pas démarrée ») et formulaire : **tous** les éléments touchables ont une zone de toucher ≥ 48 × 48 dp, et les notes ≥ 56 dp. Les puces et le bouton Retour font visuellement 37 à 40 dp ; leur zone de toucher atteint 48 dp grâce à M3 | passe |
| Q-HI19 | `HistoryQaScreensTest` | contrastes AA ≥ 4,5:1, en clair et en sombre : texte / carte, texte secondaire / carte et fond, statut « Pris », « Ressenti à noter », badge « Interrompue / Pas démarrée », « Supprimer », note choisie | passe |
| Q-HI20 | `HistoryQaScreensTest` | valeurs extrêmes : nom de séance de 284 caractères, note de 500 caractères, durée nulle (g/h absent), notes hors échelle (0 et 9) : rendu sans plantage, « Supprimer » ≥ 48 dp | passe |

Tests du développeur relancés, tous verts : formulaire en 2 appuis + Enregistrer (`HistoryScreensTest`, `HistoryViewModelTest`), filtres conservés à la mort du processus, pré-remplissage sans écrasement, confirmation de suppression (Annuler, puis Supprimer), « À la soif », estimation bornée.

### 20.2 Vérifications visuelles (captures `HistoryCaptureTest`, 360 dp, clair et sombre)

Fiche, liste et formulaire sont lisibles en sombre. Les valeurs sont toujours écrites à côté des barres, et les statuts des prises sont écrits (Pris / Non pris / Non confirmé).

Remarque hors ticket : en sombre, les puces sélectionnées (« Tous », « 30 jours », symptômes) sont **mauves** et « Plus tard » est **bleu clair**. Ce sont les couleurs par défaut du schéma Material 3, pas celles de la palette vert sapin, et le fond des sous-écrans est légèrement violacé. Le report de la palette dans le schéma M3 est prévu au ticket 024. Ce n'est pas un bug du 016.

### 20.3 Non vérifié / à faire

- HIS-2 CA2 (≤ 30 s chronométré) : test d'usage du porteur (procédure dans la fiche 016).
- Aucun essai sur émulateur ni sur appareil. Ne sont donc pas vérifiés : le parcours « Terminer » maintenu ⇒ formulaire réel, la vraie mort de processus (`adb shell am kill`) et le passage de minuit avec l'appli ouverte. Pour ce dernier cas, la période et « maintenant » ne sont recalculés qu'au changement de filtre ou au réabonnement, après plus de 5 s en arrière-plan : limite connue, mineure.
- `recordAsDone` ne vérifie pas en base que la fin prévue est passée. Ce n'est pas atteignable depuis l'interface : seules les séances passées sont listées.

## 21. Export, import et suppression totale (017) — HIS-5 CA1 et CA2, ENF-4, ENF-5, R10

QA du 30/11/2026, sur `feature/017-export-import` (c55f6bb).

Tests écrits par le développeur : `BackupFormatTest` et `DataBackupTest` (`:data`) ; `DataManagementTest`, `DataSettingsViewModelTest`, `DataSettingsScreenTest` et `DataSettingsCaptureTest` (`feature/settings/`).

Tests ajoutés par la QA :
- `data/src/test/kotlin/app/fuel/data/backup/BackupQaTest.kt` : Room en mémoire, plusieurs « appareils ». Chaque refus compare **base, profil et coffre** avant et après ;
- `app/src/test/kotlin/app/fuel/feature/settings/DataSettingsQaTest.kt` : de bout en bout, avec le vrai `DataSettingsViewModel`, le vrai `AppDataManagement`, le vrai `LiveSessionController` (effets Android réels : alarmes et notifications Robolectric) et de vrais fichiers `file://` lus et écrits par `ContentResolverFiles` ;
- `app/src/test/kotlin/app/fuel/feature/settings/DataSettingsScreenQaTest.kt` : écran et dialogues en mode sombre.

Les tests de ViewModel suivent la règle BUG-036 : `viewModels.track` et `stopAll()` avant `db.close()`.

### 21.1 Cas automatiques

| Id | Test | Cas | Statut |
|---|---|---|---|
| Q-EX01 | `BackupQaTest` | **aller-retour sur une base riche**. Contenu : 4 génériques (dont un dans un modèle) ; 12 produits (icônes et accents variés, un renommé et modifié, deux supprimés logiquement dont un encore référencé par un modèle, un nom de plus de 300 caractères avec guillemets, antislash, emoji, `</script>` et retour à la ligne) ; 3 modèles (dont un vide) ; 60 séances terminées, interrompues, prévues et brouillons, dont 1 sur 3 venue d'Intervals.icu, à 41,5 °C et −8 °C ; éléments avec et sans produit ; prises mixtes `TAKEN` / `SKIPPED` / `MISSED` ; ressentis avec symptômes et note exotique. Export, import sur l'appareil B, export, import sur C : **tables identiques, identifiants compris**, 2ᵉ export identique au 1ᵉʳ octet pour octet, profil identique (hors avertissement et identifiant d'athlète) | passe |
| Q-EX02 | `BackupQaTest` | séance **en pause** dans le fichier : importée `ABANDONED`, `endedAt` = début de la pause, `pausedAt` nul ; prises `FIRED` et `PENDING` ⇒ `MISSED`, `TAKEN` gardée ; aucune séance active après l'import ; tout le reste identique | passe |
| Q-EX03 | `BackupQaTest` | **recherche brute** dans le texte du fichier : ni la clé API, ni un fragment de la clé, ni l'identifiant d'athlète (ni ses chiffres), ni « athlete », ni « disclaimer ». Les identifiants d'événements Intervals.icu (non secrets) restent | passe |
| Q-EX04 | `BackupQaTest` | fichier **tronqué** en 41 points (de 1 caractère au dernier `}` retiré) : tous `INVALID`, base, profil et coffre inchangés | passe |
| Q-EX05 | `BackupQaTest` | **mauvais formats** : vide, espaces, `null`, `[]`, chaîne, HTML, en-tête seul, `formatVersion` en texte, autre `format`, `formatVersion` 0, `schemaVersion` −1 : `INVALID`, rien ne change | passe |
| Q-EX06 | `BackupQaTest` | **version future** (format 2, schéma 99) : `FUTURE_VERSION`, rien ne change | passe |
| Q-EX07 | `BackupQaTest` | **version passée** du schéma (5) avec le même format : acceptée, aller-retour identique | passe |
| Q-EX08 | `BackupQaTest` | **identifiants dupliqués**, ligne de modèle → produit inexistant, élément de séance → produit inexistant, prise → élément inexistant, identifiant 0 : `INVALID`, rien ne change | passe |
| Q-EX09 | `BackupQaTest` | `NaN`, `Infinity`, `1e400`, `"NaN"` en texte : `INVALID`, rien ne change | passe |
| Q-EX10 | `BackupQaTest` | **nombres négatifs** : glucides d'un produit ou d'une prise, durée de séance, quantité emportée, poids du profil | **échoue — BUG-040** : les 5 fichiers sont acceptés et l'import écrit les valeurs en base (test cible `@Ignore`, test de reproduction actif) |
| Q-EX11 | `BackupQaTest` | fichier valide gonflé à environ 5 Mo (champ inconnu) : accepté, aller-retour identique | passe |
| Q-EX12 | `DataSettingsQaTest` | **vrai fichier** : export par le ViewModel puis import, base identique (un ajout local fait entre-temps disparaît : c'est un remplacement) ; texte sans clé ni identifiant d'athlète ; ré-export sur un document plus long : il est tronqué (`"wt"`), sans reste de l'ancien contenu | passe |
| Q-EX13 | `DataSettingsQaTest` | vrais fichiers abîmés (tiers d'un export, texte, vide, octets d'une archive zip, version 7) : message `INVALID` ou `FUTURE_VERSION`, aucune confirmation, « Remplacer » sans effet, base, profil et coffre inchangés | passe |
| Q-EX14 | `DataSettingsQaTest` | fichier de **20 Mo + 1 octet** : `TOO_LARGE`, rien ne change ; fichier absent : `IO` ; fichier valide d'exactement 20 Mo : accepté | passe |
| Q-EX15 | `DataSettingsQaTest` | fichier valide précédé d'un **BOM UTF-8** | **échoue — BUG-041** : refusé comme « abîmé » (constante `BOM` vide) |
| Q-EX16 | `DataSettingsQaTest` | **import pendant une séance en cours** (vrai contrôleur) : la confirmation s'affiche, puis « Remplacer » ⇒ `SESSION_IN_PROGRESS`, base identique, séance `RUNNING`, même nombre d'alarmes | passe |
| Q-EX17 | `DataSettingsQaTest` | export pendant une séance en cours, arrêt, puis import : la séance revient `ABANDONED`, aucune séance active, **aucune alarme** programmée, contrôleur sans séance | passe |
| Q-EX18 | `DataSettingsQaTest` | **suppression totale**, avec une séance en cours et une notification « Prise » réellement affichée. Annuler à l'étape 1, puis à l'étape 2 ⇒ rien n'est effacé, l'appli reste prête. Puis Continuer › Tout supprimer ⇒ base vide sauf les 4 génériques, profil = `UserProfile()` donc `AppGate.ONBOARDING`, coffre vide, **aucune alarme ni notification**, contrôleur sans séance | passe |
| Q-EX19 | `DataSettingsScreenQaTest` | **mode sombre** : Exporter, Importer, Supprimer, « Annuler » du dialogue d'import, « Annuler » de l'étape 1, « Tout supprimer » et « Annuler » de l'étape 2 font au moins 48 × 48 dp ; chaque annulation appelle la bonne action | passe |
| Q-EX20 | `DataSettingsScreenQaTest` | les 5 raisons de refus (`BackupError`, liste exhaustive vérifiée) et les 3 échecs (import, suppression, export) sont écrits en toutes lettres | passe |

Tests du développeur relancés, tous verts (dont `DataManagementTest` : la suppression annule alarmes, service et marqueur).

### 21.2 Vérifications visuelles (captures `DataSettingsCaptureTest`, générées hors dépôt)

En sombre, l'écran, la confirmation d'import, le fichier invalide et la dernière confirmation de suppression sont lisibles, dans la palette vert sapin. Le refus est écrit en rose dans un encadré (la couleur double le texte), « Tout supprimer » en rouge clair. Les dialogues apparaissent en haut de l'écran : c'est le rendu Robolectric, signalé par le développeur.

### 21.3 Remarques

- Une colonne JSON écrite avec un nombre non canonique (`2.50`) revient `2.5`. L'identité « octet pour octet » ne vaut donc que pour le JSON écrit par `PersistenceJson`, qui est toujours canonique. Sans conséquence.
- La suppression totale ne remet pas à zéro la préférence « permission de localisation déjà demandée » (`WeatherSection`). Ce n'est pas une donnée personnelle.
- L'alarme de test « dans 1 min » (Rappels & batterie) n'est pas annulée par la suppression. Elle ne porte aucune donnée.

### 21.4 Non vérifié / à faire

- Aucun essai sur émulateur ni sur appareil. Ne sont donc pas vérifiés : le vrai sélecteur système (Drive, Téléchargements), le passage entre deux émulateurs, le retrait effectif de la notification « Séance en cours » par l'arrêt du service de premier plan (Robolectric ne montre que `stopService` et l'annulation des notifications), et le retour visuel à l'onboarding dans `MainScaffold`.
- Mort du processus entre la lecture du fichier et la confirmation (fichier à rechoisir : limite annoncée).
- Échec de l'écriture du profil après la transaction (limite annoncée, non provoquée).

## 22. Séance en cours : carte « À prendre » et compte à rebours négatif (037) — CA1 à CA6

Revue et QA du 30/11/2026 (une seule passe), sur `feature/037-carte-a-prendre` (4771062).

Tests écrits par le développeur : `LiveSessionModelTest`, `LiveSessionScreenTest`, `LiveSessionViewModelTest` (Room en mémoire, règle BUG-036), `LiveDueCardCaptureTest` (`FUEL_CAPTURES_DIR`).

Tests ajoutés par la QA : 5 cas à la fin de `LiveSessionModelTest` et `app/src/test/kotlin/app/fuel/feature/live/LiveDueCardScreenTest.kt` (écran de 360 dp).

### 22.1 Cas automatiques

| Id | Test | Cas | Statut |
|---|---|---|---|
| Q-AP01 | `LiveSessionModelTest` | format : −0:00, −0:45, −2:10, −59:59, −1:02:03 ; valeur négative ⇒ −0:00 | passe |
| Q-AP02 | `LiveSessionModelTest` | écart depuis l'heure prévue, figé en pause, repris à la même valeur après la pause | passe |
| Q-AP03 | `LiveSessionModelTest` | états : `FIRED` ⇒ `DUE` ; `TAKEN` ou `SKIPPED` ⇒ `UPCOMING` ; Annuler ⇒ `DUE` ; pause ⇒ `DUE` ou `SUSPENDED` ; plus de prise ⇒ `NONE` | passe |
| Q-AP04 | `LiveSessionModelTest` | plusieurs `FIRED` : la plus ancienne est montrée, `MISSED` exclue du compte | passe |
| Q-AP05 | `LiveSessionModelTest` (QA) | prise notifiée juste avant une pause, ou avant l'heure prévue : `DUE`, « −0:00 » figé | passe |
| Q-AP06 | `LiveSessionModelTest` (QA) | prise `PENDING` échue sans notification : `DUE` à l'heure pile, non comptée « en attente » ; en pause, `DUE` si la pause commence après l'heure, `SUSPENDED` si elle commence avant | passe |
| Q-AP07 | `LiveSessionModelTest` (QA) | deux prises en attente : Pris sur la plus ancienne ⇒ la suivante s'affiche en « À prendre » à −1:00, sans « +N » ; Sauté ⇒ attente de la 3ᵉ ; Annuler ⇒ la plus ancienne revient avec « +1 » | passe |
| Q-AP08 | `LiveSessionModelTest` (QA) | retard > 1 h avec une pause terminée : −1:05:00 ; −10:00:00 | passe |
| Q-AP09 | `LiveSessionModelTest` (QA) | horloge murale antérieure au départ : −0:00 ; pas de séance ⇒ `NONE` | passe |
| Q-AP10 | `LiveSessionScreenTest` | carte « À prendre » : étiquette, −13:40, produit et icône, « +1 en attente », Pris ≥ 88 dp ; carte d'attente sans « À prendre » ; en pause : −10:00 figé et « Rappels suspendus » | passe |
| Q-AP11 | `LiveDueCardScreenTest` (QA) | à 360 dp, « −1:05:00 » tient sur une seule ligne (vérifié aussi avec la police à 130 %, essai non conservé) | passe |
| Q-AP12 | `LiveDueCardScreenTest` (QA) | à l'écran, Pris sur la plus ancienne de deux prises ⇒ la suivante, sans pastille ; puis Sauté ⇒ « Prochaine prise dans » | passe |
| Q-AP13 | `LiveDueCardScreenTest` (QA) | pause avec une prise à prendre : Pris et Sauté désactivés (comportement du 015, voir la remarque 1 du ticket) | passe |
| Q-AP14 | `LiveDueCardScreenTest` (QA) | libellé de 67 caractères et 12 prises en attente : « À prendre » sur une ligne, « +11 en attente », −27:00 | passe |
| Q-AP15 | `LiveSessionViewModelTest` | Room : Pris ⇒ `UPCOMING`, Annuler ⇒ `DUE`, Sauté ⇒ `UPCOMING` | passe |

### 22.2 Vérifications visuelles (captures `LiveDueCardCaptureTest`, 360 dp, hors dépôt)

Captures `037-attente.png`, `037-a-prendre.png` et `037-en-attente.png` : fond noir, carte ambre lisible. La bordure claire, « À prendre », le signe « − » et la pastille « +2 en attente » sont nets. Les deux états se ressemblent (même fond) : voir la remarque 2 du ticket.

### 22.3 Non vérifié / à faire

- Aucun essai sur appareil ni sur la montre. Pris et Sauté depuis la notification ou la montre (CA3) ne sont vérifiés que par le chemin commun : le statut écrit en base.
- Tick réel à la seconde et consommation de batterie sur appareil (le ticket n'ajoute aucun minuteur).
- Lecture en plein soleil.
---

## 23. Accueil sans accès rapides, « + » contextuel (038) — CA1 à CA5

Revue et QA du 30/11/2026 (une seule passe), tête de `feature/038-accueil-sans-acces-rapides`. Tests du développeur : `HomeAddButtonVisibilityTest` (6), captures `HomeAddButtonVisibilityCaptureTest` ; tests 031 / 033 / 015 mis à jour sur un accueil long (`LONG_HOME_PLANNED`, `HomeTestFixtures.kt`).

### 22.1 Cas automatiques

| Id | Test | Cas |
|---|---|---|
| QA-AR00 | `HomeAddButtonVisibilityTest` (dev) | règle `isAddButtonShown` (null / vrai ⇒ masqué, faux ⇒ affiché) ; bornes rognées (1 px ⇒ visible, vide ⇒ hors zone) ; plus de « Accès rapides », « Mes produits », « Mon historique » ni phrase d'aide ; « Nouvelle séance » ≥ 56 dp, pleine largeur aux marges près, cliquable ; accueil court ⇒ pas de « + » ; accueil long ⇒ « + » masqué puis revenu ; marge basse 16 dp |
| QA-AR01 | `HomeAddButtonVisibilityQaTest` | accueil vide (aucune séance, pas d'Intervals) : « Nouvelle séance » affiché, pas de « + », pas de section « Séances prévues » |
| QA-AR02 | `HomeAddButtonVisibilityQaTest` | séance en cours sur un accueil court : carte affichée en tête, pas de « + » |
| QA-AR03 | `HomeAddButtonVisibilityQaTest` | séance en cours sur un accueil long : carte avant « Séances prévues », « + » affiché, masqué en bas |
| QA-AR04 | `HomeAddButtonVisibilityQaTest` | `NavHost` : défilé en bas ⇒ autre écran ⇒ retour : défilement restauré, « Nouvelle séance » visible, « + » masqué ; il revient en remontant |
| QA-AR05 | `HomeAddButtonVisibilityQaTest` | `NavHost` : aller-retour depuis le haut ⇒ « + » de nouveau affiché |
| QA-AR06 | `HomeAddButtonVisibilityQaTest` | rotation (`StateRestorationTester`) en bas de l'accueil : « + » reste masqué |
| QA-AR07 | `HomeAddButtonVisibilityQaTest` | menu « + » ouvert puis défilement jusqu'à « Nouvelle séance » : « + » et menu disparaissent ; en remontant, « + » revient, menu fermé |
| QA-AR08 | `HomeAddButtonVisibilityQaTest` | rafraîchissement Intervals en cours (indicateur tiré) : la règle de visibilité s'applique toujours |
| QA-AR09 | `HomeAddButtonVisibilityQaTest` | Intervals sans séance sur un accueil long : l'encart vide n'a plus de lien « Nouvelle séance » (décision du porteur du 30/11), seul le bouton de fin d'accueil existe ; « + » affiché en haut, masqué en bas |

### 22.2 Vérifications visuelles

- Captures `038-accueil-haut-avec-plus.png` / `038-accueil-bas-sans-plus.png` régénérées (411 dp, hors dépôt) et relues : « + » en bas à droite en haut d'accueil ; en bas, « Nouvelle séance » vert sapin pleine largeur, 16 dp dessous, pas de « + ».

### 22.3 Non vérifié / à faire

- Appareil réel (S25) : fluidité du fondu 150 ms au défilement rapide, police système agrandie, geste de tirer pour rafraîchir. Robolectric ne rend pas l'animation.
- Mode sombre des captures 038 (non demandé par le CA5).

> Mise à jour du ticket 062 (01/12/2026) : tests **retirés**, fonction remplacée par décision du porteur (Q10 du 024, ADR 009 J4). Le bouton « Nouvelle séance » de fin d'accueil et le « + » contextuel (033, 038) n'existent plus : « Nouvelle séance » s'ouvre par le « + » de la barre flottante, visible sur les 4 écrans racines. Retirés : `HomeAddButtonTest`, `HomeAddButtonVisibilityTest`, `HomeAddButtonVisibilityQaTest` (QA-AR00 à QA-AR09), `HomeAddMenuCaptureTest`, `HomeAddButtonVisibilityCaptureTest`, et l'audit du menu « Ajouter » (`AccessibilityAuditExtraScreensTest`). Le « + » est couvert par `FuelAppTest`, `TabStackQaTest`, `NavigationShellTest` et `HomeLiveCardQaTest` ; il est audité avec les écrans racines (`AccessibilityAuditTest`). De même, la confirmation BUG-029 au changement d'onglet depuis un sous-écran (Q-TE8, Q-AC6 ci-dessous) est **retirée** : la barre n'existe plus sur les sous-écrans, la confirmation est inatteignable ; les scénarios sont réécrits (retour, puis changement d'onglet depuis la racine) dans `TabStackQaTest`, `ProductDuplicateNavigationTest`, `HomeRecordNavQaTest` et `FuelAppTest`.

## 24. Météo sur la fenêtre départ → fin (BUG-033) — CA1 à CA4

Revue + QA du 30/11/2026, sur `fix/BUG-033-meteo-depart` (1129217), en une seule passe.

Tests écrits par le développeur : `WeatherWindowTest` (6) et `StartTimeDefaultTest` (3) (`:network`), `HydrationCalculatorTest` (+1, `:engine`), `WeatherWindowFetchTest` (8) et `WeatherWindowCaptureTest` (`:app`). Mis à jour : `IntervalsClientQaTest` (date seule ⇒ 09:00).

Tests ajoutés par la QA :
- `network/src/test/kotlin/app/fuel/network/weather/WeatherWindowQaTest.kt` (6 cas, 1 `@Ignore`) ;
- `network/src/test/kotlin/app/fuel/network/intervals/StartTimeDefaultQaTest.kt` (3 cas) ;
- `app/src/test/kotlin/app/fuel/feature/session/WeatherWindowQaTest.kt` (8 cas, 4 `@Ignore`, Robolectric, règle BUG-036).

### 24.1 Cas automatiques

| Id | Cas | Attendu | Statut |
|---|---|---|---|
| Q-MW01 | séance de 6 h à cheval sur minuit (21:00 → 03:00) : poids 30 / 60 … / 30 min sur deux jours | moyenne 16 °C, min 13, pic 19 ; requête 20:00 UTC + 6 h ; affichage « 21:00 à 03:00 » | passe |
| Q-MW02 | changement d'heure du 29/03/2026 (Paris), 01:00 + 3 h réelles | fenêtre en temps réel (UTC), affichage « 01:00 à 05:00 », moyenne 6,5 °C | passe |
| Q-MW03 | départ à la demi-heure (10:30 → 11:30) ; 10:00 → 11:00 | un seul créneau (11 h) ; deux créneaux à 30 min | passe |
| Q-MW04 | couverture exactement 50 % / 50 % − 1 min | accepté / `NoData` | passe |
| Q-MW05 | départ dans 15 j 23 h : 6 h de séance (fin hors horizon) ; 1 h de séance | 6 h : `TOO_FAR` sans requête (BUG-047) ; 1 h : `forecast_hours` plafonné à 384 (pas de 400), prévision | passe |
| Q-MW06 | même cas : requête dont l'échec est connu d'avance | aucune position ni requête (CA4) | passe (BUG-047 corrigé) |
| Q-MW07 | Intervals `00:30`, `00:30:00.000Z`, `00:01`, `00:00:30` | heure réelle gardée, pas de message « par défaut » ; formulaire « 00:30 » = 23:30 UTC la veille | passe |
| Q-MW08 | Intervals `T00:00`, `T00:00:00`, `T00:00:00.000` ; date seule avec espaces | minuit gardé (00:00, pas de défaut, décision du porteur 30/11) ; date seule ⇒ 09:00, `startTimeDefaulted` | passe |
| Q-MW09 | durée changée pendant une **relance automatique** | réponse ignorée (BUG-020), nouvelle requête 4 h appliquée, « … à 14:00 » | passe |
| Q-MW10 | durée changée pendant la **1re** récupération | relance pour la nouvelle fenêtre (CA3) | passe (BUG-045 corrigé ; assertion « réponse ignorée » vérifiée avant la relance) |
| Q-MW11 | hors ligne, départ changé puis 2 saisies sans lien avec la fenêtre | une seule relance | passe (BUG-045 corrigé) |
| Q-MW12 | départ changé puis « Calculer » avant 1,5 s | formulaire et résultat cohérents | passe (BUG-046 corrigé) |
| Q-MW13 | séance enregistrée avec prévision, départ seul décalé puis « Calculer » | prévision du nouveau créneau récupérée avant le calcul ; même prévision ⇒ `START_ONLY`, autre prévision ⇒ `TARGETS` ; hors ligne ⇒ pas de pic (décision du porteur 30/11) | passe |

Suite complète `spotlessCheck lint test assembleDebug` : verte (1 144 tests, 33 ignorés dont les 5 ci-dessus).
Correction des retours (développeur, 30/11/2026) : BUG-044 à BUG-047 corrigés, les 5 tests réactivés. Tests ajoutés : `SessionEditingTest` (+2 : fenêtre reconstruite et départ seul décalé, message « durée modifiée »). Q-MW05 et Q-MW10 adaptés au comportement corrigé (voir fiche BUG-033).
Décisions du porteur (30/11/2026) appliquées : départ décalé ⇒ nouvelle prévision puis calcul (Q-MW13 réécrit, + `moved start without a new forecast drops the hottest hour`), minuit gardé (Q-MW08 réécrit), fenêtre validée.

### 24.2 Revue (points vérifiés sans défaut)

- Fenêtre pondérée : créneaux Open-Meteo en UTC (`timezone=GMT`, `unixtime`) ⇒ pas de piège de fuseau ni de changement d'heure ; demi-heures et fuseaux à :30 couverts par le poids (chevauchement d'une heure centrée).
- Rétrocompatibilité : `peak…` facultatifs (`null` par défaut) dans `SessionRequest` et `HydrationInput` ; les entrées enregistrées avant BUG-033 se relisent (`ignoreUnknownKeys`, valeurs par défaut) et donnent le même résultat. Export 017 : aucun changement de format ; `inputsJson` contient simplement deux clés de plus.
- Permissions : la relance n'ouvre jamais de boîte de dialogue (`hasPermission()` seulement) ; toujours la seule position approximative.

### 24.3 Non vérifié / à faire

- Aucun essai sur appareil (S25) : affichage réel de « Météo prévue de … à … », message sous l'heure Intervals, relance après 1,5 s.
- Choix CA2 (moyenne pondérée + pic pour l'avertissement chaleur) : validé par le porteur le 30/11/2026.

## 25. Liste Intervals.icu de Nouvelle séance présentée comme l'accueil (036) — CA1 à CA4

Revue + QA du 30/11/2026, sur `feature/036-liste-intervals-nouvelle-seance` (c69c1ff, develop intégré), en une seule passe.

Tests écrits par le développeur : `IntervalsPickTest` (11, réécrit) et `IntervalsPickCaptureTest` (captures `036-*.png`, non versionnées). Non-régression de l'accueil : `HomeUpcomingScreenTest`, `UpcomingQaTest`.

Tests ajoutés par la QA : `app/src/test/kotlin/app/fuel/feature/session/IntervalsPickQaTest.kt` (5 cas, Robolectric, source factice).

### 25.1 Cas automatiques

| Id | Cas | Attendu | Statut |
|---|---|---|---|
| Q-IL01 | séance Intervals enregistrée puis supprimée de l'appli, puis rechoisie dans la liste | plus de pastille « Enregistrée » (ex-« Déjà enregistrée », ticket 045) ; appui ⇒ formulaire pré-rempli (origine Intervals), aucune séance ouverte ni créée | passe |
| Q-IL02 | séance enregistrée pendant que la liste est affichée | pastille « Enregistrée » affichée sans rouvrir la liste, `savedSessionId` = id enregistré | passe |
| Q-IL03 | événement sans heure (09:00 par défaut, BUG-033 R3) à côté d'une séance avec heure réelle | « (heure par défaut) » dans la description de la seule vignette concernée ; formulaire 27/11 à 09:00 | passe |
| Q-IL04 | rotation (recréation de l'écran) liste ouverte | liste toujours ouverte, vignettes affichées, aucune nouvelle requête | passe |
| Q-IL05 | hors ligne avec cache, puis retour en ligne + « Réessayer » | bandeau « Hors ligne — … dernière mise à jour », vignettes gardées ; puis bandeau retiré et liste remplacée | passe |

Couverts par le développeur (`IntervalsPickTest`) : pré-remplissage, cache partagé (pas de requête en moins d'1 min, « Réessayer » forcé), regroupement par jour, cibles ≥ 48 dp, séance enregistrée ouverte sans doublon (liste gardée pour le retour), chargement, hors ligne sans cache, clé refusée, liste vide, déconnexion.

Suite complète `spotlessCheck lint test assembleDebug` : verte.

### 25.2 Revue (points vérifiés sans défaut)

- Composants de l'accueil extraits sans copie (`UpcomingStates`, `UpcomingDays`, `ConnectRow`) ; calcul `UpcomingWorkoutsRepository.ui` commun à l'accueil et à Nouvelle séance.
- Concurrence : une seule requête à la fois (`Mutex.tryLock`) ; clé changée ou déconnexion ⇒ cache vidé.
- Séance enregistrée ⇒ même route que l'accueil, retour vers la liste.

Défauts mineurs relevés (détail dans la fiche 036) : 7 chaînes du 018 orphelines à supprimer, « Appuyer pour calculer. » trompeur ici, pas d'indicateur d'actualisation avec cache, message 429 moins précis qu'au 018.

### 25.3 Non vérifié / à faire

- Aucun essai sur appareil (S25) : parcours Nouvelle séance › liste › séance enregistrée › retour, mode avion.
## 26. Ressenti en 3 questions avec émoticônes (034) — CA1 à CA8

Revue de code et QA du 30/11/2026, en une seule passe, sur `feature/034-ressenti-effort-forme` (d1be6ec, `develop` intégré).

Tests écrits par le développeur :
- `FeedbackMigrationTest` (`:data`) ;
- `BackupFormatTest` (+3) ;
- `FeedbackScalesTest`, `HistoryModelTest`, `HistoryScreensTest` et `HistoryViewModelTest`, mis à jour ;
- `HistoryQaScreensTest`, `HistoryQaTest`, `BackupQaTest` et `DataBackupTest`, adaptés au nouveau modèle.

Tests ajoutés par la QA :
- `data/src/test/kotlin/app/fuel/data/db/FeedbackMigrationQaTest.kt` (1 cas, migration Robolectric) ;
- `data/src/test/kotlin/app/fuel/data/backup/FeedbackBackupQaTest.kt` (4 cas, Room en mémoire) ;
- `data/src/test/resources/backup/export-format1-ticket017.json` : **vrai** export au format 1. Il est produit par le code de `develop` avant 034 (`BackupCodec.encode` du ticket 017), sur 6 séances et 5 ressentis variés (tous les symptômes, une note de 500 caractères accentués, des guillemets, une note vide) ;
- `app/src/test/kotlin/app/fuel/feature/history/FeedbackScalesQaTest.kt` (4 cas : vrai `FeedbackRoute`, ViewModel et Room) ;
- `app/src/test/kotlin/app/fuel/feature/history/FeedbackLabelsWrapQaTest.kt` (3 cas en rendu natif, réactivés après correction de BUG-050).

### 26.1 Cas automatiques

| Id | Cas | Attendu | Statut |
|---|---|---|---|
| Q-RS01 | base v6 réaliste : 28 séances, les 25 combinaisons énergie × confort, tous les symptômes, une note de 500 caractères avec `'` et `"`, une note vide, une note nulle, 3 séances sans ressenti, un article et une prise | migration v6 → v7 sans perte : `form` = énergie, `digestiveComfortLegacy` = confort, `effort` et `digestion` nuls, symptômes, notes et dates identiques, autres tables intactes | passe |
| Q-RS02 | même base, suppression d'une séance après migration | ressenti, articles et prises supprimés en cascade (clé étrangère recréée) | passe |
| Q-RS03 | import du vrai export format 1 (017) | accepté : énergie → forme, confort → ancienne échelle, effort et digestion vides, symptômes et notes conservés | passe |
| Q-RS04 | format 1 importé puis réexporté (format 2, schéma 7) puis réimporté sur un autre appareil | ressentis identiques | passe |
| Q-RS05 | ancien ressenti modifié (effort, forme, digestion), exporté puis importé | `effort` et `digestion` dans le fichier, ancienne valeur effacée, identique après import | passe |
| Q-RS06 | format 1 : énergie 9, confort 0, énergie `"trois"` ; `formatVersion` 3 | refus « fichier invalide » ; version future signalée comme telle | passe |
| Q-RS07 | 3 réponses puis « Enregistrer » (4 appuis) sur le vrai écran | ressenti enregistré (effort 5, forme 1, digestion 2, date = maintenant), sortie de l'écran | passe |
| Q-RS08 | une réponse puis « Plus tard » (cible ≥ 48 dp) | sortie, rien n'est enregistré, séance toujours terminée | passe |
| Q-RS09 | ancien ressenti (forme 4, confort 2) : effort choisi, mort du processus, puis digestion et « Enregistrer » | forme pré-remplie, ancienne échelle et saisie restaurées, ancienne valeur gardée en base avant l'enregistrement, ligne « Ancienne échelle » masquée dès la réponse, puis ancienne valeur effacée et date de création conservée | passe |
| Q-RS10 | police à 200 % : 14 tuiles, puis 3 réponses et « Enregistrer » | tuiles ≥ 56 × 48 dp, « Enregistrer » atteignable | passe |
| Q-RS11 | libellés des tuiles à 360 dp, police à 100 % (rendu natif) | aucun mot coupé | passe |
| Q-RS12 | même cas à 130 % et à 200 % | aucun mot coupé | passe (BUG-050 corrigé) |

Suite complète `spotlessCheck lint test assembleDebug` : **verte**. 1 215 tests, 36 ignorés : captures sans `FUEL_CAPTURES_DIR`, `@Ignore` antérieurs et les 2 de BUG-050.

### 26.2 Revue (points vérifiés sans défaut)

- **Migration v6 → v7** (`FeedbackScalesMigration`) : migration automatique avec deux `@RenameColumn`. Le schéma 7 exporté recrée `feedback` avec des colonnes nullables, en gardant la clé étrangère `ON DELETE CASCADE`. `isWithinScales` est une propriété sans champ : ce n'est pas une colonne. La correspondance est conforme à la décision du PO (§ 4 de la fiche).
- **Export/import** : `BACKUP_FORMAT_VERSION` = 2. Le format 1 est converti sur l'arbre JSON avant lecture (`BackupFormat.kt:461`), puis soumis aux mêmes bornes (`isWithinScales`, ligne 453). Un fichier refusé laisse la base intacte (transaction 017).
- **ViewModel** :
  - les 4 champs de réponse, dont `legacyDigestiveComfort`, sont sauvegardés dans `SavedStateHandle` ;
  - le pré-remplissage n'écrase jamais une saisie ;
  - `hasUnsavedChanges` reste juste pour un ancien ressenti.
- **Formulaire** :
  - aucune présélection ; « Enregistrer » s'active quand les 3 réponses sont données ;
  - cibles de 56 dp et plus ; libellés `contentDescription` « Effort : Difficile » ;
  - la couleur ne porte jamais seule l'information : libellé toujours écrit, réponse choisie en gras et sur un fond plein.
- **Émoticônes** :
  - 14 vecteurs au trait, d'une seule couleur, tête en « galet » ; ni visage jaune, ni rouge, ni visage triste pour l'effort ; pas de reprise identifiable d'une montre ;
  - lisibles à 32 dp en clair et en sombre (captures QA) ;
  - contrastes `primary`/`surface` et `onPrimary`/`primary` ≥ 4,5 déjà vérifiés par `HistoryQaScreensTest`.
- **Historique** : la liste et la fiche n'affichent plus de note chiffrée. Un ancien ressenti affiche « Non noté », « Normale » et « Bon (ancienne échelle) ».
- **Mentions** : aucune mention d'IA dans le diff ni dans les messages de commit.

Remarques sans fiche de bug (à trancher par le porteur ou le designer) :
- **Pictogramme « Rien à signaler »** (`ic_feeling_digestion_1.xml`) : remarque **périmée**. Le ticket 042 a supprimé les pictogrammes d'estomac : la digestion reprend désormais les visages de la forme (voir § 27).
- **Contrôles d'import assouplis** :
  - un fichier au format 1 sans `energy` (ou avec `energy: null`) est maintenant accepté (forme vide), alors qu'il était refusé avant ;
  - au format 2, un ressenti dont les 4 notes sont nulles est accepté. La séance n'est alors plus « Ressenti à noter » et affiche 3 « Non noté ».

  Seul un fichier modifié à la main produit ces cas. Le risque est faible.
- **Tutoiement dans le formulaire** (« Réponds aux 3 questions… », `strings_history.xml:108`) alors que le reste de l'appli vouvoie : déjà signalé par le développeur.

### 26.3 Non vérifié / à faire

- Aucun essai sur appareil (S25) : temps de saisie réel sous 30 s, lecture en plein soleil, police système réelle.
- CA8 : les captures `docs/captures/034-*.png` (clair et sombre) restent à valider par le porteur. La QA les a régénérées et relues, sans défaut visuel à 100 %.
- Choix du PO et du porteur (5 niveaux d'effort, repères du test de la parole) : ce sont des choix métier, ils ne sont pas vérifiés par la QA.
## 27. Accueil : lancer une séance prévue depuis sa carte (040) — CA1 à CA6

Revue + QA du 30/11/2026 sur `feature/040-lancer-seance-depuis-accueil` (15f4ec8), puis section mise à jour le 30/11 après deux décisions du porteur : ▶ seulement si plan **et** horaires enregistrés (plus de génération automatique) ; ▶ ouvre l'écran Séance en cours en mode « prête », où « Démarrer » lance la séance. Les cas Q-ST03 et Q-ST04 de la première passe (génération automatique) n'ont plus d'objet ; Q-ST02 (course de la génération, BUG-052) est remplacé par Q-ST02b.

Tests :
- `PlannedSessionStartTest` (6, JVM) : condition d'affichage de ▶.
- `HomeStartButtonTest` (8, Compose) : ▶ visible ou masqué selon plan, horaires, « à recalculer », jour, statut ; durée insécable ; origine Intervals.icu.
- `PlannedSessionStartQaTest` (9, Room + vrais `HomeViewModel` et `LiveSessionController`, règle BUG-036 ; reprend les cas QA de `PlannedSessionStarterQaTest`, supprimé avec `PlannedSessionStarterTest`).
- `LiveReadyScreenTest` (4, Compose) : écran en mode prêt.
- `HomeStartFlowQaTest` (4, appli réelle `MainScaffold`, Robolectric).
- `LiveReadyQaTest` (4, appli réelle `MainScaffold`, Robolectric ; QA de la version révisée) : rotation et mort du processus en mode prêt, aucun rappel ni notification ni service avant « Démarrer », horaires modifiés entre l'accueil et « Démarrer ».
- `SessionUpdateTest` › `intake times are not replaced once the session is running or done` (data).
- `HomeStartCaptureTest` (captures).

### 27.1 Cas automatiques

| Id | Cas | Attendu | Statut |
|---|---|---|---|
| Q-ST01 | double appui successif sur « Démarrer » (contrôleur) | `Started` deux fois, une seule séance active, prises inchangées (mêmes id) | passe |
| Q-ST02b | écran Horaires ouvert, échéancier modifié, séance démarrée puis « Enregistrer » (BUG-052) | enregistrement refusé (« échec d'écriture »), prises de la séance en cours inchangées | passe |
| Q-ST03b | plan modifié (Ravito ⇒ prises effacées) après des horaires enregistrés | carte « à recalculer », pas de ▶ | passe |
| Q-ST04b | plan fait seulement de boissons, rythme enregistré par l'écran Horaires | ▶ affiché, pas « à recalculer », démarrage | passe |
| Q-ST05 | séance du jour à 09:00, il est 18:00 (heure dépassée) | ▶ affiché (décision du porteur), démarrage, `startedAt` = maintenant | passe |
| Q-ST06 | démarrage puis accueil (`HomeViewModel`) | séance absente de « Séances prévues », `active` = la séance | passe |
| Q-ST07 | bout en bout : ▶ puis retour | écran « Prête » avec « Démarrer », sans Pris / Sauté ; retour : accueil, séance `PLANNED`, aucune séance active | passe |
| Q-ST08 | bout en bout : « Démarrer », autorisation des notifications **refusée** (Android 13+) | autorisation demandée, séance `RUNNING` quand même, même écran en mode « En cours » ; retour : carte « Séance en cours », plus de ▶ | passe |
| Q-ST09 | bout en bout : deux appuis sur « Démarrer » dans le même geste (60 ms) | une seule séance active, prises inchangées (mêmes id), aucun message | passe |
| Q-ST10 | bout en bout : autre séance déjà en cours, ▶ puis « Démarrer » | message « Une autre séance est déjà en cours. », séance en cours ouverte, la séance prévue reste `PLANNED` | passe |
| Q-ST11 | plan sans horaires enregistrés | pas de ▶, « Horaires des prises » proposé ; ▶ après enregistrement | passe |
| Q-ST12 | écran prêt affiché (3 s de chrono), puis « Démarrer » | avant : séance `PLANNED`, aucune séance active, **aucune alarme** programmée, **aucune notification**, aucun service lancé ; après : rappels programmés | passe |
| Q-ST13 | rotation (état sauvegardé puis restauré, ViewModels gardés) sur l'écran prêt | toujours « Prête » avec « Démarrer », rien de démarré ; « Démarrer » fonctionne ensuite | passe |
| Q-ST14 | mort du processus sur l'écran prêt (ViewModels perdus, pile de navigation restaurée, base gardée) | rouvert en mode « Prête », rien de démarré ; « Démarrer » fonctionne ensuite | passe (simulation Robolectric : magasin de ViewModels vidé ; l'`Application` et le contrôleur restent en mémoire) |
| Q-ST15 | horaires réenregistrés (3 prises / 30 min au lieu de 4 / 20 min) pendant que l'écran prêt est affiché, puis « Démarrer » | l'écran prêt passe de « 20:00 » à « 30:00 » sans action ; la séance démarre avec les nouvelles prises (mêmes id, décalages 30 / 60 / 90 min, intervalle 30) | passe |

Suite complète `spotlessCheck lint test assembleDebug` : verte (détail dans la fiche 040).

### 27.2 Revue (points vérifiés sans défaut)

- Démarrage : « Démarrer » de l'écran prêt passe par `rememberStartSession` (autorisation, `LiveSessionController.start`) sans nouvelle navigation ; écran Horaires inchangé.
- Condition d'affichage : `PLANNED` + plan + horaires enregistrés (même règle que l'écran Horaires, `hasSavedSchedule`) + pas « à recalculer » + jour ≥ aujourd'hui.
- `SessionDao.replaceSchedule` refuse d'écrire hors `DRAFT`/`PLANNED` (BUG-052).
- Revue de la version révisée (`c78feaa`) : `LiveSessionUi.ready` (statut `PLANNED`) n'est vrai que pour une séance jamais démarrée ; aucun autre chemin n'ouvre `liveRoute` sur une séance `PLANNED` (avant : « pas de séance en cours »). Modes en cours / en pause (015, 037) inchangés : `ActiveContent`, `cardState` hors mode prêt et `StatusRow` par défaut identiques. Chrono à 0 (`startedAt` nul), aucune prise « À prendre » avant le départ.
- Bascule prête ⇒ en cours : pilotée par le flux Room du `LiveSessionViewModel` (statut `RUNNING`), sans navigation (`openOnStarted = false`) ; `OtherActive` ⇒ message et ouverture de l'autre séance avec `popUpTo(HOME)` (l'écran prêt quitte la pile) ; `NotStartable` ⇒ message.
- `hasSavedSchedule` partagé : mêmes lignes (`FuelingPlanOps.fromSession`) que l'écran Horaires. Effet sur le 023 : un plan de boissons seules aux horaires enregistrés n'est plus marqué « à recalculer » (faux positif auparavant : intervalle enregistré mais jamais de prises) ; cohérent avec l'écran Horaires.
- Code mort retiré (`DefaultSchedule`, `DefaultScheduleWriter`, `PlannedSessionStarter` absents du code) ; textes tutoyés ; aucune mention d'IA.

### 27.3 Non vérifié / à faire

- Essai sur appareil (S25) : boîte d'autorisation réelle, rappels, écran prêt en plein soleil, bascule prêt ⇒ en cours, vraie rotation et vraie mort du processus (option « Ne pas conserver les activités »).
- Cas limite non joignable par l'interface aujourd'hui : prises effacées pendant que l'écran prêt est affiché (l'écran Horaires ne mène pas au Ravito) ⇒ la carte afficherait « Plus de prise prévue » et « Démarrer » lancerait la séance sans prises (CA3 n'est pas revérifié au démarrage).

## 28. Tutoiement dans toute l'appli (041) — CA1 à CA5

### 27.1 Cas de test

| ID | Vérification | Moyen | Résultat (30/11/2026) |
|---|---|---|---|
| Q-TU1 | Aucun « vous / votre / vos » dans les textes | `grep -rniE "\b(vous\|votre\|vos)\b"` sur `app/src`, `data/src` (XML, Kotlin, tests) | OK : seule une assertion négative héritée (« Calculez vos glucides » absent, 038) |
| Q-TU2 | Aucun impératif en « -ez » restant dans `res/values` | grep des mots en `ez` | OK |
| Q-TU3 | Relecture des 140 textes : conjugaison (« Crées-en », « Ajoutes-en »), accords, sens inchangé (santé, prises manquées, hyponatrémie) | relecture du diff | OK, aucune faute |
| Q-TU4 | Boutons et titres à l'infinitif, notifications neutres (« Boire ~x mL ») inchangés | relecture | OK (choix documenté dans `principes.md`) |
| Q-TU5 | Non-troncature à 360 dp, notifications ≤ 40 caractères | tests existants + captures `TutoiementCaptureTest` | OK |
| Q-TU6 | Tests mis à jour (prises manquées, « Appuie pour calculer ») | `./gradlew test` | OK |

### 27.2 Non vérifié

- Aucun essai sur appareil (S25).
- Réacceptation de l'avertissement santé (`HealthDisclaimer.CURRENT_VERSION` non incrémentée) : à trancher par le porteur.
## 30. Écran bloqué et indicateur pendant « Calculer » (BUG-054) — CA1 à CA5

Stratégie : la météo est simulée par une barrière (`CompletableDeferred`), ce qui retient le calcul aussi longtemps que voulu. Les règles sont vérifiées sur le ViewModel (Room en mémoire) et à l'écran (`NewSessionRoute`, Robolectric). Le retour système passe par l'`OnBackPressedDispatcher` réel.

Tests du développeur : `CalculatingLockTest` (7 cas), `CalculatingScreenTest` (3 cas), `CalculatingCaptureTest` (captures).
Tests ajoutés par la QA : `app/src/test/kotlin/app/fuel/feature/session/CalculatingQaTest.kt` (8 cas).

### 27.1 Cas automatiques

| Id | Cas | Attendu | Statut |
|---|---|---|---|
| Q-CL01 | modification d'une séance enregistrée avec 2 prises (023), durée changée, « Calculer » pendant la météo, puis retour | écran quitté, aucun résultat, séance et horaires identiques en base, pas de confirmation affichée | passe |
| Q-CL02 | même séance, calcul mené à terme puis « Enregistrer » | « Supprimer » ignoré pendant le calcul ; résultat avec la prévision attendue ; confirmation avant d'effacer les horaires, horaires intacts avant la confirmation | passe |
| Q-CL03 | calcul annulé par le retour puis relancé aussitôt (même ViewModel) | le nouveau calcul reste bloqué jusqu'à son résultat | passe |
| Q-CL04 | séance Intervals.icu choisie dans la liste (météo en cours), « Calculer », puis « Utiliser la FTP » et saisie | ignorés ; une seule requête météo ; résultat d'origine Intervals.icu (CA4) | passe |
| Q-CL05 | retour **système** pendant le calcul | une seule sortie, calcul annulé, rien en base | passe |
| Q-CL06 | résultat ouvert depuis l'accueil (022) : retour système depuis le détail, puis depuis le résultat | détail → résultat ; résultat → sortie du parcours (avant BUG-054, le retour système ne faisait rien : le test échoue sur l'ancien code) | passe |
| Q-CL07 | 022, « Modifier les paramètres », « Calculer », retour système | retour au formulaire (022 CA3b), pas de sortie | passe |
| Q-CL08 | rotation (recréation de l'écran, même ViewModel) pendant le calcul | indicateur « Calcul en cours » toujours affiché et inactif, champs inactifs ; puis résultat | passe |

Suite complète `spotlessCheck lint test assembleDebug` : **verte**. 1 246 tests, 36 ignorés.

### 27.2 Non vérifié / à faire
- Essai sur le S25 : réseau lent ou mode avion, option « Ne pas conserver les activités », lisibilité de l'indicateur animé en plein soleil.
## 29. Digestion illustrée par les visages de la forme (042) — CA1 à CA4

Revue de code et QA du 30/11/2026, en une seule passe, sur `feature/042-digestion-emoticones` (b844715).

Aucun test ajouté par la QA : `FeedbackScalesTest` vérifie déjà la correspondance exacte des 4 niveaux et l'absence d'émoticône hors échelle. Le test du 034 « aucune émoticône partagée » est restreint à effort et forme, mais pas affaibli : il vérifie maintenant toute la liste de la digestion au lieu du seul niveau 1. L'unicité à l'intérieur de chaque question est conservée.

### 27.1 Cas vérifiés

| Id | Cas | Attendu | Statut |
|---|---|---|---|
| Q-DG01 | niveaux 1 → 4 de la digestion | `ic_feeling_form_4` (sourire), `_3` (neutre), `_2` (bouche vers le bas), `_1` (tête penchée) : progression de serein à mal en point ; « Très forte » (`_5`) non repris | passe (`FeedbackScalesTest`) |
| Q-DG02 | niveau 0 ou 5, valeur nulle | aucune émoticône | passe (`FeedbackScalesTest`) |
| Q-DG03 | formulaire, liste, fiche (clair et sombre, 360 dp) | mêmes visages, vert sapin, aucun rouge, libellés entiers (BUG-050) | passe (captures `042-*` régénérées et relues) |
| Q-DG04 | ancien ressenti (« ancienne échelle ») dans la liste et la fiche | pas d'émoticône pour la digestion, libellé « Bon (ancienne échelle) » | passe (captures `042-fiche-ancien-*`, `042-liste-*` ; `FeelingDisplay.LegacyComfort` n'a pas d'icône) |
| Q-DG05 | références à `ic_feeling_digestion_*` | aucune dans le code, les tests et les ressources (seules la fiche 042 et une remarque périmée du § 26 les nomment) | passe |

Suite complète `spotlessCheck lint test assembleDebug` : **verte**, aucun échec.

### 27.2 Remarques

- Le même visage sert à deux réponses de sens différent : « Normale » (forme) et « Gêne légère » (digestion), « Forte » et « Rien à signaler ». C'est le choix voulu par le porteur (page homogène) ; le libellé reste toujours écrit à côté.
- Le § 26.2 compte « 14 vecteurs » d'émoticônes : il en reste 10 depuis le 042.
- La fiche 034 (§ « Digestion : pictogramme de ventre ou d'estomac ») décrit l'état avant le 042 : c'est un historique, non modifié.

### 27.3 Non vérifié / à faire

- Aucun essai sur appareil (S25).
- Captures `docs/captures/042-*.png` à valider par le porteur.

## 31. Accueil : quantité toujours affichée, « ×1 » compris (043) — CA1 à CA4

### 31.1 Cas de test

| ID | Vérification | Moyen | Résultat (30/11/2026) |
|---|---|---|---|
| Q-QT1 | 1 unité → `Units(1.0)` (« ×1 ») ; 3 → « ×3 » ; 0,5 → « ×0,5 » | `PlanPreviewTest` | OK |
| Q-QT2 | Boisson toujours en mL (1 contenant → 500 mL, 0,5 → 250 mL) ; volume nul ou NaN → unités, « ×1 » compris | `PlanPreviewTest`, `PlanPreviewQaTest` | OK |
| Q-QT3 | Badge « ×1 » visible sous l'icône, boisson « 500 mL » | `HomePlannedCardQaTest` | OK |
| Q-QT4 | Description d'accessibilité avec « ×1 » pour chaque produit, y compris ceux cachés dans « +N » (12 produits) | `HomePlannedCardTest`, `HomePlannedCardQaTest` | OK |
| Q-QT5 | 360 dp, 7 produits à ×1 : un badge par icône, « +N » juste, tout sur une ligne, sans débordement | `HomePlannedCardQaTest` (nouveau test) + capture `043-accueil-360dp.png` | OK (4 icônes + « +2 » dans la capture) |
| Q-QT6 | `PlanQuantity.None` n'est plus utilisé nulle part | `grep` sur `app/`, `data/` et `network/` | OK |
| Q-QT7 | Mode clair et sombre | captures `043-accueil-clair.png`, `043-accueil-sombre.png` | OK, relues |

### 31.2 Non vérifié

- Aucun essai sur appareil (S25).
- Captures 043 : validation par le porteur à faire.

## 32. Ravito : « Proposer un plan » devient « Réinitialiser » (046) — CA1 à CA5

Règle révisée par le porteur le 30/11 : « Réinitialiser » dès que le plan contient un produit, quelle qu'en soit l'origine (correctif `fix/046-reinitialiser-plan-existant`).

### 32.1 Cas de test

| ID | Vérification | Moyen | Résultat (30/11/2026) |
|---|---|---|---|
| Q-RZ1 | Dès que le plan contient un produit (après « Proposer un plan », ajout, modèle, plan enregistré rouvert), le bouton affiche « Réinitialiser » (icône décorative + libellé), aide tutoyée, cible ≥ 48 dp | `FuelingScreenTest`, `FuelingResetQaTest` (`assertHeightIsAtLeast(48.dp)`), captures | OK |
| Q-RZ2 | « Réinitialiser » : plan vide, raisons de la proposition effacées, jauges à 0, sans confirmation | `FuelingViewModelTest`, `FuelingScreenTest` | OK |
| Q-RZ3 | Règle du porteur (30/11) : plan proposé retouché (+ / −, ajout, retrait) ⇒ « Réinitialiser » tant qu'il reste un produit ; vidé à la main ⇒ « Proposer un plan » ; un ajout à la main ensuite ⇒ « Réinitialiser » | `FuelingViewModelTest` | OK |
| Q-RZ4 | Proposer → réinitialiser → proposer à nouveau : même plan, mêmes raisons, « Réinitialiser » revient ; rien en base ; pas de modification non enregistrée quand la séance n'avait pas de plan | `FuelingResetQaTest` | OK |
| Q-RZ5 | Séance au plan enregistré ⇒ « Réinitialiser » d'emblée (pas de « Proposer un plan ») → réinitialiser → retour ⇒ dialogue « Quitter sans enregistrer le plan ? » ; « Quitter » ⇒ la séance garde son plan | `FuelingResetQaTest` | OK |
| Q-RZ6 | Même cas → « Enregistrer le plan » ⇒ plan vide en base, plus de modification, retour direct sans dialogue | `FuelingResetQaTest` | OK |
| Q-RZ7 | Rotation (composition recréée, ViewModel conservé) : « Réinitialiser » et son aide toujours affichés | `FuelingResetQaTest` (`StateRestorationTester`) | OK |
| Q-RZ8 | Mort du processus : plan restauré, donc « Réinitialiser » ; après réinitialisation, plan vide et « Proposer un plan » (plus d'indicateur `proposed` à sauvegarder) | `FuelingViewModelTest` | OK |
| Q-RZ9 | Appliquer un modèle ⇒ « Réinitialiser » ; modèle dont les produits ont été supprimés (plan vide) ⇒ « Proposer un plan » | `FuelingViewModelTest` | OK |
| Q-RZ10 | Produit du plan proposé modifié dans Produits (BUG-031) : lignes à jour, « Réinitialiser » et raisons gardés | `FuelingResetQaTest` | OK |
| Q-RZ11 | Séance démarrée (`RUNNING`) : réinitialiser ne permet pas d'enregistrer, la base est inchangée | `FuelingResetQaTest` | OK |
| Q-RZ12 | Mode clair et sombre | `FuelingResetCaptureTest` (6 captures `046-*`) | OK, relues (sombre) |
| Q-RZ13 | `spotlessCheck lint test assembleDebug` | Gradle | OK |
| Q-RZ14 | Plan déjà enregistré rouvert (ex. bouton « Ravito » de l'accueil) ⇒ « Réinitialiser » sans modification en attente ; séance sans plan ⇒ « Proposer un plan » | `FuelingViewModelTest` (`a saved plan reopened shows reset at once`) | OK |

### 32.2 Non vérifié

- Aucun essai sur appareil (S25).
- Captures 046 (non versionnées) : validation par le porteur à faire.
## 33. Accueil : vignette Intervals.icu « Terminée » et badge « Enregistrée » (045) — CA1 à CA4

Stratégie : règle de statut testée au niveau données (`savedIntervalsSessions`, `badges()`, `target()`), rendu et lecture en Compose, navigation de bout en bout sur `MainScaffold` (source Intervals.icu et pré-calcul remplacés, aucun appel réseau).

### 33.1 Cas de test

| ID | Vérification | Moyen | Résultat (30/11/2026) |
|---|---|---|---|
| Q-TE1 | Statut `DONE` ⇒ `done` ; `PLANNED`, `ABANDONED` ⇒ non ; passage à `DONE` suivi en direct | `UpcomingWorkoutsTest` | OK |
| Q-TE2 | Pastilles : « Terminée » remplace « Enregistrée », prime sur « À compléter », « Course X » reste en tête ; `done` sans séance liée ⇒ aucune pastille | `UpcomingDoneTest` | OK |
| Q-TE3 | Libellés « Enregistrée », « Terminée » et lectures tutoyées (« Appuie pour ouvrir la fiche de la séance. ») | `UpcomingDoneTest` | OK |
| Q-TE4 | Couleur indigo : AA ≥ 4,5:1 sur pastille, carte et fond, clair et sombre ; teinte à ≥ 30° des autres états | `UpcomingDoneTest` + recalcul indépendant (clair 6,34 / 7,89 / 7,41 ; sombre 6,86 / 9,57 / 10,78) | OK |
| Q-TE5 | Destination : terminée ⇒ fiche, enregistrée ⇒ séance, sinon calcul ; « Tout voir » et liste de Nouvelle séance (ni doublon ni pré-remplissage) | `UpcomingDoneTest`, `IntervalsPickTest` | OK |
| Q-TE6 | Accueil, vignette « Terminée » ⇒ fiche (`home/record/{id}`), onglet Accueil sélectionné, Historique non ; retour ⇒ vignette | `HomeRecordNavQaTest` (QA) | OK |
| Q-TE7 | Onglet Accueil touché depuis la fiche ⇒ accueil, sans confirmation | `HomeRecordNavQaTest` (QA) | OK |
| Q-TE8 | Ressenti ouvert depuis la fiche de l'accueil, note saisie, onglet Historique ⇒ confirmation BUG-029 ; « Annuler » garde le formulaire, « Continuer » ouvre l'Historique | `HomeRecordNavQaTest` (QA) | OK ; retiré au 062 (voir § 23) |
| Q-TE9 | Séance supprimée depuis la fiche ouverte de l'accueil ⇒ toast « Séance supprimée », retour à l'accueil (onglet Accueil), vignette sans « Terminée » ni « Enregistrée » | `HomeRecordNavQaTest` (QA) | OK |
| Q-TE10 | Séance terminée puis réimportée (deux séances pour le même événement) : la plus récente décide (« Enregistrée », puis « Terminée » une fois finie) ; suppression de l'ancienne sans effet | `HomeRecordNavQaTest` (QA) | OK |
| Q-TE11 | Captures clair / sombre (accueil, « Tout voir », Nouvelle séance) | `UpcomingDoneCaptureTest` | générées et relues (pastille indigo lisible, « Enregistrée » en vert) |

### 33.2 Remarques

- Séance abandonnée : reste « Enregistrée » et l'appui ouvre toujours la composition du ravito (comportement du 022, hors périmètre).
- La maquette `docs/design/022-accueil.svg` affiche encore « ✓ Déjà enregistrée » (image d'archive, non modifiée).

### 33.3 Non vérifié

- Aucun essai sur appareil (S25).
- Restauration après mort du processus sur `home/record/{id}` : vérifiée par lecture seulement (route à argument `Long`, même ViewModel que l'historique), pas de test automatique.
- Captures 045 : validation par le porteur à faire.

## 34. Filet de sécurité des traitements de fond (044) — CA1 à CA14

### 33.1 Cas de test

| ID | Vérification | Moyen | Résultat (30/11/2026) |
|---|---|---|---|
| Q-BG1 | `RuntimeException` et `Error` dans `appScope.launch` signalées sous leur nom, portée toujours active | `BackgroundErrorsTest` CA1 | OK |
| Q-BG2 | 200 échecs simultanés (exceptions et `StackOverflowError`) : 200 signalements distincts, portée active | `BackgroundErrorsQaTest` (QA) | OK |
| Q-BG3 | `CancellationException` jamais signalée (levée ou annulation) | `BackgroundErrorsTest` CA2 | OK |
| Q-BG4 | Ligne de journal = nom + classe, sans message ni donnée | `BackgroundErrorsTest` CA3 | OK ; la pile ajoutée par `Log.e` contient le message : BUG-066 |
| Q-BG5 | Signalement, journal ou toast qui lèvent : rien ne remonte | `BackgroundErrorsTest` CA4 | OK |
| Q-BG6 | Debug : journal + signal ; release : journal seul | `BackgroundErrorsTest` CA5 | OK |
| Q-BG7 | `finish()` du récepteur exactement une fois : succès, exception, `Error`, annulation, annulation avant démarrage, `finish()` qui lève | `BackgroundErrorsTest` CA6 | OK |
| Q-BG8 | Portée annulée pendant un récepteur en attente : `finish()` une fois, rien signalé | `BackgroundErrorsQaTest` (QA) | OK |
| Q-BG9 | Tick `service-tick` en échec, ticks suivants exécutés | `ServiceTickResilienceTest` | OK |
| Q-BG10 | Démarrage en échec (exception) : toast `live_start_failed`, pas de navigation, séance « prévue » ; `Error` signalée `start-session` | `StartSessionFailureTest` | OK |
| Q-BG11 | Démarrage en échec **après** l'écriture `RUNNING` (service refusé) | sonde QA sur `LiveSessionController` (retirée) | **KO** : séance `RUNNING`, second `start` = `Started` sans service : BUG-065 |
| Q-BG12 | 5 actions de la séance en cours en échec : signalées sous leur nom, écran utilisable | `LiveSessionViewModelTest` | OK |
| Q-BG13 | Garde-fou : code livré conforme ; exemples fautifs détectés ; formes autorisées acceptées | `BackgroundScopeGuardTest` | OK |
| Q-BG14 | Garde-fou : `appScope.launch { }` ajouté dans `src/main` détecté | sonde QA `QaProbe.kt` (retirée) | OK (`QaProbe.kt:7 : appScope.launch sans CoroutineName`) |
| Q-BG15 | Garde-fou : forme multiligne, `start =` sans nom (violations), `context = CoroutineName`, `launchUntilFinished` (acceptés) | `BackgroundErrorsQaTest` (QA) | OK |
| Q-BG16 | Tests Robolectric stricts : une erreur de fond inattendue fait échouer le test | sonde QA `QaProbeStrictTest` (retirée) | OK (`Erreur de fond inattendue dans « qa-probe »`) |
| Q-BG17 | Aucune dépendance, permission ni envoi réseau | diff `libs.versions.toml`, `build.gradle.kts`, manifeste | OK (vide) |

### 33.2 Limites connues (non bloquantes)
- Garde-fou textuel : un alias de `appScope` (`val s = container.appScope; s.launch {}`) n'est pas détecté. (`//` ou `/*` dans une chaîne et `MainScope()` : corrigés, voir 33.4.)
- Tests stricts : une erreur de fond survenue après la fin d'un test est perdue sans échec.

### 33.3 Non vérifié
- CA14 sur appareil (S25, mode dégradé, `adb logcat -s FuelBackground` vide).
- Suite : `spotlessCheck lint test assembleDebug` verte ; `--rerun-tasks` : 805 tests, 0 échec (passe 2) ; passe 1 : 1 échec instable `LiveReadyQaTest` (BUG-064).
- Toast de debug réel sur appareil.

### 33.4 Corrections après revue (30/11/2026)

| ID | Vérification | Moyen | Résultat |
|---|---|---|---|
| Q-BG18 | BUG-065 : premier `syncService` en échec ⇒ séance `PLANNED`, sans marqueur, alarme, état publié ni service ; second `start` ⇒ `Started`, service publié, 3 alarmes | `LiveSessionControllerTest` (BUG-065) | OK |
| Q-BG19 | BUG-066 : sortie complète du journal = nom + classes + cadres (`Caused by:`, `Suppressed:`), sans aucun message d'exception ; cycles coupés, 40 cadres au plus | `BackgroundErrorsTest` CA3 et pile nettoyée | OK |
| Q-BG20 | BUG-066 : `Log.e` reçoit le texte nettoyé sans exception jointe (y compris « Signalement impossible ») | `BackgroundErrorsLogTest` (`ShadowLog`) | OK |
| Q-BG21 | BUG-064 : `LiveReadyQaTest` attend la fin du démarrage (service demandé) avant de finir un test | 2 passes `--rerun-tasks` | OK |
| Q-BG22 | Garde-fou : `//` et `/*` dans une chaîne ne masquent plus le code ; contenu des chaînes ignoré ; code des gabarits `${…}` gardé ; commentaires imbriqués ; `MainScope()` interdit | `BackgroundScopeGuardTest` (3 nouveaux tests) | OK |
| Q-BG23 | `spotlessCheck lint test assembleDebug` ; 2 passes `:app:testDebugUnitTest --rerun-tasks` | Gradle | OK ; 824 tests, 0 échec, 45 ignorés (chaque passe) |

## 35. Onglet Accueil toujours à la racine, clavier fermé hors des champs, fermeture de l'éditeur (BUG-055)

Stratégie : navigation de bout en bout sur `MainScaffold` (Robolectric, source Intervals.icu remplacée) ; gestes sur le vrai `SubScreen` avec le clavier remplacé par un compteur (`LocalSoftwareKeyboardController`) ; `popIfCurrent` sur un `NavHost` de test.

### 34.1 Cas de test

| ID | Vérification | Moyen | Résultat (30/11/2026) |
|---|---|---|---|
| Q-AC1 | Dupliquer (enregistrée, non modifiée, modifiée + dialogue), rotations, autres onglets, puis Accueil ⇒ accueil | `ProductDuplicateNavigationTest` (dév.) | OK |
| Q-AC2 | Sous-écran de l'accueil quitté pour Produits ⇒ Accueil donne la racine dès le 1er appui | `ProductDuplicateNavigationTest` (dév.) | OK |
| Q-AC3 | Historique → fiche → Accueil → Historique ⇒ fiche conservée (deux allers-retours) ; Historique retouché ⇒ liste | `TabStackQaTest` (QA) | OK ; réécrit au 062 : la fiche se ferme par le retour (pas de barre sur la fiche), la racine revient (§ 54) |
| Q-AC4 | Fiche de l'accueil (`home/record`, 045) → Historique → Accueil ⇒ racine, pas la fiche | `TabStackQaTest` (QA) | OK ; réécrit au 062 (§ 54) |
| Q-AC5 | Réglages → Profil → Accueil → Réglages ⇒ profil restauré | `TabStackQaTest` (QA) | OK ; réécrit au 062 : le profil se ferme par le retour ; état d'une racine gardé d'un onglet à l'autre : `NavigationShellQaTest` (§ 54) |
| Q-AC6 | Accueil touché sur l'accueil ⇒ rien ; Accueil depuis la fiche de l'accueil ⇒ racine (BUG-029) | `TabStackQaTest`, `HomeRecordNavQaTest` | OK ; réécrit au 062 (voir § 23) |
| Q-AC7 | `popIfCurrent` : éditeur au-dessus ⇒ fermé ; autre écran au-dessus ⇒ rien dépilé | `PopIfCurrentTest` (dév.) | OK |
| Q-AC8 | Appui sur un texte ⇒ clavier fermé ; sur le champ ⇒ gardé | `SubScreenDismissKeyboardQaTest`, `DismissKeyboardTest` | OK |
| Q-AC9 | Bouton, puce, ligne de choix, appui long : geste reçu, clavier gardé | `SubScreenDismissKeyboardQaTest` (QA) | OK |
| Q-AC10 | Curseur RPE glissé (1 ↔ 10) et touché : valeur changée, clavier gardé | `SubScreenDismissKeyboardQaTest` (QA) | OK |
| Q-AC11 | Défilement du formulaire commencé sur un texte : défile, clavier gardé | `SubScreenDismissKeyboardQaTest` (QA) | OK |
| Q-AC12 | Glissé horizontal commencé hors d'un contrôle ⇒ clavier fermé (comportement constaté, sans gravité) | `SubScreenDismissKeyboardQaTest` (QA) | OK (documenté) |
| Q-AC13 | `spotlessCheck lint test assembleDebug` | Gradle | OK |

### 34.2 Non vérifié

- Aucun essai sur appareil (S25) : fermeture effective du clavier (sous Robolectric la vue n'est jamais en mode tactile), barre d'onglets visible ensuite, gants.
- Sous Robolectric, un glissé commencé pile sur le bord d'un curseur dans le `SubScreen` tombe hors de lui (artefact de coordonnées, identique sans BUG-055) : les tests partent de l'intérieur du curseur.
## 36. Proposition : choix des produits selon le sodium (BUG-042) — revue et QA

### 36.1 Propriétés (`ProposalSodiumPropertiesTest`, 3 000 tirages aléatoires, graine fixe)

Les tirages couvrent :
- des favoris variés : boissons avec ou sans glucides ni sodium, eau salée, gels et barres salés ou non, pastilles ;
- des identifiants dans le désordre ;
- des séances de 30 min à 10 h, de 0 à 40 °C ;
- des cibles de 0 à 130 g/h, avec ou sans estimation hydratation.

| ID | Vérification | Résultat (30/11/2026) |
|---|---|---|
| P-042-1 | Aucun plafond dépassé : 120 g/h ; plafond d'eau conseillé et 1 200 mL/h ; sodium maximal ; aucun avertissement `PLANNED_*_ABOVE_*` | passe |
| P-042-2 | Boissons par 250 mL, solides en unités entières, 200 unités au plus | passe |
| P-042-3 | Raisons vraies : `NO_SODIUM_FAVORITE` seulement sans favori salé, `SODIUM_TARGET_NOT_REACHED` et `SODIUM_FAVORITE_NOT_USABLE` (BUG-070) seulement avec ; eau au-dessus ⇒ « quantité la plus proche » vraie ; raison sodium ⇔ jauge « sous la cible » | passe |
| P-042-4 | Même plan et mêmes raisons quel que soit l'ordre des favoris | passe |
| P-042-5 | À glucides et eau égaux, sodium jamais pire qu'avant la correction (référence : `LegacyPlanComposerBug042`, copie figée). « Pire » : sorti de la zone de la jauge sodium (− 20 % / + 10 %), ou plus loin de la cible en restant hors de la zone | échouait sur 10 tirages sur 2 445 (BUG-067, BUG-068) ; **passe** depuis leur correction (réactivé ; 2 518 tirages comparables) |
| P-042-6 | Bilan : sodium meilleur ≥ 5 × pire ; sorties de cible ≤ 1 % | passe (après BUG-067/068 : meilleur 125, pire 0, aucune sortie de cible ; avant : plus près 259, plus loin 34, sorties sodium 7, glucides 6, eau 2) |

### 36.2 Cas réalistes (`ProposalSodiumRealisticCasesTest`, cibles du calculateur)

| ID | Cas | Attendu | Résultat |
|---|---|---|---|
| Q-SO1 | Course de 1 h 30, RPE 7, 31 °C, 60 %, gros transpireur. Favoris : gel 22 g / 50 mg, gel électrolytes, flasque eau, flasque électrolytes 400 mg / 500 mL, pastille | Flasque électrolytes plutôt qu'eau plate ; glucides et eau dans la cible ; plafonds respectés | passe |
| Q-SO2 | Même course | Sodium dans la cible | échouait (BUG-067 : 1 500 mg, 113 %) ; **passe** : flasque électrolytes × 3 et 3 gels nature, 1 350 mg (102 %) |
| Q-SO3 | Trail de 6 h, RPE 5, 18 °C. Favoris : barres (nature, salée), compote, gel, Iso, Iso sodium, eau, pastille | Iso sodium plutôt qu'Iso ; 3 jauges dans la cible ; aucune raison ; plafonds respectés | passe (gel × 9, Iso sodium 3 000 mL, pastille × 2 ; 2 680 mg pour 2 802) |

### 36.3 Cas limites (comportements observés inversés après correction, 30/11/2026)

| ID | Cas | Obtenu avant | Après correction | Fiche |
|---|---|---|---|---|
| Q-SO4 | Eau plate, eau salée et barre salée ; 3 h | 1 100 mg (144 %), contre 600 mg avant BUG-042 | eau plate gardée, 600 mg | BUG-067 corrigé |
| Q-SO5 | Eau plate, boisson légère (150 mg / 500 mL), pastille 250 mg ; 1 h | 75 mg sans pastille, contre 250 mg avant | eau plate et pastille, 250 mg | BUG-068 corrigé |
| Q-SO6 | Gels de 34 g / 175 mg et 32 g / 50 mg ; 30 min, cible de 37,5 g | 32 g, hors de la cible (34 g avant) | 34 g, dans la cible | BUG-069 corrigé |
| Q-SO7 | Seul favori salé : une boisson, sur une sortie de 45 min (ou barre salée sans cible de glucides) | Raison « plus de sel t'éloignerait… », fausse | `SODIUM_FAVORITE_NOT_USABLE` | BUG-070 corrigé |

Suite complète `spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : **verte** (QA, avant correction). `:engine` : 335 tests (1 ignoré), couverture des instructions de 98 %. `:app` : 790 tests (45 ignorés). Après la correction de BUG-067 à BUG-070 (développeur, 30/11/2026) : verte, `:engine` sans test ignoré, couverture des instructions de 98,4 %.

### 36.4 Seconde passe (`ProposalSodiumQaPropertiesTest`, 3 000 tirages, graine 2026, 30/11/2026)

Tirages orientés vers les cas limites :
- chaleur extrême : 35 à 45 °C, 80 à 98 % d'humidité, gros transpireur, sueur très salée ;
- séances de 20 min à 10 h, cibles jusqu'à 150 g/h ;
- eau salée sans glucides, boissons très salées.

| ID | Vérification | Résultat |
|---|---|---|
| Q-042-1 | Sans estimation hydratation : plan identique à celui d'avant BUG-042 (`LegacyPlanComposerBug042`) | passe |
| Q-042-2 | Sans favori salé : plan identique à celui d'avant BUG-042 | passe |
| Q-042-3 | Sur tous les tirages, et pas seulement à glucides et eau égaux : <br>– glucides jamais sortis de la cible, ni plus loin d'elle s'ils étaient déjà hors cible ; <br>– eau jamais plus loin de la cible ; <br>– sodium jamais pire (zone − 20 % / + 10 %, puis distance) ; <br>– limite d'unités jamais atteinte si elle ne l'était pas avant | passe |
| Q-042-4 | Garde-fou du porteur : une eau sans glucides qui remplace une boisson sucrée laisse au plus 2 solides par heure | passe |
| Q-042-5 | ADR 006 : des paramètres de version 4, sans `sodiumLowerTolerance` ni `maxSolidsPerHourForDrinkSwap`, se relisent et prennent les défauts de la version 5 | passe |
| Q-042-6 | BUG-069, second cas : gels de 60 g / 75 mg et 54 g / 175 mg, 1 h, 130 g/h. Attendu : 120 g, sans raison glucides | passe |
| Q-042-7 | Sodium sous la zone, eau salée écartée par le garde-fou des 2 solides par heure : la raison doit le dire | passe depuis BUG-071 (01/12/2026 : raison dédiée `SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS`, voir § 43) ; texte faux sans boisson salée en favori : BUG-090 |

Suite complète `spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : **verte**.
- `:engine` : 343 tests, 0 ignoré ; couverture des instructions 98,4 %.
- `:app` : 842 tests, dont 46 ignorés (captures d'écran).

Mesure pour le PO (6 000 tirages) : sur 2 642 plans où le sodium est dans la zone avant et après, il s'éloigne de la cible dans 92 cas, et de plus de 10 points dans 4 cas. En effet, dans la zone, le moteur départage au plus petit nombre d'unités.

### 36.5 Non vérifié
- Aucun essai sur appareil (S25).
- Les nouveaux textes des raisons et le libellé de la jauge sodium n'ont pas été relus en capture, notamment la longueur de `SODIUM_FAVORITE_NOT_USABLE`.

## 37. Pré-calcul gardé après la suppression d'une séance Intervals.icu (BUG-075) — CA1 à CA4

Stratégie : accueil réel (`HomeViewModel`) sur Room en mémoire, Intervals.icu sur `MockEngine`, position et météo simulées et comptées (position bloquable pour prouver qu'aucun calcul n'est refait) ; ouverture par `NewSessionViewModel` comme depuis la vignette.

### 37.1 Cas de test

| ID | Vérification | Moyen | Résultat (30/11/2026) |
|---|---|---|---|
| Q-PS1 | Séance liée → terminée → supprimée (fiche) → appui ⇒ résultat aussitôt, ni position ni prévision | `PrecalculationAfterDeleteTest` (dév.) | OK (rouge sans la correction) |
| Q-PS2 | Séance prévue supprimée depuis la carte (023) ⇒ pré-calcul disponible | `PrecalculationAfterDeleteTest` (dév.) | OK |
| Q-PS3 | Séance interrompue supprimée ⇒ pré-calcul disponible | `PrecalculationAfterDeleteTest` (dév.) | OK |
| Q-PS4 | Import sans la séance (017) ⇒ pré-calcul disponible | `PrecalculationAfterDeleteTest` (dév.) | OK |
| Q-PS5 | Pré-calcul périmé (> 30 min) ⇒ refait dès la suppression (1 position, 1 prévision par événement périmé) | `PrecalculationAfterDeleteTest` (dév.) | OK |
| Q-PS6 | Séance enregistrée périmée + actualisation ⇒ non recalculée, vignette « Terminée » → fiche (025/045) | `PrecalculationAfterDeleteTest` (dév.) | OK |
| Q-PS7 | Profil modifié pendant que la séance existe, puis suppression ⇒ résultat du nouveau profil, jamais l'ancien | `PrecalculationAfterDeleteTest` (QA) | OK |
| Q-PS8 | Événement modifié côté Intervals.icu pendant que la séance existe, puis suppression ⇒ pré-calcul du nouvel événement | `PrecalculationAfterDeleteTest` (QA) | OK |
| Q-PS9 | Unitaire : enregistrées non calculées, pré-calcul gardé, oublié si sorti de la liste | `SessionPrecalculatorTest` (dév.) | OK |
| Q-PS10 | Mutation (clé ignorée dans `get()`) ⇒ Q-PS7 et Q-PS8 échouent | essai manuel, code remis | OK |
| Q-PS11 | `spotlessCheck lint test assembleDebug` ; 3 passes `--rerun-tasks` des tests ci-dessus et de `HomeRecordNavQaTest` | Gradle | OK |

### 37.2 Non vérifié

- Aucun essai sur appareil (S25) : ouverture immédiate ressentie, position réelle, cas périmé avec appui pendant la passe (limite connue, comportement du 025 CA2).
## 38. Carte de séance prévue : boutons « Ravito » et « Horaires » avec état (047) — CA1 à CA6

Stratégie :
- logique pure (`PlannedSessionSteps`) ;
- vrai `HomeViewModel` sur une base Room en mémoire avec le vrai écran Horaires, pour suivre les états au fil de la préparation ;
- Compose à 360 dp ;
- rendu natif à 100 / 130 / 200 % de police, pour la coupure des mots.

### 38.1 Cas de test

| ID | Vérification | Moyen | Résultat (30/11/2026) |
|---|---|---|---|
| Q-ST1 | Sans plan ⇒ deux sabliers, « Horaires » désactivé, « Ravito » ouvre la composition, plus d'invitation ambre | `PlannedSessionStepsTest`, `PlannedStepButtonsTest` (dév.) | OK |
| Q-ST2 | Plan sans horaires ⇒ coche / sablier ; complet ⇒ deux coches | idem | OK |
| Q-ST3 | Horaires « à recalculer » (023) ⇒ sablier, ligne « à recalculer » gardée | idem | OK |
| Q-ST4 | « Horaires » fait ⇔ ▶ du 040 (8 combinaisons) | `PlannedSessionStepsTest` (dév.) | OK |
| Q-ST5 | Ravito enregistré (complet) puis vidé ⇒ deux sabliers, « Horaires » désactivé, pas « à recalculer » | `PlannedStepsQaTest` (QA, base réelle) | OK |
| Q-ST6 | Horaires effacés par un changement de plan puis recalculés et enregistrés ⇒ sablier puis coche, accord avec ▶ | `PlannedStepsQaTest` (QA) | OK |
| Q-ST7 | Plan de boissons seules ⇒ « Ravito » fait ; « Horaires » fait une fois le rythme enregistré | `PlannedStepsQaTest` (QA) | OK |
| Q-ST8 | Libellés lus avec l'état et la séance ; contrastes AA coche / sablier, clair et sombre | `PlannedStepButtonsTest` (dév.) | OK |
| Q-ST9 | 360 dp, police 100 % : mots entiers, même taille, même ligne, ≥ 48 dp, icône entière | `PlannedStepButtonsWrapQaTest` (QA) | OK |
| Q-ST10 | 360 dp, police 130 % et 200 % : idem | `PlannedStepButtonsWrapQaTest` (QA, `@Ignore`) | **KO** : « Horaire\|s » (130 %), « Ravit\|o », « Horai\|res » (200 %) ⇒ BUG-076 |
| Q-ST11 | ▶, icônes et quantités du plan, « Modifier la séance / Supprimer » inchangés | `PlannedStepButtonsTest`, `HomeStartButtonTest`, `HomePlannedCardTest` | OK ; « Supprime\|r » à 200 % antérieur ⇒ BUG-077 |
| Q-ST12 | `spotlessCheck lint test assembleDebug` | Gradle | OK ; 893 tests, 0 échec, 50 ignorés |

### 38.2 Non vérifié

- Aucun essai sur appareil (S25) : plein soleil, gants, police système réelle.
- CA4 (deux boutons sans plan, « Horaires » désactivé) et le sablier en ambre « ravito » : choix à valider par le porteur sur les captures.

## 39. Stock des produits et seuil d'alerte (049) — revue et QA

Stratégie :
- DAO Room en mémoire (Robolectric) pour toutes les transitions de statut, dont des appels concurrents réels (`Dispatchers.Default`) ;
- vrai `LiveSessionController` (« Pris » depuis la notification, « Annuler ») et vrai `ProductEditorViewModel` ouvert en même temps ;
- vrai export du ticket 017 (`backup/export-format1-ticket017.json`) et aller-retour v8 entre deux bases.

### 39.1 Cas de test

| ID | Vérification | Moyen | Résultat (30/11/2026) |
|---|---|---|---|
| Q-SK1 | « Pris » retire la part ; répété : ignoré | `IntakeStockTest` (dév.) | OK |
| Q-SK2 | Pris → Annuler → Pris (DAO et contrôleur de séance) : 9 / 10 / 9, `deducted` remis à `null` puis à 1 | `IntakeStockQaTest`, `ProductStockEditorQaTest` (QA) | OK |
| Q-SK3 | 12 « Pris » simultanés (téléphone + montre + notification) sur deux prises, puis 12 « Annuler » simultanés, 5 fois : un seul décompte / une seule restitution | `IntakeStockQaTest` (QA) | OK |
| Q-SK4 | « Pris » et « Sauté » en concurrence, 20 fois : stock conforme au statut final | `IntakeStockQaTest` (QA) | OK |
| Q-SK5 | Séance terminée (MISSED sans effet) puis corrections en historique : Non prise, MISSED → Pris, répétée, « Tout marquer pris », tout repassé en Non prise ⇒ stock de départ | `IntakeStockQaTest` (QA) | OK |
| Q-SK6 | Stock 1, prise de 2 : 0, `deducted` = 1 ; autre prise sur stock 0 : rien retiré ; annulation : rend 1 | `IntakeStockQaTest` (QA) | OK |
| Q-SK7 | Achat saisi pendant qu'une prise est « Pris », puis annulation : achat gardé (3 → 2 → 12 → 13) ; stock vidé puis annulation : reste non suivi | `IntakeStockQaTest` (QA) | OK |
| Q-SK8 | Trois tiers de bidon pris puis sautés : 3 → 2 → 3 exacts | `IntakeStockQaTest` (QA) | OK |
| Q-SK9 | Prise mixte, générique, produit sans stock, prise manuelle | `IntakeStockTest` (dév.) | OK |
| Q-SK10 | « Pris » depuis la notification pendant que l'éditeur est ouvert, puis enregistrement d'autres champs : décompte gardé | `ProductStockEditorQaTest` (QA) | OK |
| Q-SK11 | Idem puis « + N » (10) : attendu 14 | `ProductStockEditorQaTest` (QA, réactivé) | OK après correction de BUG-078 (KO avant : 15) |
| Q-SK12 | Migration 7 → 8 et 1 → 8 sans perte | `StockMigrationTest` (dév.) | OK |
| Q-SK13 | Vrai export du 017 (+ une prise « Pris » au format de l'époque) importé : aucun stock, `portionsJson` nul ; stock saisi ensuite jamais touché par ces prises | `StockBackupQaTest` (QA) | OK |
| Q-SK14 | Export v8 (stock 0 après plancher, seuil, `deducted`) importé sur une autre base ; correction « Non prise » répétée : rend 1 une seule fois | `StockBackupQaTest` (QA) | OK |
| Q-SK15 | Refus : stock / seuil négatif, stock sur générique, part vers produit absent, retrait > quantité ; prise non « Pris » importée sans retrait | `StockBackupTest` (dév.) | OK |
| Q-SK16 | Liste : « 12 en stock », « Stock bas », « Épuisé » écrits ; boutons ≥ 48 dp ; boisson sans stock (décision du porteur) | `ProductStockScreenTest` (dév.) | OK |
| Q-SK17 | `spotlessCheck lint test assembleDebug` | Gradle | spotless, lint, assemble OK ; 1 497 tests, 1 échec (`TabStackQaTest`, indépendant, lié à l'heure ⇒ BUG-079), 53 ignorés |

### 39.2 Non vérifié

- Aucun essai sur appareil (S25) ni avec une vraie montre : la concurrence est vérifiée au niveau de la base, pas de bout en bout.
- Captures `docs/captures/049-*.png` (clair / sombre) non générées pendant cette passe : à valider par le porteur.
- Restauration après mort du processus avec l'éditeur ouvert (analyse de code seulement, voir BUG-078).

### 39.3 Reprise développeur (30/11/2026)

- Boissons sans stock (décision du porteur) : `IntakeStockTest`, `StockBackupTest`, `ProductStockTest`, `ProductStockScreenTest` ; `IntakeStockQaTest` « tiers de bidon » passé sur un produit « Autre » (les fractions d'unité restent possibles).
- BUG-078 corrigé : Q-SK11 réactivé ; mort du processus couverte par `ProductStockTest` (sans action, puis avec « + N »).
- Import borné à 10 000 (`StockBackupTest`) ; « + N » au-delà de 10 000 refusé avec un message, −1 inactif sur un produit non suivi ou à 0, +1 et « + N » inactifs au plafond (`ProductStockScreenTest`).
- BUG-079 corrigé : `TabStackQaTest` sur horloge fixe (midi du jour).

## 40. Proposition limitée au stock (050) — revue et QA

> Mise à jour du ticket 052 (01/12/2026) : le motif `STOCK_INSUFFICIENT`, la liste des produits en cause (`stockShortItemIds`, `stockShortNames`) et leurs textes sont **retirés**. Quand le stock seul empêche d'atteindre une cible, la raison habituelle du nutriment (devenue fausse) reste masquée et aucun message n'est ajouté : les jauges suffisent. Les lignes ci-dessous décrivent le comportement actuel ; voir aussi § 41.

Stratégie :
- moteur : cas ciblés et propriétés sur 1 200 tirages (graine 5050) où **tous** les produits peuvent avoir un stock, boissons et pastilles comprises, en demi-unités ;
- appli : vraie base Room en mémoire et vraie séance vélo de 2 h (cibles glucides, eau, sodium) ; captures Robolectric de la proposition.

### 40.1 Cas de test

| ID | Vérification | Moyen | Résultat (01/12/2026) |
|---|---|---|---|
| Q-050-1 | Gel, barre, pastille tous à 0 : plan vide, pas de raison glucides (fausse) ; seules « aucune boisson » et « sodium sous la cible » (vraie aussi sans limite : 600 mg sur 765) restent | `ProposalStockQaTest` | OK (052) |
| Q-050-1b | Barre salée en stock 2, pastille à 0 (le plan sans limite dépasse la cible sodium) : pas de raison sodium fausse, seule « aucune boisson » reste ; même chose tout à 0 | `ProposalStockQaTest` | OK (BUG-080 corrigé ; 052 sans motif) |
| Q-050-2 | Solides épuisés, boisson non suivie : la boisson reste ; pas de raison glucides fausse | `ProposalStockQaTest` | OK (052) |
| Q-050-3 | Pastille suivie (stock 1, 1,9, 0) : jamais au-delà, glucides et eau inchangés ; épuisée : ni « aucun favori salé », ni raison sodium fausse si le plan sans limite atteint la zone | `ProposalStockQaTest` | OK (052) |
| Q-050-4 | Plan mixte gel limité à 2 + boisson sans limite | `ProposalStockQaTest` | OK |
| Q-050-5 | Propriété : stock jamais dépassé (boissons et pastilles comprises), unités entières pour les solides | `ProposalStockQaTest` | OK |
| Q-050-6 | Propriété : raisons sans doublon ; un nutriment sous la cible sans raison habituelle l'est à cause du stock seul (le plan sans limite atteint la zone) | `ProposalStockQaTest` | OK (052) |
| Q-050-7 | Appli : pastille suivie (stock 1 puis 1,9) : 1 pastille, aucun texte de raison ne contient « stock », stock inchangé après proposition | `FuelingStockProposalQaTest` | OK (052) |
| Q-050-8 | Appli : gel en stock 2 + boisson (stock saisi ignoré à l'enregistrement) : gel × 2, boisson complète, aucun texte de stock, stock inchangé | `FuelingStockProposalQaTest` | OK (052) |
| Q-050-9 | Appli : 3 favoris à 0 : plan vide, pas de raison glucides, « aucune boisson » gardée, aucun texte de stock ; « Réinitialiser » efface les raisons | `FuelingStockProposalQaTest` | OK (052) |
| Q-050-10 | Capture : 3 produits épuisés aux noms longs, 100 % / 200 %, clair / sombre ; depuis 052 `052-proposition-sans-message-stock-*.png`, sans motif stock | `FuelingStockCaptureTest` (`FUEL_CAPTURES_DIR`) | OK (052) |
| Q-050-11 | `spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` | Gradle | OK : engine 363 tests (1 ignoré), app 949 (52 ignorés), 0 échec ; couverture 98,5 % |

### 40.2 Non vérifié
- Aucun essai sur le S25.
- Élision « de » / « d' » devant un nom à voyelle (BUG-081) : sans objet depuis le ticket 052 (texte supprimé).

## 41. Pas de message de stock, rappel de saisie du stock à la création (052) — revue et QA

Stratégie :
- moteur : `ProposalStockTest` et `ProposalStockQaTest` (§ 40) revus : plus aucun motif stock, raison fausse masquée (BUG-080), raisons hors stock gardées, stock jamais dépassé ;
- appli, proposition : aucun texte de raison ne contient « stock » (vraie base Room, séance vélo 2 h) ;
- appli, éditeur : ViewModel (`SavedStateHandle`, Room en mémoire) et écran Compose sous Robolectric ; captures du dialogue.

### 41.1 Cas de test

| ID | Vérification | Moyen | Résultat (01/12/2026) |
|---|---|---|---|
| Q-052-0a | CA1 : `STOCK_INSUFFICIENT`, `stockShortItemIds`, `stockShortNames`, `joinNames`, `proposal_issue_stock_insufficient*`, `list_and` absents du code et des ressources | recherche dans `*.kt` / `*.xml` | OK |
| Q-052-0b | CA1/CA2 : stock seul en cause ⇒ aucune raison (« an unreachable target because of stock shows no reason ») ; plafond 120 g/h ⇒ raisons gardées ; sodium vrai sans limite ⇒ gardé | `ProposalStockTest`, `ProposalStockQaTest` | OK |
| Q-052-0c | CA2 : propriétés P-050-1/2, Q-050-5 (stock jamais dépassé, stock vide et boissons sans limite) inchangées ; P-050-3 : plan identique au plan libre ⇒ mêmes raisons ; déterminisme | `ProposalStockTest`, `ProposalStockQaTest` | OK |
| Q-052-0d | `stockLeftEmpty` : vide ou espaces ⇒ vrai ; 0 ⇒ faux ; boisson ⇒ faux ; tous les autres types ⇒ vrai | `ProductStockReminderTest` (dév.) | OK |
| Q-052-0e | Création sans stock : rappel, rien d'écrit ; « Continuer » enregistre sans stock ; « Annuler » ferme, garde la saisie, demande le focus ; stock saisi ensuite ⇒ pas de rappel | `ProductStockReminderTest`, `ProductStockReminderScreenTest` (dév.) | OK |
| Q-052-0f | Pas de rappel : boisson, modification, stock 0 ; formulaire invalide ⇒ erreurs d'abord | `ProductStockReminderTest`, `ProductStockReminderScreenTest` (dév.) | OK |
| Q-052-0g | Copie de générique et « Dupliquer » ⇒ rappel ; mort du processus pendant le dialogue ⇒ dialogue restauré | `ProductStockReminderTest` (dév.) | OK |
| Q-052-0h | Échec d'écriture après « Continuer » : saisie gardée, nouvel essai ⇒ rappel redemandé puis enregistrement | `ProductsViewModelsTest` | OK |
| Q-052-0i | Écran : boutons « Annuler » / « Continuer » ≥ 48 dp ; « Annuler » ⇒ champ « En stock » focalisé | `ProductStockReminderScreenTest` (dév.) | OK |
| Q-052-1 | Double appui sur « Continuer » (+ « Enregistrer ») : un seul produit | `ProductStockReminderQaTest` | OK |
| Q-052-2 | Stock fait d'espaces : rappel, « Continuer » ⇒ stock nul | `ProductStockReminderQaTest` | OK |
| Q-052-3 | « Dupliquer » + rappel, mort du processus : copie restaurée en création, dialogue restauré, copie sans stock, original inchangé (5) | `ProductStockReminderQaTest` | OK |
| Q-052-4 | « Annuler » puis mort du processus : pas de dialogue, saisie gardée, rien d'écrit | `ProductStockReminderQaTest` | OK |
| Q-052-5 | Copie ouverte par `copyFromId` (générique) : création, rappel, enregistrée sans stock | `ProductStockReminderQaTest` | OK |
| Q-052-6 | Retour système sur le dialogue = « Annuler » : dialogue fermé, champ Stock focalisé, rien d'écrit, éditeur ouvert | `ProductStockReminderQaTest` | OK |
| Q-052-7 | Captures `052-rappel-stock-{clair,sombre}.png`, `052-proposition-sans-message-stock-{100,200}-{clair,sombre}.png` : texte tutoyé/neutre lisible, aucun message stock, seules « aucune boisson » et « aucun favori salé » | `ProductStockReminderCaptureTest`, `FuelingStockCaptureTest` (`FUEL_CAPTURES_DIR`) | OK (relues) |
| Q-052-8 | `spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` | Gradle | OK : engine 363 tests, 0 échec ; app 968 (53 ignorés), 0 échec ; couverture moteur 98,5 % (15 538 / 15 781) |

### 41.2 Non vérifié
- Aucun essai sur le S25 (clavier qui s'ouvre ou non au focus du champ « En stock » après « Annuler », défilement réel jusqu'au champ).
- Mort du processus entre « Annuler » et la prise de focus : `focusStock` n'est pas sauvegardé, le focus est perdu (sans conséquence : le dialogue est fermé, la saisie gardée).

## 42. Eau proposée même en sortie courte (BUG-082) — revue et QA

Stratégie :
- moteur : cas ciblés avec les favoris exacts du constat (20, 30, 45, 55 min ; calme et chaleur 38 °C / 80 % / gros transpireur ; sans favori d'eau ; seule boisson sucrée) ;
- propriétés sur 2 500 tirages (graine 8282 ; durées 10 à 59 min et 1 à 5 h ; chaleur extrême jusqu'à 45 °C / 98 % ; stock du 050 sur un tirage sur trois) ; référence « avant » : `LegacyPlanComposerBug082`, copie figée du moteur de develop (1f25359) ;
- appli : vraie base Room en mémoire, vraie sortie course de 45 min, `FuelingViewModel` (paramètres v6 et v5).

### 42.1 Cas de test

| ID | Vérification | Moyen | Résultat (01/12/2026) |
|---|---|---|---|
| Q-082-1 | 20 min au calme : 250 mL dépasse le plafond conseillé (160 mL) ⇒ pas de boisson, raison « eau sous la cible », glucides dans la zone | `ProposalShortSessionQaTest` | OK |
| Q-082-2 | 30 min au calme : plafond 240 mL < 250 ⇒ Protein bar X seule, raison « eau sous la cible » | `ProposalShortSessionQaTest` | OK |
| Q-082-3 | 30 min à la chaleur : Protein bar X + EAU 250 mL (2 solides par heure tout juste) | `ProposalShortSessionQaTest` | OK |
| Q-082-4 | 45 min au calme : Protein bar X + EAU 250 mL, seule raison « eau un peu au-dessus » ; glucides et sodium dans la zone ; déterministe | `ProposalShortSessionQaTest` | OK |
| Q-082-5 | 55 min sans favori d'eau : la boisson sucrée apporte l'eau (250 mL, dans la cible) ; glucides 25 g / 19 et sodium 67 / 234 hors zone (v5 : barre salée seule, 20 g et 200 mg) — compromis à valider par le PO | `ProposalShortSessionQaTest` | OK (point PO) |
| Q-082-6 | Seule boisson sucrée, 45 min à la chaleur : 500 mL, 20 g dans la zone, sous le plafond | `ProposalShortSessionQaTest` | OK |
| Q-082-7 | 26 à 29 min à la chaleur, favoris du constat : attendu Protein bar X + EAU 250 mL | `ProposalShortSessionQaTest` (`@Disabled`) | **KO : BUG-083** (ISO ta sodium 250 mL + Gaume, 25 g, 67 mg) |
| Q-082-8 | 45 min à la chaleur : attendu EAU 500 mL + Protein bar X (200 mg) | `ProposalShortSessionQaTest` (réactivé) | OK depuis BUG-084 (01/12/2026, voir § 43) ; avant : ISO ta sodium 500 mL, 133 mg |
| Q-082-P1 | Propriété : glucides ≤ 120 g/h, eau ≤ plafond conseillé (1 200 mL/h sans estimation), sodium ≤ 1 500 mg/h, boissons par pas de 250 mL, stock jamais dépassé ; deux appels ⇒ même plan | `ProposalShortSessionQaTest` | OK |
| Q-082-P2 | Propriété, ≥ 60 min : plan différent de develop ⇒ glucides restés / entrés dans la zone ou plus proches, eau pas plus loin, sodium pas moins bon, ≤ 2 solides par heure, pas de limite de stock nouvelle | `ProposalShortSessionQaTest` | OK |
| Q-082-P3 | Propriété, < 60 min : l'eau jamais plus loin de sa cible qu'avec les paramètres v5 ; « aucune boisson en favori » si et seulement si aucune boisson | `ProposalShortSessionQaTest` | OK |
| Q-082-A1 | Appli, sortie de 45 min récente : EAU 250 mL proposée, pas de texte « Sortie courte… » (`isShortSession` faux), seuil 0 | `FuelingShortSessionQaTest` | OK |
| Q-082-A2 | Appli, sortie de 45 min enregistrée avec les paramètres v5 : pas d'eau, texte « Sortie courte… » gardé (ADR 006) | `FuelingShortSessionQaTest` | OK |
| Q-082-9 | Q-042-2 modifié par le développeur : le plan ne change que pour mettre les glucides dans la zone sans éloigner l'eau — légitime (l'essai BUG-082 est voulu) ; Q-082-P2 le complète avec sodium, solides et stock | relecture | OK |
| Q-082-10 | `spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` | Gradle | OK : engine 384 tests (2 ignorés : BUG-083, BUG-084), app 973 (53 ignorés), data 158 (1 ignoré), réseau 70 ; 0 échec ; couverture moteur 98,5 % (15 935 / 16 182) |

### 42.2 Non vérifié
- Aucun essai sur le S25 (parcours manuel de la fiche BUG-082 : composition, horaires, séance en cours, historique).
- Captures de la composition et de la séance en cours d'une sortie courte avec eau : non faites (les écrans suivent `HydrationTrack.planned`, vérifié au niveau des modèles et des ViewModels).

## 43. Eau + barre salée quand le sodium est hors zone (BUG-084) et raison « trop de solides » (BUG-071) — revue et QA

Stratégie :
- moteur : cas ciblés avec les favoris du constat de BUG-082 (chaleur 38 °C / 80 % et extrême 45 °C / 98 %, gros transpireur ; 45 min, 55 min, 2 h, 4 h ; stock à 0 ; plusieurs barres salées ; boisson sucrée et salée seule) et cas n° 1 de BUG-042 pour BUG-071 ;
- propriétés sur 1 500 tirages (graine 8471 ; 30 min à 4 h ; 5 à 45 °C ; stock sur un tirage sur deux), comparées à `LegacyPlanComposerBug084` (copie figée de develop, 5b811fe) ; Q-084-P1 du développeur (2 500 tirages) en plus ;
- appli : texte tutoyé et valeur lue dans les paramètres (`FuelingViewModelTest`).

### 43.1 Cas de test

| ID | Vérification | Moyen | Résultat (01/12/2026) |
|---|---|---|---|
| Q-084-1 | Chaleur extrême (45 °C, 98 %), 45 min : eau plate + barre salée (200 mg), pas d'ISO ta sodium, glucides dans la zone, jamais moins bon qu'avant | `ProposalBug084QaTest` | OK |
| Q-084-2 | Chaleur, 2 h à 60 g/h : jamais moins bon qu'avant, plafonds, même plan dans l'ordre inverse des favoris | `ProposalBug084QaTest` | OK |
| Q-084-3 | Eau plate à 0 en stock, 45 min : jamais proposée ; jamais moins bon qu'avant | `ProposalBug084QaTest` | OK |
| Q-084-4 | Barre salée à 0 en stock, 55 min : plan identique à avant (ISO ta sodium gardée) | `ProposalBug084QaTest` | OK |
| Q-084-5 | Deux barres salées (200 et 350 mg) : la plus proche de la cible (350 mg) ; ordre inverse identique | `ProposalBug084QaTest` | OK |
| Q-084-6 | Deux barres salées identiques : choix déterministe, deux appels identiques | `ProposalBug084QaTest` | OK |
| Q-084-7 | Boisson sucrée et salée seule (avec ou sans eau plate), 30 min à 4 h : plan et raisons identiques à avant | `ProposalBug084QaTest` | OK |
| Q-084-8 | Sortie de 4 h (40, 60, 90 g/h ; chaleur et tempéré ; barre salée limitée à 3 ; avec pastille) : jamais moins bon qu'avant, ≤ 2 solides/h ou pas plus qu'avant | `ProposalBug084QaTest` | OK |
| Q-084-P2 | Propriété : plan changé ⇒ glucides dans la zone avant et après, eau pas plus loin, sodium strictement meilleur, solides ≤ 2/h ou pas plus, pas de limite de stock nouvelle ; plafonds, pas de 250 mL et stock respectés | `ProposalBug084QaTest` | OK |
| Q-084-9 | Test figé BUG-067 modifié (600 → 725 mg, dans la zone) : légitime, la fiche BUG-067 demandait « au moins aussi proche » ; nom du test devenu faux (`ProposalSodiumPropertiesTest.kt:287`) | relecture | OK (renommage conseillé) |
| Q-084-10 | `ENGINE_VERSION` gardée à 6 : aucune valeur par défaut ne change (ADR 006) ; plan calculé seulement sur « Proposer un plan » puis enregistré | relecture | OK |
| Q-071-1 | Cas n° 1 de BUG-042, eau salée à 0 en stock : même plan, même raison dédiée qu'avec un stock suffisant (052) | `ProposalBug084QaTest` | OK (point PO : la raison parle d'une boisson hors stock) |
| Q-071-P1 | Propriété : raison dédiée ⇒ sodium sous la zone, au moins deux boissons en favori, jamais avec la raison générique | `ProposalBug084QaTest` | OK |
| Q-071-P2 | Propriété (052) : un stock qui ne change pas le plan ne change pas la raison sodium | `ProposalBug084QaTest` | OK |
| Q-071-2 | Sans boisson salée en favori (ISO ta, eau plate, barre salée 100 mg ; 3 h) : la raison ne doit pas parler de « ta boisson salée » | `ProposalBug084QaTest` (`@Disabled`) | **KO : BUG-090** (raison dédiée affichée) |
| Q-071-P3 | Propriété : raison dédiée ⇒ au moins un favori boisson salé | `ProposalBug084QaTest` (`@Disabled`) | **KO : BUG-090** |
| Q-071-3 | Texte tutoyé exact, « 2 » lu dans `maxSolidsPerHourForDrinkSwap` (3 ⇒ « plus de 3 gels ») | `FuelingViewModelTest` | OK |
| Q-084-11 | `spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` | Gradle | OK : engine 405 tests (2 ignorés : BUG-090), app 975 (53 ignorés, relancés avec `--rerun`), data 158 (1 ignoré), réseau 70 ; 0 échec ; couverture moteur 98,5 % (16 314 / 16 568) |

### 43.2 Non vérifié
- Aucun essai sur le S25 (parcours manuels des fiches BUG-084 et BUG-071), aucune capture de la nouvelle raison.
- Validation métier par le PO : priorité « eau + barre salée » sur une boisson d'effort aux mêmes glucides (BUG-084) ; libellé de la raison dédiée (BUG-071).

## 44. Pages « Comment c'est calculé » et « À propos » (019) — revue et QA

Stratégie :
- textes : chaque phrase de la page Méthode confrontée au moteur v6 (`PlanComposer`, `HydrationCalculator`, `IntakeScheduler`) ; valeurs lues dans `MethodFacts` ; test qui refuse tout chiffre hors des paramètres (exceptions listées) ;
- attributions : relevé `:app:dependencies --configuration releaseRuntimeClasspath`, contenu des jars repaquetés (Tink, OkHttp) et de l'APK, comparaison avec `Attributions.LIBRARIES` ; avis MIT de SLF4J comparé au `LICENSE.txt` du jar ;
- cas limites : téléphone sans navigateur, police à 200 %, cibles ≥ 48 dp.

### 43.1 Cas de test

| ID | Vérification | Moyen | Résultat (01/12/2026) |
|---|---|---|---|
| Q-019-1 | Sections, valeurs du moteur dans les phrases, exemple vélo calculé, 13 sources, version, retour | `AboutMethodScreensTest` | OK |
| Q-019-2 | Faits = paramètres v6 ; suivent des paramètres modifiés ; pas d'exemple si les paramètres le refusent ; pourcentages, « 10, 15 ou 20 » | `MethodFactsTest` | OK |
| Q-019-3 | Aucun chiffre en dur dans les phrases (hors « de 1 à 10 », « 1 km », durées d'exemple) | `MethodAboutQaTest` | OK |
| Q-019-4 | À propos : versions, avertissement, Open-Meteo CC BY 4.0, Intervals.icu, Material Icons Apache 2.0, bibliothèques, avis SLF4J, 6 liens ≥ 48 dp vers la bonne URL | `AboutMethodScreensTest` | OK |
| Q-019-5 | Sans navigateur (`ActivityNotFoundException` sur chaque lien) : pas de plantage, écran toujours affiché | `MethodAboutQaTest` | OK |
| Q-019-6 | Police à 200 % : liens ≥ 48 dp, avis SLF4J et dernière section de la Méthode atteignables | `MethodAboutQaTest` | OK |
| Q-019-7 | Tutoiement, aucun « Bike Fuel » | `AboutMethodScreensTest` + recherche dans `app/src/main` | OK |
| Q-019-8 | Réglages → « Comment c'est calculé » → retour | `FuelAppTest`, `AboutMethodScreensTest` | OK |
| Q-019-9 | « Si même 250 mL dépassent l'eau conseillée, aucune boisson » : 45 min, sueur moyenne, 20 °C ⇒ 250 mL proposés pour 225 mL conseillés (maximum 360 mL) | `MethodAboutQaTest` (comportement moteur) + relecture | **KO texte : BUG-085** |
| Q-019-10 | « Sodium entre 200 et 1 500 mg/h » : 1 h, profil léger, très facile, 0 °C ⇒ moins de 200 mg/h | `MethodAboutQaTest` | **KO texte : BUG-085** |
| Q-019-11 | Licences = dépendances release : Protocol Buffers (BSD 3-Clause, DataStore et Tink) et Public Suffix List (MPL 2.0, OkHttp) absentes | Gradle + APK | **KO : BUG-086** |
| Q-019-12 | Avis MIT de SLF4J identique au `META-INF/LICENSE.txt` de `slf4j-api-2.0.19.jar` | comparaison manuelle | OK |
| Q-019-13 | `spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` | Gradle | OK : appli 996 (53 ignorés), moteur 386 (1 ignoré), data 158 (1 ignoré), réseau 70 ; 0 échec ; lint 0 erreur |

### 43.2 Non vérifié
- Aucun essai sur le S25 (ouverture réelle des liens, lecture en plein soleil, défilement).
- Bibliothèques repaquetées autres que celles de Tink et d'OkHttp.

## 45. Finitions : accessibilité minimale, performance, hors ligne (020) — revue et QA

Stratégie :
- performance : mesures JVM (médiane et 95e centile après échauffement, jamais le pire essai), lancées 3 fois de suite pour vérifier la stabilité ; la preuve sur appareil reste manuelle (démarrage à froid, `scripts/cold-start.sh`) ;
- accessibilité minimale (décision du porteur du 28/11/2026) : audit automatique de l'arbre sémantique de toutes les fenêtres (libellés, cible de mise en page ≥ 48 dp), en clair et en sombre ; contrastes calculés sur les paires de couleurs réellement utilisées ; garde-fou des couleurs en dur ;
- hors ligne : vrais clients HTTP sur un moteur qui lève `UnknownHostException`, avec une tentative vérifiée par service ;
- cas limites : machine chargée (suite complète en parallèle), dialogues et menus (fenêtres à part), éléments semi-transparents (composition alpha), plan de 40 lignes.

### 45.1 Cas de test

| ID | Vérification | Moyen | Résultat (01/12/2026) |
|---|---|---|---|
| Q-020-1 | Recalcul des jauges, 40 lignes, 8 h, 3 jauges : médiane ≤ 10 ms, p95 ≤ 100 ms | `GaugeRecalculationPerformanceTest` ×3 | OK (médiane 0,02-0,03 ms) |
| Q-020-2 | « Proposer un plan », 40 favoris : médiane ≤ 100 ms | `GaugeRecalculationPerformanceTest` ×3 | OK (médiane 7,9 ms, pire 12,2 ms) |
| Q-020-3 | « + / − » de l'écran Ravito (ViewModel réel, Room, JSON d'état) : médiane et p95 ≤ 100 ms ; chaque appui recalcule | `FuelingRecalculationPerformanceTest` ×3 | OK (médiane 0,05-0,07 ms) |
| Q-020-4 | Audit des 20 écrans de l'appli réelle + premier lancement, clair et sombre | `AccessibilityAuditTest` | OK après BUG-092 (instable avant) |
| Q-020-5 | Menu « Ajouter », planning de la semaine, dialogues « Supprimer la séance » et « Effacer les horaires », clair et sombre | `AccessibilityAuditExtraScreensTest` | OK |
| Q-020-6 | L'audit trouve un bouton sans libellé et une cible de 24 dp, y compris dans un dialogue ; une marge avant le clic compte (limite documentée) | `AccessibilityAuditRulesTest` | OK |
| Q-020-7 | Calcul WCAG : 21:1, 1:1, #767676 4,54:1, #777777 4,48:1, #595959 7,00:1, blanc 50 % sur noir | `ThemeContrastTest` | OK |
| Q-020-8 | 218 paires (schéma M3, pont, palette, barres de zones, pastilles des produits, séance en cours) ≥ 4,5:1 ou 3:1 | `ThemeContrastTest` | OK |
| Q-020-9 | Barre neutre du profil d'une séance à venir ≥ 3:1 | `ThemeContrastTest` (`@Ignore`) | **KO : BUG-091** (1,78:1 clair, 2,22:1 sombre) |
| Q-020-10 | Aucune couleur en dur hors thème (toutes les écritures de `Color`), aucune mise en page XML, pictogrammes teintables | `HardcodedColorsGuardTest` | OK (2 exceptions justifiées) |
| Q-020-11 | Parcours complet sans réseau ; météo **et** Intervals.icu tentés ; messages clairs et tutoyés | `OfflineJourneyTest` | OK |
| Q-020-12 | `cold-start.sh` : médiane paire/impaire, `TotalTime` avec fins de ligne `\r`, exécutable, aucun secret | faux `adb` + relecture | OK |
| Q-020-13 | `spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` | Gradle (2 passages `--rerun-tasks`) | OK : appli 1 020 (54 ignorés), moteur 407, data 158 (1 ignoré), réseau 70 ; 0 échec ; lint 0 erreur |

### 45.2 Non vérifié
- Démarrage à froid sur le S25 et sur un émulateur milieu de gamme (ENF-9) : protocole de la fiche 020.
- Batterie sur 6 h (ENF-8) et essai réel en mode avion (ENF-2) : porteur.
- Recalcul des jauges sur ART (téléphone) : seulement l'ordre de grandeur, déduit de la JVM.
- Lecture en plein soleil, gants : hors audit automatique.

## 46. Conseil « ajoute de l'eau à tes favoris » (055) — revue et QA

Stratégie :
- CA3 par différentiel : le moteur du ticket est comparé à `LegacyPlanComposerTicket055` (copie figée de `PlanComposer` de develop, d917390) sur 3 000 tirages (0 à 6 favoris, 20 min à 10 h, 20 °C ou 38 °C, sans estimation hydratation une fois sur 8, stock limité une fois sur deux). Lignes, totaux, jauges et raisons doivent être identiques, au conseil près ;
- cas limites ciblés, avec les favoris du constat de BUG-082 (identifiants numériques comme dans l'appli) : chaleur, sortie longue et très longue, plusieurs boissons sucrées, eau plate seule en stock, aucun favori, pas de cible de glucides, favori utile à 0 en stock ;
- le conseil doit être **tenu** : on ajoute une vraie eau plate (500, 750, 1 000 mL) aux favoris et on regarde si le plan change ;
- performance : pire cas du conseil (40 favoris sans eau plate, stock renseigné, 8 h à la chaleur), médiane comparée au seuil de 100 ms du ticket 020 et au moteur d'avant ;
- appli : tests Robolectric du développeur (`FuelingPlainWaterAdviceTest`, texte tutoyé exact).

### 46.1 Cas de test

| ID | Vérification | Moyen | Résultat (01/12/2026) |
|---|---|---|---|
| Q-055-1 | CA3 : plan, totaux, jauges et autres raisons identiques au moteur d'avant ; conseil au plus une fois, en dernier, seulement sans eau plate, avec une boisson sucrée au plan, une jauge glucides ou sodium hors zone et une estimation hydratation (3 000 tirages) | `ProposalPlainWaterAdviceQaTest` | OK |
| Q-055-2 | Chaleur (38 °C, 80 %, sueur abondante), 1 h à 30 g/h : ISO ta sodium 750 mL, sodium sous la zone, conseil ; avec une EAU de 750 mL, le plan change et le conseil disparaît | `ProposalPlainWaterAdviceQaTest` | OK |
| Q-055-3 | Chaleur, 1 h 30, boissons sucrées seules en favori, glucides dans la zone : pas de conseil | `ProposalPlainWaterAdviceQaTest` | OK |
| Q-055-4 | Sortie longue, 6 h à 20 °C, 70 g/h : glucides et sodium dans la zone, pas de conseil | `ProposalPlainWaterAdviceQaTest` | OK |
| Q-055-5 | Très longue sortie à la chaleur, 10 h à 80 g/h : plan identique au moteur d'avant (11 L), conseil une seule fois, en dernier | `ProposalPlainWaterAdviceQaTest` | OK (mais conseil non tenu : BUG-093) |
| Q-055-6 | Plusieurs boissons sucrées (ISO ta, ISO ta sodium, Tailwind 500 mL) + Gaume, 55 min : Tailwind ½, jauges hors zone, aucune eau plate n'aiderait : pas de conseil | `ProposalPlainWaterAdviceQaTest` | OK |
| Q-055-7 | Plusieurs boissons sucrées, 3 h : glucides dans la zone, pas de conseil | `ProposalPlainWaterAdviceQaTest` | OK |
| Q-055-8 | Eau plate seule en stock (autres favoris à 0) : EAU 250 mL, pas de conseil | `ProposalPlainWaterAdviceQaTest` | OK |
| Q-055-9 | Eau plate seule en favori : `NO_CARB_FAVORITE`, pas de conseil | `ProposalPlainWaterAdviceQaTest` | OK |
| Q-055-10 | Favori utile (gel salé) à 0 en stock : pas de conseil ; 1 en stock : conseil ; même plan | `ProposalPlainWaterAdviceQaTest` | OK |
| Q-055-11 | Boissons sucrées à 0 en stock : pas de boisson sucrée au plan, pas de conseil | `ProposalPlainWaterAdviceQaTest` | OK |
| Q-055-12 | Aucun favori : plan vide, `NO_DRINK_FAVORITE`, `NO_CARB_FAVORITE`, `NO_SODIUM_FAVORITE`, pas d'erreur ; solides seulement : pas de conseil | `ProposalPlainWaterAdviceQaTest` | OK |
| Q-055-13 | Pas de cible de glucides (0 g/h) : boissons sucrées écartées, pas de conseil | `ProposalPlainWaterAdviceQaTest` | OK |
| Q-055-14 | Performance, pire cas du conseil (40 favoris, stock, 8 h chaleur, conditions 1 à 4 réunies) : médiane ≤ 100 ms | `ProposalPlainWaterAdviceQaTest` ×3 | OK : médiane 54,7 / 55,2 / 55,2 ms (moteur d'avant 31,3 / 32,9 / 31,8 ms, soit + 70 %) ; `GaugeRecalculationPerformanceTest` inchangé (5,2-6,6 ms) |
| Q-055-15 | Conseil tenu : 2 h à la chaleur, 60 g/h ; après ajout d'une EAU de 750 mL, le plan doit changer | `ProposalPlainWaterAdviceQaTest` (`@Disabled`) | **KO : BUG-093** (même plan) |
| Q-055-16 | Mesure : plan inchangé après le conseil, avec une eau de 500 / 750 / 1 000 mL (3 000 tirages, 370 conseils) | `ProposalPlainWaterAdviceQaTest` | 152 / 83 / 0 fois (BUG-093) |
| Q-055-17 | Eau minérale (5 mg / 500 mL) en favori, 45 min, 30 g/h : pas de conseil « ajoute de l'eau » | `ProposalPlainWaterAdviceQaTest` (`@Disabled`) | **KO : BUG-094** |
| Q-055-18 | Appli : texte tutoyé exact (Q-055-A1), EAU à 0 en stock (Q-055-A2), texte distinct des autres | `FuelingPlainWaterAdviceTest`, `FuelingViewModelTest` | OK |
| Q-055-19 | `spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` | Gradle | OK : moteur 438 (2 ignorés : BUG-093, BUG-094), appli 1 022 (53 ignorés), data 158 (1 ignoré), réseau 70 ; 0 échec ; lint 0 erreur ; couverture moteur 98,5 % |

### 46.2 Non vérifié
- Parcours manuel sur le S25 et capture de la raison.
- Temps de « Proposer un plan » sur ART : sous JVM, le pire cas passe de ~ 32 à ~ 55 ms ; avec le facteur 10 à 30 du ticket 020, il dépasserait 100 ms sur téléphone (le moteur d'avant aussi). À mesurer sur le S25.
- Justesse métier du conseil (quand le donner) : recette PO.

### 46.3 Après correction (developpeur, 01/12/2026)
Les corrections sont la recette PO (trois variantes, « eau plate », gain d'au moins 25 %), BUG-093 (eau fictive de 500 mL rangée comme une vraie eau) et BUG-094 (eau plate : 0 g et 50 mg/L au plus). Détail dans la fiche 055.

| ID | Nouveau résultat |
|---|---|
| Q-055-2 | Plus de conseil : l'eau plate ne réduirait l'écart du sodium à sa zone que de 11 % (moins de 25 %) |
| Q-055-5 | Plus de conseil : une eau plate ne change pas le plan |
| Q-055-14 | Médiane 17 ms (moteur d'avant : 33 ms), grâce aux totaux gardés en mémoire dans `ProposalState` |
| Q-055-15 | Réactivé, OK : 2 h à la chaleur, pas de conseil, et le plan est le même avec une eau de 500 ou 750 mL. Nouveau test : conseil tenu avec une EAU de 500 mL (55 min) |
| Q-055-16 | Plan inchangé après le conseil : 0, 0 et 0 fois sur 148 (eau de 500, 750 et 1 000 mL). Le test vérifie 0 pour 500 mL |
| Q-055-17 | Réactivé, OK |
| Q-055-18 | Appli : variante « sodium » (Q-055-A1), conseil suivi avec une EAU de 500 mL (Q-055-A3), les trois textes (Q-055-A4), eau minérale (Q-055-A5) |
| Q-055-19 | OK : moteur 439 tests (0 ignoré), appli 1 025 (53 ignorés), données 158 (1 ignoré), réseau 70 ; 0 échec |

## 47. Replanifier une séance « Pas démarrée » (053) — revue et QA

Stratégie :
- logique pure (`ReplanForm`) : jour, heure, départ futur seulement, minuit, heure d'été / d'hiver (Europe/Paris) ;
- `SessionReplanner` sur Room en mémoire : même id, plan et prises gardés, historique (CA6), Intervals.icu (CA5), météo `AUTO` contre manuelle, prévision indisponible (réseau, position non autorisée, hors horizon), séance sans plan, profil modifié, double replanification ;
- ViewModel : `SavedStateHandle` (mort du processus pendant le choix, la confirmation et après la réussite), séance supprimée ou démarrée entre-temps ;
- Compose (Robolectric) : bouton ≥ 48 dp avec libellé, puces, calendrier Material 3, mentions, confirmation, échec, état « en cours ».

### 47.1 Cas de test

| ID | Vérification | Moyen | Résultat (01/12/2026) |
|---|---|---|---|
| Q-053-1 | CA1 : « Replanifier » (≥ 48 dp, libellé « Replanifier la séance : … ») seulement sur une séance « Pas démarrée », sous « Enregistrer comme faite » | `ReplanScreenTest` | OK |
| Q-053-2 | CA2 : Aujourd'hui / Demain / Autre date (calendrier M3, jours passés non sélectionnables), heure ; heure passée refusée avec message | `ReplanFormTest`, `ReplanViewModelTest`, `ReplanScreenTest` | OK |
| Q-053-3 | CA2 : date du calendrier devenue passée après minuit ; « Demain » relu par rapport au jour courant | `ReplanFormTest` | OK |
| Q-053-F1/F2 | Heure d'été : 02:30 le 28/03/2027 ⇒ 03:30 ; heure d'hiver : 02:30 le 25/10/2026 ⇒ première occurrence (UTC+2) | `ReplanFormTest` | OK |
| Q-053-F3 | Proposition initiale : heure d'origine sans secondes ; heure égale à maintenant ⇒ demain | `ReplanFormTest` | OK |
| Q-053-4 | CA3 / CA6 : même id, une seule séance, plan et décalages des prises gardés ; sort de l'historique, y revient si de nouveau manquée | `SessionReplannerTest` | OK |
| Q-053-R5 | Deux replanifications de suite : une seule séance, dernier départ, prises gardées | `SessionReplannerTest` | OK |
| Q-053-5 | CA5 : séance Intervals.icu, origine / id externe / nom gardés, toujours reliée à l'événement (`savedIntervalsSessions`), pas de doublon ; aucun client Intervals dans le replanificateur | `SessionReplannerTest`, lecture du code | OK |
| Q-053-6 | CA4 : météo `AUTO` récupérée, confirmation avant d'effacer les horaires si les cibles changent ; même prévision ou cibles inchangées ⇒ horaires gardés | `SessionReplannerTest`, `ReplanViewModelTest` | OK |
| Q-053-7 | CA4 : prévision indisponible (réseau) ⇒ valeurs gardées, météo manuelle | `SessionReplannerTest` | OK |
| Q-053-R1 | CA4 : position non autorisée ⇒ aucun appel, valeurs gardées (« Prévision indisponible ») | `SessionReplannerTest` | OK |
| Q-053-R2 | CA4 : départ hors horizon (30 jours) ⇒ aucun appel, valeurs gardées | `SessionReplannerTest` | OK |
| Q-053-8 | CA4 : météo manuelle inchangée, aucun appel réseau | `SessionReplannerTest` | OK |
| Q-053-R3 | Séance sans plan ni prises, cibles changées : replanifiée sans confirmation | `SessionReplannerTest` | OK |
| Q-053-R4 | Profil modifié (transpiration abondante), météo manuelle : confirmation demandée ; texte de la confirmation | `SessionReplannerTest`, `ReplanScreenTest` Q-053-S3 | OK après correction de **BUG-095** (le texte accusait la météo) |
| Q-053-R6 | FTP retirée du profil, séance en IF : replanifiée en silence en mode « niveau » | `SessionReplannerTest` (constat) | **Constat : BUG-096** (à décider) |
| Q-053-9 | CA7 : choix, erreur, confirmation conservés à la mort du processus ; « Annuler » ne modifie rien | `ReplanViewModelTest` | OK |
| Q-053-V1 | CA7 : message final conservé à la mort du processus, rendu une seule fois | `ReplanViewModelTest` | OK |
| Q-053-V2 | Séance supprimée entre-temps : « Cette séance n'existe plus », rien créé ; Valider désactivé, Annuler actif (Q-053-S1) | `ReplanViewModelTest`, `ReplanScreenTest` | OK |
| Q-053-V3 | Actions ignorées tant que le choix est fermé | `ReplanViewModelTest` | OK |
| Q-053-S2 | Pendant l'enregistrement : puces, Annuler et Valider désactivés, « Replanification… » ; pas de mention météo pour une météo manuelle | `ReplanScreenTest` | OK |
| Q-053-10 | Séance démarrée entre-temps : refus | `ReplanViewModelTest`, `SessionReplannerTest` | OK |
| Q-053-11 | CA7 : textes au tutoiement dans `strings_replan.xml`, aucune couleur en dur (palette du thème) | lecture | OK |
| Q-053-12 | `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` | Gradle | OK : appli 1 063 tests (53 ignorés), données 158 (1 ignoré), moteur 439 ; 0 échec ; lint 0 erreur |

### 47.2 Non vérifié
- Parcours manuel sur le S25 (Toast, clavier de l'heure, calendrier, retour à la liste, accueil « Séances prévues »).
- CA3 « réapparaît sur l'accueil » : vérifié par la requête de l'accueil (`PLANNED` depuis le début du jour, triées, limitées à `MAX`) et par la base, pas par un test de l'écran d'accueil.
- Synchronisation réelle Intervals.icu (CA5) : vérifiée par lecture de l'import du 022 et par `savedIntervalsSessions`, pas contre le service.
- Prévision réelle Open-Meteo pour le nouveau départ (faux fournisseurs en test).

## 48. Thème J, couleurs (056) — revue et QA

Stratégie :
- valeurs : chaque rôle du `ColorScheme` et de `FuelPalette` comparé aux §1.1 et §1.2 de `docs/design/024-j-specs.md`, en clair et en sombre, et la palette fixe de la séance en cours ;
- contrastes : paires texte / fond (≥ 4,5:1) et pictogrammes (≥ 3:1) du schéma, de la palette et de la séance en cours ; paires décoratives mesurées sans seuil ; en plus, paires réellement posées par les écrans hors du schéma standard (cartes `Card()` par défaut sur `surfaceContainerHighest`, cartes tonales `secondaryContainer`) ;
- mode : `FuelTheme()` sans paramètre sous le qualificatif Robolectric `night` / `notnight` (mode du téléphone), bascule du mode en cours d'exécution ;
- rôles dérivés (hypothèses du développeur) figés par test ; aucune couleur en dur (`HardcodedColorsGuardTest`, relecture des `res/values*`) ;
- non-régression : suite complète, dont `AccessibilityAuditTest` en clair et en sombre.

### 48.1 Cas de test

| ID | Vérification | Moyen | Résultat (01/12/2026) |
|---|---|---|---|
| Q-056-1 | CA1 : `LightColors`, `DarkColors`, `PaletteMaterialTheme`, `HistoryTheme` supprimés ; schéma construit en entier depuis la palette (`toColorScheme`) | lecture, `grep` | OK |
| Q-056-2 | CA1 : aucune couleur en dur dans le Kotlin hors `ui/theme` (liste d'exceptions vide) | `HardcodedColorsGuardTest` | OK |
| Q-056-3 | CA1 : couleurs des ressources XML | relecture `res/values*` | **BUG-098** : fond de l'écran de démarrage resté au bleu provisoire (à décider) |
| Q-056-4 | CA2 : rôles du schéma (§1.1) et de la palette (§1.2), clair et sombre | `ThemeValuesTest` | OK |
| Q-056-5 | Rôles dérivés : `surfaceTint` = fond (pas de teinte d'élévation), `secondary` = `primary`, `surfaceVariant` = piste, `scrim` noir, `onError`, `inversePrimary` | `ThemeJQaTest` › `derived Material 3 roles follow the palette` | OK |
| Q-056-6 | Toutes les couleurs du schéma et des trois palettes sont opaques | `ThemeJQaTest` › `every scheme and palette color is opaque` | OK |
| Q-056-7 | CA3 : 227 paires AA du schéma, de la palette et de la séance en cours ; paires décoratives listées à part | `ThemeContrastTest` | OK (0 sous le seuil) |
| Q-056-8 | CA3 : cartes `Card()` par défaut (`surfaceContainerHighest`) : `onSurface`, `onSurfaceVariant`, `primary`, `error` | `ThemeJQaTest` › `text on default and tonal cards meets AA` | OK (≥ 5,19:1) |
| Q-056-9 | CA3 : carte tonale de la séance Intervals.icu appliquée, texte d'erreur « À compléter : … » | idem | **BUG-097** : 4,08:1 en sombre ; corrigé (carte `surfaceContainer`, 6,7:1) ; garde-fou `applied Intervals card does not put error text on the tonal container` |
| Q-056-10 | CA4 : séance en cours sur `#000000` (palette fixe, `MainScaffold`), boutons et textes de l'écran lus dans `LiveSessionPalette` (aucun rôle Material 3 par défaut) | `ThemeValuesTest`, lecture de `LiveSessionScreen.kt` | OK ; icônes claires de la barre d'état : non couvert par un test (voir 48.2) |
| Q-056-11 | CA5 : citron absent en clair (`primary`, `accentText`, `onContainerAccent`, accent produit par défaut) | `ThemeValuesTest` | OK |
| Q-056-12 | CA5 : aucun rôle de contenu du schéma clair ne vaut le citron ; il n'est posé que sur le charbon (`onPrimary` / `primary`, `inversePrimary` / `inverseSurface`) ; usages de `onPrimary` dans les écrans tous sur `primary` | `ThemeJQaTest` › `no light content role is lime…`, lecture | OK |
| Q-056-13 | CA6 : `FuelTheme(darkTheme = true/false)` | `ThemeValuesTest` | OK |
| Q-056-14 | CA6 : `FuelTheme()` suit le mode du téléphone (qualificatifs `night` / `notnight`) | `ThemeJQaTest` › `default theme is … mode` | OK |
| Q-056-15 | Changement de mode en cours d'exécution : palette et schéma suivent | `ThemeJQaTest` › `switching mode at runtime…` | OK |
| Q-056-16 | Tests modifiés hors liste : `PlannedStepButtonsTest` (valeur attendue de `inTarget` sombre `#5BE38A`, contraste toujours vérifié) ; `UpcomingDoneTest` (écart de teinte ignoré pour les couleurs quasi neutres, égalité toujours vérifiée, `inTarget` ajouté) | lecture | Légitimes : la teinte d'un gris n'a pas de sens ; aucune régression masquée |
| Q-056-17 | CA7 : suite complète, `AccessibilityAuditTest` clair et sombre, aucun texte modifié | Gradle | voir Q-056-18 |
| Q-056-18 | `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` | Gradle | OK : appli 1 080 tests (57 ignorés), données 158 (1 ignoré), moteur 439 ; 0 échec ; lint 0 erreur (5 avertissements) |

### 48.2 Non vérifié
- Rendu sur le S25 en clair et en sombre (captures Robolectric seulement) et accord du porteur, à faire avant le merge.
- Icônes claires de la barre d'état pendant la séance en cours en mode clair (`LiveSessionRoute`, inchangé, sans test JVM) : à voir sur le S25.
- Écran de démarrage (BUG-098) : non testable en JVM.
- Hors périmètre, noté au ticket 066 : jauges du Ravito « Sous la cible » en ambre (`tertiary`) et « Dans la cible » en `primary` au lieu de `below` / `inTarget`.

## 49. Thème J : typographie, police, dimensions, formes (057) — revue et QA

Stratégie :
- jetons (JVM) : valeurs du §1.3 à §1.7 relues une à une contre la spécification (`ThemeJTokensTest`) ;
- police : fichier comparé à la source officielle (empreinte git et taille de `ofl/googlesansflex` au commit noté dans la fiche), texte de la licence comparé octet par octet à `OFL.txt` ;
- rendu (Robolectric, graphisme natif) : police, graisse et arrondi visibles (`FontRenderingTest` + planche regardée à l'œil) ;
- non-troncature à 200 % avec la nouvelle police, sur l'écran le plus étroit (360 dp) : tous les textes de l'accueil, du résultat (16 h, 42 °C, 90 % d'humidité : grands nombres), de la séance en cours (10 h), des réglages et de « À propos » (`ThemeJTextOverflowQaTest`, nouveau) : ni « … », ni débordement de la boîte, ni mot coupé au milieu. Chaque défaut trouvé est comparé à la typographie Material par défaut (état avant 057) pour séparer régression et défaut préexistant.

### 49.1 Cas de test

| ID | Vérification | Moyen | Résultat (01/12/2026) |
|---|---|---|---|
| Q-057-1 | CA1 : deux familles du même fichier, `ROND` 0 (texte) / 100 (titres, chiffres), une `Font` par graisse ; `tnum` sur les 8 styles de chiffres, pas sur le texte | `ThemeJTokensTest` | OK |
| Q-057-2 | CA2 : tailles, interlignes, graisses du §1.3 ; styles non cités alignés ; rien sous 14 sp sauf `labelSmall` (12) | `ThemeJTokensTest`, relecture du tableau | OK |
| Q-057-3 | CA3 : `FuelDimens` (§1.5, + §1.6), `FuelShapes` (§1.4 sans formes de nutriment), `Shapes` M3 8/10/16/24/36, `FuelMotion` 150/200/300 et échelle 0 ⇒ 0 ms | `ThemeJTokensTest` | OK |
| Q-057-4 | CA4 : licence dans l'APK (`res/raw`), identique à `OFL.txt` officiel ; section « Police » dans « À propos », liens ≥ 48 dp vers la police et la licence | `AboutFontTest`, `diff` avec la source | OK |
| Q-057-5 | Police non modifiée : empreinte `1d8d8ae5…`, 3 910 784 octets, identiques à `google/fonts` (commit `fa826bb`) | `git hash-object`, API GitHub | OK |
| Q-057-6 | CA5 : aucun fichier Gradle modifié ; APK debug après | `git diff --stat`, taille de l'APK | OK (voir 49.2) |
| Q-057-7 | CA8 : rendu Robolectric (système ≠ 400 ≠ 800 ≠ 800 arrondi) ; planche regardée : police, graisse, arrondi corrects | `FontRenderingTest` | OK |
| Q-057-8 | Accueil à 200 %, 360 dp : aucun texte abîmé | `ThemeJTextOverflowQaTest` | OK |
| Q-057-9 | Résultat à 200 %, 360 dp, 16 h et 42 °C (« 18 350 mL au total »…) | `ThemeJTextOverflowQaTest` | OK |
| Q-057-10 | Réglages et « À propos » (texte de la licence compris) à 200 %, 360 dp | `ThemeJTextOverflowQaTest` | OK |
| Q-057-11 | Séance en cours à 200 %, 360 et 411 dp | `ThemeJTextOverflowQaTest` (ignoré) | **BUG-100** (« Glucides », « Pause », « Terminer » coupés ; préexistant, même constat sans 057) |
| Q-057-12 | Tests de mise en page existants avec la nouvelle police (`FeedbackLabelsWrapQaTest`, `PlannedStepButtonsWrapQaTest`, `ScheduleTimelineLayoutQaTest`, `CardButtonLayoutTest`) | Gradle | OK |
| Q-057-13 | Séparateur de milliers U+202F lisible | capture accueil | **BUG-101** (mineure, à décider au kit 058 à 060) |
| Q-057-14 | Textes au tutoiement, accessibilité minimale (liens 48 dp), aucune dépendance ajoutée | lecture, `AboutFontTest` | OK |
| Q-057-15 | `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` | Gradle | voir 49.2 |

### 49.2 Mesures et non vérifié
- Suite complète : vert : appli 1 084 tests (58 ignorés, dont les captures et Q-057-11), données 158 (1 ignoré), moteur 439 ; 0 échec. Lint : 5 avertissements, tous préexistants, aucun dans les fichiers du 057. APK debug mesuré ici : 48 769 979 octets (la fiche note 49 721 192 ; écart lié à l'état du build, la police compressée pèse 1,8 Mo dans l'APK).
- CA6 (démarrage à froid ≤ 2 s sur le S25) : **à faire sur appareil** (`adb shell am start -W -n app.fuel/.MainActivity`, `TotalTime`).
- Rendu de l'arrondi sur le S25 et en API 28 (émulateur) : non vérifié ici.
- Les 43 tailles en `sp` écrites en dur (chrono, compte à rebours…) gardent la police du système : hors périmètre (061 et tickets d'écran).

## 50. Garde-fou des valeurs visuelles en dur (061) — revue et QA

Stratégie :
- règles (JVM) : `VisualTokenRules` appliqué à des textes d'exemple : chaque motif interdit signalé avec fichier et ligne ; aucun faux positif dans les commentaires (ligne, bloc, KDoc, imbriqués), les chaînes (simples, brutes, `\$` échappé, guillemet échappé, caractères `'\''`, `'A'`), les gabarits contenant des chaînes, les identifiants qui contiennent les motifs (`spacing`, `whiteColor`, `fontFamilyName`…) ; le code des gabarits `${…}` reste contrôlé (`VisualTokensGuardTest`, `VisualTokensGuardQaTest`) ;
- vrai code (mutations manuelles, annulées) : un `16.sp` et un `Color(0xFF…)` ajoutés à `home/HomeScreen.kt` ; l'importation `sp` retirée de `home/UpcomingSection.kt` (exception devenue inutile).

### 50.1 Cas de test

| ID | Vérification | Moyen | Résultat (01/12/2026) |
|---|---|---|---|
| Q-061-1 | CA1 : `16.sp`, `1.5.sp`, `20f.sp`, `16 .sp`, `Color(0x…)` (même sur plusieurs lignes), `Color.Black/White`, `Color . White`, `FontFamily(`, importation `unit.sp` (y compris `as`), `PaletteMaterialTheme` signalés avec fichier et ligne | `VisualTokensGuardTest`, `VisualTokensGuardQaTest` | OK |
| Q-061-2 | CA1 sur le vrai code : `16.sp` + `Color(0xFF112233)` dans `HomeScreen.kt` → échec « `home/HomeScreen.kt:3 : import …sp`, `:645 : 16.sp`, `:646 : Color(0x` » précédé du rappel R1 | mutation manuelle | OK |
| Q-061-3 | CA2 : commentaires, chaînes, `\$` échappé, guillemets échappés, caractères, gabarits imbriqués, identifiants proches, `dp`, `Color.Unspecified/Transparent`, `…typography.….fontFamily` : rien de signalé | idem | OK |
| Q-061-4 | Code dans un gabarit `${…}` (chaîne simple ou brute, `if` dans le gabarit) et après un guillemet échappé : signalé | `VisualTokensGuardQaTest` | OK |
| Q-061-5 | CA3 : `UpcomingSection.kt` sans son importation `sp` → « exception devenue inutile … (ticket 064) » ; fichier renommé ou supprimé → idem (`scanned[it]` nul) | mutation manuelle, lecture | OK |
| Q-061-6 | Liste d'exceptions = relevé réel (5 fichiers, tickets 063, 064, 067, 070 ; les mêmes que la fiche) | test vert + `grep` | OK |
| Q-061-7 | Faux négatifs : `TextUnit(…, TextUnitType.Sp)`, `FontFamily.Monospace/Serif/…`, `Color(0X…)` | `VisualTokensGuardQaTest` | **BUG-102** (mineure, corrigé en QA) |
| Q-061-8 | CA4 : dans `:app:testDebugUnitTest` (tâche `test` de la CI) ; durée 0,25 s + 0,06 s | rapport JUnit | OK |
| Q-061-9 | `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` | Gradle | OK (voir 50.2) |

### 50.2 Mesures et non vérifié
- Suite complète : vert : appli 1 112 tests (62 ignorés), données 158 (1 ignoré), moteur 439 ; 0 échec. Lint : 5 avertissements préexistants.
- Couleurs par composantes (`Color(red = …)`, `Color.Red`…) : contrôlées par `HardcodedColorsGuardTest` (020), pas par ce garde-fou. Importation joker `unit.*` : refusée par ktlint. `.em` et `FontFamily.Default` : permis.
- Une exception couvre **tout** le fichier : un motif d'un autre type ajouté dans un fichier listé (ex. une couleur dans `LiveSessionScreen.kt`) n'est pas signalé par ce test (la couleur l'est par `HardcodedColorsGuardTest`).
- Les jetons de marges, écarts et rayons (`FuelDimens`, `FuelShapes`) ne sont pas contrôlés automatiquement (R1 tolère les `dp`).

## 51. Kit J : formes de nutriment, badges, jauges, pastille de produit (059) — revue et QA

Stratégie :
- logique pure (JVM) : niveau de jauge (0, plein, au-dessus, cible nulle, négative, NaN, infinie, valeurs d'ultra de 24 h), état `Above` décidé par l'appelant, bascule en ligne strictement au-delà de 130 % (1,29 / 1,3 / 1,31 / NaN), nutriment principal (règles du PO dans l'ordre, bornes 5 g / 100 mg, valeurs NaN ou négatives), BUG-101 (sortie réelle de `NumberFormat` français, idempotence, longueur conservée, points de code des constantes) (`NutrientKitTest`, `NutrientKitQaTest`) ;
- tracés : chaînes de la fleur et de la gemme comparées caractère par caractère au §1.4 ; contours rasterisés de 16 à 116 dp (`NutrientShapeTest`) ;
- contrastes (JVM) : chaque paire de couleurs des jauges et badges, en clair et en sombre (`NutrientKitContrastTest`) ;
- Compose (Robolectric, graphisme natif, 360 dp) : mot du nutriment et de l'état, icônes décrites, chiffre une seule fois dans l'arbre ; à 100, 130 et 200 % : aucun texte tronqué, débordant, coupé dans un mot ni entre un nombre et ses milliers ou son unité, y compris avec des valeurs d'ultra (« 12 500 / 18 000 mL ») (`NutrientKitComposeTest`, `NutrientKitComposeQaTest`) ;
- captures regardées : catalogue clair / sombre à 100 et 200 %, **plus 130 %** (variante ajoutée), avant / après des listes produits et ravito.

### 51.1 Cas de test

| ID | Vérification | Moyen | Résultat (01/12/2026) |
|---|---|---|---|
| Q-059-1 | CA1 : tracés identiques au §1.4 ; arche `RoundedCornerShape(50, 50, 14, 14)` ; bornes, sommets et creux ; 16 → 116 dp | comparaison des chaînes, `NutrientShapeTest` | OK |
| Q-059-2 | CA2 : mot du nutriment sous / à côté de chaque badge et jauge ; état = couleur + icône décrite + mot, à chaque taille de badge (36 à 116) ; badge d'état sans état ou `Empty` : ni icône ni mot d'état, nom présent | `NutrientKitComposeTest`, `NutrientKitComposeQaTest` | OK |
| Q-059-3 | CA3 : 0 → vide, réalisé = cible → plein, au-dessus → plein + débord (`Above`) ; cible nulle, négative, NaN, infinie sans plantage ; niveau toujours dans [0, 1] | `NutrientKitTest`, `NutrientKitQaTest` | OK |
| Q-059-4 | CA4 : chiffre sur partie pleine et vide, icône d'état, phrase sur carte et fond, contenu de chaque variante, clair et sombre (AA) | `NutrientKitContrastTest` | OK |
| Q-059-5 | CA5 : 200 %, 360 dp : badges et jauges en ligne, aucune valeur tronquée ; valeurs longues : retour à la ligne seulement autour de « / » | `NutrientKitComposeTest`, `NutrientKitComposeQaTest` | OK |
| Q-059-6 | 130 % (dernière échelle « dans la forme ») : badges 92 / 116 avec « 14 400 mg », « 1 250 mL/h » | `NutrientKitComposeQaTest` | OK |
| Q-059-7 | 130 % : jauges, « / 1 500 mL », « / 1 250 mg », « / 18 000 mL » | `NutrientKitComposeQaTest` (2 tests ignorés), capture `059-kit-clair-130.png` | **BUG-104** (majeure : unité ou nombre rognés par la forme) |
| Q-059-8 | CA6 : `ProductIconDisplayTest`, `ProductIconQaTest`, `ProductAccentColorTest`, `ProductIconScreenTest`, `ThemeContrastTest` verts sans modification ; une forme par `ProductType` ; cas du PO (boisson 0 / 80 g / salée, pastille sans sodium, `OTHER` 0 g / 200 mg et 0 / 0, bornes) | Gradle, `NutrientKitTest` | OK |
| Q-059-9 | CA7 : catalogue clair / sombre, 100 / 200 % ; avant / après produits et ravito | captures regardées | OK (lisibles ; à 100 % la pastille d'état frôle le chiffre « 1 400 », à 130 % elle le touche : noté dans BUG-104) |
| Q-059-10 | Jauge : chiffre dessiné deux fois et découpé au niveau, copie du dessous hors de l'arbre | lecture, `onAllNodesWithText(...).assertCountEquals(1)` | OK |
| Q-059-11 | Animation 300 ms / 0 ms (« Supprimer les animations ») | lecture (`tween(FuelMotion.duration(FILL_MS, échelle système))`) ; `FuelMotion` testé au 057 | non vérifié sur appareil |
| Q-059-12 | BUG-101 : U+202F → U+00A0 à l'affichage seulement, longueur inchangée ; les valeurs transmises par l'appelant restent formatées en français | `NutrientKitQaTest` | OK |
| Q-059-13 | Compatibilité avec develop (061 : garde-fou de `feature/`) : aucun fichier de `feature/` modifié, `git merge-tree` sans conflit de code | git | OK (conflit textuel attendu en fin de `docs/tests.md` : §50 et §51 ajoutés au même endroit) |
| Q-059-14 | Tutoiement, accessibilité minimale, aucune valeur visuelle en dur hors du thème, aucune dépendance | lecture | OK |
| Q-059-15 | `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` | Gradle | OK (voir 51.2) |

### 51.2 Mesures et non vérifié
- Suite complète : vert : appli 1 145 tests (67 ignorés, dont les captures et les 2 tests de BUG-104), données 158 (1 ignoré), moteur 439 ; 0 échec. Lint : avertissements préexistants seulement, aucun dans les fichiers du 059. APK debug : 48 892 039 octets.
- `spotlessApply` réécrit les échappements `' '` / `' '` en caractères littéraux : les constantes restent nommées et commentées, leurs points de code sont vérifiés par `NutrientKitQaTest`.
- Écrans qui n'appellent la pastille qu'avec l'icône (`PlanPreview`, `ScheduleTimelineView` ×3, `ScheduleScreens.kt:725`, `LiveSessionScreen`, `ProductIconPicker`) : fleur par défaut, donc une boisson y reste une fleur jusqu'aux tickets 063, 067, 069, 070, 074. Non testé ici (hors périmètre).
- Rendu sur le S25, animation réelle, échelle de police intermédiaire 115 % : non vérifiés.

## 52. Kit J de saisie : choix, compteur, champs, semaine (060) — revue et QA

Stratégie :
- sémantique (Robolectric) : les nouveaux composants exposent la même sémantique que les boutons radio, puces, boutons « − / + » et `OutlinedTextField` qu'ils remplacent, pour que les tests des écrans (063 à 079) restent valables (`KitInputsTest`, `KitInputsQaTest`) ;
- règles pures (JVM) : rangées du groupe de choix, lettres et dates lues de la bande (`ChoiceGroupModelTest`, `WeekStripModelTest`) ;
- grande police (graphisme natif, 360 dp, 200 %) : aucun texte tronqué, débordant ni coupé au milieu d'un mot, y compris cas extrêmes (`KitInputsLargeFontTest`, `KitInputsLargeFontQaTest`) ;
- contrastes AA des paires de couleurs réellement employées par chaque état, en clair et en sombre (`KitInputsContrastQaTest`) ;
- captures du catalogue regardées à l'œil (clair, sombre, 100 %, 200 %) ;
- compatibilité avec develop (garde-fou 061) : fusion d'essai sans commit, garde-fous verts.

### 52.1 Cas de test

| ID | Vérification | Moyen | Résultat (01/12/2026) |
|---|---|---|---|
| Q-060-1 | CA1 : `assertIsSelected` / `assertIsNotSelected` sur le libellé, rôle `RadioButton`, `selectableGroup`, une seule coche qui suit la sélection, option désactivée, filtres qui défilent | `KitInputsTest` | OK |
| Q-060-2 | Choix : aucune sélection (`null`) → aucune option choisie, aucune coche ; liste vide sans plantage ; option choisie mais désactivée | `KitInputsQaTest` | OK |
| Q-060-3 | CA2 : ±1 par appui, « − » désactivé à 0, appui long qui répète puis s'arrête au relâcher et à 0, boutons 48 × 48 rôle `Button` avec la description de l'écran, erreur sous la ligne | `KitInputsTest` | OK |
| Q-060-4 | Compteur : appui long sur « + » arrêté à la borne haute (`incrementEnabled` passe à faux à 12) | `KitInputsQaTest` | OK |
| Q-060-5 | CA3 : champ trouvé par son libellé, saisie, ≥ 56 dp, état `Error` + phrase (+ icône, lue à l'œil), désactivé | `KitInputsTest` | OK |
| Q-060-6 | Champ : clavier et action IME de l'écran transmis (`ImeAction.Next` → `onNext`) ; champ vide : libellé trouvé et texte indicatif affiché ; l'erreur remplace l'aide | `KitInputsQaTest` | OK |
| Q-060-7 | CA4 : 7 descriptions complètes (« aujourd’hui, mardi 1er décembre, 1 séance »), cellules ≥ 44 × 52, cible ≥ 48 de large quand la bande est interactive, appui → date, `selected` | `KitInputsTest` | OK |
| Q-060-8 | Bande : sans `onDayClick`, aucun jour appuyable ; aujourd'hui choisi lu « sélectionné » et appuyable ; semaine à cheval sur deux mois (« vendredi 1er janvier ») | `KitInputsQaTest` | OK |
| Q-060-9 | CA5 : catalogue à 200 % sans texte abîmé ; choix en plusieurs rangées ; libellé et aide du champ sur plusieurs lignes ; bande plafonnée à 130 % (même hauteur à 200 %), 52 dp à 100 % | `KitInputsLargeFontTest` | OK |
| Q-060-10 | 200 % extrêmes : option plus large que l'écran (coupée entre deux mots, reste dans l'écran, ≥ 48 dp) ; compteur « × 999 » + longue erreur (boutons toujours 48 dp) ; champ au long libellé, unité « mL/h » et erreur | `KitInputsLargeFontQaTest` | OK |
| Q-060-11 | Contrastes AA (texte 4,5, pictogramme/point/contour 3) de chaque état des quatre composants, clair et sombre | `KitInputsContrastQaTest` | OK |
| Q-060-12 | Contour du jour choisi sur la pilule d'aujourd'hui | calcul (≈ 1,05:1 clair, 1,2:1 sombre) | **BUG-106** (mineure) |
| Q-060-13 | Audit d'accessibilité minimale du catalogue (libellés, cibles), clair et sombre | `KitInputsTest` (`assertAccessible`) | OK |
| Q-060-14 | CA6 : captures `060-kit-{clair,sombre,clair-200,sombre-200}.png` regardées | œil | OK (remarques en 52.2) |
| Q-060-15 | Fusion d'essai avec develop (061) : aucun conflit de code ; `VisualTokensGuardTest`, `VisualTokensGuardQaTest`, `HardcodedColorsGuardTest` verts sur l'arbre fusionné (les composants sont hors de `feature/`) | `git merge --no-commit` | OK |
| Q-060-16 | `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` | Gradle | OK (voir 52.2) |

### 52.2 Mesures, remarques et non vérifié
- Suite complète : vert : appli 1 149 tests (63 ignorés), données 158 (1 ignoré), moteur 439 ; 0 échec. Lint : 6 remarques, toutes hors des fichiers du 060. APK debug : 48 904 030 octets.
- Remarques visuelles (captures, sans fiche) : à 200 %, les pictogrammes (coche, icône d'erreur, sport) gardent leur taille en dp et paraissent petits à côté du texte ; l'icône d'erreur est calée sur la première ligne. Dans le groupe de choix en plusieurs rangées, les coins suivent l'ordre des options, pas les rangées (une rangée peut finir par un coin intérieur). À regarder par le designer à l'adoption (065, 066).
- Bande interactive : un jour **vide** n'est pas appuyable (hypothèse du développeur) alors que la décision du porteur au 064 dit « chaque jour doit offrir une cible d'au moins 48 dp » ; à confirmer par le porteur au 064. Sur un écran plus étroit que 360 dp, les cibles de 48 dp de deux jours voisins se chevauchent un peu (0,7 dp à 360 dp).
- Comportement réel du clavier (affichage, champ gardé au-dessus du clavier), appui long au doigt et rendu sur le S25 : non vérifiés ici (aucun écran n'utilise encore ces composants ; à vérifier aux tickets d'écran).

## 53. Kit J : boutons, paire d'actions, blocs, messages (058) — revue et QA

Revue + QA en une passe le 01/12/2026, PR #75 (worktree détaché sur `feature/058-kit-actions-blocs-messages`). Stratégie :
- règles pures (JVM, `KitRulesTest`) : rayons, tailles, animation d'appui, empilement de la paire, positions des groupes, contrastes AA de chaque variante en clair et en sombre ;
- sémantique et cibles (Robolectric, `KitComposeTest`, `FloatingBottomActionTest`) ;
- texte réel (Robolectric, **graphisme natif** obligatoire : sans lui, le texte n'est pas vraiment mesuré et un libellé de 160 caractères tient dans 56 dp) : `KitFontScaleTest` (200 %), `KitQaTest` et `KitFontScaleQaTest` (nouveaux, cas limites) ;
- captures `docs/captures/058-kit-*.png` regardées (clair, sombre, 100 %, 200 %) ;
- fusion d'essai avec `develop` (garde-fou 061) sans commit ; comparaison avec les branches 059 et 060.

### 53.1 Cas de test

| ID | Vérification | Moyen | Résultat (01/12/2026) |
|---|---|---|---|
| Q-058-1 | CA1 : composants paramétrés par le sens ; aucune couleur, taille de texte ni valeur système en dur dans les 9 fichiers du kit (seuls `Color.Transparent`, poids 1/2 et opacités 38 / 12 % nommées) | relecture, recherche `Color(0x`, `.sp`, `\d+.dp` | OK |
| Q-058-2 | CA2 : toute cible du catalogue ≥ 48 dp (clair et sombre) ; rôle bouton, libellé, état désactivé ; pastille lue par son mot, non cliquable | `KitComposeTest` | OK |
| Q-058-3 | CA2 : libellés vides (bouton, pastille, paire) sans plantage, cible 48 et pastille 28 gardées | `KitQaTest` | OK |
| Q-058-4 | CA3 : 200 %, 360 dp : aucun texte du catalogue tronqué, débordant ou coupé dans un mot ; paire en colonne, principal en bas, ≥ 56 dp | `KitFontScaleTest` | OK |
| Q-058-5 | CA3 : paire **moyenne** empilée (passe à 56 dp), paire sans secondaire, bandeau d'erreur, état vide et pastilles longues à 200 % | `KitFontScaleQaTest` | OK |
| Q-058-6 | §2 `SectionHeader` à 200 % : lien sous un titre long, cible 48 | `KitFontScaleQaTest` | OK ; lien décalé de 12 dp → **BUG-108** |
| Q-058-7 | Textes très longs (≈ 160 caractères) dans bouton, bandeau, pastille, bloc d'info, ligne avec élément de fin, clair et sombre : grandissent en hauteur, aucune ellipse | `KitQaTest` | OK |
| Q-058-8 | CA4 : chargement : même largeur, non cliquable, état et indicateur annoncés ; dans une paire : principal bloqué, secondaire utilisable, partage 1/3 – 2/3 gardé | `KitComposeTest`, `KitQaTest` | OK |
| Q-058-9 | CA5 : dernier élément d'une `LazyColumn` / colonne défilante au-dessus du dégradé ; champ amené à l'écran au-dessus de l'action, clavier fermé ou ouvert ; paire empilée en sombre | `FloatingBottomActionTest`, `KitQaTest` | OK |
| Q-058-10 | CA6 : appui 150 ms, `snap` à l'échelle 0 ; `ANIMATOR_DURATION_SCALE` lu ; appui sur une moitié de paire : aucune largeur ne change (§1.7) | `KitRulesTest`, `KitComposeTest`, `KitQaTest` | OK (rendu animé sur appareil non regardé) |
| Q-058-11 | CA7 : `SectionHeader(@StringRes)` gardé, titres « titre », tests « À propos » et méthode verts | suite complète | OK |
| Q-058-12 | CA8 : 12 captures (3 pages × clair / sombre × 100 / 200 %) | lecture des images | OK (indicateur de chargement figé en « , » sous Robolectric, attendu) |
| Q-058-13 | Contrastes AA : chaque variante de bouton, pastille, bloc, bandeau, clair et sombre | `KitRulesTest` | OK |
| Q-058-14 | Lignes fantômes : 0, 1 et 7 lignes, annonce « Chargement en cours » | `KitQaTest` | OK |
| Q-058-15 | Ligne et pied d'action désactivés : aucun appel | `KitQaTest` | OK |
| Q-058-16 | Bandeau sans « Réessayer », état vide sans action : aucun élément cliquable | `KitQaTest` | OK |
| Q-058-17 | Fusion d'essai avec `develop` (061) : compile, `VisualTokensGuard*` et kit verts (le garde-fou ne lit que `feature/`) | Gradle, fusion annulée | OK |
| Q-058-18 | Doublons avec 059 / 060 : aucune collision de noms ; 5 pictogrammes et l'opacité 38 % en double ; `SegmentedItem(selected)` ≠ `ChoiceGroup` (liste vs choix unique) | comparaison des branches | **BUG-109** |
| Q-058-19 | Tutoiement, aucune mention d'IA, aucune dépendance ajoutée | lecture | OK |
| Q-058-20 | `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` | Gradle | OK (voir 53.2) |

### 53.2 Mesures et non vérifié
- Suite complète verte : appli 1 155 tests (65 ignorés : captures sans `FUEL_CAPTURES_DIR`), données 158 (1 ignoré), moteur 439 ; 0 échec. Lint : 5 avertissements préexistants, aucun dans `ui/components`.
- Non vérifié : animation d'appui et anneau de chargement sur appareil ; réglage « Supprimer les animations » sur le S25 (lecture du réglage testée sous Robolectric seulement) ; encart clavier réel (le test force `imeVisible`).
## 54. Coque J : barre flottante, « + », barre masquée sur les détails (062) — revue et QA

Revue + QA du 01/12/2026 (une seule passe), tête `4c2988f` de `feature/062-coque-navigation-barre-flottante`. Stratégie : navigation de bout en bout sur `MainScaffold` (Robolectric, 360 × 640 et 411 × 891), rendu natif du texte (`GraphicsMode.NATIVE`) pour les cas de police à 200 %, mutation à la main des points sensibles (plafond de police de la barre).

Tests retirés ou réécrits (raison vérifiée) : les tests du bouton « Nouvelle séance » et du « + » contextuel (033, 038) testaient une fonction supprimée par décision du porteur (Q10) ; la confirmation BUG-029 au changement d'onglet est inatteignable (aucune barre sur un sous-écran, prouvé par `NavigationShellTest` CA1). Les scénarios BUG-055 sont gardés sous leur nouvelle forme (retour pendant l'écriture de la copie, `popIfCurrent` : la liste reste affichée ; l'accueil n'est jamais restauré ; les autres onglets gardent leur racine). Aucun comportement utile perdu, hormis la protection de saisie au changement d'onglet de Nouvelle séance, Modifier la séance et Ressenti (voir Q-062-6).

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-062-1 | CA1, CA6 : barre sur les 4 racines, absente de 18 écrans (Nouvelle séance, ravito, horaires, séance prête, fiche, ressenti, éditeur, 7 sous-écrans des réglages) | `NavigationShellTest` (dév.) | OK |
| Q-062-2 | CA2 : bas du dernier élément ≤ haut de la barre après défilement complet, 4 racines | `NavigationShellTest` (dév.) | OK |
| Q-062-3 | CA3 : « + » Accueil, Historique, Réglages ⇒ Nouvelle séance, retour ⇒ onglet d'origine ; Produits ⇒ choix du type ⇒ éditeur, pas de réouverture au retour | `FuelAppTest`, `TabStackQaTest`, `NavigationShellTest` | OK |
| Q-062-4 | CA4 : libellés inchangés, état sélectionné (rôle onglet), libellé gras + indicateur, cibles ≥ 48 dp, « + » ≥ 48 dp, description « Nouveau produit » | `NavigationShellTest` (dév.), lecture | OK |
| Q-062-5 | CA5 : retour protégé sur profil, ravito, horaires, éditeur de produit (aussi après rotation) | `ProfileScreenTest`, `FuelingResetQaTest`, `ScheduleBackProtectionTest`, `ProductDuplicateNavigationTest` | OK |
| Q-062-6 | CA5 : Nouvelle séance, Modifier la séance, Ressenti | `HomeRecordNavQaTest` (retour du ressenti ⇒ fermé sans enregistrer) | **non protégés au retour** (comme avant le 062) ; seule la confirmation au changement d'onglet les protégeait, elle disparaît avec la barre. À trancher par le PO (ticket à part) |
| Q-062-7 | CA7 : barre du haut de J sur tous les sous-écrans (dont « Tout voir »), flèche « Retour » | `NavigationShellTest`, `TabStackQaTest`, lecture de `SubScreen.kt` et `UpcomingTiles.kt` | OK |
| QA-NS01 | Police 200 %, 360 dp : barre entière dans l'écran, 4 libellés sur une ligne sans coupure, cibles ≥ 48 dp ; plafond 130 % retiré à la main ⇒ le test échoue (« Accueil coupé ») | `NavigationShellQaTest` (QA) | OK |
| QA-NS02 | Barre du haut à 200 % avec un titre long : passe à la ligne sans coupure, flèche ≥ 48 dp, aucune barre d'onglets | `NavigationShellQaTest` (QA) | OK |
| QA-NS03 | « + » de Produits appuyé, « Annuler », rappuyé (×2) : le choix se rouvre ; Accueil puis Produits : pas de réouverture | `NavigationShellQaTest` (QA) | OK |
| QA-NS04 | Filtre « 1 an » de l'Historique gardé après Produits puis après Accueil (`saveState` des racines) | `NavigationShellQaTest` (QA) | OK |
| QA-NS05 | « + » depuis Historique, retour ⇒ Historique, retour ⇒ Accueil (destination de départ) | `NavigationShellQaTest` (QA) | OK |
| Q-062-8 | Fusion d'essai avec `develop` (061 fusionné) : sans conflit ; garde-fou 061 (`VisualTokensGuard*`) vert sur la fusion. Fusion d'essai avec 058, 059, 060 : sans conflit textuel | git, Gradle | OK |
| Q-062-9 | Lint : ressource `ic_session` devenue inutilisée (menu « Ajouter » supprimé) | lint | corrigé en QA (fichier supprimé) |
| Q-062-10 | Tutoiement, textes (« Nouveau produit », « Retour », « Ajouter »), aucune mention d'IA | lecture | OK |

### 54.1 Non vérifié, à suivre
- S25 : ombre de la pilule en clair (`#F1F2EE` sur `#F4F5F0`, Robolectric ne dessine pas l'ombre : sur les captures la pilule se distingue à peine), zone de gestes, retour système, fluidité. Accord du porteur à noter dans la fiche.
- Élément de liste racine amené au plus juste (`performScrollTo`, accessibilité) : il peut finir sous la barre ; sans effet au doigt (hypothèse de la fiche, acceptée).
- Intégration du 058 (`FloatingBottomAction` dans l'emplacement `bottomBar` de `SubScreen`) : `FloatingBottomAction` applique `navigationBars ∪ ime` alors que `MainScaffold` consomme déjà les encarts et que le contenu de `SubScreen` applique `imePadding` : à vérifier au ticket qui les branche (double marge clavier possible).

## 55. Séance en cours J (1/2) : chiffres, carte de prise, actions (067, BUG-100) — revue et QA

Revue + QA en une passe le 02/12/2026, PR #79, tête `7d70b74` de `feature/067-seance-en-cours-chiffres-prise-actions` (comparée à `origin/integration/024-etape2`). Stratégie : relecture du diff (aucun ViewModel, modèle, rappel ni notification touché ; garde-fou 061 sans exception pour `feature/live/`) ; Robolectric graphisme natif à 360 dp, 100 % et 200 %, sur tous les états (attente, prise due avec « +N en attente », pause, rappels dégradés, « prête », libellés très longs, retard > 1 h) ; captures du développeur regardées (clair, sombre, 200 %) ; test de rangée relancé à 384 et 411 dp.

Libellés modifiés (clés inchangées) : « EN COURS » → « En cours », « EN PAUSE · 3:10 » → « En pause · 3:10 », « PRÊTE » → « Prête » ; Q-ST07, Q-ST08, Q-ST13, Q-ST14 mis à jour. Espace insécable entre nombre et unité (« 25 g glucides », « Maintiens 1 s »).

| ID | Vérification | Moyen | Résultat (02/12/2026) |
|---|---|---|---|
| Q-067-1 | CA1 : chrono « 9:59:30 » ≥ 64 sp (78 mesuré), compte à rebours « −21:10 » ≥ 56 sp (70), dans les bords, 360 dp 100 % ; « −1:05:00 » réduit mais ≥ 48 sp | `LiveSessionJScreenTest` (dév.) | OK |
| Q-067-2 | CA1 à 200 % : chiffres géants plafonnés à 100 % de police, sur une ligne et dans l'écran (« 1:05:00 », « −45:00 », « 9:59:00 », « −8:39:00 ») | `LiveSessionJLargeFontQaTest` (QA) | OK |
| Q-067-3 | CA2 : « Pris » / « Sauté » mêmes bornes appui maintenu, ≥ 72 dp, sans chevauchement | `LiveSessionJScreenTest` (dév.) | OK |
| Q-067-4 | CA2 : prise due → 88 dp (ticket 037), même rangée, écart 8 dp ; en attente ≥ 72 dp | `LiveSessionJLayoutQaTest` (QA) | OK |
| Q-067-5 | CA3 : « Terminer » appui d'1 s, appui court = aide ; « Annuler » 5 s (Pris et Sauté) ; code de `HoldToFinish` et du message identique à avant (seuls styles et jetons changent) | `LiveSessionScreenTest`, `LiveSessionUndoQaTest`, relecture | OK |
| Q-067-6 | CA4 : fond noir et palette fixe en thème clair (palette fixe aussi donnée à `MaterialTheme` : message « Annuler » sombre) ; contrastes des nouvelles paires (pastille pause, « +N en attente », bandeau corail, chrono à 60 %) | `LiveSessionBackgroundTest`, `ThemeContrastTest`, captures clair | OK |
| Q-067-7 | CA5 : aucune animation infinie dans `feature/live/` (relecture : aucune `InfiniteTransition` ni `repeatable`) ; écran au repos sans avancer l'horloge ; l'anneau de « Terminer » ne tourne que pendant l'appui | `LiveSessionJScreenTest`, relecture | OK |
| Q-067-8 | CA6 : pause (pastille jaune « En pause · 3:10 », chrono à 60 %, « Reprendre » citron, « Rappels suspendus »), rappels dégradés (bandeau corail en haut, « Vérifier »), « prête » (« Prête » ambre, « Démarrer » citron) ; SEC-1 à SEC-12 | `LiveSessionScreenTest`, `LiveReadyScreenTest`, `LiveDueCardScreenTest`, captures | OK |
| Q-067-9 | §3.9 : rangée Pause / Prises / Terminer sur une rangée de 56 dp, écart 8, à 100 % sur 360 dp | `LiveSessionJLayoutQaTest` (QA) | OK en séance ; **BUG-113** en pause (« Reprendre » trop large, la rangée s'empile ; tient à 384 et 411 dp) |
| Q-067-10 | CA7 / garde-fou 061 : aucune taille en `sp`, `dp` littéral ni couleur en dur dans `feature/live/` ; exception retirée | `VisualTokensGuardTest`, `grep` | OK |
| Q-067-11 | BUG-100 : 200 %, 360 dp, aucun mot coupé (test réactivé) ; en plus : prise due + 2 en attente, libellé de 70 caractères, nom de séance long, pause, rappels dégradés (clair), « prête » : texte entier, cibles ≥ 48 dp dans l'écran | `ThemeJTextOverflowQaTest`, `LiveSessionJLargeFontQaTest` (QA) | OK |
| Q-067-12 | `ui/theme/Type.kt` : deux `TextUnit` (`displayChronoMinSize`, `displayCountdownMinSize`) ajoutés à `FuelTextStyles`, hors de la table `all` ; aucun style existant modifié | relecture | OK (hors périmètre strict, justifié : sinon une taille en `sp` dans `feature/`) |
| Q-067-13 | Tutoiement (« Maintiens 1 s », « Appuie sur Démarrer »), aucune mention d'IA | lecture | OK |
| Q-067-14 | `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` | Gradle | voir 55.1 |

### 55.1 Mesures, remarques et non vérifié
- Plafond de police à 100 % pour les seuls chiffres géants : accepté. Ils font 56 à 78 sp, plus que tout texte courant agrandi à 200 % (16 sp × 2 = 32 sp) ; sans plafond ils ne tiendraient pas sur 360 dp. Une police réduite (85 %) les réduit encore (chrono 66 sp, compte à rebours 59,5 sp : toujours au-dessus de CA1).
- Mode « prête » : cumuls « 0 / 0 g ✓ OK » (cibles nulles à 0:00) : comportement du 040, inchangé par le 067 ; la refonte des cumuls est au 068.
- Libellé du produit sans limite de lignes (avant : 2 lignes max) : un libellé très long allonge la carte mais reste entier.
- Non vérifié (téléphone) : essai dehors (plein soleil, gants), appui long réel sur « Terminer », vibration, rendu de la police Flex sur le S25 ; accord du porteur à noter dans la fiche avant le merge.

## 56. Accueil J (1/2) : titre en phrase et bloc héros (063) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `9808d54` de `feature/063-accueil-titre-et-bloc-heros` (PR #82). Stratégie : modèle pur `HomeHeadlineModel` en JVM (cas limites de minuit, changements d'heure, hors ligne, chargement, fusion appli / Intervals.icu) ; haut de l'accueil sous Robolectric à 360 dp avec rendu natif du texte (`GraphicsMode.NATIVE`) : mots coupés, textes rognés (ligne en « … », fin non affichée, ligne plus large que le texte), cibles ≥ 48 dp en zone tactile réelle, hors écran, pour 7 variantes × clair / sombre × 100 % / 200 % ; contrastes calculés sur les palettes.

Tests modifiés par le développeur (raison vérifiée) : `home_title` remplacé par l'étiquette stable `HomeTestTags.HEADLINE` (`waitForHome()`), carte « Séance en cours » remplacée par le bandeau (description « Ouvrir la séance en cours : … » gardée, durée écoulée et pause vérifiées), `AccessibilityAuditTest` passe par « Voir le plan » puis « Horaires des prises ». Aucun test retiré, aucun comportement perdu : reprise de la séance en cours, démarrage (040), suppression avec confirmation (023), séance Intervals.icu non enregistrée (calcul direct, 022). Les anciens tests de cartes (`HomePlannedCard*`, `PlannedStepButtons*`) portent désormais sur les séances **hors héros** (départ en 1970 : jamais au héros, D2), toujours affichées en carte jusqu'au 064. Q-LS16 et Q-ST08 (§ plus haut) parlent de la « carte Séance en cours » : c'est le bandeau ambre depuis le 063.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-063-1 | CA1 : jour, heure, sport, durée ; aujourd'hui, demain, jour de la semaine, date, chaque sport, sport inconnu, deux séances le même jour, en cours, aucune ; minuit, changements d'heure | `HomeHeadlineModelTest` (dév., 20 cas), `HomeHeroBlockTest` | OK |
| Q-063-2 | R1 à R6 (décisions du PO) | `HomeHeadlineModelTest` (dév.) | OK |
| Q-063-3 | Minuit pile (23:59:59.999 → 00:00) ; J+7 « Mardi 8 déc. » / « mardi 8 déc. » et compte en jours ; départ à la minute même ⇒ « C'est l'heure » (`Late(0)`) ; nuit du passage à l'heure d'hiver : séance du 26/10 à 00:30 vue le 25 à 23:45 ⇒ « Demain », « dans 45 min » | `HomeHeadlineModelQaTest` (QA) | OK |
| Q-063-4 | Hors ligne / en erreur : la dernière liste Intervals.icu nourrit le héros ; « chargement » seulement si aucune séance de l'appli, connecté et première liste en cours (pas au rafraîchissement, pas sans clé) | `HomeHeadlineModelQaTest` (QA) | OK |
| Q-063-5 | Séance en pause prioritaire sur une séance Intervals.icu due et une séance de l'appli, sans ligne « Et 1 autre » ; autres séances du jour : appli + Intervals.icu mélangées, séance Intervals.icu liée comptée une fois ; séance `DONE` jamais candidate ; séance de 23:00 à 02:00 : au héros jusqu'à minuit seulement (D2 « jamais un jour passé ») | `HomeHeadlineModelQaTest` (QA) | OK |
| Q-063-6 | Séance Intervals.icu **sans heure** (09:00 par défaut) : compte à rebours et « Prévue il y a 30 min » calculés sur 09:00, sortie du héros à 10:00 | test jetable sur `HomeHeadlineModel` | **BUG-115** |
| Q-063-7 | CA2 : trois besoins dans leur forme, mot dessous, unité plus petite ; en lignes à 200 % | `HomeHeroBlockTest`, captures | OK |
| Q-063-8 | CA3 : paire selon l'étape (ravito, horaires, prête ; horaires à recalculer ⇒ « Caler les horaires » + pastille jaune) ; tests du 047 verts | `HomeHeroBlockTest`, `PlannedStepButtonsTest` | OK |
| Q-063-9 | CA4 : menu « ⋮ » 48 dp, « Modifier la séance » et « Supprimer » ; confirmation de suppression ; à 200 % le menu s'ouvre, entrées ≥ 48 dp et entières | `HomeHeroBlockTest`, `HomeHeroQaTest` (QA) | OK |
| Q-063-10 | CA5 : bandeau ambre « Séance en cours · 1:12 » / « Séance en pause · 1:00 » (hors pauses), « Reprendre » ouvre la séance | `HomeLiveCardTest`, `HomeStartFlowQaTest` | OK |
| Q-063-11 | CA6 : 360 dp, police 100 % et 200 %, clair et sombre, variantes prête, ravito, horaires à recalculer, Intervals.icu à compléter (nom long, sport inconnu), en pause (nom long), aucune séance, trail 10 h 30 + « Et 2 autres séances samedi » : aucun mot coupé, aucun texte rogné, cibles ≥ 48 dp, rien hors écran (titre, héros, bandeau) | `HomeHeroQaTest` (QA) | OK |
| Q-063-12 | Contrastes AA clair / sombre : titre (`accentText`, `onSurface` sur fond), « Et 1 autre séance », sous-titre sur carte et sur le haut du dégradé sombre, bandeau ambre, « Supprimer » du menu ; icône du sport ≥ 3:1 | `HomeHeroQaTest` (QA) | OK |
| Q-063-13 | CA7 : `HomeViewModel` : une ligne (`intakeCount` = taille des prises déjà lues avec la séance, aucune requête de plus) ; aucun dépôt touché ; garde-fou 061 vert, exception `PlanPreview.kt` retirée | lecture, `VisualTokensGuardTest` | OK |
| Q-063-14 | `FuelApp.kt` : deux changements (titre de l'onglet Accueil sur `tab_home`, champ `titleRes` jamais lu ; `onNewSession` de l'état vide) | lecture | OK |
| Q-063-15 | Kit : `ActionPair` (descriptions facultatives, libellé toujours trouvable), `SegmentedBlock` + `SegmentTone.Ravito` | `KitHomeHeroTest` (dév.) | OK |
| Q-063-16 | Fusion d'essai avec 065 (PR #81) : **aucun conflit textuel** mais deux `SegmentedBlock` (065 vers la ligne 152, 063 vers la ligne 209) ; la fusion compile (surcharges) ; les 3 appels du 065 sont compatibles avec la version du 063 (sur-ensemble, `tone = Card` par défaut = même surface) | git, `:app:compileDebugKotlin`, fusion annulée | à faire à la fusion : **supprimer la version du 065** |
| Q-063-17 | Prescrire, pas contrôler ; tutoiement ; pas de jugement (« Prévue il y a… », fait) ; aucune mention d'IA | lecture | OK |
| Q-063-18 | Lint : 4 nouvelles `UnusedResources` (`home_live_title`, `home_live_running`, `home_live_paused`, `home_live_open` dans `strings_live.xml`, fichier du 067) | lint | à retirer au 080 (noté dans la fiche du dév.) |
| Q-063-19 | `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` | Gradle | OK (appli 1 300 tests, 69 ignorés ; données 158 ; moteur 439 ; 0 échec) |

### 56.1 Non vérifié, à suivre
- S25 : lecture en plein soleil du bloc héros et du bandeau ambre ; minute qui avance (compte à rebours) écran ouvert ; menu « ⋮ » au doigt ; « Reprendre » après une vraie séance ; accord du porteur à noter dans la fiche.
- 064 : vignette Intervals.icu « À compléter » rognée (« … ») à 200 % sur 360 dp dans « Séances à venir » (préexistant, hors 063) ; la vignette de la séance du héros reste aussi dans le bandeau.

## 57. Résultat et détail du calcul (065) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `3c3b2cb` de `feature/065-resultat-et-detail-du-calcul` (PR #81). Stratégie : relecture du diff contre `integration/024-etape2`, comparaison ligne à ligne du commit de déplacement, tests Compose sur 360 × 780 dp, rendu natif du texte (`GraphicsMode.NATIVE`) pour les cas limites (16 h, 42 °C, 90 % d'humidité, sueur forte, 110 kg, nom de séance Intervals.icu de 85 caractères), police à 100 % et 200 %, clair et sombre.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-065-1 | Commit `3edaa59` = déplacement pur : lignes retirées de `NewSessionScreens.kt` et ajoutées à `ResultScreens.kt` identiques (au retrait près), seuls changements : `private` → `internal` de `MessageCard` et `BottomAction`, en-tête et imports ; `NewSessionScreens.kt` non touché ensuite | `git show`, comparaison triée | OK |
| Q-065-2 | Kit : `SubScreen(floatingAction)` sans double marge (`MainScaffold` consomme ses encarts, `FloatingBottomAction` applique `navigationBars ∪ ime`, pas d'`imePadding` sur le contenu) ; `SegmentedBlock` = `SegmentSurface` public ; `NutrientBadge(showName = false)` : défaut `true`, aucun appel existant modifié | lecture, `KitResultAdditionsTest` (dév.) | OK |
| Q-065-3 | Textes de santé : aucun fichier `strings_engine.xml` modifié ; avertissements affichés mot pour mot (`code.text`), seule la puce « • » disparaît | `ResultScreenQaTest` « health warnings keep their engine text », `git diff` | OK |
| Q-065-4 | CA1 : trois besoins et trois totaux au-dessus de l'action, manuel, Intervals.icu + chaleur (dév.), et nom Intervals.icu très long + météo connue + « Horaires à recalculer » (QA) | `ResultScreenTest`, `ResultScreenQaTest` | OK |
| Q-065-5 | CA2 : unité plus petite que le chiffre (forme et total) ; fleur seul aplat citron hors bouton (arche et gemme en tonal) | `ResultScreenTest`, captures | OK |
| Q-065-6 | CA3 : avertissement entre le totem et le conseil, icône + texte | `ResultScreenTest` | OK ; sur le résultat Intervals.icu, il passe sous le pli alors qu'il était avant les chiffres (022) → **BUG-117** |
| Q-065-7 | CA4 : à 200 %, forme de 36 dp et valeurs en lignes ; aucun texte tronqué, débordant ou coupé au milieu d'un mot, résultat Intervals.icu extrême | `ResultScreenTest`, `ResultScreenQaTest`, `ThemeJTextOverflowQaTest` | OK |
| Q-065-8 | Valeurs extrêmes à 100 % (« 16 h », totaux à 5 chiffres, réduction automatique du total), clair et sombre : aucun texte abîmé | `ResultScreenQaTest` | OK |
| Q-065-9 | CA5 : détail à 200 % (calcul à la puissance, 16 h) : « Travail mécaniq\|ue par heure », « Minimu\|m d'eau », « Minim\|um de sodium » coupés au milieu du mot : la règle du kit (`SegmentRow`) gardait la valeur à droite dès qu'il restait 96 dp au libellé | `ResultScreenQaTest` « detail of a power calculation at 200 percent » | **corrigé en QA** : la place minimale du libellé est le maximum de 96 dp et de son mot le plus long (`minIntrinsicWidth`), sinon la valeur passe dessous ; test rouge avant, vert après ; tests du kit verts |
| Q-065-10 | CA5 : valeurs alignées à droite, chiffres tabulaires (`figureXSmall`), à 100 % ; détail à 100 % sans défaut de texte | `ResultScreenTest`, `ResultScreenQaTest` | OK |
| Q-065-11 | CA6 : enregistrer, « Modifier » (formulaire pré-rempli, `editParameters`, aussi en saisie manuelle), « Composer le ravito » une fois enregistrée, lien vers le détail, enregistrement en cours ⇒ deux actions désactivées ; parcours existants | `ResultScreenTest`, `NewSessionFlowTest`, `IntervalsDirectResultTest`, `SessionEditScreenTest`, `Calculating*Test` | OK |
| Q-065-12 | « Après l'effort » et hypothèses déplacés vers le détail : rien de perdu (récupération, hypothèses, méthode, version du moteur au détail ; conditions retenues et « Ce sont des estimations… » restent au résultat) ; un appui de plus pour la récupération | lecture, `ResultScreenTest` CA5 | OK, hypothèse 2 à valider par le PO |
| Q-065-13 | Avertissements en `Safety` : `EXPECTED_LOSS_ABOVE_TARGET` (risque réel) pertinent ; `WATER_LIMITED_BY_SWEAT_LOSS` est un garde-fou informatif (« l'eau conseillée ne dépasse jamais ta perte… ») : le corail peut inquiéter à tort ; `HEAT_STRESS` (malaise, vertiges) reste en `Warning` par la spec | lecture, `ResultScreenModelTest` | à trancher par le PO (hypothèse 1) |
| Q-065-14 | Nom de séance Intervals.icu en titre **et** dans le bandeau de source | captures | **BUG-118** (mineur) |
| Q-065-15 | Cibles ≥ 48 dp (paire, lien, retour) ; contrastes : jetons du kit déjà mesurés (056, 058, 059), aucune couleur en dur dans `feature/` (garde-fou 061 vert) | `ResultScreenTest`, `VisualTokensGuard*` | OK (pas de mesure de contraste propre à l'écran) |
| Q-065-16 | Lint : 12 chaînes devenues inutilisées (`result_per_hour_*`, `result_total_*`, `result_how`, `detail_hydration`…), nettoyage prévu au 080 | lint | avertissements, acceptés |

Suite complète verte : appli 1 284 tests (73 ignorés : captures sans `FUEL_CAPTURES_DIR`), données 158 (1 ignoré), moteur 439 ; 0 échec ; `spotlessCheck`, `lintDebug`, `assembleDebug` OK.

### 57.1 Non vérifié, à suivre
- S25 : lecture du totem en plein soleil, dégradé et ombre de la paire flottante, retour système depuis le détail, clavier sans objet (aucun champ).
- Fusion avec les autres tickets d'écran qui modifient `SegmentedGroup.kt` ou `SubScreen.kt` (`floatingAction`) : conflits possibles, le premier mergé gagne.

## 58. Composer le ravito en direction J (066) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `bccf9cd` de `feature/066-composer-le-ravito` (relue contre la branche du 065, qu'elle intègre). Stratégie : modèle pur `FuelingGaugeModel` relu contre le moteur (`GaugeStatus`, `gaugeDecimals`, cible 0, `BY_THIRST`) ; écran sur un petit téléphone (360 × 640 dp), graphisme natif (mesure réelle de Google Sans Flex), plan chargé (nom de produit très long, 4 500 mL de boisson, au-dessus de la cible, avertissements) ; police de 100 à 200 % par `LocalDensity`.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-066-1 | Phrase d'état : manque, de trop, dans la cible, décimales M5, cible arrondie, plan vide, soif, écart trop petit, épinglage selon la police | `FuelingGaugeModelTest` (dév.) | OK |
| Q-066-2 | Plan vide : `EmptyState` et « Manque 90 g » ; « + » ⇒ jauges à jour ; jauges et bouton visibles après défilement ; 200 % en lignes ; avertissements sous le plan + rappel | `FuelingJScreenTest` (dév.) | OK |
| Q-066-3 | Libellé renommé `fueling_plan_empty` ⇒ `fueling_j_plan_empty` | `FuelingScreenTest` | OK |
| QA-066-01 | 100, 110, 130 % sur 360 dp : aucun texte coupé, tronqué ni débordant | `FuelingJQaTest` (QA) | OK |
| QA-066-01b | 200 % sur 360 dp : idem | `FuelingJQaTest` (QA, ignoré) | **KO : BUG-120** (noms coupés dans la bibliothèque) et BUG-119 |
| QA-066-02 | Toutes les cibles cliquables ≥ 48 × 48 dp à 100 % (taille de mise en page, non rognée) | `FuelingJQaTest` (QA) | OK |
| QA-066-02b | Idem à 200 % | `FuelingJQaTest` (QA, ignoré) | **KO : BUG-119** (« + » du bidon à 16 dp) |
| QA-066-03 | Eau au-dessus : description « Au-dessus de la cible » + « … de trop », phrase affichée (CA1, CA3) | `FuelingJQaTest` (QA) | OK |
| QA-066-04 | Jauges épinglées sur 360 × 640 dp : place laissée au plan ≥ 130 dp (une ligne) — mesuré 250 dp à 100 %, 219 dp à 110 % | `FuelingJQaTest` (QA) | OK |
| QA-066-05 | Retour **système** avec un plan non enregistré ⇒ confirmation, l'écran reste (CA7) ; flèche : `FuelingResetQaTest` | `FuelingJQaTest` (QA) | OK |
| Q-066-4 | Remarque de la QA du 056 (sens des couleurs des jauges) | lecture, captures | corrigée |
| Q-066-5 | Doublon du kit avec le 073 (ligne à contenu libre) | lecture, fusion d’essai (`git merge-tree`) avec `feature/073-produits-liste` | unifié en QA (surcharge `SegmentedItem` du 073 reprise à l’identique) : `SegmentedGroup.kt` fusionne sans conflit, une seule copie ; seul conflit : `docs/tests.md` (sections ajoutées en fin, trivial) |
| Q-066-6 | QA-NS04 instable en suite complète | requête Room ralentie de 400 ms : échec reproduit ; test corrigé (attente de la sélection) | corrigé (test fautif) |
| Q-066-7 | Garde-fou 061, spotless, lint, suites app (1 300 tests, 76 ignorés, 0 échec), data, engine, assemble | Gradle | OK |

### 58.1 Non vérifié, à suivre
- S25 : délai réel « + » ⇒ jauges (< 300 ms), appui long, état vert « Dans la cible » (absent des captures), jauges épinglées pendant le défilement et avec le clavier (dialogue du nom d'un modèle), séparation visuelle entre jauges épinglées et contenu défilant.
- Réactiver QA-066-01b et QA-066-02b après BUG-119 et BUG-120.

## 59. Horaires des prises J (1/2) : écran, intervalle, liste (069) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `325d7c7` de `feature/069-horaires-ecran-et-liste` (PR #85). Stratégie : tests Compose sans état sur `ScheduleContent` avec l'état réaliste `TimelineFixtures` (3 h de vélo, 7 prises, 2 bidons) ; recréation de l'écran par `StateRestorationTester` ; police 200 % sur 360 dp en rendu natif (`GraphicsMode.NATIVE`), clair et sombre ; captures du développeur (clair, sombre, 100 %, 200 %).

Tests modifiés par le développeur (raison vérifiée) : `ScheduleScreenTest`, `ScheduleTimelineScreenTest` et `ScheduleTimelineQaTest` (fichiers du 070) ajoutent seulement le clic sur « Supprimer la prise » de la nouvelle confirmation ; l'avertissement du moteur est cherché en `substring` car il est regroupé dans le bloc « À savoir ». Légitime, aucun comportement perdu, aucun test retiré.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-069-1 | CA1 : nombre de prises du titre = points de la frise = lignes de la liste ; sous-titre départ / fin ; « Aucune prise sur 3 h 00 » à zéro | `ScheduleScreenJTest` (dév.) | OK (accueil : pas encore de compteur, à compléter au 063) |
| Q-069-2 | CA2 : « Déplacer » et « Supprimer » de chaque prise ≥ 48 × 48 dp, actifs, en vue Liste ; rythme « Boire toutes les 10 / 15 / 20 min » ≥ 48 dp et rappel `onRhythm` | `ScheduleScreenJTest` (dév.), `ScheduleScreenJQaTest` (QA) | OK |
| Q-069-3 | CA3 : heure de course (`figureSmall`) et « à 10:10 » pour chaque prise ; description complète de la ligne conservée | `ScheduleScreenJTest`, `ScheduleScreenTest` | OK |
| Q-069-4 | CA4 : « Supprimer » en `Danger` (contour corail), confirmation « Supprimer cette prise ? », « Annuler » garde la prise ; aussi depuis la carte de la frise ; ambre absent de l'écran hors frise (`InfoBlock Warning` = jaune « sous la cible », pas le `tertiary`) | `ScheduleScreenJTest`, tests de la frise, lecture | OK |
| Q-069-5 | CA5 : recalcul direct sans retouche ; confirmé après un déplacement, une suppression confirmée, ou des horaires relus d'un enregistrement | `ScheduleScreenJTest` (dév.), `ScheduleScreenJQaTest` (QA) | OK |
| Q-069-6 | CA5 : la marque « retouché à la main » survit à la recréation de l'écran (rotation, mort du processus : `rememberSaveable`) | `ScheduleScreenJQaTest` (QA) | OK : l'hypothèse de la fiche (« perdu si le système tue le processus ») est trop prudente |
| Q-069-7 | CA5 : retour avec modifications ⇒ « Quitter sans enregistrer ? », sans modification ⇒ sortie directe | `ScheduleScreenTest`, `ScheduleBackProtectionTest` | OK |
| Q-069-8 | CA6 : 200 %, 360 dp, clair : heures et apports entiers, aucun mot coupé, aucune unité séparée de son nombre, police réellement agrandie | `ScheduleScreenJTest` (dév.) | OK après correction QA du test : l'expression `"^(g|mL|mg|min|h)\b"` contenait un retour arrière (chaîne non brute), le contrôle des unités ne vérifiait rien |
| Q-069-9 | CA6 : 200 %, 360 dp, **sombre**, écran entier en vue Liste (intervalle, totaux, prises, hydratation) : aucune ellipse, aucun texte plus large que son nœud, aucun mot coupé ni unité orpheline | `ScheduleScreenJQaTest` (QA) | OK |
| Q-069-10 | « Démarrer la séance » en bouton géant (≥ 56 dp) une fois enregistré, sans « Enregistrer » ; inactif avec message tant que 015 n'est pas branché | `ScheduleScreenJQaTest` (QA), `ScheduleScreenTest` | OK |
| Q-069-11 | Lecture seule (séance en cours) : bloc « Séance en cours… », liste complète, ni intervalle, ni Déplacer / Supprimer / Ajouter / Recalculer / Enregistrer / Démarrer, ni choix du rythme | `ScheduleScreenJTest` (dév.), lecture, capture | OK |
| Q-069-12 | Compteur d'intervalle ±5 min, bornes du moteur, valeur hors pas ramenée au multiple voisin ; « Horaires à recalculer » (même règle que l'accueil) ; état vide avec action | `ScheduleIntervalStepsTest`, `ScheduleScreenJTest` (dév.) | OK |
| Q-069-13 | Pastilles des produits à la forme du nutriment principal (liste : surcharge `ProductSnapshot` → `mainNutrient` ; dialogue d'ajout : `nutrient = snapshot.mainNutrient`) | lecture, captures | OK |
| Q-069-14 | Espaces insécables nombre / unité | lecture | corrigé en QA : « Bidon / Flasque N (500 mL) » n'en avait pas |
| Q-069-15 | Garde-fou 061, aucun ViewModel / moteur / donnée modifié, fichiers dans le périmètre (`ScheduleScreens.kt`, textes, tests) | `VisualTokensGuard*`, `git diff` | OK |

### 59.1 Notes de revue
- **Action flottante** : l'écran enveloppe `SubScreen` dans `FloatingBottomAction` et consomme `WindowInsets.ime` pour le contenu, ce qui annule `imePadding` de `SubScreen` : **pas de double marge** aujourd'hui (et aucun champ de saisie sur l'écran principal : les champs sont dans des dialogues). À la fusion du 065 (`SubScreen(floatingAction = …)`) : basculer sur ce paramètre et **retirer** l'enveloppe et le `consumeWindowInsets`, sinon double marge clavier et double dégradé.
- **Recalcul refusé par le moteur** (ex. trop de prises) après une confirmation : la marque « retouché » est remise à zéro alors que les horaires retouchés restent ; un recalcul suivant ne redemande pas. L'utilisateur a déjà accepté de les perdre : sans gravité, noté.
- **Boîte « Quitter sans enregistrer ? »** : « Quitter » est désormais en `Danger` (contour corail), « Annuler » en texte. BUG-112 demande que l'action destructrice ne soit pas mise en avant sur les autres écrans : harmoniser au moment du BUG-112 (décision PO / designer).
- **Piège Robolectric (pour les tickets suivants)** : avec `@Config(qualifiers = "w360dp-h800dp")` en rendu par défaut (mesures de texte factices), un `AlertDialog` contenant un champ de texte ne devient jamais « au repos » (`waitForIdle` sans fin). Garder les tests de dialogue à champ sur la configuration par défaut ; les tests 200 % / 360 dp en `GraphicsMode.NATIVE`.
- **Mesure du texte rogné** : pour un texte centré (`TextAlign.Center`, compteur « 20 min »), `getLineRight` est exprimé dans la largeur offerte et non dans celle du nœud ; comparer la **largeur** de la ligne (`right − left`) à celle du nœud.

### 59.2 Non vérifié, à suivre
- S25 : compteur ±5 au doigt (appui long qui répète), « Recalculer » avec confirmation après un déplacement, « Supprimer » confirmé depuis la liste et la frise, geste retour avec modifications, lecture seule depuis « Prises » d'une séance démarrée ; dégradé et ombre de l'action flottante. Accord du porteur à noter dans la fiche.
- Frise à 200 % (« Supprim/er » coupé, heures qui se chevauchent) : relève du 070 (bascule en Liste au-delà de 130 %) ; la vue Liste, elle, est propre à 200 % (Q-069-9).
- « Ajouter » sur la rangée Frise / Liste (§3.8) : au 070.

## 60. Historique J : liste et fiche (071) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `940f698` de `feature/071-historique-liste-et-fiche` (PR #84). Stratégie : modèle pur `RecordComparisonModel` relu contre les décisions du PO (D1 à D4) et testé aux bornes ; écrans sous Robolectric (360 × 780 et 360 × 2400), rendu natif du texte (`GraphicsMode.NATIVE`) à 200 % pour mesurer les mots réellement coupés ; captures avant / après du développeur relues (clair, sombre, 100 et 200 %). Tests QA : `HistoryJQaTest` (15 actifs, 2 ignorés avec référence de bug).

Libellés renommés (« Ajoute ton ressenti », « Rien sur cette période », description « Modifier le ressenti » du lien « Modifier », description de jauge à la place de « Prévu / Réalisé ») : tests mis à jour, aucun retiré, aucun comportement perdu. Anciennes chaînes laissées dans `strings_history.xml` (fichier partagé avec le 072) : à nettoyer au 080.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-071-1 | CA1 : ligne entière cliquable ≥ 56 dp, ouvre la fiche ; ressenti en mots | `HistoryJScreensTest` (dév.) | OK |
| Q-071-2 | CA2 : coche + couleur sur le filtre actif ; filtres gardés (SavedStateHandle inchangé) ; « Sport : Tous » / « Période : 1 an » lus | `HistoryJScreensTest`, `HistoryViewModelTest`, `NavigationShellQaTest` | OK |
| Q-071-3 | CA3 : barre flottante de 120 dp simulée, 8 lignes, défilement au bout : bas de la dernière ligne ≤ haut de la barre | `HistoryJQaTest` (QA) | OK |
| Q-071-4 | CA4 : 360 × 780, 100 % : les trois jauges **entières** dans l'écran sans défiler (bornes, pas seulement « affichées ») ; « dont ≈ … estimés » écrit | `HistoryJQaTest` (QA), `HistoryJScreensTest` | OK |
| Q-071-5 | CA5 : « Supprimer » demande confirmation ; « Replanifier » et « Enregistrer comme faite » ≥ 56 dp ; description « Replanifier la séance : … » ; parcours 053 (calendrier, heure, refus des départs passés, Intervals) vert | `HistoryJScreensTest`, `HistoryQaScreensTest`, `ReplanScreenTest`, `ReplanViewModelTest`, `HistoryJQaTest` | OK |
| Q-071-6 | CA6, R1 à R4, R6 : bornes incluses, sodium − 20 / + 10 %, eau comparée à 10 mL près, « À la soif » sans flèche, « Non prévu », plus courte à 89 % et pas à 90 % ; tolérance lue dans `paramsJson` (défauts si illisible) | `RecordComparisonModelTest` (dév.) | OK |
| Q-071-7 | R5 : aucun « cible », « trop », « pas assez », « bien » dans `strings_history_j.xml` ; lecture des autres chaînes de la fiche (`strings_history.xml`) : aucune non plus | `HistoryJScreensTest`, lecture | OK |
| Q-071-8 | Cas limites du modèle : NaN, négatifs ⇒ « Non prévu » ; 12 000 / 9 000 mL ⇒ « 3 000 mL de moins » ; prévu de 4 mL (affiché 0) ⇒ « Non prévu » ou « hors plan » ; séance interrompue ⇒ fin inconnue, jamais « plus courte » | `HistoryJQaTest` (QA) | OK |
| Q-071-9 | CA7 : 200 %, jauges en lignes, aucune valeur tronquée ; ultra de 16 h (milliers, 40 caractères, tous les symptômes, note longue), à la soif, interrompue, pas démarrée, replanification, filtres sans résultat : aucun mot coupé | `HistoryJQaTest` (QA), `HistoryJScreensTest` | OK sauf Q-071-10 et Q-071-11 |
| Q-071-10 | Liste à 200 % : pastille « Interrompue » coupée « Interrompu\|e » | `HistoryJQaTest` (ignoré) | **BUG-123** |
| Q-071-11 | Fiche à 200 % : nom de prise coupé (« Barre amand\|e ») quand la pastille « Marquer pris » est à droite (régression du 071) | `HistoryJQaTest` (ignoré) | **BUG-124** |
| Q-071-12 | Mini-jauge d'une séance sans glucides prévus (« Non prévu ») : flèche « en dessous » dessinée, contraste ≈ 1,3:1 | lecture + capture QA | **BUG-123** |
| Q-071-13 | Contrastes AA clair et sombre : pastille « Pris » (`inTarget` sur `inTargetContainer`), « Marquer pris » (`onContainerAccent` sur `primaryContainer`) ≥ 4,5 ; flèche de la mini-jauge ≥ 3 sur les états colorés | `HistoryJQaTest` (QA) | OK |
| Q-071-14 | Attente ajoutée dans `NavigationShellQaTest` (filtre « 1 an ») : `waitUntil` sur l'option sélectionnée après le clic (l'état revient du ViewModel après la requête Room) ; les deux retours suivants lisent l'état déjà en mémoire du ViewModel gardé (`saveState`), sans attente nécessaire ; « Tout » n'existe que dans l'historique | lecture, test vert | OK, suffisant |
| Q-071-15 | Kit : `ChoiceOption.description`, `ActionPair.primaryDescription`/`secondaryDescription`, `ShapeGauge.targetValue` nullable, `SegmentedBlock` : rétrocompatibles ; conflit avec 063 et 065 (voir la fiche, « Revue + QA ») | lecture, `git diff` | à fusionner à la main |

### 60.1 Non vérifié, à suivre
- S25 : lisibilité en plein soleil de la mini-jauge fleur (24 dp), défilement des filtres au pouce, calendrier de replanification réel, « Enregistrer comme faite » puis correction des prises ; accord du porteur à noter dans la fiche.
- Phrase de bilan vide si aucun nutriment n'est compté alors qu'un plan existe (prises sans glucides, eau ni sodium) : un `Text("")` est posé ; cas quasi impossible, sans effet visible.

## 61. Produits J (1/2) : liste (073) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `d0e3b8b` de `feature/073-produits-liste`, comparée à `origin/integration/024-etape2`. Stratégie : tests du développeur relus, rendu natif du texte (`GraphicsMode.NATIVE`) à 200 % sur 360 dp, ajout de `ProductListQaTest` (dialogue du choix du type à 200 %, contrastes), suite complète, comparaison avec le worktree du 066 (ravito) qui partage le choix du type.

Tests modifiés (raison vérifiée) : `products_add` retiré ⇒ les tests qui attendaient le bouton attendent `products_intro`, l'audit d'accessibilité ouvre le choix par le « + » (`nav_add_product`), `ProductsScreenTest` (029 CA3) passe par « Crée ton premier produit » ; l'ouverture par le « + » reste couverte par `FuelAppTest`, `NavigationShellTest`, `NavigationShellQaTest` (QA-NS03). `products_favorite_label` ⇒ `products_favorite_add` / `_remove` (le test de bascule vérifie maintenant aussi le changement de description). Aucun test retiré, aucun comportement utile perdu.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-073-1 | CA1 : étoile pleine + « Retirer des favoris : X », vide + « Ajouter aux favoris : X », bascule, cible ≥ 48 dp, pas d'étoile sur un modèle | `ProductListScreenTest`, `ProductsScreenTest` | OK |
| Q-073-2 | CA2 : deux gels distincts par le nom (sans limite de lignes), « type · précision », valeurs, stock | `ProductListScreenTest` | OK |
| Q-073-3 | CA3 : liste à 200 %, 360 dp : aucun texte tronqué, débordant ou coupé dans un mot ; valeurs entières (espace insécable avant l'unité, milliers insécables) | `ProductListScreenTest`, `ProductListValuesTest` | OK |
| Q-073-4 | CA4 : dernière ligne au-dessus de la marge de la barre flottante | `ProductListScreenTest` | OK |
| Q-073-5 | CA5 : création par type, copie d'un modèle, ouverture, stock (049), pastilles (059), navigation | `ProductsScreenTest`, `ProductStockScreenTest`, `ProductIconQaTest`, `ProductDuplicateNavigationTest`, `FuelAppTest`, `NavigationShell*`, `AccessibilityAuditTest` | OK |
| QA-PL01 | Choix du type à 200 %, 360 dp, clair et sombre : police réellement agrandie dans le dialogue, aucun texte coupé, tronqué ou débordant (garde-fou : les textes du dialogue sont bien mesurés) | `ProductListQaTest` (QA) | OK |
| QA-PL02 | Choix du type à 200 % : les 5 options et « Annuler » atteignables, ≥ 48 dp ; « Boisson » rend le type et son modèle ; « Annuler » ferme | `ProductListQaTest` (QA) | OK |
| QA-PL03 | Choix du type sans modèle : modèle `null`, aucune ligne « À partir du modèle » | `ProductListQaTest` (QA) | OK |
| QA-PL04 | Contrastes AA clair et sombre : textes (nom, précision, aide, « Crée ton premier produit », « Stock bas » / « Épuisé ») ≥ 4,5 ; étoiles et formes des nutriments ≥ 3 | `ProductListQaTest` (QA) | OK |
| QA-PL05 | « glucose:fructose » : espace sans chasse (U+200B) après « glucose: » dans `products_detail_ratio` seulement ; le résumé du ravito (`products_summary_ratio`) garde le texte simple | `ProductListQaTest` (QA) | OK (voir 61.1) |
| Q-073-6 | Garde-fou 061 : aucune valeur visuelle en dur ajoutée (les `.dp` restants sont dans l'éditeur, 074) | `VisualTokensGuard*`, lecture | OK |
| Q-073-7 | Kit : `SegmentedItem` à contenu libre (même surface, ≥ 56 dp, un seul bouton) | `SegmentedItemContentTest` | OK ; **doublon avec le 066** ⇒ BUG-125 |
| Q-073-8 | Choix du type partagé avec le ravito : signature inchangée, `FuelingScreenTest` (« Crée ton premier produit » ⇒ « Gel ») vert | suite complète | OK |
| Q-073-9 | « Prescrire, pas contrôler » : le stock reste une information (texte + pastille), ne bloque ni le favori ni l'ouverture ; logique `Stock` inchangée | lecture | OK |
| Q-073-10 | Suite complète : appli 1 269 tests (71 ignorés), données 158 (1), moteur 439 ; lint sans nouvel avertissement | Gradle | OK au 2e passage ; 1er passage : échec instable de QA-NS04 ⇒ BUG-126 |

### 61.1 Points tranchés ou à suivre
- « glucose:fructose » : la coupure invisible n'est permise qu'après les deux-points, jamais dans un mot ; à 200 % on lit « glucose: / fructose 1:0,8 » (capture `073-liste-sombre-200`). Acceptable ; un lecteur d'écran ignore U+200B. Un test qui chercherait « glucose:fructose » en clair dans la liste ne le trouvera pas : passer par la ressource.
- « Stock bas » et « Épuisé » de même couleur (`StatusPill` `Below`, jaune + flèche) : acceptable, le mot porte la différence (règle « couleur + icône + mot »), comme au 049 ; un rouge pour « Épuisé » en ferait une alerte, contraire à « prescrire, pas contrôler ». À confirmer par le PO s'il souhaite distinguer.
- Contour en pointillé de « Crée ton premier produit » : `outline` (`#E3E6E0` sur `#F4F5F0`, environ 1,1:1), à peine visible en clair. Décoratif selon les specs (§1, `outlineVariant`), le texte citron identifie le bouton : conforme AA, à regarder sur le S25.
- Fleur (glucides) et gemme (sodium) à 12 dp : peu distinguables à 100 % sur les captures ; l'unité (g / mg) lève le doute. À regarder sur le S25.
- Non vérifié : rendu du dialogue sur appareil (fenêtre, police du système), ombre des lignes en clair, appui sur l'étoile avec gants.

## 62. Accueil J (2/2) : semaine, à venir, états (064, BUG-115, BUG-106) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `96e3b28` de `feature/064-accueil-semaine-a-venir-etats`, comparée à `origin/develop` (étape 2 et vague 1 incluses). Stratégie : relecture du diff (modèles purs `HomeWeekModel`, `HomeHeadlineModel`, lignes, menu, défilement), tests du développeur relus, rendu natif du texte (`GraphicsMode.NATIVE`) à 100 % et 200 % sur 360 dp, clair et sombre, ajout de `HomeWeekQaTest` et `HomeWeekRowMenuQaTest`, captures de contrôle à l'œil des lignes extrêmes (les textes d'une ligne lue d'un seul tenant sont hors de l'arbre sémantique : non mesurables par test), suite complète.

Tests retirés (raison vérifiée) : `CardButtonLayoutTest`, `PlannedStepButtonsTest`, `PlannedStepButtonsWrapQaTest`, `HomePlannedCardTest`, `HomePlannedCardQaTest` (composants supprimés). Comportements utiles et leur nouvelle couverture : ravito (appui sur la ligne → `onCompose`) et horaires, modifier, supprimer au menu « ⋮ » (`HomeWeekListTest` CA2) ; suppression **confirmée** puis effective, « Annuler » sans effet, « Caler les horaires » absent sans ravito (ancien bouton désactivé) (`HomeWeekRowMenuQaTest`, QA) ; « lecture » (`HomeStartButtonTest`) ; état des étapes (`PlannedSessionStepsTest`, `PlannedStepsQaTest`, pastilles) ; regroupement des produits (`PlanPreviewTest`, `PlanPreviewQaTest`). **Perdu** : la rangée d'icônes des produits du plan (031 CA1), remplacée par la pastille d'étape — choix à valider par le porteur.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-064-1 | CA1 : semaine du lundi au dimanche, nombre de séances par jour (héros compris), aujourd'hui lu sans la couleur, jour vide non appuyable | `HomeWeekModelTest`, `HomeWeekListTest` | OK |
| Q-064-2 | Décision du porteur : appui sur un jour → défilement jusqu'à sa 1re séance, jour entouré ; cible ≥ 48 dp ; jour dont la seule séance est le héros | `HomeWeekListTest`, `HomeWeekRowMenuQaTest` (QA) | OK (cibles de 48 dp qui débordent de ~2 dp sur les voisines : à essayer au S25) |
| Q-064-3 | CA2 : ligne ≥ 56 dp, mêmes destinations (calcul direct, séance enregistrée, fiche 045, plan) | `HomeWeekListTest`, `HomeUpcomingScreenTest`, `UpcomingDoneTest` | OK |
| Q-064-4 | Menu « ⋮ » d'une ligne : caler les horaires, modifier, supprimer après confirmation, annuler | `HomeWeekListTest`, `HomeWeekRowMenuQaTest` (QA) | OK |
| Q-064-5 | CA3 : marge de fin de 062 conservée | lecture (`LocalBottomBarClearance`), `NavigationShellTest` | OK |
| Q-064-6 | CA4 : hors ligne (avec/sans liste), clé refusée → « Vérifier la clé », service → « Réessayer », sans clé → « Connecter Intervals.icu », premier chargement ; reste de l'accueil utilisable | `HomeUpcomingScreenTest`, `HomeWeekQaTest` | OK |
| Q-064-7 | CA5 : « Tout voir » groupé par jour, barre du haut de J, même ligne | `HomeUpcomingScreenTest`, captures | OK ; ordre dans le jour ≠ accueil ⇒ BUG-127 |
| Q-064-8 | CA6 : 100 % / 200 %, 360 dp, clair/sombre : aucun mot coupé, aucun texte rogné, cibles ≥ 48 dp hors des lignes ; « … » seulement sur un nom (2 lignes, 4 au-delà de 130 %) | `HomeWeekQaTest` (QA) + captures `064-qa-*` | OK après correction 62.1 |
| Q-064-9 | « Cette semaine » et « Tout voir » à 200 % : écart ≥ 8 dp ou lien sous le titre | `HomeWeekQaTest` (QA) | **Échec** (2 dp) ⇒ corrigé en QA (`SectionHeader`) |
| Q-064-10 | BUG-115 CA1 à CA8 (dont minuit pile, heure connue avant inconnue, jour calendaire d'abord, changement d'heure d'octobre) | `HomeHeadlineUnknownTimeTest` | OK |
| Q-064-11 | BUG-115 CA9 : sous-titre « aujourd'hui » / « demain » | `HomeWeekListTest` | OK |
| Q-064-12 | BUG-115 dans la liste : heure inconnue non affichée, après les heures connues du jour | `HomeWeekModelTest`, `HomeWeekQaTest` (QA), captures | OK sur l'accueil ; « Tout voir » ⇒ BUG-127 |
| Q-064-13 | BUG-106 : contour du jour choisi sur aujourd'hui en `onPrimary` (≥ 3:1) | `KitInputsContrastQaTest`, `KitInputsCatalog` | OK |
| Q-064-14 | Garde-fou 061 : exceptions `UpcomingSection.kt` / `UpcomingTiles.kt` retirées, aucune valeur en dur | `VisualTokensGuardTest` | OK |
| Q-064-15 | Suite complète : appli 1 487 tests (94 ignorés), données 158 (1), moteur 439 ; lint : seuls des `UnusedResources` déjà listés pour le 080 | Gradle | OK |

### 62.1 Points tranchés ou à suivre
- `SectionHeader` (kit) : écart de 8 dp ajouté après le titre quand il y a un lien ; à 200 % « Tout voir » passe sous « Cette semaine » au lieu de le toucher. Vaut pour tous les écrans qui ont un lien de section.
- Choix à valider par le porteur : rangée d'icônes des produits (031) remplacée par la pastille d'étape ; « Horaires » passé au menu « ⋮ » (une action de plus pour caler les horaires d'une séance qui n'est pas au héros) ; semaine vide sans bande ni second message.
- Non vérifiable en test : textes des lignes (lues d'un seul tenant) — contrôlés sur captures ; geste réel sur la bande (cibles qui se chevauchent légèrement), défilement animé, menu avec gants.

## 63. Séance en cours J (2/2) : frise ondulée et cumuls (068) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `6f19d96` de `feature/068-seance-en-cours-frise-et-cumuls`, comparée à `origin/develop` (vague 1 incluse). Stratégie : relecture du diff (frise, modèle pur, cumuls, kit), captures du développeur, tests du développeur, tests 200 % du 067 (`LiveSessionJLargeFontQaTest`, rendu natif) relancés sur les nouvelles lignes, ajout de `WavyTimelineQaTest` (ultra de 16 h, 64 prises, perle en cours mesurée au pixel, stabilité de l'état seconde par seconde), suite complète.

Libellés renommés : `live_state_ok/behind/ahead` sans symbole (l'icône est dans le badge), `live_value_g/ml/mg` avec espace insécable ; les tests lisent les ressources, `LiveSessionScreenTest` mis à jour. Aucun test retiré.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-068-1 | CA1 : une perle par prise du plan, dans l'ordre ; description « 3 prises faites sur 6, prochaine à 1:20 », sans prochaine, sans prise ; ultra : 64 perles, « 23 prises faites sur 64, prochaine à 7:45 » | `WavyTimelineModelTest`, `LiveSessionWaveScreenTest`, `WavyTimelineQaTest` (QA) | OK |
| Q-068-2 | CA2 : aucune animation (ni `animate*`, ni transition infinie, ni horloge de dessin) ; « Supprimer les animations » sans objet ; l'onde suit le temps de course, figée en pause, bornée à la fin | lecture, `WavyTimelineModelTest` | OK |
| Q-068-3 | CA3 : forme + icône + mot sur chaque ligne (OK vert coche, En retard jaune flèche bas, En avance neutre flèche haut, À la soif goutte neutre) | `LiveSessionWaveScreenTest`, `KitLiveAdditionsTest`, captures | OK |
| Q-068-4 | CA4 : pause = onde grise ; faite (coche) et sautée (trait) distinguables sans couleur sur un plan normal ; sautée non comptée | captures, `LiveSessionWaveScreenTest` | OK ; **sur une longue séance, illisible** ⇒ BUG-130 |
| Q-068-5 | CA5 : état de la frise inchangé dans un pas de 1/1000 ; ≤ 1 changement par seconde pour 10 min, 2 h, 16 h ; aucun en pause | `WavyTimelineModelTest`, `WavyTimelineQaTest` (QA) | OK (voir 63.1) |
| QA-WT01 | Ultra 16 h : la perle « en cours » n'est pas recouverte par la suivante (pixel ambre à 6 dp du centre) | `WavyTimelineQaTest` (QA) | KO puis corrigé ⇒ BUG-129 |
| QA-WT02 | Captures ultra 16 h à 100 % et 200 % (facultatives, `FUEL_CAPTURES_DIR`) | `WavyTimelineQaTest` (QA) | produites, voir BUG-130 |
| Q-068-6 | 200 % sur 360 dp, rendu natif : cumuls (glucides, eau, sodium), mode « prête » (débits), pause, prise due : aucun texte coupé, tronqué ou débordant ; cibles ≥ 48 dp | `LiveSessionJLargeFontQaTest` (067), captures `068-apres-*-200` | OK |
| Q-068-7 | Contrastes AA : variante `Neutral` (forme `gaugeTrack`, contenu `onSurface`) en clair et sombre ; séance toujours sur `LiveSessionPalette` (fond noir) quel que soit le thème | `NutrientKitContrastTest`, `KitLiveAdditionsTest`, captures clair = sombre | OK |
| Q-068-8 | Mode « prête » : « Ta cible pour la séance », débits (« 80 g/h », « 350 mg/h »), badge neutre sans état ni barre, plus de « 0 / 0 g OK » | `LiveSessionWaveScreenTest` | OK |
| Q-068-9 | Kit : `NutrientBadgeVariant.Neutral`, `showStateWord = false` ; pas de pastille d'état sur `Neutral` ; autres variantes inchangées | `KitLiveAdditionsTest`, suite du kit | OK |
| Q-068-10 | Garde-fou 061 : aucune valeur visuelle en dur (dimensions en `FuelDimens.gridUnit`) ; aucun ViewModel, moteur ou donnée modifiés | `VisualTokensGuard*`, lecture | OK |

### 63.1 Points tranchés ou à suivre
- CA5 : le `TimelineState` égal d'une seconde à l'autre fait sauter la recomposition de la frise, mais le `Canvas` partage le calque de dessin de l'écran : quand le chrono change (chaque seconde), le dessin de la frise (onde échantillonnée tous les 2 px) est probablement refait aussi. Le critère reste tenu (au plus un redessin par seconde, cadence de la route inchangée) ; la phrase « ni recomposé ni redessiné » de la fiche est trop forte. Amélioration possible, non exigée : `Modifier.graphicsLayer()` sur la frise pour l'isoler dans son propre calque. Non mesurable en Robolectric (le rendu logiciel redessine tout).
- Hypothèses jugées : « En avance » neutre (gris + flèche haut) : d'accord, cohérent avec « prescrire, pas contrôler » et l'écran d'avant ; prise manquée dessinée comme sautée : acceptable (même sens pour la suite de la séance), à confirmer par le PO ; mode « prête » avec les débits : meilleur que « 0 / 0 OK » ; perles qui se chevauchent : non acceptable telles quelles sur une ultra ⇒ BUG-130.
- Lignes de cumul : selon la largeur des chiffres, la ligne Glucides garde le mot d'état à droite et la ligne Sodium le passe sous le libellé (capture `068-apres-milieu-sombre-100`) ; pas de texte coupé, léger manque d'alignement, à regarder sur le S25.
- Non vérifié : fluidité et consommation réelles sur le S25 (profilage GPU), lecture en plein soleil de l'onde grise en pause, frise d'une séance prolongée au-delà de la durée prévue (onde bornée à 100 %).

## 64. Horaires des prises J (2/2) : frise des prises (070) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `1a8a5d6` de `feature/070-horaires-frise-des-prises` (PR #88), comparée à `origin/develop` (étape 2 et vague 1 incluses). Stratégie : tests du développeur relus, rendu natif du texte (`GraphicsMode.NATIVE`) sur 360 dp de 100 à 130 % (frise) et à 200 % (liste), ajout de `ScheduleTimelineJQaTest`, captures du développeur regardées (clair, sombre, 100 %, 150 %), pixels des badges mesurés sur la capture sombre, suite complète.

Tests modifiés (raison vérifiée) : `ScheduleTimelineQaTest` (séance sans boisson) cherche l'absence de « Eau : » au lieu de la légende supprimée « Sous la frise… » (l'absence de « Sous la frise » reste vérifiée) ; garde-fou 061 sans exception pour `ScheduleTimelineView.kt`. Aucun test retiré ; seuils d'écartement et de non-chevauchement du 030 inchangés. Libellé renommé « Ajouter une prise » ⇒ « Ajouter » (visible) : la description reste « Ajouter une prise », aucun test ne cherchait l'ancien texte.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-070-1 | CA1 : chaque prise de la frise ≥ 48 dp avec sa description « Prise à 1:00 (10:30) : … » ; écartement du 030 conservé | `ScheduleTimelineJTest`, `ScheduleTimelineLayoutQaTest`, `ScheduleTimelineTest` | OK |
| Q-070-2 | CA2 : prise choisie seule à 44 dp (les autres à 36), ambre plein, état « Détail affiché » ; « Déplacer » / « Supprimer » comme en liste | `ScheduleTimelineJTest`, `ScheduleTimelineScreenTest` | OK |
| Q-070-3 | CA3 : « Eau : 2 bidons, le premier fini vers 1:15. Bois ~67 mL toutes les 10 min, en continu. » ; absente sans boisson | `ScheduleTimelineJTest`, `ScheduleTimelineQaTest` | OK ; libellé « Eau : » pour une boisson sucrée ⇒ BUG-131 (PO) |
| Q-070-4 | CA4 : à 150 % la liste remplace la frise, « Frise » grisée, phrase d'explication, « Ajouter » présent ; à 130 % la frise reste ; seuil pur 1,3 (JVM) ; la liste choisie reste la liste | `ScheduleTimelineJTest`, `ScheduleTimelineTest` | OK |
| Q-070-5 | CA5 : aucune couleur ni taille de texte en dur (garde-fou sans exception) ; restent des `dp` de géométrie (largeur d'heure 64, tiges 1,5, pastille +N 10/-6), hors périmètre du garde-fou | `VisualTokensGuardTest`, lecture | OK |
| QA-HF01 | 100, 115 et 130 % sur 360 dp, prise choisie ouverte : aucun texte ellipsé, rogné ou coupé dans un mot (frise, heures, carte, « Supprimer ») ; heures des graduations sans chevauchement ; « Frise », « Liste », « Ajouter » dans la largeur de l'écran | `ScheduleTimelineJQaTest` (QA, natif) | OK |
| QA-HF02 | 200 % sur 360 dp : liste à la place de la frise, phrase de bascule, « Ajouter » ≥ 48 dp, aucun texte coupé sur tout l'écran | `ScheduleTimelineJQaTest` (QA, natif) | OK |
| QA-HF03 | Vue Liste : « Ajouter » reste sur la rangée (≥ 48 dp) ; un seul bouton d'ajout (l'ancien bouton sous la liste est retiré) ; état vide : action « Ajouter une prise » conservée (069) | `ScheduleTimelineJQaTest`, `ScheduleScreenJTest` | OK |
| QA-HF04 | Lecture seule : ni « Ajouter », ni « Supprimer » dans la carte de la prise choisie ; « Fermer le détail » présent | `ScheduleTimelineJQaTest` (QA) | OK |
| QA-HF05 | « Supprimer » depuis la carte de la frise : confirmation ; « Annuler » ne supprime rien ; confirmer supprime la bonne prise | `ScheduleTimelineJQaTest` (QA) | OK |
| QA-HF06 | Pastilles de la vue Liste à la forme du nutriment principal (`ShownNutrient`), badges de la frise et arches des bidons (dév.) | `ScheduleTimelineJQaTest`, `ScheduleTimelineJTest` | OK |
| QA-HF07 | Contrastes clair et sombre : pastille « +N » et phrase « Eau » ≥ 4,5 ; icône du badge (conteneur ambre + voile 14 %) ≥ 3 (4,19 en clair), icône du badge choisi ≥ 3, badge choisi / bloc ≥ 3 | `ScheduleTimelineJQaTest` (QA) ; capture sombre : fond `#55381D`, icône `#FFB870` | OK |
| QA-HF08 | Kit `ProductIconBadge` : ajout de la seule sémantique `ShownNutrient` (rendu inchangé), testée | `ScheduleTimelineJTest`, lecture | OK |
| QA-HF09 | BUG-112, horaires alignés : « Quitter sans enregistrer ? » en deux boutons texte (« Quitter » n'est plus en `Danger`), même encre qu'« Annuler » | `ScheduleBackProtectionTest` | OK (corrigé en QA) |
| Q-070-6 | Suite complète (`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug`) | Gradle | OK : appli 1 510 tests (95 ignorés), aucun échec |

### 64.1 Points tranchés ou à suivre
- **Hauteur de la frise** : environ 150 dp sans rangée décalée (deux lignes d'heures exigées par le 030), plus avec la ligne de boisson, au lieu des 120 dp du §2. Accepté : les seuils du 030 priment (fiche, « Tests existants impactés ») ; à regarder sur le S25 par le porteur.
- **« Eau : »** pour une boisson d'effort sucrée : trompeur (la ligne « dont boisson en continu : … 60 g de glucides » est juste au-dessus) ⇒ BUG-131, à trancher par le PO.
- Rangée « Frise / Liste / Ajouter » : tient sur une rangée sur 360 dp jusqu'à 130 % (mesuré) ; à 411 dp (capture), proportions conformes.
- Pastille « +N » décalée de 10 dp à droite de la cible : peut être coupée par le bord droit de la frise défilante pour un regroupement sur la dernière prise ; non reproduit avec les données de test, à regarder sur le S25.
- Non vérifié : défilement horizontal réel au doigt (gants), police du système > 130 % sur l'appareil (bascule), rendu du badge choisi en plein soleil.

## 65. Séance terminée et ressenti J (072) et BUG-112 (partie « Ressenti ») — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `f41f7a7` de `feature/072-ressenti-et-fin-de-seance` (PR #89), comparée à `origin/develop` (étape 2 et vague 1 comprises). Stratégie : tests du développeur relus (`FeedbackJScreenTest` sur le vrai `FeedbackRoute` + Room), ajout de `FeedbackJQaTest` (8 tests : retour système sans saisie, « Annuler » depuis la fiche, textes exacts et rendu de la boîte, mort du processus, police à 200 % en rendu natif, contrastes), captures du développeur relues (clair, sombre, 100 et 200 %), rendu de la boîte produit par le test (`FUEL_QA_DIALOG_DIR`).

Tests modifiés par le développeur (raison vérifiée) : `HistoryScreensTest` (la ligne « Glucides : 65 g sur 90 g prévus » devient la jauge, mêmes chiffres vérifiés par la description), `FeedbackScalesQaTest` et `HistoryQaScreensTest` (une réponse donnée ⇒ passage par « Quitter », voulu par BUG-112). Aucun test retiré, aucun libellé renommé.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-072-1 | CA1 : 3 appuis + « Enregistrer le ressenti » (4 appuis comptés), bouton visible sans défiler, ressenti écrit en base | `FeedbackJScreenTest` | OK |
| Q-072-2 | CA2 : pictogramme + mot ; choix ≥ 56 dp ; seul le choix sélectionné porte le contour de 2 dp (repère sans la couleur) + état « sélectionné » | `FeedbackJScreenTest` | OK |
| Q-072-3 | CA3 : « Plus tard » sans saisie ⇒ sortie directe, séance terminée ; avec saisie ⇒ boîte | `FeedbackJScreenTest`, `FeedbackScalesQaTest`, `HistoryScreensTest` | OK |
| Q-072-4 | CA4 : à 200 %, les 3 questions en colonne (`stacks` > 130 %), choix ≥ 56 dp | `FeedbackJScreenTest`, `FeedbackScalesTest` | OK |
| Q-072-5 | 200 % sur 360 dp, écran le plus chargé (3 jauges, estimés, symptômes, note, rappel, paire) : aucun mot coupé, rien de tronqué ni débordant (rendu natif) | `FeedbackJQaTest` (QA) | OK |
| Q-072-6 | Jauges de fin de séance : `RecordComparisonModel`, mêmes phrases que la fiche (« 50 g de moins », « Comme prévu », « dont ≈ … estimés ») ; aucun « trop / pas assez » (prescrire, pas contrôler) ; sans plan : « Glucides : x g » | `HistoryScreensTest`, `HistoryJQaTest`, lecture | OK |
| Q-072-7 | Mise en commun des jauges (≈ 100 lignes en double avec `HistoryScreens.kt`) dans `RecordGauges.kt` (`RecordGaugesRow`, `RecordNutrientGauge`, `gapTexts`, `unitOf`), sans changement de rendu ni de lecture | suite complète (fiche et fin de séance) | OK (fait en QA) |
| Q-072-8 | Pictogrammes : trait 1,5 sur 24 partout (2 dp à 32 dp), dessins originaux, teinte unique | lecture des `ic_feeling_*.xml`, captures | OK |
| Q-072-9 | Contrastes AA clair et sombre : choix non choisi, choisi, repère, rappel ≥ 4,5 ; contour sur le bloc ≥ 3 | `FeedbackJQaTest` (QA) | OK |
| Q-072-10 | Garde-fou 061 : aucune valeur visuelle nouvelle en dur (`SPACING_DP`/`PADDING_DP` existaient, déplacés avec `TileLayout`) | `VisualTokensGuard*`, lecture | OK |
| Q-B112-6 | CA6 : réponse changée, flèche ⇒ boîte ; « Annuler » garde ; « Quitter » n'écrit rien ; ressenti enregistré modifié + retour système ⇒ base inchangée | `FeedbackJScreenTest` | OK |
| Q-B112-6b | CA6 : sans saisie, flèche ⇒ sortie directe ; retour système **non intercepté** (passe à la navigation) ; avec saisie, la navigation ne le voit pas ; retour système boîte ouverte ⇒ boîte fermée, saisie gardée | `FeedbackJScreenTest`, `FeedbackJQaTest` (QA) | OK |
| Q-B112-6c | « Quitter » (ex-« Annuler », BUG-133) depuis la fiche : pré-rempli non modifié ⇒ direct ; symptôme coché ⇒ boîte, « Annuler » garde, « Quitter » laisse la base intacte ; une note seule suffit à demander | `FeedbackJQaTest` (QA) | OK ; libellé corrigé (BUG-133) |
| Q-B112-7 | CA7 : « Plus tard » avec / sans saisie ; séance reste terminée | `FeedbackJScreenTest` | OK |
| Q-B112-8 | CA8 : rotation (`StateRestorationTester`) et **mort du processus** (nouveau ViewModel nourri du seul `SavedStateHandle`, boîte ré-affichée une fois le chargement fini) | `FeedbackJScreenTest`, `FeedbackJQaTest` (QA) | OK |
| Q-B112-9 | CA9 : textes exacts du tableau (« Quitter sans enregistrer le ressenti ? », « Ce que tu as noté sera perdu. », « Quitter » / « Annuler ») en ressources, tutoiement ; deux boutons texte de même poids (aucun mis en avant), ≥ 48 dp à 100 et 200 % ; aucun mot coupé dans la boîte à 200 % | `FeedbackJQaTest` (QA), rendu de la boîte | OK |
| Q-072-11 | Suite complète : appli 1 512 tests (96 ignorés), données 158 (1), moteur 439 ; spotless, lint, assemble | Gradle | OK |

### 65.1 Non vérifié, à suivre
- S25 (BUG-112 CA10) : geste retour depuis le bord et flèche sur le ressenti (fin de séance et fiche), boîte et police du système réelles ; lisibilité des pictogrammes au trait de 2 dp en plein soleil ; accord du porteur à noter dans la fiche.
- À 200 %, la zone flottante (rappel sur 2 lignes + paire « Plus / tard » | « Enregistrer / le ressenti ») occupe environ 170 dp : le contenu défile dessous, rien n'est caché, mais l'écran utile est réduit sur un petit téléphone ; à regarder sur le S25.
- ~~Boîte des horaires (`ScheduleScreens.kt`) : « Quitter » en `Danger`, contraire à BUG-112~~ : **corrigé au 070** (deux boutons texte de même poids, `ScheduleBackProtectionTest`) ; depuis le 080, toutes les boîtes passent par la paire de boutons du kit (`DialogButtons`, BUG-152).
- Symptômes en bascules locales (le kit n'a pas de choix multiple) : à remonter dans le kit si un autre écran en a besoin (080).

## 66. Produits J (2/2) : éditeur (074) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `949c6ce` de `feature/074-produits-editeur` (PR #90), comparée à `origin/develop` (vague 1 comprise). Stratégie : écran sans état (`ProductEditorContent`) sous Robolectric en rendu natif (`GraphicsMode.NATIVE`), 360 × 780 dp et 200 % en sombre pour la paire flottante empilée ; contrastes calculés sur les palettes claire et sombre ; captures avant / après du développeur relues (clair, sombre, 100 et 200 %) ; parcours avec ViewModel (enregistrement, BUG-017, BUG-055, copie, rappel de stock, stock 049) par les tests existants. Tests QA : `ProductEditorQaTest` (7), `ProductEditorDialogQaTest` (2).

Tests modifiés par le développeur (raison vérifiée) : `performScrollTo()` retiré devant « Enregistrer », « Créer le produit » et « Supprimer le produit » (`ProductsScreenTest`, `ProductIconScreenTest`, `ProductIconQaTest`, `ProductStockReminderScreenTest`, `ProductStockReminderQaTest`, `ProductDuplicateNavigationTest`) : ces boutons sont dans l'action flottante, hors du défilement, donc toujours à l'écran. Les `assertIsDisplayed()` / `assertIsEnabled()` qui suivaient sont gardés (ils vérifient désormais la visibilité **sans** défilement, c'est plus strict). Aucun test retiré, aucun comportement perdu. Libellé renommé : « Vert » ⇒ « Citron » (`product_accent_green`), aucun test ne cherchait « Vert ».

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-074-1 | CA1 : borne dépassée (600 g, −1 g, 500,1 g ; 500 g accepté), saisie illisible (« abc »), nom de 41 caractères : état d'erreur sur le champ + phrase dessous, dès la saisie | `ProductEditorScreenTest` (dév.), `ProductEditorQaTest` (QA) | OK |
| Q-074-2 | CA1 / BUG-017 : rien en erreur à l'ouverture d'un formulaire vide ; « Enregistrer » appuyable, l'appui signale Nom et Glucides « Obligatoire » + bandeau « Corrige les champs… » ; « Enregistrer » inactif seulement pendant l'écriture | `ProductEditorQaTest`, `ProductsScreenTest`, `ProductsViewModelsTest` | OK — voir 66.1 (texte du CA1) |
| Q-074-3 | Échec d'écriture : `ErrorBanner` avec « Réessayer », qui relance l'enregistrement | `ProductEditorQaTest` (QA) | OK |
| Q-074-4 | CA2 : dernier champ (seuil) amené à l'écran au-dessus de l'action flottante, à 100 % (dév.) ; à 200 % sur 780 dp (paire empilée) pour Nom, Volume, Glucides (g/L), Stock, Seuil, **et la phrase d'erreur du seuil** | `ProductEditorScreenTest`, `ProductEditorQaTest` | OK (clavier réel : non simulable, voir 66.2) |
| Q-074-5 | CA3 : forme de l'aperçu selon le type et la saisie (gel fleur, boisson arche, pastille gemme ; « Autre » 0 g / 200 mg ⇒ gemme, 30 g ⇒ fleur) ; icône et accent choisis ; citron présélectionné ; pastilles de la grille et nuances dans la même forme | `ProductEditorScreenTest`, `ProductEditorModelTest` (dév.), captures | OK |
| Q-074-6 | CA4 : « Supprimer le produit » = moitié `Danger` de la paire (≥ 48 dp), confirmation, « Annuler » garde le produit ; absent à la création et sur une copie ; retour avec modifications ⇒ « Quitter sans enregistrer ? », sans modification ⇒ sortie directe | `ProductEditorScreenTest`, `ProductsScreenTest`, `ProductEditorQaTest` | OK |
| Q-074-7 | CA4 : BUG-055 (clavier fermé à l'enregistrement, éditeur fermé seulement s'il est encore affiché, retour pendant l'écriture) | `ProductDuplicateNavigationTest`, `PopIfCurrentTest`, `TabStackQaTest`, `SubScreenDismissKeyboardQaTest` | OK |
| Q-074-8 | CA5 : 200 %, 360 dp : boisson en modification et gel en erreur (dév., clair) ; **sombre**, 780 dp : pastille de sel avec copie d'un modèle, « Utilisé dans le plan de 3 séances », nom trop long, sodium hors bornes, bandeau d'erreur et échec d'écriture ; « Autre » illisible ; boisson par litre ; gel avec stock et seuil en erreur — aucun texte tronqué, débordant ou coupé dans un mot ; −1 / +1 / + N tiennent côte à côte | `ProductEditorScreenTest`, `ProductEditorQaTest` | OK |
| Q-074-9 | Dialogues à 200 % : suppression et « Quitter sans enregistrer ? » (360 dp, clair) ; « + N » (champ, sombre, plafond 10 000 ⇒ erreur sous le champ, « Annuler » ne change rien) : aucun défaut de texte, boutons ≥ 48 dp | `ProductEditorDialogQaTest` (QA) | OK (« + N » à 320 dp, voir 66.1) |
| Q-074-10 | Contrastes AA clair et sombre : aide de l'aperçu et nom du nutriment sur la carte ≥ 4,5 ; coche (`onContainerAccent` sur `primaryContainer`), contour de la case choisie, nuances et icônes des 4 accents sur case et case choisie ≥ 3 ; citron par défaut = olive `accentText` en clair (jamais le citron vif sur blanc, ≥ 4,5 sur blanc) | `ProductEditorQaTest` (QA) | OK |
| Q-074-11 | Cibles ≥ 48 dp : paire, « Dupliquer », −1 / +1 / + N, cases d'icône et de couleur (56 dp) | `ProductEditorScreenTest`, `ProductEditorQaTest`, lecture | OK |
| Q-074-12 | « Un produit porte déjà ce nom » : affiché, non bloquant, champ pas en erreur ; constaté en gris comme l'aide (avant le 074 : couleur d'erreur) | `ProductEditorQaTest`, `ProductsScreenTest`, `ProductEditorScreenTest` | **BUG-135** (mineur) : corrigé le 02/12/2026, avertissement jaune + icône « Attention », sans erreur ni blocage |
| Q-074-13 | Garde-fou 061, aucun ViewModel / moteur / donnée modifié ; nouveau `ProductEditorModel` (logique pure, R3) ; fichiers dans le périmètre (`ProductsScreens.kt` partie éditeur, `ProductIconPicker.kt`, textes) ; kit non modifié à la revue, puis variante « avertissement » de `FuelTextField` ajoutée pour BUG-135 | `VisualTokensGuard*`, `git diff` | OK |
| Q-074-14 | Suite complète : appli 1 516 tests (96 ignorés), données 158 (1), moteur 439 ; spotless, lint et assemblage verts | Gradle | OK |

### 66.1 Points tranchés ou à suivre
- **CA1, « Enregistrer indisponible tant que la saisie est invalide (règle actuelle) »** : la règle actuelle est celle du BUG-017 (bouton toujours appuyable, l'appui signale les champs). Le développeur l'a gardée, à raison : la désactiver empêcherait de signaler « Obligatoire » sur un formulaire vide et reviendrait sur une décision validée. Conforme à la règle actuelle ; **le texte du CA1 est à corriger** (PO).
- **Piège Robolectric élargi** (§59.1) : un dialogue à champ (« + N ») en `w360dp` ne se met jamais au repos **même en rendu natif** (« Compose did not get idle after … 60 SECONDS »). À la largeur par défaut (320 dp) il passe. Les tests de dialogue à champ restent hors `w360dp`.
- Grille d'icônes : 5 cases de 56 dp par ligne sur 360 dp, un vide à droite ; esthétique, à voir avec le porteur.
- « Supprimer le produit » passe sur deux lignes dans sa moitié à 100 % (mots entiers) ; la paire s'empile à 200 % : elle occupe alors environ un cinquième de la hauteur, clavier fermé.

### 66.2 Non vérifié, à suivre
- S25 : clavier réel ouvert sur le champ du bas (seuil, sodium d'une boisson) : champ et phrase d'erreur visibles entre la barre du haut et la paire ; à 200 % avec la paire empilée, la zone visible restante (environ 780 − barre − clavier − paire) doit encore montrer un champ entier.
- S25 : dialogue « + N » à 200 % sur l'appareil (piège Robolectric ci-dessus : le rendu réel n'a pas pu être testé en 360 dp).
- Lisibilité en plein soleil de l'aperçu (fond de la pastille à 14 % de l'accent) et de la coche de la case choisie ; accord du porteur à noter dans la fiche.

## 67. Accueil : profil d'intensité d'une séance enregistrée (BUG-137) et « Démarrer » en triangle seul (BUG-139) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `67284c9` de `fix/BUG-137-139-accueil-lignes` (PR #97), comparée à `origin/develop`. Stratégie : relecture du diff (`UpcomingTiles.kt` : `AppRow`, `stepsBySavedSession` ; `UpcomingSection.kt`), du chemin des données (`UpcomingWorkoutsRepository.ui`, `savedIntervalsSessions`, `HomeWeekModel.rows`) et de l'analyse « 00:00 » (mapper, formulaire, `SessionEntity`, `HomeHeadlineModel.timeUnknown`) ; tests du développeur relus (`HomeWeekRowsFixTest`, rendu natif) ; captures avant / après relues (clair, sombre, 200 %) ; ajout de `HomeWeekRowsFixQaTest` (10 tests, cas limites de la correspondance et 200 %) ; suite complète.

Aucun ViewModel, modèle pur, donnée ni texte modifié ; aucune valeur visuelle en dur (jetons `FuelDimens`, `palette.accentText`) ; aucun test retiré ni libellé renommé.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-137-1 | CA1 : séance de l'appli importée d'Intervals.icu avec étapes ⇒ profil sur sa ligne, une seule ligne (pas de doublon) | `HomeWeekRowsFixTest` | OK |
| Q-137-2 | CA2 : événement sans étapes, séance manuelle ⇒ aucun profil | `HomeWeekRowsFixTest` | OK |
| Q-137-3 | CA3 : 200 %, 360 dp : profil affiché et large ; ligne prête : triangle 48 dp et profil dans l'écran ; textes de la ligne contrôlés sur capture (lus d'un seul tenant, hors arbre : voir §62) — « Tempo 20 / min » passe à la ligne entre deux mots | `HomeWeekRowsFixTest`, `HomeWeekRowsFixQaTest` (QA), captures | OK |
| Q-137-4 | Événement supprimé d'Intervals.icu (absent de la liste reçue) : la ligne de la séance reste, sans profil | `HomeWeekRowsFixQaTest` (QA) | OK (limite documentée) |
| Q-137-5 | Deux séances liées au même événement : l'événement pointe vers la plus récente (id le plus grand, `savedIntervalsSessions`) ; elle seule a le profil, l'autre non ; l'événement n'est pas répété | `HomeWeekRowsFixQaTest` (QA) | OK — limite, voir 67.1 |
| Q-137-6 | Hors ligne avec liste déjà reçue : profil conservé ; hors ligne sans liste, ou sans clé : ligne sans profil, rien ne plante | `HomeWeekRowsFixQaTest` (QA) | OK |
| Q-137-7 | Événement lié à une séance absente de la semaine : la ligne Intervals.icu garde son profil ; séance enregistrée au bloc héros : événement non répété, pas de profil inventé (héros hors périmètre) | `HomeWeekRowsFixQaTest` (QA) | OK |
| Q-137-8 | `stepsBySavedSession` : premier événement avec étapes gagne, un événement sans étapes n'écrase rien, liste vide ⇒ rien | `HomeWeekRowsFixTest`, `HomeWeekRowsFixQaTest` | OK |
| Q-137-9 | Aucune requête réseau de plus : la correspondance est calculée (`remember(ui.items)`) sur la liste déjà dans `UpcomingUi` ; aucun appel au dépôt ajouté | lecture du diff | OK |
| Q-137-10 | Analyse « 00:00 » de la fiche (non corrigé, décision PO) | lecture | Juste, avec une précision : voir 67.1 |
| Q-139-1 | CA1 : triangle seul, sans disque plein, clair et sombre (rendu réel : < 30 % de la cible, fond de la ligne au-dessus du triangle) | `HomeWeekRowsFixTest` | OK |
| Q-139-2 | CA2 : cible 48 × 48 dp (100 % et 200 %), même action (bonne séance), description « Démarrer la séance : … » inchangée (aucune ressource modifiée), une seule par ligne prête | `HomeWeekRowsFixTest`, `HomeWeekRowsFixQaTest` (QA) | OK |
| Q-139-3 | CA3 : olive `#4A6B00` en clair (≈ 6:1 sur la ligne), citron `#C8F03C` en sombre (≈ 13:1), jamais le citron sur blanc | `HomeWeekRowsFixTest`, captures | OK |
| Q-139-4 | Bouton géant « Démarrer » du bloc héros inchangé | lecture du diff | OK |
| Q-137-139 | Suite complète : appli 1 601 tests (106 ignorés), données 158 (1), moteur 439 ; spotless, lint et assemblage verts | Gradle | OK |

### 67.1 Points tranchés ou à suivre
- **Deux séances liées au même événement** : seule la plus récente a le profil (la correspondance part de l'événement, qui ne connaît qu'une séance). Cas rare (l'appli ouvre la séance déjà enregistrée au lieu d'en créer une autre, 036 CA2) ; acceptable, pas de fiche de bug.
- **Analyse « 00:00 »** : juste (l'enregistrement perd « heure inconnue » ; `SessionEntity` n'a que `plannedStartAt`). Précision pour le PO : le cas exact du porteur (« 00:00 ») est un événement à minuit pile, pour lequel `startTimeDefaulted` est **faux** ; le formulaire ne le marque donc pas comme heure par défaut. L'option 1 de la fiche (« heure pré-remplie par défaut non changée ») ne corrigerait que le cas 09:00 si elle s'appuie sur `startTimeDefaulted` ; pour couvrir 00:00 il faut s'appuyer sur `HomeHeadlineModel.timeUnknown(workout)` (date seule **ou** minuit pile) au pré-remplissage.
- Le profil d'une séance enregistrée dépend de la liste Intervals.icu en mémoire : absent au démarrage hors ligne, présent dès la première liste reçue.

### 67.2 Non vérifié, à suivre
- S25 : séance Intervals.icu à étapes enregistrée sans ravito ⇒ profil sous « À composer » ; séance prête ⇒ triangle olive (clair) / citron (sombre), appui avec gants, lisibilité en plein soleil du triangle olive.

## 68. BUG-138 : croix « Fermer » du parcours plan / ravito / horaires — revue et QA

Revue + QA du 02/12/2026 (PR #99). Kit : paramètre facultatif `onClose` de `SubScreen` (croix à droite du titre, même `TopBarIconButton` que la flèche, 48 dp). Navigation : `NavController.closeFlow(entry)` (`ui/FuelApp.kt`) déduit l'onglet d'origine de la pile (l'onglet autre que l'accueil présent dans la pile, sinon l'accueil) puis dépile jusqu'à sa racine sans garder le parcours. Aucun ViewModel, moteur ni donnée touché ; aucun test retiré ; aucun libellé renommé (nouveau texte `navigate_close` « Fermer »).

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-138-1 | CA1 : croix présente sur « Composer le ravito » (aussi « Voir le plan », même route) et « Horaires des prises », cible ≥ 48 dp ; absente si l'écran ne reçoit pas `onClose` | `CloseFlowScreensTest` (dév.) | OK |
| Q-138-2 | CA2 : accueil → « Voir le plan » → « Horaires des prises » → croix ⇒ accueil seul dans la pile ; le retour système ferme ensuite l'activité (appli réelle) | `CloseFlowNavTest`, `CloseFlowTest` (dév.) | OK |
| Q-138-3 | CA3 : modifications non enregistrées ⇒ boîte BUG-112 (ravito : « Quitter sans enregistrer ? », horaires : « Quitter sans enregistrer les horaires ? ») ; « Annuler » reste ; « Quitter » ferme tout le parcours si la boîte vient de la croix, revient d'un écran si elle vient de la flèche ou du retour système | `CloseFlowScreensTest` (dév. + QA) | OK |
| Q-138-4 | CA3 : boîte ouverte par la croix, puis rotation / restauration d'état : « Quitter » ferme toujours le parcours (`leaveByClose` en `rememberSaveable`) | `CloseFlowScreensTest` (QA) | OK |
| Q-138-5 | Croix puis « Annuler », puis flèche puis « Quitter » : un seul écran en arrière (l'origine de la boîte est bien réécrite) | `CloseFlowScreensTest` (QA) | OK |
| Q-138-6 | CA4 : parcours ouvert depuis l'onglet Historique (« + ») ⇒ retour à la racine Historique ; depuis Réglages ⇒ Réglages | `CloseFlowTest` (dév.), `CloseFlowPathsTest` (QA) | OK |
| Q-138-7 | Piles réellement produites par `openTab` (`saveState` faux depuis l'accueil) : Historique → Produits → Historique puis parcours ⇒ Historique ; Historique → Accueil puis parcours depuis l'accueil ⇒ accueil (l'onglet quitté n'est plus dans la pile, pas de faux « Historique ») ; « Voir tout » (semaine) → plan ⇒ racine de l'accueil | `CloseFlowPathsTest` (QA) | OK |
| Q-138-8 | Horaires ouverts depuis la séance en cours (« Liste des prises ») ⇒ accueil (l'écran Séance en cours est dépilé comme par son retour ; la séance continue, ses rappels ne dépendent pas de l'écran) ; séance en cours ouverte depuis une fiche de l'historique ⇒ racine Historique | `CloseFlowPathsTest` (QA), lecture de `LIVE_ROUTE` | OK |
| Q-138-9 | Restauration d'état (rotation, mort du processus) : identifiants d'entrées conservés, `closeFlow` retrouve l'onglet d'origine | `CloseFlowPathsTest` (QA, `StateRestorationTester`) | OK |
| Q-138-10 | Garde BUG-055 : rien si l'écran n'est plus au-dessus, second appui sans effet | `CloseFlowTest` (dév.) | OK |
| Q-138-11 | Lien profond / notification : aucune route ouverte par une notification (elles ouvrent l'appli sur son état courant) : sans objet | lecture (`ReminderNotifications`, `MainActivity`) | sans objet |
| Q-138-12 | 200 % sur 360 dp, clair et sombre : le titre passe à la ligne entre la flèche et la croix, aucun mot coupé ; croix `onSurface` sur le fond (même contraste que la flèche) | captures du dév. `BUG-138-*-apres-200-*` | OK |
| Q-138-13 | Garde-fou 061, fichiers dans le périmètre, suite complète : appli 1 605 tests (107 ignorés), données 158 (1), moteur 439 ; spotless, lint, assemblage verts | Gradle | OK |

### 68.1 Points tranchés ou à suivre
- **Déduction de l'onglet d'origine** : juste tant que la pile garde la forme « accueil en bas, au plus un autre onglet juste au-dessus », ce que garantissent `openTab` / `navigateToTab` (dépile jusqu'au départ, une seule instance par onglet). Elle casserait si un jour un sous-écran naviguait vers une route d'onglet sans `popUpTo` (aucun cas aujourd'hui). Solution plus robuste si besoin : un argument de route `origin` porté par la nouvelle séance, le ravito, les horaires et la séance en cours (environ 7 appels de `navigate` à modifier) ; pas nécessaire aujourd'hui. `CloseFlowPathsTest` recopie `openTab` : à tenir alignée si `openTab` change.
- Horaires ouverts depuis la séance en cours : la croix saute l'écran Séance en cours et ramène à l'accueil (choix du développeur, cohérent avec « Retour = accueil » de cet écran). À confirmer par le porteur sur le S25.
- Le résultat de la Nouvelle séance (075, en parallèle) pourra recevoir la croix : passer `onClose` à son `SubScreen` et brancher `closeFlow(entry)`.
- Test instable constaté hors périmètre : `FuelingScreenTest` « two products with the same name are told apart… » a échoué une fois dans la suite complète (ligne du plan introuvable), puis passe seul (2 fois) et dans la suite relancée. Probable course entre le chargement de la séance et `addProduct` dans le test (le test n'attend que la bibliothèque). Non lié au BUG-138.

### 68.2 Non vérifié, à suivre
- S25 : parcours complet depuis l'onglet Historique (« + » → nouvelle séance → ravito → croix) dans l'appli réelle (couvert ici sur un graphe réduit reproduisant `openTab`).
- S25 : croix depuis « Liste des prises » pendant une séance réelle : la séance et ses rappels continuent, la vignette « en cours » de l'accueil ramène à la séance.

## 69. Nouvelle séance et modification J (075) et BUG-112 (partie « Nouvelle séance / Modifier la séance ») — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `83a20b6` de `feature/075-nouvelle-seance-et-modification` (PR #105), comparée à `origin/develop` (fusion sans conflit avec la tête `e4cde64`, documents seulement depuis la base). Stratégie : tests du développeur relus et rejoués (`NewSessionBackTest`, `SessionFormJScreenTest`, `SessionFormLayoutTest`, `FuelTextFieldOutlineTest`), ajout de `SessionFormQaTest` (8 tests, rendu natif) sur le vrai `NewSessionRoute` + Room : modification (sans rien toucher, « Recalculer » non enregistré, « Mettre à jour la séance », mort du processus), retour système non intercepté, chaleur extrême, police 200 % sur 360 dp, contrastes ; captures du développeur relues (clair, sombre, 100 et 200 %).

Tests modifiés par le développeur (raison vérifiée) : `SessionEditScreenTest` (« Calculer » ⇒ « Recalculer » en modification ; `performScrollTo()` retiré devant « Supprimer la séance », désormais dans la paire flottante, `assertIsDisplayed` plus strict) ; `CalculatingScreenTest` et `CalculatingQaTest` (retour pendant le calcul avec saisie ⇒ calcul annulé puis boîte, passage par « Quitter » ; sortie unique et base vide toujours vérifiées). Aucun test retiré.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-075-1 | CA1 : sport, jour, mode d'intensité et type de séance en `ChoiceGroup` (rôle radio, état sélectionné exposé) ; plus aucun `RadioButton` / `FilterChip` / `OutlinedTextField` | `SessionFormJScreenTest`, `SessionFormTest`, `git diff` | OK |
| Q-075-2 | CA2 : contenu au-dessus de l'action flottante (kit du 065), focus du premier champ en erreur (BUG-016) | tests existants (`SessionFormTest`, BUG-016) | OK en test ; clavier réel non simulable (S25) |
| Q-075-3 | CA3 : erreur de format **et** borne du moteur sous leur champ (contour + icône + phrase, état d'erreur), une seule fois ; « À corriger » ne garde que les erreurs sans champ affiché (FTP du profil, vitesse trail) ; durée : phrase sous « Heures », contour sur « Minutes » (`errorOutline`) | `SessionFormJScreenTest`, `SessionFormLayoutTest`, `FuelTextFieldOutlineTest` | OK |
| Q-075-4 | Chaleur extrême : 60 °C ⇒ `TEMPERATURE_OUT_OF_RANGE` écrit une seule fois, sous « Température » (dans le bloc météo), aucun bloc « À corriger », rien d'enregistré | `SessionFormQaTest` (QA) | OK |
| Q-075-5 | CA4 : 100 % côte à côte, 200 % empilés (durée, distance / D+, température / humidité ; seuil > 130 %) | `SessionFormJScreenTest`, `SessionFormLayoutTest` | OK |
| Q-075-6 | 200 % sur 360 dp, rendu natif : trail en erreur (heure illisible, durée manquante, distance illisible, 60 °C, FTP), météo hors ligne, paire « Supprimer la séance » + action ; boîte de modification : aucun mot coupé, rien de tronqué ni débordant ; boutons de la boîte ≥ 48 dp | `SessionFormQaTest` (QA) | OK |
| Q-075-7 | Météo : chargement (bouton « Récupération de la météo… » inactif + ligne fantôme) ; échec hors ligne / service / position / horizon ⇒ bloc jaune « Météo indisponible : saisis-la » + cause, champs modifiables ; messages d'action sur la saisie (heure manquante, départ / durée modifiés) sans ce titre ; attribution Open-Meteo (lien `accentText`), « Météo saisie à la main. », rappel « Facultatif… » sans source ; règles BUG-019 / BUG-033 inchangées (logique non touchée, tests `Weather*` verts) | `SessionFormJScreenTest`, `SessionFormLayoutTest`, `Weather*Test`, lecture | OK |
| Q-075-8 | Kit : `errorOutline` (075) et `warning` (074, BUG-135) coexistent dans `FuelTextField` (une erreur passe devant l'avertissement ; contour corail sans phrase ni état d'erreur) ; fusion avec develop sans conflit | `FuelTextFieldOutlineTest`, tests du kit, `git merge-tree` | OK |
| Q-075-9 | CA6 / 023 : « Recalculer », paire « Supprimer la séance » (`Danger`) + « Recalculer », confirmations de suppression et d'effacement des horaires inchangées ; départ seul ⇒ horaires gardés, besoins modifiés ⇒ confirmation | `SessionEditScreenTest`, `CalculatingQaTest`, `SessionEditingTest` | OK |
| Q-075-10 | Modification : « Recalculer » non enregistré ⇒ retour du résultat sans boîte, puis boîte depuis la saisie ; « Mettre à jour la séance » ⇒ plus de boîte, durée mise à jour en base, pas de doublon | `SessionFormQaTest` (QA) | OK |
| Q-075-11 | Contrastes AA clair et sombre : valeur et libellé du champ, phrase et contour d'erreur (fond et bloc météo), lien Open-Meteo, aides, bloc jaune (texte et triangle), bloc « À corriger » | `SessionFormQaTest` (QA) | OK |
| Q-075-12 | Garde-fou 061 (aucune valeur visuelle en dur dans `feature/`) ; aucun ViewModel, moteur, donnée ni modèle modifié ; `IntervalsSection.kt` / `IntervalsPick.kt` (076) non touchés ; libellés existants conservés (aucune ressource retirée) | `VisualTokensGuard*`, `git diff` | OK |
| Q-B112-1 | CA1 : retour système avec saisie ⇒ boîte ; « Annuler » garde ; « Quitter » ⇒ sortie, rien en base | `NewSessionBackTest` | OK |
| Q-B112-2 | CA2 : flèche ⇒ même boîte | `NewSessionBackTest` | OK |
| Q-B112-3 | CA3 : nouvelle séance non touchée (même pré-remplie) ⇒ sortie directe ; retour système **non intercepté** (passe à la navigation) | `NewSessionBackTest`, `SessionFormQaTest` (QA) | OK |
| Q-B112-3b | CA3 en modification : « Modifier la séance » ouverte puis quittée sans rien toucher ⇒ sortie directe | `SessionFormQaTest` (QA, `@Ignore`) | **BUG-144** : la boîte s'affiche |
| Q-B112-4 | CA4 : résultat ⇒ saisie sans boîte ; saisie modifiée ⇒ boîte ; après « Enregistrer » ⇒ pas de boîte ; résultat ouvert depuis l'accueil (022) ⇒ sortie directe | `NewSessionBackTest`, `CalculatingQaTest` | OK |
| Q-B112-5 | CA5 : texte de modification, « Quitter » ⇒ base inchangée ; pas de boîte après suppression confirmée | `NewSessionBackTest` | OK |
| Q-B112-8 | CA8 : rotation et mort du processus (nouveau ViewModel nourri du seul `SavedStateHandle`), nouvelle séance **et modification** | `NewSessionBackTest`, `SessionFormQaTest` (QA) | OK |
| Q-B112-9 | CA9 : textes exacts du tableau en ressources (tutoiement) ; « Quitter » / « Annuler » en boutons texte de même variante (aucun mis en avant), ≥ 48 dp à 200 % | lecture, `SessionFormQaTest` (QA) | OK |
| Q-075-13 | Suite complète : appli 1 624 tests (113 ignorés), données 158 (1), moteur 439 ; spotless, lint et assemblage verts | Gradle | OK |

### 69.1 Points tranchés ou à suivre
- **Hypothèse 1 (retour pendant le calcul avec une saisie)** : règle proposée à retenir — **calcul annulé, puis boîte** (implémentation actuelle). Le retour pendant le calcul sort du parcours (`back()` renvoie `false`, BUG-054 CA2) : c'est donc une sortie, pas un retour interne ; la saisie est protégée comme partout ailleurs, et « Annuler » laisse le formulaire intact (relancer « Calculer » coûte un appui). Le « calcul annulé » cité parmi les retours internes de BUG-112 ne vise que l'annulation elle-même, pas la sortie. À acter par le PO dans BUG-112.
- Hypothèse 2 (séance Intervals.icu choisie **depuis** l'écran = saisie) : cohérente (geste fait sur l'écran) ; à acter par le PO.
- Bloc jaune hors ligne : titre « Météo indisponible : saisis-la » au-dessus de « Pas de connexion : saisis la température à la main. » — « saisis » deux fois ; cosmétique, à voir avec le PO.
- Dialogue d'explication de la permission météo resté en `TextButton` Material (hors kit) ; inchangé, sans effet visible notable.
- **BUG-154** (heure vide à l'enregistrement d'une séance à date seule) : non fait ici. Simple côté écran (l'aide sous le champ heure est déjà branchée sur `startTimeDefaulted`) mais l'essentiel est dans `SessionForm.kt` (pré-remplissage, modèle hors périmètre du 075) et les tests BUG-033 : ticket à part juste après la fusion, taille S, sans conflit.

### 69.2 Non vérifié, à suivre
- S25 (BUG-112 CA10) : geste retour depuis le bord et flèche sur « Nouvelle séance » et « Modifier la séance » ; clavier réel ouvert sur « Humidité » (champ visible au-dessus de « Calculer », 075 CA2), à 100 et 200 % ; mode avion ⇒ bloc jaune ; accord du porteur à noter dans la fiche.
- À 200 % en modification, la paire empilée occupe environ 170 dp en bas d'écran (capture `075-modification-*-200-bas`) : rien n'est caché, mais la zone utile est réduite ; à regarder sur le S25.

## 70. Choisir une séance Intervals.icu J (076) et BUG-127 (liste de Nouvelle séance) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `11538b3` de `feature/076-choisir-une-seance-intervals` (PR #95), comparée à `origin/develop`. Stratégie : écrans sans état (`IntervalsListContent`, `IntervalsFormSection`) sous Robolectric en rendu natif (`GraphicsMode.NATIVE`), 360 dp et police 200 %, fixtures volontairement dures (noms de 50 caractères, séance sans nom ni sport, ultra de 26 h, minuit, toutes les pastilles, tous les états) ; contrastes calculés sur `LightPalette` / `DarkPalette` ; parcours de bout en bout avec ViewModel et la **vraie** source Intervals.icu sur `MockEngine` (clé inventée, réponse 401) pour CA3 ; captures du développeur relues puis régénérées. Tests QA : `IntervalsPickJQaTest` (5), `IntervalsPickJFlowQaTest` (1). Tests du développeur : `IntervalsSectionJTest` (4), `IntervalsPickJCaptureTest` (captures). Aucun test existant modifié ni retiré ; aucun libellé renommé.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-076-1 | CA1 : ligne de séance ≥ 56 dp, cliquable, renvoie la séance touchée ; ligne « Choisir une séance Intervals.icu » du formulaire ≥ 56 dp ; tout élément cliquable de la liste, de ses 6 états et de la séance appliquée ≥ 48 × 48 dp (bouton FTP 48 dp) | `IntervalsSectionJTest`, `IntervalsPickJQaTest` | OK |
| Q-076-2 | CA2 : jour écrit en titre (« Aujourd'hui », « Demain », « Dimanche 6 déc. »), « Aucune séance » pour un jour vide ; pastilles avec icône + mot | `IntervalsSectionJTest`, captures | OK |
| Q-076-3 | CA3 : clé refusée (401 réel sur `MockEngine`) ⇒ bandeau « Clé Intervals.icu refusée. » + « Vérifier la clé » (ouvre les réglages) ; retour ⇒ formulaire affiché, **saisie identique** (heure 07:30, 3 h 45) ; erreurs 429 / hors ligne gardent la saisie manuelle | `IntervalsPickJFlowQaTest` (QA), `IntervalsPickTest` | OK |
| Q-076-4 | CA4 : séance enregistrée ⇒ ouverture de la séance existante sans doublon (036) ; terminée ⇒ « Terminée » et sa fiche (045) ; non enregistrée ⇒ pré-remplissage, séance appliquée sous la ligne de choix | `IntervalsPickTest`, `IntervalsPickQaTest` (inchangés) | OK |
| Q-076-5 | BUG-127 : le même jour, séance de minuit reçue en premier rangée **après** la séance à heure connue ; description lue sans « 0 h 00 » | `IntervalsSectionJTest`, capture `076-liste-clair.png` | OK |
| Q-076-6 | BUG-054 : ligne de choix **et** bouton « Utiliser 250 W comme FTP » désactivés pendant le calcul | `IntervalsSectionJTest`, `IntervalsPickJQaTest` (QA) | OK |
| Q-076-7 | BUG-097 : séance appliquée posée sur la carte (`surface`), plus sur le conteneur tonal ; erreur 6,54 (clair) / 6,74 (sombre), secondaire 8,14 / 7,12, texte 18,95 / 15,91, libellé du bouton tonal 6,56 / 7,90 | `IntervalsPickJQaTest` (QA), `ThemeJQaTest` | OK |
| Q-076-8 | 200 %, 360 dp : liste (noms de 50 caractères, séance sans nom ni sport, toutes les pastilles), états vide / clé refusée / hors ligne / service / non connecté / chargement, séance appliquée (FTP proposée, deux FTP, tous champs manquants) : aucun texte tronqué, débordant ou coupé dans un mot ; **jamais un nombre séparé de son unité** (W, g/h, h, min, km) | `IntervalsPickJQaTest` (QA) | OK — le contrôle échoue bien avec les textes de develop (« indique 250 \| W. ») : l'espace insécable du 076 corrige un vrai défaut |
| Q-076-9 | La clé Intervals.icu n'est jamais écrite à l'écran (arbre sémantique complet, clé inventée `MockIntervals.FAKE_KEY`) ; aucune clé dans les tests ni les captures du 076 (sources relues, fixtures sans compte) | `IntervalsPickJFlowQaTest` (QA), lecture | OK |
| Q-076-10 | Garde-fou 061 (jetons `FuelDimens` dans `IntervalsSection.kt`), aucun ViewModel / moteur / donnée / modèle modifié ; `UpcomingTiles.kt` (064) touché pour un commentaire seulement | `VisualTokensGuard*`, `git diff` | OK |
| Q-076-11 | Icône du bouton « Vérifier la clé » (bandeau clé refusée) | captures `076-erreur-cle-*.png` | **BUG-146** (mineur, kit + accueil) : flèche « Réessayer » sur un bouton qui ouvre les réglages |
| Q-076-12 | Captures du 018 (`IntervalsCaptureTest` « list then prefilled form », avec `FUEL_CAPTURES_DIR`) | Gradle | **BUG-147** (mineur, outillage) : échoue aussi sur develop, pas une régression du 076 |
| Q-076-13 | Suite complète, spotless, lint, assemblage | Gradle | voir la fiche 076 |

### 70.1 Points tranchés ou à suivre
- **Hypothèses du développeur** (libellés de §3.4 remplacés par ceux de l'accueil) : jugées justes. « Enregistrée » plutôt que « Déjà planifiée » : même liste, mêmes pastilles que l'accueil et « Tout voir » ; « Déjà planifiée » entrerait en collision avec « Pas encore planifiée » et le titre « Séances planifiées ». Texte vide de l'accueil : même sens. « Vérifier la clé » plutôt que « Ouvrir les réglages » : plus précis ; pour une erreur **réseau**, « Réessayer » est l'action juste (ouvrir les réglages n'y ferait rien). Proposition : corriger §3.4 des specs (PO) plutôt que l'écran.
- La capture `076-formulaire-applique-200.png` du développeur était antérieure à l'espace insécable (« 250 / W. ») ; régénérée par la QA : « 250 W. » reste groupé.
- À 200 %, « Pas encore planifiée » passe sur deux lignes dans sa pastille (mots entiers) ; lisible, mais la pastille devient haute. Même composant que l'accueil.
- Jeton `FuelDimens.targetGap` employé comme interligne de la séance appliquée : valeur juste, nom de jeton détourné (cosmétique).
- **Conflit avec le 075** : aucune ligne commune (le 076 ne touche pas `NewSessionScreens.kt` ; signature de `IntervalsFormSection` inchangée). Risque visuel : la ligne de choix est désormais un `SegmentedGroup` à elle seule ; si le 075 l'enveloppe dans son propre groupe ou ajoute une marge, double carte ou double espacement. Le 075 doit l'appeler telle quelle en première ligne du formulaire.

### 70.2 Non vérifié, à suivre
- S25 avec le compte du porteur : ordre réel d'une semaine Intervals.icu (séance sans heure ou à minuit), ouverture d'une séance enregistrée / terminée, retour après un hors-ligne réel avec saisie en cours.
- Lisibilité en plein soleil du logo Intervals.icu (rouge) à côté du texte de la ligne de choix.

## 71. Premier lancement et profil J (077) — revue et QA

Tests modifiés par le développeur (raison vérifiée) : `performScrollTo()` ajouté avant l'appui sur un sport (`OnboardingScreenTest`, `OnboardingFlowTest`) : sur l'écran Robolectric par défaut (320 × 470 dp) les tuiles sont sous l'illustration et donc sous l'action flottante. Aucun test retiré, aucun comportement perdu. Aucun libellé renommé ; trois ajoutés (`onboarding_shapes_code`, `profile_hydration_rhythm_label`, `profile_hydration_rhythm_choice`).

| # | Cas | Test | Résultat |
|---|---|---|---|
| QA-077-01 | CA2 : case cochée à l'écran ⇒ « Accepter et continuer » actif et consigne retirée ; décochée ⇒ inactif, consigne revenue | `OnboardingJQaTest`, `OnboardingJScreenTest` (dév.) | OK |
| QA-077-02 | CA5 : saisie réelle « 700 » en FTP ⇒ phrase sous le champ, état d'erreur, « Terminer » inactif ; champ vidé ⇒ plus d'erreur, « Terminer » actif ; poids « 12 » ⇒ erreur, « 72,5 » ⇒ accepté | `OnboardingJQaTest` (QA), `OnboardingJScreenTest` (dév.) | OK |
| QA-077-03 | CA3 : chaque étape à 200 %, 360 × 780 dp, sombre (avertissement non coché, nouvelle version seule, sport vide, sport choisi + autre sport, précisions en erreur) : aucune ellipse, aucun texte rogné, aucun mot coupé (rendu natif) ; toutes les cibles ≥ 48 dp | `OnboardingJQaTest` (QA) | OK |
| QA-077-04 | Profil des réglages (champs partagés) à 200 %, 360 dp, avec FTP en erreur : aucune coupe, cibles ≥ 48 dp | `OnboardingJQaTest` (QA) | OK |
| QA-077-05 | Rythme pour boire du profil en `ChoiceGroup` « 10 / 15 / 20 min », phrase entière en description, choix appliqué au formulaire et marqué ; case « gorgées » toujours active (aucun test UI ne couvrait cette section) | `OnboardingJQaTest` (QA) | OK |
| QA-077-06 | Contrastes AA clair et sombre (paires de la palette) : progression / consigne / code des formes, texte santé dans son bloc, libellé et valeur d'un champ, phrase d'erreur, tuiles, action ≥ 4,5 ; contour d'erreur, pictogramme de l'illustration ≥ 3 | `OnboardingJQaTest` (QA) ; fond et action mesurés sur le rendu par `OnboardingJScreenTest` (CA1) | OK |
| QA-077-07 | « 600 » et « W. » séparés sur deux lignes à 200 % (capture du profil) : espace insécable entre nombre et unité dans les aides et erreurs FTP / poids | `OnboardingJQaTest` (QA) | Corrigé en QA (petit défaut sûr) |
| QA-077-08 | CA4 : texte santé identique à une copie de référence, version 1 ; aucune ressource `disclaimer_*` modifiée (`git diff`) ; « À propos » affiche toujours le texte | `OnboardingJScreenTest` (dév.), `AboutMethodScreensTest`, `git diff` | OK |
| QA-077-09 | Parcours complet et mort du processus : acceptation enregistrée dès l'étape 1, relance ⇒ étape « sport » (saisie non terminée perdue, limite connue O-U02) ; profil enregistré une fois à la fin, relu par les réglages | `OnboardingViewModelTest`, `OnboardingQaTest`, `OnboardingFlowTest` | OK (comportement inchangé) |
| QA-077-10 | Revue : aucun ViewModel, moteur, donnée, modèle pur ni composant du kit modifié ; garde-fou 061 ; API des champs partagés inchangée (signatures `MainSportSection`, `OtherSportsSection`, `MeasurementsSection`, `SweatSection`, `HydrationSection` ; `CheckRow` et `DisclaimerText` gagnent un `modifier` facultatif) ; fusion sans conflit avec `develop` et avec la branche du 079 ; le travail en cours du 078 appelle les mêmes signatures | `git diff`, `git merge-tree`, `VisualTokensGuard*` | OK |
| QA-077-11 | Suite complète : appli 1 604 tests (112 ignorés), données 158 (1), moteur 439 ; spotless, lint et assemblage verts | Gradle | OK |

### 71.1 Points tranchés ou à suivre
- **Étapes « notifications, guide rappels et batterie »** citées au périmètre : elles n'existent pas dans l'accueil actuel (3 étapes ; l'autorisation des notifications est demandée au premier démarrage d'une séance). Les ajouter changerait le parcours et le ViewModel, contraire au §4 du 024 (« parcours inchangés »). Progression « sur 3 » juste ; le texte du ticket (« 2 sur 4 ») est à corriger ou un ticket à part à ouvrir (PO / porteur).
- `DisclaimerText` : 12 dp de moins sous le dernier paragraphe dans « À propos » (079), suivi d'un `SectionHeader` qui pose son propre écart : acceptable.
- Transpiration : seule l'explication du niveau **choisi** est affichée (avant : les trois) ; choix de présentation, sans perte d'information pour le niveau retenu.

### 71.2 Non vérifié, à suivre
- S25 : clavier réel ouvert à l'étape 3 : « Retour » / « Terminer » au-dessus du clavier ; à 200 %, paire empilée + clavier : la zone restante doit montrer un champ entier et sa phrase d'erreur.
- S25 : parcours après effacement des données (accord du porteur), et mort réelle du processus (« Ne pas conserver les activités ») à l'étape 3.

## 72. Réglages J (1/2) : menu, profil, Intervals.icu, rappels et montre (078) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `d644fdf` de `feature/078-reglages-menu-intervals-rappels` (PR #106), comparée à `origin/develop` (qui n'a avancé qu'en docs depuis la base de la branche). Stratégie : écrans sans état sous Robolectric en rendu natif (`GraphicsMode.NATIVE`), 360 dp, 200 %, clair et sombre, **toutes les scènes dans un seul test** (menu, profil avec FTP hors bornes, Intervals.icu clé refusée, Intervals.icu clé gardée sans test + coffre réinitialisé, rappels tout refusé hors Samsung, rappels Samsung, aide montre) : aucune ellipse, aucune ligne plus large que son nœud, aucun mot coupé, toute cible cliquable ≥ 48 × 48 dp ; route « Rappels & batterie » reliée au vrai `ReminderScheduler` (alarmes exactes refusées par `ShadowAlarmManager`) pour vérifier les écrans système ouverts ; menu relié à un vrai `IntervalsAccountRepository` sur coffre en mémoire. Captures avant / après du développeur relues. Tests QA : `SettingsJQaTest` (4 + 1 ignoré, BUG-150).

Test modifié par le développeur : `AccessibilityAuditTest.visit` clique par action sémantique (`OnClick`) au lieu d'un appui simulé. Raison vérifiée : `performScrollTo` pose la ligne « Mes données » en bas de la zone visible, sous la barre flottante qui reçoit l'appui ; un utilisateur fait défiler davantage (dernière ligne au-dessus de la barre : `SettingsJScreensTest`). Légitime, mêmes visites et mêmes audits ; le test ne vérifie plus qu'un élément visité est atteignable au doigt (couvert ailleurs par les tests « dernière ligne au-dessus de la barre » des écrans).

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-078-1 | CA1 : clé API en points ; identifiant athlète masqué (« i9•••54 ») dans la phrase et dans le champ, valeur sémantique comprise ; « 0 » lisible ; aucun secret dans le menu (pastille « Connecté » / « Non connecté » seulement) ; captures sans vrai compte (identifiant inventé, champ de clé vide) ; aucun `Log` dans `feature/settings` | `SettingsJScreensTest`, `SettingsMenuTest` (dév.), `SettingsJQaTest` (QA), `IntervalsSettingsQaTest`, `SecretBackupRulesQaTest` | OK — sauf **BUG-150** (modifier l'identifiant enregistré le révèle presque entier ; copier le champ masqué donne l'identifiant complet) |
| Q-078-2 | « Déconnecter » : confirmation (`Danger` + « Annuler »), « Annuler » ne fait rien ; coffre vidé (comportement du 018 inchangé, ViewModel non modifié) ; un test en cours ne ressuscite pas la clé (BUG-025) ; menu repassé à « Non connecté » | `SettingsJScreensTest`, `IntervalsSettingsViewModelTest`, `IntervalsSettingsQaTest`, `SettingsJQaTest` | OK |
| Q-078-3 | CA2 : lignes du menu ≥ 56 dp, chacune ouvre son écran, « Unités » sans appui ni chevron ; dernière ligne au-dessus de la barre flottante une fois au bout | `SettingsJScreensTest`, `SettingsMenuTest` | OK |
| Q-078-4 | CA3 : « Déconnecter » en `Danger` (jamais citron), dialogue de confirmation ; « Quitter sans enregistrer » du profil en bouton texte, dans un dialogue (c'est la confirmation) | `SettingsJScreensTest`, lecture, captures | OK |
| Q-078-5 | CA4 : diagnostic, chaque état = couleur + icône + mot (« OK » vert/coche, « À régler » jaune/triangle, « Bloquant » corail/erreur ; global « Prêts », « Fiabilité réduite », « Bloqués ») ; `Warning` et `Problem` du kit AA clair et sombre, icônes distinctes | `SettingsJScreensTest`, `SettingsMenuTest`, `KitRulesTest` | OK — **BUG-151** : en état « Bloqués », la phrase dessous dit « Fiabilité réduite : des rappels peuvent manquer… » |
| Q-078-6 | Boutons « Régler » : présents seulement si l'autorisation manque, ≥ 48 dp, lus « Régler : … » ; alarmes exactes ⇒ `ACTION_REQUEST_SCHEDULE_EXACT_ALARM` avec `package:` de l'appli ; batterie ⇒ `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` ; « infos de l'appli » ⇒ `ACTION_APPLICATION_DETAILS_SETTINGS` ; notifications (Android 13+, permission absente) ⇒ demande de permission (inchangé) | `RemindersSettingsTest`, `SettingsJQaTest` (QA) | OK (intents identiques à develop) |
| Q-078-7 | CA5 : textes inchangés, aucun libellé renommé ; parcours connexion / test / déconnexion inchangés ; boutons en chargement pendant leur test ; cause de l'échec en `ErrorBanner` | tests existants verts, `SettingsJScreensTest` | OK |
| Q-078-8 | 200 %, 360 dp, clair et sombre : 7 scènes (13 à 27 textes chacune, jusqu'à 15 lignes) sans texte coupé ni rogné, cibles ≥ 48 dp | `SettingsJQaTest` (QA) | OK (voir 72.1, mise en page « Régler ») |
| Q-078-9 | Garde-fou 061 (aucune valeur visuelle en dur dans `feature/settings`), aucun ViewModel / moteur / donnée modifié ; `FuelApp.kt` : une seule ligne (`values = rememberSettingsMenuValues(…)`) ; `ProfileFormFields.kt` (077) intact | `HardcodedColorsGuardTest`, `git diff` | OK |
| Q-078-10 | Suite complète : appli 1 614 tests (115 ignorés), données 158 (1), moteur 439 ; spotless, lint et assemblage verts | Gradle | OK |

### 72.1 Points tranchés ou à suivre
- **Conflit avec le 075** (vérifié par `git merge-tree`) : `FuelTextField.kt`, les deux branches ajoutent un paramètre en fin de signature (`visualTransformation` ici, `errorOutline` au 075) et une phrase dans le KDoc. Résolution triviale (garder les deux) à faire par le second mergé. Aucun conflit avec 076, 077 (`ProfileFormFields.kt`), 079.
- **Place du 081** : commentaire dans `SettingsMenu.groups` (thème « Affichage » entre « Séances et rappels » et « Tes données et l'appli ») ; positions calculées. Il faudra une ligne à interrupteur dans `SettingsRow` (aujourd'hui : chevron ou rien).
- Rappels à 200 % : avec « Régler » à droite, la phrase d'état se resserre dans une colonne étroite (« Refusées : / rappels / jusqu'à 10 min / en retard ») ; pour la batterie, le bouton passe sous le texte. Pas de mot coupé, mais mise en page inégale d'une ligne à l'autre ; esthétique, à voir avec le porteur.
- Pastille globale « Fiabilité réduite » suivie de la phrase « Fiabilité réduite : … » : redite (notée dans BUG-151).

### 72.2 Non vérifié, à suivre (S25)
- Retour des écrans système : refuser « Alarmes et rappels », revenir ⇒ pastille « À régler », menu « Fiabilité réduite » ; réaccorder ⇒ « Prêts » (relecture au retour non testable sous Robolectric).
- « Régler » des notifications après deux refus (Android ne montre plus la demande : bouton sans effet visible ; comportement antérieur au 078).
- Remplissage automatique (gestionnaire de mots de passe) sur le champ « Clé API » : proposition d'enregistrer la clé ?
- Lisibilité en plein soleil des pastilles jaunes « À régler » ; accord du porteur à noter dans la fiche.

## 73. Réglages J (2/2) : mes données, « À propos », « Comment c'est calculé » (079) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `46b8c8a` de `feature/079-reglages-donnees-apropos-methode` (PR #96), comparée à `origin/develop`. Stratégie : écrans sans état (`DataSettingsContent`, `AboutScreen`, `MethodScreen`) sous Robolectric en rendu natif, 360 dp, **police à 200 % par la configuration** (`@Config(fontScale = 2.0f)`) : contrairement aux captures du développeur (`LocalDensity`), les boîtes de dialogue, fenêtres à part, en héritent ; contrastes calculés sur les palettes claire et sombre avec la vraie couleur de fond des boîtes (`AlertDialogDefaults.containerColor`) ; citron recherché pixel par pixel dans le dessin des fenêtres ; captures du développeur relues. Tests QA : `SettingsDataTextJQaTest` (7, plus 1 ignoré pour BUG-152).

Aucun test modifié ni retiré par le développeur ; aucun libellé renommé ; `git diff origin/develop...HEAD -- app/src/main/res` vide.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-079-1 | CA1 : « Supprimer toutes mes données » en `Danger` (contour et libellé corail) ; aucun pixel citron dans ce bouton ni dans « Continuer », « Tout supprimer », « Remplacer mes données », clair et sombre ; témoin : « Exporter » en sombre (citron) est bien détecté | `SettingsDataTextJQaTest` | OK |
| Q-079-2 | CA1 / ENF-4 : double confirmation inchangée (Supprimer ⇒ étape 1 « Continuer » / « Annuler » ⇒ étape 2 « Tout supprimer » / « Annuler ») ; import confirmé ou annulé ; boutons désactivés pendant une opération | `DataSettingsScreenTest`, `DataSettingsScreenQaTest`, `DataSettingsViewModelTest`, `SettingsDataTextJQaTest` | OK |
| Q-079-3 | États : en cours (4 opérations : phrase annoncée, barre, bouton de l'opération en chargement), réussi (export, import avec contenu), échec (5 refus, import, export, suppression) écrits en toutes lettres | `DataSettingsScreenTest`, `DataSettingsScreenQaTest`, `SettingsDataTextJQaTest` | OK |
| Q-079-4 | CA2 : textes de santé, de méthode et licences inchangés (aucune ressource ni `res/raw` modifiée ; `MethodFacts.kt`, `Attributions.kt`, ViewModel inchangés) | `git diff`, `AboutMethodScreensTest`, `MethodAboutQaTest`, `AboutFontTest` | OK |
| Q-079-5 | CA3 : 200 %, 360 dp, clair et sombre : « Mes données » dans ses 17 états, « À propos », « Comment c'est calculé » : aucun texte tronqué, débordant ni coupé dans un mot | `SettingsDataTextJQaTest`, `ThemeJTextOverflowQaTest` | OK |
| Q-079-6 | CA3 : boîtes à 200 % réels (import, suppression 1 et 2), clair et sombre : textes entiers, boutons ≥ 48 dp et dans la boîte | `SettingsDataTextJQaTest` | OK |
| Q-079-7 | Boîte d'import à 200 % : les deux boutons ne se chevauchent pas | `SettingsDataTextJQaTest` (ignoré) | **BUG-152** (mineur, préexistant depuis le 017) |
| Q-079-8 | CA3 : titres annoncés comme titres (trois blocs de « Mes données », sections d'« À propos » et de la méthode) | `SettingsDataTextJQaTest` | OK |
| Q-079-9 | CA4 : attribution Open-Meteo (CC BY 4.0, liens) et police Google Sans Flex (SIL OFL 1.1, texte complet) présentes ; liens ≥ 48 dp, rôle bouton, sans navigateur sans plantage | `AboutMethodScreensTest`, `AboutFontTest`, `MethodAboutQaTest` | OK |
| Q-079-10 | Contrastes AA clair et sombre : textes ≥ 4,5 (intro, blocs, Danger, Outline, Primary, message réussi, bandeau d'erreur, titre / texte / boutons des boîtes, liens) ; graphiques ≥ 3 (coche, icône d'erreur, barre sur sa piste, contour Danger, chevron) | `SettingsDataTextJQaTest` | OK |
| Q-079-11 | Garde-fou 061 (aucune valeur visuelle en dur dans les trois fichiers), kit réutilisé (`SegmentedBlock`, `FuelButton`, `ErrorBanner`, `InfoBlock`, `SectionHeader`), fichiers dans le périmètre | `VisualTokensGuard*`, lecture | OK |
| Q-079-12 | Suite complète, spotless, lint, assemblage | Gradle | voir 73.2 |

### 73.1 Notes de revue
- **« Remplacer mes données » en `Danger`** : juste. L'import efface tout ce qui n'est pas dans le fichier (texte de la boîte) : c'est une action destructrice au sens du §3.14, comme « Tout supprimer » et la suppression d'un produit (074). La règle BUG-112 (« l'action destructrice n'est pas mise en avant ») vise les boîtes « Quitter sans enregistrer ? », pas celles-ci.
- « Annuler » des boîtes est en bouton texte `accentText` : citron en sombre. Ce n'est pas l'action destructrice (CA1 respecté) ; cohérent avec les autres boîtes du kit.
- Le message d'échec passe dans l'`ErrorBanner` du kit (`bodyMedium`, avant `bodyLarge`) : choix du kit, lisible, accepté.
- Captures du développeur : à 200 %, ses boîtes restent à 100 % (il l'indique) ; les dessins de la QA à 200 % réels montrent BUG-152.
- **Conflit avec le 078** (en cours, non poussé, relu dans `C:\DEV\claude\fuel-078`) : aucun fichier commun ; seul nom `internal` ajouté par le 079 dans le paquet `feature.settings` : `ReadingText` (absent du 078). Les autres aides sont `private`. Conflit textuel attendu seulement en fin de `docs/tests.md` si le 078 y ajoute sa section.

### 73.2 Mesures et non vérifié
- Suite complète : voir la fiche 079, section « Revue + QA ».
- S25 : boîtes à la police du système réelle (200 %) — import (BUG-152), suppression ; barre de progression réelle (figée sous Robolectric) ; liens ouverts dans le navigateur ; accord du porteur à noter dans la fiche.

## 74. Séance en cours : annuler une séance démarrée (BUG-155) et cumuls du tout début (BUG-156) — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `3ddea26` de `fix/BUG-155-156-seance-en-cours` (PR #107), comparée à `origin/develop`. Stratégie : dépôt sur Room en mémoire (transaction `cancelStart`) ; contrôleur sur vraie base et vrai `AlarmManager` Robolectric (alarmes, service, notifications, marqueur, actions tardives, mort du processus simulée entre la transaction et les effets) ; ViewModel ; écran sans état sous Robolectric en rendu natif, 360 dp et police 200 % (mesure ligne par ligne, pas `hasVisualOverflow`, cf. `ThemeJTextOverflowQaTest`) ; contrastes calculés sur `LiveSessionPalette` ; captures avant / après du développeur relues. Tests QA ajoutés : `LiveSessionCancelQaTest` (6), 4 tests « BUG-155 QA » dans `LiveSessionControllerTest`.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-155-1 | CA1 : croix en cours et en pause, ≥ 48 dp, absente en mode « prête » | `LiveSessionCancelScreenTest` (dév.) | OK |
| Q-155-2 | Croix gris clair sur noir ≥ 3:1 ; boîte : boutons texte de même couleur (`accentText`) ≥ 4,5 sur le fond de la boîte, texte ≥ 4,5 ; aucune mise en avant de « Annuler la séance » | `LiveSessionCancelQaTest`, captures | OK |
| Q-155-3 | CA2 : « Continuer » ferme la boîte, rien n'est fait ; retour (bouton système) sur la boîte : idem | `LiveSessionCancelScreenTest`, `LiveSessionCancelQaTest` | OK |
| Q-155-4 | CA3 : seule la confirmation annule ; contrôleur : `PLANNED` même id, dates effacées, alarmes vides, service arrêté, notifications retirées, marqueur effacé, état publié vidé ; ViewModel : retour à l'accueil une seule fois, erreur remontée « live-cancel » sans navigation | `LiveSessionCancelScreenTest`, `LiveSessionControllerTest`, `LiveSessionViewModelTest` | OK |
| Q-155-5 | CA4 : plan (éléments), heures et quantités des prises, intervalle et rythme conservés ; prises `PENDING` sans `firedAt*` / `actedAt` ; stock du « Pris » rendu (049) ; rien dans l'historique ; séance en pause annulée, pause effacée | `SessionCancelStartTest` | OK |
| Q-155-6 | Refus : `DRAFT`, `PLANNED`, `DONE`, `ABANDONED`, id inconnu ⇒ `false`, rien d'écrit ; contrôleur après « Terminer » ⇒ `null`, séance et prises inchangées | `SessionCancelStartTest`, `LiveSessionControllerTest` (QA) | OK |
| Q-155-7 | Double appui : deux `cancel()` simultanés ⇒ un seul gagne, effets une seule fois ; second appui du ViewModel sans navigation | `LiveSessionControllerTest` (QA), `LiveSessionViewModelTest` | OK |
| Q-155-8 | Actions tardives d'une notification restée affichée (« Pris », « Annuler », « Pause », « Reprendre », minuterie, alarme) : ignorées, séance toujours prévue | `LiveSessionControllerTest` (QA + dév.) | OK |
| Q-155-9 | Mort du processus juste après la transaction : au relancement, `reschedule` arrête le service ; l'alarme restée programmée est ignorée ; la séance redémarre, marqueur réécrit | `LiveSessionControllerTest` (QA) | OK |
| Q-155-10 | CA5 : boîte gardée après restauration d'état (rotation / mort du processus), sans annulation | `LiveSessionCancelScreenTest` | OK |
| Q-155-11 | Police 200 %, 360 dp, clair et sombre : titre, texte et deux boutons de la boîte entiers, aucun mot coupé (les boutons s'empilent) | `LiveSessionCancelQaTest`, captures | OK |
| Q-156-1 | CA1 / CA2 : à 0:00, 0:09, 0:30 trois cumuls « À venir », barre vide, aucun « OK » ; chaque cumul quitte l'état neutre quand sa cible atteint le pas (1 g, 10 mL, 10 mg) ; prise réelle des premières secondes affichée | `LiveSessionModelTest`, `LiveSessionCancelScreenTest` (dév.) | OK — voir 74.1 (boisson au prorata) |
| Q-156-2 | CA3 : barre = réalisé ÷ cible **affichés**, bornée [0, 1] (0/0, 0/50, 25/50, 45/60, 90/60, 0,4/1,2, 1,4/2,6, négatif, NaN, cible nulle) ; vide en « À venir » / « À la soif » | `LiveSessionModelTest` (dév.) | OK |
| Q-156-3 | CA4 : « À venir » neutre (badge neutre, gris), débit de la séance affiché, aucun jugement ; 200 % : « 80 g/h », « 500 mL/h », « 350 mg/h », « À venir » entiers | `LiveSessionCancelQaTest`, captures | OK |
| Q-156-4 | Nutriment sans débit (glucides 0 g/h, séance ≤ 30 min ou facile) : « 0 / 0 g OK » toute la séance ; « 25 / 0 g OK » barre pleine après une prise | lecture, matrice du moteur | **BUG-157** (mineur, décision PO) |
| Q-155-12 | Garde-fou 061, fichiers touchés : `feature/live`, contrôleur, DAO + dépôt (méthode atomique demandée par la fiche), `FuelApp.kt` (seul paramètre `onCancelled`), textes et icône propres | `git diff`, `VisualTokensGuard*` | OK |

### 74.1 Points tranchés ou à suivre
- **Hypothèse 1 de BUG-156 (avis QA pour le PO)** : la boisson en continu reste comptée au prorata ; l'eau et le sodium affichent donc « OK » et une barre pleine dès 1 min 15 – 1 min 30 sans prise notée. C'est cohérent avec le ticket 028 et « prescrire, pas contrôler » (l'appli ne demande pas de confirmer chaque gorgée) ; le CA1 n'est respecté qu'au sens « pas de barre tant que la cible ne se lit pas ». Avis : garder le modèle, mais le PO doit valider explicitement cette lecture du CA1 (sinon changement de modèle à part).
- **Horaires figés conservés** (hypothèse BUG-155) : intervalle et rythme d'hydratation restent ceux figés au démarrage ; si le rythme venait du profil (`null`), il ne suit plus le profil après l'annulation. `undoStart` (BUG-065) remet la séance exactement à l'identique, ce que `cancelStart` ne peut pas faire sans colonne. Conséquence mineure, à confirmer par le PO.
- **Conflit attendu** : `FuelApp.kt` est aussi touché par BUG-138 (`closeFlow`) ; ajout ici limité au paramètre `onCancelled` de la route `live/{id}` : conflit textuel probable mais trivial au second merge.
- Rotation pendant l'écriture (quelques ms) : le rappel `onCancelled` capture l'ancien `NavController` ; l'écran resterait alors en mode « prête ». Cas théorique, non fiché.

### 74.2 Non vérifié, à suivre (S25)
- Notification permanente « Séance en cours » et notifications de prise réellement retirées ; aucun service resté vivant (`adb shell dumpsys activity services app.fuel`).
- Retour à l'accueil : la séance réapparaît « prévue » et prête à démarrer ; redémarrage immédiat : chrono à 0, prises en attente ; stock du produit rendu ; rien dans l'historique.
- Mort du processus réelle (« Ne pas conserver les activités ») avec la boîte ouverte.
- Lisibilité de la croix en plein soleil.

## 75. Météo : plus de ligne fantôme pendant la récupération (BUG-158) — revue et QA

Revue + QA du 02/12/2026, tête `8d4ccae` de `fix/BUG-158-meteo-chargement` (PR #111). Diff : retrait de `LoadingBlock(rows = 1)` (et de son import) dans `WeatherSection.kt`, KDoc à jour ; kit inchangé (`LoadingBlock` reste utilisé par l'historique, l'accueil, Intervals.icu). Décision du porteur : le bouton grisé seul suffit.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-158-1 | CA1 : pendant la récupération, bouton « Récupération de la météo… » inactif, aucun nœud « Chargement en cours », aucun indicateur de progression ; champs affichés | `SessionFormJScreenTest` (BUG-158 CA1) | OK |
| Q-158-2 | CA2 : bouton en chargement ≥ 48 dp ; contraste : état désactivé du kit (38 %), exempté AA, lisible sur les captures clair / sombre / 200 % | `SessionFormJScreenTest` (BUG-158 CA2), captures | OK |
| Q-158-3 | Aucun saut : position du champ Température identique au repos, en chargement, puis au retour (échouerait avec l'ancienne ligne fantôme) | `SessionFormJScreenTest` (BUG-158 nothing moves) | OK |
| Q-158-4 | Ancien test « shows a ghost line » remplacé à juste titre (il exigeait le comportement retiré) ; aucun autre test ne dépendait de la ligne | `grep kit_loading` | OK |
| Q-158-5 | Non-régression : échec / hors ligne (bloc jaune, champs saisissables), saisie manuelle, BUG-054 (bouton inactif pendant le calcul), BUG-019 / BUG-033 (fenêtre météo, heure par défaut) | `SessionFormJScreenTest`, `WeatherFetch*Test`, `WeatherWindow*Test`, `Calculating*Test`, `IntervalsPick*Test` | OK |
| Q-158-6 | Spécification `024-j-specs.md` §3 alignée sur la décision du porteur | lecture | Corrigé en QA |

Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` verte (1785 tests, 0 échec, 145 ignorés = captures). Non vérifié : rendu sur le S25.

## 76. Accueil en onglets Liste / Calendrier et détail d'une séance Intervals.icu (082) — revue et QA

Revue + QA du 02/12/2026, PR #112 (maquette v3 validée). Écran de 360 dp, Robolectric, clair et sombre, 100 % et 200 %.

| Cas | Vérification | Test | Résultat |
|---|---|---|---|
| Q-082-1 | CA1 : « Mes séances » + onglets Liste / Calendrier 48 dp sous le bloc héros ; Liste par défaut ; onglet mémorisé (préférence `home_ui`) | `HomeSessionsTest` | OK |
| Q-082-2 | CA2 : aujourd'hui choisi au lancement ; appui = filtre (pilule citron unique) ; jour vide « Rien de prévu ce jour-là. » + « Planifier ce jour-là » (absent pour un jour passé) ; ‹ › gardent le jour de la semaine ; lien « Aujourd'hui » hors d'aujourd'hui | `HomeSessionsTest` | OK — départ pré-rempli : **BUG-159** |
| Q-082-3 | Un seul jour choisi : nouvel appui sans effet, jour commun aux deux onglets, un seul cadre dans la grille | `HomeSessionsMoreQaTest` (QA), `HomeSessionsTest` | OK |
| Q-082-4 | Passage de minuit : le jour choisi revient au nouvel aujourd'hui | `HomeSessionsMoreQaTest` (QA) | OK |
| Q-082-5 | CA3 / CA4 : grille du mois, cases ≥ 48 × 52 dp, aujourd'hui repéré, hors mois inactifs, point si plusieurs séances, légende ; appui sur un jour = séances sous la grille ; appui sur une ligne = même action que la Liste | `HomeSessionsTest`, `MonthCalendarModelTest` | OK |
| Q-082-6 | CA5 : sans doublon (séance enregistrée = ligne de l'appli), heure inconnue en fin de jour (BUG-115), ordre (BUG-127), passé : « Terminée », « Pas démarrée », « Non planifiée » ; couleur du disque = état de la ligne | `HomeAgendaModelTest`, `HomeMonthLoadingTest`, `HomeSessionsTest` | OK |
| Q-082-7 | CA7 : bloc héros, « + », « ⋮ » (« Voir la séance Intervals.icu » sur la ligne **et** le bloc héros), logo seul, triangle seul (BUG-139), profil d'une séance enregistrée (BUG-137) | `HomeSessionsTest`, `HomeSessionsMoreQaTest` (QA, héros), tests 063/064 adaptés | OK |
| Q-082-8 | CA8 : détail (nom, date « heure non précisée », sport, durée, description, étapes et répétitions « × 8 », profil en grand) ; action « Calculer les besoins » / « Voir le plan » / « Voir la fiche » / aucune ; rien calculé ni enregistré à l'ouverture | `HomeSessionsTest`, lecture de `IntervalsDetailViewModel` | OK — hors ligne : **BUG-160** |
| Q-082-9 | CA9 : « Tout voir », route `home/week` et `UpcomingWeekScreen` retirés ; lignes groupées par jour toujours testées via `UpcomingDaysHost` (076) | `HomeSessionsTest`, `HomeUpcomingScreenTest` | OK |
| Q-082-10 | CA10 : cyan « Pas encore planifiée » (et « À compléter ») + « Planifier » 48 dp sur la liste, sous la grille, au bloc héros et dans le choix 076 ; contrastes clair/sombre du rôle `toPlan` | `HomeSessionsTest`, `ThemeContrastTest`, `KitRulesTest` | OK |
| Q-082-11 | CA6 : Liste, Calendrier, détail à 100 % et 200 %, clair et sombre : aucun mot coupé, rien de rogné, cibles ≥ 48 dp ; titre de semaine en espaces insécables (« 6 déc. » ne se coupe plus, corrigé en QA) | `HomeSessionsQaTest`, `HomeSessionsTest`, captures | OK |
| Q-082-12 | `:network` : `description` et `workout_doc` structuré absents, nuls, de type inattendu, description très longue, répétitions hors bornes (0, négatives, 100 000, décimales), imbrication > 4, 5 000 étapes (plafond 200), durées nulles ou négatives, cible sans valeur | `WorkoutStepsTest`, `WorkoutStepsQaTest` (QA) | OK |
| Q-082-13 | Chargement par mois : plage du 1er au dernier jour, clé seulement dans l'en-tête, cache 15 min, « Actualiser » force les mois affichés, hors ligne (séances gardées + erreur), clé refusée (tout vidé) | `HomeMonthLoadingTest` | OK |
| Q-082-14 | Pas de rafale : 90 changements de jour sur novembre / décembre ⇒ une requête par mois (octobre, novembre, décembre) + la semaine ; « Actualiser » ne recharge que les mois affichés | `HomeAgendaQaTest` (QA) | OK |
| Q-082-15 | `HomeViewModel.agenda` : séance enregistrée depuis une séance Intervals.icu du mois ⇒ ligne de l'appli seule ; supprimée ⇒ la séance Intervals.icu revient « à planifier » | `HomeAgendaQaTest` (QA) | OK |
| Q-082-16 | Garde-fou 061 et fichiers touchés hors périmètre (`HomeViewModel`, `:network`, `FuelApp.kt`, `IntervalsPick.kt`) : signalés dans la fiche et autorisés | `git diff`, `VisualTokensGuard*` | OK |

### 76.1 Points tranchés ou à suivre
- **Hypothèses du développeur** : séance du héros répétée dans la liste du jour (sinon « Rien de prévu » faux) — d'accord ; « Mes séances » toujours affiché — d'accord ; « Horaires à caler » compté « À composer » et légende « Pas démarrée » en plus — d'accord ; onglets sans icône (écart à la maquette, le `ChoiceGroup` empile l'icône) — acceptable, à confirmer par le designer ; « Planifier » lu seul — conforme à l'accessibilité minimale.
- Un mois dont le chargement a échoué n'est redemandé qu'après 15 min, par « Réessayer » du bandeau ou en tirant pour rafraîchir (pas de nouvel essai automatique au retour du réseau) : acceptable, le bandeau le dit.
- `description` et `text` d'étape typés `String` : une valeur non textuelle (jamais vue dans Intervals.icu) écarterait l'événement (`description`) ou tout le profil de la séance (`text`, partagé avec le mini-graphique du 026). Risque faible, noté.
- Coût : `agenda` ouvre un flux Room de détails par séance de l'appli du mois affiché (quelques dizaines au plus) ; acceptable.
- Captures : dans `082-apres-detail-*`, l'axe du profil (36 min) ne correspond pas à « 1 h au total » ; écart des **données de test** (segments de la fixture tronqués), pas de l'appli (le mapper déplie les répétitions, `WorkoutStepsTest`).
- Clair : le point de légende « Pas démarrée » (`#E3E6E0`) se voit à peine sur le fond ; le mot porte le sens (validé par le porteur), à revoir par le designer si gênant au soleil.

### 76.2 Non vérifié, à suivre (S25)
- Appui sur chaque jour de la bande et de la grille avec des gants ; défilement après un appui dans la grille.
- Intervals.icu réel : séances passées du mois, description longue, étapes en allure et en FC, répétitions imbriquées ; changement de mois rapide (pas de rafale visible dans les journaux réseau).
- Mode avion : bandeau sous les onglets, séances déjà reçues gardées ; détail d'une séance d'un mois non chargé (BUG-160).
- « Planifier ce jour-là » aujourd'hui après 09:00 (BUG-159) ; passage de minuit avec l'accueil ouvert ; onglet gardé après redémarrage.
- Police 200 % et lecture en plein soleil du cyan et du disque « Pas démarrée ».

## 78. Clôture de la refonte 024 (080) avec BUG-109, BUG-146, BUG-147, BUG-152, BUG-157 — revue et QA

Revue + QA du 02/12/2026 (une seule passe), tête `263049f` de `feature/080-cloture-refonte-024` (PR #113), base `develop` `f5ec33d`. Robolectric, 360 dp, graphisme natif, clair et sombre, police à 200 % par la configuration réelle (`@Config(fontScale = 2.0f)` : les boîtes, fenêtres à part, en héritent).

| # | Cas | Test / méthode | Résultat |
|---|---|---|---|
| Q-080-1 | CA1 : garde-fous 061 sans exception (`VisualTokensGuardTest.exceptions`, `HardcodedColorsGuardTest.allowed` vides) | suite, lecture | OK |
| Q-080-2 | CA2 : `FuelPalette` sans champ hérité ; **aucune couleur changée** : chaque bloc du diff comparé après renommage (`surface` → `surfaceContainer`, `outline` → `outlineVariant`, `belowTarget(Container)` → `below(Container)`, `skeleton` → `surfaceContainerHigh`) : les seuls blocs différents sont les boîtes, BUG-109, BUG-146 et BUG-157 ; `skeleton` valait déjà `surfaceContainerHigh` en clair (`#F1F2EE`) et en sombre (`#1E2329`) ; `ThemeValuesTest` épingle les mêmes valeurs hexadécimales qu'avant | script de comparaison du diff, `ThemeValuesTest`, `ThemeContrastTest` | OK |
| Q-080-3 | Plus aucune lecture des anciens noms ni des pictogrammes / constantes retirés (`ic_choice_check`, `ic_gauge_*`, `ic_field_error`, `*.DISABLED_ALPHA`) | recherche dans `app/src` | OK |
| Q-080-4 | 46 chaînes retirées : aucune lue par le code, les ressources ni les tests (`app`, `data`, `engine`) ; compilation verte | recherche mot entier, suite | OK |
| Q-080-5 | BUG-152 : les **25 paires** de boutons de boîte de l'appli (vrais libellés) dans un vrai `AlertDialog` à 200 %, clair et sombre : aucun chevauchement, boutons ≥ 48 dp et dans la zone de contenu de la boîte, aucun libellé tronqué ni coupé dans un mot ; « Enregistrer et recalculer », « Enregistrer quand même », « Remplacer mes données » passent sur deux lignes et les boutons s'empilent. Test vérifié sensible : il échoue si `DialogButtonsLayout.shouldStack` renvoie toujours faux | `DialogButtonsAllDialogsQaTest` (ajouté en QA), `ClosureKitTest`, `SettingsDataTextJQaTest.dialog buttons never overlap at 200 percent` (réactivé) | OK |
| Q-080-6 | Action destructrice dessinée en corail (pixels `error`, aucun pixel d'encre d'accent), les autres en encre d'accent, « Annuler » jamais corail ; clair et sombre | `DialogButtonsAllDialogsQaTest` (pixels) | OK |
| Q-080-7 | Chaque boîte garde son action, ses textes, ses confirmations : diff relu boîte par boîte (mêmes chaînes, mêmes lambdas, `confirmEnabled` conservé pour le nom de modèle et l'ajout de stock) ; ENF-4 double confirmation de l'effacement et import (ordre des appels) ; BUG-112 (« Quitter » de même poids que « Annuler ») ; suppression d'une séance (textes, ordre, corail) | lecture, `SettingsDataTextJQaTest` (ENF-4), `DialogButtonsAllDialogsQaTest` (suppression), suite (`*BackProtection*`, `Feedback*`, `Product*`, `Replan*`) | OK |
| Q-080-8 | Hypothèse 1 (toutes les actions de boîte en boutons texte) : conforme à Material 3 (actions de boîte en boutons texte) et à BUG-112 ; mais la règle « remplacements en corail » n'est pas suivie pour « Annuler la séance » et les recalculs d'horaires | lecture | **BUG-163** (mineur, décision PO) |
| Q-080-9 | BUG-157 : « Pas prévu » pour un nutriment sans débit, pendant la séance (avec ou sans gel pris) et avant le départ ; ni « réalisé / cible », ni barre, ni « OK » : conforme à « prescrire, pas contrôler » (l'appli ne juge pas une prise hors plan) | `LiveSessionModelTest`, `LiveSessionNotPlannedTest` | OK |
| Q-080-10 | BUG-146 : « Vérifier la clé » porte l'engrenage, « Réessayer » la flèche ; le bouton dessine bien l'icône reçue | `ClosureKitTest`, capture `024-erreur-cle-intervals-*` | OK |
| Q-080-11 | BUG-147 : `IntervalsCaptureTest` avec `FUEL_CAPTURES_DIR` : 2 tests verts, `018-reglages-intervals.png`, `018-liste-seances.png`, `018-seance-preremplie.png` écrites | exécution | OK |
| Q-080-12 | BUG-109 : un seul dessin par sens (`ic_kit_*`), une seule opacité `DISABLED_CONTENT_ALPHA` | lecture, recherche | OK |
| Q-080-13 | Imports devenus inutiles après le passage à `DialogButtons` (`TextButton`, `heightIn`, `FuelButton*`, `Card`, `CardDefaults` dans 9 fichiers) | script de recherche | Corrigé en QA |
| Q-080-14 | Conflits avec le 081 (worktree `fuel-081`) : fichiers communs `HomeSessionsSection.kt` (l. 278) et `UpcomingTiles.kt` (l. 612), blocs disjoints ; le 081 n'ajoute aucune lecture des anciens noms de palette ni des chaînes retirées | `git diff`, recherche | OK (fusion attendue sans conflit) |
| Q-080-15 | Docs : `architecture.md` §4 / §7, `principes.md` (renvoi vers J), fiche 024, §65.1, BUG-112 cohérents ; §7 précisé en QA (exception de la boîte du profil) | lecture | OK, retouché |

### Tests retirés ou adaptés pendant le 024 (relevé du développeur, fiche 080)
- **062** : retirés `HomeAddButtonTest`, `HomeAddButtonVisibilityTest`, `HomeAddButtonVisibilityQaTest`, `HomeAddMenuCaptureTest`, `HomeAddButtonVisibilityCaptureTest`, audit du menu « Ajouter » (fonction remplacée par le « + » de la barre, décision du porteur Q10) ; boîte BUG-029 au changement d'onglet retirée (inatteignable) ; ≈ 25 tests adaptés (ouverture par le « + »).
- **063** : `home_title` remplacé par l'étiquette `HomeTestTags.HEADLINE` ; libellés de la carte de séance renommés, tests adaptés.
- **064** : retirés `CardButtonLayoutTest`, `PlannedStepButtonsTest`, `PlannedStepButtonsWrapQaTest`, `HomePlannedCardTest`, `HomePlannedCardQaTest` (composants supprimés ; comportements couverts par `PlannedSessionStepsTest`, `PlanPreviewTest`, `HomeWeekListTest`…).
- **072 / 075** (BUG-112) : tests qui quittaient un écran avec saisie passent par « Quitter » ; `CalculatingScreenTest` / `CalculatingQaTest` adaptés (calcul annulé puis boîte).
- **BUG-158** : test « shows a ghost line » remplacé (comportement retiré par le porteur).
- **080** : aucun test retiré. Adaptés : `LiveSessionModelTest` (« a zero rate is always OK » → « not planned », BUG-157), `ThemeValuesTest` / `ThemeContrastTest` (noms des rôles) ; réactivé : `SettingsDataTextJQaTest.dialog buttons never overlap at 200 percent` ; réparés : `IntervalsCaptureTest`, `ThemeColorsCaptureTest`. Ajouté en QA : `DialogButtonsAllDialogsQaTest`.

### Remarques
- La capture `024-dialogue-import-200-*.png` du développeur montre la boîte en taille normale (boutons côte à côte) : elle a été rendue avec une densité forcée, dont la fenêtre de la boîte n'hérite pas. Elle ne prouve rien pour BUG-152 ; la preuve est le test à 200 % par la configuration réelle (Q-080-5).
- Calendrier de la replanification (`DatePickerDialog`) : `DialogButtons` en pleine largeur dans sa rangée de boutons, couvert seulement par `ReplanScreenTest` (comportement), pas par une mesure à 200 %.

### Non vérifié, à suivre sur le S25
- Toutes les boîtes en police 200 % sur le téléphone (supprimer un produit, une séance, importer, quitter sans enregistrer, calendrier de replanification) ; « Pas prévu » sur une séance courte démarrée ; « Vérifier la clé » avec une clé refusée ; parcours complet de la clôture en clair et en sombre (fiche 080).
Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` verte (1785 tests, 0 échec, 145 ignorés = captures). Non vérifié : rendu sur le S25.

## 77. Réglage « Afficher les produits du ravito sur les séances planifiées » (081) — revue et QA

Revue + QA du 02/12/2026, tête `9dcb3b6` de `feature/081-reglage-produits-sur-seances` (PR #114). Exceptions de périmètre autorisées : DataStore du profil (`UserProfile`, `ProfilePreferences`), format d'export (`BackupFormat`), `HomeViewModel`. Kit inchangé.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-081-1 | CA1 : thème « Affichage » (titre de section) entre « Séances et rappels » et « Tes données et l'appli » ; ligne à interrupteur ≥ 56 dp, toute la ligne est la cible, état lu (`ToggleableState`) ; aide au tutoiement | `SettingsJScreensTest` (081), `SettingsMenuTest`, captures `081-*-reglages-*` | OK |
| Q-081-2 | CA2 : désactivé par défaut ; mémorisé ; survit au redémarrage ; une autre écriture du profil ne l'écrase pas | `ProfileRepositoryTest` (081) | OK |
| Q-081-3 | CA2 : export / import 017 sans changer de version ; fichier plus ancien (clé absente) → désactivé | `BackupFormatTest` (081) | OK |
| Q-081-4 | CA2, cas limite : fichier d'une version plus récente (clé de profil inconnue) relu par une version plus ancienne → importé (`ignoreUnknownKeys` depuis le 017), version du format inchangée | `BackupFormatTest` (QA 081) | OK (ajouté en QA) |
| Q-081-5 | CA3 : Liste et bloc héros — pastilles à la forme du nutriment principal (`ProductIconBadge` du kit) + quantité « ×4 », « 1 500 mL » ; description d'un tenant avec tous les produits | `PlanProductsSettingTest` (CA3) | OK |
| Q-081-6 | CA3 : séances du jour **sous le calendrier** (onglet Calendrier) : héros + ligne avec plan, rien pour la séance sans plan | `PlanProductsQaTest` (calendar tab) | OK (ajouté en QA) |
| Q-081-7 | CA3 : 7 produits → au plus 5 pastilles puis « +N », somme = 7, rien de perdu | `PlanProductsSettingTest` (plus N) | OK |
| Q-081-8 | CA4 : désactivé, aucune rangée ; captures « avant » identiques au 082 | `PlanProductsSettingTest` (off by default), captures | OK |
| Q-081-9 | CA5 : séance sans plan, aucune pastille, réglage activé ou non | `PlanProductsSettingTest`, `PlanProductsQaTest` | OK |
| Q-081-10 | CA6 : police 200 % sur 360 dp, pastilles dans leur rangée ; **texte des pastilles jamais rogné** (largeur mesurée au `TextMeasurer`, rendu natif) au héros et sur les lignes, à 100 % et 200 % | `PlanProductsSettingTest` (200 %), `PlanProductsQaTest` (no chip text clipped) | OK (ajouté en QA) |
| Q-081-11 | CA7 : bascule appliquée sans redémarrer (écran et `HomeViewModel.showPlanProducts` qui suit le profil) | `PlanProductsSettingTest` (CA7), `PlanProductsViewModelTest` | OK |
| Q-081-12 | Contrastes AA : texte des pastilles et « +N » (`onSurface` sur `surfaceContainerHighest`) en clair et en sombre | `PlanProductsQaTest` (AA) | OK (ajouté en QA) |
| Q-081-13 | Garde-fou 061 : aucune valeur visuelle en dur ; forme des pastilles passée de `RoundedCornerShape(CHIP_HEIGHT / 2)` à `FuelShapes.full` (reste une pilule quand la pastille grandit à 200 %) | `VisualTokensGuard*`, lecture | Corrigé en QA |
| Q-081-14 | Conflits avec le 080 (PR #113) : `git merge-tree` propre ; 081 n'utilise aucun rôle renommé (`surface`, `outline`, `belowTarget`, `skeleton`) | `git merge-tree` | OK |

### 77.1 Points tranchés ou à suivre
- **Peu de pastilles sur les lignes** : à 100 % sur 360 dp, une ligne montre en général 1 pastille puis « +N » (colonne de texte ~135 dp entre le jour et « lecture » / « ⋮ ») alors que la place sous ces boutons reste vide. Conforme au CA3, mais l'intérêt du réglage en souffre ; avis QA : passer la rangée sous toute la ligne (pleine largeur, ~3 pastilles) mérite une décision du porteur / designer (touche la ligne segmentée du kit, hors de ce ticket).
- Limite connue : une pastille unique plus large que la rangée (ex. « 1 500 mL » à 200 % dans moins de ~156 dp) serait rognée (`maxLines = 1`, sans points de suspension). Ne se produit pas sur 360 dp : la largeur intrinsèque minimale déclarée envoie le menu sous le titre avant.
- Avant la première lecture du profil, l'accueil part « désactivé » : une ouverture à froid avec le réglage activé peut montrer les pastilles un instant après le reste. Sans gravité.

### 77.2 Non vérifié, à suivre (S25)
- Bascule réelle dans Réglages puis retour à l'accueil ; redémarrage ; export puis import d'un vrai fichier.
- Lecture des pastilles au soleil et avec des gants ; police système 200 %.

Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` verte (app 1863 tests, 0 échec, 147 ignorés = captures ; data 164 ; engine 439).

## 79. Un seul profil de sudation (086) — revue et QA

Revue + QA du 02/12/2026, tête `aea3014` de `feature/086-profil-sudation-unique` (PR #122). Diff : suppression de `app.fuel.data.model.SweatProfile` ; `UserProfile`, `ProfilePreferences`, `BackupProfile` et `SessionRequest` utilisent `app.fuel.engine.SweatProfile` ; fin du `valueOf(it.name)` dans `SessionCalculator` ; KDoc du moteur ; tests : imports seulement + nouveaux tests. Aucune valeur moteur ni `ENGINE_VERSION` modifiée, aucun écran changé, aucun texte nouveau.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-086-1 | CA1 : une seule énumération (`grep "enum class SweatProfile"` ⇒ `:engine` seul), utilisée par `:data` (profil, DataStore, export) | lecture, compilation | OK |
| Q-086-2 | CA2 : plus aucun `valueOf(name)` ni alias `EngineSweatProfile` ; le profil de la saisie arrive tel quel au moteur, LIGHT < MEDIUM < HEAVY, `null` ⇒ défaut MEDIUM | `grep`, `SweatProfileCompatibilityTest` | OK |
| Q-086-3 | CA3 DataStore : valeur écrite avant le ticket relue puis réécrite à l'identique | `ProfileRepositoryTest` (sweat profile stored before 086) | OK |
| Q-086-4 | CA3 DataStore, cas limites : valeur inconnue (`EXTREME`), vide, mauvaise casse (`heavy`) ⇒ MEDIUM sans plantage (comportement d'avant inchangé) | `ProfileRepositoryTest` (unknown stored sweat profile, QA 086) | Ajouté en QA, OK |
| Q-086-5 | CA3 Room : `inputsJson` complet d'avant le ticket (tous champs, `encodeDefaults`) relu puis réécrit **octet pour octet**, pour LIGHT / MEDIUM / HEAVY et pour `null` | `SweatProfileQaTest` | Ajouté en QA, OK |
| Q-086-6 | CA3 Room : séance ancienne relue ⇒ hydratation identique à une saisie neuve (chaleur 31 °C) | `SweatProfileQaTest` | Ajouté en QA, OK |
| Q-086-7 | CA3 export 017 : écrit par le nom, relu à l'identique ; **vrai** fichier du 017 (profil HEAVY) relu HEAVY | `BackupFormatTest` (ticket 086), `SweatProfileBackupQaTest` | OK (second ajouté en QA) |
| Q-086-8 | Noms des entrées figés (`LIGHT`, `MEDIUM`, `HEAVY`) ; KDoc du moteur prévient qu'un renommage casse les données | `SweatProfileCompatibilityTest` | OK |
| Q-086-9 | Tests existants : imports seulement, aucun retiré ; suite complète verte | Gradle | voir ci-dessous |

### 79.1 Non vérifié, à suivre (S25)
- Mise à jour par-dessus une version installée avec un profil « Fort » : le profil reste « Fort », les séances enregistrées s'ouvrent avec la même hydratation, un ancien export se réimporte.

Suite complète : `spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` verte (app 1883 tests, 0 échec, 146 ignorés = captures ; data 168, 0 échec, 1 ignoré ; engine 439 ; network 82).
## 80. Calculs enregistrés lus en un seul endroit (087) et erreurs conformes à l'ADR 007 (088) — revue et QA

Revue + QA du 02/12/2026, tête `9b338da` de `feature/087-088-calculs-enregistres-et-erreurs` (PR #123). Aucun écran ni libellé modifié, aucun format enregistré changé (DataStore, Room, export 017).

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-087-1 | CA1 : `paramsJson` / `inputsJson` décodés dans un seul fichier (`StoredCalculation.kt`) ; plus aucun décodage ailleurs dans `app/src/main` (l'écriture reste dans `SessionSnapshot.kt`) ; les 6 copies passent par lui | lecture, `grep paramsJson\|inputsJson` | OK |
| Q-087-2 | CA1 / CA3 : lecture d'un instantané valide ; JSON absent (`""`), illisible, d'un autre type → repli (`EngineParameters.DEFAULT`, entrée reconstruite depuis les colonnes) | `StoredCalculationTest` | OK |
| Q-087-3 | CA3 : JSON écrit par une version plus récente (champs inconnus) → valeurs connues relues à l'identique | `StoredCalculationTest` | OK |
| Q-087-4 | CA2 : `SessionTargets.of(session)` pur ; recalculées si identiques (tolérances 0,5 g/h, 1 mL/h, 1 mg/h incluses), sinon enregistrées (eau, sodium et totaux), paramètres absents/illisibles → enregistrées, entrée illisible ou refusée par le moteur → glucides seuls | `SessionTargetsTest` | OK |
| Q-087-5 | ENF-13 : règle de `SessionTargets.of` identique ligne à ligne à l'ancien `FuelingViewModel.targetsOf` (mêmes paramètres, même condition « lisibles et identiques », mêmes replis) ; aucune valeur du moteur ni `ENGINE_VERSION` touchée | lecture du diff, `FuelingViewModelTest` (M1) | OK |
| Q-087-6 | Non-régression des appelants (édition, replanification, comparaison de l'historique, rappels) | `SessionEditingTest`, `SessionEditViewModelTest`, `RecordComparisonModelTest`, tests des rappels | OK |
| Q-088-1 | CA1 : `runSuspendCatching` — succès et `Exception` comme `runCatching`, `CancellationException` relancée, `Error` non rattrapée, coroutine annulée qui ne continue pas après l'appel | `SuspendCatchingTest` | OK (ajouté en QA) |
| Q-088-2 | CA1 : plus aucun `runCatching` autour d'un appel `suspend` dans `:app` | `BackgroundScopeGuardTest` | **Corrigé en QA** : `NewSessionScreens.kt:267` gardait `runCatching { targets.errorCard.bringIntoView() }` (`BringIntoViewRequester.bringIntoView` est `suspend`, dans un `LaunchedEffect`), non vu par le garde-fou ; passé à `runSuspendCatching` |
| Q-088-3 | Garde-fou : détecte aussi la lambda finale (`mutex.withLock { … }`) et les fonctions `suspend` de Compose / Room courantes (`bringIntoView`, défilement, `withTransaction`) ; vérifié : sur le code d'avant la correction, il signale exactement `NewSessionScreens.kt:268` | `BackgroundScopeGuardTest` (exemples étendus) | Étendu en QA |
| Q-088-4 | Hypothèse 2 : `cancel()` annulé pendant la lecture du profil → séance toujours `RUNNING`, 3 alarmes, marqueur, service et état publié intacts ; verrou libéré, un nouvel « Annuler » aboutit | `LiveSessionCancellationTest` | OK (ajouté en QA) |
| Q-088-5 | Hypothèse 2 : `stopAllAndRun()` annulé pendant la lecture du profil → rien d'effacé **et** rien d'arrêté à moitié ; nouvelle demande complète | `LiveSessionCancellationTest` | OK (ajouté en QA) |
| Q-088-6 | CA2 : `saveFeedback` → `UPDATED` (création puis remplacement) ; séance supprimée → `NOT_FOUND`, aucune exception, rien d'écrit ; `HistoryViewModels.kt` n'importe plus de classe SQLite | `SessionFeedbackSaveTest`, `grep android.database` | OK |
| Q-088-7 | CA3 : ressenti d'une séance supprimée pendant la saisie → on quitte l'écran comme avant | `HistoryViewModelTest` | OK |

### 80.1 Points tranchés
- **`Error` non rattrapée** (hypothèse 1) : conforme à la décision 6 de l'ADR 007 (« on rattrape `Exception` »). Une `Error` pendant la lecture du profil ou des prises remonte au gestionnaire commun (journal, pas de plantage pour `appScope` / actions de la séance en cours) au lieu d'être masquée. Accepté.
- **Annulation pendant `cancel()` / `stopAllAndRun()`** (hypothèse 2) : les lectures précèdent toute écriture ; l'arrêt laisse la séance telle qu'avant la demande (cohérente). Avant le 088, `stopAllAndRun()` annulé pendant `load` avalait l'annulation, **annulait les alarmes et arrêtait le service**, puis s'arrêtait au premier appel `suspend` de l'effacement : séance `RUNNING` sans alarmes. Le comportement nouveau est strictement meilleur. Les blocs `NonCancellable` (après `cancelStart`, `undoStart`) sont inchangés.
- **Garde-fou par nom** (hypothèse 3) : tenable. Faux positifs possibles (`List.first()`, `_state.update { }` dans un `runCatching`) ; contournement trivial (`runSuspendCatching` marche aussi hors `suspend`). Faux négatifs connus : appel d'un paramètre lambda `suspend`, fonction `suspend` d'une bibliothèque absente de la liste. Documenté dans le KDoc et l'ADR.
- **ADR 007, complément** (hypothèse 4) : exact ; complété pour l'extension QA du garde-fou et ses limites.

### 80.2 Non vérifié, à suivre (S25)
- Plan de ravitaillement, horaires, historique d'une séance existante (instantané d'une version antérieure) : mêmes cibles qu'avant.
- « Calculer » refusé sans champ en erreur (ex. FTP du profil) : défilement jusqu'au bloc « À corriger » toujours fait.
- Démarrer / annuler / terminer une séance ; ressenti enregistré.

Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` verte (app 1896 tests, 0 échec, 146 ignorés = captures ; data 166 ; engine 439 ; network 82).
## 81. Ménage du code mort (089) — revue et QA

Revue + QA du 02/12/2026, tête `87e53b7` de `feature/089-menage-code-mort` (PR #125). Aucun écran modifié volontairement. Source : revue de conception du 02/12, §4 et recommandations 6 et 13.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-089-1 | CA1-CA2 : aucun symbole supprimé ne reste (Kotlin, XML, Gradle, ProGuard) ; aucun appel par réflexion ni code généré concerné (Room : `IntakeTotals` n'était qu'un résultat de requête, supprimé avec elle ; rien de `@Serializable`) | grep sur tout le dépôt, `:app:assembleDebug`, `:app:lintDebug` | OK |
| Q-089-2 | CA3 : une seule source du réalisé (`HistoryModel.recordOf`) ; seules les prises « Pris » comptent, quels que soient les autres statuts (en attente, déclenchée, sautée, manquée), séance terminée, interrompue, en cours ou en pause ; une prise « Pris » sans élément du plan (ancienne prise ajoutée à la main) compte ; rien de pris → zéro | `HistoryModelTest`, `RealizedSingleSourceQaTest` | OK (ajouté en QA) |
| Q-089-3 | CA3 : correction d'une prise manquée, « tout marquer Pris », `replacePlan` qui garde une prise sans élément : mêmes valeurs qu'avant | `SessionHistoryTest`, `SessionRepositoryTest`, `IntakeStockTest` | OK |
| Q-089-4 | CA2 : plafond de 5 pastilles et « +N » toujours couverts après le retrait de `preview` (jamais appelée par l'écran) : `fittingCount` (au plus 5, au moins 1) et l'écran (7 produits → 1 à 5 pastilles, somme = 7) | `PlanPreviewTest` (BUG-035), `PlanProductsSettingTest` (plus N) | OK |
| Q-089-5 | CA2 : conversion des produits (ordre, fusion, quantités, badges) inchangée | `PlanPreviewTest`, `PlanPreviewQaTest` | OK |
| Q-089-6 | CA2 : conseil « eau plate » — le prédicat déplacé dans les tests reprend les trois mêmes variantes ; l'appli traduit chaque variante par un `when` exhaustif (`ProposalIssueTexts`) | `ProposalPlainWaterAdvice*Test`, `FuelingPlainWaterAdviceTest` | OK |
| Q-089-7 | Affichage inchangé : « Glucides » du résultat vient de `nutrient_name_carbs` (même texte que l'ancienne `result_carbs`, jamais lue par l'écran) ; `upcoming_title` n'était affichée nulle part ; `CheckRow` du profil rendu à l'identique (couleurs opaques, alpha 1 avant comme après) | `CalculatingScreenTest`, `CalculatingQaTest`, lecture du diff | OK |
| Q-089-8 | CA4 : `createInMemory` hors du code livré (`src/testFixtures` de `:data`), pré-remplie comme la vraie base | `ProductDaoTest` (produits génériques pré-remplis) | OK |
| Q-089-9 | CA4 : `FuelDatabase.seedCallback` repassé de public à `internal` (visible des `testFixtures` du même module, pas de `:app`) | compilation `:data` et `:app` (tests) | Corrigé en QA |
| Q-089-10 | CA5 : sans `compose-ui-tooling-preview` ni `espresso-core` : build, lint, tests JVM et compilation des tests instrumentés verts | `:app:assembleDebug`, `:app:lintDebug`, `:app:compileDebugAndroidTestKotlin` | OK |
| Q-089-11 | CA6 : liste « à conserver » intacte (convertisseurs Room, `ProductType.FOOD`/`HOMEMADE_GEL`, `ProductAccent.LEGACY_NAMES`, `Units.METRIC`, `digestiveComfortLegacy`, `IntakeKind`, `FuelDimens.intakeActionMin`, `FuelMotion.STATE_CHANGE_MS`) | grep, diff (aucun de ces fichiers touché) | OK |
| Q-089-12 | CA7 : chaque test retiré ou modifié justifié dans la fiche ; ressenti lu par `state.value.form` (abonné lancé là où il manquait, attente après `setComment`) | lecture, suite complète | OK |

### 81.1 Non vérifié, à suivre (S25)
- Aucun changement attendu. Contrôle rapide : profil (cases « Autres sports »), historique (fiche, ressenti), résultat d'un calcul (« Glucides »).
## 82. Énergie d'une séance Intervals.icu : puissance moyenne déduite des blocs (096) — revue et QA

Revue + QA du 02/12/2026, tête `a613fe4` de `feature/096-puissance-moyenne-blocs` (PR #124). Source métier : étude du calcul des glucides §2.1 et P1. Moteur et tables inchangés (`ENGINE_VERSION` inchangé, à juste titre) : le travail déduit passe par `plannedWorkJoules`.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-096-1 | CA1 : fraction = Σ(% × durée) / Σ durées en puissance ; rampe = moyenne début/fin ; plage = milieu ; répétitions imbriquées multipliées ; watts / `icu_ftp` ; sans unité = % FTP | `WorkoutAveragePowerTest` | OK |
| Q-096-2 | CA2 : « Endurance + Strides 60min », FTP 210 W, IF 0,76 ⇒ 69,33 % = 145,6 W, 524 kJ/h, **25,9 g/h** (26 ± 1) ; VI par défaut absent, `PLANNED_WORK_USED` présent | `WorkoutAveragePowerTest`, `BlocksAveragePowerTest` | OK |
| Q-096-3 | CA3 : chaque repli (bloc libre, bloc en distance, < 90 % en puissance, durée ± 6 %, VI 0,95 et 1,38, zone de puissance, document illisible, document vide) donne **exactement** l'entrée moteur, les glucides, l'hydratation, les hypothèses et les avertissements d'une séance sans `workout_doc` | `BlocksAveragePowerQaTest` (every fallback…) | OK |
| Q-096-4 | Bornes : VI 1,30 accepté sans avertissement moteur ; VI 1,0 (séance constante) accepté ; ± 5 % inclus | `WorkoutAveragePowerTest`, `BlocksAveragePowerQaTest` | OK |
| Q-096-5 | CA4 : `joules` présent ⇒ il prime, pas de puissance des blocs (prefill, ViewModel, requête) | `BlocksAveragePowerTest`, `BlocksAveragePowerQaTest` | OK |
| Q-096-6 | CA5 : IF d'Intervals.icu conservé, aucune NP recalculée | `WorkoutAveragePowerTest`, `BlocksAveragePowerTest` | OK |
| Q-096-7 | CA6 : fixtures rampe, plage, répétitions imbriquées, watts, FC → repli | `WorkoutAveragePowerTest` (`events_blocks_power.json`) | OK |
| Q-096-8 | FTP différentes : `%ftp` avec `icu_ftp` 250 et profil 210 ⇒ 145,6 W (fraction × FTP du profil), NP moteur 159,6 W, aucun avertissement d'incohérence ; watts 150 W pour `icu_ftp` 200 et profil 250 ⇒ 187,5 W | `BlocksAveragePowerQaTest` | OK |
| Q-096-9 | BUG-024 par le ViewModel : durée ou IF modifiés ⇒ `plannedWorkJoules`, `blocksAveragePowerWatts` et `plannedWorkBasis` effacés dans le formulaire ; ne reviennent pas si l'on remet les valeurs ; changement d'heure ⇒ gardés | `BlocksAveragePowerQaTest` | OK |
| Q-096-10 | Séances enregistrées : `inputsJson` d'avant 096 relu sans le champ (null) ; aller-retour JSON ; séance sauvegardée puis formulaire d'édition ⇒ même requête (« Séance enregistrée ») ; nouvelle durée en édition ⇒ champ effacé | `BlocksAveragePowerQaTest` | OK |
| Q-096-11 | Détail du calcul : ligne « Puissance moyenne déduite des blocs de ta séance — 146 W » juste avant le travail par heure, glucides seulement | `BlocksAveragePowerTest` | OK |
| Q-096-12 | Détail du calcul à 200 % sur 360 dp, clair et sombre, et à 100 % : aucun mot coupé, rogné ni hors écran (rendu natif) ; couleurs et style identiques aux autres lignes (`SegmentedItem`, `figureXSmall`) ⇒ contrastes AA hérités | `BlocksAveragePowerDetailQaTest` | OK |
| Q-096-13 | Hypothèse `PLANNED_WORK_USED` : « … pas de la puissance moyenne » devenu faux quand le travail vient des blocs ⇒ « Le travail par heure vient du travail prévu de ta séance, pas de l'IF et d'un VI par défaut. » (vrai dans les deux cas, tutoiement) | lecture | Corrigé en QA |
| Q-096-14 | `docs/architecture.md` §6.1 et ADR 004 (ligne `joules`) décrivent la déduction par les blocs | lecture | Corrigé en QA |

### 82.1 Avis sur les seuils (non modifiés)
- 90 % en cible de puissance : raisonnable ; le reste est supposé à la moyenne des blocs ciblés.
- ± 5 % de `moving_time` : large pour une séance structurée (Intervals.icu dérive `moving_time` des blocs), suffisant pour écarter un document incohérent.
- VI [1,0 ; 1,3] : la borne basse est sans risque (une séance quasi constante qui tombe à 0,999 par arrondi de l'IF repart sur VI 1,0, soit le même travail). La borne haute écarte des séances très hachées (sprints courts, longues récupérations) dont le repli **surestime** l'énergie (VI 1,0) : sens prudent, à revoir si un retour du porteur le montre.

### 82.2 Non vérifié, à suivre (S25)
- Vraie séance Intervals.icu du porteur : valeur affichée (≈ 26 g/h), ligne du détail, et présence ou non de `joules` sur une séance planifiée.
- Lecture du détail au soleil, police système 200 %.

Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` verte (app 1894 tests, 0 échec, 146 ignorés = captures ; data 164 ; engine 439 ; network 99).
## 83. Plafond des glucides vélo selon la durée et réglage « intestin entraîné » (097) — revue et QA

Revue + QA du 02/12/2026, tête `e502b85` de `feature/097-plafond-glucides-duree` (PR #126). Source métier : étude du calcul des glucides §1.3, §1.4, P2 et décisions du porteur (option A, P2 oui). Moteur v7.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-097-1 | CA1 : plafond 60 g/h jusqu'à 1 h 15, 80 à 2 h, 90 dès 2 h 30, interpolation linéaire bornée (1 h 30 → 66,7 ; 1 h 37,5 → 70 ; 2 h 15 → 85 ; 0 h et 48 h → bornes) | `SoftCapByDurationTest`, `SoftCapByDurationQaTest` (breakpoints) | OK (QA ajouté) |
| Q-097-2 | CA1 : grille de l'étude recalculée, FTP 210 / 300 W × IF 0,60 / 0,76 / 0,90 × 45 min, 1 h, 1 h 30, 2 h, 3 h, 5 h : cases ▲ ramenées (300 W IF 0,76 : 2 h 81 → 80, 3 h 102 → 90 ; IF 0,90 1 h 30 : 90 → 67 ; 210 W IF 0,90 3 h / 5 h → 90), 45 min et 1 h (43, 57) inchangés, FTP 210 W IF ≤ 0,76 inchangé | `SoftCapByDurationQaTest` (grid) | OK (QA ajouté) |
| Q-097-3 | CA1 de l'étude : intestin non entraîné ⇒ ≤ 60 g/h jusqu'à 1 h 15 et ≤ 90 g/h à toute durée, FTP 600 W IF 1,2, 1 min à 24 h | `SoftCapByDurationQaTest`, propriétés de `SoftCapByDurationTest` | OK |
| Q-097-4 | CA2 : intestin entraîné ⇒ 120 g/h dès 2 h 30, identique jusqu'à 2 h, montée 80 → 120 entre 2 h et 2 h 30 (300 W IF 0,76 : 3 h 102, 5 h 120 ; IF 0,90 : 3 h 120) | `SoftCapByDurationTest`, `SoftCapByDurationQaTest` (trained gut grid), `TrainedGutTest` | OK |
| Q-097-5 | CA2 : réglage désactivé par défaut, DataStore (redémarrage), export / import 017 sans changement de version, ancien fichier sans la clé ⇒ désactivé | `ProfileRepositoryTest` (097), `BackupFormatTest` (097) | OK |
| Q-097-6 | CA2 : réglage transmis au moteur seulement en vélo avec puissance (course, trail, vélo sans capteur : faux) ; ancienne entrée enregistrée sans la clé ⇒ faux, pas de faux « changement de cibles » | `TrainedGutTest` | OK |
| Q-097-7 | CA3 : `CAPPED_AT_SOFT_CAP` levé ⇔ cible ramenée ; étape « Plafond » du détail = plafond de la durée (2 h 15 IF 0,90 FTP 300 W → 85) | `SoftCapByDurationQaTest` (soft cap step), `SoftCapByDurationTest` | OK |
| Q-097-8 | CA4 : course / trail inchangés (matrice, plafond 90), réglage sans effet | `TrainedGutTest` (running) | OK |
| Q-097-9 | CA5 : cas du porteur 28,4 g/h et CAL-1 CA2 35 g/h inchangés ; tests modifiés (CA2 étape `SOFT_CAP` 64,44 au lieu de 120, V-L10/11, V-P02, 5 h IF 0,85) : raison juste, aucun test retiré | `SoftCapByDurationTest`, lecture du diff | OK |
| Q-097-10 | CA6 / PRO-3 CA2 : bloc `cycling` de version 6 (toutes ses clés, sans les tables) relu par la configuration de `PersistenceJson` ⇒ plafond fixe 120 g/h, même avec l'intestin entraîné (5 h IF 0,85 FTP 300 W : 120 en v6, 90 en v7) ; `{"cycling":{}}` ⇒ plafond fixe ; `{}` ⇒ défauts v7 | `EngineParametersSerializationTest` (097), `SoftCapByDurationQaTest` (version 6) | OK |
| Q-097-11 | CA6 : bloc v7 relu par un lecteur qui ignore les nouvelles clés (`ignoreUnknownKeys`) ; aller-retour v7 à l'identique | `SoftCapByDurationQaTest` (version 7 block) | OK (QA ajouté) |
| Q-097-12 | Écran Profil, section « Glucides pendant l'effort » : case décochée par défaut, toute la ligne ≥ 48 dp bascule ; titre, libellé et aide entiers à 100 % et 200 % sur 360 dp, clair et sombre (rendu natif) ; texte exact de l'aide (valeurs du moteur, espaces insécables) | `ProfileScreenTest` (097), `TrainedGutQaTest` | OK (QA ajouté) |
| Q-097-13 | Contrastes AA : `CheckRow` existant (libellé `onSurface`, aide `onSurfaceVariant` sur le fond), paires déjà vérifiées en clair et en sombre | `HistoryQaScreensTest` (texte secondaire / fond), captures `097-profil-bas-*` | OK (aucune couleur nouvelle) |
| Q-097-14 | Textes au tutoiement : avertissement « plafonné » (raison digestive), aide du réglage, page « Comment c'est calculé » (60 g/h jusqu'à 1 h 15, 90 g/h dès 2 h 30, 120 g/h intestin entraîné) | `AboutMethodScreensTest`, `MethodFactsTest`, lecture | OK, remarques au designer (83.1) |
| Q-097-15 | Plafond du plan de ravito (hypothèse 2 du dev) : alerte `PLANNED_CARBS_ABOVE_SOFT_CAP` toujours à 120 g/h ; plan à la main 100 g/h sur 1 h (cible plafonnée 60) ⇒ jauge « au-dessus » mais pas d'alerte de plafond | test jetable au moteur (sortie dans BUG-172) | **BUG-172** (mineur, décision PO) |

### 83.1 Points à suivre
- Hypothèse 1 du dev (intestin entraîné : 60 / 80 puis 80 → 120 entre 2 h et 2 h 30) : lecture littérale du tableau P2, monotone, conforme. Conséquence à faire valider par le PO : à 2 h, l'intestin entraîné ne change rien (80 g/h), puis + 40 g/h en 30 min (2 h 15 → 100 g/h).
- Designer (CA3) : le message « plafonné » termine par « Un intestin entraîné à de forts apports en absorbe davantage. » ; il s'affiche aussi sous 2 h (où le réglage ne change rien) et à un utilisateur déjà « intestin entraîné » plafonné à 120 g/h, et il est commun à la course (plafond fixe 90 g/h, jamais atteint par la matrice par défaut). À 200 %, « À » finit une ligne de l'aide (espace insécable possible après « À »).
- Revalidation D1 vélo par le porteur (CA6) : rapport `engine/build/reports/reference-tables.md` (`./gradlew :engine:test --tests "*ReferenceTablesReportTest" --rerun-tasks`).
- Conflits de la vague (textuels, mécaniques) : 086 (imports de `SweatProfile` dans `UserProfile`, `ProfilePreferences`, `BackupFormat`, `ProfileForm*`, `SessionCalculator`), 089 (suppression de `object EngineInfo` sous le KDoc modifié de `ENGINE_VERSION`, `ChoiceRow` retiré de `ProfileFormFields`), 096 (`SessionForm`, `SessionCalculator`, `strings_engine.xml`, `architecture.md`). Aucune autre branche ne change `ENGINE_VERSION`.
- Téléphone (S25) : bascule réelle, export / import d'un vrai fichier, séance vélo 3 h IF 0,76 FTP 300 W ⇒ 90 puis ≈ 102 g/h ; séance enregistrée avant la mise à jour relue à l'identique.

Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` verte (app 1888 tests, 0 échec, 147 ignorés = captures ; data 166 ; engine 463 ; network 82).
## 84. Ressenti partiel, « — » pour une question sans réponse, tuiles modifiables (099) — revue et QA

Revue + QA du 02/12/2026, tête `52b511b` de `feature/099-ressenti-partiel` (PR #127). CA5 réduit par le chef de projet : aucun calcul n'utilise le ressenti ; une réponse vide ne doit provoquer d'erreur nulle part (affichage, export / import, migration).

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-099-1 | CA1 : rien de saisi → « Enregistrer le ressenti » inactif + rappel au tutoiement ; une réponse, un symptôme ou une note l'active et efface le rappel | `HistoryModelTest`, `HistoryScreensTest`, `FeedbackPartialQaTest` (symptôme seul, note seule) | OK |
| Q-099-2 | CA1, cas limites : note faite d'espaces → inactif ; décocher le seul symptôme → de nouveau inactif ; valeur hors échelle ≠ réponse ; ancien confort seul ≠ saisie ; note > 500 caractères → inactif | `HistoryModelTest`, `FeedbackPartialQaTest` | OK (ajouté en QA pour l'écran) |
| Q-099-3 | CA2 : questions sans réponse enregistrées `null` (jamais 0 ni valeur devinée), note rognée ; par le ViewModel jusqu'à Room | `HistoryModelTest`, `HistoryViewModelTest` | OK |
| Q-099-4 | CA2 : export / import d'un ressenti partiel (note seule, symptômes seuls, note libre seule, digestion seule, ancien confort gardé) à l'identique ; question absente jamais écrite 0 | `FeedbackBackupQaTest` (QA 099) | **Échec → BUG-174, corrigé en QA** (l'import refusait tout le fichier si un ressenti n'avait que des symptômes ou une note) |
| Q-099-5 | CA2 : contrôle de l'import — ressenti entièrement vide (ni note, ni symptôme, ni note libre, ou note blanche) refusé ; symptômes seuls ou note seule acceptés | `BackupFormatTest` « a format 2 feedback without any information is refused » | OK (adapté en QA, BUG-174) |
| Q-099-6 | CA3 : tuile de la fiche sans réponse = visage neutre + « — », lue « Effort : non renseigné » ; la réponse donnée garde émoticône et libellé | `FeedbackPartialScreenTest`, `HistoryScreensTest`, captures `099-apres-fiche-*` | OK |
| Q-099-7 | CA3 (consigne du porteur « sinon une marque non renseigné ») : la **liste de l'historique** montre la même marque « — » (lue « non renseigné ») au lieu de « Non noté » | `FeedbackPartialQaTest` (history list) | Corrigé en QA (`FeelingStrip`) |
| Q-099-8 | Hypothèse 1 : ancien confort gardé si la digestion reste sans réponse, remplacé sinon ; affiché « (ancienne échelle) », pas « non renseigné » | `HistoryModelTest`, `FeedbackPartialQaTest`, `FeedbackBackupQaTest` | OK |
| Q-099-9 | CA4 : chaque tuile (Effort, Forme, Digestion) et la carte symptômes / note sont des boutons ≥ 48 dp avec l'action « Modifier le ressenti » et ouvrent la modification, à 100 % et 200 % ; ressenti fait d'un seul symptôme : carte cliquable | `FeedbackPartialScreenTest` | OK |
| Q-099-10 | CA5 : affichage d'une réponse absente = « non noté », jamais 0 ; aucune statistique, comparaison ni conseil ne lit le ressenti (lecture du code) ; aucune migration (champs déjà facultatifs) | `HistoryModelTest`, lecture | OK |
| Q-099-11 | CA6 : police 200 % sur 360 dp, tuiles empilées, rien de coupé ; formulaire vide à 200 % : rappel sur trois lignes, boutons lisibles | captures `099-apres-*-200-*` (rendu natif) | OK |
| Q-099-12 | CA6 : contrastes AA clair et sombre — « — » et icône neutre en `onSurfaceVariant` sur `surfaceContainer` | `FeedbackJQaTest` (paire déjà contrôlée) | OK |
| Q-099-13 | Tests instables signalés : `FuelingScreenTest` (course entre bibliothèque et chargement de la séance) ; `FeedbackJScreenTest` | suite complète ×3 | Corrigé (Fueling) / non reproduit (FeedbackJ) → BUG-175 |

### 84.1 Points tranchés ou à suivre
- Signe « — » à confirmer à la recette (le porteur a écrit « .. ») : une seule chaîne, `feeling_not_filled_value`, sert désormais à la fiche **et** à la liste.
- « Aucun symptôme » reste affiché pour un ressenti partiel (on ne distingue pas « aucun » de « pas répondu » pour des cases à cocher) — hypothèse 2 du développeur, acceptable.
- `feeling_not_rated` (« Non noté ») ne sert plus qu'en repli interne de `valueText()` (libellé introuvable) : plus affiché pour une question sans réponse.

### 84.2 Non vérifié, à suivre (S25)
- Fin de séance réelle avec une seule réponse, puis fiche et liste ; toucher chaque tuile et la carte avec des gants.
- Export puis import d'un vrai fichier contenant un ressenti « symptômes seuls » (BUG-174).
- Lecture de « — » au soleil.

Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` verte (app 1891 tests, 0 échec, 149 ignorés = captures ; data 165 ; network 82 ; engine 439), puis `:app:testDebugUnitTest --rerun` vert deux fois.

## 85. Alerte du ravito au plafond de la séance (BUG-172) et courbe « intestin entraîné » corrigée (suite du 097) — revue et QA

Revue + QA du 02/12/2026, tête `f0b699a` de `fix/BUG-172-plafond-seance` (PR #128, vers `integration/vague1`). `ENGINE_VERSION` reste 7 (v7 non publiée).

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-172-1 | Courbe entraînée : 60 g/h jusqu'à 1 h 15, droite jusqu'à 120 g/h à 2 h 30 (72 à 1 h 30, 96 à 2 h, 108 à 2 h 15), 120 au-delà ; minute par minute entre 1 h 15 et 2 h 30 sur la droite (aucun palier) | `SoftCapByDurationTest`, `SoftCapByDurationQaTest`, `SessionCarbsSoftCapQaTest` (QA-172-05) | OK |
| Q-172-2 | Courbe entraînée ≥ courbe par défaut et non décroissante (grille 0 à 6 h) ; « intestin entraîné » sans effet jusqu'à 1 h 15 | `SoftCapByDurationTest` | OK |
| Q-172-3 | Séance v6 relue : tables `null`, plafond fixe 120 g/h (inchangé) ; KDoc, historique `EngineInfo`, `SOURCES.md` (Cox 2010, Costa 2017, Podlogar 2022, Viribay 2020, Jeukendrup 2014, [INCERTAIN] Q12) | tests 097 existants, lecture | OK |
| Q-172-4 | CA vélo 1 h (plafond 60) : ravito à la main 100 g/h ⇒ alerte « Ton ravito prévoit 100 g/h, … (60 g/h) … » ; 65 et 66 g/h sans alerte, 66,1 avec (limite stricte) | `SessionCarbsSoftCapTest`, `SessionCarbsSoftCapAppTest` | OK |
| Q-172-5 | CA course 5 h (plafond 90) : 110 g/h ⇒ alerte avec 90 ; 99 g/h sans | `SessionCarbsSoftCapTest`, `SessionCarbsSoftCapAppTest` | OK |
| Q-172-6 | CA séance v6 (ou paramètres / entrée illisibles) : pas de plafond de séance, alerte au-delà de 120 g/h stricts, texte « (120 g/h) » | `SessionCarbsSoftCapTest`, `SessionCarbsSoftCapAppTest` | OK |
| Q-172-7 | CA proposition automatique inchangée (grille cibles × favoris × durées, mêmes lignes avec ou sans plafond) ; favori de 70 g pour 60 g/h ⇒ même proposition, alerte affichée | `SessionCarbsSoftCapTest` | OK |
| Q-172-8 | Limites : intestin entraîné 3 h (plafond 120) ⇒ seuil 132 g/h (133 alerte) ; entraîné 1 h 30 (72) ⇒ 79 sans, 80 avec ; non entraîné 1 h 30 (66,7) ⇒ 73 sans, 74 avec, texte « (67 g/h) » | `SessionCarbsSoftCapQaTest` (QA-172-01 à 03) | OK |
| Q-172-9 | Cibles enregistrées différentes du calcul refait (source SAVED) : le plafond de la séance reste transmis | `SessionCarbsSoftCapQaTest` (QA-172-04) | OK |
| Q-172-10 | Plafond invalide (0, négatif, NaN, infini) ⇒ `TARGET_CARBS_OUT_OF_RANGE` (ADR 007) ; plafond > 120 ramené à 120 ; jauges et autres avertissements inchangés | `SessionCarbsSoftCapTest` | OK |
| Q-172-11 | Écran réel « Composer le ravito » (vélo 1 h, 4 gels de 25 g) : alerte chiffrée sous le plan **et** dans la confirmation d'enregistrement ; dialogue à 200 % sur 360 dp, rendu natif, rien de coupé | `SessionCarbsSoftCapQaTest` (QA-172-06) | OK |
| Q-172-12 | Quatre variantes « plafonné » : A vélo ≤ 1 h 15 (case cochée ou non), B case non cochée qui changerait le plafond (1 h 30, 3 h), C case cochée (2 h → 96, 5 h → 120), D course et trail ; textes exacts, tutoiement, espace insécable avant « g/h » | `SessionCarbsSoftCapAppTest` | OK |
| Q-172-13 | Variantes et alerte (dont « 120 g/h » et « 133 g/h ») à 200 % sur 360 dp en **rendu natif** (le test du développeur mesure sans `GraphicsMode.NATIVE`) | `SessionCarbsSoftCapQaTest` (QA-172-07) | OK |
| Q-172-14 | Contrastes AA : textes dans l'`InfoBlock` Warning existant, aucune couleur nouvelle ; aucune valeur visuelle en dur | lecture | OK |

### 85.1 Points tranchés
- Seuil 132 g/h avec intestin entraîné au-delà de 2 h 30 (au lieu de 120 g/h avant) : conforme à la règle du PO min(120, P) × 1,10 ; gardé. À rappeler au PO à la recette.
- Variante A pour le vélo sans capteur : en pratique jamais affichée (matrice ≤ 90 g/h, plafond 90, `raw > cap` strict) ; acceptable. Si la matrice changeait, C (« même avec un intestin entraîné ») serait plus juste qu'« effort court » pour une longue sortie.
- Variante C pour une séance v6 relue (plafond fixe 120 g/h, case sans effet) : juste (« pour cette durée, même avec un intestin entraîné » ; ni « effort court » ni « indique-le dans ton profil »).
- Textes « exacts » : la décision du porteur n'est écrite que dans `strings_engine.xml` et les tests ; aucun autre document du dépôt ne les recopie (rien à comparer).
- Documentation : ADR 006 (signature de `CompositionTargets`) et `docs/architecture.md` §6.1 (courbe entraînée, lien avec l'alerte) mis à jour en QA.

### 85.2 Non vérifié, à suivre (S25)
- Parcours réel : vélo 1 h IF 0,95 ⇒ texte A ; ravito 4 gels ⇒ alerte et confirmation ; intestin entraîné 2 h ⇒ 96 g/h, texte C ; course 5 h à 110 g/h ⇒ alerte « (90 g/h) ».
- Lecture des textes longs au soleil.

Suite complète : `spotlessApply`, puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` verte (app 1961 tests, 0 échec, 150 ignorés = captures ; data 172 ; network 99 ; engine 472).

## 87. Catalogue des sports (083) — revue et QA

Revue + QA du 03/12/2026, tête `d4a3bab` de `feature/083-catalogue-des-sports`. Remaniement sans changement visible : `ENGINE_VERSION` reste 7, aucune ressource (`res/`), aucun schéma Room ni `SOURCES.md` modifié.

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-083-1 | CA1 : `Sport` dans `:engine` avec `supportsPower` (vélo), `supportsCourseEstimate` (trail), `container` (bidon vélo, flasque à pied), `canFuelDuringEffort` (vrai ×3) ; noms stockés `CYCLING, RUNNING, TRAIL` et ordre inchangés | `SportTest` | OK |
| Q-083-2 | CA2 : plus aucun `== / != Sport.X` dans `src/main` hors catalogue (relu : restent les valeurs par défaut de `SessionForm` et des `when` exhaustifs) ; chaque remplacement équivalent pour les 3 sports, y compris le sport `null` d'Intervals.icu (`sport == CYCLING` ⇔ `sport?.supportsPower == true`, `sport != CYCLING` ⇔ `sport?.supportsPower != true`) | lecture du diff, suites existantes | OK |
| Q-083-3 | CA3 : un seul `SportUi.kt` (libellé, icône, verbe, 6 mots du contenant) ; `iconRes` ×3 et `labelRes` ×2 supprimés ; `SPORTS = Sport.entries` ; ressources identiques à avant | `SportUiTest` | OK |
| Q-083-4 | CA4 : `EnduranceSport` supprimé ; tests moteur modifiés **uniquement** par le renommage (`EnduranceSport.X` → `Sport.X`, `CYCLING_WITHOUT_POWER` → `CYCLING`, vérifié ligne à ligne) ; tables de référence inchangées | `PerceivedEffortCarbCalculator*Test`, `PerceivedReferenceTablesReportTest` | OK |
| Q-083-5 | Méthode choisie comme avant : puissance seulement vélo + IF/Pmoy (toutes combinaisons sport × mode) ; parcours sans durée estimé en trail seulement, course et vélo ⇒ `DURATION_MISSING` sans `COURSE_ESTIMATE_TRAIL_ONLY` | `SportCatalogQaTest` | OK |
| Q-083-6 | CA5 : table Intervals.icu unique (`IntervalsSportTypes`, `when` exhaustif) : mêmes 9 types, inconnu/casse/`null` ⇒ `null`, un type = un sport, aller-retour type → sport | `IntervalsSportTypesTest`, `SportMappingQaTest` | OK |
| Q-083-7 | Mappeur : IF et travail prévu gardés pour le vélo seulement ; distance gardée pour course, trail **et** type inconnu (Swim, `null`), ôtée pour le vélo — comme avant | `SportMappingQaTest` | OK |
| Q-083-8 | CA6 : `network/build.gradle.kts` ne dépend plus de `:data`, aucun import `app.fuel.data` dans `network/` ; validité athleteId/clé déplacée dans `IntervalsClient` (mêmes regex, mêmes 5 assertions) ; `IntervalsSettings.kt` ne change que cet appel (justifié par CA6) ; requête refusée sans appel réseau | `IntervalsClientTest` | OK |
| Q-083-9 | Masquage de la clé : `IntervalsCredentials.toString()` toujours testé (`SecretStoreTest`) ; l'assertion retirée de `IntervalsClientQaTest` portait sur un objet construit par le test lui-même, pas sur le client (rien de perdu ; `result.toString()` sans la clé reste testé) | `SecretStoreTest`, `IntervalsClientQaTest` | OK |
| Q-083-10 | CA7 : Room stocke le **nom** (colonne `session.sport` lue en SQL brut) pour les 3 sports, relu identique, filtre de l'historique par sport | `SportStorageQaTest` | OK |
| Q-083-11 | CA7 : export 017 : `"sport"` (séance, modèle) et `"mainSport"` par leur nom pour les 3 sports, aller-retour identique (le fichier de référence 017 ne contient que du vélo) | `SportStorageQaTest`, `FeedbackBackupQaTest` | OK |
| Q-083-12 | CA7 : `inputsJson` écrit avant le 083 (`"sport":"CYCLING/RUNNING/TRAIL"`) relu et réécrit à l'identique ; `calcDetailsJson` ne contient pas de sport (l'ancien `CYCLING_WITHOUT_POWER` n'a jamais été enregistré) | `SportCatalogQaTest`, lecture `CalcDetailsSnapshot` | OK |
| Q-083-13 | CA8 : garde-fou essayé sur le vrai code : `s == Sport.RUNNING` (app), `Sport.TRAIL != s` (network), `when` avec `else` (engine) ⇒ échec avec fichier et ligne ; code d'origine remis | `SportCatalogGuardTest` | OK |
| Q-083-14 | CA8 renforcé en QA : `equals(Sport.X)` dans les deux sens, liste ou table de sports hors catalogue (`setOf(Sport.X)` puis `in`, `mapOf(Sport.X to …)[sport] ?: …`, `… to Sport.X`), `import app.fuel.engine.Sport.X`, `when (val s = f(x))` à parenthèses imbriquées ; aucun faux positif sur le code actuel | `SportCatalogQaTest`, `SportCatalogGuardTest` | OK |
| Q-083-15 | Tests modifiés : 161 fichiers ; hors imports, seuls les cas de la fiche + `ResultScreenModelTest` (nom complet `app.fuel.engine.Sport.CYCLING`, mécanique) ; aucun `@Test` retiré, seules assertions retirées : les 5 déplacées, les 3 `EnduranceSport` renommées, `credentials.toString()` (Q-083-9) | `git diff` | OK |

### 87.1 Points tranchés
- Limites restantes du garde-fou (détection textuelle) : comparaison par le nom ou l'ordinal (`sport.name == "CYCLING"`), un `when` à sujet sur plus d'un niveau de parenthèses, une table dont les constantes sont construites ailleurs que dans un littéral (`Sport.valueOf`). Acceptables : le compilateur couvre les `when` exhaustifs, la relecture le reste.
- `SportUi.kt` (`app.fuel.ui`) référence `HeadlineVerb` de `feature/home` : dépendance du socle vers une fonctionnalité, sans gravité ; à ranger si `HeadlineVerb` bouge.
- `canFuelDuringEffort` déclaré mais lu par aucune règle (prévu pour 084/085) : conforme au CA1.
- ADR : avis QA en fiche (« Revue + QA »).

### 87.2 Non vérifié, à suivre (S25)
- Parcours de la fiche (« Comment tester ») sur téléphone : onboarding (3 tuiles), séance vélo avec FTP (IF, Pmoy + VI), course sans mode puissance, trail avec distance + D+, « bidon »/« flasque » dans l'échéancier, la frise et les rappels, titre « tu roules / tu cours », séances Intervals.icu (Ride, Run, TrailRun ; Swim « À compléter »), Réglages > Intervals.icu (`../x` ou clé courte refusés).
- Mise à jour réelle par-dessus une version installée (séances et profil existants relus).

Suite complète : `spotlessApply`, puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` verte (app 1973 tests, 0 échec, 150 ignorés = captures ; data 174, 1 ignoré déjà présent ; network 105 ; engine 478).
## 86. Séances à venir : un seul verrou pour le cache, ViewModel de l'accueil à part (093) — revue et QA

Revue + QA du 03/12/2026, tête `a721f56` de `feature/093-seances-a-venir-concurrence`. Aucun écran ni texte changé ; aucune donnée persistée touchée (cache mémoire seulement).

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-093-1 | CA1 : un seul `Mutex` ; semaine en cours, mois en cours, heures des demandes, génération et écritures de `state`/`months` sous lui ; verrou jamais tenu pendant `week()`/`range()` ; nettoyage de fin de requête en `NonCancellable` | lecture, `UpcomingWorkoutsRepositoryConcurrencyTest` | OK |
| Q-093-2 | 32 `refresh` simultanés ⇒ une requête ; mois simultanés ⇒ une requête par mois ; rafale de 400 opérations | `UpcomingWorkoutsRepositoryConcurrencyTest` (7 tests, vrais fils), lancé 20 fois (`--rerun`) | OK, 20/20 |
| Q-093-3 | `clear()` ne bloque jamais sur une requête qui n'a pas répondu (semaine et mois en vol) ; les annulations d'une ancienne génération ne réécrivent rien | `UpcomingWorkoutsRepositoryQaTest` (QA-093-01) | OK |
| Q-093-4 | BUG-028 sous le nouveau verrou : semaine annulée ⇒ plus de chargement, minute non consommée ; mois annulé ⇒ ni « en cours » ni « déjà demandé » | QA-093-02, QA-093-03 | OK |
| Q-093-5 | Déconnexion pendant une requête (semaine + mois) : la réponse tardive ne ramène aucune séance de l'ancien compte, aucune requête de plus sans clé | QA-093-04 | OK |
| Q-093-6 | 50 rafales de 200 opérations mêlées (dont `clear()`) **pendant** que les requêtes attendent le réseau : rien de bloqué « en cours », semaine et mois rechargeables ensuite | QA-093-05, lancé 5 fois | OK |
| Q-093-7 | Après `clear()`, la reconnexion dans la même minute recharge semaine et mois aussitôt | QA-093-06 | OK |
| Q-093-8 | CA3 : mêmes jours, autres mois (mois déjà en cache, sans émission du dépôt) ⇒ l'agenda suit aussitôt, sans requête de plus (avant 093 : agenda figé) | `HomeViewModel093QaTest` (QA-093-07) | OK |
| Q-093-9 | « Actualiser » recharge les mois de la dernière plage affichée, et eux seuls | QA-093-08 | OK |
| Q-093-10 | `clearCaches` devenu `suspend` : « Supprimer toutes mes données » (vrai `AppDataManagement`) vide le cache et rend la main pendant qu'une requête attend le réseau ; la réponse tardive ne remet rien | `DataWipe093QaTest` (QA-093-09), `DataManagementTest`, `DataSettingsQaTest` | OK |
| Q-093-11 | CA2 : dépôt dans `app.fuel.repository` (module `:app`), `docs/architecture.md` §4 v0.8 ; tests existants : imports seulement, aucune assertion changée ni test retiré | lecture du diff | OK |
| Q-093-12 | Comportement visible inchangé (accueil, calendrier, choix d'une séance Intervals.icu, calcul direct) | suites `feature/home`, `feature/session`, `OfflineJourneyTest` | OK |

### 86.1 Points tranchés ou à suivre
- Package `app.fuel.repository` : cohérent avec l'architecture (§4 distingue `app.fuel.data.repository` du module `:data`, persistant, et ce dépôt mémoire propre à l'appli). Le nom proche des deux packages est assumé et documenté.
- `PlannedWorkoutSource` reste dans `feature/session/IntervalsPick.kt` : le dépôt (hors écran) dépend donc encore d'un package d'écran. Acceptable pour 093 ; à ajouter explicitement au 094 (le test d'architecture prévu, « feature n'importe pas feature », ne verrait pas `repository → feature`).
- Trois changements d'effets de bord (réponse après déconnexion ignorée ; reconnexion pendant une requête ⇒ rechargement immédiat ; mêmes jours autres mois ⇒ agenda à jour) : conformes à l'esprit du ticket, aucun effet visible négatif ; au pire une requête de plus à la reconnexion.
- Fenêtre résiduelle (déjà présente avant) : `refresh` lit `connected` hors verrou ; une déconnexion juste entre ce test et la prise du verrou lance une requête sans clé, qui échoue côté source. Sans conséquence.
- Clé refusée sur un mois pendant qu'une semaine est en vol : la semaine peut réécrire sa liste (comportement d'avant, hors périmètre).

### 86.2 Non vérifié, à suivre (S25)
- Accueil : liste, calendrier, changement de mois, tirer pour rafraîchir ; « Choisir une séance Intervals.icu ».
- Déconnexion puis reconnexion Intervals.icu pendant un chargement (réseau lent) ; « Supprimer toutes mes données » avec Intervals.icu connecté.

Suite complète : `spotlessApply`, puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` verte (app 1977 tests, 0 échec, 150 ignorés = captures ; data 172 ; network 99 ; engine 472).
## 88. Tests : attente commune, horloges fixes, garde-fou (090) et test de performance de la proposition en CI (BUG-176) — revue et QA

Revue + QA du 03/12/2026, tête `4c01541` de `feature/090-tests-stables`. Aucun code de production modifié (vérifié : le diff ne touche que `*/src/test`, `docs/`).

| # | Cas | Test / méthode | Résultat |
|---|---|---|---|
| Q-090-1 | Aucun test retiré : `@Test` 2 705 → 2 708 (+3 du garde-fou) ; assertions 10 902 → 10 914 ; seules 6 lignes d'assertion supprimées, toutes remplacées à l'identique ou par plus strict | décompte `git grep` sur `origin/develop` et la branche | OK |
| Q-090-2 | `Thread.sleep(100)` + assertion devenus `assertHoldsFor` (`CalculatingQaTest` ×2, `HomePlanViewModelQaTest` 200 ms) : même fenêtre, condition vérifiée à chaque milliseconde **et** fil principal de Robolectric avancé entre deux essais (avant : vérifiée une fois à la fin, fil bloqué) ⇒ plus strict | lecture | OK |
| Q-090-3 | `ProductDuplicateNavigationTest` : 10 images + 50 ms devenus « une seule copie » vérifiée image par image pendant 50 ms (plus d'images avancées qu'avant) | lecture | OK |
| Q-090-4 | Boucles `repeat(200)` silencieuses (`IntervalsPick*`, `NewSessionViewModelTest`) et `awaitOnMainLooper` sans délai (boucle infinie possible) : échouent maintenant avec un message après 10 s | lecture | OK |
| Q-090-5 | Échantillon de 30 fichiers relus (fueling, history, home, products, session, settings, ui) : seules l'attente et la source de l'horloge changent ; intentions et valeurs attendues conservées | lecture du diff | OK |
| Q-090-6 | `Waits.kt` : pas de 1 ms (`LockSupport.parkNanos`), délai unique 10 s, message nommé ; `between` par défaut n'avance le fil principal que si le test est dessus ; `assertHoldsFor` vérifie avant de sortir. Pas de charge CPU notable (suite `:app` en 58 s de mur) | lecture, mesures | OK |
| Q-090-7 | `useClock` / `replaceLazy` : conteneur recréé à chaque test (Robolectric recrée l'`Application`), donc aucune fuite d'horloge entre tests ; appelés avant le premier écran | lecture de `FuelApplication`, des 10 appels | OK |
| Q-090-8 | Garde-fou : `Thread.sleep(1)`, `System.currentTimeMillis()`, `LocalDate.now()` ajoutés temporairement dans `FeedbackJScreenTest` ⇒ échec avec fichier et ligne | mutation temporaire | OK |
| Q-090-9 | Garde-fou, trous trouvés : `runBlocking { delay(200) }` puis assertion (3 tests : `ScheduleQaTest`, `LiveSessionViewModelTest`, `ProductStockReminderQaTest`), `TimeUnit.X.sleep`, copie locale en fonction d'extension (`fun ComposeTestRule.waitForText(`) passaient. **Corrigé en QA** : les 3 tests passent à `assertHoldsFor` (vérifié par mutation : « un seul produit : condition fausse avant 200 ms ») ; deux règles ajoutées au garde-fou (exemples fautifs 9 → 13, `Waits.kt` seul fichier autorisé à définir les attentes) | `TestClockGuardTest` | OK après correction |
| Q-090-10 | Exception `noonToday()` : justifiée tant que `HistoryViewModel`, `NewSessionViewModel`, `IntervalsPick`, `IntervalsSettings`, `ReminderScheduler`, `ReplanViewModel`, `SessionReplanner` lisent l'horloge système ; limitée au seul fichier `TestClocks.kt` (vérifié par l'exemple du test) | lecture, `TestClockGuardTest` | OK |
| Q-090-11 | Stabilité : `:app:testDebugUnitTest --rerun` 4 fois (dont une après midi ; 1 964 tests, 0 échec, 150 ignorés) ; `FeedbackJScreenTest` 10 fois (8/8 à chaque fois) | Gradle | OK |
| Q-176-1 | Local (`CI` absente) : rapport 0,44 à 0,47 (≈ 14 ms contre ≈ 31 ms) sur 3 passages ; seuil absolu ramené à 1 ms par mutation ⇒ échec en local, succès avec `CI=true` (le seuil absolu est bien vérifié hors CI seulement) | mutation temporaire | OK |
| Q-176-2 | `CI=true` : sortie « CI : seuil absolu non vérifié » ; rapport toujours contrôlé (rapport max ramené à 0,2 par mutation ⇒ échec avec `CI=true`) ; la variable passe bien du client Gradle au JVM de test | mutation temporaire | OK |
| Q-176-3 | Sous charge (8 boucles CPU en parallèle), `CI=true`, 4 passages : médianes 15 à 16,5 ms contre 34 à 35 ms, rapport 0,44 à 0,47 : stable | Gradle | OK |

### 88.1 Points tranchés
- Rapport ≤ 1,0 : marge d'environ 2,2 ; détecte une régression d'algorithme (plan recalculé en boucle), pas un ralentissement de 30 à 50 %. Choix raisonnable pour une CI partagée ; le seuil absolu de 100 ms reste vérifié en local.
- Les autres mesures de durée (`GaugeRecalculationPerformanceTest`, `PlanComposerTest`, `PlanComposerQaTest`, `IntakeSchedulerQaTest`, `FuelingRecalculationPerformanceTest`) gardent un seuil absolu : risque CI identique, à traiter de la même façon au premier échec (écrit dans BUG-176).
- Imports devenus inutiles après le retrait des attentes locales (`delay`, `withTimeout`, `ShadowLooper`, `onAllNodesWithText`…) : retirés en QA dans les fichiers non partagés avec 083 / 093 ; laissés dans `UpcomingQaTest`, `UpcomingWorkoutsTest`, `HomeAgendaQaTest`, `HomeMonthLoadingTest`, `HomePlanViewModelQaTest` et `feature/session/` pour ne pas ajouter de conflits.
- Heuristique du garde-fou : `X.now(arg)` passe si l'argument contient « clock » (un `ZoneId` nommé `clockZone` passerait) ; `Date()`, `Calendar.getInstance()` non détectés. Aucun cas présent dans les sources ; acceptable.

### 88.2 Non vérifié, à suivre
- Parcours `MainScaffold` à heure fixe « midi du jour » alors que l'historique, la nouvelle séance et les rappels lisent l'heure réelle : selon l'heure du passage, une séance « à midi + 1 h » est passée ou future pour ces écrans. Essayé autour de midi : les 10 classes `MainScaffold` (+ `HistoryQaTest`, `ReminderSchedulerTest`) relancées 19 fois entre 11 h 55 et 12 h 02 (séance « midi + 1 min » d'abord future puis passée pour l'heure réelle), puis suite `:app` complète à 12 h 02 : tout vert. Non essayé après 13 h (séances « midi + 1 h » passées) ni vers minuit (impossible de déplacer l'horloge système). Le ticket séparé proposé par le développeur (horloge d'`AppContainer` pour ces composants) supprimerait ce reste.
- Rien à vérifier sur le téléphone (tests seulement).

Suite complète : `spotlessApply`, puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug --rerun` verte (app 1 964 tests, 0 échec, 150 ignorés = captures ; data 172 ; network 99 ; engine 472).

## 90. Découpage du ViewModel « Nouvelle séance » (091) — revue et QA

Refactorisation sans changement visible : `SessionWeatherController`, `IntervalsListController`, cas d'usage `SaveSessionCalculation`, état déplacé dans `NewSessionUiState.kt`, dépendances obligatoires. Nouveau test QA : `NewSessionSplitQaTest` (3 tests).

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-091-1 | Météo : code de `fetch` / `startFetch` / `refreshOutdated` / `needsRefresh` / `applyForecast` comparé ligne à ligne à l'ancien ViewModel (07a76f6) : seuls les gardes `provider == null` / `location == null` disparaissent ; prévision appliquée avec le formulaire dans la même mise à jour (BUG-020), pas de relance sur le résultat (BUG-046), une tentative par fenêtre (BUG-045), calcul qui attend la météo (BUG-054, BUG-044) | lecture du diff, `SessionWeatherControllerTest` (10), `WeatherFetch*`, `WeatherWindow*`, `CalculatingQaTest` | OK |
| Q-091-2 | Saisie faite pendant le chargement de la prévision : elle l'emporte, via l'état partagé ViewModel + contrôleur (BUG-020) | `NewSessionSplitQaTest` | OK |
| Q-091-3 | Enregistrement : création, mise à jour sans doublon, départ seul déplacé (horaires gardés), besoins changés avec horaires (confirmation, puis effacement), supprimée entre-temps (recréée / signalée en modification), démarrée entre-temps (lecture seule). Traduction `Outcome` → état identique à l'ancien code dans les 6 chemins, `persist()` toujours appelé | lecture, `SaveSessionCalculationTest` (8), `NewSessionViewModelTest`, `SessionEdit*` | OK |
| Q-091-4 | Liste Intervals.icu : proposée en « Nouvelle séance » si connecté ; en « Modifier la séance », jamais proposée ni chargée même avec un compte connecté (l'appli ne passait pas la source à cette route avant 091). Vérifié par mutation (contrôleur créé aussi en modification ⇒ le test échoue) | `NewSessionSplitQaTest`, `IntervalsListControllerTest` (5), `IntervalsPick*` | OK |
| Q-091-5 | Test retiré « without providers the weather button is not offered » : cas impossible dans l'appli (les deux routes passent fournisseur et position) et rendu impossible par CA3. Remplacé : bouton toujours proposé, attribution présente, et sans permission aucun appel au fournisseur (message « permission refusée ») | `NewSessionSplitQaTest` | OK |
| Q-091-6 | 28 fichiers de test : seul l'appel au constructeur change ; les 3 aides qui passaient `null` passent `UnusedWeatherProvider` / `NoLocationPermission` (sans permission ⇒ même comportement). Doubles par défaut : `SessionPrecalculator` vide ⇒ `get` rend `null` comme l'ancien `null` ; `DisconnectedIntervals` ⇒ `available = false`, valeur par défaut d'`IntervalsUi` | lecture | OK |
| Q-091-7 | `FuelApp.kt` : 2 lignes (route de modification : `upcomingWorkouts`, `precalculator`, instances paresseuses du conteneur, non utilisées en modification) | lecture du diff | OK |
| Q-091-8 | Ordre d'initialisation : contrôleurs créés avant `init` (la collecte du profil peut ouvrir la séance de l'accueil et appeler la météo pendant l'initialisation) | lecture | OK |
| Q-091-9 | Suite complète | Gradle | OK sauf `OfflineJourneyTest` (connu, dépend de l'heure réelle après 13 h, échoue aussi sur develop) |

### 90.1 Points tranchés
- État partagé (`MutableStateFlow<NewSessionUiState>`) entre ViewModel et contrôleurs : acceptable. Toutes les écritures passent par `update` (comparer-échanger, aucune mise à jour perdue) et tournent sur le fil principal (`viewModelScope`), comme avant. Un état par contrôleur obligerait à combiner des flux et casserait l'atomicité formulaire + météo (BUG-020) ou résultat + déblocage (BUG-054). Contrepartie : un contrôleur peut écrire n'importe quel champ ; la KDoc limite chacun à ses champs (`weather`, `form` à l'application d'une prévision ; `intervals`). À garder ainsi.
- `weatherAvailable` gardé dans l'état (toujours `true` depuis le ViewModel) : acceptable dans le périmètre ; le retirer toucherait l'écran et 3 tests d'écran. Candidat à un petit nettoyage plus tard.

### 90.2 Non vérifié
- Téléphone : contrôle rapide de la fiche (météo, relance après changement d'heure, Calculer, Enregistrer, confirmation des horaires, liste Intervals.icu, séance de l'accueil, Modifier puis Supprimer).
## 89. Vélo sans FTP importé d'Intervals.icu : seuils IF → niveau propres au vélo, D1 course close (098) — revue et QA

Revue + QA du 03/12/2026, tête `331b1f7` de `feature/098-seuils-velo-sans-ftp` (comparée à `origin/docs/decisions-vague3`). Source métier : proposition du PO et décisions du porteur du 03/12/2026 (fiche 098). Moteur v7 (inchangé).

| # | Cas | Test | Résultat |
|---|---|---|---|
| Q-098-1 | CA1 : vélo, bornes 0,59 → Très facile ; 0,60 / 0,74 → Facile ; 0,75 / 0,84 → Tempo ; 0,85 / 0,94 → Seuil ; 0,95 / 1,05 → Course | `PowerLevelThresholdsTest` (Dev) | OK |
| Q-098-2 | CA1 : bornes atteintes par les trois lectures de l'IF : fraction (`0.75`, `0.6`), pourcentage (85 ; 94,99 ; 95), déduit de la charge en 1 h (TSS 36 ⇒ 0,60 Facile ; 56,25 ⇒ 0,75 Tempo ; 90,25 ⇒ 0,95 Course) ; tous les types vélo (`Ride`, `GravelRide`, `MountainBikeRide`, `TrackRide`, `EBikeRide`) | `CyclingWithoutFtpLevelQaTest` (boundary) | OK (QA ajouté) |
| Q-098-3 | CA2 : course, trail, `VirtualRun` et type inconnu (`Swim`) gardent < 0,65 / 0,80 / 0,90 / 1,00 (course 0,76 → Facile, 0,85 → Tempo ; trail 0,76 → Facile ; 0,64 → Très facile) | `PowerLevelThresholdsTest`, `IntervalsClientTest`, `CyclingWithoutFtpLevelQaTest` | OK |
| Q-098-4 | CA3 : cas du porteur, vélo sans FTP, 60 min, IF 0,76 ⇒ « Tempo », indice 5, 20 g/h, aide « FTP nécessaire » due, `PERCEIVED_EFFORT_ESTIMATE` ; avec FTP 210 W ⇒ mode IF, 28 g/h | `CyclingWithoutFtpLevelTest` (Dev) | OK |
| Q-098-5 | CA3 / CA4 : tableau d'effet du PO recalculé de bout en bout (IF 0,60 / 0,70 / 0,76 / 0,85 / 0,95 × 1 h / 2 h / 3 h, avec FTP 210 W et sans FTP) : 30 cases conformes (sans FTP à l'identique, avec FTP à ± 0,5 g/h, niveaux pré-remplis conformes) | `CyclingWithoutFtpLevelQaTest` (PO effect table) | OK (QA ajouté) |
| Q-098-6 | CA4 : affirmation de `SOURCES.md` « sans FTP ne dépasse jamais avec FTP de plus de 2 g/h ; ≤ 80 g/h », grille IF 0,50 à 1,10 × 1 h à 6 h : vraie jusqu'à 3 h (valeurs affichées ; écart brut maximal 2,475 à IF 0,60, 3 h) ; **fausse au-delà de 3 h** (IF 0,60–0,62 depuis 098 : jusqu'à +6,1 g/h à 6 h ; IF 0,50–0,54 déjà avant), toujours ≤ 60 g/h | `CyclingWithoutFtpLevelQaTest` (up to 3 h, beyond 3 h) | **BUG-177** (mineur, documentation) |
| Q-098-7 | CA5 : `ENGINE_VERSION` = 7 ; seuils dans `:network`, aucune valeur d'`EngineParameters` modifiée (diff relu) ; séance enregistrée en « Facile » avant le 098 rouverte : niveau et 15 g/h conservés | `CyclingWithoutFtpLevelTest` (Dev), lecture du diff | OK |
| Q-098-8 | CA6 : vélo sans FTP, IF 0,76, 2 h, 25 °C ⇒ indice 5, facteur de sudation 1,00, eau ≤ 0,8 × perte | `CyclingWithoutFtpLevelTest` (Dev) | OK |
| Q-098-9 | Garde-fou : seuils vélo = milieux des points ≤ 1,00 de `HydrationParameters.DEFAULT_INDEX_BY_IF` (ajout ou retrait d'un point ⇒ tailles différentes ⇒ échec ; point déplacé ⇒ échec) | `PowerLevelThresholdsTest` | OK, pertinent |
| Q-098-10 | ADR 010 : choix des seuils par `Sport.supportsPower`, aucune comparaison `== Sport.CYCLING` ajoutée en code de production (`levelOf(…, sport)`, sport `null` ⇒ seuils de la course) | lecture, garde-fou existant | OK |
| Q-098-11 | CA7 : mentions « D1 course en attente » corrigées (`SOURCES.md`, fiche 004, `tests.md` §3, KDoc `PerceivedEffortParameters` et `EngineInfo.kt`, ADR 004, étude du 02/12) : texte seulement, aucune valeur, aucun code exécutable | lecture du diff | OK (remarques 89.1) |
| Q-098-12 | CA8 (recette PO) : formulaire en « Tempo » (modifiable), bandeau « FTP nécessaire pour l'IF Intervals — ou choisis un niveau d'intensité. » inchangé et cohérent, détail du calcul avec « Sans capteur de puissance, la cible est une estimation… » | `CyclingWithoutFtpLevelTest`, lecture des textes | OK |

### 89.1 Remarques
- Mentions « D1 … en attente » restées hors de la liste du PO (même retard de documentation, hors 098) : `docs/tests.md` § 2 en-tête (« tables par défaut (D1 en attente) », vélo validé le 25/11), § 5 (« D1 hydratation/sodium en attente »), KDoc de `HydrationParameters` (« D1 hydratation/sodium, en attente », validée le 28/11), fiche 018 (niveau équivalent « Hypothèse à valider avec D1 », historique). À aligner dans un ménage de documentation.
- Hypothèse du dev « sport inconnu ⇒ seuils de la course » : si l'utilisateur choisit ensuite « Vélo » dans le formulaire, le niveau pré-rempli reste celui des seuils de la course (IF 0,76 ⇒ Facile). Cas rare (type Intervals.icu non reconnu), niveau modifiable : acceptable.
- Le vélo avec FTP au profil n'utilise pas le niveau (mode IF) : vérifié (CA3 avec FTP, tableau Q-098-5).
- `OfflineJourneyTest` (`full journey works offline…`, attente de `weather_error_network`, ligne 209) échoue dans la suite complète, comme sur la base sans le 098 (instabilité déjà confiée à un autre développeur) : sans lien avec les seuils.

### 89.2 À vérifier sur le téléphone
Profil sans FTP, Intervals.icu connecté, séance vélo à IF ≈ 0,76 : formulaire en « Tempo », 20 g/h pour 1 h, bandeau « FTP nécessaire » ; séance de course au même IF : « Facile » ; une séance enregistrée avant la mise à jour rouverte à l'identique.

Suite complète : `spotlessApply`, puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug --continue` : tout vert sauf `OfflineJourneyTest` (connu, voir 89.1) ; app 2 001 tests, 1 échec, 150 ignorés = captures ; data 174 ; network 109 ; engine 478.
## 91. Séparateur des milliers U+00A0 posé par le formateur commun (BUG-101) — revue et QA
Revue + QA du 03/12/2026, tête `d451c3c` de `fix/BUG-101-separateur-milliers` (base `origin/docs/decisions-vague3`). Tests : `feature/session/ThousandsSeparatorTest`, `ThousandsSeparatorQaTest` (QA), `feature/home/HomeThousandsSeparatorTest`, `ResultScreenTest` « BUG-101 CA4 », `ui/components/NumberFieldNoGroupingTest`.

| # | Cas | Test / méthode | Résultat |
|---|---|---|---|
| Q91-CA1 | `number(1500.0)` = « 1 500 », `12345.0` = « 12 345 », `(1234.5, 1)` = « 1 234,5 », `999.0` = « 999 », `-1500.0` = « -1 500 » (U+00A0) | `ThousandsSeparatorTest` | OK |
| Q91-CA2 | Aucun U+202F, U+2009, U+2007 de 0 à 1 000 000 (deux formateurs, cibles et distances Intervals.icu) | `ThousandsSeparatorTest` | OK |
| Q91-CA3 | Cible Intervals.icu de 1 200 W = « 1 200 W » | `ThousandsSeparatorTest` | OK |
| Q91-CA4 | Accueil : « 1 500 mL » (500 mL × 3) en U+00A0 dans le héros et la ligne du jour ; résultat : total d'eau ≥ 1 000 groupé | `HomeThousandsSeparatorTest`, `ResultScreenTest` | OK |
| Q91-CA5 | Un seul `NumberFormat` dans `app/src/main` (`SessionFormat.number`), aucun `"%,d"` ; `IntervalsStepFormat` délègue ; exception `ProductListValues.format` (voir Q91-04) | recherche `git grep` | OK |
| Q91-CA6 | Champ : « 1500 » tapé reste « 1500 » ; `ProductForm.formatNumber` (valeur remise dans un champ) jamais groupé | `NumberFieldNoGroupingTest`, Q91-05 | OK |
| Q91-CA7 | Heures, durées, dates : code non modifié (`SessionFormat.duration`, `IntervalsStepFormat.duration`, `ReminderPlan`, formats de date) ; tests existants verts | lecture du diff, suite | OK |
| Q91-CA8 | Captures Robolectric (360 dp, clair/sombre, 100/200 %) : blanc visible entre « 1 » et « 500 » ; séance en cours « 7 700 / 3 000 mg » | captures du développeur et de la QA | OK en rendu natif ; **S25 non vérifié** |
| Q91-01 | Formateur commun : sur environ 25 000 valeurs (entiers, demis, 0,05, 0,125, 1/3, négatifs) et 0 à 2 décimales, seul le caractère de groupage change par rapport à l'ancienne implémentation CLDR (arrondi `HALF_UP` identique) | `ThousandsSeparatorQaTest` | OK |
| Q91-02 | `IntervalsStepFormat` garde `HALF_EVEN` (2,5 → Z2, 3,5 → Z4, 0,25 W → 0,2 W) : texte identique à l'ancien au séparateur près | `ThousandsSeparatorQaTest` | OK |
| Q91-03 | Séance en cours et notifications : mêmes chiffres que l'ancien `roundToLong()` pour toute valeur positive | `ThousandsSeparatorQaTest` | OK |
| Q91-04 | `ProductListValues.format` = `SessionFormat.number(x, 2)` pour toute valeur à 2 décimales de 0 à 10 000 (valeurs enregistrées d'un produit) | `ThousandsSeparatorQaTest` | OK |
| Q91-06 | Résumé d'un produit (composition du ravito, liste « ajouter un produit ») : « 1 500 mL », « 1 200 mg de sodium » groupés. **Corrigé en QA** : passaient par `ProductForm.formatNumber` (« 1500 mL ») ; idem aperçu « par contenant » et erreur « tu peux en ajouter N au plus » du stock | `ThousandsSeparatorQaTest` | OK après correction |
| Q91-07 | Résultat à 200 % sur 360 dp : aucune fin de ligne dans un nombre, après « / » ni dans un mot (lecture des vraies coupures de ligne, rendu natif) — échouait sur « Sodium — 382 mg/ » + « h » (BUG-181, corrigé en QA) | `ThousandsSeparatorQaTest` | OK après correction |
| Q91-08 | Séance en cours à 200 % (cumuls 7 700 / 3 000 mg, prise de 1 025 g, 1 150 mL, 1 100 mg) : aucun nombre coupé | `ThousandsSeparatorQaTest` | OK |
| Q91-09 | Accueil à 200 % (« 1 500 mL ») : aucun nombre coupé | `ThousandsSeparatorQaTest` | OK |
| Q91-10 | `NutrientKit.unbreakableUnit` : gluon U+2060 après « / » seulement | `ThousandsSeparatorQaTest` | OK |

### 91.1 Audit des nombres affichés sans formateur
- Corrigés par le développeur : séance en cours (débits, cumuls), prochaine prise, notifications, gorgées ; textes en dur (5 000 mg, 3 000 mL, 10 000, 1 200 mL/h, 1 500 mg/h) en ` `.
- Corrigé en QA : `productSummary` (composition du ravito, choix d'un produit), aperçu par contenant, erreur d'ajout au stock (`ProductsScreens.kt`, `ProductListValues.format` à la place de `ProductForm.formatNumber` : même arrondi, groupage en plus).
- Restés en `%d` (acceptés) : compteurs (séances, prises, produits importés), numéros (bidon, version du moteur, zones), FTP (≤ 600 W au moteur) et g/h d'Intervals.icu (< 1 000). Un historique de plus de 1 000 séances s'écrirait « 1000 séances » : hors de portée réaliste.
- Export JSON : données brutes, non concernées. Ressources : plus aucun millier en dur hors commentaires.
- Signe moins fixé à « - » (U+002D) : identique à la JVM ; sur l'appareil, une température négative (« -5 °C ») est à regarder (le CLDR d'Android pourrait avoir donné « − » avant).

### 91.2 Points tranchés
- `ProductListValues.format` garde son propre groupage (exception justifiée) : il prolonge `ProductForm.formatNumber`, le format exact du champ d'édition (ce que tu as tapé se relit à l'identique) ; arrondi décimal (`BigDecimal.valueOf`) contre arrondi binaire de `DecimalFormat` : identiques pour toute valeur enregistrée (2 décimales, Q91-04), différents seulement sur des cas limites (1,005) qui n'existent pas en base. Même séparateur U+00A0. Le faire déléguer n'apporterait rien et pourrait changer un arrondi limite.
- « 7 700 / » puis « 3 000 mg » à 200 % sur la séance en cours : coupure à l'espace autour de « / », nombres entiers — accepté.

### 91.3 Non vérifié, à suivre
- S25 (CA8) : accueil « 1 500 mL », résultat « 1 800 mL au total » et « 382 mg/h » entier à 200 %, séance en cours sodium > 1 000 mg, clair et sombre ; saisir « 1500 » dans le volume d'un produit ; une température négative.
- BUG-182 (ouvert) : 77 ressources séparent le nombre de son unité par une espace sécable (« 50 » | « % d'humidité » vu sur le résultat à 200 %).
- `OfflineJourneyTest` échoue l'après-midi (attente de `weather_error_network`, ligne 209), sans rapport avec ce ticket : confié à un autre développeur.

Suite : `spotlessApply`, puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : app 2 012 tests, 1 échec (`OfflineJourneyTest`, connu), 153 ignorés ; data 174 ; engine 478 ; network 105 ; lint sans nouvel avertissement ; APK construit.
## 92. Navigation découpée par fonctionnalité et routes typées (092) — revue et QA

Revue + QA du 03/12/2026, tête `29f5023` de `feature/092-decouper-la-navigation`. Tests ajoutés : `app/src/test/kotlin/app/fuel/ui/navigation/Navigation092QaTest.kt` (4, dont 1 `@Ignore` pour BUG-184).

| # | Cas | Test / méthode | Résultat |
|---|---|---|---|
| Q-092-1 | CA1 : un `NavGraphBuilder.xxxGraph()` par fonctionnalité (`home`, `session`, `fueling`, `live`, `history`, `products`, `settings`) ; `FuelApp.kt` 160 lignes (coque : `FuelApp`, `FuelRoot`, `MainScaffold`) | lecture | OK |
| Q-092-2 | Aucun changement visible : chaque `composable` comparé à l'ancien `MainScaffold` (mêmes écrans, ViewModels, arguments, `popUpTo`, `closeFlow`, `popIfCurrent`, toasts, retour à l'accueil BUG-155, `openTab`/BUG-055) ; seuls changent les routes et la lecture des arguments | diff ligne à ligne | OK |
| Q-092-3 | Parcours existants sur la vraie coque (onglets, piles par onglet, « + », fiche depuis l'historique et l'accueil, fermeture, éditeur de produit, séance en cours « prête ») : `NavigationShell*`, `TabStackQaTest`, `CloseFlow*`, `HomeRecordNavQaTest`, `ProductDuplicateNavigationTest`, `HomeStartFlowQaTest`, `LiveReadyQaTest`, `FuelAppTest` | suite `:app` | OK |
| Q-092-4 | CA2 : `@SerialName` = anciens chemins et noms d'arguments ; aucun `KEY_*` des ViewModels ne recoupe un nom d'argument (`template`, `sport`, `duration`, `intervals`, `day`, `id`, `from`, `type`, `date`, `eventId`, `sessionId`) ; les ViewModels ne lisent aucun argument dans leur `SavedStateHandle` | `grep` des `KEY_*` | OK |
| Q-092-5 | 4 chemins changés (`home/session/done/{id}`, `home/session/edit/{id}`, `…/feedback/{id}`) : aucun lien profond (manifeste : seul filtre `MAIN`/`LAUNCHER` ; `PendingIntent` des notifications et des alarmes : `MainActivity` sans donnée ni route) | lecture du manifeste, `ReminderNotifications`, `ReminderScheduler` | OK |
| Q-092-6 | Mort du processus : pile de 17 écrans en routes typées (facultatifs nuls, `Sport`, `ProductType`, id « evt/12 34?&é#%+ ») sauvegardée par `NavController.saveState()`, passée par un `Parcel`, restaurée dans un nouveau contrôleur : mêmes routes, état des `SavedStateHandle` conservé, retour système sur l'écran d'avant | `Navigation092QaTest` « process death » | OK |
| Q-092-7 | CA3 : plus de `NavController` ni de `Context` capturé par le traitement de fond (`StartSessionViewModel` ne garde que `appScope` et la fonction de démarrage ; le canal n'est lu que par la coque) ; ADR 007 : `startOrNull`, `CoroutineName("start-session")` inchangés | lecture | OK |
| Q-092-8 | CA3, coque minimale du développeur (sans `Scaffold`) : recréation pendant le démarrage, issue arrivée sans coque, autre séance en cours, événement consommé une fois | `StartSessionRecreationTest` | OK |
| Q-092-9 | CA3 sur la **vraie** coque (`MainScaffold`, démarrage réel) : activité recréée pendant le démarrage ⇒ **plantage** `IllegalStateException: You must call setGraph() before calling getGraph()` (événement lu avant que le `NavHost`, composé dans le `Scaffold`, ait son graphe). Essai en QA : `StartSessionEvents` déplacé après le `NavHost` ⇒ vert (modification retirée) | `Navigation092QaTest` « real shell - activity recreated… » (`@Ignore`) | **KO — BUG-184** |
| Q-092-10 | Démarrage impossible sur la vraie coque : message « live_start_failed » une seule fois, pas rejoué après une recréation, pas de navigation | `Navigation092QaTest` « a start that fails… » | OK |
| Q-092-11 | CA4 : une seule fabrique `appViewModelFactory` ; `MainActivity` (`by viewModels`, créé avant `setContent`) et la valeur par défaut de `FuelApp` donnent la même instance | `Navigation092QaTest` « CA4 » | OK |
| Q-092-12 | Tests modifiés : `CloseFlowPathsTest` appelle le vrai `openTab` (mieux que sa copie), `StartSessionFailureTest` adapté à la nouvelle API, aucune assertion retirée | diff | OK |

### 92.1 Points tranchés
- Graphes dans `ui/navigation` plutôt que dans `feature/` : d'accord. La navigation entre fonctionnalités (routes des autres onglets, `closeFlow`, démarrage) reste dans la coque, les écrans de `feature/` ne connaissent aucune route ; les mettre dans `feature/` créerait des dépendances croisées entre fonctionnalités. `docs/architecture.md` §4 complété (ligne `ui/navigation/`).
- Facultatifs à `null` au lieu de -1 / `Long.MIN_VALUE` : sans effet hors navigation (aucune clé persistée ne les contient).
- `TopLevelDestination.titleRes` non lu (déjà le cas avant) : laissé.

### 92.2 Non vérifié, à suivre
- Sur le téléphone (après correction de BUG-184) : tourner le téléphone pendant « Démarrer la séance » des horaires ; parcours complets (4 onglets, « + », séance → ravito → horaires → démarrage, fin et ressenti, fiche depuis l'historique et depuis une vignette Intervals.icu terminée, croix « Fermer », éditeur de produit, réglages) ; notification de rappel qui rouvre l'appli ; mort du processus réelle (« Ne pas conserver les activités » ou `adb shell am kill` en arrière-plan) sur un formulaire de nouvelle séance et sur l'éditeur de produit.
- Perte d'un événement reçu du canal puis annulé avant traitement (fenêtre très courte) : non reproduite, notée dans BUG-184.
- `OfflineJourneyTest` : échoue l'après-midi (dépend de l'heure), présent aussi sur `origin/develop`, confié à un autre développeur ; hors périmètre.
## 93. Tests instables de la suite complète (BUG-126, BUG-175, BUG-183) — revue et QA
Revue + QA du 03/12/2026, commit `eee464f` (branche locale `fix/BUG-126-175-tests-instables`, sur `develop` 07a76f6). Diff limité à `app/src/test` et `docs/tickets` : aucun code de production modifié.

| # | Cas | Test / méthode | Résultat |
|---|---|---|---|
| Q-183-1 | Cause de BUG-183 reproduite **naturellement** : JVM de test en `Africa/Casablanca`, 14 h 2x locale ; `OfflineJourneyTest` de `develop` rouge ligne 209 (`ComposeTimeoutException`, message météo réseau absent), 2 fois sur 2 | Gradle, worktree `develop` | Reproduit |
| Q-183-2 | Même échec simulé l'après-midi par le fuseau (`JAVA_TOOL_OPTIONS=-Duser.timezone=Asia/Tokyo`, 22 h locale) sur `develop` | Gradle | Reproduit |
| Q-183-3 | Branche : `OfflineJourneyTest` vert à 14 h 2x locale et dans 5 fuseaux (Tokyo 22 h, Paris 14 h, Los Angeles 5 h, Kiritimati 2 h le lendemain, Pago Pago 2 h) : le départ et la couverture météo lisent la même horloge, l'heure réelle n'intervient plus | Gradle | OK |
| Q-183-4 | Seul `OpenMeteoClient` des tests de l'appli construit sans horloge : c'était celui-ci (recherche `OpenMeteoClient(`) ; `UpcomingWorkoutsRepository` sans horloge ailleurs : heure utilisée seulement pour l'espacement des requêtes | lecture | OK |
| Q-126-1 | `NavigationShellQaTest` (QA-NS04) : attente de `history_j_empty`, affiché seulement quand `!loading` et liste vide sans filtre (lecture de `HistoryScreens`) ; l'attente après l'appui (QA 066) est gardée ; aucune assertion retirée | lecture | OK |
| Q-126-2 | `FuelAppTest` : attente de `products_empty_own`, affiché seulement après `state.loaded` ; le choix du type lit `state.builtIn` du même état : les modèles sont donc là avant le « + » | lecture de `ProductsScreens` | OK |
| Q-126-3 | Test du développeur « a period chosen before the history has loaded is kept » : vert, mais **peu sensible**. Sonde temporaire : au moment du choix, le collecteur ne s'est pas encore abonné (`seen` vide, 2 fois sur 2) ; avec `WhileSubscribed`, aucune requête n'est lancée et `loading = true` n'est que la valeur initiale. Mutation `flatMapLatest` → `flatMapMerge` (une réponse de « Tout » arrivée après le choix serait affichée) : **survit** 3 fois sur 3 | sonde et mutation temporaires | Faible (non bloquant) |
| Q-126-4 | **Ajouté en QA** : `HistoryFilterLoadingQaTest` « a period chosen while the first query is in flight is kept » ; lecture du profil retenue par une barrière, on attend que la requête « Tout » soit lancée, on choisit « 7 jours », puis on libère ; aucune liste chargée avec un autre filtre. Vert 3 fois sur 3 ; mutation `flatMapMerge` : **échoue** 3 fois sur 3. Conclusion de BUG-126 confirmée : l'appli ne perd pas le choix | `HistoryFilterLoadingQaTest` | OK |
| Q-175-1 | Clôture de BUG-175 (`FeedbackJScreenTest`) : non reproduit pendant cette QA (suite `:app` complète 3 fois à l'heure locale, 8/8 à chaque fois) ; délais de 5 s remplacés par 10 s au 090 ; aucune trace d'échec depuis | Gradle | OK, clôture acceptable |
| Q-GF-1 | Garde-fou `TestClockGuardTest` vert avec les 4 fichiers de test touchés et le test ajouté (aucune heure réelle, aucune attente locale) | `TestClockGuardTest` | OK |
| Q-GF-2 | Autres parcours à heure de l'après-midi (simulée par le fuseau) : `CloseFlowNavTest` rouge dès 15 h 41 locale, 5 classes `MainScaffold` rouges vers 17 h 30 à 22 h 30 ; aussi sur `develop`. Contredit le « Autres parcours vérifiés » de BUG-183 (relecture seulement) | Gradle | **BUG-186** |

### 93.1 Points tranchés
- Corrections justes : attentes d'un état chargé visible (texte affiché seulement après la réponse de la base), pas de délai ajouté ; aucun test affaibli (aucune assertion retirée, l'attente après l'appui de la QA 066 est gardée).
- Choix du type de produit avant le chargement des modèles : **ne pas changer l'écran maintenant.** Un humain ne peut pas ouvrir le choix avant la réponse de la base (quelques millisecondes) ; le seul effet possible serait un produit créé sans pré-remplissage du modèle (029, CA3), sans perte de donnée. Si l'on veut le traiter un jour, préférer une solution invisible (le « + » de la coque n'ouvre le choix qu'une fois `state.loaded`) à un indicateur de chargement.

### 93.2 Non vérifié, à suivre
- Après 14 h **heure réelle de Paris** : vérifié par le fuseau du JVM (heure locale de l'après-midi) et naturellement en `Africa/Casablanca` (14 h 2x), pas en Europe/Paris l'après-midi.
- BUG-186 (parcours `MainScaffold` en fin de journée) : à traiter avec le ticket 100.
- Rien à vérifier sur le téléphone (tests seulement).

Suite complète : `spotlessApply`, puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` (tests relancés avec `--rerun`) verte à 14 h 45 locale (app 1 994 tests dont le test ajouté, 0 échec, 150 ignorés ; data 174 ; network 105 ; engine 478).

## 94. Package domaine de l'appli et garde-fou des dépendances entre packages (094) — revue et QA

Refactorisation sans changement visible : services sans écran déplacés de `feature/*` vers `app.fuel.domain`, `PlannedWorkoutSource` vers `repository/`, `HeadlineVerb` vers `ui/`, garde-fou `PackageDependencyGuardTest`. Nouveaux tests QA : `PackageDependencyGuardQaTest` (7 tests, cas limites du garde-fou) et `domain/DomainStorageQaTest` (3 tests, JSON stocké).

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-094-1 | Déplacement seul : `git diff -M 930c4b0...707009b -- app/src/main` sans les lignes `package` / `import` : 11 renommages (R094 à R099) sans autre ligne changée ; les déclarations sorties d'un fichier (`SavedSessionRecord`, `EditUnavailable`, `needsInput`, `ftpNeeded`, `blocksAveragePowerWatts`, `toPrefill`, `SavedIntervalsSession`, `savedIntervalsSessions`, `ForecastWindowSummary`, `summary`, `hasSavedSchedule`, `PlannedWorkoutSource`, `HeadlineVerb`) réapparaissent à l'identique, KDoc comprise ; un seul commentaire KDoc mis à jour (lien vers `app.fuel.domain.savedIntervalsSessions`) | lecture du diff filtré | OK |
| Q-094-2 | Tests existants : imports seulement, aucune assertion changée ni test retiré | lecture du diff des 116 fichiers de test (filtré sans les imports : vide) | OK |
| Q-094-3 | JSON stocké : aucune classe déplacée (ni ses champs, récursivement) n'est polymorphe ou contextuelle, donc le nom du package (seul élément changé : `serialName` passe de `app.fuel.feature.session.*` à `app.fuel.domain.*`) n'entre pas dans le JSON ; `SavedSessionRecord` + `SessionRequest` écrits avant le 094 relus et réécrits au caractère près ; `inputsJson`, `calcDetailsJson`, `SessionForm`, plan (`PlanItem`) en aller-retour, sans `app.fuel` dans le texte. Export 017 : `DataBackup` (`:data`) copie les colonnes texte, sans classe de `:app` ; routes typées du 092 : aucune classe déplacée en argument | `DomainStorageQaTest` (3), `SportCatalogQaTest`, `SweatProfileCompatibilityTest`, `TrainedGutTest`, `BlocksAveragePowerQaTest` (JSON anciens), lecture | OK |
| Q-094-4 | Garde-fou par mutation : 4 imports interdits ajoutés temporairement dans le code livré (`feature/home` → `feature/session.SessionWeatherController`, `domain` → `feature/fueling`, `repository` → `feature/home.UpcomingUi`, `ui/SportUi.kt` → `feature/home`) : les 4 sont signalés avec fichier et ligne ; retirés, le test repasse | `PackageDependencyGuardTest` | OK |
| Q-094-5 | Cas limites du garde-fou : import étoile, alias, nom qui commence comme une entrée permise (`home.uiState`, `textOf`), package voisin (`feature/homework`), fins de ligne Windows, référence qualifiée dans le code ; `domain/` peut lire `R`, `:engine`, `:data`, `repository/`, pas Compose | `PackageDependencyGuardQaTest` (7) | OK |
| Q-094-6 | `SHARED_DISPLAY` (27 entrées) : relues une à une, toutes de l'affichage (formats, textes `@StringRes`, composables, champs du profil, modèle d'affichage des séances à venir) ; chacune encore importée (test dédié) | lecture, `PackageDependencyGuardTest` | OK |
| Q-094-7 | CA4 / CA5 : `repository/` n'importe aucun `feature/` ; `ui/` non plus hors coque (`ui/FuelApp.kt`, `ui/navigation/`, exemption nommée) ; `reminders/` et `location/` (hors règle) n'importent pas non plus `feature/` | `grep`, garde-fou | OK (écart de la coque : voir 94.1) |
| Q-094-8 | Imports laissés inutilisés par le déplacement (ktlint ne les signale pas dans cette configuration) : `UpcomingWorkouts.kt` (9), `IntervalsPick.kt` (4), `HomeHeadlineModel.kt` (2), `ScheduleViewModel.kt`, `NewSessionUiState.kt` | script de comparaison avec 930c4b0 | **Corrigé par la QA** (17 lignes retirées, compilation et suite vertes) |
| Q-094-9 | Fusion à venir avec le 100 (`feature/100-horloge-commune`, 4c27d03) : `git merge-tree` suit les renommages (`SessionPrecalculator.kt`, `SessionReplanner.kt` fusionnés dans `domain/` sans conflit) ; **un conflit** dans `app/src/test/kotlin/app/fuel/testing/TestClocks.kt` (imports), à résoudre à l'intégration | `git merge-tree --write-tree` | Signalé |
| Q-094-10 | Suite complète : `spotlessCheck`, `:app:lintDebug`, `:data`, `:engine`, `:network`, `:app:assembleDebug` verts ; `:app:testDebugUnitTest` 2 039 tests, 4 échecs (`OfflineJourneyTest`, `AccessibilityAuditTest` ×2, `CloseFlowNavTest`), **les mêmes 4 sur 930c4b0 sans le 094** (rejoués dans un worktree à part, vers 14 h 10 UTC) : BUG-183 / BUG-186, hors 094 | Gradle | OK (échecs antérieurs) |

### 94.1 Points tranchés
- Coque dans `ui/` (`ui/FuelApp.kt`, `ui/navigation/`) autorisée à importer `feature/` : acceptable pour ce ticket. C'est la racine de composition (comme `AppContainer`, `MainActivity`) ; l'exemption est nommée (chemin exact + dossier), pas un trou général. Lecture stricte du CA5 non tenue pour ces fichiers : à terme, sortir la coque dans `app.fuel.navigation` pour que `ui/` reste le kit graphique pur ; après la fusion du 100 (fichiers communs), à décider par l'architecte.
- `UpcomingUi` / `UpcomingItem` / `ui()` / `target()` dans `SHARED_DISPLAY` : acceptable. `ui()` assemble un modèle d'affichage à partir de règles qui, elles, sont dans `domain/` (`needsInput`, `savedIntervalsSessions`) ; `target()` choisit l'écran ouvert. C'est de la présentation partagée par deux écrans, pas une règle métier. Plus propre plus tard : un package d'affichage commun (`feature/upcoming` ou `ui/upcoming`), après le 100 (`HomeScreen.kt`).
- `IntervalsPlannedWorkoutSource` resté dans `feature/session/IntervalsPick.kt` : acceptable temporairement, seul `AppContainer` (racine) l'utilise en production ; c'est une implémentation de dépôt (réseau + coffre), sa place est `repository/`. À déplacer après la fusion du 100 (même fichier) ; `docs/architecture.md` le dit.
- `domain/` lit `R` pour `ReplanIssue.messageRes` : acceptable dans un déplacement seul (même module, aucune dépendance Compose ni contexte Android). Le précédent existe déjà pour faire mieux : `ReplanFailure.messageRes()` est traduit dans `ReplanPanel` ; même traitement possible pour `ReplanIssue` (petit ticket de suite, non bloquant).
- Tests des classes déplacées laissés dans `feature/*` (test) : acceptable (fusion avec le 100) ; à ranger sous `domain/` lors d'un ménage.
- Garde-fou limité à `feature/`, `domain/`, `repository/`, `ui/` : `reminders/`, `location/` et la racine ne sont pas contrôlés (non demandé ; propres aujourd'hui). Documenté par un test QA.

### 94.2 Non vérifié
- Téléphone : aucun changement attendu ; contrôle rapide conseillé après intégration (calcul manuel et Intervals.icu, modification, replanification, accueil : pré-calcul et titre, composition et horaires, profil) et relecture d'une séance enregistrée avant la mise à jour.
## 96. Démarrage de séance après une recréation de l'activité (BUG-184) — revue et QA
Revue + QA du 03/12/2026, commit `7748717` (branche locale `fix/BUG-184-demarrage-rotation`, sur `integration/vague3` f628aad). Diff : `FuelApp.kt` (appel de `StartSessionEvents` déplacé après le `NavHost`), `StartSession.kt` (`Channel` remplacé par une liste acquittée), tests.

| # | Cas | Test / méthode | Résultat |
|---|---|---|---|
| Q-184-1 | Vraie coque, activité recréée pendant le démarrage : la nouvelle coque ouvre la séance en cours | `Navigation092QaTest` (`@Ignore` retiré) | OK |
| Q-184-2 | Contre-épreuve : appel remis avant le `Scaffold` (acquittement gardé) ⇒ `IllegalStateException: You must call setGraph() before calling getGraph()` (`StartSession.kt:116`) | modification temporaire | Reproduit : le test garde la cause |
| Q-184-3 | Événement lu non acquitté toujours en attente ; acquitté jamais relu ; ordre ; démarrage sans navigation (040) sans événement | `StartSessionViewModelTest` (développeur, 4) | OK |
| Q-184-4 | **Ajouté** : démarrage sur la vraie coque ⇒ séance en cours, accueil dessous (retour ⇒ accueil « Reprendre ») ; recréation ensuite ⇒ pas de réouverture ; liste vide ; aucun message | `StartSessionShellBug184QaTest` | OK |
| Q-184-5 | **Ajouté** : deux échecs l'un après l'autre ⇒ deux messages « live_start_failed », aucun de plus après une recréation | `StartSessionShellBug184QaTest` | OK |
| Q-184-6 | Contre-épreuve de Q-184-4/5 : `consume` retiré ⇒ les 2 tests échouent | modification temporaire | OK |
| Q-184-7 | **Ajouté** : second événement **différent** arrivé pendant le traitement du premier (pendant la navigation) ⇒ traité aussi | `StartSessionBug184QaTest` | OK |
| Q-184-8 | **Ajouté** : second événement **égal** arrivé pendant le traitement du premier ⇒ reste en attente (`StateFlow` ne réémet pas une liste égale à la précédente) ; cas réel : deux échecs quasi simultanés | `StartSessionBug184QaTest` (`@Ignore`), 3 passages sur 3 | **BUG-192** |
| Q-184-9 | Démarrage depuis l'accueil (▶ puis « Démarrer », vraie coque), double appui, autre séance en cours, échec (044), horaires (bouton) | `HomeStartFlowQaTest`, `HomeStartButtonTest`, `StartSessionFailureTest`, `ScheduleScreenTest`, `StartSessionRecreationTest`, `Navigation092QaTest` « fails shows the message once » | OK |
| Q-184-10 | Les 3 échecs signalés par le développeur (`AccessibilityAuditTest` clair et sombre, « Voir le plan » introuvable ; `CloseFlowNavTest` CA2, attente dépassée) échouent à l'identique sur la base f628aad (worktree séparé, 14 h 17 locale) | Gradle | Hors périmètre (BUG-186, ticket 100) |

### 96.1 Revue (points tranchés)
- **Ordre d'appel** : le `NavHost` et `StartSessionEvents` sont dans le même contenu de `Scaffold` (même sous-composition) ; le graphe est posé pendant la composition, l'effet démarre après. Correct.
- **Perte** : un événement n'est retiré qu'après son traitement, sans suspension entre les deux (le corps du collecteur ne suspend pas : l'annulation ne peut pas l'interrompre). Recréation avant traitement : l'événement attend la nouvelle coque.
- **Rejeu** : un événement acquitté n'est plus jamais lu (Q-184-4/5), sauf le défaut BUG-192 (événement égal retardé, pas rejoué).
- **Retour arrière qui ferme l'activité** pendant le démarrage : le ViewModel est détruit, l'événement avec lui (comme avant : le canal était fermé). La séance démarre quand même (`appScope`) ; l'accueil montre « Reprendre » à la réouverture.
- **Mort du processus** : la liste est en mémoire, elle est perdue (comme le canal). La séance démarrée est en base ; rien ne rouvre la séance en cours, comme avant le 092. Acceptable.
- **Fuite** : la liste ne grossit que si aucune coque ne la lit ; la coque la lit tant que `MainScaffold` est composé (même activité arrêtée). Bornée par le nombre d'appuis sur « Démarrer ». Pas de fuite.
- **`onCleared` supprimé** : plus rien à fermer (un `StateFlow` ne se ferme pas) ; une issue qui arrive après la destruction du ViewModel modifie un objet détaché, libéré ensuite. Justifié.
- **ADR 007** : `startOrNull` inchangé (annulation relancée, `Error` au gestionnaire commun) ; `update` atomique depuis le fil de `appScope`, `consume` sur le fil principal. Conforme.
- Aucun texte ni écran changé : pas de captures à regarder.

### 96.2 Non vérifié, à suivre
- Sur le téléphone : séance prévue avec ravito et horaires, « Démarrer la séance » puis rotation (ou changement de thème) aussitôt ⇒ séance en cours, accueil dessous, sans plantage ; nouvelle rotation ⇒ pas de réouverture.
- Deux échecs **réellement** simultanés (fil de fond) : couvert seulement par le mécanisme reproduit en Q-184-8.

Suite complète (14 h 22 locale) : verte sauf les 3 échecs de Q-184-10 (app 2 068 tests, 154 ignorés ; data 174 ; engine 478 ; network 109).

## 95. Horloge commune de l'appli (100) et parcours `MainScaffold` en fin de journée (BUG-186) — revue et QA

Branche `feature/100-horloge-commune` (4c27d03, sur `integration/vague3` 930c4b0), revue + QA le 03/12/2026 entre 14 h et 14 h 30 UTC. Tests ajoutés : `CommonClockQaTest` (2 tests) ; garde-fou `ProductionClockGuardTest` renforcé (4 trous bouchés, exemples ajoutés).

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-100-1 | CA1 : plus aucune lecture de l'heure système en production hors `AppContainer.clock` ; exceptions : `elapsedRealtime` des alarmes (`ReminderScheduler`, `LiveSessionController`), `elapsedRealtimeNanos` de l'âge d'une position, valeurs par défaut gardées pour les tests (dépôts `:data`, `DataBackup`, `LiveSessionController`, `UpcomingWorkoutsRepository`, `OpenMeteoClient`) | recherche dans les 4 modules (`currentTimeMillis`, `Clock.`, `.now(`, `SystemClock`, `Date(`, `Calendar.`, `kotlinx.datetime`, `nanoTime`), lecture du câblage `AppContainer` / `DataModule` / `ui/navigation` | OK |
| Q-100-2 | CA2 : garde-fou efficace, par mutation temporaire du code de production : `System.currentTimeMillis()` dans `feature/home/HomeViewModel.kt`, `LocalDate.now()` dans `:data` (`SessionRepository.kt`) | `ProductionClockGuardTest` | OK (fichier et ligne donnés) |
| Q-100-3 | CA2, trous du garde-fou trouvés par mutation (passaient sans signalement) : `Clock.system(zone)`, `Clock.tickMinutes(zone)`, `OffsetTime.now()` / `MonthDay.now()`, propriété `: () -> Long = System::currentTimeMillis` dans un fichier listé (prise pour une valeur par défaut), construction sans horloge sous le nom complet (`app.fuel.data.repository.SessionRepository(…)`) | mutation, puis correction du garde-fou (test) et exemples ajoutés | Corrigé en QA : les 7 mutations sont signalées |
| Q-100-4 | CA2, valeurs par défaut gardées : la production passe l'horloge à chaque construction (`DataModule` → 3 dépôts + `DataBackup` ; `AppContainer` → `LiveSessionController` (donc `ReminderScheduler`), `OpenMeteoClient`, `UpcomingWorkoutsRepository`) ; une construction sans horloge est refusée (mutation dans `AppContainer.kt`) | lecture, mutation | OK |
| Q-100-5 | `OpenMeteoClient` reçoit l'horloge du conteneur (fuseau du téléphone) au lieu de `Clock.systemUTC()` : il n'en lit que `instant()`, résultat identique | lecture | OK |
| Q-100-6 | BUG-186, heure de fin de journée simulée par le fuseau du JVM, 344 tests des parcours `MainScaffold` (`app.fuel.ui.*`, `HomeWeekListTest`, `HomeWeekQaTest`, `HomeStartFlowQaTest`, `LiveReadyQaTest`, `HomeLiveCardQaTest`, `OfflineJourneyTest`) : UTC (14 h), Paris (15 h), Moscou (17 h), Dubaï (18 h), Calcutta (19 h 30), New York (9 h) | `JAVA_TOOL_OPTIONS=-Duser.timezone=…` | OK : 0 échec dans les 6 fuseaux |
| Q-100-7 | Même lot sur la base 930c4b0 (sans le 100) : Paris 15 h 10 et Dubaï 18 h 11 | idem | Rouge comme BUG-186 : `OfflineJourneyTest`, `AccessibilityAuditTest` ×2, `CloseFlowNavTest` (+ `NavigationShellTest` ×2 à Dubaï) — le 100 corrige donc BUG-186 |
| Q-100-8 | Shanghai (22 h), Tokyo (23 h), Kiritimati (4 h le lendemain) : seuls `HomeWeekListTest` CA2 et `HomeWeekRowMenuQaTest` ×2 échouent, aussi sur la base, et à toute heure : fuseau de Paris codé en dur dans ces tests alors que l'appli affiche au fuseau du JVM (aucune lecture d'heure). Hors CI (UTC) et poste (Paris) | idem, suite `:app` complète à Shanghai | **BUG-191** (faible) |
| Q-100-9 | CA3 : `TestClocks.noonToday()` supprimée (plus aucune occurrence dans le code), exception retirée de `TestClockGuardTest` (l'exemple vérifie qu'elle est refusée aussi dans `TestClocks.kt`), `useClock()` sur `TestClocks.fixed()` ; `useClock` ne remplace plus le pré-calcul : le conteneur le crée avec l'horloge remplacée | lecture, `TestClockGuardTest` | OK |
| Q-100-10 | CA4 accueil : sans `today`, le jour vient de l'horloge commune ; passage de minuit (23:59:30 → 00:00:30) : la bande marque le jeudi « aujourd'hui » et le choisit. Vérifié par mutation (jour calculé une seule fois ⇒ le test échoue) | `CommonClockQaTest` | OK |
| Q-100-11 | CA4 résultat Intervals.icu : « Aujourd'hui 9:30 », « Demain 9:30 », date en entier pour un autre jour ou sans jour connu ; seul appel de production (`NewSessionRoute`) passe `viewModel.today` | `CommonClockQaTest`, lecture | OK |
| Q-100-12 | CA4 historique, ressenti, replanification (`ReplanViewModel` + `SessionReplanner`), nouvelle séance et modification, Intervals.icu (réglages, liste), Mes données (date de l'export : horloge commune, fuseau toujours relu), séance en cours (`LiveSessionRoute`, notification du service), rappels (`wallClock` = horloge commune, `elapsedRealtime` inchangé) : même instant qu'avant en production | lecture du câblage `ui/navigation`, `LiveSessionService` | OK |
| Q-100-13 | CA4, changement de fuseau avec l'appli en mémoire (voyage) : l'horloge commune garde le fuseau du démarrage du processus (`Clock.systemDefaultZone()` figé), l'affichage suit le nouveau fuseau ; avant le 100, l'accueil, le résultat et les écrans ouverts ensuite suivaient le nouveau fuseau | test Robolectric temporaire (`TimeZone.setDefault`) | **BUG-190** (mineure) |
| Q-100-14 | `SessionEditScreenTest` : à l'heure fixe du test, la séance est à venir, donc dans le bloc héros **et** la liste (deux « ⋮ » de la même séance) ; `openMenu()` prend le premier. Avant, elle était passée selon la date réelle (test dépendant du jour). Les deux menus portent la même séance ; le menu de ligne reste couvert par `HomeWeekListTest` CA2 et `HomeWeekRowMenuQaTest` | lecture | OK, justifié |
| Q-100-15 | 47 fichiers : dans les tests, seuls des passages d'horloge (`TestClocks.fixed()` / `noonOf(today)`) et `openMenu()` changent ; aucune assertion retirée ni affaiblie ; `OfflineJourneyTest` déterministe (même bloc que BUG-183) | lecture du diff | OK |
| Q-100-16 | CA5 : aucun test de durée à seuil absolu en échec | suite complète | OK (rien à appliquer) |
| Q-100-17 | Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` ; `:app` relancée à part avec `--rerun` en Paris, UTC | Gradle | OK : `:app` 2 031 tests (150 ignorés : captures), `:data` 174, `:engine` 478, `:network` 105, 0 échec |

### 95.1 Remarques
- La méthode de BUG-186 (changer le fuseau du JVM) mélange deux effets : l'heure locale simulée et un fuseau différent de celui des tests (Paris). Le second explique les échecs restants en Asie (BUG-191), pas une lecture d'heure.
- `CommonClockQaTest` importe `SessionCalculator` / `SessionRequest` de `app.fuel.feature.session` : à adapter si le 094 les déplace vers `app.fuel.domain`.

### 95.2 Non vérifié (téléphone)
- CA4 sur le S25 : accueil (jour, bloc héros, compte à rebours), « Aujourd'hui / Demain » d'une séance Intervals.icu, historique, replanifier, séance en cours (chrono de la notification, rappels à l'heure), date du fichier d'export ; et BUG-190 (changer le fuseau avec l'appli ouverte).

## 97. Espace insécable entre un nombre et son unité (BUG-182) — revue et QA

Branche locale `fix/BUG-182-espace-insecable-unites` (8b00b33, sur 3a3ae15), revue + QA le 03/12/2026. Décision du chef de projet appliquée en QA : l'espace entre « h » et les minutes d'une durée (« 1 h 25 ») devient aussi insécable (`duration_h_min`), garde-fou étendu. Test renforcé : `LiveSessionNotPlannedTest` (recherche négative muette).

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-182-1 | Aucun mot changé : chaque fichier de ressource modifié, U+00A0 remises en espaces, est identique à l'original ; chaque caractère changé est une espace devenue U+00A0 (168, longueur des fichiers inchangée) | script de comparaison caractère par caractère | OK |
| Q-182-2 | Chaque espace touchée est « nombre + unité » : relevé des 168 contextes (paramètre ou chiffre à gauche ; g, mL, mg, °C, %, W, kcal, kJ, kg, km, m, L, h, min, s, g/h, mL/h, mg/h, mg/L, km/h, kcal/h, kJ/h à droite) | relevé des contextes | OK, aucune autre espace touchée |
| Q-182-3 | Plus aucun « nombre + espace normale + unité » hors commentaires XML : relevé large (tous les mots qui suivent un nombre) ; les restes (« séances », « jours », « ans », « × »…) ne sont pas des unités ; les seuls « 2 h 30 », « 500 mL »… restants sont dans des commentaires | grep | OK |
| Q-182-4 | Garde-fou `NumberUnitSpaceGuardTest` : reconnaît paramètre `%n$s`/`%d`/`%s` et chiffre, unités composées, ponctuation après l'unité, « km-effort » ; ignore « séances », « mon », « 18 ans », « 2 heures », « %1$s %2$s » ; ignore les commentaires. Limite connue (écrite dans la fiche) : unité passée en paramètre non détectable | lecture, exemples du test | OK |
| Q-182-5 | Durées : `duration_h_min` « %1$s h %2$s » avec U+00A0 des deux côtés de « h » (décision du chef de projet) ; garde-fou étendu (« nombre h + espace normale + minutes ») avec exemples positifs et négatifs ; les écrans qui remplaçaient déjà les espaces de la durée par U+00A0 (accueil, historique, programme) sont inchangés. `UpcomingTiles.SPOKEN_TIME` (« 9 h 30 », lu seulement) laissé | `NumberUnitSpaceGuardTest`, 4 tests adaptés (`EngineStringsTest`, `IntervalsPickTest`, `AboutMethodScreensTest`, `HomeUpcomingScreenTest`) | OK |
| Q-182-6 | Tests devenus muets (recherche avec `\s` ou espace normale, qui ne trouve plus rien après U+00A0) : relevé de toutes les `Regex` des tests (`\s`, `\s`, espace après un chiffre) et des recherches négatives (`assertFalse`, `assertDoesNotExist`, `assertCountEquals(0)`) contenant « nombre + unité » | grep | `HomeUpcomingScreenTest` corrigé par le développeur ; `LiveSessionNotPlannedTest` (« Glucides, 0 / 0 g » avec espace normale, alors que `live_value_g` a U+00A0 avant « g » depuis le 080) était muet **avant** BUG-182 : reconstruit depuis la ressource en QA. « 0 h 00 » (`HomeIntervalsLogoTest`, `IntervalsSectionJTest`) vise `SPOKEN_TIME`, inchangé : valable |
| Q-182-7 | Code Kotlin de `app/` qui découpe un texte sur l'espace : `ActionPair.words` (`\s+`, ne coupe plus « 1 min » : plus strict, correct), `FeedbackScales` (libellés sans unité), `HomeHeadline` (durée déjà insécable), `ScheduleModel.H_MM` (saisie) | lecture | OK, aucun effet indésirable |
| Q-182-8 | Tests modifiés par le développeur (11 fichiers) : attendus reconstruits avec U+00A0, aucune assertion retirée ni affaiblie ; `LiveSessionControllerQaTest` garde la limite de 40 caractères | lecture du diff | OK |
| Q-182-9 | Police 200 %, 360 dp : résultat (captures du développeur avant/après : « 50 % d'humidité » ensemble), ravito (`FuelingJCaptureTest`, 10 états), programme (`ScheduleScreenCaptureTest`), séance en cours (`LiveSessionJCaptureTest` 200 %, 5 états) : aucun texte rogné ni coupé dans un mot | captures Robolectric | OK |
| Q-182-10 | Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` | Gradle (`--rerun-tasks`) | OK : `:app` 2 096 tests (153 ignorés : captures), `:data` 174, `:engine` 478, `:network` 109, 0 échec |

### 97.1 Non vérifié (téléphone)
- S25, police 200 % : conseil « À savoir » du résultat (« 50 % » jamais coupé), durées « 1 h 25 » d'un seul tenant (résultat, séance en cours « sur 2 h 30 », ravito « Cible sur 2 h 00 »), notification de rappel.

## 98. Découpage de la composition automatique du ravito, `PlanComposer.plan` (095) — revue et QA

Refactorisation du moteur sans changement de comportement (branche locale `feature/095-decouper-plan-composer`, eae31d6, contre `origin/develop` 3a3ae15). `plan` passe d'environ 285 lignes à 20 : `bounds` → `PlanBounds`, `PlanRun.compose`, `carbsFirstWhenCarbsOut` (BUG-082), `sodiumTrials` (BUG-042/067/068/071/090), `carbsFirstWhenSodiumOut` (BUG-084), `proposalIssues` (avec `waterIssue`, `carbIssue`, `sodiumIssue`), contrôles purs `keepsCarbsAndWater` et `solidsPerHourAllowed`. Tests du développeur : `PlanComposerStepsTest` (16). CA3 (detekt) hors périmètre (décision du porteur), non compté.

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-095-1 | Équivalence ancien / nouveau, comparaison différentielle **temporaire** (non commitée, décision du chef de projet) : l'ancien `PlanComposer.kt` (3a3ae15) copié dans les tests sous le nom `LegacyPlanComposer095`, puis `proposePlan` des deux moteurs comparé par `equals` **et** `toString()` sur 40 000 cas tirés (graine fixe 9503) : 0 à 7 favoris (boissons sucrées salées ou non de 100 mL à 1 L, eaux plates ou salées, pastilles, gels/barres salés ou non, produits vides, valeurs non entières) ; durées 1 min à 48 h (dont 1, 2, 5, 29, 30, 59, 60, 61 min, 10 h, 24 h, 48 h et des durées tirées au hasard) ; cibles 0 à 160 g/h (dont 60/61 et 120/121) ; sans estimation (1 cas sur 4) ou avec estimation, chaleur extrême 1 fois sur 3 (35 à 49 °C, 80 à 100 %, gros transpireur, sueur très salée), froid jusqu'à − 15 °C ; limites de stock (dont stock à 0) 1 cas sur 3 ; paramètres variés 1 cas sur 5 (seuil boisson 60 min de la version 5, plafond d'unités 6 et 1) | test JUnit temporaire, `:engine:test` | **OK : 40 000 / 40 000 identiques** (522 entrées invalides, mêmes erreurs des deux côtés) |
| Q-095-2 | Couverture du tirage Q-095-1 : les 15 raisons de `ProposalIssue` apparaissent (dont `SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS` 53 fois, `UNIT_LIMIT_REACHED` 2 089, `SHORT_EFFORT_DRINK_BY_THIRST` 6 204, les trois conseils d'eau plate) ; chaque étape d'essai change réellement le plan dans une partie des cas (rejouées une à une via `PlanRun` : BUG-082 58 fois, BUG-042 1 391, BUG-084 159 ; échange bloqué BUG-071 noté 87 fois) | compteurs du test temporaire | OK |
| Q-095-3 | Ordre des raisons inchangé (plafond de glucides, eau, glucides, sodium, limite d'unités, puis conseils d'eau plate ajoutés par `proposePlan`) ; conditions relues une à une contre l'ancien code : `allDrinks.isEmpty()` ↔ `favorites.none { isDrink }`, `carbItems.isEmpty()` ↔ `favorites.none { carbsGrams > 0 }`, `item in capsules` ↔ `isCapsule()`, totaux de l'état ↔ `totalsOf(lines)` ; avertissements de l'évaluation produits par `evaluate`, non touché | lecture, Q-095-1, `PlanComposerStepsTest.Issues` | OK |
| Q-095-4 | Aucun test existant touché : `git diff 3a3ae15...HEAD -- engine/src/test` ne contient que le nouveau fichier `PlanComposerStepsTest.kt` ; copies figées (`LegacyPlanComposerBug042/082/084`, `Ticket055`) inchangées | git | OK |
| Q-095-5 | Moteur : aucune valeur par défaut changée, `ENGINE_VERSION` et `SOURCES.md` inchangés ; hunks du diff limités à `plan`, aux classes d'essai et à la visibilité ; `evaluate`, `withoutStockReasons`, `plainWaterAdvice`, `ProposalState.fill` inchangés | git | OK |
| Q-095-6 | Visibilité `private` → `internal` (6 types : `PlanRun`, `ProposalState`, `Choice`, `DrinkChoice`, `BlockedSwap`, `PlanBounds`) : nécessaire, car `PlanRun` (internal pour les tests) expose `ProposalState.Saved`, `Choice` et `BlockedSwap` dans ses signatures, et `bounds` rend `PlanBounds` ; limitée au module `:engine` (l'appli n'y a pas accès) ; l'API publique de `PlanComposer` est inchangée | lecture, compilation | OK |
| Q-095-7 | Lisibilité : `plan` lit comme la règle (référence, trois essais, raisons) ; KDoc et commentaires de sources (BUG-030/042/067/068/069/070/071/082/083/084/090, ticket 028, D2) déplacés avec leur code, aucun perdu (comparaison des références BUG-0xx avant / après) | lecture | OK (remarques 98.1) |
| Q-095-8 | Étapes testables une à une (CA1) : bornes, `compose` (ordre habituel, glucides d'abord), essais qui gardent la référence, ordre des raisons, BUG-070, BUG-071, contrôles des essais | `PlanComposerStepsTest` (16) | OK |
| Q-095-9 | Suite complète (`spotlessCheck`, `:app:lintDebug`, `:app:testDebugUnitTest`, `:data`, `:engine:test`, `:engine:check` avec JaCoCo, `:network`, `:app:assembleDebug`) | Gradle | voir fiche 095, « Revue + QA » |

### 98.1 Remarques (non bloquantes)
- Les tests d'étape des essais (`sodiumTrials`, `carbsFirstWhenSodiumOut`) ne montrent que le cas « la référence reste » ; les cas où l'essai remplace le plan restent couverts par les tests de `proposePlan` existants (BUG-042, 082, 084) et par Q-095-2.
- `PlanRun` (environ 300 lignes) garde l'état mutable partagé par les étapes, avec la règle écrite dans son KDoc (chaque essai part du plan donné, rend le plan retenu, laisse l'état dessus) : lisible, mais un futur changement doit respecter ce contrat (test dédié `trial steps leave the state on the returned plan`).
- Mise en forme héritée de spotless dans `waterStep` (lambda `{ it.waterMl }` sur trois lignes) : cosmétique.

### 98.2 Non vérifié
- Téléphone : aucun changement attendu ; un contrôle rapide de la proposition automatique (ravito d'une séance chaude et longue, d'une sortie courte, avec stock limité) suffit après intégration.

## 99. Dette du 094 : coque dans `app.fuel.navigation`, source Intervals.icu dans `repository/`, `domain/` sans `R` (101) — revue et QA

Déplacement sans changement visible (branche locale `feature/101-dette-du-094`, 73b49ca, contre `origin/docs/statuts-vague4` 0385d87 = develop + fiche 101 + ADR 011).

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-101-1 | Déplacement pur, production : les 11 fichiers de la coque comparés à leur version d'avant sans lignes `package`/`import` : identiques, sauf une ligne de KDoc de `FuelApp.kt` (« `ui/navigation` » → « `navigation/` ») ; `IntervalsPlannedWorkoutSource` identique (KDoc et corps) ; `ui/navigation/` absent de `src/main` et `src/test` ; `ui/` ne contient plus que `HeadlineVerb`, `SportUi`, `components/`, `theme/` | `diff` filtré | OK |
| Q-101-2 | Déplacement pur, tests : les 18 fichiers déplacés identiques hors `package`/`import` ; 7 fichiers restés en place : imports seulement ; nombre de `@Test` de `app/src/test` 2 096 → 2 098 (dev) → 2 101 (QA), `@Ignore` inchangés (6) ; les 18 classes `app.fuel.navigation.*` tournent (82 tests, 3 ignorés : `NavigationShellCaptureTest`, comme avant) | `git grep`, rapports JUnit | OK |
| Q-101-3 | Aucune route, `@SerialName`, chaîne ni clé `SavedStateHandle` modifiée : aucun fichier `res/` dans le diff ; toutes les routes de `Routes.kt` gardent leur `@SerialName` (chemin indépendant du package) ; seules mentions de l'ancien package restantes : fiches historiques | lecture, `grep` | OK |
| Q-101-4 | Clé du `StartSessionViewModel` (nom complet de classe changé) : le ViewModel n'a pas de `SavedStateHandle` ; son `ViewModelStore` ne vit qu'en mémoire (recréation d'activité dans le même processus) et une mise à jour redémarre toujours le processus : aucun état ne peut être relu sous l'ancienne clé. Sans effet visible | lecture `StartSession.kt` | OK |
| Q-101-5 | `ReplanIssue` sans paramètre, `ReplanPanel.messageRes()` en `when` exhaustif : même table qu'avant (DATE_NEEDED → `replan_error_date`, TIME_INVALID → `_time`, PAST_START → `_past`) ; test du développeur (chaque valeur, les deux autres absentes) + test QA avec les **textes français recopiés** (« Choisis une date dans le calendrier. », « Saisis une heure valide, par exemple 07:30. », « Ce départ est déjà passé : choisis une heure ou un jour à venir. ») ; mutation (date et heure inversées dans `ReplanPanel`) : les deux tests échouent | `ReplanScreenTest` | OK |
| Q-101-6 | Garde-fou, mutations dans le code livré (une ligne `import` chacune, toutes signalées par `app packages respect the dependency rules`) : `ui/HeadlineVerb.kt` ← `feature.home.HomeScreen` ; `ui/components/FuelButton.kt` ← `navigation.Routes` ; `feature/home/HomeTabPreference.kt` ← `navigation.Routes` ; `domain/SessionReplanner.kt` ← `app.fuel.R` ; `repository/PlannedWorkoutSource.kt` ← `app.fuel.R` ; `repository/IntervalsPlannedWorkoutSource.kt` ← `androidx.compose.runtime.Immutable` ; `repository/UpcomingWorkoutsRepository.kt` ← `ui.SportUi` ; `reminders/ReminderPlan.kt` ← `navigation.Routes` | Gradle, mutations retirées ensuite | OK (8/8) |
| Q-101-7 | Garde-fou, cas non prévu : `import app.fuel.*` dans `domain/` rend `R` lisible sans le nommer (`R.string.x`) et **n'était pas signalé** ; corrigé dans le test (`REFERENCE` reconnaît `app.fuel.*`, refusé dans `domain/` et `repository/` seulement) ; mutation `import app.fuel.*` dans `domain/SessionForm.kt` désormais signalée | `PackageDependencyGuardQaTest` (+2 tests), mutation | OK après correction |
| Q-101-8 | Portée voulue (CA4) : `location/` peut importer un écran, pas la coque ; racine `app.fuel` et `navigation/` non contrôlées | `PackageDependencyGuardQaTest` | OK |
| Q-101-9 | `docs/architecture.md` v0.12 : arborescence (`navigation/`, `IntervalsPlannedWorkoutSource` dans `repository/`), « Dépôts de `:app` », règles conformes à l'ADR 011 et au code du garde-fou, lien ADR, historique | lecture | OK |
| Q-101-10 | Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` | Gradle | OK : `:app` 2 101 tests (153 ignorés : captures), `:data` 174 (1 ignoré), `:engine` 494, `:network` 109, 0 échec |

### 99.1 Remarques (non bloquantes)
- Le garde-fou ne vérifie pas `androidx.annotation.StringRes` dans `domain/` (CA3 vérifié par lecture : absent) ; sans `R`, l'annotation seule ne porte aucun texte.
- Un nouveau package de premier niveau (ni `feature/`, ni `domain/`, ni `repository/`, ni `ui/`, ni `reminders/`, ni `location/`) serait non contrôlé, comme la racine : à ajouter à `CONTROLLED` s'il en apparaît un.

### 99.2 Non vérifié (téléphone)
- Aucun changement attendu. Contrôle rapide : démarrage et onglets, « + » (séance, produit), fermeture des parcours, démarrage d'une séance puis rotation, replanification avec les trois erreurs, choix d'une séance Intervals.icu.
## 100. Nom Kerozen, signature release, versions et workflow manuel (021, partie technique) — revue et QA

Branche locale `feature/021-release-kerozen` (439f687, contre `origin/docs/021-nom-kerozen`). Clé jetable générée dans le scratchpad de la session (hors dépôt), supprimée après les essais.

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-021-1 | Nom visible : `app_name` « Kerozen » (lanceur via `android:label`, À propos via `stringResource`) ; libellé de l'appli, `packageName` et `BuildConfig.APPLICATION_ID` sous Robolectric (debug : « Kerozen dev », `com.hze.kerozen.debug` ; release : « Kerozen », `com.hze.kerozen`) ; package du code `app.fuel` | `KerozenNameQaTest` (2, debug ; le projet n'a pas de tests unitaires release : release vérifiée par l'AAB et ses ressources fusionnées), `aapt2 dump badging` de l'APK debug (`com.hze.kerozen.debug`, « Kerozen dev »), lecture | OK |
| Q-021-2 | Aucun « Fuel » visible restant : `grep -w Fuel` dans `app/src/main/res` (hors `Theme.Fuel`, invisible) et dans les chaînes Kotlin (seuls des tags de log) ; canaux de notification et titres lus dans les ressources ; aucun User-Agent défini | grep | OK |
| Q-021-3 | Nom de fichier d'export proposé `kerozen-export-AAAAMMJJ.json` | `DataSettingsViewModelTest` | OK |
| Q-021-4 | Stockage et format inchangés : `fuel.db`, DataStore `profile` et `secret_store`, alias `fuel_secret_master_key`, `app.fuel.backup` ; module `:data` non touché par le diff ; un vrai export de « Fuel » (ressource 017) est accepté par l'appli renommée | `KerozenRenameQaTest` (2), `git diff --stat` | OK |
| Q-021-5 | Code qui dépend de l'identifiant : tous les intents de réglages utilisent `context.packageName` ; aucun `authorities` ni identifiant `app.fuel` en dur dans le manifeste ; actions internes des rappels (`app.fuel.reminders.action.*`) en intents explicites | grep | OK |
| Q-021-6 | Build local sans clé : suite complète verte ; `:app:bundleRelease` réussit, AAB non signé (`jarsigner -verify` : « jar is unsigned ») | Gradle, jarsigner | OK |
| Q-021-7 | Signature partielle (une variable d'environnement, ou une propriété `kerozen.signing.*`) : échec à la configuration, message listant les valeurs manquantes ; valeur blanche seule = ignorée (build non signé) | Gradle | OK |
| Q-021-8 | Versions invalides (`versionCode` 0, 2100000001 ; `versionName` 1.0) : échec à la configuration avec message clair | Gradle | OK |
| Q-021-9 | Build signé avec clé jetable PKCS12 et `-Pkerozen.versionCode=7 -Pkerozen.versionName=0.2.0` : « jar verified », empreinte SHA-256 du certificat de l'AAB = celle du keystore, manifeste fusionné `package="com.hze.kerozen"`, `versionCode="7"`, `versionName="0.2.0"` | Gradle, jarsigner, keytool | OK |
| Q-021-10 | Étape de validation des entrées du workflow rejouée en bash : vide → `gradle.properties` ; refusés : `0`, `01`, `2100000001`, 11 chiffres, `1;rm`, saut de ligne, espace initial, `1.0`, `1.0.0;x`, `$(id)`, `v1.0.0` ; acceptés : `7`, `2100000000`, `0.2.0`, `0.2.0-rc.1` | bash | OK |
| Q-021-11 | `release.yml` relu ligne à ligne : `workflow_dispatch` seul, `permissions: contents: read`, concurrence sans annulation, entrées passées par `env` (pas d'injection), cache Gradle en lecture seule, pas de cache de configuration, aucun `echo`/`set -x` de secret, keystore dans `$RUNNER_TEMP` en `umask 077` et supprimé en `if: always()`, contrôle « jar verified » (et non le code retour), artefact 30 jours, aucun envoi Play | lecture | OK (remarques 100.1) |
| Q-021-12 | Base64 sous PowerShell 5.1 (`[Convert]::ToBase64String` + `Set-Content -NoNewline`) : fichier sans retour à la ligne, identique octet pour octet à `base64 -w 0`, décodé à l'identique par `base64 --decode` | PowerShell, bash | OK |
| Q-021-13 | `.gitignore` : `*.jks`, `*.keystore`, `*.p12`, `*.pem`, `keystore.properties`, `*.aab`, `*.apk` ; aucun secret ni keystore dans le diff | lecture, git | OK |
| Q-021-14 | Décision du porteur (04/12/2026), appliquée par la QA : debug `applicationIdSuffix = ".debug"` et `app_name` « Kerozen dev » (`app/src/debug/res/values/strings.xml`) ; manifeste fusionné debug `com.hze.kerozen.debug`, release inchangé `com.hze.kerozen` ; rien ne dépend de l'identifiant en dur (pas de FileProvider ni de `manifestPlaceholders`, intents en `packageName`, actions des rappels en intents explicites, aucun test ne fige l'ancien identifiant) ; `scripts/cold-start.sh` visait encore `app.fuel` par défaut : corrigé en `com.hze.kerozen.debug` | Gradle, grep, `KerozenNameQaTest` | OK |

### 100.1 Remarques (non bloquantes)
- Corrigé par la QA dans `docs/deploiement.md` : variante PowerShell de `gh secret set` (la redirection `<` n'y existe pas ; `--body (Get-Content -Raw …)`), suppression du `.b64` en PowerShell, et rappel que *Run workflow* n'apparaît qu'une fois `release.yml` sur `main`.
- Le workflow peut être lancé sur n'importe quelle branche (dont une branche non relue) : la procédure dit `release/X.Y.Z` ou le tag. Un garde (refus hors `release/*`, `hotfix/*`, `v*`) ou un *environment* GitHub protégé serait un durcissement possible, au choix du porteur.
- Décodage du keystore : un secret collé avec un retour chariot (`\r`) ferait échouer `base64 --decode` (« invalid input ») ; l'échec est visible, mais un `tr -d '\r\n '` avant le décodage le rendrait tolérant.
- Valeur de signature blanche ignorée sans message : sans effet en CI (le workflow vérifie les 4 secrets), à savoir en local.

### 100.2 Non vérifié
- Le workflow lui-même (sans les secrets du porteur, et il ne peut être lancé qu'une fois sur `main`) : syntaxe des actions, `sdkmanager`, décodage, durée, nom et contenu de l'artefact, résumé du run. L'étape de validation a été rejouée en local ; les autres étapes sont reprises de la CI (mêmes versions d'actions).
- La saisie masquée de `gh secret set` dans Git Bash (mintty) ; l'interface web reste l'alternative documentée.
- Play Console : acceptation de l'AAB, Play App Signing, comparaison de l'empreinte (actions du porteur).
- Téléphone : installation de « Kerozen dev » à côté de « Fuel » (et plus tard de « Kerozen » du Play Store), noms sous les icônes, données séparées, notifications, reprise des données par export / import (procédure de `docs/deploiement.md`).

## 101. Lien vers la politique de confidentialité dans « À propos » (102) — revue et QA

Branche locale `feature/102-lien-confidentialite` (ee0bfd0, contre `origin/integration/021-kerozen`).

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-102-1 | CA1 : section « Confidentialité » + lien « Lire la politique de confidentialité », même `LinkRow` et même ouverture (`UriHandler`, `runCatching`) que les autres liens ; clic → `https://sites.google.com/view/kerozen-confidentialite` | `AboutPrivacyTest`, `AboutMethodScreensTest` (10 liens) | OK |
| Q-102-2 | CA1 sans navigateur : `ActivityNotFoundException` avalée comme pour les 9 autres liens, écran toujours affiché | `MethodAboutQaTest` (10 tentatives) | OK |
| Q-102-3 | CA2 : URL écrite une seule fois (`PRIVACY_POLICY_URL`, `AboutScreen.kt`), https, égale à l'adresse publiée (fiche 021, politique) | `AboutPrivacyTest`, grep | OK |
| Q-102-4 | CA3 : `about_intervals` sans « clé », parle du compte connecté et d'une autorisation de **lecture du calendrier** (ADR 008 : `CALENDAR:READ` seul ; politique §b : « lire ton calendrier, et rien d'autre ») ; phrases marque / non-affiliation identiques | `AboutPrivacyTest`, lecture ADR 008 et politique | OK (exact pour la version publiée ; en debug le mode clé API reste possible, cf. décision du porteur) |
| Q-102-5 | CA4 : tutoiement des nouvelles chaînes (test anti-vouvoiement) ; cible ≥ 48 dp à 100 % et 200 % | `AboutMethodScreensTest`, `MethodAboutQaTest`, `AboutPrivacyTest` | OK |
| Q-102-6 | CA4 : police 200 % sur 360 dp, clair : libellé sur deux lignes, aucun mot coupé ni texte rogné | capture du développeur `102-a-propos-confidentialite-200.png` (relue) | OK |
| Q-102-7 | Police 200 % sur 360 dp, **sombre** : titre, phrase et lien affichés, lien ≥ 48 dp | `AboutPrivacyQaTest` (ajouté) | OK |
| Q-102-8 | Contrastes AA clair et sombre : lien et chevron `accentText` sur `surfaceContainer` (fond du bloc) ≥ 4,5 ; texte `onSurface` ≥ 4,5 | `AboutPrivacyQaTest` (ajouté), `ThemeContrastTest` | OK |
| Q-102-9 | Place : section entre l'avertissement santé et « Données et services » (décision du chef de projet) | `AboutPrivacyQaTest` (ajouté) | OK |
| Q-102-10 | Garde-fou 061 : aucune valeur visuelle en dur (composants et `FuelDimens` existants) ; périmètre : 2 fichiers de prod, tests, fiche | lecture du diff | OK |

### 101.1 Remarques
- BUG-193 (mineure) : d'autres textes parlent encore de « clé Intervals.icu » (Mes données, bandeau de l'accueil) ; à couvrir avec le 054 avant la version publiée.
- `about_intervals` décrit l'OAuth : le 102 et le 054 doivent partir ensemble dans la version publiée (hypothèse du développeur, confirmée).

### 101.2 Non vérifié
- Téléphone : ouverture réelle de la page Google Sites dans le navigateur, rendu sombre à l'œil en plein soleil.

## 102. Connexion à Intervals.icu par OAuth, PKCE, client public (054) et textes « clé » (BUG-193) — revue et QA

Branche `feature/054-oauth-intervals` (fea5be4), fusionnée avec `origin/integration/021-kerozen` (ticket 102, sans conflit), puis correction de revue 0607a51. Développement **avant le lot 0** : tout le flux est testé sur faux serveur (`MockEngine`), identifiant client inventé ; `local.properties` du poste sans `intervals.clientId` (bouton désactivé en debug).

### 102.1 Plan et résultats

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-054-1 | CA1 : `BuildConfig.INTERVALS_CLIENT_ID` lu dans `intervals.clientId` ou `INTERVALS_CLIENT_ID`, caractères contrôlés ; release sans identifiant → échec clair ; `-Pintervals.disabled=true` → passe (Intervals.icu masqué) ; identifiant avec `"` → refus à la configuration | `checkIntervalsReleaseConfig` lancé à la main dans les 4 cas | OK |
| Q-054-2 | CA1 : adresse de retour `${applicationId}:/oauth/intervals` (manifeste et `BuildConfig`) ; debug sans identifiant : bouton désactivé + « non configurée » | `IntervalsRedirectActivityTest`, `IntervalsOAuthScreenTest`, capture `054-sans-identifiant-*` | OK |
| Q-054-3 | CA1/CA3/CA7 : aucun `client_secret` dans le code livré de `:app`, `:network`, `:data` ni dans l'URL ou le formulaire | `IntervalsOAuthQaTest` (network, ajouté), `IntervalsOAuthClientTest`, `IntervalsAuthorizerQaTest` (ajouté) | OK |
| Q-054-4 | CA2 : 32 octets `SecureRandom`, base64url 43 caractères, S256, vecteur RFC 7636 annexe B ; `state` comparé en temps constant | `PkceTest` | OK |
| Q-054-5 | CA2/CA7 : le `code_verifier` envoyé à l'échange donne exactement le `code_challenge` de l'URL ; `state` ≠ vérificateur | `IntervalsAuthorizerQaTest` (ajouté) | OK |
| Q-054-6 | CA3 : URL d'autorisation complète, encodée, `scope=CALENDAR:READ` seul, `response_type` retirable | `IntervalsOAuthClientTest` | OK |
| Q-054-7 | CA4 : Auth Tab → Custom Tab → navigateur → aucun (message) derrière `BrowserProbe` ; aucune WebView dans `app/src/main` | `IntervalsOAuthScreenTest` | OK |
| Q-054-8 | CA5 : deux chemins de retour → `IntervalsAuthorizer.complete` ; intent vidé, `MainActivity` ramenée, activité terminée ; reprise après mort du processus | `IntervalsRedirectActivityTest`, `IntervalsAuthorizerTest` | OK |
| Q-054-9 | CA5/CA6 : adresse de retour **exacte** seulement (forme `://`, chemin prolongé ou d'une autre casse, schéma `.debug` sur la release, https refusés) ; casse du schéma ignorée ; valeurs répétées → la première ; encodage cassé → ignoré sans exception | `IntervalsOAuthQaTest` (network, ajouté) | OK |
| Q-054-10 | CA6 : `state` absent / inconnu / consommé / autre adresse, > 10 min, `access_denied`, autre erreur, `code` absent, 400, hors ligne : rien d'enregistré, ancienne connexion intacte ; onglet fermé puis retour tardif → connecté ; double retour → un seul échange | `IntervalsAuthorizerTest` | OK |
| Q-054-11 | CA6 : `access_denied` avec un `state` faux → « échec » (le `state` est contrôlé avant l'erreur) ; retour sans tentative en attente ; horloge recalée de plus d'une minute ; tentative remplacée par une nouvelle ; adresse de 100 000 caractères ou illisible | `IntervalsAuthorizerQaTest` (ajouté) | OK |
| Q-054-12 | CA7 : corps exact du formulaire, réponses valide / incomplète / 400 / illisible / hors ligne / délai ; droit insuffisant → jeton révoqué, rien d'enregistré | `IntervalsOAuthClientTest`, `IntervalsAuthorizerTest` | OK |
| Q-054-13 | CA7 cas limites : jeton de 512 caractères accepté, 513 et 7 refusés, jeton avec espace refusé ; nom de 5 000 caractères coupé à 200, nom blanc ignoré ; champs `null` → réponse invalide sans plantage ; `CALENDAR:WRITE` inclut la lecture, `CALENDAR` seul ou `CALENDAR:READX` non | `IntervalsOAuthQaTest` (network, ajouté) | OK |
| Q-054-14 | CA8 : une seule écriture du coffre (`putAll`), un seul mode ; `toString` masqués ; recherche brute du jeton, du nom, du vérificateur et du `state` sur le disque ; export sans jeton ; règles de sauvegarde (coffre exclu) ; après succès, le coffre ne garde ni code ni `state` | `IntervalsAccountOAuthTest`, `DataManagementTest`, `SecretBackupRulesQaTest`, `IntervalsAuthorizerQaTest` (ajouté) | OK |
| Q-054-15 | CA9 : Bearer + athlète `0`, mêmes résultats qu'avec la clé (accueil, Nouvelle séance, pré-calcul passent par la même source) | `IntervalsOAuthSourceTest`, `IntervalsOAuthClientTest` | OK |
| Q-054-16 | CA10 : 401 ou 403 en OAuth → plus aucun appel (un seul appel testé) jusqu'à reconnexion ou test réussi ; bandeau « Connexion à Intervals.icu expirée » + « Se reconnecter » (accueil, et Nouvelle séance par le même `UpcomingStates`), pastille « Expirée » dans les Réglages | `IntervalsOAuthSourceTest`, `HomeUpcomingScreenTest`, `IntervalsSettingsOAuthTest`, `IntervalsOAuthScreenTest`, lecture (`IntervalsSection` → `UpcomingStates`) | OK |
| Q-054-17 | CA11 : confirmation, `DELETE /api/v1/disconnect-app` Bearer, borné (5 s ; 50 ms en test), effacement même hors ligne, caches vidés, texte « Intervals.icu › Réglages › Apps » | `IntervalsAuthorizerTest`, `IntervalsSettingsOAuthTest`, `IntervalsOAuthScreenTest` | OK |
| Q-054-18 | CA12 : « Supprimer toutes mes données » tente la révocation puis efface, jamais bloqué hors ligne | `DataManagementTest`, `IntervalsAuthorizerTest` | OK |
| Q-054-19 | CA13 : nouveau jeton enregistré seulement après échange réussi ; ancien révoqué ou non selon `revokePreviousOnReconnect` (lot 0) | `IntervalsAuthorizerTest` | OK (branche à fixer au lot 0) |
| Q-054-20 | CA14 : release → aucune saisie de clé, clé du coffre effacée avec invitation ; debug → « Clé API (développement) » repliée + avertissement d'accès complet ; un seul mode | `IntervalsAccountOAuthTest`, `IntervalsSettingsOAuthTest`, `IntervalsOAuthScreenTest`, capture `054-cle-retiree-*` | OK |
| Q-054-21 | CA15 : `appScope` + `CoroutineName` `intervals-oauth-exchange` / `intervals-revoke`, `runSuspendCatching`, « Impossible d'enregistrer la connexion » ; `BackgroundScopeGuardTest`, `PackageDependencyGuardTest`, `TestClockGuardTest`, `ProductionClockGuardTest`, `SportCatalogGuardTest`, `NumberUnitSpaceGuardTest` verts ; aucune valeur visuelle en dur | suite complète, lecture, grep | OK |
| Q-054-22 | CA16 (ticket 102) : `about_intervals` après fusion parle du compte connecté et d'une autorisation de lecture du calendrier, sans « clé » : cohérent avec l'OAuth ; logo gardé | `AboutPrivacyTest`, test anti-« clé » du développeur | OK, avec réserve : la phrase exacte du CA16 (« Kerozen est une appli indépendante… marque d'Intervals.icu LTD. ») n'y est pas, la non-affiliation est dite autrement |
| Q-054-23 | CA17 : tutoiement (anti-vouvoiement), cibles ≥ 48 dp, libellés ; captures clair / sombre / 200 % sur 360 dp : non connecté, sans identifiant, en cours, connecté, expirée, échec, clé retirée — aucun texte coupé, boutons pleine largeur, contrastes lisibles (pastilles et bandeaux du design system, `ThemeContrastTest`) | `IntervalsOAuthScreenTest`, `IntervalsOAuthCaptureTest`, relecture des 28 captures `docs/captures/054-*` | OK |
| Q-054-24 | BUG-193 : `data_export_text`, `data_import_text`, `data_wipe_text`, `data_wipe_first_text`, `upcoming_unauthorized`, `upcoming_check_key` parlent de la connexion ; « clé » refusé hors des textes du mode clé API | `IntervalsOAuthScreenTest` (`the word key only appears in key mode texts`) | OK |
| Q-054-25 | CA18 : essai du porteur sur le S25 (Chrome Auth Tab, autre navigateur, refus, onglet fermé, déconnexion) | — | **Non fait** (après le lot 0) |

### 102.2 Remarques de revue
- Correction faite (0607a51) : la sonde du navigateur était recréée à chaque recomposition (paramètre par défaut), ce qui recréait le lanceur ; elle est désormais mémorisée.
- L'activité de retour est exportée (nécessaire) : une autre appli peut lui envoyer une fausse adresse. Sans le bon `state` (43 caractères aléatoires) rien n'est enregistré, mais la tentative en cours est consommée (ADR 008 § 1.5 : « effacée dès le premier retour ») : l'athlète doit relancer la connexion. Accepté par l'ADR ; à revoir seulement si le cas se présente.
- Le code de la saisie de clé reste compilé dans la release (désactivé par `BuildConfig.INTERVALS_API_KEY_ENTRY = false`, R8 non activé) : conforme au CA14 (aucune saisie), pas d'absence physique du code.
- `.github/workflows/release.yml` ne transmet pas encore `INTERVALS_CLIENT_ID` : le build de publication échouera (voulu) tant que le devops ne l'a pas ajouté.

### 102.3 Non vérifié
- Lot 0 (L0-1 à L0-3) et CA18 : flux réel avec Intervals.icu (schéma privé accepté, paramètres de l'échange, portée de `disconnect-app`, durée de vie du jeton, second compte).
- Retour réel par l'intent sur téléphone (tâche du navigateur, `CLEAR_TOP` vers `MainActivity`) : Robolectric seulement.

## 103. R8 sur la version publiée (103) — revue et QA

Branche `build/103-r8` (43c3a29), revue et QA le 04/12/2026. Release construite par la QA : `INTERVALS_CLIENT_ID=fake-qa103 ./gradlew :app:assembleRelease` puis `:app:bundleRelease` seul (comme `release.yml`). Pas d'émulateur ni d'appareil branché pendant la QA : l'essai sur émulateur est celui du devops (fiche 103), l'essai sur le S25 reste au porteur (CA6).

### 103.1 Plan et résultats

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-103-1 | CA1 : release `isMinifyEnabled = true`, `isShrinkResources = true` ; debug inchangé | lecture de `app/build.gradle.kts` ; `minifyReleaseWithR8` présent, aucun équivalent en debug | OK |
| Q-103-2 | CA2 : pas de `-dontobfuscate`, pas de `-keep class app.fuel.** { *; }` ; règles commentées ; `data` / `network` sans règle (commentaire) | lecture ; `configuration.txt` : règles des bibliothèques (Room, kotlinx.serialization, Ktor, OkHttp, DataStore, Tink, Navigation, Compose) et `values()`/`valueOf` des enums (`proguard-android-optimize`) | OK |
| Q-103-3 | Réflexion du code de l'appli hors bibliothèques : aucune `Class.forName`, `simpleName`, `qualifiedName` ; seuls `javaClass.name` du journal `BackgroundErrors` (noms renommés, à retraduire : réserve connue) ; pas de WorkManager | grep `app/`, `data/`, `network/`, `engine/` | OK |
| Q-103-4 | **Garde-fou du plantage trouvé** : tout enum argument d'une route typée a sa règle `-keep enum` | `RouteEnumKeepRulesTest` (ajouté, JVM) : 5 cas verts ; **en négatif**, règle `Sport` commentée → `everyEnumUsedInATypedRouteIsKeptByR8` échoue avec « … sans règle R8 : [app.fuel.engine.Sport] » | OK |
| Q-103-5 | Le test est rejoué quand seul `proguard-rules.pro` change (sinon Gradle et le cache de build de la CI rendent l'ancien résultat vert) | avant correction : règle retirée → `testDebugUnitTest UP-TO-DATE`, vert ; après l'ajout de `proguard-rules.pro` en entrée des tests unitaires (`app/build.gradle.kts`) → test relancé, rouge | OK après correction QA |
| Q-103-6 | CA3 : `assembleRelease` vert (2 min 20 s, `lintVitalRelease` compris), aucun avertissement R8 ; `bundleRelease` seul produit `outputs/mapping/release/mapping.txt` (chemin de l'artefact de `release.yml`) ; `mapping.txt` ignoré par Git (`build/`) | build local, `git check-ignore -v` | OK |
| Q-103-7 | CA4 : saisie de clé API absente de l'APK | `mapping.txt` : aucun cadre (même inline) de `DevKeySection` ni `saveAndTest` hors de la table synthétique `ComposeStackTrace -> $$compose` (clés de groupes Compose, sans code) ; `resources.txt` : les 9 chaînes de la saisie « not reachable » ; dex : 0 occurrence de `DevKeySection`, `IntervalsSettingsKt`, `intervals_dev_key` ; `saveAndTest` reste comme **nom** dans la référence `viewModel::saveAndTest` (métadonnée, pas de code) | OK |
| Q-103-8 | CA4, garde-fou `-checkdiscard` : actif (`configuration.txt`) ; **en négatif**, drapeau `INTERVALS_API_KEY_ENTRY` passé à `true` en release → échec « DevKeySection was not discarded » | build local, drapeau remis | OK pour `DevKeySection` |
| Q-103-9 | Même contrôle sur `saveAndTest` seul (drapeau `true`) ; et `-checkdiscard` sur `testSaved` (utilisée) | build local | **KO** : build vert, méthode inlinée par R8 comptée comme retirée (et listée dans `usage.txt`) → BUG-195 |
| Q-103-10 | CA5 : liste d'essais manuels S25 écrite (11 points) ; essai émulateur du devops (parcours, export/import, notifications, enum de route) | lecture de la fiche | OK |
| Q-103-11 | CA6 : parcours complet en release minifiée sur le S25 | — | **Non fait** (porteur) |
| Q-103-12 | CA7 : tailles avant/après ; APK QA 7 735 093 o, AAB 9 307 993 o (cohérent avec la fiche) | `ls -l` | OK |
| Q-103-13 | CA8 : étape « Construire la release minifiée (contrôle R8) » dans `ci.yml`, identifiant factice limité à l'étape, APK release non publié en artefact ; workflow séparé de `release.yml` (qui lit `secrets.INTERVALS_CLIENT_ID`) : le factice ne peut pas finir dans une publication ; aucun secret ajouté ni affiché | lecture des deux workflows | OK (coût CI à mesurer sur les premiers runs) |

### 103.2 Méthode du garde-fou `RouteEnumKeepRulesTest`
Réflexion sur les classes imbriquées de `Routes` (récursivement, celles qui ont un sérialiseur), puis parcours de leurs **descripteurs kotlinx.serialization** : c'est exactement ce que lit Navigation, qui retrouve la classe d'un élément `SerialKind.ENUM` par `Class.forName(serialName)` (sans le « ? » des nullables). Les arguments imbriqués (listes, classes) sont parcourus. Le test compare à `-keep enum` / `-keepnames enum` actifs de `app/proguard-rules.pro`. Cas complémentaires : le `serialName` de chaque enum est bien le nom de sa classe (un `@SerialName` sur un enum casserait Navigation même en debug) ; chaque `-keep enum` désigne un enum existant (règle périmée) ; la détection trouve un enum nullable et un enum en liste (route d'essai) ; toute destination `composable<…>` / `dialog<…>` / `navigation<…>` du source est une classe de `Routes` (ou un paramètre générique borné par une interface de `Routes`), pour qu'une route déclarée ailleurs ne passe pas sous le contrôle. Choisi plutôt qu'une analyse du source seule : on lit la même information que Navigation à l'exécution, sans dépendre de la forme du code.
## 104. Tests instables `PrecalculationAfterDeleteTest` et Q-055-14 (BUG-194) — revue et QA

Branche locale `fix/194-test-precalculation-instable` (4fcf5ca, depuis `integration/021-kerozen` @ 1743377) + commit de revue. Tests seulement, aucun code de production.

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-194-1 | Cause retrouvée dans la CI : 47322031560 (ligne 305, compte des positions) et 47326799268 essai 1 (ligne 352, profil), même fichier de test que 1743377 | `gh run view --log-failed` (lecture seule) | OK (ligne 305 corrigée dans la fiche) |
| Q-194-2 | Reproduction : 200 ms d'attente bloquante par position et par prévision dans les faux (temporaire) → ancien test en échec (lignes 306 et 332), nouveau test 8/8 | exécution locale, modification non commitée | OK |
| Q-194-3 | Synchronisation : `PassDispatcher` (délègue à `Dispatchers.Default`), `afterPrecalcPass` attend une passe lancée après l'action puis plus aucune en cours ; seule attente : `awaitCondition` (délai maximal, message) | lecture du diff | OK (réserve : compte des tâches, pas des passes, cf. fiche) |
| Q-194-4 | Aucune attente locale ni heure réelle | `TestClockGuardTest` | OK |
| Q-194-5 | Couverture gardée : 8 scénarios, toutes les assertions ; 3 attentes devenues assertions immédiates, `openedHome()` exige les deux séances pré-calculées | lecture du diff | OK (plus strict) |
| Q-194-6 | Stabilité : classe × 30 de suite, `--rerun`, 24 boucles actives saturant les 24 cœurs | `./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.home.PrecalculationAfterDeleteTest' --rerun` | OK, 30/30 |
| Q-194-7 | Q-055-14 : les 3 échecs CI du 02/12 (46956829431, 46959119845, 46959495487) portent sur l'ancien seuil absolu de 100 ms, retiré de la CI par BUG-176 (03/12) ; aucun échec Q-055-14 sur les 16 exécutions CI depuis | `gh run view`, `git show <sha>:<fichier>` | OK (déjà corrigé) |
| Q-194-8 | Rapport au moteur d'avant calculé comme médiane des rapports **par paire** (mesures coup sur coup) au lieu du rapport de deux médianes ; seuil 1,0 inchangé | `ProposalPlainWaterAdviceQaTest` (modifié) | OK |
| Q-194-9 | Q-055-14 × 30, `CI=true`, 24 boucles actives : rapport par paires 0,50 à 0,59, médiane absolue 42 à 105 ms | `CI=true ./gradlew :engine:test --tests 'app.fuel.engine.composition.ProposalPlainWaterAdviceQaTest' --rerun` | OK, 30/30 |
| Q-194-10 | Build complet après `spotlessApply` | `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` | OK : BUILD SUCCESSFUL ; app 2190, data 188, engine 494, network 143 tests, 0 échec (`:app:testDebugUnitTest` relancé avec `--rerun` hors cache : 2190, 0 échec) |

### 104.1 Remarques
- Q-055-14 en local : le seuil absolu d'ENF-9 (100 ms) peut échouer sur un poste saturé (105 ms mesuré une fois sur 30 avec 24 boucles actives) ; il ne tourne pas en CI.
- `savedByExternalId` est collecté deux fois par l'accueil (deux requêtes Room par écriture) : décision d'architecte, sans défaut visible.

### 104.2 Non vérifié
- Stabilité sur la CI GitHub elle-même : à constater sur les prochaines exécutions (aucune relance faite, consigne).

## 105. Ressenti : toucher la réponse choisie l'efface (104) — revue et QA

Branche locale `feature/104-ressenti-effacer-reponse` (0b7ed89, depuis `integration/021-kerozen` @ 3af0c3a) + commit de revue.

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-104-1 | CA1 modèle : sur effort, forme, digestion, choisir sélectionne, une autre remplace, la même retire, puis se rechoisit ; les autres réponses, symptômes et note restent ; hors échelle ⇒ rien | `FeedbackClearTest` | OK |
| Q-104-2 | CA1 ViewModel, « Séance terminée » et modification : un seul point d'entrée (`select` → `choose`) ; retrait en modification enregistré `null` | `HistoryViewModelTest` (2 tests du 104), lecture du diff | OK |
| Q-104-3 | CA1 : choisir puis retirer en « Séance terminée » ⇒ aucune saisie non enregistrée (sortie sans confirmation) | `FeedbackClearQaTest` (ajouté) | OK |
| Q-104-4 | CA1 écran : suite de 8 appuis (dont doubles) ⇒ au plus une réponse sélectionnée par question sur tout l'écran | `FeedbackClearScreenQaTest` (ajouté) | OK |
| Q-104-5 | CA2 création : dernière réponse retirée ⇒ bouton inactif, rappel du 099, `save` sans effet, rien en base | `FeedbackClearScreenTest`, `HistoryViewModelTest` | OK |
| Q-104-6 | CA2 modification : toutes les réponses retirées ⇒ bouton inactif, rappel, saisie « non enregistrée » (sortie confirmée), le ressenti enregistré reste intact | `FeedbackClearQaTest`, `FeedbackClearScreenQaTest` (ajoutés) | OK |
| Q-104-7 | Mort du processus : retrait conservé (création et modification), pas de ré-pré-remplissage, réponse rechoisie ensuite | `HistoryViewModelTest`, `FeedbackClearQaTest` (ajouté) | OK |
| Q-104-8 | Ancien ressenti (avant 034) : forme retirée ⇒ ancien confort seul, non enregistrable ; digestion choisie puis retirée ⇒ ancien confort gardé ; mention « Ancienne échelle » de retour à l'écran | `FeedbackClearTest`, `FeedbackClearQaTest`, `FeedbackClearScreenQaTest` (ajoutés) | OK |
| Q-104-9 | Export puis import d'un ressenti partiellement vidé en modification : questions absentes ou nulles (jamais 0), import identique, fiche « — » | `FeedbackClearQaTest` (ajouté), `FeedbackBackupQaTest` (099) | OK |
| Q-104-10 | CA3 : rôle « bouton radio », état sélectionné, description « Effort : Difficile », action « Retirer la réponse » sur la seule réponse choisie, cible ≥ 48 dp à 100 % et 200 % ; `selectableGroup` gardé | `FeedbackClearScreenTest`, lecture du diff | OK |
| Q-104-11 | CA4 : tests ViewModel (sélection, changement, retrait) et interface (double appui) présents | `HistoryViewModelTest`, `FeedbackClearScreenTest` | OK |
| Q-104-12 | CA5 : fiche et liste inchangées (« — », « Aucun symptôme ») | `FeedbackPartialScreenTest`, `FeedbackScalesTest` (099, verts), `FeedbackClearQaTest` | OK |
| Q-104-13 | Police 200 % : « Gêne légère » sous le dégradé de la barre flottante sur les captures | captures `104-*-200-*.png`, lecture de `SubScreen`/`FloatingBottomAction` | OK : artefact de `performScrollTo` (bord bas de la zone défilante, sous le dégradé de 32 dp) ; la marge de fin rend tout atteignable ; pas de BUG-196 |
| Q-104-14 | Build complet après `spotlessApply` | `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` | OK : BUILD SUCCESSFUL ; app 2215, data 188, engine 494, network 143 tests, 0 échec |

### 105.1 Remarques
- Un ressenti enregistré ne peut pas être supprimé entièrement (tout retirer ⇒ enregistrement impossible, règle du 099).
- Dans un test d'écran, lire l'état tenu par `remember` juste après `performClick` demande un `waitForIdle()` (sinon valeur d'avant la recomposition).

### 105.2 Non vérifié
- Téléphone : double appui réel avec gants, rendu en plein soleil (captures Robolectric seulement).

## 106. Garde-fou de la saisie de clé API par le mapping R8 (BUG-195) — revue et QA

Branche locale `integration/vague5` (f6b99d3) + commit de revue bd3369f. Commandes : `INTERVALS_CLIENT_ID=fake-qa5 ./gradlew :app:assembleRelease --configuration-cache`.

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-195-1 | État commité (drapeau release `false`) | `assembleRelease`, rapport `app/build/reports/apiKeyEntry/release.txt` | OK : vert, « OK : aucun cadre » ; les 3 citations de `DevKeySection` sont dans `ComposeStackTrace -> $$compose:` (l. 486232 et suivantes), ignorées |
| Q-195-2 | Drapeau release basculé à `true` (non commité) | `assembleRelease` | OK : **échec**, 133 cadres dont 14 de `saveAndTest` inlinée ; APK non empaqueté |
| Q-195-3 | AAB | `bundleRelease --dry-run` | OK : `checkReleaseApiKeyEntryAbsent` dans le graphe avant `packageReleaseBundle` |
| Q-195-4 | Cache de configuration et de build | 2 lancements de suite, puis après une modification sans effet sur le mapping | OK : « stored » puis « reused » ; `UP-TO-DATE`, puis `FROM-CACHE` |
| Q-195-5 | Méthode renommée (`saveAndTest` → `saveAndCheck`, non commité) | `assembleRelease` | OK : échec « méthode(s) introuvable(s) » |
| Q-195-6 | Fichier `IntervalsSettings.kt` renommé (propriétaire `IntervalsSettingsKt` changé), drapeau `true` | `assembleRelease` | **KO avant revue** : les 122 cadres de `DevKeySection` (nouveau propriétaire) n'étaient plus vus ; seul `saveAndTest` faisait encore échouer. Corrigé (bd3369f) : échec « introuvable(s) chez leur propriétaire » |
| Q-195-7 | Classe `IntervalsSettingsViewModel` renommée | `assembleRelease` | OK après bd3369f : échec « introuvable(s) chez leur propriétaire » |
| Q-195-8 | Docs et règles | lecture de `proguard-rules.pro`, `deploiement.md`, `ci.yml`, `release.yml`, fiche 103 | OK : `-checkdiscard` retiré avec renvoi, `usage.txt` n'est plus présenté comme une preuve |

### 106.1 Remarques
- Limites acceptées : liste des méthodes tenue à la main ; `@file:JvmName` changerait le propriétaire sans renommer le fichier (non utilisé) ; dépend du format du mapping R8 (à revérifier par Q-195-2 à chaque montée majeure d'AGP).

## 107. Texte du plafond conseillé « à pied » (BUG-196) — revue et QA

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-196-1 | Texte exact, U+00A0 avant « g/h » | lecture des octets de `strings_engine.xml` (`C2 A0`) | OK |
| Q-196-2 | Plus aucun « en course » ambigu affiché | recherche dans `app/src/main` | OK : aucune occurrence ; seule restante un KDoc de `engine` (non affiché) |
| Q-196-3 | Moteur inchangé | diff de `engine/src/main` contre `develop` | OK : aucun fichier |
| Q-196-4 | Tests | `SessionCarbsSoftCapAppTest`, `NumberUnitSpaceGuardTest` | OK (passage complet) |

## 108. Séances enregistrées de l'accueil partagées par `shareIn` (105) — revue et QA

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-105-1 | CA1 : `shareIn(…, WhileSubscribed(STOP_TIMEOUT_MS), replay = 1)`, un seul `savedIntervalsSessions(clock)` dans `HomeViewModel`, trois lecteurs | lecture du diff, `grep` | OK |
| Q-105-2 | CA2 : KDoc et commentaires | lecture | OK |
| Q-105-3 | CA3 : contre-épreuve `stateIn(…, emptyMap())` | modification temporaire, `SavedSessionsSharedAtOpeningTest` | OK : le test échoue (l. 203) ; vert avec `shareIn` |
| Q-105-4 | CA5 : `PrecalculationAfterDeleteTest` inchangé hors KDoc | `git show b3df356` | OK : 6 lignes de commentaire seulement |
| Q-105-5 | CA5 : stabilité | `PrecalculationAfterDeleteTest` + `SavedSessionsSharedAtOpeningTest`, `--rerun` × 30 | OK : 30/30 |
| Q-105-6 | CA4, CA6 : rien de visible, suite complète | passage complet | OK |

## 109. Supprimer un ressenti enregistré (106) — revue et QA

Décisions du porteur appliquées pendant la revue (04/12/2026) : boîte à titre seul (1acf77a), aucun message après la suppression, lien de suppression sur la fiche (CA8, 8ce0192).

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-106-1 | CA1 : bouton seulement en modification (absent à la première saisie, fiche sans ressenti, « Séance terminée ») | `FeedbackDeleteScreenTest` | OK |
| Q-106-2 | CA2 : style `Danger`, boîte « Supprimer ce ressenti ? » sans message, « Annuler » / « Supprimer », 48 dp à 100 % et 200 % ; « Annuler » ne supprime rien | `FeedbackDeleteScreenTest` (assertion de la boîte mise à jour : seulement titre et deux boutons) | OK |
| Q-106-3 | CA3 de bout en bout : fiche ⇒ « Modifier » ⇒ supprimer ⇒ retour sur la fiche « Ajoute ton ressenti », séance gardée, aucun toast | `FeedbackDeleteNavQaTest` (ajouté) | OK |
| Q-106-4 | CA3 ViewModel et dépôt : ressenti entier supprimé, saisie vidée, double suppression sans effet, autres ressentis intacts | `HistoryViewModelTest`, `SessionFeedbackSaveTest` | OK |
| Q-106-5 | CA4 : 104 et 099 inchangés | diff, tests `FeedbackClear*`, `FeedbackPartial*` | OK |
| Q-106-6 | CA5 : export / import après suppression ; mort du processus pendant la boîte | `DataBackupTest`, `FeedbackDeleteScreenTest` | OK |
| Q-106-7 | CA6 : captures clair / sombre / 200 %, 360 dp | `FeedbackDeleteCaptureTest` → `docs/captures/106-*.png` (non versionnées) | OK : rien de coupé, boîte à titre seul |
| Q-106-8 | Cohérence des textes avec les autres suppressions | lecture de `strings_history.xml`, `strings_session_edit.xml`, `strings_products.xml` | OK : « Supprimer … ? » / « Annuler » / « Supprimer » |
| Q-106-9 | CA8 : lien « Supprimer le ressenti » sur la fiche, à gauche de « Modifier », seulement avec un ressenti ; même boîte ; annulation ; suppression sur place sans message ni sortie | `FeedbackDeleteRecordTest` (6, ajouté avec CA8) | OK |
| Q-106-10 | CA8 à 200 % sur 360 dp | `FeedbackDeleteRecordTest`, captures `106-fiche-*` | OK : liens empilés sous le titre, entiers, ≥ 48 dp |

### 109.1 Non vérifié
- Téléphone : rendu réel, gants (captures Robolectric seulement).

### 109.2 Passages complets et instabilité (BUG-197)
- `./gradlew :app:testDebugUnitTest --rerun` × 9 de suite sur `integration/vague5` (2227 tests) : 9/9 vertes ; `OnboardingFlowTest` (« Dispatchers.Main is used concurrently with setting it », vu 2 fois par le développeur du 106) non reproduit, ni en 8 exécutions ciblées. Fiche BUG-197 ouverte avec le diagnostic (non corrigé).

## 110. Fabrique unique des ViewModels et `RealAppRule` (BUG-197, ADR 012) — revue et QA

Branche locale `integration/vague6` (f65b261), worktree de QA. Revue et QA en une passe (07/12/2026).

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-197-1 | CA1 : 19 fabriques migrées, mêmes ViewModels, mêmes dépendances, mêmes clés, même portée | lecture du diff ligne à ligne (`FuelApp` 2, `StartSession` 1, `HomeGraph` 2, `HistoryGraph` 4, `ProductsGraph` 2, `SettingsGraph` 3, `SessionGraph` 2, `FuelingGraph` 2, `LiveGraph` 1) ; `grep` de `viewModel(`, `by viewModels`, `viewModelFactory`, `initializer`, `ViewModelProvider` dans `app/src/main` | OK : arguments identiques (commentaires compris), `createSavedStateHandle()` toujours sur les `CreationExtras` de l'entrée, type réifié inchangé ⇒ même clé de `ViewModelStore` ; `MainActivity` passe par `appViewModelFactory` ; aucune autre fabrique |
| Q-197-2 | CA1 : crochet sans effet en production | lecture `AppContainer`, `ScreenViewModels.kt` ; lint | OK : `{}` par défaut, aucune référence gardée ; `@set:VisibleForTesting` (écart 1) ; lint sans alerte sur les fichiers modifiés |
| Q-197-3 | CA2 : ordre arrêt → `resetMain` | contre-épreuve temporaire : `resetMain` déplacé avant `stopAll` | OK : `RealAppRuleTest` cas 2 et 3 échouent (« expected not same » : reprise sur le fil principal après `resetMain`) ; le cas 7 (200 tours) ne le voit pas, il ne vérifie pas le fil de reprise (remarque) |
| Q-197-4 | CA2 : pas d'attente réelle | `TestClockGuardTest`, lecture de `RealAppRule` / `ViewModelTracker` | OK : attente par `awaitCondition` seulement ; `System.nanoTime` (permis) dans le cas 6 pour mesurer le délai |
| Q-197-5 | CA4 : garde-fou de source, exemples fautifs réels | temporaire : `RealAppRule` retirée de `FuelAppTest` ; `viewModelFactory { }` ajouté dans `StartSession.kt` | OK : deux échecs nommant fichier et ligne (`FuelAppTest.kt:50 : FuelApp( sans RealAppRule`, `StartSession.kt:175 : viewModelFactory { hors de ScreenViewModels.kt`) |
| Q-197-6 | Contrôle d'ordre à l'exécution | temporaire : `TabStackQaTest` avec `RealAppRule` en `order = 9`, Compose en `order = 0` | OK : 6/6 échouent avec « RealAppRule doit englober la règle Compose (order plus petit) ; activité(s) encore vivante(s) à l'arrêt : ComponentActivity » (écart 2 utile : sans le moniteur d'androidx.test, l'activité créée avant la règle ne serait pas vue) |
| Q-197-7 | Garde-fou : règle instanciée sans `@get:Rule` | temporaire : `QaProbeGuardTest` (`private val realApp = RealAppRule()` + `MainScaffold()`) | **KO** : garde-fou vert, test vert sans protection ⇒ **BUG-199** (mineur) |
| Q-197-8 | CA3 : 16 classes migrées, en-têtes seulement | diff des 16 fichiers ; `grep` de `MainDispatcherRule(` / `ViewModelTracker(` | OK ; `OnboardingFlowTest` : `RealAppRule(UnconfinedTestDispatcher())` + `realApp.track` ; `ThemeColorsCaptureTest` : `closeAfterStop(database::close)` (écart 3) |
| Q-197-9 | Classes de captures migrées | `FUEL_CAPTURES_DIR` posé, `ThemeColorsCaptureTest` + `NavigationShellCaptureTest` | OK : 7/7, 34 images |
| Q-197-10 | CA5 : témoins | `RealAppRuleTest` (8 tests dont les 7 cas) | OK, ~7 s |
| Q-197-11 | ADR 011 / dépendances de paquets | `ScreenViewModels.kt` dans `navigation/` (racine de composition) ; `PackageDependencyGuardTest` | OK |
| Q-197-12 | CA6 : passes complètes `:app:testDebugUnitTest --rerun` | voir tableau ci-dessous ; recherche de « concurrently », `UncaughtExceptionsBeforeTest`, « Exception in thread », « already-closed », `<failure`, `<error` dans les XML | OK : 5/5 vertes, aucune trace |
| Q-197-13 | CA7, CA9 | vérification finale (ci-dessous) ; `grep @Ignore` sur le diff | OK |
| Q-197-14 | CA8 : règle dans la stratégie de test | § 1.2 « Coroutines arrêtées avant la fin du test » | Fait par la QA |
| Q-197-15 | ADR 012 à jour des écarts | section « Mise en œuvre » ajoutée | Fait par la QA |

| Passe | Conditions | Tests (ignorés) | Échecs / erreurs | Traces | Durée |
|---|---|---|---|---|---|
| 1, 2 | machine seule | 2251 (163) | 0 / 0 | aucune | 56 s, 54 s |
| 3, 4 | sous charge : 22 fils de calcul occupés en continu (24 cœurs logiques) | 2251 (163) | 0 / 0 | aucune | 82 s, 80 s |
| 5 | vérification finale (`--rerun-tasks`, avec le test ajouté au § 111) | 2252 (163) | 0 / 0 | aucune | — |

### 110.1 Remarques (sans correction)
- Les enfants d'`appScope` sont relevés **une fois**, au début de l'arrêt : une coroutine lancée dans `appScope` pendant l'arrêt (par un `finally` de ViewModel) ne serait pas attendue. Aucun cas dans le code actuel ; risque résiduel à garder en tête.
- `ThemeColorsCaptureTest` : `resetProductionProfile()` (captures seulement) tourne maintenant dans `@After`, donc **avant** l'arrêt des ViewModels ; sans effet constaté (7/7).
- `app/src/androidTest` hors du garde-fou (aucun test instrumenté n'y compose l'appli réelle).

## 111. Renforts du lien « Supprimer le ressenti » (107) — revue et QA

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-107-1 | CA1 : disposition annoncée (« Supprimer le ressenti » au-dessus de « Modifier », alignés à gauche) | contre-épreuve temporaire : ordre des deux liens inversé dans `SectionHeader` | OK : le test « at 200 percent… » échoue (« au-dessus »), ainsi que le test à 100 % et `KitComposeTest` (« corail à gauche ») |
| Q-107-2 | CA1 : le test dépend bien du rendu `NATIVE` | temporaire : `@GraphicsMode(NATIVE)` retiré de la méthode | OK : échec (« au-dessus ») : en `LEGACY` les liens restent côte à côte |
| Q-107-3 | CA1 : texte coupé détecté | temporaire : `maxLines = 1`, ellipse et largeur max 96 dp sur le texte de `HeaderLink`, assertion de disposition neutralisée | OK : échec « « Supprimer le ressenti » sans ellipse » ; sans neutralisation, l'assertion de disposition échoue d'abord |
| Q-107-4 | CA2 : `KitComposeTest`, 3 tests (`NATIVE`) | exécution ; lecture | OK. Sans `NATIVE` ils passent aussi : leurs assertions (ordre, rôle, ≥ 48 dp, couleurs, positions identiques) ne dépendent pas de la largeur du texte |
| Q-107-5 | CA3 : boîte oubliée quand le ressenti disparaît | temporaire : `LaunchedEffect` vidé | OK : « the confirmation is forgotten… » échoue (« la boîte ne se rouvre pas ») |
| Q-107-6 | CA3 sans casser le CA5 du 106 (mort du processus) | lecture : `SessionRecordUi()` part de `loading = true`, `stateIn` initial identique ; contre-épreuve avec la clé de la fiche (`record?.feedback == null`) | OK : avec la clé naïve, « survives the record reloading » échoue ; correctif livré vert |
| Q-107-7 | Mort du processus puis rechargement réel de la fiche | **ajouté** : `FeedbackDeleteRecordTest` « after process death the record reloads and the restored confirmation stays » (`StateRestorationTester`, fiche restaurée en chargement puis même séance) | OK ; échoue avec la clé naïve (vérifié) : seul test qui couvre restauration **et** chargement ensemble |
| Q-107-8 | CA4 : rien de visible, suite complète | passages complets du § 110 | OK |
| Q-107-9 | Autres tests « à 200 % » sans `NATIVE` | recensement (point de revue du développeur, demande du chef de projet) | 17 tests concernés (+ 1 fragile) ⇒ **BUG-198** ; règle ajoutée au § 1.2 |

### 111.1 Vérification finale (vague 6)
`./gradlew spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : vert (app 2252 dont 163 ignorés, data 190, engine 494, network 143) ; `INTERVALS_CLIENT_ID=fake-qa6 ./gradlew :app:assembleRelease` : vert.

### 111.2 Non vérifié
- Téléphone (rendu réel, police 200 %) : captures et Robolectric seulement.

## 112. Rendu `NATIVE` et écran 360 × 780 dp par défaut (BUG-198, option B) — réalisation

Branche locale `fix/198-rendu-natif` (base e3c5b96). Règles : § 1.2 « Rendu et écran des tests Compose ».

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-198-1 | CA1 : `graphicsMode=NATIVE` et `qualifiers=w360dp-h780dp` commentés ; aucun `LEGACY` ; aucune valeur `qualifiers = "+…"` (cumul) | lecture, recherche | OK ; deux valeurs partielles sans `+` (`"xxhdpi"` dans `ProductEditorDialogQaTest`, `"notnight"` dans `ThemeJQaTest`) remplacent le défaut comme avant : inchangées |
| Q-198-2 | Classes qui changent de résultat avec le nouvel écran | passage complet après la seule configuration | 11 échecs : les 5 attendus (`SessionCarbsSoftCapAppTest`, `ResultScreenTest` ×2, `HistoryQaScreensTest`, `AccessibilityAuditTest`) et 6 nouveaux par délai de 60 s (`ScheduleScreenJQaTest` 1, `ScheduleScreenJTest` 2, `ScheduleScreenTest` 1, `ProductStockScreenTest` 2) ; `FuelingScreenTest`, `FuelingResetQaTest`, `NewSessionFlowTest` (rouges dans l'étude en `NATIVE` seul) verts ; aucune autre classe ne change |
| Q-198-3 | Cause des 6 nouveaux : piège du § 59.1 / 66.1 (dialogue à champ jamais « au repos » sur 360 dp) | sonde temporaire : `AlertDialog` Material 3 nu + `OutlinedTextField`, sans code de l'appli, sur 360 dp | bloque aussi (60 s) ⇒ Robolectric, pas l'appli ; écran nommé `TestScreens.DIALOG_WITH_FIELD` (320 × 780 dp) sur ces 6 méthodes |
| Q-198-4 | CA4 : contre-épreuves (mutations temporaires du code de l'appli, retirées) | voir tableau ci-dessous | OK : chaque test visé échoue |
| Q-198-5 | CA5 : témoin `RenderingDefaultsTest` | ligne `graphicsMode` retirée ; ligne `qualifiers` retirée | rouge « « Composer le ravito » large de 18.0.dp » ; rouge « largeur … expected 360 but was 320 » ; remis, vert |
| Q-198-6 | CA6 : garde-fou `NoLegacyGraphicsGuardTest` | exemples fautifs (5) et valides dans le test ; `@GraphicsMode(…Mode.LEGACY)` ajouté à `LiveDueCardScreenTest` | rouge « LiveDueCardScreenTest.kt:29 : rendu GraphicsMode LEGACY » ; remis |
| Q-198-7 | CA2 : passes complètes `:app:testDebugUnitTest --rerun --profile` | poste local (24 cœurs), conditions non isolées (autres travaux en cours sur le poste) | 2 257 tests (163 ignorés), 0 échec, 2 passes ; tâche de test 53,2 s et 56,7 s (référence 49–52 s) |
| Q-198-8 | CA8 : `app/src/main` non modifié | `git diff --stat` | OK |
| Q-198-9 | CA2 : `./gradlew test` ; vérification complète (spotless, lint, tests des 4 modules, assemblage debug) | Gradle | vert ; `test` ne lance que les variantes debug dans ce projet (pas de `testReleaseUnitTest`) |

Contre-épreuves (CA4) :

| Fichier | Mutation temporaire | Échec constaté |
|---|---|---|
| `SessionCarbsSoftCapAppTest` | `InfoBlock` : texte limité à 2 lignes avec ellipse | « texts are not cut… » : « tronqué (…) » |
| `HomeSessionsQaTest` | sous-titres (héros, `SegmentedItem`, ligne sport · durée du détail) sur une ligne, ellipse, 60 dp max | les **10** tests rouges (« rogné : « Vélo · dans 50 min » », « Vélo · 1 h 00 ») ; même mutation avec `graphicsMode=LEGACY` : les 10 **verts** (preuve qu'ils étaient vides) |
| `LiveDueCardScreenTest` | « À prendre » limité à 40 dp ; compte à rebours avec retour à la ligne, sans réduction automatique | « −1:05:00 » : 2 lignes au lieu d'une ; « À prendre » : 4 lignes |
| `ResultScreenTest` BUG-117 | totem placé avant les avertissements de santé | « at 200 percent… » : « chaleur sous le totem » (avertissement 2504 px, totem 1308 px) ; aussi « safety block comes first… » |
| `ResultScreenTest` CA5 | `SegmentRow` : élément de fin placé au début du texte (aligné à gauche) | « at 200 percent » : « valeur non alignée à droite » (429 px au lieu de 984) ; aussi « at 100 percent » |
| `FuelingJScreenTest` CA5 | (a) jauges en `Row` à 200 % ; (b) jauge compacte forcée (`ShapeGauge`) | (a) « Sodium » hors écran ; (b) « jauge pas en ligne » (100 × 248 dp) |
| `PlanProductsSettingTest` CA6 | `fittingCount` ignore la largeur (repli au seul plafond) | « 0 cachée(s), le plafond seul en cache 0 » |

### 112.1 Remarques
- `FuelingJScreenTest` CA5 : la jauge « en ligne » de cet écran ne remplit pas la largeur (forme puis texte, ≈ 234 dp à 200 %) ; le seuil « ≥ 300 dp » de `HistoryJScreensTest` CA7 ne s'y applique pas. Le test vérifie « plus large que haute » (la jauge compacte est une colonne de 100 dp) et l'empilement des trois jauges. Ce n'est pas un défaut de l'appli.
- `HistoryQaScreensTest` : pas de contre-épreuve dédiée (correction du banc, la vérification ≥ 48 dp est inchangée) ; faite par la QA au § 113.
- Durée : 53,2 et 56,7 s, dans « référence + 10 % » pour la référence haute (52 s → 57,2 s), au-dessus pour la basse (49 s → 53,9 s) ; mesure en conditions non isolées, à reprendre par la QA sur poste calme.

### 112.2 Non vérifié
- Téléphone : sans objet (configuration des tests seulement).

## 113. Vague 7 (BUG-198, BUG-199) — revue et QA

Branche locale `integration/vague7` (3ef60d8 = e3c5b96 + `fix/199-garde-fou-realapprule` + `fix/198-rendu-natif`), worktree de QA. Revue et QA en une passe. Règles relues et complétées : § 1.2 « Rendu et écran des tests Compose ».

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-V7-1 | Aucun fichier de `app/src/main` (ni `data`, `engine`, `network`) modifié | `git diff --stat e3c5b96..HEAD` | OK : seulement `app/src/test`, `robolectric.properties` et `docs/` |
| Q-V7-2 | `SessionCarbsSoftCapAppTest` : le `verticalScroll` ajouté reproduit l'écran réel | lecture de `SubScreen` (écrans Résultat et Ravito : `verticalScroll` puis marge horizontale `screenMargin`) | OK : même pile ; l'assertion (`textDefects()` : largeur, hauteur, ellipse, mot coupé) est inchangée. Sans défilement le banc bornait la hauteur du dernier bloc (faux « déborde en hauteur ») |
| Q-V7-3 | `ResultScreenTest` BUG-117 | comparaison avant / après | Plus fort : même ordre vertical, sur bornes non rognées, plus « avertissement et totem non vides » |
| Q-V7-4 | `ResultScreenTest` CA5 | comparaison | Plus fort : avant, `bounds(…).right <= rootWidth` sur bornes rognées (toujours vrai) ; après, deux lignes (« Durée », « Indice d'intensité ») : valeur au bord droit du contenu de sa ligne (± 1 px), à droite de son libellé, valeur et libellé entiers dans l'écran, bords droits égaux |
| Q-V7-5 | `ResultScreenTest` CA6, `NewSessionFlowTest`, `AccessibilityAuditTest` | comparaison | Identiques plus `performScrollTo()` avant le clic / l'affichage : même vérification |
| Q-V7-6 | `HistoryQaScreensTest` : cible amenée dans la zone visible avant la mesure 48 dp | lecture ; contre-épreuve dédiée (ci-dessous) | Pas affaibli : seuil et liste des nœuds inchangés ; le rognage ne peut que réduire une zone, donc le défilement ne peut pas masquer une cible trop petite (un `performScrollTo` raté laisse la zone rognée ⇒ rouge, pas vert) |
| Q-V7-7 | `FuelingJScreenTest` CA5 : écart à l'avis (« ≥ 300 dp » remplacé par « plus large que haute » et « l'une sous l'autre ») | lecture de `GaugesBlock` / `ShapeGauge` ; contre-épreuve | Écart **accepté** : la jauge en ligne fait ≈ 234 dp (pas de `fillMaxWidth`), « ≥ 300 dp » rendrait rouge un écran conforme ; le critère distingue bien jauge compacte (colonne 100 dp) et jauge en ligne. **Trou trouvé et comblé** : rien ne vérifiait que chaque jauge tient entière dans la largeur (`assertIsDisplayed` se contente d'une partie visible) ⇒ assertion ajoutée « jauge hors écran » (bornes non rognées) |
| Q-V7-8 | `PlanProductsSettingTest` CA6 | comparaison | Plus fort : bornes non rognées pour « dans sa rangée » (avant : `boundsInRoot` rognées) et repli **faute de place** exigé (plus de pastilles cachées que le seul plafond). Dépend des mesures de texte du rendu `NATIVE` (police embarquée par Robolectric) : à surveiller si la CI Linux diverge, aucun écart constaté à ce jour |
| Q-V7-9 | `TestScreens.DIALOG_WITH_FIELD` (320 × 780 dp sur 6 méthodes) | sonde temporaire `QaDialogProbeTest` : `AlertDialog` Material 3 nu, sans code de l'appli | champ à 360 dp : **bloque** (`AppNotIdleException`, « did not get idle after 167 501 attempts in 60 SECONDS ») ; champ à 411 dp : bloque ; champ à 320 dp : vert (4,7 s) ; dialogue sans champ à 360 dp : vert. Piège de Robolectric / Material 3, pas de l'appli. Les 6 méthodes sont des tests de comportement (saisie, achat, marque « modifié », état vide) sans vérification de disposition « 360 dp » : le contournement ne masque rien. Limite consignée au § 1.2 : un dialogue à champ ne peut pas être vérifié en disposition sur 360 dp sous Robolectric |
| Q-V7-10 | Garde-fous nouveaux | relecture | `NoLegacyGraphicsGuardTest` : formes qualifiée, importée et `@GraphicsMode(LEGACY)` couvertes ; ne lit que les `.kt` (aucun autre source de test aujourd'hui) et pas `build.gradle.kts` (une propriété système `robolectric.graphicsMode` y serait prioritaire sur le défaut, mais le témoin la verrait). `RealAppRuleGuardTest` : voir BUG-199 |
| Q-V7-11 | Vérification complète | `spotlessApply` (aucun changement) puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` ; `INTERVALS_CLIENT_ID=fake-qa7 ./gradlew :app:assembleRelease` | vert : app 2 257 (163 ignorés), data 190 (1), engine 494, network 143, 0 échec ; release assemblée |
| Q-V7-12 | CA2 de BUG-198 : durée | 3 passes `:app:testDebugUnitTest --rerun --profile`, poste calme (charge CPU ≈ 9 % au repos, aucun autre build) | 3 × vert (2 257 / 163 / 0) ; tâche de test **54,2 s, 54,5 s, 55,6 s** (commande 60 à 62 s). Voir 113.2 |

Contre-épreuves rejouées (mutations temporaires, toutes retirées ; `git status` propre ensuite) :

| Cible | Mutation | Échec constaté |
|---|---|---|
| `RenderingDefaultsTest` | ligne `graphicsMode=NATIVE` retirée | « « Composer le ravito » large de 18.0.dp : rendu NATIVE attendu » |
| `RenderingDefaultsTest` | ligne `qualifiers=w360dp-h780dp` retirée | « largeur de l'écran par défaut … expected:<360> but was:<320> » |
| `NoLegacyGraphicsGuardTest` | `LiveDueCardScreenTest` : `import …GraphicsMode.Mode.LEGACY` + `@GraphicsMode(LEGACY)` (forme importée, autre que celle du développeur) | 2 violations nommées : `LiveDueCardScreenTest.kt:26` (import) et `:31` (annotation) |
| `RealAppRuleGuardTest` (BUG-199) | sonde `navigation/QaProbeGuardTest.kt` : `private val realApp = RealAppRule()`, `@get:Rule val composeRule`, `setContent { MainScaffold() }` | « QaProbeGuardTest.kt:15 : RealAppRule sans @get:Rule(order = 0) » |
| `HistoryQaScreensTest` (dédiée) | (1) puce « Période : Tout » (dernière de la rangée défilante, hors écran) fixée à 40 dp de haut | **vert** : Compose élargit la zone de toucher de tout cliquable à 48 dp (`ViewConfiguration.minimumTouchTargetSize`) ; la mutation n'atteint pas la zone mesurée |
| `HistoryQaScreensTest` (dédiée) | (2) même puce à 40 dp **et** taille minimale de toucher mise à zéro pour elle seule (`LocalViewConfiguration`) | « liste (sombre) : « Période : Tout » haut de 40.0.dp » : la puce hors écran est bien mesurée après défilement |
| `FuelingJScreenTest` CA5 (assertion ajoutée) | colonne des jauges décalée de 150 dp vers la droite (`Modifier.offset`) | « jauge hors écran : Rect.fromLTRB(166.0, 327.0, 400.0, 429.0) (écran 360 px) » ; les autres assertions du test (affichée, plus large que haute, l'une sous l'autre) restaient **vertes** sous cette mutation |

### 113.1 Correction faite par la QA
- `FuelingJScreenTest` CA5 : assertion « chaque jauge entière dans la largeur de l'écran » (bornes non rognées). Vert ; contre-épreuve ci-dessus.
- § 1.2 relu (CA7 de BUG-198) : ajouts sur `assertIsDisplayed` (partie visible seulement), sur les zones de toucher élargies à 48 dp par Compose (conséquence pour les contre-épreuves), mutation « du code de l'appli » consignée avec son message, piège du dialogue à champ précisé (360 et 411 dp, dialogue sans champ non concerné, usage réservé aux méthodes qui en ouvrent un, pas de vérification de disposition « 360 dp » possible pour ces dialogues).

### 113.2 Durée (CA2 de BUG-198)
- Référence de l'étude, même poste : 51,7 / 49,0 / 48,8 / 49,3 s (moyenne 49,7 s ; « 49-52 s »). Vague 7 : 54,2 / 54,5 / 55,6 s (moyenne 54,8 s), soit **+10 %** sur la moyenne de référence, **+5 %** sur la référence haute (52 s), **+12 %** sur la basse (49 s). Le développeur avait relevé 53,2 et 56,7 s en conditions non isolées.
- Somme des durées par classe : 170,4 s (référence de l'étude 168 s) : le temps de calcul des tests est inchangé ; l'écart de durée de la tâche tient à la répartition des classes entre les 4 JVM de test et à leur démarrage, pas au rendu.
- Lecture : le CA2 (« ≤ référence + 10 % ») est tenu de justesse selon la référence retenue ; **à trancher** par le chef de projet (accepter, ou relever la référence à ≈ 55 s pour les vagues suivantes).

### 113.3 Non vérifié
- CI GitHub (runner Linux) : non lancée (rien n'est poussé) ; en particulier la stabilité des comptes de pastilles de `PlanProductsSettingTest` CA6 sous rendu natif Linux.
- Téléphone : sans objet (configuration des tests seulement).

## 114. « Composer le ravito » en paysage (BUG-200) — réalisation

Branche locale `fix/200-ravito-paysage` (base develop 0e89052). Correction : jauges épinglées seulement si la fenêtre fait au moins 480 dp de haut (`FuelingGaugeModel.PIN_MIN_WINDOW_HEIGHT_DP`), en plus de la règle de police existante. Écran nommé ajouté : `TestScreens.PHONE_LANDSCAPE` (`w780dp-h360dp-land`).

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-200-1 | Fonction pure : épinglé si police < 115 % **et** hauteur ≥ 480 dp ; bornes 479 / 479,9 / 480 ; 384 et 360 dp ; 200 % en fenêtre haute / basse ; hauteur 0 (pas encore mesurée) ⇒ la police seule décide | `FuelingGaugeModelTest` | OK |
| Q-200-2 | Paysage 100 % : zone défilante ≥ 150 dp ; plan vide, « Proposer un plan », « + » d'une ligne, « Réinitialiser » (≥ 48 dp), ajout d'un produit atteints par `performScrollTo()` et cliqués ; « Enregistrer » entier dans l'écran (bornes non rognées) | `FuelingLandscapeTest` | OK |
| Q-200-3 | Paysage 100 % : jauges trois de front (même haut, côte à côte, bornes non rognées) et non épinglées (titre hors écran en bas du contenu) | `FuelingLandscapeTest` | OK |
| Q-200-4 | Portrait 360 × 780 dp, 100 % : jauges toujours épinglées (titre et trois jauges visibles en bas du contenu) | `FuelingLandscapeTest` ; `FuelingJScreenTest` (CA5, 200 %) inchangé | OK |
| Q-200-5 | Paysage 200 % : zone défilante ≥ 100 dp, jauges en ligne, « Réinitialiser » et produits atteints, « Enregistrer » entier | `FuelingLandscapeTest` | OK |
| Q-200-6 | Plan modifié non enregistré conservé à la recréation, en paysage (`StateRestorationTester` ; `RuntimeEnvironment.setQualifiers` recrée l'activité de test sans son contenu Compose : « No compose hierarchies found ») ; `FuelingResetQaTest` rotation vert | `FuelingLandscapeTest`, `FuelingResetQaTest` | OK |
| Q-200-7 | Vérification complète | `spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` | vert : app 2 266 (165 ignorés dont les 2 captures), data 190 (1), engine 494, network 143, 0 échec ; aucun avertissement lint nouveau |

Contre-épreuves (mutations temporaires de `FuelingScreens.kt`, retirées) :

| Mutation | Échec constaté |
|---|---|
| Ancienne règle : hauteur ignorée (`pinGauges(fontScale, 0f)`) | 3 tests paysage 100 % rouges : « zone défilante de 0.0.dp (au moins 150 dp attendus) » ; « Semantic Node has no parent layout with a Scroll SemanticsAction » (jauges épinglées) ; rotation : « ComposeTimeoutException: Condition still not satisfied after 10000 ms » (ajout du produit inatteignable). Portrait 100 % et paysage 200 % verts (attendu : la police seule les décidait déjà) |
| Disposition des jauges liée à l'épinglage (`if (pinned)` au lieu de `if (!inline)`) | « jauges trois de front » rouge : « The component with ContentDescription contains 'Eau,' … is not displayed! » (jauges compactes empilées) |

Captures : `FuelingLandscapeCaptureTest` (`200-paysage-{100,200}-{haut,plan,produits}-{clair,sombre}.png`, 780 × 360 dp xxhdpi), ignoré sans `FUEL_CAPTURES_DIR`.

### 114.1 Non vérifié
- Téléphone (S25 en paysage, 100 % et 200 %) : à faire par le porteur avant fusion (CA6). Sous Robolectric la fenêtre n'a pas de barres système : la hauteur utile du S25 est un peu plus faible (≈ 330 à 360 dp), toujours sous le seuil.
- Passage portrait → paysage dans la même composition : non simulé (voir Q-200-6) ; la règle lit la hauteur à chaque composition (`LocalWindowInfo`), donc suit le changement.
- Autres écrans en paysage : lecture du code seulement (aucun autre `SubScreen(header = …)`), voir la fiche.

## 115. « Composer le ravito » en paysage (BUG-200) — revue et QA

Branche locale `fix/200-ravito-paysage` (1702142 sur develop 0e89052), revue de code et QA en une passe.

### 115.1 Revue
- `pinGauges(fontScale, windowHeightDp)` : fonction pure, seuil nommé (480 dp, hauteur « compacte » Material) ; hauteur ≤ 0 ⇒ la police seule décide (pas de saut en portrait si la mesure arrive après la première composition ; en paysage, au pire une image épinglée avant la mesure).
- Source : `LocalWindowInfo.current.containerSize` (taille de la fenêtre, barres système comprises puisque l'appli est bord à bord) : S25 en paysage ≈ 384 dp, sous le seuil ; écran partagé en portrait (≈ moitié de l'écran) ⇒ jauges non épinglées, ce qui est souhaitable ; tablette / pliable ouvert ⇒ épinglées. Pas de `configChanges` au manifeste : la rotation recrée l'activité, et la valeur est un état Compose relu à chaque composition (vérifié par Q-200-8).
- Portrait 100 % et 200 % strictement inchangés : avant, `GaugesBlock` calculait `pinned = !inline` ; maintenant `pinned` (marge haute) vient de l'appelant et la disposition de `inline` seul. En portrait ≥ 480 dp les deux valeurs coïncident comme avant.
- Tests du dev : aucun test existant affaibli (seul changement : `pinGauges(x)` → `pinGauges(x, PORTRAIT)`), assertions sur bornes non rognées (§ 1.2), zone défilante mesurée, clics vérifiés par l'état du ViewModel.

### 115.2 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-200-8 | La hauteur de fenêtre change dans la même composition (780 → 360 → 780 dp, `LocalWindowInfo` substitué) : jauges épinglées → dans le défilement → de nouveau épinglées ; plan non enregistré conservé ; « Enregistrer » entier (ajout QA) | `FuelingLandscapeTest` « the pinning follows a window height change… » | OK |
| Q-200-9 | Autres sous-écrans en paysage (essai temporaire, non commité : `@Config` de classe forcé à `w780dp-h360dp-land`) : horaires (`ScheduleScreenJTest` 9), ressenti (`FeedbackJScreenTest` 8), modification de séance (`SessionEditScreenTest` 5), nouvelle séance (`SessionFormJScreenTest` 16) | Robolectric | 38/38 verts |
| Q-200-10 | Idem : éditeur de produit (`ProductEditorScreenTest`, 1 rouge), séance en cours (`LiveSessionScreenTest`, 1 rouge), résultat (`ResultScreenTest`, 4 rouges) | Robolectric | rouges dus aux tests (clic ou `assertIsDisplayed` sans `performScrollTo`, bornes rognées) : avec `performScrollTo()` ajouté, éditeur et séance en cours verts, « 1 800 mL » atteint ; restent 3 cas « visible sans défiler » du résultat (exigence de conception en portrait) ; **aucun contenu inatteignable** |
| Q-200-11 | Vérification complète : `spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` ; `INTERVALS_CLIENT_ID=fake-qa200 :app:assembleRelease` ; 2 passes `:app:testDebugUnitTest --rerun` | Gradle | vert : app 2 267 (165 ignorés), 0 échec aux deux passes ; data 190 (1), engine 494, network 143 ; release assemblée |

Contre-épreuves (mutations temporaires du code de l'appli, retirées) :

| Mutation | Échec constaté |
|---|---|
| Ancienne règle (`pinGauges(fontScale, 0f)`), rejouée | 3 rouges de `FuelingLandscapeTest`, mêmes messages qu'au § 114 (« zone défilante de 0.0.dp », « no parent layout with a Scroll SemanticsAction », `ComposeTimeoutException`) |
| Seuil mal placé : `PIN_MIN_WINDOW_HEIGHT_DP = 360f` | les mêmes 3 rouges + `FuelingGaugeModelTest` « expected:<480.0> but was:<360.0> » |
| Mauvaise dimension : `containerSize.width` au lieu de `height` | 4 rouges dans `FuelingLandscapeTest` (dont portrait 100 % : « Où en est le plan » non affiché) + `FuelingJScreenTest` « gauges and save button stay visible while the plan scrolls » |
| Hauteur figée à la première composition (`remember { pinGauges(…) }`) | seul Q-200-8 rouge : « 'Où en est le plan' … is displayed! » (les tests à écran fixe ne le voient pas) |

### 115.3 Non vérifié
- S25 en paysage, 100 % et 200 % (CA6) et tour des autres écrans sur appareil (CA7) : au porteur.
- Vraie rotation d'activité sous Robolectric (`setQualifiers` + recréation perd le contenu Compose) : couverte par `StateRestorationTester` (recréation) et Q-200-8 (changement de hauteur) ; un test instrumenté serait le seul moyen plus fidèle.
- Valeur de `containerSize` à la toute première image après la rotation sur appareil (0 ou déjà mesurée) : sans conséquence fonctionnelle (au pire une image épinglée).

## 116. Corpus figé v7 du calcul de séance (109) — réalisation

Branche locale `test/109-corpus-fige` (`34f21ec` = `develop` `92defd7` + documents). Fiche : [109](tickets/109-corpus-fige-non-regression-moteur-v7.md) ; [ADR 013](decisions/013-regles-par-sport-et-calcul-de-seance.md) § 3.

### 116.1 Règles
- **Jamais régénéré** : `app/src/test/resources/golden/engine-v7/cases.jsonl` (2 553 cas) fige le résultat du moteur v7 par la surface de l'appli (`SessionCalculator`, `SessionTargets.of`, composition et échéancier pour 340 cas). Un écart veut dire que le calcul a changé : on corrige le code, **jamais** le fichier. Une régénération exige une décision écrite (fiche, et ADR si le calcul change volontairement, par exemple `ENGINE_VERSION = 8`) ; elle oblige à changer l'empreinte SHA-256 et le nombre de cas, constantes de `GoldenCorpusTest`.
- Générateur hors suite : `GoldenCorpusGenerator`, ignoré sans `FUEL_GOLDEN_OUT`, refuse d'écraser un fichier existant.
- Comparaison : codes exacts dans l'ordre ; nombres à `1e-9 × max(1, |attendu|)`.
- **Lire un échec** : le message donne le nombre de cas en écart **par famille** (ce qui situe le changement : `invalid` ⇒ erreurs, `weather` ⇒ météo, `params-v6` ⇒ paramètres anciens…), puis chaque écart `id : chemin : attendu …, obtenu …` (50 lignes au plus, avec le total). Les étapes sont des paires `[id, valeur]` : `carbs.steps[11][1]` = valeur de la 12e étape ; ouvrir la ligne du cas dans `cases.jsonl` pour lire son nom.

### 116.2 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-109-1 | Empreinte SHA-256 et nombre de cas ; identifiants uniques | `GoldenCorpusTest` | OK |
| Q-109-2 | 2 553 cas recalculés identiques ; format de `request` (`inputsJson`) inchangé | `GoldenCorpusTest` | OK (≈ 1,3 s seule, 2,4 s dans la suite) |
| Q-109-3 | Couverture : 17 familles ; sport × mode ; toutes les valeurs de `InputError`, `WarningCode`, `AssumptionCode`, `StepId` sauf exceptions nommées et justifiées ; 3 `TargetsSource` ; total 2 000–5 000 | `GoldenCorpusTest` | OK |
| Q-109-4 | `invalid` ≥ 40 (64), dont ≥ 5 cumuls glucides + eau/sodium (BUG-013) | `GoldenCorpusTest` | OK |
| Q-109-5 | Composition / échéancier ≥ 300 cas (340), tous `reference` et `durations`, ≥ 50 `random` (57), intervalles défaut / 15 / 30, gorgées non / oui, un cas < 60 min sans plan de boisson | `GoldenCorpusTest` | OK |
| Q-109-6 | Tolérance, ordre des codes, champ absent, message plafonné | `GoldenDiffTest` | OK |
| Q-109-7 | Contre-épreuves 1 à 13 de la fiche (mutations temporaires retirées) | script hors dépôt | 12 rouges attendus nommant la famille visée, `+ 1e-13` vert (détail dans la fiche) |
| Q-109-8 | Vérification complète : `spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` | Gradle | vert : app 2 277 (166 ignorés), data 190 (1), engine 494, network 143, 0 échec |

### 116.3 Non vérifié / points ouverts
- Taille de `cases.jsonl` : 10,3 Mo (≈ 590 Ko compressé), au-dessus de l'attendu ; réductions proposées dans la fiche, à trancher avant fusion.
- `SODIUM_CAPPED_AT_MAX` inatteignable par l'appli (salinité jamais fournie) : à reprendre si la fiche 113 expose la salinité.

## 117. Corpus figé v7 du calcul de séance (109) — revue et QA

Revue de code et QA en une passe (méthode du porteur), branche locale `test/109-corpus-fige` (`2905af5`). Verdict : **favorable**, avec un point à reporter dans la fiche 111 (117.4).

### 117.1 Vérifications
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-109-R1 | CA8 : aucun fichier de `*/src/main` modifié (`git diff 92defd7..HEAD`, `git diff HEAD~1`) ; `ENGINE_VERSION` 7, `FORMAT_VERSION` 1, schémas Room intacts | lecture du diff | OK |
| Q-109-R2 | Déterminisme : générateur relancé deux fois dans un dossier temporaire (hors dépôt), dont une fois sous `JAVA_TOOL_OPTIONS=-Duser.language=tr -Duser.country=TR -Duser.timezone=Pacific/Kiritimati` | `FUEL_GOLDEN_OUT` | les deux fichiers sont **identiques octet pour octet** au fichier figé (SHA-256 `4417008f…14e6`) |
| Q-109-R3 | Le générateur refuse d'écraser un `cases.jsonl` existant | relance sur le même dossier | rouge : « … cases.jsonl existe déjà : une régénération exige une décision écrite (fiche 109) » |
| Q-109-R4 | Générateur hors suite normale | suite complète | ignoré (`skipped`) |
| Q-109-R5 | Comparaison : tolérance relative 1e-9, plancher absolu 1e-9 près de zéro, grands nombres négatifs, NaN / ±∞ recalculés signalés | `GoldenDiffTest` (cas ajoutés) | OK |
| Q-109-R6 | Instantané indépendant des classes de production : JSON construit à la main (`GoldenSnapshot`), codes par leur nom ; le test relit le fichier, jamais `GoldenCaseFactory` | lecture | OK |
| Q-109-R7 | Parcours hors du trail ignoré (filtre `supportsCourseEstimate` de `SessionCalculator`, déplacé par le 110) : aucun cas du corpus n'avait de parcours hors trail | test ajouté `a course is ignored outside the sports that estimate a duration from it` (1 500+ cas rejoués avec 12 km / 800 m D+) | OK (≈ 0,5 s) |
| Q-109-R8 | Vérification complète (`spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug`) | Gradle | voir 117.5 |

### 117.2 Contre-épreuves rejouées (mutations temporaires, retirées ; `git status` propre après chacune)
| # | Mutation | Message d'échec (début) |
|---|---|---|
| F1 | `PerceivedEffortParameters.softCapGramsPerHour` 90 → 89 | « cas en écart par famille {grid-cycling-perceived=120, grid-running=121, grid-trail=125, durations=63, weather=124, profiles=96, reference=8, invalid=4, random=793} : 5263 écart(s) ; grid-cycling-perceived-0001 : expected.carbs.steps[3][1] : attendu 90.0, obtenu 89.0 » |
| F3 | `SessionCalculator` : erreurs eau/sodium non fusionnées | « {reference=1, invalid=10} : 11 écart(s) ; invalid-0055 : expected.errors : attendu 2 éléments ["INTENSITY_FACTOR_OUT_OF_RANGE","TEMPERATURE_OUT_OF_RANGE"], obtenu 1 éléments … » |
| F9 | `ScheduleParameters.defaultIntervalMinutes` 20 → 25 | toutes les familles `DEFAULT` : « expected.plan.intakes[0].intervalMinutes : attendu 20.0, obtenu 25.0 », « expected.schedule.defaultIntervalMinutes … » |
| F13 | `cases.jsonl` : ligne 100 supprimée | « nombre de cas lus expected:<2553> but was:<2552> » et « empreinte SHA-256 … expected:<[4417008f…]> but was:<[aa139c40…]> » |
| Ma1 | Ordre des erreurs inversé (eau/sodium avant glucides) | « {reference=1, invalid=9} : 23 écart(s) ; reference-0015 : expected.errors[0] : attendu "INTENSITY_FACTOR_OUT_OF_RANGE", obtenu "TEMPERATURE_OUT_OF_RANGE" » |
| Ma2 | Choix de méthode : `POWER_VI` envoyé au ressenti | « {grid-cycling-power=144, invalid=8, params-v1…v7=1 chacun, random=90} ; grid-cycling-power-0097 : expected.outcome : attendu "SUCCESS", obtenu "INVALID" » |
| Mb1 | `ScheduleParameters.noCarbLastMinutes` 15 → 16 | toutes les familles : « expected.schedule.noCarbLastMinutes : attendu 15.0, obtenu 16.0 » |
| Mb2 | `reminderMergeWindowMinutes` 3 → 2 | toutes les familles `DEFAULT` + `params-v1`, `params-v2` (sans ce champ, défaut du constructeur) : « expected.schedule.reminderMergeWindowMinutes : attendu 3.0, obtenu 2.0 » |
| Mb3 | `IntakeScheduler` : fenêtre de fin élargie d'1 min **sans changer les paramètres** (paramètres effectifs mal appliqués) | « {… durations=27, reference=9, params-v1…v7, random=6} : 3185 écart(s) ; grid-cycling-power-0033 : expected.plan.intakes[1].intakes[2][0] : attendu 150.0, obtenu 135.0 » |
| Mb4 | `ReminderPlanner` : fenêtre de fusion − 1 min sans changer les paramètres | « 349 écart(s) ; grid-cycling-power-0057 : expected.plan.intakes[0].reminders : attendu 8 éléments …, obtenu 9 éléments … » |
| Mc | Grille du ressenti × 1,001 pour la **course seule** | « {grid-running=115, durations=18, weather=62, profiles=48, reference=6, invalid=3, params-vN=9 chacun, random=295} ; grid-running-0003 : expected.carbs.targetGramsPerHour : attendu 5.0, obtenu 5.004999999999999 » (aucun cas vélo ni trail) |
| Md | Erreur `HUMIDITY_OUT_OF_RANGE` supprimée du moteur | « {invalid=5} : 21 écart(s) ; invalid-0035 : expected.outcome : attendu "INVALID", obtenu "SUCCESS" ; expected.errors : attendu ["HUMIDITY_OUT_OF_RANGE"], obtenu (absent) » |
| Me | `SessionTargets.CARBS_TOLERANCE` 0,5 → 1,5 | « {reference=1} : reference-0029 : expected.targets.source : attendu "SAVED", obtenu "RECALCULATED" » |
| Mf | `IntervalSteps.bounds` (ScheduleScreens.kt) : minimum + 5 | corpus **vert** (hors de sa surface) ; `ScheduleIntervalStepsTest` rouge (2 sur 5) |
| Mg | `SessionCalculator` transmet le parcours à tous les sports | corpus d'origine **vert** (trou) ; avec le test ajouté (Q-109-R7) : « Parcours pris en compte hors du trail : 8750 écart(s) ; grid-cycling-perceived-0001 : expected.outcome : attendu "SUCCESS", obtenu "INVALID" » |

### 117.3 Couverture de ce que 110 à 112 touchent
- Couvert par le corpus : choix de méthode, ordre et fusion des erreurs, intensité neutre, durée estimée du trail, intensité de l'hydratation, plafonds (ressenti, vélo selon la durée, intestin entraîné, v6 sans plafond), `SessionTargets` (3 sources, plafond de séance), composition, échéancier aux trois intervalles, rappels avec / sans gorgées, piste hydratation, paramètres v1 à v7, et désormais le parcours hors trail (Q-109-R7).
- **Hors corpus** (surface d'écran ou de ViewModel, couverte par les tests existants, à garder verts) : `IntervalSteps.bounds` (`ScheduleIntervalStepsTest`, Mf), `MethodFacts` (`MethodFactsTest`, `MethodAboutQaTest`), câblage de `ScheduleViewModel` (dont `ScheduleMapping.inferInterval` et la validation de l'intervalle), `FuelingViewModel` et `LiveReminders` (leurs tests), `SessionReplanner` et `SessionPrecalculator` (ils appellent `SessionCalculator`, couvert ; leur propre logique reste testée à part).
- Tolérances eau / sodium de `SessionTargets` : non exercées (seul `TARGETS_DIFFER` sur les glucides, + 1 g/h) ; sans objet pour 110 à 112 tant que la comparaison reste dans l'appli.

### 117.4 Point à reporter dans la fiche 111 (et 112)
`GoldenSnapshot` fige `schedule` et calcule l'échéancier avec `parameters.schedule`, comme le code actuel. Les contre-épreuves prévues par les fiches 111 (n° 2 : `defaultFor(RUNNING)` avec `intakeIntervalMinutes = 30` ⇒ « corpus rouge sur `schedule` ») et 112 (n° 2) **resteront vertes** tant que l'adaptateur du test n'est pas passé à `parameters.scheduleFor(case.request.sport)` (pour `schedule` et pour le plan). Le 111 doit faire ce changement **dans `GoldenSnapshot` seulement** (sans toucher au dossier `golden/engine-v7/` ni à l'empreinte), ce qui rend son CA10 vérifiable.

### 117.5 Résultats et taille
- Suite complète : **verte** (app 2 279 tests dont 166 ignorés — générateur compris —, data 190 (1 ignoré), engine 494, network 143 ; 0 échec).
- Taille : 10,3 Mo brut, 590 Ko en gzip (563 Ko en -9), à comparer à 13,5 Mo de paquets Git pour tout le dépôt (+ ≈ 4 %, une seule fois). Avis : **garder tel quel**. Les réductions proposées ne valent pas une régénération : `random` 1 000 → 500 ne ferait perdre aucune des détections rejouées (chaque mutation rougit aussi des familles de grille) mais réduit la redondance sur les combinaisons rares (Ma2 : 90 cas `random` sur 249 en écart, Mb4 : 21 sur 78, Mc : 295 sur 610) pour ≈ 100 Ko compressés ; `schedule` par jeu de paramètres perdrait la vérification **par sport** dont 111 a besoin (117.4) et ne gagne presque rien une fois compressé ; `targets.hydration` « identique » et `request` sans `null` affaibliraient la vérification de `compositionTargets()` (110) et du format `inputsJson`.

## 118. Porte d'entrée `SessionEngine` (110) — réalisation

Branche locale `refactor/110-porte-entree-moteur` (depuis `develop` `5513a60`). Fiche : [110](tickets/110-porte-d-entree-session-engine.md) ; [ADR 013](decisions/013-regles-par-sport-et-calcul-de-seance.md) § 2.

### 118.1 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-110-1 | Chaque branche de l'aiguillage comparée aux calculateurs appelés directement : vélo IF (travail prévu, intestin entraîné, air, athlète, salinité), Pmoy + VI (IF de l'hydratation = étape du vélo, IF saisi ignoré), vélo au ressenti (RPE, niveau), niveau absent ⇒ facile, trail sans durée (durée estimée) et avec durée + parcours sans D+, parcours ignoré hors trail, course en mode IF (ressenti avec le RPE déclaré, hydratation avec l'IF), course en mode IF sans RPE, course en Pmoy + VI (IF déclaré ou 0) | `SessionEngineTest` (`:engine`, JUnit 5) | OK |
| Q-110-2 | Erreurs : glucides puis eau/sodium, sans doublon (BUG-013) ; sans durée saisie, pas d'erreur eau/sodium ; intensité saisie gardée si utilisable, sinon neutre (IF hors plage, absent, négatif ; Pmoy ; RPE 0, 11, absent ; niveau) ; erreurs eau/sodium seules ; `DURATION_MISSING` défensif (`withCarbs`) | `SessionEngineTest` | OK |
| Q-110-3 | `compositionTargets()` : durée en heures, cible, hydratation, plafond = étape `SOFT_CAP` (absent ⇒ `null`) ; paramètres et version du résultat | `SessionEngineTest` | OK |
| Q-110-4 | Couverture : `SessionEngine` 100 % instructions et branches (98/98) ; seuil 90 % de `:engine` | `:engine:check` (JaCoCo) | OK |
| Q-110-5 | Non-régression : 2 553 cas du corpus v7 identiques, dossier `golden/engine-v7/` et empreinte intacts | `GoldenCorpusTest` | OK |
| Q-110-6 | Garde-fou : aucun `CyclingCarbCalculator`, `PerceivedEffortCarbCalculator`, `HydrationCalculator` dans `app`, `data`, `network` `src/main` (commentaires et chaînes ignorés) ; exemples fautif (import, appel, nom qualifié, référence de constructeur) et valide | `EngineEntryGuardTest` | OK |
| Q-110-7 | Page « méthode » : exemple vélo par `SessionEngine`, valeurs inchangées | `MethodFactsTest`, `MethodAboutQaTest` (non modifiés) | OK |
| Q-110-8 | Aucun test existant modifié ; `SessionCalculator`, `SessionRequest`, `SessionCalculation`, `SessionOutcome` de même signature | lecture du diff | OK |
| Q-110-9 | Contre-épreuves 1 à 4 de la fiche (mutations temporaires retirées) | script hors dépôt | 4 rouges attendus, messages dans la fiche |
| Q-110-10 | Vérification complète : `spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` | Gradle | **verte** (app 2 282 tests dont 166 ignorés, data 190 (1 ignoré), engine 517, network 143 ; 0 échec ; `:engine:check` vert) |

### 118.2 Non vérifié / points ouverts
- Build release minifié (R8) : à constater en CI.
- Combinaisons de saisie que l'appli ne produit pas (RPE en mode puissance, IF en mode Pmoy + VI) : reprises à l'identique dans `SessionIntensity` pour rester fidèle à la v7 ; à reconsidérer seulement avec une nouvelle `ENGINE_VERSION`.

## 119. Porte d'entrée `SessionEngine` (110) — revue et QA

Revue de code et QA en une passe (méthode du porteur), branche locale `refactor/110-porte-entree-moteur`, commit `ea3e8d7` sur `develop` `5513a60`. Stratégie : comparaison ligne à ligne de l'ancien `SessionCalculator` (develop) et de `SessionEngine` ; mutations temporaires (2 de la fiche, 6 de la QA, retirées, arbre vérifié propre après chacune) ; contournements du garde-fou ; deux tests de QA ajoutés là où une mutation restait verte ou une tolérance masquait un écart.

### 119.1 Cas de test
| ID | Vérification | Moyen | Résultat (08/12/2026) |
|---|---|---|---|
| Q-110-R1 | Aiguillage : choix de méthode (`intensity is Power` ⇔ `intensityMode ∈ {IF, POWER_VI}`, puis `supportsPower`), intensité vélo, intensité ressenti (RPE déclaré en mode puissance hors vélo), parcours (`distanceKm` présent et `supportsCourseEstimate`, D+ absent ⇒ 0), durée retenue, `DURATION_MISSING`, intensité de l'hydratation (étape `INTENSITY_FACTOR` ⇒ IF déclaré ⇒ 0 ; RPE ⇒ 0 ; niveau ⇒ facile), `fallbackIntensity` (IF dans ]0, max], Pmoy ⇒ neutre, RPE 1–10, niveau), fusion glucides puis eau/sodium `distinct()`, erreurs eau/sodium seules `distinct()`, version et paramètres du résultat ; salinité `null` depuis l'appli | lecture comparée | identique |
| Q-110-R2 | Écarts à la fiche : `Power.rpe`, `ByAveragePower.intensityFactor` (compatibilité v7), `withCarbs` `internal`, `CarbPart` alias de `SessionCarbs` (seul usage : `SessionCalculation`) | lecture, mutations m8 à m10 | justifiés, reproduisent la v7 (m9 rouge au corpus) ; m8 / m10 verts au corpus ⇒ test ajouté (Q-110-R3) |
| Q-110-R3 | Adaptateur : chaque champ de `SessionRequest` arrive dans `SessionInput` pour les 4 modes ; parcours sans distance / sans D+ ; course en Pmoy + VI : glucides du RPE déclaré, eau/sodium de l'IF déclaré | `SessionCalculatorAdapterQaTest` (QA, 3 tests) | OK ; rouge sous m8 et m10 |
| Q-110-R4 | Page « méthode » : exemple vélo par `SessionEngine` **exactement** égal au calcul direct du vélo (les tests existants tolèrent ± 2 g/h), paramètres par défaut et modifiés | `MethodFactsEngineEntryQaTest` (QA) | OK |
| Q-110-R5 | `SessionTargets.of` : branche recalculée = `compositionTargets()` puis plafond masqué selon BUG-172 ; `SAVED`, `SAVED_CARBS_ONLY`, tolérances inchangées | lecture, `SessionTargetsTest`, corpus (`targets`) | OK |
| Q-110-R6 | Appelants `NewSessionViewModel`, `SessionPrecalculator`, `SessionReplanner` : non modifiés, même API `SessionCalculator` | diff | OK |
| Q-110-R7 | Garde-fou : import avec alias (`as Hc`) dans `:data` ; nom qualifié sans import dans `:network` | fichiers temporaires | **attrapés** (`data/QaBypassAlias.kt:4`, `network/QaBypassFqn.kt:4`) |
| Q-110-R8 | Garde-fou : `typealias WaterCalc = HydrationCalculator` déclaré dans `:engine` et utilisé dans `:app` ; `Class.forName("…HydrationCalculator")` | fichiers temporaires | **passent** (garde-fou vert) ; note dans la fiche 111 |
| Q-110-R9 | `:engine` Kotlin/JVM pur ; couverture : `SessionEngine` 695/695 instructions, 98/98 branches ; `:engine` 98,6 % des instructions | `:engine:check` (JaCoCo) | OK |
| Q-110-R10 | `PackageDependencyGuardTest`, `PackageDependencyGuardQaTest`, `SportCatalogGuardTest`, `EngineEntryGuardTest` | suite `:app` | OK |
| Q-110-R11 | Release minifiée R8 : `INTERVALS_CLIENT_ID=fake-qa110 ./gradlew :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` | Gradle | OK (APK non signé 7 753 501 octets) |
| Q-110-R12 | `spotlessApply` (aucun changement) puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` | Gradle | **verte** : app 2 286 tests (166 ignorés), data 190 (1), engine 517, network 143 ; 0 échec |

### 119.2 Contre-épreuves (mutations temporaires, retirées)
| # | Mutation | Résultat |
|---|---|---|
| CE1 (fiche 1) | erreurs eau/sodium avant glucides | corpus rouge `{reference=1, invalid=9} : 23 écart(s) ; reference-0015 : expected.errors[0] : attendu "INTENSITY_FACTOR_OUT_OF_RANGE", obtenu "TEMPERATURE_OUT_OF_RANGE"` ; `SessionEngineTest` rouge (2) |
| CE4 (fiche 4) | `compositionTargets()` sans plafond | corpus rouge (toutes familles) `grid-cycling-power-0001 : expected.targets.sessionCarbsSoftCapGramsPerHour : attendu 60.0, obtenu null` ; `SessionEngineTest` rouge (1) |
| m5 (QA) | pic de température non transmis à l'hydratation (avertissement chaleur perdu) | corpus rouge `{weather=63, reference=2, invalid=1, params-v1…v7=1, random=20} : 186 écart(s)` ; `SessionEngineTest` rouge (1) |
| m6 (QA) | hypothèses de la méthode ressenti perdues | corpus rouge (`grid-cycling-perceived=120, grid-running=121, grid-trail=125…`) ; `SessionEngineTest` rouge (1) |
| m7 (QA) | salinité non transmise | corpus **vert** (l'appli passe toujours `null`, attendu) ; `SessionEngineTest` rouge (1) |
| m8 (QA) | adaptateur : IF déclaré perdu en Pmoy + VI | corpus **vert** ; `SessionCalculatorAdapterQaTest` rouge (2) |
| m9 (QA) | adaptateur : RPE perdu en mode IF | corpus rouge |
| m10 (QA) | adaptateur : RPE perdu en Pmoy + VI | corpus **vert** ; `SessionCalculatorAdapterQaTest` rouge (2) |

### 119.3 Non vérifié, remarques
- Combinaisons « puissance hors vélo » (m8, m10) : l'appli ne les produit pas (`SessionForm.toRequest`, `storedRequest` vident les champs des autres modes) ; seule une entrée `inputsJson` écrite à la main les atteindrait. Couvertes désormais par le test de QA.
- `MethodFacts` : l'exemple vélo dépend maintenant aussi du succès de l'eau/sodium (valeurs par défaut de l'air) ; sans effet avec des paramètres réalistes.
- Rendu de la page « méthode » sur appareil : non regardé (chiffres prouvés égaux par Q-110-R4).

## 120. Règles par sport `SportRules` (111) — réalisation

Branche locale `feature/111-regles-par-sport` (depuis `develop` `7355e19`), cinq commits (un par étape de la fiche). Fiche : [111](tickets/111-regles-par-sport-sport-rules.md) ; [ADR 013](decisions/013-regles-par-sport-et-calcul-de-seance.md) § 1 à § 3.

### 120.1 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-111-1 | Calculateurs `internal` (D1) : déclarations vérifiées dans `engine/src/main` ; exemples fautif et valide ; tests de `:app` adaptés par `SessionEngine` (entrée en clair), mêmes valeurs attendues ; oracle « exemple de la page méthode = calcul vélo direct » (défaut et plafond 30) dans `SessionEngineTest` | `EngineEntryGuardTest`, `SessionEngineTest`, `SessionCalculatorAdapterQaTest`, `MethodFactsEngineEntryQaTest`, `MethodAboutQaTest` | OK |
| Q-111-2 | Méthode retenue (D2) : `carbMethod` pour 3 sports × 4 formes d'intensité, `result.carbMethod == carbMethod(input)` ; lecteurs de l'appli sur `calculation.carbMethod` | `SessionEngineTest`, `SportCatalogQaTest`, `SessionQaTest` | OK |
| Q-111-3 | `SportRules()` = règles communes v7 champ par champ ; `defaultFor` des 3 sports ; `DEFAULT.sportRules` complet, constructeur vide ; `rulesFor` avec repli ; `scheduleFor` = `schedule` (défaut, vide, échéancier modifié) et surcharges du sport ; validation ; `WATER` refusée | `SportRulesTest` | OK |
| Q-111-4 | Règles appliquées, une valeur commune et une non commune par champ : `duringEffort` (`ALWAYS`, `NEVER`, `WITH_FEED_SUPPORT`), durée minimale (saisie, limite, durée estimée du trail), plafond glucides (sous / au-dessus du plafond de la méthode, puissance, intestin entraîné), plafond d'eau (retenu, sans effet, limite de la perte), champs d'échéancier sans effet sur les cibles ; séance sans prise : cibles à 0, perte sudorale gardée | `SessionEngineRulesTest` | OK |
| Q-111-5 | Sérialisation : bloc `sportRules` écrit pour chaque sport et relu ; règles non communes aller-retour ; champ inconnu dans une entrée ignoré ; **sport inconnu comme clé ⇒ paramètres illisibles** (limite documentée) ; validation au décodage | `EngineParametersSerializationTest` | OK |
| Q-111-6 | Paramètres v1 à v7 (`golden/engine-v7/parameters-vN.json`, lus tels quels) : règles communes, échéancier commun, aller-retour ; séance d'avant le ticket ⇒ `RECALCULATED`, mêmes chiffres | `SportRulesCompatibilityTest` | OK |
| Q-111-7 | Séance écrite après le ticket relue par le code d'avant (`7355e19`) | copie hors dépôt, test jetable | OK ; JSON identique octet pour octet à celui du nouveau code |
| Q-111-8 | Corpus figé v7 avec `GoldenSnapshot` sur `scheduleFor` (D3), `golden/engine-v7/` et empreinte intacts | `GoldenCorpusTest` | OK (2 553 cas) |
| Q-111-9 | Garde-fou : aucune construction `SportRules(` hors de `SportRules.kt` (4 modules) ; `SportCatalogGuardTest` sans exception pour `SportRules.kt` | `SportRulesGuardTest`, `SportCatalogGuardTest` | OK |
| Q-111-10 | Contre-épreuves 1 à 8 de la fiche + 4 contre-épreuves des tests adaptés (D1) | mutations temporaires | rouges attendus (messages dans la fiche) |
| Q-111-11 | Couverture : `SessionEngine` 113/113 branches, `SportRules` 34/34, `EngineParameters` 24/24 ; `:engine` 98,7 % des instructions (seuil 90 %) | `:engine:check` (JaCoCo) | OK |
| Q-111-12 | `ENGINE_VERSION` 7, `FORMAT_VERSION` 1, `app/src/main/res`, schémas Room et `golden/` inchangés | `git diff 7355e19` | OK |
| Q-111-13 | Vérification complète à chaque étape : `spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` | Gradle | **verte** (étape 5 : app 2 294 tests dont 166 ignorés, data 190 (1), engine 550, network 143 ; 0 échec) |
| Q-111-14 | Release minifiée : `INTERVALS_CLIENT_ID=fake-dev111 ./gradlew :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` | Gradle | OK (APK non signé 7 753 501 octets) |

### 120.2 Non vérifié / points ouverts
- Sérialisation de `SportRules` et de la `Map<Sport, …>` **dans l'APK minifié, à l'exécution** : build R8 vert, non exercé sur appareil.
- `continuousHydration` n'est pas dans `scheduleFor` (corpus figé) : à lire dans `rulesFor` (112 / 084).
- Clé de sport inconnue dans `sportRules` (rétrogradation, import d'un export plus récent) : paramètres illisibles, cibles enregistrées utilisées (084).

## 121. Règles par sport `SportRules` (111) — revue et QA

Revue de code et QA en une passe (méthode du porteur), branche locale `feature/111-regles-par-sport` (`f7ec654`, 5 commits sur `39cfb98` = `develop` `7355e19` + décisions de l'architecte). Stratégie : lecture de `git diff 7355e19..HEAD` ; équivalence de l'ancienne règle `usesPower` et de `carbMethod` chez les 3 lecteurs de l'appli (test ajouté) ; jugement des écarts à la fiche ; relecture croisée ancien / nouveau code ; contre-épreuves (2 de la fiche, 5 de la QA, retirées par copie de sauvegarde, arbre vérifié propre après chacune).

### 121.1 Cas de test
| ID | Vérification | Moyen | Résultat (08/12/2026) |
|---|---|---|---|
| Q-111-R1 | `carbMethod == POWER` ⇔ ancienne `usesPower` (`supportsPower` et mode ∈ `POWER_MODES`) : `toInput()` donne `Power` pour IF / POWER_VI seulement ; l'adaptateur recopie `it.carbMethod` | lecture, `SportCatalogQaTest` (3 sports × 4 modes) | identique |
| Q-111-R2 | Lecteurs sans test par méthode avant le 111 : `toSessionEntity` (`intensityValue2` = VI seulement en vélo puissance) et paragraphe « méthode » du détail (`method_power` / `method_perceived`) pour vélo IF, Pmoy + VI, RPE, niveau, course Pmoy + VI et RPE, trail niveau ; `cappedTextVariant` déjà couvert (`SessionCarbsSoftCapAppTest`, vélo / course / trail) | `CarbMethodReadersQaTest` (QA, 2 tests, Robolectric) | OK ; **rouge** sous les mutations « VI enregistrée dès que le sport a la puissance » et « vélo puissance affiché comme ressenti » |
| Q-111-R3 | Écarts à la fiche (`continuousHydration` hors `scheduleFor`, `WATER` refusée à la construction, pas de champ ravitaillement, plafonds du sport par champs `null` des entrées internes et `WATER_CAPPED_AT_MAX` réutilisé, séance sans prise ⇒ cibles à 0, `SessionCalculation.rules` / `intakesDuring`) | lecture | acceptés ; points pour 112 / 084 dans les fiches |
| Q-111-R4 | Tests adaptés : `SessionCalculatorAdapterQaTest`, `MethodFactsEngineEntryQaTest`, `MethodAboutQaTest` (oracle transitif, oracles présents dans `SessionEngineTest` : Q-110-1 l. 260, exemple de la page méthode) ; `EngineParametersSerializationTest` (2 attentes `DEFAULT.copy(sportRules = emptyMap())`) | lecture | rien d'affaibli : mêmes valeurs ; les 2 attentes changées comparent toujours tous les autres blocs, et l'égalité « vide ⇔ règles communes » est prouvée par `SessionEngineRulesTest` (1er test) et le corpus (jeux v1 à v7) |
| Q-111-R5 | Conséquence de `sportRules` vide à la relecture : aucun code livré ne compare des paramètres relus à `DEFAULT` ; `SessionTargets.of` ⇒ `RECALCULATED` (`SportRulesCompatibilityTest`) ; export / import : `paramsJson` copié tel quel (chaîne), décodé seulement à la lecture | `grep`, lecture de `StoredCalculation.kt`, `BackupFormat.kt` | OK |
| Q-111-R6 | JSON **avec** `sportRules` (communes, non communes, clé `SWIMMING`) relu par le code d'avant (`7355e19`, copie `git archive` hors dépôt, test jetable dans `:engine`) | `QaNewFormatReadByOldCodeTest` (jetable) | OK : `== DEFAULT` d'avant, réécrit octet pour octet comme avant |
| Q-111-R7 | Clé de sport inconnue relue par le nouveau code ⇒ `SerializationException` | `EngineParametersSerializationTest` ; lecture de `storedParametersOrNull` (`runCatching`) | pas de plantage : cibles enregistrées (`SessionTargets`), `DEFAULT` pour l'échéancier ; **touchera toutes les séances écrites après le 084** (voir 121.3) |
| Q-111-R8 | R8 : `INTERVALS_CLIENT_ID=fake-qa111 ./gradlew :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` ; `SportRules$$serializer`, `EngineParameters$$serializer` présents dans `mapping.txt` ; pas de règle de keep nécessaire (sérialiseurs générés, noms d'enum en chaînes, comme les autres enums persistés) | Gradle, `mapping.txt` | OK (APK non signé 7 753 501 octets) |
| Q-111-R9 | `spotlessApply` (aucun changement) puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug --rerun-tasks` | Gradle | **verte** : app 2 296 tests (166 ignorés), data 190 (1), engine 550, network 143 ; 0 échec |

### 121.2 Contre-épreuves (mutations temporaires, retirées)
| # | Mutation | Résultat |
|---|---|---|
| CE1 (fiche) | `carbSoftCapGramsPerHour = 60.0` par défaut | corpus rouge `{grid-cycling-power=288, …, params-v7=30, random=950} : 24383 écart(s)` ; `:engine:test` 11 échecs |
| CE2 + 8 (fiche) | `defaultFor(RUNNING) = SportRules(intakeIntervalMinutes = 30.0)` | corpus rouge `{grid-running=123, durations=21, weather=62, profiles=48, reference=9, invalid=21, random=317} : 3513 écart(s)` ; `grid-running-0001 : expected.plan.intakes[0].intervalMinutes` **et** `expected.schedule.defaultIntervalMinutes : attendu 20.0, obtenu 30.0` ; aucun cas vélo ni trail ; `SportRulesTest` rouge (3) |
| qaA | plafond d'eau du sport ignoré (`sportMaxWaterMlPerHour = null`) | `SessionEngineRulesTest` rouge : « a sport water cap lowers the water ceiling, sodium follows » |
| qaB | décision « prises pendant » et `rules` lues pour `CYCLING` quel que soit le sport | `SessionEngineRulesTest` rouge (6) |
| qaC | plafond « intestin entraîné » du sport ignoré (`carbSoftCapFor(false)`) | `SessionEngineRulesTest` rouge : « the trained gut sport cap applies only with a trained gut » |
| qaD | `intensityValue2` enregistrée dès que le sport a la puissance | `CarbMethodReadersQaTest` rouge |
| qaE | détail : vélo puissance affiché avec `method_perceived` | `CarbMethodReadersQaTest` rouge |

### 121.3 Non vérifié, remarques
- Sérialisation de `SportRules` dans l'APK minifié **à l'exécution** : non exercée sur appareil (build et `mapping.txt` seulement).
- **Clé de sport inconnue** : `DEFAULT.sportRules` a une entrée par sport ; dès le 084, **toute** séance (vélo compris) aura une clé `SWIMMING`, illisible par les versions 111 à 083 (rétrogradation, import d'un export plus récent au même schéma). Effet borné (pas de plantage, cibles enregistrées), donc note au 084 plutôt qu'une fiche BUG ; le 084 choisira : relecture tolérante (clés inconnues ignorées) ou acceptation documentée.
- Séance sans prise pendant (084) : avertissements gardés tels quels (ex. `CAPPED_AT_SOFT_CAP` avec `capped = false`), `WATER_FLOOR` non nul, `compositionTargets()` à 0 : affichage et composition à revoir au 084.

## 122. Icône définitive de Kerozen (114) — revue et QA
Revue de code et QA en une passe (08/12/2026), branche `feature/114-icone-kerozen` (3bc05ea, 1712ae1, 2d7c18d).

### 122.1 Cas vérifiés
| # | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-114-1 | Premier plan fidèle à `store-icone.svg` : tracé de la fleur identique (repère −50…+50) ; anneau 76/3,6 = 21,11 et cœur 40/3,6 = 11,11 ; échelle 0,50625 = 3,6 × 36/256 (512 px = 72 dp visibles) ; rayon réel de la fleur 50,0 (centre d'arc 31,68 + rayon 18,33) ⇒ 25,3 dp ≤ 33 dp (zone sûre 66/108) | calcul, rendu `114-icone-controle.png` | OK ; rien de coupé en rond, carré arrondi, squircle, goutte |
| Q-114-2 | Anneau = trou `evenOdd` qui laisse voir le fond (anneau couleur du fond, comme le SVG) ; en debug, anneau brun | lecture, rendu | OK, conforme à l'intention du SVG |
| Q-114-3 | Monochrome : couche distincte `ic_launcher_monochrome` (blanc `@android:color/white`), même silhouette, cœur gardé ; déclarée dans `mipmap-anydpi/ic_launcher.xml` | lecture, rendu sous 3 teintes, 24 px | OK, lisible |
| Q-114-4 | `ic_stat_fuel.xml` : blanc `#FFFFFFFF` sur transparent, aucune autre couleur, 24 × 24 dp, fleur de rayon 10 dp (20 dp ≤ zone vivante 22 dp), anneau 2 dp, cœur rayon 2,2 dp ; toujours utilisée par les 3 `setSmallIcon` de `ReminderNotifications` ; lint sans alerte | lecture, lint | OK (cf. remarque 122.3) |
| Q-114-5 | Couleurs : `values/colors_launcher.xml` `#0A0C0F` / `#C8F03C` / `#FFB870` (J sombre) ; `src/debug/res/values/colors_launcher.xml` ne remplace que `launcher_background` `#3A2410` ; APK : debug `#ff3a2410`, release `#ff0a0c0f` | lecture, `aapt2 dump resources` | OK |
| Q-114-6 | Écran de démarrage : `splash_background` `#0A0C0F` en `values` et `values-night` (BUG-098 toujours corrigé) ; icône animée = nouveau premier plan, présent dans l'APK release minifié | lecture, `aapt2` | OK |
| Q-114-7 | Plus de `#00658E` / `#00344C` ni de goutte provisoire dans `app/src/*/res` (main et debug) ; seules « gouttes » restantes : pictogrammes `ic_nutrient_water`, `ic_feeling_effort_4/5` (hors sujet) ; aucune occurrence dans le code Kotlin / Gradle | `grep` | OK |
| Q-114-8 | `roundIcon` → `@mipmap/ic_launcher`, minSdk 28 : pas de repli bitmap nécessaire | manifeste | OK |
| Q-114-9 | `LauncherIconGuardTest` (5) et `HardcodedColorsGuardTest` verts | suite | OK |
| Q-114-10 | `spotlessApply` (aucun changement) puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :app:assembleDebug` ; `:app:testDebugUnitTest --rerun-tasks` | Gradle | **verte** : 2 291 tests app, 0 échec |
| Q-114-11 | `INTERVALS_CLIENT_ID=fake-qa114 ./gradlew :app:assembleRelease` (R8) ; drawables `ic_launcher_*`, `ic_stat_fuel` conservés | Gradle, `aapt2` | OK |
| Q-114-12 | Essai sur le S25 (lanceur, fond brun debug) | porteur | validé (fiche, 08/12) |

### 122.2 Contre-épreuve (retirée par copie de sauvegarde)
| Mutation | Résultat |
|---|---|
| `ic_launcher_background.xml` remis à `#00658E` | `LauncherIconGuardTest > no resource keeps the colors of the temporary icon FAILED` (`AssertionError` l. 30), 5 tests, 1 échec ; fichier restauré, arbre propre |

### 122.3 Non vérifié, remarques
- Icône de notification à très basse densité (mdpi, 24 px) : anneau de 2 px, cœur de 4 px ; non regardé sur un tel écran (minSdk 28, appareils visés ≥ xhdpi). Non bloquant.
- Icônes thématiques et notification de rappel sur le S25 : non mentionnées explicitement dans l'essai du porteur (seuls lanceur et fond debug cités).
- Le garde-fou de zone sûre ne contrôle que l'échelle du premier plan (pas celle du monochrome) ; les deux sont identiques à ce jour.

## 123. Échéancier par sport, appelants sur `scheduleFor` (112) — réalisation

Branche `refactor/112-echeancier-par-sport` (depuis `develop` `4fbf58f`). Fiche : [112](tickets/112-echeancier-par-sport-appelants.md) ; [ADR 013](decisions/013-regles-par-sport-et-calcul-de-seance.md) § 2 et § 3.

### 123.1 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-112-1 | Hors de `engine/src/main` (`app`, `data`, `network`), aucune lecture du bloc `schedule` d'un `EngineParameters` ; exception unique, réelle : `MethodFacts.kt` ; exemples fautif (8 formes, dont `storedParameters().schedule`, `?.schedule`, `EngineParameters::schedule`, chaîne sur deux lignes) et valide (`scheduleFor`, `rulesFor`, `state.schedule`, `scheduler.schedule(…)`, commentaires, chaînes) | `ScheduleParametersGuardTest` | OK |
| Q-112-2 | `ScheduleViewModel` sur une séance de chaque sport : horaires 20/40/80/100 min, bornes 5–120, `scheduleParameters == scheduleFor(sport) == schedule` | `ScheduleBySportTest` | OK |
| Q-112-3 | Règle non commune enregistrée pour le trail (`noCarbFirstMinutes = 30`) : la séance de trail la suit (1re prise ≥ 30 min), la séance de vélo garde les règles communes | `ScheduleBySportTest` | OK |
| Q-112-4 | Bornes du compteur depuis les réglages effectifs, pour chaque sport (paramètres modifiés 7,5–60,5 ⇒ 8..60) | `ScheduleIntervalStepsTest` | OK |
| Q-112-5 | Rappels de séance avec `scheduleFor` : mêmes rappels qu'avant | `LiveRemindersTest` (appel adapté, mêmes valeurs), tests du contrôleur de séance | OK |
| Q-112-6 | Équivalence `scheduleFor(sport) == schedule`, `DEFAULT` et paramètres v1 à v7 (CA6) | `SportRulesTest`, `SportRulesCompatibilityTest` (111), non dupliqué | OK |
| Q-112-7 | Corpus figé v7, `golden/engine-v7/` intact ; `ENGINE_VERSION` 7 ; `app/src/main/res`, Room, export inchangés | `GoldenCorpusTest`, `git diff 4fbf58f` | OK |
| Q-112-8 | Contre-épreuves 1, 2, 2 bis, 3 de la fiche | mutations temporaires | rouges attendus (messages dans la fiche) |
| Q-112-9 | `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` | Gradle | **verte** (app 2 302 dont 166 ignorés, data 190 (1), engine 550, network 143 ; 0 échec) |

### 123.2 Non vérifié / points ouverts
- Contre-épreuve 2 telle qu'écrite (prises toutes les 30 min) impossible avant le 084 : l'intervalle de l'écran vient de la séance ou du profil, pas de `scheduleFor(sport).defaultIntervalMinutes` ; rejouée aussi sur `noCarbFirstMinutes` (horaires déplacés).
- Garde-fou textuel : un `EngineParameters` sous un autre nom (`it.schedule`, `with(p) { schedule }`) n'est pas détecté.
- `EngineTexts` (hors liste de la fiche) : erreurs de l'échéancier lues dans les réglages effectifs ; ailleurs, défaut `ScheduleParameters()` (ces erreurs n'y surviennent pas).

### 123.3 Revue + QA (08/12/2026)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-112-10 | Textes des erreurs de l'échéancier (`INTERVAL_OUT_OF_RANGE`, `TOO_MANY_INTAKES`, `HYDRATION_RHYTHM_OUT_OF_RANGE`) : bornes lues dans les `ScheduleParameters` passés (7,5–60 min, 42 prises, rythmes 10, 30) ; sans eux, règles communes (5–120) | `EngineStringsTest` (ajouté en revue) | OK |
| Q-112-11 | Contre-épreuves 1, 2 et 2 bis rejouées par la QA (mutations retirées, `git status` propre) | mutations temporaires | rouges attendus |
| Q-112-12 | Recherche large de `.schedule` hors `engine/src/main` (`app/src/main`, `app/src/debug`, `data`, `network`) : seules lectures d'un `EngineParameters` = `MethodFacts.kt:146` ; le reste est `state.schedule`, `facts.schedule`, imports | grep | OK |
| Q-112-13 | Suite complète après revue | Gradle | **verte** (app 2 303 dont 166 ignorés, data 190 (1), engine 550, network 143 ; 0 échec) |

## 124. Natation, moteur 1 : entrées d'eau, sudation dans l'eau, séance sans prise (084-b) — réalisation

Branche `feature/084-b-moteur-eau-sans-prise` (depuis `develop` `51226d2`). Fiche : [084-b](tickets/084-b-natation-moteur-entrees-eau-seance-sans-prise.md) ; parent [084](tickets/084-regles-metier-par-sport-natation.md) (note technique (a) et (b), D2, D3, Q3, Q6, Q12) ; [ADR 013](decisions/013-regles-par-sport-et-calcul-de-seance.md). Aucun sport ajouté : les branches nouvelles sont exercées avec des règles non communes **construites dans les tests** (sport actuel + `SportRules`, comme au 111).

### 124.1 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084b-1 | CA1 : JSON du bloc `sportRules` identique octet pour octet au sérialiseur généré d'une `Map<Sport, SportRules>` (référence du 111), pour `DEFAULT`, un bloc non commun dans un ordre hors catalogue (TRAIL, CYCLING) et un bloc vide ; texte figé du 111 inchangé ; ordre relu conservé | `EngineParametersSerializationTest` | OK |
| Q-084b-2 | CA1 : clé `SKIING` fictive (valeurs illisibles pour cette version, objet imbriqué) en tête, au milieu, en fin : ignorée, `DEFAULT` relu, ordre CYCLING, RUNNING, TRAIL, recalcul identique (vélo 3 h IF 0,75) ; idem par l'arbre JSON ; entrée vide relue même sans `ignoreUnknownKeys` | `EngineParametersSerializationTest` | OK |
| Q-084b-3 | CA1 : valeur inconnue dans l'entrée d'un sport connu (`duringEffort` inconnu ou numérique, `sweatSource` inconnu) : erreur de lecture, en flux et par l'arbre JSON ; dans l'appli, `SessionTargets.of` ⇒ `SAVED` sans plantage ; clé `SKIING` ⇒ `RECALCULATED` identique | `EngineParametersSerializationTest`, `SportRulesCompatibilityTest` | OK |
| Q-084b-4 | CA2 : `None(SPORT)`, `None(DURATION)` (trail sur parcours), `None(NO_FEED_SUPPORT)` (vélo avec puissance, IF 1,3) : valeurs à 0 (cible brute comprise, `capped = false`), glucides sans avertissement et réduits aux étapes de durée, eau réduite à la liste fixée (durée, conditions et facteurs, `SWEAT_RATE`, `EXPECTED_BODY_MASS_LOSS`), `compositionTargets()` sans plafond | `SessionEngineNoIntakeTest`, `SessionEngineRulesTest` | OK |
| Q-084b-5 | CA2 : avertissements de l'eau gardés dans l'ordre (`HEAT_STRESS`, `TEMPERATURE_OUTSIDE_TABLE`, `BODY_MASS_FACTOR_BOUNDED`, `SWEAT_LOSS_CAPPED`, `INTENSITY_ABOVE_TABLE` de l'indice de transpiration), de cible retirés ; `EXPECTED_LOSS_ABOVE_TARGET` recalculé (ajouté quand la perte sans boire dépasse 2 %, absent sinon) ; listes exactes des `StepId` et `WarningCode` retirés / gardés | `SessionEngineNoIntakeTest` | OK |
| Q-084b-6 | CA3 : `WaterVenue`, `WaterConditions`, `SessionInput.water` / `feedSupport` (défauts v7) ; `WATER_TEMPERATURE_OUT_OF_RANGE` à −0,1 / 40,1 / NaN / +∞ (0 et 40 acceptés), contrôlée aussi pour une règle `AIR` ; fusion BUG-013 (RPE 11 + 10 kg + eau 50 °C ⇒ trois erreurs dans l'ordre) ; texte tutoyé avec bornes lues dans les paramètres | `SessionEngineWaterSweatTest`, `EngineStringsTest` | OK |
| Q-084b-7 | CA4 : `WITH_FEED_SUPPORT` + ravitaillement : 60 et 90 min ⇒ `None(DURATION)`, 90,5 et 180 min ⇒ `Allowed` (chiffres communs) ; sans ravitaillement ⇒ `None(NO_FEED_SUPPORT)` quelle que soit la durée ; seuil 0 ⇒ `Allowed` dès 1 min ; `NEVER` et `ALWAYS` ignorent le ravitaillement ; seuil du 111 à 90 min pile ⇒ désormais `None(DURATION)` | `SessionEngineFeedSupportTest`, `SessionEngineRulesTest` | OK |
| Q-084b-8 | CA5 : table aux bornes 17,9 / 18 / 24 / 24,1 / 28 / 28,1 °C (et 0, 21, 40) ; combinaison à 17 / 21,9 / 22 / 24 / 26 / 28 / 28,1 / 35 °C ; sans température (avec ou sans combinaison, ou sans conditions d'eau) ⇒ 300 mL/h et `DEFAULT_WATER_TEMPERATURE` ; liste des étapes ; air 38 °C / 95 % (pic 45 °C), profil fort, RPE 10 et 120 kg sans effet, pas de `HEAT_STRESS`, air hors bornes non contrôlé ; poids (déficit) et salinité (sodium) toujours lus ; plafond d'eau du sport appliqué ; table et seuil de combinaison lus dans les paramètres | `SessionEngineWaterSweatTest`, `WaterSweatParametersTest` | OK |
| Q-084b-9 | CA5 / CA6 : table par défaut = décision PO ; validation (paliers vides, non bornés, non croissants, valeurs ≤ 0, NaN, bornes de température) ; bloc `hydration` sans `waterSweat` (enregistré avant) relu avec la table par défaut ; jeux `parameters-v1.json` à `v7.json` idem ; refus de `WATER` dans `SportRules` retiré | `WaterSweatParametersTest`, `SportRulesCompatibilityTest`, `SportRulesTest` | OK |
| Q-084b-10 | CA6 / CA9 : corpus figé v7 vert, `golden/engine-v7/` intact (fichiers, empreinte, nombre de cas) ; `ENGINE_VERSION` 7 ; garde de couverture du corpus : les 5 codes nouveaux déclarés inatteignables (raison nommée : sans sport d'eau ni conditions d'eau dans `SessionRequest`) ; garde-fous `SportCatalogGuardTest`, `SportRulesGuardTest`, `EngineEntryGuardTest`, `ScheduleParametersGuardTest` verts | `GoldenCorpusTest`, garde-fous, `git diff 51226d2 -- app/src/test/resources/golden` vide | OK |
| Q-084b-11 | CA7 : branches nouvelles de `SessionEngine`, `SportRules`, `HydrationCalculator`, `WaterSweatParameters`, `SportRulesMapSerializer`, `NoIntakeScope` : 0 branche manquée (rapport JaCoCo) ; seuil de `:engine` (90 %) tenu | `:engine:check`, `jacocoTestReport.xml` | OK |
| Q-084b-12 | Contre-épreuves 1 à 5 de la fiche | mutations temporaires, retirées (`git diff` vide) | rouges attendus (messages dans la fiche) |
| Q-084b-13 | Suite complète, puis `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` (sérialiseur présent dans `mapping.txt` : `SportRulesMapSerializer`, `SkippedEntry`) | Gradle | **verte** (voir la fiche) |

### 124.2 Non vérifié / points ouverts
- Aucun écran ne lit encore la sudation dans l'eau ni les codes nouveaux (084-e à 084-g) : leurs textes (étapes, hypothèse, erreur) existent, inatteignables depuis l'appli.
- En sudation dans l'eau, `HydrationConditions.temperatureCelsius` / `relativeHumidityPercent` gardent les défauts de l'air (20 °C, 50 %) sans hypothèse signalée : l'écran du 084-f doit lire `conditions.water` et ne pas afficher l'air pour la natation.
- Le texte de `BODY_MASS_USED` (« utilisé pour la transpiration et la perte tolérée ») est inexact pour la natation (le poids ne sert qu'à la perte tolérée) : à revoir au 084-f.
- Le saut d'une entrée de sport inconnue repose sur `ignoreUnknownKeys` (configuration de persistance) ; un `Json` strict ne relit qu'une entrée inconnue vide.

### 124.3 Revue + QA (08/12/2026)
Suite complète verte, tests unitaires rejoués (`--rerun`) : app 2 311 (166 ignorés), data 190 (1 ignoré), engine 581, network 143, 0 échec. Corpus `golden/engine-v7/` intact (`git diff 51226d2 -- app/src/test/resources` vide).

| # | Contre-épreuve rejouée en QA | Résultat |
|---|---|---|
| Q-084b-14 | `WATER_FLOOR` gardé dans une séance sans prise | rouge : `SessionEngineRulesTest` « WATER_FLOOR ==> expected: <null> but was: <300.0> » (2 tests), `SessionEngineNoIntakeTest` (3 tests) |
| Q-084b-15 | Air lu pour une règle `WATER` (dès qu'une température de l'air est saisie) | rouge : `SessionEngineWaterSweatTest` « never reads the air… » « expected: <500.0> but was: <3000.0> » |
| Q-084b-16 | Seuil de durée remis en non strict (`<`) | rouge : 3 tests à règles de test (`SessionEngineRulesTest` ×2, `SessionEngineFeedSupportTest`) ; corpus v7 et tous les autres tests verts (sans effet pour les règles communes, seuil 0) |
| Q-084b-17 | `PersistenceJson.ignoreUnknownKeys = false` | rouge : `SportRulesCompatibilityTest` « a session whose parameters carry an unknown sport… » (« unknown key 'duringEffort' at path: $.sportRules ») et les relectures v1–v7 : la dépendance est verrouillée par un test |

Chaque mutation retirée, `git status` propre ensuite. Notes pour la suite reportées dans les fiches 084-c et 084-f.

## 125. Natation, moteur 2 : `Sport.SWIMMING`, règles de la natation, `ENGINE_VERSION = 8` (084-c) — réalisation

Branche `feature/084-c-natation-regles-v8` (depuis `develop` `9e3f748`). Fiche : [084-c](tickets/084-c-natation-moteur-regles-version-8.md) ; parent [084](tickets/084-regles-metier-par-sport-natation.md) (D1, D2, D4, D5, D6, D9 ; réponses du PO Q1 à Q5, Q8, Q9, Q11). Les règles testées sont **celles livrées** (`EngineParameters.DEFAULT`), plus aucune règle construite pour la natation dans les tests.

### 125.1 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084c-1 | CA1 : catalogue — noms et ordre (SWIMMING dernier), contenants (`null` en natation), `waterVenues` (POOL, OPEN_WATER ; vide à terre), `feedSupportPossible` (eau libre seulement), `remindersDuringEffort` (faux en natation) | `SportTest` | OK |
| Q-084c-2 | CA2 : contrôles du catalogue — natation sans lieu ⇒ `WATER_VENUE_INVALID` ; piscine + ravitaillement, trail + ravitaillement ⇒ `FEED_SUPPORT_NOT_ALLOWED` ; trail + eau + ravitaillement ⇒ les deux ; course + piscine à 99 °C ⇒ `WATER_CONDITIONS_NOT_ALLOWED` seul (eau jamais lue) ; cumul RPE 11 + 10 kg + sans lieu + ravitaillement ⇒ quatre erreurs dans l'ordre (glucides, eau / sodium, catalogue) ; textes tutoyés | `SessionEngineSwimmingTest`, `SessionEngineWaterSweatTest`, `EngineStringsTest` | OK |
| Q-084c-3 | CA3 / CA3 ter : valeurs de `defaultFor(SWIMMING)` ; plafond intestin entraîné à 150 (60) / 151 (90) / sans durée (60) ; bornes d'intervalle 20–45 (19 et 46 refusés), comprises dans le bloc commun ; validation des nouveaux champs ; vélo, course, trail = règles communes | `SportRulesTest`, `SessionEngineSwimmingTest` | OK |
| Q-084c-4 | CA3 bis : `IntakeScheduler(scheduleFor(SWIMMING))`, 3 h, gel + eau plate + sel : intervalle 30, prises à 60, 90, 120, 150 (rien à 30), eau plate à chaque prise ; vélo : première prise à 20 (eau plate hors fenêtre, inchangé) | `SessionEngineSwimmingTest` | OK |
| Q-084c-5 | CA4 / CA5 (CA3 à CA12, CA19, CA21 du 084) : piscine 60 min et 2 h (0 g, 0 mL, 0 mg, aucune étape de cible, conseils, collation à 2 h) ; piscine jusqu'à 600 min sans prise ni accompagnateur ; eau libre sans ravitaillement 60 / 120 / 121 / 240 min (accompagnateur à 121 et 240) ; avec ravitaillement 89 / 90 ⇒ `None(DURATION)`, 91 ⇒ prises ; 2 h Tempo 45 g/h ; 150 min Course intestin entraîné 60 (plafonné), 151 min ≈ 70,33 g/h sous 90 ; Très facile 1 h 45 = 17,5 g/h ; 3 h Course 60 / 80 (intestin) ; eau ≤ 400 et ≤ perte, sodium = règle existante, sans plancher fixe ; 240 min à 30 °C : 400 mL/h, `WATER_CAPPED_AT_MAX` ; collation à 74 / 75 min dans les trois situations ; `WARM_WATER` à 28 / 28,1 °C et combinaison 24 / 24,1 °C, sans température jamais, distinct de `HEAT_STRESS` ; CAL-3 rendue en piscine ; table de sudation 15 / 21 / 26 / 30 °C, combinaison 22 °C, sans température ; `BODY_MASS_USED_IN_WATER` ; aucun conseil à terre | `SessionEngineSwimmingTest`, `WaterSweatParametersTest`, `SessionEngineNoIntakeTest` | OK |
| Q-084c-6 | CA6 : `ENGINE_VERSION = 8` et sa ligne d'historique ; paramètres v1 à v7 relus à l'identique (règles communes pour tous les sports) | `EngineVersionTest`, `SportRulesCompatibilityTest` | OK |
| Q-084c-7 | CA7 : `golden/engine-v7/` intact (`git diff 9e3f748 -- app/src/test/resources/golden/engine-v7` vide), empreinte et nombre de cas inchangés ; **une seule** exception (`GoldenCorpusTest.comparedExpected` : `engineVersion` du résultat et de l'eau, figés à 7 vérifiés puis comparés à `ENGINE_VERSION`) ; la fabrique redonne exactement les 2 553 cas v7 (`V7_SPORTS` figés : tirage aléatoire inchangé) ; codes de la natation déclarés inatteignables en v7 avec la raison | `GoldenCorpusTest` | OK |
| Q-084c-8 | CA7 bis : `inputsJson` du 084-b relu, réécrit **octet pour octet** et recalculé à l'identique ; champs d'eau en aller-retour, jamais écrits à leur valeur par défaut ; `toInput()` recopie (`water` seulement avec un lieu) ; `advice` recopié jusqu'à `toResult()` | `SessionRequestWaterTest` | OK |
| Q-084c-9 | CA8 : corpus v8 (3 073 cas, 11 823 379 octets, SHA-256 `c51f9d36…2ad6aa`), produit une fois sur `e497165` ; commence par les cas v7 à l'identique ; toutes les réussites en version 8 ; couverture : toutes les familles, tous les sports × modes, **tous** les codes d'eau et du catalogue atteints (plus d'exclusion « eau ») | `GoldenCorpusV8Test` | OK |
| Q-084c-10 | CA9 : `SportUi` (libellé « Natation », `ic_sport_other`, `HeadlineVerb.SWIM`, `offered = false`, contenant `null`) ; `SPORTS` = `OFFERED_SPORTS` = vélo, course, trail ; `IntervalsSportTypes.typesOf(SWIMMING)` vide ; `SportCatalogGuardTest` vert sans exception | `SportUiTest`, tests `:network`, garde-fous | OK |
| Q-084c-11 | CA11 : 5 séances (vélo IF, vélo Pmoy + VI chaud, vélo sans capteur, course, trail sur parcours) écrites en v8 (paramètres avec la clé `SWIMMING`, version 8) relues par le code de `9e3f748` (copie `git archive` hors dépôt) : paramètres = son `DEFAULT`, cibles recalculées identiques, `SessionTargets.of` ⇒ `RECALCULATED` mêmes valeurs | test hors dépôt | OK |
| Q-084c-12 | Contre-épreuves 1 à 4 de la fiche | mutations temporaires, retirées (`git diff` vide) | rouges attendus (messages dans la fiche) |
| Q-084c-13 | Suite complète, puis `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` | Gradle | **verte** : app 2 324 (166 ignorés), data 190 (1 ignoré), engine 611, network 143, 0 échec ; release verte |

### 125.2 Non vérifié / points ouverts
- **Composition d'une séance sans prise pendant** : `PlanComposer.proposePlan` échoue (`requireNotNull` de l'étape `WATER_CEILING`, retirée sans prise) — inatteignable aujourd'hui (natation masquée, et l'appli n'ouvre pas la composition d'une séance sans prise selon le 084-b) ; le corpus v8 fige `plan: null` pour ces séances. À traiter avec l'écran du 084-g.
- Conseils, eau chaude et erreurs du catalogue : textes présents et testés, aucun écran ne les affiche encore (084-e à 084-h).
- `cappedTextVariant` : la natation prend provisoirement la variante « course » (D) ; texte à trancher avec l'écran (084-f).
## 126. Site vitrine Kerozen (117) — revue et QA

Site statique `site/` (pas de test automatisé dans le dépôt : vérifications outillées en local, à rejouer avant chaque mise en ligne). Détail des preuves : `docs/tickets/117-site-vitrine-kerozen.md`, section « Revue + QA ».

**Stratégie**
- Servir `site/` avec un serveur qui applique les en-têtes de `_headers` (CSP comprise) et renvoie `404.html` pour une adresse inconnue ; navigateur Chromium headless **sans extension et en profil couleur sRGB** (sinon couleurs faussées et stockage parasite créé par les extensions du navigateur).
- Largeurs : 360, 390, 768, 1024, 1440 px, plus 1100 et 1199 px (palier où la barre et le pied changent).

**Cas de test**
| # | Cas | Attendu |
|---|---|---|
| S1 | Chaque page à chaque largeur | `scrollWidth` = largeur ; aucune image non chargée ; aucun texte < 14 px ; cibles ≥ 48 px sous 1024 px |
| S2 | Requêtes au chargement | Uniquement le site ; aucune violation de CSP dans la console |
| S3 | Cookies et stockage | 0 cookie, `localStorage` et `sessionStorage` vides |
| S4 | JavaScript désactivé | Pages identiques |
| S5 | Police par défaut doublée (200 %), 360 px | Pas de défilement horizontal, aucun mot coupé dans les titres (BUG-202 ouvert) |
| S6 | Ancres `#preparer`, `#effort`, `#donnees`, `#questions` | Titre sous la barre collée, à 390 et 1440 px |
| S7 | `prefers-reduced-motion: reduce` | Transitions à 0 s, défilement non animé |
| S8 | Parcours au Tab | « Aller au contenu » d'abord ; contour 2 px `#F5F7F5`, décalage 3 px |
| S9 | Adresse inconnue (et dans un sous-dossier) | Statut 404, page « Cette page n’existe pas, ou plus. », retour à `/` |
| S10 | Textes | Politique identique à la partie 1 de `politique-de-confidentialite.md` ; textes et textes alternatifs de la spécification ; 0 « vous/votre/vos », 0 « natation », aucun mot de promesse |
| S11 | Liens internes et ancres | Tous valides ; liens Google Play masqués tant que la fiche n'est pas publique |
| S12 | Poids de l'accueil, 390 px, sans cache | ≤ 700 Ko (mesuré : 134 Ko, 4 requêtes) |
| S13 | Après dépôt sur Cloudflare Pages (non fait) | En-têtes présents, `/google-play` selon la décision R4, `.html` → adresse sans extension, 404 |

**Résultat (08/12/2026)** : vert avec réserves ; défaut du pied de page entre 1024 et 1199 px corrigé ; BUG-202 ouvert (mineur).

## 127. Natation, données : séance enregistrée et exportée, base Room 8 → 9 (084-d) — réalisation

Branche `feature/084-d-natation-donnees` (depuis `develop` `0d4835c`). Fiche : [084-d](tickets/084-d-natation-donnees-room-export.md) ; parent [084](tickets/084-regles-metier-par-sport-natation.md) (D7, note technique (a) point 2). Natation toujours masquée (D6) : rien de visible, pas de test sur téléphone.

### 127.1 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084d-1 | CA1 : migration automatique 8 → 9 validée contre `9.json` ; deux séances v8 (vélo terminé avec toutes les colonnes renseignées, trail prévu au niveau) relues **égales** à l'entité attendue, colonnes d'eau `null` ; après migration, séance de natation écrite et relue (SQL : `OPEN_WATER`, 17,5, 1, 1) ; chemin v1 → v9 | `WaterMigrationTest` | OK |
| Q-084d-2 | CA1 : convertisseur du lieu par son nom ; nom inconnu (`LAKE_FROM_THE_FUTURE`, `pool`) ⇒ `null`, en direct et dans une base v9 (pas d'exception à la lecture) | `ConvertersTest`, `WaterMigrationTest` | OK |
| Q-084d-3 | CA2 : `toSessionEntity` — piscine (27,5 °C, sans combinaison, sans ravitaillement), eau libre 4 h (18 °C, combinaison, ravitaillement), piscine sans température (`waterTempC` nul) ; séance de vélo : colonnes d'eau nulles, air et saisie inchangés, `RECALCULATED` | `SwimmingSessionStorageTest` | OK |
| Q-084d-4 | CA2 : piscine et eau libre enregistrées par `SessionRepository.create`, relues : même lieu, eau, combinaison, ravitaillement, même `SessionRequest` ; `SessionTargets.of` ⇒ `RECALCULATED`, mêmes glucides et hydratation ; même décision « prises pendant » (piscine `None(NO_FEED_SUPPORT)`, eau libre avec ravitaillement `Allowed`) | `SwimmingSessionStorageTest` | OK |
| Q-084d-5 | CA3 : en-tête `schemaVersion` 9, `formatVersion` 2 ; aller-retour piscine + eau libre avec ravitaillement (clés écrites, entités identiques) ; profil `mainSport = SWIMMING`, `sports` {RUNNING, SWIMMING} exporté puis réimporté | `WaterBackupTest` | OK |
| Q-084d-6 | CA3 : fichier du schéma 8 sans clé d'eau (vélo + natation du 084-c) importé, colonnes d'eau nulles ; lieu inconnu ⇒ aucun lieu ; colonnes d'eau sur une séance de vélo, ravitaillement en piscine ou type inattendu ⇒ fichier refusé (`INVALID`) | `WaterBackupTest` | OK |
| Q-084d-7 | CA4 : fichier du schéma 9 présenté à un décodeur du schéma 8 ⇒ `FUTURE_VERSION` ; avec une séance illisible (sport inconnu) : `INVALID` pour le schéma 9, `FUTURE_VERSION` pour le schéma 8 (en-tête lu avant les séances) ; § 5.4 décrit la limite | `WaterBackupTest` | OK |
| Q-084d-8 | CA5 : séance à terre exportée **sans** aucune clé d'eau (`EncodeDefault.NEVER`) et réimportée à l'identique ; tests existants (export, import, migrations, corpus figés v7 et v8 intacts) verts sans valeur attendue changée | `WaterBackupTest`, suites existantes | OK |
| Q-084d-9 | CA6 : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug`, puis `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` | Gradle | **verte** : app 2 330 (166 ignorés), data 203 (1 ignoré), engine 611, network 143, 0 échec ; release verte |
| Q-084d-10 | **Revue + QA** : contre-épreuve — `@EncodeDefault(NEVER)` retiré de `wetsuit` ⇒ `WaterBackupTest` rouge (2 échecs, séance à terre et fichier du schéma 8) ; `waterVenueOf` remplacé par `WaterVenue.valueOf` ⇒ 3 échecs `IllegalArgumentException` (convertisseur, import, base) ; annulées, `git diff` vide | mutations temporaires | OK (tests sensibles) |
| Q-084d-11 | **Revue + QA** : lieu de nage **inconnu** (ou absent) avec `feedSupport = true` à l'import ⇒ fichier refusé `INVALID` alors qu'un lieu inconnu sans ravitaillement est toléré | sonde temporaire | **KO ⇒ BUG-203** (mineur, latent) ; corrigé, voir Q-084d-13 |
| Q-084d-12 | **Revue + QA** : `9.json` = `8.json` + quatre colonnes nullables de `session` (affinités conformes à l'entité) + empreinte ; `local.properties` ignoré par Git ; suite complète et release relancées vertes (mêmes comptes que Q-084d-9) | lecture, `diff`, `git check-ignore`, Gradle | OK |
| Q-084d-13 | **Correction BUG-203** : lieu inconnu (`SEA_FROM_THE_FUTURE`) + ravitaillement ⇒ importé (lieu `null`, ravitaillement, eau et combinaison conservés) ; clé `waterVenue` absente + ravitaillement ⇒ importé ; `POOL` + ravitaillement ⇒ toujours `INVALID` ; suite complète relancée verte : app 2 330 (166 ignorés), data 204 (1 ignoré), engine 611, network 143, 0 échec | `WaterBackupTest` (9 tests), Gradle | OK |

### 127.2 Non vérifié / points ouverts
- Modification d'une séance (023) : `SessionForm` n'a pas encore de champs d'eau (084-e) ; `SessionEditing.formOf` ne relit donc pas les colonnes d'eau. Le 084-e devra pré-remplir le formulaire depuis ces colonnes (ou `storedRequest()`), sinon « Mettre à jour » d'une séance de natation perdrait ses conditions d'eau.
- Aucun écran ne lit encore les colonnes (historique 084-f / 084-j).
- BUG-203 : lieu de nage inconnu + ravitaillement ⇒ fichier refusé à l'import (tolérance du CA1 incomplète) — **corrigé** (Q-084d-13).

## 128. Natation, saisie d'une séance : piscine / eau libre, ravitaillement, eau, ressenti (084-e) — réalisation

Branche `feature/084-e-natation-saisie` (depuis `feature/084-d-natation-donnees`). Fiche : [084-e](tickets/084-e-natation-saisie.md) ; parent [084](tickets/084-regles-metier-par-sport-natation.md) (D1, D2, D6) ; maquette [084-a](design/084-natation.md) § 1. Natation toujours masquée (D6) : les tests ouvrent le formulaire avec le sport fixé ; rien à vérifier sur téléphone.

### 128.1 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084e-1 | CA1 : sport d'eau lu sur le catalogue (`waterVenues`), piscine par défaut ; piscine : ravitaillement jamais envoyé, pas d'interrupteur ; eau libre avec et sans ravitaillement (`Allowed` / `None(NO_FEED_SUPPORT)` sur 3 h) ; retour en piscine ⇒ ravitaillement à faux | `SwimmingSessionFormTest`, `SwimmingFormScreenTest` | OK |
| Q-084e-2 | CA2 : pas de bloc Météo ni « Récupérer la météo » ; bloc « Conditions de l'eau » replié sur la valeur par défaut, déplié : champ, combinaison, « Revenir à la valeur par défaut » ; résumé du réglage après repli, saisie gardée | `SwimmingFormScreenTest` | OK |
| Q-084e-3 | CA2 : température absente (défaut moteur), saisie (22,5 ; 0 ; 40 acceptés), illisible (`INVALID`), hors bornes (40,5 ; -1 ; 55) ⇒ `WATER_TEMPERATURE_OUT_OF_RANGE` sur `SessionField.WATER_TEMPERATURE`, message du moteur une seule fois sous le champ, bloc forcé déplié ; combinaison avec / sans température | `SwimmingSessionFormTest`, `SwimmingFormScreenTest` | OK |
| Q-084e-4 | CA3 : modes `LEVEL` / `RPE` identiques à la course, 5 niveaux affichés, ni IF ni puissance ni FTP ni travail prévu dans la saisie | `SwimmingSessionFormTest`, `SwimmingFormScreenTest` | OK |
| Q-084e-5 | CA4 : `toRequest()` (eau seulement pour un sport d'eau, météo de l'air seulement à terre) ; passage à la natation vide météo, prévision, pic ; natation eau libre avec ravitaillement → vélo ⇒ champs d'eau vidés, séance valide (même avec une saisie restaurée incohérente) | `SwimmingSessionFormTest` | OK |
| Q-084e-6 | CA5 / CA7 : ViewModel ouvert avec le sport fixé : erreur hors bornes puis calcul, enregistrement (colonnes d'eau, météo `NONE`), **aucune** position ni prévision malgré la permission ; modification (`formOf` et parcours « Modifier ») : eau relue, même entrée moteur ; `storedRequest()` depuis les colonnes ; replanification (`NOT_AUTO`, eau conservée, aucune prévision) ; pré-calcul de l'accueil d'une séance de natation sans position ni prévision | `SwimmingSessionFlowTest` | OK |
| Q-084e-7 | CA6 : interrupteurs en ligne entière (`ToggleableState`), ligne repliable (`stateDescription`), cibles ≥ 48 dp (ravitaillement, ligne repliée, combinaison, bouton texte) | `SwimmingFormScreenTest` | OK |
| Q-084e-8 | CA7 : captures de contrôle `084-e-piscine-*`, `084-e-eau-libre-ravitaillement-*`, `084-e-eau-hors-bornes-*` (clair / sombre, 100 / 200 %, haut / bas, 24 images) | `SwimmingFormCaptureTest` (`FUEL_CAPTURES_DIR`) | OK, relues |
| Q-084e-9 | Non-régression : aucun test existant modifié (`git diff --stat -- app/src/test` vide), corpus `golden/engine-v7` et `engine-v8` intacts, garde-fous `SportCatalogGuardTest` et `NumberUnitSpaceGuardTest` verts | suites existantes | OK |
| Q-084e-10 | CA8 : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug`, puis `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` | Gradle | **verte** : app 2 357 (169 ignorés), data 204 (1 ignoré), engine 611, network 143, 0 échec ; release verte |

### 128.2 Non vérifié / points ouverts
- Tuile « Natation » visible seulement quand la saisie porte déjà ce sport (`sportChoices`) : inatteignable avant le 084-j, à confirmer en revue (D6).
- Écran de résultat d'une séance de natation : 084-f. CI à constater sur la PR.

### 128.3 Revue + QA (08/12/2026, tête `68a92ba`)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084e-11 | Contre-épreuve 1 : `withSport` ne vide plus les champs d'eau en quittant la natation | `SwimmingSessionFormTest` | rouge comme attendu (« leaving swimming resets the water fields … », l. 179), annulée |
| Q-084e-12 | Contre-épreuve 2 : `toRequest()` envoie le ravitaillement sans regarder le lieu | `SwimmingSessionFormTest`, `SwimmingSessionFlowTest` | rouge comme attendu (3 tests), annulée |
| Q-084e-13 | « Récupérer la météo » appelé sur une séance de natation (point d'entrée public du ViewModel, utilisé aussi par `pickWorkout` au 084-h) : ni position ni prévision ; contre-épreuve (garde de `startFetch` retirée) rouge, annulée | `SwimmingSessionFlowTest` (test ajouté par la QA) | OK |
| Q-084e-14 | « 18 à 24 °C » des chaînes (résumé replié, sous-titre déplié) = ligne « sans température » de la table du moteur (`waterSweat.bands`, `withoutTemperatureMlPerHour`) ; contre-épreuve (« 18 à 25 ») rouge, annulée | `SwimmingSessionFlowTest` (test ajouté par la QA) | OK |
| Q-084e-15 | Correction d'une température hors bornes : le bloc forcé déplié doit le rester pendant la saisie | `SwimmingWaterBlockQaTest` (ajouté, `@Ignore` BUG-204) | **KO** : le bloc se replie au premier caractère → [BUG-204](tickets/BUG-204-natation-bloc-eau-se-replie-pendant-la-correction.md) |
| Q-084e-16 | Captures relues (piscine, eau libre avec ravitaillement, hors bornes ; clair / sombre ; 100 / 200 %) | lecture des PNG | OK : ni débordement ni texte coupé ; écarts à la maquette reportés au 084-j (tuile Natation sur une 2e rangée, icône provisoire, marques bassin / bouée, coche du curseur) |
| Q-084e-17 | Suite complète après ajout des tests QA, puis release | Gradle | **verte** : app 2 360 (170 ignorés, dont BUG-204 et les 3 captures), data 204 (1 ignoré), engine 611, network 143, 0 échec ; `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` vert (tâches à jour, code de production inchangé depuis la réalisation) |

## 129. Natation, résultat d'une séance : rien pendant, conseils avant / après, détail d'après l'eau (084-f) — réalisation

Branche `feature/084-f-natation-resultat` (depuis `develop`, 084-b à 084-e fusionnés). Fiche : [084-f](tickets/084-f-natation-resultat-et-conseils.md) ; parent [084](tickets/084-regles-metier-par-sport-natation.md) (D4, note technique (b)) ; maquette [084-a](design/084-natation.md) « résultat ». Natation toujours masquée (D6) : les tests construisent le calcul ou ouvrent l'écran avec le sport fixé ; rien à vérifier sur téléphone.

### 129.1 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084f-1 | CA1 : `intakesDuring` = `None` ⇒ « Rien à prendre » et sa raison (piscine, eau libre sans ravitaillement, séance de 1 h 30 ou moins, sport) ; ligne « 0 g · 0 mL · 0 mg » en piscine seulement ; ni jauges, ni totem, ni « Composer le ravito » ; « Modifier » seul une fois enregistrée | `SwimmingResultModelTest`, `SwimmingResultScreenTest`, `SwimmingResultTextsTest` | OK |
| Q-084f-2 | CA2 : Avant (repas 2 à 3 h, verre d'eau au moins 2 h, collation 30 à 60 g dans les 60 min dès 75 min, pas en piscine 60 min) ; Après (« Bois selon ta soif », 24 à 30 g dans les 15 min, « Ton repas habituel ») ; après la séance ni « beaucoup » ni volume chiffré | `SwimmingResultModelTest`, `SwimmingResultTextsTest`, `SwimmingResultScreenTest` | OK |
| Q-084f-3 | CA2 bis / CA3 : texte « eau chaude » du PO, aussi sans prise ; « prévois un accompagnateur » en eau libre sans ravitaillement 3 h, absent à 2 h et en piscine | `SwimmingResultTextsTest`, `SwimmingResultScreenTest`, `SwimmingResultModelTest` | OK |
| Q-084f-4 | CA4 : eau libre avec ravitaillement 3 h au niveau Seuil : plafonné à 60 g/h (mention sous le total, texte propre à la natation sans « à pied ») ; origine du plafond (sport, intestin entraîné au-delà de 2 h 30, sans effet, méthode plus basse) ; plafond d'eau de 400 mL/h nommé, appliqué ou non atteint | `SwimmingResultModelTest`, `SwimmingResultTextsTest`, `SwimmingResultScreenTest` | OK |
| Q-084f-5 | CA5 : détail d'après l'eau (« Estimation moyenne d'après l'eau : 22 °C… » ou « 18 à 24 °C (valeur par défaut) », lié à la table du moteur) ; sans prise : durée, perte de sueur estimée, perte de poids attendue, méthode sans phrase sur l'eau conseillée ; jamais de température de l'air, d'humidité ni de profil de sudation, y compris pour une séance venue d'Intervals.icu | `SwimmingResultModelTest`, `SwimmingResultScreenTest`, `SwimmingResultTextsTest` | OK |
| Q-084f-6 | CA6 : séance enregistrée — piscine « rien pendant » (calcul refait), eau libre avec ravitaillement avec prises, entrée illisible ⇒ cibles enregistrées toutes nulles, cibles différentes du calcul refait ⇒ cibles enregistrées ; vélo, course, trail toujours avec prises ; `SavedSessionIntakes` (accueil, historique) égal à `SessionTargets` à chaque cas | `fueling/SwimmingSessionTargetsTest` | OK |
| Q-084f-7 | CA7 : aucune chaîne de la natation (ressources, textes calculés, conseils, avertissements, méthode) ne contient froid, hypothermie, désorientation, frisson, engourdi | `SwimmingResultTextsTest` | OK |
| Q-084f-8 | « Intestin entraîné » transmis pour la natation (90 g/h au-delà de 2 h 30), jamais pour la course (changement de `SessionForm`, hors du périmètre annoncé) | `SwimmingTrainedGutTest`, `TrainedGutTest` (inchangé) | OK |
| Q-084f-9 | CA8 : captures `084-f-piscine-*`, `084-f-piscine-enregistree-*`, `084-f-piscine-detail-*`, `084-f-eau-libre-sans-ravito-*` (1 h 15), `084-f-eau-libre-sans-ravito-chaude-*` (2 h 30, 27 °C), `084-f-eau-libre-ravito-*` et `-detail-*` (3 h) ; clair / sombre, 100 / 200 %, haut / bas, 56 images | `SwimmingResultCaptureTest` (`FUEL_CAPTURES_DIR`) | OK, relues : ni débordement ni texte coupé |
| Q-084f-10 | Non-régression : aucun test existant modifié (`git diff --stat 94c5975 -- app/src/test` : seulement les 6 nouveaux fichiers), `:engine` non touché, corpus `golden/engine-v7` et `engine-v8` intacts ; garde-fous `NumberUnitSpaceGuardTest` et `PackageDependencyGuardTest` verts | suites existantes | OK |
| Q-084f-11 | CA9 : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug`, puis `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` | Gradle | **verte** : app 2 403 (176 ignorés, dont les 7 captures), data 204 (1 ignoré), engine 611, network 143, 0 échec ; release verte |

### 129.2 Non vérifié / points ouverts
- Carte de l'accueil et fiche de l'historique d'une séance sans prise : la règle est testée (`SavedSessionIntakes`) ; l'affichage est couvert depuis la revue + QA (Q-084f-13, Q-084f-14).
- Textes rédigés par le développeur à faire relire par le PO (liste dans la fiche).
- Hypothèses du moteur dans le détail (« Sans capteur de puissance… », poids et « perte d'eau tolérée » sans prise) et méthode `method_perceived` (90 g/h, trail) peu adaptées à la natation : textes du moteur, non modifiés ici.
- Bloc « À l'arrêt, toutes les 30 min » de la maquette : 084-g. CI à constater sur la PR.

### 129.3 Revue + QA (09/12/2026)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084f-12 | « Intestin entraîné » coché : le trail et le vélo sans capteur ne l'envoient toujours pas (changement de `SessionForm`) | `SwimmingTrainedGutTest` (cas ajouté) | OK |
| Q-084f-13 | Fiche d'une séance : `recordWithTargetsOf` dit « rien pendant » pour une piscine, pas pour l'eau libre avec ravitaillement, le vélo, la course ; la liste (`recordOf`) ne le calcule pas | `history/SwimmingNothingDuringRecordTest` (ajouté) | OK |
| Q-084f-14 | Carte de l'accueil : « Rien à prendre pendant » à la place des trois besoins ; besoins gardés sinon | `home/HomeHeroNothingDuringTest` (ajouté, Robolectric) | OK ; contre-épreuve (pastille seulement si `hasPlan`) rouge puis annulée |
| Q-084f-15 | Contre-épreuves : `SessionForm` sans la condition « intestin entraîné » ; bloc « Rien à prendre » seulement pour la raison `SPORT` | `SwimmingTrainedGutTest`, `SwimmingResultScreenTest` | rouges (1 + 3 tests) puis annulées, `git diff -- app/src/main` vide |
| Q-084f-16 | Détail d'une piscine 60 min : « Hypothèses retenues » | capture `084-f-piscine-detail-clair-haut.png` | **KO** : « la cible est une estimation… » et « perte d'eau tolérée » sans prise → [BUG-205](tickets/BUG-205-natation-hypotheses-du-detail-sans-prise-inexactes.md) (avant le 084-j) |
| Q-084f-17 | Méthode d'une natation avec ravitaillement | capture `084-f-eau-libre-ravito-detail-*-bas.png` | **KO** : `method_perceived` cite 90 g/h et le trail alors que l'écran dit « plafonné à 60 g/h » → à corriger dans la PR (fiche 084-f, Revue + QA, défaut 4) |
| Q-084f-18 | Captures relues (56) | lecture des PNG | OK : ni débordement ni texte coupé, contrastes corrects ; partie centrale du détail non capturée (vérifiée par `SwimmingResultScreenTest`) |
| Q-084f-19 | Suite complète et release | Gradle | **verte** : app 2 408 (176 ignorés), data 204 (1 ignoré), engine 611, network 143, 0 échec ; release verte |

### 129.4 Corrections après revue (09/12/2026)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084f-20 | Textes du PO mot pour mot (combinaison sans température, origines du plafond, méthode de l'eau avec l'hyponatrémie, texte « plafonné » de la natation), gorgées au bord en piscine (décision du porteur), séance courte | `SwimmingResultTextsTest`, `SwimmingResultScreenTest` | OK |
| Q-084f-21 | Q-084f-17 corrigé : méthode des glucides propre au sport d'eau à plafond (`method_perceived_swimming`), chiffres lus dans les règles (autres règles ⇒ autres chiffres), jamais « trail » ; course : texte commun | `SwimmingResultTextsTest`, `SwimmingResultModelTest`, `SwimmingResultScreenTest` | OK |
| Q-084f-22 | Collation sans quantités (invariant rompu) : ligne non affichée | `SwimmingResultModelTest` | OK |
| Q-084f-23 | Captures « milieu » du détail : ligne « Plafond d'eau du sport 400 mL/h », « Non atteint ici » (3 h, 22 °C) et « Appliqué » (4 h, 30 °C) ; piscine avec les gorgées au bord ; 72 images relues | `SwimmingResultCaptureTest` (`FUEL_CAPTURES_DIR`) | OK |
| Q-084f-24 | Q-084f-16 (hypothèses du moteur) : non corrigé ici → BUG-205, propositions du PO ajoutées à la fiche | — | reporté |
| Q-084f-25 | Suite complète et release | Gradle | **verte** : app 2 411 (177 ignorés), data 204 (1 ignoré), engine 611, network 143, 0 échec ; release verte |

## 130. Natation : plan d'eau libre, séance en cours sans rappel, carte accompagnateur (084-g) et BUG-201 — réalisation

Branche `feature/084-g-natation-plan` (depuis la branche du 084-f). Fiches : [084-g](tickets/084-g-natation-plan-et-seance-en-cours.md), [BUG-201](tickets/BUG-201-composition-seance-sans-prise-plante.md) ; maquette [084-a](design/084-natation.md) § 3 à § 5. Natation toujours masquée (D6) : tests à sport fixé ; rien à vérifier sur téléphone avant le 084-j.

### 130.1 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084g-1 | BUG-201 : `evaluate` (plan vide) et `proposePlan` d'une séance sans prise ne plantent plus ; jauges neutres, proposition vide, boisson ⇒ `PLANNED_WATER_ABOVE_RECOMMENDED_CEILING` ; avec prises, plafond de l'étape | `engine/NoIntakeCompositionTest` | OK |
| Q-084g-2 | `IntakeScheduler.carbSlots` : natation 3 h à 30 min = 60, 90, 120, 150 (égal à l'échéancier) ; 20 et 45 min ; vélo 90 min ; intervalle hors bornes ou durée nulle ⇒ vide | `engine/IntakeSchedulerCarbSlotsTest` | OK |
| Q-084g-3 | CA2, CA3 : eau libre 3 h avec ravitaillement : intervalle 30 (prime sur le profil), bornes 20–45, prises de 60 à 150, aucune dans les 15 dernières min, boisson placée aux prises (500 mL), pas de piste hydratation, pas de « réglage par défaut » ; piscine : aucun plan ; trail : 20 min et piste continue | `fueling/ScheduleSwimmingTest` | OK |
| Q-084g-4 | CA5 : natation : `LiveReminders.build` vide, pas de piste, intervalle 30 ; démarrage : aucune alarme, aucune notification même après l'heure des prises, service de premier plan inutile ; vélo : 4 rappels, service utile | `reminders/SwimmingRemindersTest` | OK |
| Q-084g-5 | CA5 bis, CA6, CA9 : arrêts (boisson tendue, gels, autres produits par leur nom, libellé à défaut), totaux, heures prévues / réelles (pauses), états « prochaine », « Maintenant » 5 min, « heure passée », pause qui fige | `live/CompanionPlanModelTest` | OK |
| Q-084g-6 | CA1, CA9 : accueil d'une séance sans prise : ni ravito, ni horaires, ni « Démarrer » ; conseils « avant » à l'heure (repas 3 h → 2 h, eau avant 2 h, collation dans sa fenêtre) ; `SavedSessionIntakes.outlook` (piscine : rien pendant + conseils ; vélo : aucun) | `home/HomeNothingDuringStepsTest` | OK |
| Q-084g-7 | Bloc « À l'arrêt, toutes les 30 min » : eau libre 3 h = 4 prises de 1 h à 2 h 30, mêmes bornes que l'échéancier ; absent en piscine, sans ravitaillement, à 1 h 30 et à vélo | `session/ResultWaterStopsTest` | OK |
| Q-084g-8 | CA9 : historique d'une natation terminée : prévu seul, ni « Marquer pris » ni jauges ; vélo inchangé | `history/SwimmingRecordTest` | OK |
| Q-084g-9 | Contre-épreuves : `build` sans la condition du sport (2 rouges), `heroStep` sans `nothingDuring` (1 rouge), contre-épreuve 2 du 112 `defaultFor(TRAIL)` à 30 min (2 rouges) | mutations temporaires | rouges puis annulées |
| Q-084g-10 | Captures `084-g-horaires-eau-libre-*`, `084-g-carte-accompagnateur-*` (prévue, réelle), `084-g-seance-en-cours-*` (prochaine, maintenant, fin), `084-g-accueil-sans-prise-*`, `084-g-resultat-eau-libre-arrets-*` ; clair, sombre, 200 % | `live/SwimmingPlanCaptureTest` (`FUEL_CAPTURES_DIR`) | OK, relues ; boutons du bas et ligne de la carte corrigés à 200 % |
| Q-084g-11 | Non-régression : aucun test existant modifié, corpus `golden/engine-v7` et `engine-v8` intacts ; garde-fous `SportCatalogGuardTest`, `ScheduleParametersGuardTest`, `PackageDependencyGuardTest`, `NumberUnitSpaceGuardTest` verts | suites existantes | OK |
| Q-084g-12 | CA8 : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug`, puis `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` | Gradle | **verte** : app 2 444 (185 ignorés, dont les captures), data 204 (1 ignoré), engine 620, network 143, 0 échec ; release verte |

### 130.2 Non vérifié / points ouverts
- Essai sur le S25 (aucune notification pendant une séance de natation démarrée) et CI : à faire (natation masquée jusqu'au 084-j).
- Heures des conseils de l'accueil : constantes d'affichage par code de conseil (voir la fiche).
- Éditions de l'échéancier (eau plate et sel déplacés avant 45 min) : PO = signaler (relecture du 09/12, Q2) ; reporté au 084-j (voir sa fiche).
- Textes nouveaux à faire relire par le PO (liste dans la fiche).

### 130.3 Revue + QA (09/12/2026, tête `1e2d864`)
Verdict : **vert avec réserves** (détail dans la fiche [084-g](tickets/084-g-natation-plan-et-seance-en-cours.md) ; BUG-201 vert).

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084g-13 | BUG-201 sans effet hors séance sans prise : plafond = valeur de l'étape dès qu'elle existe ; corpus `golden/engine-v7` / `engine-v8` non modifiés ; `ENGINE_VERSION` inchangée à bon droit (aucune valeur calculée ne change) | lecture du diff, `git diff --name-only`, `NoIntakeCompositionTest` | OK |
| Q-084g-14 | Contre-épreuve QA : `LiveSessionService.needed` ⇒ `true` | mutation temporaire, `SwimmingRemindersTest` | rouge (1), annulée |
| Q-084g-15 | Contre-épreuve QA : `SessionRecord.tracksIntakes` ⇒ `true` | mutation temporaire, `SwimmingRecordTest` | rouge (1), annulée ; `git diff` vide ensuite |
| Q-084g-16 | Captures relues (clair, sombre, 200 %) : pas de débordement ; carte accompagnateur claire dans les trois variantes ; total 130 g contre 4 × 33 g affichés | lecture des PNG | **BUG-206** |
| Q-084g-17 | Frise de la séance en cours : arrêt passé en perle barrée (« sautée ») au lieu de « gris plein » ; description « prises faites » ; « prochaine » sur l'arrêt « Maintenant » | capture `084-g-seance-en-cours-maintenant-clair`, code | **BUG-207** |
| Q-084g-18 | Historique d'une natation : « Non confirmé » après `markMissed`, « Pas démarrée » pour une séance sans prise passée, conseils « Après » absents | lecture du code (natation masquée) | **BUG-208** |
| Q-084g-19 | Suite complète + release (`INTERVALS_CLIENT_ID=fake-xxx`) | Gradle | **verte** : app 2 444 (185 ignorés), data 204 (1 ignoré), engine 620, network 143, 0 échec ; lint, spotless, `assembleDebug`, `assembleRelease`, `checkReleaseApiKeyEntryAbsent` verts (résultats de l'appli repris du cache de build, entrées identiques au code relu) |

Non vérifié : autorisation des notifications non demandée pour la natation (relu dans le code, pas de test auto) ; recette PO de la composition eau libre 3 h (prise unique ≤ 60 g / 300 mL) ; CI ; essai S25 (après le 084-j).

### 130.4 Corrections après revue (09/12/2026, développeur, sur `11cd4f8`)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084g-20 | BUG-206 : lignes à une décimale si besoin (« 32,5 g »), total = somme des lignes affichées (4 × 32,5 = 130 ; 3 × 10,04 ⇒ 10 g par ligne, total 30 g) ; carte empilée si glucides décimaux | `live/CompanionPlanModelTest` | OK |
| Q-084g-21 | BUG-207 : arrêt passé = `PearlKind.PASSED` (gris plein), aucune perle `SKIPPED` / `DONE`, `done` = 0 ; description « N arrêts, prochain à HH:MM » ; pas de « prochaine » sur « Maintenant » | `live/CompanionPlanModelTest`, capture `084-g-seance-en-cours-maintenant-*` | OK |
| Q-084g-22 | BUG-208 : fin d'une natation sans aucun arrêt `MISSED` ; vélo : `PENDING`/`FIRED` ⇒ `MISSED` inchangé | `reminders/SwimmingRemindersTest`, `LiveSessionControllerQaTest` (existant, non modifié) | OK |
| Q-084g-23 | BUG-208 : natation prévue passée « Terminée » (vélo, course : « Pas démarrée ») ; lignes « Après » dans l'ordre du résultat ; fiche d'une piscine enregistrée avec conseils « Après » et récupération du moteur ; prises sans statut | `history/SwimmingRecordTest`, captures `084-g-historique-*` | OK |
| Q-084g-24 | Textes PO : « 2 × Compote pomme », « Total : 90 g de glucides » sans boisson, décompte 17 min / 1 h / 1 h 20, « de 1 h à 2 h 30 de nage » ; « 1 h 00 » inchangé par défaut | `live/CompanionTextsTest` (Robolectric) | OK |
| Q-084g-25 | Contre-épreuves : `markMissed` sans condition, `kindOf` sans condition, total sur valeurs exactes, `PASSED` ⇒ `SKIPPED` | mutations temporaires | 5 rouges, annulées |
| Q-084g-26 | Captures relues : carte réelle, séance en cours « Maintenant », fiche natation terminée, fiche piscine passée, bloc « À l'arrêt » ; clair, sombre, 200 % | `live/SwimmingPlanCaptureTest` | OK |
| Q-084g-27 | Suite complète (`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug`) + release (`INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent`) | Gradle | app 2 456 (187 ignorés, dont les captures), engine 620, network 143 : 0 échec ; spotless, lint, `assembleDebug`, release verts. **data : 19 échecs d'environnement** (`SecretStoreTest`, `SecretStoreQaTest`, `IntervalsAccountOAuthTest` : `SecurityException: Framework jar verification can not be initialized` du JCE du JDK 23, aussi avec `--no-daemon`) ; module `data` et sa dépendance `engine` non modifiés (`git status` vide), verts (204) plus tôt le même jour : à relancer par la QA / la CI |

Reporté au 084-j (fiche) : signal « prise hors de la fenêtre des arrêts » (Q2 du PO), « grosse prise d'un coup », champ du moteur pour les heures des conseils, écran « Plan de la séance », relecture diététicien (CA20).

## 131. Natation : import Intervals.icu, `Swim` et `OpenWaterSwim` (084-h) — réalisation

Branche `feature/084-h-natation` (depuis la branche du 084-g, PR #159). Fiche : [084-h](tickets/084-h-natation-intervals-icu.md) ; CA17 et D1 de la fiche [084](tickets/084-regles-metier-par-sport-natation.md). Natation toujours masquée des listes de choix (D6), mais les séances `Swim` / `OpenWaterSwim` d'Intervals.icu s'affichent désormais en natation dans l'accueil et la liste : fusion juste avant le 084-j, sans version installée ni publiée entre les deux (CA4).

### 131.1 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084h-1 | CA1 : `typesOf(SWIMMING) = { Swim, OpenWaterSwim }` ; `typeOf(POOL) = Swim`, `typeOf(OPEN_WATER) = OpenWaterSwim`, aller-retour par `waterVenueOf` ; types d'un sport d'eau = types de ses variantes ; aucun type à terre, inconnu ou de casse différente (`swim`) ne donne de variante ; un type n'appartient qu'à un sport | `network/IntervalsSportTypesTest` | OK |
| Q-084h-2 | CA2, CA5 (`MockEngine`, fixture construite `events_swim.json`) : `Swim` ⇒ natation, piscine, 45 min, Facile ; `OpenWaterSwim` ⇒ natation, eau libre, 90 min, Tempo ; ni IF, ni FTP (`icu_ftp` ignoré), ni travail prévu, ni puissance des blocs, rien à compléter | `network/SwimmingEventsTest` | OK |
| Q-084h-3 | CA3 : type inconnu (`NordicSki`) ⇒ sport `null`, « Sport » à compléter, pas de variante, FTP lue comme avant ; sports à terre : aucune variante, FTP lue comme avant | `network/SwimmingEventsTest`, `SportMappingQaTest` | OK |
| Q-084h-4 | CA2 : `toPrefill` transmet le lieu, ni IF ni travail prévu ni distance, mode Type de séance ; formulaire : `Swim` ⇒ piscine, `OpenWaterSwim` ⇒ eau libre, ravitaillement proposé mais **à faux**, durée et niveau repris ; requête : lieu, `feedSupport` faux, eau `null` (défaut du moteur), sans combinaison, sans météo de l'air ni FTP ; lieu non proposé par le sport ignoré ; sans lieu ⇒ piscine | `session/SwimmingIntervalsPrefillTest` (JVM) | OK |
| Q-084h-5 | CA2 (ViewModel + Room) : `OpenWaterSwim` ouvert depuis l'accueil ⇒ résultat direct en eau libre sans ravitaillement, origine Intervals.icu, météo `NONE`, bandeau du résultat sans météo de l'air (`showsAirConditions` faux, note du 084-f) ; `Swim` ⇒ piscine ; choix dans la liste ⇒ formulaire eau libre pré-rempli ; jamais de position ni de prévision | `session/SwimmingIntervalsFlowTest` (Robolectric) | OK |
| Q-084h-6 | Captures `084-h-liste-natation`, `084-h-eau-libre-preremplie-{clair,sombre}-{haut,bas}` | `session/SwimmingIntervalsCaptureTest` (`FUEL_CAPTURES_DIR`) | OK, relues |
| Q-084h-7 | Non-régression : tests vélo, course, trail non modifiés ; seules les lignes « natation inconnue » de trois tests `:network` (D6 provisoire) suivent le ticket (`IntervalsSportTypesTest`, `SportMappingQaTest`, `IntervalsClientTest`) ; corpus `golden/engine-v7` et `engine-v8` intacts ; `SportCatalogGuardTest` vert | suites existantes, `git diff` | OK |
| Q-084h-8 | CA6 : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug`, puis `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` | Gradle | **verte** : app 2 468 (189 ignorés, dont les captures), data 204 (1 ignoré), engine 620, network 151, 0 échec ; release verte |

### 131.2 Non vérifié / points ouverts
- Type `Swim` / `OpenWaterSwim` d'un **vrai** événement planifié (`/athlete/{id}/events`) : à constater sur une séance du porteur (vérification de l'API de la fiche) ; les tests reposent sur une fixture construite d'après le schéma OpenAPI.
- CI ; essai sur le S25 après le 084-j.

### 131.3 Revue + QA (09/12/2026) — verdict vert (fusion juste avant le 084-j)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084h-9 | Tests existants modifiés : lignes natation seulement, cas « type inconnu » toujours couvert (`swim`, `NordicSki`, `null`) ; aucune ligne vélo, course, trail touchée | `git diff` relu | OK |
| Q-084h-10 | `Swim` sans durée ni intensité ⇒ piscine, `DURATION` + `INTENSITY` à compléter, sans FTP | `network/SwimmingEventsTest` (ajout QA) | OK |
| Q-084h-11 | Étapes de natation en distance à cible `%pace`, répétitions gardées, sans puissance (`icu_ftp` sans effet) | `network/SwimmingEventsTest` (ajout QA) | OK |
| Q-084h-12 | Pré-calcul de l'accueil (025) d'un `OpenWaterSwim` : eau libre, sans ravitaillement, eau `null`, sans FTP, météo `NONE`, ni position ni prévision | `session/SwimmingIntervalsFlowTest` (ajout QA) | OK |
| Q-084h-13 | Tests de l'appli qui prenaient `Swim` pour un type inconnu : `CyclingWithoutFtpLevelQaTest` (cas inconnu par `NordicSki`, ligne `Swim` ajoutée), `IntervalsQaTest` (`NordicSki`) | tests corrigés | OK |
| Q-084h-14 | Contre-épreuves : sans le lieu appliqué dans `prefilled` et sans le garde FTP du mappeur ⇒ 6 échecs ; annulées (`git diff` vide) | Gradle ciblé | OK |
| Q-084h-15 | Masquage D6 si fusion seule : « Natation » (icône provisoire) dans l'accueil et la liste, parcours de natation complet, pas de puce dans le filtre de l'historique, page méthode sans natation, BUG-205 visible ; aucun plantage attendu | relecture + suites | Cohérent mais sport incomplet visible : ordre de fusion imposé (pas de garde), voir la fiche |
| Q-084h-16 | Suite complète relancée (`--rerun` sur les tests) + release | Gradle | **verte** : app 2 468 (189 ignorés), data 204 (1 ignoré), engine 620, network 151 ; release verte |


## 132. Natation : page « Comment c'est calculé » (084-i) — réalisation

Branche `feature/084-i-natation-methode` (depuis la branche du 084-g). Fiche : [084-i](tickets/084-i-natation-page-methode.md). Natation toujours masquée (D6) : la section est cachée par défaut (`showSwimming = Sport.SWIMMING.ui.offered`) ; les tests et les captures la montrent explicitement.

### 132.1 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084i-1 | CA1 : faits de la natation = règles du moteur v8 (90 min, 120 min, 60 / 90 g/h au-delà de 150 min, 30 min de 20 à 45, fenêtres 45 / 15, première prise 60 min, eau aux arrêts, 400 mL/h, 80 %, 4 paliers et leurs bornes, combinaison 22 °C / 500 mL/h, sans température 300 mL/h, eau chaude 28 / 24 °C, conseils, collation 30–60 g dès 75 min) | `settings/MethodSwimmingTest` | OK |
| Q-084i-2 | CA3 : faits lus par `scheduleFor(SWIMMING)` / `rulesFor(SWIMMING)` ; échéancier commun de la page inchangé (20 min) ; garde-fou : exception unique `MethodFacts.kt` toujours réelle et unique | `MethodSwimmingTest`, `ScheduleParametersGuardTest` (non modifié) | OK |
| Q-084i-3 | Première prise = créneau de `IntakeScheduler.carbSlots` (intervalle 25 ⇒ 50 min ; sans fenêtre propre ⇒ 30 min) | `MethodSwimmingTest` | OK |
| Q-084i-4 | Plafond effectif = le plus bas du sport et de la méthode (méthode à 55 ⇒ 55 g/h, phrase « intestin entraîné » retirée) | `MethodSwimmingTest` | OK |
| Q-084i-5 | CA4 : textes par défaut avec les valeurs du moteur (durées « 1 h 30 », « 2 h », « 2 h 30 », « 1 h » ; table ; conseils `engine_advice_*` du résultat ; statut en dernier bloc) | `MethodSwimmingTest` | OK |
| Q-084i-6 | CA4 : mutation des paramètres de test (durées, plafonds, intervalle, eau, table à 2 paliers, eau chaude 29,5 °C, collation) ⇒ texte changé, anciennes valeurs absentes ; règle `null` ⇒ phrase retirée ; seuil de conseil > 0 ⇒ « (séance de 1 h ou plus) » | `MethodSwimmingTest` | OK |
| Q-084i-7 | Libellés des 9 formes de bornes d'un palier ; bornes déduites des paliers du moteur | `MethodSwimmingTest` | OK |
| Q-084i-8 | CA2, CA10 : tutoiement, aucun nombre en dur hors arguments (années des publications exceptées), aucun mot « froid », « hypotherm », « désorient » dans les chaînes, les sources et les textes rendus ; pas de nom concurrent | `MethodSwimmingTest`, `NumberUnitSpaceGuardTest` | OK |
| Q-084i-9 | D6 : page par défaut sans la section ni ses sources ; avec `showSwimming` : chaque bloc et chaque source affichés, sections communes présentes ; défilement jusqu'au statut et à la dernière source à 200 % | `MethodSwimmingTest` (Robolectric, Compose) | OK |
| Q-084i-10 | Captures `084-i-methode-natation-*` : de « Natation » au bas de la page ; clair, sombre (7 pages), clair-200, sombre-200 (20 pages) | `settings/MethodSwimmingCaptureTest` (`FUEL_CAPTURES_DIR`) | OK, relues ; écart ajouté après la table |
| Q-084i-11 | Non-régression : aucun test existant modifié ; `MethodFactsTest`, `AboutMethodScreensTest`, `MethodAboutQaTest` verts ; corpus `golden/engine-v7` et `engine-v8` intacts ; `ENGINE_VERSION` inchangée | suites existantes, `git diff --name-only` | OK |
| Q-084i-12 | CA5 : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug`, puis `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` | Gradle | **verte** : app 2 469 (188 ignorés, dont les captures), data 204 (1 ignoré), engine 620, network 143, 0 échec ; spotless, lint, `assembleDebug`, release verts (data, engine, network repris du cache de build : modules non modifiés) |

### 132.2 Non vérifié / points ouverts
- Relecture des textes par le PO (liste et 3 questions dans la fiche) ; CI.
- Sur téléphone : rien à voir avant le 084-j (section cachée) ; au 084-j, retirer `showSwimming` avec `SportUi.offered`.

### 132.3 Revue + QA (09/12/2026)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084i-13 | Contre-épreuve sur le moteur : règles natation (90 → 100 min, 60 → 55 g/h, début 45 → 65 min), palier 18–24 °C inclus → 18–25 °C exclu, plafond de la méthode 90 → 80 g/h ⇒ texte rendu changé (1 h 40, 55 g/h, 80 g/h, 65 min, première prise 1 h 30, « De 18 à moins de 25 °C », « De 25 à 28 °C ») ; annulé, diff vide | `MethodSwimmingTest` sur moteur modifié | OK |
| Q-084i-14 | Bornes affichées de la table de sueur = bornes du moteur (`bandRateAt`, incluse / exclue), table par défaut et table de test à bornes mêlées ; « au-delà » de l'eau chaude = `isWarm` strict ; « à partir de » de la combinaison = plancher inclus (`SessionEngine`) ; mutation de `sweatBands` ⇒ échec | `settings/MethodSwimmingBoundsQaTest` (nouveau, 4) | OK |
| Q-084i-15 | Masquage D6 noté au 084-j (retrait de `showSwimming`) | fiche 084-j | ajouté par la QA |
| Q-084i-16 | Suite complète + release | Gradle | **verte** : app 2 473 (188 ignorés), data 204 (1 ignoré), engine 620, network 143, 0 échec ; spotless, lint, `assembleDebug`, `assembleRelease`, `checkReleaseApiKeyEntryAbsent` verts (data, engine, network, release : à jour depuis le cache, modules et code de production inchangés) |

Non vérifié : CI ; relecture des textes par le PO ; téléphone (section cachée avant le 084-j).

### 132.4 Corrections après relecture du PO (09/12/2026, développeur, sur `09bad12`)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084i-17 | Textes du PO (bloquants : accompagnateur « En eau libre », glucides « course à pied et en trail » + « une séance facile reçoit donc peu », « Ces valeurs valent sans combinaison. », `advice_from` après le point, statut sans redite avec la durée « intestin entraîné » ; recommandés : intro, eau libre, « remplace », bornes « et jusqu'à » / « et moins de ») ; aucun chiffre en dur, tutoiement, CA10 | `settings/MethodSwimmingTest` (attentes mises à jour, assertions ajoutées) | OK |
| Q-084i-18 | Bornes affichées = bornes du moteur avec les nouveaux libellés | `settings/MethodSwimmingBoundsQaTest` (libellés adaptés) | OK |
| Q-084i-19 | Captures `084-i-methode-natation-*` refaites (clair, sombre 7 pages ; 200 % 21 pages), relues | `MethodSwimmingCaptureTest` | OK |
| Q-084i-20 | Suite complète + release | Gradle | **verte** : app 2 473 (188 ignorés), data 204 (1 ignoré), engine 620, network 143, 0 échec ; spotless, lint, `assembleDebug`, `assembleRelease`, `checkReleaseApiKeyEntryAbsent` verts (data, engine, network à jour : non modifiés) |

Retouches des sections communes (question 5 du PO) reportées dans la fiche 084-j. Non vérifié : CI.

## 133. Natation visible (084-j) et BUG-205 — réalisation

Branche `feature/084-j-natation-visible`. Fiches : [084-j](tickets/084-j-natation-catalogue-visible.md), [BUG-205](tickets/BUG-205-natation-hypotheses-du-detail-sans-prise-inexactes.md). Fin du masquage D6 : la natation est proposée partout.

### 133.1 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084j-1 | BUG-205 : séance sans prise (piscine 60 min, eau libre sans ravitaillement) ⇒ ni hypothèse de cible ni « perte d'eau tolérée » ; avec ravitaillement et à terre : liste inchangée ; liste exacte des hypothèses retirées | `engine/.../NoIntakeAssumptionsTest`, `session/SwimmingAssumptionsTest` | OK |
| Q-084j-2 | BUG-205 : résultat du moteur et sorties figées inchangés (tri à l'affichage) ; corpus `golden/engine-v7` et `engine-v8` intacts et verts, `ENGINE_VERSION` 8 | `GoldenCorpus*`, `git diff --name-only` | OK |
| Q-084j-3 | Fenêtre des arrêts (PO 084-g, Q2) : en natation, eau plate déplacée à 30 min ou à 170 min (3 h) ⇒ `INTAKE_IN_NO_CARB_WINDOW` ; bornes 45 et 165 min comprises ; vélo : eau plate jamais signalée, gel à 5 min toujours signalé | `engine/.../IntakeWindowTest` | OK |
| Q-084j-4 | Textes de la fenêtre des arrêts (45 et 15 min lues dans `scheduleFor(SWIMMING)`) ; vélo, course, trail : texte commun et tous les avertissements identiques | `fueling/StopsWindowTextsTest` | OK |
| Q-084j-5 | CA1, CA2 : liste des sports = tout le catalogue ; icône `ic_sport_swimming` ; formulaire, onboarding avec les 4 sports | `SportUiTest`, `SwimmingFormScreenTest`, `SwimmingVisibleJourneyTest` | OK |
| Q-084j-6 | Tuiles : 4 colonnes si chaque libellé tient, sinon 2 (jamais 3 + 1), largeurs égales | `ChoiceGroupModelTest` ; captures `084-j-choix-du-sport-*`, `084-e-piscine-*` | OK (4 à 100 %, 2 × 2 à 200 %) |
| Q-084j-7 | « Natation · Piscine » / « Natation · Eau libre » ; sport à terre ou lieu hors catalogue : sport seul ; contenu d'un arrêt « 125 mL de boisson + 1 gel » (insécable), libellé seul si les produits sont inconnus | `session/SwimmingVisibleTextsTest` | OK |
| Q-084j-8 | Aide « intestin entraîné » : texte exact avec 90 g/h au-delà de 2 h 30 en eau libre ; repli sur le texte du vélo sans plafond de natation | `profile/TrainedGutHelpTest`, `settings/TrainedGutQaTest` (texte attendu adapté) | OK |
| Q-084j-9 | Méthode : section « Natation » toujours affichée ; « À terre, » et renvoi au plafond de la natation | `MethodSwimmingTest` (adapté) | OK |
| Q-084j-10 | CA4 (`RealAppRule`) : onboarding avec la natation ; piscine 60 min (accueil « Voir les conseils » ⇒ résultat « Rien à prendre ») ; eau libre 3 h avec ravitaillement (« Démarrer » ⇒ aucune alarme, aucune notification, aucun service ; carte accompagnateur depuis le menu de la séance) ; export puis import (lieu et ravitaillement gardés) | `session/SwimmingVisibleJourneyTest` | OK |
| Q-084j-11 | CA3 : `Swim` / `OpenWaterSwim` dans l'accueil et Nouvelle séance | `SwimmingIntervalsFlowTest` (084-h, inchangé) | OK |
| Q-084j-12 | Garde-fou des paquets : modèle des arrêts déplacé dans `domain/` (`CompanionPlanModel`), libellés d'eau et `sportLabel` dans `ui/`, textes de l'échéancier dans `feature/fueling` ; une entrée ajoutée à `SHARED_DISPLAY` (`live.CompanionTexts`) | `PackageDependencyGuardTest` | OK |
| Q-084j-13 | Captures `084-j-icone-*`, `084-j-choix-du-sport-*`, `084-j-accueil-*`, `084-j-historique-*`, plus celles des 084-e à 084-i refaites ; clair, sombre, 200 % | `SwimmingVisibleCaptureTest` et tests de captures existants (`FUEL_CAPTURES_DIR`) | OK, relues |
| Q-084j-14 | Suite complète + release | Gradle | **verte** : app 2 507 (194 ignorés), data 204 (1 ignoré), engine 627, network 153, 0 échec ; spotless, lint, `assembleDebug`, `assembleRelease`, `checkReleaseApiKeyEntryAbsent` verts |

### 133.2 Non vérifié / points ouverts
- Recette PO (CA6), relecture des textes nouveaux par le PO, CI, installation sur le S25 (autorisation des notifications non demandée sans rappel : vérifiée par test, pas sur l'appareil).
- À 200 %, la ligne de l'historique d'une natation passe sur 3 lignes (« Natation · / Piscine · / 1 h 00 ») : même mise en page que les autres sports, plus visible avec la variante.
- Questions ouvertes (architecte, designer, porteur) : voir l'inventaire de la fiche 084-j.

### 133.3 Revue + QA (09/12/2026) — verdict vert
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084j-15 | Corpus figés : aucun fichier de `golden/engine-v7`, `golden/engine-v8` ni `domain/golden/` modifié ; `ENGINE_VERSION` 8 | `git diff --name-only 140c3e5..HEAD`, `GoldenCorpusTest` (7), `GoldenCorpusV8Test` (8) | OK |
| Q-084j-16 | Plus aucune trace de `offered` / `OFFERED_SPORTS` / `sportChoices` / `showSwimming` | grep du code | OK |
| Q-084j-17 | Contre-épreuve : fenêtre des arrêts limitée aux glucides | `IntakeWindowTest` | échoue comme attendu, annulée |
| Q-084j-18 | Contre-épreuve : `PERCEIVED_EFFORT_ESTIMATE` hors « cible pendant » | `NoIntakeAssumptionsTest` | 3 échecs attendus, annulée |
| Q-084j-19 | Contre-épreuve : masquage remis (`SPORTS` sans sport d'eau) | `SportUiTest`, `SwimmingFormScreenTest`, `SwimmingVisibleJourneyTest` | 3 échecs attendus, annulée |
| Q-084j-20 | Charge de la plus grosse prise en eau libre avec ravitaillement (intervalle par défaut 30 min, sans intestin entraîné, poids 70 kg, favoris du corpus) ; 1 h 31 / 1 h 34 à 40 min | `session/SwimmingStopLoadTableTest` (ajouté par la QA, tableau ci-dessous) | OK : 1 arrêt de 1 h 31 à 1 h 44, 2 à 2 h 10, 4 à 3 h ; aucun arrêt à 40 min (tout non placé) |
| Q-084j-21 | Captures relues : icône, choix du sport, accueil, historique, détail sans prise, méthode, fiche de l'historique ; clair, sombre, 200 % | lecture | OK (remarques : « Eau / libre » coupé à 200 % dans l'historique, coche de tuile hors maquette) |
| Q-084j-22 | Suite complète forcée + release | Gradle | **verte** : app 2 507 (194 ignorés), data 204 (1), engine 627, network 153, 0 échec ; spotless, lint, `assembleDebug`, `assembleRelease`, `checkReleaseApiKeyEntryAbsent` |

Tableau de `SwimmingStopLoadTableTest` (moteur v8 ; « Cible / arrêt » = total de la séance ÷ créneaux de la fenêtre, indépendant des produits ; « Plus grosse prise (plan) » = plan proposé sur les favoris du corpus, donc arrondi aux produits : bidon de 500 mL, gels de 25 g…) :

| Durée | Niveau | Eau | Intervalle | Cible glucides | Cible eau | Arrêts | Cible / arrêt | Plus grosse prise (plan) | Non placé |
|---|---|---|---|---|---|---|---|---|---|
| 91 min | Tempo | 22 °C | 30 min | 53,6 g | 364 mL | 1 | 53,6 g · 364 mL | 55,0 g · 250 mL | non |
| 91 min | Tempo | 30 °C | 30 min | 53,6 g | 455 mL | 1 | 53,6 g · 455 mL | 55,0 g · 500 mL | non |
| 91 min | Seuil | 22 °C | 30 min | 61,2 g | 364 mL | 1 | 61,2 g · 364 mL | 65,0 g · 250 mL | non |
| 91 min | Seuil | 30 °C | 30 min | 61,2 g | 455 mL | 1 | 61,2 g · 455 mL | 65,0 g · 500 mL | non |
| 91 min | Course | 22 °C | 30 min | 69,0 g | 364 mL | 1 | 69,0 g · 364 mL | 65,0 g · 250 mL | non |
| 91 min | Course | 30 °C | 30 min | 69,0 g | 455 mL | 1 | 69,0 g · 455 mL | 70,0 g · 500 mL | non |
| 95 min | Tempo | 22 °C | 30 min | 58,1 g | 380 mL | 1 | 58,1 g · 380 mL | 55,0 g · 250 mL | non |
| 95 min | Tempo | 30 °C | 30 min | 58,1 g | 475 mL | 1 | 58,1 g · 475 mL | 55,0 g · 500 mL | non |
| 95 min | Seuil | 22 °C | 30 min | 66,0 g | 380 mL | 1 | 66,0 g · 380 mL | 65,0 g · 250 mL | non |
| 95 min | Seuil | 30 °C | 30 min | 66,0 g | 475 mL | 1 | 66,0 g · 475 mL | 70,0 g · 500 mL | non |
| 95 min | Course | 22 °C | 30 min | 75,2 g | 380 mL | 1 | 75,2 g · 380 mL | 80,0 g · 250 mL | non |
| 95 min | Course | 30 °C | 30 min | 75,2 g | 475 mL | 1 | 75,2 g · 475 mL | 80,0 g · 500 mL | non |
| 104 min | Tempo | 22 °C | 30 min | 68,8 g | 416 mL | 1 | 68,8 g · 416 mL | 65,0 g · 250 mL | non |
| 104 min | Tempo | 30 °C | 30 min | 68,8 g | 520 mL | 1 | 68,8 g · 520 mL | 70,0 g · 500 mL | non |
| 104 min | Seuil | 22 °C | 30 min | 77,4 g | 416 mL | 1 | 77,4 g · 416 mL | 80,0 g · 250 mL | non |
| 104 min | Seuil | 30 °C | 30 min | 77,4 g | 520 mL | 1 | 77,4 g · 520 mL | 80,0 g · 500 mL | non |
| 104 min | Course | 22 °C | 30 min | 90,1 g | 416 mL | 1 | 90,1 g · 416 mL | 90,0 g · 250 mL | non |
| 104 min | Course | 30 °C | 30 min | 90,1 g | 520 mL | 1 | 90,1 g · 520 mL | 95,0 g · 500 mL | non |
| 130 min | Tempo | 22 °C | 30 min | 101,1 g | 520 mL | 2 | 50,6 g · 260 mL | 65,0 g · 250 mL | non |
| 130 min | Tempo | 30 °C | 30 min | 101,1 g | 650 mL | 2 | 50,6 g · 325 mL | 47,5 g · 375 mL | non |
| 130 min | Seuil | 22 °C | 30 min | 115,6 g | 520 mL | 2 | 57,8 g · 260 mL | 80,0 g · 250 mL | non |
| 130 min | Seuil | 30 °C | 30 min | 115,6 g | 650 mL | 2 | 57,8 g · 325 mL | 72,5 g · 375 mL | non |
| 130 min | Course | 22 °C | 30 min | 130,0 g | 520 mL | 2 | 65,0 g · 260 mL | 65,0 g · 250 mL | non |
| 130 min | Course | 30 °C | 30 min | 130,0 g | 650 mL | 2 | 65,0 g · 325 mL | 62,5 g · 375 mL | non |
| 180 min | Tempo | 22 °C | 30 min | 165,0 g | 720 mL | 4 | 41,3 g · 180 mL | 57,5 g · 125 mL | non |
| 180 min | Tempo | 30 °C | 30 min | 165,0 g | 1000 mL | 4 | 41,3 g · 250 mL | 40,0 g · 250 mL | non |
| 180 min | Seuil | 22 °C | 30 min | 180,0 g | 720 mL | 4 | 45,0 g · 180 mL | 57,5 g · 125 mL | non |
| 180 min | Seuil | 30 °C | 30 min | 180,0 g | 1000 mL | 4 | 45,0 g · 250 mL | 65,0 g · 250 mL | non |
| 180 min | Course | 22 °C | 30 min | 180,0 g | 720 mL | 4 | 45,0 g · 180 mL | 57,5 g · 125 mL | non |
| 180 min | Course | 30 °C | 30 min | 180,0 g | 1000 mL | 4 | 45,0 g · 250 mL | 65,0 g · 250 mL | non |
| 91 min | Seuil | 22 °C | 40 min | 61,2 g | 364 mL | 0 | — | 0,0 g · 0 mL | oui |
| 94 min | Seuil | 22 °C | 40 min | 64,8 g | 376 mL | 0 | — | 0,0 g · 0 mL | oui |

Lecture : avec un seul arrêt (1 h 31 à 1 h 44), tout le total part d'un coup : 54 à 90 g de glucides selon le niveau (Seuil 61 à 77 g, Course 69 à 90 g) et 364 à 520 mL d'eau (22 / 30 °C) ; le plan sur favoris peut monter à 95 g et 500 mL. À 2 h 10 : ~51 à 65 g par arrêt (cible), jusqu'à 80 g dans le plan (répartition des solides unité par unité). Le cas « ~630 mL en une prise » du PO n'est pas atteint à 30 °C (520 mL au plus à 1 h 44) ; il demanderait une eau plus chaude ou une durée plus longue sur un seul arrêt. Non vérifié : CI, S25.

### 133.4 Corrections après revue + QA et décisions du porteur (09/12/2026, développeur)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-084j-30 | Tuile choisie sans coche (décision du porteur) ; aucune coche sur l'onboarding, choix sélectionné | `onboarding/OnboardingJScreenTest` (adapté), captures `084-j-choix-du-sport-*` | OK |
| Q-084j-31 | « Eau libre » insécable : plus de coupure à 200 % ; « Natation · Eau libre » avec insécable | `SwimmingVisibleTextsTest`, capture `084-j-historique-clair-200` | OK |
| Q-084j-32 | Aide « intestin entraîné » : « en eau libre avec ravitaillement » (relecture PO) | `TrainedGutHelpTest`, `TrainedGutQaTest` | OK |
| Q-084j-33 | B3 (architecte) : heures de `HomeAdviceModel` = moments des chaînes `result_advice_carb_meal_moment` et `result_advice_water_glass_moment` | `home/HomeAdviceMomentsTest` (nouveau) | OK |
| Q-084j-34 | Suite complète + release | Gradle | **verte** : app 2 509 (194 ignorés), 0 échec ; data, engine, network à jour (non modifiés, verts) ; spotless, lint, `assembleDebug`, `assembleRelease`, `checkReleaseApiKeyEntryAbsent` verts |

## 134. Moteur v9 : plafond par prise en natation (ticket 119) — réalisation
### 134.1 Plan et résultats (09/12/2026, développeur)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-119-01 | CA1 : champs `SportRules` / `ScheduleParameters`, `init`, JSON à terre identique à la v8, seuils 66 / 330 | `SportRulesIntakeCapTest`, `EngineParametersSerializationTest`, `SportRulesTest` | OK |
| Q-119-02 | CA2 : 1 h 35 Course 22 °C ⇒ 60 g / 300 mL ; 1 h 44 Course 30 °C ; 1 h 31 Tempo (glucides inchangés, eau 300) | `SessionEngineIntakeCapTest` | OK |
| Q-119-03 | CA3 : 2 h 10 Course 30 °C ⇒ 120 g / 600 mL ; 2 h 10 Seuil 22 °C inchangé ; 1 h 45 = 2 arrêts ; 3 h intestin entraîné ≤ 240 g | `SessionEngineIntakeCapTest` | OK |
| Q-119-04 | CA4 : ≥ 1 arrêt de 91 à 2 880 min ; 0 arrêt (paramètres de test) ⇒ cibles 0, sans exception | `SessionEngineIntakeCapTest` | OK |
| Q-119-05 | CA5 : `LARGE_INTAKE` à 35, 40, 45 min ; aucun à 20, 30 ; sans intestin entraîné à 45 : aucun ; fusion par `move`, `remove` ; eau ajoutée ; 66 / 330 pile ; seuils nuls | `LargeIntakeTest` | OK |
| Q-119-06 | CA6 (BUG-209, décision du PO) : plan proposé sous le plafond strict 60 g / 300 mL à 30 min, aucun `LARGE_INTAKE` ; `KNOWN_LARGE_INTAKES` supprimé | `SwimmingStopLoadTableTest` (avant / après) | OK : plus grosse prise ≤ 57,5 g et ≤ 250 mL ; 2 h 10 Seuil et Course 22 °C : 80 g ⇒ 57,5 g |
| Q-119-07 | CA7 : 1 h 31 et 1 h 34 Seuil à 40 min ⇒ texte T6 à l'écran, carte accompagnateur sans plantage ; à terre, texte générique | `IntakeCapScheduleTest` | OK |
| Q-119-08 | CA8 : écarts v8 → v9 seulement en natation avec ravitaillement et prises (186 cas) | `GoldenCorpusV9Test` | OK |
| Q-119-09 | CA9 : séance enregistrée avec `parameters-v8.json` relue sans plafond ni `LARGE_INTAKE` | `IntakeCapResultTest` | OK |
| Q-119-10 | CA10 : version 9 ; corpus v7 et v8 inchangés et verts ; corpus v9 | `EngineVersionTest`, `GoldenCorpusTest`, `GoldenCorpusV8Test`, `GoldenCorpusV9Test` | OK |
| Q-119-11 | CA11 : T1 à T7, aide « intestin entraîné » (%7), libellés T4 | `IntakeCapResultTest`, `IntakeCapScheduleTest`, `MethodSwimmingTest`, `TrainedGutHelpTest`, `TrainedGutQaTest`, `EngineStringsTest` | OK |
| Q-119-12 | Captures `119-*` (clair, sombre, 200 %), relues | `IntakeCapCaptureTest` | OK (relues : résultat, détail, Horaires 45 min vue Liste, Horaires 40 min, méthode) |
| Q-119-13 | Suite complète + release | Gradle | **verte** : app 2 536 (199 ignorés), data 204 (1), engine 649, network 153, 0 échec ; spotless, lint, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` |
| Q-119-13 bis | Suite complète + release après BUG-209 (`e6dc709`) | Gradle | app 2 541 (201 ignorés, dont les 2 captures ajoutées), engine 655, network 153 : 0 échec ; spotless, lint, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts ; data 204 : 19 échecs d'environnement (voir 134.2), identiques sur `e0c8bfb` |
| Q-119-14 | CA6 bis et ter (BUG-209) : 91 à 300 min × Tempo, Seuil, Course × 22 et 30 °C × intestin entraîné ; favoris du corpus + 3 jeux aléatoires (graines 1 à 3, stock limité pour 2) : aucune prise > 60 g / 300 mL, aucun `LARGE_INTAKE` ; `StopLoads.max` = plus forte prise de l'échéancier | `StopLimitsTest` (10 080 plans) | OK |
| Q-119-15 | CA6 quater : `stopLimits` nul à terre, sans prise, sous 90 min ; plan identique sans le champ ; 0 arrêt ⇒ ni glucides ni eau ; limite basse respectée ; plafond par prise refusé avec « boire en continu » | `StopLimitsTest`, `SportRulesIntakeCapTest` ; corpus v7, v8 verts sans régénération | OK |
| Q-119-16 | CA6 quinquies : séance v8 relue sans limite (cibles du calcul v8) ; séance v9 : limite en `RECALCULATED` et `SAVED` ; `SAVED_CARBS_ONLY`, paramètres illisibles : aucune | `SessionTargetsStopLimitsTest` | OK |
| Q-119-17 | CA10 complété : corpus v9 régénéré une fois (`e6dc709`, 3 224 cas, `5a586c9d…736b0`) ; 41 cas changés vs `e39e97f`, tous natation avec ravitaillement, seulement `plan` (`swim-reference-0012`, `swim-random-0033`, `swim-intake-cap` 49 à 60, 79 à 82, 85 à 90, 93, 94, 103, 104, 107, 108, 115, 116, 118 à 120, 127, 128, 131, 132, 140, 144) ; aucun `LARGE_INTAKE` à l'intervalle du sport | `GoldenCorpusV9Test` (dont « no large intake at the sport interval ») | OK |
| Q-119-18 | Contre-épreuve 8 : contrôle retiré de `caps()` | rejouée puis annulée | rouge comme attendu : `StopLimitsTest` (9 864 écarts), `SwimmingStopLoadTableTest` (2 h 10 Seuil et Course 22 °C à 80 g), `GoldenCorpusV9Test` (802 écarts sur 41 cas) |
| Q-119-19 | Captures BUG-209 : horaires (vue Liste) et carte accompagnateur du plan proposé pour 2 h 10 Seuil (produits intégrés : 2 × 55 g · 250 mL) | `IntakeCapCaptureTest` | OK (relues) ; voir 134.2 pour « 250 mL » coupé sur la carte |

### 134.2 Non vérifié / points ouverts
- BUG-209 corrigé (Q-119-06, 14 à 19). Carte accompagnateur : « 250 mL » se coupe en « 250 m / L » dans la colonne des produits (mise en page existante du 084-g) : BUG-210 (QA, § 134.3).
- `:data:testDebugUnitTest` : 19 échecs `SecretStoreTest`, `SecretStoreQaTest`, `IntervalsAccountOAuthTest` (« JarVerifier … DIGEST_AND_KEY_TYPE_NOT_SUPPORTED », vérification JCE de la JDK 23 avec Conscrypt) — **identiques sur `e0c8bfb`** (avant BUG-209, aucun fichier de `:data` touché) : environnement du poste, pas ce ticket.
- CA12 : relecture PO des textes à l'écran, dont l'espace insécable avant « : » (différente des chaînes existantes).
- Contre-épreuves 1, 2, 4 : rejouées par la QA (§ 134.3) ; CI non lancée.

### 134.3 Revue + QA (09/12/2026) — verdict vert (CA12 au PO)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-119-20 | Corpus v7 et v8 inchangés | `git diff feature/084-j-natation-visible..HEAD` sur `golden/engine-v7` et `engine-v8/cases.jsonl` ; SHA-256 | OK : seuls `engine-v8/README.md` et `parameters-v8.json` ajoutés ; v7 `4417008f…14e6`, v8 `c51f9d36…2ad6aa` |
| Q-119-21 | `parameters-v8.json` produit avant le moteur v9 | `git show --stat a6851de` | OK : aucun fichier de `engine/` dans ce commit, base `93f9664` (pointe du 084-j) |
| Q-119-22 | Cas v8 ↔ v9 (CA8), indépendamment des tests | script Node (comparaison par identifiant, `engineVersion` et `schedule.largeIntake*` ignorés, nombres à 1e-12) | OK : 3 073 cas dans le même ordre, entrées identiques ; 186 changés, tous natation eau libre + ravitaillement + > 90 min (100 % de ces cas) ; 0 à terre |
| Q-119-23 | Corpus v9 `e39e97f` ↔ `e6dc709` (BUG-209) | même script | OK : 41 cas, liste de la fiche, seulement sous `plan` ; `LARGE_INTAKE` seulement dans `plan.chosenInterval` des cas à 35, 40, 45 min |
| Q-119-24 | Contre-épreuve 1 (`maxCarbsPerIntakeGrams = 60` en course) | mutation puis `git checkout` | `init` rouge (`ExceptionInInitializerError`) ; `init` neutralisé : 23 tests `:engine` rouges, v7 rouge (1 189 écarts, `grid-running-0001 … INTAKE_STOPS`), v9 rouge (1 193), **v8 vert** (rejoué avec `parameters-v8.json`, insensible aux valeurs par défaut : attendu) |
| Q-119-25 | Contre-épreuve 2 (plafond retiré de la natation) | mutation | rouge : 26 tests `:engine` (CA1 à CA5, CA6 bis), v9 rouge (5 191 écarts, natation seulement) ; v7, v8 verts |
| Q-119-26 | Contre-épreuve 4 (seuil d'alerte sans tolérance) | mutation | **caduque confirmée** : `SwimmingStopLoadTableTest` et `StopLimitsTest` verts ; rouges seulement les tests qui affirment 66 / 330, `IntakeCapResultTest` (texte de repli) et le bloc `schedule` du corpus v9 |
| Q-119-27 | Contre-épreuve 8 (contrôle par arrêt retiré) | mutation | rouge comme rapporté par le développeur (Q-119-18) ; 2 h 10 Seuil et Course 22 °C cités à 80 g |
| Q-119-28 | Suite complète `--rerun-tasks`, JDK 21 (JBR d'Android Studio) | Gradle | **verte** : app 2 541 (201 ignorés), data 204 (1 ignoré), engine 655, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug` ; release minifiée + `checkReleaseApiKeyEntryAbsent` verts |
| Q-119-29 | `:data` avec la JDK 23 du PATH (sans `JAVA_HOME`) | Gradle (`Daemon JVM: …\jdk-23, no Daemon JVM specified`) | 19 échecs `DIGEST_AND_KEY_TYPE_NOT_SUPPORTED` : environnement (pas de toolchain ni de critère de JVM du démon), pas le code ; CI en JDK 21 |
| Q-119-30 | Carte accompagnateur 2 h 10 (capture BUG-209) | lecture des captures | **BUG-210** : « 250 m / L » à 100 % (colonne trop étroite ; l'espace est déjà insécable) |
| Q-119-31 | BUG-210 corrigé : lignes empilées dès qu'une boisson est tendue (`CompanionPlanModel.hasDrink`) ; « 250 mL » sur une ligne à 100 % et 200 % | `CompanionCardDrinkLineTest` (`lineCount == 1`, rouge à 100 % sans le correctif), `CompanionPlanModelTest`, captures `119-carte-accompagnateur-2h10-seuil-*` relues | OK |

Non vérifié : CA12 (PO), CI (rien poussé), installation sur le S25.

## 135. Triathlon, données : segments de séance, base Room 9 → 10 (085-b) — réalisation

Branche `feature/085-b-triathlon-donnees` (depuis `docs/085-a-triathlon-adr` `e021433`). Fiche : [085-b](tickets/085-b-triathlon-donnees-segments.md) ; ADR [014](decisions/014-seance-multisport-a-segments.md) § 1. Aucun écran ne crée ni ne lit de séance multisport : rien de visible, pas de test sur téléphone.

### 135.1 Plan et résultats
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-085b-1 | CA1 : `session_segment` dans `10.json` : clé étrangère `ON DELETE CASCADE` sur `sessionId`, index **unique** (`sessionId`, `position`), `kind` et `sport` en `TEXT` (par nom), `sport` et `intensityMode` nullables, durée, distance, dénivelé, intensité, `startedAt` ; aucune colonne d'eau | lecture de `10.json` ; `MultisportSessionTest` (SQL : `kind = 'TRANSITION' AND sport IS NULL AND intensityMode IS NULL`, `sport = 'SWIMMING'`) | OK |
| Q-085b-2 | CA2 : `session.format TEXT NOT NULL DEFAULT 'SINGLE'`, `session_item.segmentPosition` et `scheduled_intake.segmentPosition` `INTEGER` nullables | lecture de `10.json` | OK |
| Q-085b-3 | CA3 : migration 9 → 10 validée contre `10.json` sur une base créée depuis `9.json` (produit au stock suivi, vélo terminé toutes colonnes renseignées, natation eau libre prévue, produit emporté, prise `TAKEN` avec parts, prise d'eau seule) : séances, produit emporté et prises relus **égaux** aux entités attendues, `SINGLE` (SQL : `format = 'SINGLE'` × 2), aucun segment, aucun `segmentPosition` ; stock inchangé ; chemin v1 → v10 | `MultisportMigrationTest` | OK |
| Q-085b-4 | CA4 : triathlon (vélo en `session.sport`, 155 min) enregistré avec ses 5 segments **dans le désordre**, 2 produits emportés et 2 prises : relus dans l'ordre de `position` (lecture directe et observée), champs identiques ; `segmentPosition` des produits (2, 4) et des prises (2, 4), `plannedOffsetSec` global, lien prise → produit ; `startedAt` écrit et relu | `MultisportSessionTest` | OK |
| Q-085b-5 | CA4 : suppression de la séance (`delete`, `deleteIfNotActive` d'une séance terminée, `deletePlanned`) ⇒ ses segments, produits et prises supprimés, ceux d'une autre séance conservés | `MultisportSessionTest` | OK |
| Q-085b-6 | CA4 : deux segments à la même position ⇒ `SQLiteConstraintException`, **ni séance ni segment** écrits (transaction annulée) ; dépôt : séance `SINGLE`, aucun segment, positions en double ou hors 0–4, transition avec mode, valeur 1 ou 2, niveau ou sport, segment sportif sans mode ou sans sport (invariant de l'architecte, ADR 014 § 1) ⇒ `IllegalArgumentException`, rien d'écrit | `MultisportSessionTest` | OK |
| Q-085b-7 | CA5 : séance simple enregistrée après migration (base migrée et base neuve) : `SINGLE`, aucune ligne de segment, `segmentPosition` nuls | `MultisportMigrationTest`, `MultisportSessionTest` | OK |
| Q-085b-8 | CA6 : aucun écran touché ; suites existantes vertes sans valeur attendue changée, sauf l'en-tête d'export `schemaVersion` (9 ⇒ 10) affirmé par `WaterBackupTest` | Gradle | OK |
| Q-085b-9 | Suite complète JDK 21 : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug`, puis `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` | Gradle | **verte** : app 2 543 (201 ignorés), data 217 (1 ignoré), engine 655, network 153, 0 échec ; release verte |

### 135.2 Revue + QA (09/12/2026)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-085b-10 | `10.json` conforme aux entités : diff `9.json` → `10.json` limité à `session.format` (`NOT NULL DEFAULT 'SINGLE'`), aux deux `segmentPosition` (`INTEGER` nullables), à la table `session_segment` (index unique, clé étrangère `CASCADE`, `intensityMode` nullable, aucune colonne d'eau) et à l'empreinte ; `10.json` inchangé après la suite complète en `--rerun-tasks` (export de Room identique) | lecture du diff, `git status` | OK |
| Q-085b-11 | Migration 9 → 10 d'une base v9 **réaliste** (porteur en cours de mise à jour) : générique, produit au stock suivi, produit supprimé logiquement, modèle de plan et ses éléments, natation eau libre terminée avec ressenti (symptômes, note libre longue accentuée), vélo **en pause** avec 3 produits emportés et 5 prises (`TAKEN`, `SKIPPED`, `MISSED`, `FIRED`, `PENDING`), ancien ressenti (échelle héritée) : **chaque colonne de chaque ligne** des 7 tables relue à l'identique (valeur et type SQLite), seules colonnes ajoutées `format` = `SINGLE` et `segmentPosition` = `NULL`, aucun segment, séance en pause toujours active, ressentis relus par l'entité, cascade vers le ressenti intacte | `MultisportMigrationQaTest` (nouveau) | OK |
| Q-085b-12 | Contre-épreuves (annulées, `git status` propre) : (a) transition sans contrôle de l'intensité dans `isConsistent` ⇒ `the repository refuses a transition…` rouge ; (b) `onDelete = NO_ACTION` ⇒ 2 tests de cascade de `MultisportSessionTest` et les 4 de `MultisportMigrationTest` rouges (schéma validé contre `10.json`) ; (c) `@Transaction` retiré de `insertMultisportSessionWithPlan` ⇒ `two segments at the same position roll back…` rouge ; (d) défaut `'MULTISPORT'` ⇒ `MultisportMigrationQaTest` rouge | Gradle | OK |
| Q-085b-13 | Suite complète JDK 21 `--rerun-tasks` (`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug`) puis `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` | Gradle | **verte** : app 2 543 (201 ignorés), data 217 (1 ignoré) puis 218 avec Q-085b-11, engine 655, network 153, 0 échec ; release verte |

### 135.3 Non vérifié / points ouverts
- Export : une version installée au schéma 9 refuse un export du schéma 10 (`FUTURE_VERSION`, message « Import impossible : ce fichier vient d'une version plus récente de l'appli… », aucune donnée modifiée), comme prévu par l'ADR 014 § 5 ; l'inverse (fichier du schéma 9 importé en v10) reste accepté.
- Export : les segments et `format` ne sont pas encore exportés (085-f). Aucune séance multisport ne peut exister avant le formulaire (085-d) ; un export du schéma 10 ne contient donc que des séances simples, identiques au schéma 9 (sauf l'en-tête `schemaVersion`).
- `intensityMode` nullable dans `session_segment` (décision de l'architecte du 09/12, ADR 014 § 1) : une transition n'a ni sport ni intensité ; le 085-f appliquera le même invariant à l'import.
- CI non lancée (rien poussé).

## 136. Moteur v10 : triathlon, `MultisportEngine` (ticket 085-c) — réalisation
### 136.1 Plan et résultats (09/12/2026, développeur)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-085c-01 | CA1 : porte d'entrée `MultisportEngine`, package `multisport`, aucun calculateur appelé hors du moteur | `MultisportEngineTest`, `EngineEntryGuardTest` | OK |
| Q-085c-02 | CA2 : `MultisportRequest` (aller-retour JSON, formats préremplis, contrat des sports), adaptateur, décodeur unique sur les deux formats | `MultisportRequestTest` | OK |
| Q-085c-03 | CA3 : natation en eau libre imposée, sans prise, conseils / avertissements / hypothèses / détail de l'hydratation retirés | `MultisportEngineTest`, `MultisportRequestTest` ; corpus (règle « natation sans glucide ni eau » sur 199 succès) | OK |
| Q-085c-04 | CA4 : `theoreticalCarbs` rempli seulement si prises refusées ; séances simples inchangées | `SessionEngineTheoreticalCarbsTest` ; `GoldenCorpusV10Test` (« no simple session output changes ») ; corpus v9 vert | OK |
| Q-085c-05 | CA5 et CA6 : rattrapage borné par le plafond du vélo, surplus, avertissement strictement > 10 g, eau et sodium non reportés ; course sans rattrapage ; T1 / T2 sans prise | `MultisportEngineTest` ; familles `tri-catch-up`, `tri-surplus` | OK |
| Q-085c-06 | CA7 : plafond total aux bornes (égal : rien retiré ; juste au-dessus : réduction), ordre de réduction, eau par segment | `MultisportTotalCapTest` (plafond abaissé : inatteignable avec les paramètres livrés) | OK |
| Q-085c-07 | CA8 : format court 75 / 76, 150 / 151, segments 30 / 31 min, plancher et plafond | `MultisportShortFormatTest` ; familles `tri-short`, `tri-short-segments` | OK |
| Q-085c-08 | CA9 : fenêtres vélo 15 / 0, course 10 / 15, `scheduleFor` inchangé | `MultisportEngineTest` ; corpus (règle revérifiée sur chaque succès) | OK |
| Q-085c-09 | CA10 et CA11 : conseils et collation (au plus tard 15 min) sur la durée totale, CAL-3 sur la durée totale ; tables lues sur la durée du segment | `MultisportEngineTest` | OK |
| Q-085c-10 | CA12 et CA13 : résultat par segment, `compositionTargets()` ; `EngineParameters.multisport` (défaut, sérialisation, contrôles) | `MultisportEngineTest`, `MultisportParametersTest`, `EngineParametersSerializationTest` | OK |
| Q-085c-11 | CA14 : version 10, `parameters-v9.json` figé avant le moteur (`ce4f1d1`), corpus v7, v8, v9 inchangés et verts, corpus v10 généré une fois (`59ea3e2`) | `EngineVersionTest`, `GoldenCorpusTest`, `GoldenCorpusV8Test`, `GoldenCorpusV9Test`, `GoldenCorpusV10Test`, `GoldenMultisportCorpusV10Test` ; contrôle `sed` v9 → v10 (identiques) | OK |
| Q-085c-12 | CA15 : couverture `:engine` ≥ 90 %, package `multisport` à 100 % des branches | JaCoCo (`:engine:check`) | OK : 0 branche manquée sur 94, instructions ≈ 98,6 % |
| Q-085c-13 | Contre-épreuves 1 (rattrapage), 2 et 2 bis (plafond total), 3 et 3 bis (format court) | mutations puis `git checkout` (fiche 085-c) | rouges comme attendu ; 2 : corpus vert (plafond inatteignable par défaut) |
| Q-085c-14 | Suite complète + release | Gradle (JDK 21, JBR d'Android Studio) | **verte** : app 2 562 (201 ignorés), data 204 (1 ignoré), engine 699, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug` ; `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts |
| Q-085c-15 | CA2 après la fusion du 085-b : `decodeStoredInputs(inputsJson, SessionFormat)` sur `SINGLE` et `MULTISPORT` (format croisé ⇒ `null`) ; `SessionEntity.storedInputsOrNull()` selon `session.format` ; `storedRequestOrNull()` nul pour un triathlon | `MultisportRequestTest`, `StoredCalculationTest` | OK |
| Q-085c-16 | Suite complète + release après fusion de `origin/develop` (`7f1fac8`) | Gradle (JDK 21) | **verte** : app 2 563 (201 ignorés), data 218 (1 ignoré), engine 699, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` ; corpus v7 à v10 inchangés (SHA-256 identiques) |
| Q-085c-17 | Décision du porteur du 09/12 (recette PO, point 3) : course du triathlon ≤ 60 g/h (90 g/h intestin entraîné), `RUN_CAP`, bornes, vélo et format court non concernés, paramètres contrôlés | `MultisportRunCapTest` | OK : 70.3 course 61,7 → 60 g/h (total 370,1 g ; entraîné 373,5 g inchangé), Ironman 88,8 → 60 g/h (total 984,1 → 847,5 g ; entraîné 991,1 g inchangé) |
| Q-085c-18 | Recette PO, point 1 : réduction du plafond total tracée dans `adjustments` | `MultisportTotalCapTest` (`TOTAL_CAP` sur vélo et course) | OK (déjà en place) |
| Q-085c-19 | `multisport.jsonl` régénéré une fois (`b78e686`, sur `4e6bce1`) : 250 cas, `8ce164c9…73a5dc` ; `cases.jsonl` produit identique au fichier figé ; 83 cas changés, tous hors format court ; règle « course ≤ 60 / 90 g/h » sur chaque succès | `GoldenMultisportCorpusV10Test`, `GoldenCorpusV10Test` ; comparaison `awk` par identifiant | OK |
| Q-085c-20 | Contre-épreuve 4 : plafond de la course retiré | mutation puis `git checkout` | rouge : 2 tests `MultisportRunCapTest`, corpus triathlon 2 524 écarts |
| Q-085c-21 | Suite complète + release après la décision (JDK 21) | Gradle | **verte** : app 2 563 (201 ignorés), data 218 (1 ignoré), engine 704, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` |

### 136.2 Non vérifié / points ouverts
- Décodeur raccordé à `session.format` après la fusion du 085-b (Q-085c-15) ; les écrans qui lisent `storedRequestOrNull()` ne gèrent pas encore un triathlon (085-d, 085-e).
- Points PO de la fiche : ordre du plafond total et segment ≤ 30 min en format court seulement acceptés par le PO (recette du 09/12) ; course d'un Ironman tranchée par le porteur (plafond 60 / 90 g/h, Q-085c-17). Restent pour le diététicien (CA20).
- CI non lancée (rien poussé) ; aucun écran (085-d).

### 136.3 Revue + QA (09/12/2026, QA)
Passe unique revue de code + QA sur `git diff origin/develop..HEAD` (10 commits `ce4f1d1` → `48873ca`). **Verdict : vert avec réserve** (BUG-211, mineur, à trancher avant la fusion s'il se corrige dans le moteur).

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-085c-22 | Corpus v7, v8, v9 inchangés | SHA-256 de chaque fichier contre `origin/develop` | OK : tous identiques (seul `engine-v9/README.md` complété, texte) |
| Q-085c-23 | `parameters-v9.json` figé avant le moteur | `ce4f1d1` ne touche aucun fichier de `engine/` ; test jetable : `EngineParameters.DEFAULT` actuel encodé par `PersistenceJson`, bloc `multisport` retiré ⇒ identique octet pour octet (8 182 octets) | OK |
| Q-085c-24 | `cases.jsonl` v10 = v9 à `engineVersion` près | script Node indépendant (3 224 lignes : remplacement textuel 9 → 10 identique, et comparaison JSON sans `engineVersion` : 0 écart) | OK |
| Q-085c-25 | `multisport.jsonl` cohérent avec le code | générateur relancé vers un dossier temporaire : `multisport.jsonl` `8ce164c9…73a5dc` et `cases.jsonl` `ef0fceb9…584a63a` identiques | OK |
| Q-085c-26 | Calcul à la main, M et Ironman | voir fiche 085-c, « Revue + QA » | OK (écarts < 0,01 g) |
| Q-085c-27 | Contre-épreuves rejouées : rattrapage sans borne ; format court `< 150` ; total `< 75` ; segment `< 30` ; plafond de la course retiré ; fenêtre du vélo 15 → 10 ; course avec les fenêtres du vélo | mutation puis `git checkout`, `git diff` vide ensuite | toutes rouges (tests `:engine` ciblés et `GoldenMultisportCorpusV10Test`) |
| Q-085c-28 | Garde-fous `EngineEntryGuardTest`, `SportCatalogGuardTest` | inchangés dans le diff, verts | OK |
| Q-085c-29 | Couverture | JaCoCo : package `multisport` 0 branche manquée sur 98 ; `:engine` instructions 98,6 %, branches 96,0 % | OK |
| Q-085c-30 | Suite complète `--rerun-tasks` + release | Gradle (JDK 21) | **verte** : app 2 563 (201 ignorés), data 218 (1 ignoré), engine 704, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug` ; `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts |
| Q-085c-31 | Cohérence du `SessionResult` d'un segment après les règles du triathlon | test jetable : course d'un Ironman, cible 60, brut 88,75, `capped = false`, aucun avertissement | **KO mineur** : BUG-211 |

### 136.4 BUG-211 corrigé (09/12/2026, développeur)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-085c-32 | Ironman, course non entraîné : cible 60, brut 88,75, `capped`, `CAPPED_AT_SOFT_CAP`, `RUN_CAP` ; vélo de l'Ironman non entraîné : 90 < besoin 91,13 ⇒ `capped` | `MultisportSegmentConsistencyTest` | OK |
| Q-085c-33 | 70.3 et Ironman entraînés : rien de plafonné (course ≤ 90, déficit entièrement rattrapé) ; 70.3 non entraîné : course plafonnée, vélo non | `MultisportSegmentConsistencyTest` | OK |
| Q-085c-34 | Tous les formats × intestin : `capped` ⇔ `CAPPED_AT_SOFT_CAP` ⇔ 0 < cible < brut ; plafond du format court ⇒ `capped` ; règle « 0 » (vélo seul plafonné) ⇒ ni `capped` ni avertissement ; plancher ⇒ `SHORT_SESSION_NO_INTAKE` retiré ; plafond total ⇒ vélo et course `capped` | `MultisportSegmentConsistencyTest` | OK |
| Q-085c-35 | Robustesse (remarque 8) : sports inversés, natation en piscine, avec ravitaillement ou sans conditions d'eau, règles inadaptées (natation `ALWAYS`, vélo ou course `NEVER`) ⇒ `Invalid([MULTISPORT_INCONSISTENT])`, sans exception ; texte du code | `MultisportEngineTest`, `MultisportSegmentConsistencyTest`, `EngineStringsTest` | OK ; package `multisport` 0 branche manquée sur 111 |
| Q-085c-36 | `multisport.jsonl` régénéré une fois (`544eb4e`, sur `930fb03`) : `65aed977…165c` ; 178 cas changés, seulement brut, `capped`, `CAPPED_AT_SOFT_CAP` (41 → 134) et 9 totaux à 1,4e-14 g près ; `cases.jsonl` produit identique ; v7, v8, v9 inchangés ; règle « `capped` cohérent » sur chaque cas | `GoldenMultisportCorpusV10Test`, comparaison `sed`/`awk` hors code de test | OK |
| Q-085c-37 | Contre-épreuve : `capped` du segment seul remis | mutation puis `git checkout` | rouge : 5 tests, corpus triathlon 186 écarts ; annulée |
| Q-085c-38 | Suite complète + release après BUG-211 (JDK 21) | Gradle | **verte** : app 2 563 (201 ignorés), data 218 (1 ignoré), engine 711, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` |

### 136.5 Contre-vérification QA de BUG-211 (09/12/2026, QA) — verdict final : vert
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-085c-39 | Aucune cible ni aucun total changé entre `b78e686` et `544eb4e` | script Node indépendant, champ par champ | OK : seuls `rawTargetGramsPerHour` (167 segments), `capped` (93), `warnings` (93, uniquement `+CAPPED_AT_SOFT_CAP`) ; cibles, totaux, étapes, rattrapage, composition, plan ≤ 2,8e-14 g |
| Q-085c-40 | Corpus reproductible | générateur vers un dossier temporaire | `multisport.jsonl` `65aed977…165c`, `cases.jsonl` `ef0fceb9…` identiques ; v7, v8, v9 inchangés |
| Q-085c-41 | `MULTISPORT_INCONSISTENT` déclaré inatteignable sans affaiblir | lecture de `GoldenCorpusChecks.uncovered` | OK : un code déclaré impossible mais présent fait toujours échouer |
| Q-085c-42 | Contre-épreuve : `CAPPED_AT_SOFT_CAP` jamais ajouté | mutation puis `git checkout` | rouge : 3 tests `MultisportSegmentConsistencyTest`, corpus triathlon ; annulée |
| Q-085c-43 | Suite complète `--rerun-tasks` + release (JDK 21) | Gradle | **verte** : app 2 563 (201), data 218 (1), engine 711, network 153, 0 échec ; release + `checkReleaseApiKeyEntryAbsent` verts |

## 137. Site Kerozen : natation (ticket 121) — revue + QA
### 137.1 Cas de test (site statique, sans test automatique)
| # | Cas | Méthode | Résultat (10/12/2026, `7daf6e7`) |
|---|---|---|---|
| 1 | Bloc natation = paragraphe NATATION de `store-fiche.md` | script Node, comparaison après normalisation des espaces insécables | identique (4 puces) |
| 2 | Aucun chiffre de dose, aucun mot « triathlon » | `grep -i "triathl\|multisport" site/` ; relecture du bloc | 0 ; seul « 1 h 30 » |
| 3 | Ni JS, ni cookie, ni ressource tierce | `grep` `<script`, `on*=`, `javascript:`, `@import`, `url(`, `https?://` | aucun ; liens sortants seulement |
| 4 | Images à toutes les tailles du `srcset`, dimensions = `width`/`height` | `ffprobe` sur `capture-8-*`, `capture-natation-*` | 480 × 944, 720 × 1416, 960 × 1888 |
| 5 | HTML : balises équilibrées, `id` uniques, ancres et `aria-labelledby` résolus, `alt` partout, fichiers référencés présents | script Node | OK (5 pages) |
| 6 | Contrastes AA des éléments du bloc | calcul WCAG | ≥ 7,90:1 (texte), 12,04:1 (icône) |
| 7 | `confidentialite.html` = partie 1 de la politique | diff mot à mot | identique |
| 8 | Phrase de l’aide « aucun rappel pendant la nage » vraie dans l’appli | lecture de `LiveReminders`, `LiveSessionService`, `StartSession` | vraie |
| 9 | Rendus 390 / 1280 px | lecture des PNG `rendus/121-*` | conformes |
| 10 | Lisibilité à 200 % (360 px) | mesure du développeur (`scrollWidth` = 360) | accepté, non refait par la QA |

### 137.2 Non vérifié / points ouverts
- Rendu réel sur Cloudflare Pages (cache `?v=2`, en-têtes) : après fusion, avec l’accord du porteur.
- Politique de confidentialité sans la natation (écart 1 du ticket) : ticket à ouvrir sur la source.

## 138. Publication fiable du site Kerozen (ticket 122) — revue + QA
### 138.1 Cas de test (`scripts/verify-site.sh`, workflow « Site publié »)
| # | Cas | Méthode | Résultat (10/12/2026) |
|---|---|---|---|
| 1 | Site en ligne identique à `site/` | `MAX_WAIT_SECONDS=0 scripts/verify-site.sh` | vert, 47 fichiers, code 0 |
| 2 | Fichier modifié localement, attente courte | ligne ajoutée à `site/aide.html`, `MAX_WAIT_SECONDS=15` | échec, écart listé, marche à suivre, code 1 |
| 3 | Réessais | `MAX_WAIT_SECONDS=20 RETRY_SECONDS=3` | 2 essais puis échec, code 1 |
| 4 | Nom avec espace et accent, absent en ligne | `site/été 122.txt` (`git add -N`) | URL encodée `%C3%A9t%C3%A9%20122.txt`, « HTTP 404, attendu 200 » |
| 5 | Site injoignable (hors-ligne) | `SITE_URL` en `.invalid` | 47 écarts « HTTP 000 », code 1 |
| 6 | `404.html` | servi sur une adresse inconnue, statut 404 attendu | couvert par le cas 1 |
| 7 | Syntaxe | `bash -n` ; YAML (`yaml` 2 de Node) | OK |
| 8 | Sécurité du workflow | lecture ; `git ls-remote` du SHA de `actions/checkout` | `contents: read`, aucun secret, SHA = tag v7.0.1, `persist-credentials: false` |

### 138.2 Non vérifié
- Vert sur un vrai push `develop` touchant `site/` (CA2, CA4) et « skipped » sur un push hors `site/` (CA3) : après fusion.
- shellcheck et actionlint : absents du poste.

## 139. Triathlon : saisie, résultat, enregistrement (085-d1) — réalisation
(Numéro 139 : les § 137 et § 138 sont pris par les tickets 121 et 122 sur `develop`.)
### 139.1 Plan et résultats (10/12/2026, développeur)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-085d1-01 | Formats S/M/L/XXL/Libre, préremplissage 085-a, intensités du PO, remplacement avec confirmation, transitions 1 à 30, un seul segment ouvert, total, distance bornée et jamais envoyée au moteur, natation ≤ 6 h | `TriathlonFormTest` | OK |
| Q-085d1-02 | Erreurs situées : équivalence sur les 11 cas `tri-invalid` du corpus v10 et des saisies fabriquées ; erreur commune une seule fois | `TriathlonErrorsTest` | OK |
| Q-085d1-03 | Résultat : affichage par segment, rattrapage, format court, plafond de la course (`TRI_RUN`, `TRI_RUN_TRAINED`, jamais `METHOD`), ≤ 75 min, surplus > 10 g, `TOTAL_CAP` (paramètres abaissés), collation « au plus tard 15 min », pas de `CAPPED_AT_SOFT_CAP` ni « séance courte » en bloc | `TriathlonResultModelTest` | OK |
| Q-085d1-04 | ViewModel : calcul, enregistrement `MULTISPORT` + 5 segments, réouverture recalculée, modification transactionnelle avec confirmation, lecture seule si démarré, jamais triathlon ↔ simple, mort du processus, focus sur l'erreur | `TriathlonSessionViewModelTest` | OK |
| Q-085d1-05 | Écrans (Robolectric) : pas de tuile Triathlon, formats ≥ 48 dp, ordre des segments, lignes ≥ 64 dp, compteurs 48 × 48 et bornes, natation sans champ d'eau, vélo avec FTP, erreurs et « À corriger », dialogue du PO, résultat M / S / XXL / ≤ 75 min, détail, libellé et icône | `TriathlonScreensTest` | OK |
| Q-085d1-06 | Triathlon enregistré ouvert par ravito, horaires, séance en cours, carte accompagnateur, replanification, `LiveSessionController.start`, accueil ; `SessionTargets.of` refuse | `MultisportElsewhereTest` | OK |
| Q-085d1-07 | `updateMultisportCalculation` : remplacement en place, plan gardé, `PENDING` supprimées, `NOT_EDITABLE` / `NOT_FOUND`, aucun changement de format, segments incohérents refusés avant écriture | `:data` `MultisportUpdateTest` | OK |
| Q-085d1-08 | Aucun « Ironman » ni « 70.3 » dans les `strings*.xml` ; espaces insécables nombre-unité | `StringsBrandNamesTest`, `NumberUnitSpaceGuardTest` | OK |
| Q-085d1-09 | Moteur et corpus inchangés : `cases.jsonl` `ef0fceb9…584a63a`, `multisport.jsonl` `65aed977…38165c` | `sha256sum`, `git diff` sur `engine/` vide | OK |
| Q-085d1-10 | Suite complète + release | Gradle (JDK 21) | **verte** : app 2 636 (201 ignorés), data 222 (1 ignoré), engine 711, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` |

### 139.2 Revue + QA (10/12/2026, qa) — verdict : vert
Passe unique revue de code + QA sur `git diff develop...HEAD` (`74c5f1b`, `66fc902`).
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-085d1-11 | 30 CA de la fiche, un par un, dans le code et les tests | lecture + tests nommés | OK (tableau de la fiche, section « Revue + QA ») |
| Q-085d1-12 | Les 15 textes corrigés du PO (§ 3), mot pour mot | comparaison avec `strings_triathlon.xml` | OK (les 2 textes d'Horaires : 085-d3) |
| Q-085d1-13 | Lecteurs d'une séance `MULTISPORT` : `SessionTargets.of`, `scheduleFor(session.sport)`, `storedRequest()`, `SessionEditing.formOf`, `SavedSessionIntakes.outlook`, `session.sport` affiché | `grep` sur `app/src/main` | gardés ou sans effet ; `require` de `SessionTargets.of` non atteignable (seul appelant gardé) ; restent **BUG-212** (accueil : « tu roules », icône vélo du calendrier) et **BUG-213** (historique : « Replanifier » → « Cette séance n'existe plus. »), latents |
| Q-085d1-14 | Transaction `updateMultisportCalculation` | lecture (`@Transaction`, `require` de forme levé dans la transaction) + `MultisportUpdateTest` | OK |
| Q-085d1-15 | Aucun « Ironman », « 70.3 », « Half » affiché ; aucune entrée vers le triathlon (`selectTriathlon` jamais appelé en production) | `grep` | OK |
| Q-085d1-16 | Contre-épreuves (7 mutations) : distance envoyée, `require` retiré, `CAPPED_AT_SOFT_CAP` en bloc, XXL en Compétition, erreurs communes non situées, garde du ravito retirée, segments non supprimés | mutation puis `git checkout` | toutes rouges (1 à 3 tests chacune), annulées |
| Q-085d1-17 | Moteur et corpus | `git diff -- engine/` vide, `sha256sum` | `multisport.jsonl` `65aed977…38165c`, `cases.jsonl` v10 `ef0fceb9…584a63a` |
| Q-085d1-18 | Suite complète `--rerun-tasks` + release (JDK 21) | Gradle | **verte** : app 2 636 (201), data 222 (1), engine 711, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug` ; release + `checkReleaseApiKeyEntryAbsent` verts |
### 139.3 Suites de la revue (10/12/2026, développeur)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-085d1-19 | Revue PO des points, point 1 : segment court sans glucides avec eau ou sodium ⇒ `NO_CARBS` (pastille « Pas de glucides », eau et sodium chiffrés, `result_tri_short_segment_run` / `_bike` du PO) ; `NOTHING` seulement si eau **et** sodium à 0 (textes « rien à prendre ») ; ≤ 1 h 15 avec eau : « Pas de glucides » en tête, `result_tri_short_total` du PO, total montré | `TriathlonResultModelTest`, `TriathlonScreensTest` ; corpus : les 8 cas `SHORT_FORMAT_NO_CARBS` de `multisport.jsonl` ont tous de l'eau (300 à 305 mL) | OK |
| Q-085d1-20 | Somme de l'eau des cartes = eau de « Sur tout le triathlon » (à l'arrondi près), S, M, L, XXL et ≤ 1 h 15 ; natation et cartes sans chiffre à 0 mL | `TriathlonResultModelTest` | OK |
| Q-085d1-21 | BUG-212 : « tu fais un triathlon de … » et icône triathlon au calendrier ; vélo simple inchangé | `TriathlonHomeTest` | OK |
| Q-085d1-22 | BUG-213 : pas de « Replanifier » pour un triathlon pas démarré, « Enregistrer comme faite » seul ; `canReplan` faux | `ReplanScreenTest`, `MultisportElsewhereTest` | OK |
| Q-085d1-23 | Suite complète + release après fusion de `origin/develop` (121, 122) | Gradle (JDK 21) | **verte** : app 2 641 (201 ignorés), data 222 (1 ignoré), engine 711, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` ; corpus v10 inchangés (SHA-256) |

## 140. Triathlon : ravito par segment (085-d2) — réalisation
(Numéro 140 : prochain § libre sur `develop` à `481ece7`.)
### 140.1 Plan et résultats (10/12/2026, développeur)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-085d2-01 | `SegmentTargets.of` : vélo et course seulement, cibles du moteur par segment ; cibles enregistrées prioritaires si le recalcul diffère (hors tolérances), recalcul gardé dans les tolérances ; paramètres illisibles → `SAVED` ; refus du moteur → `SAVED_CARBS_ONLY` sur la durée du segment ; saisie illisible ou séance simple → aucune cible ; course du S : 0 g, eau du moteur, aucun plafond nul | `SegmentTargetsTest` | OK |
| Q-085d2-02 | Stock suivi diminué des lignes de l'autre segment (jamais < 0) ; éléments enregistrés répartis par `segmentPosition` | `TriathlonPlanOpsTest` | OK |
| Q-085d2-03 | ViewModel : ouverture sur le vélo, cibles propres à chaque segment, jauges sur les cibles du segment affiché ; saisie gardée d'un segment à l'autre ; changement non enregistré de l'autre segment compté ; « Proposer » ne touche que le segment affiché, la course ne reprend pas les gels prévus pour le vélo (contre-épreuve : sans plan vélo, elle les prend) ; enregistrement unique avec `segmentPosition`, réouverture dans le bon segment ; actif avec un seul segment ; modèles sur le segment affiché (sport et durée du segment) ; mort du processus ; S : course « Pas de glucides » ; règle d'ouverture (premier « À composer », sinon vélo) | `TriathlonFuelingViewModelTest` | OK |
| Q-085d2-04 | Écran (Robolectric) : options Vélo · bidon / Course · flasque ≥ 64 dp, choix unique, pastilles « À composer », pas de natation ; « Ce que tu emportes… » ; S : texte du PO avec l'eau, ni jauges ni « Proposer » ; eau et sodium nuls : « Rien à emporter… » et « Rien à prendre » ; pas d'« Horaires des prises » ; retour avec changement non enregistré sur l'autre segment : dialogue existant | `TriathlonFuelingScreenTest` | OK |
| Q-085d2-05 | « Composer le ravito » : résultat enregistré avec glucides (≤ 1 h 15 : « Modifier » seul) ; accueil : étape COMPOSE sans plan, CONSULT avec plan, jamais « Démarrer » ni « Horaires » ; triathlon illisible : ravito refusé | `TriathlonResultModelTest`, `TriathlonScreensTest`, `MultisportElsewhereTest` | OK |
| Q-085d2-06 | Contenant lu dans le catalogue des sports (`ContainerUi.name`) | `SportUiTest` | OK |
| Q-085d2-07 | Moteur, corpus et `:data` inchangés | `git diff -- engine/ data/` vide | OK |
| Q-085d2-08 | Suite complète + release | Gradle (JDK 21) | **verte** : app 2 667 (201 ignorés), data 222 (1 ignoré), engine 711, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` |

### 140.2 Revue + QA (10/12/2026, qa)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-085d2-09 | Contre-épreuves : `segmentPosition` retiré à l'enregistrement (2 échecs), stock non réservé (1 échec), segment affiché non restauré après mort du processus (1 échec) ; annulées | `TriathlonFuelingViewModelTest` | OK (rouges puis annulées) |
| Q-085d2-10 | Suite complète JDK 21 `--rerun-tasks` + release | Gradle | **verte** : app 2 667 (201 ignorés), data 222 (1), engine 711, network 153, 0 échec ; `assembleRelease` + `checkReleaseApiKeyEntryAbsent` OK |
| Q-085d2-11 | Textes du vélo sans glucides (`fueling_tri_bike_nothing*`) | relecture PO | **À faire** (non atteints avec les paramètres livrés) |

## 141. Moteur v11 : perte de poids attendue cumulée du triathlon (ticket 123) — réalisation

> § 140 réservé au 085-d2 (développé en parallèle).

### 141.1 Tests ajoutés
| Fichier | Ce qui est vérifié |
|---|---|
| `engine/…/multisport/MultisportExpectedLossTest` (14 tests) | perte de chaque segment = (sueur − eau prévue) × durée, natation sans boisson, T1 / T2 au débit de sueur du segment suivant, total / poids, étapes `BODY_MASS` et `EXPECTED_BODY_MASS_LOSS` ; transitions de 0 min ; **XXL à 30 °C 60 % : avertit une fois alors qu'aucun segment seul n'avertit** ; **M à 10 °C : n'avertit pas** ; M à l'air par défaut : avertit (segments < 2 %, cumul > 2 %) ; bornes juste sous / juste au-dessus / exactement à 2 % (durée de T2 calculée) ; natation seule au-dessus de 2 % ; jamais sur un segment, sur le triathlon si et seulement si cumul > 2 % (4 formats × 4 airs × 3 sportifs) ; autres avertissements d'eau des segments gardés dans l'ordre ; seuil lu dans les paramètres ; poids de référence sans saisie |
| `app/…/TriathlonResultModelTest` (+ 2) | XXL à 30 °C : `EXPECTED_LOSS_ABOVE_TARGET` affiché une fois, en premier, lu dans `MultisportResult.hydrationWarnings`, jamais dans un segment ; chaleur du vélo gardée ; M à 10 °C : rien |
| `GoldenCorpusV11Test` | `cases.jsonl` v11 = cas v10, sorties identiques hors `engineVersion` |
| `GoldenMultisportCorpusV11Test` | comparaison stricte des 285 cas ; perte cumulée recalculée depuis le fichier et règle « avertissement ⇔ cumul > 2 % » sur chaque succès ; jamais sur un segment ; ≥ 10 cas du risque (193) ; les 250 cas du v10 repris, seuls changent `engineVersion`, le code retiré des segments et les deux nouvelles clés |
| `GoldenMultisportCorpusV10Test` (+ 1) | rejeu avec exceptions nommées (`engineVersion`, perte des segments) ; les avertissements retirés suivaient exactement « perte du segment > 2 % » |

Tests existants modifiés (légitimes) : épingles de version 10 → 11 (`EngineVersionTest`, `MultisportEngineTest`, `MethodFactsTest`, `CyclingWithoutFtpLevelTest`) ; `MultisportTotalCapTest` (eau du segment = segment seul **sans** `EXPECTED_LOSS_ABOVE_TARGET`, présence vérifiée dans la séance seule) ; `GoldenCorpusV10Test` (exception `engineVersion`, comme v7 à v9).

### 141.2 Contre-épreuve
`aboveTarget` forcé à faux ⇒ 6 tests de `MultisportExpectedLossTest`, 1 de `TriathlonResultModelTest` et `GoldenMultisportCorpusV11Test` (« every triathlon case gives its frozen result ») rouges ; annulée, `git diff` vide.

### 141.3 Résultats
Suite complète (JDK 21) verte : app 2 658 (201 ignorés), data 222 (1 ignoré), engine 724, network 153, 0 échec ; lint, spotless, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts. Couverture `:engine` 98,6 % des instructions ; package `multisport` : 0 branche manquée sur 117. Corpus v7 à v10 inchangés (SHA-256) ; v11 reproduit à l'identique par une seconde génération en dossier temporaire.

### 141.4 Revue + QA (10/12/2026) — verte
| Vérification | Résultat |
|---|---|
| Corpus v7 à v10 inchangés ; `cases.jsonl` v11 = v10 à `engineVersion` près (`cmp`) | OK |
| Régénération v11 en dossier temporaire (`FUEL_GOLDEN_OUT`) | `cases` `50b19c60…`, `multisport` `eff79d60…` : identiques |
| Contre-épreuve : T1 au débit de la natation | 1 test moteur rouge ; annulée |
| Contre-épreuve : avertissement de perte laissé sur la course | 3 tests moteur + `GoldenMultisportCorpusV11Test` rouges ; annulée |
| `TriathlonScreensTest` (+ 1) : texte du triathlon (`engine_warning_expected_loss_above_target_triathlon`, texte exact du PO) affiché une fois, jamais celui de la séance simple ; la séance simple garde le sien | OK |
| Suite complète JDK 21 `--rerun-tasks` | app 2 659 (201 ignorés), data 222 (1), engine 724, network 153, 0 échec ; spotless, lint, debug, release + `checkReleaseApiKeyEntryAbsent` verts |

## 142. Triathlon : écran Horaires à segments (085-d3) — réalisation
(Numéro 142 : prochain § libre sur `develop` à `a04fe07`.)

### 142.1 Plan et résultats (10/12/2026, développeur)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-085d3-01 | Migration 10 → 11 automatique sur `10.json` (inchangé) : triathlon à 5 segments et séance simple gardés, colonnes `intakeIntervalMin` / `hydrationRhythmMin` nulles puis écrites par segment ; 1 → 11 | `SegmentScheduleMigrationTest` (MigrationTestHelper) | OK |
| Q-085d3-02 | `replaceMultisportSchedule` : prises et produits avec `segmentPosition`, réglages par segment, réglages de la séance nuls ; séance en cours refusée (BUG-052) ; séance simple refusée ; recalcul de la saisie garde les réglages des segments | `MultisportScheduleTest`, `WaterBackupTest` (schéma 11) | OK |
| Q-085d3-03 | Segments bout à bout ; bornes du vélo lues dans `result.bike.schedule` (15 min, jusqu'à la fin du vélo) et **différentes** de `scheduleFor(CYCLING)` ; course 10 / 15 ; prises décalées du début du segment, `itemIndex` du produit du segment ; frise de la séance renumérotée, clés distinctes par segment ; bandes étiquetées ≥ 40 dp ; relecture par segment | `TriathlonScheduleModelTest` | OK |
| Q-085d3-04 | ViewModel (Room en mémoire) : 5 sections, réglages du segment (vélo 15 ≠ 10 de `scheduleFor(CYCLING)`), prises dans les bornes, intervalle par défaut `intervalFor(sport, préférence)`, somme du titre, « Recalculer » d'un segment seul, déplacement / ajout hors bornes refusés, enregistrement unique (offsets globaux, `segmentPosition`, réglages par segment, séance nulle) et réouverture identique, séance commencée en lecture seule, mort du processus | `TriathlonScheduleViewModelTest` | OK |
| Q-085d3-05 | Écran (Robolectric) : titres exacts, heures d'horloge, textes de bornes du PO, « Boisson · bidon » / « Boisson · flasque » seulement, ni « Démarrer » ni « Carte accompagnateur » (même après enregistrement), ajout hors segment refusé sous le champ (≥ 48 dp), vue Liste à 150 % | `TriathlonScheduleScreenTest` | OK |
| Q-085d3-06 | Accès : `canSchedule` vrai pour un triathlon avec glucides, faux si illisible ou sans glucides ; accueil étape « horaires » sans « Démarrer » ; écran Horaires ouvert ; « Horaires des prises » dans le ravito une fois le plan enregistré | `MultisportElsewhereTest`, `TriathlonFuelingScreenTest` (tests du 085-d2 mis à jour) | OK |
| Q-085d3-07 | Séance simple inchangée | tests existants d'Horaires, d'accueil et de ravito | OK |
| Q-085d3-08 | Moteur et corpus inchangés | `git diff -- engine/` vide | OK |
| Q-085d3-09 | Suite complète JDK 21 + release | Gradle | **verte** : app 2 706 (201 ignorés), data 229 (1 ignoré), engine 724, network 153, 0 échec ; spotless, lint, `engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` |

### 142.2 Revue + QA (10/12/2026)
Suite complète JDK 21 `--rerun-tasks` + release verte (mêmes compteurs que Q-085d3-09). Contre-épreuves rouges puis annulées : réglages lus dans `scheduleFor(sport)` (3 tests rouges), décalage du début du segment retiré (2 rouges), garde BUG-052 de `replaceMultisportSchedule` retirée (1 rouge). Détail dans la fiche 085-d3.

## 143. Moteur v12 : marge d'eau de 2 % partagée sur tout le triathlon (ticket 124) — réalisation

> § 142 réservé au 085-d3 (développé en parallèle).

### 143.1 Tests ajoutés
| Fichier | Ce qui est vérifié |
|---|---|
| `engine/…/multisport/MultisportSharedFluidMarginTest` (11 tests) | marge = 2 % × poids − natation − T1 et T2 ; reste réparti au prorata de la sueur estimée (débit × durée), part = étape `ALLOWED_FLUID_DEFICIT` du segment, étape du triathlon ; sans garde-fou qui lie, vélo et course boivent la même part de leur sueur et le cumul vaut 2 % pile ; reste < 0 et reste = 0 : parts nulles, eau au plafond ; garde-fous (≤ 80 % de la sueur, ≤ 1 200 mL/h, eau totale < sueur) sur 4 formats × 4 airs × 3 sportifs ; la limite liée à la sueur passe avant le plancher de 300 mL/h ; 1 200 mL/h lie encore ; plafond de la course du triathlon (60 g/h) après le partage, eau de la course changée ; **M et L de 5 à 20 °C, 30 à 80 %, 70 kg, sudation par défaut : ≤ 2 %, aucun avertissement** ; **XXL à 30 / 35 °C : averti une fois** ; fraction lue dans les paramètres |
| `engine/…/multisport/MultisportExpectedLossTest` (bornes refaites) | moteur v12 : le cumul ne dépasse 2 % que si l'eau bute sur son plafond ; 70.3 à 25 °C 60 % avec T2 réglée juste sous / juste au-dessus / pile au point où l'eau atteint 80 % de la sueur ; Sprint à 30 °C au plancher : sous 2 % ; M à l'air par défaut : plus averti (v11 : averti) |
| `app/…/TriathlonScreensTest` (+ 1) | L à l'air par défaut : l'eau totale des cartes vélo et course est celle du moteur v12 (plus haute que le segment seul), pas d'avertissement de perte |
| `GoldenCorpusV12Test` | `cases.jsonl` v12 = cas v11, sorties identiques hors `engineVersion` |
| `GoldenMultisportCorpusV12Test` (6 tests) | comparaison stricte des 285 cas ; marge recalculée depuis le fichier (parts, étapes), garde-fous, plafond de la course, « avertissement ⇔ cumul > 2 % » sur chaque succès ; reste > 0 et ≤ 0, eau limitée par la sueur, ≥ 10 cas à 2 % pile ; cas du v11 repris, seule l'eau du vélo et de la course bouge ; `waterBeforeSharingMlPerHour` = eau figée du v11 |
| `GoldenSharedWater` (exception nommée) | rejeu des corpus triathlon v10 et v11 : retire des deux côtés l'eau / le sodium du vélo et de la course, la perte cumulée et les clés du v12 ; le reste comparé tel quel |

Tests existants modifiés (légitimes) : épingles de version 11 → 12 (`EngineVersionTest`, `MultisportEngineTest`, `MethodFactsTest`, `CyclingWithoutFtpLevelTest`) ; comparaisons « segment = séance simple » du triathlon recalées sur le segment avec sa part de la marge (`MultisportEngineTest`, `MultisportRunCapTest`, `MultisportShortFormatTest`, `MultisportTotalCapTest`, fixture `withShare`) ; transitions : l'eau totale monte avec elles (elles entament la marge) ; `GoldenCorpusV11Test` (exception `engineVersion`, comme v7 à v10).

### 143.2 Contre-épreuve
Parts du vélo et de la course inversées dans `MultisportEngine.sharedFluidDeficit` ⇒ 5 tests de `:engine` (`MultisportSharedFluidMarginTest` 2, `MultisportExpectedLossTest` 3) et `GoldenMultisportCorpusV12Test` (« every triathlon case gives its frozen result ») rouges ; annulée, `git diff` du code de production sans écart.

### 143.3 Résultats
Suite complète (JDK 21) verte : app 2 701 (201 ignorés), data 222 (1 ignoré), engine 736, network 153, 0 échec ; spotless, lint, `:engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts. Couverture `:engine` 98,7 % des instructions ; package `multisport` : 0 branche manquée sur 117. Corpus v7 à v11 inchangés (SHA-256) ; `cases.jsonl` v12 = v11 à `engineVersion` près (`sed` + `cmp`).

### 143.5 Plafond d'eau de la course du triathlon, 800 mL/h (recette PO du 124, décision du porteur du 10/12/2026) — réalisation
| Fichier | Ce qui est vérifié |
|---|---|
| `engine/…/multisport/MultisportRunWaterCapTest` (8 tests) | course ≤ 800 mL/h sur 4 formats × 4 airs × 3 sportifs, vélo dans ses garde-fous, des courses seules au-delà de 800 inchangées ; report absorbé par le vélo (70.3 à 20 °C 60 % : course 800, report = (eau sans plafond − 800) × durée, eau totale inchangée, perte 2 % pile, pas d'avertissement) ; vélo à 80 % de sa sueur : report en perte, averti (70.3 à 25 °C) ; report plus grand que la part du vélo : part à 0, vélo à son plafond (XXL à 30 °C) ; rien sous le plafond ; plafond lu dans les paramètres (900) ; M de 10 à 20 °C jusqu'à 80 % et L à l'air par défaut sans avertissement ; **limite : L à 20 °C 80 % averti** |
| `MultisportParametersTest` | valeur par défaut 800 ; 0 et NaN refusés |
| `GoldenCorpusV11Test` (+ 1) | cas `DEFAULT` rejoués avec `parameters-v11.json` (figé avant le paramètre, `cafb4b0`), empreinte `542df026…` épinglée, sans `runMaxWaterMlPerHour` |
| `GoldenMultisportCorpusV12Test` | parts, report et déficits recalculés depuis le fichier ; **eau de la course ≤ 800 mL/h sur chaque succès** ; report présent, plus grand que la part du vélo, et absent |

Tests existants modifiés : `MultisportSharedFluidMarginTest` (1 200 mL/h vérifié sur le vélo, course à 800 ; reste nul : parts nulles ; critère M et L jusqu'à 60 % d'humidité), `MultisportExpectedLossTest` (bornes « eau à 80 % de la sueur » refaites sur un 70.3 à 10 °C où la course reste sous 800 ; avertissements des segments avec le plafond de la course relevé à 1 200 mL/h), `MultisportTotalCapTest` (plafond de la course relevé à 1 200 mL/h pour garder le cas « 1 200 sur chaque segment »).

Contre-épreuve : report vers le vélo supprimé (part du vélo non diminuée) ⇒ 5 tests de `MultisportRunWaterCapTest` et `GoldenMultisportCorpusV12Test` (« every triathlon case gives its frozen result ») rouges ; annulée (`git diff` du moteur vide).

Corpus : `multisport.jsonl` v12 régénéré une fois sur `8cb76f6` (dossier temporaire), SHA-256 `0a4c20cb…2ce9` ; `cases.jsonl` v12 reproduit octet pour octet (`cmp`), non réécrit ; v7 à v11 inchangés. 147 cas reportent de l'eau sur le vélo ; avertis 151 → 160.

Résultats : Suite complète JDK 21 `--rerun-tasks` verte : app 2 702 (201 ignorés), data 222 (1 ignoré), engine 744, network 153, 0 échec ; spotless, lint, `:engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts. Couverture `:engine` 98,7 % ; `multisport` 0 branche manquée sur 121.

## 144. Triathlon : export, sauvegarde-restauration et filtre de l'historique (ticket 085-f) — réalisation

### 144.1 Tests ajoutés
- `data` — `TriathlonBackupTest` (8 tests, Robolectric) : aller-retour codec d'un triathlon (5 segments, distances, `startedAt`, horaires par segment, `segmentPosition` des produits et prises, `inputsJson` / `calcDetailsJson` identiques, réexport octet pour octet) ; séance simple sans `format` / `segments` / `segmentPosition`, mêmes séances qu'un export du schéma 9 ; fichier du schéma 9 et fichier de référence du format 1 lus en séances simples sans segment ; schéma 10 refusé par `decode(…, supportedSchemaVersion = 9)` → `FUTURE_VERSION` ; refus (`INVALID`) : segment manquant ou absent, sport ou `kind` hors de sa position, `session.sport` ≠ vélo, segments sur séance simple, `MULTISPORT` sans segment, durée négative, intervalle nul, `segmentPosition` sur transition, hors bornes ou sur séance simple ; aller-retour Room → fichier → autre base Room identique (id des segments mis à part) ; historique : triathlon absent sous « Vélo » (`SINGLE`), seul sous « Triathlon » (`MULTISPORT`), `hasMultisport`.
- `app` — `HistoryTriathlonFilterTest` (3 tests) : `HistoryFilters` → sport et format de la requête.

### 144.2 Contre-épreuve
Export des segments supprimé (`segments = emptyList()` dans `toBackup`) ⇒ 4 tests de `TriathlonBackupTest` rouges ; annulée (fichier restauré).

### 144.3 Résultats
Suite complète JDK 21 verte : app 2 726 (201 ignorés), data 237 (1 ignoré), engine 744, network 153, 0 échec ; spotless, lint, `:engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts.

### 144.4 Revue + QA (10/12/2026)
| Cas | Vérification | Test | Résultat |
|---|---|---|---|
| Q-085f-1 | Fichier du schéma 10 lu ; schéma `SCHEMA_VERSION + 1` refusé (`FUTURE_VERSION`) | `TriathlonBackupTest` (QA) | OK |
| Q-085f-2 | `segmentPosition` nul sur produit et prise d'un triathlon accepté (produit rangé au vélo, prise par son heure) | `TriathlonBackupTest` (QA) | OK |
| Q-085f-3 | Prise en position 0 (natation) refusée | `TriathlonBackupTest` (QA, `@Ignore`) | **BUG-214** : acceptée, invisible dans les horaires (corrigé, § 145) |
| Q-085f-4 | Restauration qui échoue après le vidage ⇒ base précédente intacte, segments compris | `TriathlonBackupTest` (QA) | OK |

Contre-épreuves : `readAll` sans segments ⇒ 2 tests rouges ; filtre `format` neutralisé ⇒ 1 test rouge ; annulées. Suite complète verte (3 864 tests, 0 échec), release verte.

## 145. Import : prise ou produit d'un triathlon sur la natation refusé (BUG-214) — réalisation

### 145.1 Tests
- `data` — `TriathlonBackupTest` : `an intake on the swim segment is refused` réactivé (`@Ignore` retiré) ; `a segment position must designate a sport segment of a triathlon` : un produit en position 0 (natation) est désormais refusé (`INVALID`, l'assertion « accepté » est inversée). `segmentPosition` nul toujours accepté (Q-085f-2 inchangé).

### 145.2 Contre-épreuve
Ligne `if (position !in fueledPositions) return false` neutralisée dans `hasConsistentSegments` ⇒ 2 tests de `TriathlonBackupTest` rouges ; annulée.

### 145.3 Résultats
Suite complète JDK 21 verte : app 2 726 (201 ignorés), data 241 (1 ignoré, sans `@Ignore` : hypothèse non remplie), engine 744, network 153, 0 échec ; spotless, lint, `:engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts.

## 146. Triathlon visible : tuile pleine largeur du groupe Sport (085-d4) — réalisation

### 146.1 Tests
- `app` — `TriathlonScreensTest` (Compose, Robolectric) : 4 tuiles du groupe Sport inchangées et actives, tuile « Triathlon » pleine largeur (≥ 64 dp, sous les sports, sous-titre « Natation, vélo, course », non choisie) qui appelle l'entrée du triathlon ; triathlon en cours ⇒ tuile choisie, sport simple désélectionné, pas de lieu de nage ; à 200 % sur 360 dp : sports sur 2 rangées, « Triathlon » en 3e, sous-titre sous le titre ; modification d'une séance simple ⇒ tuile « Triathlon » désactivée + « Pour faire un triathlon, crée une nouvelle séance. » ; modification d'un triathlon ⇒ 4 sports désactivés + « Pour passer d'un triathlon à une séance simple, crée une nouvelle séance. ». Tests du 085-d1 adaptés (« Natation », « Vélo », « Course à pied » sont aussi des tuiles : le titre de segment est le dernier nœud).
- `app` — `TriathlonSessionViewModelTest` : revenir sur « Triathlon » dans la même saisie restitue format, durées, distances, transitions et intensités (saisie marquée modifiée) ; la saisie mise de côté survit à la mort du processus ; après passage en séance simple, aucun résultat de triathlon affiché ni enregistrable (étape saisie, « Enregistrer » sans effet), et le retour exige un nouveau calcul.
- `app` — `TriathlonVisibleJourneyTest` (appli réelle, `RealAppRule`) : « + » → tuile « Triathlon » → format M → Calculer → résultat → Enregistrer (séance `MULTISPORT` en base) → Composer le ravito → Proposer un plan → Enregistrer le plan → Horaires des prises.
- `StringsBrandNamesTest` inchangé, vert (aucun « Ironman » ni « 70.3 » dans les textes).

### 146.2 Contre-épreuve
Restitution neutralisée dans `TriathlonController.enter` (`TriathlonUi(form = TriathlonForm(), …)`) ⇒ 3 tests de `TriathlonSessionViewModelTest` rouges ; annulée.

### 146.3 Résultats
Suite complète JDK 21 verte : app 2 734 (201 ignorés), data 241 (1 ignoré), engine 744, network 153, 0 échec ; spotless, lint, `:engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts.

## 147. Triathlon : séance en cours à segments (085-e) — réalisation

### 147.1 Tests
- `data` — `MultisportLiveSegmentsTest` (4) : `setSegmentStartedAt`, décalage des départs confirmés (`shiftSegmentStarts`, départs nuls intacts), `cancelStart` efface les départs, `freezeSegmentSchedules` fige les réglages de chaque segment.
- `app` — `SegmentTimelineTest` (15) : départs effectifs (prévu, confirmé, en avance, en retard), segment courant et suivant, fin de séance, prise rattachée à son segment, décalage des prises par l'écart réel/prévu, convention `startedAt` = départ + pauses + écoulé, séance simple ⇒ pas de chronologie.
- `app` — `TriathlonRemindersTest` (5) : réglages de chaque segment tirés du moteur (vélo 15 min / gorgées, course 10 min / 15), jamais de `scheduleFor(session.sport)` ; rappels « Bois » par segment avec numérotation globale ; aucun rappel pendant la natation ni les transitions ; prises décalées avec leur segment.
- `app` — `TriathlonLiveControllerTest` (8) : démarrage ⇒ natation confirmée et réglages figés ; annulation du démarrage ⇒ départs effacés, réglages restaurés ; « segment suivant » confirme le premier segment non confirmé et décale les alarmes restantes ; appui en pause ; la pause n'est pas un retard ; plus de segment ⇒ sans effet.
- `app` — `TriathlonLiveScreenTest` (5, Compose) : bloc du segment (« Vélo · 0:23 sur 1:15 », « Puis … dans … »), libellés du bouton (« Je sors de l'eau », « Je pars en vélo »…), textes calmes natation/transition, pas de cumuls ni d'objectif, bouton ≥ 48 dp et libellé.
- `app` — `MultisportElsewhereTest` et `TriathlonScheduleScreenTest` adaptés : triathlon lisible démarrable (accueil, horaires « Démarrer la séance »), illisible non démarrable.

### 147.2 Contre-épreuves
- Décalage des départs à la reprise neutralisé ⇒ `TriathlonLiveControllerTest` « pause - the pause is not lateness… » rouge ; annulée.
- `triathlonSettings` avec `scheduleFor(leg.sport)` ⇒ `TriathlonRemindersTest` « settings of each segment come from the engine… » rouge ; annulée.

### 147.3 Résultats
Suite complète JDK 21 verte : app 2 768 (201 ignorés), data 245 (1 ignoré), engine 744, network 153, 0 échec ; spotless, lint, `:engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts. Moteur et schémas Room inchangés.

### 147.4 Revue + QA (11/12/2026)
- `TriathlonLiveControllerTest` (+3, 11 au total) :
  - « QA - a triathlon start failing after RUNNING is undone… » : échec du démarrage (service refusé, BUG-065) ⇒ séance `PLANNED`, segments identiques à avant (aucun départ, réglages d'origine), aucune alarme ; le démarrage suivant repart de la natation.
  - « QA - process killed after a late T1… » : processus tué après un T1 confirmé 5 min en retard, alarmes perdues ; nouveau contrôleur + `reschedule()` ⇒ prises et rappels toujours décalés de 5 min, alarmes reprogrammées, le bouton propose le vélo (jamais T1 une seconde fois).
  - « QA - stopped while paused… » : séance arrêtée en pause ⇒ le début confirmé de T1 garde son temps de séance (37 min). **Rouge avant correction** (27 min : la pause finale entrait dans `pausedTotalMs` sans décaler les débuts de segment) ; corrigé dans `LiveSessionController.finish`.
- Non-régression séance simple et natation seule (084-g) : `SwimmingRemindersTest` (aucune alarme, aucun service), `LiveSessionControllerTest`, `ScheduleSwimmingTest` verts dans la suite complète.
- Suite complète JDK 21 verte après correction : app 2 771 (201 ignorés), data 245 (1 ignoré), engine 744, network 153, 0 échec ; spotless, lint, `:engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts.

### 147.5 Décisions du porteur du 11/12/2026, défauts D2 / D3 (2e passe du développeur)
- `app` — `SegmentTimelineTest` (19, réécrit) : constante `SPORT_OVERRUN_LIMIT` = 0,5 ; sans appui, natation jusqu'à 48 min puis tout passe seul (vélo passé seul : à sa durée prévue) ; bouton = prochain sport (vélo pendant natation/T1, course pendant vélo/T2, rien en course) ; « Je pars à vélo » en retard (43 min, après la limite à 50 min) et en avance (30 min) ; vélo démarré au bouton qui attend « Je pars courir » jusqu'à 112,5 min ; « Je pars courir » en avance retire les prises en attente du vélo tombées après l'appui (une prise décidée reste, jamais reportée) ; course sans marge ; fin annoncée sans la marge (`projectedEndMs`) ; heure posée sur une transition ignorée ; pauses avant l'appui, **pendant l'attente** (limite en temps de séance), appui en pause, après l'appui.
- `app` — `TriathlonLiveControllerTest` (18) : horloge simulée et vrai `AlarmManager` ; aucun rappel du vélo pendant une natation dépassée (remarque de la QA) ; appui en retard / en avance ; vélo sans « Je pars courir » (rappels de la course après la limite), puis appui ; « Je pars courir » en avance (rappels du vélo après l'appui retirés, course inchangée en grammes) ; course plus longue que prévu (aucune alarme reprogrammée, plus de rappel) ; bouton après un passage seul au vélo = course ; pause pendant l'attente ; **« Sauté » ne reporte ni n'alourdit aucune prise** ; fin : « Non confirmé » seulement pour les prises prescrites du vélo et de la course (D3 : prise en natation et prise retirée restent « prévues ») ; tests QA adaptés.
- `app` — `TriathlonRemindersTest` (6), `TriathlonLiveScreenTest` (7 : « Je pars à vélo » / « Je pars courir », textes du PO, « 23 min sur 1 h 15 », compte à rebours masqué au-delà de la durée prévue, « Bois selon ta soif. », notification « Vélo · 1 h 05 »), `MultisportElsewhereTest` (+1 : triathlon sans glucides démarré, aucun rappel), `HomeTriathlonNoCarbsTest` (nouveau, Compose : « Démarrer » + « Voir les conseils »).
- `data` — `MultisportLiveSegmentsTest` (6, +2) : `resumeTriathlon` et `finishTriathlon` (D2, une transaction chacune ; prises données seulement, D3).
- Contre-épreuves : `SPORT_OVERRUN_LIMIT` à 0 ⇒ 17 tests rouges (`SegmentTimelineTest`, `TriathlonLiveControllerTest`) ; filtre « segments avec rappels » retiré de la fin ⇒ test de fin D3 rouge ; annulées.
- Suite complète JDK 21 verte : app 2 787 (201 ignorés), data 247 (1 ignoré), engine 744, network 153, 0 échec ; spotless, `lintDebug`, `:engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` (`INTERVALS_CLIENT_ID=fake-xxx`) verts. Moteur et schéma Room inchangés.

### 147.6 Revue + QA, 2e passe (11/12/2026)
- `app` — `TriathlonLiveQaSecondPassTest` (nouveau, 3, Room en mémoire + vrai `AlarmManager`) :
  - « QA2 - process killed during the swim margin… » : toujours dans l'eau à 40 min (prévu 32), processus tué, alarmes perdues ; nouveau contrôleur + `reschedule()` ⇒ toujours la natation, prises du vélo et de la course après la limite (+ 16 min), alarmes identiques, rien n'a sonné ; « Je pars à vélo » à 42 min ⇒ vélo + 6 min, course + 6 + 37,5 min, alarmes recalées.
  - « QA2 - Je pars a velo without ever Je pars courir… » : vélo démarré à l'heure, aucun autre appui, `fireDue()` minute par minute jusqu'à la fin ⇒ les 5 prises sonnent, celles de la course seulement après 150,5 min (limite du vélo + T2) ; T2 affichée entre la limite et la course.
  - « QA2 - triathlon without carbs starts… » : triathlon S sans glucides (`startsWithoutSchedule`), gorgées activées ⇒ démarré, service publié avec la chronologie, aucun rappel ni alarme, ni après « Je pars à vélo » / « Je pars courir » ; aucune notification de prise ; arrêt ⇒ `DONE`.
- Sondage (test temporaire, retiré) : double appui à 300 ms sur « Je pars à vélo » ⇒ vélo puis course démarrés, rappels du vélo perdus — **BUG-215** (majeure).
- Commentaires périmés corrigés (« Je pars en vélo », « premier segment non confirmé », « un triathlon ne démarre pas ») dans `LiveSessionScreen`, `LiveSessionViewModel`, `LiveSessionController`.

## 148. Site Kerozen et fiche Play Store : triathlon (ticket 125) — réalisation
### 148.1 Cas de test (site statique et textes, sans test automatique)
| # | Cas | Méthode | Résultat (11/12/2026, développeur) |
|---|---|---|---|
| 1 | Bloc Triathlon du site = paragraphe TRIATHLON de `store-fiche.md` | script Node, comparaison puce par puce après normalisation des espaces insécables | identique (4 puces) |
| 2 | Aucun chiffre de dose dans les textes ajoutés | regex `\d+ (g\|mL\|mg\|%)`, `g/h`, `mL/h`, `mg/h` sur le bloc du site (alt compris) et le paragraphe de la fiche | aucun (seulement des heures et « 20 minutes ») |
| 3 | Ni « Ironman », ni « 70.3 », ni « Half » | `grep -rni "ironman\|70\.3\|half" site docs/design/store-fiche.md docs/design/store-captures.md` | 0 |
| 4 | Plus aucune puce « Pour l’instant, pas d’écran de séance en cours… » ni phrase de l’aide sur le triathlon (décision du porteur du 11/12/2026) | `grep -rn "Pour l’instant\|ne se démarre pas" site/` et dans le bloc de la description longue ; `grep -c triathlon site/aide.html` | 0 ; 0 (la fiche ne la cite que dans ses notes, comme texte retiré) |
| 5 | 4e puce vraie dans l’appli | lecture de `strings_live_triathlon.xml` (`live_tri_start_bike`, `live_tri_start_run`, `live_tri_quiet_*`), fiche 085-e (rappels seulement pour vélo et course) | vraie |
| 6 | Longueur de la fiche | script Node (points de code, LF) : titre, description courte, description longue | 28 / 30, 75 / 80, **3 966 / 4 000** (44 sauts de ligne) |
| 7 | Images du site aux tailles du `srcset`, dimensions = `width` / `height` | `ffprobe` sur `capture-sports-*`, `capture-triathlon-*` | 480 × 944 (PNG rgb24 et WebP), 720 × 1416, 960 × 1888 |
| 8 | `capture-8` retirée du site | `grep -rn capture-8 site/` ; `site/img/capture-8-*` supprimés | 0 |
| 9 | HTML : `id` uniques, ancres et `aria-labelledby` résolus, `alt` sur chaque `img`, fichiers référencés (y compris `srcset`) présents, balises équilibrées | script Node | OK (5 pages) |
| 10 | Ni JS, ni ressource tierce ajoutés | `grep` `<script`, `javascript:`, `@import`, `https?://` | aucun nouveau (liens sortants existants de la confidentialité et des mentions légales) |
| 11 | Rendus 390 / 1280 px avant / après | Chrome sans interface piloté par le protocole DevTools (émulation mobile à 390 px) ; `docs/design/rendus/125-{avant,apres}-{390,1280}-{heros,sports}.png` | regardés : 5 puces sur 2 lignes à 390 px sans mot coupé ; bloc Triathlon capture à droite sur ordinateur, sous le texte sur mobile ; carte B à cinq choix |
| 12 | Lisibilité à 200 % (360 px) | même outil, `font-size: 200%` sur `html`, `scrollWidth` | 360 (aucun défilement horizontal), aucun mot coupé à l’œil |
| 13 | Capture 8 de la fiche | `ffprobe` ; lecture du PNG | 1080 × 1920, PNG rgb24 sans transparence ; écran entier 648 × 1404 à y = 458 ; bandeau « Ton triathlon, » (citron) / « segment par segment. » (blanc) ; barre d’état de la capture 1 (18:27) collée à la place de celle de la brute (17:15, 46 % en charge), jonction invisible |
| 14 | Contrastes | aucune couleur nouvelle (classes existantes `apres`, `puce`, `coches`) | paires déjà vérifiées au 117 / 121 |

### 148.2 Non vérifié / points ouverts
- Rendu réel sur Cloudflare Pages (nouveaux noms d’images, donc pas de `?v=` à ajouter) : après fusion, avec l’accord du porteur.
- Barre d’état de la capture 8 : celle des anciennes captures garde l’icône « son coupé » et la batterie en charge (aucune barre en mode démo dans le dépôt) ; à valider par le porteur.

### 148.3 Revue + QA (11/12/2026)
Contrôles refaits par la QA (scripts propres : Node pour les textes et le HTML, ffprobe / ffmpeg pour les images, Chrome sans interface par le protocole DevTools pour le rendu) : cas 1 à 13 du § 148.1 confirmés. Longueurs 28 / 75 / 3 966 ; 4 puces identiques site / fiche ; aucune dose, aucun « Ironman / 70.3 / Half / Bike Fuel » ; 5 pages sans défilement horizontal à 360 (police 200 %), 390 et 1280 px ; capture 8 : jonction de la barre d'état uniforme au pixel. Verdict vert, aucun bug ouvert.

## 149. Triathlon : petits défauts vus sur le S25 (BUG-217 à BUG-220) — revue + QA
### 149.1 Cas de test (11/12/2026, qa)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-217-1 | Pastilles : plan vide « À composer », plan composé hors de la cible « Hors de la cible » (jaune), « Réinitialiser » ⇒ « À composer » ; parcours course puis vélo enregistrés ⇒ « Hors de la cible » × 2, aussi à la réouverture ; ouverture sur le premier segment à reprendre | `TriathlonFuelingDefectsTest`, `TriathlonFuelingScreenTest` (développeur) | OK |
| Q-217-2 | Lecteurs de `SegmentStatus` : `when` exhaustifs ; accueil, héros, calendrier, liste indépendants (existence d'un plan enregistré) | `grep` sur `app/src/main` | OK |
| Q-217-3 | Recette PO : sur le segment affiché « Hors de la cible », chaque jauge hors de la cible dit le sens et l'écart chiffré | `TriathlonFuelingScreenTest` « QA BUG-217 - off-target segment… » | OK |
| Q-218-1 | Raison « Glucides hors de la cible » : course 60 g/h, vélo ≤ 120 g/h ; séance simple 120 g/h ; `CARB_TARGET_ABOVE_SOFT_CAP` toujours 120 | `TriathlonFuelingDefectsTest` (développeur) | OK |
| Q-218-2 | Intestin entraîné : course 90 g/h, vélo ≤ 120 g/h | `TriathlonFuelingDefectsTest` « QA BUG-218 - trained gut… » | OK |
| Q-219-1 | Natation, T1, T2 : ni « Pris » ni « Sauté », ligne « Prochaine prise dans … · … » ; vélo inchangé ; prise due en T2 répondable ; séance simple et mode « prête » jamais concernés ; bouton du sport suivant ≥ 48 dp | `TriathlonLiveScreenTest` (développeur) | OK |
| Q-219-2 | Natation dépassée : aucune prise du vélo due avant le départ du vélo (prise à vélo + 5 min, sondé à 40, 45, 47, 50, 53 min) | sondage (test temporaire retiré) | OK |
| Q-219-3 | Recette PO : prise du vélo due en T2, après « Je pars courir » : ni déplacée ni fusionnée avec la prise de la course | `TriathlonLiveScreenTest` « QA BUG-219 - bike intake still due… » | OK ; **mais elle reste « À prendre » pendant toute la course et masque la prise de la course : BUG-221** |
| Q-219-4 | Notification de séance en cours pendant la natation | sondage (test temporaire retiré) | **KO mineur : BUG-222** (`[Pris, Sauté, Pause]`) |
| Q-220-1 | Aucune écriture du plan sans « Enregistrer le plan » : `replacePlan` seulement depuis `savePlan`, pas d'`onCleared`, pas de sauvegarde automatique ; « Quitter » ⇒ rien en base, réouverture « À composer » × 2 | `grep` ; `TriathlonFuelingDefectsTest`, `TriathlonFuelingScreenTest` (développeur) | OK (pas un défaut) |
| Q-217-220 | Suite complète JDK 21 `--rerun-tasks` (185 tâches exécutées) + release | Gradle | **verte** : app 2 814 (201 ignorés), data 247 (1 ignoré), engine 744, network 153, 0 échec ; spotless, `lintDebug`, `:engine:check`, `assembleDebug` ; `assembleRelease` + `checkReleaseApiKeyEntryAbsent` (`INTERVALS_CLIENT_ID=fake-xxx`) verts |

### 149.2 BUG-221 et BUG-222 (11/12/2026, developpeur)
Règle BUG-221 (chef de projet, dans la ligne du PO « on ne compense pas en course ») : une prise d'un sport restée sans réponse n'est plus la prise « À prendre » dès qu'un sport placé après le sien a commencé (« Je pars courir » ou passage automatique) ; en T2, la prise du vélo due reste répondable (BUG-219). Ni reportée, ni fusionnée, ni marquée : « Non confirmé » à la fin seulement (D3). BUG-222 : la notification suit la règle de l'écran du BUG-219 (`SegmentTimeline.quiet`, partagée). Séance simple inchangée.

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| T-221-1 | Rappel du vélo sans réponse, « Je pars courir » à 100 min : carte « Prochaine prise » sur la prise de la course, rien du vélo ; à 125 min, « À prendre » sur la prise de la course, sans « +1 en attente » | `TriathlonDecisionRulesTest` | rouge avant, vert après |
| T-221-2 | Passage automatique à la course (vélo à sa limite + 50 %, T2) : la prise de la course remplace celle du vélo | `TriathlonDecisionRulesTest` | rouge avant, vert après |
| T-221-3 | T2 : la prise du vélo due garde « À prendre » et « Pris » (écran) et « Pris » de la notification la vise | `TriathlonDecisionRulesTest` | vert (non-régression BUG-219) |
| T-221-4 | Notification en course : « Prochaine à … · Gel course », « Pris » vise la prise de la course | `TriathlonDecisionRulesTest` | rouge avant, vert après |
| T-221-5 | Room en mémoire : rappel du vélo parti, « Je pars courir » à 60 min ⇒ « Pris » (notification) sur la prise de la course (avancée de 53 min) ; prise du vélo inchangée (heure, `FIRED`, nombre de prises) ; à l'heure de la course, prise de la course notifiée et visée ; arrêt ⇒ prise du vélo « Non confirmé » (D3) | `TriathlonLiveControllerTest` « BUG-221 - … » | rouge avant, vert après |
| T-221-6 | « Pris » de l'écran pendant la course vise la prise de la course (ViewModel, horloge de l'appli) | `LiveSessionViewModelTest` « BUG-221 - … » | vert |
| T-221-7 | Règles pures : `isPassed` (faux en T2, vrai au départ de la course, bouton ou automatique), `currentAt`, `unansweredAt`, état enregistré inchangé | `TriathlonDecisionRulesTest` « pure - … » | vert |
| T-222-1 | Actions de la notification : natation `[Pause]` ; T1 après natation à sa limite `[Pause]` ; vélo `[Pris, Sauté, Pause]` ; T2 prise du vélo due `[Pris, Sauté, Pause]` ; T2 prise du vélo répondue `[Pause]` ; pause en natation `[Reprendre]` | `TriathlonDecisionRulesTest` | 4 rouges avant (natation, T1, T2 répondue, pause), verts après |
| T-222-2 | Passage automatique d'un segment : notification refaite au bouton et toutes les 30 s (`LiveSessionService.segmentTick`) | lecture de code | OK (≤ 30 s de retard) |
| T-NR-1 | Séance simple : notification `[Pris, Sauté, Pause]` sur la plus ancienne prise notifiée ; écran « À prendre » + « +1 en attente » ; `currentAt` / `unansweredAt` = `current` / `unanswered` ; jamais `quietSegment` | `TriathlonDecisionRulesTest` « single session - … », tests existants | vert |
| T-221-222 | Suite complète JDK 21 + release | Gradle | **verte** : app 2 833 (201 ignorés), data 247 (1 ignoré), engine 744, network 153, 0 échec ; `spotlessCheck`, `lintDebug` (aucune remarque sur les fichiers touchés), `:engine:check`, `assembleDebug` ; `assembleRelease` + `checkReleaseApiKeyEntryAbsent` (`INTERVALS_CLIENT_ID=fake-xxx`) verts |

À revérifier sur le S25 : voir « Comment tester » des fiches BUG-221 et BUG-222. Non traité (signalé) : la notification « Prises » du rappel du vélo, si elle reste dans le volet, garde ses propres « Pris » / « Sauté » pour cette prise.

### 149.3 BUG-221 et BUG-222 : revue + QA (11/12/2026, qa)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-221-1 | Horloge obligatoire de `LiveSessionViewModel` : 8 points de construction, `LiveGraph.kt` passe `container.clock::millis` (celle de l'écran), aucune horloge système | `grep` ; `ProductionClockGuardTest` | OK |
| Q-221-2 | « Pris » / « Sauté » : écran sur `currentAt(clock())` ; notification sur l'identifiant porté par l'intent (`decisionAt`) ; course ⇒ prise de la course, T2 ⇒ prise du vélo due | lecture ; tests du développeur | OK |
| Q-221-3 | Processus tué puis relancé pendant la course, prise du vélo sans réponse : `reschedule` ⇒ « Pris » de la notification sur la prise de la course ; prise du vélo `FIRED` à son heure ; en pause, idem | `TriathlonLiveControllerTest` « QA BUG-221 - process killed and restarted in the run… » | OK |
| Q-221-4 | Pause pendant la course : `[Pris, Sauté, Reprendre]`, « Pris » sur la prise de la course ; écran : prise de la course, aucun « en attente » | `TriathlonDecisionRulesTest` « QA BUG-221 - paused in the run… » | OK |
| Q-221-5 | Frise pendant la course : prochaine prise = celle de la course ; la perle du vélo `FIRED` reste « en cours » (ambre), comme toute prise notifiée sans réponse (068) | `TriathlonDecisionRulesTest` « QA BUG-221 - timeline in the run… » | OK (constat signalé, choix de design si besoin) |
| Q-221-6 | Notification « Prises » du rappel du vélo encore dans le volet pendant la course : son « Pris » marque la prise du vélo seulement (intent), retirée au premier rappel de la course | lecture | OK, pas gênant (à garder) |
| Q-222-1 | Pause en T2 avec la prise du vélo due : `[Pris, Sauté, Reprendre]` sur la prise du vélo | `TriathlonDecisionRulesTest` « QA BUG-222 - paused in T2… » | OK |
| Q-222-2 | Rafraîchissement ≤ 30 s au passage automatique après une relance du service par Android (`START_STICKY`, état pas encore chargé) | lecture de code | **KO mineur : BUG-223** (`segmentTick` jamais reprogrammé dans ce processus) |
| Q-221-222 | Suite complète JDK 21 `--rerun-tasks` (185 tâches exécutées) + release | Gradle | **verte** : app 2 837 (201 ignorés), data 247 (1 ignoré), engine 744, network 153, 0 échec ; `spotlessCheck`, `lintDebug`, `:engine:check`, `assembleDebug` ; `assembleRelease` + `checkReleaseApiKeyEntryAbsent` (`INTERVALS_CLIENT_ID=fake-xxx`) verts |

### 149.4 BUG-223 (11/12/2026, developpeur)
Relance du service par Android (`START_STICKY`, intent nul, nouveau processus, état pas encore relu) : `segmentTick` est programmé aussi quand l'état est `null` ; il attend alors sans rien publier, puis rafraîchit un triathlon, s'arrête pour une séance simple ou quand le service a été arrêté (aucune séance). Toujours retiré avant d'être reposté.

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| T-223-1 | Triathlon en cours, service relancé avec intent nul, `live.value == null` ⇒ après relecture, notification refaite à 30 s puis à 60 s | `LiveSessionServiceRestartTest` | rouge avant (« notification refaite dans les 30 s »), vert après |
| T-223-2 | Triathlon, plusieurs `onStartCommand` ⇒ un seul rafraîchissement en attente | `LiveSessionServiceRestartTest` | vert (non-régression) |
| T-223-3 | Séance simple relancée ⇒ aucun rafraîchissement périodique (30 s, 120 s) | `LiveSessionServiceRestartTest` | vert |
| T-223-4 | Aucune séance en cours ⇒ service arrêté (`running` faux, `stopService`), rien de refait, plus aucune tâche sur le fil principal | `LiveSessionServiceRestartTest` | vert |
| T-223 | Suite complète JDK 21 + release | Gradle | **verte** : app 2 841 (201 ignorés), data 247 (1 ignoré), engine 744, network 153, 0 échec ; `spotlessCheck`, `lintDebug`, `:engine:check`, `assembleDebug` ; `assembleRelease` + `checkReleaseApiKeyEntryAbsent` (`INTERVALS_CLIENT_ID=fake-xxx`) verts |

À revérifier sur le S25 : voir « Comment tester » de la fiche BUG-223 (`adb shell am crash` pendant le vélo).

#### 149.4 bis BUG-223 — revue + QA (11/12/2026)
| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-223-1 | Triathlon relancé puis séance arrêtée ⇒ rafraîchissement éteint de lui-même (`running` faux), aucune tâche restante | `LiveSessionServiceRestartTest` | OK |
| Q-223-2 | Triathlon relancé puis service détruit (séance en cours) ⇒ `onDestroy` retire `segmentTick` | `LiveSessionServiceRestartTest` | OK |
| Q-223-3 | État `null` service en marche (relecture sans publication) ⇒ attente sans rien publier, un seul passage en attente ≤ 30 s | `LiveSessionServiceRestartTest` | OK (boucle à 30 s assumée, sans wakelock) |
| Q-223 | Suite complète JDK 21 `--rerun-tasks` + release | Gradle | **verte** : app 2 844 (201 ignorés), data 247 (1 ignoré), engine 744, network 153, 0 échec ; spotless, lint, `:engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` |

## 150. Rappel de départ (ticket 126) — revue + QA
### 150.1 Cas de test (27/12/2026, qa)
Tests du développeur : `DepartureRemindersTest` (27), `DepartureScheduleTest` (8), `DepartureTextsTest` (3), `DepartureWiringTest` (4), `PlannedSessionReadinessTest` (5), `SettingsJScreensTest` et `SettingsMenuTest` (126), `ScheduleScreenTest` (126) ; `data` : `DepartureCandidatesTest` (2), `BackupFormatTest`, `ProfileRepositoryTest`. Ajoutés par la QA : `DepartureQaTest` (11).

| ID | Cas | Moyen | Résultat |
|---|---|---|---|
| Q-126-1 | Recalcul sans alarme 1 s avant 8:00 (ouverture de l'appli) : rien d'affiché, alarme toujours à 8:00, notification sonore à 8:00 | `DepartureQaTest` « a recalculation one second before the planned time… » | **KO avant** (notification silencieuse, alarme à 8:05), corrigé, vert |
| Q-126-2 | Recalcul sans alarme 1 s avant une relance : la relance n'est pas sautée | `DepartureQaTest` « …before a relaunch… » | **KO avant**, corrigé, vert |
| Q-126-3 | Alarme exacte 500 ms en avance : une seule sonnerie par relance | `DepartureQaTest` | vert |
| Q-126-4 | Restauration d'une sauvegarde : l'observateur remet l'alarme ; réglage coupé exporté puis restauré ⇒ alarme retirée (CA2, CA12) | `DepartureQaTest` | vert |
| Q-126-5 | Notifications de l'appli coupées dans Android ⇒ aucune alarme ; rallumées ⇒ alarme (CA10) | `DepartureQaTest` | vert |
| Q-126-6 | `PendingIntent` de l'alarme, des 3 actions et du balayage : immuables, diffusions, distincts par séance et par action ; récepteur non exporté | `DepartureQaTest` | vert |
| Q-126-7 | Notification : `VISIBILITY_PUBLIC`, `CATEGORY_REMINDER`, ni permanente ni « alerte une fois », retrait système à H+65, canal haute importance public ; une seule notification après relance | `DepartureQaTest` | vert |
| Q-126-8 | Séance de 40 min, vrai planificateur : H puis H+5 … H+40 (8 relances), puis retirée (CA6) | `DepartureQaTest` | vert |
| Q-126-9 | « Dans 5 min » périmé d'une séance déplacée : sans effet sur le nouveau rappel | `DepartureQaTest` | vert |
| Q-126-10 | Balayage signalé après la fin (retrait système) : mémoire, alarme et notification inchangées | `DepartureQaTest` | vert |
| Q-126-11 | Erreur « Séance non démarrée » : sans action, sans son ni vibration, ouvre `MainActivity` (D126-5) | `DepartureQaTest` | vert |
| Q-126-12 | Deux séances 8:00 et 8:30, aucun appui : la 2e n'est notifiée qu'à 9:05 | sondage (test temporaire retiré) | **corrigé le 27/12** (b0d1a65e) : bascule à 8:30, voir Q-126-16 |
| Q-126-16 | Q126-2 corrigée : 8:00 et 8:30 sans appui (sonneries 8:00 … 8:25 pour la 1re, 8:30 … 9:30 pour la 2e, retrait 9:35, jamais 2 notifications) ; titre et son à 8:30 ; 8:00 arrêtée, repoussée à 8:32, démarrée puis finie, encore en cours à 8:30 ; la 1re ne revient pas après arrêt de la 2e | `DepartureRemindersTest` (7, développeur) | vert |
| Q-126-17 | 2e séance hors de la grille des 5 min (8:00 et 8:32) : 8:30 sonne pour la 1re, 8:32 pour la 2e, puis 8:37, 8:42 ; jamais deux alarmes au même instant | `DepartureRemindersTest` (QA) | vert |
| Q-126-18 | Bascule en chaîne (8:00, 8:30, 8:31) puis 8:31 supprimée : ni la 8:00 ni la 8:30 ne reviennent ; 8:30 déplacée à 9:00 : nouveau rappel à 9:00 (ADR 015 Q3) | `DepartureRemindersTest` (QA) | vert |
| Q-126-19 | Deux séances à la même heure : une seule notification ; « Ne plus rappeler » ne fait pas revenir l'autre | `DepartureRemindersTest` (QA) | vert |
| Q-126-20 | Site : point « Rappel de départ » (`#i-bell`) dans « Pendant », `.lead`, aide ; HTML équilibré, symboles présents, tutoiement, insécables, aucun chiffre de dose, `aria-hidden` sur le badge, pas de mention des séances rapprochées (consigne du porteur 27/12) ; captures 360 et 1280 px relues | lecture + script + Edge headless | OK |
| Q-126-13 | Textes contre la maquette § 3 : tutoiement, espaces insécables `5 min`, `1 h`, ≤ 40 caractères en 24 h et 12 h | lecture + `DepartureTextsTest` | OK |
| Q-126-14 | Code du prototype 126-a absent du livrable | `grep` | OK |
| Q-126-15 | Suite `spotlessCheck :app:assembleDebug :app:compileReleaseKotlin :app:lintDebug :app:testDebugUnitTest` | Gradle | **verte** : app 2 905 (201 ignorés), 0 échec ; `data` : 19 échecs JCE (`SecretStore*`, `IntervalsAccountOAuthTest`), identiques sur `develop` |

### 150.2 Essais manuels (ADR 015 § 6, à faire par le porteur : 126-f)
**Non vérifié sur appareil** au 27/12/2026 (version réelle) :
- G1 : S25 verrouillé et volet déplié (capture sans ellipse des 3 libellés, clair et sombre) ; 265S hors activité et pendant une activité ; Edge 1030 (limite connue : rien reçu avec le prototype).
- G2 : revibration de la montre à chaque relance (même identifiant) ; son et vibration du téléphone atténués ou non (« cooldown »).
- G3 : « Démarrer », « Dans 5 min », « Ne plus rappeler » depuis la 265S, téléphone verrouillé en poche ; service « Séance en cours » démarré ; « C'est parti · 1re prise à … » au poignet, retiré après 2 min.
- G4 : alarme posée la veille, téléphone écran éteint toute la nuit (Doze) : retard du départ et des relances.
- G5 : actions depuis l'écran verrouillé avec des gants (déverrouillage demandé ?).
- G6 : balayage téléphone et « Ignorer » montre : la relance suivante revient.
- Interrupteur coupé pendant les relances ; changement d'heure manuel ; redémarrage du téléphone pendant les relances (notification remise sans son, relance suivante sonore).
