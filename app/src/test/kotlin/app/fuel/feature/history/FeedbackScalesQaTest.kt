package app.fuel.feature.history

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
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
 * QA du ticket 034 sur le vrai écran (`FeedbackRoute`, ViewModel, base Room en mémoire) : 4 appuis puis rien
 * d'autre, « Plus tard », modification d'un ancien ressenti (avec mort du processus), cibles à 200 % de police.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp")
class FeedbackScalesQaTest {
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

    private fun viewModel(id: Long, savedState: SavedStateHandle = SavedStateHandle()) =
        viewModels.track(FeedbackViewModel(id, sessions, inMemoryProfileRepository(), savedState, clock))

    /** Vrai écran du ressenti ([FeedbackRoute]) branché sur [vm] ; [onExit] compte les sorties. */
    private fun show(vm: FeedbackViewModel, afterSession: Boolean, onExit: () -> Unit = {}) {
        composeRule.setContent {
            FuelTheme { FeedbackRoute(vm, afterSession = afterSession, onExit = onExit) }
        }
        composeRule.waitUntil(5_000) { vm.state.value.record != null }
    }

    @Test
    fun `four taps (three answers then save) record the feedback and leave the screen`() {
        val id = doneSession()
        val vm = viewModel(id)
        var exits = 0
        show(vm, afterSession = true) { exits++ }

        composeRule.onNodeWithContentDescription(choice(FeedbackScale.EFFORT, 5)).performClick()
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.FORM, 1)).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.DIGESTION, 2)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.feedback_save)).assertIsEnabled().performClick()

        composeRule.waitUntil(5_000) { exits == 1 }
        val saved = runBlocking { sessions.getDetails(id)!!.feedback!! }
        assertEquals(
            FeedbackEntity(id, effort = 5, form = 1, digestion = 2, symptoms = emptySet(), createdAt = now),
            saved
        )
    }

    @Test
    fun `later leaves without saving anything, even after answering`() {
        val id = doneSession()
        val vm = viewModel(id)
        var exits = 0
        show(vm, afterSession = true) { exits++ }
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.EFFORT, 3)).performClick()
        composeRule.onNodeWithText(text(R.string.feedback_later)).assertHeightIsAtLeast(48.dp)
            .performClick()
        // BUG-112 : une réponse a été donnée, « Plus tard » demande confirmation avant de la jeter.
        composeRule.onNodeWithText(text(R.string.feedback_unsaved_leave)).performClick()
        composeRule.waitUntil(5_000) { exits == 1 }
        val details = runBlocking { sessions.getDetails(id)!! }
        assertNull("« Plus tard » n'enregistre rien", details.feedback)
        assertEquals(SessionStatus.DONE, details.session.status)
    }

    @Test
    fun `editing an old feedback after process death keeps the old comfort until a new answer replaces it`() {
        val id = doneSession()
        runBlocking {
            sessions.saveFeedback(
                FeedbackEntity(
                    id,
                    form = 4,
                    digestiveComfortLegacy = 2,
                    symptoms = setOf(Symptom.NAUSEA),
                    comment = "Ancien",
                    createdAt = 42
                )
            )
        }
        val savedState = SavedStateHandle()
        val first = viewModel(id, savedState)
        viewModels.launchInBackground { first.state.collect {} }
        composeRule.waitUntil(5_000) { first.state.value.form.legacyDigestiveComfort == 2 }
        assertEquals(
            FeedbackForm(form = 4, legacyDigestiveComfort = 2, symptoms = setOf(Symptom.NAUSEA), comment = "Ancien"),
            first.state.value.form
        )
        first.select(FeedbackScale.EFFORT, 2)

        // Le système tue le processus : nouveau ViewModel sur le même état sauvegardé.
        val restored = viewModel(id, savedState)
        assertEquals(
            FeedbackForm(
                effort = 2,
                form = 4,
                legacyDigestiveComfort = 2,
                symptoms = setOf(Symptom.NAUSEA),
                comment = "Ancien"
            ),
            restored.state.value.form
        )
        // Rien n'est encore enregistré : l'ancienne valeur reste en base.
        assertEquals(2, runBlocking { sessions.getDetails(id)!!.feedback!!.digestiveComfortLegacy })

        var exits = 0
        show(restored, afterSession = false) { exits++ }
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.EFFORT, 2)).assertIsSelected()
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.FORM, 4)).performScrollTo().assertIsSelected()
        composeRule.onNodeWithText(text(R.string.feedback_legacy_comfort, text(R.string.comfort_2)))
            .performScrollTo()
            .assertExists()
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.DIGESTION, 1)).performScrollTo().performClick()
        // Une réponse donnée : la ligne « ancienne échelle » disparaît.
        composeRule.onNodeWithText(text(R.string.feedback_legacy_comfort, text(R.string.comfort_2)))
            .assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.feedback_save)).performClick()
        composeRule.waitUntil(5_000) { exits == 1 }

        assertEquals(
            FeedbackEntity(
                id,
                effort = 2,
                form = 4,
                digestion = 1,
                digestiveComfortLegacy = null,
                symptoms = setOf(Symptom.NAUSEA),
                comment = "Ancien",
                createdAt = 42
            ),
            runBlocking { sessions.getDetails(id)!!.feedback }
        )
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent font size the tiles stay large enough and save stays reachable`() {
        val id = doneSession()
        val vm = viewModel(id)
        var exits = 0
        show(vm, afterSession = true) { exits++ }
        FeedbackScale.entries.forEach { scale ->
            scale.levels.forEach { value ->
                composeRule.onNodeWithContentDescription(choice(scale, value)).performScrollTo()
                    .assertHeightIsAtLeast(56.dp)
                    .assertWidthIsAtLeast(48.dp)
            }
        }
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.EFFORT, 1)).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.FORM, 3)).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.DIGESTION, 3)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.feedback_save)).assertIsEnabled().performClick()
        composeRule.waitUntil(5_000) { exits == 1 }
        assertEquals(3, runBlocking { sessions.getDetails(id)!!.feedback!!.digestion })
    }
}
