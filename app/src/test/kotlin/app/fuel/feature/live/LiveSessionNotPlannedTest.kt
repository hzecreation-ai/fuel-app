package app.fuel.feature.live

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import app.fuel.R
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.engine.EngineResult
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.HydrationRhythm
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * BUG-157 : nutriment sans débit (glucides à 0 g/h, séance courte ou facile) : la ligne dit « Pas prévu », sans
 * « réalisé / cible », sans « OK » ni barre, avant le départ comme pendant la séance, gel pris ou non.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h1300dp")
class LiveSessionNotPlannedTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val min = 60_000L

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun water(): HydrationTrack = (
        HydrationRhythm().plan(listOf(PlanLine(FuelItem("w", 0.0, 0.0, 500.0), 1.0)), 30.0, 10.0)
            as EngineResult.Success
        ).value

    private fun ui(status: SessionStatus, carbsTaken: Boolean) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(
            status = status,
            startedAt = if (status == SessionStatus.PLANNED) null else 0,
            durationMin = 30
        ).copy(targetCarbsGph = 0.0),
        intakes = if (carbsTaken) listOf(LiveFixtures.intake(1, 5, IntakeStatus.TAKEN)) else emptyList(),
        hydration = water()
    )

    private fun show(ui: LiveSessionUi, now: Long) {
        composeRule.setContent { FuelTheme { LiveSessionContent(ui, now, LiveScreenActions()) } }
    }

    private fun assertCarbsNotPlanned() {
        val carbs = text(R.string.nutrient_name_carbs)
        composeRule.onNodeWithContentDescription("$carbs, ${text(R.string.live_not_planned)}").assertExists()
        // QA de BUG-182 : texte reconstruit depuis la ressource (U+00A0 avant « g ») ; écrit avec une espace normale, la
        // recherche ne trouvait jamais rien et le test ne pouvait pas échouer.
        listOf("0", "25").forEach { taken ->
            val gauge = "$carbs, ${text(R.string.live_value_g, taken, "0")}"
            composeRule.onAllNodesWithContentDescription(gauge, substring = true).assertCountEquals(0)
        }
    }

    @Test
    fun `running session without carbs rate shows not planned, never 0 of 0 g OK`() {
        show(ui(SessionStatus.RUNNING, carbsTaken = false), now = 20 * min)
        assertCarbsNotPlanned()
    }

    @Test
    fun `a gel taken anyway does not turn the line into 25 of 0 g OK`() {
        show(ui(SessionStatus.RUNNING, carbsTaken = true), now = 20 * min)
        assertCarbsNotPlanned()
    }

    @Test
    fun `before the start the target section says not planned instead of 0 g per hour`() {
        show(ui(SessionStatus.PLANNED, carbsTaken = false), now = 0L)
        assertCarbsNotPlanned()
        composeRule.onAllNodesWithContentDescription(
            "${text(R.string.nutrient_name_carbs)}, ${text(R.string.live_rate_g, "0")}"
        ).assertCountEquals(0)
    }
}
