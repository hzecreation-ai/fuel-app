package app.fuel.feature.history

import app.fuel.data.db.entity.SessionEntity
import app.fuel.domain.storedParameters
import app.fuel.engine.CompositionParameters
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.components.GaugeState
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Écart d'un nutriment au **plan** de la séance (ticket 071, décisions du PO du 01/12/2026, D1 et D2). L'historique
 * compare au prévu, il ne juge pas la consommation : « Comme prévu », « de moins », « de plus », jamais « trop » ni
 * « dans la cible ».
 */
enum class PlanGap {
    /** Réalisé dans la tolérance du prévu : « Comme prévu ». */
    AS_PLANNED,

    /** Sous la tolérance : « 50 g de moins ». */
    LESS,

    /** Au-dessus de la tolérance : « 50 g de plus ». */
    MORE,

    /** Prévu nul, réalisé non nul : « 20 g hors plan ». */
    OFF_PLAN,

    /** Prévu nul, réalisé nul : « Non prévu ». */
    NOT_PLANNED,

    /** Eau ou sodium sans plan (« à la soif », ticket 028) : ni prévu ni écart. */
    BY_THIRST;

    /** État de la jauge (couleur + icône) : vert, jaune flèche bas, corail flèche haut, ou piste seule. */
    val gaugeState: GaugeState
        get() = when (this) {
            AS_PLANNED -> GaugeState.InTarget
            LESS -> GaugeState.Below
            MORE, OFF_PLAN -> GaugeState.Above
            NOT_PLANNED, BY_THIRST -> GaugeState.Empty
        }

    /** Compte dans la phrase de bilan (D3) : « à la soif » et « Non prévu » sont ignorés. */
    val counted: Boolean get() = this != NOT_PLANNED && this != BY_THIRST
}

/**
 * Prévu et réalisé d'un nutriment **tels qu'affichés** (arrondis au pas du nutriment), et leur écart.
 *
 * @property planned prévu arrondi.
 * @property realized réalisé arrondi (prises « Pris » + boisson estimée).
 * @property estimated part estimée du réalisé (boisson au rythme prévu), arrondie au même pas ; 0 sans estimation.
 * @property amount écart affiché : |réalisé arrondi − prévu arrondi| pour [PlanGap.LESS] et [PlanGap.MORE], réalisé
 * arrondi pour [PlanGap.OFF_PLAN], 0 sinon.
 */
data class NutrientComparison(
    val nutrient: Nutrient,
    val gap: PlanGap,
    val planned: Double,
    val realized: Double,
    val estimated: Double,
    val amount: Double
)

/**
 * Bilan sous les trois jauges (D3).
 *
 * @property gaps nutriments en écart au plan, dans l'ordre fixe glucides, eau, sodium ; vide et [asPlanned] vrai ⇒
 * « Ravito pris comme prévu. ».
 * @property asPlanned au moins un nutriment compté, et tous « Comme prévu ».
 * @property shorter séance terminée plus courte que prévu (durée réelle < 90 % de la durée prévue) : durées en minutes.
 * @property unknownEnd séance interrompue : fin inconnue, le réalisé est une estimation.
 */
data class RecordSummary(
    val gaps: List<Nutrient>,
    val asPlanned: Boolean,
    val shorter: ShorterSession?,
    val unknownEnd: Boolean
)

/** Durées réelle et prévue (minutes) d'une séance plus courte que prévu. */
data class ShorterSession(val actualMinutes: Double, val plannedMinutes: Double)

/**
 * « Réalisé sur prévu » d'une fiche (D1 à D3).
 *
 * @property showsGauges trois jauges et bilan : séance terminée ou interrompue, avec un plan de ravito.
 * @property noPlan séance terminée ou interrompue sans plan : phrase « Pas de plan de ravito pour cette séance. ».
 * @property summary bilan, `null` sans jauges.
 * @property plannedOnly séance terminée ou interrompue avec un plan, sans suivi des prises (sport sans rappel, ticket
 * 084-g) : « Prévu : X g », ni jauges ni bilan.
 */
data class RecordComparison(
    val carbs: NutrientComparison,
    val water: NutrientComparison,
    val sodium: NutrientComparison,
    val showsGauges: Boolean,
    val noPlan: Boolean,
    val summary: RecordSummary?,
    val plannedOnly: Boolean = false
) {
    val nutrients: List<NutrientComparison> get() = listOf(carbs, water, sodium)
}

/**
 * Calcul pur (JVM) des phrases d'état de l'historique (ticket 071, décisions du PO du 01/12/2026).
 *
 * Tolérance **identique aux jauges du ravito** (une seule notion de « proche »), lue dans les paramètres du moteur
 * enregistrés avec la séance (`inRangeTolerance`, `sodiumLowerTolerance`), jamais recopiée : ± 10 % pour les glucides
 * et l'eau, − 20 % / + 10 % pour le sodium (BUG-042). Bornes incluses. Comparaison sur les valeurs **affichées**
 * (glucides au gramme, eau à 10 mL, sodium à 10 mg près, arrondi au demi supérieur) pour que le chiffre et le mot ne
 * se contredisent jamais.
 */
