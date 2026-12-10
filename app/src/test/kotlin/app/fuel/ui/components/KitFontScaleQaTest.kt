package app.fuel.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 058 (01/12/2026), police à 200 % sur 360 dp, vraie police : lien de `SectionHeader` sous le titre,
 * paire seule ou de taille moyenne empilée, bouton d'erreur et pastilles longues sans ellipse.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
class KitFontScaleQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { KitTestHost(composeRule) }

    private fun show(dark: Boolean = false, content: @Composable () -> Unit) = host.show(dark, content)

    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private fun ellipsizedOrCut(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        return composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val text = layout.layoutInput.text.text
            buildList {
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("$text : ellipse")
                if (layout.multiParagraph.height > layout.size.height + 1f) add("$text : déborde")
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end in 1 until text.length && text[end - 1].isLetter() && text[end].isLetter()) {
                        add("$text : mot coupé")
                    }
                }
            }
        }
    }

    @Test
    fun `section header link goes under a long title and keeps a 48 dp target`() {
        show {
            SectionHeader("Prochaine séance de la semaine", actionLabel = "Tout voir", onAction = {})
        }
        val title = composeRule.onNode(isHeading()).getBoundsInRoot()
        val link = composeRule.onNode(hasText("Tout voir") and hasClickAction()).getBoundsInRoot()
        assertTrue("lien (${link.top}) sous le titre (${title.bottom})", link.top.value >= title.bottom.value - 0.5f)
        assertTrue((link.bottom - link.top).value >= 47.5f && (link.right - link.left).value >= 47.5f)
        assertTrue(ellipsizedOrCut().joinToString(), ellipsizedOrCut().isEmpty())
    }

    @Test
    fun `a lone main action and a medium pair stay readable, stacked pair at least 56 dp`() {
        listOf(false, true).forEach { dark ->
            show(dark) {
                Column {
                    ActionPair(primaryText = "Enregistrer les horaires de prise", onPrimary = {})
                    ActionPair(
                        primaryText = "Caler les horaires",
                        onPrimary = {},
                        secondaryText = "Supprimer",
                        secondary = ActionPairSecondary.Danger,
                        size = FuelButtonSize.Medium
                    )
                }
            }
            assertTrue(ellipsizedOrCut().joinToString(), ellipsizedOrCut().isEmpty())
            val primary = composeRule.onNode(hasText("Caler les horaires") and isButton).getBoundsInRoot()
            val secondary = composeRule.onNode(hasText("Supprimer") and isButton).getBoundsInRoot()
            assertTrue("principal en bas", primary.top >= secondary.bottom)
            assertTrue((primary.bottom - primary.top).value >= 55.5f)
            assertTrue((secondary.bottom - secondary.top).value >= 55.5f)
            assertEquals((primary.right - primary.left).value, (secondary.right - secondary.left).value, 0.5f)
        }
    }

    @Test
    fun `error retry, empty state action and every pill word stay whole`() {
        show {
            Column {
                ErrorBanner("Intervals.icu ne répond pas. Vérifie ta connexion.", onRetry = {})
                EmptyState("Rien de prévu cette semaine.", actionLabel = "Nouvelle séance", onAction = {})
                StatusPill(StatusPillState.NotStarted, "Pas démarrée")
                StatusPill(StatusPillState.Above, "1 500 mg de sodium de trop")
            }
        }
        assertTrue(ellipsizedOrCut().joinToString(), ellipsizedOrCut().isEmpty())
        composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { node ->
            val h = with(composeRule.density) { node.size.height.toDp() }.value
            assertTrue("cible $h dp", h >= 47.5f)
        }
    }
}
