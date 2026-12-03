package app.fuel.ui.navigation

import android.Manifest
import android.os.Bundle
import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.DialogNavigator
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlannedItem
import app.fuel.engine.Sport
import app.fuel.feature.onboarding.AppViewModel
import app.fuel.testing.LiveFixtures
import app.fuel.testing.awaitOnMainLooper
import app.fuel.testing.useClock
import app.fuel.testing.waitFor
import app.fuel.testing.waitForText
import app.fuel.ui.FuelApp
import app.fuel.ui.MainScaffold
import app.fuel.ui.appViewModelFactory
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * QA du ticket 092 (docs/tests.md §92) : ce que les tests du développeur ne couvrent pas.
 * - Mort du processus : la pile en routes typées passe par un `Parcel` (comme l'état sauvegardé par le système) et se
 *   restaure avec ses arguments (facultatifs nuls, énumérations, id avec caractères spéciaux) et l'état des
 *   `SavedStateHandle` des écrans.
 * - CA3 sur la **vraie** coque (`MainScaffold`, démarrage réel) : activité recréée pendant le démarrage ⇒ la nouvelle
 *   coque ouvre la séance en cours ; même `StartSessionViewModel` avant et après la recréation.
 * - CA4 : `MainActivity` (`by viewModels`) et `FuelApp` (valeur par défaut) obtiennent la même instance d'`AppViewModel`.
 * Les tests `@Ignore` documentent des bugs ouverts : retirer l'annotation une fois corrigé.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class Navigation092QaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    /** Toutes les routes à arguments, écrans vides. */
    private fun NavGraphBuilder.allRoutes() {
        composable<Routes.Home> {}
        composable<Routes.NewSession> {}
        composable<Routes.EditSession> {}
        composable<Routes.Fueling> {}
        composable<Routes.Schedule> {}
        composable<Routes.IntervalsDetail> {}
        composable<Routes.Live> {}
        composable<Routes.SessionDone> {}
        composable<Routes.Record> {}
        composable<Routes.RecordFeedback> {}
        composable<Routes.HomeRecord> {}
        composable<Routes.HomeRecordFeedback> {}
        composable<Routes.ProductEditor> {}
        composable<Routes.SettingsWatch> {}
    }

    private fun parcelRoundTrip(bundle: Bundle): Bundle {
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(bundle)
            val bytes = parcel.marshall()
            val restored = Parcel.obtain()
            try {
                restored.unmarshall(bytes, 0, bytes.size)
                restored.setDataPosition(0)
                return restored.readBundle(javaClass.classLoader)!!
            } finally {
                restored.recycle()
            }
        } finally {
            parcel.recycle()
        }
    }

    @Test
    fun `process death - typed back stack restored from a parcel, arguments and screen state kept`() {
        val special = "evt/12 34?&é#%+"
        val stack = listOf(
            Routes.IntervalsDetail(special, 20_400L),
            Routes.NewSession(templateId = 3L, sport = Sport.entries.last(), durationMin = 95),
            Routes.NewSession(intervalsEventId = special),
            Routes.EditSession(6L),
            Routes.Fueling(5L),
            Routes.Fueling(5L, 8L),
            Routes.Schedule(5L),
            Routes.ProductEditor(copyFromId = 2L, type = ProductType.entries.last()),
            Routes.ProductEditor(),
            Routes.SessionDone(7L),
            Routes.Record(10L),
            Routes.RecordFeedback(10L),
            Routes.HomeRecord(11L),
            Routes.HomeRecordFeedback(11L),
            Routes.Live(12L),
            Routes.SettingsWatch
        )
        var phase by mutableStateOf(1)
        lateinit var before: NavHostController
        lateinit var after: NavHostController
        var saved: Bundle? = null
        composeRule.setContent {
            if (phase == 1) {
                before = rememberNavController()
                NavHost(before, startDestination = Routes.Home) { allRoutes() }
            } else {
                val context = LocalContext.current
                after = remember {
                    NavHostController(context).apply {
                        navigatorProvider.addNavigator(ComposeNavigator())
                        navigatorProvider.addNavigator(DialogNavigator())
                        restoreState(saved)
                    }
                }
                NavHost(after, startDestination = Routes.Home) { allRoutes() }
            }
        }
        composeRule.runOnIdle {
            stack.forEach { before.navigate(it) }
            // État d'écran (comme les clés KEY_* des ViewModels) posé sur deux entrées.
            before.currentBackStackEntry!!.savedStateHandle["qa_probe"] = "haut"
            before.getBackStackEntry<Routes.Schedule>().savedStateHandle["schedule_dirty"] = true
        }
        composeRule.runOnIdle { saved = parcelRoundTrip(before.saveState()!!) }

        composeRule.runOnIdle { phase = 2 }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            val entries = after.currentBackStack.value.drop(1)
            assertEquals(stack.size + 1, entries.size)
            assertEquals(true, entries[0].destination.hasRoute<Routes.Home>())
            val read = entries.drop(1).zip(stack).map { (entry, expected) ->
                when (expected) {
                    is Routes.IntervalsDetail -> entry.toRoute<Routes.IntervalsDetail>()
                    is Routes.NewSession -> entry.toRoute<Routes.NewSession>()
                    is Routes.EditSession -> entry.toRoute<Routes.EditSession>()
                    is Routes.Fueling -> entry.toRoute<Routes.Fueling>()
                    is Routes.Schedule -> entry.toRoute<Routes.Schedule>()
                    is Routes.ProductEditor -> entry.toRoute<Routes.ProductEditor>()
                    is Routes.SessionDone -> entry.toRoute<Routes.SessionDone>()
                    is Routes.Record -> entry.toRoute<Routes.Record>()
                    is Routes.RecordFeedback -> entry.toRoute<Routes.RecordFeedback>()
                    is Routes.HomeRecord -> entry.toRoute<Routes.HomeRecord>()
                    is Routes.HomeRecordFeedback -> entry.toRoute<Routes.HomeRecordFeedback>()
                    is Routes.Live -> entry.toRoute<Routes.Live>()
                    is Routes.SettingsWatch -> expected.takeIf { entry.destination.hasRoute<Routes.SettingsWatch>() }
                    else -> null
                }
            }
            assertEquals(stack, read)
            assertEquals("haut", after.currentBackStackEntry!!.savedStateHandle.get<String>("qa_probe"))
            assertEquals(
                true,
                after.getBackStackEntry<Routes.Schedule>().savedStateHandle.get<Boolean>("schedule_dirty")
            )
            // Retour système depuis la pile restaurée : l'écran d'avant, avec ses arguments.
            after.popBackStack()
            assertEquals(Routes.Live(12L), after.currentBackStackEntry!!.toRoute<Routes.Live>())
        }
    }

    @Test
    @Ignore("BUG-184 : la coque lit l'événement avant que le NavHost ait son graphe ; retirer une fois corrigé")
    fun `real shell - activity recreated while the session starts, the new shell opens the live session`() {
        val id = runBlocking {
            val gel = app.container.data.productRepository.products.first().first { it.builtInKey == "generic_gel_25g" }
            val now = app.container.useClock().millis()
            app.container.data.sessionRepository.create(
                LiveFixtures.plannedEntity().copy(plannedStartAt = now + 60_000),
                items = listOf(PlannedItem(gel, 4.0)),
                intakes = LiveFixtures.plannedIntakes(4)
            )
        }
        composeRule.setContent { FuelTheme { MainScaffold() } }
        composeRule.waitForIdle()
        val provider = { ViewModelProvider(composeRule.activity, startSessionViewModelFactory(app.container)) }
        val starter = provider()[StartSessionViewModel::class.java]

        // Démarrage lancé (comme « Démarrer la séance » des horaires), puis rotation avant son issue.
        composeRule.runOnUiThread { starter.start(id, openOnStarted = true) }
        composeRule.activityRule.scenario.recreate()
        composeRule.runOnUiThread { composeRule.activity.setContent { FuelTheme { MainScaffold() } } }

        composeRule.waitFor {
            runBlocking { app.container.data.sessionRepository.get(id)!!.status } == SessionStatus.RUNNING
        }
        composeRule.waitForText(app.getString(R.string.live_status_running))
        assertSame(starter, provider()[StartSessionViewModel::class.java])
    }

    @Test
    fun `real shell - a start that fails shows the message once, no navigation`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        composeRule.waitForIdle()
        val starter = ViewModelProvider(composeRule.activity, startSessionViewModelFactory(app.container))[
            StartSessionViewModel::class.java
        ]
        composeRule.runOnUiThread { starter.start(424_242L, openOnStarted = true) }
        composeRule.awaitOnMainLooper {
            org.robolectric.shadows.ShadowToast.showedToast(app.getString(R.string.live_start_failed))
        }
        composeRule.activityRule.scenario.recreate()
        composeRule.runOnUiThread { composeRule.activity.setContent { FuelTheme { MainScaffold() } } }
        composeRule.waitForIdle()
        assertEquals(1, org.robolectric.shadows.ShadowToast.shownToastCount())
    }

    @Test
    fun `CA4 - MainActivity and FuelApp get the same AppViewModel instance`() {
        val fromActivity: AppViewModel by composeRule.activity.viewModels { appViewModelFactory(app.container) }
        // Comme MainActivity : créé d'abord par l'activité (écran de démarrage), avant setContent.
        fromActivity.gate
        var fromFuelApp: AppViewModel? = null
        composeRule.setContent {
            fromFuelApp = viewModel(factory = appViewModelFactory(app.container))
            FuelApp()
        }
        composeRule.waitForIdle()
        assertSame(fromActivity, fromFuelApp)
    }
}
