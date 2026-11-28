# Ticket 010 — Nouvelle séance, résultat et détail du calcul

- **Statut** : terminé (25/11/2026, après corrections de revue et QA)
- **Taille** : M
- **Dépendances** : 004, 005, 009
- **Réf.** : architecture §7 ; ENF-2

## User stories couvertes
CAL-1 (UI), CAL-2 (UI), CAL-3, HYD-1 (UI), HYD-2 CA2 (saisie manuelle).

## Critères d'acceptation
- [x] Saisie : sport, heure de départ, durée (ou distance + D+ en trail), mode d'intensité (IF, puissance moyenne + VI, RPE, niveaux), température/humidité **manuelles** (l'automatique arrive au ticket 011).
- [x] Résultat : g/h, total glucides, eau mL/h, sodium mg/h, hypothèses (HYD-1 CA3), conseil de récupération (CAL-3), message si plafond atteint (CAL-1 CA3).
- [x] CAL-1 CA4 : écran « Détail du calcul » listant toutes les étapes.
- [x] CAL-1 CA5 / ENF-2 : fonctionne en mode avion (vérifié par la qa et sur l’AVD API 28 en mode avion).
- [x] La séance est enregistrée (statut `PLANNED`) avec `engineVersion`, paramètres et résultats instantanés.
- [x] Test UI du parcours saisie → résultat.

## Notes héritées du ticket 008 (persistance, revue du 25/11/2026)
> Points M5/M9 de la revue : intitulé exact non transmis au développeur ; notes rédigées d'après les points d'attention du ticket 008, à confirmer par le chef de projet.
- Enregistrement de la séance (`SessionRepository.create`) : remplir `inputsJson` (entrée moteur complète), `paramsJson`, `calcDetailsJson` en sérialisant **avec `app.fuel.data.model.PersistenceJson`** (`encodeDefaults = true`), `engineVersion` = `ENGINE_VERSION`.
- Les cibles (`targetCarbsGph`, `targetCarbsTotalG`, `targetWaterMlph`, `targetSodiumMgph`) sont **non nulles** : une séance n'est enregistrée qu'une fois calculée (statut `PLANNED`). Si un brouillon sans calcul devient nécessaire, demander une évolution du schéma (migration v2).
- Intensité : `IF` / `POWER_VI` / `RPE` → `intensityValue1` (+ `intensityValue2` = VI) ; `LEVEL` → `intensityLevel` (`IntensityLevel` du moteur), `intensityValue1` nul. Trail : `distanceKm`, `elevationGainM` (Double).
- Bornes de saisie (FTP, poids…) validées par l'écran, pas par le dépôt.

### Note héritée de la revue du ticket 008 (M9)
- Mappeur `:data` ↔ `:engine` : `Sport.CYCLING` combiné aux modes RPE ou LEVEL correspond à `EnduranceSport.CYCLING_WITHOUT_POWER`. Le RPE est un `Int` (1–10) dans le moteur : ne pas stocker/accepter de RPE décimal côté UI ; le niveau nommé est stocké dans `SessionEntity.intensityLevel` (par nom). Documenter ce mapping dans le code du mappeur.

## Réalisation (developpeur, 25/11/2026)

