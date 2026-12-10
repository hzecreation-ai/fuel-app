package app.fuel.feature.session

import app.fuel.R
import app.fuel.domain.MultisportCalculation
import app.fuel.domain.SessionCalculation
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.engine.multisport.CarbAdjustment
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.engine.multisport.MultisportSegmentResult
import app.fuel.engine.multisport.MultisportWarning
import kotlin.math.abs

/** Ce qu'affiche la carte d'un segment sportif du résultat (maquette 085 § 2.3). */
enum class TriathlonSegmentDisplay {
    /** Natation : « Rien pendant », eau libre (jamais de valeur). */
    SWIM,

    /** Glucides, eau **et** sodium à 0 : « Rien à prendre » et « Bois selon ta soif. » (avec sa raison). */
    NOTHING,

    /**
     * Glucides à 0, eau ou sodium > 0 (revue PO des points du 085-d1, point 1 : même par une règle du triathlon court) :
     * pastille « Pas de glucides », badges de l'eau et du sodium (par heure et total), puis la raison de la règle ou
     * « Pas de glucides sur ce segment. ».
     */
    NO_CARBS,

    /** Prises prévues : besoin par heure et total des trois nutriments. */
    FULL
}

/** Ligne d'explication d'une carte de segment, seulement si elle s'applique (maquette 085 § 2.3, textes du PO). */
sealed interface TriathlonSegmentLine {
    /** « Dont N g reportés de la natation, répartis sur tout le vélo. » */
    data class CatchUp(val grams: Double) : TriathlonSegmentLine

    /** « Premiers glucides N min après le départ du vélo ; l'eau, dès le départ. » */
    data class BikeWindow(val firstMinutes: Double) : TriathlonSegmentLine

    /** « Pas de glucides les N premières ni les M dernières minutes. » */
    data class RunWindow(val firstMinutes: Double, val lastMinutes: Double) : TriathlonSegmentLine

    /** Plafond de la course du triathlon ([trained] : relevé par « intestin entraîné »). */
    data class RunCap(val gramsPerHour: Double, val trained: Boolean) : TriathlonSegmentLine

    /** « Triathlon court (2 h 30 ou moins) : entre 30 et 60 g de glucides par heure. » */
    data class ShortFormat(val maxTotalMinutes: Double, val minGramsPerHour: Double, val maxGramsPerHour: Double) :
        TriathlonSegmentLine

    /**
     * Segment court d'un triathlon court, sans glucides (« Course de 30 min ou moins… ») ; [withWater] : l'eau ou le
     * sodium du segment sont chiffrés sur la carte (« L'eau indiquée est un repère… »), sinon « rien à prendre ».
     */
    data class ShortSegment(val leg: MultisportLeg, val maxMinutes: Double, val withWater: Boolean = true) :
        TriathlonSegmentLine
}

/** Bloc « Report de la natation limité » (au-delà du seuil du moteur), chiffres lus dans le résultat. */
data class TriathlonSurplus(
    val addedGrams: Double,
    val deficitGrams: Double,
    val bikeCapGramsPerHour: Double,
    val droppedGrams: Double
)

/**
 * Règles d'affichage du résultat et du détail d'un triathlon (ticket 085-d1, maquette 085 § 2, revue de l'architecte du
 * 085-d § 2). Pures, testées en JVM : tout est lu dans le résultat de `MultisportEngine` (cibles, ajustements,
 * échéancier du segment, paramètres), aucune règle de calcul.
 */
object TriathlonResultModel {
    private const val EPSILON = 1e-6

    /**
     * Jamais en bloc dans un triathlon : `CAPPED_AT_SOFT_CAP` (mention sous le chiffre, architecte § 2) ;
     * `SHORT_SESSION_NO_INTAKE` (« séance courte : un repas avant suffit ») d'un segment court sans glucides, que sa
     * carte explique déjà par la règle du triathlon court.
     */
    private val HIDDEN_WARNINGS = setOf(WarningCode.CAPPED_AT_SOFT_CAP, WarningCode.SHORT_SESSION_NO_INTAKE)

    /** Triathlon sans aucune prise de glucides (≤ 1 h 15, `SHORT_FORMAT_NO_CARBS`) : « Rien à prendre » en tête. */
    fun noCarbsAtAll(calculation: MultisportCalculation): Boolean =
        calculation.result.segments.any { CarbAdjustment.SHORT_FORMAT_NO_CARBS in it.adjustments }

    /** Aucune prise du tout pendant le triathlon (ni glucides, ni eau, ni sodium) : pas de « Composer le ravito ». */
    fun nothingDuring(calculation: MultisportCalculation): Boolean {
        val totals = calculation.result.totals
        return totals.carbsGrams <= EPSILON && totals.waterMl <= EPSILON && totals.sodiumMg <= EPSILON
    }

    /**
     * Ticket 085-d2 : « Composer le ravito » d'un triathlon, s'il a des glucides à prendre (vélo ou course) ; même règle
     * que `SessionCapabilities.canComposeFueling` sur la séance enregistrée (totaux).
     */
    fun canCompose(calculation: MultisportCalculation): Boolean = calculation.result.totals.carbsGrams > EPSILON

