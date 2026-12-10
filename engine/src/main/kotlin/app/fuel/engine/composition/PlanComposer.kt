package app.fuel.engine.composition

import app.fuel.engine.AssumptionCode
import app.fuel.engine.CompositionParameters
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.WarningCode
import app.fuel.engine.hydration.HydrationPlanChecker
import app.fuel.engine.hydration.HydrationResult
import kotlin.math.abs

/**
 * Composition du ravito (RAV-2, architecture §6.5) : évaluation d'un plan (jauges, contrôles) et proposition
 * automatique déterministe à partir des favoris. Fonctions pures, sans dépendance à `:data`.
 *
 * Contrôles de [evaluate] :
 * - jauges glucides / eau / sodium : `BELOW` / `IN_RANGE` (± 10 % ; sodium − 20 % / + 10 %, BUG-042) / `ABOVE`
 *   (RAV-2 CA1) ;
 * - avec une estimation hydratation : eau et sodium du plan via [HydrationPlanChecker] ; sans estimation : eau
 *   au-delà de 1 200 mL/h (`PLANNED_WATER_ABOVE_MAX_WITHOUT_ESTIMATE`) et sodium au-delà de 1 500 mg/h ;
 * - glucose (glucides hors fructose, type inconnu compris) > 60 g/h ⇒ fructose nécessaire ;
 * - glucides > 120 g/h, ou > min(120 g/h, plafond de la séance) + 10 % si les cibles portent ce plafond (BUG-172 ;
 *   la proposition automatique, elle, reste bornée à 120 g/h) ; boisson > 80 g/L de glucides ou > 1 500 mg/L de sodium (par produit).
 *
 * **Règle de sécurité de [proposePlan] (R5)** : la proposition ne dépasse jamais un plafond — glucides 120 g/h,
 * eau (plafond conseillé du ticket 005, ou 1 200 mL/h sans estimation), sodium 1 500 mg/h — ni à l'étape eau, ni
 * par le « dernier ajout », ni sans estimation hydratation (revue 006, BUG-006 à BUG-008).
 */
class PlanComposer(private val parameters: CompositionParameters = EngineParameters.DEFAULT.composition) {

    /** Évalue [lines] par rapport à [targets]. Les lignes de quantité 0 sont ignorées. */
    fun evaluate(lines: List<PlanLine>, targets: CompositionTargets): EngineResult<PlanEvaluation> {
        val errors = validateTargets(targets) + validateItems(lines.map { it.item }).toMutableList()
        val badQuantity = lines.any { !(it.quantity >= 0.0 && it.quantity <= parameters.maxQuantity) }
        val all = if (badQuantity) errors + InputError.QUANTITY_OUT_OF_RANGE else errors
        if (all.isNotEmpty()) return EngineResult.Invalid(all.distinct())
        return EngineResult.Success(evaluateValid(lines.filter { it.quantity > 0.0 }, targets))
    }

    /**
     * Propose un plan à partir de [favorites] (RAV-2 CA2), de façon déterministe : mêmes entrées ⇒ même plan,
     * quel que soit l'ordre des favoris (les lignes suivent l'ordre des favoris).
     *
     * Plafonds communs à toutes les étapes : glucides ≤ min(cible + 10 %, 120 g/h × durée) ; eau ≤ min(cible + 10 %,
     * plafond conseillé × durée), ou 1 200 mL/h × durée sans estimation ; sodium ≤ min(cible + 10 %, 1 500 mg/h ×
     * durée), ou 1 500 mg/h × durée sans estimation.
     *
     * 1. Eau (avec estimation) : boissons, la plus grande d'abord ; sautée sous `minDrinkPlanMinutes` (60 min
     *    jusqu'à la version 5, ticket 028 ; 0 depuis BUG-082 : l'eau est aussi proposée en sortie courte).
     * 2. Glucides : produits sans eau, puis boissons si les solides ne suffisent pas ; au-delà de 60 g/h, les
     *    produits contenant du fructose passent en premier ; enfin un dernier ajout permis s'il rapproche de la
     *    cible **sans dépasser les plafonds**.
     * 3. Sodium (avec estimation) : produits sodés sans glucides ni eau (pastilles), même règle.
     * Unités entières pour les solides, pas de 250 mL pour les boissons (ticket 028) ; chaque solide est essayé
     * en premier à l'étape glucides.
     *
     * BUG-042 : le plan de l'ordre habituel (sans préférence sodium) sert de référence. Deux essais avec préférence
     * sodium sont comparés à lui : (a) entre produits comparables (glucides et eau par pas à ± 10 %, sans changer la
     * zone de la cible, BUG-069), celui qui rapproche le sodium de la cible ; (b) en plus, boisson choisie sur le
     * sodium seul, si le plan garde au plus 2 solides par heure. Un essai n'est retenu que s'il ne dégrade ni les
     * glucides ni l'eau et améliore le sodium (zone de la jauge, puis distance à la cible) : le sodium n'est jamais
     * pire qu'avant (BUG-067, BUG-068). Les raisons, établies sur le plan final, sont dans [PlanProposal.issues].
     *
     * BUG-082 : si les glucides de ce plan de référence sortent de leur zone (une boisson sucrée prise d'abord pour
     * l'eau, puis un solide entier qui déborde), les glucides sont composés d'abord, puis l'eau avec une boisson qui ne
     * les fait pas sortir de la zone (en général l'eau seule). Ce plan ne remplace la référence que s'il met les
     * glucides dans leur zone sans dégrader l'eau ni le sodium, avec au plus 2 solides par heure ou pas plus de solides
     * que la référence (BUG-083) ; les essais BUG-042 sont ensuite comparés à lui.
     *
     * BUG-084 : si, après les essais BUG-042, les glucides sont dans leur zone mais pas le sodium (une boisson sucrée,
     * même salée, à la place de « eau + barre salée »), les essais « glucides d'abord » sont relancés, comparés au plan
     * retenu. Un essai ne le remplace que s'il **améliore** le sodium, avec les mêmes autres conditions : le plan n'est
     * jamais moins bon qu'avant.
     *
     * Ticket 050 : [unitLimits] donne, par identifiant de favori, le nombre maximal d'unités disponibles (stock ;
     * contenants pour une boisson). Un favori absent de la table est sans limite ; une limite négative ou NaN vaut 0.
     * Aucun ajout ne dépasse sa limite (un favori à 0 n'est jamais proposé) : les autres favoris complètent, avec les
     * mêmes règles. Sans limite, le plan est exactement celui d'avant.
     *
     * Ticket 052 : aucun motif « stock insuffisant » (les jauges suffisent, décision du porteur). Si un nutriment
     * reste sous sa zone à cause du stock seul, sa raison habituelle, devenue fausse, est retirée.
     *
     * Ticket 055 : sans favori d'eau plate ([FuelItem.isPlainWater]), si une boisson sucrée du plan apporte l'eau et
     * que les glucides ou le sodium sortent de leur zone, un conseil « ajoute de l'eau plate » ([ProposalIssue]
     * `ADD_PLAIN_WATER_FOR_*`) est ajouté quand une eau plate de 500 mL rapprocherait nettement ces jauges de leur zone
     * ([plainWaterAdvice]). Le plan proposé ne change pas.
     */
    fun proposePlan(
        favorites: List<FuelItem>,
        targets: CompositionTargets,
        unitLimits: Map<String, Double> = emptyMap()
    ): EngineResult<PlanProposal> {
        val errors = (validateTargets(targets) + validateItems(favorites)).distinct()
        if (errors.isNotEmpty()) return EngineResult.Invalid(errors)

        val ids = favorites.map { it.id }.toSet()
        val limits = unitLimits
            .filterKeys { it in ids }
            .mapValues { (_, limit) -> if (limit.isNaN()) 0.0 else maxOf(limit, 0.0) }
        val limited = plan(favorites, targets, limits)
        // Sans limite, aucun second calcul : le plan est exactement celui d'avant le ticket 050.
        val result = if (limits.isEmpty()) {
            limited
        } else {
            withoutStockReasons(limited, plan(favorites, targets, emptyMap()))
        }
        val lines = result.lines
        val issues = result.issues + plainWaterAdvice(favorites, targets, limits, result)
        return EngineResult.Success(
            PlanProposal(lines, evaluateValid(lines, targets), issues)
        )
    }

