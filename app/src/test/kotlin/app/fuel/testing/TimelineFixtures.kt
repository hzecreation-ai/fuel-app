package app.fuel.testing

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.engine.EngineResult
import app.fuel.engine.schedule.HydrationRhythm
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.feature.fueling.PlanItem
import app.fuel.feature.fueling.ScheduleUiState
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Séance réaliste du ticket 030 : 3 h de vélo au départ de 9:30, gels, gel caféiné, barre, pastille de sel et
 * deux bidons de boisson (piste hydratation continue). État construit avec le moteur, sans base.
 */
object TimelineFixtures {
    val START_AT_MS: Long = LocalDateTime.of(
        2026,
        11,
        30,
        9,
        30
    ).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    val gel = PlanItem("p1", 1L, ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0, sodiumMg = 50.0), 4.0)
    val caffeine = PlanItem(
        "p2",
        2L,
        ProductSnapshot(
            "Gel caféine",
            ProductType.GEL,
            carbsG = 25.0,
            caffeineMg = 75.0,
            iconName = ProductIcon.CAFFEINE.name,
            accentName = ProductAccent.OCHRE.name
        ),
        1.0
    )
    val bar = PlanItem("p3", 3L, ProductSnapshot("Barre 40 g", ProductType.BAR, carbsG = 40.0, sodiumMg = 80.0), 2.0)
    val salt = PlanItem(
        "p4",
        4L,
        ProductSnapshot("Pastille de sel", ProductType.SALT_TABLET, carbsG = 0.0, sodiumMg = 250.0),
        2.0
    )
    val drink = PlanItem(
        "p5",
        5L,
        ProductSnapshot("Boisson 500 mL", ProductType.DRINK, carbsG = 30.0, sodiumMg = 250.0, volumeMl = 500.0),
        2.0
    )

    fun session(durationMin: Int = 180, sport: Sport = Sport.CYCLING) = SessionEntity(
        id = 1,
        sport = sport,
        plannedStartAt = START_AT_MS,
        durationMin = durationMin,
        intensityMode = IntensityMode.RPE,
        status = SessionStatus.PLANNED,
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 75.0,
        targetCarbsTotalG = 225.0,
        targetWaterMlph = 500.0,
        targetSodiumMgph = 500.0,
        calcDetailsJson = "{}"
    )

    /** État de l'écran Horaires : solides dans les prises (toutes les 20 min), boissons sur la piste hydratation. */
    fun state(
        lines: List<PlanItem> = listOf(gel, caffeine, bar, salt, drink),
        durationMin: Int = 180,
        editable: Boolean = true
    ): ScheduleUiState {
        val solids = lines.filter { it.drinkVolumeMl == null }
        val names = lines.associate { it.key to it.snapshot.name }
        val schedule = (
            IntakeScheduler().schedule(solids.map { it.line }, durationMin.toDouble(), names, 20.0)
                as EngineResult.Success
            ).value
        val hydration = (
            HydrationRhythm().plan(lines.map { it.line }, durationMin.toDouble(), 10.0) as EngineResult.Success
            ).value
        return ScheduleUiState(
            loading = false,
            session = session(durationMin),
            lines = lines,
            schedule = schedule,
            hydration = hydration,
            editable = editable,
            dirty = true
        )
    }
}
