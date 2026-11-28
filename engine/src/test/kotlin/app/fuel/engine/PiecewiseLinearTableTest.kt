package app.fuel.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class PiecewiseLinearTableTest {
    private val table = PiecewiseLinearTable.of(1.0 to 10.0, 2.0 to 20.0, 4.0 to 30.0)

    @Test
    fun `interpolates linearly between breakpoints`() {
        assertEquals(TableLookup(15.0, TableRange.WITHIN), table.lookup(1.5))
        assertEquals(25.0, table.valueAt(3.0), 1e-12)
    }

    @Test
    fun `returns exact breakpoint values`() {
        assertEquals(TableLookup(10.0, TableRange.WITHIN), table.lookup(1.0))
        assertEquals(TableLookup(20.0, TableRange.WITHIN), table.lookup(2.0))
        assertEquals(TableLookup(30.0, TableRange.WITHIN), table.lookup(4.0))
    }

    @Test
    fun `clamps outside the domain and reports it`() {
        assertEquals(TableLookup(10.0, TableRange.BELOW), table.lookup(0.0))
        assertEquals(TableLookup(30.0, TableRange.ABOVE), table.lookup(9.0))
    }

    @Test
    fun `single breakpoint table is constant`() {
        val single = PiecewiseLinearTable.of(1.0 to 5.0)
        assertEquals(5.0, single.valueAt(1.0), 0.0)
        assertEquals(TableRange.BELOW, single.lookup(0.0).range)
    }

    @Test
    fun `rejects invalid tables`() {
        assertThrows<IllegalArgumentException> { PiecewiseLinearTable(emptyList()) }
        assertThrows<IllegalArgumentException> { PiecewiseLinearTable.of(1.0 to 1.0, 1.0 to 2.0) }
        assertThrows<IllegalArgumentException> { PiecewiseLinearTable.of(2.0 to 1.0, 1.0 to 2.0) }
        assertThrows<IllegalArgumentException> { PiecewiseLinearTable.of(Double.NaN to 1.0) }
    }

    @Test
    fun `default tables are non-decreasing and within 0 and 1`() {
        val defaults = EngineParameters.DEFAULT.cycling
        for (t in listOf(defaults.carbShareByIntensityFactor, defaults.replacementFactorByDurationHours)) {
            val ys = t.points.map { it.y }
            assertEquals(ys.sorted(), ys)
            ys.forEach { assertTrue(it in 0.0..1.0) }
        }
    }
}