    /**
     * Ticket 055 (demande du porteur, recette PO de BUG-082 et BUG-084) : conseil « ajoute de l'eau plate à tes
     * favoris », en trois variantes selon les jauges qu'il rapproche (décisions du porteur du 01/12/2026). Il n'est
     * donné que si toutes ces conditions sont réunies :
     * - une cible d'eau est proposée ([Planned.waterPlanned]) et aucun favori n'est une eau plate
     *   ([FuelItem.isPlainWater]) ; un favori d'eau plate, même à 0 en stock, l'empêche (le stock relève du 052) ;
     * - le plan contient une boisson sucrée (glucides > 0), qui apporte donc l'eau ;
     * - la jauge glucides ou la jauge sodium est hors de sa zone (± 10 % ; sodium − 20 % / + 10 %) ;
     * - le conseil est tenu (BUG-093) : le plan recomposé avec, en plus des favoris, une eau plate de
     *   [PLAIN_WATER_PROBE_ML] rangée comme une eau ajoutée après coup (dernière à volume égal), sous les mêmes limites
     *   de stock, contient cette eau ; aucune jauge glucides, sodium ou eau ne s'y éloigne de sa zone ; et au moins une
     *   jauge glucides ou sodium y a un **gain qui compte** : elle rentre dans sa zone, ou son écart à la zone baisse
     *   d'au moins [MIN_ADVICE_GAIN]. La variante ne cite que les jauges qui ont ce gain.
     * Le conseil n'apparaît donc pas quand une eau plate n'y changerait rien (par exemple sodium trop bas sans aucun
     * favori salé, ou favori utile à 0 en stock). Le plan proposé n'est jamais modifié : seule la raison est ajoutée
     * (CA3).
     */
    private fun plainWaterAdvice(
        favorites: List<FuelItem>,
        targets: CompositionTargets,
        limits: Map<String, Double>,
        planned: Planned
    ): List<ProposalIssue> {
        val sodiumTarget = planned.sodiumTarget
        val tolerance = parameters.inRangeTolerance
        fun carbsGap(totals: PlanTotals) = zoneGap(totals.carbsGrams, planned.carbsTarget, tolerance)
        fun waterGap(totals: PlanTotals) = zoneGap(totals.waterMl, planned.waterTarget, tolerance)
        fun sodiumGap(totals: PlanTotals) =
            sodiumTarget?.let { zoneGap(totals.sodiumMg, it, tolerance, parameters.sodiumLowerTolerance) } ?: 0.0

        val current = planned.totals
        val sugaryDrinkInPlan = planned.lines.any { it.item.isDrink && it.item.carbsGrams > 0.0 }
        val outOfZone = carbsGap(current) > EPSILON || sodiumGap(current) > EPSILON
        if (!planned.waterPlanned || favorites.any { it.isPlainWater } || !sugaryDrinkInPlan || !outOfZone) {
            return emptyList()
        }
        val water = plainWaterProbe(favorites)
        val probePlan = plan(favorites + water, targets, limits)
        // Le meilleur plan doit venir de l'eau plate elle-même, pas d'un autre chemin de la composition gloutonne.
        if (probePlan.lines.none { it.item == water }) return emptyList()
        val probe = probePlan.totals
        val notWorse = carbsGap(probe) <= carbsGap(current) + EPSILON &&
            sodiumGap(probe) <= sodiumGap(current) + EPSILON &&
            waterGap(probe) <= waterGap(current) + EPSILON
        if (!notWorse) return emptyList()
        val carbs = countingGain(carbsGap(current), carbsGap(probe))
        val sodium = countingGain(sodiumGap(current), sodiumGap(probe))
        return when {
            carbs && sodium -> listOf(ProposalIssue.ADD_PLAIN_WATER_FOR_CARBS_AND_SODIUM)
            carbs -> listOf(ProposalIssue.ADD_PLAIN_WATER_FOR_CARBS)
            sodium -> listOf(ProposalIssue.ADD_PLAIN_WATER_FOR_SODIUM)
            else -> emptyList()
        }
    }

    /**
     * Gain qui compte (décision du porteur, 055) : la jauge était hors zone ([before] > 0) et elle y rentre ou son
     * écart à la zone baisse d'au moins [MIN_ADVICE_GAIN].
     */
    private fun countingGain(before: Double, after: Double): Boolean =
        before > EPSILON && after <= before * (1.0 - MIN_ADVICE_GAIN) + EPSILON

    /**
     * Eau plate fictive de [plainWaterAdvice] (BUG-093), jamais proposée ni affichée : [PLAIN_WATER_PROBE_ML], sans
     * glucides ni sodium ni limite de stock, et un identifiant absent des favoris qui la range **après** les boissons
     * de même volume, comme une eau que l'utilisateur ajouterait après coup. Le conseil est ainsi tenu avec une vraie
     * eau plate de ce volume.
     */
    private fun plainWaterProbe(favorites: List<FuelItem>): FuelItem {
        val ids = favorites.map { it.id }.toSet()
        var id = PLAIN_WATER_PROBE_ID
        while (id in ids) id += "_"
        return FuelItem(id, carbsGrams = 0.0, waterMl = PLAIN_WATER_PROBE_ML)
    }

    /**
     * Écart de [value] à la zone de [target] (− [lower] / + [upper]) : 0 dans la zone, sinon la distance au bord le plus
     * proche de la zone (ticket 055, « l'écart à la zone baisse d'au moins 25 % »).
     */
    private fun zoneGap(value: Double, target: Double, upper: Double, lower: Double = upper): Double {
        val bottom = target * (1.0 - lower)
        val top = target * (1.0 + upper)
        return when {
            value < bottom - EPSILON -> bottom - value
            value > top + EPSILON -> value - top
            else -> 0.0
        }
    }

    /**
     * Tickets 050 et 052 : compare le plan limité par le stock ([limited]) au plan sans limite ([free]). Un nutriment
     * sous sa zone dans [limited] mais pas dans [free] (même au-dessus de la cible, BUG-080) est manqué à cause du
     * stock seul : sa raison habituelle (« sous la cible : … plus t'éloignerait de la cible ») serait fausse et elle
     * est retirée. Aucun motif n'est ajouté : les jauges montrent le manque. Les autres raisons restent.
     */
    private fun withoutStockReasons(limited: Planned, free: Planned): Planned {
        val tolerance = parameters.inRangeTolerance
        val removed = mutableSetOf<ProposalIssue>()

        fun check(nutrient: Nutrient, target: Double, lower: Double, reasons: List<ProposalIssue>) {
            val bottom = target * (1.0 - lower)
            val limitedShort = amount(limited.totals, nutrient) < bottom - EPSILON
            val freeReaches = amount(free.totals, nutrient) >= bottom - EPSILON
            if (target > 0.0 && limitedShort && freeReaches) removed += reasons
        }
        check(Nutrient.CARBS, limited.carbsTarget, tolerance, listOf(ProposalIssue.CARB_TARGET_NOT_REACHED))
        if (limited.waterPlanned) {
            check(Nutrient.WATER, limited.waterTarget, tolerance, listOf(ProposalIssue.WATER_TARGET_NOT_REACHED))
        }
        limited.sodiumTarget?.let { target ->
            val reasons = listOf(
                ProposalIssue.SODIUM_TARGET_NOT_REACHED,
                ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS,
                ProposalIssue.SODIUM_FAVORITE_NOT_USABLE
            )
            check(Nutrient.SODIUM, target, parameters.sodiumLowerTolerance, reasons)
        }
        // BUG-071 : l'échange « boisson salée à la place de la boisson sucrée » demande plus de 2 solides par heure
        // avec ou sans stock (le stock ne fait que l'empêcher davantage) : la raison dédiée du plan sans limite est
        // gardée, pour que le stock ne change pas la raison (ticket 052).
        val swap = ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS
        val issues = limited.issues.filterNot { it in removed }.map {
            if (it == ProposalIssue.SODIUM_TARGET_NOT_REACHED && swap in free.issues) swap else it
        }
        return if (issues == limited.issues) limited else limited.copy(issues = issues)
    }

    private fun amount(totals: PlanTotals, nutrient: Nutrient): Double = when (nutrient) {
        Nutrient.CARBS -> totals.carbsGrams
        Nutrient.WATER -> totals.waterMl
        Nutrient.SODIUM -> totals.sodiumMg
    }

