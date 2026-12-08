# Ticket 111 — Règles par sport dans le moteur (`SportRules`)

- **Statut** : à faire — découpage de l'ADR 013 validé par le porteur (08/12/2026)
- **Taille** : M
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 110 (porte d'entrée `SessionEngine` fusionnée)

## Besoin
[ADR 013](../decisions/013-regles-par-sport-et-calcul-de-seance.md) § 1 et § 2 : donner au moteur des **règles par sport** versionnées et enregistrées avec la séance (`EngineParameters.sportRules`), et les appliquer dans `SessionEngine`. Pour le vélo, la course et le trail, les règles sont les **règles communes** : aucun résultat ne change, `ENGINE_VERSION` **reste 7**. Les règles de la natation (première règle non commune, `ENGINE_VERSION = 8`) arrivent avec le ticket 084.

**Numérotation à venir** : l'ADR « séance multisport à segments » de l'étude des sports (worktree `fuel-v12-sports`, rédigée sous le numéro 012) devra devenir l'**ADR 014** et viser **`ENGINE_VERSION = 9`** (et non 7 → 8 comme son texte le prévoit) ; son calculateur multisport appellera `SessionEngine` par segment. À corriger dans cette ADR avant sa fusion, pas dans ce ticket.

## Critères d'acceptation
- [ ] CA1 : `engine/SportRules.kt` : `@Serializable data class SportRules` avec les champs de l'ADR 013 (`duringEffort` = `ALWAYS | NEVER | WITH_FEED_SUPPORT`, `minDurationForIntakesMinutes`, `carbSoftCapGramsPerHour`, `trainedGutCarbSoftCapGramsPerHour`, `intakeIntervalMinutes`, `noCarbFirstMinutes`, `noCarbLastMinutes`, `continuousHydration`, `sweatSource` = `AIR | WATER`, `maxWaterMlPerHour` ; noms définitifs fixés ici et reportés dans l'ADR). **Chaque valeur par défaut du constructeur = comportement commun v7** ; un commentaire en tête du fichier dit que ces valeurs ne changent jamais (une nouvelle règle passe par `defaultFor` et une nouvelle `ENGINE_VERSION`).
- [ ] CA2 : `SportRules.defaultFor(sport: Sport): SportRules` = `when (sport)` **exhaustif, sans `else`** ; les 3 sports actuels renvoient `SportRules()`. `EngineParameters` gagne `sportRules: Map<Sport, SportRules> = emptyMap()` au constructeur ; `EngineParameters.DEFAULT.sportRules = Sport.entries.associateWith(SportRules::defaultFor)` ; `rulesFor(sport) = sportRules[sport] ?: SportRules()`. Validation des paramètres étendue (valeurs positives, `noCarbFirst + noCarbLast` cohérents, intervalle dans les bornes de `schedule`).
- [ ] CA3 : `scheduleFor(sport): ScheduleParameters` = `schedule` avec les surcharges du sport (intervalle, fenêtres sans prise, piste continue) ; pour les règles communes, renvoie un objet **égal** à `schedule`. (Les appelants sont branchés au 112, pas ici.)
- [ ] CA4 : `SessionEngine` applique les règles : décision « prises pendant » (`ALLOWED`, ou `NONE` avec sa raison : sport, durée, pas de ravitaillement) avec cibles pendant à 0 et perte sudorale gardée en cas de `NONE` ; plafond glucides du sport **en plus** de celui de la méthode (le plus bas des deux ; étape `SOFT_CAP` = plafond retenu) ; plafond d'eau du sport en plus des garde-fous existants ; `sweatSource = AIR` seul accepté — `WATER` est **refusé** (erreur d'entrée ou d'exécution explicite, testée) tant que le 084 n'apporte pas sa table. `SessionResult` porte `rules` et la décision « prises pendant ».
- [ ] CA5 : **tests des règles non communes** : pour chaque champ de `SportRules`, un test avec une valeur commune et un test avec une valeur non commune (paramètres de test construits **dans les tests**), qui montre l'effet attendu. `SportRules` et `SessionEngine` à 100 % des branches de règles ; seuil JaCoCo de `:engine` inchangé (90 %).
- [ ] CA6 : **paramètres anciens** : les jeux `parameters-v1.json` à `parameters-v7.json` du 109 se relisent avec `sportRules` vide, `rulesFor(CYCLING | RUNNING | TRAIL) == SportRules()` et `scheduleFor(…) == schedule` ; réécrits puis relus, ils restent égaux. Un bloc enregistré **avec** `sportRules` (forme v7 de ce ticket) se relit à l'identique.
- [ ] CA7 : `canFuelDuringEffort` est **retirée** du catalogue `Sport` (et de `SportTest`) ; aucune autre caractéristique du catalogue ne change ; `remindersDuringEffort` n'est **pas** ajoutée (elle arrive avec 084, son premier lecteur).
- [ ] CA8 : **garde-fous** : `SportCatalogGuardTest` reste sans exception pour `SportRules.kt` (le `when` exhaustif ne compare pas à une constante) ; nouveau garde-fou : aucune construction `SportRules(` hors de `SportRules.kt` dans le code livré (`*/src/main`), exemples fautif et valide.
- [ ] CA9 : `ENGINE_VERSION` **reste 7** (`EngineVersionTest` inchangé). La valeur sérialisée de `EngineParameters.DEFAULT` gagne le bloc `sportRules` (`encodeDefaults = true`) : vérifier qu'une séance enregistrée **avant** ce ticket se recalcule à l'identique (`SessionTargets.of` ⇒ `RECALCULATED`) et qu'une séance enregistrée **après** se relit par le code d'avant le ticket sans erreur (champ inconnu ignoré par `PersistenceJson` : à vérifier, sinon le signaler).
- [ ] CA10 : **non-régression** — corpus figé du 109 **vert sans modification** du dossier `golden/engine-v7/` ni de son empreinte ; en particulier `schedule` (CA5 du 109) égal à `scheduleFor(sport)` pour chaque cas.
- [ ] CA11 : **aucun changement visible pour l'utilisateur** : aucun fichier de `app/src/main/res` modifié ; aucun écran, texte, horaire ou rappel différent ; `SessionRequest.FORMAT_VERSION` reste 1 ; schémas Room et format d'export inchangés (le contenu de `parametersJson` gagne un bloc, sans migration) ; aucune valeur attendue des tests existants modifiée.
- [ ] CA12 : `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; release minifiée (R8) verte en CI (sérialisation de `SportRules` et de la `Map<Sport, …>` conservée).

## Contre-épreuves attendues
1. `SportRules()` avec `carbSoftCapGramsPerHour = 60.0` par défaut ⇒ corpus 109 **rouge** (cas au-dessus de 60 g/h) ; remettre `null`.
2. `defaultFor(RUNNING)` renvoie une règle non commune (ex. `intakeIntervalMinutes = 30`) ⇒ corpus rouge sur `schedule` des cas course et test CA3 rouge.
3. `rulesFor` sans repli sur `SportRules()` (erreur si absent) ⇒ test CA6 rouge sur `parameters-v1.json`.
4. Écrire `SportRules(duringEffort = NEVER)` dans un fichier de `app/src/main` ⇒ garde-fou CA8 rouge.
5. Ajouter un sport factice au `when` sans branche ⇒ le compilateur refuse (constat consigné, pas de test).
Consigner chaque message d'échec, puis retirer la mutation.

## Fichiers concernés
- Nouveaux : `engine/src/main/kotlin/app/fuel/engine/SportRules.kt` ; tests `engine/src/test/kotlin/app/fuel/engine/SportRulesTest.kt`, compléments de `session/SessionEngineTest`, de `EngineParametersSerializationTest` ; garde-fou `app/src/test/kotlin/app/fuel/SportRulesGuardTest.kt` (nom indicatif).
- Modifiés : `engine/.../EngineParameters.kt`, `engine/.../Sport.kt` (retrait de `canFuelDuringEffort`), `engine/.../session/SessionEngine.kt` et `SessionResult.kt`, `engine/src/test/.../SportTest.kt`.
- Documentation : ADR 013 (noms définitifs des champs) ; `docs/architecture.md` § 6 (bloc `sportRules`), ligne d'historique.

## Hors périmètre
- Les règles et entrées de la natation (084), dont la table de sudation dans l'eau, `remindersDuringEffort`, `ENGINE_VERSION = 8`.
- Le calcul multisport (085, future ADR 014, `ENGINE_VERSION = 9`).
- Le branchement de `FuelingViewModel`, `ScheduleViewModel`, `LiveReminders`, `ScheduleScreens` sur `scheduleFor` (112).
- La préférence d'intervalle du profil face à une règle de sport (à trancher par le PO dans le 084).
- La salinité de la sueur (fiche 113 différée).

## Note de la revue + QA du 109 (08/12/2026)
`GoldenSnapshot` (tests du 109) calcule `schedule` et l'échéancier avec `parameters.schedule`. Tant que l'adaptateur du test n'utilise pas `parameters.scheduleFor(case.request.sport)`, une régression de l'échéancier **par sport** laisserait le corpus vert. Le 111 doit donc faire ce changement dans `GoldenSnapshot` (sans toucher au dossier `golden/` ni à son empreinte), et ses contre-épreuves « corpus rouge sur `schedule` » doivent être rejouées après ce changement. Le 112 s'appuie dessus.

## Note de la revue + QA du 110 (08/12/2026)
- **Méthode retenue** : `SessionRequest.usesPower` (appli : `SessionSnapshot` pour `intensityValue2`, `EngineTexts`, `ResultScreens`) répète la règle « `Sport.supportsPower` et intensité puissance » que `SessionEngine.calculate` applique. Avis QA : ne pas seulement l'exposer dans `SessionResult` (un calcul refusé n'a pas de résultat, et `SessionSnapshot` / `EngineTexts` partent de la saisie), mais faire du moteur la **seule** source : une fonction publique du moteur (nom indicatif `SessionEngine.carbMethod(input): CarbMethod { POWER, PERCEIVED }`) appelée par `calculate`, reprise dans `SessionResult` (champ `carbMethod`) pour l'affichage d'un résultat, et dont `usesPower` devient un simple délégué (`toInput()` puis `carbMethod`). Sans règle de sport qui change la méthode (la natation n'a pas de puissance), aucun chiffre ne bouge ; c'est à faire **avant** qu'une règle de sport touche au choix de méthode.
- **Garde-fou `EngineEntryGuardTest`** : un `typealias` public déclaré dans `:engine` (ex. `typealias WaterCalc = HydrationCalculator`) puis utilisé dans l'appli passe le garde-fou (contournement rejoué par la QA du 110, ainsi que `Class.forName("…HydrationCalculator")`, sans intérêt pratique). Le plus sûr serait de rendre les trois calculateurs `internal` à `:engine` (le compilateur remplace le garde-fou) ; obstacle : `GoldenCaseFactory`, `MethodAboutQaTest` et deux tests de QA du 110 les appellent depuis les tests de `:app`. À trancher par l'architecte ; à défaut, étendre le garde-fou à « aucun `typealias` des calculateurs dans `engine/src/main` ».

## Note du chef de projet (08/12/2026) : contournement du garde-fou du 110
La revue + QA du 110 a montré qu'un `typealias` public déclaré dans `:engine` puis utilisé dans `:app` contourne `EngineEntryGuardTest`. À trancher par l'architecte au début du 111 : rendre les calculateurs `internal` à `:engine` (le compilateur bloque, mais 4 tests de `:app` sont à adapter : `GoldenCaseFactory`, `MethodAboutQaTest`, `SessionCalculatorAdapterQaTest`, `MethodFactsEngineEntryQaTest`) ou étendre le garde-fou aux `typealias`. Le corpus figé ne doit pas être régénéré.
