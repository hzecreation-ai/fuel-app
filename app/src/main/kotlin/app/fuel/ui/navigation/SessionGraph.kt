package app.fuel.ui.navigation

import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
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
import app.fuel.feature.session.NEW_SESSION_FORM_KEY
import app.fuel.feature.session.NewSessionRoute
import app.fuel.feature.session.NewSessionViewModel
import app.fuel.feature.session.SessionPrefill
import java.time.LocalDate

/** Nouvelle séance (saisie, choix Intervals.icu, résultat) et modification d'une séance enregistrée (ticket 023). */
internal fun NavGraphBuilder.sessionGraph(navController: NavHostController) {
    composable<Routes.NewSession> { entry ->
        val container = appContainer()
        val route = entry.toRoute<Routes.NewSession>()
        val templateId = route.templateId
        // Ticket 022 : séance choisie sur l'accueil (id de l'événement seulement, lu dans le cache mémoire).
        val intervalsId = route.intervalsEventId?.takeIf { it.isNotEmpty() }
        val intervalsWorkout = intervalsId?.let { container.upcomingWorkouts.find(it) }
        // Séance absente du cache (liste vidée, déconnexion) et parcours non restauré : retour à l'accueil
        // avec un message, plutôt qu'un formulaire vide.
        if (intervalsId != null && intervalsWorkout == null &&
            !entry.savedStateHandle.contains(NEW_SESSION_FORM_KEY)
        ) {
            val context = LocalContext.current
            val message = stringResource(R.string.upcoming_not_found)
            LaunchedEffect(entry) {
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                navController.popBackStack()
            }
            return@composable
        }
        // Séance « à partir d'un modèle » (ticket 013) : sport et durée du modèle, modifiables.
        val prefill = templateId?.let {
            SessionPrefill(
                sport = route.sport,
                durationMinutes = route.durationMin?.takeIf { it > 0 }
            )
        } ?: route.epochDay?.let { day ->
            // Ticket 082 / BUG-159 : « Planifier » d'un jour vide, le jour choisi seul ; l'heure est à saisir.
            SessionPrefill(
                startAtMillis = LocalDate.ofEpochDay(day)
                    .atStartOfDay(container.clock.zone)
                    .toInstant()
                    .toEpochMilli(),
                askStartTime = true
            )
        }
        val viewModel: NewSessionViewModel = viewModel(
            factory = viewModelFactory {
                initializer {
                    NewSessionViewModel(
                        profileRepository = container.data.profileRepository,
                        sessionRepository = container.data.sessionRepository,
                        clock = container.clock,
                        // Saisie et étape conservées si le système tue le processus (R4).
                        savedState = createSavedStateHandle(),
                        // Ticket 011 : bouton « Récupérer la météo ».
                        weatherProvider = container.weatherProvider,
                        locationProvider = container.locationProvider,
                        // Ticket 018 : « Choisir une séance Intervals.icu », liste partagée avec l'accueil
                        // (même cache mémoire, ticket 036).
                        upcomingWorkouts = container.upcomingWorkouts,
                        prefill = prefill,
                        intervalsWorkout = intervalsWorkout,
                        precalculator = container.sessionPrecalculator
                    )
                }
            }
        )
        NewSessionRoute(
            viewModel,
            onExit = { navController.popBackStack() },
            // Ticket 013 : « Composer le ravito » une fois la séance enregistrée (le modèle éventuel suit).
            onCompose = { sessionId ->
                navController.navigate(Routes.Fueling(sessionId, templateId)) {
                    popUpTo<Routes.NewSession> { inclusive = true }
                }
            },
            // Ticket 036, CA2 : séance Intervals.icu déjà enregistrée ⇒ elle s'ouvre (comme sur l'accueil),
            // pas de doublon ; le retour ramène à la liste.
            onOpenSaved = { sessionId -> navController.navigate(Routes.Fueling(sessionId)) },
            // Ticket 045, CA3 : séance terminée ⇒ sa fiche, comme depuis l'historique.
            onOpenRecord = { sessionId -> navController.navigate(Routes.HomeRecord(sessionId)) },
            onConnect = { navController.navigate(Routes.SettingsIntervals) }
        )
    }
    composable<Routes.EditSession> { entry ->
        val container = appContainer()
        val sessionId = entry.toRoute<Routes.EditSession>().sessionId
        val viewModel: NewSessionViewModel = viewModel(
            factory = viewModelFactory {
                initializer {
                    NewSessionViewModel(
                        profileRepository = container.data.profileRepository,
                        sessionRepository = container.data.sessionRepository,
                        clock = container.clock,
                        // Saisie et étape conservées si le système tue le processus (R4).
                        savedState = createSavedStateHandle(),
                        weatherProvider = container.weatherProvider,
                        locationProvider = container.locationProvider,
                        upcomingWorkouts = container.upcomingWorkouts,
                        precalculator = container.sessionPrecalculator,
                        // Ticket 023 : séance enregistrée à modifier (pas de choix Intervals.icu ici).
                        editSessionId = sessionId
                    )
                }
            }
        )
        val context = LocalContext.current
        val deletedMessage = stringResource(R.string.session_deleted)
        NewSessionRoute(
            viewModel,
            onExit = { navController.popBackStack() },
            onCompose = { id ->
                navController.navigate(Routes.Fueling(id)) {
                    popUpTo<Routes.EditSession> { inclusive = true }
                }
            },
            onDeleted = {
                Toast.makeText(context, deletedMessage, Toast.LENGTH_SHORT).show()
                navController.popBackStack()
            }
        )
    }
}
