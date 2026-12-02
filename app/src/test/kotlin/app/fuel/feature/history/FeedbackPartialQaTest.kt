package app.fuel.feature.history

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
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
 * QA ticket 099 : cas limites du ressenti partiel. CA1 : un symptôme seul ou une note non blanche active
 * « Enregistrer », une note faite d'espaces non ; CA3 : la liste de l'historique affiche la même marque « — » que la
 * fiche (lue « non renseigné »), jamais « Non noté » ; un ancien confort gardé sans réponse à la digestion reste
 * affiché comme tel, pas comme « non renseigné ».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h1400dp")
class FeedbackPartialQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun record(feedback: FeedbackEntity? = null): SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            LiveFixtures.session(status = SessionStatus.DONE, startedAt = 0, durationMin = 90)
                .copy(endedAt = 90 * 60_000L),
            emptyList(),
            emptyList(),
            feedback
        ),
        null
    )

    private fun showForm(initial: FeedbackForm = FeedbackForm()): () -> FeedbackForm {
        var form by mutableStateOf(initial)
        composeRule.setContent {
            FuelTheme {
                FeedbackContent(
                    FeedbackUi(loading = false, record = record(), form = form),
                    afterSession = true,
                    FeedbackActions(
                        onSelect = { scale, value -> form = form.with(scale, value) },
                        onToggleSymptom = { form = form.toggle(it) },
                        onComment = { form = form.copy(comment = it) }
                    )
                )
            }
        }
        return { form }
    }

    private fun save() = composeRule.onNodeWithText(text(R.string.feedback_save))

    @Test
    fun `a symptom alone enables save, unchecking it disables it again`() {
        val form = showForm()
        save().assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.symptom_cramps)).performScrollTo().performClick()
        save().assertIsEnabled()
        composeRule.onNodeWithText(text(R.string.feedback_missing)).assertDoesNotExist()
        assertEquals(FeedbackEntity(1, symptoms = setOf(Symptom.CRAMPS), createdAt = 0), form().toEntity(1, 0))
        composeRule.onNodeWithText(text(R.string.symptom_cramps)).performScrollTo().performClick()
        save().assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.feedback_missing)).assertExists()
    }

    @Test
    fun `a blank note does not enable save, a real note does`() {
        val form = showForm()
        val field = composeRule.onNode(hasSetTextAction())
        field.performScrollTo().performTextReplacement("    ")
        save().assertIsNotEnabled()
        field.performTextReplacement("  Gel trop sucré ")
        save().assertIsEnabled()
        assertEquals(FeedbackEntity(1, comment = "Gel trop sucré", createdAt = 0), form().toEntity(1, 0))
    }

    @Test
    fun `history list shows the same not filled mark as the record`() {
        val partial = record(FeedbackEntity(1, effort = 4, createdAt = 0))
        composeRule.setContent {
            FuelTheme { HistoryContent(HistoryUi(loading = false, records = listOf(partial))) }
        }
        composeRule.onNodeWithContentDescription(
            text(R.string.feeling_value, text(R.string.feeling_effort), text(R.string.effort_4))
        ).assertExists()
        listOf(R.string.feeling_form, R.string.feeling_digestion).forEach { caption ->
            composeRule.onNodeWithContentDescription(
                text(R.string.feeling_value, text(caption), text(R.string.feeling_not_filled))
            ).assertExists()
            composeRule.onNodeWithContentDescription(
                text(R.string.feeling_value, text(caption), text(R.string.feeling_not_rated))
            ).assertDoesNotExist()
        }
    }

    @Test
    fun `an old comfort kept without a digestion answer is still shown, not as not filled`() {
        val kept = FeedbackEntity(1, effort = 2, digestiveComfortLegacy = 4, createdAt = 0)
        composeRule.setContent {
            FuelTheme { HistoryContent(HistoryUi(loading = false, records = listOf(record(kept)))) }
        }
        composeRule.onNodeWithContentDescription(
            text(
                R.string.feeling_value,
                text(R.string.feeling_digestion),
                text(R.string.feeling_legacy_caption, text(R.string.comfort_4))
            )
        ).assertExists()
        composeRule.onNodeWithContentDescription(
            text(R.string.feeling_value, text(R.string.feeling_digestion), text(R.string.feeling_not_filled))
        ).assertDoesNotExist()
    }
}
