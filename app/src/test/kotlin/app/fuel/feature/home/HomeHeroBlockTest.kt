package app.fuel.feature.home

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 063 : titre en phrase (étiquette stable) et bloc héros de la prochaine séance (CA1 à CA5). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class HomeHeroBlockTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun plural(id: Int, count: Int, vararg args: Any) =
        RuntimeEnvironment.getApplication().resources.getQuantityString(id, count, *args)

    private val zone = ZoneId.of("Europe/Paris")

    /** Mardi 1er décembre 2026, 11:18. */
    private val clock = Clock.fixed(Instant.parse("2026-12-01T10:18:00Z"), zone)

    /** Demain à 08:30. */
    private val tomorrow = Instant.parse("2026-12-02T07:30:00Z").toEpochMilli()

    private fun hero(
        hasPlan: Boolean = false,
        hasSchedule: Boolean = false,
        intakes: Int = 0,
        outdated: Boolean = false
    ) = plannedFixture(5).let {
        it.copy(
            session = it.session.copy(plannedStartAt = tomorrow, durationMin = 150, originName = "Sortie des cols"),
            hasPlan = hasPlan,
            hasSchedule = hasSchedule,
            intakeCount = intakes,
            scheduleOutdated = outdated
        )
    }

    private class Calls {
        val composed = mutableListOf<Long>()
        val scheduled = mutableListOf<Long>()
        val edited = mutableListOf<Long>()
        val deleted = mutableListOf<Long>()
        val started = mutableListOf<Long>()
        val opened = mutableListOf<UpcomingItem>()
        var newSession = 0
    }

    private fun show(
        planned: List<PlannedSession> = emptyList(),
        upcoming: UpcomingUi = UpcomingUi(),
        calls: Calls = Calls()
    ): Calls {
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = planned,
                    upcoming = upcoming,
                    actions = HomeActions(onOpen = { calls.opened += it }),
                    today = LocalDateTime.ofInstant(clock.instant(), zone).toLocalDate(),
                    onCompose = { calls.composed += it },
                    onSchedule = { calls.scheduled += it },
                    onEditSession = { calls.edited += it },
                    onDeleteSession = { calls.deleted += it },
                    onStartSession = { calls.started += it },
                    clock = clock,
                    onNewSession = { calls.newSession++ }
                )
            }
        }
        return calls
    }

    private fun summary() = text(R.string.home_planned_item, "Vélo", PlannedSummaryFormat.start(tomorrow), "2 h 30")

    @Test
    fun `the headline says day, time, sport and duration, under a stable test tag (CA1)`() {
        show(listOf(hero()))

        composeRule.onNodeWithTag(HomeTestTags.HEADLINE)
            .assertIsDisplayed()
            .assert(hasText(text(R.string.home_headline_tomorrow_at, "08:30"), substring = true))
            .assert(hasText(text(R.string.home_headline_ride, "2 h 30"), substring = true))
        composeRule.onNodeWithText(text(R.string.home_hero_subtitle, "Vélo", text(R.string.home_hero_in, "21 h 12")))
            .assertExists()
        composeRule.onNodeWithText("Sortie des cols").assertExists()
    }

    @Test
    fun `the three needs are in their shapes with their word (CA2)`() {
        show(listOf(hero()))

        listOf("60" to R.string.home_hero_unit_carbs, "500" to R.string.home_hero_unit_water).forEach { (value, unit) ->
            composeRule.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty().let(::assertTrue)
            composeRule.onAllNodesWithText(text(unit)).fetchSemanticsNodes().isNotEmpty().let(::assertTrue)
        }
        composeRule.onNodeWithText(text(R.string.home_hero_unit_sodium)).assertExists()
        composeRule.onNodeWithText(text(R.string.nutrient_name_carbs)).assertExists()
        composeRule.onNodeWithText(text(R.string.nutrient_name_water)).assertExists()
        composeRule.onNodeWithText(text(R.string.nutrient_name_sodium)).assertExists()
    }

    @Test
    fun `ravito to compose gives Modifier plus Composer le ravito (CA3)`() {
        val calls = show(listOf(hero()))

        composeRule.onNodeWithText(text(R.string.home_hero_ravito_todo)).assertExists()
        composeRule.onNodeWithText(text(R.string.home_hero_compose))
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithText(text(R.string.home_hero_edit)).performClick()
        assertEquals(listOf(5L), calls.composed)
        assertEquals(listOf(5L), calls.edited)
        // La séance du héros n'est pas répétée en ligne dessous (ticket 064).
        composeRule.onAllNodesWithContentDescription(
            text(R.string.origin_manual),
            substring = true
        ).assertCountEquals(0)
    }

    @Test
    fun `schedule to set gives Voir le plan plus Caler les horaires (CA3)`() {
        val calls = show(listOf(hero(hasPlan = true)))

        composeRule.onNodeWithText(text(R.string.home_hero_ravito_ready)).assertExists()
        composeRule.onNodeWithText(text(R.string.home_hero_schedule_todo)).assertExists()
        composeRule.onNodeWithText(text(R.string.home_hero_schedule)).performClick()
        composeRule.onNodeWithText(text(R.string.home_hero_see_plan)).performClick()
        assertEquals(listOf(5L), calls.scheduled)
        assertEquals(listOf(5L), calls.composed)
    }

    @Test
    fun `outdated intake times are named in the pill`() {
        show(listOf(hero(hasPlan = true, outdated = true)))

        composeRule.onNodeWithText(text(R.string.home_hero_schedule_outdated)).assertExists()
        composeRule.onNodeWithText(text(R.string.home_hero_schedule)).assertExists()
    }

    @Test
    fun `a ready session gives Voir le plan with its intakes plus Démarrer (CA3)`() {
        val calls = show(listOf(hero(hasPlan = true, hasSchedule = true, intakes = 6)))

        composeRule.onNodeWithText(text(R.string.home_hero_schedule_ready)).assertExists()
        composeRule.onNodeWithText(plural(R.plurals.home_hero_intakes, 6, 6), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.home_start_for, summary()))
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(listOf(5L), calls.started)
    }

    @Test
    fun `edit and delete stay in the menu, delete still asks for confirmation (CA4)`() {
        val calls = show(listOf(hero()))

        val more = composeRule.onNodeWithContentDescription(text(R.string.home_hero_more_for, summary()))
        more.assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithText(text(R.string.session_edit)).performClick()
        assertEquals(listOf(5L), calls.edited)

        more.performClick()
        composeRule.onNode(hasText(text(R.string.session_delete_confirm)) and hasClickAction()).performClick()
        composeRule.onNodeWithText(text(R.string.session_delete_title)).assertIsDisplayed()
        assertTrue(calls.deleted.isEmpty())
        composeRule.onAllNodesWithText(text(R.string.session_delete_confirm))[0].performClick()
        assertEquals(listOf(5L), calls.deleted)
    }

    @Test
    fun `an unsaved Intervals session opens like its tile, without any calculation shown`() {
        val workout = PlannedWorkout(
            id = "e1",
            name = "Seuil",
            category = "WORKOUT",
            typeLabel = null,
            sport = Sport.RUNNING,
            start = LocalDateTime.of(2026, 12, 1, 18, 0),
            durationMinutes = 45,
            intensityFactor = null,
            level = null,
            ftpWatts = null,
            plannedWorkJoules = null,
            distanceKm = null,
            trainingLoad = null,
            carbsPerHour = null,
            missing = emptySet()
        )
        val item = UpcomingItem(workout, savedSessionId = null, needsInput = false)
        val calls = show(upcoming = UpcomingUi(available = true, connected = true, loaded = true, items = listOf(item)))

        composeRule.onNodeWithTag(HomeTestTags.HEADLINE)
            .assert(hasText(text(R.string.home_headline_today_at, "18:00"), substring = true))
            .assert(hasText(text(R.string.home_headline_run, "45 min"), substring = true))
        composeRule.onNodeWithText(text(R.string.home_hero_unit_carbs)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.home_hero_calculate)).performClick()
        assertEquals(listOf(item), calls.opened)
    }

    @Test
    fun `nothing planned shows the empty state and its action`() {
        val calls = show()

        composeRule.onNodeWithTag(HomeTestTags.HEADLINE).assert(hasText(text(R.string.home_headline_empty)))
        composeRule.onNodeWithText(text(R.string.home_hero_empty)).assertExists()
        composeRule.onNodeWithText(text(R.string.home_hero_new_session)).performClick()
        assertEquals(1, calls.newSession)
    }

    @Test
    fun `two sessions tomorrow add the others line`() {
        val other = plannedFixture(6).let { it.copy(session = it.session.copy(plannedStartAt = tomorrow + 3_600_000)) }
        show(listOf(hero(), other))

        composeRule.onNodeWithText(
            plural(R.plurals.home_headline_others, 1, 1, text(R.string.home_headline_others_tomorrow))
        ).assertExists()
        // L'autre séance est une ligne de « Mes séances » (064), le jour de demain choisi (ticket 082).
        // La liste du jour montre les deux séances : celle du bloc héros et l'autre.
        composeRule.selectHomeDay(java.time.LocalDate.of(2026, 12, 2), java.time.LocalDate.of(2026, 12, 1))
        composeRule.onAllNodesWithContentDescription(text(R.string.origin_manual), substring = true)
            .assertCountEquals(2)
    }

    @Test
    fun `a session that cannot start keeps Démarrer disabled`() {
        // Prête mais au statut DRAFT : pas candidate ; une séance prête du jour reste démarrable (règle 040).
        val ready = hero(hasPlan = true, hasSchedule = true, intakes = 4)
        assertEquals(HeroStep.READY, ready.heroStep())
        assertEquals(HeroStep.SCHEDULE, hero(hasPlan = true, hasSchedule = true, outdated = true).heroStep())
        assertEquals(HeroStep.COMPOSE, hero().heroStep())
        composeRule.setContent {
            FuelTheme {
                HomeScreen(planned = listOf(ready), clock = clock, today = java.time.LocalDate.of(2026, 12, 3))
            }
        }
        composeRule.onNodeWithContentDescription(text(R.string.home_start_for, summary())).assertIsNotEnabled()
    }
}
