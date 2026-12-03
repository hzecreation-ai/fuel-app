package app.fuel.feature.home

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.domain.savedIntervalsSessions
import app.fuel.engine.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.intervals.WorkoutSegment
import app.fuel.repository.UpcomingError
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA de BUG-137 et BUG-139 (§67 de `docs/tests.md`) : correspondance séance enregistrée ↔ événement Intervals.icu dans
 * les cas limites (événement supprimé, deux séances liées au même événement, hors ligne avec ou sans liste, événement
 * lié à une séance absente de la semaine) et bouton « Démarrer » à 200 % sur 360 dp.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class HomeWeekRowsFixQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val zone: ZoneId = ZoneId.systemDefault()
    private val today: LocalDate = LocalDate.of(2026, 12, 2)
    private val clock: Clock = Clock.fixed(today.atTime(6, 0).atZone(zone).toInstant(), zone)

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun ms(at: LocalDateTime) = at.atZone(zone).toInstant().toEpochMilli()

    private val steps = listOf(
        WorkoutSegment(900.0, 60.0, 60.0),
        WorkoutSegment(600.0, 105.0, 105.0),
        WorkoutSegment(600.0, 55.0, 55.0)
    )
    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0)

    private val hero = plannedFixture(1).let {
        it.copy(session = it.session.copy(plannedStartAt = ms(today.atTime(18, 0)), originName = "Héros du jour"))
    }

    /** Séance [id] enregistrée depuis l'événement « e2 », [days] jours après aujourd'hui, 07:00. */
    private fun saved(id: Long, name: String, days: Long = 1, ready: Boolean = false) = plannedFixture(id).let {
        it.copy(
            session = it.session.copy(
                plannedStartAt = ms(today.plusDays(days).atTime(7, 0)),
                origin = SessionOrigin.INTERVALS,
                originExternalId = "e2",
                originName = name
            ),
            hasPlan = ready,
            hasSchedule = ready,
            plan = if (ready) listOf(PlanPreviewItem("p1", gel, 2.0)) else emptyList()
        )
    }

    private fun event(savedId: Long?, segments: List<WorkoutSegment> = steps, id: String = "e2") = UpcomingItem(
        PlannedWorkout(
            id, "Événement $id", "WORKOUT", null, Sport.CYCLING,
            today.plusDays(1).atTime(7, 0), 55, null, null, null, null, null, null, null, emptySet(),
            segments = segments
        ),
        savedSessionId = savedId,
        needsInput = false
    )

    private fun show(planned: List<PlannedSession>, upcoming: UpcomingUi, fontScale: Float = 1f) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme(darkTheme = false) {
                    HomeScreen(planned = planned, upcoming = upcoming, today = today, clock = clock)
                }
            }
        }
        // Ticket 082 : la liste ne montre que le jour choisi ; les séances vérifiées sont demain.
        composeRule.selectHomeDay(today.plusDays(1), today)
    }

    // Nœud du graphique seul (la ligne Intervals.icu reprend aussi « profil … » dans sa propre description).
    private val profile = hasContentDescription("profil zone 2, jusqu'à zone 5")

    private fun row(name: String) = hasContentDescription(name, substring = true)

    @Test
    fun `event deleted from Intervals - the saved session row stays, without profile`() {
        // La liste reçue ne contient plus l'événement « e2 » : seule une autre séance Intervals.icu non enregistrée.
        show(
            listOf(hero, saved(2, "Endurance enregistrée")),
            UpcomingUi(available = true, connected = true, loaded = true, items = listOf(event(null, id = "e9")))
        )

        composeRule.onAllNodes(row("Endurance enregistrée")).assertCountEquals(1)
        // Un seul profil : celui de l'événement e9 (ligne Intervals.icu), aucun sur la séance enregistrée.
        composeRule.onAllNodes(profile, useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `two saved sessions linked to the same event - only the one the event points to gets the profile`() {
        // savedIntervalsSessions garde la plus récente (id le plus grand) : l'événement pointe vers la séance 3.
        assertEquals(mapOf(3L to steps), stepsBySavedSession(listOf(event(3))))
        show(
            listOf(hero, saved(2, "Ancienne copie", days = 1), saved(3, "Nouvelle copie", days = 1)),
            UpcomingUi(available = true, connected = true, loaded = true, items = listOf(event(3)))
        )

        composeRule.onAllNodes(row("Ancienne copie")).assertCountEquals(1)
        composeRule.onAllNodes(row("Nouvelle copie")).assertCountEquals(1)
        // Pas de doublon de l'événement, un seul profil (limite connue : l'ancienne copie n'en a pas).
        composeRule.onAllNodes(row("Événement e2")).assertCountEquals(0)
        composeRule.onAllNodes(profile, useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `offline with a list already received - the profile stays`() {
        show(
            listOf(hero, saved(2, "Endurance enregistrée")),
            UpcomingUi(
                available = true,
                connected = true,
                loaded = true,
                items = listOf(event(2)),
                error = UpcomingError.OFFLINE,
                lastUpdateMillis = ms(today.atTime(5, 0))
            )
        )

        composeRule.onAllNodes(profile, useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNode(profile, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `offline without any list - the saved session row stays, without profile, nothing crashes`() {
        show(
            listOf(hero, saved(2, "Endurance enregistrée")),
            UpcomingUi(available = true, connected = true, loaded = false, error = UpcomingError.OFFLINE)
        )

        composeRule.onAllNodes(row("Endurance enregistrée")).assertCountEquals(1)
        composeRule.onAllNodes(profile, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `not connected - no list, no profile on the saved session`() {
        show(listOf(hero, saved(2, "Endurance enregistrée")), UpcomingUi(available = true, connected = false))

        composeRule.onAllNodes(row("Endurance enregistrée")).assertCountEquals(1)
        composeRule.onAllNodes(profile, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `event linked to a session that is not in the week - no profile lost, no extra row`() {
        // Séance liée terminée ou hors de la liste : l'événement reste une ligne Intervals.icu avec son profil.
        show(
            listOf(hero),
            UpcomingUi(available = true, connected = true, loaded = true, items = listOf(event(42)))
        )

        composeRule.onAllNodes(row("Événement e2")).assertCountEquals(1)
        composeRule.onAllNodes(profile, useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `the saved session in the hero block - its event is not repeated and no profile is invented`() {
        val heroSaved = saved(2, "Endurance du jour", days = 0).let {
            it.copy(session = it.session.copy(plannedStartAt = ms(today.atTime(7, 0))))
        }
        show(
            listOf(heroSaved),
            UpcomingUi(available = true, connected = true, loaded = true, items = listOf(event(2)))
        )

        // Bloc héros sans profil (hors périmètre du constat) ; l'événement n'est pas répété en ligne.
        composeRule.onAllNodes(row("Événement e2")).assertCountEquals(0)
        composeRule.onAllNodes(profile, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `steps mapping keeps the first event when two events point to the same session`() {
        val first = event(2, steps, id = "e2")
        val second = event(2, steps.take(1), id = "e3")
        assertEquals(mapOf(2L to steps), stepsBySavedSession(listOf(first, second)))
        // Un événement sans étapes avant un événement avec étapes : on garde celui qui en a.
        assertEquals(mapOf(2L to steps), stepsBySavedSession(listOf(event(2, emptyList(), id = "e4"), first)))
    }

    @Test
    fun `at 200 percent on 360 dp a ready row keeps its 48 dp triangle and its profile inside the screen`() {
        show(
            listOf(hero, saved(2, "Endurance + Strides 55min", ready = true)),
            UpcomingUi(available = true, connected = true, loaded = true, items = listOf(event(2))),
            fontScale = 2f
        )

        val start = hasContentDescription(text(R.string.schedule_start), substring = true)
        val button = composeRule.onNode(start).performScrollTo().assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val bounds = button.fetchSemanticsNode().boundsInRoot
        assertTrue("bouton hors de l'écran : $bounds", bounds.right <= root.right && bounds.left >= root.left)
        val chart = composeRule.onNode(profile, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        val chartBounds = chart.fetchSemanticsNode().boundsInRoot
        assertTrue("profil hors de l'écran : $chartBounds", chartBounds.right <= root.right)
    }

    @Test
    fun `the start label is unchanged - one per ready row, read with the session`() {
        show(
            listOf(hero, saved(2, "Endurance + Strides 55min", ready = true)),
            UpcomingUi(available = true, connected = true, loaded = true, items = listOf(event(2)))
        )
        val label = text(R.string.home_start_for, "")
        composeRule.onAllNodes(hasContentDescription(label.trim(), substring = true)).assertCountEquals(1)
    }
}
