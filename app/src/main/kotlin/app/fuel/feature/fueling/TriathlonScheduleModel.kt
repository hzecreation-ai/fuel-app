package app.fuel.feature.fueling

import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.domain.PlanItem
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.InputError
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.engine.multisport.MultisportResult
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.ScheduledIntake
import kotlin.math.roundToInt

// Horaires d'un triathlon (ticket 085-d3, revue de l'architecte du 085-d § 6, maquette 085 § 4) : règles pures, sans
// Compose ni base, testées en JVM. Chaque segment a son échéancier, calculé sur sa propre durée avec les réglages rendus
// par le moteur pour ce segment (`MultisportResult.<segment>.schedule`), puis décalé du début du segment.

/** Place d'un segment sur l'axe de la séance : début [startMinutes] depuis le départ, durée [durationMinutes]. */
data class LegSpan(val leg: MultisportLeg, val startMinutes: Double, val durationMinutes: Double) {
    val endMinutes: Double get() = startMinutes + durationMinutes
}

/**
 * Un segment dans l'écran Horaires d'un triathlon.
 *
 * @property scheduleParameters réglages **effectifs** de l'échéancier du segment rendus par le moteur
 * (`MultisportSegmentResult.schedule`) ; `null` pour une section « rien pendant » (natation, transitions, segment sans
 * glucides).
 * @property waterMl / [sodiumMg] eau et sodium du moteur pour le segment (repère d'un segment sans glucides).
 * @property lines produits emportés sur ce segment (`session_item.segmentPosition`).
 * @property schedule échéancier du segment en temps **du segment** (0 = début du segment) ; `null` sans plan ou refusé.
 * @property defaultInterval intervalle par défaut du segment (`intervalFor(sport, préférence)`).
 * @property restored prises relues de la séance enregistrée (`r<n>`), propres au segment.
 * @property continuousHydration piste « boire en continu » du sport du segment (`SportRules.continuousHydration`).
 */
data class LegScheduleState(
    val span: LegSpan,
    val scheduleParameters: ScheduleParameters? = null,
    val waterMl: Double = 0.0,
    val sodiumMg: Double = 0.0,
    val lines: List<PlanItem> = emptyList(),
    val schedule: IntakeSchedule? = null,
    val errors: List<InputError> = emptyList(),
    val editErrors: List<InputError> = emptyList(),
    val intervalText: String = "",
    val intervalFormatError: Boolean = false,
    val defaultInterval: Int = 0,
    val rhythm: Int = 0,
    val hydration: HydrationTrack? = null,
    val restored: Map<String, RestoredIntake> = emptyMap(),
    val restoredFromSave: Boolean = false,
    val continuousHydration: Boolean = true
) {
    val leg: MultisportLeg get() = span.leg

    /** Section avec des prises (vélo, course avec des glucides) ; sinon « rien pendant ». */
    val scheduled: Boolean get() = scheduleParameters != null

    val intervalValue: Int? get() = intervalText.trim().toIntOrNull()

    /** Produits que l'on peut ajouter à une prise : les boissons ont leur piste « boire en continu » (ticket 028). */
    val addableLines: List<PlanItem>
        get() = if (continuousHydration) lines.filter { it.drinkVolumeMl == null } else lines

    val restoredKeys: Map<String, String?> get() = restored.mapValues { it.value.key }

    /** Bornes (minutes depuis le départ de la séance) d'une prise de ce segment ; `null` sans prise possible. */
    val bounds: ClosedFloatingPointRange<Double>?
        get() = scheduleParameters?.let { TriathlonScheduleModel.bounds(span, it) }
}

/** Échéancier de toute la séance pour la frise : prises dans l'ordre du temps, et segment de chacune. */
data class CombinedSchedule(val schedule: IntakeSchedule, val origin: Map<Int, Pair<MultisportLeg, Int>>)

