package app.fuel.feature.session

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.backup.BackupCheck
import app.fuel.data.backup.ImportResult
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.engine.session.IntakesDuringEffort
import app.fuel.feature.home.HomeTestTags
import app.fuel.feature.onboarding.AppViewModel
import app.fuel.feature.onboarding.HealthDisclaimer
import app.fuel.feature.onboarding.OnboardingRoute
import app.fuel.feature.onboarding.OnboardingViewModel
import app.fuel.navigation.FuelRoot
import app.fuel.navigation.MainScaffold
import app.fuel.testing.LiveFixtures
import app.fuel.testing.RealAppRule
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.useClock
import app.fuel.testing.waitFor
import app.fuel.testing.waitForText
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * Ticket 084-j (CA4) : parcours de la natation visible dans l'appli réelle (`RealAppRule`) — onboarding avec la
 * natation, piscine 60 min (rien pendant, « Voir les conseils »), eau libre 3 h avec ravitaillement (démarrage sans
 * alarme ni notification, carte accompagnateur depuis la séance en cours), export puis import.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class SwimmingVisibleJourneyTest {
    @get:Rule(order = 0)
    val realApp = RealAppRule(UnconfinedTestDispatcher())

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication
    private val sessions get() = app.container.data.sessionRepository
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val alarms
        get() = shadowOf(app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).scheduledAlarms
    private val notifications
        get() = shadowOf(app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).allNotifications

    private fun swim(minutes: Double, venue: WaterVenue, feedSupport: Boolean): SessionCalculation = (
        SessionCalculator().calculate(
            SessionRequest(
                sport = waterSport,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = minutes,
                level = IntensityLevel.TEMPO,
                bodyMassKg = 70.0,
                waterVenue = venue,
                feedSupport = feedSupport
            )
        ) as SessionOutcome.Success
        ).calculation

    @Test
    fun `onboarding with swimming as main sport ends on the tabs`() {
        val repository = inMemoryProfileRepository()
        val appViewModel = realApp.track(AppViewModel(repository))
        val onboarding = realApp.track(OnboardingViewModel(repository))
        composeRule.setContent {
            FuelTheme {
                val gate by appViewModel.gate.collectAsStateWithLifecycle()
                FuelRoot(gate = gate, onboarding = { OnboardingRoute(onboarding) })
            }
        }

        composeRule.onNodeWithText(text(R.string.disclaimer_checkbox)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.disclaimer_accept)).performClick()
        composeRule.onNodeWithText(text(R.string.sport_swimming)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.sport_swimming)).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.onboarding_next)).performClick()
        composeRule.onNodeWithText(text(R.string.onboarding_finish)).performClick()

        composeRule.onNodeWithTag(HomeTestTags.HEADLINE).assertExists()
        runTest {
            val saved = repository.current()
            assertEquals(waterSport, saved.mainSport)
            assertEquals(HealthDisclaimer.CURRENT_VERSION, saved.disclaimerAcceptedVersion)
        }
    }

    @Test
    fun `pool 60 min - nothing during, sport and venue on home, advice opens the result`() {
        val calculation = swim(60.0, WaterVenue.POOL, feedSupport = false)
        assertTrue(calculation.intakesDuring is IntakesDuringEffort.None)
        val now = app.container.useClock().millis()
        runBlocking {
            sessions.create(
                calculation.toSessionEntity(now + 3 * 3_600_000L, WeatherSource.NONE).copy(originName = "Piscine")
            )
        }
        composeRule.setContent { FuelTheme { MainScaffold() } }

        composeRule.waitForText(text(R.string.home_hero_see_advice))
        composeRule.onAllNodes(hasText("Natation · Piscine", substring = true)).onFirst().assertExists()
        composeRule.onNodeWithText(text(R.string.home_hero_see_advice)).performScrollTo().performClick()
        // Résultat de la séance : bloc « Rien à prendre » et conseils, sans plan à composer.
        composeRule.waitFor {
            composeRule.onAllNodes(hasText(text(R.string.home_hero_see_advice))).fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitForText(text(R.string.result_nothing_during))
        assertEquals(1, runBlocking { sessions.sessions().first() }.size)
    }

    @Test
    fun `open water 3 h with feed support - start without alarm or notification, companion card from live`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val calculation = swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true)
        assertEquals(IntakesDuringEffort.Allowed, calculation.intakesDuring)
        val id = runBlocking {
            val gel = app.container.data.productRepository.products.first().first { it.builtInKey == "generic_gel_25g" }
            val now = app.container.useClock().millis()
            sessions.create(
                calculation.toSessionEntity(now + 60_000, WeatherSource.NONE).copy(originName = "Lac"),
                items = listOf(PlannedItem(gel, 4.0)),
                intakes = (0 until 4).map { i ->
                    PlannedIntake(0, LiveFixtures.intake(0, 60 + 30 * i, sessionId = 0))
                }
            )
        }
        composeRule.setContent { FuelTheme { MainScaffold() } }

        val play = hasContentDescription(text(R.string.home_start_for, ""), substring = true)
        composeRule.waitFor { composeRule.onAllNodes(play).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onAllNodes(play).onFirst().performClick()
        composeRule.waitForText(text(R.string.live_status_ready))
        composeRule.onNode(hasText(text(R.string.live_start))).performScrollTo().performClick()
        composeRule.waitFor { runBlocking { sessions.get(id)!!.status } == SessionStatus.RUNNING }
        // Séance en cours sans rappel affichée (menu « Carte accompagnateur »), démarrage terminé.
        composeRule.waitFor {
            composeRule.onAllNodes(hasContentDescription(text(R.string.live_menu))).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        // Sport sans rappel : aucune alarme, aucune notification, aucun service « Séance en cours ».
        assertNull("service lancé", shadowOf(app).peekNextStartedService())
        assertTrue("alarmes : $alarms", alarms.isEmpty())
        assertTrue("notifications : $notifications", notifications.isEmpty())

        composeRule.onNodeWithContentDescription(text(R.string.live_menu)).performClick()
        composeRule.onNodeWithText(text(R.string.schedule_companion_card)).performClick()
        composeRule.waitForText(text(R.string.companion_title))
    }

    @Test
    fun `export then import keeps the swimming sessions and their venue`() {
        val now = app.container.useClock().millis()
        runBlocking {
            sessions.create(swim(60.0, WaterVenue.POOL, false).toSessionEntity(now - 86_400_000L, WeatherSource.NONE))
            sessions.create(
                swim(180.0, WaterVenue.OPEN_WATER, true).toSessionEntity(now + 86_400_000L, WeatherSource.NONE)
            )
        }
        val management = app.container.dataManagement
        val exported = runBlocking { management.export() }
        val check = management.check(exported) as BackupCheck.Valid
        val result = runBlocking { management.import(check.backup) }
        assertTrue("$result", result is ImportResult.Imported)

        val rows = runBlocking { sessions.sessions().first() }
        assertEquals(setOf(WaterVenue.POOL, WaterVenue.OPEN_WATER), rows.map { it.waterVenue }.toSet())
        assertTrue(rows.all { it.sport == waterSport })
        assertEquals(listOf(true), rows.filter { it.waterVenue == WaterVenue.OPEN_WATER }.map { it.feedSupport })
    }
}
