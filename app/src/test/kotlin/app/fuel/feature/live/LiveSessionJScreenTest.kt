package app.fuel.feature.live

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.fuel.R
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTextStyles
import app.fuel.ui.theme.FuelTheme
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
 * Ticket 067 : chiffres géants et actions de la séance en cours J, sur 360 dp avec la vraie police (graphisme natif).
 * CA1 : tailles des chiffres et aucun débordement ; CA2 : « Pris » / « Sauté » fixes à l'appui ; CA5 : aucune
 * animation continue.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1600dp-xxhdpi")
class LiveSessionJScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val min = 60_000L

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0, iconName = "FLASK")

    private fun ui(vararg statuses: IntakeStatus, durationMin: Int = 600) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(status = SessionStatus.RUNNING, startedAt = 0, durationMin = durationMin)
            .copy(originName = "Sortie longue Z2"),
        intakes = listOf(20, 40, 60, 80).mapIndexed { index, offset ->
            LiveFixtures.intake(index + 1L, offset, statuses.getOrElse(index) { IntakeStatus.PENDING }, "Gel citron")
                .copy(sessionItemId = 7, waterMl = 150.0)
        },
        products = mapOf(7L to gel)
    )

    private fun show(ui: LiveSessionUi, now: Long) {
        composeRule.setContent { FuelTheme(darkTheme = false) { LiveSessionContent(ui, now, LiveScreenActions()) } }
        composeRule.waitForIdle()
    }

    /**
     * Taille réellement dessinée (après réduction automatique), en sp, et bornes du texte. `layoutInput.style` garde
     * la taille demandée : on la déduit de la largeur dessinée rapportée à celle du même texte mesuré à [style].
     */
    private fun figure(value: String, style: TextStyle): Pair<Float, Rect> {
        val node = composeRule.onNodeWithText(value).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        val layout = results.single()
        assertEquals("« $value » sur une ligne", 1, layout.lineCount)
        val widest = layout.getLineRight(0) - layout.getLineLeft(0)
        assertTrue("« $value » déborde ($widest px pour ${layout.size.width})", widest <= layout.size.width + 1f)
        val context = composeRule.activity
        val measurer = TextMeasurer(createFontFamilyResolver(context), Density(context), LayoutDirection.Ltr)
        val reference = measurer.measure(value, style, softWrap = false, maxLines = 1)
        val referenceWidth = reference.getLineRight(0) - reference.getLineLeft(0)
        return style.fontSize.value * widest / referenceWidth to node.boundsInRoot
    }

    private fun assertInside(value: String, bounds: Rect) {
        val root = composeRule.onNodeWithTag(LIVE_ROOT_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("« $value » touche le bord gauche : $bounds", bounds.left > root.left)
        assertTrue("« $value » touche le bord droit : $bounds / $root", bounds.right < root.right)
    }

    @Test
    fun `CA1 - chrono at least 64 sp on 360 dp, inside the edges`() {
        // 9:59:30 de séance (le chrono le plus large), prochaine prise à 10:00 : compte à rebours 0:30.
        show(ui(IntakeStatus.TAKEN, IntakeStatus.TAKEN, IntakeStatus.TAKEN), (9 * 60 + 59) * min + 30_000)
        val (chrono, chronoBounds) = figure("9:59:30", FuelTextStyles().displayChrono)
        assertTrue("chrono à $chrono sp", chrono >= 64f)
        assertInside("9:59:30", chronoBounds)
    }

    @Test
    fun `CA1 - countdown at least 56 sp on 360 dp, inside the edges`() {
        show(ui(IntakeStatus.FIRED), 41 * min + 10_000)
        val (countdown, countdownBounds) = figure("−21:10", FuelTextStyles().displayCountdown)
        assertTrue("compte à rebours à $countdown sp", countdown >= 56f)
        assertInside("−21:10", countdownBounds)
    }

    @Test
    fun `CA1 - an overdue beyond one hour shrinks but never below 48 sp`() {
        show(ui(IntakeStatus.FIRED), 85 * min)
        val (countdown, bounds) = figure("−1:05:00", FuelTextStyles().displayCountdown)
        assertTrue("compte à rebours à $countdown sp", countdown >= 48f)
        assertTrue("compte à rebours non réduit : $countdown sp", countdown < 70f)
        assertInside("−1:05:00", bounds)
    }

    @Test
    fun `CA2 - taken and skipped keep their size and place while pressed`() {
        show(ui(IntakeStatus.FIRED), 41 * min)
        listOf(R.string.live_taken_for, R.string.live_skipped_for).forEach { id ->
            val button = composeRule.onNodeWithContentDescription(text(id, "Gel citron"))
            val before = button.fetchSemanticsNode().boundsInRoot
            button.performTouchInput { down(center) }
            composeRule.mainClock.advanceTimeBy(500)
            val pressed = button.fetchSemanticsNode().boundsInRoot
            val other = composeRule.onNodeWithContentDescription(
                text(
                    if (id ==
                        R.string.live_taken_for
                    ) {
                        R.string.live_skipped_for
                    } else {
                        R.string.live_taken_for
                    },
                    "Gel citron"
                )
            ).fetchSemanticsNode().boundsInRoot
            button.performTouchInput { cancel() }
            assertEquals(before, pressed)
            assertTrue("hauteur ${before.height}", before.height >= 72f * composeRule.density.density)
            assertTrue("les deux boutons se chevauchent", !before.overlaps(other))
        }
    }

    @Test
    fun `CA5 - no continuous animation, the screen is idle between two seconds`() {
        show(ui(IntakeStatus.TAKEN), 33 * min)
        // Une animation infinie empêcherait l'écran d'être au repos : l'horloge de test avancerait sans fin.
        val before = composeRule.mainClock.currentTime
        composeRule.waitForIdle()
        assertEquals("l'écran s'anime sans appui", before, composeRule.mainClock.currentTime)
    }
}