    /**
     * Plan d'une proposition (entrées validées) : étapes eau, glucides et pastilles, essais BUG-042 et raisons. Les
     * limites [limits] (ticket 050) bornent le nombre d'unités de chaque favori.
     *
     * Ticket 095 : découpé en étapes nommées, sans changement de comportement — bornes de la séance ([bounds]), plan
     * de l'ordre habituel ([PlanRun.compose]), essais « glucides d'abord » de BUG-082
     * ([PlanRun.carbsFirstWhenCarbsOut]), essais sodium de BUG-042 ([PlanRun.sodiumTrials]), essais de BUG-084
     * ([PlanRun.carbsFirstWhenSodiumOut]), puis raisons établies sur le plan final ([proposalIssues]).
     */
    private fun plan(favorites: List<FuelItem>, targets: CompositionTargets, limits: Map<String, Double>): Planned {
        val run = PlanRun(favorites, targets, limits)
        // BUG-071 : essai « boisson choisie sur le sodium » écarté seulement par la règle des 2 solides par heure
        // (raison dédiée si le sodium final reste sous sa zone).
        val blocked = BlockedSwap()
        var chosen = run.compose(Choice(DrinkChoice.USUAL, false))
        chosen = run.carbsFirstWhenCarbsOut(chosen, blocked)
        chosen = run.sodiumTrials(chosen, blocked)
        chosen = run.carbsFirstWhenSodiumOut(chosen, blocked)
        run.restore(chosen)

        val bounds = run.bounds
        return Planned(
            lines = run.lines(),
            totals = run.totals(),
            issues = proposalIssues(favorites, targets, bounds, run.lines(), run.limitReached, blocked),
            carbsTarget = bounds.carbsTarget,
            waterTarget = bounds.waterTarget,
            sodiumTarget = bounds.sodiumTarget,
            waterPlanned = bounds.waterPlanned
        )
    }

    /**
     * Ticket 095 : cibles et plafonds de la séance pour la proposition (voir [PlanBounds]). Plafonds communs à toutes
     * les étapes : glucides ≤ min(cible + 10 %, 120 g/h × durée) ; eau ≤ min(cible + 10 %, plafond conseillé × durée),
     * ou 1 200 mL/h × durée sans estimation ; sodium ≤ min(cible + 10 %, 1 500 mg/h × durée), ou 1 500 mg/h × durée
     * sans estimation.
     */
    internal fun bounds(targets: CompositionTargets): PlanBounds {
        val hours = targets.durationHours
        val tolerance = parameters.inRangeTolerance
        val hydration = targets.hydration

        val carbsTarget = targets.carbsGramsPerHour * hours
        val carbsCap = parameters.carbsSoftCapGramsPerHour * hours
        val carbsUpper = minOf(carbsTarget * (1.0 + tolerance), carbsCap)
        val sodiumCap = (hydration?.parameters?.maxSodiumMgPerHour ?: parameters.fallbackMaxSodiumMgPerHour) * hours
        val waterUpper: Double
        val waterCeiling: Double
        val sodiumUpper: Double
        if (hydration != null) {
            // BUG-201 (ticket 084-g) : séance sans prise pendant ⇒ plafond 0, aucune boisson proposée, sans exception.
            val ceiling = hydration.waterCeilingMlPerHour()
            waterCeiling = ceiling * hours
            waterUpper = minOf(hydration.values.waterMlPerHour * hours * (1.0 + tolerance), waterCeiling)
            sodiumUpper = minOf(hydration.values.sodiumMgPerHour * hours * (1.0 + tolerance), sodiumCap)
        } else {
            waterUpper = parameters.fallbackMaxWaterMlPerHour * hours
            waterCeiling = waterUpper
            sodiumUpper = sodiumCap
        }
        // Ticket 028, CA5 : sous `minDrinkPlanMinutes`, pas de boisson imposée (on boit selon la soif) — étape eau
        // sautée. BUG-082 (décision du porteur du 01/12/2026) : seuil à 0 depuis la version 6, l'eau est toujours
        // proposée ; les paramètres enregistrés en version 5 (60 min) gardent l'ancienne règle (ADR 006).
        val shortSession = hours * MINUTES_PER_HOUR < parameters.minDrinkPlanMinutes - EPSILON
        return PlanBounds(
            hours = hours,
            carbsTarget = carbsTarget,
            carbsCap = carbsCap,
            carbsUpper = carbsUpper,
            waterTarget = hydration?.let { it.values.waterMlPerHour * hours } ?: 0.0,
            waterUpper = waterUpper,
            waterCeiling = waterCeiling,
            waterPlanned = hydration != null && !shortSession,
            // BUG-082 (décision du porteur, recette PO point 4) : effort trop court pour qu'une portion de boisson
            // tienne sous le plafond conseillé ⇒ raison neutre « bois selon ta soif ».
            drinkFits = parameters.drinkStepMl <= waterCeiling + EPSILON,
            sodiumTarget = hydration?.let { it.values.sodiumMgPerHour * hours },
            sodiumCap = sodiumCap,
            sodiumUpper = sodiumUpper
        )
    }

