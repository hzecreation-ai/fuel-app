package app.fuel.navigation

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import app.fuel.AppContainer
import app.fuel.R
import app.fuel.feature.home.HomeActions
import app.fuel.feature.home.HomeScreen
import app.fuel.feature.home.HomeTabPreference
import app.fuel.feature.home.HomeViewModel
import app.fuel.feature.home.IntervalsDetailViewModel
import app.fuel.feature.home.IntervalsWorkoutDetailScreen
import app.fuel.feature.home.UpcomingItem
import app.fuel.feature.home.UpcomingTarget
import app.fuel.feature.home.target
import java.time.LocalDate

/** Onglet Accueil (tickets 022, 063, 064, 082) et détail d'une séance Intervals.icu. */
internal fun NavGraphBuilder.homeGraph(navController: NavHostController) {
    composable<Routes.Home> {
        RootScreen {
            val container = appContainer()
            val home: HomeViewModel = viewModel(factory = homeViewModelFactory(container))
            val planned by home.planned.collectAsStateWithLifecycle()
            val templates by home.templates.collectAsStateWithLifecycle()
            val active by home.active.collectAsStateWithLifecycle()
            val upcoming by home.upcoming.collectAsStateWithLifecycle()
            val agenda by home.agenda.collectAsStateWithLifecycle()
            // Ticket 081 : produits du ravito sur les séances planifiées (réglage, sans redémarrer).
            val showPlanProducts by home.showPlanProducts.collectAsStateWithLifecycle()
            // Ticket 082 : onglet de « Mes séances » mémorisé (préférence locale).
            val tabs = rememberHomeTabPreference()
            var tab by rememberSaveable { mutableStateOf(tabs.read()) }
            // CA6 : ouverture de l'accueil et retour au premier plan (requête limitée à 1 par minute).
            LifecycleEventEffect(Lifecycle.Event.ON_START) { home.onStart() }
            val context = LocalContext.current
            val deletedMessage = stringResource(R.string.session_deleted)
            HomeScreen(
                clock = container.clock,
                upcoming = upcoming,
                agenda = agenda,
                showPlanProducts = showPlanProducts,
                tab = tab,
                onTabChange = { chosen ->
                    tab = chosen
                    tabs.write(chosen)
                },
                actions = HomeActions(
                    onOpen = { item -> navController.navigate(upcomingRoute(item)) },
                    onRefresh = home::refresh,
                    onConnect = { navController.navigate(Routes.SettingsIntervals) },
                    // Ticket 082 (CA8) : détail complet d'une séance Intervals.icu, sans calcul.
                    onOpenDetail = { item ->
                        navController.navigate(
                            intervalsDetailRoute(item.workout.id, item.workout.start?.toLocalDate())
                        )
                    },
                    onShowIntervals = { eventId, date ->
                        navController.navigate(intervalsDetailRoute(eventId, date))
                    },
                    onOpenRecord = { id -> navController.navigate(Routes.HomeRecord(id)) },
                    onPlanDay = { date -> navController.navigate(Routes.NewSession(epochDay = date.toEpochDay())) },
                    onVisibleDays = home::onVisibleDays
                ),
                planned = planned,
                onCompose = { id -> navController.navigate(Routes.Fueling(id)) },
                onSchedule = { id -> navController.navigate(Routes.Schedule(id)) },
                // Ticket 023 : « Modifier la séance ».
                onEditSession = { id -> navController.navigate(Routes.EditSession(id)) },
                // Ticket 084-g : séance sans prise pendant, ses conseils (résultat de la séance).
                onShowAdvice = { id -> navController.navigate(Routes.EditSession(id, showResult = true)) },
                // Ticket 023, CA7 : « Supprimer » sur la carte, après confirmation.
                onDeleteSession = { id ->
                    home.deletePlanned(id) {
                        Toast.makeText(context, deletedMessage, Toast.LENGTH_SHORT).show()
                    }
                },
                // Ticket 015 : séance en cours en tête de l'accueil.
                active = active,
                onOpenLive = { id -> navController.navigate(Routes.Live(id)) },
                // Ticket 040 : « lecture » d'une carte prête (plan et horaires enregistrés) ⇒ écran Séance
                // en cours en mode « prête », sans rien démarrer (décision du porteur du 30/11).
                onStartSession = { id -> navController.navigate(Routes.Live(id)) },
                // Ticket 063 : action de l'état vide du bloc héros (« Rien de prévu. On planifie ? »).
                onNewSession = { navController.navigate(Routes.NewSession()) },
                templates = templates,
                // RAV-2 CA3 : séance pré-remplie (sport, durée) ; le modèle remplit ensuite le plan.
                onNewSessionFromTemplate = { template ->
                    navController.navigate(
                        Routes.NewSession(
                            templateId = template.template.id,
                            sport = template.template.sport,
                            durationMin = template.template.durationMin
                        )
                    )
                }
            )
        }
    }
    composable<Routes.IntervalsDetail> { entry ->
        // Ticket 082 (CA8) : détail d'une séance Intervals.icu, lu dans le cache mémoire (mois chargé si
        // besoin) ; rien n'est calculé ni enregistré à l'ouverture.
        val container = appContainer()
        val route = entry.toRoute<Routes.IntervalsDetail>()
        val eventId = route.eventId
        val date = route.epochDay?.let(LocalDate::ofEpochDay)
        val viewModel: IntervalsDetailViewModel = viewModel(
            factory = screenViewModelFactory(container) {
                IntervalsDetailViewModel(
                    eventId,
                    date,
                    container.upcomingWorkouts,
                    container.data.sessionRepository,
                    container.data.profileRepository
                )
            }
        )
        val ui by viewModel.state.collectAsStateWithLifecycle()
        IntervalsWorkoutDetailScreen(
            ui = ui,
            today = LocalDate.now(container.clock),
            onBack = { navController.popBackStack() },
            onAction = { item -> navController.navigate(upcomingRoute(item)) },
            // BUG-160 : hors ligne, « Réessayer » redemande le mois ; clé refusée, « Vérifier la clé ».
            onRetry = viewModel::retry,
            onConnect = { navController.navigate(Routes.SettingsIntervals) }
        )
    }
}

