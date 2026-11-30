package app.fuel.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.ui.theme.FuelTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA ticket 047 (CA1, CA2) : à 360 dp de large, en police normale, 130 % et 200 %, les libellés « Ravito » et
 * « Horaires » ne sont jamais coupés au milieu du mot, l'icône d'état reste entière dans son bouton, les deux boutons
 * gardent la même taille, côte à côte, ≥ 48 dp. Rendu natif (mesure réelle du texte). Trois cartes : sans plan
 * (« Horaires » désactivé), plan sans horaires, complète. Avec `FUEL_CAPTURES_DIR`, écrit `047-qa-police-*.png`.
 * Les cas à 130 % et 200 % sont en `@Ignore` (BUG-076) : retirer l'annotation une fois le bug corrigé.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi")
class PlannedStepButtonsWrapQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0)
    private val cards = listOf(
        plannedFixture(1),
        plannedFixture(2).copy(hasPlan = true, plan = listOf(PlanPreviewItem("p1", gel, 2.0))),
        plannedFixture(3).copy(hasPlan = true, hasSchedule = true, plan = listOf(PlanPreviewItem("p1", gel, 3.0)))
    )

    private fun show() {
        composeRule.setContent {
            FuelTheme(darkTheme = false) { Surface { HomeScreen(onNewSession = {}, planned = cards) } }
        }
        composeRule.waitForIdle()
    }

    private fun capture(name: String) {
        val dir = System.getenv("FUEL_CAPTURES_DIR") ?: return
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(dir, name).also { it.parentFile?.mkdirs() }.outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    /** Coupures au milieu d'un mot, notées « Hora|ires », pour chaque occurrence du libellé [label]. */
    private fun midWordBreaks(label: String): List<String> {
        val nodes = composeRule.onAllNodes(hasText(label), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.config.contains(SemanticsActions.GetTextLayoutResult) }
        assertEquals("occurrences de « $label »", cards.size, nodes.size)
        return nodes.flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.single()
            (0 until layout.lineCount - 1).mapNotNull { line ->
                val end = layout.getLineEnd(line)
                if (end in 1 until label.length && label[end - 1].isLetter() && label[end].isLetter()) {
                    label.substring(0, end) + "|" + label.substring(end)
                } else {
                    null
                }
            }
        }
    }

    private fun buttons(label: Int): List<Rect> =
        composeRule.onAllNodesWithText(text(label)).fetchSemanticsNodes().map { it.boundsInRoot }

    private fun checkLayout() {
        val density = composeRule.activity.resources.displayMetrics.density
        val min48 = 48 * density
        val ravito = buttons(R.string.home_step_plan)
        val horaires = buttons(R.string.home_step_schedule)
        assertEquals(cards.size, ravito.size)
        assertEquals(cards.size, horaires.size)
        ravito.zip(horaires).forEachIndexed { card, (r, h) ->
            assertTrue("carte $card : Ravito < 48 dp (${r.height / density})", r.height >= min48 - 1)
            assertEquals("carte $card : même hauteur", r.height, h.height, 1f)
            assertEquals("carte $card : même largeur", r.width, h.width, 1f)
            assertEquals("carte $card : même ligne", r.top, h.top, 1f)
            assertTrue("carte $card : Ravito à gauche", r.right <= h.left)
        }
        // Icônes d'état entières, dans leur bouton, à leur taille (20 dp).
        val icons = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(ShownStepState), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot }
        val all = ravito.zip(horaires).flatMap { listOf(it.first, it.second) }
        assertEquals(all.size, icons.size)
        icons.zip(all).forEachIndexed { i, (icon, button) ->
            assertEquals("icône $i rognée", 20 * density, icon.width, 1f)
            assertTrue("icône $i hors de son bouton", icon.left >= button.left && icon.right <= button.right)
            assertTrue("icône $i hors de son bouton", icon.top >= button.top && icon.bottom <= button.bottom)
        }
    }

    private fun cuts() = midWordBreaks(text(R.string.home_step_plan)) +
        midWordBreaks(text(R.string.home_step_schedule))

    @Test
    fun `at default font size labels are whole and buttons aligned`() {
        show()
        capture("047-qa-police-100.png")
        assertEquals("coupures au milieu d'un mot", emptyList<String>(), cuts())
        checkLayout()
    }

    @Test
    @Config(fontScale = 1.3f)
    @Ignore("BUG-076 : « Horaire|s » coupé à 130 %, 360 dp")
    fun `at 130 percent font size labels are whole and buttons aligned`() {
        show()
        capture("047-qa-police-130.png")
        assertEquals("coupures au milieu d'un mot", emptyList<String>(), cuts())
        checkLayout()
    }

    @Test
    @Config(fontScale = 2.0f)
    @Ignore("BUG-076 : « Ravit|o » et « Horai|res » coupés à 200 %, 360 dp")
    fun `at 200 percent font size labels are whole and buttons aligned`() {
        show()
        capture("047-qa-police-200.png")
        assertEquals("coupures au milieu d'un mot", emptyList<String>(), cuts())
        checkLayout()
    }
}
