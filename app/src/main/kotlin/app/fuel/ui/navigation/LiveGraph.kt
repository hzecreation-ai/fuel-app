package app.fuel.ui.navigation

import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import app.fuel.feature.live.LiveSessionRoute
import app.fuel.feature.live.LiveSessionViewModel
import app.fuel.feature.settings.ReminderDiagnostics

/** Séance en cours (ticket 015), plein écran ; « Démarrer » du mode « prête » (ticket 040) par [startSession]. */
internal fun NavGraphBuilder.liveGraph(navController: NavHostController, startSession: StartSessionViewModel) {
    composable<Routes.Live> { entry ->
        val container = appContainer()
        val context = LocalContext.current
        val sessionId = entry.toRoute<Routes.Live>().sessionId
        val viewModel: LiveSessionViewModel = viewModel(
            factory = viewModelFactory {
                initializer {
                    LiveSessionViewModel(
                        sessionId = sessionId,
                        sessionRepository = container.data.sessionRepository,
                        profileRepository = container.data.profileRepository,
                        actions = container.liveSession,
                        backgroundErrors = container.backgroundErrors,
                        degraded = {
                            ReminderDiagnostics.read(
                                context.applicationContext,
                                container.liveSession.scheduler
                            )
                                .degraded
                        }
                    )
                }
            }
        )
        val startFromReady = rememberStartSession(startSession, openOnStarted = false)
        LiveSessionRoute(
            viewModel,
            onBack = { navController.popBackStack() },
            // Liste des prises : écran des horaires, en lecture seule hors séance prévue (ticket 014).
            onOpenIntakes = { navController.navigate(Routes.Schedule(sessionId)) },
            onCheckReminders = { navController.navigate(Routes.SettingsReminders) },
            // À l'arrêt : séance DONE, puis formulaire de ressenti ignorable (ticket 016).
            onFinished = { id ->
                navController.navigate(Routes.SessionDone(id)) {
                    popUpTo(Routes.Home)
                }
            },
            // Ticket 040 : « Démarrer » du mode « prête » ; l'écran reste affiché et passe « en cours ».
            onStart = { startFromReady(sessionId) },
            // BUG-155 : séance annulée, redevenue prévue : retour à l'accueil, où elle réapparaît.
            onCancelled = { navController.backToHome() },
            clock = container.clock::millis
        )
    }
}
