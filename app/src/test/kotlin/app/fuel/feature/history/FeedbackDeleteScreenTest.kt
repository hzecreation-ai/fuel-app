package app.fuel.feature.history

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
import app.fuel.data.repository.SessionRepository
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 106 : « Supprimer le ressenti » seulement en modification d'un ressenti enregistré ; boîte de confirmation
 * « Annuler » / « Supprimer » (BUG-163) qui survit à la mort du processus sans rien supprimer ; après confirmation,
 * ressenti supprimé, séance gardée, retour à l'écran précédent (vrai `FeedbackRoute`, base Room en mémoire).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h1400dp")
class FeedbackDeleteScreenTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val viewModels = ViewModelTracker()
    private val now = Instant.parse("2026-11-29T14:00:00Z").toEpochMilli()
    private val clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneId.of("Europe/Paris"))
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao()) { now }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private val saved = FeedbackEntity(1, 2, 3, 1, null, setOf(Symptom.CRAMPS), "Dur", createdAt = 42)

    private fun record(feedback: FeedbackEntity?): SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            LiveFixtures.session(id = 1, status = SessionStatus.DONE, startedAt = 0, durationMin = 90)
                .copy(endedAt = 90 * 60_000L),
            emptyList(),
            emptyList(),
            feedback
        ),
        null
    )

    private fun deleteButton(): SemanticsNodeInteraction =
        composeRule.onNode(hasText(text(R.string.feedback_delete)) and hasClickAction())

    private fun dialogButton(id: Int): SemanticsNodeInteraction =
        composeRule.onNode(hasText(text(id)) and hasAnyAncestor(isDialog()))

    private fun showContent(feedback: FeedbackEntity?, afterSession: Boolean, onDelete: () -> Unit = {}) {
        composeRule.setContent {
            FuelTheme {
                FeedbackContent(
                    FeedbackUi(loading = false, record = record(feedback), form = FeedbackForm.of(feedback)),
                    afterSession = afterSession,
                    actions = FeedbackActions(onDelete = onDelete)
                )
            }
        }
    }

    /** CA1 : rien à supprimer à la première saisie (fin de séance ou depuis la fiche d'une séance sans ressenti). */
    @Test
    fun `no delete button at first entry`() {
        showContent(feedback = null, afterSession = true)
        deleteButton().assertDoesNotExist()
    }

    @Test
    fun `no delete button from the record of a session without feedback`() {
        showContent(feedback = null, afterSession = false)
        deleteButton().assertDoesNotExist()
    }

    /** CA1 : « Séance terminée » n'est jamais une modification, même si un ressenti existe déjà. */
    @Test
    fun `no delete button on the session done screen even with a saved feedback`() {
        showContent(saved, afterSession = true)
        deleteButton().assertDoesNotExist()
    }

    /** CA1, CA2, CA7 : bouton en modification, cible ≥ 48 dp ; « Annuler » ferme la boîte sans rien supprimer. */
    private fun checkCancelKeepsFeedback() {
        var deletes = 0
        showContent(saved, afterSession = false) { deletes++ }
        deleteButton().performScrollTo()
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithText(text(R.string.feedback_delete_title)).assertExists()
        // Décision du porteur (04/12/2026) : titre seul, sans message ; la boîte ne contient que ces trois textes.
        val dialogTexts = composeRule.onAllNodes(hasAnyAncestor(isDialog()) and hasText("", substring = true))
            .fetchSemanticsNodes()
            .flatMap { it.config.getOrElse(SemanticsProperties.Text) { emptyList() } }
            .map { it.text }
            .toSet()
        assertEquals(
            setOf(
                text(R.string.feedback_delete_title),
                text(R.string.feedback_delete_cancel),
                text(R.string.feedback_delete_confirm)
            ),
            dialogTexts
        )
        dialogButton(R.string.feedback_delete_confirm).assertHeightIsAtLeast(48.dp)
        dialogButton(R.string.feedback_delete_cancel).assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithText(text(R.string.feedback_delete_title)).assertDoesNotExist()
        assertEquals(0, deletes)
    }

    @Test
    fun `cancelling the confirmation deletes nothing`() = checkCancelKeepsFeedback()

    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent cancelling the confirmation deletes nothing`() = checkCancelKeepsFeedback()

    /** CA5 : la boîte est restaurée après la mort du processus, sans rien supprimer ; « Supprimer » agit ensuite. */
    @Test
    fun `the confirmation survives process death without deleting`() {
        var deletes = 0
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            FuelTheme {
                FeedbackContent(
                    FeedbackUi(loading = false, record = record(saved), form = FeedbackForm.of(saved)),
                    afterSession = false,
                    actions = FeedbackActions(onDelete = { deletes++ })
                )
            }
        }
        deleteButton().performScrollTo().performClick()

        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText(text(R.string.feedback_delete_title)).assertExists()
        assertEquals(0, deletes)

        dialogButton(R.string.feedback_delete_confirm).performClick()
        assertEquals(1, deletes)
    }

    /** CA3 : écran réel ; après confirmation, le ressenti disparaît, la séance reste et l'écran se ferme. */
    @Test
    fun `confirming deletes the feedback, keeps the session and goes back`() {
        val id = runBlocking {
            sessions.create(
                LiveFixtures.session(id = 0, status = SessionStatus.DONE, startedAt = now - 3_600_000L)
                    .copy(plannedStartAt = now - 3_600_000L, endedAt = now)
            )
        }
        runBlocking { sessions.saveFeedback(saved.copy(sessionId = id)) }
        val vm = viewModels.track(
            FeedbackViewModel(id, sessions, inMemoryProfileRepository(), SavedStateHandle(), clock)
        )
        var exits = 0
        composeRule.setContent { FuelTheme { FeedbackRoute(vm, afterSession = false, onExit = { exits++ }) } }
        composeRule.waitFor { vm.state.value.editing && vm.state.value.form.canSave }

        deleteButton().performScrollTo().performClick()
        dialogButton(R.string.feedback_delete_confirm).performClick()

        composeRule.waitFor { exits == 1 }
        val details = runBlocking { sessions.getDetails(id) }
        assertNotNull("la séance reste", details)
        assertNull("plus de ressenti", details!!.feedback)
        // Sortie directe : pas de boîte « Quitter sans enregistrer » après la suppression.
        composeRule.onNodeWithText(text(R.string.feedback_unsaved_title)).assertDoesNotExist()
    }
}
