package app.fuel.testing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineName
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
 *
 * BUG-197 : aussi le point d'arrêt de [RealAppRule] (ViewModels de l'appli réelle, notés à leur création, et
 * coroutines de `appScope`). Les ViewModels peuvent être notés depuis le fil principal : liste sûre entre fils.
 */
class ViewModelTracker {
    private val viewModels = CopyOnWriteArrayList<ViewModel>()
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun <T : ViewModel> track(viewModel: T): T = viewModel.also { viewModels += it }

    /** Collecteur d'arrière-plan (par ex. un abonné à un `stateIn(WhileSubscribed)`), arrêté par [stopAll]. */
    fun launchInBackground(block: suspend CoroutineScope.() -> Unit): Job = background.launch(block = block)

    /**
     * Annule puis attend la fin des ViewModels notés, des collecteurs de [launchInBackground] et de [others] (BUG-197 :
     * coroutines de `appScope`). En cas de dépassement du délai, le message nomme ce qui tourne encore.
     */
    fun stopAll(others: List<Job> = emptyList()) {
        val backgroundJob = background.coroutineContext.job
        val tracked = viewModels.map { "ViewModel ${it::class.simpleName}" to it.viewModelScope.coroutineContext.job } +
            others.map { describe(it) to it }
        // Tout annuler avant d'attendre : un dépassement de délai ne laisse aucun ViewModel actif.
        background.cancel()
        tracked.forEach { (_, job) -> job.cancel() }
        try {
            awaitCompletion(listOf("collecteurs de test" to backgroundJob))
            awaitCompletion(tracked)
        } finally {
            viewModels.clear()
        }
    }

    /**
     * Attend la fin des [jobs] annulés, par l'aide commune [awaitCondition] (ticket 090). Sans `MainDispatcherRule`
     * (tests de capture), `viewModelScope` reprend sur le vrai looper principal de Robolectric, qui est le fil du test :
     * l'aide le fait tourner au lieu de le bloquer ; hors Robolectric (tests JVM purs), elle se contente d'attendre.
     */
    private fun awaitCompletion(jobs: List<Pair<String, Job>>) {
        if (jobs.all { (_, job) -> job.isCompleted }) return
        try {
            awaitCondition("coroutines de test toujours actives après annulation", STOP_TIMEOUT_MS) {
                jobs.all { (_, job) -> job.isCompleted }
            }
        } catch (e: AssertionError) {
            val active = jobs.filterNot { (_, job) -> job.isCompleted }.map { (name, _) -> name }
            throw AssertionError("${e.message} : ${active.joinToString()}", e)
        }
    }

    private fun describe(job: Job): String =
        (job as? CoroutineScope)?.coroutineContext?.get(CoroutineName)?.let { "coroutine « ${it.name} »" }
            ?: "coroutine $job"

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
