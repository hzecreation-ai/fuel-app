package app.fuel

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import app.fuel.reminders.ReminderNotifications
import java.io.File
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.launch

/** Application : crée le conteneur de dépendances unique (DI manuelle, ADR 001). */
open class FuelApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this, createBackgroundReporter())
        ReminderNotifications.ensureChannels(this)
        container.appScope.launch(CoroutineName("poc-cleanup")) { removePocLeftovers(this@FuelApplication) }
        startDepartureObserver()
    }

    /**
     * Ticket 126 (ADR 015 § 2.2 A) : observateur de la base pour le rappel de départ, vivant autant que le processus
     * (une écriture en base n'a lieu que processus vivant). Les tests Robolectric le lancent eux-mêmes
     * (`StrictFuelApplication`) : un collecteur sans fin par test resterait actif d'un test à l'autre.
     */
    protected open fun startDepartureObserver() {
        container.departureReminders.observe(container.appScope, container.backgroundReporter)
    }

    /**
     * Signalement des erreurs de fond (ADR 007, décision P1 du porteur) : journal local seul en release ; en debug,
     * en plus, un message court, sans plantage (les builds de développement servent en vraies sorties). Les tests
     * Robolectric le remplacent par un signalement strict (`StrictFuelApplication`).
     */
    protected open fun createBackgroundReporter(): BackgroundErrorReporter =
        BackgroundErrors.reporter(debug = BuildConfig.DEBUG, signal = ::showDebugSignal)

    private fun showDebugSignal(name: String) {
        Handler(Looper.getMainLooper()).post {
            try {
                Toast.makeText(this, BackgroundErrors.debugText(name), Toast.LENGTH_SHORT).show()
            } catch (e: RuntimeException) {
                // Message de debug impossible : l'erreur est déjà journalisée, on ne fait rien de plus.
                Log.w(BackgroundErrors.TAG, "Message de debug impossible\n${BackgroundErrors.cleanTrace(e)}")
            }
        }
    }
}

/**
 * Ticket 015 : le PoC des rappels (ticket 002) laissait une séance de test (`reminder_poc.xml`) et son journal CSV
 * (`files/reminders/`) ; ils ne servent plus et ne sont plus exclus des sauvegardes.
 *
 * BUG-053 : simple ménage, il ne doit **jamais** lever. Lancé dans `appScope` sous le nom `poc-cleanup` ; depuis le
 * ticket 044 (ADR 007), un échec y serait signalé par le gestionnaire commun sans planter, mais compterait comme une
 * erreur de fond (message en debug, échec des tests Robolectric stricts). Un échec attendu (fichier verrouillé,
 * contexte indisponible…) est donc rattrapé ici ; les restes seront supprimés au prochain démarrage.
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
