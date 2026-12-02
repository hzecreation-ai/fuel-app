package app.fuel.feature.live

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import app.fuel.R
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.engine.EngineResult
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.HydrationRhythm
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LiveSessionPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA BUG-155 / BUG-156 (02/12/2026) : contraste de la croix et de la boîte sur le fond noir, textes de la boîte et
 * lignes « À venir » à 360 dp et police 200 % (rendu natif : aucun texte rogné, aucun mot coupé), appui hors de la
 * boîte sans annulation.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi")
class LiveSessionCancelQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val min = 60_000L

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private var cancels = 0

    private fun ui(status: SessionStatus = SessionStatus.RUNNING) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(
            status = status,
            startedAt = 0,
            pausedAt = if (status == SessionStatus.PAUSED) 30 * min else null,
            durationMin = 150
        ).copy(originName = "Sortie longue des cols", targetCarbsGph = 80.0, targetSodiumMgph = 350.0),
        intakes = listOf(20, 40, 60).mapIndexed { index, offset ->
            LiveFixtures.intake(index + 1L, offset, IntakeStatus.PENDING, "Gel")
        },
        hydration = (
            HydrationRhythm().plan(listOf(PlanLine(FuelItem("b", 30.0, 200.0, 500.0), 2.0)), 150.0, 10.0)
                as EngineResult.Success
            ).value
    )

    private fun show(ui: LiveSessionUi, now: Long, dark: Boolean = true) {
        composeRule.setContent {
            FuelTheme(darkTheme = dark) {
                LiveSessionContent(ui, now, LiveScreenActions(onCancel = { cancels++ }))
            }
        }
    }

    /** Mise en page réelle du texte [label] : jamais rogné, jamais coupé au milieu d'un mot. */
    private fun assertReadable(label: String) {
        val nodes = composeRule.onAllNodes(hasText(label), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("« $label » introuvable", nodes.isNotEmpty())
        val results = mutableListOf<TextLayoutResult>()
        nodes.first().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        val layout = results.single()
        // `hasVisualOverflow` compare la contrainte, pas le dessin (faux positifs, voir ThemeJTextOverflowQaTest) :
        // on mesure les lignes elles-mêmes, la hauteur, les « … » et la fin visible du texte.
        val shown = layout.layoutInput.text.text
        val last = layout.lineCount - 1
        val widest = (0..last).maxOf { layout.getLineRight(it) - layout.getLineLeft(it) }
        assertFalse("« $label » déborde en largeur", widest > layout.size.width + 1f)
        assertFalse("« $label » déborde en hauteur", layout.multiParagraph.height > layout.size.height + 1f)
        assertFalse("« $label » tronqué (…)", (0..last).any { layout.isLineEllipsized(it) })
        assertTrue("« $label » incomplet", layout.getLineEnd(last, visibleEnd = true) >= shown.trimEnd().length)
        for (line in 0 until layout.lineCount - 1) {
            val end = layout.getLineEnd(line)
            val cut = end in 1 until shown.length && shown[end - 1].isLetter() && shown[end].isLetter()
            assertFalse("« $label » coupé : ${shown.substring(0, end)}|${shown.substring(end)}", cut)
        }
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }

    @Test
    fun `the cross is at least 3 to 1 on the black background`() {
        val p = LiveSessionPalette
        val ratio = contrast(p.onSurfaceVariant, p.background)
        assertTrue("croix : $ratio < 3", ratio >= 3.0)
    }

    @Test
    fun `the two buttons of the box are the same colour, readable on the box (AA)`() {
        val p = LiveSessionPalette
        // Boutons texte (FuelButtonVariant.Text) : même couleur pour les deux, sans fond (aucune mise en avant).
        val ratio = contrast(p.accentText, p.surfaceContainerHigh)
        assertTrue("boutons de la boîte : $ratio < 4,5", ratio >= 4.5)
        val body = contrast(p.onSurfaceVariant, p.surfaceContainerHigh)
        assertTrue("texte de la boîte : $body < 4,5", body >= 4.5)
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent on 360 dp the box texts are whole, dark app theme`() = boxTexts(dark = true)

    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent on 360 dp the box texts are whole, light app theme`() = boxTexts(dark = false)

    private fun boxTexts(dark: Boolean) {
        show(ui(SessionStatus.PAUSED), 32 * min, dark)
        composeRule.onNodeWithContentDescription(text(R.string.live_cancel)).performClick()
        composeRule.waitForIdle()
        assertReadable(text(R.string.live_cancel_title))
        assertReadable(text(R.string.live_cancel_text))
        assertReadable(text(R.string.live_cancel_confirm))
        assertReadable(text(R.string.live_cancel_keep))
        composeRule.onNodeWithText(text(R.string.live_cancel_keep)).performClick()
        composeRule.waitForIdle()
        assertEquals(0, cancels)
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent on 360 dp the not yet rows are whole`() {
        show(ui(), 9_000L)
        assertReadable(text(R.string.live_rate_g, "80"))
        assertReadable(text(R.string.live_rate_ml, "500"))
        assertReadable(text(R.string.live_rate_mg, "350"))
        val notYet = composeRule.onAllNodes(hasText(text(R.string.live_state_not_yet)), useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertEquals(3, notYet.size)
        assertReadable(text(R.string.live_state_not_yet))
    }

    @Test
    fun `a back press on the box closes it without cancelling`() {
        show(ui(), 35 * min)
        composeRule.onNodeWithContentDescription(text(R.string.live_cancel)).performClick()
        composeRule.onNodeWithText(text(R.string.live_cancel_title)).assertExists()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog
        composeRule.runOnUiThread { dialog.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.live_cancel_title)).assertDoesNotExist()
        assertEquals(0, cancels)
    }
}
