package app.fuel.engine.schedule

import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import kotlin.math.abs
import kotlin.math.floor

/**
 * Une prise : à [atMinutes] du départ (temps de séance, hors pauses), les [portions] à prendre ensemble — manger et
 * boire au même instant sont fusionnés (ticket 007). [index] : numéro de la prise, de 1 à n, dans l'ordre du temps.
 */
data class ScheduledIntake(
    val index: Int,
    val atMinutes: Double,
    val portions: List<PlanLine>,
    val label: String,
    val carbsGrams: Double,
    val waterMl: Double,
    val sodiumMg: Double
)

/**
 * Échéancier des prises (RAV-4) — API de l'écran échéancier (ticket 014) et des rappels (ticket 015).
 *
 * @property unplaced produits (ou parts de produits) sans créneau autorisé ; signalés par `ITEMS_NOT_SCHEDULED`.
 * @property names noms d'affichage fournis par l'appli (conservés pour recalculer les libellés après édition).
 */
data class IntakeSchedule(
    val durationMinutes: Double,
    val intervalMinutes: Double,
    val intakes: List<ScheduledIntake>,
    val unplaced: List<PlanLine>,
    val carbsGrams: Double,
    val waterMl: Double,
    val sodiumMg: Double,
    val warnings: List<WarningCode>,
    val names: Map<String, String>,
    val engineVersion: Int,
    val parameters: ScheduleParameters
) {
    /**
     * Prise hors de la fenêtre des prises (RAV-4 CA2) : dans les minutes interdites du début
     * ([ScheduleParameters.noCarbFirstMinutes]) ou de la fin ([ScheduleParameters.noCarbLastMinutes]). Vaut pour une
     * prise de glucides ; pour **toute** prise si [ScheduleParameters.windowsApplyToAllIntakes] (sport sans piste
     * « boire en continu », natation : chaque prise est un arrêt ; relecture PO du 084-g, Q2, ticket 084-j). Règle
     * unique de `INTAKE_IN_NO_CARB_WINDOW` et du repère de la ligne dans l'appli.
     */
    fun outsideIntakeWindow(intake: ScheduledIntake): Boolean =
        IntakeScheduler.outsideIntakeWindow(parameters, intake, durationMinutes)

    /**
     * Grosse prise d'un coup (ticket 119, moteur v9) : glucides au-delà de [ScheduleParameters.largeIntakeCarbsGrams]
     * **ou** eau au-delà de [ScheduleParameters.largeIntakeWaterMl] (seuils nuls : jamais ; vélo, course, trail). Règle
     * unique de `LARGE_INTAKE` et du repère de la ligne dans l'appli.
     */
    fun largeIntake(intake: ScheduledIntake): Boolean = largeCarbsIntake(intake) || largeWaterIntake(intake)

    /** Glucides de [intake] au-delà de [ScheduleParameters.largeIntakeCarbsGrams] (ticket 119 : variante du texte). */
    fun largeCarbsIntake(intake: ScheduledIntake): Boolean = IntakeScheduler.largeCarbs(parameters, intake)

    /** Eau de [intake] au-delà de [ScheduleParameters.largeIntakeWaterMl] (ticket 119 : variante du texte). */
    fun largeWaterIntake(intake: ScheduledIntake): Boolean = IntakeScheduler.largeWater(parameters, intake)
}

