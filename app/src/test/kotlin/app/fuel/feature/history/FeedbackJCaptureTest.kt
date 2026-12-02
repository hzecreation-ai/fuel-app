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
import androidx.compose.ui.unit.Density
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import java.io.File
import java.time.Instant
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures du ticket 072 (`docs/captures/072-*.png`) : fin de séance (vide et remplie) et ressenti depuis
 * l'historique ; en clair et en sombre, police à 100 % et 200 %, 360 dp de large. Ignoré sauf si `FUEL_CAPTURES_DIR`
 * est définie ; `FUEL_CAPTURES_PREFIX` (« avant » ou « apres ») préfixe les noms. N'utilise que `FeedbackContent`
 * (même signature avant et après le ticket).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1800dp-xxhdpi")
class FeedbackJCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val prefix: String = System.getenv("FUEL_CAPTURES_PREFIX") ?: "apres"
    private val min = 60_000L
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

    private fun all(name: String) {
        for ((scale, label) in listOf(1f to "100", 2f to "200")) {
            fontScale.floatValue = scale
            dark.value = false
            save("072-$prefix-$name-$label-clair.png")
            dark.value = true
            save("072-$prefix-$name-$label-sombre.png")
        }
    }

    private val feedback = FeedbackEntity(
        1,
        effort = 4,
        form = 3,
        digestion = 2,
        symptoms = setOf(Symptom.BLOATING),
        comment = "Barre lourde à 45 min",
        createdAt = 0
    )

    /** Vélo 2 h 30 : glucides en dessous du prévu, eau et sodium comme prévu (même séance que les captures du 071). */
    private fun ride(withFeedback: Boolean): SessionRecord {
        val start = Instant.parse("2026-11-28T08:30:00Z").toEpochMilli()
        val session = LiveFixtures.session(id = 1, status = SessionStatus.DONE, startedAt = start, durationMin = 150)
            .copy(
                plannedStartAt = start,
                endedAt = start + 150 * min,
                origin = SessionOrigin.INTERVALS,
                originName = "Sortie longue Z2",
                targetCarbsGph = 70.0
            )
        val track = HydrationTrack(
            150.0, 10.0, true, false, emptyList(), 1_500.0, 500.0, 83.0, 50.0, 1_000.0, emptyList(), emptyList(), 3
        )
        return HistoryModel.recordOf(
            SessionDetails(
                session,
                emptyList(),
                listOf(
                    LiveFixtures.intake(1, 20, IntakeStatus.TAKEN, label = "Gel citron"),
                    LiveFixtures.intake(2, 45, IntakeStatus.TAKEN, label = "Barre amande", carbs = 40.0),
                    LiveFixtures.intake(3, 70, IntakeStatus.SKIPPED, label = "Gel citron"),
                    LiveFixtures.intake(4, 95, IntakeStatus.TAKEN, label = "Gel caféine"),
                    LiveFixtures.intake(5, 120, IntakeStatus.MISSED, label = "Gel citron")
                ),
                if (withFeedback) feedback else null
            ),
            track
        )
    }

    @Test
    fun `end of session, nothing answered`() {
        show { FeedbackContent(FeedbackUi(loading = false, record = ride(false)), afterSession = true) }
        all("fin-de-seance")
    }

    @Test
    fun `end of session, answered`() {
        val form = FeedbackForm(effort = 4, form = 3, digestion = 2, symptoms = setOf(Symptom.BLOATING))
        show { FeedbackContent(FeedbackUi(loading = false, record = ride(false), form = form), afterSession = true) }
        all("fin-de-seance-rempli")
    }

    @Test
    fun `feedback from the history`() {
        val record = ride(true)
        show {
            FeedbackContent(
                FeedbackUi(loading = false, record = record, form = FeedbackForm.of(feedback)),
                afterSession = false
            )
        }
        all("depuis-historique")
    }
}
