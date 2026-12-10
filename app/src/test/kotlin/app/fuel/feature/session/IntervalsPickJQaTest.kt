package app.fuel.feature.session

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import app.fuel.R
import app.fuel.data.model.UserProfile
import app.fuel.domain.needsInput
import app.fuel.engine.Sport
import app.fuel.feature.home.UpcomingItem
import app.fuel.feature.home.UpcomingUi
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.repository.UpcomingError
import app.fuel.testing.WcagContrast
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LightPalette
import java.time.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 076 (revue + QA du 02/12/2026) : textes entiers à 200 % sur 360 dp (graphisme natif, vraie police)
 * pour la liste (noms longs, toutes les pastilles), ses états et la séance appliquée ; nombre et unité jamais
 * séparés ; cibles ≥ 48 dp ; contrastes AA de la séance appliquée (texte d'erreur, BUG-097) ; bouton FTP désactivé
 * pendant le calcul (BUG-054).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h3000dp-xxhdpi", fontScale = 2.0f)
class IntervalsPickJQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val today: LocalDate = LocalDate.of(2026, 12, 2)

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun workout(
        id: String,
        name: String?,
        day: Int,
        hour: Int,
        minutes: Int?,
        sport: Sport? = Sport.CYCLING,
        category: String = "WORKOUT",
        missing: Set<MissingField> = emptySet()
    ) = PlannedWorkout(
        id = id, name = name, category = category, typeLabel = null, sport = sport,
        start = today.plusDays(day.toLong()).atTime(hour, 0), durationMinutes = minutes, intensityFactor = null,
        level = null, ftpWatts = null, plannedWorkJoules = null, distanceKm = null, trainingLoad = null,
        carbsPerHour = null, missing = missing
    )

    /** Toutes les pastilles, noms très longs, séance sans nom, ultra de 26 h, minuit. */
    private val items = listOf(
        UpcomingItem(
            workout("1", "Sortie longue des cols du Vercors avec retour par Villard", 0, 18, 1_560),
            savedSessionId = 4L,
            needsInput = false
        ),
        UpcomingItem(workout("2", "Footing", 0, 7, 45, Sport.RUNNING), 5L, needsInput = false, done = true),
        UpcomingItem(
            workout(
                "3",
                "Ultra-Trail des Crêtes et des Lacs du Haut-Jura",
                3,
                5,
                null,
                Sport.TRAIL,
                "RACE_A",
                setOf(MissingField.DURATION, MissingField.INTENSITY)
            ),
            null,
            needsInput = true
        ),
        UpcomingItem(workout("4", null, 1, 0, 120, null), null, needsInput = false),
        UpcomingItem(workout("5", "Rando de minuit", 1, 0, 120, Sport.TRAIL), null, needsInput = false)
    )

    private val applied = workout(
        "6",
        "Sweet spot 3 × 15 avec relances en côte et retour au calme",
        2,
        9,
        null,
        missing = setOf(MissingField.DURATION, MissingField.INTENSITY)
    ).copy(ftpWatts = 250, carbsPerHour = 70)

    private fun show(dark: Boolean = false, content: @Composable () -> Unit) {
        composeRule.setContent { FuelTheme(darkTheme = dark) { Surface { content() } } }
        composeRule.waitForIdle()
    }

    @Composable
    private fun ListScreen(ui: UpcomingUi) =
        IntervalsListContent(ui, today, onPick = {}, onRetry = {}, onConnect = {}, onBack = {})

    /** Défauts de mise en page de chaque texte affiché (même règle que `ThemeJTextOverflowQaTest`). */
    private fun textDefects(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        return composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val value = layout.layoutInput.text.text
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: value
            buildList {
                val widest =
                    (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                if (widest > layout.size.width + 1f) add("« $label » : déborde en largeur")
                if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » : déborde en hauteur")
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » : tronqué (…)")
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end in 1 until value.length && value[end - 1].isLetterOrDigit() &&
                        value[end].isLetterOrDigit()
                    ) {
                        add("« $label » : coupé « ${value.substring(0, end)}|${value.substring(end)} »")
                    }
                    // Nombre et unité séparés par une espace insécable : jamais « 250 | W ».
                    val before = value.substring(0, end).trimEnd()
                    val after = value.substring(end).trimStart()
                    if (before.lastOrNull()?.isDigit() == true && UNITS.any { after.startsWith(it) }) {
                        add("« $label » : unité seule à la ligne « $before|$after »")
                    }
                }
            }
        }
    }

    private fun assertNoDefect(screen: String) {
        val defects = textDefects()
        assertTrue("$screen, textes abîmés à 200 % :\n" + defects.joinToString("\n"), defects.isEmpty())
    }

    /** Tout ce qui se touche fait au moins 48 dp de haut et de large. */
    private fun assertTargets(screen: String) {
        val small = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().mapNotNull { node ->
            val h = with(composeRule.density) { node.size.height.toDp() }
            val w = with(composeRule.density) { node.size.width.toDp() }
            val label = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString()
            if (h < FuelDimens.minTouchTarget || w < FuelDimens.minTouchTarget) "$label : $w × $h" else null
        }
        assertTrue("$screen, cibles < 48 dp :\n" + small.joinToString("\n"), small.isEmpty())
    }

    @Test
    fun `list at 200 percent keeps every text and pill whole, long names and every badge`() {
        show { ListScreen(UpcomingUi(available = true, connected = true, loaded = true, items = items)) }
        listOf(R.string.upcoming_badge_saved, R.string.upcoming_badge_done).forEach {
            composeRule.onNodeWithText(text(it), useUnmergedTree = true).assertExists()
        }
        assertNoDefect("Liste")
        assertTargets("Liste")
    }

    @Test
    fun `every list state at 200 percent keeps its text whole and its buttons at 48 dp`() {
        val states = mapOf(
            "vide" to UpcomingUi(available = true, connected = true, loaded = true),
            "clé refusée" to UpcomingUi(available = true, connected = true, error = UpcomingError.UNAUTHORIZED),
            "hors ligne" to UpcomingUi(available = true, connected = true, error = UpcomingError.OFFLINE),
            "service" to UpcomingUi(available = true, connected = true, error = UpcomingError.OTHER),
            "non connecté" to UpcomingUi(available = true, connected = false),
            "chargement" to UpcomingUi(available = true, connected = true, loading = true)
        )
        val current = androidx.compose.runtime.mutableStateOf(states.values.first())
        show { ListScreen(current.value) }
        states.forEach { (name, ui) ->
            current.value = ui
            composeRule.waitForIdle()
            assertNoDefect("État $name")
            assertTargets("État $name")
        }
    }

    @Test
    fun `applied session at 200 percent keeps its texts whole, numbers with their unit`() {
        val ftpBoth = androidx.compose.runtime.mutableStateOf(false)
        show {
            Column {
                IntervalsFormSection(
                    IntervalsUi(available = true, applied = applied),
                    UserProfile(ftpW = if (ftpBoth.value) 210 else null),
                    IntervalsActions()
                )
            }
        }
        assertNoDefect("Séance appliquée, FTP proposée")
        assertTargets("Séance appliquée, FTP proposée")
        ftpBoth.value = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.intervals_ftp_both, 210, 250)).assertExists()
        assertNoDefect("Séance appliquée, deux FTP")
    }

    @Test
    fun `BUG-054 the FTP button of the applied session is disabled while calculating`() {
        show {
            IntervalsFormSection(
                IntervalsUi(available = true, applied = applied),
                UserProfile(ftpW = null),
                IntervalsActions(),
                enabled = false
            )
        }
        composeRule.onNodeWithText(text(R.string.intervals_pick)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.intervals_ftp_use, 250)).assertIsNotEnabled()
    }

    /** BUG-097 : la séance appliquée est posée sur la carte (`surface`) : texte d'erreur et secondaire ≥ 4,5:1. */
    @Test
    fun `applied session texts meet AA on the card in light and dark`() {
        val failures = listOf("clair" to LightPalette, "sombre" to DarkPalette).flatMap { (mode, p) ->
            listOf(
                "error / surface" to (p.error to p.surfaceContainer),
                "onSurfaceVariant / surface" to (p.onSurfaceVariant to p.surfaceContainer),
                "onSurface / surface" to (p.onSurface to p.surfaceContainer),
                "onContainerAccent / primaryContainer (bouton FTP)" to (p.onContainerAccent to p.primaryContainer)
            ).mapNotNull { (name, c) ->
                val ratio = WcagContrast.ratio(c.first, c.second)
                println("QA 076 [$mode] $name : %.2f:1".format(ratio))
                if (ratio + 1e-9 < WcagContrast.TEXT_AA) "[$mode] $name : %.2f:1".format(ratio) else null
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private companion object {
        val UNITS = listOf("W", "g/h", "h ", "min", "km")
    }
}
