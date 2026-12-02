package app.fuel.feature.history

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.WcagContrast
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LightPalette
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/**
 * QA du ticket 072 et de BUG-112 (partie « Ressenti ») : cas non couverts par `FeedbackJScreenTest`.
 * - retour système **sans** saisie : l'écran ne l'intercepte pas (sortie directe) ;
 * - « Annuler » (ressenti ouvert depuis la fiche) : direct sans saisie, boîte avec saisie, base inchangée ;
 * - boîte : textes exacts du tableau de BUG-112, deux boutons ≥ 48 dp, rendu enregistré pour relecture ;
 * - mort du processus (nouveau ViewModel restauré depuis le `SavedStateHandle`) avec la boîte ouverte ;
 * - police à 200 % sur 360 dp (rendu natif) : aucun mot coupé, aucun texte rogné, boîte comprise ;
 * - contrastes AA des choix, du contour et des symptômes, en clair et en sombre.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class FeedbackJQaTest {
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

    private fun viewModel(id: Long, handle: SavedStateHandle = SavedStateHandle()) =
        viewModels.track(FeedbackViewModel(id, sessions, inMemoryProfileRepository(), handle, clock))

    private fun dialogButton(id: Int): SemanticsNodeInteraction =
        composeRule.onNode(hasText(text(id)) and hasAnyAncestor(isDialog()))

    private fun dialogTitle() = composeRule.onNodeWithText(text(R.string.feedback_unsaved_title))

    private fun systemBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    /** Intercepteur posé « sous » l'écran (comme la navigation) : compte les retours que l'écran laisse passer. */
    private fun fallbackBack(): () -> Int {
        var count = 0
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.addCallback(
                object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() {
                        count++
                    }
                }
            )
        }
        return { count }
    }

    // --- BUG-112 CA6 : retour système sans saisie ---

    @Test
    fun `system back without any answer is not intercepted`() {
        val vm = viewModel(doneSession())
        val passedThrough = fallbackBack()
        var exits = 0
        composeRule.setContent { FuelTheme { FeedbackRoute(vm, afterSession = true, onExit = { exits++ }) } }
        composeRule.waitUntil(5_000) { vm.state.value.record != null }
        systemBack()
        dialogTitle().assertDoesNotExist()
        assertEquals("le retour passe à la navigation", 1, passedThrough())

        // Avec une saisie, l'écran le prend et ouvre la boîte ; la navigation ne le voit pas.
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.EFFORT, 3)).performScrollTo().performClick()
        composeRule.waitUntil(5_000) { vm.state.value.hasUnsavedChanges }
        composeRule.waitForIdle()
        systemBack()
        dialogTitle().assertExists()
        assertEquals(1, passedThrough())
        // Retour système avec la boîte ouverte : la boîte se ferme (comme « Annuler »), la saisie reste.
        // (sur le téléphone, le retour va à la fenêtre de la boîte, pas à celle de l'activité)
        composeRule.runOnUiThread {
            (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        dialogTitle().assertDoesNotExist()
        assertEquals(0, exits)
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.EFFORT, 3)).assertIsSelected()
    }

    // --- « Quitter » depuis la fiche (« Annuler » avant BUG-133) ---

    @Test
    fun `cancel from the record leaves directly without change and asks first with one`() {
        val id = doneSession()
        val saved = FeedbackEntity(id, effort = 2, form = 3, digestion = 1, comment = "RAS", createdAt = 42)
        runBlocking { sessions.saveFeedback(saved) }
        val vm = viewModel(id)
        var exits = 0
        composeRule.setContent { FuelTheme { FeedbackRoute(vm, afterSession = false, onExit = { exits++ }) } }
        composeRule.waitUntil(5_000) { vm.state.value.form.effort == 2 && vm.state.value.record != null }
        composeRule.waitForIdle()

        // Pré-rempli, rien de changé : « Quitter » sort directement.
        // BUG-133 : le bouton de l'écran ne porte pas le même mot que le choix « rester » de la boîte.
        assertEquals("Quitter", text(R.string.feedback_cancel))
        assertNotEquals(text(R.string.feedback_unsaved_stay), text(R.string.feedback_cancel))
        composeRule.onNodeWithText(text(R.string.feedback_cancel)).assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitForIdle()
        dialogTitle().assertDoesNotExist()
        assertEquals(1, exits)

        // Un symptôme coché : « Quitter » ⇒ boîte ; « Annuler » de la boîte garde ; son « Quitter » n'écrit rien.
        composeRule.onNodeWithText(text(Symptom.CRAMPS.labelRes())).performScrollTo().performClick()
        composeRule.waitUntil(5_000) { vm.state.value.hasUnsavedChanges }
        composeRule.onNodeWithText(text(R.string.feedback_cancel)).performClick()
        dialogTitle().assertExists()
        dialogButton(R.string.feedback_unsaved_stay).performClick()
        composeRule.waitForIdle()
        dialogTitle().assertDoesNotExist()
        assertEquals(1, exits)
        assertTrue(Symptom.CRAMPS in vm.state.value.form.symptoms)

        composeRule.onNodeWithText(text(R.string.feedback_cancel)).performClick()
        dialogButton(R.string.feedback_unsaved_leave).performClick()
        composeRule.waitUntil(5_000) { exits == 2 }
        assertEquals(saved, runBlocking { sessions.getDetails(id)!!.feedback })
    }

    @Test
    fun `a comment alone is a change worth confirming`() {
        val vm = viewModel(doneSession())
        var exits = 0
        composeRule.setContent { FuelTheme { FeedbackRoute(vm, afterSession = true, onExit = { exits++ }) } }
        composeRule.waitUntil(5_000) { vm.state.value.record != null }
        composeRule.runOnUiThread { vm.setComment("Barre lourde") }
        composeRule.waitUntil(5_000) { vm.state.value.hasUnsavedChanges }
        composeRule.onNodeWithText(text(R.string.feedback_later)).performClick()
        dialogTitle().assertExists()
        assertEquals(0, exits)
    }

    // --- Boîte : textes exacts, cibles, rendu ---

    @Test
    fun `the dialog has the exact BUG-112 texts and two 48 dp buttons`() {
        val vm = viewModel(doneSession())
        composeRule.setContent { FuelTheme { FeedbackRoute(vm, afterSession = true, onExit = {}) } }
        composeRule.waitUntil(5_000) { vm.state.value.record != null }
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.FORM, 2)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.feedback_later)).performClick()

        assertEquals("Quitter sans enregistrer le ressenti ?", text(R.string.feedback_unsaved_title))
        assertEquals("Ce que tu as noté sera perdu.", text(R.string.feedback_unsaved_text))
        assertEquals("Quitter", text(R.string.feedback_unsaved_leave))
        assertEquals("Annuler", text(R.string.feedback_unsaved_stay))
        dialogTitle().assertExists()
        composeRule.onNodeWithText(text(R.string.feedback_unsaved_text)).assertExists()
        dialogButton(R.string.feedback_unsaved_leave).assertHeightIsAtLeast(48.dp)
        dialogButton(R.string.feedback_unsaved_stay).assertHeightIsAtLeast(48.dp)
        saveDialog("072-qa-boite-100.png")
    }

    /** Rendu de la fenêtre de la boîte (relecture visuelle), si `FUEL_QA_DIALOG_DIR` est définie. */
    private fun saveDialog(name: String) {
        val dir = System.getenv("FUEL_QA_DIALOG_DIR") ?: return
        composeRule.waitForIdle()
        val view = ShadowDialog.getLatestDialog()?.window?.decorView ?: return
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(dir, name).also { it.parentFile?.mkdirs() }.outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    // --- BUG-112 CA8 : mort du processus avec la boîte ouverte ---

    @Test
    fun `after process death the dialog and the answers come back`() {
        val id = doneSession()
        val handle = SavedStateHandle()
        var vm by mutableStateOf(viewModel(id, handle))
        var exits = 0
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { FeedbackRoute(vm, afterSession = true, onExit = { exits++ }) } }
        composeRule.waitUntil(5_000) { vm.state.value.record != null }
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.DIGESTION, 3)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.feedback_later)).performClick()
        dialogTitle().assertExists()

        // Processus tué : nouveau ViewModel, nourri seulement de ce que le SavedStateHandle a gardé.
        val restored = SavedStateHandle(handle.keys().associateWith { handle.get<Any?>(it) })
        vm = viewModel(id, restored)
        tester.emulateSavedInstanceStateRestore()
        composeRule.waitUntil(5_000) { vm.state.value.record != null }
        composeRule.waitForIdle()

        dialogTitle().assertExists()
        dialogButton(R.string.feedback_unsaved_stay).performClick()
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.DIGESTION, 3)).assertIsSelected()
        assertEquals(0, exits)
        assertNull(runBlocking { sessions.getDetails(id)!!.feedback })
    }

    // --- Police à 200 % sur 360 dp (rendu natif) ---

    /** Défauts de chaque texte affiché (même règle que `ThemeJTextOverflowQaTest` / `HistoryJQaTest`). */
    private fun textDefects(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        return composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val value = layout.layoutInput.text.text
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: value
            buildList {
                val widest =
                    (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                if (widest > layout.size.width + 1f) add("« $label » : déborde en largeur")
                if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » : déborde en hauteur")
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » : tronqué (…)")
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end in 1 until value.length && value[end - 1].isLetterOrDigit() &&
                        value[end].isLetterOrDigit()
                    ) {
                        add("« $label » : coupé « ${value.substring(0, end)}|${value.substring(end)} »")
                    }
                }
            }
        }
    }

    /** Séance de 2 h 30 avec plan : les trois jauges, prises, symptômes et note (le cas le plus chargé). */
    private fun plannedRide(): SessionRecord {
        val start = Instant.parse("2026-11-28T08:30:00Z").toEpochMilli()
        val session = LiveFixtures.session(id = 1, status = SessionStatus.DONE, startedAt = start, durationMin = 150)
            .copy(plannedStartAt = start, endedAt = start + 150 * min, targetCarbsGph = 70.0)
        val track = HydrationTrack(
            150.0, 10.0, true, false, emptyList(), 1_500.0, 500.0, 83.0, 50.0, 1_000.0, emptyList(), emptyList(), 3
        )
        return HistoryModel.recordOf(
            SessionDetails(
                session,
                emptyList(),
                listOf(
                    LiveFixtures.intake(1, 20, IntakeStatus.TAKEN, label = "Gel citron"),
                    LiveFixtures.intake(2, 45, IntakeStatus.SKIPPED, label = "Barre amande", carbs = 40.0)
                ),
                null
            ),
            track
        )
    }

    @Test
    @Config(fontScale = 2.0f, qualifiers = "w360dp-h4000dp-xxhdpi")
    fun `at 200 percent on 360 dp no text of the screen is cut or clipped`() {
        var form by mutableStateOf(FeedbackForm(effort = 4, symptoms = setOf(Symptom.NAUSEA), comment = "Barre"))
        composeRule.setContent {
            FuelTheme(darkTheme = false) {
                Surface {
                    FeedbackContent(
                        FeedbackUi(loading = false, record = plannedRide(), form = form),
                        afterSession = true,
                        FeedbackActions(onSelect = { scale, value -> form = form.with(scale, value) })
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals("défauts de texte", emptyList<String>(), textDefects())
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent the dialog keeps every word whole`() {
        val vm = viewModel(doneSession())
        composeRule.setContent { FuelTheme { FeedbackRoute(vm, afterSession = true, onExit = {}) } }
        composeRule.waitUntil(5_000) { vm.state.value.record != null }
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.FORM, 2)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.feedback_later)).performClick()
        dialogTitle().assertExists()
        assertEquals("défauts de texte", emptyList<String>(), textDefects())
        dialogButton(R.string.feedback_unsaved_leave).assertHeightIsAtLeast(48.dp)
        dialogButton(R.string.feedback_unsaved_stay).assertHeightIsAtLeast(48.dp)
        saveDialog("072-qa-boite-200.png")
    }

    // --- Contrastes AA (clair et sombre) ---

    @Test
    fun `choices, outline and symptoms keep AA contrast, light and dark`() {
        listOf("clair" to LightPalette, "sombre" to DarkPalette).forEach { (name, p) ->
            val idle = WcagContrast.ratio(p.onSurface, p.surfaceContainerHigh)
            val selected = WcagContrast.ratio(p.onContainerAccent, p.primaryContainer)
            val outlineOnBlock = WcagContrast.ratio(p.primary, p.surfaceContainer)
            val hint = WcagContrast.ratio(p.onSurfaceVariant, p.surfaceContainer)
            val reminder = WcagContrast.ratio(p.onSurfaceVariant, p.background)
            assertTrue("$name : choix non choisi $idle", idle >= WcagContrast.TEXT_AA)
            assertTrue("$name : choix choisi $selected", selected >= WcagContrast.TEXT_AA)
            assertTrue("$name : contour sur le bloc $outlineOnBlock", outlineOnBlock >= WcagContrast.NON_TEXT_AA)
            assertTrue("$name : repère sous la question $hint", hint >= WcagContrast.TEXT_AA)
            assertTrue("$name : rappel « Réponds aux 3 questions » $reminder", reminder >= WcagContrast.TEXT_AA)
            assertFalse("$name : le choisi se distingue du non choisi", p.primaryContainer == p.surfaceContainerHigh)
        }
    }
}