    /**
     * Ticket 095 : une composition de proposition — favoris, cibles, limites de stock (ticket 050) — et ses étapes.
     * L'état du plan en cours est commun aux étapes ; chaque étape d'essai part du plan qu'on lui donne, rend le plan
     * retenu et laisse l'état sur ce plan.
     */
    internal inner class PlanRun(
        private val favorites: List<FuelItem>,
        private val targets: CompositionTargets,
        limits: Map<String, Double>
    ) {
        val bounds = this@PlanComposer.bounds(targets)
        private val state = ProposalState(favorites, parameters.maxProposalUnits, limits)
        private val tolerance = parameters.inRangeTolerance
        private val ordered = favorites.sortedBy { it.id }
        private val allDrinks = ordered.filter { it.isDrink }.sortedWith(compareBy({ -it.waterMl }, { it.id }))
        private val carbItems = ordered.filter { it.carbsGrams > 0.0 }

        // Sodium (avec estimation) : pastilles (produits sodés sans glucides ni eau), la plus grosse d'abord.
        private val capsules = ordered.filter { it.isCapsule() }
        private val salty = favorites.any { it.sodiumMg > 0.0 }

        // Aucun ajout ne doit faire dépasser un plafond : contrôle commun à toutes les étapes, y compris le dernier
        // ajout (un nutriment que l'ajout n'apporte pas n'est pas contrôlé). Eau : ≤ cible + 10 % et plafond
        // conseillé ; à l'étape eau seulement, le dernier ajout peut dépasser la cible + 10 % s'il s'en rapproche,
        // jamais le plafond conseillé (BUG-030). Glucides : ≤ cible + 10 % à l'étape eau (les boissons ne doivent pas
        // déborder la cible), ≤ 120 g/h ensuite. Sodium : ≤ cible + 10 % aux étapes eau et sodium, ≤ 1 500 mg/h à
        // l'étape glucides (gels et barres salés).
        private val waterStepCaps = caps(bounds.carbsUpper, bounds.sodiumUpper, bounds.waterCeiling)
        private val carbStepCaps = caps(bounds.carbsCap, bounds.sodiumCap)
        private val sodiumStepCaps = caps(bounds.carbsCap, bounds.sodiumUpper)

        // BUG-042 : entre deux produits comparables, celui qui rapproche le sodium du plan de la cible (sans
        // estimation hydratation, pas de cible : l'ordre habituel est gardé).
        private val sodiumGap: (FuelItem) -> Double = { item ->
            val sodiumTarget = bounds.sodiumTarget
            if (sodiumTarget == null) {
                0.0
            } else {
                abs(sodiumTarget - (state.totals().sodiumMg + item.sodiumMg * state.stepOf(item)))
            }
        }
        private val noPreference: (FuelItem) -> Double = { 0.0 }
        private val sameItem: (FuelItem, FuelItem) -> Boolean = { a, b -> a == b }

        private val empty = state.save()

        val limitReached: Boolean get() = state.limitReached

        fun lines(): List<PlanLine> = state.lines()

        fun totals(): PlanTotals = state.totals()

        fun restore(saved: ProposalState.Saved) = state.restore(saved)

        private fun caps(
            carbsLimit: Double,
            sodiumLimit: Double,
            waterLimit: Double = bounds.waterUpper
        ): (FuelItem) -> Boolean = { item ->
            val t = state.totals()
            val q = state.stepOf(item)
            fun ok(added: Double, total: Double, limit: Double) = added == 0.0 || total + added <= limit + EPSILON
            ok(item.carbsGrams * q, t.carbsGrams, carbsLimit) &&
                ok(item.waterMl * q, t.waterMl, waterLimit) &&
                ok(item.sodiumMg * q, t.sodiumMg, sodiumLimit) &&
                withinStopLimits(item)
        }

        /**
         * BUG-209 (ticket 119, décision du PO du 09/12/2026) : avec une limite par arrêt ([CompositionTargets.stopLimits]),
         * le plan **avec** l'ajout, posé comme le fera l'échéancier à l'intervalle du sport ([StopLoads.max]), ne doit
         * avoir aucun arrêt au-delà de la limite (glucides, eau). Faute d'ajout possible, la proposition s'arrête en
         * dessous (`CARB_TARGET_NOT_REACHED`). Sans limite (`null` : vélo, course, trail, séances v7 et v8), aucun
         * contrôle : la proposition reste exactement celle d'avant. Un ajout sans glucides ni eau (pastille) n'est pas
         * contrôlé.
         */
        private fun withinStopLimits(item: FuelItem): Boolean {
            val limits = targets.stopLimits ?: return true
            if (item.carbsGrams == 0.0 && item.waterMl == 0.0) return true
            val load = StopLoads.max(state.linesWith(item), limits.stops)
            return (limits.maxCarbsGrams?.let { load.carbsGrams <= it + EPSILON } ?: true) &&
                (limits.maxWaterMl?.let { load.waterMl <= it + EPSILON } ?: true)
        }

        /** Étape eau (avec estimation) : boissons, la plus grande d'abord. */
        private fun waterStep(comparable: (FuelItem, FuelItem) -> Boolean, preference: (FuelItem) -> Double) {
            if (!bounds.waterPlanned || allDrinks.isEmpty()) return
            val water = { state.totals().waterMl }
            state.fill(allDrinks, {
                it.waterMl
            }, water, bounds.waterTarget, true, waterStepCaps, comparable, preference)
        }

        /** Étape glucides : solides, puis boissons, puis un dernier ajout ; chaque solide essayé en premier. */
        private fun carbStep(comparable: (FuelItem, FuelItem) -> Boolean, preference: (FuelItem) -> Double) {
            val carbsTarget = bounds.carbsTarget
            if (carbsTarget <= 0.0 || carbItems.isEmpty()) return
            val carbsNow = { state.totals().carbsGrams }
            val preferFructose = targets.carbsGramsPerHour > parameters.singleTransporterGlucoseLimitGramsPerHour
            val carbOrder = compareBy<FuelItem>({ if (preferFructose && (it.fructoseRatio ?: 0.0) > 0.0) 0 else 1 })
                .thenBy { -it.carbsGrams }
                .thenBy { it.id }
            val solids = carbItems.filterNot { it.isDrink }.sortedWith(carbOrder)
            val drinks = carbItems.filter { it.isDrink }.sortedWith(carbOrder)

            // Solides d'abord, puis boissons si les solides ne suffisent pas (revue M2), sans dépassement ;
            // enfin un dernier ajout plus proche de la cible, toujours sous les plafonds. Entre produits
            // comparables, celui qui rapproche le sodium de la cible (BUG-042 : barre salée ou non).
            fun fillCarbs(order: List<FuelItem>) {
                fun fill(items: List<FuelItem>, overshoot: Boolean) = state.fill(items, {
                    it.carbsGrams
                }, carbsNow, carbsTarget, overshoot, carbStepCaps, comparable, preference)
                fill(order, false)
                fill(drinks, false)
                fill(order + drinks, true)
            }
            // BUG-030 : chaque solide est essayé en premier (fructose d'abord au-delà de 60 g/h) ; on garde le
            // plan le plus proche de la cible, puis le plus court, puis le premier essayé (déterministe).
            val withFructose = solids.filter { (it.fructoseRatio ?: 0.0) > 0.0 }
            val leads = if (preferFructose && withFructose.isNotEmpty()) withFructose else solids
            val start = state.save()
            var best: ProposalState.Saved? = null
            var bestScore = Double.MAX_VALUE to Double.MAX_VALUE
            for (lead in listOf<FuelItem?>(null) + leads) {
                state.restore(start)
                fillCarbs(if (lead == null) solids else listOf(lead) + (solids - lead))
                val score = abs(carbsTarget - carbsNow()) to state.units
                val better = score.first < bestScore.first - EPSILON ||
                    (abs(score.first - bestScore.first) <= EPSILON && score.second < bestScore.second)
                if (best == null || better) {
                    best = state.save()
                    bestScore = score
                }
            }
            best?.let(state::restore)
        }

        /** Étape sodium (avec estimation) : pastilles, la plus grosse d'abord. */
        private fun sodiumStep() {
            val sodiumTarget = bounds.sodiumTarget ?: return
            val largestFirst = capsules.sortedWith(compareBy({ -it.sodiumMg }, { it.id }))
            state.fill(largestFirst, { it.sodiumMg }, { state.totals().sodiumMg }, sodiumTarget, true, sodiumStepCaps)
        }

        /** Plan complet (eau, glucides, pastilles) avec une règle de choix ; état du plan obtenu. */
        fun compose(choice: Choice): ProposalState.Saved {
            state.restore(empty)
            val drinks = {
                when (choice.drink) {
                    DrinkChoice.USUAL -> waterStep(sameItem, noPreference)
                    DrinkChoice.SODIUM_AMONG_COMPARABLE -> waterStep(state::similar, sodiumGap)
                    DrinkChoice.ON_SODIUM -> waterStep(state::sameWater, sodiumGap)
                }
            }
            val carbs = {
                if (choice.solidsOnSodium) carbStep(state::similar, sodiumGap) else carbStep(sameItem, noPreference)
            }
            // BUG-082 : glucides d'abord, l'eau ensuite (la boisson ne doit pas faire sortir les glucides de la zone).
            if (choice.carbsFirst) {
                carbs()
                drinks()
            } else {
                drinks()
                carbs()
            }
            sodiumStep()
            return state.save()
        }

        /**
         * BUG-082 : si les glucides du plan [reference] (ordre habituel, eau d'abord) sortent de leur zone, essais
         * « glucides d'abord » ([carbsFirst]) ; sinon [reference] reste.
         */
        fun carbsFirstWhenCarbsOut(reference: ProposalState.Saved, blocked: BlockedSwap): ProposalState.Saved {
            state.restore(reference)
            if (!bounds.waterPlanned || allDrinks.isEmpty() ||
                inRange(state.totals().carbsGrams, bounds.carbsTarget, tolerance)
            ) {
                return reference
            }
            val chosen = carbsFirst(reference, sodiumGainRequired = false, blocked)
            state.restore(chosen)
            return chosen
        }

        /**
         * BUG-042 / BUG-067 / BUG-068 : le plan de l'ordre habituel (sans préférence sodium, celui d'avant BUG-042)
         * sert de référence ([reference]). Les essais avec préférence sodium (boisson, solides, ou les deux) ne le
         * remplacent que s'ils ne dégradent ni les glucides ni l'eau et que leur sodium est meilleur : entré dans la
         * zone de la jauge (− 20 % / + 10 %), ou plus proche de la cible hors de la zone. Dans la zone, tous les plans
         * se valent ; à sodium égal, le moins d'unités l'emporte, puis le premier essai (boisson salée avant solides
         * salés). Le sodium n'est donc jamais pire qu'avant, à glucides et eau égaux. Sans cible de sodium ou sans
         * favori salé, [reference] reste.
         */
        fun sodiumTrials(reference: ProposalState.Saved, blocked: BlockedSwap): ProposalState.Saved {
            state.restore(reference)
            val sodiumTarget = bounds.sodiumTarget
            if (sodiumTarget == null || !salty) return reference
            var chosen = reference
            val referenceTotals = state.totals()
            val referenceLimit = state.limitReached
            var bestScore = sodiumScore(referenceTotals, sodiumTarget)
            var bestUnits = state.units
            val drinkChoices = mutableListOf(DrinkChoice.SODIUM_AMONG_COMPARABLE)
            if (bounds.waterPlanned && allDrinks.size > 1) drinkChoices += DrinkChoice.ON_SODIUM
            val tries = drinkChoices.flatMap { listOf(Choice(it, true), Choice(it, false)) } +
                Choice(DrinkChoice.USUAL, true)
            for (choice in tries) {
                val saved = compose(choice)
                val t = state.totals()
                val othersKept = keepsCarbsAndWater(referenceTotals, t, bounds)
                // Décision du porteur (30/11/2026, D2) : la boisson choisie sur le sodium seul (eau salée à la place
                // d'une boisson sucrée) ne doit pas laisser plus de 2 solides par heure.
                val solidsKept = choice.drink != DrinkChoice.ON_SODIUM ||
                    solidsPerHourAllowed(solidUnits(state.lines()), bounds.hours)
                val limitKept = !state.limitReached || referenceLimit
                val score = sodiumScore(t, sodiumTarget)
                val better = score < bestScore - EPSILON ||
                    (abs(score - bestScore) <= EPSILON && state.units < bestUnits - EPSILON)
                // BUG-090 : seulement si l'essai contient vraiment une boisson salée (sinon, c'est l'eau plate et des
                // solides salés en plus qui sont écartés, et la raison dédiée parlerait d'une boisson salée absente).
                val swapBlocked = othersKept && !solidsKept && limitKept && saltyDrinkIn(state.lines())
                if (swapBlocked && score < bestScore - EPSILON) {
                    blocked.record(score, solidUnits(state.lines()))
                }
                if (othersKept && solidsKept && limitKept && better) {
                    bestScore = score
                    bestUnits = state.units
                    chosen = saved
                }
            }
            state.restore(chosen)
            return chosen
        }

        /**
         * BUG-084 : glucides dans leur zone mais sodium hors de la sienne (une boisson sucrée, même salée, à la place
         * de « eau + solide salé ») : les essais « glucides d'abord » sont aussi lancés, comparés au plan retenu
         * [reference], et un essai ne le remplace que s'il améliore le sodium sans rien dégrader (eau, glucides dans la
         * zone, stock, au plus 2 solides par heure ou pas plus qu'avant). Le plan n'est donc jamais moins bon qu'avant
         * BUG-084.
         */
        fun carbsFirstWhenSodiumOut(reference: ProposalState.Saved, blocked: BlockedSwap): ProposalState.Saved {
            state.restore(reference)
            val sodiumTarget = bounds.sodiumTarget
            val sodiumOut = sodiumTarget != null && sodiumScore(state.totals(), sodiumTarget) > EPSILON
            val needed = bounds.waterPlanned && allDrinks.isNotEmpty() && salty && sodiumOut &&
                inRange(state.totals().carbsGrams, bounds.carbsTarget, tolerance)
            if (!needed) return reference
            val chosen = carbsFirst(reference, sodiumGainRequired = true, blocked)
            state.restore(chosen)
            return chosen
        }

        /**
         * BUG-082 : essais « glucides d'abord, eau ensuite », comparés au plan de référence [reference] (eau d'abord),
         * dont les glucides sont hors de leur zone. Un essai n'est retenu que si ses glucides sont **dans** la zone,
         * sans éloigner l'eau de sa cible, sans dégrader le sodium (zone de la jauge, puis écart), sans atteindre une
         * limite que la référence n'atteignait pas, avec au plus 2 solides par heure (même règle que l'échange de
         * boisson de BUG-042, décision D2) ou pas plus de solides que la référence (BUG-083 : un seul solide sur moins
         * de 30 min). Le meilleur : sodium, puis le moins d'unités, puis le premier essayé. Sans essai retenu, la
         * référence reste.
         *
         * BUG-084 : avec [sodiumGainRequired], [reference] est le plan retenu après les essais BUG-042 (glucides dans
         * leur zone, sodium hors de la sienne) ; mêmes conditions, mais un essai n'est retenu que s'il **améliore** le
         * sodium ; à sodium égal, la référence reste.
         *
         * BUG-071 : un essai « boisson sur le sodium » qui améliorerait le sodium mais n'est écarté que par la règle
         * des solides est noté dans [blocked].
         */
        private fun carbsFirst(
            reference: ProposalState.Saved,
            sodiumGainRequired: Boolean,
            blocked: BlockedSwap
        ): ProposalState.Saved {
            fun sodium(totals: PlanTotals) = bounds.sodiumTarget?.let { sodiumScore(totals, it) } ?: 0.0

            state.restore(reference)
            val ref = state.totals()
            val refLimit = state.limitReached
            val refSolids = solidUnits(state.lines())
            var best = reference
            var bestScore: Pair<Double, Double>? = null
            val drinkChoices = listOf(DrinkChoice.USUAL, DrinkChoice.SODIUM_AMONG_COMPARABLE) +
                if (allDrinks.size > 1) listOf(DrinkChoice.ON_SODIUM) else emptyList()
            val tries = drinkChoices.flatMap { listOf(Choice(it, false, true), Choice(it, true, true)) }
            for (choice in tries) {
                val saved = compose(choice)
                val t = state.totals()
                val score = sodium(t) to state.units
                // D2 (BUG-042) : au plus 2 solides par heure, sauf si l'essai n'en a pas plus que la référence
                // (BUG-083).
                val solids = solidUnits(state.lines())
                val solidsKept = solids <= refSolids + EPSILON || solidsPerHourAllowed(solids, bounds.hours)
                val sodiumKept = if (sodiumGainRequired) {
                    score.first < sodium(ref) - EPSILON
                } else {
                    score.first <= sodium(ref) + EPSILON
                }
                val othersKept = inRange(t.carbsGrams, bounds.carbsTarget, tolerance) &&
                    abs(bounds.waterTarget - t.waterMl) <= abs(bounds.waterTarget - ref.waterMl) + EPSILON &&
                    (!state.limitReached || refLimit)
                // BUG-090 : un essai noté pour la raison dédiée contient vraiment une boisson salée.
                val swap = choice.drink == DrinkChoice.ON_SODIUM && saltyDrinkIn(state.lines())
                if (swap && othersKept && !solidsKept && score.first < sodium(ref) - EPSILON) {
                    blocked.record(score.first, solids)
                }
                val accepted = othersKept && sodiumKept && solidsKept
                val better = bestScore?.let { b ->
                    score.first < b.first - EPSILON ||
                        (abs(score.first - b.first) <= EPSILON && score.second < b.second)
                } ?: true
                if (accepted && better) {
                    best = saved
                    bestScore = score
                }
            }
            return best
        }
    }

