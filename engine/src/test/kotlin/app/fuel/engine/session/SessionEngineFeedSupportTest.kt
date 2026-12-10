package app.fuel.engine.session

import app.fuel.engine.DuringEffortPolicy
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.Sport
import app.fuel.engine.SportRules
import app.fuel.engine.WaterVenue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Ravitaillement déclaré (ticket 084-b, CA4) : `WITH_FEED_SUPPORT` + `feedSupport` ⇒ décision selon la durée minimale
 * (prises seulement **strictement** au-delà, décision PO du 08/12/2026, Q3) ; sans ravitaillement ⇒
 * `None(NO_FEED_SUPPORT)`, la politique du sport primant sur la durée. Règles non communes construites dans le test
 * (`Sport.SWIMMING`, seul sport d'eau depuis le ticket 084-c, + `SportRules` du test, comme au 111).
 */
class SessionEngineFeedSupportTest {
    private val swimLike =
        SportRules(duringEffort = DuringEffortPolicy.WITH_FEED_SUPPORT, minDurationForIntakesMinutes = 90.0)

    private fun session(minutes: Double, feedSupport: Boolean) = SessionInput(
        Sport.SWIMMING,
        SessionIntensity.Perceived.Rpe(6),
        minutes,
        water = WaterConditions(WaterVenue.OPEN_WATER),
        feedSupport = feedSupport
    )

    /** Calcul avec [rules] pour le sport de [input] (règles communes par défaut, pas celles de la natation). */
    private fun success(input: SessionInput, rules: SportRules = SportRules.COMMON): SessionResult {
        val parameters =
            EngineParameters.DEFAULT.copy(sportRules = EngineParameters.DEFAULT.sportRules + (input.sport to rules))
        val result = SessionEngine(parameters).calculate(input)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }

    private fun decision(minutes: Double, feedSupport: Boolean, rules: SportRules = swimLike) =
        success(session(minutes, feedSupport), rules).intakesDuring

    @Test
    fun `with a declared feed support, intakes only strictly beyond the minimum duration`() {
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.DURATION), decision(60.0, feedSupport = true))
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.DURATION), decision(90.0, feedSupport = true))
        assertEquals(IntakesDuringEffort.Allowed, decision(90.5, feedSupport = true))
        assertEquals(IntakesDuringEffort.Allowed, decision(180.0, feedSupport = true))
    }

    @Test
    fun `allowed with a feed support gives the common figures`() {
        val allowed = success(session(180.0, feedSupport = true), swimLike)
        val common = success(session(180.0, feedSupport = true))
        assertEquals(common.carbs, allowed.carbs)
        assertEquals(common.hydration, allowed.hydration)
        assertEquals(swimLike, allowed.rules)
    }

    @Test
    fun `without a feed support, the sport policy takes precedence over the duration`() {
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.NO_FEED_SUPPORT), decision(60.0, feedSupport = false))
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.NO_FEED_SUPPORT), decision(90.0, feedSupport = false))
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.NO_FEED_SUPPORT), decision(180.0, feedSupport = false))
    }

    @Test
    fun `with a zero minimum duration, a declared feed support always allows intakes`() {
        val rules = SportRules(duringEffort = DuringEffortPolicy.WITH_FEED_SUPPORT)
        assertEquals(IntakesDuringEffort.Allowed, decision(1.0, feedSupport = true, rules = rules))
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.NO_FEED_SUPPORT), decision(1.0, false, rules))
    }

    @Test
    fun `the feed support is read only by the WITH_FEED_SUPPORT policy`() {
        val never = SportRules(duringEffort = DuringEffortPolicy.NEVER)
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.SPORT), decision(180.0, feedSupport = true, rules = never))
        // Règles communes : le ravitaillement déclaré ne change rien (calcul v7).
        for (feedSupport in listOf(true, false)) {
            val result = success(session(180.0, feedSupport))
            assertEquals(IntakesDuringEffort.Allowed, result.intakesDuring)
            assertEquals(success(session(180.0, feedSupport = false)).carbs, result.carbs)
            assertEquals(success(session(180.0, feedSupport = false)).hydration, result.hydration)
        }
        assertEquals(
            IntakesDuringEffort.Allowed,
            decision(1.0, feedSupport = false, rules = SportRules(duringEffort = DuringEffortPolicy.ALWAYS))
        )
    }

    @Test
    fun `entries default to the v7 behaviour`() {
        val input = SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(6), 120.0)
        assertEquals(null, input.water)
        assertEquals(false, input.feedSupport)
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.NO_FEED_SUPPORT), success(input, swimLike).intakesDuring)
    }
}
