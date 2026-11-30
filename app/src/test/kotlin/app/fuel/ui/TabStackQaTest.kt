package app.fuel.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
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
 * QA de BUG-055 (décision B) : l'onglet Accueil ramène toujours à la racine de l'accueil, les autres onglets gardent
 * leur pile (Historique → fiche, Réglages → profil), y compris quand on passe par l'accueil. Appli réelle
 * (`MainScaffold`, Robolectric), source Intervals.icu remplacée (aucun appel réseau).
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
        waitForText(text(R.string.home_title))
    }

    private fun waitFor(condition: () -> Boolean) = composeRule.waitUntil(timeoutMillis = 10_000, condition)

    private fun count(value: String) = composeRule.onAllNodesWithText(value).fetchSemanticsNodes().size

    private fun waitForText(value: String) = waitFor { count(value) > 0 }

    private fun backArrows() =
        composeRule.onAllNodesWithContentDescription(text(R.string.navigate_back)).fetchSemanticsNodes().size

    private fun assertHomeRoot() {
        waitForText(text(R.string.home_title))
        tab(R.string.tab_home).assertIsSelected()
        waitFor { backArrows() == 0 }
        check(count(text(R.string.record_title)) == 0) { "fiche encore affichée" }
        check(count(text(R.string.leave_unsaved_title)) == 0) { "dialogue inattendu" }
    }

    private fun openHistoryRecord() {
        tab(R.string.tab_history).performClick()
        waitForText(SESSION_NAME)
        composeRule.onNodeWithText(SESSION_NAME).performScrollTo().performClick()
        waitForText(text(R.string.record_title))
    }

    @Test
    fun `history record, home tab, history tab - the record is still shown`() {
        doneSession()
        show()
        openHistoryRecord()

        tab(R.string.tab_home).performClick()
        assertHomeRoot()

        tab(R.string.tab_history).performClick()
        waitForText(text(R.string.record_title))
        tab(R.string.tab_history).assertIsSelected()
        // Onglet courant retouché : retour à la liste de l'historique (BUG-029), puis Accueil fonctionne encore.
        tab(R.string.tab_history).performClick()
        waitFor { count(text(R.string.record_title)) == 0 }
        waitForText(SESSION_NAME)
        tab(R.string.tab_home).performClick()
        assertHomeRoot()
    }

    @Test
    fun `history record, home, history twice - the history stack is kept each time`() {
        doneSession()
        show()
        openHistoryRecord()

        repeat(2) {
            tab(R.string.tab_home).performClick()
            assertHomeRoot()
            tab(R.string.tab_history).performClick()
            waitForText(text(R.string.record_title))
        }
    }

    @Test
    fun `home record (045) left for history - home tab shows the home root, not the record`() {
        doneSession()
        show()
        waitFor { composeRule.onAllNodes(doneTile).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNode(doneTile).performClick()
        waitForText(text(R.string.record_title))

        tab(R.string.tab_history).performClick()
        waitForText(SESSION_NAME)
        waitFor { count(text(R.string.record_title)) == 0 }

        tab(R.string.tab_home).performClick()
        assertHomeRoot()
        composeRule.onNode(doneTile).assertExists()
    }

    @Test
    fun `settings profile, home tab, settings tab - the profile is restored`() {
        show()
        tab(R.string.tab_settings).performClick()
        waitForText(text(R.string.settings_profile))
        composeRule.onNodeWithText(text(R.string.settings_profile)).performScrollTo().performClick()
        waitFor { backArrows() == 1 }

        tab(R.string.tab_home).performClick()
        assertHomeRoot()

        tab(R.string.tab_settings).performClick()
        waitFor { backArrows() == 1 }
        tab(R.string.tab_settings).assertIsSelected()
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