    /**
     * BUG-042 : un essai garde les glucides et l'eau du plan de référence [reference] — glucides dans leur zone si la
     * référence y était, sinon pas plus loin de la cible ; eau pas plus loin de sa cible.
     */
    internal fun keepsCarbsAndWater(reference: PlanTotals, trial: PlanTotals, bounds: PlanBounds): Boolean {
        val tolerance = parameters.inRangeTolerance
        val carbsTarget = bounds.carbsTarget
        val carbsKept = if (inRange(reference.carbsGrams, carbsTarget, tolerance)) {
            inRange(trial.carbsGrams, carbsTarget, tolerance)
        } else {
            abs(carbsTarget - trial.carbsGrams) <= abs(carbsTarget - reference.carbsGrams) + EPSILON
        }
        val waterKept = abs(bounds.waterTarget - trial.waterMl) <= abs(bounds.waterTarget - reference.waterMl) + EPSILON
        return carbsKept && waterKept
    }

    /** Décision du porteur (30/11/2026, D2) : au plus 2 solides par heure ([solids] sur [hours] heures). */
    internal fun solidsPerHourAllowed(solids: Double, hours: Double): Boolean =
        solids / hours <= parameters.maxSolidsPerHourForDrinkSwap + EPSILON

    /**
     * Raisons de la proposition, établies sur le plan final [lines] (BUG-042 : le diagnostic doit être vrai), dans cet
     * ordre : cible de glucides au-delà de 120 g/h, eau, glucides, sodium, limite d'unités atteinte ([limitReached]).
     * [blocked] : essai « boisson choisie sur le sodium » écarté par la seule règle des solides (BUG-071).
     */
    internal fun proposalIssues(
        favorites: List<FuelItem>,
        targets: CompositionTargets,
        bounds: PlanBounds,
        lines: List<PlanLine>,
        limitReached: Boolean,
        blocked: BlockedSwap
    ): List<ProposalIssue> {
        val totals = totalsOf(lines)
        return listOfNotNull(
            ProposalIssue.CARB_TARGET_ABOVE_SOFT_CAP.takeIf {
                targets.carbsGramsPerHour > parameters.carbsSoftCapGramsPerHour
            },
            waterIssue(favorites, bounds, totals),
            carbIssue(favorites, bounds, totals),
            sodiumIssue(favorites, bounds, lines, totals, blocked),
            ProposalIssue.UNIT_LIMIT_REACHED.takeIf { limitReached }
        )
    }

