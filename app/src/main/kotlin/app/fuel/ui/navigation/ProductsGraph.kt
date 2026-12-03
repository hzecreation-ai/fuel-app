package app.fuel.ui.navigation

import androidx.compose.runtime.MutableState
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import app.fuel.feature.products.ProductEditorRoute
import app.fuel.feature.products.ProductEditorViewModel
import app.fuel.feature.products.ProductListRoute
import app.fuel.feature.products.ProductListViewModel

/**
 * Onglet Produits (ticket 012) et éditeur de produit. [addRequested] : « + » de la barre flottante touché dans
 * l'onglet Produits (ticket 062), état tenu par la coque ; la liste ouvre le choix du type puis l'acquitte.
 */
internal fun NavGraphBuilder.productsGraph(navController: NavHostController, addRequested: MutableState<Boolean>) {
    composable<Routes.Products> {
        RootScreen {
            val container = appContainer()
            val viewModel: ProductListViewModel = viewModel(
                factory = viewModelFactory {
                    initializer { ProductListViewModel(container.data.productRepository) }
                }
            )
            ProductListRoute(
                viewModel,
                // Ticket 029, CA3 : type choisi d'abord, création à partir du modèle de ce type.
                onAdd = { type, model ->
                    navController.navigate(Routes.ProductEditor(copyFromId = model?.id, type = type))
                },
                onOpen = { product ->
                    // Un produit générique ne se modifie pas : on en crée une copie (ticket 012).
                    navController.navigate(
                        if (product.isBuiltIn) {
                            Routes.ProductEditor(copyFromId = product.id)
                        } else {
                            Routes.ProductEditor(productId = product.id)
                        }
                    )
                },
                // Ticket 062 : « + » de la barre dans l'onglet Produits ⇒ choix du type.
                typeChoiceRequested = addRequested.value,
                onTypeChoiceHandled = { addRequested.value = false }
            )
        }
    }
    composable<Routes.ProductEditor> { entry ->
        val container = appContainer()
        val route = entry.toRoute<Routes.ProductEditor>()
        val productId = route.productId
        val copyFrom = route.copyFromId
        val productType = route.type
        val viewModel: ProductEditorViewModel = viewModel(
            factory = viewModelFactory {
                initializer {
                    ProductEditorViewModel(
                        repository = container.data.productRepository,
                        productId = productId,
                        copyFromId = copyFrom,
                        // Saisie conservée si le système tue le processus (revue 012, point 1).
                        savedState = createSavedStateHandle(),
                        initialType = productType
                    )
                }
            }
        )
        ProductEditorRoute(
            viewModel,
            // BUG-055 : l'enregistrement peut finir après un changement d'onglet (éditeur encore composé
            // pendant la transition) : on ne dépile que si l'éditeur est encore l'écran affiché.
            onExit = { navController.popIfCurrent(entry) }
        )
    }
}
