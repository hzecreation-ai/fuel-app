package app.fuel.feature.fueling

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SavedSessionIntakes
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 084-f (CA6) : « rien pendant » d'une séance enregistrée, d'après le calcul refait (`intakesDuring`) ; si seules
 * les cibles enregistrées comptent, des cibles toutes nulles. L'accueil et l'historique lisent la même décision dans
 * `domain/` (`SavedSessionIntakes`) : elle doit toujours égaler celle de [SessionTargets].
 */
class SwimmingSessionTargetsTest {
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    /** Cibles de « Composer le ravito », après contrôle de l'accord avec l'accueil et l'historique. */
    private fun targetsOf(session: SessionEntity): SessionTargets {
        val targets = SessionTargets.of(session)
        assertEquals(targets.nothingDuring, SavedSessionIntakes.nothingDuring(session))
        return targets
    }

    private fun saved(request: SessionRequest) =
        (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
            .toSessionEntity(plannedStartAt = 1_000L, weatherSource = WeatherSource.NONE)

    private fun swim(venue: WaterVenue, feedSupport: Boolean, minutes: Double = 180.0) = SessionRequest(
        sport = waterSport,
        intensityMode = IntensityMode.LEVEL,
        durationMinutes = minutes,
        level = IntensityLevel.TEMPO,
        waterVenue = venue,
        feedSupport = feedSupport
    )

    @Test
    fun `a pool session is nothing during, recalculated`() {
        val pool = saved(swim(WaterVenue.POOL, feedSupport = false, minutes = 60.0))

        val targets = targetsOf(pool)

        assertEquals(TargetsSource.RECALCULATED, targets.source)
        assertTrue(targets.nothingDuring)
        assertEquals(0.0, targets.targets.carbsGramsPerHour, 0.0)
    }

    @Test
    fun `an open water session with feed support has intakes`() {
        val fed = targetsOf(saved(swim(WaterVenue.OPEN_WATER, feedSupport = true)))

        assertEquals(TargetsSource.RECALCULATED, fed.source)
        assertFalse(fed.nothingDuring)
    }

    @Test
    fun `unreadable input - all saved targets at zero mean nothing during, otherwise intakes`() {
        val pool = saved(swim(WaterVenue.OPEN_WATER, feedSupport = false)).copy(inputsJson = "{")
        val onlySaved = targetsOf(pool)
        assertEquals(TargetsSource.SAVED_CARBS_ONLY, onlySaved.source)
        assertTrue(onlySaved.nothingDuring)

        val fed = saved(swim(WaterVenue.OPEN_WATER, feedSupport = true)).copy(inputsJson = "{")
        assertFalse(targetsOf(fed).nothingDuring)
    }

    @Test
    fun `saved targets that differ from the recalculation decide too`() {
        val pool = saved(swim(WaterVenue.POOL, feedSupport = false, minutes = 60.0))
        val changed = pool.copy(targetCarbsGph = 30.0)

        val targets = targetsOf(changed)

        assertEquals(TargetsSource.SAVED, targets.source)
        assertFalse(targets.nothingDuring)
    }

    @Test
    fun `cycling, running and trail sessions always have intakes`() {
        listOf(
            SessionRequest(Sport.CYCLING, IntensityMode.LEVEL, durationMinutes = 90.0, level = IntensityLevel.EASY),
            SessionRequest(Sport.RUNNING, IntensityMode.RPE, durationMinutes = 45.0, rpe = 4),
            SessionRequest(Sport.TRAIL, IntensityMode.LEVEL, durationMinutes = 240.0, level = IntensityLevel.TEMPO)
        ).forEach { request ->
            assertFalse(request.sport.name, targetsOf(saved(request)).nothingDuring)
        }
    }
}
