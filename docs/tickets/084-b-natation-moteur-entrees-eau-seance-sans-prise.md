# Ticket 084-b — Natation, moteur 1 : entrées d'eau, sudation dans l'eau, séance sans prise cohérente

- **Statut** : à faire
- **Taille** : M
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 112 (fusionné) ; réponses du PO aux questions 6 et 12 de la fiche 084 (facteurs et bornes de la table)
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — décision sur la note technique (a) et (b), décisions D1 à D3

## Objectif
Préparer le moteur à la natation **sans ajouter de sport** et **sans changer aucun chiffre** du vélo, de la course et du trail (`ENGINE_VERSION` reste 7, corpus `golden/engine-v7/` vert et intact). Comme au ticket 111, les nouvelles branches sont testées avec des règles non communes construites **dans les tests**.

## Critères d'acceptation
- [ ] CA1 — **Relecture tolérante** (note technique (a)) : sérialiseur dédié du champ `EngineParameters.sportRules` (`:engine`) : JSON écrit **identique octet pour octet** à celui d'aujourd'hui (test sur `DEFAULT` et sur un bloc non commun) ; à la lecture, une **clé** qui n'est pas un sport connu est ignorée (test avec une clé `SKIING` fictive à côté de `CYCLING`, recalcul identique) ; une **valeur** inconnue dans l'entrée d'un sport connu reste une erreur (test, et `SessionTargets.of` retombe sur les cibles enregistrées sans plantage). Le test du 111 qui documentait la limite (`EngineParametersSerializationTest`) est remplacé par ces tests ; ordre des entrées conservé. Release R8 verte (sérialiseur présent).
- [ ] CA2 — **Séance sans prise pendant cohérente** (note technique (b)) dans `SessionEngine.withoutIntakes` : avertissements des glucides retirés (tous décrivent la cible) ; avertissements de l'eau et du sodium classés par un `when` **exhaustif** sur `WarningCode` (« cible pendant » retiré / « estimation de la perte » gardé), `EXPECTED_LOSS_ABOVE_TARGET` recalculé sur la perte sans eau bue ; étapes classées de même par un `when` exhaustif sur `StepId` (cibles, plafonds, planchers, eau nécessaire, sodium retirés ; durée, estimation de la perte sudorale et perte de poids attendue gardées) ; `rawTargetGramsPerHour = 0`, `capped = false` ; `compositionTargets()` : cibles à 0 et plafond de séance `null`. Tests pour `None(SPORT)`, `None(DURATION)`, `None(NO_FEED_SUPPORT)` avec des règles de test.
- [ ] CA3 — **Entrées d'eau** (D2) : `enum class WaterVenue { POOL, OPEN_WATER }` (racine de `:engine`) ; `SessionInput.water: WaterConditions?` (`venue`, `temperatureCelsius: Double?`, `wetsuit: Boolean = false`) et `SessionInput.feedSupport: Boolean = false`, valeurs par défaut = comportement actuel. Erreur d'entrée nouvelle (nom indicatif) : température de l'eau hors des bornes des paramètres ; son texte (tutoyé) est ajouté dans `EngineTexts` (le `when` exhaustif l'exige). Fusion des erreurs dans l'ordre et sans doublon (BUG-013) conservée. Les contrôles liés au catalogue (variante absente de `Sport.waterVenues`, ravitaillement déclaré en piscine, conditions d'eau pour un sport à terre) arrivent au 084-c avec `Sport.SWIMMING`, seul moyen de les tester avec un vrai sport.
- [ ] CA4 — **Ravitaillement déclaré** : `WITH_FEED_SUPPORT` + `feedSupport = true` ⇒ décision selon `minDurationForIntakesMinutes` (`Allowed` ou `None(DURATION)`) ; `feedSupport = false` ⇒ `None(NO_FEED_SUPPORT)` (la politique du sport prime toujours sur la durée). Tests des combinaisons avec des règles de test (sport actuel + `SportRules` non communes construites dans le test, comme au 111).
- [ ] CA5 — **Sudation dans l'eau** (D3, CA11 et CA12 du 084) : table par paliers dans le bloc `hydration` (`HydrationParameters`), valeurs de la fiche 084 (« Table de sudation dans l'eau retenue ») avec les bornes tranchées par le PO (Q12) ; défaut sans température saisie = ligne 18–24 °C, sans combinaison, avec une hypothèse signalée (code d'hypothèse nouveau) ; combinaison en eau ≥ 22 °C ⇒ ligne 0,5 L/h. Lue **seulement** si `sweatSource = WATER` : jamais la température ni l'humidité de l'air, pas d'avertissement chaleur de l'air ; profil, intensité et poids selon la réponse du PO (Q6). Étapes nouvelles (température de l'eau, combinaison, perte sudorale d'après l'eau) avec leurs libellés dans l'appli. Le refus de `SweatSource.WATER` dans `SportRules.init` est retiré. Le reste de la chaîne eau / sodium est inchangé.
- [ ] CA6 — **Sans changement pour les sports actuels** : `ENGINE_VERSION` reste 7 (précédent du 111 : bloc ajouté, aucun résultat changé) ; corpus `golden/engine-v7/` **vert sans modification** (fichier, empreinte, test) ; jeux `parameters-v1.json` à `v7.json` relus et recalculés à l'identique (le bloc `hydration` d'avant se relit avec la table par défaut, jamais lue pour un sport `AIR`).
- [ ] CA7 — Tests : 100 % des branches nouvelles de `SessionEngine`, `SportRules` et du calcul de sudation dans l'eau ; cas limites de la table (bornes, combinaison, eau < 18 °C, eau > 28 °C), par `SessionEngine` avec des règles de test `sweatSource = WATER` et `SessionInput.water` renseigné ; seuil JaCoCo de `:engine` (90 %) tenu.
- [ ] CA8 — `engine/SOURCES.md` : table de sudation dans l'eau avec son statut [CHOIX PROJET] et les mesures publiées de la section « Sources vérifiées » du 084 (CA18 du 084, partie table).
- [ ] CA9 — Garde-fous existants verts (`SportCatalogGuardTest`, `SportRulesGuardTest`, `EngineEntryGuardTest`, `ScheduleParametersGuardTest`) ; aucun écran ni texte visible changé hors des textes d'erreur nouveaux (inatteignables depuis l'appli à ce stade) ; Room et export inchangés.
- [ ] CA10 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` vert ; release minifiée verte en CI.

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
