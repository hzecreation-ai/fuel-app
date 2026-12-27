package app.fuel.feature.settings

import app.fuel.R
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.StatusPillState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 078 : règles pures du menu des réglages, de l'état des rappels et du masque de l'identifiant athlète. */
class SettingsMenuTest {
    @Test
    fun `every entry appears exactly once, in four themes`() {
        val entries = SettingsMenu.groups.flatMap { it.entries }
        assertEquals(SettingsEntry.entries.toList(), entries.sortedBy { it.ordinal })
        assertEquals(entries.size, entries.toSet().size)
        // Ticket 081 : « Affichage » s'ajoute aux trois thèmes du 078.
        assertEquals(4, SettingsMenu.groups.size)
        assertTrue(SettingsMenu.groups.all { it.entries.isNotEmpty() })
    }

    @Test
    fun `081 display theme sits between sessions and data, with the plan products switch`() {
        assertEquals(
            listOf(
                R.string.settings_section_profile,
                R.string.settings_section_connections,
                R.string.settings_section_display,
                R.string.settings_section_app
            ),
            SettingsMenu.groups.map { it.title }
        )
        assertEquals(listOf(SettingsEntry.PlanProducts), SettingsMenu.groups[2].entries)
        // Ticket 126 : « Rappel de départ » est la seconde ligne à interrupteur, dans « Séances et rappels ».
        assertEquals(
            listOf(SettingsEntry.DepartureReminder, SettingsEntry.PlanProducts),
            SettingsEntry.entries.filter { it.isToggle }
        )
        assertFalse(SettingsEntry.PlanProducts.opensScreen)
    }

    @Test
    fun `081 the switch is off by default and until the profile is read`() {
        assertFalse(SettingsMenu.checked(SettingsEntry.PlanProducts, SettingsMenuValues()))
        assertFalse(SettingsMenu.checked(SettingsEntry.PlanProducts, SettingsMenuValues(showPlanProducts = false)))
        assertTrue(SettingsMenu.checked(SettingsEntry.PlanProducts, SettingsMenuValues(showPlanProducts = true)))
        // Les autres lignes n'ont pas d'interrupteur.
        assertFalse(SettingsMenu.checked(SettingsEntry.Profile, SettingsMenuValues(showPlanProducts = true)))
        // Pas de pastille de valeur : l'interrupteur dit l'état.
        assertNull(SettingsMenu.value(SettingsEntry.PlanProducts, SettingsMenuValues(showPlanProducts = true)))
    }

    @Test
    fun `126 the departure reminder switch follows its setting, off until the profile is read`() {
        val entry = SettingsEntry.DepartureReminder
        assertTrue(entry.isToggle)
        assertFalse(entry.opensScreen)
        assertFalse(SettingsMenu.checked(entry, SettingsMenuValues()))
        assertTrue(SettingsMenu.checked(entry, SettingsMenuValues(departureReminder = true)))
        assertFalse(SettingsMenu.checked(entry, SettingsMenuValues(departureReminder = false)))
        assertFalse(SettingsMenu.checked(SettingsEntry.PlanProducts, SettingsMenuValues(departureReminder = true)))
        assertNull(SettingsMenu.value(entry, SettingsMenuValues(departureReminder = true)))
    }

    @Test
    fun `order of the menu is kept (profile first, about last)`() {
        val entries = SettingsMenu.groups.flatMap { it.entries }
        assertEquals(SettingsEntry.Profile, entries.first())
        assertEquals(SettingsEntry.About, entries.last())
        // Ticket 126 (porteur, 27/12/2026) : « Rappel de départ » entre « Rappels & batterie » et l'aide montre.
        assertEquals(
            listOf(
                SettingsEntry.Intervals,
                SettingsEntry.Reminders,
                SettingsEntry.DepartureReminder,
                SettingsEntry.WatchHelp
            ),
            SettingsMenu.groups[1].entries
        )
    }

    @Test
    fun `positions give outer corners at the ends of each group`() {
        val positions = SettingsMenu.positions(SettingsMenu.groups[1]).map { it.second }
        assertEquals(
            listOf(SegmentPosition.First, SegmentPosition.Middle, SegmentPosition.Middle, SegmentPosition.Last),
            positions
        )
        SettingsMenu.groups.forEach { group ->
            val list = SettingsMenu.positions(group)
            assertEquals(group.entries, list.map { it.first })
        }
    }

