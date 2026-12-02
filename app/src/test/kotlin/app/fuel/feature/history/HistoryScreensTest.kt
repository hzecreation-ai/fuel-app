package app.fuel.feature.history

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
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
import app.fuel.ui.components.NutrientKit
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

    /** Description lue d'une tuile de réponse : « Effort : Difficile ». */
    private fun choice(scale: FeedbackScale, value: Int) =
        text(R.string.feedback_choice, text(scale.shortNameRes), text(scale.labelRes(value)!!))

    /** Ticket 034 (CA5) : 3 choix + « Enregistrer », sans clavier ; aucune présélection. */
    @Test
    fun `feedback is filled with three taps and save, without the keyboard`() {
        var form by mutableStateOf(FeedbackForm())
        var saved = false
        composeRule.setContent {
            FuelTheme {
                FeedbackContent(
                    FeedbackUi(loading = false, record = record(), form = form),
                    afterSession = true,
                    FeedbackActions(
                        onSelect = { scale, value -> form = form.with(scale, value) },
                        onToggleSymptom = { form = form.toggle(it) },
                        onSave = { saved = true }
                    )
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.feedback_save)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.feedback_missing)).assertExists()
        // Aucune présélection : aucune tuile choisie au départ.
        FeedbackScale.entries.forEach { scale ->
            scale.levels.forEach { composeRule.onNodeWithContentDescription(choice(scale, it)).assertIsNotSelected() }
        }

        composeRule.onNodeWithContentDescription(choice(FeedbackScale.EFFORT, 4))
            .assertHeightIsAtLeast(56.dp)
            .assertWidthIsAtLeast(48.dp)
            .performClick()
            .assertIsSelected()
        composeRule.onNodeWithText(text(R.string.effort_hint_4)).assertExists()
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.FORM, 2)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.form_hint_2)).assertExists()
        // Ticket 099 : une réponse suffit, le rappel disparaît.
        composeRule.onNodeWithText(text(R.string.feedback_save)).assertIsEnabled()
        composeRule.onNodeWithText(text(R.string.feedback_missing)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.DIGESTION, 4))
            .performScrollTo()
            .assertHeightIsAtLeast(56.dp)
            .assertWidthIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithText(text(R.string.symptom_bloating)).performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeRule.onNodeWithText(
            text(R.string.feedback_save)
        ).assertIsEnabled().assertHeightIsAtLeast(56.dp).performClick()
        assertTrue(saved)
        assertEquals(FeedbackForm(effort = 4, form = 2, digestion = 4, symptoms = setOf(Symptom.BLOATING)), form)
    }

    /** CA6 : modifier un ancien ressenti montre l'ancienne digestion pour mémoire, sans la convertir. */
    @Test
    fun `editing an old feedback shows its old digestive comfort`() {
        val old = FeedbackEntity(1, form = 3, digestiveComfortLegacy = 4, createdAt = 0)
        composeRule.setContent {
            FuelTheme {
                FeedbackContent(
                    FeedbackUi(loading = false, record = record(feedback = old), form = FeedbackForm.of(old)),
                    afterSession = false
                )
            }
        }
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.FORM, 3)).assertIsSelected()
        composeRule.onNodeWithContentDescription(choice(FeedbackScale.EFFORT, 3)).assertIsNotSelected()
        composeRule.onNodeWithText(text(R.string.feedback_legacy_comfort, text(R.string.comfort_4)))
            .performScrollTo()
            .assertExists()
        // Ticket 099 : la forme déjà notée suffit pour enregistrer.
        composeRule.onNodeWithText(text(R.string.feedback_save)).assertIsEnabled()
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
        // Ticket 072 : la ligne « Glucides : 65 g sur 90 g prévus » devient la jauge des glucides (même chiffres, lue
        // « Glucides : 65 g réalisés sur 90 g prévus, …, dont ≈ 40 g estimés »).
        val carbs = text(R.string.history_j_gauge_description, text(R.string.nutrient_name_carbs), "65", "90", "g")
        val estimated = text(R.string.history_j_estimated, "40", "g")
        composeRule.onNodeWithContentDescription(carbs, substring = true).assertExists()
        composeRule.onNodeWithContentDescription(estimated, substring = true).assertExists()
        composeRule.onNodeWithText(text(R.string.feedback_later)).assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `history list shows filters, feedback summary and opens a record`() {
        var opened: Long? = null
        var sport: Sport? = Sport.RUNNING
        var period: HistoryPeriod? = null
        val done = record(feedback = FeedbackEntity(1, effort = 4, form = 3, digestion = 2, createdAt = 0))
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
        // Ticket 034 : émoticônes et libellés, aucune note chiffrée.
        listOf(
            text(R.string.feeling_value, text(R.string.feeling_effort), text(R.string.effort_4)),
            text(R.string.feeling_value, text(R.string.feeling_form), text(R.string.form_3)),
            text(R.string.feeling_value, text(R.string.feeling_digestion), text(R.string.digestion_2))
        ).forEach { composeRule.onNodeWithContentDescription(it).assertExists() }
        composeRule.onNodeWithText("/5", substring = true).assertDoesNotExist()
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
        composeRule.onNodeWithText(text(R.string.history_j_empty_filtered)).assertExists()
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
        // Ticket 071 : jauge lue d'un seul tenant, réalisé sur prévu, phrase d'état et part estimée.
        val litres = SessionFormat.number(1_000.0)
        composeRule.onNodeWithContentDescription(
            listOf(
                text(R.string.history_j_gauge_description, text(R.string.nutrient_name_water), litres, litres, "mL"),
                text(R.string.history_j_gap_as_planned),
                text(R.string.history_j_estimated, NutrientKit.widenThousands(litres), "mL")
            ).joinToString(", ")
        ).assertExists()
        composeRule.onNodeWithText(text(R.string.history_j_feedback_add)).performScrollTo().assertExists()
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
            text(R.string.history_j_gauge_description_by_thirst, text(R.string.nutrient_name_water), "0", "mL") +
                ", " + text(R.string.history_j_gap_by_thirst_description)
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
        composeRule.onNodeWithText(text(R.string.history_j_feedback_add)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.record_intake_mark_taken)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.record_mark_done)).assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(recorded)
    }

    /** Ticket 034 (CA6, CA7) : fiche d'un nouveau ressenti et d'un ancien (énergie → forme, ancienne échelle). */
    @Test
    fun `record shows each feeling with its label, old feedbacks included`() {
        val ui = mutableStateOf(
            SessionRecordUi(
                loading = false,
                record = record(feedback = FeedbackEntity(1, effort = 5, form = 4, digestion = 3, createdAt = 0))
            )
        )
        composeRule.setContent { FuelTheme { SessionRecordContent(ui.value) } }
        fun shown(caption: String, value: String) =
            composeRule.onNodeWithContentDescription(text(R.string.feeling_value, caption, value))
                .performScrollTo()
                .assertExists()
        shown(text(R.string.feeling_effort), text(R.string.effort_5))
        shown(text(R.string.feeling_form), text(R.string.form_4))
        shown(text(R.string.feeling_digestion), text(R.string.digestion_3))

        ui.value = SessionRecordUi(
            loading = false,
            record = record(feedback = FeedbackEntity(1, form = 3, digestiveComfortLegacy = 4, createdAt = 0))
        )
        shown(text(R.string.feeling_effort), text(R.string.feeling_not_filled))
        shown(text(R.string.feeling_form), text(R.string.form_3))
        shown(
            text(R.string.feeling_legacy_caption, text(R.string.feeling_digestion)),
            text(R.string.comfort_4)
        )
        composeRule.onNodeWithContentDescription(text(R.string.record_feedback_edit)).performScrollTo().assertExists()
    }
}
