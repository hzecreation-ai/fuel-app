package app.fuel.engine

import kotlinx.serialization.Serializable

/**
 * Paramètres de la composition du ravito (RAV-2, architecture §6.5, ticket 006).
 *
 * **Statut : à valider par le porteur (D1).** Les seuils servent à des avertissements, jamais à bloquer un plan.
 *
 * @property inRangeTolerance demi-largeur de la zone « dans la cible » des jauges. Défaut 0,10 (± 10 %, RAV-2 CA1,
 * hypothèse des besoins).
 * @property singleTransporterGlucoseLimitGramsPerHour au-delà, le glucose (et ses polymères) seul sature son
 * transporteur intestinal : il faut du fructose (transporteurs multiples). Défaut 60 g/h : oxydation maximale
 * d'une seule source ≈ 60 g/h (Jeukendrup, *Sports Med* 2014, 44(Suppl 1):S25-S33).
 * @property carbsSoftCapGramsPerHour avertissement si le plan dépasse ce débit. Défaut 120 g/h (plafond doux du
 * vélo, ticket 003 ; Viribay 2020, Podlogar & Wallis 2022).
 * @property drinkHighCarbGramsPerLiter concentration glucidique d'une boisson au-delà de laquelle on avertit
 * (boisson hypertonique, vidange gastrique ralentie). Défaut 80 g/L : borne haute des solutions à 6–8 %
 * recommandées pendant l'effort (Kerksick et al., ISSN, *J Int Soc Sports Nutr* 2017, 14:33). Indicateur simplifié
 * de l'osmolalité (non calculée : elle dépend du type de glucides) — choix du projet.
 * @property drinkHighSodiumMgPerLiter concentration sodée d'une boisson au-delà de laquelle on avertit. Défaut
 * 1 500 mg/L (≈ 65 mmol/L : au-delà de la sueur la plus salée usuelle, ≈ 18–71 mmol/L, Baker et al.,
 * *J Sports Sci* 2016, 34(4):358-368) — choix du projet.
 * @property maxItemCarbsGrams / [maxItemSodiumMg] / [maxItemWaterMl] garde-fous par unité de produit.
 * @property maxItemFructoseRatio ratio glucose:fructose 1:x maximal accepté pour un produit. Défaut 2,0.
 * @property maxQuantity quantité maximale d'un produit dans un plan. Défaut 1 000 unités.
 * @property maxProposalUnits nombre maximal d'unités ajoutées par `proposePlan`. Défaut 200.
 * @property maxDurationHours durée maximale des cibles. Défaut 48 h.
 * @property durationMatchTolerance écart toléré (h) entre la durée des cibles et celle de l'estimation hydratation.
 * @property minDurationHours durée minimale des cibles. Défaut 1 min (BUG-009, comme BUG-003).
 * @property maxTargetCarbsGramsPerHour cible glucides maximale acceptée. Défaut 150 g/h (revue 006, I2 : au-delà du
 * plafond doux de 120 g/h, erreur de saisie probable ; entre 120 et 150 g/h, la proposition reste plafonnée à
 * 120 g/h avec `CARB_TARGET_ABOVE_SOFT_CAP`) — choix du projet.
 * @property fallbackMaxWaterMlPerHour / [fallbackMaxSodiumMgPerHour] garde-fous utilisés **sans estimation
 * hydratation** (1 200 mL/h et 1 500 mg/h, mêmes valeurs que HYD-1 CA2 / ticket 005 ; revue 006, B2).
 * @property drinkStepMl pas d'ajout / retrait d'une boisson, dans la composition comme dans la proposition.
 * Défaut 250 mL (ticket 028, décision du porteur du 28/11/2026 ; remplace le ½ bidon de BUG-030).
 * @property minDrinkPlanMinutes en dessous de cette durée, la proposition n'impose pas de boisson (on boit selon la
 * soif). Défaut 0 min depuis la version 6 : l'eau est proposée même en sortie courte (BUG-082, décision du porteur du
 * 01/12/2026) ; 60 min jusqu'à la version 5 (ticket 028, CA5). Aligné sur `ScheduleParameters.minHydrationPlanMinutes`.
 * @property sodiumLowerTolerance demi-largeur basse de la zone « dans la cible » de la jauge **sodium** seulement.
 * Défaut 0,20 (− 20 % / + 10 %) : décision du porteur du 30/11/2026 (BUG-042), l'estimation du sodium étant très
 * incertaine (sueur non mesurée) — choix du projet.
 * @property maxSolidsPerHourForDrinkSwap la proposition ne remplace une boisson sucrée par une boisson choisie sur
 * son seul sodium (eau salée) que si le plan garde au plus ce nombre de solides (gels, barres) par heure. Même borne
 * pour l'essai « glucides d'abord, puis eau » (BUG-082), qui l'accepte aussi s'il n'a pas plus de solides que le plan
 * de référence (BUG-083 : un seul solide sur moins de 30 min). Défaut 2 : décision du porteur du 30/11/2026 (BUG-042,
 * D2) — choix du projet.
 */
