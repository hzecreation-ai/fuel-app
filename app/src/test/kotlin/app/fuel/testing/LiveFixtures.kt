package app.fuel.testing

import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedIntake
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.session.toSessionEntity

/** Séances et prises de test pour la séance en cours (ticket 015). */
object LiveFixtures {
    /** Séance minimale (sans passer par le moteur) : vélo, cibles 60 g/h, 500 mL/h, 400 mg/h. */
    fun session(
        id: Long = 1,
        status: SessionStatus = SessionStatus.RUNNING,
        startedAt: Long? = 0L,
        pausedAt: Long? = null,
        pausedTotalMs: Long = 0,
        durationMin: Int = 120,
        intervalMin: Int? = 20
    ) = SessionEntity(
        id = id,
        sport = Sport.CYCLING,
        plannedStartAt = 0L,
        durationMin = durationMin,
        intensityMode = IntensityMode.RPE,
        intensityValue1 = 5.0,
        status = status,
        startedAt = startedAt,
        pausedAt = pausedAt,
        pausedTotalMs = pausedTotalMs,
        inputsJson = "{}",
        engineVersion = 3,
        paramsJson = "{}",
        targetCarbsGph = 60.0,
        targetCarbsTotalG = 120.0,
        targetWaterMlph = 500.0,
        targetSodiumMgph = 400.0,
        calcDetailsJson = "{}",
        intakeIntervalMin = intervalMin
    )

    fun intake(
        id: Long,
        offsetMin: Int,
        status: IntakeStatus = IntakeStatus.PENDING,
        label: String = "Gel",
        carbs: Double = 25.0,
        sessionId: Long = 1
    ) = ScheduledIntakeEntity(
        id = id,
        sessionId = sessionId,
        plannedOffsetSec = offsetMin * 60,
        kind = IntakeKind.EAT,
        label = label,
        carbsG = carbs,
        waterMl = 0.0,
        sodiumMg = 0.0,
        status = status
    )

    /** Séance prévue calculée par le moteur (vélo, RPE 5), au statut `PLANNED`. */
    fun plannedEntity(durationMinutes: Double = 120.0): SessionEntity {
        val request = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = durationMinutes, rpe = 5)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        return calculation.toSessionEntity(0L, WeatherSource.NONE).copy(status = SessionStatus.PLANNED)
    }

    /** [count] prises de gel toutes les [everyMin] minutes, à partir de [firstMin]. */
    fun plannedIntakes(count: Int, everyMin: Int = 20, firstMin: Int = everyMin, label: String = "Gel") =
        (0 until count).map { i ->
            PlannedIntake(
                itemIndex = null,
                intake = intake(0, firstMin + i * everyMin, label = label, sessionId = 0)
            )
        }
}
