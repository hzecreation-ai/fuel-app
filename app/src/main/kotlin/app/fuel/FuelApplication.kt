package app.fuel

import android.app.Application
import app.fuel.reminders.ReminderNotifications
import java.io.File
import kotlinx.coroutines.launch

/** Application : crée le conteneur de dépendances unique (DI manuelle, ADR 001). */
class FuelApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ReminderNotifications.ensureChannels(this)
        container.appScope.launch { removePocLeftovers() }
    }

    /**
     * Ticket 015 : le PoC des rappels (ticket 002) laissait une séance de test (`reminder_poc.xml`) et son journal CSV
     * (`files/reminders/`) ; ils ne servent plus et ne sont plus exclus des sauvegardes.
     */
    private fun removePocLeftovers() {
        deleteSharedPreferences("reminder_poc")
        File(filesDir, "reminders").takeIf { it.exists() }?.deleteRecursively()
    }
}
