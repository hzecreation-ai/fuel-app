package app.fuel.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class IntensityDurationMatrixTest {
    private fun row(intensity: Double, vararg points: Pair<Double, Double>) =
        MatrixRow(intensity, PiecewiseLinearTable.of(*points))

    private val matrix = IntensityDurationMatrix(
        listOf(
            row(2.0, 0.0 to 0.0, 2.0 to 20.0),
            row(6.0, 0.0 to 10.0, 2.0 to 60.0)
        )
    )

    @Test
    fun `bilinear interpolation inside the domain`() {
        // Durée 1 h : ligne 2 ⇒ 10, ligne 6 ⇒ 35 ; intensité 4 (milieu) ⇒ 22,5.
        val lookup = matrix.lookup(1.0, 4.0)
        assertEquals(22.5, lookup.value, 1e-9)
        assertEquals(TableRange.WITHIN, lookup.durationRange)
        assertEquals(TableRange.WITHIN, lookup.intensityRange)
        assertEquals(listOf(0.0, 2.0), matrix.durationsHours)
    }

    @Test
    fun `values are clamped and flagged outside the domain`() {
        val above = matrix.lookup(3.0, 7.0)
        assertEquals(60.0, above.value, 1e-9)
        assertEquals(TableRange.ABOVE, above.durationRange)
        assertEquals(TableRange.ABOVE, above.intensityRange)
        val below = matrix.lookup(-1.0, 1.0)
        assertEquals(0.0, below.value, 1e-9)
        assertEquals(TableRange.BELOW, below.durationRange)
        assertEquals(TableRange.BELOW, below.intensityRange)
        assertEquals(20.0, matrix.valueAt(2.0, 2.0), 1e-9)
    }

    @Test
    fun `single row matrix ignores intensity`() {
        val single = IntensityDurationMatrix(listOf(row(5.0, 0.0 to 0.0, 1.0 to 30.0)))
        assertEquals(15.0, single.valueAt(0.5, 5.0), 1e-9)
    }

    @Test
    fun `invalid matrices are rejected`() {
        assertThrows<IllegalArgumentException> { IntensityDurationMatrix(emptyList()) }
        assertThrows<IllegalArgumentException> {
            IntensityDurationMatrix(listOf(row(Double.NaN, 0.0 to 0.0)))
        }
        assertThrows<IllegalArgumentException> {
            IntensityDurationMatrix(listOf(row(3.0, 0.0 to 0.0), row(3.0, 0.0 to 1.0)))
        }
        assertThrows<IllegalArgumentException> {
            IntensityDurationMatrix(listOf(row(2.0, 0.0 to 0.0, 1.0 to 1.0), row(3.0, 0.0 to 0.0, 2.0 to 1.0)))
        }
        assertThrows<IllegalArgumentException> { IntensityDurationMatrix(listOf(row(2.0, 0.0 to -1.0))) }
        // Revue M2 : les paliers de durée doivent commencer à 0 h.
        assertThrows<IllegalArgumentException> { IntensityDurationMatrix(listOf(row(2.0, 0.5 to 0.0, 1.0 to 5.0))) }
        assertThrows<IllegalArgumentException> {
            IntensityDurationMatrix(listOf(row(2.0, 0.0 to 10.0, 1.0 to 5.0)))
        }
        assertThrows<IllegalArgumentException> {
            IntensityDurationMatrix(listOf(row(2.0, 0.0 to 10.0), row(3.0, 0.0 to 5.0)))
        }
    }

    @Test
    fun `default matrix is valid and bounded by 90 g per hour`() {
        val default = PerceivedEffortParameters.DEFAULT_MATRIX
        assertEquals(5, default.rows.size)
        val max = default.rows.flatMap { row -> row.gramsPerHourByDurationHours.points.map { it.y } }.max()
        assertEquals(90.0, max, 1e-9)
    }
}
