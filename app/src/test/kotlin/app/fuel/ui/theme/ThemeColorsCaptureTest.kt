package app.fuel.ui.theme

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.Sport
import app.fuel.feature.session.NewSessionRoute
import app.fuel.feature.session.NewSessionViewModel
import app.fuel.navigation.MainScaffold
import app.fuel.testing.LiveFixtures
import app.fuel.testing.RealAppRule
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import app.fuel.testing.resetProductionProfile
import app.fuel.testing.useClock
import app.fuel.testing.waitFor
import app.fuel.testing.waitForText
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlarmManager

/**
 * Captures du ticket 056 (`docs/captures/056-*.png`) : les écrans représentatifs de l'appli réelle (`MainScaffold`,
 * données d'exemple) en clair et en sombre, pour comparer les couleurs avant et après le thème J. Ignoré sauf si la
 * variable d'environnement `FUEL_CAPTURES_DIR` est définie (dossier de sortie). Noms : `056-<mode>-<écran>.png`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ThemeColorsCaptureTest {
    @get:Rule(order = 0)
    val realApp = RealAppRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
        resetProductionProfile()
    }

    @After
    fun tearDown() {
        if (outDir != null) resetProductionProfile()
    }

    private fun save(name: String) {
        val file = File(outDir, "056-$name.png")
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        // Rendu direct de la vue racine (captureToImage attend une frame que Robolectric ne produit pas ici).
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun open(label: String) {
        composeRule.onAllNodes(hasText(label) and hasClickAction()).onFirst()
            .also { runCatching { it.performScrollTo() } }
            .performClick()
        composeRule.waitForIdle()
    }

    private fun goBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun seed() = runBlocking {
        val sessions = app.container.data.sessionRepository
        val gel = app.container.data.productRepository.products.first().first { it.builtInKey == "generic_gel_25g" }
        // Ticket 090 : horloge de l'appli fixée à midi du jour (aucune séance ne change de jour vers minuit).
        val now = app.container.useClock().millis()
        sessions.create(
            LiveFixtures.plannedEntity().copy(plannedStartAt = now + 3_600_000),
            items = listOf(PlannedItem(gel, 4.0)),
            intakes = LiveFixtures.plannedIntakes(4)
        )
        sessions.create(
            LiveFixtures.plannedEntity().copy(
                status = SessionStatus.DONE,
                plannedStartAt = now - 86_400_000,
                startedAt = now - 86_400_000,
                endedAt = now - 86_400_000 + 7_200_000
            ),
            items = listOf(PlannedItem(gel, 4.0)),
            intakes = LiveFixtures.plannedIntakes(4)
        )
    }

    private fun captureApp(dark: Boolean) {
        val mode = if (dark) "sombre" else "clair"
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        seed()
        composeRule.setContent { FuelTheme(darkTheme = dark) { MainScaffold() } }
        val play = hasContentDescription(text(R.string.schedule_start) + " :", substring = true)
        composeRule.waitFor {
            composeRule.onAllNodes(play).fetchSemanticsNodes().isNotEmpty()
        }
        save("$mode-accueil")

        // Ticket 064 : la séance prête est au bloc héros (« Voir le plan », « Caler les horaires » au menu « ⋮ »).
        open(text(R.string.home_hero_see_plan))
        composeRule.waitForText(text(R.string.fueling_gauges), substring = true)
        save("$mode-ravito")
        goBack()

        composeRule.onAllNodes(
            hasContentDescription(text(R.string.home_hero_more_for, "").trim(), substring = true)
        )
            .onFirst().performClick()
        open(text(R.string.home_hero_schedule))
        save("$mode-horaires")
        goBack()

        // Depuis le 082, le bloc héros et la ligne de « Mes séances » portent tous deux « Démarrer » : le premier suffit.
        composeRule.onAllNodes(play).onFirst().also { runCatching { it.performScrollTo() } }.performClick()
        composeRule.waitForText(text(R.string.live_status_ready), substring = true)
        composeRule.onNodeWithText(text(R.string.live_start)).also { runCatching { it.performScrollTo() } }
            .performClick()
        composeRule.waitForText(text(R.string.live_status_running), substring = true)
        save("$mode-seance-en-cours")
        goBack()

        open(text(R.string.tab_history))
        composeRule.waitForText(text(R.string.history_item_no_feedback), substring = true)
        save("$mode-historique")

        open(text(R.string.tab_products))
        composeRule.waitForText(text(R.string.products_intro), substring = true)
        save("$mode-produits")

        open(text(R.string.tab_settings))
        save("$mode-reglages")
    }

    private fun captureResult(dark: Boolean) {
        val mode = if (dark) "sombre" else "clair"
        val database = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
            // BUG-197 : base fermée après l'arrêt des ViewModels qui la lisent (RealAppRule).
            .also { realApp.closeAfterStop(it::close) }
        val profiles = inMemoryProfileRepository()
        runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) } }
        val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))
        val vm = realApp.track(
            newSessionViewModel(
                profiles,
                SessionRepository(database.sessionDao()),
                clock,
                savedState = SavedStateHandle()
            )
        )
        composeRule.setContent { FuelTheme(darkTheme = dark) { NewSessionRoute(vm, onExit = {}) } }
        composeRule.onNodeWithText(text(R.string.session_duration_hours)).performScrollTo().performTextInput("2")
        composeRule.onNodeWithText(text(R.string.session_if)).performScrollTo().performTextInput("0,75")
        composeRule.onNodeWithText(text(R.string.session_calculate)).performClick()
        composeRule.waitForText(text(R.string.result_save), substring = true)
        save("$mode-resultat")
    }

    @Test
    fun `app screens in light mode`() = captureApp(dark = false)

    @Test
    fun `app screens in dark mode`() = captureApp(dark = true)

    @Test
    fun `result in light mode`() = captureResult(dark = false)

    @Test
    fun `result in dark mode`() = captureResult(dark = true)
}
