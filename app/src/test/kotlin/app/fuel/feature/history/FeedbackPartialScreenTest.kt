package app.fuel.feature.history

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 099 : fiche d'une séance au ressenti partiel. CA3 : une question sans réponse affiche « — » (lue « non
 * renseigné ») ; CA4 : chaque tuile et la carte des symptômes / note ouvrent la modification du ressenti (action
 * « Modifier le ressenti », cible ≥ 48 dp), à 100 % comme à 200 % (tuiles empilées).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h1400dp")
class FeedbackPartialScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun record(feedback: FeedbackEntity): SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            LiveFixtures.session(status = SessionStatus.DONE, startedAt = 0, durationMin = 90)
                .copy(endedAt = 90 * 60_000L),
            emptyList(),
            emptyList(),
            feedback
        ),
        null
    )

    private val editAction = SemanticsMatcher("action « Modifier le ressenti »") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == text(R.string.record_feedback_edit)
    }

    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private fun tile(caption: Int, value: String) =
        composeRule.onNodeWithContentDescription(text(R.string.feeling_value, text(caption), value))

    private fun showRecord(feedback: FeedbackEntity, onFeedback: () -> Unit) {
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = record(feedback)),
                    actions = SessionRecordActions(onFeedback = onFeedback)
                )
            }
        }
    }

    private fun checkPartialRecord() {
        var opened = 0
        showRecord(FeedbackEntity(1, effort = 4, comment = "Chaud", createdAt = 0)) { opened++ }
        val notFilled = text(R.string.feeling_not_filled)
        // CA3 : réponse donnée affichée, questions absentes « non renseigné » (jamais « Non noté » ni une valeur).
        listOf(
            tile(R.string.feeling_effort, text(R.string.effort_4)),
            tile(R.string.feeling_form, notFilled),
            tile(R.string.feeling_digestion, notFilled)
        ).forEach { node ->
            node.performScrollTo()
                .assert(isButton)
                .assert(editAction)
                .assertHeightIsAtLeast(48.dp)
                .assertWidthIsAtLeast(48.dp)
                .performClick()
        }
        assertEquals("chaque tuile ouvre la modification", 3, opened)

        // CA4 : la carte des symptômes et de la note aussi.
        composeRule.onNode(hasText(text(R.string.record_no_symptoms)) and editAction)
            .performScrollTo()
            .assert(isButton)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(4, opened)
    }

    @Test
    fun `unanswered tiles show a dash and every tile opens the feedback`() = checkPartialRecord()

    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent the stacked tiles still open the feedback`() = checkPartialRecord()

    @Test
    fun `a feedback with only a symptom keeps its symptom card clickable`() {
        var opened = 0
        showRecord(FeedbackEntity(1, symptoms = setOf(Symptom.CRAMPS), createdAt = 0)) { opened++ }
        tile(R.string.feeling_effort, text(R.string.feeling_not_filled)).performScrollTo()
        composeRule.onNode(hasText(text(R.string.record_symptoms, text(R.string.symptom_cramps))) and editAction)
            .performScrollTo()
            .performClick()
        assertEquals(1, opened)
    }
}
