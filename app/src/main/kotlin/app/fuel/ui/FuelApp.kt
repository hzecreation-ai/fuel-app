package app.fuel.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.fuel.AppContainer
import app.fuel.BackgroundErrors
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.model.ProductType
import app.fuel.engine.Sport
import app.fuel.feature.fueling.FuelingRoute
import app.fuel.feature.fueling.FuelingViewModel
import app.fuel.feature.fueling.ScheduleRoute
import app.fuel.feature.fueling.ScheduleViewModel
import app.fuel.feature.history.FeedbackRoute
import app.fuel.feature.history.FeedbackViewModel
import app.fuel.feature.history.HistoryRoute
import app.fuel.feature.history.HistoryViewModel
import app.fuel.feature.history.ReplanViewModel
import app.fuel.feature.history.SessionRecordRoute
import app.fuel.feature.history.SessionRecordViewModel
import app.fuel.feature.home.HomeActions
import app.fuel.feature.home.HomeScreen
import app.fuel.feature.home.HomeTabPreference
import app.fuel.feature.home.HomeViewModel
import app.fuel.feature.home.IntervalsDetailViewModel
import app.fuel.feature.home.IntervalsWorkoutDetailScreen
import app.fuel.feature.home.UpcomingItem
import app.fuel.feature.home.UpcomingTarget
import app.fuel.feature.home.target
import app.fuel.feature.live.LiveSessionRoute
import app.fuel.feature.live.LiveSessionViewModel
import app.fuel.feature.onboarding.AppGate
import app.fuel.feature.onboarding.AppViewModel
import app.fuel.feature.onboarding.OnboardingRoute
import app.fuel.feature.onboarding.OnboardingViewModel
import app.fuel.feature.products.ProductEditorRoute
import app.fuel.feature.products.ProductEditorViewModel
import app.fuel.feature.products.ProductListRoute
import app.fuel.feature.products.ProductListViewModel
import app.fuel.feature.session.NEW_SESSION_FORM_KEY
import app.fuel.feature.session.NewSessionRoute
import app.fuel.feature.session.NewSessionViewModel
import app.fuel.feature.session.SessionPrefill
import app.fuel.feature.session.SessionReplanner
import app.fuel.feature.settings.AboutScreen
import app.fuel.feature.settings.ContentResolverFiles
import app.fuel.feature.settings.DataSettingsRoute
import app.fuel.feature.settings.DataSettingsViewModel
import app.fuel.feature.settings.IntervalsSettingsRoute
import app.fuel.feature.settings.IntervalsSettingsViewModel
import app.fuel.feature.settings.MethodScreen
import app.fuel.feature.settings.ProfileRoute
import app.fuel.feature.settings.ProfileViewModel
import app.fuel.feature.settings.ReminderDiagnostics
import app.fuel.feature.settings.RemindersSettingsRoute
import app.fuel.feature.settings.SettingsScreen
import app.fuel.feature.settings.WatchHelpScreen
import app.fuel.feature.settings.openAppNotificationSettings
import app.fuel.feature.settings.rememberSettingsMenuValues
import app.fuel.reminders.ReminderNotifications
import app.fuel.reminders.StartResult
import app.fuel.ui.components.FloatingNavBar
import app.fuel.ui.components.FloatingNavTab
import app.fuel.ui.components.LocalBottomBarClearance
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LiveSessionPalette
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Onglets de la barre flottante (architecture §7, ticket 062). */
enum class TopLevelDestination(
    val route: String,
    @StringRes val labelRes: Int,
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int
) {
    HOME("home", R.string.tab_home, R.string.tab_home, R.drawable.ic_tab_home),
    HISTORY("history", R.string.tab_history, R.string.history_title, R.drawable.ic_tab_history),
    PRODUCTS("products", R.string.tab_products, R.string.products_title, R.drawable.ic_tab_products),
    SETTINGS("settings", R.string.tab_settings, R.string.settings_title, R.drawable.ic_tab_settings)
}

@Composable
private fun appContainer(): AppContainer = (LocalContext.current.applicationContext as FuelApplication).container

/**
 * Racine de l'interface : accueil (avertissement + profil) tant qu'il n'est pas terminé, puis les onglets.
 * [appViewModel] est fourni par `MainActivity`, qui garde l'écran de démarrage tant que le profil n'est pas lu.
 */
