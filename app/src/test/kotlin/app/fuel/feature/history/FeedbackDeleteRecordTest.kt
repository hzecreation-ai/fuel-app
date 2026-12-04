package app.fuel.feature.history

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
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
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 106, CA8 (décision du porteur du 04/12/2026) : « Supprimer le ressenti » sur la fiche de la séance, à gauche
 * de « Modifier », visible seulement avec un ressenti ; même boîte que l'écran de modification (titre seul) ;
 * suppression sur place, la fiche repasse à « sans ressenti », sans message ni sortie de la fiche.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h1600dp")
class FeedbackDeleteRecordTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val viewModels = ViewModelTracker()
    private val now = Instant.parse("2026-11-29T14:00:00Z").toEpochMilli()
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

    private fun deleteLink(): SemanticsNodeInteraction =
        composeRule.onNode(hasText(text(R.string.feedback_delete)) and hasClickAction())

    private fun editLink(): SemanticsNodeInteraction =
        composeRule.onNode(hasContentDescription(text(R.string.record_feedback_edit)) and hasClickAction(), true)

    private fun dialogButton(id: Int): SemanticsNodeInteraction =
        composeRule.onNode(hasText(text(id)) and hasAnyAncestor(isDialog()))

    private fun show(feedback: FeedbackEntity?, onDeleteFeedback: () -> Unit = {}) {
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = record(feedback)),
                    SessionRecordActions(onDeleteFeedback = onDeleteFeedback)
                )
            }
        }
    }

    @Test
    fun `no delete link on the record of a session without feedback`() {
        show(feedback = null)
        assertEquals(0, composeRule.onAllNodes(hasText(text(R.string.feedback_delete))).fetchSemanticsNodes().size)
    }

    /** Placement : à gauche de « Modifier », sur la même ligne à 100 % ; cibles ≥ 48 dp. */
    @Test
    fun `delete link sits left of Modifier, 48 dp targets`() {
        show(saved)
        val delete = deleteLink().performScrollTo()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).getUnclippedBoundsInRoot()
        val edit = editLink().assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
        assertTrue("à gauche de « Modifier »", delete.right <= edit.left)
        assertEquals("même ligne", delete.top.value, edit.top.value, 1f)
    }

    /** Police 200 % sur 360 dp : les deux liens passent l'un sous l'autre, entiers, dans l'écran, ≥ 48 dp. */
    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent both links stay whole and inside the screen`() {
        show(saved)
        val delete = deleteLink().performScrollTo()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).getUnclippedBoundsInRoot()
        val edit = editLink().performScrollTo().assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
        assertTrue("dans l'écran (360 dp)", delete.right.value <= 360f && edit.right.value <= 360f)
        assertTrue("empilés ou côte à côte sans chevauchement", delete.right <= edit.left || delete.bottom <= edit.top)
    }

    @Test
    fun `cancelling deletes nothing, confirming asks the deletion once, title only`() {
        var deletes = 0
        show(saved) { deletes++ }
        deleteLink().performScrollTo().performClick()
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
        dialogButton(R.string.feedback_delete_cancel).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(0, deletes)
        assertEquals(
            0,
            composeRule.onAllNodes(hasText(text(R.string.feedback_delete_title))).fetchSemanticsNodes().size
        )

        deleteLink().performClick()
        dialogButton(R.string.feedback_delete_confirm).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, deletes)
    }

    @Test
    fun `the confirmation survives process death without deleting`() {
        var deletes = 0
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = record(saved)),
                    SessionRecordActions(onDeleteFeedback = { deletes++ })
                )
            }
        }
        deleteLink().performScrollTo().performClick()
        restoration.emulateSavedInstanceStateRestore()
        dialogButton(R.string.feedback_delete_confirm).assertExists()
        assertEquals(0, deletes)
    }

    /** Vrai ViewModel et base : suppression sur place, séance gardée, la fiche reste ouverte et propose d'en ajouter un. */
    @Test
    fun `confirming deletes the feedback in place and the record shows no feedback`() {
        val id = runBlocking {
            sessions.create(
                LiveFixtures.session(id = 0, status = SessionStatus.DONE, startedAt = now - 3_600_000L)
                    .copy(plannedStartAt = now - 3_600_000L, endedAt = now)
            )
        }
        runBlocking { sessions.saveFeedback(saved.copy(sessionId = id)) }
        val vm = viewModels.track(SessionRecordViewModel(id, sessions, inMemoryProfileRepository()))
        var deletedSession = 0
        var exits = 0
        composeRule.setContent {
            FuelTheme {
                SessionRecordRoute(vm, onBack = { exits++ }, onFeedback = {}, onDeleted = { deletedSession++ })
            }
        }
        composeRule.waitFor {
            composeRule.onAllNodes(hasText(text(R.string.feedback_delete))).fetchSemanticsNodes().isNotEmpty()
        }

        deleteLink().performScrollTo().performClick()
        dialogButton(R.string.feedback_delete_confirm).performClick()

        composeRule.waitFor {
            composeRule.onAllNodes(hasText(text(R.string.history_j_feedback_add)), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, composeRule.onAllNodes(hasText(text(R.string.feedback_delete))).fetchSemanticsNodes().size)
        val details = runBlocking { sessions.getDetails(id) }
        assertNotNull("la séance reste", details)
        assertNull("plus de ressenti", details!!.feedback)
        assertEquals("la fiche reste ouverte", 0, exits)
        assertEquals("la séance n'est pas supprimée", 0, deletedSession)
    }
}
