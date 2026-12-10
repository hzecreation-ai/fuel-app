package app.fuel.ui.components

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.SnapSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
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
 * Ticket 058 : sémantique et cibles du kit J (CA2, CA4, CA6, CA7), sur un écran de 360 dp, police à 100 %.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi")
class KitComposeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { KitTestHost(composeRule) }

    private fun show(dark: Boolean = false, content: @Composable () -> Unit) = host.show(dark, content)

    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    /** CA2 : toute cible cliquable fait au moins 48 × 48 dp. */
    private fun assertTargetsAtLeast48dp() {
        val nodes = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty())
        val density = composeRule.density
        nodes.forEach { node ->
            val w = with(density) { node.size.width.toDp() }
            val h = with(density) { node.size.height.toDp() }
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString()
                ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            assertTrue("« $label » : $w × $h", w >= FuelDimens.minTouchTarget - 0.5.dp && h >= 47.5.dp)
        }
    }

    @Test
    fun `every target of the catalogue is at least 48 dp, in light and dark`() {
        listOf(false, true).forEach { dark ->
            KitCatalog.Page.entries.forEach { page ->
                show(dark) { KitCatalog.Show(page) }
                assertTargetsAtLeast48dp()
            }
        }
    }

    @Test
    fun `buttons expose the button role, their label and the disabled state`() {
        show { KitCatalog.Show(KitCatalog.Page.Actions) }
        listOf("Calculer", "Annuler", "Supprimer la séance", "Tout afficher", "Réessayer").forEach {
            composeRule.onNode(hasText(it) and isButton).assertIsEnabled().assertHasClickAction()
        }
        val tonal = hasText("Voir le plan") and hasText("6 prises") and isButton
        assertEquals(2, composeRule.onAllNodes(tonal).fetchSemanticsNodes().size)
        composeRule.onNode(hasText(KitCatalog.DISABLED) and isButton).assertIsNotEnabled()
        // Bouton seul et principal de paire : tous deux annoncés comme boutons.
        assertEquals(2, composeRule.onAllNodes(hasText("Composer le ravito") and isButton).fetchSemanticsNodes().size)
    }

    @Test
    fun `a button calls its action and a disabled one does not`() {
        var clicks = 0
        var enabled by mutableStateOf(true)
        show { FuelButton("Calculer", { clicks++ }, enabled = enabled) }
        composeRule.onNodeWithText("Calculer").performClick()
        assertEquals(1, clicks)
        enabled = false
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Calculer").performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun `a loading button keeps its width, is not clickable and announces the loading`() {
        var clicks = 0
        var loading by mutableStateOf(false)
        show { FuelButton("Enregistrer le plan", { clicks++ }, Modifier.testTag("b"), loading = loading) }
        val before = composeRule.onNodeWithTag("b").getBoundsInRoot()
        loading = true
        composeRule.waitForIdle()
        val after = composeRule.onNodeWithTag("b").getBoundsInRoot()
        assertEquals(before.right - before.left, after.right - after.left)
        assertEquals(before.bottom - before.top, after.bottom - after.top)
        composeRule.onNodeWithTag("b").assertIsNotEnabled().performClick()
        assertEquals(0, clicks)
        val loadingLabel = composeRule.activity.getString(R.string.kit_loading)
        composeRule.onNodeWithTag("b")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, loadingLabel))
            // Le libellé reste lu et trouvable.
            .assert(hasText("Enregistrer le plan"))
        composeRule.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate),
            useUnmergedTree = true
        ).assertExists()
    }

    @Test
    fun `the pair puts the secondary action left and the main action right, one third and two thirds`() {
        show { ActionPair(primaryText = "Démarrer", onPrimary = {}, secondaryText = "Voir le plan") }
        val secondary = composeRule.onNode(hasText("Voir le plan") and isButton).getBoundsInRoot()
        val primary = composeRule.onNode(hasText("Démarrer") and isButton).getBoundsInRoot()
        assertTrue(secondary.right < primary.left)
        assertEquals(secondary.top, primary.top)
        assertEquals(68f, (primary.bottom - primary.top).value, 0.5f)
        val ratio = (primary.right - primary.left) / (secondary.right - secondary.left)
        assertEquals(2f, ratio, 0.05f)
        assertEquals(FuelShapes.gapConnected.value, (primary.left - secondary.right).value, 0.5f)
    }

    @Test
    fun `the pair calls each action`() {
        var main = 0
        var other = 0
        show {
            ActionPair(primaryText = "Recalculer", onPrimary = { main++ }, secondaryText = "Supprimer", onSecondary = {
                other++
            })
        }
        composeRule.onNodeWithText("Recalculer").performClick()
        composeRule.onNodeWithText("Supprimer").performClick()
        assertEquals(1, main)
        assertEquals(1, other)
    }

    @Test
    fun `a status pill is read by its word and is not clickable`() {
        show { KitCatalog.Show(KitCatalog.Page.Messages) }
        KitCatalog.pills.forEach { (_, word) ->
            composeRule.onNode(hasText(word) and !hasClickAction()).assertExists()
        }
    }

    @Test
    fun `system animator scale is read, zero when animations are removed`() {
        val resolver = composeRule.activity.contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        var scale = -1f
        show { scale = animatorDurationScale() }
        assertEquals(0f, scale)
        // Avec cette échelle, l'appui ne s'anime pas (coins posés d'un coup).
        assertTrue(ButtonShapes.pressSpec(scale) is SnapSpec)
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    @Test
    fun `existing section header keeps the heading semantics`() {
        show {
            Column {
                SectionHeader(R.string.kit_retry)
                SectionHeader("Cette semaine", actionLabel = "Tout voir", onAction = {})
            }
        }
        composeRule.onNode(isHeading() and hasText("Réessayer")).assertExists()
        composeRule.onNode(isHeading() and hasText("Cette semaine")).assertExists()
    }

    @Test
    fun `section header link is a 48 dp target with an optional description`() {
        var opened = 0
        show {
            SectionHeader(
                "Ressenti",
                actionLabel = "Modifier",
                actionDescription = "Modifier le ressenti",
                onAction = { opened++ }
            )
        }
        composeRule.onNodeWithContentDescription("Modifier le ressenti").performClick()
        assertEquals(1, opened)
        assertTargetsAtLeast48dp()
        // Sans action : pas de lien.
        show { SectionHeader("Ressenti", actionLabel = "Modifier") }
        assertEquals(0, composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size)
    }

    /**
     * Couleur du texte d'un lien d'en-tête (nœud non fusionné du texte). Les tests des liens tournent en rendu
     * `NATIVE` : vraies largeurs de texte (le mode par défaut de Robolectric les mesure presque nulles).
     */
    private fun linkColor(label: String): Color {
        val results = mutableListOf<TextLayoutResult>()
        composeRule.onNode(hasText(label), useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single().layoutInput.style.color
    }

    /** Ticket 107 (CA2) : action corail seule (sans « Modifier »), bouton ≥ 48 dp sur la ligne du titre, à droite. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `section header danger action alone is a coral 48 dp button`() {
        var deletes = 0
        var error = Color.Unspecified
        show {
            error = LocalFuelPalette.current.error
            SectionHeader("Ressenti", dangerActionLabel = "Supprimer le ressenti", onDangerAction = { deletes++ })
        }
        val targets = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertEquals(1, targets.size)
        val danger = composeRule.onNode(hasText("Supprimer le ressenti") and isButton)
        danger.performClick()
        assertEquals(1, deletes)
        assertTargetsAtLeast48dp()
        assertEquals("corail (BUG-163)", error, linkColor("Supprimer le ressenti"))
        val title = composeRule.onNode(isHeading() and hasText("Ressenti")).getBoundsInRoot()
        val link = danger.getBoundsInRoot()
        assertTrue("à droite du titre", title.right <= link.left)
        assertEquals("groupé à droite", 360f, link.right.value, 1f)
    }

    /** Ticket 107 (CA2) : les deux actions, corail puis « Modifier », chacune bouton ≥ 48 dp avec son libellé. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `section header danger action sits left of the link, both 48 dp buttons`() {
        var deletes = 0
        var edits = 0
        var error = Color.Unspecified
        var accent = Color.Unspecified
        show {
            error = LocalFuelPalette.current.error
            accent = LocalFuelPalette.current.accentText
            SectionHeader(
                "Ressenti",
                actionLabel = "Modifier",
                actionDescription = "Modifier le ressenti",
                onAction = { edits++ },
                dangerActionLabel = "Supprimer le ressenti",
                onDangerAction = { deletes++ }
            )
        }
        assertEquals(2, composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size)
        val danger = composeRule.onNode(hasText("Supprimer le ressenti") and isButton)
        val edit = composeRule.onNode(hasContentDescription("Modifier le ressenti") and isButton)
        val d = danger.getBoundsInRoot()
        val e = edit.getBoundsInRoot()
        assertTrue("corail à gauche de « Modifier »", d.right <= e.left)
        assertEquals("même ligne", d.top.value, e.top.value, 1f)
        assertEquals("groupés à droite", 360f, e.right.value, 1f)
        danger.performClick()
        assertEquals(1 to 0, deletes to edits)
        edit.performClick()
        assertEquals(1 to 1, deletes to edits)
        assertTargetsAtLeast48dp()
        assertEquals(error, linkColor("Supprimer le ressenti"))
        assertEquals(accent, linkColor("Modifier"))
    }

    /**
     * Ticket 107 (CA2) : sans action corail complète (libellé et action), l'en-tête est rendu comme avant le 106 :
     * mêmes positions du titre, du lien et de l'en-tête, un seul lien.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `section header without a danger action keeps its former layout`() {
        fun boundsOf(content: @Composable () -> Unit): List<DpRect> {
            show { Box(Modifier.testTag("header")) { content() } }
            assertEquals(1, composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size)
            return listOf(
                composeRule.onNodeWithTag("header").getBoundsInRoot(),
                composeRule.onNode(isHeading() and hasText("Ressenti")).getBoundsInRoot(),
                composeRule.onNode(hasText("Modifier") and isButton).getBoundsInRoot()
            )
        }
        val before = boundsOf { SectionHeader("Ressenti", actionLabel = "Modifier", onAction = {}) }
        assertEquals("lien sur la ligne du titre, à droite", 360f, before[2].right.value, 1f)
        assertEquals(
            before,
            boundsOf {
                SectionHeader("Ressenti", actionLabel = "Modifier", onAction = {}, onDangerAction = {})
            }
        )
        assertEquals(
            before,
            boundsOf {
                SectionHeader("Ressenti", actionLabel = "Modifier", onAction = {}, dangerActionLabel = "Supprimer")
            }
        )
        assertEquals(0, composeRule.onAllNodes(hasText("Supprimer")).fetchSemanticsNodes().size)
    }

    @Test
    fun `segmented rows are clickable, selected or disabled`() {
        var clicks = 0
        show {
            SegmentedGroup {
                SegmentedItem("Trail des crêtes", SegmentPosition.First, onClick = { clicks++ })
                SegmentedItem("Gel 25 g", SegmentPosition.Middle, onClick = {}, selected = true)
                SegmentedItem("Barre 40 g", SegmentPosition.Middle, onClick = { clicks++ }, enabled = false)
                SegmentedFooterAction("Proposer un plan", { clicks += 10 })
            }
        }
        composeRule.onNode(hasText("Trail des crêtes") and isButton).performClick()
        composeRule.onNodeWithText("Gel 25 g").assertIsSelected()
        composeRule.onNode(hasText("Barre 40 g") and hasClickAction()).assertIsNotEnabled().performClick()
        composeRule.onNode(hasText("Proposer un plan") and isButton).performClick()
        assertEquals(11, clicks)
        assertTargetsAtLeast48dp()
        composeRule.onNodeWithText("Trail des crêtes").getBoundsInRoot().let {
            assertTrue(it.bottom - it.top > 0.dp)
        }
    }

    @Test
    fun `trailing element stays on the title line when there is room`() {
        show { KitCatalog.Show(KitCatalog.Page.Blocks) }
        val title = composeRule.onNodeWithText(KitCatalog.TRAILING_ROW, useUnmergedTree = true).getBoundsInRoot()
        val pill = composeRule.onNodeWithText(KitCatalog.TRAILING_PILL, useUnmergedTree = true).getBoundsInRoot()
        assertTrue("pastille à droite du titre", pill.left > title.right)
    }

    @Test
    fun `info block link, error retry and loading announcement`() {
        var link = 0
        var retry = 0
        show {
            Column(Modifier.fillMaxWidth()) {
                InfoBlock(InfoBlockVariant.Info, "Texte", title = "À savoir", linkLabel = "Hypothèses", onLink = {
                    link++
                })
                ErrorBanner("Pas de réseau.", onRetry = { retry++ })
                LoadingBlock()
                Text("fin")
            }
        }
        composeRule.onNode(hasText("Hypothèses") and isButton).performClick()
        composeRule.onNode(hasText(composeRule.activity.getString(R.string.kit_retry)) and isButton).performClick()
        assertEquals(1, link)
        assertEquals(1, retry)
        composeRule.onNodeWithContentDescription(composeRule.activity.getString(R.string.kit_loading)).assertExists()
        // Le texte du bloc est lu d'un seul tenant (titre + texte).
        composeRule.onNode(hasText("À savoir") and hasText("Texte")).assertExists()
        assertFalse(composeRule.onAllNodes(hasText("Pas de réseau.") and hasClickAction()).fetchSemanticsNodes().any())
    }
}
