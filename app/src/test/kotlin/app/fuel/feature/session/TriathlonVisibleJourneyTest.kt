package app.fuel.feature.session

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionFormat as StoredFormat
import app.fuel.navigation.MainScaffold
import app.fuel.testing.RealAppRule
import app.fuel.testing.useClock
import app.fuel.testing.waitFor
import app.fuel.testing.waitForText
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 085-d4 : parcours du triathlon visible dans l'appli réelle (`RealAppRule`) — « + », tuile « Triathlon » du
 * groupe Sport, format M, Calculer, résultat, enregistrement, ravito par segment, horaires des prises.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class TriathlonVisibleJourneyTest {
    @get:Rule(order = 0)
    val realApp = RealAppRule(UnconfinedTestDispatcher())

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication
    private val sessions get() = app.container.data.sessionRepository

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun click(label: String) = composeRule.onNodeWithText(label).performScrollTo().performClick()

    @Test
    fun `tile - input - result - save - fueling - schedule`() {
        app.container.useClock()
        // Produit favori : « Proposer un plan » part des favoris.
        runBlocking {
            app.container.data.productRepository.add(
                ProductEntity(name = "Gel tri", type = ProductType.GEL, carbsG = 25.0, isFavorite = true)
            )
        }
        composeRule.setContent { FuelTheme { MainScaffold() } }

        composeRule.onNodeWithContentDescription(text(R.string.home_add)).performClick()
        composeRule.waitForText(text(R.string.session_title))

        // Tuile pleine largeur sous les 4 sports, ≥ 64 dp ; la choisir désélectionne le sport simple.
        val tile = composeRule.onNode(hasText(text(R.string.sport_triathlon)))
        tile.performScrollTo().assertHeightIsAtLeast(64.dp).assertIsNotSelected()
        composeRule.onNode(hasText(text(R.string.session_triathlon_subtitle))).assertExists()
        tile.performClick()
        tile.assertIsSelected()
        composeRule.onNodeWithText(text(R.string.sport_cycling)).assertIsNotSelected()

        // Saisie : format M, puis Calculer.
        composeRule.onNodeWithText(text(R.string.session_tri_format_none_help)).assertExists()
        click(text(R.string.session_tri_format_m))
        composeRule.waitForText(text(R.string.session_tri_chain))
        composeRule.onNodeWithText(text(R.string.session_calculate)).performClick()

        // Résultat, puis enregistrement de la séance MULTISPORT.
        composeRule.waitForText(text(R.string.result_save))
        composeRule.onNodeWithText(text(R.string.result_save)).performClick()
        composeRule.waitFor { runBlocking { sessions.sessions().first() }.isNotEmpty() }
        val stored = runBlocking { sessions.sessions().first() }.single()
        assertEquals(StoredFormat.MULTISPORT, stored.format)

        // Ravito par segment (085-d2) : plan proposé, enregistré, puis horaires des prises (085-d3).
        composeRule.waitForText(text(R.string.home_compose))
        composeRule.onNodeWithText(text(R.string.home_compose)).performClick()
        composeRule.waitForText(text(R.string.fueling_propose))
        click(text(R.string.fueling_propose))
        composeRule.waitForText(text(R.string.fueling_save))
        composeRule.onNodeWithText(text(R.string.fueling_save)).performClick()
        composeRule.waitForText(text(R.string.fueling_open_schedule))
        composeRule.onNodeWithText(text(R.string.fueling_open_schedule)).performClick()
        composeRule.waitForText(text(R.string.schedule_title))
    }
}
