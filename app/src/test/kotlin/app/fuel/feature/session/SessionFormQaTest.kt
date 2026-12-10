package app.fuel.feature.session

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionForm
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.WcagContrast
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import app.fuel.testing.waitFor
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LightPalette
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 075 et de BUG-112 (partie « Nouvelle séance / Modifier la séance ») : cas non couverts par
 * `NewSessionBackTest` et `SessionFormJScreenTest`.
 * - modification : quittée sans rien toucher (pas de boîte) ; « Recalculer » non enregistré (boîte au départ de la
 *   saisie, pas au retour du résultat) ; « Mettre à jour la séance » puis retour (pas de boîte) ;
 * - modification : mort du processus avec la boîte ouverte (titre de modification, saisie gardée) ;
 * - retour système sans saisie non intercepté (la navigation le reçoit) ;
 * - chaleur extrême : borne du moteur sur la température écrite une seule fois, sous le champ ;
 * - boîte : deux boutons ≥ 48 dp ; police 200 % sur 360 dp (rendu natif) : formulaire trail en erreur, météo hors
 *   ligne, paire de modification et boîte, aucun mot coupé ni texte rogné ;
 * - contrastes AA des éléments propres au formulaire (bloc météo, champ, erreur, lien Open-Meteo, bloc jaune).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class SessionFormQaTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))
    private var exits = 0

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun newViewModel(savedState: SavedStateHandle = SavedStateHandle(), editSessionId: Long? = null) =
        viewModels.track(
            newSessionViewModel(profiles, sessions, clock, savedState = savedState, editSessionId = editSessionId)
        )

    private fun savedSession(): Long {
        val vm = newViewModel()
        composeRule.waitFor { vm.state.value.form != null }
        vm.edit {
            it.copy(durationHoursText = "1", intensityMode = IntensityMode.LEVEL, level = IntensityLevel.EASY)
        }
        vm.calculate()
        vm.save()
        composeRule.waitFor { vm.state.value.saveStatus == SaveStatus.SAVED }
        return requireNotNull(vm.state.value.savedRecord).id
    }

    private fun showRoute(vm: NewSessionViewModel) {
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = { exits++ }) } }
        composeRule.waitForIdle()
    }

    private fun arrowBack() {
        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.waitForIdle()
    }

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

    private fun typeDuration(hours: String) {
        composeRule.onNodeWithText(text(R.string.session_duration_hours)).performScrollTo()
            .performTextReplacement(hours)
        composeRule.waitForIdle()
    }

    private fun dialogButton(id: Int): SemanticsNodeInteraction =
        composeRule.onNode(hasText(text(id)) and hasAnyAncestor(isDialog()))

    // --- BUG-112 CA3 / CA5 en modification ---

    @Test
    fun `editing a saved session and leaving untouched asks nothing`() {
        val id = savedSession()
        val vm = newViewModel(editSessionId = id)
        showRoute(vm)
        composeRule.waitFor { vm.state.value.form != null }
        composeRule.waitForIdle()

        arrowBack()
        composeRule.onNodeWithText(text(R.string.session_leave_edit_title)).assertDoesNotExist()
        assertEquals(1, exits)
    }

    @Test
    fun `system back on an untouched new session is not intercepted`() {
        val vm = newViewModel()
        val passedThrough = fallbackBack()
        showRoute(vm)
        composeRule.waitFor { vm.state.value.form != null }
        composeRule.waitForIdle()

        systemBack()
        composeRule.onNodeWithText(text(R.string.session_leave_new_title)).assertDoesNotExist()
        assertEquals("le retour passe à la navigation", 1, passedThrough())
        assertEquals(0, exits)
    }

    @Test
    fun `editing, recalculating without updating asks from the form only, updating then leaving asks nothing`() {
        val id = savedSession()
        val vm = newViewModel(editSessionId = id)
        showRoute(vm)
        composeRule.waitFor { vm.state.value.form != null }
        typeDuration("3")

        composeRule.onNodeWithText(text(R.string.session_recalculate)).performClick()
        composeRule.waitFor { vm.state.value.step == SessionStep.RESULT }
        composeRule.waitForIdle()

        // Résultat ⇒ saisie : retour interne, sans boîte.
        arrowBack()
        assertEquals(SessionStep.FORM, vm.state.value.step)
        composeRule.onNodeWithText(text(R.string.session_leave_edit_title)).assertDoesNotExist()

        // Saisie modifiée, non enregistrée : boîte de modification.
        arrowBack()
        composeRule.onNodeWithText(text(R.string.session_leave_edit_title)).assertIsDisplayed()
        dialogButton(R.string.session_leave_stay).performClick()
        assertEquals(0, exits)

        // « Mettre à jour la séance » (sans horaires : pas de confirmation) puis retour : plus rien à perdre.
        composeRule.onNodeWithText(text(R.string.session_recalculate)).performClick()
        composeRule.waitFor { vm.state.value.step == SessionStep.RESULT }
        composeRule.onNodeWithText(text(R.string.result_update)).performClick()
        composeRule.waitFor { vm.state.value.saveStatus == SaveStatus.SAVED }
        composeRule.waitForIdle()
        arrowBack()
        arrowBack()
        composeRule.onNodeWithText(text(R.string.session_leave_edit_title)).assertDoesNotExist()
        assertEquals(1, exits)
        assertEquals(1, runBlocking { sessions.sessions().first() }.size)
        assertEquals(180.0, runBlocking { sessions.get(id) }!!.durationMin.toDouble(), 0.5)
    }

    @Test
    fun `editing, process death with the dialog open restores the edit dialog and the input`() {
        val id = savedSession()
        val handle = SavedStateHandle()
        var vm by mutableStateOf(newViewModel(handle, editSessionId = id))
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { NewSessionRoute(vm, onExit = { exits++ }) } }
        composeRule.waitFor { vm.state.value.form != null }
        typeDuration("4")
        arrowBack()
        composeRule.onNodeWithText(text(R.string.session_leave_edit_title)).assertIsDisplayed()

        val restored = newViewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any?>(it) }), id)
        vm = restored
        tester.emulateSavedInstanceStateRestore()
        composeRule.waitFor { restored.state.value.form != null }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(text(R.string.session_leave_edit_title)).assertIsDisplayed()
        assertEquals("4", restored.state.value.form?.durationHoursText)
        dialogButton(R.string.session_leave_stay).performClick()
        composeRule.onNodeWithText(text(R.string.session_recalculate)).assertIsDisplayed()
        assertEquals(0, exits)
    }

    // --- 075 CA3 : bornes du moteur, chaleur extrême ---

    @Test
    fun `an extreme temperature is refused once, under the temperature field, with no banner`() {
        val vm = newViewModel()
        showRoute(vm)
        composeRule.waitFor { vm.state.value.form != null }
        vm.edit {
            it.copy(durationHoursText = "2", intensityMode = IntensityMode.LEVEL).withManualTemperature("60")
        }
        composeRule.onNodeWithText(text(R.string.session_calculate)).performClick()
        composeRule.waitFor { vm.state.value.engineErrors.isNotEmpty() }
        composeRule.waitForIdle()

        assertEquals(listOf(InputError.TEMPERATURE_OUT_OF_RANGE), vm.state.value.engineErrors)
        val message = InputError.TEMPERATURE_OUT_OF_RANGE.text(RuntimeEnvironment.getApplication().resources)
        assertEquals(1, composeRule.onAllNodesWithText(message, substring = true).fetchSemanticsNodes().size)
        composeRule.onNodeWithText(text(R.string.session_errors_title)).assertDoesNotExist()
        assertEquals(SessionStep.FORM, vm.state.value.step)
        assertTrue(runBlocking { sessions.sessions().first() }.isEmpty())
    }

    // --- Police 200 % sur 360 dp (rendu natif) ---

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

    private val trailWithErrors = SessionForm(
        sport = Sport.TRAIL,
        intensityMode = IntensityMode.LEVEL,
        startTimeText = "25:99",
        durationHoursText = "",
        distanceText = "abc",
        elevationText = "1200",
        temperatureText = "60"
    )

    @Test
    @Config(fontScale = 2.0f, qualifiers = "w360dp-h6000dp-xxhdpi")
    fun `at 200 percent on 360 dp the trail form in error with offline weather keeps every text whole`() {
        val state = NewSessionUiState(
            profile = UserProfile(ftpW = 210),
            form = trailWithErrors,
            pristineForm = trailWithErrors,
            showErrors = true,
            engineErrors = listOf(InputError.TEMPERATURE_OUT_OF_RANGE, InputError.FTP_OUT_OF_RANGE),
            weatherAvailable = true,
            weather = WeatherFetch.Failed(WeatherFailure.NO_NETWORK)
        )
        composeRule.setContent {
            FuelTheme(darkTheme = false) {
                // Séance enregistrée (paire « Supprimer la séance » + action flottante) : le cas le plus chargé.
                SessionFormContent(
                    state = state,
                    onEdit = {},
                    onSport = {},
                    onCalculate = {},
                    onBack = {},
                    onDelete = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.weather_unavailable_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.session_delete)).assertExists()
        composeRule.onNodeWithText(text(R.string.session_errors_title)).assertExists()
        assertEquals("défauts de texte", emptyList<String>(), textDefects())
    }

    @Test
    @Config(fontScale = 2.0f, qualifiers = "w360dp-h800dp-xxhdpi")
    fun `at 200 percent the edit dialog keeps every word whole and both buttons are 48 dp`() {
        val id = savedSession()
        val vm = newViewModel(editSessionId = id)
        showRoute(vm)
        composeRule.waitFor { vm.state.value.form != null }
        typeDuration("4")
        arrowBack()
        composeRule.onNodeWithText(text(R.string.session_leave_edit_title)).assertIsDisplayed()

        assertEquals("défauts de texte", emptyList<String>(), textDefects())
        dialogButton(R.string.session_leave_quit).assertHeightIsAtLeast(48.dp)
        dialogButton(R.string.session_leave_stay).assertHeightIsAtLeast(48.dp)
    }

    // --- Contrastes AA (clair et sombre) ---

    @Test
    fun `form-specific colours keep AA contrast, light and dark`() {
        listOf("clair" to LightPalette, "sombre" to DarkPalette).forEach { (name, p) ->
            fun check(label: String, fg: Color, bg: Color, min: Double) {
                val r = WcagContrast.ratio(fg, bg)
                assertTrue("$name : $label $r", r >= min)
            }
            // Champ (fond surfaceContainerHigh) posé dans le bloc météo (surface) ou sur le fond de l'écran.
            check("valeur saisie", p.onSurface, p.surfaceContainerHigh, WcagContrast.TEXT_AA)
            check("libellé du champ", p.onSurfaceVariant, p.surfaceContainerHigh, WcagContrast.TEXT_AA)
            check("phrase d'erreur sur le fond", p.error, p.background, WcagContrast.TEXT_AA)
            check("phrase d'erreur dans le bloc météo", p.error, p.surfaceContainer, WcagContrast.TEXT_AA)
            check("contour d'erreur sur le fond", p.error, p.background, WcagContrast.NON_TEXT_AA)
            check("contour d'erreur dans le bloc météo", p.error, p.surfaceContainer, WcagContrast.NON_TEXT_AA)
            check("lien Open-Meteo", p.accentText, p.surfaceContainer, WcagContrast.TEXT_AA)
            check("aide / source dans le bloc", p.onSurfaceVariant, p.surfaceContainer, WcagContrast.TEXT_AA)
            check("aide sur le fond (FTP du profil)", p.onSurfaceVariant, p.background, WcagContrast.TEXT_AA)
            check("texte du bloc jaune", p.onSurface, p.belowContainer, WcagContrast.TEXT_AA)
            check("triangle du bloc jaune", p.below, p.belowContainer, WcagContrast.NON_TEXT_AA)
            check("bloc « À corriger »", p.onSurface, p.errorContainer, WcagContrast.TEXT_AA)
            assertNotEquals("$name : le bloc se distingue du fond", p.surfaceContainer, p.background)
        }
    }
}
