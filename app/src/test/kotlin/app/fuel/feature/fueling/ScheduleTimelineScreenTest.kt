package app.fuel.feature.fueling

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.ProductIcon
import app.fuel.engine.EngineResult
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.feature.session.SessionFormat
import app.fuel.testing.TimelineFixtures
import app.fuel.ui.components.ShownProductIcon
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Frise du plan de ravito (ticket 030) : affichage par défaut, détail au toucher, bascule « Frise / Liste ». */
@RunWith(RobolectricTestRunner::class)
// Écran haut : la frise est dans une colonne défilante et défile elle-même (performScrollTo ne gère pas les deux).
@Config(sdk = [36], qualifiers = "w411dp-h1800dp")
class ScheduleTimelineScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private val start = TimelineFixtures.START_AT_MS
    private val drink get() = " " + text(R.string.timeline_detail_drink)

    private fun pointDescription(intake: app.fuel.engine.schedule.ScheduledIntake) = text(
        R.string.timeline_point,
        ScheduleFormat.relative(intake.atMinutes),
        ScheduleFormat.clock(start, intake.atMinutes),
        intake.label + drink
    )

    private fun listDescription(intake: app.fuel.engine.schedule.ScheduledIntake) = text(
        R.string.schedule_intake_description,
        intake.index,
        ScheduleFormat.relative(intake.atMinutes),
        ScheduleFormat.clock(start, intake.atMinutes),
        intake.label,
        text(
            R.string.schedule_intake_values,
            SessionFormat.number(intake.carbsGrams),
            SessionFormat.number(intake.waterMl),
            SessionFormat.number(intake.sodiumMg)
        )
    )

    @Test
    fun `the timeline is shown by default and the list stays one tap away`() {
        val state = TimelineFixtures.state()
        val intakes = state.schedule!!.intakes
        composeRule.setContent { FuelTheme { ScheduleContent(state, ScheduleActions()) } }

        // Frise : un point par prise (3 h, prises toutes les 20 min : aucun regroupement), ≥ 48 dp.
        composeRule.onNodeWithText(text(R.string.timeline_view_timeline)).assertIsSelected()
        intakes.forEach { intake ->
            composeRule.onAllNodes(hasContentDescription(pointDescription(intake))).assertCountEquals(1)
        }
        composeRule.onNodeWithContentDescription(pointDescription(intakes.first()))
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onAllNodes(hasContentDescription(listDescription(intakes.first()))).assertCountEquals(0)
        // Graduation en heures réelles (départ 9:30) et repères « bidon fini » de l'hydratation continue.
        composeRule.onAllNodes(hasText("09:30"), useUnmergedTree = true).assertCountEquals(1)
        val bottle = state.hydration!!.containers.first()
        composeRule.onNodeWithContentDescription(
            text(
                R.string.timeline_bottle_marker,
                bottle.number,
                ScheduleFormat.relative(bottle.finishAtMinutes),
                ScheduleFormat.clock(start, bottle.finishAtMinutes)
            )
        ).assertExists()

        // Liste : les lignes du ticket 014 reviennent, les points disparaissent.
        composeRule.onNodeWithText(text(R.string.timeline_view_list)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.timeline_view_list)).assertIsSelected()
        composeRule.onNodeWithContentDescription(listDescription(intakes.first())).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodes(hasContentDescription(pointDescription(intakes.first()))).assertCountEquals(0)

        // Retour à la frise.
        composeRule.onNodeWithText(text(R.string.timeline_view_timeline)).performScrollTo().performClick()
        composeRule.onAllNodes(hasContentDescription(pointDescription(intakes.first()))).assertCountEquals(1)
        composeRule.onAllNodes(hasContentDescription(listDescription(intakes.first()))).assertCountEquals(0)
    }

    @Test
    fun `touching a point shows its detail, with drink, values and edit actions`() {
        val state = TimelineFixtures.state()
        val intake = state.schedule!!.intakes.first()
        var removed = 0
        composeRule.setContent {
            FuelTheme { ScheduleContent(state, ScheduleActions(onRemove = { removed = it })) }
        }
        val relative = ScheduleFormat.relative(intake.atMinutes)
        val clock = ScheduleFormat.clock(start, intake.atMinutes)
        val title = text(R.string.timeline_detail_title, relative, clock, intake.label + drink)
        composeRule.onAllNodes(hasText(title)).assertCountEquals(0)

        composeRule.onNodeWithContentDescription(pointDescription(intake)).performScrollTo().performClick()
        composeRule.onNodeWithText(title).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            text(
                R.string.schedule_intake_values,
                SessionFormat.number(intake.carbsGrams),
                SessionFormat.number(intake.waterMl),
                SessionFormat.number(intake.sodiumMg)
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            text(R.string.timeline_detail_sip, SessionFormat.number(state.hydration!!.sipMl))
        ).performScrollTo().assertIsDisplayed()

        // Supprimer depuis le détail : même action que la liste.
        composeRule.onNodeWithContentDescription(text(R.string.schedule_remove_for, relative, intake.label))
            .performScrollTo().performClick()
        // Ticket 069 : « Supprimer » demande confirmation.
        composeRule.onNodeWithText(text(R.string.schedule_remove_confirm)).performClick()
        assertEquals(intake.index, removed)
    }

    @Test
    fun `touching the point again or closing hides the detail`() {
        val state = TimelineFixtures.state()
        val intake = state.schedule!!.intakes[1]
        composeRule.setContent { FuelTheme { ScheduleContent(state, ScheduleActions()) } }
        val title = text(
            R.string.timeline_detail_title,
            ScheduleFormat.relative(intake.atMinutes),
            ScheduleFormat.clock(start, intake.atMinutes),
            intake.label + drink
        )
        composeRule.onNodeWithContentDescription(pointDescription(intake)).performScrollTo().performClick()
        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(text(R.string.timeline_detail_close)).performScrollTo().performClick()
        composeRule.onAllNodes(hasText(title)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.timeline_hint)).assertExists()
    }

    @Test
    fun `each point shows the icon of its main product`() {
        val state = TimelineFixtures.state()
        composeRule.setContent { FuelTheme { ScheduleContent(state, ScheduleActions()) } }
        val products = state.lines.associate { it.key to it.snapshot }
        val expected = state.schedule!!.intakes.map { intake ->
            products.getValue(intakeProducts(intake, emptyMap()).first().key).displayIcon
        }
        ProductIcon.entries.forEach { icon ->
            // Les repères « bidon fini » portent aussi une pastille (icône du bidon).
            val markers = if (icon == ProductIcon.BOTTLE) state.hydration!!.containers.size else 0
            val count = expected.count { it == icon } + markers
            composeRule.onAllNodes(SemanticsMatcher.expectValue(ShownProductIcon, icon), useUnmergedTree = true)
                .assertCountEquals(count)
        }
    }

    @Test
    fun `a saved intake reloaded from the session keeps the icon of its main product`() {
        val base = TimelineFixtures.state()
        val schedule = base.schedule!!
        // Prise relue : un seul élément « r1 » rattaché au gel caféiné (p2).
        val first = schedule.intakes.first()
        val reloaded = first.copy(
            portions = listOf(
                app.fuel.engine.composition.PlanLine(
                    app.fuel.engine.composition.FuelItem("r1", first.carbsGrams, first.sodiumMg, first.waterMl),
                    1.0
                )
            )
        )
        val state = base.copy(
            schedule = schedule.copy(intakes = listOf(reloaded)),
            restoredKeys = mapOf("r1" to "p2"),
            restoredFromSave = true
        )
        composeRule.setContent { FuelTheme { ScheduleContent(state, ScheduleActions()) } }
        composeRule.onAllNodes(
            SemanticsMatcher.expectValue(ShownProductIcon, ProductIcon.CAFFEINE),
            useUnmergedTree = true
        )
            .assertCountEquals(1)
    }

    @Test
    fun `totals count the drink taken continuously, not only the intakes`() {
        val state = TimelineFixtures.state()
        val schedule = state.schedule!!
        val drink = state.hydration!!
        composeRule.setContent { FuelTheme { ScheduleContent(state, ScheduleActions()) } }

        // Revue 030 : 1 000 mL de boisson bue en continu, jamais « 0 mL d'eau ».
        assertEquals(1_000.0, drink.totalMl, 1e-9)
        composeRule.onNodeWithText(
            text(
                R.string.schedule_totals,
                SessionFormat.number(schedule.carbsGrams + drink.carbsGrams),
                SessionFormat.number(schedule.waterMl + drink.totalMl),
                SessionFormat.number(schedule.sodiumMg + drink.sodiumMg)
            )
        ).assertExists()
        composeRule.onNodeWithText(
            text(
                R.string.schedule_totals_drink,
                SessionFormat.number(drink.totalMl),
                SessionFormat.number(drink.carbsGrams),
                SessionFormat.number(drink.sodiumMg)
            )
        ).assertExists()
        // Mêmes totaux que la comparaison au plan : aucun écart signalé.
        composeRule.onAllNodes(hasText(text(R.string.schedule_totals_below), substring = true)).assertCountEquals(0)
        composeRule.onAllNodes(hasText(text(R.string.schedule_totals_above), substring = true)).assertCountEquals(0)
    }

    @Test
    fun `the detail closes when the schedule changes`() {
        var current by mutableStateOf(TimelineFixtures.state())
        composeRule.setContent { FuelTheme { ScheduleContent(current, ScheduleActions()) } }
        val intake = current.schedule!!.intakes[1]
        composeRule.onNodeWithContentDescription(pointDescription(intake)).performClick()
        composeRule.onNodeWithText(text(R.string.timeline_detail_close)).assertExists()

        // Suppression faite ailleurs (ex. depuis la liste) : les prises sont renumérotées, le détail se referme.
        current = current.copy(
            schedule = (IntakeScheduler().remove(current.schedule!!, 1) as EngineResult.Success).value
        )
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText(text(R.string.timeline_detail_close))).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.timeline_hint)).assertExists()
    }

    @Test
    fun `touching a grouped point shows the detail of all its intakes`() {
        val base = TimelineFixtures.state()
        val schedule = base.schedule!!
        // Trois prises à 0:40, 0:41 et 0:42 : la 2e passe sur la rangée du haut, la 3e la rejoint (point « +1 »).
        val moved = schedule.intakes.mapIndexed { i, intake ->
            if (i in 1..2) intake.copy(atMinutes = schedule.intakes[0].atMinutes + i) else intake
        }
        val state = base.copy(schedule = schedule.copy(intakes = moved))
        val (_, second, third) = moved
        composeRule.setContent { FuelTheme { ScheduleContent(state, ScheduleActions()) } }

        val relative = ScheduleFormat.relative(second.atMinutes)
        val grouped = text(
            R.string.timeline_point_grouped,
            2,
            relative,
            ScheduleFormat.clock(start, second.atMinutes),
            second.label + " · " + third.label + drink
        )
        composeRule.onNodeWithContentDescription(grouped).assertWidthIsAtLeast(48.dp).performClick()
        listOf(second, third).forEach { intake ->
            composeRule.onNodeWithText(
                text(
                    R.string.timeline_detail_title,
                    ScheduleFormat.relative(intake.atMinutes),
                    ScheduleFormat.clock(start, intake.atMinutes),
                    intake.label + drink
                )
            ).assertExists()
        }
        // Le détail de la prise voisine (0:40, point à part) n'est pas mêlé au point regroupé.
        val first = moved.first()
        composeRule.onAllNodes(
            hasText(
                text(
                    R.string.timeline_detail_title,
                    ScheduleFormat.relative(first.atMinutes),
                    ScheduleFormat.clock(start, first.atMinutes),
                    first.label + drink
                )
            )
        ).assertCountEquals(0)
    }

    /**
     * BUG-034 : « Ajouter une prise », « Recalculer les horaires » et « Déplacer » depuis la liste renumérotent
     * les prises ; le détail ouvert sur la frise se referme au lieu de montrer une autre prise.
     */
    @Test
    fun `adding, recalculating or moving from the list closes the detail`() {
        val scheduler = IntakeScheduler()
        var current by mutableStateOf(TimelineFixtures.state())
        val changes = mapOf<String, (ScheduleUiState) -> ScheduleUiState>(
            "ajout à 0:30" to { s ->
                val gel = TimelineFixtures.gel.line.copy(quantity = 1.0)
                s.copy(schedule = (scheduler.add(s.schedule!!, 30.0, listOf(gel)) as EngineResult.Success).value)
            },
            "recalcul toutes les 30 min" to { s ->
                val solids = s.lines.filter { it.drinkVolumeMl == null }
                val names = s.lines.associate { it.key to it.snapshot.name }
                val schedule = scheduler.schedule(solids.map { it.line }, 180.0, names, 30.0) as EngineResult.Success
                s.copy(schedule = schedule.value)
            },
            "déplacement de la 1re prise à 1:50" to { s ->
                s.copy(schedule = (scheduler.move(s.schedule!!, 1, 110.0) as EngineResult.Success).value)
            }
        )
        composeRule.setContent {
            FuelTheme {
                ScheduleContent(
                    current,
                    ScheduleActions(onMove = { index, minutes ->
                        current = current.copy(
                            schedule = (
                                scheduler.move(current.schedule!!, index, minutes.toDouble())
                                    as EngineResult.Success
                                ).value
                        )
                        true
                    })
                )
            }
        }
        changes.forEach { (case, change) ->
            val intake = current.schedule!!.intakes[1]
            composeRule.onNodeWithContentDescription(pointDescription(intake)).performClick()
            composeRule.onNodeWithText(text(R.string.timeline_detail_close)).assertExists()
            current = change(current)
            composeRule.waitForIdle()
            assertEquals(
                case,
                0,
                composeRule.onAllNodes(hasText(text(R.string.timeline_detail_close))).fetchSemanticsNodes().size
            )
            composeRule.onNodeWithText(text(R.string.timeline_hint)).assertExists()
        }
    }
}