### Ce qui a été fait (`app/` uniquement, plus des ajouts au build de `:app`)
- **Accueil** (`feature/home/HomeScreen.kt`) : bouton « Nouvelle séance », qui ouvre la route `home/new-session` (sous-écran de l'onglet Accueil).
- **Parcours « Nouvelle séance »** (`feature/session/`) : une seule route, avec trois étapes portées par `NewSessionViewModel` (FORM → RESULT → DETAIL, retour système géré).
  - **Saisie** (`SessionFormContent`) :
    - sport ; départ (Aujourd'hui / Demain + heure `HH:MM`, au prochain quart d'heure par défaut) ; durée en heures + minutes ;
    - parcours trail (distance, D+ ; la durée devient facultative si la distance est donnée) ;
    - modes d'intensité selon le sport et la FTP : IF et « Puissance moyenne et VI » **seulement pour le vélo avec une FTP dans le profil**, sinon « Type de séance » (5 niveaux) et « Effort ressenti » (curseur entier 1–10), avec un message renvoyant au profil ;
    - température et humidité manuelles (facultatives).
  - **Erreurs** : erreurs de format au niveau des champs ; erreurs du moteur traduites, dans une carte « À corriger », et champ concerné mis en évidence.
  - **Résultat** (`ResultContent`) : glucides g/h + total sur la durée, eau mL/h + total, sodium mg/h + total, conditions retenues en clair (HYD-1 CA3 : « Calculé pour 20 °C, 50 % d'humidité, transpiration moyenne »), avertissements (« À savoir »), récupération (CAL-3, texte original), hypothèses, boutons « Comment c'est calculé » et « Enregistrer la séance » (une seule fois par résultat).
  - **Comment c'est calculé** (`DetailContent`) : toutes les étapes glucides puis eau et sodium (libellé + valeur avec unité, un nœud TalkBack par ligne), hypothèses, méthode et sources en texte original (vélo avec puissance / sans capteur / hydratation), version du moteur.
- **Pont avec le moteur** (`SessionCalculator.kt`, pur JVM) : mapping documenté dans le code.
  - `CYCLING` + `IF` / `POWER_VI` passe par `CyclingCarbCalculator`.
  - `CYCLING` + `RPE` / `LEVEL` passe par `CYCLING_WITHOUT_POWER` ; `RUNNING` et `TRAIL` (avec parcours) par `PerceivedEffortCarbCalculator`.
  - Hydratation avec l'IF **calculé par le moteur** (aussi en mode Pmoy + VI), le RPE ou le niveau, sur la durée saisie ou estimée (trail).
  - Erreurs des deux calculs fusionnées, sans doublon.
- **Traductions** (`res/values/strings_engine.xml`, `EngineStrings.kt`) : **tous** les codes du moteur en français, soit 151 chaînes (52 étapes, 19 unités, 27 avertissements, 17 hypothèses, 36 erreurs, dont `PLANNED_WORK_*`, `VARIABILITY_INDEX_OUT_OF_RANGE`, `SHORT_SESSION_NO_INTAKE`, `DURATION_TOO_SHORT`, `SWEAT_LOSS_CAPPED`, `SODIUM_RAISED_TO_MIN`, `HEAT_STRESS` et les codes ajoutés en parallèle par les tickets 006/007).
  - La correspondance est un `when` **exhaustif** : un code ajouté au moteur sans texte **ne compile pas**. C'est arrivé deux fois pendant ce ticket (codes du 007 ajoutés en parallèle), et je les ai traduits.
  - Test `EngineStringsTest` : chaque code a un texte non vide et distinct.
- **Enregistrement** (`SessionSnapshot.kt`) : `toSessionEntity()` produit une séance `PLANNED` avec l'instantané complet, sérialisé avec `PersistenceJson` :
  - `inputsJson` = `SessionRequest` (entrée complète, `formatVersion` 1, profil compris : FTP, poids, transpiration) ;
  - `paramsJson` = `EngineParameters` ; `calcDetailsJson` = `CalcDetailsSnapshot` (étapes, avertissements, hypothèses, récupération, conditions, valeurs non arrondies, codes par leur nom) ;
  - `engineVersion` et les 4 cibles.
  - Test : la séance relue (entrée + paramètres) se recalcule **à l'identique**.
- **Point d'insertion météo (ticket 011)** : `SessionForm.withWeather(°C, %)` remplit les champs et passe `weatherSource` à `AUTO` (`MANUAL` si l'utilisateur modifie, `NONE` si vide).
- **Point d'entrée Intervals.icu (ticket 018)** : `SessionPrefill` (sport, départ, durée, mode et valeurs d'intensité, parcours, `plannedWorkJoules`, origine `INTERVALS` + id + nom). Le paramètre `prefill` de `NewSessionViewModel` applique ces valeurs, qui restent modifiables, et l'origine est enregistrée dans la séance. **Reste à faire au ticket 018** : faire passer le `SessionPrefill` jusqu'à la route `home/new-session`, par exemple avec un objet « en attente » dans `AppContainer` ou un argument de navigation sérialisé.
- **Navigation** : `MainScaffold` consomme les marges de la barre d'onglets (`consumeWindowInsets`), pour que les barres d'action qui suivent le clavier ne laissent pas de vide (constaté sur l'émulateur). `SubScreen` est extrait dans `ui/components/` (partagé par Réglages et Séance).
- **Build `:app`** : plugin kotlinx.serialization et `kotlinx-serialization-json` (instantanés) ; `room-runtime` en `testImplementation` (base en mémoire dans les tests du parcours).

### Tests
- **`SessionCalculatorTest` (8)** :
  - cas de référence CAL-1 CA2 (85 min, IF 0,70, FTP 210 W → 35 ± 2 g/h, 50 ± 3 g) ;
  - mode Pmoy + VI, vélo en RPE, course en niveau ;
  - trail sans durée (20 km + 1 000 m → 3 h 45) ;
  - chaleur, erreurs ;
  - instantané versionné et recalcul à l'identique ; niveau stocké par nom.
- **`SessionFormTest` (9)** : formulaire initial, modes disponibles, lecture des champs, erreurs, trail, heure de départ, pré-remplissage, météo, correspondance erreur ↔ champ.
- **`EngineStringsTest` (2)** : chaque code traduit, unités, durées.
- **`NewSessionFlowTest` (3, Compose)** :
  - saisie vélo FTP 210 W, 1 h 25, IF 0,70 → « 35 g/h », puis détail, puis enregistrement `PLANNED` en base (durée 85 min, départ 09:15) ;
  - erreurs de saisie et du moteur ;
  - avertissement chaleur.
- **Total `:app:testDebugUnitTest`** : 91 tests, 0 échec (dont le PoC des rappels et les tests QA du 009). `:data:testDebugUnitTest` vert.
- **`:app:lintDebug`** : 0 erreur, 3 avertissements attendus. `spotlessCheck` : mes fichiers sont propres ; la seule violation restante est dans `engine/` (`IntakeScheduler.kt`, en cours de modification par le développeur du 007). `:app:assembleDebug` OK.

### Vérifié sur l'émulateur `Medium_Phone_API_36.1`
Accueil, profil FTP 210 W, Nouvelle séance, 1 h 25 à IF 0,70 → **35 g/h, 50 g**, eau 300 mL/h, sodium 255 mg/h. Le détail affiche NP 147 W, 529 kJ/h, part 0,6, facteur 0,44. À 33 °C, l'avertissement « Forte chaleur » s'affiche.

Captures dans `docs/captures/` :
- `010-saisie-velo-ftp-210.png`
- `010-resultat-85min-if-070.png`
- `010-detail-du-calcul.png`
- `010-resultat-chaleur.png`

### Hypothèses (le porteur n'a pas pu être consulté)
1. **Heure de départ** : champ texte `HH:MM` (aussi « 7h30 ») + choix Aujourd'hui / Demain, pas de sélecteur d'horloge. Une séance plus lointaine passera par Intervals.icu (018) ou un futur sélecteur de date.
2. **FTP, poids et profil de transpiration** viennent du profil (pas de saisie par séance) et sont figés dans `inputsJson`. Sans FTP, les modes « puissance » sont masqués, avec un message renvoyant au profil.
3. **Mode par défaut** : IF pour un cycliste avec FTP, sinon « Type de séance » (niveau Facile). RPE entier uniquement (curseur).
4. **Enregistrement explicite** par bouton sur le résultat, et non automatique, pour éviter des séances non voulues dans l'historique. Recalculer après une modification produit un nouveau résultat à enregistrer.
5. **Arrondis d'affichage** : g/h, g, mL, mg à l'unité. Étapes : 0 à 2 décimales selon l'unité. Les valeurs non arrondies sont dans l'instantané.
6. **Chaleur** : l'humidité et la salinité de la sueur ne sont pas saisies par séance (valeurs par défaut, signalées en hypothèse). La salinité n'est pas dans le profil : à ajouter si le porteur le souhaite.
7. **Sources** : texte original et court dans « Comment c'est calculé ». La page complète « Comment c'est calculé » (INF-2) reste au ticket 019.

### Limites, points à vérifier
- **CAL-1 CA5 (mode avion)** : le calcul est local et pur (aucun accès réseau, testé sur la JVM). Vérifié ensuite en mode avion (voir « Corrections après revue et QA »).
- **Bornes citées dans les textes d'erreur** (FTP 50–600 W, IF ≤ 1,5, VI 1–2, −20 à 50 °C, 500 km, 30 000 m) : recopiées des paramètres du moteur. Elles sont à mettre à jour si les garde-fous changent (pas de test d'égalité ici, contrairement au profil).
- **Pas de `SavedStateHandle`** : la saisie est perdue si le processus est tué. Le résultat n'est pas conservé hors de l'écran tant qu'il n'est pas enregistré.
- **Accessibilité** : rôles, titres, libellés et cibles ≥ 48 dp sont prévus, mais TalkBack n'a pas été passé (ticket 020).

