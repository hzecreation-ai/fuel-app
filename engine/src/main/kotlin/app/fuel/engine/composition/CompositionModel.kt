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

    /**
     * Vrai pour une eau plate (ticket 055, BUG-094) : une boisson ([isDrink]) sans glucides, dont le sodium ne dépasse
     * pas [PLAIN_WATER_MAX_SODIUM_MG_PER_LITER] (eaux minérales peu salées comprises). Une eau salée ou une boisson
     * sucrée n'en est pas une.
     */
    val isPlainWater: Boolean
        get() = isDrink && carbsGrams == 0.0 &&
            sodiumMg <= PLAIN_WATER_MAX_SODIUM_MG_PER_LITER * waterMl / ML_PER_LITER

    companion object {
        /**
         * Sodium maximal d'une eau plate, en mg par litre (BUG-094, choix du chef de projet du 01/12/2026) : couvre
         * les eaux minérales peu salées (environ 5 à 20 mg/L). Ce n'est pas un paramètre de calcul : il ne sert qu'au
         * conseil du ticket 055 et ne change ni plan ni jauge.
         */
        const val PLAIN_WATER_MAX_SODIUM_MG_PER_LITER = 50.0

        private const val ML_PER_LITER = 1_000.0
    }
}

/** Une ligne du plan : [quantity] unités de [item] (fractions acceptées, ex. ½ bidon). */
data class PlanLine(val item: FuelItem, val quantity: Double)

/**
 * Cibles de la séance. Eau et sodium viennent de l'estimation [hydration] (ticket 005) quand elle est fournie ;
 * sans elle, seules les jauges glucides et les contrôles glucidiques sont produits.
 *
 * @property durationHours durée de la séance (h).
 * @property carbsGramsPerHour cible glucides (ticket 003 ou 004).
 * @property sessionCarbsSoftCapGramsPerHour plafond doux de la séance (BUG-172) : étape `SOFT_CAP` du calcul de la
 * cible (vélo avec puissance : `CyclingParameters.softCapAt(durée, intestin)` ; course, trail, vélo sans capteur :
 * `PerceivedEffortParameters.softCapGramsPerHour`, 90 g/h). Fourni, l'alerte `PLANNED_CARBS_ABOVE_SOFT_CAP` part
 * au-delà de min(`CompositionParameters.carbsSoftCapGramsPerHour`, ce plafond) × (1 + `inRangeTolerance`).
 * `null` (séance enregistrée avant ce plafond, ou cible enregistrée seule) : alerte au-delà de
 * `carbsSoftCapGramsPerHour` (120 g/h), comme avant. Ne change pas la proposition automatique.
 * @property stopLimits limite par arrêt de la proposition (BUG-209, ticket 119) : remplie seulement par
 * `SessionResult.compositionTargets()` pour un sport à plafond par prise, prises permises ; `null` partout ailleurs
 * (vélo, course, trail, natation sans prise, séances v7 et v8) : aucune contrainte, proposition inchangée.
 */
data class CompositionTargets(
    val durationHours: Double,
    val carbsGramsPerHour: Double,
    val hydration: HydrationResult? = null,
    val sessionCarbsSoftCapGramsPerHour: Double? = null,
    val stopLimits: StopLimits? = null
)

/**
 * Limite par arrêt de la proposition (BUG-209, décision du PO du 09/12/2026) : le plan proposé, posé par l'échéancier
 * à l'intervalle du sport ([StopLoads]), n'a aucune prise au-delà de [maxCarbsGrams] g de glucides ni de [maxWaterMl] mL
 * (plafond strict du sport, sans tolérance ; le seuil d'alerte + 10 % reste celui de `LARGE_INTAKE`).
 *
 * @property stops arrêts de la fenêtre des prises à l'intervalle du sport (étape `INTAKE_STOPS`).
 * @property maxCarbsGrams glucides au plus par arrêt (g) ; `null` = pas de limite.
 * @property maxWaterMl eau au plus par arrêt (mL) ; `null` = pas de limite.
 */
data class StopLimits(val stops: Int, val maxCarbsGrams: Double?, val maxWaterMl: Double?)

