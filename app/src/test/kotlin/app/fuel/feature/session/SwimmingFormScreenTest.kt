package app.fuel.feature.session

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.domain.SessionForm
import app.fuel.domain.StartDay
import app.fuel.engine.InputError
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 084-e (CA1, CA2, CA3, CA6) : écran de saisie d'une séance de natation, ouvert avec le sport fixé (au 084-e, la
 * natation était masquée des listes, D6 ; visible depuis le 084-j). La saisie est tenue par le test (comme le ViewModel) pour suivre les appuis.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SwimmingFormScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app = RuntimeEnvironment.getApplication()

    private fun text(id: Int, vararg args: Any): String =
        if (args.isEmpty()) app.getString(id) else app.getString(id, *args)

    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    private val pool = SessionForm(
        sport = waterSport,
        intensityMode = IntensityMode.LEVEL,
        startDay = StartDay.TOMORROW,
        startTimeText = "07:00",
        durationHoursText = "1",
        durationMinutesText = "0",
        waterVenue = WaterVenue.POOL
    )

    private val form = mutableStateOf(pool)

    private fun show(initial: SessionForm = pool, transform: (NewSessionUiState) -> NewSessionUiState = { it }) {
        form.value = initial
        composeRule.setContent {
            val state = NewSessionUiState(
                profile = UserProfile(ftpW = 210),
                form = form.value,
                pristineForm = initial,
                weatherAvailable = true
            )
            FuelTheme {
                SessionFormContent(
                    state = transform(state),
                    onEdit = { change -> form.value = change(form.value) },
                    onSport = {},
                    onCalculate = {},
                    onBack = {}
                )
            }
        }
    }

    private fun node(id: Int): SemanticsNodeInteraction = composeRule.onNodeWithText(text(id)).performScrollTo()

    private fun switchRow(id: Int): SemanticsNodeInteraction =
        composeRule.onNode(hasText(text(id)) and hasClickAction()).performScrollTo()

    private fun SemanticsNodeInteraction.heightDp(): Float = getUnclippedBoundsInRoot().let { it.bottom - it.top }.value

    private fun toggle(state: ToggleableState) =
        SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, state)

    @Test
    fun `pool - venue choice, no feed support, no air weather, no position, no power (CA1, CA2, CA3)`() {
        show()
        node(R.string.session_water_venue).assertIsDisplayed()
        node(R.string.water_venue_pool).assertIsSelected()
        node(R.string.water_venue_open_water).assertIsNotSelected()
        node(R.string.session_water_pool_help).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_feed_support)).assertDoesNotExist()
        // Pas de météo de l'air ni de recherche de position.
        composeRule.onNodeWithText(text(R.string.session_weather)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.weather_fetch)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.session_temperature)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.session_humidity)).assertDoesNotExist()
        // Ressenti seul : ni IF, ni puissance.
        composeRule.onNodeWithText(text(R.string.session_mode_if)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.session_mode_power)).assertDoesNotExist()
        node(R.string.session_mode_level).assertIsSelected()
        node(R.string.session_mode_rpe).assertIsNotSelected()
        node(R.string.session_water_no_air_weather).assertIsDisplayed()
    }

    @Test
    fun `the sport set by the caller is shown selected among the four sports (ticket 084-j)`() {
        show()
        node(R.string.sport_swimming).assertIsSelected()
        listOf(R.string.sport_cycling, R.string.sport_running, R.string.sport_trail)
            .forEach { node(it).assertIsNotSelected() }
    }

    @Test
    fun `open water shows the feed support switch, off by default, and the pool hides it again (CA1, CA6)`() {
        show()
        node(R.string.water_venue_open_water).performClick()
        assertEquals(WaterVenue.OPEN_WATER, form.value.venue)
        composeRule.onNodeWithText(text(R.string.session_water_pool_help)).assertDoesNotExist()
        val row = switchRow(R.string.session_feed_support).assert(toggle(ToggleableState.Off))
        assertTrue(row.heightDp() >= 48f)
        node(R.string.session_feed_support_off_help).assertIsDisplayed()

        row.performClick()
        assertTrue(form.value.feedSupport)
        switchRow(R.string.session_feed_support).assert(toggle(ToggleableState.On))
        val onHelp = text(R.string.session_feed_support_on_help, SessionFormat.duration(app.resources, 90.0))
        composeRule.onNodeWithText(onHelp).performScrollTo()
            .assertIsDisplayed()

        node(R.string.water_venue_pool).performClick()
        assertFalse(form.value.feedSupport)
        composeRule.onNodeWithText(text(R.string.session_feed_support)).assertDoesNotExist()
    }

    @Test
    fun `water conditions are folded by default on the engine default, then unfold to the settings (CA2, CA6)`() {
        show()
        val folded = composeRule.onNode(hasText(text(R.string.session_water_summary_default)) and hasClickAction())
            .performScrollTo()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.StateDescription,
                    text(R.string.session_water_collapsed)
                )
            )
        assertTrue(folded.heightDp() >= 48f)
        node(R.string.session_water_default_hint).assertIsDisplayed()
        node(R.string.session_water_optional).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_water_temperature)).assertDoesNotExist()

        folded.performClick()
        node(R.string.session_water_settings_title).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.session_water_temperature)) and hasText(waterHelp()))
            .performScrollTo()
            .assertIsDisplayed()
        val wetsuit = switchRow(R.string.session_wetsuit).assert(toggle(ToggleableState.Off))
        assertTrue(wetsuit.heightDp() >= 48f)
        wetsuit.performClick()
        assertTrue(form.value.wetsuit)
        val reset = node(R.string.session_water_reset)
        assertTrue(reset.heightDp() >= 48f)
        reset.performClick()
        assertFalse(form.value.wetsuit)

        // Replier ne vide rien ; le résumé reprend la saisie.
        form.value = form.value.copy(waterTemperatureText = "26", wetsuit = true)
        composeRule.onNode(hasText(text(R.string.session_water_settings_title)) and hasClickAction())
            .performScrollTo()
            .performClick()
        node(R.string.session_water_custom_hint).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_water_summary_temperature_wetsuit, "26")).assertExists()
        assertEquals("26", form.value.waterTemperatureText)
    }

    @Test
    fun `an out of range water temperature keeps the block unfolded with the engine message under the field (CA2)`() {
        show(pool.copy(waterTemperatureText = "45")) {
            it.copy(showErrors = true, engineErrors = listOf(InputError.WATER_TEMPERATURE_OUT_OF_RANGE))
        }
        val message = InputError.WATER_TEMPERATURE_OUT_OF_RANGE.text(app.resources)
        assertTrue(message.contains(" 0 ") && message.contains(" 40"))
        composeRule.onAllNodesWithText(message).assertCountEquals(1)
        composeRule.onNode(hasText(text(R.string.session_water_temperature)) and hasText(message))
            .performScrollTo()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        composeRule.onNodeWithText(text(R.string.session_errors_title)).assertDoesNotExist()
    }

    @Test
    fun `folded, an unreadable water temperature is not repeated in the summary (review 084-e)`() {
        show(pool.copy(waterTemperatureText = "tiède"))
        node(R.string.session_water_summary_default).assertIsDisplayed()
        composeRule.onNodeWithText("tiède", substring = true).assertDoesNotExist()
        form.value = form.value.copy(waterTemperatureText = "22,5")
        composeRule.onNodeWithText(text(R.string.session_water_summary_temperature, "22,5")).performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `the five levels are the ones of running (CA3)`() {
        show()
        listOf(
            R.string.level_very_easy,
            R.string.level_easy,
            R.string.level_tempo,
            R.string.level_threshold,
            R.string.level_race
        ).forEach { node(it).assertIsDisplayed() }
        node(R.string.level_easy_help).assertIsDisplayed()
    }

    private fun waterHelp(): String = text(R.string.session_water_temperature_help, "0", "40")
}
