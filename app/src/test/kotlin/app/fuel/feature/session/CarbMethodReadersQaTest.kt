package app.fuel.feature.session

import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.session.CarbMethod
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * QA du ticket 111 (CA11, CA14) : les deux lecteurs de la méthode retenue qui n'avaient pas de test par méthode
 * (`toSessionEntity` pour `intensityValue2`, paragraphe « méthode » du détail du calcul) donnent, pour chaque sport et
 * chaque mode d'intensité, exactement ce que donnait l'ancienne règle `usesPower` (écrite ici en clair :
 * `sport.supportsPower && intensityMode in POWER_MODES`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class CarbMethodReadersQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun request(sport: Sport, mode: IntensityMode) = SessionRequest(
        sport = sport,
        intensityMode = mode,
        durationMinutes = 150.0,
        intensityFactor = 0.70,
        averagePowerWatts = 180.0,
        ftpWatts = 250.0,
        variabilityIndex = 1.08,
        rpe = 6,
        level = IntensityLevel.TEMPO,
        // Natation (ticket 084-c) : lieu de nage obligatoire ; ignoré ailleurs, il y est donc absent.
        waterVenue = sport.waterVenues.firstOrNull()
    )

    private fun calculation(sport: Sport, mode: IntensityMode): SessionCalculation =
        (SessionCalculator().calculate(request(sport, mode)) as SessionOutcome.Success).calculation

    /** Ancienne règle `SessionRequest.usesPower` (supprimée au ticket 111), recopiée comme oracle. */
    private fun legacyUsesPower(sport: Sport, mode: IntensityMode) =
        sport.supportsPower && mode in SessionRequest.POWER_MODES

    @Test
    fun `the saved variability index follows the old power rule for every sport and intensity mode`() {
        for (sport in Sport.entries) {
            for (mode in IntensityMode.entries) {
                val calculation = calculation(sport, mode)
                val entity = calculation.toSessionEntity(0L, WeatherSource.NONE)
                val expected = 1.08.takeIf { legacyUsesPower(sport, mode) }
                assertEquals("$sport $mode", expected, entity.intensityValue2)
                assertEquals("$sport $mode", legacyUsesPower(sport, mode), calculation.carbMethod == CarbMethod.POWER)
            }
        }
    }

    @Test
    fun `the method paragraph of the detail follows the old power rule`() {
        val app = RuntimeEnvironment.getApplication()
        val power = app.getString(R.string.method_power)
        val perceived = app.getString(R.string.method_perceived)
        val cases = listOf(
            Sport.CYCLING to IntensityMode.IF,
            Sport.CYCLING to IntensityMode.POWER_VI,
            Sport.CYCLING to IntensityMode.RPE,
            Sport.CYCLING to IntensityMode.LEVEL,
            Sport.RUNNING to IntensityMode.POWER_VI,
            Sport.RUNNING to IntensityMode.RPE,
            Sport.TRAIL to IntensityMode.LEVEL
        )
        var current by mutableStateOf(calculation(Sport.CYCLING, IntensityMode.IF))
        composeRule.setContent { FuelTheme { Surface { DetailContent(current, onBack = {}) } } }
        for ((sport, mode) in cases) {
            current = calculation(sport, mode)
            composeRule.waitForIdle()
            val usesPower = legacyUsesPower(sport, mode)
            composeRule.onAllNodesWithText(power).assertCountEqualsTo(if (usesPower) 1 else 0, "$sport $mode power")
            composeRule.onAllNodesWithText(perceived)
                .assertCountEqualsTo(if (usesPower) 0 else 1, "$sport $mode perceived")
        }
    }

    private fun SemanticsNodeInteractionCollection.assertCountEqualsTo(expected: Int, message: String) =
        assertEquals(message, expected, fetchSemanticsNodes().size)
}
