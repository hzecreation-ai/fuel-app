package app.fuel.feature.history

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.SessionStatus
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.testing.LiveFixtures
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
 * QA ticket 034 (CA3, lisibilité) : les libellés des tuiles ne doivent pas être coupés au milieu d'un mot, à 360 dp
 * de large, en taille de police normale et à 200 %. Rendu natif (mesure réelle du texte, contrairement au rendu
 * Robolectric par défaut). Les tests `@Ignore` documentent BUG-050 : retirer l'annotation une fois corrigé.
 * Avec `FUEL_CAPTURES_DIR`, écrit aussi `034-qa-police-*.png`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi")
class FeedbackLabelsWrapQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun showForm() {
        val session = LiveFixtures.session(status = SessionStatus.DONE, startedAt = 0, durationMin = 120)
            .copy(endedAt = 120 * 60_000L)
        val track = HydrationTrack(
            120.0, 10.0, true, false, emptyList(), 1_000.0, 500.0, 83.0, 40.0, 600.0, emptyList(), emptyList(), 3
        )
        val record = HistoryModel.recordOf(SessionDetails(session, emptyList(), emptyList(), null), track)
        composeRule.setContent {
            FuelTheme(darkTheme = false) {
                Surface {
                    FeedbackContent(
                        FeedbackUi(loading = false, record = record, form = FeedbackForm(effort = 5, form = 1)),
                        afterSession = true
                    )
                }
            }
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

    /** Coupures au milieu d'un mot dans le libellé [label] d'une tuile, notées « Diffi|cile ». */
    private fun midWordBreaks(label: String): List<String> {
        val nodes = composeRule.onAllNodes(hasText(label), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("libellé « $label » introuvable", nodes.isNotEmpty())
        val results = mutableListOf<TextLayoutResult>()
        nodes.first().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        val layout = results.single()
        return (0 until layout.lineCount - 1).mapNotNull { line ->
            val end = layout.getLineEnd(line)
            if (end in 1 until label.length && label[end - 1].isLetter() && label[end].isLetter()) {
                label.substring(0, end) + "|" + label.substring(end)
            } else {
                null
            }
        }
    }

    private fun cuts(): List<String> = FeedbackScale.entries
        .flatMap { scale -> scale.levels.map { text(scale.labelRes(it)!!) } }
        .flatMap { midWordBreaks(it) }

    @Test
    fun `at default font size no tile label is cut in the middle of a word`() {
        showForm()
        capture("034-qa-police-100.png")
        assertEquals("coupures au milieu d'un mot", emptyList<String>(), cuts())
    }

    @Test
    @Ignore("BUG-050 : libellés des tuiles coupés au milieu d'un mot dès 130 % de police")
    @Config(fontScale = 1.3f)
    fun `at 130 percent font size no tile label is cut in the middle of a word`() {
        showForm()
        capture("034-qa-police-130.png")
        assertEquals("coupures au milieu d'un mot", emptyList<String>(), cuts())
    }

    @Test
    @Ignore("BUG-050 : libellés des tuiles coupés au milieu d'un mot dès 130 % de police")
    @Config(fontScale = 2.0f)
    fun `at 200 percent font size no tile label is cut in the middle of a word`() {
        showForm()
        capture("034-qa-police-200.png")
        assertEquals("coupures au milieu d'un mot", emptyList<String>(), cuts())
    }
}
