package app.fuel.feature.session

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.Sport
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Parcours saisie → résultat → détail → enregistrement (ticket 010). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NewSessionFlowTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))

    private fun text(@StringRes id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        runTest { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    @Test
    fun `cycling with FTP 210 W, 1 h 25 at IF 0,70 gives 35 g per hour and is saved as planned`() {
        val viewModel = viewModels.track(
            newSessionViewModel(profiles, sessions, clock, savedState = SavedStateHandle())
        )
        composeRule.setContent { FuelTheme { NewSessionRoute(viewModel, onExit = {}) } }

        composeRule.onNodeWithText(text(R.string.session_ftp_used, 210)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_duration_hours)).performScrollTo().performTextInput("1")
        composeRule.onNodeWithText(text(R.string.session_duration_minutes)).performTextInput("25")
        composeRule.onNodeWithText(text(R.string.session_if)).performScrollTo().performTextInput("0,70")
        composeRule.onNodeWithText(text(R.string.session_calculate)).performClick()

        // Ticket 065 : le besoin par heure est dans la forme (chiffre et unité séparés), segment lu d'un bloc.
        composeRule.onNode(hasText(text(R.string.nutrient_name_carbs)) and hasText("35")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.result_j_more)).performScrollTo().performClick()
        // BUG-198 : le détail défile ; avec le vrai texte, la section des glucides peut être sous le pli.
        composeRule.onNodeWithText(text(R.string.detail_carbs)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.engine_step_normalized_power)).assertExists()

        assertTrue(viewModel.back())
        composeRule.onNodeWithText(text(R.string.result_save)).performClick()
        composeRule.waitFor { viewModel.state.value.saveStatus == SaveStatus.SAVED }
        composeRule.onNodeWithText(text(R.string.result_saved)).assertIsNotEnabled()

        runTest {
            val saved = sessions.sessions().first().single()
            assertEquals(SessionStatus.PLANNED, saved.status)
            assertEquals(IntensityMode.IF, saved.intensityMode)
            assertEquals(85, saved.durationMin)
            assertEquals(35.0, saved.targetCarbsGph, 2.0)
            // Départ par défaut : 09:15 heure de Paris, aujourd'hui.
            assertEquals(Instant.parse("2026-11-25T08:15:00Z").toEpochMilli(), saved.plannedStartAt)
        }
    }

    @Test
    fun `missing fields and engine errors are shown on the form`() {
        val viewModel = viewModels.track(
            newSessionViewModel(profiles, sessions, clock, savedState = SavedStateHandle())
        )
        composeRule.setContent { FuelTheme { NewSessionRoute(viewModel, onExit = {}) } }

        composeRule.onNodeWithText(text(R.string.session_calculate)).performClick()
        assertEquals(SessionStep.FORM, viewModel.state.value.step)

        composeRule.onNodeWithText(text(R.string.session_duration_hours)).performScrollTo().performTextInput("2")
        composeRule.onNodeWithText(text(R.string.session_if)).performScrollTo().performTextReplacement("3")
        composeRule.onNodeWithText(text(R.string.session_calculate)).performClick()

        composeRule.onNodeWithText(
            app.fuel.engine.InputError.INTENSITY_FACTOR_OUT_OF_RANGE.text(
                RuntimeEnvironment.getApplication().resources
            ),
            substring = true
        ).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `heat shows a warning on the result`() {
        val viewModel = viewModels.track(
            newSessionViewModel(profiles, sessions, clock, savedState = SavedStateHandle())
        )
        composeRule.setContent { FuelTheme { NewSessionRoute(viewModel, onExit = {}) } }
        viewModel.edit { it.copy(durationHoursText = "2", intensityFactorText = "0,65", temperatureText = "33") }
        viewModel.calculate()

        composeRule.onNodeWithText(
            text(R.string.engine_warning_heat_stress)
        ).performScrollTo().assertIsDisplayed()
    }
}
