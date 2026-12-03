package app.fuel.testing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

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
     * Attend la fin des [jobs] annulés, par l'aide commune [awaitCondition] (ticket 090). Sans `MainDispatcherRule`
     * (tests de capture), `viewModelScope` reprend sur le vrai looper principal de Robolectric, qui est le fil du test :
     * l'aide le fait tourner au lieu de le bloquer ; hors Robolectric (tests JVM purs), elle se contente d'attendre.
     */
    private fun awaitCompletion(jobs: List<Job>) {
        if (jobs.all { it.isCompleted }) return
        awaitCondition("coroutines de test toujours actives après annulation", STOP_TIMEOUT_MS) {
            jobs.all { it.isCompleted }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
