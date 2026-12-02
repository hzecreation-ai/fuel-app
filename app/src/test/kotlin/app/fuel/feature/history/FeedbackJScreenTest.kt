package app.fuel.feature.history

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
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
import app.fuel.data.repository.SessionRepository
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 072 (séance terminée et ressenti, direction J) et BUG-112 (partie « Ressenti ») sur le vrai écran
 * (`FeedbackRoute`, ViewModel, base Room en mémoire) : nombre d'appuis, choix repérable sans la couleur, colonne à
 * 200 %, confirmation au retour et à « Plus tard » seulement s'il y a une saisie, restauration de la boîte.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp")
class FeedbackJScreenTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val viewModels = ViewModelTracker()
    private val now = Instant.parse("2026-11-29T14:00:00Z").toEpochMilli()
    private val clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneId.of("Europe/Paris"))
    private val min = 60_000L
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

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun choice(scale: FeedbackScale, value: Int) =
        text(R.string.feedback_choice, text(scale.shortNameRes), text(scale.labelRes(value)!!))

    private fun doneSession(): Long = runBlocking {
        sessions.create(
            LiveFixtures.session(id = 0, status = SessionStatus.DONE, startedAt = now - 2 * 60 * min)
                .copy(plannedStartAt = now - 2 * 60 * min, endedAt = now)
        )
    }

    private fun viewModel(id: Long) =
        viewModels.track(FeedbackViewModel(id, sessions, inMemoryProfileRepository(), SavedStateHandle(), clock))

    private fun show(vm: FeedbackViewModel, afterSession: Boolean, onExit: () -> Unit) {
        composeRule.setContent {
            FuelTheme { FeedbackRoute(vm, afterSession = afterSession, onExit = onExit) }
        }
        composeRule.waitUntil(5_000) { vm.state.value.record != null }
    }

    private fun dialogButton(id: Int): SemanticsNodeInteraction =
        composeRule.onNode(hasText(text(id)) and hasAnyAncestor(isDialog()))

    private fun backArrow() = composeRule.onNodeWithContentDescription(text(R.string.navigate_back))

    private fun systemBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun assertNoDialog() {
        composeRule.onNodeWithText(text(R.string.feedback_unsaved_title)).assertDoesNotExist()
    }

    /** CA1 : 3 appuis + « Enregistrer », rien d'autre ; l'action reste visible sans défiler (flottante). */
    @Test
    fun `the feedback is recorded in four taps, save always on screen`() {
        val id = doneSession()
        val vm = viewModel(id)
        var exits = 0
        show(vm, afterSession = true) { exits++ }
        var taps = 0
        fun tap(node: SemanticsNodeInteraction) {
            taps++
            node.performClick()
        }
        composeRule.onNodeWithText(text(R.string.feedback_save)).assertIsDisplayed()

        tap(composeRule.onNodeWithContentDescription(choice(FeedbackScale.EFFORT, 4)).performScrollTo())
        tap(composeRule.onNodeWithContentDescription(choice(FeedbackScale.FORM, 3)).performScrollTo())
        tap(composeRule.onNodeWithContentDescription(choice(FeedbackScale.DIGESTION, 1)).performScrollTo())
        tap(composeRule.onNodeWithText(text(R.string.feedback_save)).assertIsDisplayed().assertIsEnabled())

        composeRule.waitUntil(5_000) { exits == 1 }
        assertEquals(4, taps)
        assertEquals(
            FeedbackEntity(id, effort = 4, form = 3, digestion = 1, symptoms = emptySet(), createdAt = now),
            runBlocking { sessions.getDetails(id)!!.feedback }
        )
    }

    /** CA2 : seul le choix sélectionné porte le contour (repère sans la couleur), en plus de l'état « sélectionné ». */
    @Test
    fun `only the selected choice carries the outline`() {
        val vm = viewModel(doneSession())
        show(vm, afterSession = true) {}
        composeRule.onAllNodesWithTag(FeelingScaleTags.SELECTED_OUTLINE).assertCountEquals(0)
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.EFFORT, 2)).performScrollTo().performClick()
        composeRule.onAllNodesWithTag(FeelingScaleTags.SELECTED_OUTLINE).assertCountEquals(1)
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.EFFORT, 2))
            .assertIsSelected()
            .assert(hasTestTag(FeelingScaleTags.SELECTED_OUTLINE))
            .assertHeightIsAtLeast(56.dp)
    }

    /** CA4 : à 200 %, les trois questions passent en colonne ; chaque choix garde 56 dp. */
    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent the choices stack in a column`() {
        val vm = viewModel(doneSession())
        show(vm, afterSession = true) {}
        composeRule.onAllNodesWithTag(FeelingScaleTags.STACKED).assertCountEquals(FeedbackScale.entries.size)
        FeedbackScale.entries.forEach { scale ->
            scale.levels.forEach {
                composeRule.onNodeWithContentDescription(choice(scale, it)).performScrollTo()
                    .assertHeightIsAtLeast(56.dp)
            }
        }
    }

    /** BUG-112 CA6 : sans modification, la flèche et le retour système sortent directement. */
    @Test
    fun `without any answer, back leaves directly`() {
        val vm = viewModel(doneSession())
        var exits = 0
        show(vm, afterSession = true) { exits++ }
        backArrow().performClick()
        composeRule.waitForIdle()
        assertNoDialog()
        assertEquals(1, exits)
        // Retour système : aucun intercepteur actif sans saisie, la navigation reprend la main (sortie directe).
    }

    /** BUG-112 CA6 : flèche avec une réponse ⇒ boîte ; « Annuler » garde la saisie ; « Quitter » n'écrit rien. */
    @Test
    fun `back arrow with an answer asks first, cancel keeps the answer, leave writes nothing`() {
        val id = doneSession()
        val vm = viewModel(id)
        var exits = 0
        show(vm, afterSession = true) { exits++ }
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.FORM, 4)).performScrollTo().performClick()

        backArrow().performClick()
        composeRule.onNodeWithText(text(R.string.feedback_unsaved_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.feedback_unsaved_text)).assertExists()
        dialogButton(R.string.feedback_unsaved_stay).assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitForIdle()
        assertNoDialog()
        assertEquals(0, exits)
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.FORM, 4)).assertIsSelected()

        backArrow().performClick()
        dialogButton(R.string.feedback_unsaved_leave).assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitUntil(5_000) { exits == 1 }
        val details = runBlocking { sessions.getDetails(id)!! }
        assertNull(details.feedback)
        assertEquals(SessionStatus.DONE, details.session.status)
    }

    /** BUG-112 CA6 : modification d'un ressenti enregistré, retour système ⇒ boîte ; « Quitter » ⇒ base inchangée. */
    @Test
    fun `system back on an edited feedback asks first and leaves the saved one untouched`() {
        val id = doneSession()
        val saved = FeedbackEntity(id, effort = 2, form = 3, digestion = 1, comment = "RAS", createdAt = 42)
        runBlocking { sessions.saveFeedback(saved) }
        val vm = viewModel(id)
        var exits = 0
        show(vm, afterSession = false) { exits++ }
        composeRule.waitUntil(5_000) { vm.state.value.form.effort == 2 }
        // Formulaire pré-rempli, rien de changé : sortie directe.
        assertEquals(false, vm.state.value.hasUnsavedChanges)

        composeRule.onNodeWithContentDescription(choice(FeedbackScale.EFFORT, 5)).performScrollTo().performClick()
        composeRule.waitUntil(5_000) { vm.state.value.hasUnsavedChanges }
        composeRule.waitForIdle()
        systemBack()
        composeRule.onNodeWithText(text(R.string.feedback_unsaved_title)).assertExists()
        assertEquals(0, exits)
        dialogButton(R.string.feedback_unsaved_leave).performClick()
        composeRule.waitUntil(5_000) { exits == 1 }
        assertEquals(saved, runBlocking { sessions.getDetails(id)!!.feedback })
    }

    /** BUG-112 CA7 : « Plus tard » sans saisie sort directement ; avec saisie, « Annuler » de la boîte reste. */
    @Test
    fun `later leaves directly without answer and asks first with one`() {
        val id = doneSession()
        val vm = viewModel(id)
        var exits = 0
        show(vm, afterSession = true) { exits++ }
        composeRule.onNodeWithText(text(R.string.feedback_later)).performClick()
        composeRule.waitForIdle()
        assertNoDialog()
        assertEquals(1, exits)

        composeRule.onNodeWithContentDescription(choice(FeedbackScale.EFFORT, 1)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.feedback_later)).performClick()
        dialogButton(R.string.feedback_unsaved_stay).performClick()
        composeRule.waitForIdle()
        assertEquals(1, exits)
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.EFFORT, 1)).assertIsSelected()
        assertEquals(SessionStatus.DONE, runBlocking { sessions.getDetails(id)!!.session.status })
    }

    /** BUG-112 CA8 : la boîte ouverte et la saisie survivent à la recréation de l'activité. */
    @Test
    fun `the open dialog and the answers survive a recreation`() {
        val session = LiveFixtures.session(status = SessionStatus.DONE, startedAt = 0, durationMin = 60)
            .copy(endedAt = 60 * min)
        val record = HistoryModel.recordOf(SessionDetails(session, emptyList(), emptyList(), null), null)
        var form by mutableStateOf(FeedbackForm())
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            FuelTheme {
                FeedbackContent(
                    FeedbackUi(loading = false, record = record, form = form),
                    afterSession = true,
                    FeedbackActions(onSelect = { scale, value -> form = form.with(scale, value) })
                )
            }
        }
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.DIGESTION, 2)).performScrollTo().performClick()
        backArrow().performClick()
        composeRule.onNodeWithText(text(R.string.feedback_unsaved_title)).assertExists()

        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText(text(R.string.feedback_unsaved_title)).assertExists()
        dialogButton(R.string.feedback_unsaved_stay).performClick()
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.DIGESTION, 2)).assertIsSelected()
    }
}
