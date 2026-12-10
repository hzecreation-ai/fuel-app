package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.engine.schedule.IntakeScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Ticket 084-g (note de la revue 084-f, maquette 084-a § 3) : bloc « À l'arrêt, toutes les 30 min » du résultat d'eau
 * libre avec ravitaillement, chiffres lus dans l'échéancier du moteur (mêmes arrêts que le plan et la carte).
 */
class ResultWaterStopsTest {
    private fun calculation(request: SessionRequest) =
        (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation

    private fun swim(venue: WaterVenue, minutes: Double, feed: Boolean) = SessionRequest(
        sport = Sport.SWIMMING,
        intensityMode = IntensityMode.LEVEL,
        durationMinutes = minutes,
        level = IntensityLevel.TEMPO,
        bodyMassKg = 68.0,
        waterVenue = venue,
        waterTemperatureCelsius = 20.0,
        wetsuit = venue == WaterVenue.OPEN_WATER,
        feedSupport = feed
    )

    @Test
    fun `open water 3 h with feed support - 4 stops every 30 min from 1 h to 2 h 30, none in the last 15 min`() {
        val stops = ResultScreenModel.waterStops(calculation(swim(WaterVenue.OPEN_WATER, 180.0, feed = true)))!!
        // Ticket 119 : plus le plafond par arrêt des règles de la natation (60 g, 300 mL).
        assertEquals(WaterStops(30, 4, 60.0, 150.0, 15, 60.0, 300.0), stops)
    }

    @Test
    fun `the stops are those of the schedule`() {
        val calculation = calculation(swim(WaterVenue.OPEN_WATER, 240.0, feed = true))
        val parameters = calculation.parameters
        val slots = IntakeScheduler(parameters.scheduleFor(Sport.SWIMMING)).carbSlots(240.0, 30.0)
        val stops = ResultScreenModel.waterStops(calculation)!!
        assertEquals(slots.size, stops.count)
        assertEquals(slots.first(), stops.firstMinutes, 1e-9)
        assertEquals(slots.last(), stops.lastMinutes, 1e-9)
    }

    @Test
    fun `no block for a session without intakes nor for a land sport`() {
        assertNull(ResultScreenModel.waterStops(calculation(swim(WaterVenue.POOL, 120.0, feed = false))))
        assertNull(ResultScreenModel.waterStops(calculation(swim(WaterVenue.OPEN_WATER, 180.0, feed = false))))
        assertNull(ResultScreenModel.waterStops(calculation(swim(WaterVenue.OPEN_WATER, 90.0, feed = true))))
        val ride = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 180.0, rpe = 5)
        assertNull(ResultScreenModel.waterStops(calculation(ride)))
    }
}
