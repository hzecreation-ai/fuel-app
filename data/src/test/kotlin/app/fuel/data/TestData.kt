package app.fuel.data

import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.Sport

/** Fabriques de données de test. */
object TestData {
    fun session(sport: Sport = Sport.CYCLING, plannedStartAt: Long = 1_000_000L): SessionEntity = SessionEntity(
        sport = sport,
        plannedStartAt = plannedStartAt,
        durationMin = 180,
        intensityMode = IntensityMode.IF,
        intensityValue1 = 0.7,
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 80.0,
        targetCarbsTotalG = 240.0,
        targetWaterMlph = 600.0,
        targetSodiumMgph = 500.0,
        calcDetailsJson = "[]"
    )

    fun intake(
        offsetSec: Int,
        carbsG: Double,
        waterMl: Double = 0.0,
        sodiumMg: Double = 0.0,
        status: IntakeStatus = IntakeStatus.PENDING
    ): ScheduledIntakeEntity = ScheduledIntakeEntity(
        sessionId = 0,
        plannedOffsetSec = offsetSec,
        kind = IntakeKind.EAT,
        label = "Prise $offsetSec",
        carbsG = carbsG,
        waterMl = waterMl,
        sodiumMg = sodiumMg,
        status = status
    )
}
