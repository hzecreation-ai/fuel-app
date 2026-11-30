package app.fuel.feature.home

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.engine.IntensityLevel
import app.fuel.ui.components.ShownProductIcon
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * QA ticket 031 : cartes « Séances prévues » de l'accueil, cas limites (5 / 6 / 12 produits, boisson en mL, plan
 * vide, aucune séance, navigation, mode sombre, écran étroit, cibles ≥ 48 dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h740dp")
class HomePlannedCardQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun session(id: Long, startAt: Long = 0L) = SessionEntity(
        id = id,
        sport = Sport.CYCLING,
        plannedStartAt = startAt,
        durationMin = 90,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.EASY,
        status = SessionStatus.PLANNED,
        origin = SessionOrigin.MANUAL,
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 60.0,
        targetCarbsTotalG = 90.0,
        targetWaterMlph = 500.0,
        targetSodiumMgph = 500.0,
        calcDetailsJson = "{}"
    )

    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0)
    private val drink = ProductSnapshot("Boisson iso", ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0)

    private val iconNodes = SemanticsMatcher.keyIsDefined(ShownProductIcon)

    private fun plan(count: Int) = (1..count).map { PlanPreviewItem("p$it", gel.copy(name = "Gel $it"), 1.0) }

    private fun show(
        planned: List<PlannedSession>,
        dark: Boolean = false,
        onCompose: (Long) -> Unit = {},
        onSchedule: (Long) -> Unit = {}
    ) {
        composeRule.setContent {
            FuelTheme(darkTheme = dark) {
                HomeScreen(onNewSession = {}, planned = planned, onCompose = onCompose, onSchedule = onSchedule)
            }
        }
    }

    private fun iconCount() = composeRule.onAllNodes(iconNodes, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun moreExists(n: Int) =
        composeRule.onAllNodesWithText("+$n", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `exactly five products, five icons and no plus N`() {
        show(listOf(PlannedSession(session(1), hasPlan = true, plan = plan(5))))

        assertEquals(5, iconCount())
        assertTrue((1..9).none { moreExists(it) })
    }

    @Test
    fun `six products, five icons and plus 1`() {
        show(listOf(PlannedSession(session(1), hasPlan = true, plan = plan(6))))

        assertEquals(5, iconCount())
        assertTrue(moreExists(1))
    }

    @Test
    fun `twelve products, five icons and plus 7, all twelve read in the description`() {
        show(listOf(PlannedSession(session(1), hasPlan = true, plan = plan(12))))

        assertEquals(5, iconCount())
        assertTrue(moreExists(7))
        val description = composeRule.onNodeWithContentDescription("Gel 12", substring = true)
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
        assertTrue(
            description,
            (1..12).all { description.contains("Gel $it ×1,") || description.endsWith("Gel $it ×1") }
        )
    }

    @Test
    fun `043 a drink shows its volume in mL even for one container, a single unit shows x1`() {
        val plan = listOf(PlanPreviewItem("p1", drink, 1.0), PlanPreviewItem("p2", gel, 1.0))
        show(listOf(PlannedSession(session(1), hasPlan = true, plan = plan)))

        composeRule.onNodeWithText(text(R.string.fueling_quantity_ml, "500"), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("×1", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.home_plan_products, "Boisson iso 500 mL, Gel citron ×1"))
            .assertExists()
    }

    @Test
    fun `an emptied plan shows Ravito pending and Horaires disabled (ticket 047)`() {
        // Plan vidé puis enregistré : plus aucun élément, hasPlan = false (HomeViewModel).
        show(listOf(PlannedSession(session(1), hasPlan = false, plan = emptyList())))

        composeRule.onNodeWithText(text(R.string.home_compose)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.home_step_plan)).assertHasClickAction().assertIsEnabled()
        composeRule.onNodeWithText(text(R.string.home_step_schedule)).assertIsNotEnabled()
        assertEquals(0, iconCount())
    }

    @Test
    fun `without any planned session the section is hidden and new session stays reachable`() {
        show(emptyList())

        composeRule.onNodeWithText(text(R.string.home_planned_title)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.home_compose)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.home_new_session))
            .performScrollTo()
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `edit the ravito and intake times open the right session`() {
        var composed = 0L
        var scheduled = 0L
        show(
            listOf(
                PlannedSession(session(3, startAt = 0L), hasPlan = true, plan = plan(2)),
                PlannedSession(session(8, startAt = 86_400_000L), hasPlan = true, plan = plan(3)),
                PlannedSession(session(9, startAt = 2 * 86_400_000L), hasPlan = false)
            ),
            onCompose = { composed = it },
            onSchedule = { scheduled = it }
        )

        composeRule.onAllNodesWithText(text(R.string.home_step_plan))[1].performScrollTo().performClick()
        assertEquals(8L, composed)
        composeRule.onAllNodesWithText(text(R.string.home_step_schedule))[0].performScrollTo().performClick()
        assertEquals(3L, scheduled)
        composeRule.onAllNodesWithText(text(R.string.home_step_plan))[2].performScrollTo().performClick()
        assertEquals(9L, composed)
    }

    @Test
    fun `buttons of a card with a plan are at least 48 dp, side by side on a narrow screen`() {
        show(listOf(PlannedSession(session(1), hasPlan = true, plan = plan(6))))

        val edit = composeRule.onNodeWithText(text(R.string.home_step_plan))
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
        val schedule = composeRule.onNodeWithText(text(R.string.home_step_schedule))
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
        // Même hauteur (IntrinsicSize.Min), même ligne.
        assertEquals(edit.height, schedule.height, 1f)
        assertEquals(edit.top, schedule.top, 1f)
        composeRule.onNodeWithText(text(R.string.session_edit)).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(text(R.string.session_delete_confirm)).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `on a 360 dp screen the icons and plus N stay inside the screen`() {
        val plan = listOf(
            PlanPreviewItem("p1", drink, 3.0),
            PlanPreviewItem("p2", drink.copy(name = "Boisson 2"), 2.0)
        ) + plan(5)
        show(listOf(PlannedSession(session(1), hasPlan = true, plan = plan)))

        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val icons = composeRule.onAllNodes(iconNodes, useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(5, icons.size)
        icons.forEach { assertTrue("${it.boundsInRoot} dans $root", it.boundsInRoot.right <= root.right) }
        val more = composeRule.onNodeWithText("+2", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("$more dans $root", more.right <= root.right)
    }

    /** BUG-035 : à 360 dp, 5 icônes + « +N » dépassent la largeur utile de la carte, « +N » passe seul à la ligne. */
    @Test
    fun `on a 360 dp screen plus N stays on the line of the icons`() {
        show(listOf(PlannedSession(session(1), hasPlan = true, plan = plan(6))))

        val icons = composeRule.onAllNodes(iconNodes, useUnmergedTree = true).fetchSemanticsNodes()
        val more = composeRule.onNodeWithText("+1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("$more sous ${icons.first().boundsInRoot}", more.top < icons.first().boundsInRoot.bottom)
    }

    /** Ticket 043 (CA2) : avec un badge « ×1 » sous chaque icône, la rangée tient sur une ligne et « +N » est juste. */
    @Test
    fun `043 on a 360 dp screen every icon shows x1 and plus N stays right and on the line`() {
        show(listOf(PlannedSession(session(1), hasPlan = true, plan = plan(7))))

        val icons = composeRule.onAllNodes(iconNodes, useUnmergedTree = true).fetchSemanticsNodes()
        val badges = composeRule.onAllNodesWithText("×1", useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(icons.size, badges.size)
        assertTrue(moreExists(7 - icons.size))
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val more = composeRule.onNodeWithText("+${7 - icons.size}", useUnmergedTree = true).fetchSemanticsNode()
            .boundsInRoot
        val top = icons.first().boundsInRoot
        assertTrue("$more sur la ligne de $top", more.top < top.bottom && more.right <= root.right)
        (icons + badges).forEach { assertTrue("${it.boundsInRoot} dans $root", it.boundsInRoot.right <= root.right) }
    }

    @Test
    fun `dark mode renders the icons, badges and both kinds of cards`() {
        show(
            listOf(
                PlannedSession(session(1), hasPlan = true, plan = listOf(PlanPreviewItem("p1", drink, 1.5)) + plan(6)),
                PlannedSession(session(2, startAt = 86_400_000L), hasPlan = false)
            ),
            dark = true
        )

        assertEquals(
            listOf(ProductIcon.BOTTLE) + List(4) { ProductIcon.GEL },
            composeRule.onAllNodes(iconNodes, useUnmergedTree = true).fetchSemanticsNodes()
                .map { it.config[ShownProductIcon] }
        )
        composeRule.onNodeWithText(text(R.string.fueling_quantity_ml, "750"), useUnmergedTree = true).assertExists()
        assertTrue(moreExists(2))
        // Ticket 047 : « Ravito » sur les deux cartes (avec et sans plan), 48 dp chacun.
        composeRule.onAllNodesWithText(text(R.string.home_step_plan))[0].assertHeightIsAtLeast(48.dp)
        composeRule.onAllNodesWithText(text(R.string.home_step_plan))[1].assertHeightIsAtLeast(48.dp)
    }
}