    @Test
    fun `only units is an information line, without chevron`() {
        // Ticket 081 : la ligne à interrupteur n'ouvre pas d'écran non plus, mais elle n'est pas une information.
        assertEquals(
            listOf(SettingsEntry.Units),
            SettingsEntry.entries.filterNot { it.opensScreen || it.isToggle }
        )
    }

    @Test
    fun `unknown values show no pill`() {
        SettingsEntry.entries.forEach { assertNull(SettingsMenu.value(it, SettingsMenuValues())) }
    }

    @Test
    fun `intervals value says connected or not, never the key`() {
        assertEquals(
            SettingsValue(StatusPillState.Ready, R.string.settings_value_intervals_connected),
            SettingsMenu.value(SettingsEntry.Intervals, SettingsMenuValues(intervalsConnected = true))
        )
        assertEquals(
            SettingsValue(StatusPillState.Neutral, R.string.settings_value_intervals_disconnected),
            SettingsMenu.value(SettingsEntry.Intervals, SettingsMenuValues(intervalsConnected = false))
        )
        // Les autres entrées n'ont pas de valeur à montrer.
        assertNull(SettingsMenu.value(SettingsEntry.Profile, SettingsMenuValues(intervalsConnected = true)))
    }

    @Test
    fun `reminders value follows the global health, one color and icon per state`() {
        val pills = ReminderHealth.entries.map {
            SettingsMenu.value(SettingsEntry.Reminders, SettingsMenuValues(reminders = it))
        }
        assertEquals(
            listOf(StatusPillState.Ready, StatusPillState.Warning, StatusPillState.Problem),
            pills.map { it?.state }
        )
        assertEquals(3, pills.map { it?.label }.toSet().size)
    }

    @Test
    fun `health is blocked without notifications, reduced without exact alarms`() {
        val good = ReminderDiagnostics(notifications = true, exactAlarms = true, batteryUnrestricted = true, false)
        assertEquals(ReminderHealth.Ready, good.health)
        assertEquals(ReminderHealth.Reduced, good.copy(exactAlarms = false).health)
        assertEquals(ReminderHealth.Blocked, good.copy(notifications = false).health)
        assertEquals(ReminderHealth.Blocked, good.copy(notifications = false, exactAlarms = false).health)
        // La batterie optimisée reste signalée sur sa ligne sans dégrader l'état global.
        assertEquals(ReminderHealth.Ready, good.copy(batteryUnrestricted = false).health)
        // Cohérent avec « fiabilité réduite ».
        listOf(good, good.copy(exactAlarms = false), good.copy(notifications = false)).forEach {
            assertEquals(it.degraded, it.health != ReminderHealth.Ready)
        }
    }

    @Test
    fun `each global state has its own sentence, blocked never says reduced (BUG-151)`() {
        assertEquals(R.string.reminders_status_ok, ReminderHealth.Ready.sentence())
        assertEquals(R.string.reminders_status_reduced, ReminderHealth.Reduced.sentence())
        assertEquals(R.string.reminders_status_blocked, ReminderHealth.Blocked.sentence())
    }

    @Test
    fun `permission pill is green when granted, coral when blocking, yellow otherwise`() {
        assertEquals(StatusPillState.Ready, permissionPill(granted = true, blocking = true).state)
        assertEquals(StatusPillState.Problem, permissionPill(granted = false, blocking = true).state)
        assertEquals(StatusPillState.Warning, permissionPill(granted = false, blocking = false).state)
        assertEquals(R.string.reminders_pill_ok, permissionPill(granted = true, blocking = false).label)
    }

    @Test
    fun `athlete id is masked, same length, default account readable`() {
        assertEquals("0", maskAthleteId("0"))
        assertEquals("", maskAthleteId(""))
        assertEquals("i1•••56", maskAthleteId("i123456"))
        assertEquals("i•••", maskAthleteId("i123"))
        assertEquals("i•", maskAthleteId("i1"))
        listOf("i123456", "i98765432", "i42").forEach { id ->
            val masked = maskAthleteId(id)
            assertEquals(id.length, masked.length)
            assertFalse("$id visible en clair", masked.contains(id.drop(2).dropLast(2).ifEmpty { "\u0000" }))
        }
    }
}
