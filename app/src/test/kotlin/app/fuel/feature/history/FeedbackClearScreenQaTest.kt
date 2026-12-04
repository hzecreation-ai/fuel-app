package app.fuel.feature.history

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.fuel.R
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.SessionStatus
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
 * QA ticket 104, écran : jamais plus d'une réponse sélectionnée sur l'écran entier après une suite d'appuis ; en
 * modification, retirer toutes les réponses rend « Enregistrer » inactif avec le rappel du 099 ; retirer la digestion
 * d'un ancien ressenti fait revenir la mention de l'ancienne échelle.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h1400dp")
class FeedbackClearScreenQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun record(feedback: FeedbackEntity?): SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            LiveFixtures.session(status = SessionStatus.DONE, startedAt = 0, durationMin = 90)
                .copy(endedAt = 90 * 60_000L),
            emptyList(),
            emptyList(),
            feedback
        ),
        null
    )

    private fun choice(scale: FeedbackScale, value: Int) = composeRule.onNodeWithContentDescription(
        text(R.string.feedback_choice, text(scale.shortNameRes), text(scale.labelRes(value)!!))
    )

    private val selected = SemanticsMatcher("sélectionné") { it.config.getOrNull(SemanticsProperties.Selected) == true }

    private fun show(saved: FeedbackEntity?): () -> FeedbackForm {
        var current = FeedbackForm.of(saved)
        composeRule.setContent {
            var form by remember { mutableStateOf(FeedbackForm.of(saved)) }
            current = form
            FuelTheme {
                FeedbackContent(
                    FeedbackUi(loading = false, record = record(saved), form = form),
                    afterSession = saved == null,
                    actions = FeedbackActions(onSelect = { scale, value -> form = form.choose(scale, value) })
                )
            }
        }
        return { current }
    }

    @Test
    fun `a sequence of taps never leaves more than one answer per question`() {
        val form = show(null)
        val taps = listOf(
            FeedbackScale.EFFORT to 1,
            FeedbackScale.EFFORT to 5,
            FeedbackScale.EFFORT to 5,
            FeedbackScale.EFFORT to 3,
            FeedbackScale.FORM to 2,
            FeedbackScale.FORM to 2,
            FeedbackScale.DIGESTION to 4,
            FeedbackScale.DIGESTION to 1
        )
        taps.forEach { (scale, value) -> choice(scale, value).performScrollTo().performClick() }
        composeRule.waitForIdle()
        assertEquals(FeedbackForm(effort = 3, digestion = 1), form())
        composeRule.onAllNodes(selected).assertCountEquals(2)
        choice(FeedbackScale.EFFORT, 3).assertIsSelected()
        choice(FeedbackScale.DIGESTION, 1).assertIsSelected()
    }

    @Test
    fun `editing, clearing every answer disables saving and shows the reminder`() {
        val form = show(FeedbackEntity(1, effort = 2, form = 5, createdAt = 0))
        choice(FeedbackScale.EFFORT, 2).performScrollTo().performClick()
        choice(FeedbackScale.FORM, 5).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(FeedbackForm(), form())
        composeRule.onAllNodes(selected).assertCountEquals(0)
        composeRule.onNode(hasText(text(R.string.feedback_save)) and hasClickAction()).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.feedback_missing)).assertExists()
    }

    @Test
    fun `clearing the digestion of a legacy feedback shows the old scale again`() {
        show(FeedbackEntity(1, form = 3, digestion = 2, digestiveComfortLegacy = 4, createdAt = 0))
        val legacyNote = hasText(text(R.string.feedback_legacy_comfort, "").substringBefore(":"), substring = true)
        // Digestion répondue : l'ancienne échelle n'est pas montrée.
        composeRule.onAllNodes(legacyNote).assertCountEquals(0)
        choice(FeedbackScale.DIGESTION, 2).performScrollTo().performClick()
        composeRule.onAllNodes(legacyNote).assertCountEquals(1)
    }
}
