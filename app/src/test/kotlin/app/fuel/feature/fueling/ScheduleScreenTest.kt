package app.fuel.feature.fueling

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import app.fuel.R
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.domain.PlanItem
import app.fuel.engine.EngineResult
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.feature.session.text
import app.fuel.testing.TestScreens
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Écran « Horaires des prises » (Compose sur Robolectric), sans base : état construit avec le moteur. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScheduleScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private val gel = PlanItem("p1", 1L, ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0), 3.0)
    private val session = SessionEntity(
        id = 1,
        sport = Sport.CYCLING,
        plannedStartAt = 0L,
        durationMin = 90,
        intensityMode = IntensityMode.RPE,
        status = SessionStatus.PLANNED,
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 60.0,
        targetCarbsTotalG = 90.0,
        targetWaterMlph = 0.0,
        targetSodiumMgph = 0.0,
        calcDetailsJson = "{}"
    )

    private fun state(): ScheduleUiState {
        val schedule = (
            IntakeScheduler().schedule(listOf(gel.line), 90.0, mapOf("p1" to "Gel 25 g"), 20.0)
                as EngineResult.Success
            ).value
        return ScheduleUiState(
            loading = false,
            session = session,
            lines = listOf(gel),
            schedule = schedule,
            editable = true,
            dirty = true
        )
    }

    @Test
    @Config(qualifiers = TestScreens.DIALOG_WITH_FIELD) // piège du dialogue à champ (BUG-198)
    fun `intakes are listed and read as one block, edits and save call back`() {
        var removed = 0
        var saved = false
        var current by mutableStateOf(state())
        composeRule.setContent {
            FuelTheme {
                ScheduleContent(
                    current,
                    ScheduleActions(
                        onRemove = { removed = it },
                        onSave = { saved = true },
                        onMove = { index, minutes ->
                            current = current.copy(
                                schedule = (
                                    IntakeScheduler().move(current.schedule!!, index, minutes.toDouble())
                                        as EngineResult.Success
                                    ).value
                            )
                            true
                        }
                    )
                )
            }
        }
        // Ticket 030 : la frise est affichée par défaut ; la liste détaillée est derrière la bascule.
        composeRule.onNodeWithText(text(R.string.timeline_view_list)).performScrollTo().performClick()
        val first = current.schedule!!.intakes.first()
        // Heure relative + heure réelle, libellé et valeurs lus d'un seul tenant par TalkBack.
        val clock = ScheduleFormat.clock(0L, first.atMinutes)
        val values = text(R.string.schedule_intake_values, "25", "0", "0")
        composeRule.onNodeWithContentDescription(
            text(R.string.schedule_intake_description, 1, "0:20", clock, first.label, values)
        ).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithContentDescription(text(R.string.schedule_remove_for, "0:20", first.label))
            .performScrollTo().performClick()
        // Ticket 069 : « Supprimer » demande confirmation.
        composeRule.onNodeWithText(text(R.string.schedule_remove_confirm)).performClick()
        assertEquals(1, removed)

        // Déplacer à 0:05 : avertissement traduit affiché.
        composeRule.onNodeWithContentDescription(text(R.string.schedule_move_for, "0:20", first.label))
            .performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_confirm)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.schedule_time_label)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.schedule_cancel)).performClick()
        current = current.copy(
            schedule = (IntakeScheduler().move(current.schedule!!, 1, 5.0) as EngineResult.Success).value
        )
        val warning = WarningCode.INTAKE_IN_NO_CARB_WINDOW.text(RuntimeEnvironment.getApplication().resources)
        composeRule.onNodeWithText("• $warning", substring = true).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.schedule_save)).performClick()
        assertTrue(saved)
    }

    @Test
    fun `saved schedule offers start, inactive until the live session exists`() {
        composeRule.setContent {
            FuelTheme { ScheduleContent(state().copy(dirty = false, hasSaved = true), ScheduleActions()) }
        }
        composeRule.onNodeWithText(text(R.string.schedule_start)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.schedule_start_unavailable)).assertIsDisplayed()
    }

    @Test
    fun `126 notifications refused after saving says so, Set up opens the reminders screen`() {
        var opened = 0
        composeRule.setContent {
            FuelTheme {
                ScheduleContent(
                    state().copy(dirty = false, hasSaved = true, message = ScheduleMessage.NOTIFICATIONS_REFUSED),
                    ScheduleActions(onOpenReminderSettings = { opened++ })
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.departure_notifications_refused)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.reminders_fix)).performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `composition leads to the schedule once the plan is saved`() {
        var opened = false
        composeRule.setContent {
            FuelTheme {
                FuelingContent(
                    state = FuelingUiState(
                        loading = false,
                        session = session,
                        lines = listOf(gel),
                        savedLines = listOf(gel)
                    ),
                    onBack = {},
                    onPropose = {},
                    onAdjust = { _, _ -> },
                    onAddProduct = {},
                    onSave = {},
                    onSaveTemplate = {},
                    onApplyTemplate = {},
                    onMessageShown = {},
                    onSchedule = { opened = true }
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.fueling_open_schedule)).performClick()
        assertTrue(opened)
    }

    @Test
    fun `re-saving the plan of a session with saved times asks for confirmation`() {
        var saved = false
        composeRule.setContent {
            FuelTheme {
                FuelingContent(
                    state = FuelingUiState(
                        loading = false,
                        session = session,
                        lines = listOf(gel.copy(quantity = 4.0)),
                        savedLines = listOf(gel),
                        hasPendingSchedule = true
                    ),
                    onBack = {},
                    onPropose = {},
                    onAdjust = { _, _ -> },
                    onAddProduct = {},
                    onSave = { saved = true },
                    onSaveTemplate = {},
                    onApplyTemplate = {},
                    onMessageShown = {}
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.fueling_save)).performClick()
        composeRule.onNodeWithText(text(R.string.fueling_schedule_reset_text)).assertIsDisplayed()
        assertTrue(!saved)
        composeRule.onNodeWithText(text(R.string.fueling_schedule_reset_confirm)).performClick()
        assertTrue(saved)
    }
}

/**
 * Ticket 062, CA5 : sans barre d'onglets, le retour est la seule sortie des horaires ; avec des changements non
 * enregistrés, il demande toujours confirmation (« Annuler » reste, « Quitter » sort).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScheduleBackProtectionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    /** Couleur du texte d'un bouton (variante du kit : `Text` = encre de l'accent, `Danger` = encre sur rouge). */
    private fun inkOf(label: String): Color {
        val node = composeRule.onNode(hasText(label), useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single().layoutInput.style.color
    }

    private val gel = PlanItem("p1", 1L, ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0), 3.0)

    private fun state(dirty: Boolean): ScheduleUiState {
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

    @Test
    fun `back with unsaved changes asks, cancel stays, quit leaves`() {
        var left = 0
        composeRule.setContent {
            FuelTheme { ScheduleContent(state(dirty = true), ScheduleActions(onBack = { left++ })) }
        }

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.schedule_unsaved_title)).assertIsDisplayed()
        // BUG-112 (aligné au 070) : « Quitter » et « Annuler » en boutons texte, même encre, rien de mis en avant.
        assertEquals(
            inkOf(text(R.string.schedule_cancel)),
            inkOf(text(R.string.schedule_unsaved_discard))
        )
        composeRule.onNodeWithText(text(R.string.schedule_cancel)).performClick()
        composeRule.onNodeWithText(text(R.string.schedule_unsaved_title)).assertDoesNotExist()
        assertEquals(0, left)

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.schedule_unsaved_discard)).performClick()
        assertEquals(1, left)
    }

    @Test
    fun `back without changes leaves directly`() {
        var left = 0
        composeRule.setContent {
            FuelTheme { ScheduleContent(state(dirty = false), ScheduleActions(onBack = { left++ })) }
        }

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.schedule_unsaved_title)).assertDoesNotExist()
        assertEquals(1, left)
    }
}