/**
 * Échéancier des prises (RAV-4 CA1–CA3, RAP-2 CA2, architecture §6.5). Fonctions pures et déterministes.
 *
 * Créneaux : toutes les `intervalle` minutes depuis le départ (20, 40, 60… par défaut), strictement avant la fin.
 * - **Glucides** (tout produit qui en contient, boissons comprises) : seulement entre 10 min et la fin − 15 min
 *   (RAV-4 CA2) ; les solides (gels, barres) sont posés unité par unité sur le créneau le moins chargé en glucides,
 *   au plus près d'une répartition régulière ; les boissons sucrées sont fractionnées à parts égales.
 * - **Sans glucides** : eau plate fractionnée à parts égales et pastilles de sel réparties de la même façon, sur
 *   tous les créneaux de la séance ; dans la même fenêtre que les glucides si `windowsApplyToAllIntakes` (sport sans
 *   piste « boire en continu », natation, ticket 084-c).
 * - Ce qui n'a aucun créneau autorisé est rendu dans `unplaced` avec `ITEMS_NOT_SCHEDULED`.
 *
 * Éditions (RAV-4 CA3) : [move], [remove], [add] recalculent fusion, numéros, libellés, totaux et avertissements
 * avec les paramètres de l'échéancier édité (`schedule.parameters`) ; une prise de glucides déplacée à la main
 * dans les minutes interdites est acceptée mais signalée (`INTAKE_IN_NO_CARB_WINDOW`) ; si `windowsApplyToAllIntakes`,
 * toute prise déplacée hors de la fenêtre l'est aussi (ticket 084-j, [IntakeSchedule.outsideIntakeWindow]). Un produit
 * ajouté à la main est déduit de `unplaced` s'il y figurait.
 * Grosse prise d'un coup (ticket 119) : `LARGE_INTAKE` dès qu'une prise dépasse un seuil d'alerte des paramètres
 * ([IntakeSchedule.largeIntake]), à la construction comme après chaque édition.
 *
 * Bornes (BUG-011) : quantité ≤ 1 000 unités par ligne, au plus 600 prises.
 */
class IntakeScheduler(private val parameters: ScheduleParameters = EngineParameters.DEFAULT.schedule) {

    /**
     * Créneaux des prises de glucides d'une séance de [durationMinutes] à l'intervalle [intervalMinutes] (min depuis le
     * départ, croissants) : ceux où [schedule] pose les glucides (et, si `windowsApplyToAllIntakes`, toutes les prises).
     * Lecteur : le bloc « À l'arrêt » du résultat d'une séance d'eau libre (ticket 084-g), qui annonce le nombre de
     * prises et leurs bornes avant que le plan existe. Vide si l'entrée est refusée par [schedule] (durée ou intervalle
     * hors bornes).
     */
    fun carbSlots(durationMinutes: Double, intervalMinutes: Double? = null): List<Double> {
        val interval = intervalMinutes ?: parameters.defaultIntervalMinutes
        val intervalOk = interval >= parameters.minIntervalMinutes && interval <= parameters.maxIntervalMinutes
        if (!intervalOk || validateDuration(durationMinutes).isNotEmpty()) return emptyList()
        return slotsOf(durationMinutes, interval).filter { inCarbWindow(parameters, it, durationMinutes) }
    }

    /** Créneaux k × intervalle, strictement avant la fin (revue M8 : pas d'accumulation d'erreurs d'arrondi). */
    private fun slotsOf(durationMinutes: Double, interval: Double): List<Double> {
        var count = floor(durationMinutes / interval).toInt()
        if (count * interval >= durationMinutes - EPSILON) count--
        return (1..count).map { it * interval }
    }

