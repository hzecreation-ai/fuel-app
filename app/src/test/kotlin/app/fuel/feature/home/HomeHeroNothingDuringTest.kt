package app.fuel.feature.home

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.fuel.R
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Revue + QA du 084-f (CA6) : la carte de l'accueil d'une séance sans prise pendant montre « Rien à prendre pendant »
 * à la place des trois besoins ; une séance avec prises garde ses besoins.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class HomeHeroNothingDuringTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private val zone = ZoneId.of("Europe/Paris")
    private val clock = Clock.fixed(Instant.parse("2026-12-01T10:18:00Z"), zone)
    private val tomorrow = Instant.parse("2026-12-02T07:30:00Z").toEpochMilli()

    private fun show(nothingDuring: Boolean) {
        val planned = plannedFixture(5).let {
            it.copy(session = it.session.copy(plannedStartAt = tomorrow), nothingDuring = nothingDuring)
        }
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = listOf(planned),
                    upcoming = UpcomingUi(),
                    actions = HomeActions(onOpen = {}),
                    today = LocalDateTime.ofInstant(clock.instant(), zone).toLocalDate(),
                    onCompose = {},
                    onSchedule = {},
                    onEditSession = {},
                    onDeleteSession = {},
                    onStartSession = {},
                    clock = clock,
                    onNewSession = {}
                )
            }
        }
    }

    @Test
    fun `a session without intakes shows Rien a prendre pendant instead of the three needs`() {
        show(nothingDuring = true)

        composeRule.onNodeWithText(text(R.string.home_nothing_during)).assertExists()
        composeRule.onNodeWithText(text(R.string.nutrient_name_carbs)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.home_hero_unit_sodium)).assertDoesNotExist()
    }

    @Test
    fun `a session with intakes keeps its three needs`() {
        show(nothingDuring = false)

        composeRule.onNodeWithText(text(R.string.home_nothing_during)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.nutrient_name_carbs)).assertExists()
    }
}
