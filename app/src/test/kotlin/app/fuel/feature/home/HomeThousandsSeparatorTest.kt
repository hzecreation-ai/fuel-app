package app.fuel.feature.home

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.feature.home.HomeSessionsFixtures.clock
import app.fuel.feature.home.HomeSessionsFixtures.session
import app.fuel.feature.home.HomeSessionsFixtures.today
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * BUG-101, CA4 : sur l'accueil, une boisson de 500 mL × 3 s'écrit « 1 500 mL » avec U+00A0 entre « 1 » et « 500 » et
 * entre le nombre et l'unité ; jamais U+202F.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp")
class HomeThousandsSeparatorTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val drink = ProductSnapshot("Boisson iso", ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0)
    private val planned = PlannedSession(
        session(10, today, 10, 0, 180, "Sortie longue"),
        hasPlan = true,
        hasSchedule = true,
        plan = listOf(PlanPreviewItem("p1", drink, 3.0))
    )

    @Test
    fun `CA4 the 1 500 mL drink is written with no-break spaces in the hero and the day's row`() {
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = listOf(planned),
                    agenda = HomeAgenda(sessions = listOf(planned), items = emptyList()),
                    today = today,
                    clock = clock,
                    tab = HomeTab.CALENDAR,
                    showPlanProducts = true
                )
            }
        }
        composeRule.waitForIdle()
        val expected = "1 500 mL"
        val rows = composeRule.onAllNodesWithTag(HomeTestTags.PLAN_PRODUCTS, useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertEquals(2, rows.size)
        rows.forEach { node ->
            val description = node.config[SemanticsProperties.ContentDescription].joinToString()
            assertTrue(description, description.contains("Boisson iso $expected"))
            assertFalse(description, description.contains(' '))
        }
        val texts = composeRule.onAllNodesWithText(expected, useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("« $expected » introuvable à l'écran", texts.isNotEmpty())
    }
}