    /**
     * Action principale du résultat : enregistré et ravito possible ([canCompose], [canComposeHere] : la route est
     * branchée) ⇒ « Composer le ravito » ; enregistré sinon ⇒ « Modifier » seul ; pas encore enregistré ⇒ enregistrer.
     */
    fun primaryAction(
        saveStatus: SaveStatus,
        canComposeHere: Boolean,
        calculation: MultisportCalculation
    ): ResultPrimaryAction = when {
        saveStatus != SaveStatus.SAVED -> ResultPrimaryAction.Save
        canComposeHere && canCompose(calculation) -> ResultPrimaryAction.Compose
        else -> ResultPrimaryAction.EditOnly
    }

    /** Eau ou sodium prévus pendant le segment : la carte les chiffre. */
    private fun hasDrink(segment: MultisportSegmentResult): Boolean {
        val hydration = segment.result.hydration.values
        return hydration.waterMlPerHour > EPSILON || hydration.sodiumMgPerHour > EPSILON
    }

    /** Triathlon de 1 h 15 ou moins avec de l'eau au total : « Pas de glucides » en tête, eau suivie segment par segment. */
    fun shortTotalWithWater(calculation: MultisportCalculation): Boolean =
        noCarbsAtAll(calculation) && calculation.result.totals.waterMl > EPSILON

    fun display(segment: MultisportSegmentResult): TriathlonSegmentDisplay {
        if (segment.leg == MultisportLeg.SWIM) return TriathlonSegmentDisplay.SWIM
        val carbs = segment.result.carbs.values.targetGramsPerHour
        val hydration = segment.result.hydration.values
        return when {
            carbs > EPSILON -> TriathlonSegmentDisplay.FULL
            hasDrink(segment) -> TriathlonSegmentDisplay.NO_CARBS
            else -> TriathlonSegmentDisplay.NOTHING
        }
    }

    /** Lignes d'explication d'une carte de vélo ou de course, dans l'ordre de la maquette. */
    fun lines(segment: MultisportSegmentResult, calculation: MultisportCalculation): List<TriathlonSegmentLine> {
        val result = calculation.result
        val p = calculation.parameters.multisport
        val carbs = segment.result.carbs.values
        val hasCarbs = carbs.targetGramsPerHour > EPSILON
        return buildList {
            if (segment.leg == MultisportLeg.BIKE && result.catchUp.addedGrams > EPSILON) {
                add(TriathlonSegmentLine.CatchUp(result.catchUp.addedGrams))
            }
            if (hasCarbs && segment.leg == MultisportLeg.BIKE) {
                add(TriathlonSegmentLine.BikeWindow(segment.schedule.noCarbFirstMinutes))
            }
            if (hasCarbs && segment.leg == MultisportLeg.RUN) {
                add(
                    TriathlonSegmentLine.RunWindow(
                        segment.schedule.noCarbFirstMinutes,
                        segment.schedule.noCarbLastMinutes
                    )
                )
            }
            val origin = capOrigin(segment, calculation)?.origin
            if (carbs.capped && CarbAdjustment.RUN_CAP in segment.adjustments &&
                (origin == CapOrigin.TRI_RUN || origin == CapOrigin.TRI_RUN_TRAINED)
            ) {
                add(
                    TriathlonSegmentLine.RunCap(
                        segment.result.carbs.step(StepId.SOFT_CAP) ?: 0.0,
                        origin == CapOrigin.TRI_RUN_TRAINED
                    )
                )
            }
            if (hasCarbs && result.shortFormat) {
                add(
                    TriathlonSegmentLine.ShortFormat(
                        p.shortFormatMaxTotalMinutes,
                        p.shortFormatMinCarbsGramsPerHour,
                        p.shortFormatMaxCarbsGramsPerHour
                    )
                )
            }
            if (CarbAdjustment.SHORT_SEGMENT_NO_CARBS in segment.adjustments) {
                add(
                    TriathlonSegmentLine.ShortSegment(
                        segment.leg,
                        p.shortFormatNoCarbsMaxSegmentMinutes,
                        withWater = hasDrink(segment)
                    )
                )
            }
        }
    }

    /**
     * Origine du plafond retenu d'un segment (architecte § 2, BUG-211) : l'étape `SOFT_CAP` comparée aux plafonds du
     * triathlon (`MultisportParameters`) — format court, plafond de la course (relevé ou non par « intestin entraîné ») —,
     * sinon celle d'une séance simple du sport. Jamais « méthode » pour une course plafonnée par la course du triathlon.
     */
    fun capOrigin(segment: MultisportSegmentResult, calculation: MultisportCalculation): DetailNote.CarbCapOrigin? {
        if (segment.leg == MultisportLeg.SWIM) return null
        val leg = calculation.legCalculation(segment.leg)
        val retained = leg.carbs.step(StepId.SOFT_CAP) ?: return null
        val p = calculation.parameters.multisport
        val trainedGut = calculation.request.conditions.trainedGut
        val origin = when {
            calculation.result.shortFormat && near(retained, p.shortFormatMaxCarbsGramsPerHour) ->
                CapOrigin.TRI_SHORT_FORMAT

            segment.leg == MultisportLeg.RUN && trainedGut && near(retained, p.trainedGutRunCarbCapGramsPerHour) ->
                CapOrigin.TRI_RUN_TRAINED

            segment.leg == MultisportLeg.RUN && !trainedGut && near(retained, p.runCarbCapGramsPerHour) ->
                CapOrigin.TRI_RUN

            else -> return ResultScreenModel.carbCapOrigin(leg)
        }
        return DetailNote.CarbCapOrigin(origin, null)
    }

