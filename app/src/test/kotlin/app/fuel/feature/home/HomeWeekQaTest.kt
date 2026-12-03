package app.fuel.feature.home

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import app.fuel.R
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.engine.IntensityLevel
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
 * QA ticket 064 (revue + QA du 02/12/2026) : « Cette semaine » et « Tout voir » à 360 dp, rendu natif (mesure réelle
 * du texte), police 100 % et 200 %, clair et sombre ; toutes les variantes de ligne (appli : à composer, horaires à
 * caler, à recalculer, prête avec « lecture » ; Intervals.icu : terminée, enregistrée, à compléter, course, profil,
 * sans heure, à minuit, sans sport ni durée, nom très long) et les états (hors ligne, sans clé, premier chargement).
 * Plus : suppression confirmée depuis le menu « ⋮ » d'une ligne, menu sans « Caler les horaires » tant qu'il n'y a pas
 * de ravito, heure inconnue (BUG-115) jamais affichée dans la liste.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h4000dp-xxhdpi")
class HomeWeekQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    // BUG-191 : fuseau du JVM, celui où l'appli écrit les dates (verts à Paris, en UTC comme à Tokyo).
    private val zone: ZoneId = ZoneId.systemDefault()

    /** Mercredi 2 décembre 2026, 06:00. */
    private val today: LocalDate = LocalDate.of(2026, 12, 2)
    private val clock: Clock = Clock.fixed(today.atTime(6, 0).atZone(zone).toInstant(), zone)

    private fun session(id: Long, start: LocalDateTime, sport: Sport, minutes: Int, name: String?) = SessionEntity(
        id = id,
        sport = sport,
        plannedStartAt = start.atZone(zone).toInstant().toEpochMilli(),
        durationMin = minutes,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.TEMPO,
        status = SessionStatus.PLANNED,
        origin = if (name != null) SessionOrigin.INTERVALS else SessionOrigin.MANUAL,
        originExternalId = name?.let { "x$id" },
        originName = name,
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 75.0,
        targetCarbsTotalG = 188.0,
        targetWaterMlph = 600.0,
        targetSodiumMgph = 500.0,
        calcDetailsJson = "{}"
    )

    private val planned = listOf(
        // Héros (aujourd'hui 18:00).
        PlannedSession(session(1, today.atTime(18, 0), Sport.CYCLING, 90, "Sortie tempo"), hasPlan = true),
        // Prête : « lecture » + « ⋮ » à droite (la colonne de texte la plus étroite).
        PlannedSession(
            session(2, today.atTime(19, 30), Sport.TRAIL, 630, LONG_NAME),
            hasPlan = true,
            hasSchedule = true,
            intakeCount = 12
        ),
        PlannedSession(session(3, today.plusDays(2).atTime(12, 15), Sport.RUNNING, 75, null), hasPlan = false),
        PlannedSession(session(4, today.plusDays(3).atTime(9, 0), Sport.CYCLING, 180, null), hasPlan = true),
        PlannedSession(
            session(5, today.plusDays(3).atTime(14, 0), Sport.RUNNING, 45, "Fractionné sur piste"),
            hasPlan = true,
            scheduleOutdated = true
        )
    )

    private fun workout(
        id: String,
        name: String?,
        start: LocalDateTime?,
        sport: Sport?,
        minutes: Int?,
        category: String = "WORKOUT",
        defaulted: Boolean = false,
        segments: List<WorkoutSegment> = emptyList(),
        typeLabel: String? = null
    ) = PlannedWorkout(
        id, name, category, typeLabel, sport, start, minutes, null, null, null, null, null, null, null,
        emptySet(), segments = segments, startTimeDefaulted = defaulted
    )

    private val steps = listOf(
        WorkoutSegment(900.0, 60.0, 60.0),
        WorkoutSegment(600.0, 95.0, 95.0),
        WorkoutSegment(300.0, 60.0, 60.0),
        WorkoutSegment(600.0, 130.0, 130.0)
    )

    private val items = listOf(
        UpcomingItem(
            workout("d", "Footing", today.atTime(6, 30).minusHours(1), Sport.RUNNING, 45),
            savedSessionId = 99,
            needsInput = false,
            done = true
        ),
        UpcomingItem(
            workout("a", "Seuil 2 × 10 min", today.plusDays(1).atTime(18, 30), Sport.CYCLING, 60, segments = steps),
            savedSessionId = null,
            needsInput = false
        ),
        UpcomingItem(
            workout("s", "Sortie enregistrée", today.plusDays(1).atTime(7, 0), Sport.CYCLING, 120),
            savedSessionId = 98,
            needsInput = false
        ),
        UpcomingItem(
            workout("b", LONG_NAME, today.plusDays(3).atTime(9, 0), Sport.CYCLING, 300, defaulted = true),
            savedSessionId = null,
            needsInput = true
        ),
        UpcomingItem(
            workout("m", "Rando de minuit", today.plusDays(4).atTime(0, 0), Sport.TRAIL, 240),
            savedSessionId = null,
            needsInput = false
        ),
        UpcomingItem(
            workout("c", "Trail des crêtes", today.plusDays(4).atTime(9, 0), Sport.TRAIL, 180, category = "RACE_A"),
            savedSessionId = null,
            needsInput = false
        ),
        UpcomingItem(
            workout(
                "x",
                null,
                today.plusDays(4).atTime(17, 0),
                null,
                null,
                typeLabel = "Musculation au poids du corps"
            ),
            savedSessionId = null,
            needsInput = true
        ),
        UpcomingItem(
            workout("v", VERY_LONG_NAME, today.plusDays(5).atTime(8, 0), Sport.CYCLING, 600),
            savedSessionId = null,
            needsInput = false
        )
    )

    private val loaded = UpcomingUi(
        available = true,
        connected = true,
        loaded = true,
        items = items,
        lastUpdateMillis = clock.millis()
    )

    private enum class Variant { WEEK, OFFLINE, NO_KEY, LOADING, SEE_ALL }

    private var current by mutableStateOf<Pair<Variant, Boolean>?>(null)

    private fun show(variant: Variant, dark: Boolean) {
        val first = current == null
        current = variant to dark
        if (first) composeRule.setContent { current?.let { (v, d) -> Screen(v, d) } }
        composeRule.waitForIdle()
    }

    @Composable
    private fun Screen(variant: Variant, dark: Boolean) {
        FuelTheme(darkTheme = dark) {
            when (variant) {
                Variant.SEE_ALL -> UpcomingDaysHost(loaded, today, onOpen = {})

                else -> HomeScreen(
                    planned = planned,
                    upcoming = when (variant) {
                        Variant.OFFLINE -> loaded.copy(error = UpcomingError.OFFLINE)
                        Variant.NO_KEY -> UpcomingUi(available = true, connected = false)
                        Variant.LOADING -> UpcomingUi(available = true, connected = true, loading = true)
                        else -> loaded
                    },
                    today = today,
                    clock = clock,
                    onNewSession = {},
                    onStartSession = {}
                )
            }
        }
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    /**
     * Défauts de l'écran sous « Cette semaine » (ou de « Tout voir ») : mots coupés, textes rognés (sauf « … » sur un
     * nom de séance, CA6), cibles < 48 dp, hors écran, titre de section collé à « Tout voir ».
     */
    private fun defects(variant: Variant): List<String> {
        val roots = composeRule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        val main = roots.first()
        val density = composeRule.density.density
        val screen: Rect = main.boundsInRoot
        val found = mutableListOf<String>()
        val weekTitle = text(R.string.home_sessions_title)
        val all = roots.flatMap(::nodes)
        val limit = if (variant == Variant.SEE_ALL) {
            Float.MIN_VALUE
        } else {
            all.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == weekTitle } == true
            }?.boundsInRoot?.top ?: 0f
        }
        val names = setOf(LONG_NAME, VERY_LONG_NAME)
        for (node in all) {
            if (node.root == main.root && node.boundsInRoot.top < limit) continue
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: continue
            val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: continue
            val results = mutableListOf<TextLayoutResult>()
            action(results)
            val layout = results.firstOrNull() ?: continue
            val raw = layout.layoutInput.text.text
            val last = layout.lineCount - 1
            val ellipsized = (0..last).any { layout.isLineEllipsized(it) }
            val wide = (0..last).any { layout.getLineRight(it) - layout.getLineLeft(it) > layout.size.width + 1f }
            val cut = layout.getLineEnd(last, visibleEnd = true) < raw.trimEnd().length
            if (wide || ((ellipsized || cut) && raw !in names)) found += "rogné : « $label »"
            if ((ellipsized || cut) && raw in names && layout.lineCount < 2) found += "nom en 1 ligne : « $label »"
            for (line in 0 until layout.lineCount - 1) {
                val end = layout.getLineEnd(line)
                if (end in 1 until raw.length && raw[end - 1].isLetterOrDigit() && raw[end].isLetterOrDigit()) {
                    found += "mot coupé : « ${raw.substring(0, end)}|${raw.substring(end)} »"
                }
            }
            val b = node.boundsInRoot
            if (b.right > screen.right + 1 || b.left < screen.left - 1) found += "hors écran : « $label » $b"
        }
        for (node in composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
            if (node.root == main.root && node.boundsInRoot.top < limit) continue
            val w = node.touchBoundsInRoot.width / density
            val h = node.touchBoundsInRoot.height / density
            if (w < 47.5f || h < 47.5f) {
                val name = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                    ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
                found += "cible ${"%.0f".format(w)}×${"%.0f".format(h)} dp : $name"
            }
        }
        // Ticket 082 : « Tout voir » retiré (CA9) ; plus de lien à côté du titre « Mes séances ».
        if (variant != Variant.SEE_ALL) {
            composeRule.onNodeWithText("Tout voir").assertDoesNotExist()
        }
        return found
    }

    private fun check(variant: Variant, dark: Boolean) {
        show(variant, dark)
        val mode = if (dark) "sombre" else "clair"
        if (variant != Variant.WEEK) {
            assertEquals("$variant $mode", emptyList<String>(), defects(variant))
            return
        }
        // Ticket 082 : la liste ne montre que le jour choisi ; chaque jour qui a des séances est vérifié.
        (0L..5L).map(today::plusDays).forEach { day ->
            composeRule.selectHomeDay(day, today)
            assertEquals("$variant $day $mode", emptyList<String>(), defects(variant))
        }
        composeRule.selectHomeDay(today, today)
    }

    @Test
    fun `at 100 percent every row and state reads whole on 360 dp, light and dark`() {
        Variant.entries.forEach { check(it, dark = false) }
        Variant.entries.forEach { check(it, dark = true) }
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent every row and state reads whole on 360 dp, light`() {
        Variant.entries.forEach { check(it, dark = false) }
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent every row and state reads whole on 360 dp, dark`() {
        Variant.entries.forEach { check(it, dark = true) }
    }

    /**
     * Les textes des lignes sont hors de l'arbre sémantique (ligne lue d'un seul tenant) : contrôle à l'œil des
     * variantes extrêmes. Avec `FUEL_CAPTURES_DIR`, enregistre `064-qa-<variante>-<police>.png` (360 dp, clair).
     */
    @Test
    @Config(fontScale = 2.0f)
    fun `captures of the extreme rows for a visual check`() {
        val dir = System.getenv("FUEL_CAPTURES_DIR") ?: return
        listOf(Variant.WEEK, Variant.SEE_ALL).forEach { variant ->
            show(variant, dark = false)
            val view = composeRule.activity.window.decorView
            val bitmap = android.graphics.Bitmap.createBitmap(
                view.width,
                view.height,
                android.graphics.Bitmap.Config.ARGB_8888
            )
            view.draw(android.graphics.Canvas(bitmap))
            java.io.File(dir, "064-qa-${variant.name.lowercase()}-200.png").also { it.parentFile?.mkdirs() }
                .outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun `BUG-115 a session at midnight comes after the known times of its day in the list`() {
        show(Variant.WEEK, dark = false)
        composeRule.selectHomeDay(today.plusDays(4), today)
        // Lignes lues d'un seul tenant (textes visibles hors de l'arbre sémantique) : on compare leurs positions.
        // Dimanche 6 : « Rando de minuit » (00:00 pile = heure inconnue) après le trail de 09:00 et la séance de 17:00.
        fun top(name: String) =
            composeRule.onNodeWithContentDescription(name, substring = true).fetchSemanticsNode().boundsInRoot.top
        val trail = top("Trail des crêtes")
        val midnight = top("Rando de minuit")
        assertTrue("minuit ($midnight) doit suivre le trail de 09:00 ($trail)", midnight > trail)
        assertTrue(midnight > top("Musculation au poids du corps"))
    }
}

/**
 * Menu « ⋮ » d'une ligne de l'appli (QA 064) : la suppression n'a lieu qu'après confirmation (023), « Annuler » ne
 * supprime rien, et « Caler les horaires » n'est proposé qu'une fois le ravito composé (ancien bouton désactivé).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp")
class HomeWeekRowMenuQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    // BUG-191 : fuseau du JVM, celui où l'appli écrit les dates (verts à Paris, en UTC comme à Tokyo).
    private val zone: ZoneId = ZoneId.systemDefault()
    private val today: LocalDate = LocalDate.of(2026, 12, 2)
    private val clock: Clock = Clock.fixed(today.atTime(6, 0).atZone(zone).toInstant(), zone)

    private fun app(id: Long, day: LocalDate, hour: Int, name: String, hasPlan: Boolean = false) =
        plannedFixture(id).let {
            it.copy(
                session = it.session.copy(
                    plannedStartAt = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli(),
                    originName = name
                ),
                hasPlan = hasPlan
            )
        }

    private val deleted = mutableListOf<Long>()

    private fun show(planned: List<PlannedSession>) {
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = planned,
                    today = today,
                    clock = clock,
                    onDeleteSession = { deleted += it }
                )
            }
        }
    }

    /** Menu de la ligne du jeudi 3 décembre (le bloc héros a le sien). */
    private fun openRowMenu() {
        // Ticket 082 : la liste ne montre que le jour choisi.
        composeRule.selectHomeDay(today.plusDays(1), today)
        val menu = hasContentDescription(text(R.string.home_hero_more_for, "").trimEnd(), substring = true) and
            hasContentDescription("3 déc.", substring = true)
        composeRule.onNode(menu).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `delete from a row menu asks first, cancel keeps it, confirm deletes that session only`() {
        show(listOf(app(1, today, 18, "Héros"), app(2, today.plusDays(1), 7, "Footing jeudi")))

        openRowMenu()
        composeRule.onNodeWithText(text(R.string.session_delete_confirm)).performClick()
        composeRule.onNodeWithText(text(R.string.session_delete_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.session_edit_cancel)).performClick()
        assertEquals(emptyList<Long>(), deleted)

        openRowMenu()
        composeRule.onNodeWithText(text(R.string.session_delete_confirm)).performClick()
        composeRule.onNodeWithText(text(R.string.session_delete_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.session_delete_confirm)).performClick()
        assertEquals(listOf(2L), deleted)
    }

    @Test
    fun `without a ravito the row menu does not offer to set the times`() {
        show(listOf(app(1, today, 18, "Héros"), app(2, today.plusDays(1), 7, "Footing jeudi", hasPlan = false)))

        openRowMenu()
        composeRule.onNodeWithText(text(R.string.session_edit)).assertExists()
        composeRule.onNodeWithText(text(R.string.home_hero_schedule)).assertDoesNotExist()
    }

    @Test
    fun `tapping today whose only session is the hero marks the day`() {
        show(listOf(app(1, today, 18, "Héros")))
        composeRule.onNodeWithContentDescription(text(R.string.kit_week_today, "mercredi 2 décembre, 1 séance"))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(text(R.string.kit_week_today, "mercredi 2 décembre, 1 séance"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
    }
}

private const val LONG_NAME = "Sortie longue des cols du Galibier et du Télégraphe"
private const val VERY_LONG_NAME =
    "Brevet de 300 km : Galibier, Télégraphe, Croix-de-Fer, Glandon, Madeleine et retour par la vallée de la " +
        "Maurienne avec ravitaillements prévus à chaque col et contrôle à Saint-Jean"