@Composable
fun FuelApp(appViewModel: AppViewModel = defaultAppViewModel()) {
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

/** Aiguillage sans état (testable) : rien pendant `LOADING` (couvert par l'écran de démarrage). */
@Composable
fun FuelRoot(gate: AppGate, onboarding: @Composable () -> Unit) {
    when (gate) {
        AppGate.LOADING -> Surface(Modifier.fillMaxSize()) {}
        AppGate.ONBOARDING -> onboarding()
        AppGate.READY -> MainScaffold()
    }
}

@Composable
private fun defaultAppViewModel(): AppViewModel {
    val container = appContainer()
    return viewModel(factory = viewModelFactory { initializer { AppViewModel(container.data.profileRepository) } })
}

/** Onglets principaux et leurs sous-écrans. */
@Composable
fun MainScaffold() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // Ticket 062 : « + » de l'onglet Produits ⇒ choix du type de produit, ouvert par la liste puis acquitté.
    var productAddRequested by rememberSaveable { mutableStateOf(false) }
    // ADR 009 J4 : la barre d'onglets n'existe que sur les 4 écrans racines ; ailleurs (sous-écrans, formulaires,
    // séance en cours) on sort par la flèche ou le retour système. Plus de changement d'onglet depuis un sous-écran,
    // donc plus de confirmation « modifications non enregistrées » à ce moment-là (BUG-029, retirée au 062).
    val currentTab = TopLevelDestination.entries.firstOrNull { it.route == currentRoute }

    // Séance en cours (ticket 015) : plein écran sur fond noir, sans barre d'onglets.
    val liveScreen = currentRoute == LIVE_ROUTE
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
                startDestination = TopLevelDestination.HOME.route,
                modifier = Modifier.fillMaxSize()
            ) {
                TopLevelDestination.entries.forEach { destination ->
                    composable(destination.route) {
                        RootScreen {
                            if (destination == TopLevelDestination.SETTINGS) {
                                val container = appContainer()
                                SettingsScreen(
                                    onOpenProfile = { navController.navigate(SETTINGS_PROFILE_ROUTE) },
                                    onOpenIntervals = { navController.navigate(SETTINGS_INTERVALS_ROUTE) },
                                    onOpenAbout = { navController.navigate(SETTINGS_ABOUT_ROUTE) },
                                    onOpenReminders = { navController.navigate(SETTINGS_REMINDERS_ROUTE) },
                                    onOpenWatchHelp = { navController.navigate(SETTINGS_WATCH_ROUTE) },
                                    onOpenData = { navController.navigate(SETTINGS_DATA_ROUTE) },
                                    onOpenMethod = { navController.navigate(SETTINGS_METHOD_ROUTE) },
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
                                    }
                                )
                            } else if (destination == TopLevelDestination.HOME) {
                                val home: HomeViewModel = viewModel(factory = homeViewModelFactory(appContainer()))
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
                                        onConnect = { navController.navigate(SETTINGS_INTERVALS_ROUTE) },
                                        // Ticket 082 (CA8) : détail complet d'une séance Intervals.icu, sans calcul.
                                        onOpenDetail = { item ->
                                            navController.navigate(
                                                intervalsDetailRoute(item.workout.id, item.workout.start?.toLocalDate())
                                            )
                                        },
                                        onShowIntervals = { eventId, date ->
                                            navController.navigate(intervalsDetailRoute(eventId, date))
                                        },
                                        onOpenRecord = { id -> navController.navigate(homeRecordRoute(id)) },
                                        onPlanDay = { date -> navController.navigate(newSessionOnRoute(date)) },
                                        onVisibleDays = home::onVisibleDays
                                    ),
                                    planned = planned,
                                    onCompose = { id -> navController.navigate(fuelingRoute(id)) },
                                    onSchedule = { id -> navController.navigate(scheduleRoute(id)) },
                                    // Ticket 023 : « Modifier la séance ».
                                    onEditSession = { id -> navController.navigate(editSessionRoute(id)) },
                                    // Ticket 023, CA7 : « Supprimer » sur la carte, après confirmation.
                                    onDeleteSession = { id ->
                                        home.deletePlanned(id) {
                                            Toast.makeText(context, deletedMessage, Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    // Ticket 015 : séance en cours en tête de l'accueil.
                                    active = active,
                                    onOpenLive = { id -> navController.navigate(liveRoute(id)) },
                                    // Ticket 040 : « lecture » d'une carte prête (plan et horaires enregistrés) ⇒ écran Séance
                                    // en cours en mode « prête », sans rien démarrer (décision du porteur du 30/11).
                                    onStartSession = { id -> navController.navigate(liveRoute(id)) },
                                    // Ticket 063 : action de l'état vide du bloc héros (« Rien de prévu. On planifie ? »).
                                    onNewSession = { navController.navigate(NEW_SESSION_BASE) },
                                    templates = templates,
                                    // RAV-2 CA3 : séance pré-remplie (sport, durée) ; le modèle remplit ensuite le plan.
                                    onNewSessionFromTemplate = { template ->
                                        navController.navigate(
                                            newSessionRoute(
                                                template.template.id,
                                                template.template.sport,
                                                template.template.durationMin
                                            )
                                        )
                                    }
                                )
                            } else if (destination == TopLevelDestination.PRODUCTS) {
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
                                        navController.navigate(
                                            productEditorRoute(copyFrom = model?.id ?: NO_PRODUCT, type = type)
                                        )
                                    },
                                    onOpen = { product ->
                                        // Un produit générique ne se modifie pas : on en crée une copie (ticket 012).
                                        navController.navigate(
                                            if (product.isBuiltIn) {
                                                productEditorRoute(copyFrom = product.id)
                                            } else {
                                                productEditorRoute(id = product.id)
                                            }
                                        )
                                    },
                                    // Ticket 062 : « + » de la barre dans l'onglet Produits ⇒ choix du type.
                                    typeChoiceRequested = productAddRequested,
                                    onTypeChoiceHandled = { productAddRequested = false }
                                )
                            } else {
                                // Ticket 016 : historique filtrable (HIS-3), fiche d'une séance au toucher.
                                val container = appContainer()
                                val viewModel: HistoryViewModel = viewModel(
                                    factory = viewModelFactory {
                                        initializer {
                                            HistoryViewModel(
                                                container.data.sessionRepository,
                                                container.data.profileRepository,
                                                // Filtres conservés si le système tue le processus.
                                                savedState = createSavedStateHandle()
                                            )
                                        }
                                    }
                                )
                                HistoryRoute(viewModel, onOpen = { id -> navController.navigate(recordRoute(id)) })
                            }
                        }
                    }
                }
                // Fiche d'une séance (ticket 016) : depuis l'historique, et depuis l'accueil pour une séance Intervals.icu
                // terminée (ticket 045, CA3 : même page, l'onglet Accueil reste sélectionné).
                recordScreens(navController, RECORD_BASE)
                recordScreens(navController, HOME_RECORD_BASE)
                composable(SETTINGS_PROFILE_ROUTE) { entry ->
                    val container = appContainer()
                    val viewModel: ProfileViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer { ProfileViewModel(container.data.profileRepository) }
                        }
                    )
                    ProfileRoute(viewModel, onBack = { navController.popBackStack() })
                }
                composable(
                    NEW_SESSION_ROUTE,
                    arguments = listOf(
                        navArgument(ARG_TEMPLATE) {
                            type = NavType.LongType
                            defaultValue = NO_TEMPLATE
                        },
                        navArgument(ARG_SPORT) {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument(ARG_DURATION) {
                            type = NavType.IntType
                            defaultValue = -1
                        },
                        navArgument(ARG_INTERVALS) {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument(ARG_DAY) {
                            type = NavType.LongType
                            defaultValue = NO_DAY
                        }
                    )
                ) { entry ->
                    val container = appContainer()
                    val templateId = entry.arguments?.getLong(ARG_TEMPLATE)?.takeIf { it != NO_TEMPLATE }
                    // Ticket 022 : séance choisie sur l'accueil (id de l'événement seulement, lu dans le cache mémoire).
                    val intervalsId = entry.arguments?.getString(ARG_INTERVALS)?.takeIf { it.isNotEmpty() }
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
                            sport = entry.arguments?.getString(ARG_SPORT)
                                ?.let { name -> Sport.entries.firstOrNull { it.name == name } },
                            durationMinutes = entry.arguments?.getInt(ARG_DURATION)?.takeIf { it > 0 }
                        )
                    } ?: entry.arguments?.getLong(ARG_DAY)?.takeIf { it != NO_DAY }?.let { day ->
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
                            navController.navigate(fuelingRoute(sessionId, templateId)) {
                                popUpTo(NEW_SESSION_ROUTE) { inclusive = true }
                            }
                        },
                        // Ticket 036, CA2 : séance Intervals.icu déjà enregistrée ⇒ elle s'ouvre (comme sur l'accueil),
                        // pas de doublon ; le retour ramène à la liste.
                        onOpenSaved = { sessionId -> navController.navigate(fuelingRoute(sessionId)) },
                        // Ticket 045, CA3 : séance terminée ⇒ sa fiche, comme depuis l'historique.
                        onOpenRecord = { sessionId -> navController.navigate(homeRecordRoute(sessionId)) },
                        onConnect = { navController.navigate(SETTINGS_INTERVALS_ROUTE) }
                    )
                }
                composable(
                    EDIT_SESSION_ROUTE,
                    arguments = listOf(navArgument(ARG_SESSION_ID) { type = NavType.LongType })
                ) { entry ->
                    val container = appContainer()
                    val sessionId = entry.arguments?.getLong(ARG_SESSION_ID) ?: 0L
                    val viewModel: NewSessionViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                NewSessionViewModel(
                                    profileRepository = container.data.profileRepository,
                                    sessionRepository = container.data.sessionRepository,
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
                            navController.navigate(fuelingRoute(id)) {
                                popUpTo(EDIT_SESSION_ROUTE) { inclusive = true }
                            }
                        },
                        onDeleted = {
                            Toast.makeText(context, deletedMessage, Toast.LENGTH_SHORT).show()
                            navController.popBackStack()
                        }
                    )
                }
                composable(
                    PRODUCT_EDITOR_ROUTE,
                    arguments = listOf(
                        navArgument(ARG_PRODUCT_ID) {
                            type = NavType.LongType
                            defaultValue = NO_PRODUCT
                        },
                        navArgument(ARG_COPY_FROM) {
                            type = NavType.LongType
                            defaultValue = NO_PRODUCT
                        },
                        navArgument(ARG_PRODUCT_TYPE) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { entry ->
                    val container = appContainer()
                    val productId = entry.arguments?.getLong(ARG_PRODUCT_ID)?.takeIf { it != NO_PRODUCT }
                    val copyFrom = entry.arguments?.getLong(ARG_COPY_FROM)?.takeIf { it != NO_PRODUCT }
                    val productType = entry.arguments?.getString(ARG_PRODUCT_TYPE)
                        ?.let { name -> ProductType.entries.firstOrNull { it.name == name } }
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
                composable(
                    FUELING_ROUTE,
                    arguments = listOf(
                        navArgument(ARG_SESSION_ID) { type = NavType.LongType },
                        navArgument(ARG_TEMPLATE) {
                            type = NavType.LongType
                            defaultValue = NO_TEMPLATE
                        }
                    )
                ) { entry ->
                    val container = appContainer()
                    val sessionId = entry.arguments?.getLong(ARG_SESSION_ID) ?: 0L
                    val templateId = entry.arguments?.getLong(ARG_TEMPLATE)?.takeIf { it != NO_TEMPLATE }
                    val viewModel: FuelingViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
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
                        }
                    )
                    FuelingRoute(
                        viewModel,
                        onExit = { navController.popBackStack() },
                        onSchedule = { navController.navigate(scheduleRoute(sessionId)) },
                        // Ticket 029, CA5 : premier produit créé depuis la composition ; on y revient ensuite.
                        onCreateProduct = { type, model ->
                            navController.navigate(productEditorRoute(copyFrom = model?.id ?: NO_PRODUCT, type = type))
                        },
                        // BUG-138 : croix « Fermer » ⇒ racine de l'onglet d'origine, pile du parcours vidée.
                        onClose = { navController.closeFlow(entry) }
                    )
                }
                composable(
                    SCHEDULE_ROUTE,
                    arguments = listOf(navArgument(ARG_SESSION_ID) { type = NavType.LongType })
                ) { entry ->
                    val container = appContainer()
                    val sessionId = entry.arguments?.getLong(ARG_SESSION_ID) ?: 0L
                    val viewModel: ScheduleViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                ScheduleViewModel(
                                    sessionId = sessionId,
                                    sessionRepository = container.data.sessionRepository,
                                    profileRepository = container.data.profileRepository,
                                    // Échéancier en cours conservé si le système tue le processus.
                                    savedState = createSavedStateHandle()
                                )
                            }
                        }
                    )
                    // Ticket 015 : « Démarrer la séance » lance les rappels puis ouvre la séance en cours.
                    val startSession = rememberStartSession(container, navController)
                    ScheduleRoute(
                        viewModel,
                        onExit = { navController.popBackStack() },
                        onStart = { startSession(sessionId) },
                        // BUG-138 : croix « Fermer » ⇒ racine de l'onglet d'origine, pile du parcours vidée.
                        onClose = { navController.closeFlow(entry) }
                    )
                }
                composable(SETTINGS_INTERVALS_ROUTE) {
                    val container = appContainer()
                    val viewModel: IntervalsSettingsViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                IntervalsSettingsViewModel(
                                    container.data.intervalsAccount,
                                    container.intervalsConnectionTester
                                )
                            }
                        }
                    )
                    IntervalsSettingsRoute(viewModel, onBack = { navController.popBackStack() })
                }
                composable(SETTINGS_DATA_ROUTE) {
                    // Ticket 017 : export / import (sélecteur système) et suppression totale.
                    val container = appContainer()
                    val resolver = LocalContext.current.applicationContext.contentResolver
                    val viewModel: DataSettingsViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                DataSettingsViewModel(container.dataManagement, ContentResolverFiles(resolver))
                            }
                        }
                    )
                    DataSettingsRoute(viewModel, onBack = { navController.popBackStack() })
                }
                composable(SETTINGS_ABOUT_ROUTE) {
                    AboutScreen(onBack = { navController.popBackStack() })
                }
                composable(SETTINGS_METHOD_ROUTE) {
                    // Ticket 019 : « Comment c'est calculé » (INF-2).
                    MethodScreen(onBack = { navController.popBackStack() })
                }
                composable(
                    INTERVALS_DETAIL_ROUTE,
                    arguments = listOf(
                        navArgument(ARG_EVENT_ID) { type = NavType.StringType },
                        navArgument(ARG_DATE) {
                            type = NavType.LongType
                            defaultValue = NO_DATE
                        }
                    )
                ) { entry ->
                    // Ticket 082 (CA8) : détail d'une séance Intervals.icu, lu dans le cache mémoire (mois chargé si
                    // besoin) ; rien n'est calculé ni enregistré à l'ouverture.
                    val container = appContainer()
                    val eventId = entry.arguments?.getString(ARG_EVENT_ID).orEmpty()
                    val date = entry.arguments?.getLong(ARG_DATE)?.takeIf { it != NO_DATE }?.let(LocalDate::ofEpochDay)
                    val viewModel: IntervalsDetailViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                IntervalsDetailViewModel(
                                    eventId,
                                    date,
                                    container.upcomingWorkouts,
                                    container.data.sessionRepository,
                                    container.data.profileRepository
                                )
                            }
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
                        onConnect = { navController.navigate(SETTINGS_INTERVALS_ROUTE) }
                    )
                }
                composable(
                    LIVE_ROUTE,
                    arguments = listOf(navArgument(ARG_SESSION_ID) { type = NavType.LongType })
                ) { entry ->
                    val container = appContainer()
                    val context = LocalContext.current
                    val sessionId = entry.arguments?.getLong(ARG_SESSION_ID) ?: 0L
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
                    val startFromReady = rememberStartSession(container, navController, openOnStarted = false)
                    LiveSessionRoute(
                        viewModel,
                        onBack = { navController.popBackStack() },
                        // Liste des prises : écran des horaires, en lecture seule hors séance prévue (ticket 014).
                        onOpenIntakes = { navController.navigate(scheduleRoute(sessionId)) },
                        onCheckReminders = { navController.navigate(SETTINGS_REMINDERS_ROUTE) },
                        // À l'arrêt : séance DONE, puis formulaire de ressenti ignorable (ticket 016).
                        onFinished = { id ->
                            navController.navigate(sessionDoneRoute(id)) {
                                popUpTo(TopLevelDestination.HOME.route)
                            }
                        },
                        // Ticket 040 : « Démarrer » du mode « prête » ; l'écran reste affiché et passe « en cours ».
                        onStart = { startFromReady(sessionId) },
                        // BUG-155 : séance annulée, redevenue prévue : retour à l'accueil, où elle réapparaît.
                        onCancelled = {
                            if (!navController.popBackStack(TopLevelDestination.HOME.route, inclusive = false)) {
                                navController.navigate(TopLevelDestination.HOME.route)
                            }
                        }
                    )
                }
                composable(
                    SESSION_DONE_ROUTE,
                    arguments = listOf(navArgument(ARG_SESSION_ID) { type = NavType.LongType })
                ) { entry ->
                    // Ticket 016 (HIS-2 CA1) : ressenti proposé à la fin de la séance ; « Plus tard » ne perd rien (la
                    // séance est déjà DONE, le ressenti reste à noter depuis l'historique).
                    val sessionId = entry.arguments?.getLong(ARG_SESSION_ID) ?: 0L
                    val viewModel = feedbackViewModel(sessionId)
                    FeedbackRoute(viewModel, afterSession = true, onExit = { navController.popBackStack() })
                }
                composable(SETTINGS_REMINDERS_ROUTE) {
                    val container = appContainer()
                    RemindersSettingsRoute(
                        scheduler = container.liveSession.scheduler,
                        scheduleTest = container.liveSession::scheduleTest,
                        onBack = { navController.popBackStack() },
                        onOpenWatchHelp = { navController.navigate(SETTINGS_WATCH_ROUTE) }
                    )
                }
                composable(SETTINGS_WATCH_ROUTE) {
                    val context = LocalContext.current
                    WatchHelpScreen(
                        onBack = { navController.popBackStack() },
                        onOpenNotificationSettings = { openAppNotificationSettings(context) }
                    )
                }
            }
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
                            productAddRequested = true
                        } else {
                            // Le retour ramène à l'onglet d'origine (la séance s'empile sur sa pile).
                            navController.navigate(NEW_SESSION_BASE)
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

/**
 * Écran racine (onglet) : fournit la marge de fin de liste sous la barre flottante (ADR 009 J4 : 96 dp + encart
 * système). L'encart système du bas est déjà retiré par la marge de `MainScaffold` : restent 96 dp depuis ce bord.
 */
@Composable
private fun RootScreen(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBottomBarClearance provides FuelDimens.listEndClearance, content = content)
}

