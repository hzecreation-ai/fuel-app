package app.fuel.feature.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.feature.home.HomeSessionsFixtures.agenda
import app.fuel.feature.home.HomeSessionsFixtures.clock
import app.fuel.feature.home.HomeSessionsFixtures.detailed
import app.fuel.feature.home.HomeSessionsFixtures.friday
import app.fuel.feature.home.HomeSessionsFixtures.planned
import app.fuel.feature.home.HomeSessionsFixtures.saturday
import app.fuel.feature.home.HomeSessionsFixtures.today
import app.fuel.feature.home.HomeSessionsFixtures.upcoming
import app.fuel.ui.components.StatusPillState
import app.fuel.ui.components.colors
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LightPalette
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 082 : « Mes séances » en onglets Liste / Calendrier (CA1 à CA5, CA7, CA9, CA10) et détail d'une séance
 * Intervals.icu (CA8). Écran de 360 dp, données de la maquette ([HomeSessionsFixtures]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp")
class HomeSessionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private class Calls {
        val opened = mutableListOf<String>()
        val details = mutableListOf<String>()
        val shown = mutableListOf<Pair<String, LocalDate>>()
        val records = mutableListOf<Long>()
        val planDays = mutableListOf<LocalDate>()
        val visible = mutableListOf<Set<YearMonth>>()
        val tabs = mutableListOf<HomeTab>()
        val composed = mutableListOf<Long>()
    }

    private fun show(tab: HomeTab? = null): Calls {
        val calls = Calls()
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = planned,
                    upcoming = upcoming,
                    agenda = agenda,
                    today = today,
                    clock = clock,
                    tab = tab,
                    onTabChange = { calls.tabs += it },
                    onCompose = { calls.composed += it },
                    actions = HomeActions(
                        onOpen = { calls.opened += it.workout.id },
                        onOpenDetail = { calls.details += it.workout.id },
                        onShowIntervals = { id, date -> calls.shown += id to date },
                        onOpenRecord = { calls.records += it },
                        onPlanDay = { calls.planDays += it },
                        onVisibleDays = { _, _, months -> calls.visible += months }
                    )
                )
            }
        }
        return calls
    }

    private val selected = SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)

    private fun tab(id: Int) = composeRule.onNode(hasText(text(id)) and hasClickAction())

    @Test
    fun `CA1 two tabs of 48 dp under the hero, Liste by default, the choice is told to the caller`() {
        val calls = show()

        composeRule.onNodeWithText(text(R.string.home_sessions_title)).assertExists()
        tab(R.string.home_sessions_tab_list).assertIsSelected().assertHeightIsAtLeast(48.dp)
        tab(R.string.home_sessions_tab_calendar).assertHeightIsAtLeast(48.dp).performScrollTo().performClick()

        assertEquals(listOf(HomeTab.CALENDAR), calls.tabs)
        composeRule.onNodeWithText("Décembre 2026").assertExists()
        // CA9 : « Tout voir » retiré.
        composeRule.onNodeWithText("Tout voir").assertDoesNotExist()
    }

    @Test
    fun `CA1 the chosen tab is kept after a restart`() {
        val preference = HomeTabPreference(ApplicationProvider.getApplicationContext())
        assertEquals(HomeTab.LIST, preference.read())
        preference.write(HomeTab.CALENDAR)
        assertEquals(HomeTab.CALENDAR, HomeTabPreference(ApplicationProvider.getApplicationContext()).read())

        show(tab = HomeTab.CALENDAR)
        tab(R.string.home_sessions_tab_calendar).assertIsSelected()
        composeRule.onNodeWithText("Décembre 2026").assertExists()
    }

    @Test
    fun `CA2 today is chosen at launch and only its sessions are listed`() {
        val calls = show()

        composeRule.onNodeWithContentDescription(text(R.string.kit_week_today, "mercredi 2 décembre, 2 séances"))
            .assert(selected)
        composeRule.onNodeWithText(text(R.string.home_sessions_day_today, "mercredi 2")).assertExists()
        composeRule.onNodeWithContentDescription("Tempo 2×12min — Z3, profil", substring = true).assertExists()
        // Vendredi : pas dans la liste d'aujourd'hui.
        composeRule.onNodeWithContentDescription("Endurance + Strides 60min", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.home_sessions_back_today)).assertDoesNotExist()
        // Semaine de la liste et mois du jour choisi demandés au ViewModel.
        assertEquals(setOf(YearMonth.of(2026, 11), YearMonth.of(2026, 12)), calls.visible.last())
    }

    @Test
    fun `CA2 a tap on a day moves the single pill, an empty day says nothing is planned and offers to plan it`() {
        val calls = show()

        composeRule.selectHomeDay(saturday, today)
        composeRule.onNodeWithContentDescription("samedi 5 décembre, aucune séance").assert(selected)
        // Un seul jour choisi : aujourd'hui ne l'est plus.
        composeRule.onNodeWithContentDescription(text(R.string.kit_week_today, "mercredi 2 décembre, 2 séances"))
            .assert(!selected)
        composeRule.onNodeWithText("Samedi 5 décembre").assertExists()
        composeRule.onNodeWithText(text(R.string.home_sessions_day_empty)).assertExists()
        composeRule.onNodeWithText(text(R.string.home_sessions_plan_day)).performScrollTo().performClick()
        assertEquals(listOf(saturday), calls.planDays)

        // Nouvel appui sur le jour choisi : il le reste.
        composeRule.selectHomeDay(saturday, today)
        composeRule.onNodeWithContentDescription("samedi 5 décembre, aucune séance").assert(selected)

        // « Aujourd'hui » ramène au jour courant.
        composeRule.onNodeWithContentDescription(text(R.string.home_sessions_back_today_description))
            .assertHeightIsAtLeast(48.dp)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText(text(R.string.home_sessions_day_today, "mercredi 2")).assertExists()
    }

    @Test
    fun `CA2 previous and next week keep the weekday, a past empty day offers no planning`() {
        show()

        composeRule.onNodeWithContentDescription(text(R.string.home_sessions_previous_week))
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText("Mercredi 25 novembre").assertExists()
        // QA 082 : espaces insécables, « 6 » et « déc. » ne se séparent jamais à 200 %.
        composeRule.onNodeWithText("23 nov. – 29 nov.").assertExists()
        composeRule.onNodeWithText(text(R.string.home_sessions_day_empty)).assertExists()
        composeRule.onNodeWithText(text(R.string.home_sessions_plan_day)).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(
            text(R.string.home_sessions_next_week)
        ).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(
            text(R.string.home_sessions_next_week)
        ).performScrollTo().performClick()
        composeRule.onNodeWithText("Mercredi 9 décembre").assertExists()
        composeRule.onNodeWithContentDescription("Footing, profil", substring = true).assertExists()
    }

    @Test
    fun `CA5 past days show the done session and the session not started, without duplicate`() {
        val calls = show()

        composeRule.selectHomeDay(today.minusDays(2), today)
        composeRule.onNodeWithContentDescription(text(R.string.upcoming_badge_done), substring = true)
            .performScrollTo()
            .performClick()
        assertEquals(listOf(3L), calls.records)

        composeRule.selectHomeDay(today.minusDays(1), today)
        composeRule.onNodeWithText(text(R.string.history_kind_not_started), useUnmergedTree = true).assertExists()
        // Séance Intervals.icu d'un jour passé : « Non planifiée », sans bouton « Planifier ».
        composeRule.onNodeWithContentDescription(text(R.string.home_sessions_not_planned_past), substring = true)
            .assertExists()
        composeRule.onAllNodesWithText(text(R.string.home_sessions_plan)).assertCountEquals(0)
    }

    @Test
    fun `CA10 a session not planned yet has the cyan pill and a 48 dp Planifier that launches the calculation`() {
        val calls = show()

        composeRule.onNodeWithText(text(R.string.upcoming_badge_not_planned), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(text(R.string.home_sessions_plan))
            .assertHeightIsAtLeast(48.dp)
            .performScrollTo()
            .performClick()
        assertEquals(listOf("e-tempo"), calls.opened)
        // CA8 : le reste de la ligne ouvre le détail, sans calcul.
        composeRule.onNodeWithContentDescription("Tempo 2×12min — Z3, profil", substring = true)
            .performScrollTo()
            .performClick()
        assertEquals(listOf("e-tempo"), calls.details)
        // Le cyan est réservé à « à planifier » : pastille et contraste AA, clair et sombre.
        listOf(LightPalette, DarkPalette).forEach { palette ->
            val (container, content) = StatusPillState.ToPlan.colors(palette)
            assertEquals(palette.toPlanContainer, container)
            assertEquals(palette.onToPlanContainer, content)
        }
    }

    @Test
    fun `CA7 an app row from Intervals icu offers to see its Intervals icu session in its menu`() {
        val calls = show()

        val menu = hasContentDescription(text(R.string.home_hero_more_for, "").trimEnd(), substring = true)
        composeRule.onAllNodes(menu)[1].performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.home_sessions_show_intervals)).performClick()
        assertEquals(listOf("e-today" to today), calls.shown)
    }

    @Test
    fun `CA3 the calendar shows the month, one framed day, today told, cells of 48 dp at least`() {
        show(tab = HomeTab.CALENDAR)

        composeRule.onNodeWithText("Décembre 2026").assertExists()
        val todayCell = composeRule.onNodeWithContentDescription(
            text(
                R.string.kit_week_today,
                "mercredi 2 décembre, 2 séances, " + text(R.string.calendar_legend_to_compose)
            )
        )
        todayCell.assert(selected).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(52.dp)
        // Vendredi 4 : séance prête (heure connue) retenue, deux séances.
        val fridayCell = composeRule.onNodeWithContentDescription(
            "vendredi 4 décembre, 2 séances, " + text(R.string.calendar_legend_ready)
        )
        fridayCell.assertHasClickAction().performScrollTo().performClick()
        fridayCell.assert(selected)
        // Un seul jour encadré à la fois.
        assertEquals(
            1,
            composeRule.onAllNodes(selected and hasContentDescription("décembre", substring = true))
                .fetchSemanticsNodes().size
        )
        composeRule.onNodeWithText(text(R.string.calendar_legend_more)).assertExists()

        // Mois suivant : même numéro de jour.
        composeRule.onNodeWithContentDescription(
            text(R.string.home_sessions_next_month)
        ).performScrollTo().performClick()
        composeRule.onNodeWithText("Janvier 2027").assertExists()
        composeRule.onNodeWithContentDescription("lundi 4 janvier, aucune séance").assert(selected)
    }

    @Test
    fun `CA4 a tap on a day lists its sessions under the grid, a tap on a session does the same as in the list`() {
        val calls = show(tab = HomeTab.CALENDAR)

        composeRule.onNodeWithContentDescription(
            "vendredi 4 décembre",
            substring = true
        ).performScrollTo().performClick()
        composeRule.onNodeWithText("Vendredi 4 décembre").assertExists()
        composeRule.onNodeWithContentDescription("Endurance + Strides 60min", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(listOf("e-strides"), calls.details)
        composeRule.onNodeWithText(text(R.string.home_sessions_plan)).performScrollTo().performClick()
        assertEquals(listOf("e-strides"), calls.opened)
    }

    // -----------------------------------------------------------------------------------------------------------
    // CA8 : détail d'une séance Intervals.icu
    // -----------------------------------------------------------------------------------------------------------

    private fun detail(item: UpcomingItem?, loading: Boolean = false, onAction: (UpcomingItem) -> Unit = {}) {
        composeRule.setContent {
            FuelTheme {
                IntervalsWorkoutDetailScreen(IntervalsDetailUi(item, loading), today, onBack = {}, onAction = onAction)
            }
        }
    }

    @Test
    fun `CA8 the detail shows name, date without time, description, every step with repeats, and the action`() {
        val actions = mutableListOf<String>()
        detail(UpcomingItem(detailed, null, false), onAction = { actions += it.workout.id })

        composeRule.onNodeWithText(text(R.string.intervals_detail_title)).assertExists()
        composeRule.onNodeWithText(detailed.name!!).assertExists()
        composeRule.onNodeWithText("Vendredi 4 décembre · " + text(R.string.intervals_detail_time_unknown))
            .assertExists()
        composeRule.onNodeWithText(text(R.string.upcoming_badge_not_planned), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(detailed.description!!).performScrollTo().assertExists()
        composeRule.onNodeWithText(text(R.string.intervals_detail_total, "1 h")).assertExists()
        composeRule.onNodeWithText(text(R.string.intervals_detail_warmup), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.intervals_detail_repeat_description, 8)).assertExists()
        composeRule.onNodeWithText("Effort", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("15 s · 106 %", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Récupération", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(text(R.string.intervals_detail_cooldown), useUnmergedTree = true).assertExists()
        // Profil en grand.
        composeRule.onNodeWithContentDescription("profil zone", substring = true).assertExists()
        composeRule.onNodeWithText(text(R.string.home_hero_calculate)).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("e-strides"), actions)
    }

    @Test
    fun `CA8 a planned session offers its plan, a done one its record, a past one nothing`() {
        detail(UpcomingItem(detailed, savedSessionId = 7, needsInput = false))
        composeRule.onNodeWithText(text(R.string.home_hero_see_plan)).assertExists()
    }

    @Test
    fun `CA8 a done session offers its record`() {
        detail(UpcomingItem(detailed, savedSessionId = 7, needsInput = false, done = true))
        composeRule.onNodeWithText(text(R.string.intervals_detail_see_record)).assertExists()
    }

    @Test
    fun `CA8 a past session never planned offers no action`() {
        val past = detailed.copy(start = today.minusDays(3).atTime(9, 0))
        detail(UpcomingItem(past, null, false))
        composeRule.onNodeWithText(text(R.string.home_hero_calculate)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.home_sessions_not_planned_past), useUnmergedTree = true)
            .assertExists()
    }

    @Test
    fun `CA8 loading then not found are told`() {
        var ui by mutableStateOf(IntervalsDetailUi(null, loading = true))
        composeRule.setContent {
            FuelTheme { IntervalsWorkoutDetailScreen(ui, today, onBack = {}, onAction = {}) }
        }
        composeRule.onNodeWithContentDescription(text(R.string.intervals_detail_loading)).assertExists()
        ui = IntervalsDetailUi(null, loading = false)
        composeRule.onNodeWithText(text(R.string.intervals_detail_not_found)).assertExists()
    }

    @Test
    fun `BUG-160 offline the detail says offline with a retry, not unknown`() {
        var retries = 0
        composeRule.setContent {
            FuelTheme {
                IntervalsWorkoutDetailScreen(
                    IntervalsDetailUi(null, loading = false, error = UpcomingError.OFFLINE),
                    today,
                    onBack = {},
                    onAction = {},
                    onRetry = { retries++ }
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.upcoming_offline_empty)).assertExists()
        composeRule.onNodeWithText(text(R.string.intervals_detail_not_found)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.upcoming_retry)).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `the hero of an Intervals icu session not planned yet uses the cyan pill`() {
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    upcoming = upcoming.copy(items = upcoming.items.filter { it.workout.id == "e-tempo" }),
                    agenda = HomeAgenda(),
                    today = today,
                    clock = clock
                )
            }
        }
        // Le héros dit « Pas encore planifiée » (pastille cyan, couleur vérifiée par KitRulesTest/ThemeContrastTest).
        assertTrue(
            composeRule.onAllNodesWithText(text(R.string.upcoming_badge_not_planned), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        )
    }
}
