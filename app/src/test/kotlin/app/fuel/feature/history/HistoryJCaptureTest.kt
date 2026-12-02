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
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.Symptom
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.feature.session.ReplanDay
import app.fuel.feature.session.ReplanForm
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import java.io.File
import java.time.Instant
import java.time.LocalDate
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures du ticket 071 (`docs/captures/071-*.png`) : liste, liste vide, filtres sans résultat, fiche terminée, fiche
 * « Pas démarrée », replanification ; en clair et en sombre, police à 100 % et 200 %, 360 dp de large. Ignoré sauf si
 * `FUEL_CAPTURES_DIR` est définie ; `FUEL_CAPTURES_PREFIX` (« avant » ou « apres ») préfixe les noms.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1600dp-xxhdpi")
class HistoryJCaptureTest {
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

    /** Clair et sombre, à 100 % et 200 %. */
    private fun all(name: String) {
        for ((scale, label) in listOf(1f to "100", 2f to "200")) {
            fontScale.floatValue = scale
            dark.value = false
            save("071-$prefix-$name-$label-clair.png")
            dark.value = true
            save("071-$prefix-$name-$label-sombre.png")
        }
    }

    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()

    private fun session(
        id: Long,
        sport: Sport,
        startIso: String,
        durationMin: Int,
        actualMin: Int,
        name: String?,
        status: SessionStatus = SessionStatus.DONE
    ): SessionEntity {
        val start = at(startIso)
        return LiveFixtures.session(id = id, status = status, startedAt = start, durationMin = durationMin).copy(
            sport = sport,
            plannedStartAt = start,
            endedAt = start + actualMin * min,
            origin = if (name != null) SessionOrigin.INTERVALS else SessionOrigin.MANUAL,
            originName = name,
            targetCarbsGph = 70.0,
            startedAt = start.takeIf { status != SessionStatus.PLANNED }
        )
    }

    private fun track(totalMl: Double, carbs: Double, sodium: Double) = HydrationTrack(
        150.0, 10.0, true, false, emptyList(), totalMl, 500.0, 83.0, carbs, sodium, emptyList(), emptyList(), 3
    )

    /** Vélo 2 h 30 : glucides 140 / 190 g (50 g de moins), eau et sodium comme prévu (planche 2, écran 4). */
    private val ride: SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            session(1, Sport.CYCLING, "2026-11-28T08:30:00Z", 150, 150, "Sortie longue Z2"),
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
        track(totalMl = 1_250.0, carbs = 50.0, sodium = 750.0)
    )

    /** Trail plus court que prévu, ancien ressenti. */
    private val trail: SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            session(2, Sport.TRAIL, "2026-11-25T07:00:00Z", 240, 200, null),
            emptyList(),
            listOf(
                LiveFixtures.intake(6, 30, IntakeStatus.TAKEN, label = "Purée de fruits", sessionId = 2),
                LiveFixtures.intake(7, 90, IntakeStatus.TAKEN, label = "Purée de fruits", sessionId = 2)
            ),
            FeedbackEntity(2, form = 3, digestiveComfortLegacy = 4, createdAt = 0)
        ),
        track(totalMl = 1_500.0, carbs = 200.0, sodium = 900.0)
    )

    private val run: SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            session(3, Sport.RUNNING, "2026-11-22T17:00:00Z", 60, 60, "Seuil 3 x 8 min", SessionStatus.PLANNED),
            emptyList(),
            emptyList(),
            null
        ),
        null
    )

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
        all("liste")
    }

    @Test
    fun `empty history`() {
        show { HistoryContent(HistoryUi(loading = false)) }
        all("liste-vide")
    }

    @Test
    fun `filters without result`() {
        show {
            HistoryContent(HistoryUi(loading = false, filters = HistoryFilters(Sport.TRAIL, HistoryPeriod.WEEK)))
        }
        all("filtres-sans-resultat")
    }

    @Test
    fun `done session record`() {
        show { SessionRecordContent(SessionRecordUi(loading = false, record = ride)) }
        all("fiche")
    }

    /** Liste des prises de la fiche à 200 % (BUG-124), défilée jusqu'au pied « Tout marquer « Pris » ». */
    @Test
    fun `intakes of the record at 200 percent`() {
        show { SessionRecordContent(SessionRecordUi(loading = false, record = ride)) }
        fontScale.floatValue = 2f
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.record_mark_all_taken)).performScrollTo()
        dark.value = false
        save("071-$prefix-fiche-prises-200-clair.png")
        dark.value = true
        save("071-$prefix-fiche-prises-200-sombre.png")
    }

    @Test
    fun `shorter session record with an old feedback`() {
        show { SessionRecordContent(SessionRecordUi(loading = false, record = trail)) }
        all("fiche-courte")
    }

    @Test
    fun `not started session record`() {
        show { SessionRecordContent(SessionRecordUi(loading = false, record = run)) }
        all("fiche-pas-demarree")
    }

    @Test
    fun `replan panel`() {
        show {
            SessionRecordContent(
                SessionRecordUi(loading = false, record = run),
                replan = ReplanUi(
                    form = ReplanForm(ReplanDay.TOMORROW, null, "09:30"),
                    today = LocalDate.of(2026, 12, 1)
                )
            )
        }
        all("replanification")
    }
}
