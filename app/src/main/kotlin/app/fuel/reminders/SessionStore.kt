package app.fuel.reminders

import android.content.Context
import androidx.core.content.edit
import java.io.File

/**
 * Persistance de la séance du PoC et de son journal.
 *
 * Provisoire : Room n'arrive qu'au ticket 008 ; le ticket 015 remplacera ces préférences par la table
 * `ScheduledIntake`. `commit` (synchrone) est volontaire : les récepteurs d'alarme peuvent être tués juste après.
 */
class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("reminder_poc", Context.MODE_PRIVATE)

    fun load(): PocSession? {
        if (!prefs.contains(KEY_ID)) return null
        return runCatching {
            PocSession(
                id = prefs.getLong(KEY_ID, 0),
                startWallMs = prefs.getLong(KEY_START, 0),
                intervalMs = prefs.getLong(KEY_INTERVAL, 0),
                intakeCount = prefs.getInt(KEY_COUNT, 0),
                variant = AlarmVariant.valueOf(prefs.getString(KEY_VARIANT, null)!!),
                fgsMode = FgsMode.valueOf(prefs.getString(KEY_FGS, null)!!),
                status = SessionStatus.valueOf(prefs.getString(KEY_STATUS, null)!!),
                pausedTotalMs = prefs.getLong(KEY_PAUSED_TOTAL, 0),
                pauseStartWallMs = prefs.getLong(KEY_PAUSE_START, -1).takeIf { it >= 0 },
                handledIndices = prefs.getString(KEY_HANDLED, "").orEmpty()
                    .split(',').mapNotNull { it.toIntOrNull() }.toSet()
            )
        }.getOrNull()
    }

    fun save(session: PocSession) {
        prefs.edit(commit = true) {
            putLong(KEY_ID, session.id)
            putLong(KEY_START, session.startWallMs)
            putLong(KEY_INTERVAL, session.intervalMs)
            putInt(KEY_COUNT, session.intakeCount)
            putString(KEY_VARIANT, session.variant.name)
            putString(KEY_FGS, session.fgsMode.name)
            putString(KEY_STATUS, session.status.name)
            putLong(KEY_PAUSED_TOTAL, session.pausedTotalMs)
            putLong(KEY_PAUSE_START, session.pauseStartWallMs ?: -1)
            putString(KEY_HANDLED, session.handledIndices.sorted().joinToString(","))
        }
    }

    private companion object {
        const val KEY_ID = "id"
        const val KEY_START = "start_wall"
        const val KEY_INTERVAL = "interval"
        const val KEY_COUNT = "count"
        const val KEY_VARIANT = "variant"
        const val KEY_FGS = "fgs"
        const val KEY_STATUS = "status"
        const val KEY_PAUSED_TOTAL = "paused_total"
        const val KEY_PAUSE_START = "pause_start"
        const val KEY_HANDLED = "handled"
    }
}

/** Journal CSV en ajout seul, dans le stockage privé de l'appli (exporté via `FileProvider`). */
class ReminderLogFile(context: Context) {
    val file: File = File(File(context.filesDir, DIR_NAME).apply { mkdirs() }, FILE_NAME)

    fun append(entry: LogEntry) {
        if (!file.exists() || file.length() == 0L) file.writeText(ReminderLogCsv.HEADER + "\n")
        file.appendText(ReminderLogCsv.format(entry) + "\n")
    }

    fun readAll(): List<LogEntry> =
        if (file.exists()) file.readLines().mapNotNull(ReminderLogCsv::parse) else emptyList()

    fun clear() {
        file.delete()
    }

    companion object {
        const val DIR_NAME = "reminders"
        const val FILE_NAME = "reminder_poc_log.csv"
    }
}