/** Nutriments suivis par les jauges (RAV-2 CA1). */
enum class Nutrient { CARBS, WATER, SODIUM }

/**
 * État d'une jauge. [BY_THIRST] (jauge Eau seulement, BUG-082) : aucune boisson n'est attendue (effort trop court pour
 * qu'une portion tienne sous le plafond conseillé, ou sortie courte d'une séance en version 5) et le plan n'en contient
 * pas — état neutre, « bois selon ta soif », jamais une alerte.
 */
enum class GaugeStatus { BELOW, IN_RANGE, ABOVE, BY_THIRST }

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
 * @property carbsSoftCapGramsPerHour plafond doux des glucides retenu pour le plan (BUG-172) : min(120 g/h, plafond
 * de la séance) si les cibles en portent un, sinon `CompositionParameters.carbsSoftCapGramsPerHour`. C'est la
 * valeur citée par le texte de `PLANNED_CARBS_ABOVE_SOFT_CAP`.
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
    val parameters: CompositionParameters,
    val carbsSoftCapGramsPerHour: Double = parameters.carbsSoftCapGramsPerHour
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

    /**
     * Sodium sous la zone de la jauge : une boisson choisie sur le sodium (eau salée à la place de la boisson sucrée)
     * l'aurait rapproché de la cible, mais demandait plus de gels ou barres que le plan retenu, au-delà de
     * `CompositionParameters.maxSolidsPerHourForDrinkSwap` par heure (décision D2 de BUG-042). Remplace
     * [SODIUM_TARGET_NOT_REACHED] dans ce cas (BUG-071).
     */
    SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS,

    /** Sodium sous la zone de la jauge et aucun favori ne contient de sodium (BUG-042). */
    NO_SODIUM_FAVORITE,

    /**
     * Sodium sous la zone de la jauge ; des favoris en contiennent, mais aucun ne peut être proposé pour cette
     * séance : boisson sans glucides sur une sortie courte (ticket 028), boisson dont la portion dépasse le plafond
     * conseillé (BUG-082), aliment salé sans cible de glucides (BUG-070).
     */
    SODIUM_FAVORITE_NOT_USABLE,

    /** Nombre maximal d'unités atteint. */
    UNIT_LIMIT_REACHED,

    /**
     * Effort trop court : une portion de boisson (`CompositionParameters.drinkStepMl`) dépasserait le plafond d'eau
     * conseillé de la séance. Aucune boisson n'est proposée ; texte neutre « bois selon ta soif » à la place de
     * [WATER_TARGET_NOT_REACHED] et [NO_DRINK_FAVORITE] (BUG-082, décision du porteur du 01/12/2026).
     */
    SHORT_EFFORT_DRINK_BY_THIRST,

    /*
     * Conseils « ajoute de l'eau plate à tes favoris » (ticket 055, décisions du porteur du 01/12/2026) : aucun favori
     * n'est une eau plate ([FuelItem.isPlainWater]), une boisson sucrée du plan apporte l'eau, et avec une eau plate de
     * 500 mL en favori (BUG-093) le plan rapprocherait nettement les jauges citées de leur zone
     * (elles y rentrent, ou leur écart à la zone baisse d'au moins 25 %). Une seule variante au plus, selon les jauges
     * rapprochées ; le plan proposé n'en est pas modifié.
     */

    /** Conseil 055 : une eau plate rapprocherait les glucides **et** le sodium de leur zone. */
    ADD_PLAIN_WATER_FOR_CARBS_AND_SODIUM,

    /** Conseil 055 : une eau plate rapprocherait les glucides seuls de leur zone. */
    ADD_PLAIN_WATER_FOR_CARBS,

    /** Conseil 055 : une eau plate rapprocherait le sodium seul de sa zone. */
    ADD_PLAIN_WATER_FOR_SODIUM
}

/**
 * Plan proposé : lignes (ordre des favoris), évaluation et raisons d'échec éventuelles. Ticket 052 : aucune raison ne
 * concerne le stock ; un manque dû au stock se voit sur les jauges.
 */
data class PlanProposal(val lines: List<PlanLine>, val evaluation: PlanEvaluation, val issues: List<ProposalIssue>)
