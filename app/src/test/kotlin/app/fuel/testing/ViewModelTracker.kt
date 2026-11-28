package app.fuel.testing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking

/**
 * ViewModels créés directement par un test (jamais « cleared ») : [stopAll] arrête leurs coroutines et attend leur
 * fin, à appeler **avant** de fermer la base. Sinon un collecteur encore actif interroge une base fermée et l'erreur
 * tombe dans un test suivant (`UncaughtExceptionsBeforeTest`).
 */
class ViewModelTracker {
    private val viewModels = mutableListOf<ViewModel>()

    fun <T : ViewModel> track(viewModel: T): T = viewModel.also { viewModels += it }

    fun stopAll() = runBlocking {
        viewModels.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() }
        viewModels.clear()
    }
}