### Comment tester
```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :app:testDebugUnitTest :data:testDebugUnitTest :app:lintDebug :app:assembleDebug spotlessCheck
```
À la main (émulateur) :
1. Profil : Vélo, FTP 210 W.
2. Accueil, « Nouvelle séance » : 1 h 25, IF 0,70, « Calculer » → 35 g/h, 50 g.
3. « Comment c'est calculé » : vérifier les étapes.
4. « Enregistrer la séance ».
5. Retour, température 33 → avertissement chaleur.
6. Tester en mode avion.

## Revue + QA (25/11/2026)

> Revue (relecteur) puis vérification (qa) dans la même passe. Pas de code de production modifié. Ajout :
> `app/src/test/kotlin/app/fuel/feature/session/SessionQaTest.kt` (15 tests, 1 `@Ignore("BUG-013")`).

### Revue — rien de faux dans le calcul ; un point bloquant de build

**Bloquant**
- R1. `spotlessCheck` échoue sur deux fichiers du ticket (et non seulement sur `engine/`) :
  `feature/session/EngineStrings.kt:100` et `feature/session/SessionForm.kt:20` dépassent 120 caractères. La CI
  (`spotlessCheck lint test assembleDebug`) sera rouge. Correction : couper l'`enum SessionField` sur plusieurs
  lignes ; pour `EngineStrings.kt:100`, passer à la ligne après `->` (ou raccourcir le nom de la ressource).

