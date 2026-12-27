package app.fuel.navigation

import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import app.fuel.BuildConfig
import app.fuel.feature.settings.AboutScreen
import app.fuel.feature.settings.ContentResolverFiles
import app.fuel.feature.settings.DataSettingsRoute
import app.fuel.feature.settings.DataSettingsViewModel
import app.fuel.feature.settings.IntervalsSettingsRoute
import app.fuel.feature.settings.IntervalsSettingsViewModel
import app.fuel.feature.settings.MethodScreen
import app.fuel.feature.settings.ProfileRoute
import app.fuel.feature.settings.ProfileViewModel
import app.fuel.feature.settings.RemindersSettingsRoute
import app.fuel.feature.settings.SettingsScreen
import app.fuel.feature.settings.WatchHelpScreen
import app.fuel.feature.settings.openAppNotificationSettings
import app.fuel.feature.settings.rememberSettingsMenuValues
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.launch

/** Onglet Réglages et ses sous-écrans (profil, Intervals.icu, données, rappels, montre, à propos, méthode). */
internal fun NavGraphBuilder.settingsGraph(navController: NavHostController) {
    composable<Routes.Settings> {
        RootScreen {
            val container = appContainer()
            // Ticket 126 : rallumer le rappel de départ redemande l'autorisation des notifications si elle manque.
            val askNotifications = rememberDepartureNotificationRequest(container)
            SettingsScreen(
                onOpenProfile = { navController.navigate(Routes.SettingsProfile) },
                onOpenIntervals = { navController.navigate(Routes.SettingsIntervals) },
                onOpenAbout = { navController.navigate(Routes.SettingsAbout) },
                onOpenReminders = { navController.navigate(Routes.SettingsReminders) },
                onOpenWatchHelp = { navController.navigate(Routes.SettingsWatch) },
                onOpenData = { navController.navigate(Routes.SettingsData) },
                onOpenMethod = { navController.navigate(Routes.SettingsMethod) },
                // Ticket 054, plan B : entrée Intervals.icu masquée.
                intervalsEnabled = container.intervalsEnabled,
                // Ticket 078 : valeurs actuelles du menu (Intervals.icu, rappels) ; 081 : affichage.
                values = rememberSettingsMenuValues(
                    container.data.intervalsAccount,
                    container.liveSession.scheduler,
                    container.data.profileRepository
                ),
                // Ticket 081 : écrit dans le DataStore du profil, hors de la portée de l'écran
                // (quitter l'onglet juste après l'appui n'annule pas l'écriture).
                onShowPlanProductsChange = { enabled ->
                    container.appScope.launch(CoroutineName("plan-products-setting")) {
                        container.data.profileRepository.update {
                            it.copy(showPlanProducts = enabled)
                        }
                    }
                },
                // Ticket 126 : même écriture hors de la portée de l'écran ; l'observateur du rappel de départ retire ou
                // reprogramme alarmes et notification.
                onDepartureReminderChange = { enabled ->
                    container.appScope.launch(CoroutineName("departure-setting")) {
                        container.data.profileRepository.update { it.copy(departureReminderEnabled = enabled) }
                    }
                    if (enabled) askNotifications(null, true)
                }
            )
        }
    }
    composable<Routes.SettingsProfile> {
        val container = appContainer()
        val viewModel: ProfileViewModel = viewModel(
            factory = screenViewModelFactory(container) { ProfileViewModel(container.data.profileRepository) }
        )
        ProfileRoute(viewModel, onBack = { navController.popBackStack() })
    }
    composable<Routes.SettingsIntervals> {
        val container = appContainer()
        val viewModel: IntervalsSettingsViewModel = viewModel(
            factory = screenViewModelFactory(container) {
                IntervalsSettingsViewModel(
                    container.data.intervalsAccount,
                    container.intervalsConnectionTester,
                    container.clock,
                    authorizer = container.intervalsAuthorizer,
                    apiKeyEntry = container.intervalsApiKeyEntry
                )
            }
        )
        IntervalsSettingsRoute(
            viewModel,
            onBack = { navController.popBackStack() },
            // Schéma privé de l'adresse de retour = applicationId (ADR 008 § 7) : l'Auth Tab le reconnaît.
            redirectScheme = BuildConfig.APPLICATION_ID
        )
    }
    composable<Routes.SettingsData> {
        // Ticket 017 : export / import (sélecteur système) et suppression totale.
        val container = appContainer()
        val resolver = LocalContext.current.applicationContext.contentResolver
        val viewModel: DataSettingsViewModel = viewModel(
            factory = screenViewModelFactory(container) {
                DataSettingsViewModel(
                    container.dataManagement,
                    ContentResolverFiles(resolver),
                    clock = container.clock::millis
                )
            }
        )
        DataSettingsRoute(viewModel, onBack = { navController.popBackStack() })
    }
    composable<Routes.SettingsAbout> {
        AboutScreen(onBack = { navController.popBackStack() })
    }
    composable<Routes.SettingsMethod> {
        // Ticket 019 : « Comment c'est calculé » (INF-2).
        MethodScreen(onBack = { navController.popBackStack() })
    }
    composable<Routes.SettingsReminders> {
        val container = appContainer()
        RemindersSettingsRoute(
            scheduler = container.liveSession.scheduler,
            scheduleTest = container.liveSession::scheduleTest,
            onBack = { navController.popBackStack() },
            onOpenWatchHelp = { navController.navigate(Routes.SettingsWatch) }
        )
    }
    composable<Routes.SettingsWatch> {
        val context = LocalContext.current
        WatchHelpScreen(
            onBack = { navController.popBackStack() },
            onOpenNotificationSettings = { openAppNotificationSettings(context) }
        )
    }
}
