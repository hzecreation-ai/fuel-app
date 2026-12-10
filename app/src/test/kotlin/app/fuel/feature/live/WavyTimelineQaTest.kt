package app.fuel.feature.live

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import app.fuel.R
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.reminders.ReminderPlan
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LiveSessionPalette
import app.fuel.ui.theme.LocalFuelPalette
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 068 : frise d'une ultra de 16 h avec une prise toutes les 15 min (64 perles), perle « en cours » visible
 * malgré le chevauchement, état de la frise stable d'une seconde à l'autre sur une séance courte comme longue.
 * Capture facultative (`FUEL_CAPTURES_DIR`) : `068-qa-ultra-16h-{100,200}.png`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1200dp-xxhdpi")
class WavyTimelineQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val min = 60_000L
    private val ultraMin = 16 * 60

    /** 64 prises toutes les 15 min ; les [answered] premières faites (une sur quatre sautée). */
    private fun ultra(answered: Int) = (1..ultraMin / 15).map { i ->
        val status = when {
            i > answered -> IntakeStatus.PENDING
            i % 4 == 0 -> IntakeStatus.SKIPPED
            else -> IntakeStatus.TAKEN
        }
        LiveFixtures.intake(i.toLong(), 15 * i, status)
    }

    private fun ultraUi(answered: Int) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(startedAt = 0, durationMin = ultraMin, intervalMin = 15)
            .copy(originName = "Ultra 16 h", targetCarbsGph = 90.0, targetSodiumMgph = 500.0),
        intakes = ultra(answered)
    )

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun plural(id: Int, count: Int, vararg args: Any) =
        RuntimeEnvironment.getApplication().resources.getQuantityString(id, count, *args)

    private fun bitmapOfWindow(): Bitmap {
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        return Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    }

    @Test
    fun `ultra of 16 h with an intake every 15 min - 64 pearls, one sentence, current pearl drawn on top`() {
        val ui = ultraUi(answered = 30)
        val now = (30 * 15 + 5) * min
        val state = WavyTimelineModel.of(ui.session!!, ui.intakes, now)
        assertEquals(64, state.total)
        // 30 répondues dont 7 sautées (une sur quatre).
        assertEquals(23, state.done)
        assertEquals(PearlKind.CURRENT, state.pearls[30].kind)

        composeRule.setContent {
            CompositionLocalProvider(LocalFuelPalette provides LiveSessionPalette) {
                FuelTheme(darkTheme = true) {
                    CompositionLocalProvider(LocalFuelPalette provides LiveSessionPalette) {
                        WavyTimeline(state, paused = false, modifier = Modifier.testTag("wave"))
                    }
                }
            }
        }
        val done = plural(R.plurals.live_timeline_done, 23, 23, 64)
        composeRule.onNodeWithContentDescription(text(R.string.live_timeline_next, done, "7:45")).assertExists()

        // La perle « en cours » (20 dp, ambre plein) ne doit pas être recouverte par l'anneau à venir dessiné après
        // elle : 64 perles sur ≈ 340 dp, soit ≈ 5 dp entre deux centres pour des perles de 16 dp.
        val bounds = composeRule.onNodeWithTag("wave").fetchSemanticsNode().boundsInRoot
        val density = composeRule.density.density
        val inset = 10f * density
        val width = bounds.width - 2 * inset
        val cx = bounds.left + inset + width * state.pearls[30].position
        val cy = (bounds.top + bounds.bottom) / 2
        val bitmap = bitmapOfWindow()
        // Un point à 6 dp à droite du centre, dans la perle en cours (rayon 10 dp) mais aussi dans la perle suivante.
        val x = (cx + 6f * density).toInt()
        val y = (cy - 2f * density).toInt()
        val pixel = bitmap.getPixel(x, y)
        assertEquals(
            "la perle en cours est masquée par la perle à venir suivante (pixel ${Integer.toHexString(pixel)})",
            LiveSessionPalette.tertiary.toArgb(),
            pixel
        )
    }

    @Test
    fun `ultra capture at 100 percent (optional)`() = ultraCapture("100")

    @Test
    @Config(qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
    fun `ultra capture at 200 percent (optional)`() = ultraCapture("200")

    private fun ultraCapture(scale: String) {
        val dir = System.getenv("FUEL_CAPTURES_DIR") ?: return
        val ui = ultraUi(answered = 30)
        composeRule.setContent {
            FuelTheme(darkTheme = true) { LiveSessionContent(ui, (30 * 15 + 5) * min, LiveScreenActions()) }
        }
        val file = File(dir, "068-qa-ultra-16h-$scale.png")
        file.parentFile?.mkdirs()
        val bitmap = bitmapOfWindow()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `the timeline state changes at most once per second, short or ultra session, and never in pause (CA5)`() {
        // Séance très courte (10 min) : un pas de 1/1000 = 0,6 s, mais la route n'avance qu'à la seconde.
        listOf(10, 120, ultraMin).forEach { duration ->
            val session = LiveFixtures.session(startedAt = 0, durationMin = duration)
            val intakes = listOf(LiveFixtures.intake(1, duration / 2))
            val states = (0L until 600L).map { s -> WavyTimelineModel.of(session, intakes, s * 1_000) }
            val changes = states.zipWithNext().count { (a, b) -> a != b }
            assertTrue("$duration min : $changes changements en 600 s", changes <= 600)
            if (duration == ultraMin) assertTrue("ultra : $changes changements en 600 s", changes <= 11)
        }
        val paused = LiveFixtures.session(status = SessionStatus.PAUSED, startedAt = 0, pausedAt = 30 * min)
        val intakes = listOf(LiveFixtures.intake(1, 60))
        val frozen = (0L until 120L).map { s -> WavyTimelineModel.of(paused, intakes, 31 * min + s * 1_000) }.toSet()
        assertEquals(1, frozen.size)
        assertEquals("0:15", WavyTimelineModel.formatNext(15 * 60))
        assertEquals("16:00", ReminderPlan.formatSessionTime(ultraMin * min))
    }
}
