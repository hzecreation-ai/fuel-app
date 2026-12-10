package app.fuel.navigation

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.repository.PlannedItem
import app.fuel.feature.home.waitForHome
import app.fuel.testing.LiveFixtures
import app.fuel.testing.RealAppRule
import app.fuel.testing.useClock
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * BUG-138, de bout en bout (appli réelle, `MainScaffold`) : accueil → « Voir le plan » → « Horaires des prises » →
 * « Fermer » (après la confirmation BUG-112 des horaires non enregistrés, CA3) ramène à l'accueil (CA2) ; le retour
 * système quitte alors l'appli comme depuis l'accueil.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class CloseFlowNavTest {
    @get:Rule(order = 0)
    val realApp = RealAppRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun exists(matcher: SemanticsMatcher) = composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private fun backArrows() =
        composeRule.onAllNodesWithContentDescription(text(R.string.navigate_back)).fetchSemanticsNodes().size

    /** Séance prévue dans une heure, plan enregistré sans horaires : le bloc héros propose « Voir le plan ». */
    private fun plannedWithPlan() = runBlocking {
        val gel = app.container.data.productRepository.products.first().first { it.builtInKey == "generic_gel_25g" }
        // Ticket 090 : horloge de l'appli fixée à midi du jour.
        val now = app.container.useClock().millis()
        app.container.data.sessionRepository.create(
            LiveFixtures.plannedEntity().copy(plannedStartAt = now + 3_600_000),
            items = listOf(PlannedItem(gel, 4.0))
        )
    }

    @Test
    fun `home, plan, schedule then close - home in one tap, then system back leaves the app (CA2)`() {
        plannedWithPlan()
        composeRule.setContent { FuelTheme { MainScaffold() } }
        val seePlan = hasContentDescription(text(R.string.home_hero_see_plan) + " :", substring = true)
        composeRule.waitFor { exists(seePlan) }

        composeRule.onNode(seePlan).performClick()
        val openSchedule = hasText(text(R.string.fueling_open_schedule))
        composeRule.waitFor { exists(openSchedule) }
        composeRule.onNode(openSchedule).performClick()
        // « Horaires des prises » est aussi le titre de l'écran suivant : on attend que le ravito soit parti.
        composeRule.waitFor { !exists(hasText(text(R.string.fueling_title))) }

        // Horaires calculés à l'ouverture, pas encore enregistrés : la croix demande d'abord (BUG-112, CA3).
        val close = composeRule.onNodeWithContentDescription(text(R.string.navigate_close))
        close.performClick()
        composeRule.onNodeWithText(text(R.string.schedule_unsaved_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.schedule_cancel)).performClick()
        composeRule.onNodeWithText(text(R.string.schedule_unsaved_title)).assertDoesNotExist()
        close.assertIsDisplayed()

        close.performClick()
        composeRule.onNodeWithText(text(R.string.schedule_unsaved_discard)).performClick()

        composeRule.waitForHome()
        composeRule.waitFor { backArrows() == 0 }
        composeRule.onNode(seePlan).performScrollTo()
        assertFalse(composeRule.activity.isFinishing)

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertTrue("le retour depuis l'accueil doit quitter l'appli", composeRule.activity.isFinishing)
    }
}