    /**
     * Construit l'échéancier de [lines] (lignes d'une `PlanEvaluation`) sur [durationMinutes].
     *
     * @param names noms d'affichage par identifiant de produit (à défaut, l'identifiant).
     * @param intervalMinutes intervalle ; `null` ⇒ 20 min par défaut.
     */
    fun schedule(
        lines: List<PlanLine>,
        durationMinutes: Double,
        names: Map<String, String> = emptyMap(),
        intervalMinutes: Double? = null
    ): EngineResult<IntakeSchedule> {
        val interval = intervalMinutes ?: parameters.defaultIntervalMinutes
        val errors = validateDuration(durationMinutes) + validateLines(parameters, lines)
        val intervalOk = interval >= parameters.minIntervalMinutes && interval <= parameters.maxIntervalMinutes
        val all = if (intervalOk) errors else errors + InputError.INTERVAL_OUT_OF_RANGE
        if (all.isNotEmpty()) return EngineResult.Invalid(all.distinct())

        val slots = slotsOf(durationMinutes, interval)
        val carbSlots = slots.filter { inCarbWindow(parameters, it, durationMinutes) }
        // Ticket 084-c (CA3 bis) : sans piste « boire en continu », l'eau plate et le sel suivent la même fenêtre.
        val otherSlots = if (parameters.windowsApplyToAllIntakes) carbSlots else slots
        val portions = slots.associateWith { mutableListOf<PlanLine>() }
        val unplaced = mutableListOf<PlanLine>()
        val active = lines.filter { it.quantity > 0.0 }.sortedBy { it.item.id }

        fun spread(item: FuelItem, quantity: Double, targets: List<Double>) {
            if (targets.isEmpty()) {
                unplaced += PlanLine(item, quantity)
            } else {
                targets.forEach { portions.getValue(it) += PlanLine(item, quantity / targets.size) }
            }
        }

        // 1. Boissons : fractionnées à parts égales (sucrées sur les créneaux glucides, eau plate partout).
        for ((item, quantity) in active.filter { it.item.isDrink }) {
            spread(item, quantity, if (item.carbsGrams > 0.0) carbSlots else otherSlots)
        }
        // 2. Solides glucidiques, unité par unité ; 3. pastilles (sodium sans glucides ni eau), unité par unité.
        val solids = active.filter { !it.item.isDrink && it.item.carbsGrams > 0.0 }
            .sortedWith(compareBy({ -it.item.carbsGrams }, { it.item.id }))
        placeUnits(solids, carbSlots, portions, unplaced) { it.carbsGrams }
        val salts = active.filter { !it.item.isDrink && it.item.carbsGrams == 0.0 }
            .sortedWith(compareBy({ -it.item.sodiumMg }, { it.item.id }))
        placeUnits(salts, otherSlots, portions, unplaced) { it.sodiumMg }

        val entries = portions.filterValues { it.isNotEmpty() }.map { (at, list) -> at to list.toList() }
        if (entries.size > parameters.maxIntakes) return EngineResult.Invalid(listOf(InputError.TOO_MANY_INTAKES))
        return EngineResult.Success(build(parameters, durationMinutes, interval, entries, unplaced.toList(), names))
    }

    /** Déplace la prise [index] à [newMinutes] (fusion si une prise existe déjà à cet instant). */
    fun move(schedule: IntakeSchedule, index: Int, newMinutes: Double): EngineResult<IntakeSchedule> {
        val errors = validateIndex(schedule, index) + validateTime(schedule, newMinutes)
        if (errors.isNotEmpty()) return EngineResult.Invalid(errors)
        val entries = schedule.intakes.map { intake ->
            val at = if (intake.index == index) newMinutes else intake.atMinutes
            at to intake.portions
        }
        return EngineResult.Success(rebuild(schedule, entries, schedule.unplaced))
    }

    /** Supprime la prise [index]. */
    fun remove(schedule: IntakeSchedule, index: Int): EngineResult<IntakeSchedule> {
        val errors = validateIndex(schedule, index)
        if (errors.isNotEmpty()) return EngineResult.Invalid(errors)
        val entries = schedule.intakes.filter { it.index != index }.map { it.atMinutes to it.portions }
        return EngineResult.Success(rebuild(schedule, entries, schedule.unplaced))
    }

    /**
     * Ajoute une prise de [portions] à [atMinutes] (fusion si une prise existe déjà à cet instant). Un produit dont
     * l'identifiant figure déjà dans l'échéancier avec d'autres valeurs est refusé (`ITEM_ID_CONFLICT`, BUG-012).
     * La quantité ajoutée est déduite de `unplaced` jusqu'à épuisement ; `ITEMS_NOT_SCHEDULED` disparaît quand
     * il ne reste rien à placer.
     */
    fun add(schedule: IntakeSchedule, atMinutes: Double, portions: List<PlanLine>): EngineResult<IntakeSchedule> {
        val params = schedule.parameters
        val known = (schedule.intakes.flatMap { it.portions } + schedule.unplaced).map { it.item }
        val conflict = portions.any { added -> known.any { it.id == added.item.id && it != added.item } }
        val errors = validateTime(schedule, atMinutes) + validateLines(params, portions) +
            if (conflict) listOf(InputError.ITEM_ID_CONFLICT) else emptyList()
        if (errors.isNotEmpty()) return EngineResult.Invalid(errors.distinct())

        val kept = portions.filter { it.quantity > 0.0 }
        val remaining = schedule.unplaced.map { line ->
            val added = kept.filter { it.item == line.item }.sumOf { it.quantity }
            PlanLine(line.item, line.quantity - minOf(added, line.quantity))
        }.filter { it.quantity > EPSILON }
        val entries = schedule.intakes.map { it.atMinutes to it.portions } + (atMinutes to kept)
        val rebuilt = rebuild(schedule, entries, remaining)
        if (rebuilt.intakes.size > params.maxIntakes) return EngineResult.Invalid(listOf(InputError.TOO_MANY_INTAKES))
        return EngineResult.Success(rebuilt)
    }

