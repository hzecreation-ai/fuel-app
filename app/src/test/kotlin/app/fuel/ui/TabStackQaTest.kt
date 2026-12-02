package app.fuel.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.fuel.AppContainer
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.feature.home.UpcomingWorkoutsRepository
import app.fuel.feature.home.waitForHome
import app.fuel.feature.session.PlannedWorkoutSource
import app.fuel.feature.session.SessionPrecalculator
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * QA de BUG-055 (décision B), revue au ticket 062 (barre d'onglets absente des sous-écrans) : on sort d'un sous-écran
 * par le retour, puis l'onglet Accueil ramène toujours à la racine de l'accueil, les autres onglets à leur racine,
 * y compris en passant par l'accueil. Appli réelle (`MainScaffold`, Robolectric), source Intervals.icu remplacée.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class TabStackQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication
    private val sessions get() = app.container.data.sessionRepository

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    /**
     * BUG-079 : horloge fixe, midi du jour, pour l'accueil comme pour les données : la séance faite (3 h plus tôt) et la
     * séance Intervals.icu tombent toujours le même jour, quelle que soit l'heure du test (avant : échec vers minuit).
     */
    private val clock: Clock = ZoneId.systemDefault().let { zone ->
        Clock.fixed(LocalDate.now(zone).atTime(12, 0).atZone(zone).toInstant(), zone)
    }

    private val workout = PlannedWorkout(
        id = "55000001", name = SESSION_NAME, category = "WORKOUT", typeLabel = "Ride", sport = Sport.CYCLING,
        start = LocalDateTime.now(clock), durationMinutes = 90, intensityFactor = 0.72, level = null, ftpWatts = 250,
        plannedWorkJoules = null, distanceKm = null, trainingLoad = null, carbsPerHour = null, missing = emptySet()
    )

    private val doneTile = hasContentDescription(SESSION_NAME, substring = true) and
        hasContentDescription(text(R.string.upcoming_card_done), substring = true)

    private fun tab(id: Int) = composeRule.onNode(hasText(text(id)) and isSelectable())

    private fun AppContainer.replace(name: String, value: Any) {
        val field = AppContainer::class.java.getDeclaredField("$name\$delegate")
        field.isAccessible = true
        field.set(this, lazyOf(value))
    }

    /** Séance terminée liée à la vignette Intervals.icu : visible dans l'historique et sur l'accueil (ticket 045). */
    private fun doneSession() {
        runBlocking {
            sessions.create(
                LiveFixtures.plannedEntity().copy(
                    plannedStartAt = clock.millis() - 3 * 3_600_000L,
                    status = SessionStatus.DONE,
                    origin = SessionOrigin.INTERVALS,
                    originExternalId = workout.id,
                    originName = SESSION_NAME
                )
            )
        }
    }

    private fun show() {
        val source = object : PlannedWorkoutSource {
            override val connected: Flow<Boolean> = flowOf(true)

            override suspend fun week(): NetworkResult<List<PlannedWorkout>> = NetworkResult.Success(listOf(workout))
        }
        app.container.replace("upcomingWorkouts", UpcomingWorkoutsRepository(source))
        app.container.replace("clock", clock)
        app.container.replace("sessionPrecalculator", SessionPrecalculator(clock = clock))
        composeRule.setContent { FuelTheme { MainScaffold() } }
        composeRule.waitForHome()
    }

    private fun waitFor(condition: () -> Boolean) = composeRule.waitUntil(timeoutMillis = 10_000, condition)

    private fun count(value: String) = composeRule.onAllNodesWithText(value).fetchSemanticsNodes().size

    private fun waitForText(value: String) = waitFor { count(value) > 0 }

    private fun backArrows() =
        composeRule.onAllNodesWithContentDescription(text(R.string.navigate_back)).fetchSemanticsNodes().size

    private fun back() {
        composeRule.waitForIdle()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    /** Ticket 062 : aucune barre d'onglets sur un sous-écran. */
    private fun assertNoTabBar() {
        check(
            composeRule.onAllNodes(hasText(text(R.string.tab_home)) and isSelectable()).fetchSemanticsNodes().isEmpty()
        ) {
            "barre d'onglets affichée sur un sous-écran"
        }
    }

    private fun assertHomeRoot() {
        composeRule.waitForHome()
        tab(R.string.tab_home).assertIsSelected()
        waitFor { backArrows() == 0 }
        check(count(text(R.string.record_title)) == 0) { "fiche encore affichée" }
    }

    private fun openHistoryRecord() {
        tab(R.string.tab_history).performClick()
        waitForText(SESSION_NAME)
        composeRule.onNodeWithText(SESSION_NAME).performScrollTo().performClick()
        waitForText(text(R.string.record_title))
    }

    @Test
    fun `history record has no tab bar, back returns to the list, then home and history again show the list`() {
        doneSession()
        show()
        openHistoryRecord()
        assertNoTabBar()

        back()
        waitFor { count(text(R.string.record_title)) == 0 }
        waitForText(SESSION_NAME)
        tab(R.string.tab_history).assertIsSelected()

        tab(R.string.tab_home).performClick()
        assertHomeRoot()
        tab(R.string.tab_history).performClick()
        waitForText(SESSION_NAME)
        tab(R.string.tab_history).assertIsSelected()
        check(count(text(R.string.record_title)) == 0) { "fiche restaurée à tort" }
        // Onglet courant retouché sur sa racine : rien ne change, puis Accueil fonctionne encore.
        tab(R.string.tab_history).performClick()
        waitForText(SESSION_NAME)
        tab(R.string.tab_home).performClick()
        assertHomeRoot()
    }

    @Test
    fun `history, home, history twice - the history root comes back each time`() {
        doneSession()
        show()
        openHistoryRecord()
        back()
        waitForText(SESSION_NAME)

        repeat(2) {
            tab(R.string.tab_home).performClick()
            assertHomeRoot()
            tab(R.string.tab_history).performClick()
            waitForText(SESSION_NAME)
            tab(R.string.tab_history).assertIsSelected()
        }
    }

    @Test
    fun `home record (045) closed by back, then history and home - home tab shows the home root`() {
        doneSession()
        show()
        waitFor { composeRule.onAllNodes(doneTile).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNode(doneTile).performClick()
        waitForText(text(R.string.record_title))
        assertNoTabBar()

        back()
        assertHomeRoot()

        tab(R.string.tab_history).performClick()
        waitForText(SESSION_NAME)
        waitFor { count(text(R.string.record_title)) == 0 }

        tab(R.string.tab_home).performClick()
        assertHomeRoot()
        composeRule.onNode(doneTile).assertExists()
    }

    @Test
    fun `settings profile has no tab bar, back returns to settings, home then settings shows the settings root`() {
        show()
        tab(R.string.tab_settings).performClick()
        waitForText(text(R.string.settings_profile))
        composeRule.onNodeWithText(text(R.string.settings_profile)).performScrollTo().performClick()
        waitFor { backArrows() == 1 }
        assertNoTabBar()

        back()
        waitFor { backArrows() == 0 }
        tab(R.string.tab_settings).assertIsSelected()

        tab(R.string.tab_home).performClick()
        assertHomeRoot()

        tab(R.string.tab_settings).performClick()
        waitForText(text(R.string.settings_profile))
        tab(R.string.tab_settings).assertIsSelected()
        check(backArrows() == 0) { "sous-écran restauré à tort" }
    }

    @Test
    fun `plus from history opens new session, back returns to history`() {
        show()
        tab(R.string.tab_history).performClick()
        tab(R.string.tab_history).assertIsSelected()

        composeRule.onNodeWithContentDescription(text(R.string.home_add)).performClick()
        waitForText(text(R.string.session_title))
        assertNoTabBar()

        back()
        waitFor { backArrows() == 0 }
        tab(R.string.tab_history).assertIsSelected()
        tab(R.string.tab_home).performClick()
        assertHomeRoot()
    }

    @Test
    fun `home tab touched on the home root - nothing changes`() {
        show()
        tab(R.string.tab_home).performClick()
        assertHomeRoot()
    }

    private companion object {
        const val SESSION_NAME = "Sortie QA 055"
    }
}
