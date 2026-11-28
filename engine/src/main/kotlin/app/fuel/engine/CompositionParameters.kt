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
    val fallbackMaxSodiumMgPerHour: Double = 1_500.0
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
            fallbackMaxSodiumMgPerHour
        )
        require(positives.all(::isPositiveFinite)) { "composition parameters must be finite and > 0" }
        require(minDurationHours < maxDurationHours) { "invalid duration range" }
        require(inRangeTolerance < 1.0) { "inRangeTolerance must be < 1" }
        require(maxProposalUnits > 0) { "maxProposalUnits must be > 0" }
    }
}

/**
 * Paramètres des gels maison (RAV-3, PRO-2, ticket 006). **À valider par le porteur (D1).**
 *
 * @property defaultFructoseRatio ratio maltodextrine:fructose 1:x par défaut (réglage du profil, PRO-2). Défaut
 * 0,8 : meilleure oxydation des glucides exogènes et meilleure performance que 0,5 et 1,25 (O'Brien et al.,
 * *Med Sci Sports Exerc* 2013, 45(9):1814-1824 ; O'Brien & Rowlands, *Am J Physiol Gastrointest Liver Physiol*
 * 2011, 300(1):G181-G189). Doit rester ≤ `CompositionParameters.maxItemFructoseRatio` (vérifié par
 * [EngineParameters]).
 * @property maxFructoseRatio ratio maximal accepté. 1,0 (ticket 006 : ratio borné à [0 ; 1]).
 * @property maltodextrinCarbFraction glucides par gramme de poudre de maltodextrine. Défaut 0,95 (étiquettes
 * usuelles ≈ 95 g / 100 g, humidité résiduelle) [INCERTAIN — à lire sur l'étiquette du produit utilisé].
 * @property fructoseCarbFraction glucides par gramme de fructose cristallisé. Défaut 1,0.
 * @property waterMlPerGramCarb eau suggérée par gramme de glucides. Défaut 0,6 mL/g : texture de gel épais
 * (recettes usuelles ≈ 100 g de maltodextrine + 80 g de fructose pour ≈ 110 mL d'eau) — **choix du projet**
 * [INCERTAIN] ; plus d'eau donne un gel plus liquide.
 * @property maxGelCount / [maxCarbsPerGelGrams] / [maxSodiumPerGelMg] garde-fous de saisie (100 gels, 100 g,
 * 1 000 mg).
 */
@Serializable
data class HomemadeGelParameters(
    val defaultFructoseRatio: Double = 0.8,
    val maxFructoseRatio: Double = 1.0,
    val maltodextrinCarbFraction: Double = 0.95,
    val fructoseCarbFraction: Double = 1.0,
    val waterMlPerGramCarb: Double = 0.6,
    val maxGelCount: Int = 100,
    val maxCarbsPerGelGrams: Double = 100.0,
    val maxSodiumPerGelMg: Double = 1_000.0
) {
    init {
        require(maxFructoseRatio.isFinite() && maxFructoseRatio >= 0.0) { "maxFructoseRatio must be finite and >= 0" }
        require(defaultFructoseRatio in 0.0..maxFructoseRatio) { "defaultFructoseRatio must be in [0, max]" }
        require(maltodextrinCarbFraction > 0.0 && maltodextrinCarbFraction <= 1.0) { "invalid maltodextrin fraction" }
        require(fructoseCarbFraction > 0.0 && fructoseCarbFraction <= 1.0) { "invalid fructose fraction" }
        require(waterMlPerGramCarb.isFinite() && waterMlPerGramCarb >= 0.0) { "waterMlPerGramCarb must be >= 0" }
        require(maxGelCount > 0) { "maxGelCount must be > 0" }
        require(isPositiveFinite(maxCarbsPerGelGrams)) { "maxCarbsPerGelGrams must be finite and > 0" }
        require(isPositiveFinite(maxSodiumPerGelMg)) { "maxSodiumPerGelMg must be finite and > 0" }
    }
}
