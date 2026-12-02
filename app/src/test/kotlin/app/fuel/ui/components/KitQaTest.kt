package app.fuel.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpRect
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 058 (01/12/2026), police à 100 % sur 360 dp : cas limites non couverts par les tests du développeur
 * (appui sans changement de largeur, chargement dans une paire, lignes fantômes en nombre limite, textes très longs,
 * libellés vides, ligne désactivée). Graphisme natif : sans lui, Robolectric ne mesure pas vraiment le texte.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class KitQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { KitTestHost(composeRule) }

    private fun show(dark: Boolean = false, content: @Composable () -> Unit) = host.show(dark, content)

    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private fun button(text: String): DpRect = composeRule.onNode(hasText(text) and isButton).getBoundsInRoot()

    private fun width(r: DpRect) = (r.right - r.left).value

    private fun height(r: DpRect) = (r.bottom - r.top).value

    /** Textes en ellipse ou débordants (même règle que `KitFontScaleTest`, sans la coupure de mots). */
    private fun ellipsized(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        return composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@mapNotNull null
            val cut = (0 until layout.lineCount).any { layout.isLineEllipsized(it) } ||
                layout.multiParagraph.height > layout.size.height + 1f
            if (cut) layout.layoutInput.text.text.take(40) else null
        }
    }

    @Test
    fun `pressing one half of the pair changes neither its width nor its neighbour's`() {
        show { ActionPair(primaryText = "Démarrer", onPrimary = {}, secondaryText = "Voir le plan") }
        val primaryBefore = button("Démarrer")
        val secondaryBefore = button("Voir le plan")
        composeRule.onNode(hasText("Démarrer") and isButton).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(PRESS_WAIT_MS)
        composeRule.waitForIdle()
        assertEquals(primaryBefore, button("Démarrer"))
        assertEquals(secondaryBefore, button("Voir le plan"))
        composeRule.onNode(hasText("Démarrer") and isButton).performTouchInput { up() }
    }

    @Test
    fun `a loading main action keeps the pair split and leaves the secondary usable`() {
        var secondary = 0
        var primary = 0
        show {
            ActionPair(
                primaryText = "Enregistrer",
                onPrimary = { primary++ },
                primaryLoading = true,
                secondaryText = "Modifier",
                onSecondary = { secondary++ }
            )
        }
        composeRule.onNode(hasText("Enregistrer") and isButton).assertIsNotEnabled().performClick()
        composeRule.onNode(hasText("Modifier") and isButton).assertIsEnabled().performClick()
        assertEquals(0, primary)
        assertEquals(1, secondary)
        assertEquals(2f, width(button("Enregistrer")) / width(button("Modifier")), 0.05f)
    }

    @Test
    fun `a pair without secondary is one full width pill, standalone or as a hero base`() {
        ActionPairPlacement.entries.forEach { placement ->
            show {
                Column(Modifier.fillMaxWidth().testTag("box")) {
                    ActionPair(primaryText = "Enregistrer les horaires", onPrimary = {}, placement = placement)
                }
            }
            val pill = button("Enregistrer les horaires")
            assertEquals(width(composeRule.onNodeWithTag("box").getBoundsInRoot()), width(pill), 0.5f)
            assertEquals(68f, height(pill), 0.5f)
            assertEquals(1, composeRule.onAllNodes(isButton).fetchSemanticsNodes().size)
        }
    }

    @Test
    fun `loading block accepts zero or one row and stays announced`() {
        val label = composeRule.activity.getString(R.string.kit_loading)
        listOf(0, 1, 7).forEach { rows ->
            show { LoadingBlock(rows = rows) }
            composeRule.onNodeWithContentDescription(label).assertExists()
        }
    }

    @Test
    fun `very long button, banner, pill and info texts grow in height without ellipsis`() {
        val long = "Intervals.icu ne répond pas depuis plusieurs minutes, vérifie ta connexion puis réessaie " +
            "plus tard ; tes séances déjà enregistrées restent disponibles hors ligne."
        listOf(false, true).forEach { dark ->
            show(dark) {
                Column(Modifier.fillMaxWidth()) {
                    FuelButton(long, {}, Modifier.fillMaxWidth().testTag("long"))
                    ErrorBanner(long, onRetry = {})
                    StatusPill(StatusPillState.Below, long)
                    InfoBlock(InfoBlockVariant.Safety, long, title = long)
                    SegmentedItem(long, SegmentPosition.Single, subtitle = long, trailing = {
                        StatusPill(StatusPillState.Done, "Terminée")
                    })
                }
            }
            assertTrue(ellipsized().joinToString(), ellipsized().isEmpty())
            val longHeight = height(composeRule.onNodeWithTag("long").getBoundsInRoot())
            assertTrue("hauteur $longHeight", longHeight > 56f)
        }
    }

    @Test
    fun `empty labels do not crash and keep 48 dp targets`() {
        show {
            Column {
                FuelButton("", {}, Modifier.testTag("empty"), size = FuelButtonSize.Medium)
                StatusPill(StatusPillState.Neutral, "", Modifier.testTag("pill"))
                ActionPair(primaryText = "", onPrimary = {}, secondaryText = "")
            }
        }
        val empty = composeRule.onNodeWithTag("empty").getBoundsInRoot()
        assertTrue(width(empty) >= 47.5f && height(empty) >= 47.5f)
        assertTrue(height(composeRule.onNodeWithTag("pill").getBoundsInRoot()) >= 27.5f)
    }

    @Test
    fun `a disabled clickable row and a disabled footer do not react`() {
        var clicks = 0
        show {
            SegmentedGroup {
                SegmentedItem("Barre 40 g", SegmentPosition.First, onClick = { clicks++ }, enabled = false)
                SegmentedFooterAction("Proposer un plan", { clicks++ }, enabled = false)
            }
        }
        composeRule.onNode(hasText("Barre 40 g") and hasClickAction()).assertIsNotEnabled().performClick()
        composeRule.onNode(hasText("Proposer un plan") and hasClickAction()).assertIsNotEnabled().performClick()
        assertEquals(0, clicks)
    }

    @Test
    fun `an error banner without retry has no button and an empty state without action neither`() {
        show {
            Column {
                ErrorBanner("Clé refusée.")
                EmptyState("Rien de prévu.", actionLabel = "Nouvelle séance")
            }
        }
        assertFalse(composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().any())
        composeRule.onNodeWithText("Clé refusée.").assertExists()
    }

    @Test
    fun `the floating action keeps the last row reachable with a dark theme and a stacked pair`() {
        show(dark = true) {
            FloatingBottomAction(
                action = {
                    ActionPair(
                        primaryText = "Enregistrer la séance et revenir à l'accueil",
                        onPrimary = {},
                        secondaryText = "Supprimer la séance",
                        secondary = ActionPairSecondary.Danger
                    )
                },
                modifier = Modifier.fillMaxSize()
            ) { padding ->
                LazyColumn(contentPadding = padding, modifier = Modifier.testTag("list")) {
                    items(30) { Text("Ligne $it", Modifier.padding(FuelDimens.blockPadding)) }
                }
            }
        }
        composeRule.onNodeWithTag("list").performScrollToIndex(29)
        composeRule.waitForIdle()
        val last = composeRule.onNodeWithText("Ligne 29").getBoundsInRoot()
        val action = composeRule.onNodeWithTag(FloatingBottomActionTags.ACTION).getBoundsInRoot()
        assertTrue("${last.bottom} / ${action.top}", last.bottom <= action.top)
    }

    private companion object {
        /** Durée de l'animation d'appui (§1.7) avec une marge. */
        const val PRESS_WAIT_MS = 300L
    }
}
