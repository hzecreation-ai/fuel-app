package app.fuel.feature.home

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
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
import app.fuel.testing.TestClocks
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

/**
 * Ticket 040, CA1, CA3, CA5 (ligne de la liste depuis le 064) : « lecture » sur une séance prête, plan et horaires
 * enregistrés (Compose, 411 dp).
 */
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
                hasSchedule = true,
                plan = listOf(PlanPreviewItem("p1", gel, 2.0))
            )
        }

    private fun show(planned: List<PlannedSession>, today: LocalDate = day, onStart: (Long) -> Unit = {}) {
        composeRule.setContent {
            FuelTheme {
                HomeScreen(planned = planned, today = today, onStartSession = onStart, clock = TestClocks.noonOf(today))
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
    fun `no play icon without a plan, the row tells the ravito to compose`() {
        show(listOf(withPlan(1), plannedFixture(2)))

        composeRule.onAllNodes(startButtons).assertCountEquals(1)
        composeRule.onNodeWithContentDescription(
            text(R.string.home_week_to_compose),
            substring = true
        ).assertHasClickAction()
    }

    @Test
    fun `no play icon on a session from a past day`() {
        // Même séance démarrable le jour même : seule la date change.
        show(listOf(withPlan(1)), today = day.plusDays(1))

        // Ticket 082 : la liste montre le jour choisi ; on choisit la veille (séance « Pas démarrée »).
        composeRule.selectHomeDay(day, day.plusDays(1))
        composeRule.onAllNodes(startButtons).assertCountEquals(0)
        composeRule.onNodeWithContentDescription(text(R.string.origin_manual), substring = true).assertExists()
    }

    @Test
    fun `no play icon on a session already running or paused`() {
        val running = withPlan(2).let { it.copy(session = it.session.copy(status = SessionStatus.RUNNING)) }
        val paused = withPlan(3).let { it.copy(session = it.session.copy(status = SessionStatus.PAUSED)) }
        // Le jour de la séance : seul le statut empêche « lecture » ; la carte démarrable sert de témoin.
        show(listOf(withPlan(1), running, paused))

        composeRule.onAllNodes(startButtons).assertCountEquals(1)
    }

    @Test
    fun `no play icon with a plan but no saved intake times, the row tells the times to set`() {
        // Décision du porteur (30/11) : « lecture » seulement si plan et horaires enregistrés.
        show(listOf(withPlan(1), withPlan(2).copy(hasSchedule = false)))

        composeRule.onAllNodes(startButtons).assertCountEquals(1)
        composeRule.onAllNodesWithContentDescription(text(R.string.home_hero_schedule_todo), substring = true)
            .assertCountEquals(1)
    }

    @Test
    fun `no play icon when intake times are to be recomputed (ticket 023)`() {
        val outdated = withPlan(5).copy(hasSchedule = false, scheduleOutdated = true)
        show(listOf(withPlan(1), outdated))

        composeRule.onAllNodes(startButtons).assertCountEquals(1)
        composeRule.onNodeWithContentDescription(
            text(R.string.home_hero_schedule_outdated),
            substring = true
        ).assertExists()
    }

    @Test
    fun `the duration of the card summary does not break across lines`() {
        show(listOf(withPlan(1)))

        // Fixture de 90 min : « 1 h 30 » avec des espaces insécables.
        composeRule.onNodeWithText("1 h 30", substring = true).assertExists()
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
