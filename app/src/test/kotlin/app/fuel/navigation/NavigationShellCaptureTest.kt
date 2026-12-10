package app.fuel.navigation

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlannedItem
import app.fuel.feature.products.PRODUCT_LIST_TAG
import app.fuel.testing.LiveFixtures
import app.fuel.testing.RealAppRule
import app.fuel.testing.resetProductionProfile
import app.fuel.testing.useClock
import app.fuel.testing.waitFor
import app.fuel.testing.waitForText
import app.fuel.ui.theme.FuelTheme
import java.io.File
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
 * Captures du ticket 062 (`docs/captures/062-<suffixe>-<variante>-<écran>.png`) : les 4 écrans racines (barre
 * d'onglets), la fin de la liste des produits (rien de caché sous la barre) et un sous-écran (barre du haut, pas de
 * barre d'onglets), en clair, en sombre et avec la police à 200 %. Appli réelle (`MainScaffold`), données d'exemple.
 * Le suffixe vient de `FUEL_CAPTURES_SUFFIX` (« avant », « apres »). Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class NavigationShellCaptureTest {
    @get:Rule(order = 0)
    val realApp = RealAppRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val suffix: String = System.getenv("FUEL_CAPTURES_SUFFIX") ?: "apres"
    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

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
        val file = File(outDir, "062-$suffix-$name.png")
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
            // Action de clic : l'élément amené au plus juste peut être sous la barre flottante (ticket 062).
            .performSemanticsAction(SemanticsActions.OnClick)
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

    private fun capture(variant: String, dark: Boolean, fontScale: Float) {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        seed()
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme(darkTheme = dark) { MainScaffold() }
            }
        }
        val play = hasContentDescription(text(R.string.schedule_start) + " :", substring = true)
        composeRule.waitFor {
            composeRule.onAllNodes(play).fetchSemanticsNodes().isNotEmpty()
        }
        save("$variant-accueil")

        open(text(R.string.tab_history))
        composeRule.waitForText(text(R.string.history_item_no_feedback), substring = true)
        save("$variant-historique")

        open(text(R.string.tab_products))
        composeRule.waitForText(text(R.string.products_intro), substring = true)
        save("$variant-produits")
        repeat(SWIPES) { composeRule.onNodeWithTag(PRODUCT_LIST_TAG).performTouchInput { swipeUp() } }
        save("$variant-produits-fin")

        open(text(R.string.tab_settings))
        composeRule.waitForText(text(R.string.settings_about), substring = true)
        save("$variant-reglages")

        open(text(R.string.settings_about))
        composeRule.waitForText(text(R.string.about_disclaimer_title), substring = true)
        save("$variant-sous-ecran")
    }

    @Test
    fun `light mode`() = capture("clair", dark = false, fontScale = 1f)

    @Test
    fun `dark mode`() = capture("sombre", dark = true, fontScale = 1f)

    @Test
    fun `light mode at 200 percent`() = capture("clair-200", dark = false, fontScale = 2f)

    private companion object {
        /** Assez de glissements pour atteindre la fin de la liste des produits. */
        const val SWIPES = 12
    }
}
