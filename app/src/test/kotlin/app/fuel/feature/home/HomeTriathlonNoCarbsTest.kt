package app.fuel.feature.home

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.domain.toSessionEntity
import app.fuel.testing.TriathlonLiveFixtures
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 085-e (décision du porteur du 11/12/2026) : un triathlon sans glucides à prendre, sans ravito ni horaires, se
 * démarre depuis l'accueil (« Démarrer » + « Voir les conseils ») ; on suit quand même ses segments.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class HomeTriathlonNoCarbsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val zone = ZoneId.of("Europe/Paris")
    private val clock = Clock.fixed(Instant.parse("2026-12-01T10:18:00Z"), zone)
    private val tomorrow = Instant.parse("2026-12-02T07:30:00Z").toEpochMilli()

    @Test
    fun `a triathlon without carbs offers Demarrer and its advice, no ravito nor schedule`() {
        val session = TriathlonLiveFixtures.calculation().toSessionEntity(tomorrow, WeatherSource.NONE)
            .copy(id = 7, status = SessionStatus.PLANNED, targetCarbsTotalG = 0.0)
        val planned = PlannedSession(session, hasPlan = false)
        val started = mutableListOf<Long>()
        val advised = mutableListOf<Long>()
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = listOf(planned),
                    upcoming = UpcomingUi(),
                    actions = HomeActions(onOpen = {}),
                    onShowAdvice = { advised += it },
                    today = LocalDateTime.ofInstant(clock.instant(), zone).toLocalDate(),
                    onCompose = {},
                    onSchedule = {},
                    onEditSession = {},
                    onDeleteSession = {},
                    onStartSession = { started += it },
                    clock = clock,
                    onNewSession = {}
                )
            }
        }
        composeRule.onNodeWithText("Démarrer").performClick()
        composeRule.onNodeWithText("Voir les conseils").performClick()
        composeRule.onNodeWithText("Composer le ravito").assertDoesNotExist()
        assertEquals(listOf(7L), started)
        assertEquals(listOf(7L), advised)
    }
}
