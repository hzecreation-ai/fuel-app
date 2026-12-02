package app.fuel.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.feature.home.HomeSessionsFixtures.clock
import app.fuel.feature.home.HomeSessionsFixtures.session
import app.fuel.feature.home.HomeSessionsFixtures.today
import app.fuel.feature.settings.SettingsMenuValues
import app.fuel.feature.settings.SettingsScreen
import app.fuel.ui.theme.FuelTheme
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures du ticket 081 (`docs/captures/081-<avant|apres>-<écran>-<rendu>.png`) : accueil (bloc héros et liste du
 * jour) réglage désactivé (« avant », identique au 082) puis activé (« après »), et menu des Réglages ; en clair, en
 * sombre et police à 200 %, 360 dp de large. Données inventées, horloge fixe. Ignoré sauf si `FUEL_CAPTURES_DIR` est
 * définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1800dp-xxhdpi")
class PlanProductsCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun save(name: String) {
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0, iconName = "FLASK")
    private val drink = ProductSnapshot("Boisson iso", ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0)
    private val salt = ProductSnapshot("Pastille sel", ProductType.SALT_TABLET, carbsG = 0.0, sodiumMg = 250.0)
    private val bar = ProductSnapshot("Barre amande", ProductType.BAR, carbsG = 30.0, iconName = "BAR")

    private val sessions = listOf(
        PlannedSession(
            session(10, today, 10, 0, 180, "Sortie longue"),
            hasPlan = true,
            hasSchedule = true,
            intakeCount = 8,
            plan = listOf(
                PlanPreviewItem("p1", gel, 4.0),
                PlanPreviewItem("p2", drink, 3.0),
                PlanPreviewItem("p3", salt, 2.0)
            )
        ),
        PlannedSession(
            session(11, today, 14, 30, 240, "Brevet 200 km"),
            hasPlan = true,
            plan = listOf(
                PlanPreviewItem("p1", gel, 6.0),
                PlanPreviewItem("p2", drink, 4.0),
                PlanPreviewItem("p3", salt, 3.0),
                PlanPreviewItem("p4", bar, 2.0),
                PlanPreviewItem("p5", gel.copy(name = "Gel caféine"), 1.0),
                PlanPreviewItem("p6", bar.copy(name = "Pâte de fruits"), 2.0),
                PlanPreviewItem("p7", gel.copy(name = "Gel cola"), 0.5)
            )
        ),
        PlannedSession(session(12, today, 19, 0, 45, "Footing"), hasPlan = false)
    )

    private enum class Screen { ACCUEIL, REGLAGES }

    @Test
    fun `home and settings, setting off then on, light, dark and 200 percent font`() {
        val dark = mutableStateOf(false)
        val scale = mutableStateOf(1f)
        val enabled = mutableStateOf(false)
        val screen = mutableStateOf(Screen.ACCUEIL)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale.value)) {
                FuelTheme(darkTheme = dark.value) {
                    Surface {
                        when (screen.value) {
                            Screen.ACCUEIL -> HomeScreen(
                                planned = sessions,
                                agenda = HomeAgenda(sessions = sessions, items = emptyList()),
                                today = today,
                                clock = clock,
                                tab = HomeTab.LIST,
                                onStartSession = {},
                                showPlanProducts = enabled.value
                            )

                            Screen.REGLAGES -> SettingsScreen(
                                onOpenProfile = {},
                                onOpenAbout = {},
                                values = SettingsMenuValues(showPlanProducts = enabled.value)
                            )
                        }
                    }
                }
            }
        }
        Screen.entries.forEach { current ->
            screen.value = current
            listOf("avant" to false, "apres" to true).forEach { (step, on) ->
                enabled.value = on
                listOf(
                    "clair" to (false to 1f),
                    "sombre" to (true to 1f),
                    "200" to (false to 2f)
                ).forEach { (name, mode) ->
                    dark.value = mode.first
                    scale.value = mode.second
                    save("081-$step-${current.name.lowercase()}-$name.png")
                }
            }
        }
    }
}
