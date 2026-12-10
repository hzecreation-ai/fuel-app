package app.fuel.feature.session

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.domain.SessionForm
import app.fuel.domain.editable
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Formulaire « Nouvelle séance » / « Modifier la séance » en direction J (ticket 075), sans ViewModel. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SessionFormJScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app = RuntimeEnvironment.getApplication()

    private fun text(id: Int, vararg args: Any) = app.getString(id, *args)

    private val ride = SessionForm(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.IF,
        startTimeText = "08:30",
        durationHoursText = "2",
        durationMinutesText = "30",
        intensityFactorText = "0,70"
    )

    private fun state(form: SessionForm = ride) =
        NewSessionUiState(profile = UserProfile(ftpW = 210), form = form, pristineForm = form, weatherAvailable = true)

    private fun show(
        state: NewSessionUiState,
        fontScale: Float = 1f,
        onSport: (Sport) -> Unit = {},
        onDelete: (() -> Unit)? = null
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme {
                    SessionFormContent(
                        state = state,
                        onEdit = {},
                        onSport = onSport,
                        onCalculate = {},
                        onBack = {},
                        onDelete = onDelete
                    )
                }
            }
        }
    }

    @Test
    fun `CA1 sport, day and intensity are grouped choices exposing the selection`() {
        var sport: Sport? = null
        show(state(), onSport = { sport = it })

        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        composeRule.onNodeWithText(text(R.string.sport_cycling)).assertIsSelected().assert(radio)
        composeRule.onNodeWithText(text(R.string.sport_trail)).assertIsNotSelected()
        composeRule.onNodeWithText(text(R.string.session_today)).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.session_tomorrow)).assertIsNotSelected()
        composeRule.onNodeWithText(text(R.string.session_mode_if)).performScrollTo().assertIsSelected()
        composeRule.onNodeWithText(text(R.string.session_mode_rpe)).assertIsNotSelected()

        composeRule.onNodeWithText(text(R.string.sport_trail)).performScrollTo().performClick()
        assertEquals(Sport.TRAIL, sport)
    }

    @Test
    fun `the IF field shows the profile FTP as help and the type of session its level help`() {
        show(state())
        composeRule.onNode(hasText(text(R.string.session_if)) and hasText(text(R.string.session_ftp_used, 210)))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `type of session lists the levels and explains the chosen one`() {
        show(state(ride.copy(intensityMode = IntensityMode.LEVEL, level = IntensityLevel.TEMPO)))
        composeRule.onNodeWithText(text(R.string.level_tempo)).performScrollTo().assertIsSelected()
        composeRule.onNodeWithText(text(R.string.level_tempo_help)).assertExists()
        composeRule.onNodeWithText(text(R.string.level_easy_help)).assertDoesNotExist()
    }

    @Test
    fun `CA3 an engine error is written once, under its field, with the error state`() {
        val form = ride.copy(intensityFactorText = "3")
        show(state(form).copy(showErrors = true, engineErrors = listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE)))

        val message = InputError.INTENSITY_FACTOR_OUT_OF_RANGE.text(app.resources)
        composeRule.onAllNodesWithText(message).assertCountEquals(1)
        composeRule.onNode(hasText(text(R.string.session_if)) and hasText(message))
            .performScrollTo()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        composeRule.onNodeWithText(text(R.string.session_errors_title)).assertDoesNotExist()
    }

    @Test
    fun `a missing duration is flagged under the hours field`() {
        show(state(ride.copy(durationHoursText = "", durationMinutesText = "")).copy(showErrors = true))
        composeRule.onNode(hasText(text(R.string.session_duration_hours)) and hasText(text(R.string.field_required)))
            .performScrollTo()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
    }

    @Test
    fun `an error without a field goes to the « À corriger » block`() {
        show(state().copy(engineErrors = listOf(InputError.FTP_OUT_OF_RANGE)))
        composeRule.onNodeWithText(text(R.string.session_errors_title), substring = true).performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `CA4 hours and minutes sit side by side at 100 percent and stack at 200 percent`() {
        show(state())
        val hours = composeRule.onNodeWithText(text(R.string.session_duration_hours)).getUnclippedBoundsInRoot()
        val minutes = composeRule.onNodeWithText(text(R.string.session_duration_minutes)).getUnclippedBoundsInRoot()
        assertEquals(hours.top, minutes.top)
        assertTrue(minutes.left > hours.left)
    }

    @Test
    fun `CA4 at 200 percent the paired fields stack`() {
        show(state(), fontScale = 2f)
        val hours = composeRule.onNodeWithText(text(R.string.session_duration_hours)).getUnclippedBoundsInRoot()
        val minutes = composeRule.onNodeWithText(text(R.string.session_duration_minutes)).getUnclippedBoundsInRoot()
        assertTrue(minutes.top >= hours.bottom)
        assertEquals(hours.left, minutes.left)
    }

    @Test
    fun `offline weather reads the unavailable title with its cause, fields stay editable`() {
        show(state().copy(weather = WeatherFetch.Failed(WeatherFailure.NO_NETWORK)))
        composeRule.onNodeWithText(text(R.string.weather_unavailable_title), substring = true).performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.weather_error_network), substring = true).assertExists()
        composeRule.onNodeWithText(text(R.string.weather_dismiss)).assertExists()
        composeRule.onNodeWithText(text(R.string.session_temperature)).performScrollTo().assertIsDisplayed()
    }

    // BUG-158 : remplace « weather loading disables the button and shows a ghost line ». La ligne fantôme passait
    // pour un second bouton vide ; décision du porteur : le bouton grisé seul suffit, aucun repère de chargement.
    @Test
    fun `BUG-158 CA1 weather loading shows only the greyed button, no ghost line nor indicator`() {
        show(state().copy(weather = WeatherFetch.Loading))
        composeRule.onNodeWithText(text(R.string.weather_fetching)).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(text(R.string.kit_loading), useUnmergedTree = true)
            .assertDoesNotExist()
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), true)
            .assertCountEquals(0)
        // Les champs restent affichés et saisissables pendant la récupération.
        composeRule.onNodeWithText(text(R.string.session_temperature)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `BUG-158 CA2 the loading button keeps a 48 dp target and its label`() {
        show(state().copy(weather = WeatherFetch.Loading))
        val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        val button = composeRule.onNode(hasText(text(R.string.weather_fetching)) and isButton)
            .performScrollTo()
            .assertIsDisplayed()
        assertTrue(button.getUnclippedBoundsInRoot().let { it.bottom - it.top }.value >= 48f)
    }

    @Test
    fun `BUG-158 nothing moves under the button when the weather fetch starts or ends`() {
        var weather by mutableStateOf<WeatherFetch>(WeatherFetch.Idle)
        composeRule.setContent {
            FuelTheme {
                SessionFormContent(
                    state = state().copy(weather = weather),
                    onEdit = {},
                    onSport = {},
                    onCalculate = {},
                    onBack = {},
                    onDelete = null
                )
            }
        }
        val field = { composeRule.onNodeWithText(text(R.string.session_temperature)).getUnclippedBoundsInRoot() }
        val idle = field()
        weather = WeatherFetch.Loading
        composeRule.waitForIdle()
        val loading = field()
        weather = WeatherFetch.Idle
        composeRule.waitForIdle()
        assertEquals(idle, loading)
        assertEquals(loading, field())
    }

    @Test
    fun `editing shows its title and the pair « Supprimer la séance » + « Recalculer »`() {
        var deletes = 0
        show(state().copy(edit = SessionEditUi(sessionId = 7)), onDelete = { deletes++ })
        composeRule.onNodeWithText(text(R.string.session_edit_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_recalculate)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_calculate)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.session_delete)).assertIsDisplayed().performClick()
        assertEquals(1, deletes)
        // Pas de choix d'une autre séance Intervals.icu en modification (023).
        composeRule.onNodeWithText(text(R.string.intervals_pick)).assertDoesNotExist()
    }

    @Test
    fun `a new session shows « Calculer » as the giant floating button`() {
        show(state())
        composeRule.onNodeWithText(text(R.string.session_title)).assertIsDisplayed()
        val button = composeRule.onNodeWithText(text(R.string.session_calculate)).assertIsDisplayed()
        assertTrue(button.getUnclippedBoundsInRoot().let { it.bottom - it.top }.value >= 68f)
    }

    @Test
    fun `BUG-154 CA7 a date-only Intervals session shows an empty time field asking for the departure`() {
        val form = ride.copy(startTimeText = "", defaultedStartTimeText = "")
        show(state(form), fontScale = 2f)

        val help = text(R.string.session_start_time_defaulted)
        composeRule.onNode(hasText(text(R.string.session_start_time)) and hasText(help))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.field_required)).assertDoesNotExist()
    }

    @Test
    fun `BUG-154 CA4 calculate without the time flags the time field as required`() {
        val form = ride.copy(startTimeText = "", defaultedStartTimeText = "")
        show(state(form).copy(showErrors = true))
        composeRule.onNode(hasText(text(R.string.session_start_time)) and hasText(text(R.string.field_required)))
            .performScrollTo()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
    }
}
