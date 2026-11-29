package app.fuel.testing

import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.robolectric.shadows.ShadowLooper

/**
 * ViewModels créés directement par un test (jamais « cleared ») et collecteurs lancés hors du test : [stopAll] les
 * annule **et attend leur fin**, à appeler dans `@After` **avant** de fermer la base (et donc avant le
 * `resetMain` de [MainDispatcherRule], qui passe après `@After`).
 *
 * BUG-036 : sans cela, un collecteur encore actif interroge une base fermée (« attempt to re-open an already-closed
 * object ») ou reprend sur `Dispatchers.Main` pendant le `setMain` du test suivant (« Dispatchers.Main is used
 * concurrently with setting it ») ; l'erreur tombe dans un autre test (`UncaughtExceptionsBeforeTest`).
 */
class ViewModelTracker {
    private val viewModels = mutableListOf<ViewModel>()
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun <T : ViewModel> track(viewModel: T): T = viewModel.also { viewModels += it }

    /** Collecteur d'arrière-plan (par ex. un abonné à un `stateIn(WhileSubscribed)`), arrêté par [stopAll]. */
    fun launchInBackground(block: suspend CoroutineScope.() -> Unit): Job = background.launch(block = block)

    fun stopAll() {
        val backgroundJob = background.coroutineContext.job
        val jobs = viewModels.map { it.viewModelScope.coroutineContext.job }
        // Tout annuler avant d'attendre : un dépassement de délai ne laisse aucun ViewModel actif.
        background.cancel()
        jobs.forEach { it.cancel() }
        try {
            awaitCompletion(listOf(backgroundJob))
            awaitCompletion(jobs)
        } finally {
            viewModels.clear()
        }
    }

    /**
     * Attend la fin des [jobs] annulés. Sans `MainDispatcherRule` (tests de capture), `viewModelScope` reprend sur le
     * vrai looper principal de Robolectric, qui est le fil du test : on le fait tourner au lieu de le bloquer. Hors
     * Robolectric (tests JVM purs), `Looper` n'est pas disponible : on se contente d'attendre.
     */
    private fun awaitCompletion(jobs: List<Job>) {
        if (jobs.all { it.isCompleted }) return
        val onMainLooper = runCatching {
            Looper.getMainLooper() != null && Looper.myLooper() == Looper.getMainLooper()
        }.getOrDefault(false)
        val deadline = System.nanoTime() + STOP_TIMEOUT_NS
        while (jobs.any { !it.isCompleted }) {
            check(System.nanoTime() < deadline) { "coroutines de test toujours actives après annulation" }
            if (onMainLooper) ShadowLooper.idleMainLooper()
            Thread.sleep(1)
        }
    }

    private companion object {
        const val STOP_TIMEOUT_NS = 5_000_000_000L
    }
}
