package app.fuel.navigation

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlannedItem
import app.fuel.testing.LiveFixtures
import app.fuel.testing.RealAppRule
import app.fuel.testing.resetProductionProfile
import app.fuel.testing.useClock
import app.fuel.testing.waitFor
import app.fuel.testing.waitForText
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * Ticket 062 (coque de navigation J), de bout en bout (appli réelle, `MainScaffold`, Robolectric, petit écran) :
 * barre flottante sur les 4 écrans racines seulement (CA1, CA6), fin de liste jamais cachée par la barre (CA2),
 * « + » contextuel (CA3, complété par `FuelAppTest` et `TabStackQaTest`), onglets repérables et cibles ≥ 48 dp (CA4).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp")
class NavigationShellTest {
    @get:Rule(order = 0)
    val realApp = RealAppRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication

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

    private fun tabCount() = tabLabels.sumOf { id ->
        composeRule.onAllNodes(hasText(text(id)) and isSelectable()).fetchSemanticsNodes().size
    }

    private fun assertTabBar(screen: String) = assertEquals("barre absente : $screen", 4, tabCount())

    private fun assertNoTabBar(screen: String) = assertEquals("barre affichée : $screen", 0, tabCount())

    /** Ouvre l'élément libellé [label], vérifie l'absence de barre sur [screen], puis revient en arrière. */
    private fun visit(label: String, screen: String, ready: String? = null) {
        composeRule.onAllNodes(hasText(label) and hasClickAction()).onFirst()
            .also { runCatching { it.performScrollTo() } }
            // Action de clic : l'élément amené au plus juste peut être sous la barre flottante (ticket 062).
            .performSemanticsAction(SemanticsActions.OnClick)
        ready?.let { composeRule.waitForText(it) }
        composeRule.waitForIdle()
        assertNoTabBar(screen)
        back()
    }

    private fun seed() = runBlocking {
        val sessions = app.container.data.sessionRepository
        val gel = app.container.data.productRepository.products.first().first { it.builtInKey == "generic_gel_25g" }
        // Ticket 090 : horloge de l'appli fixée à midi du jour (aucune séance ne change de jour vers minuit).
        val now = app.container.useClock().millis()
        repeat(PLANNED) { index ->
            sessions.create(
                LiveFixtures.plannedEntity().copy(plannedStartAt = now + (index + 1) * 3_600_000L),
                items = listOf(PlannedItem(gel, 4.0)),
                intakes = LiveFixtures.plannedIntakes(4)
            )
        }
        repeat(DONE) { index ->
            val start = now - (index + 1) * 86_400_000L
            sessions.create(
                LiveFixtures.plannedEntity().copy(
                    status = SessionStatus.DONE,
                    plannedStartAt = start,
                    startedAt = start,
                    endedAt = start + 7_200_000
                ),
                items = listOf(PlannedItem(gel, 4.0)),
                intakes = LiveFixtures.plannedIntakes(4)
            )
        }
        repeat(OWN_PRODUCTS) { index ->
            app.container.data.productRepository.add(
                ProductEntity(name = "Gel QA 062 n° ${index + 1}", type = ProductType.GEL, carbsG = 25.0)
            )
        }
    }

