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
 *   récupération (ticket 004) — simples ajouts, aucune valeur vélo modifiée. Les tables course (D1 course) sont
 *   en attente de validation : si le porteur les modifie après la première séance enregistrée, passer à 2.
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
 */
const val ENGINE_VERSION: Int = 5

/** Informations sur le moteur de calcul (point d'accès historique du squelette, ticket 001). */
object EngineInfo {
    const val VERSION: Int = ENGINE_VERSION
}
