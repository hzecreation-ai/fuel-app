package app.fuel.engine.composition

import app.fuel.engine.AssumptionCode
import app.fuel.engine.CompositionParameters
import app.fuel.engine.WarningCode
import app.fuel.engine.hydration.HydrationResult

/**
 * Produit décrit par des valeurs neutres (indépendant de `:data` : l'appli convertit son `ProductSnapshot`).
 *
 * @property id identifiant stable et unique (sert au déterminisme et à rattacher les avertissements).
 * @property carbsGrams glucides par unité (g).
 * @property sodiumMg sodium par unité (mg).
 * @property waterMl eau apportée par unité (mL) — volume d'une boisson ; 0 pour un gel ou une barre.
 * @property fructoseRatio ratio glucose:fructose 1:x des glucides, s'il est connu (0 = glucose seul) ; `null` ⇒
 * inconnu, compté comme glucose (prudent pour l'avertissement « transporteurs multiples »).
 */
data class FuelItem(
    val id: String,
    val carbsGrams: Double,
    val sodiumMg: Double = 0.0,
    val waterMl: Double = 0.0,
    val fructoseRatio: Double? = null
) {
    /** Vrai si le produit apporte de l'eau (boisson). */
    val isDrink: Boolean get() = waterMl > 0.0
}

/** Une ligne du plan : [quantity] unités de [item] (fractions acceptées, ex. ½ bidon). */
data class PlanLine(val item: FuelItem, val quantity: Double)

/**
 * Cibles de la séance. Eau et sodium viennent de l'estimation [hydration] (ticket 005) quand elle est fournie ;
 * sans elle, seules les jauges glucides et les contrôles glucidiques sont produits.
 *
 * @property durationHours durée de la séance (h).
 * @property carbsGramsPerHour cible glucides (ticket 003 ou 004).
 */
data class CompositionTargets(
    val durationHours: Double,
    val carbsGramsPerHour: Double,
    val hydration: HydrationResult? = null
)

/** Nutriments suivis par les jauges (RAV-2 CA1). */
enum class Nutrient { CARBS, WATER, SODIUM }

/** État d'une jauge. */
enum class GaugeStatus { BELOW, IN_RANGE, ABOVE }

/**
 * Jauge d'un nutriment : totaux prévu et cible sur la séance, [ratio] = prévu / cible (`null` si la cible est 0).
 */
data class NutrientGauge(
    val nutrient: Nutrient,
    val plannedTotal: Double,
    val targetTotal: Double,
    val ratio: Double?,
    val status: GaugeStatus
)

/** Totaux du plan sur la séance ; [glucoseGrams] inclut les glucides de type inconnu ([unknownTypeCarbsGrams]). */
data class PlanTotals(
    val carbsGrams: Double,
    val waterMl: Double,
    val sodiumMg: Double,
    val fructoseGrams: Double,
    val glucoseGrams: Double,
    val unknownTypeCarbsGrams: Double
) {
    /** Totaux divisés par [hours] (débits horaires). */
    fun perHour(hours: Double): PlanTotals = PlanTotals(
        carbsGrams / hours,
        waterMl / hours,
        sodiumMg / hours,
        fructoseGrams / hours,
        glucoseGrams / hours,
        unknownTypeCarbsGrams / hours
    )
}

/** Avertissement propre à un produit du plan. */
data class ItemWarning(val itemId: String, val code: WarningCode)

/**
 * Évaluation d'un plan (RAV-2 CA1) — API utilisée par l'écran ravito et l'échéancier (ticket 007).
 *
 * @property lines lignes évaluées (quantité > 0), dans l'ordre fourni.
 * @property totals totaux de la séance ; [perHour] débits horaires.
 * @property gauges glucides toujours ; eau et sodium si une estimation hydratation est fournie.
 * @property warnings avertissements du plan (dont ceux de `HydrationPlanChecker`).
 * @property itemWarnings avertissements par produit (concentration d'une boisson).
 */
data class PlanEvaluation(
    val lines: List<PlanLine>,
    val totals: PlanTotals,
    val perHour: PlanTotals,
    val gauges: List<NutrientGauge>,
    val warnings: List<WarningCode>,
    val itemWarnings: List<ItemWarning>,
    val assumptions: List<AssumptionCode>,
    val engineVersion: Int,
    val parameters: CompositionParameters
) {
    fun gauge(nutrient: Nutrient): NutrientGauge? = gauges.firstOrNull { it.nutrient == nutrient }
}

/** Raisons pour lesquelles `proposePlan` n'atteint pas une cible (RAV-2 CA2 : « sinon explique pourquoi »). */
enum class ProposalIssue {
    /** Aucun favori n'apporte de glucides. */
    NO_CARB_FAVORITE,

    /**
     * Glucides hors de ± 10 % : unités trop grosses, ou cible inatteignable sans dépasser un plafond (120 g/h,
     * eau, sodium).
     */
    CARB_TARGET_NOT_REACHED,

    /** Cible glucides au-dessus du plafond doux (120–150 g/h) : la proposition est plafonnée à 120 g/h. */
    CARB_TARGET_ABOVE_SOFT_CAP,

    /** Une cible d'eau existe mais aucun favori n'apporte d'eau. */
    NO_DRINK_FAVORITE,

    /**
     * Eau sous la cible − 10 % : un pas de boisson de plus (`CompositionParameters.drinkStepMl`) éloignerait de la
     * cible ou dépasserait un plafond (eau conseillée, glucides ou sodium des boissons).
     */
    WATER_TARGET_NOT_REACHED,

    /**
     * Eau au-dessus de la cible + 10 %, sous le plafond conseillé : les boissons se comptent par pas de
     * `CompositionParameters.drinkStepMl` et c'est la quantité la plus proche de la cible (BUG-042).
     */
    WATER_ABOVE_TARGET,

    /**
     * Sodium sous la zone de la jauge (`sodiumLowerTolerance`) alors qu'un favori salé peut être proposé : en ajouter
     * éloignerait de la cible ou dépasserait un plafond (BUG-042).
     */
    SODIUM_TARGET_NOT_REACHED,

    /** Sodium sous la zone de la jauge et aucun favori ne contient de sodium (BUG-042). */
    NO_SODIUM_FAVORITE,

    /**
     * Sodium sous la zone de la jauge ; des favoris en contiennent, mais aucun ne peut être proposé pour cette
     * séance : boisson sans glucides sur une sortie courte (ticket 028), aliment salé sans cible de glucides (BUG-070).
     */
    SODIUM_FAVORITE_NOT_USABLE,

    /**
     * Stock insuffisant (ticket 050) : un nutriment reste sous sa zone parce que des favoris sont limités par leur
     * stock ; sans ces limites, le plan s'en approcherait. Les produits en cause sont dans
     * [PlanProposal.stockShortItemIds]. Remplace la raison habituelle du nutriment quand, sans limite, il serait dans
     * la cible.
     */
    STOCK_INSUFFICIENT,

    /** Nombre maximal d'unités atteint. */
    UNIT_LIMIT_REACHED
}

/**
 * Plan proposé : lignes (ordre des favoris), évaluation et raisons d'échec éventuelles.
 *
 * @property stockShortItemIds avec [ProposalIssue.STOCK_INSUFFICIENT] : favoris dont tout le stock est utilisé et qui
 * apportent un nutriment manqué à cause du stock, dans l'ordre des favoris ; vide sinon (ticket 050).
 */
data class PlanProposal(
    val lines: List<PlanLine>,
    val evaluation: PlanEvaluation,
    val issues: List<ProposalIssue>,
    val stockShortItemIds: List<String> = emptyList()
)
