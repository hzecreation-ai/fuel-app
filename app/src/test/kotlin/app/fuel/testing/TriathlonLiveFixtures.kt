package app.fuel.testing

import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SegmentSchedule
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.MultisportCalculation
import app.fuel.domain.MultisportCalculator
import app.fuel.domain.MultisportOutcome
import app.fuel.domain.SessionForm
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.toSegments
import app.fuel.domain.toSessionEntity
import app.fuel.engine.Sport
import app.fuel.engine.multisport.MultisportLeg
import kotlinx.coroutines.flow.first

/**
 * Triathlon M prévu, prêt à démarrer (ticket 085-e) : natation 32 min · T1 4 · vélo 75 · T2 2 · course 52 (format
 * prérempli du PO), 3 gels et un bidon sur le vélo, 2 gels sur la course ; prises du vélo à 20, 40 et 60 min de son
 * début, de la course à 15 et 35 min (dans les bornes rendues par le moteur : vélo 15 / 0, course 10 / 15).
 */
object TriathlonLiveFixtures {
    const val SWIM_MIN = 32
    const val T1_MIN = 4
    const val BIKE_MIN = 75
    const val T2_MIN = 2
    const val RUN_MIN = 52

    /** Début prévu du vélo et de la course, en minutes depuis le départ. */
    const val BIKE_START_MIN = SWIM_MIN + T1_MIN
    const val RUN_START_MIN = BIKE_START_MIN + BIKE_MIN + T2_MIN

    val BIKE_INTAKES_MIN = listOf(20, 40, 60)
    val RUN_INTAKES_MIN = listOf(15, 35)

    fun calculation(): MultisportCalculation {
        val request = TriathlonForm().withFormat(TriathlonPreset.STANDARD, hasFtp = false)
            .toRequest(SessionForm(sport = Sport.CYCLING, startTimeText = "08:00"), UserProfile())!!
        return (MultisportCalculator().calculate(request) as MultisportOutcome.Success).calculation
    }

    /** Enregistre le triathlon (statut `PLANNED`, départ prévu [plannedStartAt]) avec son ravito et ses horaires. */
    suspend fun create(sessions: SessionRepository, products: ProductRepository, plannedStartAt: Long = 0L): Long {
        val calculation = calculation()
        val segments = calculation.toSegments(emptyMap())
        check(segments.map { it.durationMin } == listOf(SWIM_MIN, T1_MIN, BIKE_MIN, T2_MIN, RUN_MIN)) {
            "durées du format M changées : ${segments.map { it.durationMin }}"
        }
        val library = products.products.first()
        val gel = library.first { it.builtInKey == "generic_gel_25g" }
        val drink = library.first { it.builtInKey == "generic_drink_500ml_60gpl" }
        val id = sessions.createMultisport(calculation.toSessionEntity(plannedStartAt, WeatherSource.NONE), segments)
        val bike = MultisportLeg.BIKE.position
        val run = MultisportLeg.RUN.position
        val items = listOf(
            PlannedItem(gel, 3.0).copy(segmentPosition = bike),
            PlannedItem(drink, 1.0).copy(segmentPosition = bike),
            PlannedItem(gel, 2.0).copy(segmentPosition = run)
        )
        val intakes = BIKE_INTAKES_MIN.map { intake(0, BIKE_START_MIN + it, bike) } +
            RUN_INTAKES_MIN.map { intake(2, RUN_START_MIN + it, run) }
        check(sessions.replaceMultisportSchedule(id, items, intakes, mapOf(bike to SegmentSchedule(20, 10))))
        return id
    }

    private fun intake(itemIndex: Int, minutes: Int, position: Int) = PlannedIntake(
        itemIndex,
        ScheduledIntakeEntity(
            sessionId = 0,
            plannedOffsetSec = minutes * 60,
            kind = IntakeKind.EAT,
            label = "Gel",
            carbsG = 25.0,
            waterMl = 0.0,
            sodiumMg = 0.0,
            segmentPosition = position
        )
    )
}
