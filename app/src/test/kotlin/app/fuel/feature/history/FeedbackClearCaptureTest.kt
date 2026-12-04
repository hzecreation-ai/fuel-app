package app.fuel.feature.history

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import app.fuel.R
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures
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
 * Captures du ticket 104 (`docs/captures/104-*.png`) : écran du ressenti en modification, digestion choisie
 * (`104-avant-retrait-*`) puis retirée d'un second appui (`104-apres-retrait-*`) ; clair et sombre, police à 100 % et
 * 200 %, 360 dp de large. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1600dp-xxhdpi")
class FeedbackClearCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val dark = mutableStateOf(false)
    private val fontScale = mutableFloatStateOf(1f)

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

    private val saved = FeedbackEntity(1, effort = 3, digestion = 2, createdAt = 0)

    private val record: SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            LiveFixtures.session(id = 1, status = SessionStatus.DONE, startedAt = 0, durationMin = 90)
                .copy(endedAt = 90 * 60_000L),
            emptyList(),
            emptyList(),
            saved
        ),
        null
    )

    private fun digestionChoice() = composeRule.onNodeWithContentDescription(
        composeRule.activity.getString(
            R.string.feedback_choice,
            composeRule.activity.getString(R.string.feeling_digestion),
            composeRule.activity.getString(R.string.digestion_2)
        )
    )

    private fun both(name: String) {
        dark.value = false
        save("104-$name-clair.png")
        dark.value = true
        save("104-$name-sombre.png")
    }

    @Test
    fun `feedback before and after clearing an answer`() {
        var form by mutableStateOf(FeedbackForm.of(saved))
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale.floatValue)) {
                FuelTheme(darkTheme = dark.value) {
                    Surface {
                        FeedbackContent(
                            FeedbackUi(loading = false, record = record, form = form),
                            afterSession = false,
                            actions = FeedbackActions(onSelect = { scale, value -> form = form.choose(scale, value) })
                        )
                    }
                }
            }
        }
        for ((scale, label) in listOf(1f to "100", 2f to "200")) {
            form = FeedbackForm.of(saved)
            fontScale.floatValue = scale
            composeRule.waitForIdle()
            digestionChoice().performScrollTo()
            both("avant-retrait-$label")
            // Second appui sur la réponse choisie : retirée.
            digestionChoice().performScrollTo().performClick()
            composeRule.waitForIdle()
            both("apres-retrait-$label")
        }
    }
}
