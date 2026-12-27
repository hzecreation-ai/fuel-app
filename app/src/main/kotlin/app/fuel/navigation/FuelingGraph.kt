package app.fuel.navigation

import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import app.fuel.feature.fueling.FuelingRoute
import app.fuel.feature.fueling.FuelingViewModel
import app.fuel.feature.fueling.ScheduleRoute
import app.fuel.feature.fueling.ScheduleViewModel

/**
 * Composition du ravito (ticket 013) et horaires des prises (ticket 014). « Démarrer la séance » passe par
 * [startSession], le ViewModel de démarrage de la coque (ticket 092).
 */
internal fun NavGraphBuilder.fuelingGraph(navController: NavHostController, startSession: StartSessionViewModel) {
    composable<Routes.Fueling> { entry ->
        val container = appContainer()
        val route = entry.toRoute<Routes.Fueling>()
        val sessionId = route.sessionId
        val templateId = route.templateId
        val viewModel: FuelingViewModel = viewModel(
            factory = screenViewModelFactory(container) {
                FuelingViewModel(
                    sessionId = sessionId,
                    sessionRepository = container.data.sessionRepository,
                    productRepository = container.data.productRepository,
                    templateRepository = container.data.planTemplateRepository,
                    // Plan en cours conservé si le système tue le processus.
                    savedState = createSavedStateHandle(),
                    initialTemplateId = templateId
                )
            }
        )
        FuelingRoute(
            viewModel,
            onExit = { navController.popBackStack() },
            onSchedule = { navController.navigate(Routes.Schedule(sessionId)) },
            // Ticket 029, CA5 : premier produit créé depuis la composition ; on y revient ensuite.
            onCreateProduct = { type, model ->
                navController.navigate(Routes.ProductEditor(copyFromId = model?.id, type = type))
            },
            // BUG-138 : croix « Fermer » ⇒ racine de l'onglet d'origine, pile du parcours vidée.
            onClose = { navController.closeFlow(entry) }
        )
    }
    composable<Routes.Schedule> { entry ->
        val container = appContainer()
        val sessionId = entry.toRoute<Routes.Schedule>().sessionId
        val viewModel: ScheduleViewModel = viewModel(
            factory = screenViewModelFactory(container) {
                ScheduleViewModel(
                    sessionId = sessionId,
                    sessionRepository = container.data.sessionRepository,
                    profileRepository = container.data.profileRepository,
                    // Échéancier en cours conservé si le système tue le processus.
                    savedState = createSavedStateHandle()
                )
            }
        )
        // Ticket 015 : « Démarrer la séance » lance les rappels puis ouvre la séance en cours.
        // Ticket 084-g (CA5) : pas de demande de notifications pour un sport sans rappel pendant l'effort.
        val start = rememberStartSession(
            startSession,
            remindersDuringEffort = { viewModel.state.value.session?.sport?.remindersDuringEffort != false }
        )
        // Ticket 126 : demande anticipée de l'autorisation des notifications, juste après l'enregistrement des horaires.
        val askNotifications =
            rememberDepartureNotificationRequest(container, onRefused = viewModel::onNotificationsRefused)
        ScheduleRoute(
            viewModel,
            onExit = { navController.popBackStack() },
            onSaved = { askNotifications(viewModel.state.value.session, false) },
            onOpenReminderSettings = { navController.navigate(Routes.SettingsReminders) },
            onStart = { start(sessionId) },
            onCompanionCard = { navController.navigate(Routes.CompanionCard(sessionId)) },
            // BUG-138 : croix « Fermer » ⇒ racine de l'onglet d'origine, pile du parcours vidée.
            onClose = { navController.closeFlow(entry) }
        )
    }
}
