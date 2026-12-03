package app.fuel.feature.fueling

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fuel.R
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.domain.PlanItem
import app.fuel.engine.EngineResult
import app.fuel.engine.Sport
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * BUG-138 : croix « Fermer » de « Composer le ravito » (aussi « Voir le plan ») et de « Horaires des prises » (CA1),
 * protégée par la confirmation BUG-112 si des modifications ne sont pas enregistrées (CA3). La flèche garde son rôle.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp")
class CloseFlowScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    private val gel = PlanItem("p1", 1L, ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0), 3.0)

    private var closed = 0
    private var back = 0

    private fun close() = composeRule.onNodeWithContentDescription(text(R.string.navigate_close))

    private fun arrow() = composeRule.onNodeWithContentDescription(text(R.string.navigate_back))

    /** Plan chargé ; [unsaved] : une ligne ajoutée depuis le dernier enregistrement. */
    private fun showFueling(unsaved: Boolean, withClose: Boolean = true) {
        val state = FuelingUiState(
            loading = false,
            lines = listOf(gel),
            savedLines = if (unsaved) emptyList() else listOf(gel)
        )
        composeRule.setContent {
            FuelTheme {
                FuelingContent(
                    state = state,
                    onBack = { back++ },
                    onPropose = {},
                    onAdjust = { _, _ -> },
                    onAddProduct = {},
                    onSave = {},
                    onSaveTemplate = {},
                    onApplyTemplate = {},
                    onMessageShown = {},
                    onClose = if (withClose) ({ closed++ }) else null
                )
            }
        }
    }

    private fun scheduleState(dirty: Boolean): ScheduleUiState {
        val schedule = (
            IntakeScheduler().schedule(listOf(gel.line), 90.0, mapOf("p1" to "Gel 25 g"), 20.0)
                as EngineResult.Success
            ).value
        return ScheduleUiState(
            loading = false,
            session = SessionEntity(
                id = 1, sport = Sport.CYCLING, plannedStartAt = 0L, durationMin = 90,
                intensityMode = IntensityMode.RPE, status = SessionStatus.PLANNED, inputsJson = "{}",
                engineVersion = 1, paramsJson = "{}", targetCarbsGph = 60.0, targetCarbsTotalG = 90.0,
                targetWaterMlph = 0.0, targetSodiumMgph = 0.0, calcDetailsJson = "{}"
            ),
            lines = listOf(gel),
            schedule = schedule,
            editable = true,
            dirty = dirty
        )
    }

    private fun showSchedule(dirty: Boolean) {
        val state = scheduleState(dirty)
        composeRule.setContent {
            FuelTheme { ScheduleContent(state, ScheduleActions(onBack = { back++ }, onClose = { closed++ })) }
        }
    }

    @Test
    fun `fueling - close is shown with a 48 dp target and closes at once without changes (CA1)`() {
        showFueling(unsaved = false)

        close().assertIsDisplayed()
            .assertWidthIsAtLeast(FuelDimens.minTouchTarget)
            .assertHeightIsAtLeast(FuelDimens.minTouchTarget)
        close().performClick()

        composeRule.onNodeWithText(text(R.string.fueling_unsaved_title)).assertDoesNotExist()
        assertEquals(1, closed)
        assertEquals(0, back)
    }

    @Test
    fun `fueling - unsaved changes ask first, cancel stays, quit closes the flow (CA3)`() {
        showFueling(unsaved = true)

        close().performClick()
        composeRule.onNodeWithText(text(R.string.fueling_unsaved_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.fueling_cancel)).performClick()
        composeRule.onNodeWithText(text(R.string.fueling_unsaved_title)).assertDoesNotExist()
        assertEquals(0, closed)

        close().performClick()
        composeRule.onNodeWithText(text(R.string.fueling_unsaved_discard)).performClick()
        assertEquals(1, closed)
        assertEquals(0, back)
    }

    @Test
    fun `fueling - the arrow still goes back one screen after the same confirmation`() {
        showFueling(unsaved = true)

        arrow().performClick()
        composeRule.onNodeWithText(text(R.string.fueling_unsaved_discard)).performClick()

        assertEquals(1, back)
        assertEquals(0, closed)
    }

    @Test
    fun `fueling - no close action given, no cross`() {
        showFueling(unsaved = false, withClose = false)

        close().assertDoesNotExist()
        arrow().assertIsDisplayed()
    }

    @Test
    fun `schedule - close is shown with a 48 dp target and closes at once without changes (CA1)`() {
        showSchedule(dirty = false)

        close().assertIsDisplayed()
            .assertWidthIsAtLeast(FuelDimens.minTouchTarget)
            .assertHeightIsAtLeast(FuelDimens.minTouchTarget)
        close().performClick()

        composeRule.onNodeWithText(text(R.string.schedule_unsaved_title)).assertDoesNotExist()
        assertEquals(1, closed)
        assertEquals(0, back)
    }

    @Test
    fun `schedule - unsaved changes ask first, cancel stays, quit closes the flow (CA3)`() {
        showSchedule(dirty = true)

        close().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_unsaved_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.schedule_cancel)).performClick()
        composeRule.onNodeWithText(text(R.string.schedule_unsaved_title)).assertDoesNotExist()
        assertEquals(0, closed)

        close().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_unsaved_discard)).performClick()
        assertEquals(1, closed)
        assertEquals(0, back)
    }

    @Test
    fun `schedule - the arrow still goes back one screen after the same confirmation`() {
        showSchedule(dirty = true)

        arrow().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_unsaved_discard)).performClick()

        assertEquals(1, back)
        assertEquals(0, closed)
    }

    @Test
    fun `schedule - dialog opened by the cross survives a restore, quit still closes the flow (QA 68)`() {
        val state = scheduleState(dirty = true)
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            FuelTheme { ScheduleContent(state, ScheduleActions(onBack = { back++ }, onClose = { closed++ })) }
        }
        close().performClick()

        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText(text(R.string.schedule_unsaved_discard)).performClick()

        assertEquals(1, closed)
        assertEquals(0, back)
    }

    @Test
    fun `fueling - cross then cancel, then the arrow - quit goes back one screen only (QA 68)`() {
        showFueling(unsaved = true)

        close().performClick()
        composeRule.onNodeWithText(text(R.string.fueling_cancel)).performClick()
        arrow().performClick()
        composeRule.onNodeWithText(text(R.string.fueling_unsaved_discard)).performClick()

        assertEquals(1, back)
        assertEquals(0, closed)
    }
}
