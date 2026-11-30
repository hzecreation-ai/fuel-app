package app.fuel.engine.composition

import app.fuel.engine.AssumptionCode
import app.fuel.engine.CompositionParameters
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.engine.hydration.HydrationPlanChecker
import kotlin.math.abs

/**
 * Composition du ravito (RAV-2, architecture §6.5) : évaluation d'un plan (jauges, contrôles) et proposition
 * automatique déterministe à partir des favoris. Fonctions pures, sans dépendance à `:data`.
 *
 * Contrôles de [evaluate] :
 * - jauges glucides / eau / sodium : `BELOW` / `IN_RANGE` (± 10 %) / `ABOVE` (RAV-2 CA1) ;
 * - avec une estimation hydratation : eau et sodium du plan via [HydrationPlanChecker] ; sans estimation : eau
 *   au-delà de 1 200 mL/h (`PLANNED_WATER_ABOVE_MAX_WITHOUT_ESTIMATE`) et sodium au-delà de 1 500 mg/h ;
 * - glucose (glucides hors fructose, type inconnu compris) > 60 g/h ⇒ fructose nécessaire ;
 * - glucides > 120 g/h ; boisson > 80 g/L de glucides ou > 1 500 mg/L de sodium (par produit).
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
     * 1. Eau (avec estimation) : boissons, la plus grande d'abord ; sautée pour une sortie courte (< 60 min,
     *    ticket 028 : pas de boisson imposée).
     * 2. Glucides : produits sans eau, puis boissons si les solides ne suffisent pas ; au-delà de 60 g/h, les
     *    produits contenant du fructose passent en premier ; enfin un dernier ajout permis s'il rapproche de la
     *    cible **sans dépasser les plafonds**.
     * 3. Sodium (avec estimation) : produits sodés sans glucides ni eau (pastilles), même règle.
     * Unités entières pour les solides, pas de 250 mL pour les boissons (ticket 028) ; chaque solide est essayé
     * en premier à l'étape glucides.
     *
     * BUG-042 : aux étapes eau et glucides, entre produits comparables (glucides et eau par pas à ± 10 %), celui qui
     * rapproche le sodium du plan de la cible l'emporte (boisson salée, barre salée). Un second essai choisit la
     * boisson sur le sodium seul ; il n'est gardé que s'il rapproche le sodium sans éloigner l'eau ni sortir les
     * glucides de la cible. Les raisons d'échec, établies sur le plan final, sont dans [PlanProposal.issues].
     */
    fun proposePlan(favorites: List<FuelItem>, targets: CompositionTargets): EngineResult<PlanProposal> {
        val errors = (validateTargets(targets) + validateItems(favorites)).distinct()
        if (errors.isNotEmpty()) return EngineResult.Invalid(errors)

        val ordered = favorites.sortedBy { it.id }
        val state = ProposalState(favorites, parameters.maxProposalUnits)
        val issues = mutableListOf<ProposalIssue>()
        val hours = targets.durationHours
        val tolerance = parameters.inRangeTolerance
        val hydration = targets.hydration

        val carbsTarget = targets.carbsGramsPerHour * hours
        val carbsCap = parameters.carbsSoftCapGramsPerHour * hours
        val carbsUpper = minOf(carbsTarget * (1.0 + tolerance), carbsCap)
        if (targets.carbsGramsPerHour > parameters.carbsSoftCapGramsPerHour) {
            issues += ProposalIssue.CARB_TARGET_ABOVE_SOFT_CAP
        }
        val sodiumCap = (hydration?.parameters?.maxSodiumMgPerHour ?: parameters.fallbackMaxSodiumMgPerHour) * hours
        val waterUpper: Double
        val waterCeiling: Double
        val sodiumUpper: Double
        if (hydration != null) {
            val ceiling = requireNotNull(hydration.step(StepId.WATER_CEILING)) { "hydration has no water ceiling" }
            waterCeiling = ceiling * hours
            waterUpper = minOf(hydration.values.waterMlPerHour * hours * (1.0 + tolerance), waterCeiling)
            sodiumUpper = minOf(hydration.values.sodiumMgPerHour * hours * (1.0 + tolerance), sodiumCap)
        } else {
            waterUpper = parameters.fallbackMaxWaterMlPerHour * hours
            waterCeiling = waterUpper
            sodiumUpper = sodiumCap
        }
        // Aucun ajout ne doit faire dépasser un plafond : contrôle commun à toutes les étapes, y compris le dernier
        // ajout (un nutriment que l'ajout n'apporte pas n'est pas contrôlé). Eau : ≤ cible + 10 % et plafond
        // conseillé ; à l'étape eau seulement, le dernier ajout peut dépasser la cible + 10 % s'il s'en rapproche,
        // jamais le plafond conseillé (BUG-030). Glucides : ≤ cible + 10 % à l'étape eau (les boissons ne doivent pas
        // déborder la cible), ≤ 120 g/h ensuite. Sodium : ≤ cible + 10 % aux étapes eau et sodium, ≤ 1 500 mg/h à
        // l'étape glucides (gels et barres salés).
        fun caps(carbsLimit: Double, sodiumLimit: Double, waterLimit: Double = waterUpper): (FuelItem) -> Boolean =
            { item ->
                val t = state.totals()
                val q = state.stepOf(item)
                fun ok(added: Double, total: Double, limit: Double) = added == 0.0 || total + added <= limit + EPSILON
                ok(item.carbsGrams * q, t.carbsGrams, carbsLimit) &&
                    ok(item.waterMl * q, t.waterMl, waterLimit) &&
                    ok(item.sodiumMg * q, t.sodiumMg, sodiumLimit)
            }
        val waterStepCaps = caps(carbsUpper, sodiumUpper, waterCeiling)
        val carbStepCaps = caps(carbsCap, sodiumCap)
        val sodiumStepCaps = caps(carbsCap, sodiumUpper)

        val sodiumTarget = hydration?.let { it.values.sodiumMgPerHour * hours }
        // BUG-042 : entre deux produits comparables, celui qui rapproche le sodium du plan de la cible (sans
        // estimation hydratation, pas de cible : l'ordre habituel est gardé).
        val sodiumGap: (FuelItem) -> Double = { item ->
            if (sodiumTarget == null) {
                0.0
            } else {
                abs(sodiumTarget - (state.totals().sodiumMg + item.sodiumMg * state.stepOf(item)))
            }
        }

        // Ticket 028, CA5 : sortie courte, pas de boisson imposée (on boit selon la soif) — étape eau sautée.
        val shortSession = hours * MINUTES_PER_HOUR < parameters.minDrinkPlanMinutes - EPSILON
        val waterPlanned = hydration != null && !shortSession
        val waterTarget = hydration?.let { it.values.waterMlPerHour * hours } ?: 0.0
        val allDrinks = ordered.filter { it.isDrink }.sortedWith(compareBy({ -it.waterMl }, { it.id }))

        fun waterStep(comparable: (FuelItem, FuelItem) -> Boolean) {
            if (!waterPlanned || allDrinks.isEmpty()) return
            val water = { state.totals().waterMl }
            state.fill(allDrinks, { it.waterMl }, water, waterTarget, true, waterStepCaps, comparable, sodiumGap)
        }

        val carbItems = ordered.filter { it.carbsGrams > 0.0 }
        val carbsNow = { state.totals().carbsGrams }
        fun carbStep() {
            if (carbsTarget <= 0.0 || carbItems.isEmpty()) return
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
                fun fill(items: List<FuelItem>, overshoot: Boolean) = state.fill(
                    items,
                    { it.carbsGrams },
                    carbsNow,
                    carbsTarget,
                    overshoot,
                    carbStepCaps,
                    state::similar,
                    sodiumGap
                )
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

        // Sodium (avec estimation) : pastilles (produits sodés sans glucides ni eau), la plus grosse d'abord.
        fun sodiumStep() {
            if (sodiumTarget == null) return
            val salty = ordered
                .filter { it.sodiumMg > 0.0 && it.carbsGrams == 0.0 && it.waterMl == 0.0 }
                .sortedWith(compareBy({ -it.sodiumMg }, { it.id }))
            state.fill(salty, { it.sodiumMg }, { state.totals().sodiumMg }, sodiumTarget, true, sodiumStepCaps)
        }

        val empty = state.save()
        fun compose(drinkComparable: (FuelItem, FuelItem) -> Boolean) {
            state.restore(empty)
            waterStep(drinkComparable)
            carbStep()
            sodiumStep()
        }

        // BUG-042 : à l'étape eau, une boisson n'en remplace une autre que si glucides et eau par 250 mL sont
        // comparables (± 10 %). Second essai : la boisson est choisie sur le sodium seul (ex. eau salée sans
        // glucides) ; gardé seulement s'il rapproche le sodium de la cible sans éloigner l'eau ni sortir les
        // glucides de la cible (les solides compensent alors les glucides de la boisson).
        compose(state::similar)
        if (sodiumTarget != null && waterPlanned && allDrinks.size > 1) {
            val first = state.save()
            val a = state.totals()
            compose(state::sameWater)
            val b = state.totals()
            val carbsKept = inRange(b.carbsGrams, carbsTarget, tolerance) ||
                abs(carbsTarget - b.carbsGrams) <= abs(carbsTarget - a.carbsGrams) + EPSILON
            val keep = (!state.limitReached || first.limitReached) && carbsKept &&
                abs(sodiumTarget - b.sodiumMg) < abs(sodiumTarget - a.sodiumMg) - EPSILON &&
                abs(waterTarget - b.waterMl) <= abs(waterTarget - a.waterMl) + EPSILON
            if (!keep) state.restore(first)
        }

        // Raisons, établies sur le plan final (BUG-042 : le diagnostic doit être vrai).
        val totals = state.totals()
        if (waterPlanned) {
            when {
                allDrinks.isEmpty() -> issues += ProposalIssue.NO_DRINK_FAVORITE

                totals.waterMl < waterTarget * (1.0 - tolerance) - EPSILON ->
                    issues += ProposalIssue.WATER_TARGET_NOT_REACHED

                totals.waterMl > waterTarget * (1.0 + tolerance) + EPSILON -> issues += ProposalIssue.WATER_ABOVE_TARGET
            }
        }
        if (carbsTarget > 0.0) {
            if (carbItems.isEmpty()) {
                issues += ProposalIssue.NO_CARB_FAVORITE
            } else if (!inRange(totals.carbsGrams, carbsTarget, tolerance)) {
                issues += ProposalIssue.CARB_TARGET_NOT_REACHED
            }
        }
        if (sodiumTarget != null && totals.sodiumMg < sodiumTarget * (1.0 - tolerance) - EPSILON) {
            issues += if (favorites.none { it.sodiumMg > 0.0 }) {
                ProposalIssue.NO_SODIUM_FAVORITE
            } else {
                ProposalIssue.SODIUM_TARGET_NOT_REACHED
            }
        }
        if (state.limitReached) issues += ProposalIssue.UNIT_LIMIT_REACHED

        val lines = state.lines()
        return EngineResult.Success(PlanProposal(lines, evaluateValid(lines, targets), issues.toList()))
    }

    /** Ajouts comptés en pas : 250 mL pour une boisson (ticket 028 ; ½ bidon avant, BUG-030), 1 unité sinon. */
    private inner class ProposalState(private val favorites: List<FuelItem>, private val maxUnits: Int) {
        private val counts = LinkedHashMap<String, Int>().apply { favorites.forEach { put(it.id, 0) } }
        var units = 0.0
            private set
        var limitReached = false
            private set

        /** État sauvegardé, pour essayer plusieurs ordres à l'étape glucides. */
        inner class Saved(val counts: Map<String, Int>, val units: Double, val limitReached: Boolean)

        fun save() = Saved(counts.toMap(), units, limitReached)

        fun restore(saved: Saved) {
            counts.putAll(saved.counts)
            units = saved.units
            limitReached = saved.limitReached
        }

        fun stepOf(item: FuelItem): Double = if (item.isDrink) parameters.drinkStepMl / item.waterMl else 1.0

        fun lines(): List<PlanLine> = favorites.mapNotNull { item ->
            val count = counts.getValue(item.id)
            if (count > 0) PlanLine(item, count * stepOf(item)) else null
        }

        fun totals(): PlanTotals = totalsOf(lines())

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
            fun preferred(options: List<FuelItem>): FuelItem? = options.firstOrNull()?.let { reference ->
                options.filter { comparable(reference, it) }.minByOrNull(preference)
            }
            while (current() < lower - EPSILON) {
                if (units >= maxUnits - EPSILON) {
                    limitReached = true
                    return
                }
                val now = current()
                val allowed = usable.filter(withinCaps)
                val fit = preferred(allowed.filter { now + value(it) <= upper + EPSILON })
                val gap = { item: FuelItem -> abs(target - (now + value(item))) }
                val closer = preferred(allowed.filter { gap(it) < abs(target - now) }.sortedBy(gap))
                val pick = fit ?: if (allowOvershoot) closer else null
                if (pick == null) return
                if (units + stepOf(pick) > maxUnits + EPSILON) {
                    limitReached = true
                    return
                }
                counts[pick.id] = counts.getValue(pick.id) + 1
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
            gauges += gauge(Nutrient.WATER, totals.waterMl, hydration.values.waterMlPerHour * hours, tolerance)
            gauges += gauge(Nutrient.SODIUM, totals.sodiumMg, hydration.values.sodiumMgPerHour * hours, tolerance)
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
        val carbsCap = parameters.carbsSoftCapGramsPerHour
        if (perHour.carbsGrams > carbsCap + EPSILON) warnings += WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP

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
            parameters = parameters
        )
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

    private fun gauge(nutrient: Nutrient, planned: Double, target: Double, tolerance: Double): NutrientGauge {
        if (target == 0.0) {
            val status = if (planned == 0.0) GaugeStatus.IN_RANGE else GaugeStatus.ABOVE
            return NutrientGauge(nutrient, planned, target, null, status)
        }
        val ratio = planned / target
        val status = when {
            ratio < 1.0 - tolerance - EPSILON -> GaugeStatus.BELOW
            ratio > 1.0 + tolerance + EPSILON -> GaugeStatus.ABOVE
            else -> GaugeStatus.IN_RANGE
        }
        return NutrientGauge(nutrient, planned, target, ratio, status)
    }

    private fun inRange(value: Double, target: Double, tolerance: Double): Boolean =
        value >= target * (1.0 - tolerance) - EPSILON && value <= target * (1.0 + tolerance) + EPSILON

    private fun validateTargets(targets: CompositionTargets): List<InputError> {
        val errors = mutableListOf<InputError>()
        val hours = targets.durationHours
        when {
            !(hours > 0.0) -> errors += InputError.DURATION_NOT_POSITIVE
            hours < parameters.minDurationHours -> errors += InputError.DURATION_TOO_SHORT
            !(hours <= parameters.maxDurationHours) -> errors += InputError.DURATION_TOO_LONG
        }
        val carbs = targets.carbsGramsPerHour
        if (!(carbs >= 0.0 && carbs <= parameters.maxTargetCarbsGramsPerHour)) {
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
    }
}
