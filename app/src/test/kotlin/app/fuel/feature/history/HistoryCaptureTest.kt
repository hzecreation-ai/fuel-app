package app.fuel.feature.history

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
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
 * Captures du ressenti et de l'historique (`docs/captures/042-*.png`, ticket 042 ; à l'origine 016, puis 034) : formulaire vide et
 * rempli, liste et fiche (ressenti récent et ancien), en clair et en sombre, à 360 dp de large. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1500dp-xxhdpi")
class HistoryCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val min = 60_000L
    private val dark = mutableStateOf(false)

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
        composeRule.setContent { FuelTheme(darkTheme = dark.value) { Surface { content() } } }
    }

    /** Clair puis sombre, même contenu. */
    private fun both(prefix: String) {
        dark.value = false
        save("$prefix-clair.png")
        dark.value = true
        save("$prefix-sombre.png")
    }

    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()

    private fun session(
        id: Long,
        sport: Sport,
        startIso: String,
        durationMin: Int,
        name: String?,
        status: SessionStatus = SessionStatus.DONE
    ): SessionEntity {
        val start = at(startIso)
        return LiveFixtures.session(id = id, status = status, startedAt = start, durationMin = durationMin).copy(
            sport = sport,
            plannedStartAt = start,
            endedAt = start + (durationMin + 5) * min,
            pausedTotalMs = 5 * min,
            origin = if (name != null) SessionOrigin.INTERVALS else SessionOrigin.MANUAL,
            originName = name,
            targetCarbsGph = 70.0,
            startedAt = start.takeIf { status != SessionStatus.PLANNED }
        )
    }

    private val track = HydrationTrack(
        150.0, 10.0, true, false, emptyList(), 1_250.0, 500.0, 83.0, 50.0, 750.0, emptyList(), emptyList(), 3
    )

    private val ride: SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            session(1, Sport.CYCLING, "2026-11-28T08:30:00Z", 150, "Sortie longue Z2"),
            emptyList(),
            listOf(
                LiveFixtures.intake(1, 20, IntakeStatus.TAKEN, label = "Gel citron"),
                LiveFixtures.intake(2, 45, IntakeStatus.TAKEN, label = "Barre amande", carbs = 40.0),
                LiveFixtures.intake(3, 70, IntakeStatus.SKIPPED, label = "Gel citron"),
                LiveFixtures.intake(4, 95, IntakeStatus.TAKEN, label = "Gel caféine"),
                LiveFixtures.intake(5, 120, IntakeStatus.MISSED, label = "Gel citron")
            ),
            FeedbackEntity(
                1,
                effort = 4,
                form = 4,
                digestion = 2,
                symptoms = setOf(Symptom.BLOATING),
                comment = "Barre lourde à 45 min",
                createdAt = 0
            )
        ),
        track
    )

    private val trail: SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            session(2, Sport.TRAIL, "2026-11-25T07:00:00Z", 240, null),
            emptyList(),
            listOf(LiveFixtures.intake(6, 30, IntakeStatus.TAKEN, label = "Purée de fruits", sessionId = 2)),
            // Ressenti saisi avant le ticket 034 : énergie relue comme forme, ancien confort digestif.
            FeedbackEntity(2, form = 3, digestiveComfortLegacy = 4, createdAt = 0)
        ),
        track
    )

    private val run: SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            session(3, Sport.RUNNING, "2026-11-22T17:00:00Z", 60, "Seuil 3 x 8 min", SessionStatus.PLANNED),
            emptyList(),
            emptyList(),
            null
        ),
        null
    )

    @Test
    fun `feedback form after the session, nothing preselected`() {
        show { FeedbackContent(FeedbackUi(loading = false, record = ride.copy(feedback = null)), afterSession = true) }
        both("042-ressenti")
    }

    @Test
    fun `feedback form filled`() {
        show {
            FeedbackContent(
                FeedbackUi(
                    loading = false,
                    record = ride.copy(feedback = null),
                    form = FeedbackForm(effort = 4, form = 4, digestion = 2, symptoms = setOf(Symptom.BLOATING))
                ),
                afterSession = true
            )
        }
        both("042-ressenti-rempli")
    }

    @Test
    fun `history list`() {
        show {
            HistoryContent(
                HistoryUi(
                    loading = false,
                    filters = HistoryFilters(period = HistoryPeriod.MONTH),
                    records = listOf(ride, trail, run)
                )
            )
        }
        both("042-liste")
    }

    @Test
    fun `session record`() {
        show { SessionRecordContent(SessionRecordUi(loading = false, record = ride)) }
        both("042-fiche")
    }

    @Test
    fun `session record with an old feedback`() {
        show { SessionRecordContent(SessionRecordUi(loading = false, record = trail)) }
        both("042-fiche-ancien")
    }
}
