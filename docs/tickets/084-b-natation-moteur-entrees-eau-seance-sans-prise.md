# Ticket 084-b — Natation, moteur 1 : entrées d'eau, sudation dans l'eau, séance sans prise cohérente

- **Statut** : en revue
- **Taille** : M
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 112 (fusionné) ; réponses du PO aux questions 6 et 12 de la fiche 084 (facteurs et bornes de la table) — **répondues le 08/12/2026** (reportées au CA5)
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — décision sur la note technique (a) et (b), décisions D1 à D3

## Objectif
Préparer le moteur à la natation **sans ajouter de sport** et **sans changer aucun chiffre** du vélo, de la course et du trail (`ENGINE_VERSION` reste 7, corpus `golden/engine-v7/` vert et intact). Comme au ticket 111, les nouvelles branches sont testées avec des règles non communes construites **dans les tests**.

## Critères d'acceptation
- [x] CA1 — **Relecture tolérante** (note technique (a)) : sérialiseur dédié du champ `EngineParameters.sportRules` (`:engine`) : JSON écrit **identique octet pour octet** à celui d'aujourd'hui (test sur `DEFAULT` et sur un bloc non commun) ; à la lecture, une **clé** qui n'est pas un sport connu est ignorée (test avec une clé `SKIING` fictive à côté de `CYCLING`, recalcul identique) ; une **valeur** inconnue dans l'entrée d'un sport connu reste une erreur (test, et `SessionTargets.of` retombe sur les cibles enregistrées sans plantage). Le test du 111 qui documentait la limite (`EngineParametersSerializationTest`) est remplacé par ces tests ; ordre des entrées conservé. Release R8 verte (sérialiseur présent).
- [x] CA2 — **Séance sans prise pendant cohérente** (note technique (b)) dans `SessionEngine.withoutIntakes` : avertissements des glucides retirés (tous décrivent la cible) ; avertissements de l'eau et du sodium classés par un `when` **exhaustif** sur `WarningCode` (« cible pendant » retiré / « estimation de la perte » gardé), `EXPECTED_LOSS_ABOVE_TARGET` recalculé sur la perte sans eau bue ; étapes classées de même par un `when` exhaustif sur `StepId` (cibles, plafonds, planchers, eau nécessaire, sodium retirés ; durée, estimation de la perte sudorale et perte de poids attendue gardées) ; `rawTargetGramsPerHour = 0`, `capped = false` ; `compositionTargets()` : cibles à 0 et plafond de séance `null`. Tests pour `None(SPORT)`, `None(DURATION)`, `None(NO_FEED_SUPPORT)` avec des règles de test.
- [x] CA3 — **Entrées d'eau** (D2) : `enum class WaterVenue { POOL, OPEN_WATER }` (racine de `:engine`) ; `SessionInput.water: WaterConditions?` (`venue`, `temperatureCelsius: Double?`, `wetsuit: Boolean = false`) et `SessionInput.feedSupport: Boolean = false`, valeurs par défaut = comportement actuel. Erreur d'entrée nouvelle (nom indicatif) : température de l'eau hors des bornes des paramètres ; son texte (tutoyé) est ajouté dans `EngineTexts` (le `when` exhaustif l'exige). Fusion des erreurs dans l'ordre et sans doublon (BUG-013) conservée. Les contrôles liés au catalogue (variante absente de `Sport.waterVenues`, ravitaillement déclaré en piscine, conditions d'eau pour un sport à terre) arrivent au 084-c avec `Sport.SWIMMING`, seul moyen de les tester avec un vrai sport.
- [x] CA4 — **Ravitaillement déclaré** : `WITH_FEED_SUPPORT` + `feedSupport = true` ⇒ décision selon `minDurationForIntakesMinutes` (`Allowed` ou `None(DURATION)` ; décision PO 08/12, Q3 : prises seulement si la durée est **strictement supérieure** au seuil — à 90 min pile, `None(DURATION)` ; sans effet sur les règles communes, seuil 0) ; `feedSupport = false` ⇒ `None(NO_FEED_SUPPORT)` (la politique du sport prime toujours sur la durée). Tests des combinaisons avec des règles de test (sport actuel + `SportRules` non communes construites dans le test, comme au 111).
- [x] CA5 — **Sudation dans l'eau** (D3, CA11 et CA12 du 084) : table par paliers dans le bloc `hydration` (`HydrationParameters`), valeurs de la fiche 084 (« Table de sudation dans l'eau retenue ») avec les bornes tranchées par le PO (Q12, décision PO 08/12) : **< 18 °C → 0,2 L/h ; 18 à 24 °C inclus → 0,3 ; > 24 à 28 °C inclus → 0,5 ; > 28 °C → 0,8** ; défaut sans température saisie = ligne 18–24 °C, sans combinaison, avec une hypothèse signalée (code d'hypothèse nouveau) ; **combinaison et eau ≥ 22 °C ⇒ la plus haute valeur entre la ligne et 0,5 L/h** (0,5 de 22 à 28 °C, 0,8 au-delà) ; combinaison sous 22 °C ⇒ ligne inchangée ; **combinaison sans température ⇒ 0,3 L/h** (hypothèse signalée). Températures acceptées **0 à 40 °C** (bornes dans les paramètres). Tests aux bornes 17,9 / 18 / 24 / 24,1 / 28 / 28,1 °C et combinaison à 21,9 / 22 °C. Lue **seulement** si `sweatSource = WATER` : jamais la température ni l'humidité de l'air, pas d'avertissement chaleur de l'air ; **ni profil de sudation, ni intensité, ni poids** (décision PO 08/12, Q6 ; le profil de salinité reste utilisé pour le sodium). Étapes nouvelles (température de l'eau, combinaison, perte sudorale d'après l'eau) avec leurs libellés dans l'appli. Le refus de `SweatSource.WATER` dans `SportRules.init` est retiré. Le reste de la chaîne eau / sodium est inchangé.
- [x] CA6 — **Sans changement pour les sports actuels** : `ENGINE_VERSION` reste 7 (précédent du 111 : bloc ajouté, aucun résultat changé) ; corpus `golden/engine-v7/` **vert sans modification** (fichier, empreinte, test) ; jeux `parameters-v1.json` à `v7.json` relus et recalculés à l'identique (le bloc `hydration` d'avant se relit avec la table par défaut, jamais lue pour un sport `AIR`).
- [x] CA7 — Tests : 100 % des branches nouvelles de `SessionEngine`, `SportRules` et du calcul de sudation dans l'eau ; cas limites de la table (bornes, combinaison, eau < 18 °C, eau > 28 °C), par `SessionEngine` avec des règles de test `sweatSource = WATER` et `SessionInput.water` renseigné ; seuil JaCoCo de `:engine` (90 %) tenu.
- [x] CA8 — `engine/SOURCES.md` : table de sudation dans l'eau avec son statut [CHOIX PROJET] et les mesures publiées de la section « Sources vérifiées » du 084 (CA18 du 084, partie table).
- [x] CA9 — Garde-fous existants verts (`SportCatalogGuardTest`, `SportRulesGuardTest`, `EngineEntryGuardTest`, `ScheduleParametersGuardTest`) ; aucun écran ni texte visible changé hors des textes d'erreur nouveaux (inatteignables depuis l'appli à ce stade) ; Room et export inchangés.
- [x] CA10 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` vert ; release minifiée verte en CI.

## Contre-épreuves attendues
1. Sérialiseur qui écrit les clés dans un autre ordre ⇒ test d'égalité du JSON rouge (et corpus v7 rouge s'il compare les paramètres).
2. Ignorer aussi une valeur inconnue dans une entrée connue ⇒ test CA1 rouge.
3. Garder `WATER_FLOOR` dans les étapes d'une séance `None` ⇒ test CA2 rouge.
4. Lire la température de l'air pour une règle `sweatSource = WATER` ⇒ test CA5 rouge.
5. Ignorer `feedSupport` (toujours `None(NO_FEED_SUPPORT)`) ⇒ test CA4 rouge.
Consigner chaque message d'échec, puis retirer la mutation.

## Fichiers concernés
- `:engine` : `EngineParameters.kt` (sérialiseur de `sportRules`), `SportRules.kt` (retrait du refus de `WATER`), `HydrationParameters.kt` (table), `hydration/HydrationCalculator.kt` et `HydrationInput.kt` (source de la sudation), `session/SessionInput.kt`, `session/SessionEngine.kt`, `CalcModel.kt` (codes nouveaux), nouveau type `WaterVenue` ; `engine/SOURCES.md` ; tests `engine/src/test/...`.
- `:app` : `feature/session/EngineTexts.kt` et ressources de chaînes (textes des codes nouveaux) ; `domain/SessionCalculator.kt` inchangé (l'adaptateur passe `water = null`, `feedSupport = false` jusqu'au 084-d).
- Documentation : `docs/architecture.md` § 6.0 et § 6.4 (relecture tolérante, séance sans prise, sudation dans l'eau), ligne d'historique.

## Hors périmètre
`Sport.SWIMMING` et ses règles, `ENGINE_VERSION = 8`, conseils avant / après (084-c) ; stockage (084-d) ; écrans (084-e et suivants).

## Réalisation (developpeur, 08/12/2026)
Branche `feature/084-b-moteur-eau-sans-prise`. `ENGINE_VERSION` reste 7 ; corpus `golden/engine-v7/` non modifié (`git diff 51226d2 -- app/src/test/resources/golden` vide).

### Par critère
- **CA1** : `SportRulesMapSerializer` (interne, `:engine`) posé par `@Serializable(with = …)` sur `EngineParameters.sportRules`. Écriture : même sérialiseur de map que le code généré (clés = nom du sport), ordre conservé. Lecture : clé inconnue sautée (entrée ignorée), clé connue décodée avec `SportRules.serializer()` (une valeur inconnue reste une erreur, validations de `init` rejouées). Le test de limite du 111 est remplacé par 3 tests (JSON octet pour octet comparé à une map générée, sur `DEFAULT` et un bloc non commun ; `SKIING` ignorée en tête, au milieu et en fin, en flux et par l'arbre JSON ; valeur inconnue en erreur). `SportRulesCompatibilityTest` (`:app`) : `SKIING` ⇒ recalcul identique, valeur inconnue ⇒ `SessionTargets.of` retombe sur les cibles enregistrées. R8 : `SportRulesMapSerializer` présent dans `mapping.txt`.
- **CA2** : `withoutIntakes` réécrit. Classement dans `session/NoIntakeScope.kt` par deux `when` exhaustifs sans `else` (`StepId` et `WarningCode`) : durée / estimation de la perte sudorale / perte attendue gardées, cibles pendant retirées (dont `WATER_FLOOR`, `ALLOWED_FLUID_DEFICIT`, sodium). Glucides : `CarbValues(0, 0, 0, false)`, étapes de durée seulement, aucun avertissement. `EXPECTED_LOSS_ABOVE_TARGET` recalculé sur la perte sans eau bue. Tests dans `SessionEngineNoIntakeTest` pour `None(SPORT)`, `None(DURATION)`, `None(NO_FEED_SUPPORT)`, et `compositionTargets()` (cibles 0, plafond `null`).
- **CA3** : `WaterVenue`, `WaterConditions`, `SessionInput.water` / `feedSupport` (défauts = comportement actuel). Erreur `WATER_TEMPERATURE_OUT_OF_RANGE`, ajoutée en dernier dans la fusion (ordre et absence de doublon gardés), texte dans `EngineTexts` / `strings_engine.xml`.
- **CA4** : `WITH_FEED_SUPPORT` + `feedSupport` ⇒ décision par la durée, **strictement** au-delà du seuil (90 min pile ⇒ `None(DURATION)`) ; sans ravitaillement ⇒ `None(NO_FEED_SUPPORT)`. Tests dans `SessionEngineFeedSupportTest` ; le test du 111 à 90 min pile est passé à `None(DURATION)`.
- **CA5** : `WaterSweatParameters` (paliers 200 / 300 / 500 / 800 mL/h, bornes 18 exclu / 24 / 28 inclus, sans température 300 + hypothèse `DEFAULT_WATER_TEMPERATURE`, combinaison dès 22 °C ⇒ au moins 500, bornes 0–40 °C) dans `HydrationParameters.waterSweat`. `HydrationCalculator` : branche eau qui ne lit ni l'air, ni le profil de sudation, ni l'intensité, ni le poids ; étapes `WATER_TEMPERATURE`, `WATER_SWEAT_RATE`, `WETSUIT_SWEAT_FLOOR` avec libellés. Refus de `WATER` retiré de `SportRules.init`. Tests aux bornes 17,9 / 18 / 24 / 24,1 / 28 / 28,1 °C et combinaison à 21,9 / 22 °C (`SessionEngineWaterSweatTest`, `WaterSweatParametersTest`).
- **CA6** : corpus v7 vert ; jeux `parameters-v1` à `v7` relus et recalculés à l'identique (`SportRulesCompatibilityTest`). Seule retouche de `GoldenCorpusTest` : la garde de couverture des codes déclare les 5 codes nouveaux inatteignables (fichier, empreinte et comparaison inchangés) — voir points à trancher.
- **CA7** : JaCoCo `:engine` 98 % d'instructions ; 0 branche manquée sur `SessionEngine`, `SportRules`, `HydrationCalculator`, `WaterSweatParameters`, `WaterSweatBand`, `SportRulesMapSerializer`, `NoIntakeScope`.
- **CA8** : `engine/SOURCES.md`, section « Sudation dans l'eau » ([CHOIX PROJET] et mesures publiées).
- **CA9** : garde-fous verts ; seuls textes ajoutés : 3 libellés d'étapes, 1 hypothèse, 1 erreur (inatteignables depuis l'appli). Room, export, `domain/SessionCalculator.kt` inchangés.
- **CA10** : suites vertes (ci-dessous).

### Contre-épreuves (chaque mutation retirée, `git diff` vide ensuite)
1. Clés écrites en ordre inversé ⇒ `EngineParametersSerializationTest` rouge : « the sport rules block is written byte for byte like the generated map serializer » (AssertionFailedError sur `"sportRules":{"CYCLING":…`) ; « an unknown sport key is ignored… » : `expected: <[CYCLING, RUNNING, TRAIL]> but was: <[TRAIL, RUNNING, CYCLING]>`. Le corpus v7 ne compare pas le JSON des paramètres.
2. Valeur inconnue ignorée (`runCatching`) ⇒ « an unknown value in a known sport entry is still a reading error » : `Success(EngineParameters(...)) ==> expected: <true> but was: <false>` ; « decoding re-applies sport rules validation » rouge aussi.
3. `WATER_FLOOR` gardé ⇒ `SessionEngineNoIntakeTest` rouge (`expected: <[DURATION, TEMPERATURE, …`) et `SessionEngineRulesTest` : `WATER_FLOOR ==> expected: <null> but was: <300.0>`.
4. Air lu pour `WATER` ⇒ « the water sweat loss never reads the air, the sweat profile, the intensity or the weight » : `expected: <500.0> but was: <800.0>`.
5. `feedSupport` ignoré ⇒ « with a declared feed support, intakes only strictly beyond the minimum duration » : `expected: <None(reason=DURATION)> but was: <None(reason=NO_FEED_SUPPORT)>` ; « allowed with a feed support gives the common figures » et « with a zero minimum duration… » rouges aussi.

### Comment tester
`./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` : vert (app 2 311 tests dont 166 ignorés, data 190 dont 1 ignoré, engine 581, network 143, 0 échec). `INTERVALS_CLIENT_ID=fake-xxx ./gradlew :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` : vert. Plan de test : `docs/tests.md` § 124.

### Points à trancher en revue
- `GoldenCorpusTest` retouché (liste des codes inatteignables) alors que CA6 dit « sans modification » : le corpus lui-même est intact.
- Dans l'eau, `conditions` garde les défauts de l'air (20 °C, 50 %) sans hypothèse ; l'écran (084-f) devra lire `conditions.water`.
- Texte de `BODY_MASS_USED` peu juste pour la natation (le poids n'entre pas dans la perte sudorale) : à revoir au 084-c / 084-f.
- Le saut d'une clé inconnue s'appuie sur `ignoreUnknownKeys` de `PersistenceJson`.
- Seuil de durée strict appliqué à toutes les politiques (sans effet sur les règles communes, seuil 0).
- `EngineStrings.kt` modifié en plus d'`EngineTexts.kt` (les `when` exhaustifs des libellés y sont).
- Le commit 8c74eff contenait un test rouge, corrigé par 4d8c20f.
