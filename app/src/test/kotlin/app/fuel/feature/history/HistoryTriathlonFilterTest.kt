package app.fuel.feature.history

import app.fuel.data.model.SessionFormat
import app.fuel.engine.Sport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ticket 085-f : filtre « Triathlon » de l'historique ; un sport ne retient que les séances simples. */
class HistoryTriathlonFilterTest {
    @Test
    fun `all sports query every format`() {
        val filters = HistoryFilters()
        assertNull(filters.querySport)
        assertNull(filters.queryFormat)
        assertEquals(HistorySportChoice(), filters.sportChoice)
    }

    @Test
    fun `cycling only keeps single sessions, never a triathlon`() {
        val filters = HistoryFilters(sport = Sport.CYCLING)
        assertEquals(Sport.CYCLING, filters.querySport)
        assertEquals(SessionFormat.SINGLE, filters.queryFormat)
        assertEquals(HistorySportChoice(Sport.CYCLING), filters.sportChoice)
    }

    @Test
    fun `triathlon queries multisport sessions whatever their sport`() {
        val filters = HistoryFilters(sport = Sport.CYCLING, triathlon = true)
        assertNull(filters.querySport)
        assertEquals(SessionFormat.MULTISPORT, filters.queryFormat)
        assertEquals(HistorySportChoice(triathlon = true), filters.sportChoice)
    }
}
