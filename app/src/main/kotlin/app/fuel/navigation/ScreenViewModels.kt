package app.fuel.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.fuel.AppContainer

/**
 * **Seule** fabrique de ViewModels du code livré (BUG-197) : enveloppe `viewModelFactory { initializer { … } }` et
 * signale chaque instance créée à [AppContainer.onViewModelCreated]. En production ce crochet ne fait rien ; les tests
 * de l'appli réelle (`RealAppRule`) s'en servent pour attendre la fin de **tous** les ViewModels créés pendant le test,
 * y compris ceux d'une entrée de navigation déjà dépilée, avant de rendre `Dispatchers.Main`.
 *
 * Même comportement qu'avant : mêmes ViewModels, mêmes clés de `ViewModelStore` (la clé par défaut dépend de la
 * classe du ViewModel, pas de la fabrique). Garde-fou : `RealAppRuleGuardTest`.
 */
internal inline fun <reified VM : ViewModel> screenViewModelFactory(
    container: AppContainer,
    crossinline create: CreationExtras.() -> VM
): ViewModelProvider.Factory = viewModelFactory {
    initializer { create().also { container.onViewModelCreated(it) } }
}