/** Onglet mémorisé de « Mes séances » (ticket 082), préférence locale. */
@Composable
private fun rememberHomeTabPreference(): HomeTabPreference {
    val context = LocalContext.current
    return remember(context) { HomeTabPreference(context) }
}

/** Accueil : séances à venir (ticket 022), pré-calcul (025) ; « Mes séances » (082). */
private fun homeViewModelFactory(container: AppContainer) = screenViewModelFactory(container) {
    HomeViewModel(
        container.data.sessionRepository,
        container.data.planTemplateRepository,
        // Ticket 054, plan B : Intervals.icu masqué ⇒ ni section ni « Connecter Intervals.icu ».
        upcomingRepository = container.upcomingWorkouts.takeIf { container.intervalsEnabled },
        profileRepository = container.data.profileRepository,
        precalculator = container.sessionPrecalculator,
        clock = container.clock
    )
}

/**
 * Appui sur une séance à venir : fiche de la séance terminée (045 CA3), séance déjà enregistrée ouverte (022 CA4),
 * sinon résultat calculé (CA3, séance Intervals.icu : seul l'id de l'événement passe dans la route).
 */
internal fun upcomingRoute(item: UpcomingItem): Any = when (val target = item.target()) {
    is UpcomingTarget.Record -> Routes.HomeRecord(target.sessionId)
    is UpcomingTarget.Saved -> Routes.Fueling(target.sessionId)
    is UpcomingTarget.Calculate -> Routes.NewSession(intervalsEventId = target.eventId)
}

private fun intervalsDetailRoute(eventId: String, date: LocalDate?) =
    Routes.IntervalsDetail(eventId, date?.toEpochDay())