    private fun placeUnits(
        lines: List<PlanLine>,
        slots: List<Double>,
        portions: Map<Double, MutableList<PlanLine>>,
        unplaced: MutableList<PlanLine>,
        load: (FuelItem) -> Double
    ) {
        if (slots.isEmpty()) {
            unplaced += lines
            return
        }
        // Unités entières, puis la fraction restante comme dernière « unité » (quantité ≤ 1 000 : BUG-011).
        val units = lines.flatMap { (item, quantity) ->
            val whole = floor(quantity + EPSILON).toInt()
            val rest = quantity - whole
            val partial = if (rest > EPSILON) listOf(PlanLine(item, rest)) else emptyList()
            List(whole) { PlanLine(item, 1.0) } + partial
        }
        val loads = DoubleArray(slots.size)
        val unitsPerItem = units.groupingBy { it.item.id }.eachCount()
        val rank = mutableMapOf<String, Int>()
        for (unit in units) {
            // Répartition régulière visée, produit par produit : la j-ème de ses k unités vise le créneau
            // ⌊(j + ½) × m / k⌋ ; on choisit, parmi les créneaux les moins chargés, le plus proche de cette position.
            val j = rank.merge(unit.item.id, 1, Int::plus)!! - 1
            val ideal = floor((j + 0.5) * slots.size / unitsPerItem.getValue(unit.item.id)).toInt()
            val minLoad = loads.min()
            val chosen = slots.indices
                .filter { loads[it] <= minLoad + EPSILON }
                .minWith(compareBy({ abs(it - ideal) }, { it }))
            loads[chosen] += load(unit.item) * unit.quantity
            portions.getValue(slots[chosen]) += unit
        }
    }

    private fun rebuild(
        schedule: IntakeSchedule,
        entries: List<Pair<Double, List<PlanLine>>>,
        unplaced: List<PlanLine>
    ): IntakeSchedule = build(
        schedule.parameters,
        schedule.durationMinutes,
        schedule.intervalMinutes,
        entries,
        unplaced,
        schedule.names
    )

    private fun build(
        params: ScheduleParameters,
        durationMinutes: Double,
        interval: Double,
        entries: List<Pair<Double, List<PlanLine>>>,
        unplaced: List<PlanLine>,
        names: Map<String, String>
    ): IntakeSchedule {
        val labeler = IntakeLabeler(params.maxLabelLength)
        // Fusion des prises au même instant, puis des portions d'un même produit (produit complet, BUG-012).
        val byTime = sortedMapOf<Double, MutableList<PlanLine>>()
        for ((at, list) in entries) {
            val key = byTime.keys.firstOrNull { abs(it - at) <= EPSILON } ?: at
            byTime.getOrPut(key) { mutableListOf() } += list
        }
        val nonEmpty = byTime.entries.filter { it.value.isNotEmpty() }
        val intakes = nonEmpty.mapIndexed { i, (at, list) ->
            val merged = list.groupBy { it.item }.map { (item, same) -> PlanLine(item, same.sumOf { it.quantity }) }
            ScheduledIntake(
                index = i + 1,
                atMinutes = at,
                portions = merged,
                label = labeler.label(merged, names),
                carbsGrams = merged.sumOf { it.item.carbsGrams * it.quantity },
                waterMl = merged.sumOf { it.item.waterMl * it.quantity },
                sodiumMg = merged.sumOf { it.item.sodiumMg * it.quantity }
            )
        }
        val warnings = mutableListOf<WarningCode>()
        if (unplaced.isNotEmpty()) warnings += WarningCode.ITEMS_NOT_SCHEDULED
        val forbidden = intakes.any { outsideIntakeWindow(params, it, durationMinutes) }
        if (forbidden) warnings += WarningCode.INTAKE_IN_NO_CARB_WINDOW
        // Ticket 119 : dans build(), donc aussi après move / add / remove (prises fusionnées à la main).
        if (intakes.any { largeIntake(params, it) }) warnings += WarningCode.LARGE_INTAKE
        return IntakeSchedule(
            durationMinutes = durationMinutes,
            intervalMinutes = interval,
            intakes = intakes,
            unplaced = unplaced,
            carbsGrams = intakes.sumOf { it.carbsGrams },
            waterMl = intakes.sumOf { it.waterMl },
            sodiumMg = intakes.sumOf { it.sodiumMg },
            warnings = warnings.toList(),
            names = names,
            engineVersion = ENGINE_VERSION,
            parameters = params
        )
    }

