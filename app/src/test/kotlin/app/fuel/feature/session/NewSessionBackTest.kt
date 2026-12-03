package app.fuel.feature.session

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionPrefill
import app.fuel.engine.IntensityLevel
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
import kotlinx.coroutines.runBlocking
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

/**
 * BUG-112, partie « Nouvelle séance / Modifier la séance » (avec le ticket 075) : confirmation au retour seulement
 * s'il y a une saisie non enregistrée, flèche et retour système, retours internes directs, pas de boîte après un
 * enregistrement ou une suppression, boîte et saisie gardées à la rotation et à la mort du processus.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NewSessionBackTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))

    private var exits = 0

    /** Retours système passés à l'écran d'origine (non interceptés par le parcours). */
    private var fellThrough = 0

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun newViewModel(
        savedState: SavedStateHandle = SavedStateHandle(),
        editSessionId: Long? = null,
        prefill: SessionPrefill? = null
    ) = viewModels.track(
        newSessionViewModel(
            profiles,
            sessions,
            clock,
            savedState = savedState,
            prefill = prefill,
            editSessionId = editSessionId
        )
    )

    private fun show(vm: NewSessionViewModel): OnBackPressedDispatcher {
        var dispatcher: OnBackPressedDispatcher? = null
        composeRule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            // Écran d'origine : reçoit le retour système que le parcours n'intercepte pas.
            BackHandler { fellThrough++ }
            FuelTheme { NewSessionRoute(vm, onExit = { exits++ }) }
        }
        composeRule.waitForIdle()
        return requireNotNull(dispatcher)
    }

    private fun systemBack(dispatcher: OnBackPressedDispatcher) {
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun arrowBack() {
        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.waitForIdle()
    }

    private fun typeDuration(hours: String) {
        composeRule.onNodeWithText(
            text(R.string.session_duration_hours)
        ).performScrollTo().performTextReplacement(hours)
        composeRule.waitForIdle()
    }

    private fun savedCount() = runBlocking { sessions.sessions().first() }.size

    private fun savedSession(): Long {
        val vm = newViewModel()
        composeRule.waitFor { vm.state.value.form != null }
        vm.edit {
            it.copy(durationHoursText = "1", intensityMode = IntensityMode.LEVEL, level = IntensityLevel.EASY)
        }
        vm.calculate()
        vm.save()
        composeRule.waitFor { vm.state.value.saveStatus == SaveStatus.SAVED }
        return requireNotNull(vm.state.value.savedRecord).id
    }

    @Test
    fun `CA1 system back with a changed field asks, cancel keeps the value, leave exits without saving`() {
        val vm = newViewModel()
        val dispatcher = show(vm)
        typeDuration("2")

        systemBack(dispatcher)
        composeRule.onNodeWithText(text(R.string.session_leave_new_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_leave_new_text)).assertIsDisplayed()
        assertEquals(0, exits)

        composeRule.onNodeWithText(text(R.string.session_leave_stay)).performClick()
        composeRule.onNodeWithText(text(R.string.session_leave_new_title)).assertDoesNotExist()
        assertEquals("2", vm.state.value.form?.durationHoursText)
        composeRule.onNode(hasText("2") and hasText(text(R.string.session_duration_hours))).assertExists()

        systemBack(dispatcher)
        composeRule.onNodeWithText(text(R.string.session_leave_quit)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, exits)
        assertEquals(0, fellThrough)
        assertEquals(0, savedCount())
    }

    @Test
    fun `CA2 the top bar arrow asks the same question`() {
        val vm = newViewModel()
        show(vm)
        typeDuration("3")

        arrowBack()
        composeRule.onNodeWithText(text(R.string.session_leave_new_title)).assertIsDisplayed()
        assertEquals(0, exits)
        composeRule.onNodeWithText(text(R.string.session_leave_quit)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, exits)
    }

    @Test
    fun `CA3 untouched form, even prefilled, leaves directly`() {
        val vm = newViewModel(
            prefill = SessionPrefill(sport = Sport.CYCLING, durationMinutes = 90, intensityMode = IntensityMode.IF)
        )
        val dispatcher = show(vm)
        composeRule.waitFor { vm.state.value.form != null }

        arrowBack()
        composeRule.onNodeWithText(text(R.string.session_leave_new_title)).assertDoesNotExist()
        assertEquals(1, exits)

        // Retour système non intercepté : il passe à l'écran d'origine.
        systemBack(dispatcher)
        composeRule.onNodeWithText(text(R.string.session_leave_new_title)).assertDoesNotExist()
        assertEquals(1, fellThrough)
    }

    @Test
    fun `CA4 result back returns to the form without asking, the form asks, after saving nothing is asked`() {
        val vm = newViewModel()
        val dispatcher = show(vm)
        typeDuration("2")
        vm.edit { it.copy(intensityMode = IntensityMode.LEVEL) }
        composeRule.onNodeWithText(text(R.string.session_calculate)).performClick()
        composeRule.waitFor { vm.state.value.step == SessionStep.RESULT }

        systemBack(dispatcher)
        assertEquals(SessionStep.FORM, vm.state.value.step)
        composeRule.onNodeWithText(text(R.string.session_leave_new_title)).assertDoesNotExist()

        systemBack(dispatcher)
        composeRule.onNodeWithText(text(R.string.session_leave_new_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_leave_stay)).performClick()

        // Calcul puis enregistrement : plus rien à perdre.
        composeRule.onNodeWithText(text(R.string.session_calculate)).performClick()
        composeRule.waitFor { vm.state.value.step == SessionStep.RESULT }
        composeRule.onNodeWithText(text(R.string.result_save)).performClick()
        composeRule.waitFor { vm.state.value.saveStatus == SaveStatus.SAVED }
        systemBack(dispatcher)
        assertEquals(SessionStep.FORM, vm.state.value.step)
        systemBack(dispatcher)
        composeRule.onNodeWithText(text(R.string.session_leave_new_title)).assertDoesNotExist()
        assertEquals(1, fellThrough + exits)
        assertEquals(1, savedCount())
    }

    @Test
    fun `CA5 editing a saved session asks with its own text, leave keeps the database unchanged`() {
        val id = savedSession()
        val before = runBlocking { sessions.get(id) }
        val vm = newViewModel(editSessionId = id)
        show(vm)
        composeRule.waitFor { vm.state.value.form != null }
        typeDuration("4")

        arrowBack()
        composeRule.onNodeWithText(text(R.string.session_leave_edit_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_leave_edit_text)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_leave_quit)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, exits)
        assertEquals(before, runBlocking { sessions.get(id) })
    }

    @Test
    fun `CA5 after a confirmed delete no question is asked`() {
        val id = savedSession()
        val vm = newViewModel(editSessionId = id)
        var deleted = 0
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = { exits++ }, onDeleted = { deleted++ }) } }
        composeRule.waitFor { vm.state.value.form != null }
        typeDuration("4")

        composeRule.onNodeWithText(text(R.string.session_delete)).performClick()
        composeRule.onNodeWithText(text(R.string.session_delete_confirm)).performClick()
        composeRule.waitFor { deleted == 1 }
        composeRule.onNodeWithText(text(R.string.session_leave_edit_title)).assertDoesNotExist()
        assertEquals(0, savedCount())
    }

    @Test
    fun `CA8 rotation keeps the question and the input`() {
        val vm = newViewModel()
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { NewSessionRoute(vm, onExit = { exits++ }) } }
        typeDuration("2")
        arrowBack()
        composeRule.onNodeWithText(text(R.string.session_leave_new_title)).assertIsDisplayed()

        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(text(R.string.session_leave_new_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_leave_stay)).performClick()
        assertEquals("2", vm.state.value.form?.durationHoursText)
        assertEquals(0, exits)
    }

    @Test
    fun `CA8 process death restores the question and the input`() {
        val savedState = SavedStateHandle()
        var vm by mutableStateOf(newViewModel(savedState))
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { NewSessionRoute(vm, onExit = { exits++ }) } }
        typeDuration("2")
        vm.edit { it.withManualTemperature("31") }
        arrowBack()
        composeRule.onNodeWithText(text(R.string.session_leave_new_title)).assertIsDisplayed()

        // Mort du processus : un nouveau ViewModel nourri du seul SavedStateHandle, l'écran recréé.
        val restored = newViewModel(SavedStateHandle(savedState.keys().associateWith { savedState.get<Any>(it) }))
        vm = restored
        tester.emulateSavedInstanceStateRestore()
        composeRule.waitFor { restored.state.value.form != null }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(text(R.string.session_leave_new_title)).assertIsDisplayed()
        assertEquals("2", restored.state.value.form?.durationHoursText)
        assertEquals(WeatherSource.MANUAL, restored.state.value.form?.weatherSource)
        composeRule.onNodeWithText(text(R.string.session_leave_quit)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, exits)
        assertTrue(runBlocking { sessions.sessions().first() }.isEmpty())
    }
}
