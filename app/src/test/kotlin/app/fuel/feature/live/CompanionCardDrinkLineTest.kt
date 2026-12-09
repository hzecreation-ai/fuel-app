package app.fuel.feature.live

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakePortion
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Stock
import app.fuel.domain.CompanionPlanModel
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * BUG-210 : sur la carte accompagnateur, « 250 mL » tient sur une ligne (jamais « 250 m » / « L »), à 100 % comme à
 * 200 %, sur la largeur de référence des captures (360 dp). Arrêts de la 2 h 10 Seuil du ticket 119 (produits intégrés :
 * ½ bidon, 1 barre de 40 g, 1 pastille de sel), glucides entiers.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class CompanionCardDrinkLineTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val min = 60_000L
    private val drink = ProductSnapshot("Bidon 500 mL 60 g/L", ProductType.DRINK, carbsG = 30.0, volumeMl = 500.0)
    private val bar = ProductSnapshot("Barre 40 g", ProductType.BAR, carbsG = 40.0)
    private val salt =
        ProductSnapshot("Pastille de sel 200 mg", ProductType.SALT_TABLET, carbsG = 0.0, sodiumMg = 200.0)

    private fun intake(id: Long, offsetMin: Int) = ScheduledIntakeEntity(
        id = id,
        sessionId = 1,
        plannedOffsetSec = offsetMin * 60,
        kind = IntakeKind.EAT,
        label = "Prise $id",
        carbsG = 55.0,
        waterMl = 250.0,
        sodiumMg = 350.0,
        portionsJson = Stock.encode(listOf(IntakePortion(10, 0.5), IntakePortion(11, 1.0), IntakePortion(12, 1.0)))
    )

    private fun item(id: Long, productId: Long, snapshot: ProductSnapshot) = SessionItemEntity(
        id = id,
        sessionId = 1,
        productId = productId,
        productSnapshotJson = snapshot.toJson(),
        quantity = 1.0
    )

    private val details = SessionDetails(
        LiveFixtures.session(status = SessionStatus.PLANNED, startedAt = null, durationMin = 130)
            .copy(plannedStartAt = 8 * 60 * min),
        items = listOf(item(1, 10, drink), item(2, 11, bar), item(3, 12, salt)),
        intakes = listOf(intake(1, 60), intake(2, 90)),
        feedback = null
    )

    private fun drinkLineCounts(fontScale: Float): List<Int> {
        val stops = CompanionPlanModel.stops(details)
        assertEquals(listOf(250.0, 250.0), stops.map { it.drinkMl })
        assertTrue(stops.all { it.carbsG % 1.0 == 0.0 })
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme {
                    Surface { CompanionCardScreen(CompanionCardUi(true, details, stops), onBack = {}, ZoneOffset.UTC) }
                }
            }
        }
        val nodes = composeRule.onAllNodesWithText("250 mL", useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(2, nodes.size)
        return nodes.map { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            layouts.single().lineCount
        }
    }

    @Test
    fun `250 mL stays on one line at 100 percent`() {
        assertEquals(listOf(1, 1), drinkLineCounts(1f))
    }

    @Test
    fun `250 mL stays on one line at 200 percent`() {
        assertEquals(listOf(1, 1), drinkLineCounts(2f))
    }
}