/**
 * Fiche d'une séance (ticket 016) et son ressenti, sous-écrans de l'onglet dont la route commence par [base]
 * (« history/session » depuis l'historique, « home/record » depuis une vignette Intervals.icu terminée, ticket 045).
 */
private fun NavGraphBuilder.recordScreens(navController: NavHostController, base: String) {
    composable(
        "$base/{$ARG_SESSION_ID}",
        arguments = listOf(navArgument(ARG_SESSION_ID) { type = NavType.LongType })
    ) { entry ->
        val container = appContainer()
        val sessionId = entry.arguments?.getLong(ARG_SESSION_ID) ?: 0L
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
            onFeedback = { navController.navigate("$base/$sessionId/feedback") },
            // BUG-039 : fiche d'une séance démarrée entre-temps depuis l'accueil.
            onOpenLive = { navController.navigate(liveRoute(sessionId)) },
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
    composable(
        "$base/{$ARG_SESSION_ID}/feedback",
        arguments = listOf(navArgument(ARG_SESSION_ID) { type = NavType.LongType })
    ) { entry ->
        val sessionId = entry.arguments?.getLong(ARG_SESSION_ID) ?: 0L
        val viewModel = feedbackViewModel(sessionId)
        FeedbackRoute(viewModel, afterSession = false, onExit = { navController.popBackStack() })
    }
}

/** Onglet mémorisé de « Mes séances » (ticket 082), préférence locale. */
@Composable
private fun rememberHomeTabPreference(): HomeTabPreference {
    val context = LocalContext.current
    return remember(context) { HomeTabPreference(context) }
}

/** Accueil : séances à venir (ticket 022), pré-calcul (025) ; « Mes séances » (082). */
private fun homeViewModelFactory(container: AppContainer) = viewModelFactory {
    initializer {
        HomeViewModel(
            container.data.sessionRepository,
            container.data.planTemplateRepository,
            upcomingRepository = container.upcomingWorkouts,
            profileRepository = container.data.profileRepository,
            precalculator = container.sessionPrecalculator,
            clock = container.clock
        )
    }
}

/**
 * Appui sur une séance à venir : fiche de la séance terminée (045 CA3), séance déjà enregistrée ouverte (022 CA4),
 * sinon résultat calculé (CA3).
 */
private fun upcomingRoute(item: UpcomingItem): String = when (val target = item.target()) {
    is UpcomingTarget.Record -> homeRecordRoute(target.sessionId)
    is UpcomingTarget.Saved -> fuelingRoute(target.sessionId)
    is UpcomingTarget.Calculate -> intervalsSessionRoute(target.eventId)
}

/**
 * Détail d'une séance Intervals.icu (ticket 082), sous-écran de l'onglet Accueil : id de l'événement et, facultatif,
 * jour de la séance (epoch day) pour charger son mois s'il n'est pas déjà en mémoire.
 */
private const val ARG_EVENT_ID = "eventId"
private const val ARG_DATE = "date"
private const val NO_DATE = Long.MIN_VALUE
private const val INTERVALS_DETAIL_ROUTE = "home/intervals/{$ARG_EVENT_ID}?$ARG_DATE={$ARG_DATE}"

private fun intervalsDetailRoute(eventId: String, date: LocalDate?): String =
    "home/intervals/${android.net.Uri.encode(eventId)}?$ARG_DATE=${date?.toEpochDay() ?: NO_DATE}"

private const val SETTINGS_PROFILE_ROUTE = "settings/profile"
private const val SETTINGS_ABOUT_ROUTE = "settings/about"
private const val SETTINGS_METHOD_ROUTE = "settings/method"
private const val SETTINGS_INTERVALS_ROUTE = "settings/intervals"

/**
 * Nouvelle séance (route de l'accueil), ouverte aussi par le « + » de la barre depuis Historique et Réglages : elle
 * s'empile sur l'onglet d'origine, le retour y ramène (ticket 062). Arguments facultatifs (ticket 013) :
 * modèle de départ, avec son sport et sa durée pour pré-remplir la saisie.
 */
private const val NEW_SESSION_BASE = "home/new-session"
private const val ARG_TEMPLATE = "template"
private const val ARG_SPORT = "sport"
private const val ARG_DURATION = "duration"
private const val NO_TEMPLATE = -1L
private const val ARG_INTERVALS = "intervals"

/** Ticket 082 : « Planifier » d'un jour vide (jour en epoch day), jour pré-rempli, heure à saisir (BUG-159). */
private const val ARG_DAY = "day"
private const val NO_DAY = Long.MIN_VALUE
private const val NEW_SESSION_ROUTE =
    "$NEW_SESSION_BASE?$ARG_TEMPLATE={$ARG_TEMPLATE}&$ARG_SPORT={$ARG_SPORT}&$ARG_DURATION={$ARG_DURATION}" +
        "&$ARG_INTERVALS={$ARG_INTERVALS}&$ARG_DAY={$ARG_DAY}"

private fun newSessionRoute(templateId: Long, sport: Sport, durationMin: Int): String =
    "$NEW_SESSION_BASE?$ARG_TEMPLATE=$templateId&$ARG_SPORT=${sport.name}&$ARG_DURATION=$durationMin"

private fun newSessionOnRoute(date: LocalDate): String = "$NEW_SESSION_BASE?$ARG_DAY=${date.toEpochDay()}"

/** Séance Intervals.icu de l'accueil (ticket 022) : calcul direct ; seul l'id de l'événement passe dans la route. */
private fun intervalsSessionRoute(eventId: String): String =
    "$NEW_SESSION_BASE?$ARG_INTERVALS=${android.net.Uri.encode(eventId)}"

/**
 * Onglet touché dans la barre flottante, toujours depuis un écran racine (ticket 062 : pas de barre sur les
 * sous-écrans). L'écran racine quitté garde son état (restauré en y revenant), sauf l'accueil.
 *
 * BUG-055 : l'onglet Accueil ramène **toujours** à la racine de l'accueil, sa pile n'est jamais restaurée. Elle
 * n'est donc pas gardée quand on la quitte pour un autre onglet ; les autres onglets gardent la leur.
 */
private fun openTab(navController: NavHostController, destination: TopLevelDestination) {
    val route = navController.currentBackStackEntry?.destination?.route
    val home = TopLevelDestination.HOME.route
    val onHome = route == home
    if (destination == TopLevelDestination.HOME) {
        // L'accueil, destination de départ, est toujours en bas de la pile : on dépile jusqu'à lui.
        val popped = navController.popBackStack(home, inclusive = false, saveState = !onHome)
        if (!popped && !onHome) navController.navigate(home) { launchSingleTop = true }
        return
    }
    navigateToTab(navController, destination, saveState = !onHome)
}

/** Ferme l'écran [entry] s'il est encore celui du dessus ; sinon rien (BUG-055). */
internal fun NavController.popIfCurrent(entry: NavBackStackEntry): Boolean =
    currentBackStackEntry?.id == entry.id && popBackStack()

/**
 * BUG-138 : « Fermer » d'un écran du parcours d'une séance ([entry] : plan/ravito, horaires) ramène à l'écran racine
 * de l'onglet d'origine, en dépilant tout le parcours sans le garder. La pile a l'accueil (départ) en bas et au plus
 * un autre onglet au-dessus (`navigateToTab` dépile jusqu'au départ) : l'onglet d'origine est cet autre onglet s'il
 * est présent, sinon l'accueil. Rien si [entry] n'est plus l'écran du dessus (même garde que [popIfCurrent], BUG-055).
 */
internal fun NavController.closeFlow(
    entry: NavBackStackEntry,
    roots: List<String> = TopLevelDestination.entries.map { it.route }
): Boolean {
    if (currentBackStackEntry?.id != entry.id) return false
    val start = graph.findStartDestination().route
    val present = roots.filter { route -> runCatching { getBackStackEntry(route) }.isSuccess }
    val root = present.firstOrNull { it != start } ?: present.firstOrNull() ?: return false
    return popBackStack(root, inclusive = false)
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

/** Composer le ravito d'une séance enregistrée (ticket 013), sous-écran de l'onglet Accueil ; modèle facultatif. */
private const val ARG_SESSION_ID = "sessionId"

/**
 * Séance en cours (ticket 015) : plein écran, hors onglets (pas de barre du bas). Retour = accueil, la séance
 * continue.
 */
private const val LIVE_ROUTE = "live/{$ARG_SESSION_ID}"

private fun liveRoute(sessionId: Long): String = "live/$sessionId"

/** Fin de séance (ticket 015) : formulaire de ressenti du ticket 016, sous-écran de l'accueil. */
private const val SESSION_DONE_ROUTE = "home/session/{$ARG_SESSION_ID}/done"

private fun sessionDoneRoute(sessionId: Long): String = "home/session/$sessionId/done"

/** Fiche d'une séance de l'historique (ticket 016), sous-écran de l'onglet Historique ; ressenti en « …/feedback ». */
private const val RECORD_BASE = "history/session"

private fun recordRoute(sessionId: Long): String = "$RECORD_BASE/$sessionId"

/** Même fiche ouverte depuis une vignette Intervals.icu terminée (ticket 045), sous-écran de l'onglet Accueil. */
private const val HOME_RECORD_BASE = "home/record"

private fun homeRecordRoute(sessionId: Long): String = "$HOME_RECORD_BASE/$sessionId"

private const val SETTINGS_REMINDERS_ROUTE = "settings/reminders"
private const val SETTINGS_WATCH_ROUTE = "settings/watch"
private const val SETTINGS_DATA_ROUTE = "settings/data"
private const val FUELING_ROUTE = "home/fueling/{$ARG_SESSION_ID}?$ARG_TEMPLATE={$ARG_TEMPLATE}"

private fun fuelingRoute(sessionId: Long, templateId: Long? = null): String =
    "home/fueling/$sessionId?$ARG_TEMPLATE=${templateId ?: NO_TEMPLATE}"

/** Modifier une séance enregistrée (ticket 023), sous-écran de l'onglet Accueil. */
private const val EDIT_SESSION_ROUTE = "home/session/{$ARG_SESSION_ID}/edit"

private fun editSessionRoute(sessionId: Long): String = "home/session/$sessionId/edit"

/** Horaires des prises d'une séance enregistrée (ticket 014), sous-écran de l'onglet Accueil. */
private const val SCHEDULE_ROUTE = "home/schedule/{$ARG_SESSION_ID}"

private fun scheduleRoute(sessionId: Long): String = "home/schedule/$sessionId"

/** Éditeur de produit, sous-écran de l'onglet Produits : création, modification (`id`) ou copie (`from`). */
private const val ARG_PRODUCT_ID = "id"
private const val ARG_COPY_FROM = "from"
private const val NO_PRODUCT = -1L
private const val ARG_PRODUCT_TYPE = "type"
private const val PRODUCT_EDITOR_ROUTE =
    "products/edit?$ARG_PRODUCT_ID={$ARG_PRODUCT_ID}&$ARG_COPY_FROM={$ARG_COPY_FROM}" +
        "&$ARG_PRODUCT_TYPE={$ARG_PRODUCT_TYPE}"

private fun productEditorRoute(id: Long = NO_PRODUCT, copyFrom: Long = NO_PRODUCT, type: ProductType? = null): String =
    "products/edit?$ARG_PRODUCT_ID=$id&$ARG_COPY_FROM=$copyFrom" + (type?.let { "&$ARG_PRODUCT_TYPE=" + it.name } ?: "")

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
                    savedState = createSavedStateHandle()
                )
            }
        }
    )
}

