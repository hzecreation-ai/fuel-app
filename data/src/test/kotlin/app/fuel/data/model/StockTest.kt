package app.fuel.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 049 : calculs purs du stock (plancher à 0, parts d'une prise, seuil d'alerte). */
class StockTest {
    @Test
    fun `deduction never exceeds the stock (floor at 0)`() {
        assertEquals(2.0, Stock.deductible(stock = 10.0, quantity = 2.0), 0.0)
        assertEquals(1.0, Stock.deductible(stock = 1.0, quantity = 3.0), 0.0)
        assertEquals(0.0, Stock.deductible(stock = 0.0, quantity = 1.0), 0.0)
        assertEquals(0.0, Stock.deductible(stock = 5.0, quantity = -1.0), 0.0)
    }

    @Test
    fun `fractions of a container are kept without binary leftovers`() {
        var stock = 3.0
        repeat(3) { stock = Stock.normalize(stock - Stock.deductible(stock, 1.0 / 3.0)) }
        assertEquals(2.0, stock, 0.0)
        assertEquals(0.0, Stock.normalize(-0.000_000_1), 0.0)
    }

    @Test
    fun `portions merge the same product and ignore empty quantities`() {
        val portions = Stock.portionsOf(listOf(12L to 1.0, 5L to 0.5, 12L to 1.0, 7L to 0.0, 8L to Double.NaN))
        assertEquals(listOf(IntakePortion(5, 0.5), IntakePortion(12, 2.0)), portions)
    }

    @Test
    fun `portions are stored as JSON and read back, unreadable or empty is no portion`() {
        val portions = listOf(IntakePortion(5, 0.5, deducted = 0.5), IntakePortion(12, 2.0))
        assertEquals(portions, Stock.decode(Stock.encode(portions)))
        assertNull(Stock.encode(emptyList()))
        assertEquals(emptyList<IntakePortion>(), Stock.decode(null))
        assertEquals(emptyList<IntakePortion>(), Stock.decode("pas du JSON"))
    }

    @Test
    fun `low stock needs a stock and a threshold, stock at or under the threshold`() {
        assertTrue(Stock.isLow(stock = 3.0, threshold = 3.0))
        assertTrue(Stock.isLow(stock = 0.0, threshold = 2.0))
        assertFalse(Stock.isLow(stock = 4.0, threshold = 3.0))
        assertFalse(Stock.isLow(stock = null, threshold = 3.0))
        assertFalse(Stock.isLow(stock = 1.0, threshold = null))
        assertTrue(Stock.isEmpty(0.0))
        assertFalse(Stock.isEmpty(0.5))
        assertFalse(Stock.isEmpty(null))
    }
}
