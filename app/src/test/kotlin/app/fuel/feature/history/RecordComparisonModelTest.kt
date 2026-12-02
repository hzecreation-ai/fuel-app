package app.fuel.feature.history

import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.engine.CompositionParameters
import app.fuel.engine.EngineParameters
import app.fuel.engine.composition.Nutrient
import app.fuel.testing.LiveFixtures
import app.fuel.ui.components.GaugeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 071 : phrases d'état de l'historique (décisions du PO du 01/12/2026, R1 à R4 et R6), tests aux bornes. */
class RecordComparisonModelTest {
    private val parameters = EngineParameters.DEFAULT.composition
    private val min = 60_000L

    private fun carbs(planned: Double, realized: Double) = RecordComparisonModel.compare(
        Nutrient.CARBS,
        NutrientRecord(planned, realized, 0.0),
        parameters.inRangeTolerance,
        parameters.inRangeTolerance
    )

    private fun water(planned: Double, realized: Double, estimated: Double = 0.0) = RecordComparisonModel.compare(
        Nutrient.WATER,
        NutrientRecord(planned, realized - estimated, estimated),
        parameters.inRangeTolerance,
        parameters.inRangeTolerance
    )

    private fun sodium(planned: Double, realized: Double) = RecordComparisonModel.compare(
        Nutrient.SODIUM,
        NutrientRecord(planned, realized, 0.0),
        parameters.sodiumLowerTolerance,
        parameters.inRangeTolerance
    )

    private fun assertGap(expected: PlanGap, amount: Double, actual: NutrientComparison) {
        assertEquals(expected, actual.gap)
        assertEquals(amount, actual.amount, 0.0)
    }

    @Test
    fun `the tolerance is the one of the fueling gauges, read from the engine parameters`() {
        assertEquals(0.10, parameters.inRangeTolerance, 0.0)
        assertEquals(0.20, parameters.sodiumLowerTolerance, 0.0)
    }

    @Test
    fun `R1 carbs planned 190 g - bounds of as planned are included`() {
        assertGap(PlanGap.AS_PLANNED, 0.0, carbs(190.0, 171.0))
        assertGap(PlanGap.LESS, 20.0, carbs(190.0, 170.0))
        assertGap(PlanGap.AS_PLANNED, 0.0, carbs(190.0, 209.0))
        assertGap(PlanGap.MORE, 20.0, carbs(190.0, 210.0))
        assertGap(PlanGap.AS_PLANNED, 0.0, carbs(190.0, 190.0))
    }

    @Test
    fun `R2 sodium planned 1000 mg - minus 20 percent, plus 10 percent`() {
        assertGap(PlanGap.AS_PLANNED, 0.0, sodium(1_000.0, 800.0))
        assertGap(PlanGap.LESS, 210.0, sodium(1_000.0, 790.0))
        assertGap(PlanGap.AS_PLANNED, 0.0, sodium(1_000.0, 1_100.0))
        assertGap(PlanGap.MORE, 110.0, sodium(1_000.0, 1_110.0))
    }

    @Test
    fun `R3 water is compared on the value shown, rounded to 10 mL`() {
        val near = water(1_500.0, 1_348.0)
        assertEquals(1_350.0, near.realized, 0.0)
        assertGap(PlanGap.AS_PLANNED, 0.0, near)
        val below = water(1_500.0, 1_344.0)
        assertEquals(1_340.0, below.realized, 0.0)
        assertGap(PlanGap.LESS, 160.0, below)
    }

    @Test
    fun `R4 by thirst has no arrow, nothing planned and nothing taken is not planned`() {
        val thirst = RecordComparisonModel.compare(
            Nutrient.WATER,
            NutrientRecord(0.0, 0.0, 0.0, byThirst = true),
            0.1,
            0.1
        )
        assertEquals(PlanGap.BY_THIRST, thirst.gap)
        assertEquals(GaugeState.Empty, thirst.gap.gaugeState)
        val none = carbs(0.0, 0.0)
        assertEquals(PlanGap.NOT_PLANNED, none.gap)
        assertEquals(GaugeState.Empty, none.gap.gaugeState)
    }

    @Test
    fun `something taken without a plan is off plan, shown as above`() {
        val off = carbs(0.0, 20.0)
        assertGap(PlanGap.OFF_PLAN, 20.0, off)
        assertEquals(GaugeState.Above, off.gap.gaugeState)
    }

    @Test
    fun `gauge states follow the gap`() {
        assertEquals(GaugeState.InTarget, PlanGap.AS_PLANNED.gaugeState)
        assertEquals(GaugeState.Below, PlanGap.LESS.gaugeState)
        assertEquals(GaugeState.Above, PlanGap.MORE.gaugeState)
    }

