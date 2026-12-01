package app.fuel.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.engine.IntensityLevel
import app.fuel.feature.home.HomeScreen
import app.fuel.feature.home.LONG_HOME_PLANNED
import app.fuel.feature.home.UpcomingItem
import app.fuel.feature.home.UpcomingUi
import app.fuel.feature.home.UpcomingWeekScreen
import app.fuel.feature.session.DeleteSessionDialog
import app.fuel.feature.session.SessionEditDialogs
import app.fuel.feature.session.SessionEditUi
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.intervals.WorkoutSegment
import app.fuel.testing.AccessibilityAudit
import app.fuel.ui.theme.FuelTheme
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * QA du ticket 020 (ENF-10 / ENF-11, niveau minimal) : écrans que `AccessibilityAuditTest` ne parcourt pas, audités en
 * thème clair puis sombre : menu « Ajouter » de l'accueil, planning de la semaine (Intervals.icu) et dialogues de
 * confirmation (modification et suppression d'une séance).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class AccessibilityAuditExtraScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var density: Density
    private var dark by mutableStateOf(false)

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent {
            density = LocalDensity.current
            FuelTheme(darkTheme = dark) { content() }
        }
    }

    /** Audite l'écran affiché dans les deux thèmes ; [expected] : texte présent, preuve que l'audit voit l'écran. */
    private fun auditBothThemes(screen: String, expected: String) {
        val report = mutableListOf<String>()
        for (theme in listOf(false, true)) {
            dark = theme
            composeRule.waitForIdle()
            val visible = composeRule.onAllNodesWithText(expected).fetchSemanticsNodes().size
            assertEquals("« $expected » introuvable sur $screen", true, visible > 0)
            AccessibilityAudit.violations(composeRule, density).distinct()
                .forEach { report += "[$screen, ${if (theme) "sombre" else "clair"}] $it" }
        }
        assertEquals(emptyList<String>(), report)
    }

    @Test
    fun `add menu of the home screen passes the audit`() {
        show { HomeScreen(onNewSession = {}, planned = LONG_HOME_PLANNED) }
        composeRule.onNodeWithContentDescription(text(R.string.home_add)).performClick()
        auditBothThemes("Menu « Ajouter »", text(R.string.home_add_session))
    }

    @Test
    fun `week planning passes the audit`() {
        val today = LocalDate.parse("2026-11-28")
        show { UpcomingWeekScreen(WEEK, today, onOpen = {}, onBack = {}) }
        auditBothThemes("Planning de la semaine", text(R.string.upcoming_week_title))
    }

    @Test
    fun `session delete confirmation dialog passes the audit`() {
        show { DeleteSessionDialog(onConfirm = {}, onDismiss = {}) }
        auditBothThemes("Suppression d'une séance", text(R.string.session_delete_confirm))
    }

    @Test
    fun `schedule reset confirmation dialog passes the audit`() {
        show {
            SessionEditDialogs(
                SessionEditUi(sessionId = 1L, confirmScheduleReset = true),
                onConfirmReset = {},
                onDismissReset = {},
                onConfirmDelete = {},
                onDismissDelete = {}
            )
        }
        auditBothThemes("Effacement des horaires", text(R.string.session_schedule_reset_confirm))
    }

    private companion object {
        fun workout(id: String, name: String, start: String, intensityFactor: Double?, segments: List<WorkoutSegment>) =
            PlannedWorkout(
                id = id, name = name, category = "WORKOUT", typeLabel = "Ride", sport = Sport.CYCLING,
                start = LocalDateTime.parse(start), durationMinutes = 90, intensityFactor = intensityFactor,
                level = IntensityLevel.TEMPO, ftpWatts = 250, plannedWorkJoules = null, distanceKm = null,
                trainingLoad = null, carbsPerHour = 70, missing = emptySet(), segments = segments
            )

        val WEEK = UpcomingUi(
            available = true,
            connected = true,
            loaded = true,
            items = listOf(
                UpcomingItem(
                    workout("1", "Sortie Z2", "2026-11-29T09:30:00", 0.7, emptyList()),
                    savedSessionId = null,
                    needsInput = false
                ),
                UpcomingItem(
                    workout("2", "Seuil", "2026-12-01T18:00:00", null, emptyList()),
                    savedSessionId = 42L,
                    needsInput = true
                )
            ),
            lastUpdateMillis = 0L
        )
    }
}
