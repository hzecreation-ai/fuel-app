package app.fuel

import android.app.Application
import android.content.Context
import android.util.Log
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
        container.appScope.launch { removePocLeftovers(this@FuelApplication) }
    }
}

/**
 * Ticket 015 : le PoC des rappels (ticket 002) laissait une séance de test (`reminder_poc.xml`) et son journal CSV
 * (`files/reminders/`) ; ils ne servent plus et ne sont plus exclus des sauvegardes.
 *
 * BUG-053 : simple ménage, il ne doit **jamais** lever. Lancé dans `appScope` (sans gestionnaire d'exceptions), un
 * échec (fichier verrouillé, contexte indisponible…) ferait planter l'appli au démarrage ; sous Robolectric, il
 * tombait dans un test suivant (`UncaughtExceptionsBeforeTest`). Les restes seront supprimés au prochain démarrage.
 *
 * @return `true` si le ménage s'est fait sans erreur.
 */
internal fun removePocLeftovers(context: Context): Boolean = try {
    context.deleteSharedPreferences(POC_PREFERENCES)
    File(context.filesDir, POC_LOG_DIR).takeIf { it.exists() }?.deleteRecursively()
    true
} catch (e: Exception) {
    Log.w(TAG, "Nettoyage du PoC des rappels impossible", e)
    false
}

private const val TAG = "FuelApplication"
internal const val POC_PREFERENCES = "reminder_poc"
internal const val POC_LOG_DIR = "reminders"