    /**
     * Raison de l'eau. BUG-082 (décision du porteur, recette PO point 4) : effort trop court pour qu'une portion de
     * boisson tienne sous le plafond conseillé ⇒ raison neutre « bois selon ta soif », ni « eau sous la cible » ni
     * « aucune boisson en favori ».
     */
    private fun waterIssue(favorites: List<FuelItem>, bounds: PlanBounds, totals: PlanTotals): ProposalIssue? {
        if (!bounds.waterPlanned) return null
        val tolerance = parameters.inRangeTolerance
        return when {
            !bounds.drinkFits -> ProposalIssue.SHORT_EFFORT_DRINK_BY_THIRST
            favorites.none { it.isDrink } -> ProposalIssue.NO_DRINK_FAVORITE
            totals.waterMl < bounds.waterTarget * (1.0 - tolerance) - EPSILON -> ProposalIssue.WATER_TARGET_NOT_REACHED
            totals.waterMl > bounds.waterTarget * (1.0 + tolerance) + EPSILON -> ProposalIssue.WATER_ABOVE_TARGET
            else -> null
        }
    }

    /** Raison des glucides : aucun favori qui en apporte, ou plan hors de la zone. */
    private fun carbIssue(favorites: List<FuelItem>, bounds: PlanBounds, totals: PlanTotals): ProposalIssue? = when {
        !(bounds.carbsTarget > 0.0) -> null

        favorites.none { it.carbsGrams > 0.0 } -> ProposalIssue.NO_CARB_FAVORITE

        !inRange(totals.carbsGrams, bounds.carbsTarget, parameters.inRangeTolerance) ->
            ProposalIssue.CARB_TARGET_NOT_REACHED

        else -> null
    }

    /** Raison du sodium, quand le plan reste sous sa zone (− 20 %). */
    private fun sodiumIssue(
        favorites: List<FuelItem>,
        bounds: PlanBounds,
        lines: List<PlanLine>,
        totals: PlanTotals,
        blocked: BlockedSwap
    ): ProposalIssue? {
        val sodiumTarget = bounds.sodiumTarget ?: return null
        val below = totals.sodiumMg < sodiumTarget * (1.0 - parameters.sodiumLowerTolerance) - EPSILON
        if (!below) return null
        // BUG-070 : un favori salé ne compte que si une étape peut le proposer (boisson : étape eau ou boisson
        // sucrée à l'étape glucides ; aliment salé : cible de glucides ; pastille : toujours). BUG-082 : une boisson
        // n'est jamais proposable si sa portion ne tient pas sous le plafond conseillé.
        val usable = favorites.any { item ->
            val carbStep = item.carbsGrams > 0.0 && bounds.carbsTarget > 0.0
            item.sodiumMg > 0.0 && (
                item.isCapsule() ||
                    (item.isDrink && bounds.drinkFits && (bounds.waterPlanned || carbStep)) ||
                    (!item.isDrink && carbStep)
                )
        }
        // BUG-071 : une boisson choisie sur le sodium (eau salée à la place de la boisson sucrée) aurait rapproché le
        // sodium de la cible, mais demandait plus de solides que le plan retenu, au-delà de 2 par heure (D2).
        val swapBlocked = blocked.score < sodiumScore(totals, sodiumTarget) - EPSILON &&
            blocked.solids > solidUnits(lines) + EPSILON
        return when {
            favorites.none { it.sodiumMg > 0.0 } -> ProposalIssue.NO_SODIUM_FAVORITE
            usable && swapBlocked -> ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS
            usable -> ProposalIssue.SODIUM_TARGET_NOT_REACHED
            else -> ProposalIssue.SODIUM_FAVORITE_NOT_USABLE
        }
    }

    /** Pastille : produit sodé sans glucides ni eau (étape sodium). */
    private fun FuelItem.isCapsule(): Boolean = sodiumMg > 0.0 && carbsGrams == 0.0 && waterMl == 0.0

    /**
     * BUG-071 : essai « boisson choisie sur le sodium » écarté **seulement** par la règle des 2 solides par heure
     * (décision D2) alors qu'il aurait amélioré le sodium : sa note sodium ([sodiumScore], la meilleure de ces essais)
     * et le nombre de solides qu'il demandait. BUG-090 : seuls les essais qui contiennent une boisson salée sont notés.
     */
    internal class BlockedSwap {
        var score = Double.MAX_VALUE
            private set
        var solids = 0.0
            private set

        fun record(score: Double, solids: Double) {
            if (score < this.score) {
                this.score = score
                this.solids = solids
            }
        }
    }

    /**
     * Ticket 095 : cibles et plafonds d'une proposition, sur toute la durée [hours] (calculés par [bounds]).
     * - glucides : [carbsTarget], plafond 120 g/h × durée [carbsCap], [carbsUpper] = min(cible + 10 %, plafond) ;
     * - eau : [waterTarget] (0 sans estimation), [waterUpper] = min(cible + 10 %, plafond conseillé) ou 1 200 mL/h
     *   × durée sans estimation, plafond conseillé [waterCeiling] ; [waterPlanned] : étape eau menée (estimation et
     *   séance assez longue, ticket 028) ; [drinkFits] : une portion de boisson tient sous le plafond (BUG-082) ;
     * - sodium : [sodiumTarget] (null sans estimation), plafond 1 500 mg/h × durée [sodiumCap],
     *   [sodiumUpper] = min(cible + 10 %, plafond).
     */
    internal data class PlanBounds(
        val hours: Double,
        val carbsTarget: Double,
        val carbsCap: Double,
        val carbsUpper: Double,
        val waterTarget: Double,
        val waterUpper: Double,
        val waterCeiling: Double,
        val waterPlanned: Boolean,
        val drinkFits: Boolean,
        val sodiumTarget: Double?,
        val sodiumCap: Double,
        val sodiumUpper: Double
    )

    /** Résultat de [plan] : lignes, totaux, raisons et cibles utiles au diagnostic du stock (ticket 050). */
    private data class Planned(
        val lines: List<PlanLine>,
        val totals: PlanTotals,
        val issues: List<ProposalIssue>,
        val carbsTarget: Double,
        val waterTarget: Double,
        val sodiumTarget: Double?,
        val waterPlanned: Boolean
    )

    /** Pas d'ajout : 250 mL pour une boisson (ticket 028 ; ½ bidon avant, BUG-030), 1 unité sinon. */
    private fun stepOf(item: FuelItem): Double = if (item.isDrink) parameters.drinkStepMl / item.waterMl else 1.0

