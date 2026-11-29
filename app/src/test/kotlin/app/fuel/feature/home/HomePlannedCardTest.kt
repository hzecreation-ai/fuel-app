package app.fuel.feature.home

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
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

/** Ticket 031 : cartes « Séances prévues » (icônes du plan, invitation) et ordre des sections de l'accueil. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class HomePlannedCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun session(id: Long) = SessionEntity(
        id = id,
        sport = Sport.CYCLING,
        plannedStartAt = 0L,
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
    private val tablet = ProductSnapshot("Pastille sel", ProductType.SALT_TABLET, carbsG = 0.0, iconName = "TABLET")

    private val iconNodes = SemanticsMatcher.keyIsDefined(ShownProductIcon)

    private fun show(planned: List<PlannedSession>, onCompose: (Long) -> Unit = {}, onSchedule: (Long) -> Unit = {}) {
        composeRule.setContent {
            FuelTheme {
                HomeScreen(onNewSession = {}, planned = planned, onCompose = onCompose, onSchedule = onSchedule)
            }
        }
    }

    @Test
    fun `intake times button opens the schedule of its session`() {
        val opened = mutableListOf<Long>()
        show(
            listOf(
                PlannedSession(session(3), hasPlan = true, plan = listOf(PlanPreviewItem("p1", gel, 2.0))),
                PlannedSession(session(8), hasPlan = false)
            ),
            onSchedule = { opened += it }
        )

        // Seule la séance avec un plan propose « Horaires des prises ».
        composeRule.onAllNodesWithText(text(R.string.home_schedule)).assertCountEquals(1)
        composeRule.onNodeWithText(text(R.string.home_schedule))
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(listOf(3L), opened)
    }

    @Test
    fun `a planned session with a plan shows its product icons with quantities`() {
        val plan = listOf(
            PlanPreviewItem("p1", gel, 3.0),
            PlanPreviewItem("p2", drink, 1.5),
            PlanPreviewItem("p3", tablet, 1.0)
        )
        var composed = 0L
        show(listOf(PlannedSession(session(1), hasPlan = true, plan = plan)), onCompose = { composed = it })

        val icons = composeRule.onAllNodes(iconNodes, useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(
            listOf(ProductIcon.GEL, ProductIcon.BOTTLE, ProductIcon.TABLET),
            icons.map { it.config[ShownProductIcon] }
        )
        composeRule.onNodeWithText("×3", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(text(R.string.fueling_quantity_ml, "750"), useUnmergedTree = true).assertExists()
        // Lue d'un tenant, quantités comprises.
        composeRule.onNodeWithContentDescription(
            text(R.string.home_plan_products, "Gel citron ×3, Boisson iso 750 mL, Pastille sel")
        ).assertExists()
        // Plus d'invitation : on modifie le plan existant.
        composeRule.onNodeWithText(text(R.string.home_compose)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.home_edit_plan))
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1L, composed)
        composeRule.onNodeWithText(text(R.string.home_schedule)).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `beyond five products the row ends with plus N, the description names them all`() {
        val plan = (1..7).map { PlanPreviewItem("p$it", gel.copy(name = "Gel $it"), 1.0) }
        show(listOf(PlannedSession(session(1), hasPlan = true, plan = plan)))

        assertEquals(5, composeRule.onAllNodes(iconNodes, useUnmergedTree = true).fetchSemanticsNodes().size)
        composeRule.onNodeWithText("+2", useUnmergedTree = true).assertExists()
        val description = composeRule.onNodeWithContentDescription("Gel 7", substring = true)
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
        assertTrue(description, (1..7).all { description.contains("Gel $it") })
    }

    @Test
    fun `without a plan the card invites to compose the ravito`() {
        var composed = 0L
        show(listOf(PlannedSession(session(4), hasPlan = false)), onCompose = { composed = it })

        composeRule.onNodeWithText(text(R.string.home_plan_none)).assertExists()
        assertEquals(0, composeRule.onAllNodes(iconNodes, useUnmergedTree = true).fetchSemanticsNodes().size)
        composeRule.onNodeWithText(text(R.string.home_compose))
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(4L, composed)
    }

    @Test
    fun `a plan without readable products falls back on the plan ready text`() {
        show(listOf(PlannedSession(session(1), hasPlan = true)))

        composeRule.onNodeWithText(text(R.string.home_plan_ready)).assertExists()
        composeRule.onNodeWithText(text(R.string.home_edit_plan)).assertExists()
    }

    @Test
    fun `sections follow the order Intervals, planned, quick access`() {
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    onNewSession = {},
                    planned = listOf(PlannedSession(session(1), hasPlan = false)),
                    upcoming = UpcomingUi(available = true, connected = true, loading = true)
                )
            }
        }

        // Position non rognée par le défilement (contrairement à `boundsInRoot`).
        fun top(id: Int) = composeRule.onAllNodesWithText(text(id))[0].fetchSemanticsNode().positionInRoot.y
        val upcoming = top(R.string.upcoming_title)
        val planned = top(R.string.home_planned_title)
        val quick = top(R.string.home_quick_access)
        val newSession = top(R.string.home_new_session)
        assertTrue(
            "$upcoming < $planned < $quick < $newSession",
            upcoming < planned && planned < quick && quick < newSession
        )
        composeRule.onNodeWithText(text(R.string.home_new_session))
            .performScrollTo()
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
    }
}
