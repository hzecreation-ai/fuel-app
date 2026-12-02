package app.fuel.feature.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import app.fuel.R
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.feature.home.HomeSessionsFixtures.clock
import app.fuel.feature.home.HomeSessionsFixtures.session
import app.fuel.feature.home.HomeSessionsFixtures.today
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LightPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 081 (§77 de `docs/tests.md`) : pastilles produit sous le calendrier, texte des pastilles jamais rogné à
 * 200 % (mesuré avec le rendu natif), contrastes AA des pastilles en clair et en sombre.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp")
class PlanProductsQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0, iconName = "FLASK")
    private val drink = ProductSnapshot("Boisson iso", ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0)
    private val salt = ProductSnapshot("Pastille sel", ProductType.SALT_TABLET, carbsG = 0.0, sodiumMg = 250.0)

    /** Boisson en premier (« 1 500 mL », la pastille la plus large), puis un nombre au centième. */
    private val wide = PlannedSession(
        session(10, today, 10, 0, 180, "Sortie longue"),
        hasPlan = true,
        hasSchedule = true,
        plan = listOf(
            PlanPreviewItem("p2", drink, 3.0),
            PlanPreviewItem("p1", gel, 1.25),
            PlanPreviewItem("p3", salt, 2.0)
        )
    )
    private val noPlan = PlannedSession(session(12, today, 20, 0, 60, "Footing"), hasPlan = false)
    private val sessions = listOf(wide, noPlan)

    private fun rows(): List<SemanticsNode> =
        composeRule.onAllNodesWithTag(HomeTestTags.PLAN_PRODUCTS, useUnmergedTree = true).fetchSemanticsNodes()

    private fun SemanticsNode.placed(tag: String): List<SemanticsNode> = children.flatMap { child ->
        val self = if (child.config.getOrElseNullable(SemanticsProperties.TestTag) { null } == tag &&
            child.layoutInfo.isPlaced
        ) {
            listOf(child)
        } else {
            emptyList()
        }
        self + child.placed(tag)
    }

    @Test
    fun `calendar tab, the day's sessions with a plan show their products, none without plan (CA3, CA5)`() {
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = sessions,
                    agenda = HomeAgenda(sessions = sessions, items = emptyList()),
                    today = today,
                    clock = clock,
                    tab = HomeTab.CALENDAR,
                    showPlanProducts = true
                )
            }
        }
        composeRule.waitForIdle()
        // Héros + ligne de 10 h sous le calendrier ; rien pour « Footing » (sans plan).
        val found = rows()
        assertEquals(2, found.size)
        found.forEach { node ->
            val text = node.config[SemanticsProperties.ContentDescription].joinToString().replace(SPACES, " ")
            assertEquals("Plan de ravito : Boisson iso 1 500 mL, Gel citron ×1,25, Pastille sel ×2", text)
        }
    }

    /**
     * Largeur naturelle des quantités mesurée avec la même police et la même échelle ; une pastille placée plus étroite
     * que « forme + écart + texte + marge » aurait son texte rogné (maxLines = 1, sans points de suspension).
     */
    private fun assertNoClippedChip(fontScale: Float) {
        var quantities = emptyList<String>()
        val textWidths = mutableMapOf<String, Int>()
        var px = 0f
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme {
                    val measurer = rememberTextMeasurer()
                    val style = MaterialTheme.typography.labelLarge
                    quantities = listOf(
                        stringResource(R.string.home_plan_ml, PlanPreviews.millilitresFigure(1_500L)),
                        stringResource(R.string.home_plan_units, PlanPreviews.unitsFigure(1.25)),
                        stringResource(R.string.home_plan_units, PlanPreviews.unitsFigure(2.0))
                    )
                    quantities.forEach { q ->
                        textWidths[q] = measurer.measure(q, style).size.width
                    }
                    px = LocalDensity.current.density
                    HomeScreen(
                        planned = sessions,
                        agenda = HomeAgenda(sessions = sessions, items = emptyList()),
                        today = today,
                        clock = clock,
                        tab = HomeTab.LIST,
                        showPlanProducts = true
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val chipExtra = (FuelDimens.statusPillHeight + FuelDimens.gridUnit + FuelDimens.gridUnit * 3).value * px
        val found = rows()
        assertEquals(2, found.size)
        found.forEach { assertTrue("rangée non placée", it.boundsInRoot.width > 0f) }
        found.forEach { node ->
            node.placed(HomeTestTags.PLAN_PRODUCT_CHIP).forEachIndexed { index, chip ->
                val needed = chipExtra + textWidths.getValue(quantities[index])
                val actual = chip.boundsInRoot.width
                assertTrue(
                    "pastille « ${quantities[index]} » rognée à ${fontScale * 100} % : $actual px < $needed px " +
                        "(rangée ${node.boundsInRoot.width} px)",
                    actual >= needed - 1f
                )
            }
        }
    }

    @Test
    fun `200 percent on 360 dp, no chip text is clipped on the hero or the rows (CA6)`() {
        assertNoClippedChip(2f)
    }

    @Test
    fun `100 percent on 360 dp, no chip text is clipped (CA3)`() {
        assertNoClippedChip(1f)
    }

    @Test
    fun `chip text and plus N are AA on their container, light and dark`() {
        listOf("clair" to LightPalette, "sombre" to DarkPalette).forEach { (mode, p) ->
            val ratio = contrast(p.onSurface, p.surfaceContainerHighest)
            assertTrue("$mode : $ratio < 4,5", ratio >= AA_TEXT)
        }
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }

    private companion object {
        const val AA_TEXT = 4.5
        val SPACES = Regex("[\u00A0\u202F\u2009]")
    }
}