/** Bande d'un segment sous l'axe de la frise (maquette 085 § 4) : abscisses en dp, étiquette si assez large. */
data class TimelineBand(
    val leg: MultisportLeg,
    val startXDp: Float,
    val endXDp: Float,
    val labeled: Boolean,
    val nothingDuring: Boolean
)

object TriathlonScheduleModel {
    /** Segments où l'on prend quelque chose : vélo et course (jamais la natation ni les transitions). */
    val SCHEDULED_LEGS: List<MultisportLeg> = listOf(MultisportLeg.BIKE, MultisportLeg.RUN)

    /** Largeur minimale d'une bande pour porter son nom court (maquette 085 § 4). */
    const val BAND_LABEL_MIN_DP: Float = 40f

    private const val SECONDS_PER_MINUTE = 60.0

    /** Les cinq segments dans l'ordre, chacun avec son début : somme des durées précédentes, transitions comprises. */
    fun spans(result: MultisportResult): List<LegSpan> {
        val durations = listOf(
            MultisportLeg.SWIM to result.swim.result.durationMinutes,
            MultisportLeg.T1 to result.t1Minutes,
            MultisportLeg.BIKE to result.bike.result.durationMinutes,
            MultisportLeg.T2 to result.t2Minutes,
            MultisportLeg.RUN to result.run.result.durationMinutes
        )
        var start = 0.0
        return durations.map { (leg, minutes) ->
            LegSpan(leg, start, minutes).also { start += minutes }
        }
    }

    /**
     * Bornes d'une prise du segment, en minutes depuis le départ de la séance : après la fenêtre sans glucides du début
     * et avant celle de la fin, lues dans les réglages du segment ([schedule]) ; vélo : de 15 min après son départ
     * jusqu'à sa fin.
     */
    fun bounds(span: LegSpan, schedule: ScheduleParameters): ClosedFloatingPointRange<Double> {
        val first = span.startMinutes + schedule.noCarbFirstMinutes
        val last = maxOf(first, span.endMinutes - schedule.noCarbLastMinutes)
        return first..last
    }

    /** Une prise à [minutes] du départ de la séance tombe dans les bornes du segment. */
    fun inBounds(minutes: Double, leg: LegScheduleState): Boolean = leg.bounds?.contains(minutes) == true

    /**
     * Échéancier de toute la séance (frise) : les prises des segments, décalées du début de leur segment, renumérotées
     * dans l'ordre du temps. Les identifiants des produits sont préfixés par le segment (deux segments peuvent avoir
     * une prise relue `r1`) : [displayKey]. Aucune fenêtre sans glucides : chaque prise est déjà dans les bornes de son
     * segment (et signalée, sinon, sur sa ligne dans la section du segment).
     */
    fun combined(legs: List<LegScheduleState>, totalMinutes: Double): CombinedSchedule? {
        val withSchedule = legs.filter { it.schedule != null }
        val first = withSchedule.firstOrNull()?.schedule ?: return null
        val entries = withSchedule.flatMap { leg ->
            val schedule = requireNotNull(leg.schedule)
            schedule.intakes.map { intake -> Triple(leg.leg, intake, leg.span.startMinutes + intake.atMinutes) }
        }.sortedWith(compareBy({ it.third }, { it.first.position }, { it.second.index }))
        val origin = mutableMapOf<Int, Pair<MultisportLeg, Int>>()
        val intakes = entries.mapIndexed { i, (leg, intake, at) ->
            origin[i + 1] = leg to intake.index
            intake.copy(
                index = i + 1,
                atMinutes = at,
                portions = intake.portions.map { PlanLine(it.item.copy(id = displayKey(leg, it.item.id)), it.quantity) }
            )
        }
        val schedule = IntakeSchedule(
            durationMinutes = totalMinutes,
            intervalMinutes = first.intervalMinutes,
            intakes = intakes,
            unplaced = emptyList(),
            carbsGrams = intakes.sumOf { it.carbsGrams },
            waterMl = intakes.sumOf { it.waterMl },
            sodiumMg = intakes.sumOf { it.sodiumMg },
            warnings = emptyList(),
            names = withSchedule.flatMap { leg ->
                requireNotNull(leg.schedule).names.map { (id, name) -> displayKey(leg.leg, id) to name }
            }.toMap(),
            engineVersion = ENGINE_VERSION,
            parameters = first.parameters.copy(
                noCarbFirstMinutes = 0.0,
                noCarbLastMinutes = 0.0,
                windowsApplyToAllIntakes = false
            )
        )
        return CombinedSchedule(schedule, origin)
    }

