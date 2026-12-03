package app.fuel.ui.navigation

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import app.fuel.R
import app.fuel.feature.history.FeedbackRoute
import app.fuel.feature.history.FeedbackViewModel
import app.fuel.feature.history.HistoryRoute
import app.fuel.feature.history.HistoryViewModel
import app.fuel.feature.history.ReplanViewModel
import app.fuel.feature.history.SessionRecordRoute
import app.fuel.feature.history.SessionRecordViewModel
import app.fuel.feature.session.SessionReplanner

/**
 * Onglet Historique (ticket 016), fiche d'une séance et ressenti. La fiche s'ouvre depuis l'historique et depuis
 * l'accueil pour une séance Intervals.icu terminée (ticket 045, CA3 : même page, l'onglet Accueil reste sélectionné) ;
 * le ressenti s'ouvre aussi à la fin d'une séance (ticket 015).
 */
internal fun NavGraphBuilder.historyGraph(navController: NavHostController) {
    composable<Routes.History> {
        RootScreen {
            // Ticket 016 : historique filtrable (HIS-3), fiche d'une séance au toucher.
            val container = appContainer()
            val viewModel: HistoryViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        HistoryViewModel(
                            container.data.sessionRepository,
                            container.data.profileRepository,
                            // Filtres conservés si le système tue le processus.
                            savedState = createSavedStateHandle(),
                            clock = container.clock
                        )
                    }
                }
            )
            HistoryRoute(viewModel, onOpen = { id -> navController.navigate(Routes.Record(id)) })
        }
    }
    recordScreens<Routes.Record>(navController, feedback = Routes::RecordFeedback)
    feedbackScreen<Routes.RecordFeedback>(navController)
    recordScreens<Routes.HomeRecord>(navController, feedback = Routes::HomeRecordFeedback)
    feedbackScreen<Routes.HomeRecordFeedback>(navController)
    composable<Routes.SessionDone> { entry ->
        // Ticket 016 (HIS-2 CA1) : ressenti proposé à la fin de la séance ; « Plus tard » ne perd rien (la
        // séance est déjà DONE, le ressenti reste à noter depuis l'historique).
        val sessionId = entry.toRoute<Routes.SessionDone>().sessionId
        val viewModel = feedbackViewModel(sessionId)
        FeedbackRoute(viewModel, afterSession = true, onExit = { navController.popBackStack() })
    }
}

/** Fiche d'une séance (ticket 016) de route [R] ; son ressenti s'ouvre sur la route donnée par [feedback]. */
private inline fun <reified R : RecordDestination> NavGraphBuilder.recordScreens(
    navController: NavHostController,
    noinline feedback: (Long) -> FeedbackDestination
) {
    composable<R> { entry ->
        val container = appContainer()
        val sessionId = entry.toRoute<R>().sessionId
        val viewModel: SessionRecordViewModel = viewModel(
            factory = viewModelFactory {
                initializer {
                    SessionRecordViewModel(
                        sessionId,
                        container.data.sessionRepository,
                        container.data.profileRepository
                    )
                }
            }
        )
        // Ticket 053 : « Replanifier » une séance « Pas démarrée » (météo de nouveau si elle était automatique).
        val replanViewModel: ReplanViewModel = viewModel(
            factory = viewModelFactory {
                initializer {
                    ReplanViewModel(
                        sessionId,
                        SessionReplanner(
                            container.data.sessionRepository,
                            weatherProvider = container.weatherProvider,
                            locationProvider = container.locationProvider,
                            clock = container.clock
                        ),
                        container.data.profileRepository,
                        createSavedStateHandle(),
                        container.clock
                    )
                }
            }
        )
        val context = LocalContext.current
        val deletedMessage = stringResource(R.string.record_deleted)
        SessionRecordRoute(
            viewModel,
            onBack = { navController.popBackStack() },
            onFeedback = { navController.navigate(feedback(sessionId)) },
            // BUG-039 : fiche d'une séance démarrée entre-temps depuis l'accueil.
            onOpenLive = { navController.navigate(Routes.Live(sessionId)) },
            onDeleted = {
                Toast.makeText(context.applicationContext, deletedMessage, Toast.LENGTH_SHORT).show()
                navController.popBackStack()
            },
            replanViewModel = replanViewModel,
            // La séance redevient prévue : elle quitte l'historique (CA6), on revient à la liste.
            onReplanned = { message ->
                Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()
                navController.popBackStack()
            }
        )
    }
}

/** Ressenti noté depuis une fiche (ticket 016). */
private inline fun <reified F : FeedbackDestination> NavGraphBuilder.feedbackScreen(navController: NavHostController) {
    composable<F> { entry ->
        val sessionId = entry.toRoute<F>().sessionId
        val viewModel = feedbackViewModel(sessionId)
        FeedbackRoute(viewModel, afterSession = false, onExit = { navController.popBackStack() })
    }
}

/** Formulaire de ressenti d'une séance (ticket 016), saisie conservée si le système tue le processus. */
@Composable
private fun feedbackViewModel(sessionId: Long): FeedbackViewModel {
    val container = appContainer()
    return viewModel(
        factory = viewModelFactory {
            initializer {
                FeedbackViewModel(
                    sessionId,
                    container.data.sessionRepository,
                    container.data.profileRepository,
                    savedState = createSavedStateHandle(),
                    clock = container.clock
                )
            }
        }
    )
}
