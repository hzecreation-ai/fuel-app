package app.fuel.feature.live

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 040 (décision du porteur du 30/11) : écran Séance en cours en mode « prête », ouvert depuis « lecture » de
 * l'accueil : chrono à 0, première prise à son heure prévue, pas de Pris / Sauté, « Démarrer » à la place de Pause /
 * Terminer, puis bascule en mode « en cours » sur le même écran quand la séance passe `RUNNING`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1300dp")
class LiveReadyScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val min = 60_000L
    private val now = 1_700_000_000_000L

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0, iconName = "FLASK")

    /** Séance prévue (pas démarrée), prise de gel toutes les 20 min, ou démarrée à l'instant. */
    private fun ui(status: SessionStatus = SessionStatus.PLANNED) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(
            status = status,
            startedAt = if (status == SessionStatus.PLANNED) null else now
        ).copy(originName = "Sortie longue Z2"),
        intakes = (1L..3L).map {
            LiveFixtures.intake(it, 20 * it.toInt(), label = "Gel citron").copy(sessionItemId = 7)
        },
        products = mapOf(7L to gel)
    )

    @Test
    fun `ready mode - chrono at zero, first intake at its planned time, no taken or skipped, no finish`() {
        composeRule.setContent { FuelTheme { LiveSessionContent(ui(), now, LiveScreenActions()) } }

        composeRule.onNodeWithText(text(R.string.live_status_ready)).assertExists()
        composeRule.onNodeWithText("0:00:00").assertExists()
        // Première prise 20 min après le départ.
        composeRule.onNodeWithText(text(R.string.live_next_in)).assertExists()
        composeRule.onNodeWithText("20:00").assertExists()
        composeRule.onNodeWithText("Gel citron").assertExists()
        composeRule.onAllNodesWithText(text(R.string.live_taken)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.live_skipped)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.live_pause)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.live_finish)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.live_status_running)).assertCountEquals(0)
    }

    @Test
    fun `start button is large and calls the start action, back does not start`() {
        var started = 0
        var back = 0
        val actions = LiveScreenActions(onStart = { started++ }, onBack = { back++ })
        composeRule.setContent { FuelTheme { LiveSessionContent(ui(), now, actions) } }

        composeRule.onNodeWithContentDescription(text(R.string.live_start_for, "Sortie longue Z2"))
            .performScrollTo()
            .assertHeightIsAtLeast(72.dp)
            .performClick()
        assertEquals(1, started)
        assertEquals(0, back)
    }

    @Test
    fun `once the session runs, the same screen switches to the running mode`() {
        val state = mutableStateOf(ui())
        composeRule.setContent { FuelTheme { LiveSessionContent(state.value, now + 30_000, LiveScreenActions()) } }
        composeRule.onNodeWithText(text(R.string.live_start)).assertExists()

        state.value = ui(SessionStatus.RUNNING)

        composeRule.onNodeWithText(text(R.string.live_status_running)).assertExists()
        composeRule.onNodeWithText("0:00:30").assertExists()
        composeRule.onAllNodesWithText(text(R.string.live_start)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.live_taken)).assertExists()
        composeRule.onNodeWithText(text(R.string.live_pause)).performScrollTo().assertExists()
    }

    @Test
    fun `a first intake planned at the start is not due before the start`() {
        val atStart = ui().copy(intakes = listOf(LiveFixtures.intake(1, 0, IntakeStatus.PENDING)))

        assertEquals(IntakeCardState.UPCOMING, atStart.cardState(now))
        assertEquals(IntakeCardState.NONE, ui().copy(intakes = emptyList()).cardState(now))
    }
}
