package app.fuel.domain

import app.fuel.data.model.IntensityMode
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import app.fuel.engine.session.AirConditions
import app.fuel.engine.session.Athlete
import app.fuel.engine.session.SessionCourse
import app.fuel.engine.session.SessionEngine
import app.fuel.engine.session.SessionInput
import app.fuel.engine.session.SessionIntensity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA du ticket 110 : l'adaptateur `SessionRequest` → `SessionInput` recopie chaque champ, y compris les champs de
 * compatibilité v7 (`rpe` et IF déclaré en mode puissance sur un sport sans puissance) que le corpus figé du 109
 * n'exerce pas en mode Pmoy + VI (mutations de l'adaptateur restées vertes au corpus).
 */
class SessionCalculatorAdapterQaTest {
    private val full = SessionRequest(
        sport = Sport.TRAIL,
        intensityMode = IntensityMode.IF,
        durationMinutes = 150.0,
        ftpWatts = 250.0,
        intensityFactor = 0.8,
        averagePowerWatts = 190.0,
        variabilityIndex = 1.05,
        rpe = 7,
        level = IntensityLevel.THRESHOLD,
        distanceKm = 21.0,
        elevationGainM = 900.0,
        temperatureCelsius = 28.0,
        relativeHumidityPercent = 60.0,
        sweatProfile = SweatProfile.HEAVY,
        bodyMassKg = 72.0,
        plannedWorkJoules = 1_800_000.0,
        peakTemperatureCelsius = 33.0,
        peakRelativeHumidityPercent = 45.0,
        blocksAveragePowerWatts = 205.0,
        trainedGut = true
    )

    private fun expected(intensity: SessionIntensity) = SessionInput(
        sport = Sport.TRAIL,
        intensity = intensity,
        durationMinutes = 150.0,
        course = SessionCourse(21.0, 900.0),
        air = AirConditions(28.0, 60.0, 33.0, 45.0),
        athlete = Athlete(SweatProfile.HEAVY, null, 72.0, trainedGut = true)
    )

    @Test
    fun `every field of the request reaches the engine input, for each intensity mode`() {
        assertEquals(
            expected(SessionIntensity.Power.ByIntensityFactor(0.8, 250.0, 1.05, 1_800_000.0, rpe = 7)),
            full.toInput()
        )
        assertEquals(
            expected(
                SessionIntensity.Power.ByAveragePower(190.0, 250.0, 1.05, 1_800_000.0, rpe = 7, intensityFactor = 0.8)
            ),
            full.copy(intensityMode = IntensityMode.POWER_VI).toInput()
        )
        assertEquals(
            expected(SessionIntensity.Perceived.Rpe(7)),
            full.copy(intensityMode = IntensityMode.RPE).toInput()
        )
        assertEquals(
            expected(SessionIntensity.Perceived.Level(IntensityLevel.THRESHOLD)),
            full.copy(intensityMode = IntensityMode.LEVEL).toInput()
        )
    }

    @Test
    fun `no distance gives no course, and a course without elevation keeps it absent`() {
        assertEquals(null, full.copy(distanceKm = null).toInput().course)
        assertEquals(SessionCourse(21.0, null), full.copy(elevationGainM = null).toInput().course)
    }

    @Test
    fun `running in average power mode keeps the v7 behaviour, declared RPE for carbs and declared IF for water`() {
        val request = SessionRequest(
            sport = Sport.RUNNING,
            intensityMode = IntensityMode.POWER_VI,
            durationMinutes = 120.0,
            ftpWatts = 250.0,
            intensityFactor = 0.75,
            averagePowerWatts = 200.0,
            rpe = 6
        )
        val outcome = SessionCalculator().calculate(request)
        assertTrue("attendu un succès, obtenu $outcome", outcome is SessionOutcome.Success)
        val calculation = (outcome as SessionOutcome.Success).calculation
        val byRpe = SessionCalculator().calculate(
            SessionRequest(Sport.RUNNING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 6)
        ) as SessionOutcome.Success
        assertEquals(byRpe.calculation.carbs, calculation.carbs)
        // Ticket 111 (D1) : les calculateurs sont `internal` au moteur ; l'entrée est écrite en clair ici, et
        // `SessionEngineTest` prouve que ce calcul = `HydrationCalculator` avec l'IF déclaré 0,75 (Q-110-1).
        val water = SessionEngine().calculate(
            SessionInput(
                Sport.RUNNING,
                SessionIntensity.Power.ByAveragePower(200.0, 250.0, rpe = 6, intensityFactor = 0.75),
                120.0
            )
        )
        assertEquals((water as EngineResult.Success).value.hydration, calculation.hydration)
    }
}
