package app.fuel.feature.home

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
import app.fuel.engine.session.BeforeAdvice
import app.fuel.engine.session.CarbSnackAdvice
import app.fuel.engine.session.SessionAdvice
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 084-g (CA1, CA5 bis, CA9) : une séance sans prise pendant n'a ni ravito, ni horaires, ni « Démarrer » ; ses
 * conseils « avant » sont placés à l'heure d'horloge à partir du départ prévu.
 */
class HomeNothingDuringStepsTest {
    private val hour = 3_600_000L
    private val start = 7 * hour

    private fun pool(minutes: Double) = SessionRequest(
        sport = Sport.SWIMMING,
        intensityMode = IntensityMode.LEVEL,
        durationMinutes = minutes,
        level = IntensityLevel.EASY,
        bodyMassKg = 68.0,
        waterVenue = WaterVenue.POOL,
        waterTemperatureCelsius = 27.0
    )

    @Test
    fun `a session without intakes offers neither ravito nor schedule nor start`() {
        val item = plannedFixture(1).copy(nothingDuring = true, hasPlan = true, hasSchedule = true)
        assertEquals(HeroStep.NOTHING_DURING, item.heroStep())
        assertFalse(PlannedSessionSteps.scheduleEnabled(item))
        assertFalse(PlannedSessionStart.canStart(item, LocalDate.of(1970, 1, 1), ZoneOffset.UTC))
    }

    @Test
    fun `a session with intakes keeps its steps`() {
        val item = plannedFixture(1).copy(hasPlan = true, hasSchedule = true)
        assertEquals(HeroStep.READY, item.heroStep())
        assertTrue(PlannedSessionSteps.scheduleEnabled(item))
        assertTrue(PlannedSessionStart.canStart(item, LocalDate.of(1970, 1, 1), ZoneOffset.UTC))
    }

    @Test
    fun `before advice is timed from the start - meal 3 to 2 h, water before 2 h, snack in its window`() {
        val advice = SessionAdvice(
            before = listOf(BeforeAdvice.CARB_MEAL, BeforeAdvice.WATER_GLASS, BeforeAdvice.CARB_SNACK),
            snack = CarbSnackAdvice(30.0, 60.0, 60.0)
        )
        val timed = HomeAdviceModel.timed(advice, start)

        assertEquals(TimedAdvice(BeforeAdvice.CARB_MEAL, 4 * hour, 5 * hour), timed[0])
        assertEquals(TimedAdvice(BeforeAdvice.WATER_GLASS, null, 5 * hour), timed[1])
        assertEquals(TimedAdvice(BeforeAdvice.CARB_SNACK, 6 * hour, 7 * hour, 30.0, 60.0), timed[2])
        assertEquals("04:00", clockOf(timed[0].fromMs!!, ZoneOffset.UTC))
    }

    @Test
    fun `no advice for common rules, no snack line without its quantities`() {
        assertTrue(HomeAdviceModel.timed(SessionAdvice.NONE, start).isEmpty())
        val broken = SessionAdvice(before = listOf(BeforeAdvice.CARB_SNACK), snack = null)
        assertTrue(HomeAdviceModel.timed(broken, start).isEmpty())
    }

    @Test
    fun `a saved pool session gives nothing during and the engine advice in one recalculation`() {
        val calculation = (SessionCalculator().calculate(pool(120.0)) as SessionOutcome.Success).calculation
        val outlook = SavedSessionIntakes.outlook(calculation.toSessionEntity(start, WeatherSource.NONE))

        assertTrue(outlook.nothingDuring)
        assertEquals(calculation.advice, outlook.advice)
        assertTrue(BeforeAdvice.CARB_MEAL in outlook.advice.before)
    }

    @Test
    fun `a saved cycling session has no advice`() {
        val ride = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5)
        val calculation = (SessionCalculator().calculate(ride) as SessionOutcome.Success).calculation
        val outlook = SavedSessionIntakes.outlook(calculation.toSessionEntity(start, WeatherSource.NONE))

        assertFalse(outlook.nothingDuring)
        assertEquals(SessionAdvice.NONE, outlook.advice)
        assertNull(outlook.advice.snack)
    }
}
