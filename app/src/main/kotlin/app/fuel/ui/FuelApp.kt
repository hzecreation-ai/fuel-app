package app.fuel.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.fuel.AppContainer
import app.fuel.R
import app.fuel.feature.onboarding.AppGate
import app.fuel.feature.onboarding.AppViewModel
import app.fuel.feature.onboarding.OnboardingRoute
import app.fuel.feature.onboarding.OnboardingViewModel
import app.fuel.ui.components.FloatingNavBar
import app.fuel.ui.components.FloatingNavTab
import app.fuel.ui.navigation.Routes
import app.fuel.ui.navigation.StartSessionEvents
import app.fuel.ui.navigation.StartSessionViewModel
import app.fuel.ui.navigation.TopLevelDestination
import app.fuel.ui.navigation.appContainer
import app.fuel.ui.navigation.fuelingGraph
import app.fuel.ui.navigation.historyGraph
import app.fuel.ui.navigation.homeGraph
import app.fuel.ui.navigation.liveGraph
import app.fuel.ui.navigation.openTab
import app.fuel.ui.navigation.productsGraph
import app.fuel.ui.navigation.sessionGraph
import app.fuel.ui.navigation.settingsGraph
import app.fuel.ui.navigation.startSessionViewModelFactory
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LiveSessionPalette

/**
 * Racine de l'interface : accueil (avertissement + profil) tant qu'il n'est pas terminé, puis les onglets.
 * [appViewModel] appartient à l'activité : `MainActivity` le lit aussi pour garder l'écran de démarrage tant que le
 * profil n'est pas lu (même instance, même fabrique [appViewModelFactory]).
 */
@Composable
fun FuelApp(appViewModel: AppViewModel = viewModel(factory = appViewModelFactory(appContainer()))) {
    val container = appContainer()
    val gate by appViewModel.gate.collectAsStateWithLifecycle()
    FuelRoot(
        gate = gate,
        onboarding = {
            val onboarding: OnboardingViewModel = viewModel(
                factory = viewModelFactory { initializer { OnboardingViewModel(container.data.profileRepository) } }
            )
            OnboardingRoute(onboarding)
        }
    )
}

/** Seule fabrique d'[AppViewModel] (ticket 092) : `MainActivity` et [FuelApp] obtiennent la même instance. */
internal fun appViewModelFactory(container: AppContainer) = viewModelFactory {
    initializer { AppViewModel(container.data.profileRepository) }
}

/** Aiguillage sans état (testable) : rien pendant `LOADING` (couvert par l'écran de démarrage). */
@Composable
fun FuelRoot(gate: AppGate, onboarding: @Composable () -> Unit) {
    when (gate) {
        AppGate.LOADING -> Surface(Modifier.fillMaxSize()) {}
        AppGate.ONBOARDING -> onboarding()
        AppGate.READY -> MainScaffold()
    }
}

/**
 * Coque des onglets (ticket 092) : barre flottante, « + » et graphe de navigation, assemblé à partir d'un graphe par
 * fonctionnalité (`ui/navigation`). [startSession] appartient à l'activité : la navigation qui suit le démarrage
 * d'une séance passe par ses événements, lus ici avec le `NavController` de la coque affichée.
 */
@Composable
fun MainScaffold(
    startSession: StartSessionViewModel = viewModel(factory = startSessionViewModelFactory(appContainer()))
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    // Ticket 062 : « + » de l'onglet Produits ⇒ choix du type de produit, ouvert par la liste puis acquitté.
    val productAddRequested = rememberSaveable { mutableStateOf(false) }
    // ADR 009 J4 : la barre d'onglets n'existe que sur les 4 écrans racines ; ailleurs (sous-écrans, formulaires,
    // séance en cours) on sort par la flèche ou le retour système. Plus de changement d'onglet depuis un sous-écran,
    // donc plus de confirmation « modifications non enregistrées » à ce moment-là (BUG-029, retirée au 062).
    val currentTab = TopLevelDestination.entries.firstOrNull { destination?.hasRoute(it.route::class) == true }

    // Séance en cours (ticket 015) : plein écran sur fond noir, sans barre d'onglets.
    val liveScreen = destination?.hasRoute<Routes.Live>() == true
    Scaffold(
        containerColor = if (liveScreen) LiveSessionPalette.background else MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            Modifier
                .padding(innerPadding)
                // consumeWindowInsets : les sous-écrans qui suivent le clavier (imePadding) ne recomptent pas les
                // marges système déjà appliquées ici.
                .consumeWindowInsets(innerPadding)
        ) {
            NavHost(
                navController = navController,
                startDestination = Routes.Home,
                modifier = Modifier.fillMaxSize()
            ) {
                homeGraph(navController)
                historyGraph(navController)
                productsGraph(navController, productAddRequested)
                settingsGraph(navController)
                sessionGraph(navController)
                fuelingGraph(navController, startSession)
                liveGraph(navController, startSession)
            }
            // BUG-184 : après le NavHost, dans la même composition (contenu du Scaffold) : le NavHost a donné son
            // graphe au NavController quand l'effet démarre, même si un événement attend déjà (activité recréée).
            StartSessionEvents(startSession, navController)
            // Barre dessinée par-dessus le contenu (ADR 009 J4), à 12 dp du bas ; le contenu défile dessous.
            currentTab?.let { tab ->
                FloatingNavBar(
                    tabs = TopLevelDestination.entries.map { destination ->
                        FloatingNavTab(
                            label = stringResource(destination.labelRes),
                            iconRes = destination.iconRes,
                            selected = destination == tab,
                            onClick = { openTab(navController, destination) }
                        )
                    },
                    // Ticket 062 (Q10) : nouvelle séance partout, nouveau produit dans l'onglet Produits.
                    addDescription = stringResource(
                        if (tab == TopLevelDestination.PRODUCTS) R.string.nav_add_product else R.string.home_add
                    ),
                    onAdd = {
                        if (tab == TopLevelDestination.PRODUCTS) {
                            productAddRequested.value = true
                        } else {
                            // Le retour ramène à l'onglet d'origine (la séance s'empile sur sa pile).
                            navController.navigate(Routes.NewSession())
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = FuelDimens.floatingBarBottomOffset)
                )
            }
        }
    }
}