    private fun show() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        seed()
        composeRule.setContent { FuelTheme { MainScaffold() } }
        composeRule.waitFor { composeRule.onAllNodes(play).fetchSemanticsNodes().isNotEmpty() }
    }

    private val play get() = hasContentDescription(text(R.string.schedule_start) + " :", substring = true)

    @Test
    fun `the tab bar is shown on the 4 root screens and on no other screen (CA1, CA6)`() {
        show()
        assertTabBar("Accueil")
        tab(R.string.tab_home).assertIsSelected()

        composeRule.onNodeWithContentDescription(text(R.string.home_add)).performClick()
        composeRule.waitForText(text(R.string.session_title))
        assertNoTabBar("Nouvelle séance")
        back()
        // Ticket 064 : la séance prête est au bloc héros (« Voir le plan », « Caler les horaires » au menu « ⋮ »).
        visit(text(R.string.home_hero_see_plan), "Ravito", ready = text(R.string.fueling_gauges))
        composeRule.onAllNodes(
            hasContentDescription(text(R.string.home_hero_more_for).substringBefore("%"), substring = true)
        )
            .onFirst().also { runCatching { it.performScrollTo() } }.performClick()
        visit(text(R.string.home_hero_schedule), "Horaires")
        // CA6 : séance prête puis en cours, plein écran sans barre.
        composeRule.onAllNodes(play).onFirst().also { runCatching { it.performScrollTo() } }.performClick()
        composeRule.waitForText(text(R.string.live_status_ready))
        assertNoTabBar("Séance prête")
        back()
        assertTabBar("Accueil (retour)")

        tab(R.string.tab_history).performClick()
        composeRule.waitFor {
            composeRule.onAllNodes(hasText(text(R.string.history_item_no_feedback), substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertTabBar("Historique")
        composeRule.onAllNodes(hasClickAction() and hasText(text(R.string.history_item_no_feedback), substring = true))
            .onFirst().performClick()
        composeRule.waitForText(text(R.string.history_j_feedback_add))
        assertNoTabBar("Fiche de séance")
        visit(text(R.string.history_j_feedback_add), "Ressenti", ready = text(R.string.feedback_comment))
        back()

        tab(R.string.tab_products).performClick()
        composeRule.waitForText(text(R.string.products_intro))
        assertTabBar("Produits")
        composeRule.onNodeWithContentDescription(text(R.string.nav_add_product)).performClick()
        visit(text(R.string.product_type_other), "Éditeur de produit", ready = text(R.string.product_name))

        tab(R.string.tab_settings).performClick()
        composeRule.waitForText(text(R.string.settings_about))
        assertTabBar("Réglages")
        listOf(
            R.string.settings_profile to "Profil",
            R.string.settings_intervals to "Intervals.icu",
            R.string.settings_reminders to "Rappels",
            R.string.settings_watch_help to "Montre",
            R.string.settings_data to "Mes données",
            R.string.settings_method to "Méthode",
            R.string.settings_about to "À propos"
        ).forEach { (label, screen) ->
            visit(text(label), screen)
            assertTabBar("Réglages (retour de $screen)")
        }
    }

    private fun SemanticsNode.descendants(): List<SemanticsNode> = children.flatMap { listOf(it) + it.descendants() }

    /** Bas du dernier élément affiché dans la liste principale (la plus haute zone défilante verticale). */
    private fun contentBottom(): Float {
        val list = composeRule.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
            .maxBy { it.boundsInRoot.height }
        return list.descendants().maxOf { it.boundsInRoot.bottom }
    }

    private fun barTop(): Float = tab(R.string.tab_home).fetchSemanticsNode().boundsInRoot.top

    private fun scrollToEnd() {
        repeat(SWIPES) { composeRule.onRoot().performTouchInput { swipeUp() } }
        composeRule.waitForIdle()
    }

    private fun assertLastItemAboveTheBar(screen: String) {
        scrollToEnd()
        val bottom = contentBottom()
        val top = barTop()
        assertTrue("$screen : fin de liste ($bottom) cachée par la barre ($top)", bottom <= top)
    }

    @Test
    fun `the last item of each root screen is never hidden by the bar (CA2)`() {
        show()
        assertLastItemAboveTheBar("Accueil")

        tab(R.string.tab_history).performClick()
        composeRule.waitFor {
            composeRule.onAllNodes(hasText(text(R.string.history_item_no_feedback), substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertLastItemAboveTheBar("Historique")

        tab(R.string.tab_products).performClick()
        composeRule.waitForText(text(R.string.products_intro))
        assertLastItemAboveTheBar("Produits")

        tab(R.string.tab_settings).performClick()
        composeRule.waitForText(text(R.string.settings_about))
        assertLastItemAboveTheBar("Réglages")
    }

    @Test
    fun `plus from settings opens new session, back returns to settings (CA3)`() {
        show()
        tab(R.string.tab_settings).performClick()
        composeRule.waitForText(text(R.string.settings_about))

        composeRule.onNodeWithContentDescription(text(R.string.home_add)).performClick()
        composeRule.waitForText(text(R.string.session_title))
        assertNoTabBar("Nouvelle séance (depuis Réglages)")

        back()
        composeRule.waitForText(text(R.string.settings_about))
        tab(R.string.tab_settings).assertIsSelected()
    }

    @Test
    fun `tabs keep their labels, one is selected, targets are at least 48 dp (CA4)`() {
        show()
        tabLabels.forEach { id ->
            tab(id).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        composeRule.onNodeWithContentDescription(text(R.string.home_add))
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)

        tab(R.string.tab_products).performClick()
        composeRule.waitForText(text(R.string.products_intro))
        tab(R.string.tab_products).assertIsSelected()
        listOf(R.string.tab_home, R.string.tab_history, R.string.tab_settings).forEach { tab(it).assertIsNotSelected() }
        // « + » de l'onglet Produits : description propre.
        composeRule.onNodeWithContentDescription(text(R.string.nav_add_product)).assertHeightIsAtLeast(48.dp)
    }

    private companion object {
        const val PLANNED = 4
        const val DONE = 8
        const val OWN_PRODUCTS = 10
        const val SWIPES = 15
    }
}
