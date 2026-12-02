package app.fuel.feature.history

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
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
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.testing.LiveFixtures
import app.fuel.ui.components.ChoiceGroupDefaults
import app.fuel.ui.theme.FuelTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 071 : historique J, liste et fiche (CA1 à CA7, recette PO R1 à R6). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp")
class HistoryJScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val min = 60_000L

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    /** Séance terminée de 100 min, 4 prises de 25 g dont [taken] prises ; glucides prévus et réalisés forcés au besoin. */
    private fun record(
        status: SessionStatus = SessionStatus.DONE,
        taken: Int = 4,
        actualMin: Int = 100,
        carbs: NutrientRecord? = null,
        feedback: FeedbackEntity? = null
    ): SessionRecord {
        val session = LiveFixtures.session(status = status, startedAt = 0, durationMin = 100)
            .copy(endedAt = actualMin * min, originName = "Sortie Z2")
        val intakes = (1..4).map { i ->
            LiveFixtures.intake(i.toLong(), i * 20, if (i <= taken) IntakeStatus.TAKEN else IntakeStatus.MISSED)
        }
        val record = HistoryModel.recordOf(SessionDetails(session, emptyList(), intakes, feedback), null)
        return if (carbs != null) record.copy(carbs = carbs) else record
    }

    private fun showRecord(record: SessionRecord) = composeRule.setContent {
        FuelTheme { SessionRecordContent(SessionRecordUi(loading = false, record = record)) }
    }

    @Test
    fun `CA1 a whole row opens the record, is at least 56 dp high and says the feeling in words`() {
        var opened: Long? = null
        val done = record(feedback = FeedbackEntity(1, effort = 4, form = 3, digestion = 2, createdAt = 0))
        composeRule.setContent {
            FuelTheme {
                HistoryContent(
                    HistoryUi(loading = false, records = listOf(done)),
                    HistoryActions(onOpen = {
                        opened = it
                    })
                )
            }
        }
        // Les mots affichés sont lus avec leur question (« Effort : Difficile »).
        composeRule.onNodeWithContentDescription(
            text(R.string.feeling_value, text(R.string.feeling_effort), text(R.string.effort_4))
        ).assertExists()
        composeRule.onNodeWithContentDescription(
            text(R.string.feeling_value, text(R.string.feeling_digestion), text(R.string.digestion_2))
        ).assertExists()
        composeRule.onNodeWithText("Sortie Z2").assertHeightIsAtLeast(56.dp).performClick()
        assertEquals(1L, opened)
    }

    @Test
    fun `D4 the mini gauge of a row reads realized on planned and the gap`() {
        composeRule.setContent {
            FuelTheme {
                HistoryContent(
                    HistoryUi(loading = false, records = listOf(record(carbs = NutrientRecord(190.0, 140.0, 0.0))))
                )
            }
        }
        composeRule.onNodeWithContentDescription(
            text(R.string.history_j_item_carbs_description, "140", "190", text(R.string.history_j_gap_less, "50", "g"))
        ).assertExists()
    }

    @Test
    fun `CA2 the active filters carry a check mark`() {
        composeRule.setContent {
            FuelTheme {
                HistoryContent(
                    HistoryUi(loading = false, filters = HistoryFilters(Sport.TRAIL, HistoryPeriod.WEEK))
                )
            }
        }
        val trail = text(R.string.sport_trail)
        composeRule.onNodeWithContentDescription("${text(R.string.history_filter_sport)} : $trail")
            .assertIsSelected()
        val checks = composeRule.onAllNodes(hasTestTag(ChoiceGroupDefaults.CHECK_TAG), useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertEquals("une coche par filtre actif", 2, checks.size)
    }

    @Test
    fun `the last period option scrolls into view and is chosen`() {
        var period: HistoryPeriod? = null
        composeRule.setContent {
            FuelTheme { HistoryContent(HistoryUi(loading = false), HistoryActions(onSelectPeriod = { period = it })) }
        }
        composeRule.onNodeWithContentDescription(
            "${text(R.string.history_filter_period)} : ${text(R.string.history_period_year)}"
        ).performScrollTo().performClick()
        assertEquals(HistoryPeriod.YEAR, period)
    }

    @Test
    fun `filters without result offer to show everything`() {
        var reset = false
        composeRule.setContent {
            FuelTheme {
                HistoryContent(
                    HistoryUi(loading = false, filters = HistoryFilters(period = HistoryPeriod.WEEK)),
                    HistoryActions(onShowAll = { reset = true })
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.history_j_empty_filtered)).assertExists()
        composeRule.onNodeWithText(text(R.string.history_j_show_all)).assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(reset)
    }

    @Test
    fun `an empty history invites the first session and counts nothing`() {
        composeRule.setContent { FuelTheme { HistoryContent(HistoryUi(loading = false)) } }
        composeRule.onNodeWithText(text(R.string.history_j_empty)).assertExists()
        composeRule.onNodeWithText(text(R.string.history_j_show_all)).assertDoesNotExist()
    }

    @Test
    fun `CA4 planned and realized of the three nutrients are visible without scrolling, estimate written`() {
        showRecord(record(carbs = NutrientRecord(190.0, 100.0, 40.0)))
        listOf(R.string.nutrient_name_carbs, R.string.nutrient_name_water, R.string.nutrient_name_sodium).forEach {
            composeRule.onNode(hasContentDescription("${text(it)} :", substring = true)).assertIsDisplayed()
        }
        composeRule.onNode(
            hasContentDescription(text(R.string.history_j_estimated, "40", "g"), substring = true)
        ).assertIsDisplayed()
    }

    @Test
    fun `R1 the record says 20 g less below the tolerance and as planned at the bound`() {
        showRecord(record(carbs = NutrientRecord(190.0, 170.0, 0.0)))
        composeRule.onNode(
            hasContentDescription(text(R.string.history_j_gap_less_description, "20", "g"), substring = true)
        ).assertExists()
        composeRule.onNodeWithText(text(R.string.history_j_summary_gaps_1, text(R.string.history_j_nutrient_carbs)))
            .assertExists()
    }

    @Test
    fun `everything as planned is said in the summary, without any judgement`() {
        showRecord(record(carbs = NutrientRecord(190.0, 171.0, 0.0)))
        composeRule.onNode(
            hasContentDescription(text(R.string.history_j_gap_as_planned), substring = true)
        ).assertExists()
        composeRule.onNodeWithText(text(R.string.history_j_summary_as_planned)).assertExists()
    }

    @Test
    fun `R6 a shorter session explains a gap without judging it`() {
        showRecord(record(actualMin = 89))
        composeRule.onNodeWithText(
            text(R.string.history_j_summary_shorter, "1 h 29", "1 h 40"),
            substring = true
        ).assertExists()
    }

    @Test
    fun `a session without plan has no gauges but says so`() {
        val session = LiveFixtures.session(status = SessionStatus.DONE, startedAt = 0).copy(endedAt = 120 * min)
        showRecord(HistoryModel.recordOf(SessionDetails(session, emptyList(), emptyList(), null), null))
        composeRule.onNodeWithText(text(R.string.history_j_no_plan)).assertExists()
        composeRule.onNode(hasContentDescription("${text(R.string.nutrient_name_carbs)} :", substring = true))
            .assertDoesNotExist()
    }

    @Test
    fun `CA5 a not started session has no gauges, both actions are at least 56 dp`() {
        showRecord(record(status = SessionStatus.PLANNED))
        composeRule.onNode(hasContentDescription("${text(R.string.nutrient_name_carbs)} :", substring = true))
            .assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.record_mark_done)).assertHeightIsAtLeast(56.dp)
        composeRule.onNodeWithText(text(R.string.replan_action)).assertHeightIsAtLeast(56.dp)
    }

    @Test
    fun `the feedback link reads edit the feedback, a missing feedback is a tonal tile`() {
        var opened = 0
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = record()),
                    SessionRecordActions(onFeedback = { opened++ })
                )
            }
        }
        composeRule.onNodeWithContentDescription(text(R.string.record_feedback_edit)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.history_j_feedback_add)).performScrollTo()
            .assertHeightIsAtLeast(56.dp)
            .performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `a taken intake shows a taken pill that can be undone`() {
        var corrected: Pair<Long, Boolean>? = null
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(
                    SessionRecordUi(loading = false, record = record(taken = 1)),
                    SessionRecordActions(onSetTaken = { id, taken -> corrected = id to taken })
                )
            }
        }
        composeRule.onNodeWithContentDescription(text(R.string.record_intake_mark_not_taken_for, "Gel", "0:20"))
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .assert(hasText(text(R.string.record_intake_status_taken)))
            .performClick()
        assertEquals(1L to false, corrected)
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `CA7 at 200 percent the gauges are in lines`() {
        showRecord(record(carbs = NutrientRecord(1_900.0, 1_700.0, 0.0)))
        listOf(R.string.nutrient_name_carbs, R.string.nutrient_name_water, R.string.nutrient_name_sodium).forEach {
            composeRule.onNode(hasContentDescription("${text(it)} :", substring = true))
                .performScrollTo()
                .assertWidthIsAtLeast(300.dp)
        }
    }

    /** R5 : aucun libellé de l'historique J ne juge la consommation. */
    @Test
    fun `R5 no history label says target, too much, not enough or good`() {
        val file = listOf(
            File("src/main/res/values/strings_history_j.xml"),
            File("app/src/main/res/values/strings_history_j.xml")
        ).first { it.isFile }
        val values = Regex("""<(?:string|item)[^>]*>([^<]*)</(?:string|item)>""")
            .findAll(file.readText())
            .map { it.groupValues[1] }
            .toList()
        assertTrue(values.size > 20)
        val forbidden = Regex("""\b(cible|trop|pas assez|bien)\b""", RegexOption.IGNORE_CASE)
        values.forEach { assertTrue("« $it »", !forbidden.containsMatchIn(it)) }
    }
}
