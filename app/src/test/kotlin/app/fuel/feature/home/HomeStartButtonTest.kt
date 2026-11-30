package app.fuel.feature.home

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.ui.theme.FuelTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 040, CA1 et CA5 : icône « lecture » sur la carte d'une séance prévue (Compose, 411 dp). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class HomeStartButtonTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private val startLabel = text(R.string.schedule_start)

    /** Jour des séances de test (départ à 0 ms dans le fuseau de la machine). */
    private val day: LocalDate = Instant.EPOCH.atZone(ZoneId.systemDefault()).toLocalDate()

    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0)

    private fun withPlan(id: Long, origin: SessionOrigin = SessionOrigin.MANUAL, name: String? = null) =
        plannedFixture(id).let {
            it.copy(
                session = it.session.copy(origin = origin, originName = name),
                hasPlan = true,
                plan = listOf(PlanPreviewItem("p1", gel, 2.0))
            )
        }

    private fun show(planned: List<PlannedSession>, today: LocalDate = day, onStart: (Long) -> Unit = {}) {
        composeRule.setContent {
            FuelTheme {
                HomeScreen(onNewSession = {}, planned = planned, today = today, onStartSession = onStart)
            }
        }
    }

    private val startButtons = hasContentDescription(startLabel, substring = true)

    @Test
    fun `play icon starts its session, 48 dp, labelled with the session`() {
        val started = mutableListOf<Long>()
        show(listOf(withPlan(4), withPlan(9)), onStart = { started += it })

        composeRule.onAllNodes(startButtons).assertCountEquals(2)
        composeRule.onAllNodes(startButtons)[1]
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
            .performClick()
        assertEquals(listOf(9L), started)
    }

    @Test
    fun `no play icon without a plan, the compose invitation stays`() {
        show(listOf(withPlan(1), plannedFixture(2)))

        composeRule.onAllNodes(startButtons).assertCountEquals(1)
        composeRule.onNodeWithText(text(R.string.home_compose)).assertHasClickAction()
    }

    @Test
    fun `no play icon on a session from a past day or already running`() {
        val running = withPlan(2).let { it.copy(session = it.session.copy(status = SessionStatus.RUNNING)) }
        show(listOf(withPlan(1), running), today = day.plusDays(1))

        composeRule.onAllNodes(startButtons).assertCountEquals(0)
    }

    @Test
    fun `the Intervals icu origin stays shown next to the session name`() {
        show(listOf(withPlan(1, SessionOrigin.INTERVALS, "Endurance 2 h")))

        composeRule.onAllNodes(startButtons).assertCountEquals(1)
        composeRule.onAllNodesWithText("Endurance 2 h").assertCountEquals(1)
        // L'origine reste annoncée avec le résumé (ticket 022, CA8).
        composeRule.onNodeWithContentDescription(text(R.string.origin_intervals), substring = true).assertExists()
    }
}
