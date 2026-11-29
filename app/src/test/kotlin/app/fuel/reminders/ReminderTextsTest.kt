package app.fuel.reminders

import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.ContainerMilestone
import app.fuel.engine.schedule.PlannedReminder
import app.fuel.engine.schedule.ScheduledIntake
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 028, CA4 : textes des rappels (≤ 40 caractères), préparés pour le ticket 015. */
class ReminderTextsTest {
    private val bottle = ReminderWording("boire", "Bidon %1\$d à finir", "Boire ~%1\$s mL (2 à 4 gorgées)")
    private val flask = bottle.copy(containerToFinish = "Flasque %1\$d à finir")

    private fun intake(label: String) =
        ScheduledIntake(1, 20.0, listOf(PlanLine(FuelItem("gel", 25.0), 1.0)), label, 25.0, 0.0, 0.0)

    @Test
    fun `drink is merged into the intake`() {
        assertEquals("Gel + boire", ReminderTexts.text(PlannedReminder(20.0, intake("Gel"), drink = true), bottle))
        // Sans plan de boisson (sortie courte) : le libellé seul.
        assertEquals("Gel", ReminderTexts.text(PlannedReminder(20.0, intake("Gel")), bottle))
    }

    @Test
    fun `container to finish, alone or merged`() {
        val container = ContainerMilestone(1, "bottle", 500.0, 60.0)
        assertEquals("Bidon 1 à finir", ReminderTexts.text(PlannedReminder(60.0, container = container), bottle))
        assertEquals("Flasque 1 à finir", ReminderTexts.text(PlannedReminder(60.0, container = container), flask))
        val merged = PlannedReminder(60.0, intake("Gel"), drink = true, container = container)
        assertEquals("Gel + bidon 1 à finir", ReminderTexts.text(merged, bottle))
    }

    @Test
    fun `sips reminder`() {
        assertEquals("Boire ~83 mL (2 à 4 gorgées)", ReminderTexts.text(PlannedReminder(10.0, sipMl = 83.3), bottle))
    }

    @Test
    fun `long labels are shortened, the drink instruction is kept`() {
        val label = "Maurten Gel 100 Caf 100 + Barre ×2 😀😀😀"
        val container = ContainerMilestone(2, "bottle", 500.0, 60.0)
        for (reminder in listOf(
            PlannedReminder(20.0, intake(label), drink = true),
            PlannedReminder(20.0, intake(label), drink = true, container = container)
        )) {
            val text = ReminderTexts.text(reminder, bottle)
            assertTrue(text, text.length <= ReminderPlan.MAX_NOTIFICATION_TEXT)
            assertTrue(text, text.endsWith(" + boire") || text.endsWith(" + bidon 2 à finir"))
            val kept = text.substringBefore('…')
            assertTrue(text, kept.isEmpty() || !Character.isHighSurrogate(kept.last()))
        }
    }
}