    /** Clé d'un produit d'un segment dans la frise de toute la séance. */
    fun displayKey(leg: MultisportLeg, key: String): String = "${leg.name}:$key"

    /**
     * Ce qu'il faut enregistrer : tous les produits (chacun avec la position de son segment, vélo puis course), et les
     * prises de chaque segment, décalées du début du segment (`plannedOffsetSec` sur l'axe de la séance), avec
     * `segmentPosition` et le lien vers leur produit (index dans la liste des produits).
     */
    fun toPlanned(legs: List<LegScheduleState>): Pair<List<PlannedItem>, List<PlannedIntake>> {
        val items = mutableListOf<PlannedItem>()
        val intakes = mutableListOf<PlannedIntake>()
        legs.forEach { leg ->
            val offset = items.size
            items += leg.lines.map { it.toPlannedItem().copy(segmentPosition = leg.leg.position) }
            val schedule = leg.schedule ?: return@forEach
            val startSec = (leg.span.startMinutes * SECONDS_PER_MINUTE).roundToInt()
            intakes += ScheduleMapping.toPlannedIntakes(schedule, leg.lines, leg.restored).map { planned ->
                PlannedIntake(
                    itemIndex = planned.itemIndex?.let { it + offset },
                    intake = planned.intake.copy(
                        plannedOffsetSec = planned.intake.plannedOffsetSec + startSec,
                        segmentPosition = leg.leg.position
                    )
                )
            }
        }
        return items to intakes
    }

    /**
     * Prises enregistrées du segment [span], en temps du segment : celles qui portent sa position, ou, sans position
     * (ne devrait pas exister), celles dont l'heure tombe dans le segment.
     */
    fun rowsOf(rows: List<ScheduledIntakeEntity>, span: LegSpan, spans: List<LegSpan>): List<ScheduledIntakeEntity> {
        val startSec = (span.startMinutes * SECONDS_PER_MINUTE).roundToInt()
        return rows.filter { row ->
            val position = row.segmentPosition
            if (position != null) {
                position == span.leg.position
            } else {
                legAt(row.plannedOffsetSec / SECONDS_PER_MINUTE, spans) == span.leg
            }
        }.map { it.copy(plannedOffsetSec = it.plannedOffsetSec - startSec) }
    }

    /** Segment (vélo ou course) d'une heure de la séance ; le vélo par défaut. */
    private fun legAt(minutes: Double, spans: List<LegSpan>): MultisportLeg {
        val run = spans.firstOrNull { it.leg == MultisportLeg.RUN }
        return if (run != null && minutes >= run.startMinutes) MultisportLeg.RUN else MultisportLeg.BIKE
    }

    /**
     * Bandes des segments sous l'axe de la frise : abscisses par [xOf] (minutes → dp, bornées à la séance). Une bande
     * porte son nom court seulement si elle fait au moins [BAND_LABEL_MIN_DP] de large ([nothing] : segments « rien
     * pendant », hachurés).
     */
    fun bands(spans: List<LegSpan>, nothing: Set<MultisportLeg>, xOf: (Double) -> Float): List<TimelineBand> =
        spans.map { span ->
            val start = xOf(span.startMinutes)
            val end = xOf(span.endMinutes)
            TimelineBand(span.leg, start, end, end - start >= BAND_LABEL_MIN_DP, span.leg in nothing)
        }
}
