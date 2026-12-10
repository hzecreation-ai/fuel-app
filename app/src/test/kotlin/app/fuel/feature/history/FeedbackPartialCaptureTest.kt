package app.fuel.feature.history

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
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
 * Captures du ticket 099 (`docs/captures/099-*.png`) : fiche d'une séance au ressenti partiel (effort seul) et
 * formulaire « Séance terminée » avec une seule réponse ; en clair et en sombre, police à 100 % et 200 %, 360 dp de
 * large. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie ; `FUEL_CAPTURES_PREFIX` (« avant » ou « apres ») préfixe les
 * noms.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1600dp-xxhdpi")
class FeedbackPartialCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val prefix: String = System.getenv("FUEL_CAPTURES_PREFIX") ?: "apres"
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

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale.floatValue)) {
                FuelTheme(darkTheme = dark.value) { Surface { content() } }
            }
        }
    }

    /** Clair et sombre, à 100 % et 200 ; [scroll] ramène la partie utile à l'écran après chaque taille de police. */
    private fun all(name: String, scroll: () -> Unit = {}) {
        for ((scale, label) in listOf(1f to "100", 2f to "200")) {
            fontScale.floatValue = scale
            composeRule.waitForIdle()
            scroll()
            dark.value = false
            save("099-$prefix-$name-$label-clair.png")
            dark.value = true
            save("099-$prefix-$name-$label-sombre.png")
        }
    }

    private val record: SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            LiveFixtures.session(id = 1, status = SessionStatus.DONE, startedAt = 0, durationMin = 90)
                .copy(endedAt = 90 * 60_000L),
            emptyList(),
            emptyList(),
            FeedbackEntity(1, effort = 4, createdAt = 0)
        ),
        null
    )

    @Test
    fun `record with a partial feedback`() {
        show { SessionRecordContent(SessionRecordUi(loading = false, record = record)) }
        all("fiche") {
            composeRule.onNodeWithText(composeRule.activity.getString(R.string.record_no_symptoms)).performScrollTo()
        }
    }

    @Test
    fun `feedback form with a single answer`() {
        show {
            FeedbackContent(
                FeedbackUi(loading = false, record = record.copy(feedback = null), form = FeedbackForm(effort = 4)),
                afterSession = true
            )
        }
        all("formulaire")
    }

    /** Formulaire vide : « Enregistrer le ressenti » inactif et message d'aide. */
    @Test
    fun `empty feedback form`() {
        show {
            FeedbackContent(
                FeedbackUi(loading = false, record = record.copy(feedback = null)),
                afterSession = true
            )
        }
        all("formulaire-vide")
    }
}
