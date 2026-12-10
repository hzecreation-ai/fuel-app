package app.fuel.ui.components

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 060 : règles pures de la bande de la semaine (lettre, date lue, état, jour appuyable). */
class WeekStripModelTest {
    private val monday = LocalDate.parse("2026-11-30")
    private val week = (0L..6L).map { monday.plusDays(it) }

    @Test
    fun `letters of the week from Monday to Sunday`() {
        assertEquals(listOf("L", "M", "M", "J", "V", "S", "D"), week.map(WeekStripModel::letter))
    }

    @Test
    fun `number is the day of the month`() {
        assertEquals(listOf("30", "1", "2", "3", "4", "5", "6"), week.map(WeekStripModel::number))
    }

    @Test
    fun `spoken date in full, in French`() {
        assertEquals("mercredi 2 décembre", WeekStripModel.spokenDate(LocalDate.parse("2026-12-02")))
        assertEquals("lundi 30 novembre", WeekStripModel.spokenDate(monday))
        assertEquals("mardi 1er décembre", WeekStripModel.spokenDate(LocalDate.parse("2026-12-01")))
    }

    @Test
    fun `today wins over the session, then session, then empty`() {
        val today = LocalDate.parse("2026-12-01")
        assertEquals(WeekDayState.Today, WeekStripModel.state(WeekStripDay(today, 2), today))
        assertEquals(WeekDayState.Today, WeekStripModel.state(WeekStripDay(today, 0), today))
        assertEquals(WeekDayState.WithSession, WeekStripModel.state(WeekStripDay(monday, 1), today))
        assertEquals(WeekDayState.Empty, WeekStripModel.state(WeekStripDay(monday, 0), today))
    }

    @Test
    fun `with a chosen day, only that day is a pill and today keeps the state of its sessions`() {
        // Ticket 082 : un seul jour choisi à la fois ; aujourd'hui non choisi n'est plus une pilule (lettre citron).
        val today = LocalDate.parse("2026-12-01")
        val chosen = LocalDate.parse("2026-12-04")
        assertEquals(WeekDayState.Selected, WeekStripModel.state(WeekStripDay(chosen, 0), today, chosen))
        assertEquals(WeekDayState.WithSession, WeekStripModel.state(WeekStripDay(today, 2), today, chosen))
        assertEquals(WeekDayState.Empty, WeekStripModel.state(WeekStripDay(today, 0), today, chosen))
        assertEquals(WeekDayState.Selected, WeekStripModel.state(WeekStripDay(today, 1), today, today))
    }

    @Test
    fun `every day of an interactive strip is clickable, empty days included`() {
        // Ticket 082 (porteur) : un appui sur un jour le choisit et filtre la liste, même s'il est vide. Remplace la
        // règle du 064 (seuls les jours avec séance, cibles du défilement).
        assertTrue(WeekStripModel.isClickable(WeekStripDay(monday, 1), interactive = true))
        assertTrue(WeekStripModel.isClickable(WeekStripDay(monday, 0), interactive = true))
        assertFalse(WeekStripModel.isClickable(WeekStripDay(monday, 3), interactive = false))
    }
}
