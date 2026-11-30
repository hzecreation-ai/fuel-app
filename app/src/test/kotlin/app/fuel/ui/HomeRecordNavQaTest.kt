package app.fuel.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.fuel.AppContainer
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.feature.home.SavedIntervalsSession
import app.fuel.feature.home.UpcomingWorkoutsRepository
import app.fuel.feature.home.savedIntervalsSessions
import app.fuel.feature.session.PlannedWorkoutSource
import app.fuel.feature.session.SessionPrecalculator
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * QA du ticket 045, de bout en bout (appli réelle, `MainScaffold`, Robolectric) : vignette Intervals.icu « Terminée »
 * de l'accueil ⇒ fiche de la séance sur la route `home/record/{id}` (onglet Accueil sélectionné, retour, onglet
 * Accueil, BUG-029 depuis le ressenti, suppression depuis la fiche) ; séance terminée puis réimportée.
 *
 * La source Intervals.icu et le pré-calcul du conteneur sont remplacés (aucun appel réseau).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class HomeRecordNavQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication
    private val sessions get() = app.container.data.sessionRepository

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val workout = PlannedWorkout(
        id = "45000001", name = "Sortie QA 045", category = "WORKOUT", typeLabel = "Ride", sport = Sport.CYCLING,
        start = LocalDateTime.now(), durationMinutes = 90, intensityFactor = 0.72, level = null, ftpWatts = 250,
        plannedWorkJoules = null, distanceKm = null, trainingLoad = null, carbsPerHour = null, missing = emptySet()
    )

    private val doneTile = hasContentDescription("Sortie QA 045", substring = true) and
        hasContentDescription(text(R.string.upcoming_card_done), substring = true)
    private val homeTab = hasText(text(R.string.tab_home)) and isSelectable()
    private val historyTab = hasText(text(R.string.tab_history)) and isSelectable()

    /** Remplace une dépendance `by lazy` du conteneur avant son premier usage (pas d'injection prévue). */
    private fun AppContainer.replace(name: String, value: Any) {
        val field = AppContainer::class.java.getDeclaredField("$name\$delegate")
        field.isAccessible = true
        field.set(this, lazyOf(value))
    }

    private fun linkedSession(status: SessionStatus, externalId: String = workout.id): Long = runBlocking {
        sessions.create(
            LiveFixtures.plannedEntity().copy(
                plannedStartAt = System.currentTimeMillis(),
                status = status,
                origin = SessionOrigin.INTERVALS,
                originExternalId = externalId,
                originName = workout.name
            )
        )
    }

    private fun showHome() {
        val source = object : PlannedWorkoutSource {
            override val connected: Flow<Boolean> = flowOf(true)

            override suspend fun week(): NetworkResult<List<PlannedWorkout>> = NetworkResult.Success(listOf(workout))
        }
        app.container.replace("upcomingWorkouts", UpcomingWorkoutsRepository(source))
        app.container.replace("sessionPrecalculator", SessionPrecalculator())
        composeRule.setContent { FuelTheme { MainScaffold() } }
        waitFor { composeRule.onAllNodes(doneTile).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitFor(condition: () -> Boolean) = composeRule.waitUntil(timeoutMillis = 10_000, condition)

    private fun waitForText(value: String) =
        waitFor { composeRule.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }

    private fun back() = composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }

    private fun openRecordFromTile() {
        composeRule.onNode(doneTile).performClick()
        waitForText(text(R.string.record_title))
    }

    @Test
    fun `finished tile opens the record under the Home tab, back returns to the tile`() {
        linkedSession(SessionStatus.DONE)
        showHome()

        openRecordFromTile()
        composeRule.onNode(homeTab).assertIsSelected()
        composeRule.onNode(historyTab).assertIsNotSelected()

        back()
        waitFor { composeRule.onAllNodes(doneTile).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, composeRule.onAllNodesWithText(text(R.string.record_title)).fetchSemanticsNodes().size)
    }

    @Test
    fun `Home tab from the record returns to home without confirmation`() {
        linkedSession(SessionStatus.DONE)
        showHome()
        openRecordFromTile()

        composeRule.onNode(homeTab).performClick()

        waitFor { composeRule.onAllNodes(doneTile).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, composeRule.onAllNodesWithText(text(R.string.leave_unsaved_title)).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText(text(R.string.record_title)).fetchSemanticsNodes().size)
    }

    @Test
    fun `feedback opened from the home record asks before leaving with unsaved changes (BUG-029)`() {
        linkedSession(SessionStatus.DONE)
        showHome()
        openRecordFromTile()

        // La fiche se charge après son titre : attendre le bouton du ressenti.
        waitFor {
            composeRule.onAllNodes(hasText(text(R.string.record_feedback_add)), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(
            hasText(text(R.string.record_feedback_add)),
            useUnmergedTree = true
        ).performScrollTo().performClick()
        waitForText(text(R.string.feedback_comment))
        composeRule.onNode(homeTab).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.feedback_comment)).performScrollTo().performTextInput("Lourd")

        composeRule.onNode(historyTab).performClick()
        waitForText(text(R.string.leave_unsaved_title))
        // Le formulaire a aussi un « Annuler » : celui de la boîte de dialogue est le dernier.
        composeRule.onAllNodesWithText(text(R.string.leave_unsaved_cancel)).onLast().performClick()
        assertEquals(0, composeRule.onAllNodesWithText(text(R.string.leave_unsaved_title)).fetchSemanticsNodes().size)
        composeRule.onNodeWithText(text(R.string.feedback_comment)).assertExists()

        composeRule.onNode(historyTab).performClick()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_continue)).performClick()
        waitFor { runCatching { composeRule.onNode(historyTab).assertIsSelected() }.isSuccess }
    }

    @Test
    fun `deleting the session from the home record goes back home, the tile loses its status`() {
        val id = linkedSession(SessionStatus.DONE)
        showHome()
        openRecordFromTile()

        waitForText(text(R.string.record_delete))
        composeRule.onNodeWithText(text(R.string.record_delete)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.record_delete_confirm)).performClick()

        waitFor { composeRule.onAllNodesWithText(text(R.string.record_title)).fetchSemanticsNodes().isEmpty() }
        assertNull(runBlocking { sessions.get(id) })
        assertEquals(text(R.string.record_deleted), ShadowToast.getTextOfLatestToast())
        composeRule.onNode(homeTab).assertIsSelected()
        // Plus de séance liée : ni « Terminée » ni « Enregistrée » (calcul ou « À compléter » selon le profil).
        val unlinked = hasContentDescription("Sortie QA 045", substring = true) and
            !hasContentDescription(text(R.string.upcoming_card_done), substring = true) and
            !hasContentDescription(text(R.string.upcoming_card_saved), substring = true)
        waitFor { composeRule.onAllNodes(unlinked).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, composeRule.onAllNodes(doneTile).fetchSemanticsNodes().size)
    }

    @Test
    fun `finished then imported again - the most recent linked session decides the status`() {
        val clock = Clock.systemDefaultZone()
        val finished = linkedSession(SessionStatus.DONE)
        val again = linkedSession(SessionStatus.PLANNED)
        assertEquals(
            SavedIntervalsSession(again, done = false),
            runBlocking { sessions.savedIntervalsSessions(clock).first() }.getValue(workout.id)
        )
        // La nouvelle séance terminée à son tour : « Terminée », fiche de la nouvelle séance (pas de l'ancienne).
        runBlocking { sessions.updateStatus(again, SessionStatus.DONE) }
        assertEquals(
            SavedIntervalsSession(again, done = true),
            runBlocking { sessions.savedIntervalsSessions(clock).first() }.getValue(workout.id)
        )
        // L'ancienne supprimée : sans effet sur la liaison.
        runBlocking { sessions.delete(finished) }
        assertEquals(
            SavedIntervalsSession(again, done = true),
            runBlocking { sessions.savedIntervalsSessions(clock).first() }.getValue(workout.id)
        )
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExists() = assertExists()
}
