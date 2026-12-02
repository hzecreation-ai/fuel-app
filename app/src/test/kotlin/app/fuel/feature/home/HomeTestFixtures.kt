package app.fuel.feature.home

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.engine.IntensityLevel

/** Séance prévue minimale, sans plan, pour remplir l'accueil dans les tests. */
internal fun plannedFixture(id: Long) = PlannedSession(
    SessionEntity(
        id = id,
        sport = Sport.CYCLING,
        plannedStartAt = 0L,
        durationMin = 90,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.EASY,
        status = SessionStatus.PLANNED,
        origin = SessionOrigin.MANUAL,
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 60.0,
        targetCarbsTotalG = 90.0,
        targetWaterMlph = 500.0,
        targetSodiumMgph = 500.0,
        calcDetailsJson = "{}"
    ),
    hasPlan = false
)

/**
 * Accueil plus haut que l'écran (10 séances prévues) : sert aux tests de défilement, de fin de liste sous la barre
 * flottante (ticket 062) et d'audit.
 */
internal val LONG_HOME_PLANNED: List<PlannedSession> = (1L..10L).map(::plannedFixture)