    private fun inCarbWindow(params: ScheduleParameters, at: Double, durationMinutes: Double): Boolean {
        val first = params.noCarbFirstMinutes - EPSILON
        val last = durationMinutes - params.noCarbLastMinutes + EPSILON
        return at >= first && at <= last
    }

    private fun validateDuration(minutes: Double): List<InputError> = when {
        !(minutes > 0.0) -> listOf(InputError.DURATION_NOT_POSITIVE)
        minutes < parameters.minDurationMinutes -> listOf(InputError.DURATION_TOO_SHORT)
        !(minutes <= parameters.maxDurationMinutes) -> listOf(InputError.DURATION_TOO_LONG)
        else -> emptyList()
    }

    private fun validateLines(params: ScheduleParameters, lines: List<PlanLine>): List<InputError> {
        val errors = mutableListOf<InputError>()
        fun bad(value: Double) = !(value >= 0.0 && value.isFinite())
        val items = lines.map { it.item }
        if (items.any { it.id.isBlank() }) errors += InputError.ITEM_ID_BLANK
        if (items.map { it.id }.distinct().size != items.size) errors += InputError.ITEM_ID_DUPLICATE
        if (items.any { bad(it.carbsGrams) }) errors += InputError.ITEM_CARBS_OUT_OF_RANGE
        if (items.any { bad(it.sodiumMg) }) errors += InputError.ITEM_SODIUM_OUT_OF_RANGE
        if (items.any { bad(it.waterMl) }) errors += InputError.ITEM_WATER_OUT_OF_RANGE
        // BUG-011 : même borne que la composition (1 000 unités) ; rejette aussi NaN et ±∞.
        val badQuantity = lines.any { !(it.quantity >= 0.0 && it.quantity <= params.maxQuantity) }
        if (badQuantity) errors += InputError.QUANTITY_OUT_OF_RANGE
        return errors
    }

    private fun validateIndex(schedule: IntakeSchedule, index: Int): List<InputError> {
        val valid = index in 1..schedule.intakes.size
        return if (valid) emptyList() else listOf(InputError.INTAKE_INDEX_OUT_OF_RANGE)
    }

    private fun validateTime(schedule: IntakeSchedule, minutes: Double): List<InputError> {
        val valid = minutes >= 0.0 && minutes <= schedule.durationMinutes
        return if (valid) emptyList() else listOf(InputError.INTAKE_TIME_OUT_OF_RANGE)
    }

    internal companion object {
        private const val EPSILON = 1e-9

        /** Voir [IntakeSchedule.outsideIntakeWindow]. */
        internal fun outsideIntakeWindow(
            params: ScheduleParameters,
            intake: ScheduledIntake,
            durationMinutes: Double
        ): Boolean {
            val concerned = intake.carbsGrams > 0.0 || params.windowsApplyToAllIntakes
            val first = params.noCarbFirstMinutes - EPSILON
            val last = durationMinutes - params.noCarbLastMinutes + EPSILON
            return concerned && (intake.atMinutes < first || intake.atMinutes > last)
        }

        /** Voir [IntakeSchedule.largeIntake]. */
        internal fun largeIntake(params: ScheduleParameters, intake: ScheduledIntake): Boolean =
            largeCarbs(params, intake) || largeWater(params, intake)

        /** Voir [IntakeSchedule.largeCarbsIntake]. */
        internal fun largeCarbs(params: ScheduleParameters, intake: ScheduledIntake): Boolean =
            params.largeIntakeCarbsGrams?.let { intake.carbsGrams > it + EPSILON } ?: false

        /** Voir [IntakeSchedule.largeWaterIntake]. */
        internal fun largeWater(params: ScheduleParameters, intake: ScheduledIntake): Boolean =
            params.largeIntakeWaterMl?.let { intake.waterMl > it + EPSILON } ?: false
    }
}