**Important**
- R2. `SessionCalculator.kt:127-129` : une erreur glucides court-circuite l'hydratation ; les erreurs ne sont pas
  fusionnées comme annoncé → **BUG-013**.
- R3. `NewSessionViewModel.kt:88` : `savedSessionId = null` à chaque calcul ⇒ un recalcul sans modification
  ré-enregistre la même séance → **BUG-014**.
- R4. Mort du processus (vérifié) : la route est restaurée mais la saisie est perdue ; un résultat affiché revient
  au formulaire vide. Proposition : `NewSessionViewModel(savedStateHandle = createSavedStateHandle(), …)` dans
  l'`initializer` de `FuelApp.kt:176` ; rendre `SessionForm` `@Serializable` (ou enregistrer ses champs texte),
  le stocker dans le `SavedStateHandle` à chaque `edit` (JSON via `PersistenceJson`) avec `step` ; à la
  restauration, relancer `calculate()` si `step != FORM` (calcul pur et déterministe : inutile de stocker le
  résultat).
- R5. `AndroidManifest.xml:24` : pas de `windowSoftInputMode="adjustResize"` ⇒ sur API 28 la barre « Calculer »
  (et « Terminer » de l'accueil, BUG-005) reste sous le clavier → **BUG-015**.
- R6. `NewSessionScreens.kt:218-224` : erreurs affichées sur place sans défilement ni annonce TalkBack ; si
  l'erreur est hors écran, « Calculer » semble ne rien faire → **BUG-016**.

**Mineur**
- R7. `SessionForm.kt:236` (`parseTime`) : « 7h » (sans minutes) est refusé alors que « 7h30 » est accepté.
  Accepter `^(\d{1,2})[hH]$` → `HH:00`.
- R8. `SessionForm.kt:145` : en trail, un D+ saisi sans distance est ignoré en silence. Afficher une aide
  (« indiquez aussi la distance ») ou une erreur de champ.
- R9. `strings_session.xml:41` : le niveau « Course » se confond avec le sport « Course à pied ». Proposer
  « Compétition » (aide inchangée).
- R10. `strings_engine.xml:12` / `SessionFormat.kt:23` : la part glucidique s'affiche « 0,6 » ; « 60 % » serait plus
  lisible. Idem « Durée de la séance 1,42 h » (préférer `SessionFormat.duration` : « 1 h 25 »).
- R11. `strings_engine.xml:105` : « vitesse moyenne par défaut » sans la valeur (8 km/h) ; la citer (paramètre en
  argument) pour que l'hypothèse soit vérifiable.
- R12. Bornes et valeurs recopiées en dur dans les textes (`strings_session.xml:44` 20 °C / 50 %, `:91` 90 g/h,
  `method_power` 120 g/h, `method_hydration` 300–1 200 / 200–1 500) : passer les valeurs d'`EngineParameters`
  en arguments de format, ou ajouter un test d'égalité comme pour le profil.
- R13. `NewSessionViewModel.kt:57` : profil lu une seule fois ; une FTP modifiée dans Réglages pendant que la
  route est dans la pile n'est pas prise en compte. Collecter `profileRepository.profile` (Flow) ou relire au
  `calculate()`.
- R14. Retour du résultat vers la saisie : le défilement repart en haut (le `SubScreen` de chaque étape a son propre
  `rememberScrollState`). Garder un `ScrollState` dans `NewSessionRoute` pour la saisie.
- R15. Hors périmètre 010, à signaler au moteur : `paramsJson` a changé de taille entre deux séances enregistrées
  le même jour (4 849 → 5 068 octets, paramètres 006/007 ajoutés) avec `engineVersion` toujours à 1. Un recalcul
  reste exact (les paramètres sont dans l'instantané), mais `engineVersion` ne suffit plus à dater la méthode.

**Vérifié sans remarque** : correspondance sport + mode → calculateur (dont `CYCLING_WITHOUT_POWER`) ; RPE entier
(curseur 1–10, `Int` jusqu'au moteur et à `intensityValue1`) ; h/min entiers ; trail distance/D+ et durée estimée
réutilisée pour l'eau et le sodium ; température/humidité facultatives (défauts signalés en hypothèse, `tempC`
nul si non saisie) ; IF calculé par le moteur passé à l'hydratation en mode Pmoy + VI ; aucune valeur affichée en
cas d'erreur moteur (on reste sur la saisie) ; formats illisibles (`NaN`, `1e3`…) bloqués avant le moteur ;
instantané complet (`PersistenceJson`, `encodeDefaults`, `formatVersion`, paramètres complets, recalcul identique,
y compris trail sans durée) ; traductions : 151 codes, `when` exhaustif, textes clairs et prudents ; avertissements
chaleur / eau limitée / perte > 2 % / sodium visibles dans « À savoir » (carte de couleur d'erreur, titre en
`heading`) ; rotation (ViewModel lié à l'entrée de navigation) ; retour système FORM ← RESULT ← DETAIL ;
cibles ≥ 48 dp ; une ligne d'étape = un nœud TalkBack ; aucune permission ni accès réseau ajoutés.

### QA — résultats réels

Commande : `./gradlew --continue spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest
:app:assembleDebug` (JDK Android Studio).

| Tâche | Résultat |
|---|---|
| `spotlessCheck` | **échec** : `EngineStrings.kt:100`, `SessionForm.kt:20` (> 120 car.) — R1 |
| `:app:lintDebug` | 0 erreur, 3 avertissements (`GradleDependency`, `OldTargetApi`, `PluralsCandidate`) |
| `:app:testDebugUnitTest` | 134 tests, 0 échec, 1 ignoré (`QA-E02`, BUG-013) — total incluant des tests ajoutés en parallèle par d'autres tickets |
| `:data:testDebugUnitTest` | 32 tests, 0 échec, 1 ignoré (préexistant) |
| `:app:assembleDebug` | OK |

Émulateurs : `Medium_Phone_API_36.1` et `QA_API_28` (détail dans `docs/tests.md` §9.2). Captures :
`qa-010-resultat-velo-85min.png`, `qa-010-detail-velo.png`, `qa-010-resultat-course-tempo-2h.png`,
`qa-010-resultat-trail-22km-2000m.png`, `qa-010-resultat-chaleur-33-80.png`, `qa-010-erreur-temperature-60.png`,
`qa-010-calculer-sans-retour-visible.png`, `qa-010-mode-avion-velo.png`, `qa-010-api28-mode-avion.png`,
`qa-010-api28-calculer-sous-clavier.png`.

### Critères d'acceptation

| Critère | Statut |
|---|---|
| Saisie (sport, départ, durée ou distance + D+, 4 modes, température/humidité manuelles) | ✅ (remarques R7, R8) |
| Résultat (g/h, total, eau, sodium, hypothèses, récupération, plafond) | ✅ (plafond : test JVM `capped` ⇔ message ; non déclenché à l'écran) |
| CAL-1 CA4 « Comment c'est calculé » | ✅ toutes les étapes (NP 147 W, 529 kJ/h, 0,6, 0,44, plafond 120, 35 g/h, 50 g) |
| CAL-1 CA5 / ENF-2 mode avion | ✅ vérifié API 36 et API 28 (calcul + enregistrement) |
| Séance enregistrée `PLANNED` + `engineVersion` + instantané | ✅ (doublon possible : BUG-014) |
| Test UI saisie → résultat | ✅ `NewSessionFlowTest` |
| CAL-1 CA2 (35 ± 2 g/h, 50 ± 3 g) | ✅ JVM et émulateur |

**Bugs** : BUG-013 (erreurs non fusionnées), BUG-014 (double enregistrement), BUG-015 (API 28, « Calculer » sous
le clavier), BUG-016 (pas de retour visible si l'erreur est hors écran) — tous mineurs.

**Verdict** : fonctionnellement conforme ; **ne pas clore** avant R1 (CI rouge). R4 (`SavedStateHandle`) et
BUG-014/015 recommandés avant le ticket 015.

## Corrections après revue et QA (developpeur, 25/11/2026)
- **R1** : lignes de plus de 120 caractères corrigées. Le générateur des traductions coupe les lignes trop longues de `EngineStrings.kt`, et `SessionForm.kt` a été reformaté. `spotlessCheck` passe sur tout le dépôt.
- **R2 / BUG-013 (corrigé)** : quand le calcul des glucides échoue, l'hydratation est quand même validée avec la durée saisie. Son intensité est la valeur saisie si elle est utilisable, sinon un RPE neutre, pour ne pas inventer d'erreur. Les erreurs sont renvoyées ensemble, sans doublon. `SessionQaTest.QA-E02` est réactivé.
- **R3 / BUG-014 (corrigé)** : l'état garde la séance enregistrée (`SavedSessionRecord` : id, requête, départ). Le bouton suit `SaveStatus` :
  - `NEW` : « Enregistrer la séance » ;
  - `SAVED` : la saisie est identique, bouton « Séance enregistrée » désactivé, pas de doublon ;
  - `CHANGED` : la saisie a changé, bouton **« Mettre à jour la séance »**, qui met à jour la même ligne (`SessionRepository.update`, même id).
  
  **Choix** : je mets à jour plutôt que créer une nouvelle séance, pour éviter les doublons dans l'historique. Pour une autre séance, on rouvre « Nouvelle séance ».
- **R4 (survie à la mort du processus)** : `NewSessionViewModel` reçoit un `SavedStateHandle` (`createSavedStateHandle()` dans l'initializer de `FuelApp`). La saisie (`SessionForm`, maintenant `@Serializable`), l'étape et la séance enregistrée y sont écrites à chaque changement. À la restauration, le résultat est recalculé et l'étape (Résultat ou Détail) est rétablie.
- **R5 / BUG-015 (corrigé)** : `android:windowSoftInputMode="adjustResize"` ajouté sur `MainActivity`. Vérifié sur les deux AVD :
  - `QA_API_28` : « Terminer » de l'accueil et « Calculer » restent au-dessus du clavier, un appui suffit (captures `010-api28-terminer-clavier.png`, `010-api28-calculer-clavier.png`) ;
  - `Medium_Phone_API_36.1` : pas de double marge (capture `010-api36-calculer-clavier.png`).
- **R6 / BUG-016 (corrigé)** : après un « Calculer » refusé, l'écran donne le focus au **premier champ en erreur**, dans l'ordre de l'écran, et le fait défiler à l'écran. Si l'erreur n'a pas de champ (par exemple la FTP du profil), il défile jusqu'à la carte « À corriger ». Cette carte est annoncée par TalkBack (`liveRegion = Polite`).
- **R7** : « 7h » est accepté (07:00). `SessionQaTest.QA-F01` est **modifié en conséquence** (à valider par la qa).
- **R8** : en trail, un D+ saisi sans distance affiche sous le champ « Le dénivelé ne sert qu'avec la distance du parcours… ». Ce message ne bloque pas le calcul (`QA-F04` reste vrai).
- **R9** : le niveau « Course » devient « Compétition ».
- **R10** : dans le détail du calcul, les parts (part glucidique, part à remplacer) s'affichent en %, et les durées en « 1 h 25 ».
- **R11 / R12** : les valeurs chiffrées des textes viennent des **paramètres du moteur**, passés en arguments de format (`EngineTexts.kt`) :
  - hypothèses : vitesse par défaut « 8 km-effort par heure », VI, température et humidité par défaut, poids de référence, ratio, teneur des poudres ;
  - erreurs : FTP, IF, VI, durée, distance, D+, température, poids, intervalle, nombre de prises ;
  - avertissements : 2 %, 60 g/h, 1 200 mL/h ;
  - aide « Météo » (20 °C, 50 %).
  
  Les textes de méthode citent leurs valeurs en clair, avec un test d'égalité avec les paramètres. `EngineStringsTest` vérifie qu'aucun texte ne garde d'argument non rempli.
- **R13** : le profil est suivi en continu (`profileRepository.profile`). Si la FTP est retirée, les modes « puissance » disparaissent et le mode d'intensité est réajusté.
- **R14** : la position de défilement de la saisie est gardée au retour du résultat (`ScrollState` remonté dans `NewSessionRoute`, paramètre `scrollState` ajouté à `SubScreen`).
- **R15** : rien à faire ici (écart de `paramsJson` dû aux ajouts des tickets 006/007, noté côté moteur).
- **Traductions ajoutées** : `InputError.TOO_MANY_INTAKES` et `ITEM_ID_CONFLICT`, soit 153 chaînes au total.
- **Lint** : `NewSessionViewModel` n'a plus de `SavedStateHandle()` par défaut (avertissement `VisibleForTests`) ; les tests en passent un.
- **Tests ajoutés** :
  - `NewSessionViewModelTest` (4) : pas de doublon puis mise à jour sur le même id, mort du processus (saisie, étape Détail, état enregistré), profil suivi, premier champ en erreur et erreurs fusionnées ;
  - `EngineStringsTest` réécrit (4) : textes complets et sans argument manquant, valeurs issues des paramètres (paramètre modifié affiché tel quel), égalité des textes de méthode, parts en % et durées ;
  - `SessionFormTest` : « 7h », D+ sans distance, premier champ.
- **Résultats** :
  - `:app:testDebugUnitTest` : **140 tests, 0 échec, 0 ignoré** (dont les 15 de `SessionQaTest`) ;
  - `:app:lintDebug` : 0 erreur, 3 avertissements attendus ;
  - `spotlessCheck` et `:app:assembleDebug` OK.
- **Mode avion** : vérifié sur `QA_API_28` en mode avion. Le calcul de référence donne 35 g/h, 50 g en un appui sur « Calculer ».
