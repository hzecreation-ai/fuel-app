# ADR 006 — Moteur de calcul isolé, paramétré et versionné

- **Statut** : proposé (24/11/2026)
- **Besoins** : CAL-1..3, HYD-1, RAV-2..4, PRO-3 (V2), INF-2, ENF-9, ENF-13, R5, R6, R7.

## Contexte
Le cœur de valeur et de risque (santé, R5) est le calcul. Il doit être exact sur des cas de référence, explicable étape par étape (CAL-1 CA4), paramétrable (CAL-2 CA3, PRO-3), reproductible pour l'historique (PRO-3 CA2), et réimplémenté à partir de publications citées (R7).

## Options
1. Calculs dans les ViewModels — rejeté (non testable isolément, dupliqué).
2. Module Android library — testable mais tests plus lents, tentation d'utiliser Android.
3. **Module Kotlin/JVM pur `:engine`**, fonctions pures, paramètres en données.

## Décision
- **Option 3.** `:engine` ne dépend que de la stdlib Kotlin (et kotlinx.serialization pour sérialiser les paramètres).
- Chaque calculateur renvoie `Result(values, steps: List<CalcStep>, assumptions, warnings)` ⇒ alimente « Détail du calcul » et « hypothèses » sans logique dans l'UI.
- Tous les seuils dans `EngineParameters` (tables par paliers avec interpolation linéaire), avec **valeur par défaut + source** documentées ; `ENGINE_VERSION` incrémentée à chaque changement de valeur par défaut. La séance stocke `engineVersion` + paramètres utilisés.
- Méthodes : vélo puissance = Pulford étendue ; course/trail/sans capteur = matrice durée × intensité sourcée (estimation assumée, Q5) ; eau/sodium = sudation par profil ajustée température/humidité/intensité/poids, fraction de remplacement, **garde-fous** 300–1 200 mL/h et 200–1 500 mg/h ; échéancier et composition déterministes. Détails : `architecture.md` §6.
- Tests : cas de référence des besoins (CAL-1 CA2 : 85 min, IF 0,70, **FTP 210 W** — FTP du porteur, décision D2 tranchée le 25/11/2026 — ⇒ NP 147 W, 529 kJ/h, 35 ± 2 g/h, 50 ± 3 g ; calcul détaillé dans le ticket 003) + cas supplémentaires + propriétés (bornes jamais dépassées, monotonie avec la durée/l'intensité). Couverture ≥ 90 %.
- Aucun texte utilisateur dans le moteur (codes d'avertissement traduits dans `:app`, ENF-6).

## Mise en œuvre (ticket 003, 25/11/2026)
- Forme du résultat : `EngineResult<T>` = `Success(value)` ou `Invalid(errors: List<InputError>)` (erreur typée, toutes les erreurs de saisie renvoyées ensemble) ; le vélo renvoie `CarbResult(values, steps, warnings, assumptions, engineVersion, parameters)`.
- Étapes, avertissements, hypothèses et erreurs sont des **codes** (`StepId`, `WarningCode`, `AssumptionCode`, `InputError`) traduits dans `:app`.
- Tables : `PiecewiseLinearTable` (interpolation linéaire, bornée aux extrémités avec signalement `BELOW`/`ABOVE`).
- `EngineParameters` / `CyclingParameters` / tables annotés `@Serializable` (dépendance `kotlinx-serialization-core` seule, aucun format embarqué dans `:engine`).
- Sources regroupées dans `engine/SOURCES.md` ; couverture JaCoCo vérifiée par `:engine:check` (seuil 90 % d'instructions).

## Mise en œuvre (ticket 004, 25/11/2026)
- `PerceivedEffortCarbCalculator` (package `perceived`) : course, trail, vélo sans capteur ; renvoie
  `PerceivedEffortCarbResult(sport, values, steps, warnings, assumptions, recovery, engineVersion, parameters)`
  (réutilise `CarbValues` et `EngineResult`).
- Intensité : `PerceivedIntensity.Rpe(1..10)` ou `Level(IntensityLevel)` ⇒ indice commun = équivalent RPE.
- `IntensityDurationMatrix` : lignes par indice, paliers de durée communs, interpolation bilinéaire bornée
  (réutilise `PiecewiseLinearTable`), monotonie vérifiée à la construction.
- Trail : durée estimée par km-effort (km + D+ / 100) / vitesse, la durée saisie primant.
- `EngineParameters` gagne `perceivedEffort` et `recovery` (valeurs par défaut ⇒ un JSON ancien se relit).
- CAL-3 : `RecoveryAdvisor` ⇒ `RecoveryAdvice(min, max, délai)` renvoyé avec **les deux** résultats (vélo inclus).
- `ENGINE_VERSION` reste 1 : ajouts seulement, aucune séance encore enregistrée.
- **Persistance des paramètres : `encodeDefaults = true` obligatoire** (le module `:data` fournit `PersistenceJson`
  dans ce sens). Sinon les valeurs égales aux défauts ne sont pas écrites et une séance relue avec un moteur plus
  récent prendrait les nouveaux défauts (calcul non reproductible). Testé dans `EngineParametersSerializationTest`.
- Tous les paramètres numériques doivent être finis (`init` des blocs, BUG-002) ; la matrice commence à 0 h.

## Mise en œuvre (ticket 005, 25/11/2026)
- `HydrationCalculator` (package `hydration`) ⇒ `HydrationResult(values, conditions, steps, warnings, assumptions,
  engineVersion, parameters)` ; `HydrationValues` = API du ticket 006 (eau mL/h et total, sodium mg/h et total,
  perte sudorale estimée, perte de poids attendue) ; `HydrationConditions` = valeurs affichées (HYD-1 CA3).
- Intensité commune avec CAL-1/CAL-2 : RPE, niveau nommé ou IF (table IF → indice).
- Sécurité (R5) : eau ≤ min(1 200 mL/h, 80 % de la perte estimée), le plancher de 300 mL/h cède ; sodium 200–1 500.
- `HydrationPlanChecker.check(target, eau prévue, sodium prévu)` : avertissements de sécurité d'un plan composé
  (au-dessus du plafond conseillé `WATER_CEILING`, puis alerte forte au-dessus de 100 % de la perte estimée).
- Après revue : durée minimale 1 min (BUG-003) ; perte sudorale plafonnée à 3 000 mL/h ; facteur poids jamais
  relevé pour une personne légère ; plancher sodium = min(200, eau × concentration sudorale max).
- `EngineParameters.hydration` ajouté ; `ENGINE_VERSION` reste 1 (ajout seul, aucune séance enregistrée).

## Mise en œuvre (ticket 006, 25/11/2026)
- Package `composition`, sans dépendance à `:data` : produits décrits par `FuelItem(id, carbsGrams, sodiumMg,
  waterMl, fructoseRatio?)` (l'appli convertit son `ProductSnapshot`), plan = `List<PlanLine(item, quantity)>`.
- `PlanComposer.evaluate(lines, CompositionTargets(durationHours, carbsGramsPerHour, hydration?,
  sessionCarbsSoftCapGramsPerHour?))` ⇒ `PlanEvaluation` (totaux, débits, jauges ±10 %, avertissements du plan dont
  `HydrationPlanChecker`, avertissements par produit, plafond retenu `carbsSoftCapGramsPerHour`) ; plafond de séance
  (BUG-172, moteur v7) : `PLANNED_CARBS_ABOVE_SOFT_CAP` au-delà de min(120 g/h, plafond) + 10 % ; `null` (séance
  plus ancienne) : au-delà de 120 g/h comme avant ; la proposition n'en dépend pas ; `proposePlan(favoris, cibles)` ⇒ `PlanProposal(lines, evaluation, issues)`, déterministe.
- `HomemadeGelCalculator` ⇒ `HomemadeGelRecipe` (poudres, eau, sel) + `FuelItem` du gel, réutilisable dans le plan.
- `EngineParameters.composition` et `homemadeGel` ajoutés ; `ENGINE_VERSION` reste 1 (ajout seul).
- **Règle de sécurité de la proposition** (revue 006) : jamais au-dessus d'un plafond — glucides 120 g/h, sodium
  1 500 mg/h, eau ≤ plafond conseillé (ou 1 200 mL/h sans estimation hydratation) — ni à l'étape eau, ni par le
  dernier ajout. Cible glucides ≤ 150 g/h, durée ≥ 1 min. Contrôle croisé du ratio max des gels dans
  `EngineParameters`.

## Mise en œuvre (ticket 007, 25/11/2026)
- Package `schedule` : `IntakeScheduler.schedule(lines, durationMinutes, names, intervalMinutes?)` ⇒
  `IntakeSchedule(intakes: List<ScheduledIntake(index, atMinutes, portions, label, carbs, water, sodium)>,
  unplaced, totaux, warnings…)` ; éditions pures `move` / `remove` / `add`.
- Libellés : `IntakeLabeler` assemble les **noms fournis par l'appli** avec des symboles universels (×n, mL, +) —
  aucun texte en français dans le moteur (ENF-6) ; ≤ 40 caractères garantis.
- `EngineParameters.schedule` ajouté ; `ENGINE_VERSION` reste 1.

## Conséquences
- + Tests en millisecondes, revue facile par une personne compétente (Q12), réutilisable plus tard (KMP par exemple).
- + PRO-3 (V2) se réduit à exposer `EngineParameters` dans l'UI.
- − Les valeurs par défaut doivent être calibrées et sourcées (ticket 003/004/005) : **validation du porteur requise** (décision D1 ; la FTP de référence, D2, est tranchée : 210 W).
