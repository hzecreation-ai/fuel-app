package app.fuel.navigation

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.feature.home.waitForHome
import app.fuel.testing.RealAppRule
import app.fuel.testing.resetProductionProfile
import app.fuel.testing.waitFor
import app.fuel.testing.waitForText
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.FuelTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 062 (coque J) : cas limites non couverts par `NavigationShellTest` — police à 200 % sur 360 dp (barre
 * entière, libellés non coupés, cibles), barre du haut des sous-écrans avec un titre long, « + » de Produits appuyé
 * plusieurs fois, état d'un écran racine gardé d'un onglet à l'autre (`saveState`), retour système depuis une racine.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp")
class NavigationShellQaTest {
    @get:Rule(order = 0)
    val realApp = RealAppRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Before
    fun startFromAnEmptyProfile() = resetProductionProfile()

    @After
    fun leaveAnEmptyProfile() = resetProductionProfile()

    private val tabLabels =
        listOf(R.string.tab_home, R.string.tab_history, R.string.tab_products, R.string.tab_settings)

    private fun tab(id: Int) = composeRule.onNode(hasText(text(id)) and isSelectable())

    private fun back() {
        composeRule.waitForIdle()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun layout(node: SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    private fun show() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        composeRule.waitForHome()
    }

    /** QA-NS01 : police 200 % sur 360 dp, la barre tient entière, libellés sur une ligne sans coupure, cibles ≥ 48. */
    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent on 360 dp the bar fits, labels are whole and targets stay at least 48 dp`() {
        show()
        val screen = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        tabLabels.forEach { id ->
            val label = text(id)
            tab(id).assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            val bounds = tab(id).fetchSemanticsNode().boundsInRoot
            assertTrue("$label sort de l'écran : $bounds", bounds.left >= 0f && bounds.right <= screen.right)
            assertTrue("$label sous le bas de l'écran : $bounds", bounds.bottom <= screen.bottom)
            val textNode = composeRule.onAllNodes(hasText(label), useUnmergedTree = true).fetchSemanticsNodes()
                .last { it.config.contains(SemanticsActions.GetTextLayoutResult) }
            val result = layout(textNode)
            assertEquals("$label sur une ligne", 1, result.lineCount)
            assertFalse("$label coupé", result.hasVisualOverflow)
        }
        composeRule.onNodeWithContentDescription(text(R.string.home_add))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
    }

    /** QA-NS02 : barre du haut de J à 200 % avec un titre long : il passe à la ligne, la flèche garde 48 dp. */
    @Test
    @Config(fontScale = 2.0f)
    fun `sub screen top bar wraps a long title at 200 percent and keeps a 48 dp back target`() {
        val title = "Un titre de sous-écran particulièrement long pour la barre du haut"
        composeRule.setContent {
            FuelTheme { SubScreen(titleRes = R.string.settings_about, title = title, onBack = {}) { Text("x") } }
        }
        composeRule.onNodeWithContentDescription(text(R.string.navigate_back))
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
        val result = layout(
            composeRule.onAllNodes(hasText(title), useUnmergedTree = true).fetchSemanticsNodes()
                .first { it.config.contains(SemanticsActions.GetTextLayoutResult) }
        )
        assertTrue("titre sur plusieurs lignes (${result.lineCount} ligne)", result.lineCount > 1)
        assertFalse("titre coupé", result.hasVisualOverflow)
        // Aucune barre d'onglets dans un sous-écran.
        assertTrue(composeRule.onAllNodes(isSelectable()).fetchSemanticsNodes().isEmpty())
    }

    /** QA-NS03 : « + » de Produits appuyé, fermé, puis rappuyé : le choix du type se rouvre à chaque fois. */
    @Test
    fun `plus on products reopens the type choice after it was dismissed`() {
        show()
        tab(R.string.tab_products).performClick()
        composeRule.waitForText(text(R.string.products_intro))
        repeat(2) {
            composeRule.onNodeWithContentDescription(text(R.string.nav_add_product)).performClick()
            composeRule.waitForText(text(R.string.product_type_choice_title))
            composeRule.onNodeWithText(text(R.string.product_cancel)).performClick()
            composeRule.onNodeWithText(text(R.string.product_type_choice_title)).assertDoesNotExist()
            tab(R.string.tab_products).assertIsSelected()
        }
        // Changement d'onglet puis retour : le choix ne se rouvre pas tout seul.
        tab(R.string.tab_home).performClick()
        composeRule.waitForHome()
        tab(R.string.tab_products).performClick()
        composeRule.waitForText(text(R.string.products_intro))
        composeRule.onNodeWithText(text(R.string.product_type_choice_title)).assertDoesNotExist()
    }

    /**
     * QA-NS04 : filtre de l'Historique gardé après un passage par Produits puis par l'Accueil (pile sauvegardée).
     *
     * Le filtre choisi n'apparaît sélectionné qu'à la réponse de la requête Room (`HistoryViewModel` : `filters` →
     * `flatMapLatest` → `history(…)`), sur un fil d'arrière-plan que `waitForIdle` n'attend pas : on attend donc la
     * sélection (QA du 066, test instable en suite complète, machine chargée). Les vérifications au retour restent
     * immédiates : l'état gardé par le ViewModel doit être là dès l'affichage.
     *
     * BUG-126 : les filtres sont affichés dès l'ouverture, avant la réponse de la base ; à cette réponse, la ligne du
     * nombre de séances apparaît sous le titre et décale les filtres. On attend donc la liste chargée (base neuve :
     * message « pas encore de séance ») avant l'appui, pour viser un écran stable. Un choix fait pendant le chargement
     * n'est pas perdu (`HistoryViewModelTest`, « a period chosen before the history has loaded is kept »).
     */
    @Test
    fun `history filter is kept when leaving for another tab and coming back`() {
        show()
        tab(R.string.tab_history).performClick()
        val year = text(R.string.history_filter_period) + " : " + text(R.string.history_period_year)
        composeRule.waitForText(text(R.string.history_j_empty))
        composeRule.onNodeWithContentDescription(year).performScrollTo().performClick()
        // Le filtre revient du ViewModel (requête en base) : attendre l'état au lieu de compter sur le minutage.
        composeRule.waitFor {
            composeRule.onAllNodes(hasContentDescription(year) and isSelected()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasContentDescription(year) and isSelected()).assertExists()

        tab(R.string.tab_products).performClick()
        composeRule.waitForText(text(R.string.products_intro))
        tab(R.string.tab_history).performClick()
        composeRule.waitForText(text(R.string.history_period_all))
        composeRule.onNode(hasContentDescription(year) and isSelected()).assertExists()

        tab(R.string.tab_home).performClick()
        composeRule.waitForHome()
        tab(R.string.tab_history).performClick()
        composeRule.waitForText(text(R.string.history_period_all))
        composeRule.onNode(hasContentDescription(year) and isSelected()).assertExists()
    }

    /** QA-NS05 : « + » depuis Historique, retour ⇒ Historique, retour encore ⇒ Accueil (destination de départ). */
    @Test
    fun `back from new session opened on history returns to history, then back again to home`() {
        show()
        tab(R.string.tab_history).performClick()
        composeRule.waitForText(text(R.string.history_period_all))
        composeRule.onNodeWithContentDescription(text(R.string.home_add)).performClick()
        composeRule.waitForText(text(R.string.session_title))

        back()
        composeRule.waitForText(text(R.string.history_period_all))
        tab(R.string.tab_history).assertIsSelected()

        back()
        composeRule.waitForHome()
        tab(R.string.tab_home).assertIsSelected()
    }
}
