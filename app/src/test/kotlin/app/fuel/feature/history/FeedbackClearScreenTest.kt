package app.fuel.feature.history

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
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
 * Ticket 104 : sur l'écran du ressenti (« Séance terminée » et modification depuis la fiche), toucher deux fois la
 * même réponse la retire ; la réponse choisie reste annoncée « sélectionnée » et son action se lit « Retirer la
 * réponse ». Formulaire redevenu vide : « Enregistrer le ressenti » inactif et rappel du 099. À 100 % et 200 %.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h1400dp")
class FeedbackClearScreenTest {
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

    private fun clearAction(expected: Boolean) = SemanticsMatcher(
        if (expected) "action « Retirer la réponse »" else "sans action « Retirer la réponse »"
    ) {
        (it.config.getOrNull(SemanticsActions.OnClick)?.label == text(R.string.feedback_choice_clear)) == expected
    }

    private val isRadio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

    private fun choice(scale: FeedbackScale, value: Int) = composeRule.onNodeWithContentDescription(
        text(R.string.feedback_choice, text(scale.shortNameRes), text(scale.labelRes(value)!!))
    )

    private val saveButton get() = composeRule.onNode(hasText(text(R.string.feedback_save)) and hasClickAction())

    /** Écran relié à un formulaire tenu comme le ViewModel ([FeedbackForm.choose]) ; renvoie le formulaire courant. */
    private fun show(initial: FeedbackForm, saved: FeedbackEntity?, afterSession: Boolean): () -> FeedbackForm {
        var current = initial
        composeRule.setContent {
            var form by remember { mutableStateOf(initial) }
            current = form
            FuelTheme {
                FeedbackContent(
                    FeedbackUi(loading = false, record = record(saved), form = form),
                    afterSession = afterSession,
                    actions = FeedbackActions(onSelect = { scale, value -> form = form.choose(scale, value) })
                )
            }
        }
        return { current }
    }

    private fun checkDoubleTapClears() {
        val form = show(FeedbackForm(), saved = null, afterSession = true)
        val difficult = choice(FeedbackScale.EFFORT, 4)
        difficult.performScrollTo()
            .assert(isRadio)
            .assertIsNotSelected()
            .assert(clearAction(expected = false))
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
            .performClick()
        difficult.assertIsSelected().assert(clearAction(expected = true))
        saveButton.assertIsEnabled()

        // Une autre réponse remplace la première.
        choice(FeedbackScale.EFFORT, 2).performScrollTo().performClick().assertIsSelected()
        difficult.assertIsNotSelected().assert(clearAction(expected = false))
        assertEquals(2, form().effort)

        // Deuxième appui sur la réponse choisie : retirée, formulaire vide.
        choice(FeedbackScale.EFFORT, 2).performScrollTo().performClick()
        choice(FeedbackScale.EFFORT, 2).assertIsNotSelected().assert(clearAction(expected = false))
        FeedbackScale.EFFORT.levels.forEach { choice(FeedbackScale.EFFORT, it).assertIsNotSelected() }
        assertEquals(FeedbackForm(), form())
        saveButton.assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.feedback_missing)).assertExists()
    }

    @Test
    fun `touching the chosen answer twice clears it`() = checkDoubleTapClears()

    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent touching the chosen answer twice clears it`() = checkDoubleTapClears()

    /** Modification depuis la fiche : la digestion enregistrée se retire ; les autres réponses restent. */
    @Test
    fun `editing a saved feedback can clear one answer`() {
        val saved = FeedbackEntity(1, effort = 3, form = 4, digestion = 2, createdAt = 0)
        val form = show(FeedbackForm.of(saved), saved, afterSession = false)
        val digestion = choice(FeedbackScale.DIGESTION, 2)
        digestion.performScrollTo().assertIsSelected().assert(clearAction(expected = true)).performClick()
        digestion.assertIsNotSelected()
        assertEquals(FeedbackForm(effort = 3, form = 4), form())
        choice(FeedbackScale.EFFORT, 3).assertIsSelected()
        choice(FeedbackScale.FORM, 4).assertIsSelected()
        saveButton.assertIsEnabled()
    }
}
