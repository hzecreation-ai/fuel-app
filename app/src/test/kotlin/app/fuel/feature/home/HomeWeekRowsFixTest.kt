package app.fuel.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.intervals.WorkoutSegment
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LightPalette
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs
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
 * BUG-137 : profil d'intensité sur la ligne d'une séance de l'appli enregistrée depuis Intervals.icu (CA1, CA2, CA3).
 * BUG-139 : bouton « Démarrer » d'une ligne en triangle seul, sans disque plein (CA1 à CA3). Écran de 360 dp.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class HomeWeekRowsFixTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val zone: ZoneId = ZoneId.systemDefault()

    /** Mercredi 2 décembre 2026, 06:00. */
    private val today: LocalDate = LocalDate.of(2026, 12, 2)
    private val clock: Clock = Clock.fixed(today.atTime(6, 0).atZone(zone).toInstant(), zone)

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun ms(at: LocalDateTime) = at.atZone(zone).toInstant().toEpochMilli()

    private val steps = listOf(
        WorkoutSegment(900.0, 60.0, 60.0),
        WorkoutSegment(600.0, 105.0, 105.0),
        WorkoutSegment(600.0, 55.0, 55.0)
    )

    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0)

    /** Séance du bloc héros (aujourd'hui, sans plan : pas de bouton « Démarrer » dans le héros). */
    private val hero = plannedFixture(1).let {
        it.copy(session = it.session.copy(plannedStartAt = ms(today.atTime(18, 0)), originName = "Héros du jour"))
    }

    /** Séance enregistrée depuis l'événement « e2 » d'Intervals.icu, demain 07:00 ; [ready] : plan et horaires. */
    private fun saved(ready: Boolean = false) = plannedFixture(2).let {
        it.copy(
            session = it.session.copy(
                plannedStartAt = ms(today.plusDays(1).atTime(7, 0)),
                origin = SessionOrigin.INTERVALS,
                originExternalId = "e2",
                originName = "Endurance + Strides 55min"
            ),
            hasPlan = ready,
            hasSchedule = ready,
            plan = if (ready) listOf(PlanPreviewItem("p1", gel, 2.0)) else emptyList()
        )
    }

    private fun event(segments: List<WorkoutSegment>) = UpcomingItem(
        PlannedWorkout(
            "e2", "Endurance + Strides 55min", "WORKOUT", null, Sport.CYCLING,
            today.plusDays(1).atTime(7, 0), 55, null, null, null, null, null, null, null, emptySet(),
            segments = segments
        ),
        savedSessionId = 2,
        needsInput = false
    )

    private fun ui(vararg items: UpcomingItem) =
        UpcomingUi(available = true, connected = true, loaded = true, items = items.toList())

    private fun show(
        planned: List<PlannedSession>,
        upcoming: UpcomingUi,
        dark: Boolean = false,
        fontScale: Float = 1f,
        onStart: (Long) -> Unit = {}
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme(darkTheme = dark) {
                    HomeScreen(
                        planned = planned,
                        upcoming = upcoming,
                        today = today,
                        clock = clock,
                        onStartSession = onStart
                    )
                }
            }
        }
        // Ticket 082 : la liste ne montre que le jour choisi ; les séances vérifiées sont demain.
        composeRule.selectHomeDay(today.plusDays(1), today)
    }

    private val profile = hasContentDescription("profil ", substring = true)

    @Test
    fun `steps of saved sessions come from their Intervals event, none without steps`() {
        val withSteps = event(steps)
        val other = UpcomingItem(withSteps.workout.copy(id = "e3", segments = emptyList()), 3, false)
        val notSaved = UpcomingItem(withSteps.workout.copy(id = "e4"), null, false)

        assertEquals(mapOf(2L to steps), stepsBySavedSession(listOf(withSteps, other, notSaved)))
        assertEquals(emptyMap<Long, List<WorkoutSegment>>(), stepsBySavedSession(emptyList()))
    }

    @Test
    fun `BUG-137 CA1 a saved session from Intervals shows the profile of its steps on its row`() {
        show(listOf(hero, saved()), ui(event(steps)))

        // Une seule ligne pour la séance (pas de doublon Intervals.icu) et son profil, lu comme au 026.
        composeRule.onAllNodes(hasContentDescription("Endurance + Strides 55min", substring = true))
            .assertCountEquals(1)
        composeRule.onAllNodes(profile, useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNode(hasContentDescription("profil zone", substring = true), useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `BUG-137 CA2 no profile on a saved session whose event has no steps, nor on a manual session`() {
        val manual = plannedFixture(3).let {
            it.copy(session = it.session.copy(plannedStartAt = ms(today.plusDays(2).atTime(9, 0))))
        }
        show(listOf(hero, saved(), manual), ui(event(emptyList())))

        composeRule.onAllNodes(profile, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `BUG-137 CA3 the profile stays displayed at 200 percent font on 360 dp`() {
        show(listOf(hero, saved()), ui(event(steps)), fontScale = 2f)

        val chart = composeRule.onNode(profile, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        val bounds = chart.fetchSemanticsNode().boundsInRoot
        assertTrue("profil trop étroit : ${bounds.width}", bounds.width > 100f)
    }

    private val startButton get() = hasContentDescription(text(R.string.schedule_start), substring = true)

    @Test
    fun `BUG-139 CA2 the row play button keeps its action, its label and a 48 dp target`() {
        val started = mutableListOf<Long>()
        show(listOf(hero, saved(ready = true)), ui(event(steps)), onStart = { started += it })

        composeRule.onAllNodes(startButton).assertCountEquals(1)
        composeRule.onNode(startButton)
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
            .performClick()
        assertEquals(listOf(2L), started)
    }

    @Test
    fun `BUG-139 CA1 only the triangle is drawn, no filled disc, in light`() = assertTriangleOnly(dark = false)

    @Test
    fun `BUG-139 CA1 only the triangle is drawn, no filled disc, in dark`() = assertTriangleOnly(dark = true)

    @Test
    fun `BUG-139 CA3 the triangle has at least 3 to 1 against the row, olive in light, lemon in dark`() {
        assertTrue(contrast(LightPalette.accentText, LightPalette.surfaceContainer) >= 3.0)
        assertTrue(contrast(DarkPalette.accentText, DarkPalette.surfaceContainer) >= 3.0)
        // Citron sur blanc interdit (§1) : en clair, le triangle n'est pas le citron.
        assertTrue(LightPalette.accentText != LightPalette.onPrimary)
    }

    /**
     * Rendu du bouton : la couleur du triangle couvre une petite part de la cible (un disque plein de 48 dp en
     * couvrirait plus des trois quarts) et, au-dessus du triangle, dans l'ancien disque, on voit le fond de la ligne.
     */
    private fun assertTriangleOnly(dark: Boolean) {
        val palette: FuelPalette = if (dark) DarkPalette else LightPalette
        show(listOf(hero, saved(ready = true)), ui(event(steps)), dark = dark)
        val node = composeRule.onNode(startButton).performScrollTo().fetchSemanticsNode()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val left = node.positionInWindow.x.toInt()
        val top = node.positionInWindow.y.toInt()
        val width = node.size.width
        val height = node.size.height
        var accent = 0
        for (x in left until left + width) {
            for (y in top until top + height) {
                if (close(bitmap.getPixel(x, y), palette.accentText.toArgb())) accent++
            }
        }
        val share = accent.toDouble() / (width * height)
        assertTrue("triangle absent ($share)", share > 0.01)
        assertTrue("disque plein ? part de la couleur : $share", share < 0.3)
        val above = bitmap.getPixel(left + width / 2, top + height / 5)
        assertTrue("fond de la ligne attendu au-dessus du triangle", close(above, palette.surfaceContainer.toArgb()))
    }

    private fun close(a: Int, b: Int): Boolean = listOf(16, 8, 0).all { shift ->
        abs(((a shr shift) and 0xFF) - ((b shr shift) and 0xFF)) <= TOLERANCE
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return maxOf(la, lb) / minOf(la, lb)
    }

    private companion object {
        const val TOLERANCE = 6
    }
}