    /**
     * « plafonné à N g/h » sous le besoin du segment : seulement si la cible a été plafonnée (`capped`) et que le
     * plafond total n'a pas joué (avec `TOTAL_CAP`, la cible est sous l'étape `SOFT_CAP` : pas de mention fausse).
     */
    fun cappedCaption(segment: MultisportSegmentResult): Double? {
        val carbs = segment.result.carbs
        if (!carbs.values.capped || CarbAdjustment.TOTAL_CAP in segment.adjustments) return null
        return carbs.step(StepId.SOFT_CAP)
    }

    /** Bloc « Report de la natation limité » : seulement avec l'avertissement du moteur (au-delà de 10 g). */
    fun surplus(calculation: MultisportCalculation): TriathlonSurplus? {
        val result = calculation.result
        if (MultisportWarning.CATCH_UP_SURPLUS_DROPPED !in result.warnings) return null
        val catchUp = result.catchUp
        val cap = result.bike.result.carbs.step(StepId.SOFT_CAP) ?: result.bike.result.carbs.values.targetGramsPerHour
        return TriathlonSurplus(catchUp.addedGrams, catchUp.deficitGrams, cap, catchUp.droppedGrams)
    }

    /**
     * Avertissements des segments, **une fois** chacun même s'ils sont émis par le vélo et la course (chaleur), dans
     * l'ordre ; jamais [HIDDEN_WARNINGS] en bloc (`CAPPED_AT_SOFT_CAP` : mention sous le chiffre, architecte § 2),
     * ni ceux de la natation (retirés par le moteur). Ticket 123 : d'abord ceux du triathlon entier
     * (`MultisportResult.hydrationWarnings` : perte de poids attendue cumulée, `Safety`, lue avant les autres), que le
     * moteur ne met jamais sur un segment.
     */
    fun warnings(calculation: MultisportCalculation): List<WarningCode> = (
        calculation.result.hydrationWarnings +
            listOf(MultisportLeg.BIKE, MultisportLeg.RUN).flatMap { calculation.legCalculation(it).warnings }
        )
        .filter { it !in HIDDEN_WARNINGS }
        .distinct()

    /**
     * Texte propre au résultat du triathlon (revue du PO du 10/12/2026, fiche 123) : `EXPECTED_LOSS_ABOVE_TARGET`, jugé
     * sur le triathlon entier, dit que la perte vaut pour tout le triathlon et qu'on ne boit ni en nageant ni dans les
     * transitions ; `null` pour les autres codes (texte commun). La séance simple garde son texte.
     */
    fun warningTextRes(code: WarningCode): Int? = when (code) {
        WarningCode.EXPECTED_LOSS_ABOVE_TARGET -> R.string.engine_warning_expected_loss_above_target_triathlon
        else -> null
    }

    /**
     * Calcul servant aux listes « Avant » / « Après » (une seule fois, maquette § 2.6) : conseils et récupération du
     * triathlon (`MultisportResult.advice`, `recovery`), sur la durée totale ; base : la natation (même catalogue de
     * conseils que la natation seule, 084 § 2).
     */
    fun adviceCalculation(calculation: MultisportCalculation): SessionCalculation {
        val swim = calculation.legCalculation(MultisportLeg.SWIM)
        return swim.copy(
            advice = calculation.result.advice,
            durationMinutes = calculation.result.totalDurationMinutes,
            carbs = swim.carbs.copy(recovery = calculation.result.recovery)
        )
    }

    /** Plafond total : « Appliqué : vélo et course réduits » si des glucides ont été retirés, sinon « non atteint ici ». */
    fun totalCapApplied(calculation: MultisportCalculation): Boolean =
        calculation.result.totalCarbsCap.reducedGrams > EPSILON

    /** Débuts des segments (minutes depuis le départ), dans l'ordre Natation, T1, Vélo, T2, Course. */
    fun legStarts(calculation: MultisportCalculation): List<Pair<MultisportLeg, ClosedFloatingPointRange<Double>>> {
        var start = 0.0
        return MultisportLeg.entries.map { leg ->
            val minutes = legMinutes(calculation, leg)
            val range = start..(start + minutes)
            start += minutes
            leg to range
        }
    }

    fun legMinutes(calculation: MultisportCalculation, leg: MultisportLeg): Double = when (leg) {
        MultisportLeg.T1 -> calculation.result.t1Minutes
        MultisportLeg.T2 -> calculation.result.t2Minutes
        else -> requireNotNull(calculation.segment(leg)).result.durationMinutes
    }

    private fun near(a: Double, b: Double): Boolean = abs(a - b) <= EPSILON
}
