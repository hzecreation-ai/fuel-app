package app.fuel.navigation

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
import app.fuel.domain.SessionPrecalculator
import app.fuel.engine.Sport
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.repository.PlannedWorkoutSource
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.testing.LiveFixtures
import app.fuel.testing.RealAppRule
import app.fuel.testing.TestClocks
import app.fuel.testing.replaceLazy
import app.fuel.testing.waitFor
import app.fuel.testing.waitForText
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * QA du ticket 106, de bout en bout (appli réelle, `MainScaffold`, Robolectric) : fiche d'une séance terminée avec
 * ressenti ⇒ « Modifier » ⇒ « Supprimer le ressenti » ⇒ « Supprimer ». Retour sur la fiche (pas de pile vidée), qui
 * propose « Ajoute ton ressenti » comme une séance jamais renseignée ; la séance reste ; aucun message éphémère
 * (décision du porteur du 04/12/2026, contrairement à « Supprimer la séance » qui affiche « Séance supprimée »).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class FeedbackDeleteNavQaTest {
    @get:Rule(order = 0)
    val realApp = RealAppRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication
    private val sessions get() = app.container.data.sessionRepository

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private val clock: Clock = TestClocks.fixed()

    private val workout = PlannedWorkout(
        id = "10600001", name = "Sortie QA 106", category = "WORKOUT", typeLabel = "Ride", sport = Sport.CYCLING,
        start = LocalDateTime.now(clock), durationMinutes = 90, intensityFactor = 0.72, level = null, ftpWatts = 250,
        plannedWorkJoules = null, distanceKm = null, trainingLoad = null, carbsPerHour = null, missing = emptySet()
    )

    private val doneTile = hasContentDescription("Sortie QA 106", substring = true) and
        hasContentDescription(text(R.string.upcoming_card_done), substring = true)

    private fun unmerged(id: Int) = composeRule.onAllNodes(hasText(text(id)), useUnmergedTree = true)

    @Test
    fun `deleting the feedback returns to the record without feedback, keeps the session, shows no message`() {
        val id = runBlocking {
            sessions.create(
                LiveFixtures.plannedEntity().copy(
                    plannedStartAt = clock.millis(),
                    status = SessionStatus.DONE,
                    origin = SessionOrigin.INTERVALS,
                    originExternalId = workout.id,
                    originName = workout.name
                )
            )
        }
        runBlocking {
            sessions.saveFeedback(FeedbackEntity(id, 2, 3, 1, null, setOf(Symptom.CRAMPS), "Dur", createdAt = 42))
        }
        val source = object : PlannedWorkoutSource {
            override val connected: Flow<Boolean> = flowOf(true)

            override suspend fun week(): NetworkResult<List<PlannedWorkout>> = NetworkResult.Success(listOf(workout))
        }
        app.container.replaceLazy("upcomingWorkouts", UpcomingWorkoutsRepository(source))
        app.container.replaceLazy("clock", clock)
        app.container.replaceLazy("sessionPrecalculator", SessionPrecalculator(clock = clock))
        composeRule.setContent { FuelTheme { MainScaffold() } }
        composeRule.waitFor { composeRule.onAllNodes(doneTile).fetchSemanticsNodes().isNotEmpty() }

        composeRule.onNode(doneTile).performClick()
        composeRule.waitForText(text(R.string.record_title))
        composeRule.waitFor { unmerged(R.string.history_j_feedback_edit_link).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNode(hasText(text(R.string.history_j_feedback_edit_link)), useUnmergedTree = true)
            .performScrollTo().performClick()
        composeRule.waitForText(text(R.string.feedback_delete))

        composeRule.onNodeWithText(text(R.string.feedback_delete)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.feedback_delete_confirm)).performClick()

        // Retour sur la fiche (pas sur l'accueil), qui propose d'ajouter un ressenti.
        composeRule.waitFor { unmerged(R.string.history_j_feedback_add).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, composeRule.onAllNodesWithText(text(R.string.record_title)).fetchSemanticsNodes().size)
        assertEquals(0, unmerged(R.string.history_j_feedback_edit_link).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText(text(R.string.feedback_delete)).fetchSemanticsNodes().size)
        val details = runBlocking { sessions.getDetails(id) }
        assertNotNull("la séance reste", details)
        assertNull("plus de ressenti", details!!.feedback)
        assertEquals(SessionStatus.DONE, details.session.status)
        // Décision du porteur : aucun message après la suppression du ressenti.
        assertNull(ShadowToast.getTextOfLatestToast())
    }
}
