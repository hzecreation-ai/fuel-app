package app.fuel.feature.home

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import app.fuel.R
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LightPalette
import java.time.Clock
import java.time.Instant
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
 * QA ticket 063 (CA6) : haut de l'accueil à 360 dp, rendu natif (mesure réelle du texte), police 100 % et 200 %,
 * clair et sombre. Pour chaque variante du bloc héros (prête, ravito, horaires à recalculer, Intervals.icu à compléter,
 * en pause, aucune séance, trail long avec autres séances) : aucun mot coupé, aucun texte rogné, aucune cible < 48 dp,
 * rien hors de l'écran. Contrastes AA des couples de couleurs propres à l'écran.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi")
class HomeHeroQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val zone = ZoneId.of("Europe/Paris")

    /** Mardi 1er décembre 2026, 11:18. */
    private val clock = Clock.fixed(Instant.parse("2026-12-01T10:18:00Z"), zone)
    private val tomorrow = Instant.parse("2026-12-02T07:30:00Z").toEpochMilli()

    private fun planned(
        id: Long = 5,
        hasPlan: Boolean = false,
        hasSchedule: Boolean = false,
        outdated: Boolean = false,
        sport: Sport = Sport.CYCLING,
        start: Long = tomorrow,
        durationMin: Int = 150,
        name: String = LONG_NAME
    ) = plannedFixture(id).let {
        it.copy(
            session = it.session.copy(
                plannedStartAt = start,
                durationMin = durationMin,
                sport = sport,
                originName = name,
                targetCarbsGph = 120.0,
                targetWaterMlph = 1_000.0,
                targetSodiumMgph = 1_500.0
            ),
            hasPlan = hasPlan,
            hasSchedule = hasSchedule,
            intakeCount = if (hasSchedule) 12 else 0,
            scheduleOutdated = outdated
        )
    }

    private fun intervals() = UpcomingItem(
        PlannedWorkout(
            id = "w1",
            name = "Seuil 3 × 10 min avec récupérations longues en côte",
            category = "WORKOUT",
            typeLabel = null,
            sport = null,
            start = LocalDateTime.of(2026, 12, 1, 18, 0),
            durationMinutes = null,
            intensityFactor = null,
            level = null,
            ftpWatts = null,
            plannedWorkJoules = null,
            distanceKm = null,
            trainingLoad = null,
            carbsPerHour = null,
            missing = emptySet(),
            startTimeDefaulted = false
        ),
        savedSessionId = null,
        needsInput = true
    )

    private enum class Variant { READY, COMPOSE, OUTDATED, INTERVALS, PAUSED, EMPTY, TRAIL_OTHERS }

    private var current by mutableStateOf<Pair<Variant, Boolean>?>(null)

    /** Une seule composition par test : la variante change par un état (setContent n'accepte qu'un appel). */
    private fun show(variant: Variant, dark: Boolean) {
        val first = current == null
        current = variant to dark
        if (first) composeRule.setContent { current?.let { (v, d) -> Screen(v, d) } }
        composeRule.waitForIdle()
    }

    @Composable
    private fun Screen(variant: Variant, dark: Boolean) {
        val plannedList = when (variant) {
            Variant.READY -> listOf(planned(hasPlan = true, hasSchedule = true))

            Variant.COMPOSE -> listOf(planned())

            Variant.OUTDATED -> listOf(planned(hasPlan = true, outdated = true))

            Variant.TRAIL_OTHERS -> listOf(
                // Samedi : « Samedi à 06:00, tu cours 10 h 30 en trail. » + « Et 2 autres séances samedi ».
                planned(id = 1, sport = Sport.TRAIL, start = saturday(5), durationMin = 630),
                planned(id = 2, start = saturday(14)),
                planned(id = 3, start = saturday(17))
            )

            else -> emptyList()
        }
        val upcoming = if (variant == Variant.INTERVALS) {
            UpcomingUi(available = true, connected = true, loaded = true, items = listOf(intervals()))
        } else {
            UpcomingUi()
        }
        val active = if (variant == Variant.PAUSED) {
            LiveFixtures.session(status = SessionStatus.PAUSED, pausedAt = 0L).copy(originName = LONG_NAME)
        } else {
            null
        }
        FuelTheme(darkTheme = dark) {
            HomeScreen(
                planned = plannedList,
                upcoming = upcoming,
                active = active,
                today = LocalDateTime.ofInstant(clock.instant(), zone).toLocalDate(),
                clock = clock,
                onNewSession = {}
            )
        }
    }

    private fun saturday(hourUtc: Int) = Instant.parse("2026-12-05T%02d:00:00Z".format(hourUtc)).toEpochMilli()

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    /** Défauts de lisibilité de l'écran affiché : mots coupés, textes rognés, cibles trop petites, hors écran. */
    private fun defects(): List<String> {
        val root = composeRule.onAllNodes(isRoot()).fetchSemanticsNodes().first()
        val roots = composeRule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        val density = composeRule.density.density
        val screen: Rect = root.boundsInRoot
        val found = mutableListOf<String>()
        // Périmètre du 063 : le titre et le bloc héros ; la liste « Cette semaine » est vérifiée par le 064.
        val upcomingTitle = text(R.string.home_sessions_title)
        val limit = roots.first().let(::nodes).firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == upcomingTitle } == true
        }?.boundsInRoot?.top ?: Float.MAX_VALUE
        for (node in roots.flatMap(::nodes)) {
            if (node.root == roots.first().root && node.boundsInRoot.top >= limit) continue
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: continue
            val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: continue
            val results = mutableListOf<TextLayoutResult>()
            action(results)
            val layout = results.firstOrNull() ?: continue
            val raw = layout.layoutInput.text.text
            // Texte rogné : largeur dépassée, ligne en « … », ou fin du texte non affichée (maxLines atteint).
            val last = layout.lineCount - 1
            val ellipsized = (0..last).any { layout.isLineEllipsized(it) }
            // didOverflowWidth n’est pas fiable ici (largeur de paragraphe = contrainte) : on compare chaque ligne.
            val wide = (0..last).any { layout.getLineRight(it) - layout.getLineLeft(it) > layout.size.width + 1f }
            if (wide || ellipsized || layout.getLineEnd(last, visibleEnd = true) < raw.trimEnd().length) {
                found += "rogné : « $label »"
            }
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
            if (node.root == root.root && node.boundsInRoot.top >= limit) continue
            // Zone tactile réelle (IconButton : 40 dp dessinés, 48 dp touchables).
            val w = node.touchBoundsInRoot.width / density
            val h = node.touchBoundsInRoot.height / density
            if (w < 47.5f || h < 47.5f) {
                val name = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                    ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
                found += "cible ${"%.0f".format(w)}×${"%.0f".format(h)} dp : $name"
            }
        }
        return found
    }

    private fun check(variant: Variant, dark: Boolean) {
        show(variant, dark)
        assertEquals("$variant ${if (dark) "sombre" else "clair"}", emptyList<String>(), defects())
    }

    @Test
    fun `at 100 percent every variant reads whole on 360 dp, light and dark`() {
        Variant.entries.forEach { check(it, dark = false) }
        Variant.entries.forEach { check(it, dark = true) }
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent every variant reads whole on 360 dp, light`() {
        Variant.entries.forEach { check(it, dark = false) }
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent every variant reads whole on 360 dp, dark`() {
        Variant.entries.forEach { check(it, dark = true) }
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `at 200 percent the menu still opens and its items are 48 dp`() {
        show(Variant.COMPOSE, dark = false)
        composeRule.onNodeWithContentDescription(
            text(R.string.home_hero_more_for, ""),
            substring = true
        ).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.session_edit)).assertExists()
        composeRule.onNodeWithText(text(R.string.session_delete_confirm)).assertExists()
        assertEquals(emptyList<String>(), defects())
    }

    @Test
    fun `colors of the headline, the hero and the amber banner reach AA in light and dark`() {
        for ((mode, p) in listOf("clair" to LightPalette, "sombre" to DarkPalette)) {
            val pairs = listOf(
                "titre ligne 1 / fond" to (p.accentText to p.background),
                "titre ligne 2 / fond" to (p.onSurface to p.background),
                "« Et 1 autre séance » / fond" to (p.onSurfaceVariant to p.background),
                "sous-titre / carte" to (p.onSurfaceVariant to p.surfaceContainer),
                "sous-titre / haut du dégradé" to (p.onSurfaceVariant to p.surfaceContainerHigh),
                "nom / carte" to (p.onSurface to p.surfaceContainer),
                "bandeau ambre" to (p.onTertiaryContainer to p.tertiaryContainer),
                "« Supprimer » / menu" to (p.error to p.surfaceContainerHigh),
                "rafraîchir / fond" to (p.accentText to p.background)
            )
            pairs.forEach { (what, colors) ->
                val ratio = contrast(colors.first, colors.second)
                assertTrue("$mode, $what : $ratio < 4,5", ratio >= AA_TEXT)
            }
            // Icône du sport (élément graphique) : 3:1.
            val icon = contrast(p.onContainerAccent, p.primaryContainer)
            assertTrue("$mode, icône du sport : $icon < 3", icon >= AA_GRAPHIC)
        }
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }

    private companion object {
        const val LONG_NAME = "Sortie longue des cols du Galibier et du Télégraphe"
        const val AA_TEXT = 4.5
        const val AA_GRAPHIC = 3.0
    }
}
