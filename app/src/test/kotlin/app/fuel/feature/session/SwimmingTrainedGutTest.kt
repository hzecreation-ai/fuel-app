package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionOutcome
import app.fuel.domain.StartDay
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.WaterVenue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 084-f (CA4, CA8) : le réglage « intestin entraîné » du profil atteint le moteur pour un sport dont les règles
 * ont un plafond « intestin entraîné » (natation : 90 g/h au-delà de 2 h 30, décision PO Q4) ; la course, sans ce
 * plafond, ne le reçoit toujours pas (ticket 097).
 */
class SwimmingTrainedGutTest {
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }
    private val trained = UserProfile(mainSport = Sport.CYCLING, weightKg = 70.0, trainedGut = true)

    private val openWater = SessionForm(
        sport = waterSport,
        intensityMode = IntensityMode.LEVEL,
        level = IntensityLevel.TEMPO,
        startDay = StartDay.TOMORROW,
        startTimeText = "08:00",
        durationHoursText = "3",
        durationMinutesText = "0",
        waterVenue = WaterVenue.OPEN_WATER,
        feedSupport = true
    )

    @Test
    fun `swimming sends the trained gut setting and gets the 90 g cap beyond 2 h 30`() {
        val request = openWater.toRequest(trained)!!
        assertTrue(request.trainedGut)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        assertEquals(90.0, calculation.carbs.step(StepId.SOFT_CAP)!!, 0.0)

        assertFalse(openWater.toRequest(trained.copy(trainedGut = false))!!.trainedGut)
    }

    @Test
    fun `running still never sends it`() {
        val running = Sport.entries.first {
            !it.supportsPower && !it.supportsCourseEstimate && it.waterVenues.isEmpty()
        }
        val run = openWater.withSport(running, hasFtp = false)
        assertFalse(run.toRequest(trained)!!.trainedGut)
    }

    /** Revue + QA du 084-f : le trail et le vélo sans capteur (sans plafond « intestin entraîné ») ne le reçoivent pas. */
    @Test
    fun `trail and cycling without power still never send it`() {
        val trail = openWater.withSport(Sport.TRAIL, hasFtp = false)
        assertFalse(trail.toRequest(trained)!!.trainedGut)

        val cycling = openWater.withSport(Sport.CYCLING, hasFtp = false)
        assertEquals(IntensityMode.LEVEL, cycling.intensityMode)
        assertFalse(cycling.toRequest(trained)!!.trainedGut)
    }
}
