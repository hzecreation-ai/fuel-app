package app.fuel.feature.home

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.engine.IntensityLevel
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.intervals.StepKind
import app.fuel.network.intervals.StepTarget
import app.fuel.network.intervals.TargetKind
import app.fuel.network.intervals.WorkoutSegment
import app.fuel.network.intervals.WorkoutStep
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Données inventées du ticket 082, calquées sur la maquette (`docs/design/082-accueil-calendrier.svg`) : mercredi
 * 2 décembre 2026, deux séances aujourd'hui (une de l'appli « À composer » venue d'Intervals.icu, une Intervals.icu
 * pas encore planifiée), vendredi 4 une séance prête et la séance « Endurance + Strides » détaillée (sans heure), des
 * séances passées (terminée, pas démarrée) et d'autres dans le mois.
 */
internal object HomeSessionsFixtures {
    val zone: ZoneId = ZoneId.of("Europe/Paris")
    val today: LocalDate = LocalDate.of(2026, 12, 2)
    val clock: Clock = Clock.fixed(today.atTime(7, 10).atZone(zone).toInstant(), zone)
    val friday: LocalDate = LocalDate.of(2026, 12, 4)
    val saturday: LocalDate = LocalDate.of(2026, 12, 5)

    private fun ms(date: LocalDate, hour: Int, minute: Int = 0) =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    fun session(
        id: Long,
        date: LocalDate,
        hour: Int,
        minute: Int,
        minutes: Int,
        name: String? = null,
        externalId: String? = null,
        status: SessionStatus = SessionStatus.PLANNED,
        sport: Sport = Sport.CYCLING
    ) = SessionEntity(
        id = id,
        sport = sport,
        plannedStartAt = ms(date, hour, minute),
        durationMin = minutes,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.TEMPO,
        status = status,
        origin = if (externalId != null) SessionOrigin.INTERVALS else SessionOrigin.MANUAL,
        originExternalId = externalId,
        originName = name,
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 75.0,
        targetCarbsTotalG = 90.0,
        targetWaterMlph = 600.0,
        targetSodiumMgph = 500.0,
        calcDetailsJson = "{}"
    )

    private val strides = listOf(
        WorkoutSegment(900.0, 50.0, 75.0),
        WorkoutSegment(15.0, 106.0, 106.0),
        WorkoutSegment(225.0, 65.0, 65.0),
        WorkoutSegment(15.0, 106.0, 106.0),
        WorkoutSegment(225.0, 65.0, 65.0),
        WorkoutSegment(480.0, 70.0, 70.0),
        WorkoutSegment(300.0, 65.0, 45.0)
    )

    private fun target(start: Double, end: Double = start) = StepTarget(TargetKind.POWER, start, end, "%ftp")

    val steps: List<WorkoutStep> = listOf(
        WorkoutStep.Single(null, StepKind.WARMUP, 900.0, null, target(50.0, 75.0), true, false, 62.5),
        WorkoutStep.Repeat(
            8,
            "8x",
            listOf(
                WorkoutStep.Single("Effort", StepKind.WORK, 15.0, null, target(106.0), false, false, 106.0),
                WorkoutStep.Single("Récupération", StepKind.WORK, 225.0, null, target(65.0), false, false, 65.0)
            )
        ),
        WorkoutStep.Single("Endurance", StepKind.WORK, 480.0, null, target(70.0), false, false, 70.0),
        WorkoutStep.Single(null, StepKind.COOLDOWN, 300.0, null, target(65.0, 45.0), true, false, 55.0)
    )

    fun workout(
        id: String,
        name: String,
        start: LocalDateTime,
        minutes: Int,
        sport: Sport = Sport.CYCLING,
        segments: List<WorkoutSegment> = emptyList(),
        defaulted: Boolean = false,
        description: String? = null,
        steps: List<WorkoutStep> = emptyList()
    ) = PlannedWorkout(
        id, name, "WORKOUT", null, sport, start, minutes, null, null, null, null, null, null, null, emptySet(),
        segments = segments, startTimeDefaulted = defaulted, description = description, steps = steps
    )

    /** Séance détaillée de l'écran 5 (vendredi 4, heure non précisée). */
    val detailed: PlannedWorkout = workout(
        "e-strides",
        "Endurance + Strides 60min — 8×15s/225s @ 106%",
        friday.atStartOfDay(),
        60,
        segments = strides,
        description = "Endurance en zone 2 avec 8 lignes droites en souplesse, cadence haute, assis.",
        steps = steps
    )

    val sessions: List<PlannedSession> = listOf(
        PlannedSession(
            session(1, today, 8, 0, 55, "Endurance + Strides 55min — 1×30s/5min @ 150%", "e-today"),
            hasPlan = false
        ),
        PlannedSession(session(2, friday, 22, 45, 60), hasPlan = true, hasSchedule = true, intakeCount = 4),
        PlannedSession(session(3, today.minusDays(2), 9, 0, 90, status = SessionStatus.DONE), hasPlan = true),
        PlannedSession(session(4, today.minusDays(1), 18, 0, 45, sport = Sport.RUNNING), hasPlan = false),
        PlannedSession(session(5, LocalDate.of(2026, 12, 11), 7, 0, 60), hasPlan = false)
    )

    val items: List<UpcomingItem> = listOf(
        UpcomingItem(
            workout(
                "e-today",
                "Endurance + Strides 55min — 1×30s/5min @ 150%",
                today.atTime(8, 0),
                55,
                segments = strides
            ),
            savedSessionId = 1,
            needsInput = false
        ),
        UpcomingItem(
            workout("e-tempo", "Tempo 2×12min — Z3", today.atTime(18, 30), 50, segments = strides),
            savedSessionId = null,
            needsInput = false
        ),
        UpcomingItem(detailed, savedSessionId = null, needsInput = false),
        UpcomingItem(
            workout("e-run", "Footing", LocalDate.of(2026, 12, 9).atTime(12, 0), 45, Sport.RUNNING),
            savedSessionId = null,
            needsInput = false
        ),
        UpcomingItem(
            workout("e-past", "Seuil oublié", today.minusDays(1).atTime(12, 0), 60),
            savedSessionId = null,
            needsInput = false
        )
    )

    val agenda = HomeAgenda(sessions = sessions, items = items)

    val upcoming = UpcomingUi(
        available = true,
        connected = true,
        loaded = true,
        items = items.filter { it.workout.start!!.toLocalDate() >= today },
        lastUpdateMillis = clock.millis()
    )

    /** Séances prévues à partir d'aujourd'hui (bloc héros), comme `HomeViewModel.planned`. */
    val planned: List<PlannedSession> =
        sessions.filter { it.session.status == SessionStatus.PLANNED && it.session.plannedStartAt >= ms(today, 0) }
}
