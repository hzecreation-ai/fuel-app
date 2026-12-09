package app.fuel.feature.session

import androidx.annotation.StringRes
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.domain.CalcDetailsSnapshot
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.engine.AssumptionCode
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * BUG-205 : « Hypothèses retenues » du détail d'une séance de natation. Sans prise, rien sur une cible ni sur la perte
 * d'eau tolérée (tri du moteur) ; textes choisis d'après la séance (propositions du PO, relecture du 084-f, Q2 et Q3).
 * Vélo, course et trail : même liste et mêmes textes qu'avant.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class SwimmingAssumptionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val resources = RuntimeEnvironment.getApplication().resources
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    private fun text(@StringRes id: Int): String = resources.getString(id)

    private fun calculate(request: SessionRequest): SessionCalculation =
        (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation

    private fun swim(minutes: Double, venue: WaterVenue, feedSupport: Boolean = false) = calculate(
        SessionRequest(
            sport = waterSport,
            intensityMode = IntensityMode.LEVEL,
            durationMinutes = minutes,
            level = IntensityLevel.TEMPO,
            bodyMassKg = 70.0,
            waterVenue = venue,
            feedSupport = feedSupport
        )
    )

    private fun assertAbsent(value: String) =
        composeRule.onAllNodesWithText(value, substring = true, useUnmergedTree = true).assertCountEquals(0)

    private fun assertShown(value: String) = composeRule.onNodeWithText(value, substring = true).performScrollTo()

    @Test
    fun `pool 60 min - no target estimate nor tolerated water loss in the assumptions`() {
        val pool = swim(60.0, WaterVenue.POOL)
        composeRule.setContent { FuelTheme { Surface { DetailContent(pool, onBack = {}) } } }

        assertShown(text(R.string.detail_assumptions))
        assertShown(text(R.string.engine_assumption_body_mass_used_in_water_no_intake))
        assertShown(text(R.string.engine_assumption_hydration_estimate))
        assertAbsent(text(R.string.engine_assumption_perceived_effort_estimate))
        assertAbsent(text(R.string.engine_assumption_perceived_effort_estimate_swimming))
        assertAbsent(text(R.string.engine_assumption_default_sweat_saltiness))
        assertAbsent("perte d'eau tolérée")
        assertAbsent("Sans capteur de puissance")
    }

    @Test
    fun `open water with feed support - swimming variants of the target and body mass texts`() {
        val fed = swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true)
        composeRule.setContent { FuelTheme { Surface { DetailContent(fed, onBack = {}) } } }

        assertShown(text(R.string.engine_assumption_perceived_effort_estimate_swimming))
        assertShown(text(R.string.engine_assumption_body_mass_used_in_water))
        assertAbsent("Sans capteur de puissance")
    }

    @Test
    fun `the history snapshot keeps the shown assumptions`() {
        val pool = swim(60.0, WaterVenue.POOL)
        assertEquals(pool.shownAssumptions.map { it.name }, CalcDetailsSnapshot.of(pool).assumptions)
        assertTrue(AssumptionCode.PERCEIVED_EFFORT_ESTIMATE in pool.assumptions)
    }

    @Test
    fun `land sports keep every assumption and the common texts`() {
        val requests = listOf(
            SessionRequest(sport = Sport.RUNNING, intensityMode = IntensityMode.RPE, durationMinutes = 90.0, rpe = 6),
            SessionRequest(
                sport = Sport.TRAIL,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = 240.0,
                level = IntensityLevel.EASY,
                bodyMassKg = 70.0
            ),
            SessionRequest(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.RPE,
                durationMinutes = 120.0,
                rpe = 5
            )
        )
        requests.forEach { request ->
            val calculation = calculate(request)
            assertEquals(request.sport.name, calculation.assumptions, calculation.shownAssumptions)
            calculation.shownAssumptions.forEach {
                assertEquals(it.name, it.text(resources, calculation.parameters), it.text(resources, calculation))
            }
        }
    }
}
