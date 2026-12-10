package app.fuel.feature.fueling

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import app.fuel.R
import app.fuel.data.model.SessionStatus
import app.fuel.engine.EngineResult
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.testing.TimelineFixtures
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
 * Captures du ticket 069 (`docs/captures/069-*.png`) : écran « Horaires des prises » d'une sortie vélo de 3 h
 * (fixture du 030), vue Liste, prise choisie sur la frise, avertissements « à recalculer » et lecture seule pendant
 * la séance ; clair, sombre, police à 100 % et 200 % sur 360 dp. Écran haut pour tout voir d'un coup. Ignoré sauf si
 * `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2200dp-xxhdpi")
class ScheduleScreenCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val dark = mutableStateOf(false)
    private val fontScale = mutableFloatStateOf(1f)

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun show(state: ScheduleUiState) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale.floatValue)) {
                FuelTheme(darkTheme = dark.value) { ScheduleContent(state, ScheduleActions()) }
            }
        }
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

    /** Clair et sombre à 100 %, puis clair et sombre à 200 %. */
    private fun saveAll(name: String) {
        for ((scale, label) in listOf(1f to "100", 2f to "200")) {
            fontScale.floatValue = scale
            dark.value = false
            save("069-$name-$label-clair.png")
            dark.value = true
            save("069-$name-$label-sombre.png")
        }
        fontScale.floatValue = 1f
        dark.value = false
    }

    private fun text(id: Int): String = composeRule.activity.getString(id)

    @Test
    fun `list view`() {
        show(TimelineFixtures.state())
        composeRule.onNodeWithText(text(R.string.timeline_view_list)).performScrollTo().performClick()
        saveAll("liste")
    }

    @Test
    fun `intake chosen on the timeline`() {
        show(TimelineFixtures.state())
        composeRule.onNodeWithContentDescription("Prise à 1:00", substring = true).performScrollTo().performClick()
        saveAll("prise-choisie")
    }

    @Test
    fun `schedule to recalculate and engine warning`() {
        val base = TimelineFixtures.state()
        // Plan modifié depuis les derniers horaires (intervalle connu, prises effacées) et une prise déplacée à 0:05.
        val moved = (IntakeScheduler().move(base.schedule!!, 1, 5.0) as EngineResult.Success).value
        show(
            base.copy(
                session = base.session!!.copy(intakeIntervalMin = 20),
                schedule = moved,
                hasSaved = false
            )
        )
        composeRule.onNodeWithText(text(R.string.timeline_view_list)).performScrollTo().performClick()
        saveAll("a-recalculer")
    }

    @Test
    fun `read only during the session`() {
        val base = TimelineFixtures.state(editable = false)
        show(base.copy(session = base.session!!.copy(status = SessionStatus.RUNNING), dirty = false, hasSaved = true))
        composeRule.onNodeWithText(text(R.string.timeline_view_list)).performScrollTo().performClick()
        saveAll("lecture-seule")
    }
}
