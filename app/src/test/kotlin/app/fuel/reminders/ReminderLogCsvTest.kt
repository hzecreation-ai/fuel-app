package app.fuel.reminders

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReminderLogCsvTest {
    private fun entry(
        event: LogEvent,
        index: Int?,
        planned: Long?,
        actual: Long,
        source: FireSource = FireSource.ALARM,
        session: Long = 42
    ) = LogEntry(
        sessionId = session,
        event = event,
        index = index,
        plannedWallMs = planned,
        actualWallMs = actual,
        elapsedMs = actual + 7,
        source = source,
        variant = AlarmVariant.ALARM_CLOCK,
        fgsMode = FgsMode.SPECIAL_USE,
        exactAllowed = true,
        deviceIdle = true,
        screenOn = false,
        detail = "a,b\nc"
    )

    @Test
    fun formatThenParseIsIdentityExceptSanitizedDetail() {
        val original = entry(LogEvent.FIRED, 3, 1_000_000, 1_000_750)
        val line = ReminderLogCsv.format(original, ZoneOffset.UTC)
        assertEquals(
            "42,FIRED,3,1000000,1000750,1000757,750,1970-01-01 00:16:40.000Z,1970-01-01 00:16:40.750Z," +
                "ALARM,ALARM_CLOCK,SPECIAL_USE,true,true,false,a;b c",
            line
        )
        assertEquals(original.copy(detail = "a;b c"), ReminderLogCsv.parse(line))
    }

    @Test
    fun localTimesCarryTheirUtcOffset() {
        val line = ReminderLogCsv.format(entry(LogEvent.FIRED, 1, 0, 0), ZoneOffset.ofHours(1))
        assertEquals("1970-01-01 01:00:00.000+01:00", line.split(",")[7])
    }

    @Test
    fun headerAndGarbageAreIgnored() {
        assertNull(ReminderLogCsv.parse(ReminderLogCsv.HEADER))
        assertNull(ReminderLogCsv.parse("n'importe quoi"))
    }

    @Test
    fun entryWithoutPlannedTimeHasNoDrift() {
        val started = entry(LogEvent.STARTED, null, null, 5)
        assertNull(started.driftMs)
        assertEquals(started.copy(detail = "a;b c"), ReminderLogCsv.parse(ReminderLogCsv.format(started)))
    }

    @Test
    fun summaryComputesDriftAndCountsForOneSession() {
        val entries = listOf(
            entry(LogEvent.STARTED, null, null, 0),
            entry(LogEvent.FIRED, 1, 1_000, 1_500),
            entry(LogEvent.FIRED, 2, 2_000, 1_800, FireSource.TIMER),
            entry(LogEvent.TAKEN, 1, 1_000, 9_000, FireSource.USER),
            entry(LogEvent.SKIPPED, 2, 2_000, 9_500, FireSource.USER),
            entry(LogEvent.MISSED, 3, 3_000, 10_000, FireSource.RESCHEDULE),
            entry(LogEvent.FIRED, 1, 1_000, 90_000, session = 7)
        )
        val summary = ReminderLogCsv.summarize(entries, 42)
        assertEquals(2, summary.fired)
        assertEquals(1, summary.missed)
        assertEquals(1, summary.taken)
        assertEquals(1, summary.skipped)
        assertEquals(500L, summary.maxAbsDriftMs)
        assertEquals(150L, summary.meanDriftMs)
        assertEquals(mapOf(FireSource.ALARM to 1, FireSource.TIMER to 1), summary.firedBySource)
    }

    @Test
    fun summaryOfEmptyLogHasNoDrift() {
        val summary = ReminderLogCsv.summarize(emptyList(), 1)
        assertEquals(0, summary.fired)
        assertNull(summary.maxAbsDriftMs)
    }
}
