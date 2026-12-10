package app.fuel.feature.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.Density
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.feature.home.HomeSessionsFixtures.clock
import app.fuel.feature.home.HomeSessionsFixtures.session
import app.fuel.feature.home.HomeSessionsFixtures.today
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 081 : réglage « Afficher les produits du ravito sur les séances planifiées » sur l'accueil (CA3 à CA7) :
 * bloc héros et lignes de « Mes séances », pastilles avec quantité, « +N », séance sans plan, police 200 %.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp")
class PlanProductsSettingTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0, iconName = "FLASK")
    private val drink = ProductSnapshot("Boisson iso", ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0)
    private val salt = ProductSnapshot("Pastille sel", ProductType.SALT_TABLET, carbsG = 0.0, sodiumMg = 250.0)

    /** Séance du héros (10 h, prête) : gel ×4, boisson 750 mL, pastille de sel ×2. */
    private val ready = PlannedSession(
        session(10, today, 10, 0, 120, "Sortie longue"),
        hasPlan = true,
        hasSchedule = true,
        plan = listOf(
            PlanPreviewItem("p1", gel, 4.0),
            PlanPreviewItem("p2", drink, 1.5),
            PlanPreviewItem("p3", salt, 2.0)
        )
    )

    /** Séance de 18 h avec sept produits : au plus cinq pastilles, puis « +N ». */
    private val many = PlannedSession(
        session(11, today, 18, 0, 180, "Brevet"),
        hasPlan = true,
        plan = (1..7).map { PlanPreviewItem("p1$it", gel.copy(name = "Gel $it"), 1.0) }
    )

    /** Séance de 20 h sans plan de ravito (CA5). */
    private val noPlan = PlannedSession(session(12, today, 20, 0, 60, "Footing"), hasPlan = false)

    private val sessions = listOf(ready, many, noPlan)

    private fun show(enabled: () -> Boolean, fontScale: Float = 1f) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme {
                    HomeScreen(
                        planned = sessions,
                        agenda = HomeAgenda(sessions = sessions, items = emptyList()),
                        today = today,
                        clock = clock,
                        tab = HomeTab.LIST,
                        showPlanProducts = enabled()
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun rows(): List<SemanticsNode> =
        composeRule.onAllNodesWithTag(HomeTestTags.PLAN_PRODUCTS, useUnmergedTree = true).fetchSemanticsNodes()

    private fun SemanticsNode.description(): String =
        config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.joinToString()

    /** Descendants placés (dessinés) portant l'étiquette [tag] : les « +N » non retenus sont composés mais pas placés. */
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

    private fun SemanticsNode.chips(): Int = placed(HomeTestTags.PLAN_PRODUCT_CHIP).size

    private fun SemanticsNode.hidden(): Int =
        placed(HomeTestTags.PLAN_PRODUCTS_MORE).singleOrNull()?.config?.get(HiddenPlanProducts) ?: 0

    @Test
    fun `off by default, nothing changes on the home screen (CA2, CA4)`() {
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = sessions,
                    agenda = HomeAgenda(sessions = sessions, items = emptyList()),
                    today = today,
                    clock = clock,
                    tab = HomeTab.LIST
                )
            }
        }
        composeRule.onAllNodesWithTag(HomeTestTags.PLAN_PRODUCTS, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `on, the hero and each row with a plan show their products with quantities (CA3, CA5)`() {
        show(enabled = { true })

        val found = rows()
        // Héros (séance de 10 h) + lignes de 10 h et de 18 h ; rien pour la séance sans plan.
        assertEquals(3, found.size)
        val readyRows = found.filter { "Gel citron" in it.description() }
        assertEquals(2, readyRows.size)
        readyRows.forEach { node ->
            assertEquals(
                "Plan de ravito : Gel citron ×4, Boisson iso 750 mL, Pastille sel ×2",
                node.description()
            )
            // Rien de perdu : ce qui ne tient pas (ligne étroite à côté de « lecture » et du menu) est dans « +N ».
            assertTrue(node.chips() >= 1)
            assertEquals(3, node.chips() + node.hidden())
        }
        // Le bloc héros, pleine largeur, montre les trois pastilles.
        assertTrue(readyRows.any { it.chips() == 3 })
        assertFalse(found.any { "Footing" in it.description() })
    }

    @Test
    fun `beyond the room, the row ends with plus N and still reads every product (CA3)`() {
        show(enabled = { true })

        val node = rows().single { "Gel 7" in it.description() }
        // Au plus cinq pastilles, le reste dans « +N » : rien n'est perdu.
        assertTrue("pastilles affichées : ${node.chips()}", node.chips() in 1..PlanPreviews.MAX_ICONS)
        assertTrue(node.hidden() >= 2)
        assertEquals(7, node.chips() + node.hidden())
        (1..7).forEach { assertTrue(node.description().contains("Gel $it ×1")) }
    }

    @Test
    fun `200 percent font on 360 dp keeps every chip inside its row, nothing lost (CA6)`() {
        show(enabled = { true }, fontScale = 2f)

        val found = rows()
        assertEquals(3, found.size)
        found.forEach { node ->
            val total = if ("Gel 7" in node.description()) 7 else 3
            assertTrue(node.chips() >= 1)
            assertEquals(total, node.chips() + node.hidden())
            // BUG-198 : à 200 %, le repli se fait **faute de place** et pas seulement au plafond de nombre : chaque
            // rangée cache plus de pastilles que le seul plafond n'en cacherait (mesuré : 1, 2 et 5 cachées).
            val hiddenByCap = total - minOf(total, PlanPreviews.MAX_ICONS)
            assertTrue(
                "${node.description()} : ${node.hidden()} cachée(s), le plafond seul en cache $hiddenByCap",
                node.hidden() > hiddenByCap
            )
            // Bornes non rognées : une rangée sous le pli aurait des bornes rognées vides (vérification vide).
            val row = node.unclipped()
            assertTrue("rangée vide : $row", row.width > 0f)
            val shown = node.placed(HomeTestTags.PLAN_PRODUCT_CHIP) + node.placed(HomeTestTags.PLAN_PRODUCTS_MORE)
            shown.forEach { chip ->
                val bounds = chip.unclipped()
                assertTrue(
                    "pastille hors de sa rangée : $bounds / $row",
                    bounds.right <= row.right + 0.5f && bounds.left >= row.left - 0.5f
                )
            }
        }
    }

    /** Rectangle du nœud dans la racine, sans rognage par la zone visible (pixels). */
    private fun SemanticsNode.unclipped(): Rect =
        Rect(positionInRoot.x, positionInRoot.y, positionInRoot.x + size.width, positionInRoot.y + size.height)

    @Test
    fun `switching the setting applies at once, without restarting (CA7)`() {
        var enabled by mutableStateOf(false)
        show(enabled = { enabled })
        assertEquals(0, rows().size)

        enabled = true
        composeRule.waitForIdle()
        assertEquals(3, rows().size)

        enabled = false
        composeRule.waitForIdle()
        assertEquals(0, rows().size)
    }
}
