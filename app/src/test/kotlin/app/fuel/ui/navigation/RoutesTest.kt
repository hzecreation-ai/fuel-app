package app.fuel.ui.navigation

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.fuel.data.model.ProductType
import app.fuel.engine.Sport
import app.fuel.reminders.StartResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 092, CA2 : routes typées. Les arguments font l'aller-retour sans perte (facultatifs absents, énumérations,
 * id d'événement Intervals.icu avec caractères spéciaux), et les chemins gardent ceux des anciennes routes en chaînes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoutesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var nav: NavHostController

    private fun showGraph() {
        composeRule.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = Routes.Home) {
                composable<Routes.Home> {}
                composable<Routes.NewSession> {}
                composable<Routes.Fueling> {}
                composable<Routes.IntervalsDetail> {}
                composable<Routes.ProductEditor> {}
                composable<Routes.Record> {}
                composable<Routes.RecordFeedback> {}
                composable<Routes.HomeRecord> {}
                composable<Routes.HomeRecordFeedback> {}
                composable<Routes.Live> {}
                composable<Routes.SettingsIntervals> {}
            }
        }
        composeRule.waitForIdle()
    }

    private inline fun <reified T : Any> roundTrip(route: T): T {
        lateinit var read: T
        composeRule.runOnIdle {
            nav.navigate(route)
            read = nav.currentBackStackEntry!!.toRoute<T>()
        }
        return read
    }

    private fun currentPattern(): String? {
        var pattern: String? = null
        composeRule.runOnIdle { pattern = nav.currentDestination?.route }
        return pattern
    }

    @Test
    fun `new session - every optional argument round-trips, absent ones stay null`() {
        showGraph()
        val full = Routes.NewSession(
            templateId = 3L,
            sport = Sport.entries.last(),
            durationMin = 95,
            intervalsEventId = "evt/12 34?&é",
            epochDay = 20_400L
        )

        assertEquals(full, roundTrip(full))
        assertEquals(Routes.NewSession(), roundTrip(Routes.NewSession()))
        assertNull(roundTrip(Routes.NewSession(epochDay = 1L)).templateId)
        // Même chemin et mêmes noms d'arguments que la route en chaîne d'avant le ticket.
        assertEquals(
            "home/new-session?template={template}&sport={sport}&duration={duration}&intervals={intervals}&day={day}",
            currentPattern()
        )
    }

    @Test
    fun `fueling, intervals detail and product editor - arguments round-trip`() {
        showGraph()

        assertEquals(Routes.Fueling(5L, 8L), roundTrip(Routes.Fueling(5L, 8L)))
        assertEquals(Routes.Fueling(5L), roundTrip(Routes.Fueling(5L)))
        assertEquals("home/fueling/{sessionId}?template={template}", currentPattern())
        assertEquals(Routes.IntervalsDetail("i 42/7"), roundTrip(Routes.IntervalsDetail("i 42/7")))
        assertEquals(Routes.IntervalsDetail("e1", 20_000L), roundTrip(Routes.IntervalsDetail("e1", 20_000L)))
        assertEquals("home/intervals/{eventId}?date={date}", currentPattern())
        ProductType.entries.forEach { type ->
            assertEquals(
                Routes.ProductEditor(copyFromId = 2L, type = type),
                roundTrip(Routes.ProductEditor(copyFromId = 2L, type = type))
            )
        }
        assertEquals(Routes.ProductEditor(productId = 4L), roundTrip(Routes.ProductEditor(productId = 4L)))
        assertEquals("products/edit?id={id}&from={from}&type={type}", currentPattern())
    }

    @Test
    fun `record and feedback - history and home paths stay distinct`() {
        showGraph()

        assertEquals(Routes.Record(1L), roundTrip(Routes.Record(1L)))
        assertEquals("history/session/{sessionId}", currentPattern())
        assertEquals(Routes.RecordFeedback(1L), roundTrip(Routes.RecordFeedback(1L)))
        assertEquals(Routes.HomeRecord(2L), roundTrip(Routes.HomeRecord(2L)))
        assertEquals("home/record/{sessionId}", currentPattern())
        assertEquals(Routes.HomeRecordFeedback(2L), roundTrip(Routes.HomeRecordFeedback(2L)))
        assertEquals(Routes.Live(3L), roundTrip(Routes.Live(3L)))
        assertEquals("live/{sessionId}", currentPattern())
        roundTrip(Routes.SettingsIntervals)
        assertEquals("settings/intervals", currentPattern())
    }

    @Test
    fun `start outcome - opens only when asked, other session opens with a message, failures do not navigate`() {
        assertEquals(StartSessionEvent.OpenLive(1L, otherActive = false), outcome(StartResult.Started, 1L, true))
        assertNull(outcome(StartResult.Started, 1L, openOnStarted = false))
        assertEquals(
            StartSessionEvent.OpenLive(9L, otherActive = true),
            outcome(StartResult.OtherActive(9L), 1L, openOnStarted = false)
        )
        assertEquals(StartSessionEvent.Failed, outcome(StartResult.NotStartable, 1L, true))
        assertEquals(StartSessionEvent.Failed, outcome(null, 1L, true))
    }
}
