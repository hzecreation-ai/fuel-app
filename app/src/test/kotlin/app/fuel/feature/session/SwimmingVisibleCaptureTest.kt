package app.fuel.feature.session

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.feature.history.HistoryContent
import app.fuel.feature.history.HistoryModel
import app.fuel.feature.history.HistoryUi
import app.fuel.feature.home.HomeActions
import app.fuel.feature.home.HomeScreen
import app.fuel.feature.home.PlannedSession
import app.fuel.feature.home.UpcomingUi
import app.fuel.feature.profile.MainSportSection
import app.fuel.ui.iconRes
import app.fuel.ui.theme.FuelTheme
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures de contrôle du ticket 084-j (`084-j-*.png`) : icône originale de la natation (16, 20, 24 et 48 dp), choix du
 * sport principal (4 tuiles, 2 × 2 à 200 %), accueil et historique avec une natation (variante « Piscine » /
 * « Eau libre »). Clair, sombre, police à 200 %, 360 dp de large ; heures en UTC. Ignoré sauf si `FUEL_CAPTURES_DIR`
 * est définie. Les autres écrans de la natation sont capturés par les tests 084-e à 084-i.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class SwimmingVisibleCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val previousZone: TimeZone = TimeZone.getDefault()
    private val min = 60_000L
    private val plannedStart = Instant.parse("2026-12-10T08:00:00Z").toEpochMilli()
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    private enum class Variant(val tag: String, val dark: Boolean, val fontScale: Float) {
        LIGHT("clair", false, 1f),
        DARK("sombre", true, 1f),
        LIGHT_200("clair-200", false, 2f)
    }

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(previousZone)
    }

    private fun swim(minutes: Double, venue: WaterVenue, feedSupport: Boolean = false): SessionCalculation = (
        SessionCalculator().calculate(
            SessionRequest(
                sport = waterSport,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = minutes,
                level = IntensityLevel.TEMPO,
                bodyMassKg = 70.0,
                waterVenue = venue,
                feedSupport = feedSupport
            )
        ) as SessionOutcome.Success
        ).calculation

    private fun save(name: String) {
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun captureAll(screen: String, content: @Composable () -> Unit) {
        val current = mutableStateOf(Variant.LIGHT)
        composeRule.setContent {
            val variant = current.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, variant.fontScale)) {
                FuelTheme(darkTheme = variant.dark) { Surface { content() } }
            }
        }
        Variant.entries.forEach { variant ->
            current.value = variant
            composeRule.waitForIdle()
            save("084-j-$screen-${variant.tag}.png")
        }
    }

    @Test
    fun `swimming icon at 16, 20, 24 and 48 dp next to the other sports`() = captureAll("icone") {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf(16, 20, 24, 48).forEach { size ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("$size dp", style = MaterialTheme.typography.bodyMedium)
                    Sport.entries.forEach { sport ->
                        Icon(
                            painterResource(sport.iconRes()),
                            contentDescription = null,
                            modifier = Modifier.size(size.dp)
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `main sport choice with swimming`() = captureAll("choix-du-sport") {
        Column(Modifier.padding(16.dp)) { MainSportSection(selected = waterSport, onSelect = {}) }
    }

    @Test
    fun `home with a pool session and an open water session`() {
        val clock = Clock.fixed(Instant.parse("2026-12-09T18:00:00Z"), ZoneOffset.UTC)
        val pool = swim(60.0, WaterVenue.POOL)
        val open = swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true)
        val planned = listOf(
            PlannedSession(
                pool.toSessionEntity(plannedStart - 60 * min, WeatherSource.NONE)
                    .copy(id = 1, originName = "Piscine du matin", status = SessionStatus.PLANNED),
                hasPlan = false,
                nothingDuring = true,
                advice = pool.advice
            ),
            PlannedSession(
                open.toSessionEntity(plannedStart + 24 * 60 * min, WeatherSource.NONE)
                    .copy(id = 2, originName = "Tour du lac", status = SessionStatus.PLANNED),
                hasPlan = false
            )
        )
        captureAll("accueil") {
            HomeScreen(
                planned = planned,
                upcoming = UpcomingUi(),
                actions = HomeActions(onOpen = {}),
                today = LocalDate.of(2026, 12, 9),
                clock = clock,
                onNewSession = {}
            )
        }
    }

    @Test
    fun `history with swimming sessions`() {
        fun record(id: Long, calculation: SessionCalculation, start: Long, name: String) = HistoryModel.recordOf(
            SessionDetails(
                calculation.toSessionEntity(start, WeatherSource.NONE)
                    .copy(
                        id = id,
                        originName = name,
                        status = SessionStatus.DONE,
                        startedAt = start,
                        endedAt =
                            start + calculation.request.durationMinutes!!.toLong() * min
                    ),
                emptyList(),
                emptyList(),
                null
            ),
            null
        )
        val records = listOf(
            record(1, swim(60.0, WaterVenue.POOL), plannedStart - 24 * 60 * min, "Piscine du matin"),
            record(2, swim(90.0, WaterVenue.OPEN_WATER), plannedStart - 3 * 24 * 60 * min, "Lac sans ravito")
        )
        captureAll("historique") { HistoryContent(HistoryUi(loading = false, records = records)) }
    }
}
