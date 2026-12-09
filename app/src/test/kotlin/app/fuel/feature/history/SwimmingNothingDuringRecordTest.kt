package app.fuel.feature.history

import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Revue + QA du 084-f (CA6) : la fiche d'une séance enregistrée lit « rien pendant » dans le calcul refait
 * (`recordWithTargetsOf`) ; la liste de l'historique (`recordOf`) ne le calcule pas.
 */
class SwimmingNothingDuringRecordTest {
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }
    private val profile = UserProfile(mainSport = Sport.CYCLING, weightKg = 70.0)

    private fun details(request: SessionRequest): SessionDetails {
        val session = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
            .toSessionEntity(plannedStartAt = 1_000L, weatherSource = WeatherSource.NONE)
        return SessionDetails(session, emptyList(), emptyList(), null)
    }

    private fun swim(venue: WaterVenue, feedSupport: Boolean, minutes: Double) = SessionRequest(
        sport = waterSport,
        intensityMode = IntensityMode.LEVEL,
        durationMinutes = minutes,
        level = IntensityLevel.TEMPO,
        waterVenue = venue,
        feedSupport = feedSupport
    )

    @Test
    fun `the record of a pool session says nothing during, the list record does not compute it`() {
        val pool = details(swim(WaterVenue.POOL, feedSupport = false, minutes = 60.0))

        assertTrue(recordWithTargetsOf(pool, profile).nothingDuring)
        assertFalse(recordOf(pool, profile).nothingDuring)
    }

    @Test
    fun `open water with feed support, cycling and running records have intakes`() {
        listOf(
            swim(WaterVenue.OPEN_WATER, feedSupport = true, minutes = 180.0),
            SessionRequest(Sport.CYCLING, IntensityMode.LEVEL, durationMinutes = 90.0, level = IntensityLevel.EASY),
            SessionRequest(Sport.RUNNING, IntensityMode.RPE, durationMinutes = 45.0, rpe = 4)
        ).forEach { request ->
            assertFalse(request.sport.name, recordWithTargetsOf(details(request), profile).nothingDuring)
        }
    }
}
