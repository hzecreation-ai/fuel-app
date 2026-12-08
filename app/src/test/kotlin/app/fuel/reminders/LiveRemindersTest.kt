package app.fuel.reminders

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.Sport
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.HydrationRhythm
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.testing.LiveFixtures.intake
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rappels d'une séance enregistrée (ticket 015) : une prise = un rappel, + rappels de boisson du ticket 028. */
class LiveRemindersTest {
    private val wording = ReminderWording("boire", "Bidon %1\$d à finir", "Boire ~%1\$s mL (2 à 4 gorgées)")
    private val formats =
        ReminderFormats("%1\$s g glucides · prise %2\$d/%3\$d", "Prise %1\$d/%2\$d", "Hydratation · %1\$s")
    private val rows = listOf(intake(11, 20), intake(12, 40), intake(13, 80), intake(14, 100))

    // Réglages effectifs de l'échéancier d'une séance de vélo (ticket 112 : `scheduleFor(sport)`).
    private val schedule = EngineParameters.DEFAULT.scheduleFor(Sport.CYCLING)

    private fun bottles(count: Double, duration: Double = 120.0): HydrationTrack {
        val result = HydrationRhythm().plan(
            listOf(PlanLine(FuelItem("bottle", 30.0, 0.0, 500.0), count)),
            duration,
            10.0
        )
        return (result as EngineResult.Success).value
    }

    private fun build(
        hydration: HydrationTrack?,
        sips: Boolean = false,
        intakes: List<app.fuel.data.db.entity.ScheduledIntakeEntity> = rows
    ) = LiveReminders.build(intakes, 120.0, 20.0, hydration, sips, schedule, wording, formats)

    @Test
    fun `one reminder per saved intake, numbered, with product and carbs`() {
        val reminders = build(hydration = null)
        assertEquals(listOf("i11", "i12", "i13", "i14"), reminders.map { it.key })
        assertEquals(listOf(11L, 12L, 13L, 14L), reminders.map { it.intakeId })
        assertEquals(listOf(1200, 2400, 4800, 6000), reminders.map { it.offsetSec })
        assertEquals("Gel", reminders.first().title)
        assertEquals("25 g glucides · prise 1/4", reminders.first().text)
        assertEquals("25 g glucides · prise 4/4", reminders.last().text)
    }

    @Test
    fun `intake without carbs keeps its number`() {
        val reminders = build(null, intakes = listOf(intake(1, 30, label = "Pastille de sel", carbs = 0.0)))
        assertEquals("Prise 1/1", reminders.single().text)
    }

    @Test
    fun `active drink plan adds boire and a standalone bottle reminder`() {
        val reminders = build(bottles(2.0))
        // Bidon 1 fini à 60 min (aucune prise à ± 3 min) ; le dernier est fini à l'arrivée : pas de rappel.
        assertEquals(listOf("i11", "i12", "h1", "i13", "i14"), reminders.map { it.key })
        assertEquals("Gel + boire", reminders.first().title)
        val bottle = reminders.first { it.key == "h1" }
        assertNull(bottle.intakeId)
        assertEquals(3600, bottle.offsetSec)
        assertEquals("Bidon 1 à finir", bottle.title)
        assertEquals("Hydratation · 1:00", bottle.text)
    }

    @Test
    fun `bottle milestone close to an intake is merged into it`() {
        val reminders = build(bottles(2.0), intakes = rows + intake(15, 61))
        assertTrue(reminders.none { it.intakeId == null })
        assertEquals("Gel + bidon 1 à finir", reminders.first { it.key == "i15" }.title)
    }

    @Test
    fun `sips option adds drink reminders and is deterministic`() {
        val first = build(bottles(2.0), sips = true)
        assertTrue(first.count { it.intakeId == null } > 1)
        assertEquals(first, build(bottles(2.0), sips = true))
    }

    @Test
    fun `every title and text fits the 40 character relay limit (RAP-2 CA2)`() {
        val long = intake(1, 20, label = "Maurten Gel 100 Caf 100 + Barre ×2 + pastille de sel")
        for (reminder in build(bottles(2.0), sips = true, intakes = listOf(long) + rows.drop(1))) {
            assertTrue(reminder.title, reminder.title.length <= ReminderPlan.MAX_NOTIFICATION_TEXT)
            assertTrue(reminder.text, reminder.text.length <= ReminderPlan.MAX_NOTIFICATION_TEXT)
        }
    }
}