    @Test
    fun `values are rounded half up to the step of each nutrient, estimates too`() {
        assertEquals(1_350.0, RecordComparisonModel.roundTo(1_345.0, 10.0), 0.0)
        assertEquals(1_340.0, RecordComparisonModel.roundTo(1_344.9, 10.0), 0.0)
        assertEquals(141.0, RecordComparisonModel.roundTo(140.5, 1.0), 0.0)
        assertEquals(0.0, RecordComparisonModel.roundTo(Double.NaN, 1.0), 0.0)
        assertEquals(0.0, RecordComparisonModel.roundTo(-3.0, 1.0), 0.0)
        val estimated = water(1_500.0, 1_500.0, estimated = 396.0)
        assertEquals(400.0, estimated.estimated, 0.0)
    }

    @Test
    fun `a custom tolerance stored with the session is used`() {
        val wide = CompositionParameters(inRangeTolerance = 0.2)
        val record = recordOf(carbsTaken = 2)
        // 2 prises de 25 g sur 3 prévues : 50 / 75 g, soit − 33 % : en écart avec ± 10 % comme avec ± 20 %.
        assertEquals(PlanGap.LESS, RecordComparisonModel.carbsOf(record, wide).gap)
        val nearly = recordOf(carbsTaken = 3, extraIntakes = 1)
        // 75 / 100 g : − 25 %.
        assertEquals(PlanGap.LESS, RecordComparisonModel.carbsOf(nearly, wide).gap)
        assertEquals(
            PlanGap.AS_PLANNED,
            RecordComparisonModel.carbsOf(nearly, CompositionParameters(inRangeTolerance = 0.3)).gap
        )
    }

    @Test
    fun `unreadable stored parameters fall back to the defaults`() {
        val record = recordOf()
        assertEquals(parameters, RecordComparisonModel.parametersOf(record.session.copy(paramsJson = "pas du json")))
    }

    // --- Bilan (D3) ---

    private fun recordOf(
        status: SessionStatus = SessionStatus.DONE,
        durationMin: Int = 100,
        actualMin: Double = 100.0,
        carbsTaken: Int = 3,
        extraIntakes: Int = 0
    ): SessionRecord {
        val session = LiveFixtures.session(status = status, startedAt = 0, durationMin = durationMin)
            .copy(endedAt = (actualMin * min).toLong())
        val intakes = (1..3 + extraIntakes).map { i ->
            LiveFixtures.intake(i.toLong(), i * 20, if (i <= carbsTaken) IntakeStatus.TAKEN else IntakeStatus.MISSED)
        }
        return HistoryModel.recordOf(SessionDetails(session, emptyList(), intakes, null), null)
    }

    @Test
    fun `everything as planned says so, by thirst nutrients are ignored`() {
        val comparison = RecordComparisonModel.of(recordOf())
        assertTrue(comparison.showsGauges)
        assertEquals(PlanGap.BY_THIRST, comparison.water.gap)
        val summary = comparison.summary!!
        assertTrue(summary.asPlanned)
        assertTrue(summary.gaps.isEmpty())
        assertNull(summary.shorter)
        assertFalse(summary.unknownEnd)
    }

    @Test
    fun `gaps are listed in the fixed order carbs, water, sodium`() {
        val comparison = RecordComparisonModel.of(recordOf(carbsTaken = 1))
        assertEquals(listOf(Nutrient.CARBS), comparison.summary!!.gaps)
        assertFalse(comparison.summary!!.asPlanned)
    }

    @Test
    fun `R6 shorter than planned is said at 89 percent, not at 90 percent`() {
        val at89 = RecordComparisonModel.of(recordOf(actualMin = 89.0)).summary!!
        assertEquals(ShorterSession(89.0, 100.0), at89.shorter)
        val at90 = RecordComparisonModel.of(recordOf(actualMin = 90.0)).summary!!
        assertNull(at90.shorter)
    }

    @Test
    fun `an interrupted session says its end is unknown and is never called shorter`() {
        val summary = RecordComparisonModel.of(recordOf(status = SessionStatus.ABANDONED, actualMin = 30.0)).summary!!
        assertTrue(summary.unknownEnd)
        assertNull(summary.shorter)
    }

    @Test
    fun `no gauges for a session not started, in progress or without a plan`() {
        val notStarted = RecordComparisonModel.of(recordOf(status = SessionStatus.PLANNED))
        assertFalse(notStarted.showsGauges)
        assertFalse(notStarted.noPlan)
        assertNull(notStarted.summary)
        assertFalse(RecordComparisonModel.of(recordOf(status = SessionStatus.RUNNING)).showsGauges)
        val session = LiveFixtures.session(status = SessionStatus.DONE, startedAt = 0).copy(endedAt = 120 * min)
        val noPlan = RecordComparisonModel.of(
            HistoryModel.recordOf(SessionDetails(session, emptyList(), emptyList(), null), null)
        )
        assertFalse(noPlan.showsGauges)
        assertTrue(noPlan.noPlan)
        assertNull(noPlan.summary)
    }
}