object RecordComparisonModel {
    /** Pas d'arrondi de l'affichage (choix du projet [INCERTAIN] pour l'eau et le sodium, D1). */
    const val CARBS_STEP: Double = 1.0
    const val WATER_STEP: Double = 10.0
    const val SODIUM_STEP: Double = 10.0

    /** Séance « plus courte que prévu » sous 90 % de la durée prévue (D3). */
    const val SHORTER_RATIO: Double = 0.9

    /** Marge des comparaisons en virgule flottante (190 × 0,9 = 171,000…03 doit rester « Comme prévu »). */
    private const val EPSILON = 1e-6

    fun stepOf(nutrient: Nutrient): Double = when (nutrient) {
        Nutrient.CARBS -> CARBS_STEP
        Nutrient.WATER -> WATER_STEP
        Nutrient.SODIUM -> SODIUM_STEP
    }

    /** [value] arrondi au [step] le plus proche, demi vers le haut (1 345 mL → 1 350 mL). */
    fun roundTo(value: Double, step: Double): Double {
        if (value.isNaN() || value <= 0.0) return 0.0
        return BigDecimal.valueOf(value)
            .divide(BigDecimal.valueOf(step))
            .setScale(0, RoundingMode.HALF_UP)
            .multiply(BigDecimal.valueOf(step))
            .toDouble()
    }

    /** Paramètres du moteur enregistrés avec la séance (reproductibilité, ENF-13) ; défauts s'ils sont illisibles. */
    fun parametersOf(session: SessionEntity): CompositionParameters = session.storedParameters().composition

    /**
     * Écart d'un nutriment au plan (D1, D2). [record] fournit prévu, réalisé et estimation bruts ; tolérance basse et
     * haute en part du prévu.
     */
    fun compare(
        nutrient: Nutrient,
        record: NutrientRecord,
        lowerTolerance: Double,
        upperTolerance: Double
    ): NutrientComparison {
        val step = stepOf(nutrient)
        val planned = roundTo(record.planned, step)
        val realized = roundTo(record.realized, step)
        val estimated = roundTo(record.estimatedDrink, step)
        val gap = when {
            record.byThirst -> PlanGap.BY_THIRST
            planned <= 0.0 && realized <= 0.0 -> PlanGap.NOT_PLANNED
            planned <= 0.0 -> PlanGap.OFF_PLAN
            realized < planned * (1.0 - lowerTolerance) - EPSILON -> PlanGap.LESS
            realized > planned * (1.0 + upperTolerance) + EPSILON -> PlanGap.MORE
            else -> PlanGap.AS_PLANNED
        }
        val amount = when (gap) {
            PlanGap.LESS, PlanGap.MORE -> roundTo(kotlin.math.abs(realized - planned), step)
            PlanGap.OFF_PLAN -> realized
            else -> 0.0
        }
        return NutrientComparison(nutrient, gap, planned, realized, estimated, amount)
    }

    /** Écart des glucides seul (mini-jauge de la liste, D4). */
    fun carbsOf(record: SessionRecord, parameters: CompositionParameters = parametersOf(record.session)) =
        compare(Nutrient.CARBS, record.carbs, parameters.inRangeTolerance, parameters.inRangeTolerance)

    /** « Réalisé sur prévu » complet d'une fiche (D1 à D3). */
    fun of(record: SessionRecord, parameters: CompositionParameters = parametersOf(record.session)): RecordComparison {
        val tolerance = parameters.inRangeTolerance
        val carbs = compare(Nutrient.CARBS, record.carbs, tolerance, tolerance)
        val water = compare(Nutrient.WATER, record.water, tolerance, tolerance)
        // BUG-042 : zone du sodium élargie vers le bas (− 20 % / + 10 %).
        val sodium = compare(Nutrient.SODIUM, record.sodium, parameters.sodiumLowerTolerance, tolerance)
        val finished = record.kind == RecordKind.DONE || record.kind == RecordKind.ABANDONED
        val showsGauges = finished && record.hasPlan && record.tracksIntakes
        val summary = if (showsGauges) summaryOf(record, listOf(carbs, water, sodium)) else null
        return RecordComparison(
            carbs,
            water,
            sodium,
            showsGauges,
            noPlan = finished && !record.hasPlan,
            summary,
            // Ticket 084-g (CA9) : sport sans rappel, le prévu seul.
            plannedOnly = finished && record.hasPlan && !record.tracksIntakes
        )
    }

    private fun summaryOf(record: SessionRecord, nutrients: List<NutrientComparison>): RecordSummary {
        val counted = nutrients.filter { it.gap.counted }
        val plannedMinutes = record.session.durationMin.toDouble()
        val shorter = if (
            record.kind == RecordKind.DONE &&
            record.actualMinutes < plannedMinutes * SHORTER_RATIO - EPSILON
        ) {
            ShorterSession(record.actualMinutes, plannedMinutes)
        } else {
            null
        }
        return RecordSummary(
            gaps = counted.filter { it.gap != PlanGap.AS_PLANNED }.map { it.nutrient },
            asPlanned = counted.isNotEmpty() && counted.all { it.gap == PlanGap.AS_PLANNED },
            shorter = shorter,
            unknownEnd = record.kind == RecordKind.ABANDONED
        )
    }
}
