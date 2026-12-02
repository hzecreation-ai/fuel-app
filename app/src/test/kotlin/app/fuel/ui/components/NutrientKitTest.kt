package app.fuel.ui.components

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.engine.composition.Nutrient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 059 : logique pure du kit (niveau des jauges, nutriment principal, présentation en ligne, BUG-101). */
class NutrientKitTest {
    // CA3 : niveau de jauge.

    @Test
    fun `nothing planned gives an empty gauge`() {
        assertEquals(0f, NutrientKit.level(0.0, 188.0), 0f)
        assertEquals(GaugeVisual(0f, false), NutrientKit.gaugeVisual(0.0, 188.0, GaugeState.Below))
    }

    @Test
    fun `level is realized over target`() {
        assertEquals(0.5f, NutrientKit.level(750.0, 1_500.0), 1e-6f)
        assertEquals(180f / 188f, NutrientKit.level(180.0, 188.0), 1e-6f)
    }

    @Test
    fun `realized equal to target gives a full gauge`() {
        assertEquals(GaugeVisual(1f, false), NutrientKit.gaugeVisual(188.0, 188.0, GaugeState.InTarget))
    }

    @Test
    fun `above target stays full and overflows only in the Above state`() {
        assertEquals(GaugeVisual(1f, true), NutrientKit.gaugeVisual(1_400.0, 1_250.0, GaugeState.Above))
        // Tolérance décidée par l'appelant : un léger dépassement « dans la cible » ne déborde pas.
        assertEquals(GaugeVisual(1f, false), NutrientKit.gaugeVisual(190.0, 188.0, GaugeState.InTarget))
    }

    @Test
    fun `zero or invalid target does not crash`() {
        assertEquals(0f, NutrientKit.level(0.0, 0.0), 0f)
        assertEquals(1f, NutrientKit.level(300.0, 0.0), 0f)
        assertEquals(1f, NutrientKit.level(300.0, -5.0), 0f)
        assertEquals(1f, NutrientKit.level(300.0, Double.NaN), 0f)
        assertEquals(0f, NutrientKit.level(Double.NaN, 100.0), 0f)
        assertEquals(0f, NutrientKit.level(-10.0, 100.0), 0f)
    }

    @Test
    fun `empty state shows the track only whatever the values`() {
        assertEquals(GaugeVisual(0f, false), NutrientKit.gaugeVisual(500.0, 100.0, GaugeState.Empty))
    }

    // CA5 : bascule en présentation en ligne au-delà de 130 %.

    @Test
    fun `inline layout beyond 130 percent font scale`() {
        assertFalse(NutrientKit.usesInlineLayout(1f))
        assertFalse(NutrientKit.usesInlineLayout(1.3f))
        assertTrue(NutrientKit.usesInlineLayout(1.5f))
        assertTrue(NutrientKit.usesInlineLayout(2f))
    }

    @Test
    fun `gauges go inline from 115 percent font scale (BUG-104)`() {
        assertFalse(NutrientKit.usesGaugeInlineLayout(1f))
        assertFalse(NutrientKit.usesGaugeInlineLayout(1.1f))
        assertTrue(NutrientKit.usesGaugeInlineLayout(1.15f))
        assertTrue(NutrientKit.usesGaugeInlineLayout(1.1499999f))
        assertTrue(NutrientKit.usesGaugeInlineLayout(1.3f))
        assertTrue(NutrientKit.usesGaugeInlineLayout(2f))
        // Les badges gardent leur seuil de 130 %.
        assertFalse(NutrientKit.usesInlineLayout(1.15f))
    }

    // BUG-101 : espace des milliers visible dans les chiffres du kit.

    @Test
    fun `narrow no-break space of thousands is widened`() {
        assertEquals("1 500", NutrientKit.widenThousands("1 500"))
        assertEquals("12 345 678", NutrientKit.widenThousands("12 345 678"))
        assertEquals("75", NutrientKit.widenThousands("75"))
        assertEquals("350,5", NutrientKit.widenThousands("350,5"))
    }

    // CA6 et décision du PO du 01/12/2026 : nutriment principal d'un produit.

    @Test
    fun `one main nutrient per product type`() {
        val expected = mapOf(
            ProductType.GEL to Nutrient.CARBS,
            ProductType.BAR to Nutrient.CARBS,
            ProductType.DRINK to Nutrient.WATER,
            ProductType.FOOD to Nutrient.CARBS,
            ProductType.HOMEMADE_GEL to Nutrient.CARBS,
            ProductType.OTHER to Nutrient.CARBS,
            ProductType.SALT_TABLET to Nutrient.SODIUM
        )
        assertEquals(ProductType.entries.toSet(), expected.keys)
        expected.forEach { (type, nutrient) ->
            assertEquals("$type", nutrient, NutrientKit.mainNutrient(type, carbsG = 25.0, sodiumMg = 50.0))
        }
    }

    @Test
    fun `a drink is always an arch whatever its content`() {
        assertEquals(Nutrient.WATER, NutrientKit.mainNutrient(ProductType.DRINK, 0.0, null))
        assertEquals(Nutrient.WATER, NutrientKit.mainNutrient(ProductType.DRINK, 80.0, 0.0))
        assertEquals(Nutrient.WATER, NutrientKit.mainNutrient(ProductType.DRINK, 0.0, 1_000.0))
    }

    @Test
    fun `a salt tablet is a gem even without sodium`() {
        assertEquals(Nutrient.SODIUM, NutrientKit.mainNutrient(ProductType.SALT_TABLET, 0.0, null))
        assertEquals(Nutrient.SODIUM, NutrientKit.mainNutrient(ProductType.SALT_TABLET, 2.0, 300.0))
    }

    @Test
    fun `salty product without carbs entered as other is a gem`() {
        assertEquals(Nutrient.SODIUM, NutrientKit.mainNutrient(ProductType.OTHER, 0.0, 200.0))
        assertEquals(Nutrient.CARBS, NutrientKit.mainNutrient(ProductType.OTHER, 0.0, 0.0))
        assertEquals(Nutrient.CARBS, NutrientKit.mainNutrient(ProductType.OTHER, 0.0, null))
    }

    @Test
    fun `thresholds of rule 3`() {
        assertEquals(Nutrient.CARBS, NutrientKit.mainNutrient(ProductType.OTHER, 5.0, 400.0))
        assertEquals(Nutrient.SODIUM, NutrientKit.mainNutrient(ProductType.OTHER, 4.9, 100.0))
        assertEquals(Nutrient.CARBS, NutrientKit.mainNutrient(ProductType.OTHER, 4.9, 99.9))
        // Un gel salé reste une fleur : le glucide est sa raison d'être.
        assertEquals(Nutrient.CARBS, NutrientKit.mainNutrient(ProductType.GEL, 22.0, 200.0))
        // Même un gel sans glucides saisis passe par la règle 3.
        assertEquals(Nutrient.SODIUM, NutrientKit.mainNutrient(ProductType.GEL, 0.0, 150.0))
    }

    @Test
    fun `entity and snapshot use the same rule`() {
        val tablet = ProductEntity(name = "Capsule", type = ProductType.OTHER, carbsG = 0.0, sodiumMg = 250.0)
        assertEquals(Nutrient.SODIUM, tablet.mainNutrient)
        assertEquals(Nutrient.SODIUM, ProductSnapshot.of(tablet).mainNutrient)
        val drink = ProductSnapshot("Boisson", ProductType.DRINK, carbsG = 60.0, volumeMl = 500.0)
        assertEquals(Nutrient.WATER, drink.mainNutrient)
    }
}