    /**
     * Ajouts comptés en pas ([stepOf]) ; [limits] : unités disponibles par favori (ticket 050), sans limite si absent.
     */
    internal inner class ProposalState(
        private val favorites: List<FuelItem>,
        private val maxUnits: Int,
        private val limits: Map<String, Double>
    ) {
        private val counts = LinkedHashMap<String, Int>().apply { favorites.forEach { put(it.id, 0) } }
        private var cachedTotals: PlanTotals? = null
        var units = 0.0
            private set
        var limitReached = false
            private set

        /** État sauvegardé, pour essayer plusieurs ordres à l'étape glucides. */
        inner class Saved(val counts: Map<String, Int>, val units: Double, val limitReached: Boolean)

        fun save() = Saved(counts.toMap(), units, limitReached)

        fun restore(saved: Saved) {
            counts.putAll(saved.counts)
            cachedTotals = null
            units = saved.units
            limitReached = saved.limitReached
        }

        fun stepOf(item: FuelItem): Double = this@PlanComposer.stepOf(item)

        /** Un pas de plus de [item] reste dans son stock (ticket 050) ; toujours vrai sans limite. */
        fun inStock(item: FuelItem): Boolean = limits[item.id]?.let { limit ->
            (counts.getValue(item.id) + 1) * stepOf(item) <= limit + EPSILON
        } ?: true

        fun lines(): List<PlanLine> = favorites.mapNotNull { item ->
            val count = counts.getValue(item.id)
            if (count > 0) PlanLine(item, count * stepOf(item)) else null
        }

        /** Lignes du plan avec un pas de plus de [added] (BUG-209 : contrôle par arrêt avant l'ajout). */
        fun linesWith(added: FuelItem): List<PlanLine> = favorites.mapNotNull { item ->
            val count = counts.getValue(item.id) + if (item.id == added.id) 1 else 0
            if (count > 0) PlanLine(item, count * stepOf(item)) else null
        }

        /**
         * Totaux du plan en cours, gardés en mémoire jusqu'au prochain changement de [counts] (ticket 055 : les plafonds
         * les relisent pour chaque candidat ; le résultat est identique, le calcul plus léger).
         */
        fun totals(): PlanTotals = cachedTotals ?: totalsOf(lines()).also { cachedTotals = it }

        /** Glucides et eau par pas comparables à ± 10 % : deux produits interchangeables (BUG-042). */
        fun similar(a: FuelItem, b: FuelItem): Boolean =
            close(a.carbsGrams * stepOf(a), b.carbsGrams * stepOf(b)) && sameWater(a, b)

        /** Eau par pas comparable à ± 10 % (toujours vrai entre deux boissons : pas de 250 mL). */
        fun sameWater(a: FuelItem, b: FuelItem): Boolean = close(a.waterMl * stepOf(a), b.waterMl * stepOf(b))

        private fun close(x: Double, y: Double) = abs(x - y) <= parameters.inRangeTolerance * maxOf(x, y) + EPSILON

        /**
         * Ajoute des unités tant que [current] est sous la cible − 10 % : la plus grosse unité qui respecte
         * [withinCaps] d'abord ; si aucune ne convient et [allowOvershoot], une seule unité de plus si elle rapproche
         * de la cible — elle aussi sous les plafonds. Parmi les produits [comparable] à celui retenu, celui de plus
         * petite [preference] l'emporte (BUG-042 : écart au sodium cible) ; à égalité, l'ordre de [candidates].
         */
        fun fill(
            candidates: List<FuelItem>,
            value: (FuelItem) -> Double,
            current: () -> Double,
            target: Double,
            allowOvershoot: Boolean,
            withinCaps: (FuelItem) -> Boolean,
            comparable: (FuelItem, FuelItem) -> Boolean = { a, b -> a == b },
            preference: (FuelItem) -> Double = { 0.0 }
        ) {
            val perUnit = value
            val value: (FuelItem) -> Double = { perUnit(it) * stepOf(it) }
            val usable = candidates.filter { value(it) > 0.0 }
            val lower = target * (1.0 - parameters.inRangeTolerance)
            val upper = target * (1.0 + parameters.inRangeTolerance)
            fun zone(total: Double) = when {
                total < lower - EPSILON -> -1
                total > upper + EPSILON -> 1
                else -> 0
            }

            // BUG-069 : un produit comparable ne remplace le choix habituel que s'il laisse le total dans la même
            // zone (sous / dans / au-dessus de la cible) ; sinon le choix habituel est gardé.
            fun preferred(options: List<FuelItem>, now: Double): FuelItem? = options.firstOrNull()?.let { reference ->
                val referenceZone = zone(now + value(reference))
                options
                    .filter { comparable(reference, it) && zone(now + value(it)) == referenceZone }
                    .minByOrNull(preference)
            }
            while (current() < lower - EPSILON) {
                if (units >= maxUnits - EPSILON) {
                    limitReached = true
                    return
                }
                val now = current()
                // Ticket 050 : un favori dont le stock est épuisé n'est plus candidat ; les autres complètent.
                val allowed = usable.filter { withinCaps(it) && inStock(it) }
                val fit = preferred(allowed.filter { now + value(it) <= upper + EPSILON }, now)
                val gap = { item: FuelItem -> abs(target - (now + value(item))) }
                val closer = preferred(allowed.filter { gap(it) < abs(target - now) }.sortedBy(gap), now)
                val pick = fit ?: if (allowOvershoot) closer else null
                if (pick == null) return
                if (units + stepOf(pick) > maxUnits + EPSILON) {
                    limitReached = true
                    return
                }
                counts[pick.id] = counts.getValue(pick.id) + 1
                cachedTotals = null
                units += stepOf(pick)
                if (fit == null) return
            }
        }
    }

    private fun evaluateValid(lines: List<PlanLine>, targets: CompositionTargets): PlanEvaluation {
        val hours = targets.durationHours
        val totals = totalsOf(lines)
        val perHour = totals.perHour(hours)
        val tolerance = parameters.inRangeTolerance
        val hydration = targets.hydration

        val carbsTarget = targets.carbsGramsPerHour * hours
        val gauges = mutableListOf(gauge(Nutrient.CARBS, totals.carbsGrams, carbsTarget, tolerance))
        val warnings = mutableListOf<WarningCode>()
        if (hydration != null) {
            val water = gauge(Nutrient.WATER, totals.waterMl, hydration.values.waterMlPerHour * hours, tolerance)
            gauges += if (totals.waterMl <= EPSILON && drinkByThirst(hours, hydration)) {
                water.copy(status = GaugeStatus.BY_THIRST)
            } else {
                water
            }
            // Décision du porteur (30/11/2026, BUG-042) : zone du sodium élargie vers le bas (− 20 % / + 10 %).
            gauges += gauge(
                Nutrient.SODIUM,
                totals.sodiumMg,
                hydration.values.sodiumMgPerHour * hours,
                tolerance,
                parameters.sodiumLowerTolerance
            )
            when (val check = HydrationPlanChecker.check(hydration, perHour.waterMl, perHour.sodiumMg)) {
                is EngineResult.Success -> warnings += check.value

                // Entrées déjà validées (finies, ≥ 0) : un refus serait une erreur de programmation.
                is EngineResult.Invalid -> error("plan rates rejected by HydrationPlanChecker: ${check.errors}")
            }
        } else {
            // Sans estimation, garde-fous génériques (revue 006, B2 / BUG-008).
            if (perHour.waterMl > parameters.fallbackMaxWaterMlPerHour + EPSILON) {
                warnings += WarningCode.PLANNED_WATER_ABOVE_MAX_WITHOUT_ESTIMATE
            }
            if (perHour.sodiumMg > parameters.fallbackMaxSodiumMgPerHour + EPSILON) {
                warnings += WarningCode.PLANNED_SODIUM_ABOVE_MAX
            }
        }
        val glucoseLimit = parameters.singleTransporterGlucoseLimitGramsPerHour
        if (perHour.glucoseGrams >
            glucoseLimit + EPSILON
        ) {
            warnings += WarningCode.GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT
        }
        // BUG-172 : avec le plafond de la séance, alerte au-delà de min(120 g/h, ce plafond) + 10 % (zone de la
        // jauge) ; sans lui (séance enregistrée avant), au-delà de 120 g/h comme avant.
        val sessionCap = targets.sessionCarbsSoftCapGramsPerHour
        val carbsCap = sessionCap?.let { minOf(parameters.carbsSoftCapGramsPerHour, it) }
            ?: parameters.carbsSoftCapGramsPerHour
        val carbsAlertThreshold = if (sessionCap != null) carbsCap * (1.0 + tolerance) else carbsCap
        if (perHour.carbsGrams > carbsAlertThreshold + EPSILON) warnings += WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP

        val itemWarnings = mutableListOf<ItemWarning>()
        for (item in lines.map { it.item }.filter { it.isDrink }) {
            val carbsPerLiter = item.carbsGrams / item.waterMl * ML_PER_LITER
            val sodiumPerLiter = item.sodiumMg / item.waterMl * ML_PER_LITER
            if (carbsPerLiter > parameters.drinkHighCarbGramsPerLiter + EPSILON) {
                itemWarnings += ItemWarning(item.id, WarningCode.DRINK_CARB_CONCENTRATION_HIGH)
            }
            if (sodiumPerLiter > parameters.drinkHighSodiumMgPerLiter + EPSILON) {
                itemWarnings += ItemWarning(item.id, WarningCode.DRINK_SODIUM_CONCENTRATION_HIGH)
            }
        }
        val assumptions = listOfNotNull(AssumptionCode.CARB_TYPE_UNKNOWN.takeIf { totals.unknownTypeCarbsGrams > 0.0 })

        return PlanEvaluation(
            lines = lines,
            totals = totals,
            perHour = perHour,
            gauges = gauges.toList(),
            warnings = warnings.toList(),
            itemWarnings = itemWarnings.toList(),
            assumptions = assumptions,
            engineVersion = ENGINE_VERSION,
            parameters = parameters,
            carbsSoftCapGramsPerHour = carbsCap
        )
    }

