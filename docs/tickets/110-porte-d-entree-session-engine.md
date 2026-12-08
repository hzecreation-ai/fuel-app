# Ticket 110 — Porte d'entrée unique « séance → cibles » dans le moteur (`SessionEngine`)

- **Statut** : à faire — découpage de l'ADR 013 validé par le porteur (08/12/2026)
- **Taille** : M
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 109 (corpus figé fusionné)

## Besoin
[ADR 013](../decisions/013-regles-par-sport-et-calcul-de-seance.md) § 2 : déplacer l'aiguillage du calcul de séance de `app/.../domain/SessionCalculator.kt` vers `:engine`, dans une fonction pure `SessionEngine(parameters).calculate(SessionInput): EngineResult<SessionResult>`, **sans changer aucun résultat**. `SessionCalculator` devient un adaptateur sans règle. Les règles par sport arrivent au 111 ; ici, aucune règle nouvelle.

## Critères d'acceptation
- [ ] CA1 : `:engine` contient un package `session` avec `SessionEngine`, `SessionInput` et `SessionResult` (types du moteur seulement, aucune dépendance à `:data` ni à Android). `SessionInput` décrit **un seul segment d'un seul sport** : sport ; durée (facultative si parcours) ; intensité (`Power` : IF ou Pmoy + VI, FTP, travail prévu ; `Perceived` : RPE ou niveau) ; parcours ; conditions de l'air (température, humidité, pic) ; athlète (profil de sudation, salinité, poids, intestin entraîné).
- [ ] CA2 : `SessionEngine.calculate` reprend **tel quel** ce que fait `SessionCalculator` aujourd'hui : choix puissance / ressenti (`Sport.supportsPower` + mode puissance), parcours seulement si `supportsCourseEstimate`, durée estimée du trail, intensité de l'hydratation (étape `INTENSITY_FACTOR` en puissance, RPE, niveau), fusion **ordonnée et sans doublon** des erreurs glucides + eau/sodium (BUG-013), intensité neutre de `fallbackIntensity`, `DURATION_MISSING` quand aucune durée n'est connue.
- [ ] CA3 : `SessionResult` porte la durée retenue, la partie glucides (valeurs, étapes, avertissements, hypothèses, récupération), le résultat eau/sodium, `engineVersion` et `parameters`. Les champs `rules` et « prises pendant » sont ajoutés par le 111 (pas ici).
- [ ] CA4 : `SessionResult.compositionTargets(): CompositionTargets` (durée en heures, cible glucides, eau/sodium, plafond de séance = étape `SOFT_CAP`) ; `SessionTargets.of` l'utilise pour la construction « recalculée » ; ses branches `SAVED` / `SAVED_CARBS_ONLY`, ses tolérances (0,5 g/h, 1 mL/h, 1 mg/h) et la condition de version du plafond (BUG-172, `SESSION_SOFT_CAP_MIN_ENGINE_VERSION`) restent dans l'appli, inchangées.
- [ ] CA5 : `SessionCalculator` devient un **adaptateur sans règle** : `SessionRequest` → `SessionInput`, appel de `SessionEngine`, `SessionResult` → `SessionCalculation` / `SessionOutcome`. Sa signature publique, celle de `SessionRequest` (`formatVersion = 1`), de `SessionCalculation` et de `SessionOutcome` ne changent pas ; `NewSessionViewModel`, `SessionPrecalculator`, `SessionReplanner`, `SessionTargets` et les ~50 tests qui appellent `SessionCalculator` compilent **sans modification**. Plus aucun `if` / `when` de choix de méthode ou d'intensité dans l'adaptateur (seule la conversion `IntensityMode` de `:data` → intensité du moteur, un `when` exhaustif de pure correspondance).
- [ ] CA6 : `feature/settings/MethodFacts.kt` calcule l'exemple vélo de la page « méthode » (CAL-1 CA2 : 210 W, 1 h 25, IF 0,70) par `SessionEngine` au lieu de `CyclingCarbCalculator` ; valeurs affichées identiques (`MethodAboutQaTest` et les tests de la page restent verts sans changer leurs valeurs attendues).
- [ ] CA7 : **garde-fou de source** (modèle `SportCatalogGuardTest`, code sans commentaires ni chaînes) : hors de `engine/src/main`, aucun appel ni import de `CyclingCarbCalculator`, `PerceivedEffortCarbCalculator` ou `HydrationCalculator` dans le **code livré** (`*/src/main`). Exemples fautif et valide dans le test ; liste d'exceptions vide.
- [ ] CA8 : tests de `SessionEngine` dans `:engine` (millisecondes) : chaque branche de l'aiguillage (puissance IF, Pmoy + VI, ressenti RPE, niveau, trail avec et sans parcours, course en mode IF ⇒ ressenti, erreurs cumulées, intensité neutre, durée manquante). Seuil JaCoCo de `:engine` inchangé (90 % des instructions) et `SessionEngine` à 100 % des branches.
- [ ] CA9 : **non-régression** — le test du corpus figé du 109 est **vert sans aucune modification** du dossier `golden/engine-v7/` ni de sa constante d'empreinte. Le diff de la PR ne touche aucun fichier de ce dossier.
- [ ] CA10 : **aucun changement visible pour l'utilisateur** : aucun fichier de `app/src/main/res` modifié ; `ENGINE_VERSION` reste 7 ; `SessionRequest.FORMAT_VERSION` reste 1 ; schémas Room et format d'export inchangés ; aucune valeur attendue des tests existants modifiée (seuls des tests qui instancient directement les calculateurs supprimés de l'appli, s'il en existe, peuvent être déplacés vers `:engine`).
- [ ] CA11 : `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; build release minifié (R8) vert en CI.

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