@Serializable
data class CompositionParameters(
    val inRangeTolerance: Double = 0.10,
    val singleTransporterGlucoseLimitGramsPerHour: Double = 60.0,
    val carbsSoftCapGramsPerHour: Double = 120.0,
    val drinkHighCarbGramsPerLiter: Double = 80.0,
    val drinkHighSodiumMgPerLiter: Double = 1_500.0,
    val maxItemCarbsGrams: Double = 500.0,
    val maxItemSodiumMg: Double = 5_000.0,
    val maxItemWaterMl: Double = 3_000.0,
    val maxItemFructoseRatio: Double = 2.0,
    val maxQuantity: Double = 1_000.0,
    val maxProposalUnits: Int = 200,
    val maxDurationHours: Double = 48.0,
    val durationMatchTolerance: Double = 1e-6,
    val minDurationHours: Double = 1.0 / 60.0,
    val maxTargetCarbsGramsPerHour: Double = 150.0,
    val fallbackMaxWaterMlPerHour: Double = 1_200.0,
    val fallbackMaxSodiumMgPerHour: Double = 1_500.0,
    val drinkStepMl: Double = 250.0,
    val minDrinkPlanMinutes: Double = 0.0,
    val sodiumLowerTolerance: Double = 0.20,
    val maxSolidsPerHourForDrinkSwap: Double = 2.0
) {
    init {
        val positives = listOf(
            inRangeTolerance,
            singleTransporterGlucoseLimitGramsPerHour,
            carbsSoftCapGramsPerHour,
            drinkHighCarbGramsPerLiter,
            drinkHighSodiumMgPerLiter,
            maxItemCarbsGrams,
            maxItemSodiumMg,
            maxItemWaterMl,
            maxItemFructoseRatio,
            maxQuantity,
            maxDurationHours,
            durationMatchTolerance,
            minDurationHours,
            maxTargetCarbsGramsPerHour,
            fallbackMaxWaterMlPerHour,
            fallbackMaxSodiumMgPerHour,
            drinkStepMl,
            sodiumLowerTolerance,
            maxSolidsPerHourForDrinkSwap
        )
        require(positives.all(::isPositiveFinite)) { "composition parameters must be finite and > 0" }
        require(minDurationHours < maxDurationHours) { "invalid duration range" }
        require(inRangeTolerance < 1.0) { "inRangeTolerance must be < 1" }
        require(sodiumLowerTolerance < 1.0) { "sodiumLowerTolerance must be < 1" }
        require(maxProposalUnits > 0) { "maxProposalUnits must be > 0" }
        require(minDrinkPlanMinutes.isFinite() && minDrinkPlanMinutes >= 0.0) { "minDrinkPlanMinutes must be >= 0" }
    }
}
