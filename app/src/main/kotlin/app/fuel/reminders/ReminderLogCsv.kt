package app.fuel.reminders

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/** Format CSV du journal du PoC (séparateur `,`, une ligne par événement) et calcul de synthèse. */
object ReminderLogCsv {
    const val HEADER =
        "session_id,event,index,planned_ms,actual_ms,elapsed_ms,drift_ms,planned_local,actual_local," +
            "source,variant,fgs,exact_allowed,device_idle,screen_on,detail"

    private val localFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSXXX")
    private const val COLUMNS = 16

    fun format(entry: LogEntry, zone: ZoneId = ZoneId.systemDefault()): String = listOf(
        entry.sessionId.toString(),
        entry.event.name,
        entry.index?.toString().orEmpty(),
        entry.plannedWallMs?.toString().orEmpty(),
        entry.actualWallMs.toString(),
        entry.elapsedMs.toString(),
        entry.driftMs?.toString().orEmpty(),
        entry.plannedWallMs?.let { local(it, zone) }.orEmpty(),
        local(entry.actualWallMs, zone),
        entry.source.name,
        entry.variant.name,
        entry.fgsMode.name,
        entry.exactAllowed.toString(),
        entry.deviceIdle.toString(),
        entry.screenOn.toString(),
        // Le détail est libre : on neutralise les séparateurs pour garder une ligne par événement.
        entry.detail.replace(',', ';').replace('\n', ' ')
    ).joinToString(",")

    /** Relit une ligne produite par [format] ; `null` pour l'en-tête ou une ligne invalide. */
    fun parse(line: String): LogEntry? {
        val cols = line.split(",", limit = COLUMNS)
        if (cols.size != COLUMNS || cols[0] == "session_id") return null
        return runCatching {
            LogEntry(
                sessionId = cols[0].toLong(),
                event = LogEvent.valueOf(cols[1]),
                index = cols[2].toIntOrNull(),
                plannedWallMs = cols[3].toLongOrNull(),
                actualWallMs = cols[4].toLong(),
                elapsedMs = cols[5].toLong(),
                source = FireSource.valueOf(cols[9]),
                variant = AlarmVariant.valueOf(cols[10]),
                fgsMode = FgsMode.valueOf(cols[11]),
                exactAllowed = cols[12].toBooleanStrict(),
                deviceIdle = cols[13].toBooleanStrict(),
                screenOn = cols[14].toBooleanStrict(),
                detail = cols[15]
            )
        }.getOrNull()
    }

    fun summarize(entries: List<LogEntry>, sessionId: Long): LogSummary {
        val session = entries.filter { it.sessionId == sessionId }
        val fired = session.filter { it.event == LogEvent.FIRED }
        val drifts = fired.mapNotNull { it.driftMs }
        return LogSummary(
            fired = fired.size,
            missed = session.count { it.event == LogEvent.MISSED },
            taken = session.count { it.event == LogEvent.TAKEN },
            skipped = session.count { it.event == LogEvent.SKIPPED },
            maxAbsDriftMs = drifts.maxOfOrNull { abs(it) },
            meanDriftMs = if (drifts.isEmpty()) null else drifts.sum() / drifts.size,
            firedBySource = fired.groupingBy { it.source }.eachCount()
        )
    }

    private fun local(epochMs: Long, zone: ZoneId): String =
        localFormat.format(Instant.ofEpochMilli(epochMs).atZone(zone))
}
