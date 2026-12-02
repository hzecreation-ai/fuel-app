package app.fuel.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ticket 058, CA3 : police du téléphone à 200 % sur 360 dp de large, vraie police (graphisme natif). Aucun libellé de
 * bouton ni de pastille tronqué, en ellipse, débordant ou coupé au milieu d'un mot ; la paire passe en colonne,
 * principal en bas ; l'élément de fin d'une ligne passe sous le titre.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
class KitFontScaleTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private val host by lazy { KitTestHost(composeRule) }

    private fun show(dark: Boolean = false, content: @Composable () -> Unit) = host.show(dark, content)

    /** Défauts de mise en page de chaque texte affiché : « texte » → raison (même règle que le ticket 057). */
    private fun textDefects(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        return composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val text = layout.layoutInput.text.text
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: text
            buildList {
                val widest =
                    (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                if (widest > layout.size.width + 1f) add("« $label » : déborde en largeur")
                if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » : déborde en hauteur")
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » : tronqué (…)")
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end in 1 until text.length && text[end - 1].isLetter() && text[end].isLetter()) {
                        add("« $label » : coupé « ${text.substring(0, end)}|${text.substring(end)} »")
                    }
                }
            }
        }
    }

    @Test
    fun `no label of the catalogue is truncated or cut at 200 percent, light and dark`() {
        listOf(false, true).forEach { dark ->
            KitCatalog.Page.entries.forEach { page ->
                show(dark) { KitCatalog.Show(page) }
                val defects = textDefects()
                assertTrue("$page (sombre : $dark) :\n" + defects.joinToString("\n"), defects.isEmpty())
            }
        }
    }

    @Test
    fun `the pair stacks at 200 percent, main action at the bottom, both full width`() {
        show {
            ActionPair(primaryText = KitCatalog.PAIR_PRIMARY, onPrimary = {}, secondaryText = KitCatalog.PAIR_SECONDARY)
        }
        val secondary = composeRule.onNode(hasText(KitCatalog.PAIR_SECONDARY) and isButton).getBoundsInRoot()
        val primary = composeRule.onNode(hasText(KitCatalog.PAIR_PRIMARY) and isButton).getBoundsInRoot()
        assertTrue("principal sous le secondaire", primary.top >= secondary.bottom)
        assertEquals((secondary.right - secondary.left).value, (primary.right - primary.left).value, 0.5f)
        assertEquals(secondary.left.value, primary.left.value, 0.5f)
        assertTrue((primary.bottom - primary.top).value >= 56f - 0.5f)
        assertTrue((secondary.bottom - secondary.top).value >= 56f - 0.5f)
    }

    @Test
    fun `a status pill wraps instead of being truncated`() {
        show { StatusPill(StatusPillState.Below, "Manque 500 mL d'eau sur la séance prévue") }
        assertTrue(textDefects().joinToString(), textDefects().isEmpty())
        composeRule.onNodeWithText("Manque 500 mL d'eau sur la séance prévue").assertExists()
    }

    @Test
    fun `the trailing element goes under the title when the row is too narrow`() {
        show { KitCatalog.Show(KitCatalog.Page.Blocks) }
        val title = composeRule.onNodeWithText(KitCatalog.TRAILING_ROW, useUnmergedTree = true).getBoundsInRoot()
        val pill = composeRule.onNodeWithText(KitCatalog.TRAILING_PILL, useUnmergedTree = true).getBoundsInRoot()
        assertTrue("pastille sous le titre (${pill.top} / ${title.bottom})", pill.top >= title.bottom)
        composeRule.onNodeWithTag(KitCatalog.TAG).assertExists()
    }

    @Test
    fun `BUG-108 the link under the title starts on the title edge and keeps a 48 dp button target`() {
        show { SectionHeader("Prochaine séance", actionLabel = "Tout voir", onAction = {}) }
        val title = composeRule.onNode(isHeading(), useUnmergedTree = true).getBoundsInRoot()
        val linkText = composeRule.onNodeWithText("Tout voir", useUnmergedTree = true).getBoundsInRoot()
        val target = composeRule.onNode(hasText("Tout voir") and isButton).getBoundsInRoot()
        assertTrue("lien sous le titre", linkText.top >= title.bottom)
        assertEquals("bord gauche commun", title.left.value, linkText.left.value, 0.5f)
        assertTrue((target.right - target.left).value >= 47.5f && (target.bottom - target.top).value >= 47.5f)
    }
}
