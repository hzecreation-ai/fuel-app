package app.fuel.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import app.fuel.AppContainer
import app.fuel.FuelApplication
import app.fuel.ui.components.LocalBottomBarClearance
import app.fuel.ui.theme.FuelDimens

/** Conteneur de l'appli (ADR 001, DI manuelle), lu seulement par la coque et ses graphes de navigation. */
@Composable
internal fun appContainer(): AppContainer = (LocalContext.current.applicationContext as FuelApplication).container

/**
 * Écran racine (onglet) : fournit la marge de fin de liste sous la barre flottante (ADR 009 J4 : 96 dp + encart
 * système). L'encart système du bas est déjà retiré par la marge de `MainScaffold` : restent 96 dp depuis ce bord.
 */
@Composable
internal fun RootScreen(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBottomBarClearance provides FuelDimens.listEndClearance, content = content)
}

/**
 * Onglet touché dans la barre flottante, toujours depuis un écran racine (ticket 062 : pas de barre sur les
 * sous-écrans). L'écran racine quitté garde son état (restauré en y revenant), sauf l'accueil.
 *
 * BUG-055 : l'onglet Accueil ramène **toujours** à la racine de l'accueil, sa pile n'est jamais restaurée. Elle
 * n'est donc pas gardée quand on la quitte pour un autre onglet ; les autres onglets gardent la leur.
 */
internal fun openTab(navController: NavHostController, destination: TopLevelDestination) {
    val onHome = navController.currentBackStackEntry?.destination?.hasRoute<Routes.Home>() == true
    if (destination == TopLevelDestination.HOME) {
        // L'accueil, destination de départ, est toujours en bas de la pile : on dépile jusqu'à lui.
        val popped = navController.popBackStack(Routes.Home, inclusive = false, saveState = !onHome)
        if (!popped && !onHome) navController.navigate(Routes.Home) { launchSingleTop = true }
        return
    }
    navigateToTab(navController, destination, saveState = !onHome)
}

/**
 * Onglet principal (barre du bas) : une seule instance, état de l'onglet restauré.
 * [saveState] faux : la pile de l'onglet quitté n'est pas gardée (accueil, BUG-055).
 */
private fun navigateToTab(
    navController: NavHostController,
    destination: TopLevelDestination,
    saveState: Boolean = true
) {
    navController.navigate(destination.route) {
        popUpTo(navController.graph.findStartDestination().id) { this.saveState = saveState }
        launchSingleTop = true
        restoreState = true
    }
}

/** Retour à l'accueil (BUG-155) : on dépile jusqu'à lui, ou on l'ouvre s'il n'est plus dans la pile. */
internal fun NavController.backToHome() {
    if (!popBackStack(Routes.Home, inclusive = false)) navigate(Routes.Home)
}

/** Ferme l'écran [entry] s'il est encore celui du dessus ; sinon rien (BUG-055). */
internal fun NavController.popIfCurrent(entry: NavBackStackEntry): Boolean =
    currentBackStackEntry?.id == entry.id && popBackStack()

/**
 * BUG-138 : « Fermer » d'un écran du parcours d'une séance ([entry] : plan/ravito, horaires) ramène à l'écran racine
 * de l'onglet d'origine, en dépilant tout le parcours sans le garder. La pile a l'accueil (départ) en bas et au plus
 * un autre onglet au-dessus (`navigateToTab` dépile jusqu'au départ) : l'onglet d'origine est cet autre onglet s'il
 * est présent, sinon l'accueil. Rien si [entry] n'est plus l'écran du dessus (même garde que [popIfCurrent], BUG-055).
 * [roots] : routes typées des écrans racines.
 */
internal fun NavController.closeFlow(
    entry: NavBackStackEntry,
    roots: List<Any> = TopLevelDestination.entries.map { it.route }
): Boolean {
    if (currentBackStackEntry?.id != entry.id) return false
    val start = graph.findStartDestination()
    val present = roots.filter { route -> runCatching { getBackStackEntry(route) }.isSuccess }
    val root = present.firstOrNull { !start.hasRoute(it::class) } ?: present.firstOrNull() ?: return false
    return popBackStack(root, inclusive = false)
}
