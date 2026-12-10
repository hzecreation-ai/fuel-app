# Ticket 110 — Porte d'entrée unique « séance → cibles » dans le moteur (`SessionEngine`)

- **Statut** : **revue + QA vertes** (08/12/2026), en attente de PR — précédent : en revue (développeur, 08/12/2026), à faire — découpage de l'ADR 013 validé par le porteur (08/12/2026)
- **Taille** : M
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 109 (corpus figé fusionné)

## Besoin
[ADR 013](../decisions/013-regles-par-sport-et-calcul-de-seance.md) § 2 : déplacer l'aiguillage du calcul de séance de `app/.../domain/SessionCalculator.kt` vers `:engine`, dans une fonction pure `SessionEngine(parameters).calculate(SessionInput): EngineResult<SessionResult>`, **sans changer aucun résultat**. `SessionCalculator` devient un adaptateur sans règle. Les règles par sport arrivent au 111 ; ici, aucune règle nouvelle.

## Critères d'acceptation
- [x] CA1 : `:engine` contient un package `session` avec `SessionEngine`, `SessionInput` et `SessionResult` (types du moteur seulement, aucune dépendance à `:data` ni à Android). `SessionInput` décrit **un seul segment d'un seul sport** : sport ; durée (facultative si parcours) ; intensité (`Power` : IF ou Pmoy + VI, FTP, travail prévu ; `Perceived` : RPE ou niveau) ; parcours ; conditions de l'air (température, humidité, pic) ; athlète (profil de sudation, salinité, poids, intestin entraîné).
- [x] CA2 : `SessionEngine.calculate` reprend **tel quel** ce que fait `SessionCalculator` aujourd'hui : choix puissance / ressenti (`Sport.supportsPower` + mode puissance), parcours seulement si `supportsCourseEstimate`, durée estimée du trail, intensité de l'hydratation (étape `INTENSITY_FACTOR` en puissance, RPE, niveau), fusion **ordonnée et sans doublon** des erreurs glucides + eau/sodium (BUG-013), intensité neutre de `fallbackIntensity`, `DURATION_MISSING` quand aucune durée n'est connue.
- [x] CA3 : `SessionResult` porte la durée retenue, la partie glucides (valeurs, étapes, avertissements, hypothèses, récupération), le résultat eau/sodium, `engineVersion` et `parameters`. Les champs `rules` et « prises pendant » sont ajoutés par le 111 (pas ici).
- [x] CA4 : `SessionResult.compositionTargets(): CompositionTargets` (durée en heures, cible glucides, eau/sodium, plafond de séance = étape `SOFT_CAP`) ; `SessionTargets.of` l'utilise pour la construction « recalculée » ; ses branches `SAVED` / `SAVED_CARBS_ONLY`, ses tolérances (0,5 g/h, 1 mL/h, 1 mg/h) et la condition de version du plafond (BUG-172, `SESSION_SOFT_CAP_MIN_ENGINE_VERSION`) restent dans l'appli, inchangées.
- [x] CA5 : `SessionCalculator` devient un **adaptateur sans règle** : `SessionRequest` → `SessionInput`, appel de `SessionEngine`, `SessionResult` → `SessionCalculation` / `SessionOutcome`. Sa signature publique, celle de `SessionRequest` (`formatVersion = 1`), de `SessionCalculation` et de `SessionOutcome` ne changent pas ; `NewSessionViewModel`, `SessionPrecalculator`, `SessionReplanner`, `SessionTargets` et les ~50 tests qui appellent `SessionCalculator` compilent **sans modification**. Plus aucun `if` / `when` de choix de méthode ou d'intensité dans l'adaptateur (seule la conversion `IntensityMode` de `:data` → intensité du moteur, un `when` exhaustif de pure correspondance).
- [x] CA6 : `feature/settings/MethodFacts.kt` calcule l'exemple vélo de la page « méthode » (CAL-1 CA2 : 210 W, 1 h 25, IF 0,70) par `SessionEngine` au lieu de `CyclingCarbCalculator` ; valeurs affichées identiques (`MethodAboutQaTest` et les tests de la page restent verts sans changer leurs valeurs attendues).
- [x] CA7 : **garde-fou de source** (modèle `SportCatalogGuardTest`, code sans commentaires ni chaînes) : hors de `engine/src/main`, aucun appel ni import de `CyclingCarbCalculator`, `PerceivedEffortCarbCalculator` ou `HydrationCalculator` dans le **code livré** (`*/src/main`). Exemples fautif et valide dans le test ; liste d'exceptions vide.
- [x] CA8 : tests de `SessionEngine` dans `:engine` (millisecondes) : chaque branche de l'aiguillage (puissance IF, Pmoy + VI, ressenti RPE, niveau, trail avec et sans parcours, course en mode IF ⇒ ressenti, erreurs cumulées, intensité neutre, durée manquante). Seuil JaCoCo de `:engine` inchangé (90 % des instructions) et `SessionEngine` à 100 % des branches.
- [x] CA9 : **non-régression** — le test du corpus figé du 109 est **vert sans aucune modification** du dossier `golden/engine-v7/` ni de sa constante d'empreinte. Le diff de la PR ne touche aucun fichier de ce dossier.
- [x] CA10 : **aucun changement visible pour l'utilisateur** : aucun fichier de `app/src/main/res` modifié ; `ENGINE_VERSION` reste 7 ; `SessionRequest.FORMAT_VERSION` reste 1 ; schémas Room et format d'export inchangés ; aucune valeur attendue des tests existants modifiée (seuls des tests qui instancient directement les calculateurs supprimés de l'appli, s'il en existe, peuvent être déplacés vers `:engine`).
- [x] CA11 (build release minifié R8 : à constater en CI) : `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; build release minifié (R8) vert en CI.

## Contre-épreuves attendues
1. Dans `SessionEngine`, inverser l'ordre de fusion des erreurs (eau/sodium avant glucides) ⇒ corpus 109 **rouge** (famille `invalid`) et test unitaire de fusion rouge.
2. Dans `SessionEngine`, calculer l'intensité de l'hydratation en `POWER_VI` avec l'IF saisi ⇒ corpus rouge (`grid-cycling-power`).
3. Réintroduire un `import app.fuel.engine.hydration.HydrationCalculator` dans `SessionCalculator.kt` ⇒ garde-fou CA7 rouge.
4. `compositionTargets()` sans plafond de séance ⇒ corpus rouge (`targets`).
Consigner chaque message d'échec dans la fiche, puis retirer la mutation.

## Fichiers concernés
- Nouveaux : `engine/src/main/kotlin/app/fuel/engine/session/SessionEngine.kt`, `SessionInput.kt`, `SessionResult.kt` ; tests `engine/src/test/kotlin/app/fuel/engine/session/` ; garde-fou `app/src/test/kotlin/app/fuel/EngineEntryGuardTest.kt` (nom indicatif).
- Modifiés : `app/.../domain/SessionCalculator.kt` (adaptateur), `app/.../feature/fueling/SessionTargets.kt`, `app/.../feature/settings/MethodFacts.kt`.
- Documentation : `docs/architecture.md` § 4 (package `session` de `:engine`) et § 6 (porte d'entrée), ligne d'historique.

## Hors périmètre
- `SportRules`, `rulesFor`, `scheduleFor`, retrait de `canFuelDuringEffort` (111) ; branchement de l'échéancier (112).
- Les entrées de la natation (température de l'eau, combinaison, ravitaillement) : ajoutées par 084.
- Toute exposition de la salinité : `SessionInput.athlete.sweatSaltiness` existe mais l'adaptateur passe toujours `null` (fiche 113 différée).
- Le calcul multisport (085, future ADR 014).

## Réalisation (développeur, 08/12/2026)
Branche locale `refactor/110-porte-entree-moteur` (depuis `develop` `5513a60`). Aucun chiffre modifié : corpus figé du 109 **vert sans toucher** au dossier `golden/engine-v7/` ni à son empreinte ; `ENGINE_VERSION` 7, `SessionRequest.FORMAT_VERSION` 1, Room, export et `res` inchangés.

### Fichiers
- Nouveaux (`:engine`, package `app.fuel.engine.session`) :
  - `SessionInput.kt` : `SessionInput` (sport, intensité, durée facultative, `SessionCourse`, `AirConditions`, `Athlete` avec `sweatSaltiness` toujours `null` depuis l'appli) ; `SessionIntensity.Power.ByIntensityFactor` / `ByAveragePower` (FTP, VI, travail prévu) et `SessionIntensity.Perceived.Rpe` / `Level` ;
  - `SessionResult.kt` : `SessionCarbs` (valeurs, étapes, avertissements, hypothèses, récupération), `SessionResult` (durée retenue, glucides, eau/sodium, `engineVersion`, `parameters`), `SessionResult.compositionTargets()` ;
  - `SessionEngine.kt` : l'aiguillage de l'ancien `SessionCalculator`, repris ligne à ligne (méthode, parcours si `supportsCourseEstimate`, durée retenue, intensité de l'hydratation, fusion ordonnée sans doublon BUG-013, intensité neutre RPE 5, `DURATION_MISSING`).
- Tests : `engine/src/test/kotlin/app/fuel/engine/session/SessionEngineTest.kt` (23 tests, comparés aux calculateurs appelés directement) ; `app/src/test/kotlin/app/fuel/EngineEntryGuardTest.kt` (garde-fou CA7, exemples fautif et valide, aucune exception).
- Modifiés :
  - `app/.../domain/SessionCalculator.kt` : adaptateur sans règle ; `SessionRequest.toInput()` (un `when` exhaustif `IntensityMode` → intensité du moteur, le reste en correspondance de champs) ; `SessionCalculation.toResult()` ; `CarbPart` devient un alias de `SessionCarbs` (mêmes champs, même `step()`). Signatures publiques de `SessionCalculator`, `SessionRequest`, `SessionCalculation`, `SessionOutcome` inchangées.
  - `app/.../feature/fueling/SessionTargets.kt` : branche « recalculée » construite par `compositionTargets()` ; branches `SAVED` / `SAVED_CARBS_ONLY`, tolérances et condition de version du plafond (BUG-172) inchangées, dans l'appli.
  - `app/.../feature/settings/MethodFacts.kt` : exemple vélo (210 W, 1 h 25, IF 0,70) par `SessionEngine`.
  - `docs/architecture.md` : § 4 (package `session/`, adaptateur), § 6.0 (porte d'entrée), historique 0.17.

### Écarts et choix
- **Fidélité v7 au-delà des combinaisons « propres »** : l'ancien code lisait le RPE en mode puissance sur un sport sans puissance (course en mode IF ⇒ ressenti avec `request.rpe`, cas `grid-running` du corpus avec RPE 7) et l'IF saisi pour l'hydratation en mode Pmoy + VI hors vélo. Pour rester identique, `SessionIntensity.Power` porte un `rpe` facultatif et `ByAveragePower` un `intensityFactor` facultatif, documentés comme comportement v7. L'appli ne produit pas ces combinaisons (`SessionForm.toRequest` vide les champs des autres modes).
- `SessionEngine.withCarbs` (`internal`) isole la suite du calcul après les glucides : seul moyen de tester la branche défensive `DURATION_MISSING` (les calculateurs refusent déjà une séance sans durée ni parcours) et d'atteindre 100 % des branches.
- `SessionRequest.usesPower` reste dans l'appli (propriété publique utilisée par l'affichage : `EngineTexts`, `ResultScreens`, `SessionSnapshot`) : elle répète la règle « méthode puissance » du moteur. Voir le point d'attention pour le 111.
- Aucun test existant modifié : tous compilent et passent sans changement (CA5, CA10). `MethodAboutQaTest` appelle `HydrationCalculator` dans ses tests : hors du code livré, autorisé par CA7.

### Couverture
`SessionEngine` : 100 % des instructions et des branches (98/98) ; seuil JaCoCo de `:engine` (90 % des instructions) respecté (`:engine:check` vert).

### Contre-épreuves (mutations temporaires, retirées ; fichiers comparés octet pour octet à leur copie après chaque passe)
| # | Mutation | Résultat |
|---|---|---|
| 1 | `SessionEngine` : erreurs eau/sodium avant glucides | corpus **rouge** : « cas en écart par famille {reference=1, invalid=9} : 23 écart(s) ; reference-0015 : expected.errors[0] : attendu "INTENSITY_FACTOR_OUT_OF_RANGE", obtenu "TEMPERATURE_OUT_OF_RANGE" » (et le test parcours hors trail, même écart) ; `SessionEngineTest` rouge (2) : « expected: <[INTENSITY_FACTOR_OUT_OF_RANGE, TEMPERATURE_OUT_OF_RANGE, HUMIDITY_OUT_OF_RANGE]> but was: <[TEMPERATURE_OUT_OF_RANGE, HUMIDITY_OUT_OF_RANGE, INTENSITY_FACTOR_OUT_OF_RANGE]> » |
| 2 | Hydratation en Pmoy + VI avec l'IF saisi (au lieu de l'étape `INTENSITY_FACTOR`) | corpus **rouge** : « {grid-cycling-power=144, grid-running=1, params-v1…v7=1 chacun, random=90} : 2198 écart(s) ; grid-cycling-power-0097 : expected.outcome : attendu "SUCCESS", obtenu "INVALID" » ; `SessionEngineTest` rouge : « attendu un succès, obtenu Invalid(errors=[INTENSITY_FACTOR_OUT_OF_RANGE]) » |
| 3 | `import app.fuel.engine.hydration.HydrationCalculator` ajouté à `SessionCalculator.kt` | garde-fou **rouge** : « Calculateur du moteur appelé hors de `:engine` (ticket 110, ADR 013) : passer par `SessionEngine` (dans l'appli, `SessionCalculator`) expected:<[]> but was:<[app/SessionCalculator.kt:13 : HydrationCalculator]> » |
| 4 | `compositionTargets()` sans plafond de séance | corpus **rouge** : « {grid-cycling-power=432, … params-v7=33, random=976} : 2546 écart(s) ; grid-cycling-power-0001 : expected.targets.sessionCarbsSoftCapGramsPerHour : attendu 60.0, obtenu null » ; `SessionEngineTest` rouge : « expected: <73.33333333333333> but was: <null> » |

### Comment tester
```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :engine:check                                    # SessionEngineTest + couverture
./gradlew :app:testDebugUnitTest --tests "app.fuel.domain.golden.*" --tests "app.fuel.EngineEntryGuardTest"
./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug
```
Vérification complète : **verte** (app 2 282 tests dont 166 ignorés, data 190 (1 ignoré), engine 517, network 143 ; 0 échec ; `:engine:check` vert).

### Points d'attention pour le 111
- Les règles par sport s'ajoutent dans `SessionEngine.calculate` (après `withCarbs`) ; `SessionResult` recevra `rules` et la décision « prises pendant ».
- `SessionRequest.usesPower` (appli) répète le choix de méthode du moteur pour l'affichage ; si une règle de sport change ce choix, exposer la méthode retenue dans `SessionResult` plutôt que de dupliquer la règle.
- `GoldenSnapshot` doit passer à `scheduleFor(sport)` (§ 117.4) pour que les contre-épreuves du 111 rougissent.

## Revue + QA (08/12/2026)
**Verdict : vert, aucun bloquant.** Détail : [`docs/tests.md` § 119](../tests.md).
- **Fidélité** : `SessionEngine` reproduit ligne à ligne l'ancien `SessionCalculator` (méthode, parcours, durée, intensité de l'hydratation, `fallbackIntensity`, fusion ordonnée sans doublon, `DURATION_MISSING`, version et paramètres). Les écarts à la fiche sont justifiés : `Power.rpe` et `ByAveragePower.intensityFactor` reproduisent bien la v7 (la course en mode IF avec RPE est dans le corpus ; la course en Pmoy + VI n'y est pas : test de QA ajouté), `withCarbs` `internal` sans risque, `CarbPart` alias utilisé seulement par `SessionCalculation`.
- **Appelants** : `NewSessionViewModel`, `SessionPrecalculator`, `SessionReplanner` non modifiés ; `SessionTargets` : même construction, branches `SAVED` / tolérances / BUG-172 inchangées ; page « méthode » : chiffres **exactement** égaux au calcul direct (test de QA, les tests existants tolèrent ± 2 g/h).
- **Contre-épreuves** : CE1 et CE4 de la fiche rejouées (rouges, mêmes messages) ; QA : avertissement chaleur perdu et hypothèses perdues ⇒ corpus et `SessionEngineTest` rouges ; salinité perdue ⇒ `SessionEngineTest` rouge seulement (attendu) ; deux champs de l'adaptateur (`rpe` et IF en Pmoy + VI) perdus ⇒ corpus **vert** ⇒ `SessionCalculatorAdapterQaTest` ajouté (rouge sous ces mutations).
- **Garde-fou** : import avec alias (`:data`) et nom qualifié sans import (`:network`) attrapés ; `typealias` public déclaré dans `:engine` et `Class.forName` **passent** (note dans la fiche 111, à trancher par l'architecte : calculateurs `internal` ou garde-fou étendu).
- **Mesures** : `SessionEngine` 100 % instructions et branches (98/98), `:engine` 98,6 % ; `PackageDependencyGuardTest`, `SportCatalogGuardTest` verts ; R8 : `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts en local (CA11 constaté) ; suite complète verte (app 2 286 dont 166 ignorés, data 190 (1), engine 517, network 143).
- **Tests ajoutés (QA)** : `app/src/test/kotlin/app/fuel/domain/SessionCalculatorAdapterQaTest.kt`, `app/src/test/kotlin/app/fuel/feature/settings/MethodFactsEngineEntryQaTest.kt`.
- **Pour le 111** : méthode retenue à faire porter par le moteur (fonction publique + champ de `SessionResult`, `usesPower` en délégué) ; noté dans la fiche 111.