/**
 * « Démarrer la séance » (ticket 015) : demande d'abord l'autorisation des notifications si besoin (Android 13+,
 * note du ticket 009 : demandée au moment où les rappels servent), puis lance les rappels et ouvre la séance en
 * cours. Une autre séance déjà en cours est ouverte à la place. Ticket 040 : sert aussi à « Démarrer » de l'écran
 * Séance en cours en mode « prête » ; [openOnStarted] faux : l'écran, déjà affiché, passe en mode « en cours » sans
 * changer de page.
 *
 * Ticket 044 (ADR 007) : un démarrage en échec affiche « live_start_failed », sans navigation ni plantage ; la
 * séance reste « prévue ». Une erreur de la navigation finale (écran détruit entre-temps) est signalée par le
 * gestionnaire commun de `appScope`. [startSession] est remplaçable dans les tests.
 */
@Composable
internal fun rememberStartSession(
    container: AppContainer,
    navController: NavHostController,
    openOnStarted: Boolean = true,
    startSession: suspend (Long) -> StartResult = { container.liveSession.start(it) }
): (Long) -> Unit {
    val context = LocalContext.current
    val otherMessage = stringResource(R.string.live_start_other)
    val failedMessage = stringResource(R.string.live_start_failed)
    var pendingStart by rememberSaveable { mutableStateOf<Long?>(null) }
    val start: (Long) -> Unit = { sessionId ->
        // I2 : démarrage dans la portée de l'appli, pour qu'il aille à son terme même si l'écran est quitté ou
        // recréé pendant l'écriture ; seule la navigation revient sur le thread principal.
        container.appScope.launch(CoroutineName(START_SESSION)) {
            val result = startOrNull(sessionId, startSession)
            withContext(Dispatchers.Main) {
                when (result) {
                    null -> Toast.makeText(context.applicationContext, failedMessage, Toast.LENGTH_LONG).show()

                    StartResult.Started -> if (openOnStarted) {
                        navController.navigate(liveRoute(sessionId)) { popUpTo(TopLevelDestination.HOME.route) }
                    }

                    is StartResult.OtherActive -> {
                        Toast.makeText(context.applicationContext, otherMessage, Toast.LENGTH_LONG).show()
                        navController.navigate(liveRoute(result.sessionId)) { popUpTo(TopLevelDestination.HOME.route) }
                    }

                    StartResult.NotStartable ->
                        Toast.makeText(context.applicationContext, failedMessage, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    // Refus de l'autorisation : la séance démarre quand même (l'écran signale « Rappels peut-être en retard »).
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingStart?.let(start)
        pendingStart = null
    }
    return { sessionId ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !ReminderNotifications.canPost(context)) {
            pendingStart = sessionId
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            start(sessionId)
        }
    }
}

/** Nom du traitement de fond du démarrage d'une séance (ADR 007), visible dans `adb logcat -s FuelBackground`. */
internal const val START_SESSION = "start-session"

/**
 * Démarrage protégé (ADR 007, `try/catch` ciblé) : `null` si [startSession] lève une exception, journalisée sans
 * donnée personnelle. L'annulation est relancée, jamais avalée ; une `Error` remonte au gestionnaire commun.
 */
internal suspend fun startOrNull(sessionId: Long, startSession: suspend (Long) -> StartResult): StartResult? = try {
    startSession(sessionId)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    BackgroundErrors.log(START_SESSION, e)
    null
}
