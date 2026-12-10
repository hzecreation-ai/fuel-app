package app.fuel.engine

/**
 * Version du moteur de calcul.
 *
 * Incrémentée à chaque changement d'une valeur par défaut de [EngineParameters] ou d'une formule (ADR 006) :
 * une séance enregistrée stocke cette version et les paramètres utilisés, ce qui rend le calcul reproductible.
 *
 * Historique :
 * - 1 : première version — vélo avec puissance (ticket 003 ; tables validées par le porteur, D1 vélo, 25/11/2026 ;
 *   contrôles de saisie complétés après revue avant toute séance enregistrée, BUG-001) ; ajout, toujours avant
 *   toute séance enregistrée, de la méthode sans capteur (course, trail, vélo sans capteur) et du conseil de
 *   récupération (ticket 004) — simples ajouts, aucune valeur vélo modifiée. Les tables course (D1 course) ont
 *   été validées telles quelles par le porteur le 28/11/2026 (aucune valeur modifiée).
 * - 2 : retrait des gels maison (ticket 029) — le bloc `homemadeGel` disparaît des paramètres sérialisés ; aucune
 *   valeur ni formule de calcul modifiée. Les paramètres enregistrés en version 1 restent lisibles (bloc ignoré).
 * - 3 : boissons par pas de 250 mL et hydratation en rythme continu (ticket 028) — nouveaux paramètres sérialisés
 *   (`composition.drinkStepMl`, `composition.minDrinkPlanMinutes`, `schedule.hydrationRhythmChoicesMinutes`,
 *   `defaultHydrationRhythmMinutes`, `minHydrationPlanMinutes`, `reminderMergeWindowMinutes`) ; la proposition
 *   ajoute les boissons par 250 mL (au lieu du ½ bidon) et n'en impose plus sous 60 min. Plafonds inchangés. Les
 *   paramètres des versions 1 et 2 restent lisibles (champs absents = valeurs par défaut).
 * - 4 : météo sur la fenêtre de la séance (BUG-033) — l'avertissement chaleur est aussi évalué sur l'heure la plus
 *   chaude (`HydrationInput.peakTemperatureCelsius` / `peakRelativeHumidityPercent`, facultatifs). Aucun paramètre
 *   ni seuil modifié ; sans pic (entrées antérieures), résultat identique à la version 3.
 * - 5 : choix des produits selon le sodium (BUG-042, décisions du porteur du 30/11/2026) — nouveaux paramètres
 *   sérialisés `composition.sodiumLowerTolerance` (jauge sodium « dans la cible » de − 20 % à + 10 %) et
 *   `composition.maxSolidsPerHourForDrinkSwap` (2 solides par heure) ; la proposition départage les produits
 *   comparables par le sodium, sans jamais faire moins bien que l'ordre habituel. Plafonds inchangés. Les paramètres
 *   des versions antérieures restent lisibles (champs absents = valeurs par défaut).
 * - (5, inchangée) proposition limitée au stock (ticket 050) : `PlanComposer.proposePlan` reçoit en plus les unités
 *   disponibles par favori. Aucun paramètre, valeur par défaut, cible ni jauge ne change ; sans stock, la proposition
 *   est identique. Le stock est une entrée du moment, non enregistrée dans la séance : rien à rendre reproductible,
 *   donc pas de nouvelle version.
 * - (5, inchangée) motif « stock insuffisant » retiré (ticket 052) : seules les raisons affichées changent ; plans,
 *   jauges et paramètres sont identiques.
 * - 6 : eau proposée aussi en sortie courte (BUG-082, décision du porteur du 01/12/2026) — valeurs par défaut
 *   `composition.minDrinkPlanMinutes` et `schedule.minHydrationPlanMinutes` passées de 60 à 0 min : la proposition
 *   ajoute une boisson pour la cible d'eau quelle que soit la durée, et la piste hydratation suit cette boisson. Quand
 *   l'eau d'abord fait sortir les glucides de leur zone, un essai « glucides d'abord, puis eau » (en général l'eau
 *   seule) est retenu s'il fait mieux sans rien dégrader. Plafonds inchangés. Une séance enregistrée en version 5
 *   garde ses paramètres (60 min) et donc l'ancienne règle.
 * - (6, inchangée) « eau + solide salé » essayé aussi quand les glucides sont déjà dans leur zone mais pas le sodium
 *   (BUG-084) : seul l'algorithme de la proposition change, retenu seulement s'il améliore le sodium sans rien
 *   dégrader. Aucun paramètre ni valeur par défaut ne change (l'ADR 006 ne versionne que les valeurs par défaut),
 *   cibles et jauges sont identiques, et le plan d'une séance enregistrée reste celui qui a été enregistré.
 * - (6, inchangée) conseil « ajoute de l'eau à tes favoris » (ticket 055) : seule une raison est ajoutée ; plans,
 *   jauges et paramètres sont identiques.
 * - 7 : plafond des glucides vélo selon la durée (ticket 097, décision du porteur P2 du 02/12/2026) — nouveaux
 *   paramètres sérialisés `cycling.softCapByDurationHours` (60 g/h jusqu'à 1 h 15, 80 g/h à 2 h, 90 g/h dès 2 h 30)
 *   et `cycling.trainedGutSoftCapByDurationHours` (60 g/h jusqu'à 1 h 15, montée linéaire jusqu'à 120 g/h à
 *   2 h 30, réglage « intestin entraîné » du profil, entrée `CyclingInput.trainedGut`) ; `softCapGramsPerHour` (120 g/h) reste le plafond absolu. Tables de
 *   calibration et VI par défaut inchangés ; course, trail et vélo sans capteur inchangés. Un bloc `cycling`
 *   enregistré en version 6 ou avant n'a pas ces tables : relu, il garde son plafond fixe de 120 g/h (tables `null`
 *   à la construction, seul [EngineParameters.DEFAULT] les porte).
 * - 8 : règles de la natation (ticket 084-c ; ADR 013 § 1 ; réponses du PO et décisions du porteur du 08/12/2026) —
 *   premier sport à règles non communes : `Sport.SWIMMING` (piscine, eau libre) et son entrée dans `sportRules`
 *   (prises seulement avec un ravitaillement déclaré et au-delà de 90 min, plafond 60 g/h et 90 g/h « intestin
 *   entraîné » au-delà de 150 min, prises toutes les 30 min modifiables de 20 à 45 min, rien avant 45 min, eau plate et
 *   sel dans la même fenêtre, sudation d'après l'eau, eau ≤ 400 mL/h, conseils avant / après, message
 *   « accompagnateur ») ; nouveaux champs sérialisés de `SportRules` (valeurs communes `null` : aucun effet) et seuils
 *   « eau chaude » de `hydration.waterSweat` (lus seulement dans l'eau) ; contrôles liés au catalogue (conditions d'eau,
 *   variante, ravitaillement). Vélo, course et trail **inchangés** (corpus figé v7 vert, seule la version rendue passe
 *   de 7 à 8) ; paramètres enregistrés des versions 1 à 7 relus et recalculés à l'identique.
 * - 9 : plafond par prise en natation (ticket 119 ; recette PO du 084-j, décision du porteur du 09/12/2026) — nouveaux
 *   champs de `SportRules` `maxCarbsPerIntakeGrams` / `maxWaterPerIntakeMl` (valeurs communes `null`, natation 60 g /
 *   300 mL [P]) : la cible pendant est ramenée à plafond × arrêts de la fenêtre à l'intervalle du sport ; seuils
 *   d'alerte de l'échéancier (`ScheduleParameters.largeIntake*`, + 10 %, avertissement `LARGE_INTAKE`). Vélo, course,
 *   trail inchangés (corpus v7 vert) ; corpus v8 rejoué avec `parameters-v8.json`. BUG-209 : la proposition ne dépasse
 *   pas le plafond par arrêt (60 g / 300 mL, sans tolérance ; `CompositionTargets.stopLimits`, même répartition que
 *   l'échéancier, `StopLoads`) ; le seuil d'alerte + 10 % reste celui de `LARGE_INTAKE`.
 * - 10 : triathlon (ticket 085-c ; ADR 014 § 2 ; valeurs du PO et décisions du porteur du 09/12/2026, fiche 085-a) —
 *   porte d'entrée `multisport.MultisportEngine`, qui appelle `SessionEngine` une fois par segment sportif (durée du
 *   segment) puis agrège : natation sans prise, son besoin théorique de glucides (`SessionResult.theoreticalCarbs`,
 *   simple ajout) reporté uniformément sur tout le vélo sous son plafond (surplus abandonné, signalé au-delà de 10 g ;
 *   eau et sodium jamais reportés) ; course sans rattrapage ; T1 et T2 sans prise ; plafond des glucides totaux (table
 *   de plafond du vélo lue sur la durée totale, 60 g/h en format court) ; format court (total ≤ 150 min : 30–60 g/h,
 *   rien ≤ 75 min au total ni sur un segment ≤ 30 min) ; avant / après de la natation sur la durée totale (collation au
 *   plus tard 15 min avant, `CarbSnackAdvice.latestMinutesBefore`) ; réglages d'échéancier par segment (vélo 15 / 0
 *   min). Nouveau bloc sérialisé `multisport` ([MultisportParameters], valeurs [P] / [F] du PO, défaut au constructeur).
 *   Séances simples **inchangées** (corpus v9 rejoué avec `parameters-v9.json`, seule exception `engineVersion`).
 * - 11 : perte de poids attendue cumulée du triathlon (ticket 123 ; décision du porteur du 10/12/2026, revue du PO du
 *   085-d1, point 4) — `MultisportResult.expectedBodyMassLoss` : somme des pertes attendues de la natation (sans
 *   boisson), de T1 et T2 (sans boisson, sueur du segment suivant) et du vélo et de la course (sueur − eau prévue),
 *   rapportée au poids ; `EXPECTED_LOSS_ABOVE_TARGET` émis une fois pour le triathlon (`hydrationWarnings`) au-delà du
 *   seuil commun (`hydration.allowedBodyMassLossFraction`, 2 %), retiré des segments vélo et course. Formule seulement :
 *   **aucun paramètre** ni valeur par défaut ne change. Séances simples **inchangées** (`cases.jsonl` v11 = v10 à
 *   `engineVersion` près).
 * - 12 : marge d'eau de 2 % partagée sur tout le triathlon (ticket 124 ; décision du porteur du 10/12/2026, revue du PO
 *   du ticket 123, § 2) — `MultisportResult.sharedFluidDeficit` : 2 % du poids − perte de la natation − perte des
 *   transitions, le reste réparti entre vélo et course au prorata de leur sueur estimée et donné comme déficit toléré
 *   de leur calcul d'eau (étape `ALLOWED_FLUID_DEFICIT` du segment) ; reste ≤ 0 : eau au plafond. Garde-fous de l'eau
 *   inchangés. Séances simples **inchangées**
 *   (`cases.jsonl` v12 = v11 à `engineVersion` près).
 *   Puis (recette PO du ticket 124, décision du porteur du 10/12/2026, avant toute publication du v12) : eau de la course
 *   du triathlon ≤ `multisport.runMaxWaterMlPerHour` (800 mL/h, **nouveau paramètre**, `parameters-v11.json` figé
 *   avant), le surplus reporté sur le vélo dans ses garde-fous.
 */
const val ENGINE_VERSION: Int = 12
