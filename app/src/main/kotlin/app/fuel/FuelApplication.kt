package app.fuel

import android.app.Application
import app.fuel.reminders.ReminderNotifications

/** Application : crée le conteneur de dépendances unique (DI manuelle, ADR 001). */
class FuelApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ReminderNotifications.ensureChannels(this)
    }
}
