package app.fuel.feature.fueling

import app.fuel.engine.CompositionParameters
import app.fuel.engine.composition.GaugeStatus
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.composition.NutrientGauge
import app.fuel.ui.components.GaugeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phrase d'état et état visuel des jauges du ravito (ticket 066), à partir des états du moteur. */
class FuelingGaugeModelTest {
    private val parameters = CompositionParameters()

    /** Séparateur des milliers : espace insécable U+00A0 (BUG-101). */
    private val thin = ' '

    private fun gauge(nutrient: Nutrient, planned: Double, target: Double, status: GaugeStatus) =
        NutrientGauge(nutrient, planned, target, if (target > 0.0) planned / target else null, status)

    private fun display(gauge: NutrientGauge, planEmpty: Boolean = false) =
        FuelingGaugeModel.display(gauge, parameters, planEmpty)

    @Test
    fun `below the target says what is missing, in displayed values`() {
        val d = display(gauge(Nutrient.WATER, 1_000.0, 1_500.0, GaugeStatus.BELOW))
        assertEquals(GaugeState.Below, d.state)
        assertEquals(GaugePhrase.MISSING, d.phrase)
        assertEquals("1${thin}000", d.planned)
        assertEquals("1${thin}500", d.target)
        assertEquals("500", d.gap)
    }

    @Test
    fun `above the target says how much is too much`() {
        val d = display(gauge(Nutrient.SODIUM, 1_400.0, 1_250.0, GaugeStatus.ABOVE))
        assertEquals(GaugeState.Above, d.state)
        assertEquals(GaugePhrase.EXCESS, d.phrase)
        assertEquals("150", d.gap)
    }

    @Test
    fun `in the target has no gap and uses the engine status, not a new tolerance`() {
        val d = display(gauge(Nutrient.CARBS, 180.0, 188.0, GaugeStatus.IN_RANGE))
        assertEquals(GaugeState.InTarget, d.state)
        assertEquals(GaugePhrase.IN_TARGET, d.phrase)
        assertNull(d.gap)
        // Le moteur décide : un prévu à 50 % « dans la cible » reste dans la cible.
        assertEquals(GaugePhrase.IN_TARGET, display(gauge(Nutrient.CARBS, 50.0, 100.0, GaugeStatus.IN_RANGE)).phrase)
    }

    @Test
    fun `gap keeps the decimals shown for the planned value (M5)`() {
        // 89,6 g sur 100 g : le prévu s'affiche avec une décimale, l'écart aussi.
        val d = display(gauge(Nutrient.CARBS, 89.6, 100.0, GaugeStatus.BELOW))
        assertEquals("89,6", d.planned)
        assertEquals("10,4", d.gap)
    }

    @Test
    fun `gap is computed from the rounded target that is displayed`() {
        val d = display(gauge(Nutrient.CARBS, 100.0, 187.5, GaugeStatus.BELOW))
        assertEquals("188", d.target)
        assertEquals("88", d.gap)
    }

    @Test
    fun `an empty plan shows empty gauges whatever the engine status`() {
        val d = display(gauge(Nutrient.CARBS, 0.0, 90.0, GaugeStatus.BELOW), planEmpty = true)
        assertEquals(GaugeState.Empty, d.state)
        assertEquals(GaugePhrase.MISSING, d.phrase)
        assertEquals("90", d.gap)
    }

    @Test
    fun `drinking by thirst is neutral`() {
        val d = display(gauge(Nutrient.WATER, 0.0, 0.0, GaugeStatus.BY_THIRST))
        assertEquals(GaugeState.Empty, d.state)
        assertEquals(GaugePhrase.BY_THIRST, d.phrase)
        assertNull(d.gap)
    }

    @Test
    fun `a gap too small to be written falls back to the state word`() {
        // Cible minuscule : 0,4 mg au-dessus d'une cible de 0 mg s'arrondit à 0.
        val above = display(gauge(Nutrient.SODIUM, 0.4, 0.0, GaugeStatus.ABOVE))
        assertEquals(GaugePhrase.ABOVE_WORD, above.phrase)
        assertNull(above.gap)
        val below = display(gauge(Nutrient.SODIUM, 0.4, 0.4, GaugeStatus.BELOW))
        assertEquals(GaugePhrase.BELOW_WORD, below.phrase)
    }

    @Test
    fun `state mapping follows the engine status`() {
        assertEquals(GaugeState.Below, FuelingGaugeModel.state(GaugeStatus.BELOW, planEmpty = false))
        assertEquals(GaugeState.InTarget, FuelingGaugeModel.state(GaugeStatus.IN_RANGE, planEmpty = false))
        assertEquals(GaugeState.Above, FuelingGaugeModel.state(GaugeStatus.ABOVE, planEmpty = false))
        assertEquals(GaugeState.Empty, FuelingGaugeModel.state(GaugeStatus.BY_THIRST, planEmpty = false))
        assertEquals(GaugeState.Empty, FuelingGaugeModel.state(GaugeStatus.ABOVE, planEmpty = true))
    }

    @Test
    fun `gauges are pinned only while they stand three abreast`() {
        assertTrue(FuelingGaugeModel.pinGauges(1f, PORTRAIT))
        assertTrue(FuelingGaugeModel.pinGauges(1.1f, PORTRAIT))
        assertFalse(FuelingGaugeModel.pinGauges(1.15f, PORTRAIT))
        assertFalse(FuelingGaugeModel.pinGauges(2f, PORTRAIT))
    }

    /** BUG-200 : épinglées seulement si la fenêtre fait au moins 480 dp de haut (bornes 479 / 480). */
    @Test
    fun `gauges are pinned only in a window at least 480 dp high`() {
        assertEquals(480f, FuelingGaugeModel.PIN_MIN_WINDOW_HEIGHT_DP, 0f)
        assertTrue(FuelingGaugeModel.pinGauges(1f, 480f))
        assertFalse(FuelingGaugeModel.pinGauges(1f, 479f))
        assertFalse(FuelingGaugeModel.pinGauges(1f, 479.9f))
        // Paysage d'un téléphone courant (Galaxy S25 ≈ 384 dp de haut, Robolectric 360 dp).
        assertFalse(FuelingGaugeModel.pinGauges(1f, 384f))
        assertFalse(FuelingGaugeModel.pinGauges(1f, 360f))
        // Fenêtre haute mais grande police : la règle de la police reste (défilent).
        assertFalse(FuelingGaugeModel.pinGauges(2f, 480f))
        // Fenêtre basse et grande police : défilent.
        assertFalse(FuelingGaugeModel.pinGauges(2f, 360f))
    }

    /** Hauteur pas encore mesurée (0) : la police seule décide, comme avant BUG-200. */
    @Test
    fun `an unmeasured window height leaves the decision to the font scale`() {
        assertTrue(FuelingGaugeModel.pinGauges(1f, 0f))
        assertFalse(FuelingGaugeModel.pinGauges(2f, 0f))
    }

    private companion object {
        const val PORTRAIT = 780f
    }
}
