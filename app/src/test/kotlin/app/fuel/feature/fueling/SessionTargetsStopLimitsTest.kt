package app.fuel.feature.fueling

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.golden.GoldenParameters
import app.fuel.domain.toResult
import app.fuel.domain.toSessionEntity
import app.fuel.engine.EngineParameters
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.engine.composition.StopLimits
import app.fuel.engine.session.compositionTargets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * BUG-209 (ticket 119, CA6 quinquies) : limite par arrêt (`CompositionTargets.stopLimits`) d'une séance relue. Séance
 * v8 : aucune limite (proposition d'avant) ; séance v9 : la limite du calcul refait, aussi quand les cibles
 * enregistrées priment (chemin `SAVED`) ; cible glucides seule : aucune.
 */
class SessionTargetsStopLimitsTest {
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    private val request = SessionRequest(
        sport = waterSport,
        intensityMode = IntensityMode.LEVEL,
        durationMinutes = 130.0,
        level = IntensityLevel.THRESHOLD,
        bodyMassKg = 70.0,
        waterVenue = WaterVenue.OPEN_WATER,
        waterTemperatureCelsius = 22.0,
        feedSupport = true
    )

    private fun saved(parameters: EngineParameters = EngineParameters.DEFAULT): SessionEntity =
        (SessionCalculator(parameters).calculate(request) as SessionOutcome.Success).calculation
            .toSessionEntity(plannedStartAt = 1_000L, weatherSource = WeatherSource.NONE)

    @Test
    fun `a v9 swim keeps its stop limits, recalculated or saved`() {
        val session = saved()
        val recalculated = SessionTargets.of(session)
        assertEquals(TargetsSource.RECALCULATED, recalculated.source)
        assertEquals(StopLimits(2, 60.0, 300.0), recalculated.targets.stopLimits)

        // Cibles enregistrées différentes du calcul refait : elles priment, la limite par arrêt reste.
        val changed = SessionTargets.of(session.copy(targetCarbsGph = session.targetCarbsGph - 5.0))
        assertEquals(TargetsSource.SAVED, changed.source)
        assertEquals(recalculated.targets.stopLimits, changed.targets.stopLimits)
    }

    @Test
    fun `a v8 swim and a carbs-only session have no stop limits`() {
        val v8 = GoldenParameters.of(GoldenParameters.V8)
        val session = saved(v8).copy(paramsJson = GoldenParameters.rawJson(GoldenParameters.V8)!!, engineVersion = 8)
        val targets = SessionTargets.of(session)
        assertEquals(TargetsSource.RECALCULATED, targets.source)
        assertNull(targets.targets.stopLimits)
        // Même cibles que la composition d'avant BUG-209 : celles du calcul v8, sans limite.
        val calculation = (SessionCalculator(v8).calculate(request) as SessionOutcome.Success).calculation
        assertEquals(calculation.toResult().compositionTargets(), targets.targets)

        val carbsOnly = SessionTargets.of(saved().copy(inputsJson = "{"))
        assertEquals(TargetsSource.SAVED_CARBS_ONLY, carbsOnly.source)
        assertNull(carbsOnly.targets.stopLimits)

        // Paramètres enregistrés illisibles : pas de limite reprise.
        val unreadable = SessionTargets.of(saved().copy(paramsJson = "{"))
        assertNull(unreadable.targets.stopLimits)
    }
}
