package app.fuel.feature.fueling

import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.MultisportCalculator
import app.fuel.domain.MultisportOutcome
import app.fuel.domain.SessionForm
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.toSegments
import app.fuel.domain.toSessionEntity
import app.fuel.engine.Sport
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.TestScreens
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 085-d3 (maquette 085 § 4) : écran Horaires d'un triathlon, Compose sur Robolectric : titres exacts des cinq
 * sections, bornes, contenant de chaque segment, jamais « Carte accompagnateur », « Démarrer » une fois enregistrés
 * (ticket 085-e), refus d'une heure hors du segment (message sous le champ), vue Liste au-delà de 130 %.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TriathlonScheduleScreenTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val viewModels = ViewModelTracker()
    private val host = SessionForm(sport = Sport.CYCLING, startTimeText = "08:00")
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private lateinit var gel: ProductEntity

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun triathlon(): Long {
        val request =
            TriathlonForm().withFormat(TriathlonPreset.STANDARD, hasFtp = false).toRequest(host, UserProfile())!!
        val calculation = (MultisportCalculator().calculate(request) as MultisportOutcome.Success).calculation
        return runBlocking {
            val library = products.products.first()
            gel = library.first { it.builtInKey == "generic_gel_25g" }
            val drink = library.first { it.builtInKey == "generic_drink_500ml_60gpl" }
            sessions.createMultisport(
                calculation.toSessionEntity(0L, WeatherSource.NONE),
                calculation.toSegments(emptyMap()),
                items = listOf(
                    PlannedItem(gel, 3.0).copy(segmentPosition = MultisportLeg.BIKE.position),
                    PlannedItem(drink, 1.0).copy(segmentPosition = MultisportLeg.BIKE.position),
                    PlannedItem(gel, 2.0).copy(segmentPosition = MultisportLeg.RUN.position)
                )
            )
        }
    }

    private fun show(fontScale: Float = 1f): ScheduleViewModel {
        val id = triathlon()
        val vm = viewModels.track(ScheduleViewModel(id, sessions, inMemoryProfileRepository(), SavedStateHandle()))
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme {
                    ScheduleRoute(vm, onExit = {}, onStart = {}, onCompanionCard = {})
                }
            }
        }
        composeRule.waitFor { !vm.state.value.loading }
        return vm
    }

    private fun leg(vm: ScheduleViewModel, leg: MultisportLeg) = vm.state.value.triathlon!!.first { it.leg == leg }

    @Test
    fun `five sections with their exact titles, their clock times and the rule of each segment`() {
        val vm = show()
        val bikeInterval = leg(vm, MultisportLeg.BIKE).intervalValue!!
        val runInterval = leg(vm, MultisportLeg.RUN).intervalValue!!
        listOf(
            text(R.string.schedule_tri_section_nothing, "Natation"),
            text(R.string.schedule_tri_section_nothing, "T1"),
            text(R.string.schedule_tri_section_every, "Vélo", bikeInterval),
            text(R.string.schedule_tri_section_nothing, "T2"),
            text(R.string.schedule_tri_section_every, "Course", runInterval)
        ).forEach { title ->
            composeRule.onNode(hasText(title)).performScrollTo().assertIsDisplayed()
        }
        // Titres exacts de la maquette (avec le texte réel des ressources).
        composeRule.onAllNodesWithText("Natation · rien pendant").assertCountEquals(1)
        composeRule.onAllNodesWithText("T1 · rien pendant").assertCountEquals(1)
        composeRule.onAllNodesWithText("T2 · rien pendant").assertCountEquals(1)
        composeRule.onAllNodesWithText("Vélo · toutes les $bikeInterval\u00A0min").assertCountEquals(1)
        composeRule.onAllNodesWithText("Course · toutes les $runInterval\u00A0min").assertCountEquals(1)
        // Heures d'horloge : 08:00 – 08:xx pour la natation.
        val swim = leg(vm, MultisportLeg.SWIM).span
        val start = vm.state.value.session!!.plannedStartAt
        composeRule.onNodeWithText(
            text(
                R.string.schedule_tri_section_times,
                ScheduleFormat.clock(start, swim.startMinutes),
                ScheduleFormat.clock(start, swim.endMinutes)
            )
        ).assertExists()
        composeRule.onNodeWithText(text(R.string.schedule_tri_swim_text)).assertExists()
        // Bornes lues dans les réglages du segment : 15 min pour le vélo, 10 / 15 pour la course.
        val bike = leg(vm, MultisportLeg.BIKE).span
        composeRule.onNodeWithText(
            text(R.string.schedule_tri_bike_bounds, ScheduleFormat.clock(start, bike.startMinutes + 15.0), 15)
        ).assertExists()
        composeRule.onNodeWithText("Une prise reste possible jusqu'à la fin du vélo.", substring = true).assertExists()
        composeRule.onNodeWithText(text(R.string.schedule_tri_run_bounds, 10, 15)).assertExists()
    }

    @Test
    fun `bottle on the bike, flask on the run, no drink line in swim nor transitions`() {
        show()
        composeRule.onAllNodesWithText(
            text(R.string.schedule_tri_drink_title, text(R.string.container_bottle_name))
        ).assertCountEquals(1)
        composeRule.onAllNodesWithText(
            text(R.string.schedule_tri_drink_title, text(R.string.container_flask_name))
        ).assertCountEquals(1)
        // Deux lignes de boisson seulement (vélo, course).
        composeRule.onAllNodes(hasText(text(R.string.schedule_tri_drink_title, ""), substring = true))
            .assertCountEquals(2)
    }

    @Test
    fun `no companion card, Start once saved (085-e), the title counts all intakes`() {
        val vm = show()
        composeRule.onAllNodesWithText(text(R.string.schedule_start)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.schedule_companion_card)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.schedule_save)).assertExists()
        val count = vm.state.value.triathlon!!.sumOf { it.schedule?.intakes?.size ?: 0 }
        // Titre en phrase : « N prises sur … », N = somme des prises des sections.
        composeRule.onNodeWithText("$count prises sur", substring = true).assertExists()
        // Ticket 085-e : après l'enregistrement, « Démarrer la séance » comme une séance simple.
        composeRule.runOnIdle { vm.save() }
        composeRule.waitFor { !vm.state.value.saving && vm.state.value.hasSaved }
        composeRule.waitFor { vm.state.value.readyToStart }
        composeRule.onNodeWithText(text(R.string.schedule_start)).assertExists()
        composeRule.onAllNodesWithText(text(R.string.schedule_save)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.schedule_companion_card)).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = TestScreens.DIALOG_WITH_FIELD) // piège du dialogue à champ (BUG-198)
    fun `adding a bike intake outside the segment is refused under the field`() {
        val vm = show()
        val bike = leg(vm, MultisportLeg.BIKE)
        val count = bike.schedule!!.intakes.size
        val start = vm.state.value.session!!.plannedStartAt
        val addFor = text(R.string.schedule_tri_add_for, "Vélo")
        composeRule.onNode(hasContentDescription(addFor)).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        // 5 min après le départ du vélo : avant les premiers glucides.
        val minutes = bike.span.startMinutes.toInt() + 5
        composeRule.onNode(hasText(text(R.string.schedule_time_label))).performTextReplacement(minutes.toString())
        composeRule.onAllNodesWithText(text(R.string.schedule_confirm)).onFirst().performClick()
        val bounds = bike.bounds!!
        composeRule.onNodeWithText(
            text(
                R.string.schedule_tri_out_of_segment,
                ScheduleFormat.clock(start, bounds.start),
                ScheduleFormat.clock(start, bounds.endInclusive)
            )
        ).assertIsDisplayed()
        composeRule.runOnIdle { assert(leg(vm, MultisportLeg.BIKE).schedule!!.intakes.size == count) }
    }

    @Test
    fun `beyond 130 percent the list shows each segment's intakes with their time in the segment`() {
        val vm = show(fontScale = 1.5f)
        val bike = leg(vm, MultisportLeg.BIKE)
        val first = bike.schedule!!.intakes.first()
        val resources = RuntimeEnvironment.getApplication().resources
        val after = text(
            R.string.schedule_tri_after_segment,
            app.fuel.feature.session.SessionFormat.duration(resources, first.atMinutes),
            text(R.string.schedule_tri_leg_bike_lower)
        )
        composeRule.onAllNodes(hasContentDescription(after, substring = true)).onFirst().performScrollTo()
            .assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.timeline_list_only)).onFirst().assertExists()
    }
}
