package app.fuel.feature.history

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.domain.ReplanDay
import app.fuel.domain.ReplanForm
import app.fuel.domain.ReplanIssue
import app.fuel.domain.ReplanWeather
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 053 : bouton « Replanifier » de la fiche (CA1) et choix du nouveau départ dans la fiche (CA2). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h1400dp")
class ReplanScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 1)

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun record(
        status: SessionStatus = SessionStatus.PLANNED,
        weather: WeatherSource = WeatherSource.NONE,
        origin: SessionOrigin = SessionOrigin.MANUAL
    ): SessionRecord {
        val session = LiveFixtures.session(status = status, startedAt = null, durationMin = 120).copy(
            plannedStartAt = 1_000L,
            weatherSource = weather,
            origin = origin,
            originName = "Sortie Z2".takeIf { origin == SessionOrigin.INTERVALS }
        )
        return HistoryModel.recordOf(SessionDetails(session, emptyList(), emptyList(), null), null)
    }

    @Test
    fun `replan is offered next to record as done on a not started session only (CA1)`() {
        var openedWith: Long? = null
        val shown = mutableStateOf(record())
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = shown.value),
                    replanActions = ReplanActions(onOpen = { openedWith = it })
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.record_mark_done)).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithContentDescription(text(R.string.replan_action_for, text(R.string.sport_cycling)))
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1_000L, openedWith)

        shown.value = record(status = SessionStatus.DONE)
        composeRule.onNodeWithText(text(R.string.replan_action)).assertDoesNotExist()
    }

    @Test
    fun `the panel offers today, tomorrow and a calendar date, and explains a refused start (CA2)`() {
        val ui = mutableStateOf(ReplanUi(form = ReplanForm(ReplanDay.TOMORROW, null, "09:30"), today = today))
        val days = mutableListOf<ReplanDay>()
        var time = ""
        var confirmed = false
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = record()),
                    replan = ui.value,
                    replanActions = ReplanActions(
                        onSelectDay = { days += it },
                        onTime = { time = it },
                        onConfirm = { confirmed = true }
                    )
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.replan_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.record_mark_done)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.replan_tomorrow)).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.replan_today)).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(ReplanDay.TODAY), days)
        composeRule.onNodeWithText("09:30").performTextReplacement("10:00")
        assertEquals("10:00", time)
        composeRule.onNodeWithText(text(R.string.replan_confirm)).assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(confirmed)

        ui.value = ui.value.copy(
            form = ReplanForm(ReplanDay.TODAY, null, "10:00"),
            issue = ReplanIssue.PAST_START,
            showErrors = true
        )
        composeRule.onNodeWithText(text(R.string.replan_error_past)).assertExists()
    }

    @Test
    fun `each refused start shows its own message, chosen by the screen (ticket 101)`() {
        val messages = mapOf(
            ReplanIssue.DATE_NEEDED to R.string.replan_error_date,
            ReplanIssue.TIME_INVALID to R.string.replan_error_time,
            ReplanIssue.PAST_START to R.string.replan_error_past
        )
        assertEquals(ReplanIssue.entries.toSet(), messages.keys)
        val ui = mutableStateOf(ReplanUi(form = ReplanForm(ReplanDay.TODAY, null, "10:00"), today = today))
        composeRule.setContent {
            FuelTheme { SessionRecordContent(SessionRecordUi(loading = false, record = record()), replan = ui.value) }
        }

        messages.forEach { (issue, shown) ->
            ui.value = ui.value.copy(issue = issue, showErrors = true)
            messages.values.forEach { message ->
                val node = composeRule.onNodeWithText(text(message))
                if (message == shown) node.assertExists("$issue") else node.assertDoesNotExist()
            }
        }
    }

    @Test
    fun `QA 101 refused start messages keep the exact french texts of before`() {
        // Textes de strings_replan.xml avant le 101, recopiés : une table inversée à l'écran serait vue ici.
        val messages = mapOf(
            ReplanIssue.DATE_NEEDED to "Choisis une date dans le calendrier.",
            ReplanIssue.TIME_INVALID to "Saisis une heure valide, par exemple 07:30.",
            ReplanIssue.PAST_START to "Ce départ est déjà passé : choisis une heure ou un jour à venir."
        )
        val ui = mutableStateOf(ReplanUi(form = ReplanForm(ReplanDay.TODAY, null, "10:00"), today = today))
        composeRule.setContent {
            FuelTheme { SessionRecordContent(SessionRecordUi(loading = false, record = record()), replan = ui.value) }
        }

        messages.forEach { (issue, shown) ->
            ui.value = ui.value.copy(issue = issue, showErrors = true)
            composeRule.onNodeWithText(shown).assertExists("$issue")
        }
    }

    @Test
    fun `other date opens the Material 3 calendar`() {
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = record()),
                    replan = ReplanUi(form = ReplanForm(ReplanDay.TOMORROW, null, "09:30"), today = today)
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.replan_other_date)).assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithText(text(R.string.replan_date_ok)).assertExists().performClick()
        composeRule.onNodeWithText(text(R.string.replan_date_ok)).assertDoesNotExist()
    }

    @Test
    fun `automatic weather and Intervals sessions are explained, a chosen date is shown`() {
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(
                        loading = false,
                        record = record(weather = WeatherSource.AUTO, origin = SessionOrigin.INTERVALS)
                    ),
                    replan = ReplanUi(form = ReplanForm(ReplanDay.OTHER, "2026-12-05", "08:00"), today = today)
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.replan_weather_auto)).assertExists()
        composeRule.onNodeWithText(text(R.string.replan_intervals)).assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.replan_other_date_for, "sam. 5 déc."))
            .assertIsSelected()
    }

    @Test
    fun `the schedule reset confirmation is asked in a dialog`() {
        var confirmed = false
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = record()),
                    replan = ReplanUi(
                        form = ReplanForm(ReplanDay.TOMORROW, null, "09:30"),
                        today = today,
                        confirmScheduleReset = true
                    ),
                    replanActions = ReplanActions(onConfirmScheduleReset = { confirmed = true })
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.replan_reset_text)).assertExists()
        composeRule.onNodeWithText(text(R.string.replan_reset_confirm)).performClick()
        assertTrue(confirmed)
    }

    @Test
    fun `the final message gives the new start, then weather and schedule news`() {
        val resources = RuntimeEnvironment.getApplication().resources
        val message = replanDoneMessage(resources, ReplanDone(0L, scheduleReset = true, ReplanWeather.KEPT))
        assertTrue(message.contains(text(R.string.replan_done_weather_kept)))
        assertTrue(message.contains(text(R.string.replan_done_schedule_reset)))
        val plain = replanDoneMessage(resources, ReplanDone(0L, scheduleReset = false, ReplanWeather.NOT_AUTO))
        assertEquals(text(R.string.replan_done, formatWhen(0L)), plain)
    }

    // --- Revue + QA du 01/12/2026 (docs/tests.md §47) ---

    @Test
    fun `Q-053-S1 a deleted session shows its message and validate is disabled, cancel stays`() {
        var dismissed = false
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = record()),
                    replan = ReplanUi(
                        form = ReplanForm(ReplanDay.TOMORROW, null, "09:30"),
                        today = today,
                        failure = ReplanFailure.NOT_FOUND
                    ),
                    replanActions = ReplanActions(onDismiss = { dismissed = true })
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.replan_failure_not_found)).assertExists()
        composeRule.onNodeWithText(text(R.string.replan_confirm)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.replan_cancel)).assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `Q-053-S2 while working, the choice is locked and the button says so`() {
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = record(weather = WeatherSource.MANUAL)),
                    replan = ReplanUi(
                        form = ReplanForm(ReplanDay.TOMORROW, null, "09:30"),
                        today = today,
                        working = true
                    )
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.replan_working)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.replan_today)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.replan_cancel)).assertIsNotEnabled()
        // Météo saisie à la main : pas d'annonce d'une nouvelle prévision.
        composeRule.onNodeWithText(text(R.string.replan_weather_auto)).assertDoesNotExist()
    }

    @Test
    fun `Q-053-S3 the reset dialog does not blame the weather only (BUG-095)`() {
        assertTrue(text(R.string.replan_reset_text).contains("profil"))
    }

    @Test
    fun `BUG-213 a not started triathlon offers record as done only, never replan`() {
        var done = false
        val base = record()
        val triathlon = base.copy(session = base.session.copy(format = SessionFormat.MULTISPORT))
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = triathlon),
                    actions = SessionRecordActions(onRecordAsDone = { done = true })
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.record_not_started_text)).assertExists()
        composeRule.onNodeWithText(text(R.string.replan_action)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.record_mark_done)).assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(done)
    }
}
