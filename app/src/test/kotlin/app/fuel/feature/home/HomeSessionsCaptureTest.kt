package app.fuel.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import app.fuel.feature.home.HomeSessionsFixtures.agenda
import app.fuel.feature.home.HomeSessionsFixtures.clock
import app.fuel.feature.home.HomeSessionsFixtures.detailed
import app.fuel.feature.home.HomeSessionsFixtures.planned
import app.fuel.feature.home.HomeSessionsFixtures.saturday
import app.fuel.feature.home.HomeSessionsFixtures.today
import app.fuel.feature.home.HomeSessionsFixtures.upcoming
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
 * Captures du ticket 082 (`docs/captures/082-apres-<écran>-<rendu>.png`), écrans de la maquette : Liste
 * d'aujourd'hui, Liste d'un jour vide, Calendrier, Calendrier avec vendredi touché, détail d'une séance Intervals.icu ;
 * en clair, en sombre et police à 200 %, 360 dp de large (fenêtre haute pour tout montrer). Données inventées
 * ([HomeSessionsFixtures]), horloge fixe. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2000dp-xxhdpi")
class HomeSessionsCaptureTest {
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

    @Composable
    private fun Home(tab: HomeTab) {
        HomeScreen(
            planned = planned,
            upcoming = upcoming,
            agenda = agenda,
            today = today,
            clock = clock,
            tab = tab,
            onNewSession = {},
            onStartSession = {}
        )
    }

    private enum class Screen { LISTE, LISTE_VIDE, CALENDRIER, CALENDRIER_VENDREDI, DETAIL }

    @Test
    fun `screens of the mock-up in light, dark and 200 percent font`() {
        val dark = mutableStateOf(false)
        val scale = mutableStateOf(1f)
        val screen = mutableStateOf(Screen.LISTE)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale.value)) {
                FuelTheme(darkTheme = dark.value) {
                    Surface {
                        when (screen.value) {
                            Screen.LISTE, Screen.LISTE_VIDE -> Home(HomeTab.LIST)

                            Screen.CALENDRIER, Screen.CALENDRIER_VENDREDI -> Home(HomeTab.CALENDAR)

                            Screen.DETAIL -> IntervalsWorkoutDetailScreen(
                                IntervalsDetailUi(UpcomingItem(detailed, null, false), loading = false),
                                today,
                                onBack = {},
                                onAction = {}
                            )
                        }
                    }
                }
            }
        }
        Screen.entries.forEach { current ->
            screen.value = current
            listOf("clair" to (false to 1f), "sombre" to (true to 1f), "200" to (false to 2f)).forEach { (name, mode) ->
                dark.value = mode.first
                scale.value = mode.second
                composeRule.waitForIdle()
                when (current) {
                    Screen.LISTE_VIDE -> composeRule.selectHomeDay(saturday, today)

                    Screen.CALENDRIER_VENDREDI ->
                        composeRule.onNodeWithContentDescription("vendredi 4 décembre", substring = true).performClick()

                    else -> Unit
                }
                save("082-apres-${current.name.lowercase().replace('_', '-')}-$name.png")
            }
        }
    }
}
