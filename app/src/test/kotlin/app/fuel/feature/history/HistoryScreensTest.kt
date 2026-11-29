package app.fuel.feature.history

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.Symptom
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.feature.session.SessionFormat
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 016 : formulaire de ressenti (HIS-2), liste (HIS-3 CA1) et fiche (HIS-3 CA2, HIS-1 CA3). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h1400dp")
class HistoryScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val min = 60_000L

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun record(
        status: SessionStatus = SessionStatus.DONE,
        feedback: FeedbackEntity? = null,
        drink: Boolean = true
    ): SessionRecord {
        val session = LiveFixtures.session(status = status, startedAt = 0, durationMin = 120)
            .copy(
                endedAt = 120 * min,
                origin = SessionOrigin.INTERVALS,
                originName = "Sortie longue Z2"
            )
        val intakes = listOf(
            LiveFixtures.intake(1, 20, IntakeStatus.TAKEN, label = "Gel citron"),
            LiveFixtures.intake(2, 40, IntakeStatus.MISSED, label = "Barre")
        )
        val track = HydrationTrack(
            120.0, 10.0, drink, !drink, emptyList(), 1_000.0, 500.0, 83.0, 40.0, 600.0, emptyList(), emptyList(), 3
        )
        return HistoryModel.recordOf(SessionDetails(session, emptyList(), intakes, feedback), track)
    }

    @Test
    fun `feedback is filled with two taps, without the keyboard, and saved`() {
        var form by mutableStateOf(FeedbackForm())
        var saved = false
        composeRule.setContent {
            FuelTheme {
                FeedbackContent(
                    FeedbackUi(loading = false, record = record(), form = form),
                    afterSession = true,
                    FeedbackActions(
                        onEnergy = { form = form.copy(energy = it) },
                        onComfort = { form = form.copy(digestiveComfort = it) },
                        onToggleSymptom = { form = form.toggle(it) },
                        onSave = { saved = true }
                    )
                )
            }
        }
        val energy = text(R.string.feedback_energy)
        val comfort = text(R.string.feedback_comfort)
        composeRule.onNodeWithText(text(R.string.feedback_save)).assertIsNotEnabled()

        composeRule.onNodeWithContentDescription(
            text(R.string.feedback_scale_choice, energy, 4, text(R.string.energy_4))
        )
            .assertHeightIsAtLeast(56.dp)
            .performClick()
            .assertIsSelected()
        composeRule.onNodeWithContentDescription(
            text(R.string.feedback_scale_choice, comfort, 2, text(R.string.comfort_2))
        )
            .performClick()
        composeRule.onNodeWithText(text(R.string.feedback_selected, 4, text(R.string.energy_4))).assertExists()
        composeRule.onNodeWithText(text(R.string.symptom_bloating)).performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeRule.onNodeWithText(
            text(R.string.feedback_save)
        ).assertIsEnabled().assertHeightIsAtLeast(56.dp).performClick()
        assertTrue(saved)
        assertEquals(FeedbackForm(4, 2, setOf(Symptom.BLOATING)), form)
    }

    @Test
    fun `after the session the form shows a summary and can be skipped`() {
        var dismissed = false
        composeRule.setContent {
            FuelTheme {
                FeedbackContent(
                    FeedbackUi(loading = false, record = record()),
                    afterSession = true,
                    FeedbackActions(onDismiss = { dismissed = true })
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.feedback_done_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.record_intakes_count, 1, 2)).assertExists()
        // 25 g pris + 40 g de boisson estimée (durée réelle = durée prévue), sur 25 + 25 + 40 prévus.
        composeRule.onNodeWithText(text(R.string.feedback_summary_carbs, "65", "90")).assertExists()
        composeRule.onNodeWithText(text(R.string.record_estimated, "40 g")).assertExists()
        composeRule.onNodeWithText(text(R.string.feedback_later)).assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `history list shows filters, feedback summary and opens a record`() {
        var opened: Long? = null
        var sport: Sport? = Sport.RUNNING
        var period: HistoryPeriod? = null
        val done = record(feedback = FeedbackEntity(1, 4, 3, createdAt = 0))
        val pending = record(status = SessionStatus.PLANNED).let {
            it.copy(session = it.session.copy(id = 2, originName = "Fractionné", startedAt = null))
        }
        composeRule.setContent {
            FuelTheme {
                HistoryContent(
                    HistoryUi(loading = false, records = listOf(done, pending)),
                    HistoryActions(onSelectSport = { sport = it }, onSelectPeriod = { period = it }, onOpen = {
                        opened =
                            it
                    })
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.history_item_feedback, 4, 3)).assertExists()
        composeRule.onNodeWithText(text(R.string.history_kind_not_started)).assertExists()
        composeRule.onNodeWithContentDescription(
            "${text(R.string.history_filter_sport)} : ${text(R.string.history_sport_all)}"
        ).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(null, sport)
        composeRule.onNodeWithContentDescription(
            "${text(R.string.history_filter_period)} : ${text(R.string.history_period_month)}"
        ).performClick()
        assertEquals(HistoryPeriod.MONTH, period)
        composeRule.onNodeWithText("Sortie longue Z2").performClick()
        assertEquals(1L, opened)
    }

    @Test
    fun `empty history with filters says so`() {
        composeRule.setContent {
            FuelTheme { HistoryContent(HistoryUi(loading = false, filters = HistoryFilters(sport = Sport.TRAIL))) }
        }
        composeRule.onNodeWithText(text(R.string.history_empty_filtered)).assertExists()
    }

    @Test
    fun `record shows origin, planned vs realized with the estimated drink, and corrects an intake`() {
        var corrected: Pair<Long, Boolean>? = null
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = record()),
                    SessionRecordActions(onSetTaken = { id, taken -> corrected = id to taken })
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.record_origin_intervals, "Sortie longue Z2")).assertExists()
        composeRule.onNodeWithContentDescription(
            text(
                R.string.record_row_description,
                text(R.string.record_water),
                "${SessionFormat.number(1_000.0)} mL",
                "${SessionFormat.number(1_000.0)} mL"
            ) +
                ", " + text(R.string.record_estimated, "${SessionFormat.number(1_000.0)} mL")
        ).assertExists()
        composeRule.onNodeWithText(text(R.string.record_feedback_add)).performScrollTo().assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.record_intake_mark_taken_for, "Barre", "0:40"))
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(2L to true, corrected)
    }

    @Test
    fun `without a drink plan water is by thirst`() {
        composeRule.setContent {
            FuelTheme { SessionRecordContent(SessionRecordUi(loading = false, record = record(drink = false))) }
        }
        composeRule.onNodeWithContentDescription(
            text(R.string.record_row_description, text(R.string.record_water), text(R.string.record_by_thirst), "0 mL")
        ).assertExists()
    }

    @Test
    fun `deletion asks for confirmation`() {
        var deleted = 0
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = record()),
                    SessionRecordActions(onDelete = { deleted++ })
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.record_delete)).performScrollTo().performClick()
        assertEquals(0, deleted)
        composeRule.onNodeWithText(text(R.string.record_delete_cancel)).performClick()
        composeRule.onNodeWithText(text(R.string.record_delete)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.record_delete_confirm)).performClick()
        assertEquals(1, deleted)
    }

    @Test
    fun `a session in progress links to the live screen and offers neither record as done nor delete`() {
        var opened = false
        val running = record(status = SessionStatus.RUNNING)
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = running),
                    SessionRecordActions(onOpenLive = { opened = true })
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.record_mark_done)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.record_delete)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.record_intake_mark_taken)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.record_open_live)).assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(opened)
    }

    @Test
    fun `a past unstarted session can be recorded as done`() {
        var recorded = false
        val pending = record(status = SessionStatus.PLANNED)
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = pending),
                    SessionRecordActions(onRecordAsDone = { recorded = true })
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.record_feedback_add)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.record_intake_mark_taken)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.record_mark_done)).assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(recorded)
    }
}