    /**
     * BUG-082 (décision du porteur, recette PO point 4) : aucune boisson n'est attendue — effort trop court pour
     * qu'une portion (`drinkStepMl`) tienne sous le plafond conseillé de la séance, ou sortie courte selon les
     * paramètres de la séance (`minDrinkPlanMinutes`, version 5). Jauge Eau neutre ([GaugeStatus.BY_THIRST]).
     */
    private fun drinkByThirst(hours: Double, hydration: HydrationResult): Boolean {
        // BUG-201 (ticket 084-g) : séance sans prise pendant ⇒ plafond 0, donc « selon ta soif » sans boisson prévue.
        val ceiling = hydration.waterCeilingMlPerHour()
        val short = hours * MINUTES_PER_HOUR < parameters.minDrinkPlanMinutes - EPSILON
        return short || parameters.drinkStepMl > ceiling * hours + EPSILON
    }

    private fun totalsOf(lines: List<PlanLine>): PlanTotals {
        var carbs = 0.0
        var water = 0.0
        var sodium = 0.0
        var fructose = 0.0
        var unknown = 0.0
        for ((item, quantity) in lines) {
            val itemCarbs = item.carbsGrams * quantity
            carbs += itemCarbs
            water += item.waterMl * quantity
            sodium += item.sodiumMg * quantity
            val ratio = item.fructoseRatio
            if (ratio == null) unknown += itemCarbs else fructose += itemCarbs * ratio / (1.0 + ratio)
        }
        return PlanTotals(carbs, water, sodium, fructose, carbs - fructose, unknown)
    }

    private fun gauge(
        nutrient: Nutrient,
        planned: Double,
        target: Double,
        tolerance: Double,
        lowerTolerance: Double = tolerance
    ): NutrientGauge {
        if (target == 0.0) {
            val status = if (planned == 0.0) GaugeStatus.IN_RANGE else GaugeStatus.ABOVE
            return NutrientGauge(nutrient, planned, target, null, status)
        }
        val ratio = planned / target
        val status = when {
            ratio < 1.0 - lowerTolerance - EPSILON -> GaugeStatus.BELOW
            ratio > 1.0 + tolerance + EPSILON -> GaugeStatus.ABOVE
            else -> GaugeStatus.IN_RANGE
        }
        return NutrientGauge(nutrient, planned, target, ratio, status)
    }

    private fun inRange(value: Double, target: Double, tolerance: Double, lowerTolerance: Double = tolerance) =
        value >= target * (1.0 - lowerTolerance) - EPSILON && value <= target * (1.0 + tolerance) + EPSILON

    /**
     * Note du sodium d'un plan (plus petit = meilleur) : 0 dans la zone de la jauge (− 20 % / + 10 %), sinon l'écart
     * à [target] (BUG-042).
     */
    private fun sodiumScore(totals: PlanTotals, target: Double): Double {
        val inBand = inRange(totals.sodiumMg, target, parameters.inRangeTolerance, parameters.sodiumLowerTolerance)
        return if (inBand) 0.0 else abs(target - totals.sodiumMg)
    }

    /** BUG-090 : le plan contient une boisson qui apporte du sodium. */
    private fun saltyDrinkIn(lines: List<PlanLine>): Boolean = lines.any { it.item.isDrink && it.item.sodiumMg > 0.0 }

    /** Unités d'aliments solides apportant des glucides (gels, barres), hors pastilles et boissons. */
    private fun solidUnits(lines: List<PlanLine>): Double =
        lines.filter { !it.item.isDrink && it.item.carbsGrams > 0.0 }.sumOf { it.quantity }

    /** Choix de la boisson dans un essai de [proposePlan] (BUG-042). */
    internal enum class DrinkChoice {
        /** Ordre habituel, sans préférence sodium (plan d'avant BUG-042). */
        USUAL,

        /** Parmi les boissons comparables (glucides et eau à ± 10 % par pas), la plus proche du sodium cible. */
        SODIUM_AMONG_COMPARABLE,

        /** Boisson choisie sur le sodium seul (ex. eau salée sans glucides). */
        ON_SODIUM
    }

    /**
     * Un essai : choix de la boisson ; [solidsOnSodium] : solides comparables départagés par le sodium ;
     * [carbsFirst] : glucides composés avant l'eau (BUG-082).
     */
    internal data class Choice(val drink: DrinkChoice, val solidsOnSodium: Boolean, val carbsFirst: Boolean = false)

    private fun validateTargets(targets: CompositionTargets): List<InputError> {
        val errors = mutableListOf<InputError>()
        val hours = targets.durationHours
        when {
            !(hours > 0.0) -> errors += InputError.DURATION_NOT_POSITIVE
            hours < parameters.minDurationHours -> errors += InputError.DURATION_TOO_SHORT
            !(hours <= parameters.maxDurationHours) -> errors += InputError.DURATION_TOO_LONG
        }
        val carbs = targets.carbsGramsPerHour
        val sessionCap = targets.sessionCarbsSoftCapGramsPerHour
        val badSessionCap = sessionCap != null && !(sessionCap > 0.0 && sessionCap.isFinite())
        if (!(carbs >= 0.0 && carbs <= parameters.maxTargetCarbsGramsPerHour) || badSessionCap) {
            errors += InputError.TARGET_CARBS_OUT_OF_RANGE
        }
        val hydration = targets.hydration
        val mismatch = hydration != null &&
            !(abs(hydration.conditions.durationHours - hours) <= parameters.durationMatchTolerance)
        if (mismatch) errors += InputError.TARGET_DURATION_MISMATCH
        return errors
    }

    private fun validateItems(items: List<FuelItem>): List<InputError> {
        val errors = mutableListOf<InputError>()
        fun outside(value: Double, max: Double) = !(value >= 0.0 && value <= max)
        if (items.any { it.id.isBlank() }) errors += InputError.ITEM_ID_BLANK
        if (items.map { it.id }.distinct().size != items.size) errors += InputError.ITEM_ID_DUPLICATE
        val badCarbs = items.any { outside(it.carbsGrams, parameters.maxItemCarbsGrams) }
        val badSodium = items.any { outside(it.sodiumMg, parameters.maxItemSodiumMg) }
        val badWater = items.any { outside(it.waterMl, parameters.maxItemWaterMl) }
        val maxRatio = parameters.maxItemFructoseRatio
        val badRatio = items.any { item -> item.fructoseRatio?.let { outside(it, maxRatio) } == true }
        if (badCarbs) errors += InputError.ITEM_CARBS_OUT_OF_RANGE
        if (badSodium) errors += InputError.ITEM_SODIUM_OUT_OF_RANGE
        if (badWater) errors += InputError.ITEM_WATER_OUT_OF_RANGE
        if (badRatio) errors += InputError.FRUCTOSE_RATIO_OUT_OF_RANGE
        return errors
    }

    private companion object {
        const val ML_PER_LITER = 1_000.0
        const val EPSILON = 1e-9

        const val MINUTES_PER_HOUR = 60.0

        /**
         * Identifiant de l'eau plate fictive du ticket 055 (jamais proposée ni affichée). Son premier caractère, le
         * plus grand possible, la range après tout favori de même volume (BUG-093).
         */
        const val PLAIN_WATER_PROBE_ID = "￿plain-water-probe"

        /** Volume de l'eau plate fictive (BUG-093) : la bouteille la plus courante, 500 mL. */
        const val PLAIN_WATER_PROBE_ML = 500.0

        /** Baisse minimale de l'écart à la zone pour qu'une jauge compte dans le conseil 055 (porteur, 01/12/2026). */
        const val MIN_ADVICE_GAIN = 0.25
    }
}
