package app.fuel.feature.session

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.repository.SessionRepository
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.MockIntervals
import app.fuel.testing.MockIntervals.Companion.json
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import app.fuel.testing.openIntervalsList
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import io.ktor.http.HttpStatusCode
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * QA du ticket 076 (revue + QA du 02/12/2026), CA3 de bout en bout avec la vraie source Intervals.icu sur un
 * `MockEngine` (clé inventée) : la clé refusée affiche le bandeau sans toucher au formulaire, le retour rend le
 * formulaire avec sa saisie, et la clé n'est jamais écrite à l'écran.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IntervalsPickJFlowQaTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val clock = Clock.fixed(Instant.parse("2026-12-02T08:07:00Z"), ZoneId.of("Europe/Paris"))
    private val profiles = inMemoryProfileRepository()
    private val intervals = MockIntervals(clock) { json("""{"status":401}""", HttpStatusCode.Unauthorized) }
    private lateinit var db: FuelDatabase

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        runBlocking { intervals.connect() }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    @Test
    fun `CA3 refused key shows the banner, back keeps the typed form, the key is never shown`() {
        val vm = viewModels.track(
            newSessionViewModel(
                profiles,
                SessionRepository(db.sessionDao()),
                clock,
                savedState = SavedStateHandle(),
                upcomingWorkouts = UpcomingWorkoutsRepository(intervals.source, minIntervalMillis = 0)
            )
        )
        var connects = 0
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}, onConnect = { connects++ }) } }
        composeRule.waitForIdle()
        vm.edit { it.copy(startTimeText = "07:30", durationHoursText = "3", durationMinutesText = "45") }
        val typed = requireNotNull(vm.state.value.form)

        composeRule.openIntervalsList(vm)
        composeRule.waitFor {
            composeRule.onAllNodesWithText(text(R.string.upcoming_unauthorized)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(text(R.string.upcoming_unauthorized)).assertIsDisplayed()
        assertKeyNeverShown()
        composeRule.onNodeWithText(text(R.string.upcoming_check_key)).performClick()
        assertEquals(1, connects)

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.waitForIdle()
        assertFalse(vm.state.value.intervals.listOpen)
        assertEquals(SessionStep.FORM, vm.state.value.step)
        assertEquals(typed, vm.state.value.form)
        composeRule.onNodeWithText(text(R.string.intervals_pick)).assertIsDisplayed()
        composeRule.onNodeWithText("07:30", substring = true, useUnmergedTree = true).assertExists()
        assertKeyNeverShown()
    }

    private fun assertKeyNeverShown() {
        val tree = composeRule.onRoot(useUnmergedTree = true).printToString(maxDepth = Int.MAX_VALUE)
        assertFalse("la clé Intervals.icu est écrite à l'écran", tree.contains(MockIntervals.FAKE_KEY))
        composeRule.onAllNodesWithText(MockIntervals.FAKE_KEY, substring = true, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .forEach { node -> error("clé visible : ${node.config.getOrNull(SemanticsProperties.Text)}") }
    }
}
