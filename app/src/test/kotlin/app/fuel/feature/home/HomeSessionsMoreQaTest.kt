package app.fuel.feature.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.fuel.R
import app.fuel.feature.home.HomeSessionsFixtures.agenda
import app.fuel.feature.home.HomeSessionsFixtures.clock
import app.fuel.feature.home.HomeSessionsFixtures.planned
import app.fuel.feature.home.HomeSessionsFixtures.today
import app.fuel.feature.home.HomeSessionsFixtures.upcoming
import app.fuel.ui.theme.FuelTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * QA du ticket 082 (§76 de `docs/tests.md`) : cas non couverts par les tests du développeur — passage de minuit, jour
 * choisi commun aux deux onglets, nouvel appui sans effet, « Voir la séance Intervals.icu » du bloc héros.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp")
class HomeSessionsMoreQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val selected = SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)

    private fun selectedCount(month: String) = composeRule
        .onAllNodes(selected and hasContentDescription(month, substring = true))
        .fetchSemanticsNodes().size

    @Test
    fun `after midnight the selected day goes back to the new today`() {
        var day by mutableStateOf(today)
        composeRule.setContent {
            FuelTheme {
                HomeScreen(planned = planned, upcoming = upcoming, agenda = agenda, today = day, clock = clock)
            }
        }
        // Le sportif choisit samedi 5, puis minuit passe (jeudi 3).
        composeRule.onNodeWithContentDescription("samedi 5 décembre", substring = true).performClick()
        composeRule.onNodeWithText("Samedi 5 décembre").assertExists()
        day = today.plusDays(1)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.home_sessions_day_today, "jeudi 3")).assertExists()
        composeRule.onNodeWithText("Samedi 5 décembre").assertDoesNotExist()
    }

    @Test
    fun `the chosen day is shared by both tabs and a second tap keeps it`() {
        var tab by mutableStateOf(HomeTab.LIST)
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = planned,
                    upcoming = upcoming,
                    agenda = agenda,
                    today = today,
                    clock = clock,
                    tab = tab,
                    onTabChange = { tab = it }
                )
            }
        }
        val saturday = composeRule.onNodeWithContentDescription("samedi 5 décembre", substring = true)
        saturday.performClick()
        saturday.performClick()
        saturday.assert(selected)
        assertEquals(1, selectedCount("décembre"))

        composeRule.onNode(hasText(text(R.string.home_sessions_tab_calendar)) and hasClickAction())
            .performScrollTo().performClick()
        val cell = composeRule.onNodeWithContentDescription("samedi 5 décembre, aucune séance")
        cell.assert(selected)
        cell.performScrollTo().performClick()
        cell.assert(selected)
        assertEquals(1, selectedCount("décembre"))
        composeRule.onNodeWithText("Samedi 5 décembre").assertExists()
    }

    @Test
    fun `the hero menu of a session from Intervals icu offers its Intervals icu session`() {
        val shown = mutableListOf<Pair<String, LocalDate>>()
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = planned,
                    upcoming = upcoming,
                    agenda = agenda,
                    today = today,
                    clock = clock,
                    actions = HomeActions(onShowIntervals = { id, date -> shown += id to date })
                )
            }
        }
        val menu = hasContentDescription(text(R.string.home_hero_more_for, "").trimEnd(), substring = true)
        composeRule.onAllNodes(menu)[0].performClick()
        composeRule.onNodeWithText(text(R.string.home_sessions_show_intervals)).performClick()
        assertEquals(listOf("e-today" to today), shown)
    }
}
